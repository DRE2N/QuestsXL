import { useMemo } from 'react';
import { Alert, Badge, Box, Group, NumberInput, Paper, ScrollArea, SimpleGrid, Stack, Tabs, Text, Title } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;
type Field = { path: string[]; label: string; help?: string; min: number; max: number; decimal?: boolean; step?: number };
type Section = { title: string; help: string; fields: Field[] };

const TIERS: Array<[string, string]> = [['camp', 'Camp'], ['tower', 'Tower'], ['castle', 'Castle'], ['fortress', 'Anchor fortress'], ['capital', 'Theanor']];
const tierFields = (...path: string[]): Field[] => TIERS.map(([key, label]) => ({ path: [...path, key], label, min: 1, max: 100000, step: 10 }));

const PAGES: Array<{ id: string; label: string; sections: Section[] }> = [
  {
    id: 'capture', label: 'Capture circle', sections: [
      { title: 'Time to capture', help: 'Seconds one player has to stand in the circle.', fields: tierFields('capture', 'seconds') },
      { title: 'Groups', help: 'The alliance with the most players in the circle makes progress. A tie stops it.', fields: [
        { path: ['capture', 'extraPlayerSpeed'], label: 'Bonus per extra player', help: '0.1 = 10% faster for every player more than the others have.', min: 0, max: 5, decimal: true, step: 0.05 },
        { path: ['capture', 'maxSpeed'], label: 'Fastest', help: '2 = twice as fast as one player, no matter how large the group is.', min: 1, max: 20, decimal: true, step: 0.1 },
        { path: ['capture', 'protectionMinutes'], label: 'Protection (minutes)', help: 'Nobody can attack a region for this long after it was taken.', min: 0, max: 240 }
      ] }
    ]
  },
  {
    id: 'gates', label: 'Gates', sections: [
      { title: 'Strength', help: 'Seconds one attacker needs to break a gate. Ten attackers need a tenth of it. Weapons and levels do not matter.', fields: tierFields('gates', 'strength') },
      { title: 'Repairs', help: 'Defenders repair a gate by standing next to it. It uses repair supplies.', fields: [
        { path: ['gates', 'repairPerSecond'], label: 'Repaired per second', help: 'Strength one defender restores. More than five do not help.', min: 0, max: 1000, decimal: true },
        { path: ['gates', 'strengthPerSupply'], label: 'Strength per supply', help: 'What one repair supply restores.', min: 0.1, max: 1000, decimal: true },
        { path: ['gates', 'repairDelaySeconds'], label: 'Pause after a hit (seconds)', help: 'Repairs start when nobody hit the gate for this long.', min: 0, max: 600 }
      ] },
      { title: 'Charges of TNT', help: 'Attackers light them at walls and gates. They are the only way to break walls.', fields: [
        { path: ['explosives', 'gateDamage'], label: 'Damage to gates', help: 'Counts as this many seconds of one attacker.', min: 0, max: 10000 },
        { path: ['explosives', 'cooldownSeconds'], label: 'Pause per player (seconds)', help: 'Until the same player can light the next one.', min: 0, max: 3600 }
      ] }
    ]
  },
  {
    id: 'crystals', label: 'Crystals', sections: [
      { title: 'Strength', help: 'Seconds one attacker needs to break a crystal. The circle stays closed until all crystals are broken.', fields: tierFields('crystals', 'strength') },
      { title: 'Siege', help: 'A crystal also runs dry on its own while enemies are in the region, so defenders have to leave their castle.', fields: [
        { path: ['crystals', 'siegeMinutes'], label: 'Runs dry after (minutes)', help: 'From full to empty, without anybody hitting it.', min: 1, max: 600 },
        { path: ['crystals', 'chargeShare'], label: 'Energy per charge', help: '0.34 = one charge restores 34%.', min: 0.01, max: 1, decimal: true, step: 0.05 }
      ] },
      { title: 'Charge carriers', help: 'Golems outside the walls. Defenders bring their charge back, attackers can destroy it.', fields: [
        { path: ['crystals', 'carrierMinutes'], label: 'Minutes between carriers', help: 'Only while the crystal misses at least one charge.', min: 0.1, max: 120, decimal: true },
        { path: ['crystals', 'carrierMinDistance'], label: 'Nearest (blocks)', help: 'Distance from the crystal.', min: 5, max: 500 },
        { path: ['crystals', 'carrierMaxDistance'], label: 'Farthest (blocks)', help: 'Distance from the crystal.', min: 10, max: 500 }
      ] }
    ]
  },
  {
    id: 'walls', label: 'Castle walls', sections: [
      { title: 'Repairs', help: 'Factions build their castles above the obsidian between war nights. A repair brings back what was blown up.', fields: [
        { path: ['walls', 'repairPerSecond'], label: 'Blocks per second', help: 'Each block uses one repair supply.', min: 1, max: 200 }
      ] }
    ]
  }
];
const FIELDS = PAGES.flatMap((page) => page.sections).flatMap((section) => section.fields);

