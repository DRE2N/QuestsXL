import { useMemo, useState } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Group, NumberInput, Paper, ScrollArea, Select, SimpleGrid, Stack, Switch, Table, Tabs, Text, TextInput } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;

const RESOURCES = ['GRAIN', 'FRUIT', 'VEGETABLES', 'FISH', 'COWS', 'PIGS', 'SHEEP', 'CHICKENS', 'BREAD', 'MEAT', 'CHEESE', 'BEER', 'WINE',
  'IRON', 'COPPER', 'WAX', 'BARRELS', 'GOLD', 'COAL', 'STONE', 'WOOD', 'TOOLS', 'CLOTH', 'LEATHER', 'SILK', 'SPICES', 'SALT', 'JEWELRY',
  'FURNITURE', 'BRICKS', 'GLASS', 'BOOKS', 'PAPER', 'INK', 'CANDLES', 'MITHRIL', 'HORSES', 'SIEGE_EQUIPMENT', 'WEAPONS', 'ARMOR'];

const ATTRIBUTES: Record<string, string> = {
  tax_income: 'Tax income',
  production_rate: 'All production',
  upkeep_rate: 'Territory upkeep',
  unrest_multiplier: 'Unrest gain',
  unrest_decay_modifier: 'Unrest decay',
  max_players: 'Member limit',
  tax_rate: 'Region tax',
};

/**
 * Editor for plugins/Factions/war/charters.yml: the specialisations a town can pick, with their production and
 * attribute bonuses. Mirrors TownCharters.validate.
 */
