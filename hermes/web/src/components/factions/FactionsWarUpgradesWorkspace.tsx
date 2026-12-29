import { useMemo } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Group, MultiSelect, NumberInput, Paper, ScrollArea, Select, SimpleGrid, Stack, Tabs, Text, Title } from '@mantine/core';
import { IconPlus, IconTrash } from '@tabler/icons-react';
import { parseDocument } from 'yaml';
import type { AssetCatalog } from '../../api/types';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;
type CostRow = { key: string; amount: number };

const TIERS = ['CAMP', 'TOWER', 'CASTLE', 'FORTRESS', 'CAPITAL'];
const UPGRADES: Array<{ id: string; label: string; help: string }> = [
  { id: 'POINT_VALUE', label: 'Point value', help: 'More war score per tick while held.' },
  { id: 'CRYSTAL_CAPACITY', label: 'Crystal capacity', help: 'Crystals last 20% longer per level.' },
  { id: 'CRYSTAL_RECHARGE', label: 'Crystal recharge', help: 'A charge restores 20% more energy per level.' },
  { id: 'GATE_STRENGTH', label: 'Gate strength', help: 'Gates last 20% longer per level.' },
  { id: 'REPAIR_RATE', label: 'Repair rate', help: 'Gates and walls repair 50% faster per level.' },
  { id: 'OBJECTIVE_GUARDS', label: 'Objective guards', help: 'Two more guards at the capture circle per level.' },
  { id: 'WAYPOINT', label: 'Waypoint', help: 'Alliance members can teleport here. Castles, anchor fortresses and Theanor only.' }
];
const HERONE = 'herone';
const SUPPLIES = 'supplies';
const MAX_LEVELS = 10;

/**
 * Editor for plugins/Factions/war/upgrades.yml: front depot capacity, the food packed as supplies,
 * and the cost of each war objective upgrade level. Mirrors WarUpgradeConfig.validate.
 */
