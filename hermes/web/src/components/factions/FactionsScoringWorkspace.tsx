import { useMemo } from 'react';
import { Alert, Badge, Box, Group, NumberInput, Paper, ScrollArea, SimpleGrid, Stack, Tabs, Text, Title } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;
type Field = { path: string[]; label: string; help: string; min: number; max: number; decimal?: boolean; step?: number; fallback?: number };

const SECTIONS: Array<{ title: string; help: string; fields: Field[] }> = [
  {
    title: 'Captures',
    help: 'One-off score for the alliance that takes an objective, by objective tier.',
    fields: [
      { path: ['capture', 'camp'], label: 'Camp', help: 'Score per captured camp.', min: 0, max: 10000 },
      { path: ['capture', 'tower'], label: 'Tower', help: 'Score per captured tower.', min: 0, max: 10000 },
      { path: ['capture', 'castle'], label: 'Castle', help: 'Score per captured castle.', min: 0, max: 10000, fallback: 30 },
      { path: ['capture', 'fortress'], label: 'Anchor fortress', help: 'Score per captured anchor fortress.', min: 0, max: 10000 },
      { path: ['capture', 'capital'], label: 'Capital', help: 'Score per captured capital objective.', min: 0, max: 10000 },
      { path: ['capture', 'leaderBounty'], label: 'Leader bounty', help: 'Bonus for taking objectives of the alliance leading the season. 0.25 = +25%.', min: 0, max: 5, decimal: true, step: 0.05 }
    ]
  },
  {
    title: 'Defense',
    help: 'Score for the alliance that owns an objective and protects it.',
    fields: [
      { path: ['defense', 'kill'], label: 'Defense kill', help: 'Kill by the owner inside its own objective region.', min: 0, max: 1000 },
      { path: ['defense', 'repair'], label: 'Repair', help: 'Starting a castle repair.', min: 0, max: 1000 },
      { path: ['defense', 'hold'], label: 'Hold', help: 'An attack is pushed back to zero progress.', min: 0, max: 10000 },
      { path: ['defense', 'holdMinProgress'], label: 'Hold threshold', help: 'Share of the capture timer the attack must have reached. 0.25 = 25%.', min: 0, max: 1, decimal: true, step: 0.05 }
    ]
  },
  {
    title: 'Upgrades and holding',
    help: 'Investing in objectives, and the passive score held objectives give every 20 minutes.',
    fields: [
      { path: ['upgrade', 'perLevel'], label: 'Upgrade level', help: 'Per upgrade level bought during a scoring window.', min: 0, max: 1000 },
      { path: ['holding', 'factor'], label: 'Holding factor', help: 'Multiplier for the 20-minute holding score. 1 = full point value, 0.5 = half.', min: 0, max: 10, decimal: true, step: 0.05 }
    ]
  },
  {
    title: 'Open-field kills',
    help: 'Kills outside your own objectives. Killing the same player again soon scores less.',
    fields: [
      { path: ['kills', 'openField'], label: 'Kill', help: 'Score per enemy kill.', min: 0, max: 1000 },
      { path: ['kills', 'repeatVictimMinutes'], label: 'Repeat window (minutes)', help: 'Kills of the same player inside this window count as repeats.', min: 0, max: 1440 },
      { path: ['kills', 'repeatFactor'], label: 'Repeat factor', help: 'Each repeat is multiplied by this (also for defense kills). Scores round down.', min: 0, max: 1, decimal: true, step: 0.05 }
    ]
  }
];
const FIELDS = SECTIONS.flatMap((section) => section.fields);
const TIERS: Array<[string, string]> = [['camp', 'Camp'], ['tower', 'Tower'], ['castle', 'Castle'], ['fortress', 'Anchor fortress'], ['capital', 'Capital']];

/**
 * Editor for plugins/Factions/war/scoring.yml: which actions earn war score. Mirrors ScoringConfig.validate.
 */
