import { useMemo, useState } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Group, NumberInput, Paper, ScrollArea, Select, Stack, Table, Tabs, Text, Title, TextInput } from '@mantine/core';
import { IconPlus, IconTrash } from '@tabler/icons-react';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';
import { CurveComparison, StatCurveEditor } from '../fields/StatCurveEditor';
import { MAX_LEVEL, attributeLabel, curveProblems, curveValue, readCurve, setCurveInYaml } from '../../lib/statCurve';

type Data = Record<string, any>;

const CURVE_ATTRIBUTES = ['max_health', 'advantage_physical', 'advantage_magical', 'resistance_physical', 'resistance_magical'];
/** Players with the usual equipment of their level, as in docs/balance.yml. */
const PLAYERS = [
  { level: 5, attack: 89, health: 930, resistance: 109 }, { level: 10, attack: 254, health: 2217, resistance: 282 },
  { level: 15, attack: 357, health: 3222, resistance: 341 }, { level: 20, attack: 739, health: 5452, resistance: 683 }
];
/** Damage per second of a player in a real fight, as a share of the attack and before resistance. */
const PLAYER_OUTPUT = 1.5;

/**
 * Editor for plugins/Aether/mob-attribute-curves.yml: level curves and mob ranks. Mirrors MobRanks.validate.
 */
export function AetherCurvesWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const hints = validate(data);
  const [newRank, setNewRank] = useState('');
  const [previewAttribute, setPreviewAttribute] = useState('max_health');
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
  const previewCurve = readCurve(curves[previewAttribute]);
  const multiplier = (rank: string, attribute: string) => {
    const value = asRecord(ranks[rank])[attribute];
    return typeof value === 'number' ? value : 1;
  };

  /** How long one player fights a mob of the rank, and what part of the health one blow takes. */
  const strength = (rank: string) => {
    const stat = (attribute: string, level: number) => {
      const curve = readCurve(curves[attribute]);
      return curve ? curveValue(curve, level) * multiplier(rank, attribute) : NaN;
    };
    return {
      seconds: PLAYERS.map(({ level, attack }) => stat('max_health', level) * (1 + stat('resistance_physical', level) / 1000) / (PLAYER_OUTPUT * attack)),
      hit: PLAYERS.map(({ level, health, resistance }) => 100 * stat('advantage_physical', level) / (1 + resistance / 1000) / health)
    };
  };

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'mob-attribute-curves.yml'}</Title>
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
                    <StatCurveEditor curves={curves} disabled={disabled} onChange={(attribute, curve) => onYamlChange(setCurveInYaml(yaml, attribute, curve))} />
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Ranks</Text>
                    <Text size="sm" c="dimmed">Multipliers on the curve value; empty means 1. Targets for a fight alone at the same level: minion 2–4 s, trash 7–10 s, dungeon 10–15 s, veteran 16–23 s, elite 30–45 s. Bosses are made for groups.</Text>
                    <Select label="Default rank" description="Used by mobs without a rank." data={rankIds} value={rankIds.includes(String(data.defaultRank)) ? String(data.defaultRank) : null} clearable disabled={disabled}
                      onChange={(value) => setIn(['defaultRank'], value || undefined)} />
                    <Table>
                      <Table.Thead>
                        <Table.Tr>
                          <Table.Th>Rank</Table.Th>
                          {CURVE_ATTRIBUTES.map((attribute) => <Table.Th key={attribute}>{attribute}</Table.Th>)}
                          <Table.Th>Fight alone</Table.Th>
                          <Table.Th>One hit</Table.Th>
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
                            <Table.Td><Text size="sm">{range(strength(rank).seconds)} s</Text></Table.Td>
                            <Table.Td><Text size="sm">{range(strength(rank).hit)} %</Text></Table.Td>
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
                    <Text size="xs" c="dimmed">For players of level 5 to 20 with the usual equipment, without special attacks of the mob. A hit is in percent of their health, after resistance.</Text>
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Group justify="space-between">
                      <Text fw={700}>Rank preview</Text>
                      <Select size="xs" aria-label="Stat to preview" allowDeselect={false} data={Object.keys(curves).map((attribute) => ({ value: attribute, label: attributeLabel(attribute) }))} value={previewAttribute} onChange={(value) => value && setPreviewAttribute(value)} />
                    </Group>
                    {previewCurve && rankIds.length > 0
                      ? <CurveComparison name={attributeLabel(previewAttribute)} curve={previewCurve} series={rankIds.map((rank) => ({ label: rank, multiplier: multiplier(rank, previewAttribute) }))} />
                      : <Text size="sm" c="dimmed">Add a rank and a valid curve to compare them.</Text>}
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
  if (!curves) hints.push('Expected an attributeCurves section.');
  hints.push(...curveProblems(curves));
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

function range(values: number[]) {
  if (!values.every(Number.isFinite)) return '—';
  const low = Math.round(Math.min(...values)), high = Math.round(Math.max(...values));
  return low === high ? String(low) : `${low}–${high}`;
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