export function FactionsWarUpgradesWorkspace({ selectedPath, yaml, assets, disabled, onYamlChange }: { selectedPath: string; yaml: string; assets: AssetCatalog; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const resources = (assets.factionsResources || []).map((resource) => ({ value: resource.id.toLowerCase(), label: resource.label || resource.id }));
  const costKeys = [{ value: SUPPLIES, label: 'Supplies (packed food)' }, { value: HERONE, label: 'Herone (town treasury)' }, ...resources];
  const hints = validate(data, resources.map((resource) => resource.value));

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: Array<string | number>, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    if (value === undefined) doc.deleteIn(path);
    else doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };

  const capacity = asRecord(data.depotCapacity);
  const rations = Array.isArray(data.supplyRations) ? data.supplyRations.map((value: unknown) => String(value).toLowerCase()) : [];
  const maxCapacity = Math.max(0, ...TIERS.map((tier) => Number(capacity[tier] ?? 0)).filter(Number.isFinite));

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'upgrades.yml'}</Title>
            <Text c="dimmed" size="sm">Front depots, supplies and objective upgrade costs (/f objective upgrade, /f objective supply)</Text>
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
                    <Text fw={700}>Front depot capacity</Text>
                    <Text size="sm" c="dimmed">How much of each good (and of supplies) an objective's depot can hold. Caravans that arrive at a full depot lose the extra cargo.</Text>
                    <SimpleGrid cols={4}>
                      {TIERS.map((tier) => (
                        <NumberInput key={tier} label={tier} value={Number(capacity[tier] ?? 0)} min={0} max={1000000} disabled={disabled}
                          onChange={(value) => setIn(['depotCapacity', tier], Math.max(0, Math.floor(Number(value || 0))))} />
                      ))}
                    </SimpleGrid>
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Supply rations</Text>
                    <MultiSelect description="Town storage food that officers can pack as supplies. The most-stocked ration is packed first; 1 food = 1 supply." data={resources} value={rations} searchable clearable disabled={disabled}
                      onChange={(value) => setIn(['supplyRations'], value)} />
                  </Stack>
                </Paper>
                {UPGRADES.map((upgrade) => (
                  <UpgradeCard key={upgrade.id} upgrade={upgrade} levels={levelRows(data, upgrade.id)} costKeys={costKeys} maxCapacity={maxCapacity} disabled={disabled}
                    onChange={(levels) => setIn(['upgrades', upgrade.id, 'levels'], serializeLevels(levels))} />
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

function UpgradeCard({ upgrade, levels, costKeys, maxCapacity, disabled, onChange }: {
  upgrade: { id: string; label: string; help: string };
  levels: CostRow[][];
  costKeys: Array<{ value: string; label: string }>;
  maxCapacity: number;
  disabled: boolean;
  onChange: (levels: CostRow[][]) => void;
}) {
  const updateLevel = (index: number, rows: CostRow[]) => onChange(levels.map((level, i) => (i === index ? rows : level)));
  return (
    <Paper p="md" withBorder className="slotBox">
      <Stack gap="sm">
        <Group justify="space-between">
          <Box>
            <Text fw={700}>{upgrade.label} <Text span c="dimmed" size="sm">({upgrade.id})</Text></Text>
            <Text size="sm" c="dimmed">{upgrade.help}</Text>
          </Box>
          <Badge variant="light">{levels.length} {levels.length === 1 ? 'level' : 'levels'}</Badge>
        </Group>
        {levels.length === 0 && <Text size="sm" c="dimmed">Not configured: Factions uses its built-in costs.</Text>}
        {levels.map((rows, index) => (
          <Paper key={index} p="sm" withBorder>
            <Stack gap="xs">
              <Group justify="space-between">
                <Text fw={600} size="sm">Level {index + 1}{rows.length === 0 ? ' (free)' : ''}</Text>
                <Group gap="xs">
                  <Button size="xs" variant="subtle" leftSection={<IconPlus size={14} />} disabled={disabled}
                    onClick={() => updateLevel(index, [...rows, { key: costKeys.find((key) => !rows.some((row) => row.key === key.value))?.value || HERONE, amount: 1 }])}>Cost</Button>
                  {index === levels.length - 1 && (
                    <ActionIcon variant="subtle" color="red" disabled={disabled} aria-label="Remove level" onClick={() => onChange(levels.slice(0, -1))}><IconTrash size={16} /></ActionIcon>
                  )}
                </Group>
              </Group>
              {rows.map((row, rowIndex) => (
                <Group key={rowIndex} align="end" grow>
                  <Select data={costKeys} value={row.key} searchable disabled={disabled}
                    error={row.key !== HERONE && maxCapacity > 0 && row.amount > maxCapacity ? `No depot holds more than ${maxCapacity}` : undefined}
                    onChange={(value) => value && updateLevel(index, rows.map((r, i) => (i === rowIndex ? { ...r, key: value } : r)))} />
                  <NumberInput value={row.amount} min={0} max={10000000} disabled={disabled}
                    onChange={(value) => updateLevel(index, rows.map((r, i) => (i === rowIndex ? { ...r, amount: Math.max(0, Math.floor(Number(value || 0))) } : r)))} />
                  <Box style={{ flex: '0 0 auto', maxWidth: 36 }}>
                    <ActionIcon variant="subtle" color="red" disabled={disabled} aria-label="Remove cost" onClick={() => updateLevel(index, rows.filter((_, i) => i !== rowIndex))}><IconTrash size={16} /></ActionIcon>
                  </Box>
                </Group>
              ))}
            </Stack>
          </Paper>
        ))}
        {levels.length < MAX_LEVELS && (
          <Group>
            <Button size="xs" variant="light" leftSection={<IconPlus size={14} />} disabled={disabled}
              onClick={() => onChange([...levels, levels.length ? levels[levels.length - 1].map((row) => ({ ...row })) : [{ key: HERONE, amount: 100 }]])}>Add level</Button>
          </Group>
        )}
      </Stack>
    </Paper>
  );
}

function levelRows(data: Data, upgrade: string): CostRow[][] {
  const levels = asRecord(asRecord(asRecord(data.upgrades)[upgrade]).levels);
  return Object.keys(levels)
    .filter((key) => /^\d+$/.test(key))
    .sort((a, b) => Number(a) - Number(b))
    .map((key) => Object.entries(asRecord(levels[key])).map(([cost, amount]) => ({ key: cost.toLowerCase(), amount: Number(amount) })));
}

function serializeLevels(levels: CostRow[][]) {
  const result: Record<string, Record<string, number>> = {};
  levels.forEach((rows, index) => {
    const costs: Record<string, number> = {};
    for (const row of rows) costs[row.key] = (costs[row.key] || 0) + row.amount;
    result[String(index + 1)] = costs;
  });
  return result;
}

function validate(data: Data, resources: string[]): string[] {
  const hints: string[] = [];
  const known = new Set(resources);
  const capacity = asRecord(data.depotCapacity);
  for (const key of Object.keys(capacity)) {
    if (!TIERS.includes(key.toUpperCase())) hints.push(`depotCapacity: unknown objective tier '${key}'.`);
  }
  let maxCapacity = 0;
  for (const tier of TIERS) {
    if (capacity[tier] === undefined && tier === 'CASTLE') continue;
    if (capacity[tier] === undefined) { hints.push(`depotCapacity: missing tier '${tier}'.`); continue; }
    const value = Number(capacity[tier]);
    if (!Number.isInteger(value) || value < 0) hints.push(`depotCapacity.${tier} must be a whole number of 0 or more.`);
    else maxCapacity = Math.max(maxCapacity, value);
  }
  if (data.supplyRations !== undefined && !Array.isArray(data.supplyRations)) hints.push('supplyRations must be a list of resources.');
  if (Array.isArray(data.supplyRations) && known.size > 0) {
    for (const ration of data.supplyRations) if (!known.has(String(ration).toLowerCase())) hints.push(`supplyRations: unknown resource '${ration}'.`);
  }
  const upgrades = asRecord(data.upgrades);
  for (const key of Object.keys(upgrades)) {
    if (!UPGRADES.some((upgrade) => upgrade.id === key.toUpperCase())) hints.push(`upgrades: unknown upgrade '${key}'.`);
  }
  for (const upgrade of UPGRADES) {
    const levels = asRecord(asRecord(upgrades[upgrade.id]).levels);
    const keys = Object.keys(levels);
    if (keys.length === 0 && upgrade.id === 'GATE_STRENGTH') continue;
    if (keys.length === 0) { hints.push(`upgrades: missing upgrade '${upgrade.id}' (the built-in costs are used).`); continue; }
    if (keys.length > MAX_LEVELS) hints.push(`${upgrade.id}: at most ${MAX_LEVELS} levels.`);
    const numbers = keys.map(Number).sort((a, b) => a - b);
    numbers.forEach((n, i) => { if (n !== i + 1) hints.push(`${upgrade.id}: levels must be numbered 1, 2, 3... without gaps (expected ${i + 1}).`); });
    for (const level of keys) {
      for (const [cost, amount] of Object.entries(asRecord(levels[level]))) {
        const id = cost.toLowerCase();
        if (id !== HERONE && id !== SUPPLIES && known.size > 0 && !known.has(id)) hints.push(`${upgrade.id} level ${level}: unknown cost '${cost}'.`);
        const value = Number(amount);
        if (!Number.isInteger(value) || value < 0) hints.push(`${upgrade.id} level ${level}: '${cost}' must be a whole number of 0 or more.`);
        else if (id !== HERONE && maxCapacity > 0 && value > maxCapacity) hints.push(`${upgrade.id} level ${level}: needs ${value} ${id}, but no depot holds more than ${maxCapacity}.`);
      }
    }
  }
  return Array.from(new Set(hints));
}

function asRecord(value: unknown): Record<string, any> {
  return value && typeof value === 'object' && !Array.isArray(value) ? value as Record<string, any> : {};
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: asRecord(parsed) };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
