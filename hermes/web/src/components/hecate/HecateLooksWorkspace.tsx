import { useMemo, useState } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Code, ColorInput, Group, Paper, ScrollArea, Select, SimpleGrid, Stack, Switch, Tabs, Text, TextInput, Tooltip } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';
import type { AssetCatalog } from '../../api/types';

type Data = Record<string, any>;

const ID = /^[a-z0-9_]{1,80}$/;
const DUST = /^#[0-9a-fA-F]{6}$/;
const options = (values: string[]) => values.map((value) => ({ value, label: value.toLowerCase().replaceAll('_', ' ') }));
const KINDS = [{ value: 'HORSE', label: 'Horse' }, { value: 'TRAIL', label: 'Trail while gliding and riding' }];
const COLORS = options(['WHITE', 'CREAMY', 'CHESTNUT', 'BROWN', 'BLACK', 'GRAY', 'DARK_BROWN']);
const STYLES = [{ value: 'NONE', label: 'none' }, { value: 'WHITE', label: 'white socks' }, { value: 'WHITEFIELD', label: 'white patches' },
  { value: 'WHITE_DOTS', label: 'white dots' }, { value: 'BLACK_DOTS', label: 'black dots' }];
const ARMORS = options(['LEATHER_HORSE_ARMOR', 'COPPER_HORSE_ARMOR', 'IRON_HORSE_ARMOR', 'GOLDEN_HORSE_ARMOR', 'DIAMOND_HORSE_ARMOR', 'NETHERITE_HORSE_ARMOR']);
const PARTICLES = options(['DUST', 'CLOUD', 'SNOWFLAKE', 'END_ROD', 'ENCHANT', 'FLAME', 'SMALL_FLAME', 'SOUL_FIRE_FLAME', 'SOUL', 'WAX_ON', 'WAX_OFF',
  'GLOW', 'ELECTRIC_SPARK', 'HAPPY_VILLAGER', 'NOTE', 'CHERRY_LEAVES', 'SPORE_BLOSSOM_AIR', 'WITCH']);

