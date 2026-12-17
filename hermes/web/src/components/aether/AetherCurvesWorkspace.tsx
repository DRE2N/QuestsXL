import { useMemo, useState } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Group, NumberInput, Paper, ScrollArea, Select, Stack, Table, Tabs, Text, TextInput } from '@mantine/core';
import { IconPlus, IconTrash } from '@tabler/icons-react';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;

const CURVE_ATTRIBUTES = ['max_health', 'advantage_physical', 'advantage_magical', 'resistance_physical', 'resistance_magical'];
const PREVIEW_LEVELS = [1, 5, 10, 15, 20];
/** The curve's health is sized for about this many unmitigated Paladin base attacks. */
const CURVE_BASE_ATTACKS = 12;
const MAX_LEVEL = 20;

/**
 * Editor for plugins/Aether/mob-attribute-curves.yml: level curves and mob ranks. Mirrors MobRanks.validate.
 */
export function AetherCurvesWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const hints = validate(data);
  const [newRank, setNewRank] = useState('');
  const curves: Data = asRecord(data.attributeCurves);
  const ranks: Data = asRecord(data.ranks);
  const rankIds = Object.keys(ranks);

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: string[], value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    if (value === undefined) doc.deleteIn(path);
    else doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };
  const curveValue = (attribute: string, level: number) => {
    const curve = asRecord(curves[attribute]);
    const base = Number(curve.base), growth = Number(curve.growth), exponent = Number(curve.exponent);
    if (![base, growth, exponent].every(Number.isFinite)) return NaN;
    return base * Math.pow(1 + growth * (Math.min(Math.max(level, 1), MAX_LEVEL) - 1), exponent);
  };
  const multiplier = (rank: string, attribute: string) => {
    const value = asRecord(ranks[rank])[attribute];
    return typeof value === 'number' ? value : 1;
  };

  return (
    <ScrollArea h="calc(100vh - 54px)">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Text fw={700} size="lg">{selectedPath || 'mob-attribute-curves.yml'}</Text>
            <Text c="dimmed" size="sm">Level curves and ranks for Aether mobs</Text>
          </Box>
          <Group gap="xs">
            <Badge variant="outline">Aether</Badge>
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
                <Alert variant="light" title="How it works">
                  Levelled mobs get their stats from these curves: base × (1 + growth × (level − 1))^exponent, up to level {MAX_LEVEL}. The mob's rank then multiplies the curve value; offsets authored on the mob are added afterwards and are not scaled. Mobs choose a rank in the mob editor; mobs without one use the default rank. Changes apply to newly spawned mobs.
                </Alert>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Curves</Text>
                    <Table>
                      <Table.Thead><Table.Tr><Table.Th>Attribute</Table.Th><Table.Th>Base</Table.Th><Table.Th>Growth</Table.Th><Table.Th>Exponent</Table.Th><Table.Th>Level 1 → {MAX_LEVEL}</Table.Th></Table.Tr></Table.Thead>
                      <Table.Tbody>
                        {Object.keys(curves).map((attribute) => (
                          <Table.Tr key={attribute}>
                            <Table.Td><Text size="sm" ff="monospace">{attribute}</Text></Table.Td>
                            {(['base', 'growth', 'exponent'] as const).map((key) => (
                              <Table.Td key={key}>
                                <NumberInput size="xs" value={Number(asRecord(curves[attribute])[key] ?? 0)} min={0} step={key === 'base' ? 0.1 : 0.005} decimalScale={4} disabled={disabled}
                                  onChange={(value) => setIn(['attributeCurves', attribute, key], Number(value || 0))} />
                              </Table.Td>
                            ))}
                            <Table.Td><Text size="sm">{fmt(curveValue(attribute, 1))} → {fmt(curveValue(attribute, MAX_LEVEL))}</Text></Table.Td>
                          </Table.Tr>
                        ))}
                      </Table.Tbody>
                    </Table>
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Ranks</Text>
                    <Text size="sm" c="dimmed">Multipliers on the curve value; empty means 1. Time-to-kill targets, solo at the same level: trash 3–6 s, veteran 15–25 s.</Text>
                    <Select label="Default rank" description="Used by mobs without a rank." data={rankIds} value={rankIds.includes(String(data.defaultRank)) ? String(data.defaultRank) : null} clearable disabled={disabled}
                      onChange={(value) => setIn(['defaultRank'], value || undefined)} />
                    <Table>
                      <Table.Thead>
                        <Table.Tr>
                          <Table.Th>Rank</Table.Th>
                          {CURVE_ATTRIBUTES.map((attribute) => <Table.Th key={attribute}>{attribute}</Table.Th>)}
                          <Table.Th>Base attacks to kill</Table.Th>
                          <Table.Th />
                        </Table.Tr>
                      </Table.Thead>
                      <Table.Tbody>
                        {rankIds.map((rank) => (
                          <Table.Tr key={rank}>
                            <Table.Td><Text size="sm" fw={600}>{rank}{rank === data.defaultRank ? ' (default)' : ''}</Text></Table.Td>
                            {CURVE_ATTRIBUTES.map((attribute) => (
                              <Table.Td key={attribute}>
                                <NumberInput size="xs" placeholder="1" value={typeof asRecord(ranks[rank])[attribute] === 'number' ? asRecord(ranks[rank])[attribute] : ''} min={0.01} max={100} step={0.05} decimalScale={2} disabled={disabled}
                                  onChange={(value) => setIn(['ranks', rank, attribute], value === '' ? undefined : Number(value))} />
                              </Table.Td>
                            ))}
                            <Table.Td><Text size="sm">≈ {fmt(CURVE_BASE_ATTACKS * multiplier(rank, 'max_health'))}</Text></Table.Td>
                            <Table.Td>
                              <ActionIcon variant="subtle" color="red" disabled={disabled} aria-label={`Remove ${rank}`} onClick={() => setIn(['ranks', rank], undefined)}><IconTrash size={16} /></ActionIcon>
                            </Table.Td>
                          </Table.Tr>
                        ))}
                      </Table.Tbody>
                    </Table>
                    <Group align="end">
                      <TextInput label="New rank" placeholder="champion" value={newRank} disabled={disabled} onChange={(event) => setNewRank(event.currentTarget.value.toLowerCase())} />
                      <Button leftSection={<IconPlus size={16} />} variant="light" disabled={disabled || !/^[a-z0-9_]+$/.test(newRank) || rankIds.includes(newRank)}
                        onClick={() => { setIn(['ranks', newRank], { max_health: 1 }); setNewRank(''); }}>Add rank</Button>
                    </Group>
                    <Text size="xs" c="dimmed">Base attacks to kill assumes unmitigated Paladin base attacks against the curve health alone.</Text>
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Health preview</Text>
                    <Table>
                      <Table.Thead><Table.Tr><Table.Th>Rank</Table.Th>{PREVIEW_LEVELS.map((level) => <Table.Th key={level}>Level {level}</Table.Th>)}</Table.Tr></Table.Thead>
                      <Table.Tbody>
                        {rankIds.map((rank) => (
                          <Table.Tr key={rank}>
                            <Table.Td>{rank}</Table.Td>
                            {PREVIEW_LEVELS.map((level) => <Table.Td key={level}>{fmt(curveValue('max_health', level) * multiplier(rank, 'max_health'))}</Table.Td>)}
                          </Table.Tr>
                        ))}
                      </Table.Tbody>
                    </Table>
                  </Stack>
                </Paper>
              </Stack>
            </Tabs.Panel>
            <Tabs.Panel value="yaml" pt="md">
              <RawYamlEditor value={yaml} disabled={disabled} minRows={24} onChange={onYamlChange} />
            </Tabs.Panel>
          </Tabs>
        )}
      </Box>
    </ScrollArea>
  );
}