/**
 * Editor for plugins/Factions/war/objectives.yml: gates, crystals, capture circles and castle walls. Mirrors ObjectiveConfig.validate.
 */
export function FactionsObjectivesWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const hints = validate(data);

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: string[], value: number) => {
    const doc = parseDocument(yaml || '{}');
    doc.setIn(path, value);
    onYamlChange(doc.toString());
  };

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'objectives.yml'}</Title>
            <Text c="dimmed" size="sm">How camps, towers and castles are attacked and defended. Where they are is set in game with /f warsetup.</Text>
          </Box>
          <Group gap="xs">
            <Badge variant="outline">Factions</Badge>
            <Badge color={hints.length === 0 ? 'green' : 'red'} variant="light">{hints.length === 0 ? 'valid' : `${hints.length} problems`}</Badge>
          </Group>
        </Group>
        {parsed.error && <Paper p="md" withBorder><Text c="red" fw={700}>YAML could not be parsed.</Text><Text size="sm">{parsed.error}</Text></Paper>}
        {!parsed.error && hints.length > 0 && <Alert color="red" variant="light" title="Problems" mb="md">{hints.map((hint) => <Text key={hint} size="sm">{hint}</Text>)}</Alert>}
        <Tabs defaultValue={parsed.error ? 'yaml' : 'capture'} className="centerTabs">
          <Tabs.List>
            {!parsed.error && PAGES.map((page) => <Tabs.Tab key={page.id} value={page.id}>{page.label}</Tabs.Tab>)}
            <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
          </Tabs.List>
          {!parsed.error && PAGES.map((page) => (
            <Tabs.Panel key={page.id} value={page.id} pt="md">
              <Stack gap="md">
                {page.sections.map((section) => (
                  <Paper key={section.title} p="md" withBorder className="slotBox">
                    <Stack gap="sm">
                      <Text fw={700}>{section.title}</Text>
                      <Text size="sm" c="dimmed">{section.help}</Text>
                      <SimpleGrid cols={{ base: 1, sm: 2, md: section.fields.length === TIERS.length ? 5 : 3 }}>
                        {section.fields.map((field) => (
                          <NumberInput key={field.path.join('.')} label={field.label} description={field.help} value={Number(get(data, field.path) ?? 0)}
                            min={field.min} max={field.max} step={field.step ?? 1} decimalScale={field.decimal ? 2 : 0} allowDecimal={!!field.decimal} disabled={disabled}
                            onChange={(value) => setIn(field.path, Number(value || 0))} />
                        ))}
                      </SimpleGrid>
                    </Stack>
                  </Paper>
                ))}
              </Stack>
            </Tabs.Panel>
          ))}
          <Tabs.Panel value="yaml" pt="md">
            <RawYamlEditor value={yaml} disabled={disabled} minRows={32} onChange={onYamlChange} />
          </Tabs.Panel>
        </Tabs>
      </Box>
    </ScrollArea>
  );
}

function validate(data: Data): string[] {
  const hints: string[] = [];
  for (const field of FIELDS) {
    const path = field.path.join('.');
    const raw = get(data, field.path);
    if (raw === undefined) hints.push(`Missing '${path}'.`);
    else if (typeof raw !== 'number' || !Number.isFinite(raw)) hints.push(`${path} must be a number.`);
    else if (raw < field.min || raw > field.max) hints.push(`${path} must be between ${field.min} and ${field.max}.`);
  }
  if (hints.length === 0 && Number(get(data, ['crystals', 'carrierMinDistance'])) > Number(get(data, ['crystals', 'carrierMaxDistance']))) {
    hints.push('crystals.carrierMinDistance must not be larger than crystals.carrierMaxDistance.');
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
