import { useMemo } from 'react';
import { Alert, Badge, Box, Group, NumberInput, Paper, ScrollArea, SimpleGrid, Stack, Switch, Tabs, Text, Title } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;

const FLAGS: Array<{ key: string; label: string; help: string }> = [
  { key: 'enabled', label: 'Normalize gear in war zones', help: 'Applies in regions that scale players to the PvP level.' },
  { key: 'liftLowerGear', label: 'Lift lower gear', help: 'Gear below the baseline is raised to it. Off: only better gear is lowered.' },
  { key: 'capOrbs', label: 'Cap orbs', help: 'Orbs that need a higher item level than the baseline give no stats in war zones.' }
];
const TIER_LEVELS: Array<[string, number]> = [['Copper', 1], ['Iron', 10], ['Steel', 20], ['Titanium', 30], ['Tier 5', 40], ['Tier 6', 50]];
const MAX_LEVEL = 100;

/**
 * Editor for plugins/Factions/war/gear.yml: how equipped gear is normalized in scaled PvP regions.
 * Mirrors GearNormalizationConfig.validate.
 */
export function FactionsGearWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const hints = validate(data);

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: string, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    doc.setIn([path], doc.createNode(value));
    onYamlChange(doc.toString());
  };
  const baseline = Number(data.baselineItemLevel ?? 30);
  const lift = data.liftLowerGear !== false;
  const effect = (level: number) => {
    if (data.enabled === false) return 'unchanged';
    if (level === baseline) return 'baseline';
    if (level > baseline) return `lowered to ${baseline}`;
    return lift ? `raised to ${baseline}` : 'unchanged';
  };

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'gear.yml'}</Title>
            <Text c="dimmed" size="sm">Gear stats in war zones</Text>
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
                <Alert variant="light" title="How it works">Players in war zones are scaled to the PvP level. Their equipped gear then counts as if it had the baseline item level, keeping how good each roll was. Better gear stays useful through its orbs below the cap, sockets and cosmetics rather than raw stats.</Alert>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    {FLAGS.map((flag) => (
                      <Switch key={flag.key} label={flag.label} description={flag.help} checked={data[flag.key] !== false} disabled={disabled}
                        onChange={(event) => setIn(flag.key, event.currentTarget.checked)} />
                    ))}
                    <SimpleGrid cols={{ base: 1, md: 3 }}>
                      <NumberInput label="Baseline item level" description="Titanium (tier 4) crafts item level 30." value={baseline} min={1} max={MAX_LEVEL} step={1}
                        allowDecimal={false} disabled={disabled} onChange={(value) => setIn('baselineItemLevel', Math.floor(Number(value || 1)))} />
                    </SimpleGrid>
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap={4}>
                    <Text fw={700}>Preview by crafting tier</Text>
                    {TIER_LEVELS.map(([tier, level]) => (
                      <Text key={tier} size="sm">{tier} (item level {level}): {effect(level)}</Text>
                    ))}
                  </Stack>
                </Paper>
              </Stack>
            </Tabs.Panel>
            <Tabs.Panel value="yaml" pt="md">
              <RawYamlEditor value={yaml} disabled={disabled} minRows={16} onChange={onYamlChange} />
            </Tabs.Panel>
          </Tabs>
        )}
      </Box>
    </ScrollArea>
  );
}

function validate(data: Data): string[] {
  const hints: string[] = [];
  for (const flag of FLAGS) {
    if (data[flag.key] === undefined) hints.push(`Missing '${flag.key}'.`);
    else if (typeof data[flag.key] !== 'boolean') hints.push(`${flag.key} must be true or false.`);
  }
  const level = data.baselineItemLevel;
  if (level === undefined) hints.push("Missing 'baselineItemLevel'.");
  else if (typeof level !== 'number' || !Number.isInteger(level)) hints.push('baselineItemLevel must be a whole number.');
  else if (level < 1 || level > MAX_LEVEL) hints.push(`baselineItemLevel must be between 1 and ${MAX_LEVEL}.`);
  return hints;
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
