import { useMemo } from 'react';
import { Alert, Badge, Box, Group, NumberInput, Paper, ScrollArea, SimpleGrid, Stack, Switch, Tabs, Text, Title } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;

type NumberField = { key: string; label: string; description: string; min: number; max: number; decimal?: boolean; fallback: number };

const LANDSTURM: NumberField[] = [
  { key: 'ratio', label: 'Outnumbered ratio', description: 'Militia appear once the strongest attacker has this many times the defenders in the region.', min: 1, max: 10, decimal: true, fallback: 1.5 },
  { key: 'minAttackers', label: 'Minimum attackers', description: 'No militia below this many attackers.', min: 1, max: 500, fallback: 4 },
  { key: 'playersPerMilitia', label: 'Players per militia', description: 'One militia guard per this many players the defenders are short.', min: 1, max: 100, fallback: 2 },
  { key: 'maxMilitiaPerRegion', label: 'Max militia per region', description: '0 never raises militia.', min: 0, max: 50, fallback: 6 },
  { key: 'militiaHealthMultiplier', label: 'Militia health', description: 'Relative to a regular objective guard.', min: 0.1, max: 10, decimal: true, fallback: 0.75 },
  { key: 'checkSeconds', label: 'Check interval (seconds)', description: 'How often regions are counted.', min: 5, max: 600, fallback: 30 }
];

const MERCENARIES: NumberField[] = [
  { key: 'minLevel', label: 'Minimum level', description: 'Character level needed to sign a contract.', min: 1, max: 100, fallback: 20 },
  { key: 'maxPerAlliance', label: 'Contracts per alliance', description: 'Per war night.', min: 0, max: 100, fallback: 5 },
  { key: 'wageHerone', label: 'Wage (Herone)', description: 'Taken from the hiring alliance on signing, paid out when the war night ends.', min: 0, max: 1000000, fallback: 500 },
  { key: 'weaponsCost', label: 'Weapons from the war chest', description: 'Equipment for the mercenary.', min: 0, max: 100000, fallback: 10 }
];

/**
 * Editor for plugins/Factions/war/landsturm.yml: militia for outnumbered defenders and mercenary contracts.
 * Mirrors LandsturmConfig.validate.
 */
export function FactionsLandsturmWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const mercenaries: Data = data.mercenaries && typeof data.mercenaries === 'object' ? data.mercenaries : {};
  const hints = validate(data);

  const setIn = (path: Array<string>, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };

  const numbers = (fields: NumberField[], source: Data, prefix: string[]) => (
    <SimpleGrid cols={{ base: 1, md: 3 }}>
      {fields.map((field) => (
        <NumberInput key={field.key} label={field.label} description={field.description} value={Number(source[field.key] ?? field.fallback)}
          min={field.min} max={field.max} step={field.decimal ? 0.05 : 1} decimalScale={field.decimal ? 2 : 0} allowDecimal={!!field.decimal} disabled={disabled}
          onChange={(value) => setIn([...prefix, field.key], field.decimal ? Number(value || 0) : Math.floor(Number(value || 0)))} />
      ))}
    </SimpleGrid>
  );

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'landsturm.yml'}</Title>
            <Text c="dimmed" size="sm">Help for outnumbered defenders</Text>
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
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Landsturm</Text>
                    <Text size="sm" c="dimmed">During war nights, militia guards appear at the objectives of a region when its owners are clearly outnumbered there. They leave once the numbers even out or the fighting stops. They are not saved over restarts.</Text>
                    <Switch label="Landsturm active" checked={data.enabled !== false} disabled={disabled} onChange={(event) => setIn(['enabled'], event.currentTarget.checked)} />
                    {numbers(LANDSTURM, data, [])}
                    <Example data={data} />
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Group gap="xs"><Text fw={700}>Mercenaries</Text><Badge color={mercenaries.enabled === true ? 'green' : 'gray'} variant="light">{mercenaries.enabled === true ? 'on' : 'off'}</Badge></Group>
                    <Text size="sm" c="dimmed">Players can sign on with another alliance for one war night with /mercenary. While under contract they fight for the hiring alliance: relations, objective guards, kill score and the Landsturm count treat them as members. Capture zones still count their own alliance.</Text>
                    <Switch label="Mercenary contracts active" checked={mercenaries.enabled === true} disabled={disabled} onChange={(event) => setIn(['mercenaries', 'enabled'], event.currentTarget.checked)} />
                    <Switch label="Only the smallest alliance may hire" checked={mercenaries.outnumberedOnly !== false} disabled={disabled}
                      onChange={(event) => setIn(['mercenaries', 'outnumberedOnly'], event.currentTarget.checked)} />
                    {numbers(MERCENARIES, mercenaries, ['mercenaries'])}
                  </Stack>
                </Paper>
              </Stack>
            </Tabs.Panel>
            <Tabs.Panel value="yaml" pt="md">
              <RawYamlEditor value={yaml} disabled={disabled} onChange={onYamlChange} />
            </Tabs.Panel>
          </Tabs>
        )}
      </Box>
    </ScrollArea>
  );
}

/** Shows how many militia a few typical fights would raise with the current numbers. */
function Example({ data }: { data: Data }) {
  const ratio = Number(data.ratio ?? 1.5);
  const minAttackers = Number(data.minAttackers ?? 4);
  const perMilitia = Math.max(1, Number(data.playersPerMilitia ?? 2));
  const cap = Number(data.maxMilitiaPerRegion ?? 6);
  const cases: Array<[number, number]> = [[4, 1], [6, 3], [10, 4], [15, 5], [20, 2]];
  const militia = (attackers: number, defenders: number) =>
    attackers >= minAttackers && attackers > defenders * ratio ? Math.min(cap, Math.ceil((attackers - defenders) / perMilitia)) : 0;
  return (
    <Text size="sm" c="dimmed">
      Examples (attackers vs. defenders → militia): {cases.map(([a, d]) => `${a} vs ${d} → ${militia(a, d)}`).join(' · ')}
    </Text>
  );
}

function validate(data: Data): string[] {
  const problems: string[] = [];
  const bool = (source: Data, key: string, path: string) => {
    if (!(key in source)) problems.push(`Missing '${path}'.`);
    else if (typeof source[key] !== 'boolean') problems.push(`${path} must be true or false.`);
  };
  const num = (source: Data, field: NumberField, path: string) => {
    const value = source[field.key];
    if (value === undefined) problems.push(`Missing '${path}'.`);
    else if (typeof value !== 'number') problems.push(`${path} must be a number.`);
    else if (!field.decimal && !Number.isInteger(value)) problems.push(`${path} must be a whole number.`);
    else if (value < field.min || value > field.max) problems.push(`${path} must be between ${field.min} and ${field.max}.`);
  };
  bool(data, 'enabled', 'enabled');
  LANDSTURM.forEach((field) => num(data, field, field.key));
  const mercenaries = data.mercenaries;
  if (!mercenaries || typeof mercenaries !== 'object') {
    problems.push("Missing 'mercenaries' section.");
    return problems;
  }
  bool(mercenaries, 'enabled', 'mercenaries.enabled');
  bool(mercenaries, 'outnumberedOnly', 'mercenaries.outnumberedOnly');
  MERCENARIES.forEach((field) => num(mercenaries, field, `mercenaries.${field.key}`));
  return problems;
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
