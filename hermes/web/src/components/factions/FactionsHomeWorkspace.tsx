import { useMemo, useState } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Group, MultiSelect, NumberInput, Paper, ScrollArea, Select, SimpleGrid, Stack, Switch, Table, Tabs, TagsInput, Text, Title, TextInput, Textarea } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;

const JOBS = ['weaponsmith', 'armorsmith', 'goldsmith', 'alchemist', 'cook', 'craftsman'];

const SETTINGS: Array<{ path: [string, string]; label: string; description: string; fallback: number; min: number; max: number; step?: number }> = [
  { path: ['hearth', 'restSeconds'], label: 'Seconds to rest', description: 'How long players stand still by the fire', fallback: 12, min: 2, max: 120 },
  { path: ['hearth', 'radius'], label: 'Distance to the fire', description: 'In blocks', fallback: 5, min: 1, max: 8 },
  { path: ['hearth', 'furnishingRadius'], label: 'Distance to furnishings', description: 'In blocks, counted from the fire', fallback: 10, min: 1, max: 16 },
  { path: ['rested', 'baseMinutes'], label: 'Minutes rested', description: 'In an inn or an unfurnished home', fallback: 30, min: 1, max: 240 },
  { path: ['rested', 'maxMinutes'], label: 'Minutes at most', description: 'Limit for furnishings; residents can add to it', fallback: 60, min: 1, max: 240 },
  { path: ['rested', 'minutesPerFurnishing'], label: 'Minutes for each furnishing', description: 'For every different kind at home', fallback: 3, min: 0, max: 60 },
  { path: ['rested', 'recovery'], label: 'Endurance recovery', description: 'Factor outside combat, 1.5 = 50 % faster', fallback: 1.5, min: 1, max: 3, step: 0.1 },
  { path: ['rested', 'minutesPerCompanion'], label: 'Minutes for each companion', description: 'For everyone else resting at the same fire', fallback: 5, min: 0, max: 60 },
  { path: ['rested', 'maxCompanions'], label: 'Companions at most', description: 'More than this do not count', fallback: 4, min: 0, max: 20 },
  { path: ['rested', 'experiencePerMinute'], label: 'Boosted experience per minute', description: '10 = a 30 minute rest boosts the next 300 experience', fallback: 10, min: 0, max: 1000, step: 1 },
  { path: ['rested', 'experienceBonus'], label: 'Experience bonus', description: 'On the boosted amount, 0.5 = 50 % more', fallback: 0.5, min: 0, max: 2, step: 0.05 },
  { path: ['rested', 'digSpeed'], label: 'Dig speed', description: '0.15 = blocks break 15 % faster', fallback: 0.15, min: 0, max: 1, step: 0.05 },
];

const SWITCHES: Array<{ path: [string, string]; label: string }> = [
  { path: ['hearth', 'refillHunger'], label: 'Fires refill hunger while resting' },
  { path: ['rested', 'noHunger'], label: 'The rested do not get hungry' },
];

const PERKS = [
  { key: 'minutes', label: 'Extra minutes rested', fallback: 0, min: 0, max: 120, step: 5 },
  { key: 'gallop', label: 'Horse gallop (factor)', fallback: 1, min: 1, max: 5, step: 0.1 },
  { key: 'professionXp', label: 'Extra profession experience (0.1 = 10 %)', fallback: 0, min: 0, max: 1, step: 0.05 },
  { key: 'craftingTimeSaved', label: 'Crafting time saved (0.25 = 25 %)', fallback: 0, min: 0, max: 0.9, step: 0.05 },
];