function validate(data: Data): string[] {
  const hints: string[] = [];
  const curves = data.attributeCurves;
  if (!curves || typeof curves !== 'object') hints.push('Expected an attributeCurves section.');
  else {
    for (const [attribute, raw] of Object.entries(curves)) {
      const curve = asRecord(raw);
      const values = ['base', 'growth', 'exponent'].map((key) => curve[key]);
      if (!values.every((value) => typeof value === 'number' && Number.isFinite(value))
          || curve.base < 0 || curve.growth < 0 || curve.exponent <= 0 || (attribute === 'max_health' && curve.base <= 0)) {
        hints.push(`Invalid base, growth, or exponent for ${attribute}.`);
      }
    }
  }
  const ranks = data.ranks;
  if (ranks == null) {
    if (data.defaultRank != null) hints.push('defaultRank is set but there is no ranks section.');
    return hints;
  }
  for (const [rank, raw] of Object.entries(asRecord(ranks))) {
    if (!/^[a-z0-9_]+$/.test(rank)) hints.push(`Rank '${rank}' must use lowercase letters, digits, or underscores.`);
    if (!raw || typeof raw !== 'object') { hints.push(`Rank '${rank}' must map attributes to multipliers.`); continue; }
    for (const [attribute, value] of Object.entries(raw as Data)) {
      if (typeof value !== 'number' || value <= 0 || value > 100) hints.push(`Rank '${rank}' multiplier for ${attribute} must be a number above 0 and at most 100.`);
    }
  }
  if (data.defaultRank && !(String(data.defaultRank) in asRecord(ranks))) hints.push(`defaultRank '${data.defaultRank}' is not a defined rank.`);
  return hints;
}

function asRecord(value: unknown): Data {
  return value && typeof value === 'object' && !Array.isArray(value) ? value as Data : {};
}

function fmt(value: number) {
  return Number.isFinite(value) ? (Math.round(value * 10) / 10).toString() : '—';
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