export function FactionsScoringWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const hints = validate(data);

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: Array<string | number>, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };
  const bounty = Number(get(data, ['capture', 'leaderBounty']) ?? 0);
  const factor = Number(get(data, ['kills', 'repeatFactor']) ?? 0);
  const kill = Number(get(data, ['kills', 'openField']) ?? 0);
  const defenseKill = Number(get(data, ['defense', 'kill']) ?? 0);
  const repeats = (base: number) => [0, 1, 2, 3].map((n) => Math.floor(base * Math.pow(factor, n) + 1e-9)).join(' → ');

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'scoring.yml'}</Title>
            <Text c="dimmed" size="sm">Which actions earn war score during scoring windows</Text>
          </Box>
          <Group gap="xs">
            <Badge variant="outline">Factions</Badge>
            <Badge color={hints.length === 0 ? 'green' : 'red'} variant="light">{hints.length === 0 ? 'valid' : `${hints.length} problems`}</Badge>
          </Group>
        </Group>
        {parsed.error && <Paper p="md" withBorder><Text c="red" fw={700}>YAML could not be parsed.</Text><Text size="sm">{parsed.error}</Text></Paper>}
        {!parsed.error && (
          <Tabs defaultValue="editor" className="centerTabs">
            <Tabs.List>
              <Tabs.Tab value="editor">Editor</Tabs.Tab>
              <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
            </Tabs.List>
            <Tabs.Panel value="editor" pt="md">
              <Stack gap="md">
                {hints.length > 0 && <Alert color="red" variant="light" title="Problems">{hints.map((hint) => <Text key={hint} size="sm">{hint}</Text>)}</Alert>}
                <Alert variant="light" title="How score becomes victory points">The war score of each scoring window is turned into victory points when the window closes, in proportion to each alliance’s share. Caravan raid and escort score is set in War Logistics.</Alert>
                {SECTIONS.map((section) => (
                  <Paper key={section.title} p="md" withBorder className="slotBox">
                    <Stack gap="sm">
                      <Text fw={700}>{section.title}</Text>
                      <Text size="sm" c="dimmed">{section.help}</Text>
                      <SimpleGrid cols={{ base: 1, md: 3 }}>
                        {section.fields.map((field) => (
                          <NumberInput key={field.path.join('.')} label={field.label} description={field.help} value={Number(get(data, field.path) ?? field.fallback ?? 0)}
                            min={field.min} max={field.max} step={field.step ?? 1} decimalScale={field.decimal ? 2 : 0} allowDecimal={!!field.decimal} disabled={disabled}
                            onChange={(value) => {
                              const number = Number(value || 0);
                              setIn(field.path, field.decimal ? Math.round(number * 100) / 100 : Math.floor(number));
                            }} />
                        ))}
                      </SimpleGrid>
                      {section.title === 'Captures' && (
                        <Text size="xs" c="dimmed">With bounty: {TIERS.map(([key, label]) => `${label} ${Math.round(Number(get(data, ['capture', key]) ?? (key === 'castle' ? 30 : 0)) * (1 + bounty))}`).join(', ')}</Text>
                      )}
                      {section.title === 'Open-field kills' && (
                        <Text size="xs" c="dimmed">Same victim, repeated kills: open field {repeats(kill)}; defense {repeats(defenseKill)}</Text>
                      )}
                    </Stack>
                  </Paper>
                ))}
              </Stack>
            </Tabs.Panel>
            <Tabs.Panel value="yaml" pt="md">
              <RawYamlEditor value={yaml} disabled={disabled} minRows={32} onChange={onYamlChange} />
            </Tabs.Panel>
          </Tabs>
        )}
      </Box>
    </ScrollArea>
  );
}

function validate(data: Data): string[] {
  const hints: string[] = [];
  for (const field of FIELDS) {
    const path = field.path.join('.');
    const raw = get(data, field.path);
    if (raw === undefined && field.fallback !== undefined) continue;
    if (raw === undefined) { hints.push(`Missing '${path}'.`); continue; }
    const value = Number(raw);
    if (typeof raw !== 'number' || !Number.isFinite(value) || (!field.decimal && !Number.isInteger(value))) { hints.push(`${path} must be ${field.decimal ? 'a number' : 'a whole number'}.`); continue; }
    if (value < field.min || value > field.max) hints.push(`${path} must be between ${field.min} and ${field.max}.`);
  }
  return hints;
}

function get(data: Data, path: string[]): unknown {
  let current: any = data;
  for (const key of path) {
    if (!current || typeof current !== 'object') return undefined;
    current = current[key];
  }
  return current;
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
