import { useMemo, useState } from 'react';
import { Alert, Badge, Box, Button, Group, NavLink, NumberInput, Paper, ScrollArea, Select, SimpleGrid, Stack, Switch, Tabs, Text, TextInput, Textarea } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;

/** Mirrors de.erethon.factions.war.edict.EdictEffect. */
const EFFECTS: Record<string, { label: string; help: string; min: number; max: number; percent: boolean }> = {
  PRODUCTION: { label: 'Town production', help: 'Added to town production. 0.10 = +10%.', min: -0.5, max: 0.5, percent: true },
  REGION_TAX: { label: 'Region tax', help: 'Added to region tax. 0.10 = +10%. What non-emperor towns pay on top goes to the emperor’s treasury.', min: -0.5, max: 0.5, percent: true },
  UPGRADE_COST: { label: 'Front upgrade cost', help: 'Added to front upgrade costs. -0.10 = 10% cheaper.', min: -0.5, max: 0.5, percent: true },
  CAPTURE_SCORE: { label: 'Capture score', help: 'Added to capture war score. 0.10 = +10%.', min: -0.5, max: 0.5, percent: true },
  PORTAL_TOLL: { label: 'Portal toll', help: 'Herone paid to the emperor for every portal teleport.', min: 0, max: 1000, percent: false },
  COSMETIC: { label: 'Cosmetic', help: 'No mechanical effect. Value must be 0.', min: 0, max: 0, percent: false }
};
const TARGETS: Array<{ value: string; label: string }> = [
  { value: 'EMPEROR', label: 'The emperor' },
  { value: 'OTHERS', label: 'The other alliances' },
  { value: 'ALL', label: 'All alliances' }
];
const ID = /^[a-z0-9_]+$/;

/**
 * Editor for plugins/Factions/war/edicts.yml: the edict pool the season winner votes on. Mirrors EdictConfig.validate.
 */