/** Editor for plugins/Hecate/travelLooks.yml. Mirrors TravelLookConfig.validate. */
export function HecateLooksWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; assets?: AssetCatalog; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const looks: Record<string, Data> = isMap(parsed.data.looks) ? parsed.data.looks : {};
  const hints = isMap(parsed.data.looks) ? validate(looks) : ['looks must be a section.'];
  const [newLook, setNewLook] = useState('');

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: Array<string>, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    if (value === undefined) doc.deleteIn(path);
    else doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };

  return (
    <ScrollArea h="calc(100vh - 54px)">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Text fw={700} size="lg">{selectedPath || 'travelLooks.yml'}</Text>
            <Text c="dimmed" size="sm">Horses and trails players can collect</Text>
          </Box>
          <Group gap="xs">
            <Badge variant="outline">Hecate</Badge>
            <Badge color={hints.length === 0 ? 'green' : 'red'} variant="light">{hints.length === 0 ? 'valid' : `${hints.length} problems`}</Badge>
          </Group>
        </Group>
        {parsed.error && <Paper p="md" withBorder><Text c="red" fw={700}>YAML could not be parsed.</Text><Text size="sm">{parsed.error}</Text></Paper>}
        {!parsed.error && (
          <Tabs defaultValue="looks" className="centerTabs">
            <Tabs.List>
              <Tabs.Tab value="looks">Looks</Tabs.Tab>
              <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
            </Tabs.List>
            {hints.length > 0 && <Alert mt="md" color="red" variant="light" title="Problems">{hints.map((hint) => <Text key={hint} size="sm">{hint}</Text>)}</Alert>}
            <Tabs.Panel value="looks" pt="md">
              <Stack gap="md">
                <Alert variant="light" title="How it works">
                  Looks are only cosmetic and belong to the account. Players pick one with /looks. Hand a look out with the action <Code>travel_look: look=&lt;id&gt;</Code> in
                  quests, events or chronicle offers. Never rename an id after publishing, because players would lose the look.
                </Alert>
                {Object.entries(looks).map(([id, look]) => {
                  const kind = String(look?.kind ?? '').toUpperCase();
                  const particle = String(look?.particle ?? 'CLOUD').toUpperCase();
                  return (
                    <Paper key={id} p="md" withBorder className="slotBox">
                      <Stack gap="sm">
                        <Group justify="space-between">
                          <Group gap="xs"><Badge>{id}</Badge><Text fw={700}>{look?.name?.en || id}</Text></Group>
                          <Tooltip label="Remove look"><ActionIcon aria-label="Remove look" color="red" variant="subtle" disabled={disabled} onClick={() => setIn(['looks', id], undefined)}>✕</ActionIcon></Tooltip>
                        </Group>
                        <SimpleGrid cols={{ base: 1, md: 2 }}>
                          <TextInput label="Name (English)" value={look?.name?.en ?? ''} disabled={disabled} onChange={(event) => setIn(['looks', id, 'name', 'en'], event.currentTarget.value)} />
                          <TextInput label="Name (German)" value={look?.name?.de ?? ''} disabled={disabled} onChange={(event) => setIn(['looks', id, 'name', 'de'], event.currentTarget.value)} />
                          <Select label="Kind" data={KINDS} value={kind || null} disabled={disabled} allowDeselect={false} onChange={(value) => setIn(['looks', id, 'kind'], value ?? 'HORSE')} />
                          <Switch mt="xl" label="Free for everyone" checked={look?.free === true} disabled={disabled} onChange={(event) => setIn(['looks', id, 'free'], event.currentTarget.checked || undefined)} />
                          {kind === 'HORSE' && <>
                            <Select label="Colour" data={COLORS} value={String(look?.color ?? 'BROWN').toUpperCase()} disabled={disabled} allowDeselect={false} onChange={(value) => setIn(['looks', id, 'color'], value ?? 'BROWN')} />
                            <Select label="Markings" data={STYLES} value={String(look?.style ?? 'NONE').toUpperCase()} disabled={disabled} allowDeselect={false} onChange={(value) => setIn(['looks', id, 'style'], value ?? 'NONE')} />
                            <Select label="Armour" placeholder="None" data={ARMORS} value={look?.armor ? String(look.armor).toUpperCase() : null} disabled={disabled} clearable onChange={(value) => setIn(['looks', id, 'armor'], value ?? undefined)} />
                          </>}
                          {kind === 'TRAIL' && <>
                            <Select label="Particle" data={PARTICLES} value={particle} disabled={disabled} allowDeselect={false} searchable onChange={(value) => setIn(['looks', id, 'particle'], value ?? 'CLOUD')} />
                            {particle === 'DUST' && <ColorInput label="Dust colour" format="hex" value={look?.dustColor ?? '#ffffff'} disabled={disabled} onChange={(value) => setIn(['looks', id, 'dustColor'], value)} />}
                          </>}
                        </SimpleGrid>
                      </Stack>
                    </Paper>
                  );
                })}
                <Group>
                  <TextInput placeholder="new_look_id" value={newLook} disabled={disabled} onChange={(event) => setNewLook(event.currentTarget.value.toLowerCase())}
                    error={newLook && !ID.test(newLook) ? 'Lowercase letters, digits and underscores' : newLook && looks[newLook] ? 'Already exists' : undefined} />
                  <Button disabled={disabled || !ID.test(newLook) || Boolean(looks[newLook])} onClick={() => {
                    setIn(['looks', newLook], { kind: 'HORSE', name: { en: newLook, de: '' }, color: 'BROWN', style: 'NONE' });
                    setNewLook('');
                  }}>Add look</Button>
                </Group>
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

function validate(looks: Record<string, Data>): string[] {
  const hints: string[] = [];
  const known = (list: Array<{ value: string }>, value: unknown) => list.some((option) => option.value === String(value).toUpperCase());
  for (const [id, look] of Object.entries(looks)) {
    const where = `looks.${id}: `;
    if (!ID.test(id)) hints.push(`${where}the id may only use a-z, 0-9 and _, up to 80 characters.`);
    if (!isMap(look)) { hints.push(`${where}must be a section.`); continue; }
    if (!String(look.name?.en ?? '').trim()) hints.push(`${where}needs an English name.`);
    const kind = String(look.kind ?? '').toUpperCase();
    if (kind === 'HORSE') {
      if (!known(COLORS, look.color ?? 'BROWN')) hints.push(`${where}unknown horse colour.`);
      if (!known(STYLES, look.style ?? 'NONE')) hints.push(`${where}unknown horse markings.`);
      if (look.armor && !known(ARMORS, look.armor)) hints.push(`${where}armor must be a horse armour item or empty.`);
    } else if (kind === 'TRAIL') {
      if (!known(PARTICLES, look.particle ?? 'CLOUD')) hints.push(`${where}this particle cannot be used as a trail.`);
    } else hints.push(`${where}kind must be HORSE or TRAIL.`);
    if (!DUST.test(String(look.dustColor ?? '#ffffff'))) hints.push(`${where}dustColor must look like #ffcc00.`);
  }
  return hints;
}

function isMap(value: unknown): value is Data {
  return Boolean(value) && typeof value === 'object' && !Array.isArray(value);
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: isMap(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
