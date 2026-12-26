import { useMemo } from 'react';
import { Alert, Badge, Box, Group, NumberInput, Paper, ScrollArea, SimpleGrid, Stack, Tabs, Text, Title, Textarea } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;
type Field = { path: string[]; label: string; help: string; min: number; max: number; decimal?: boolean; step?: number };

const SECTIONS: Array<{ title: string; help: string; fields: Field[] }> = [
  {
    title: 'Active population',
    help: 'How the chooser counts players per alliance. Shown to everyone choosing or switching.',
    fields: [
      { path: ['activeDays'], label: 'Active window (days)', help: 'Players count as active if they were online within this many days.', min: 1, max: 90 },
      { path: ['minActivePlayers'], label: 'Minimum players', help: 'Below this many active players in total, no alliance is marked smallest or crowded.', min: 0, max: 10000 },
      { path: ['dominantShare'], label: 'Crowded share', help: 'Above this share of active players an alliance is marked crowded and joining shows a warning. 0.40 = 40%.', min: 0.34, max: 1, decimal: true, step: 0.01 }
    ]
  },
  {
    title: 'Free switch',
    help: 'New players may switch alliance without the cooldown while both limits hold.',
    fields: [
      { path: ['freeSwitch', 'maxLevel'], label: 'Up to level', help: 'The free switch ends when the current character reaches this level. 0 turns it off.', min: 0, max: 100 },
      { path: ['freeSwitch', 'days'], label: 'Days after first join', help: 'The free switch ends this many days after the first alliance choice. 0 turns it off.', min: 0, max: 60 }
    ]
  },
  {
    title: 'Recruit bonus',
    help: 'Granted once per player for joining the clearly smallest alliance. Switching away ends it.',
    fields: [
      { path: ['recruit', 'days'], label: 'Duration (days)', help: 'How long the recruit status lasts.', min: 0, max: 90 },
      { path: ['recruit', 'vaultBonus'], label: 'Vault bonus', help: 'Extra chronicle vault progress while the bonus lasts. 0.5 = +50%.', min: 0, max: 5, decimal: true, step: 0.05 }
    ]
  }
];
const FIELDS = SECTIONS.flatMap((section) => section.fields);

/**
 * Editor for plugins/Factions/war/population.yml: alliance join balancing. Mirrors PopulationConfig.validate.
 */
export function FactionsPopulationWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const hints = validate(data);

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: Array<string | number>, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };
  const commands: string[] = Array.isArray(get(data, ['recruit', 'commands'])) ? (get(data, ['recruit', 'commands']) as unknown[]).map(String) : [];

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'population.yml'}</Title>
            <Text c="dimmed" size="sm">Alliance chooser, free switch and recruit bonus</Text>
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
                <Alert variant="light" title="How it works">New players choose their alliance in the tutorial. Switching later opens a dialog (/alliance choose) that lists each alliance with its active players. The clearly smallest alliance offers the recruit bonus; a crowded one asks for confirmation. The normal switch cooldown is a technical setting in config.yml.</Alert>
                {SECTIONS.map((section) => (
                  <Paper key={section.title} p="md" withBorder className="slotBox">
                    <Stack gap="sm">
                      <Text fw={700}>{section.title}</Text>
                      <Text size="sm" c="dimmed">{section.help}</Text>
                      <SimpleGrid cols={{ base: 1, md: 3 }}>
                        {section.fields.map((field) => (
                          <NumberInput key={field.path.join('.')} label={field.label} description={field.help} value={Number(get(data, field.path) ?? 0)}
                            min={field.min} max={field.max} step={field.step ?? 1} decimalScale={field.decimal ? 2 : 0} allowDecimal={!!field.decimal} disabled={disabled}
                            onChange={(value) => {
                              const number = Number(value || 0);
                              setIn(field.path, field.decimal ? Math.round(number * 100) / 100 : Math.floor(number));
                            }} />
                        ))}
                      </SimpleGrid>
                      {section.title === 'Recruit bonus' && (
                        <Textarea label="Commands on grant" description="Console commands run once when the bonus is granted, one per line. %player% is replaced with the player name." autosize minRows={3}
                          value={commands.join('\n')} disabled={disabled}
                          onChange={(event) => setIn(['recruit', 'commands'], event.currentTarget.value.split('\n').map((line) => line.trim()).filter((line) => line.length > 0))} />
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
    if (raw === undefined) { hints.push(`Missing '${path}'.`); continue; }
    const value = Number(raw);
    if (typeof raw !== 'number' || !Number.isFinite(value) || (!field.decimal && !Number.isInteger(value))) { hints.push(`${path} must be ${field.decimal ? 'a number' : 'a whole number'}.`); continue; }
    if (value < field.min || value > field.max) hints.push(`${path} must be between ${field.min} and ${field.max}.`);
  }
  const commands = get(data, ['recruit', 'commands']);
  if (commands !== undefined && !Array.isArray(commands)) hints.push('recruit.commands must be a list of commands.');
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