export function FactionsChartersWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const charters: Data = data.charters && typeof data.charters === 'object' ? data.charters : {};
  const ids = Object.keys(charters);
  const [selected, setSelected] = useState<string | null>(null);
  const current = selected && selected in charters ? selected : ids[0] ?? null;
  const entry: Data = current && charters[current] && typeof charters[current] === 'object' ? charters[current] : {};
  const production: Data = entry.production && typeof entry.production === 'object' ? entry.production : {};
  const attributes: Data = entry.attributes && typeof entry.attributes === 'object' ? entry.attributes : {};
  const hints = validate(data);
  const [newId, setNewId] = useState('');

  const edit = (fn: (doc: ReturnType<typeof parseDocument>) => void) => {
    const doc = parseDocument(yaml || '{}');
    fn(doc);
    onYamlChange(doc.toString());
  };
  const setIn = (path: Array<string>, value: unknown) => edit((doc) => doc.setIn(path, doc.createNode(value)));
  const deleteIn = (path: Array<string>) => edit((doc) => doc.deleteIn(path));
  const renameKey = (section: string, from: string, to: string, existing: Data) => {
    if (!current || !to || to === from || to in existing) return;
    edit((doc) => {
      const value = existing[from];
      doc.deleteIn(['charters', current, section, from]);
      doc.setIn(['charters', current, section, to], doc.createNode(value));
    });
  };
  const addCharter = () => {
    const id = newId.trim().toLowerCase().replace(/[^a-z0-9_]/g, '_');
    if (!id || id in charters) return;
    setIn(['charters', id], { name: { en: id, de: id }, description: { en: '', de: '' }, icon: 'PAPER', production: {} });
    setSelected(id);
    setNewId('');
  };
  const unusedResources = RESOURCES.filter((resource) => !(resource in production));
  const unusedAttributes = Object.keys(ATTRIBUTES).filter((attribute) => !(attribute in attributes));

  return (
    <ScrollArea h="calc(100vh - 54px)">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Text fw={700} size="lg">{selectedPath || 'charters.yml'}</Text>
            <Text c="dimmed" size="sm">Town charters</Text>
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
                    <Text size="sm" c="dimmed">Each town picks one charter. Leaders and officers choose it in the town economy dialog (or /f economy charter). Production bonuses add to the town's output of those resources (0.25 = +25 %); attribute bonuses add to the town attribute.</Text>
                    <Group>
                      <Switch label="Charters enabled" checked={data.enabled !== false} disabled={disabled} onChange={(event) => setIn(['enabled'], event.currentTarget.checked)} />
                      <NumberInput label="Days before a town may change again" value={Number(data.cooldownDays ?? 7)} min={0} max={365} disabled={disabled} onChange={(value) => setIn(['cooldownDays'], Math.floor(Number(value || 0)))} maw={260} />
                    </Group>
                  </Stack>
                </Paper>
                <Group align="flex-end">
                  <Select label="Charter" data={ids} value={current} onChange={setSelected} maw={260} />
                  <TextInput label="New charter id" value={newId} disabled={disabled} onChange={(event) => setNewId(event.currentTarget.value)} maw={200} />
                  <Button variant="light" disabled={disabled || !newId.trim()} onClick={addCharter}>Add</Button>
                  {current && <Button color="red" variant="subtle" disabled={disabled} onClick={() => { deleteIn(['charters', current]); setSelected(null); }}>Delete {current}</Button>}
                </Group>
                {current && (
                  <Paper p="md" withBorder className="slotBox">
                    <Stack gap="sm">
                      <SimpleGrid cols={{ base: 1, md: 3 }}>
                        <TextInput label="Name (English)" value={String(entry.name?.en ?? '')} disabled={disabled} onChange={(event) => setIn(['charters', current, 'name', 'en'], event.currentTarget.value)} />
                        <TextInput label="Name (German)" value={String(entry.name?.de ?? '')} disabled={disabled} onChange={(event) => setIn(['charters', current, 'name', 'de'], event.currentTarget.value)} />
                        <TextInput label="Icon (Minecraft material)" value={String(entry.icon ?? 'PAPER')} disabled={disabled} onChange={(event) => setIn(['charters', current, 'icon'], event.currentTarget.value.toUpperCase())} />
                        <TextInput label="Description (English)" value={String(entry.description?.en ?? '')} disabled={disabled} onChange={(event) => setIn(['charters', current, 'description', 'en'], event.currentTarget.value)} />
                        <TextInput label="Description (German)" value={String(entry.description?.de ?? '')} disabled={disabled} onChange={(event) => setIn(['charters', current, 'description', 'de'], event.currentTarget.value)} />
                      </SimpleGrid>
                      <Text fw={700}>Production bonuses</Text>
                      <Table withTableBorder>
                        <Table.Thead><Table.Tr><Table.Th>Resource</Table.Th><Table.Th>Bonus</Table.Th><Table.Th /></Table.Tr></Table.Thead>
                        <Table.Tbody>
                          {Object.keys(production).map((key) => (
                            <Table.Tr key={key}>
                              <Table.Td><Select data={[key, ...unusedResources]} value={key} searchable disabled={disabled} onChange={(value) => value && renameKey('production', key, value, production)} /></Table.Td>
                              <Table.Td><NumberInput value={Number(production[key] ?? 0)} min={-0.9} max={2} step={0.05} decimalScale={2} disabled={disabled} onChange={(value) => setIn(['charters', current, 'production', key], Number(value || 0))} /></Table.Td>
                              <Table.Td><ActionIcon color="red" variant="subtle" disabled={disabled} onClick={() => deleteIn(['charters', current, 'production', key])} aria-label="Remove">✕</ActionIcon></Table.Td>
                            </Table.Tr>
                          ))}
                        </Table.Tbody>
                      </Table>
                      <Group><Button variant="light" size="xs" disabled={disabled || unusedResources.length === 0} onClick={() => setIn(['charters', current, 'production', unusedResources[0]], 0.25)}>Add resource</Button></Group>
                      <Text fw={700}>Attribute bonuses</Text>
                      <Table withTableBorder>
                        <Table.Thead><Table.Tr><Table.Th>Attribute</Table.Th><Table.Th>Bonus</Table.Th><Table.Th /></Table.Tr></Table.Thead>
                        <Table.Tbody>
                          {Object.keys(attributes).map((key) => (
                            <Table.Tr key={key}>
                              <Table.Td><Select data={[key, ...unusedAttributes].map((value) => ({ value, label: ATTRIBUTES[value] ? `${ATTRIBUTES[value]} (${value})` : value }))} value={key} disabled={disabled} onChange={(value) => value && renameKey('attributes', key, value, attributes)} /></Table.Td>
                              <Table.Td><NumberInput value={Number(attributes[key] ?? 0)} step={0.05} decimalScale={2} disabled={disabled} onChange={(value) => setIn(['charters', current, 'attributes', key], Number(value || 0))} /></Table.Td>
                              <Table.Td><ActionIcon color="red" variant="subtle" disabled={disabled} onClick={() => deleteIn(['charters', current, 'attributes', key])} aria-label="Remove">✕</ActionIcon></Table.Td>
                            </Table.Tr>
                          ))}
                        </Table.Tbody>
                      </Table>
                      <Group><Button variant="light" size="xs" disabled={disabled || unusedAttributes.length === 0} onClick={() => setIn(['charters', current, 'attributes', unusedAttributes[0]], 0.1)}>Add attribute</Button></Group>
                    </Stack>
                  </Paper>
                )}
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

function validate(data: Data): string[] {
  const problems: string[] = [];
  if (Number(data.cooldownDays ?? 7) < 0) problems.push('cooldownDays must not be negative.');
  const charters = data.charters;
  if (!charters || typeof charters !== 'object') {
    problems.push("Missing 'charters' section.");
    return problems;
  }
  for (const [id, entry] of Object.entries<any>(charters)) {
    if (!entry || typeof entry !== 'object') {
      problems.push(`charters.${id} must be a section.`);
      continue;
    }
    if (!String(entry.name?.en ?? '').trim()) problems.push(`charters.${id}.name.en is missing.`);
    const icon = String(entry.icon ?? 'PAPER').trim().toUpperCase().replace(/^MINECRAFT:/, '');
    if (!/^[A-Z0-9_]+$/.test(icon)) problems.push(`charters.${id}.icon: unknown material ${entry.icon}`);
    for (const [key, value] of Object.entries<any>(entry.production ?? {})) {
      if (!RESOURCES.includes(key.toUpperCase())) problems.push(`charters.${id}.production: unknown resource ${key}`);
      const amount = Number(value);
      if (!(amount >= -0.9 && amount <= 2)) problems.push(`charters.${id}.production.${key} should be between -0.9 and 2.`);
    }
    for (const key of Object.keys(entry.attributes ?? {})) {
      if (!(key in ATTRIBUTES)) problems.push(`charters.${id}.attributes: unknown attribute ${key} (allowed: ${Object.keys(ATTRIBUTES).join(', ')})`);
    }
  }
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