export function FactionsEdictsWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const edicts: Data = data.edicts && typeof data.edicts === 'object' ? data.edicts : {};
  const ids = Object.keys(edicts);
  const [selected, setSelected] = useState<string | null>(null);
  const [newId, setNewId] = useState('');
  const current = selected && ids.includes(selected) ? selected : ids[0] ?? null;
  const hints = validate(data);

  // Edit through the YAML document so the comments in the file survive.
  const edit = (change: (doc: ReturnType<typeof parseDocument>) => void) => {
    const doc = parseDocument(yaml || '{}');
    change(doc);
    onYamlChange(doc.toString());
  };
  const setIn = (path: Array<string | number>, value: unknown) => edit((doc) => doc.setIn(path, doc.createNode(value)));
  const addEdict = () => {
    const id = newId.trim();
    if (!ID.test(id) || ids.includes(id)) return;
    setIn(['edicts', id], { name: { en: id, de: id }, description: { en: '', de: '' }, icon: 'PAPER', effect: 'PRODUCTION', target: 'ALL', value: 0.1 });
    setSelected(id);
    setNewId('');
  };
  const removeEdict = (id: string) => edit((doc) => doc.deleteIn(['edicts', id]));

  const edict: Data = current ? edicts[current] ?? {} : {};
  const effect = EFFECTS[String(edict.effect ?? '').toUpperCase()];
  const votable = ids.filter((id) => !edicts[id]?.always).length;

  return (
    <ScrollArea h="calc(100vh - 54px)">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Text fw={700} size="lg">{selectedPath || 'edicts.yml'}</Text>
            <Text c="dimmed" size="sm">The edicts the season winner votes on for its reign over Theanor</Text>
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
                <Alert variant="light" title="How edicts work">When a season ends, the winner rules Theanor for the next season. Its members vote in the war ledger (Edicts tab); the edicts with the most votes stay in force until the next season ends. Edicts marked “always” are enacted every reign without a vote.</Alert>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Reign</Text>
                    <SimpleGrid cols={{ base: 1, md: 3 }}>
                      <NumberInput label="Edicts per reign" description={`How many edicts the vote enacts (1-5). ${votable} votable edicts configured.`} value={Number(data.edictsPerReign ?? 2)} min={1} max={5} allowDecimal={false} disabled={disabled}
                        onChange={(value) => setIn(['edictsPerReign'], Math.floor(Number(value || 1)))} />
                      <NumberInput label="Vote duration (hours)" description="How long the vote stays open after the season ends (1-168)." value={Number(data.pollHours ?? 24)} min={1} max={168} allowDecimal={false} disabled={disabled}
                        onChange={(value) => setIn(['pollHours'], Math.floor(Number(value || 1)))} />
                      <NumberInput label="Revenge discount" description="Front upgrades are this much cheaper for everyone except the emperor. 0.15 = 15% (0-0.5)." value={Number(data.revenge?.upgradeDiscount ?? 0.15)} min={0} max={0.5} step={0.05} decimalScale={2} disabled={disabled}
                        onChange={(value) => setIn(['revenge', 'upgradeDiscount'], Math.round(Number(value || 0) * 100) / 100)} />
                    </SimpleGrid>
                  </Stack>
                </Paper>
                <Group align="flex-start" gap="md" wrap="nowrap">
                  <Paper p="sm" withBorder w={240} style={{ flexShrink: 0 }}>
                    <Stack gap={4}>
                      {ids.map((id) => (
                        <NavLink key={id} active={id === current} label={edicts[id]?.name?.en || id} description={id + (edicts[id]?.always ? ' · always' : '')} onClick={() => setSelected(id)} />
                      ))}
                      <TextInput mt="sm" size="xs" placeholder="new_edict_id" value={newId} disabled={disabled} error={newId && (!ID.test(newId) ? 'a-z, 0-9 and _ only' : ids.includes(newId) ? 'already exists' : undefined)}
                        onChange={(event) => setNewId(event.currentTarget.value)} />
                      <Button size="xs" variant="light" disabled={disabled || !ID.test(newId) || ids.includes(newId)} onClick={addEdict}>Add edict</Button>
                    </Stack>
                  </Paper>
                  {current && (
                    <Paper p="md" withBorder className="slotBox" style={{ flexGrow: 1 }}>
                      <Stack gap="sm">
                        <Group justify="space-between">
                          <Text fw={700}>{current}</Text>
                          <Button size="xs" color="red" variant="subtle" disabled={disabled} onClick={() => removeEdict(current)}>Remove</Button>
                        </Group>
                        <SimpleGrid cols={{ base: 1, md: 2 }}>
                          <TextInput label="Name (English)" value={String(edict.name?.en ?? '')} disabled={disabled} onChange={(event) => setIn(['edicts', current, 'name', 'en'], event.currentTarget.value)} />
                          <TextInput label="Name (German)" value={String(edict.name?.de ?? '')} disabled={disabled} onChange={(event) => setIn(['edicts', current, 'name', 'de'], event.currentTarget.value)} />
                          <Textarea label="Description (English)" autosize minRows={2} value={String(edict.description?.en ?? '')} disabled={disabled} onChange={(event) => setIn(['edicts', current, 'description', 'en'], event.currentTarget.value)} />
                          <Textarea label="Description (German)" autosize minRows={2} value={String(edict.description?.de ?? '')} disabled={disabled} onChange={(event) => setIn(['edicts', current, 'description', 'de'], event.currentTarget.value)} />
                        </SimpleGrid>
                        <SimpleGrid cols={{ base: 1, md: 3 }}>
                          <Select label="Effect" data={Object.entries(EFFECTS).map(([value, item]) => ({ value, label: item.label }))} value={String(edict.effect ?? '').toUpperCase() || null} disabled={disabled} allowDeselect={false}
                            onChange={(value) => value && edit((doc) => {
                              doc.setIn(['edicts', current, 'effect'], value);
                              const range = EFFECTS[value];
                              const old = Number(edict.value ?? 0);
                              doc.setIn(['edicts', current, 'value'], Math.min(range.max, Math.max(range.min, old)));
                            })} />
                          <Select label="Applies to" data={TARGETS} value={String(edict.target ?? 'ALL').toUpperCase()} disabled={disabled} allowDeselect={false}
                            onChange={(value) => value && setIn(['edicts', current, 'target'], value)} />
                          <TextInput label="Icon" description="Minecraft material, e.g. GOLD_INGOT" value={String(edict.icon ?? '')} disabled={disabled}
                            onChange={(event) => setIn(['edicts', current, 'icon'], event.currentTarget.value.toUpperCase())} />
                        </SimpleGrid>
                        <SimpleGrid cols={{ base: 1, md: 2 }}>
                          <NumberInput label="Value" description={effect ? `${effect.help} Range ${effect.min} to ${effect.max}.` : 'Choose an effect first.'} value={Number(edict.value ?? 0)}
                            min={effect?.min} max={effect?.max} step={effect?.percent ? 0.05 : 1} decimalScale={effect?.percent ? 2 : 0} disabled={disabled || effect?.max === 0}
                            onChange={(value) => setIn(['edicts', current, 'value'], effect?.percent ? Math.round(Number(value || 0) * 100) / 100 : Math.floor(Number(value || 0)))} />
                          <Switch mt="lg" label="Always in force (not voted on)" checked={!!edict.always} disabled={disabled}
                            onChange={(event) => setIn(['edicts', current, 'always'], event.currentTarget.checked)} />
                        </SimpleGrid>
                        {effect && <Text size="xs" c="dimmed">In game: {effect.label} {effect.percent ? `${Number(edict.value ?? 0) >= 0 ? '+' : ''}${Math.round(Number(edict.value ?? 0) * 100)}%` : Math.round(Number(edict.value ?? 0))} for {TARGETS.find((t) => t.value === String(edict.target ?? 'ALL').toUpperCase())?.label.toLowerCase() ?? '?'}</Text>}
                      </Stack>
                    </Paper>
                  )}
                </Group>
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
  const range = (key: string, raw: unknown, min: number, max: number, whole: boolean, fallback: number) => {
    const value = raw === undefined ? fallback : Number(raw);
    if (raw !== undefined && typeof raw !== 'number') hints.push(`${key} must be a number.`);
    else if (whole && !Number.isInteger(value)) hints.push(`${key} must be a whole number.`);
    else if (value < min || value > max) hints.push(`${key} must be between ${min} and ${max}.`);
    return value;
  };
  const perReign = range('edictsPerReign', data.edictsPerReign, 1, 5, true, 2);
  range('pollHours', data.pollHours, 1, 168, true, 24);
  range('revenge.upgradeDiscount', data.revenge?.upgradeDiscount, 0, 0.5, false, 0.15);
  const edicts: Data = data.edicts && typeof data.edicts === 'object' ? data.edicts : {};
  let votable = 0;
  for (const [id, edict] of Object.entries<Data>(edicts)) {
    const key = `edicts.${id}`;
    if (!ID.test(id)) hints.push(`${key}: id may only contain lowercase letters, digits and underscores.`);
    if (!edict || typeof edict !== 'object') { hints.push(`${key} must be a section.`); continue; }
    if (!String(edict.name?.en ?? '').trim()) hints.push(`${key}.name.en is required.`);
    if (!String(edict.description?.en ?? '').trim()) hints.push(`${key}.description.en is required.`);
    if (edict.icon !== undefined && !/^[A-Z0-9_]+$/.test(String(edict.icon))) hints.push(`${key}.icon must be a Minecraft material name.`);
    const effect = EFFECTS[String(edict.effect ?? '').toUpperCase()];
    if (!effect) hints.push(`${key}.effect must be one of ${Object.keys(EFFECTS).join(', ')}.`);
    else range(`${key}.value`, edict.value, effect.min, effect.max, false, 0);
    if (edict.target !== undefined && !TARGETS.some((t) => t.value === String(edict.target).toUpperCase())) hints.push(`${key}.target must be EMPEROR, OTHERS or ALL.`);
    if (!edict.always) votable++;
  }
  if (votable < perReign) hints.push(`At least ${perReign} votable edicts are needed (edictsPerReign), found ${votable}.`);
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