/** Editor for plugins/Factions/home/home.yml: resting, furnishings and residents. Mirrors HomeConfig.validate. */
export function FactionsHomeWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const furnishings = section(data.furnishings);
  const residents = section(data.residents);
  const residentIds = Object.keys(residents);
  const [selected, setSelected] = useState<string | null>(null);
  const [newResident, setNewResident] = useState('');
  const [newFurnishing, setNewFurnishing] = useState('');
  const current = selected && selected in residents ? selected : residentIds[0] ?? null;
  const resident = current ? section(residents[current]) : {};
  const hints = validate(data);

  const edit = (fn: (doc: ReturnType<typeof parseDocument>) => void) => {
    const doc = parseDocument(yaml || '{}');
    fn(doc);
    onYamlChange(doc.toString());
  };
  const setIn = (path: string[], value: unknown) => edit((doc) => doc.setIn(path, doc.createNode(value)));
  const deleteIn = (path: string[]) => edit((doc) => doc.deleteIn(path));
  const cleanId = (id: string) => id.trim().toLowerCase().replace(/[^a-z0-9_]/g, '_');

  const addResident = () => {
    const id = cleanId(newResident);
    if (!id || id in residents) return;
    setIn(['residents', id], { name: newResident.trim(), trade: { en: '', de: '' }, greeting: { en: '', de: '' }, skin: '', perk: { minutes: 10 }, gift: { item: '', amount: 0, name: { en: '', de: '' } } });
    setSelected(id);
    setNewResident('');
  };
  const addFurnishing = () => {
    const id = cleanId(newFurnishing);
    if (!id || id in furnishings) return;
    setIn(['furnishings', id], { name: { en: newFurnishing.trim(), de: newFurnishing.trim() }, blocks: [] });
    setNewFurnishing('');
  };

  const residentText = (label: string, path: string[]) => {
    const value = path.reduce<any>((at, key) => at?.[key], resident);
    return <TextInput label={label} value={String(value ?? '')} disabled={disabled} onChange={(event) => setIn(['residents', current!, ...path], event.currentTarget.value)} />;
  };

  return (
    <ScrollArea h="calc(100vh - 54px)">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'home.yml'}</Title>
            <Text c="dimmed" size="sm">Hearth &amp; residents</Text>
          </Box>
          <Group gap="xs">
            <Badge variant="outline">Factions</Badge>
            <Badge color={hints.length === 0 ? 'green' : 'red'} variant="light">{hints.length === 0 ? 'valid' : `${hints.length} problems`}</Badge>
          </Group>
        </Group>
        {parsed.error && <Paper p="md" withBorder><Text c="red" fw={700}>YAML could not be parsed.</Text><Text size="sm">{parsed.error}</Text></Paper>}
        {!parsed.error && (
          <Tabs defaultValue="residents" className="centerTabs">
            <Tabs.List>
              <Tabs.Tab value="residents">Residents</Tabs.Tab>
              <Tabs.Tab value="rest">Rest &amp; furnishings</Tabs.Tab>
              <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
            </Tabs.List>
            {hints.length > 0 && <Alert mt="md" color="red" variant="light" title="Problems">{hints.map((hint) => <Text key={hint} size="sm">{hint}</Text>)}</Alert>}
            <Tabs.Panel value="residents" pt="md">
              <Stack gap="md">
                <Text size="sm" c="dimmed">Quests rescue residents with the action rescue_resident. Rescued residents help with resting in the inns and can be invited into a town, where they help everyone who lives there. One resident helps with each rest. Place them in inns in the game with /hearthadmin.</Text>
                <Group align="flex-end">
                  <Select label="Resident" data={residentIds.map((id) => ({ value: id, label: `${residents[id]?.name ?? id} (${id})` }))} value={current} onChange={setSelected} maw={300} />
                  <TextInput label="New resident" value={newResident} disabled={disabled} onChange={(event) => setNewResident(event.currentTarget.value)} maw={200} />
                  <Button variant="light" disabled={disabled || !newResident.trim()} onClick={addResident}>Add</Button>
                  {current && <Button color="red" variant="subtle" disabled={disabled} onClick={() => { deleteIn(['residents', current]); setSelected(null); }}>Delete {current}</Button>}
                </Group>
                {current && (
                  <Paper key={current} p="md" withBorder className="slotBox">
                    <Stack gap="sm">
                      <SimpleGrid cols={{ base: 1, md: 3 }}>
                        {residentText('Name', ['name'])}
                        {residentText('Trade (English)', ['trade', 'en'])}
                        {residentText('Trade (German)', ['trade', 'de'])}
                      </SimpleGrid>
                      <SimpleGrid cols={{ base: 1, md: 2 }}>
                        {(['en', 'de'] as const).map((language) => (
                          <Textarea key={language} label={language === 'en' ? 'Greeting (English)' : 'Greeting (German)'} autosize minRows={2} disabled={disabled}
                            value={String(resident.greeting?.[language] ?? '')} onChange={(event) => setIn(['residents', current, 'greeting', language], event.currentTarget.value)} />
                        ))}
                      </SimpleGrid>
                      <TextInput label="Skin" description="The ID at the end of a textures.minecraft.net address" value={String(resident.skin ?? '')} disabled={disabled}
                        onChange={(event) => setIn(['residents', current, 'skin'], event.currentTarget.value.trim().replace(/^.*\/texture\//, ''))} />
                      <Text fw={700}>Help with resting</Text>
                      <SimpleGrid cols={{ base: 1, md: 2 }}>
                        {PERKS.map((perk) => (
                          <NumberInput key={perk.key} label={perk.label} value={Number(resident.perk?.[perk.key] ?? perk.fallback)} min={perk.min} max={perk.max} step={perk.step} decimalScale={2} disabled={disabled}
                            onChange={(value) => setIn(['residents', current, 'perk', perk.key], Number(value || perk.fallback))} />
                        ))}
                      </SimpleGrid>
                      <MultiSelect label="Professions" description="For profession experience and crafting time. Empty means all." data={JOBS} value={strings(resident.perk?.jobs)} disabled={disabled}
                        onChange={(value) => setIn(['residents', current, 'perk', 'jobs'], value)} />
                      <Text fw={700}>Needed to move into a town</Text>
                      <SimpleGrid cols={{ base: 1, md: 4 }}>
                        {residentText('Item ID', ['gift', 'item'])}
                        <NumberInput label="Amount (0 = nothing)" value={Number(resident.gift?.amount ?? 0)} min={0} max={2304} disabled={disabled} onChange={(value) => setIn(['residents', current, 'gift', 'amount'], Math.floor(Number(value || 0)))} />
                        {residentText('Item name, plural (English)', ['gift', 'name', 'en'])}
                        {residentText('Item name, plural (German)', ['gift', 'name', 'de'])}
                      </SimpleGrid>
                    </Stack>
                  </Paper>
                )}
              </Stack>
            </Tabs.Panel>
            <Tabs.Panel value="rest" pt="md">
              <Stack gap="md">
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Switch label="Resting enabled" checked={data.enabled !== false} disabled={disabled} onChange={(event) => setIn(['enabled'], event.currentTarget.checked)} />
                    {SWITCHES.map(({ path, label }) => (
                      <Switch key={path.join('.')} label={label} checked={data[path[0]]?.[path[1]] !== false} disabled={disabled} onChange={(event) => setIn(path, event.currentTarget.checked)} />
                    ))}
                    <Text size="sm" c="dimmed">A rest boosts part of the experience earned next, in combat, quests and professions. It does not run out with time, and only new rest time adds to it. Nothing here applies while a war is fought.</Text>
                    <SimpleGrid cols={{ base: 1, sm: 2, md: 4 }}>
                      {SETTINGS.map(({ path, label, description, fallback, min, max, step }) => (
                        <NumberInput key={path.join('.')} label={label} description={description} value={Number(data[path[0]]?.[path[1]] ?? fallback)} min={min} max={max} step={step ?? 1} decimalScale={step ? 2 : 0} disabled={disabled}
                          onChange={(value) => setIn(path, Number(value === '' ? fallback : value))} />
                      ))}
                    </SimpleGrid>
                  </Stack>
                </Paper>
                <Text size="sm" c="dimmed">Every kind of furnishing around a fire at home counts once. Use * for any text, so *_bed covers beds of every colour.</Text>
                <Table withTableBorder>
                  <Table.Thead><Table.Tr><Table.Th>ID</Table.Th><Table.Th>Name (English)</Table.Th><Table.Th>Name (German)</Table.Th><Table.Th>Blocks</Table.Th><Table.Th /></Table.Tr></Table.Thead>
                  <Table.Tbody>
                    {Object.entries(furnishings).map(([id, entry]) => (
                      <Table.Tr key={id}>
                        <Table.Td>{id}</Table.Td>
                        {['en', 'de'].map((language) => (
                          <Table.Td key={language}><TextInput aria-label={`Name ${language}`} value={String(entry?.name?.[language] ?? '')} disabled={disabled} onChange={(event) => setIn(['furnishings', id, 'name', language], event.currentTarget.value)} /></Table.Td>
                        ))}
                        <Table.Td><TagsInput aria-label="Blocks" value={strings(entry?.blocks)} disabled={disabled} onChange={(value) => setIn(['furnishings', id, 'blocks'], value.map((block) => block.trim().toLowerCase()))} /></Table.Td>
                        <Table.Td><ActionIcon color="red" variant="subtle" disabled={disabled} onClick={() => deleteIn(['furnishings', id])} aria-label="Remove">✕</ActionIcon></Table.Td>
                      </Table.Tr>
                    ))}
                  </Table.Tbody>
                </Table>
                <Group align="flex-end">
                  <TextInput label="New furnishing" value={newFurnishing} disabled={disabled} onChange={(event) => setNewFurnishing(event.currentTarget.value)} maw={240} />
                  <Button variant="light" disabled={disabled || !newFurnishing.trim()} onClick={addFurnishing}>Add</Button>
                </Group>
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

function section(value: unknown): Data {
  return value && typeof value === 'object' && !Array.isArray(value) ? value as Data : {};
}

function strings(value: unknown): string[] {
  return Array.isArray(value) ? value.map(String) : [];
}

function validate(data: Data): string[] {
  const problems: string[] = [];
  const range = (path: string, value: unknown, fallback: number, min: number, max: number) => {
    const number = value ?? fallback;
    if (typeof number !== 'number' || !(number >= min && number <= max)) problems.push(`${path} must be a number from ${min} to ${max}.`);
  };
  SETTINGS.forEach(({ path, fallback, min, max }) => range(path.join('.'), data[path[0]]?.[path[1]], fallback, min, max));
  SWITCHES.forEach(({ path }) => {
    const value = data[path[0]]?.[path[1]];
    if (value !== undefined && typeof value !== 'boolean') problems.push(`${path.join('.')} must be true or false.`);
  });
  if (Number(data.rested?.maxMinutes ?? 60) < Number(data.rested?.baseMinutes ?? 30)) problems.push('rested.maxMinutes must not be shorter than rested.baseMinutes.');
  for (const [id, entry] of Object.entries<any>(section(data.furnishings))) {
    if (!String(entry?.name?.en ?? '').trim()) problems.push(`furnishings.${id}.name.en is missing.`);
    if (strings(entry?.blocks).length === 0) problems.push(`furnishings.${id} needs at least one block.`);
  }
  for (const [id, entry] of Object.entries<any>(section(data.residents))) {
    const path = `residents.${id}`;
    if (!String(entry?.name ?? '').trim()) problems.push(`${path}.name is missing.`);
    if (!String(entry?.trade?.en ?? '').trim()) problems.push(`${path}.trade.en is missing.`);
    if (!String(entry?.greeting?.en ?? '').trim()) problems.push(`${path}.greeting.en is missing.`);
    if (entry?.skin && !/^[0-9a-f]{32,64}$/.test(String(entry.skin))) problems.push(`${path}.skin must be the ID at the end of a textures.minecraft.net address.`);
    PERKS.forEach((perk) => range(`${path}.perk.${perk.key}`, entry?.perk?.[perk.key], perk.fallback, perk.min, perk.max));
    if (PERKS.every((perk) => Number(entry?.perk?.[perk.key] ?? perk.fallback) <= perk.fallback)) problems.push(`${path}.perk does nothing: set at least one value.`);
    strings(entry?.perk?.jobs).filter((job) => !JOBS.includes(job)).forEach((job) => problems.push(`${path}.perk.jobs: unknown profession ${job}.`));
    range(`${path}.gift.amount`, entry?.gift?.amount, 0, 0, 2304);
    if (Number(entry?.gift?.amount ?? 0) > 0) {
      if (!/^[a-z0-9_.-]+:[a-z0-9_./-]+$/.test(String(entry.gift.item ?? ''))) problems.push(`${path}.gift.item must be an item ID such as erethon:steel_ingot.`);
      if (!String(entry.gift.name?.en ?? '').trim()) problems.push(`${path}.gift.name.en is missing.`);
    }
  }
  return problems;
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: section(parsed) };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
