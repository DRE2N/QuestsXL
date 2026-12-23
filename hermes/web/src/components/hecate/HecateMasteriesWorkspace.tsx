import { useMemo, useState } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Group, MultiSelect, NumberInput, Paper, ScrollArea, Select, SimpleGrid, Stack, Switch, Tabs, TagsInput, Text, Title, TextInput, Tooltip } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';
import type { AssetCatalog } from '../../api/types';

type Data = Record<string, any>;

const ID = /^[a-z0-9_]+$/;
const ITEM = /^[A-Za-z0-9_:]+$/;
const EFFECTS = [
  { value: 'LONG_BREATH', label: 'long breath' },
  { value: 'UPDRAFTS', label: 'updrafts' },
  { value: 'GUST', label: 'gust' },
  { value: 'FREE_FLIGHT', label: 'free flight' },
  { value: 'QUICK_WIND', label: 'quick wind' },
  { value: 'SOFT_LANDING', label: 'soft landing' },
  { value: 'WALL_LEAP', label: 'wall leap' },
  { value: 'GALLOP', label: 'gallop' },
  { value: 'HIGH_LEAP', label: 'high leap' },
  { value: 'SAVED_BY_THE_SADDLE', label: 'saved by the saddle' },
  { value: 'GRAPPLE', label: 'grappling hook' },
  { value: 'GRAPPLE_SWING', label: 'grapple: swing' },
  { value: 'SKY_HOOK', label: 'grapple: sky hook' },
  { value: 'KEEN_EYE', label: 'keen eye (shows undiscovered places)' },
  { value: 'WARDED', label: 'warded (warmth in the Dead Lands)' },
  { value: 'DEADWALKER', label: 'deadwalker (deadly fog around a source)' },
  { value: 'NONE', label: 'None (permission only)' },
  { value: 'WIND_STEP', label: 'Wind step (double jump)' },
  { value: 'GLIDER', label: 'Glider' },
  { value: 'MOUNT', label: 'Riding (Lantern Wyrm and Tidewing)' },
  { value: 'WYRM_1', label: 'Lantern Wyrm I — Roadrunner' },
  { value: 'WYRM_2', label: 'Lantern Wyrm II — Long Stride' },
  { value: 'RAY_1', label: 'Tidewing I — Deep Call' },
  { value: 'RAY_2', label: 'Tidewing II — Slipstream' },
  { value: 'STRIDER_1', label: 'Veilstrider I — Light Feet' },
  { value: 'STRIDER_2', label: 'Veilstrider II — Long Bound' },
  { value: 'GEODE_1', label: 'Shardback I — Surefooted' },
  { value: 'GEODE_2', label: 'Shardback II — Summit Leap' }
];

/**
 * Editor for plugins/Hecate/masteries.yml: account-wide movement masteries fed by XP above the level cap.
 * Mirrors MasteryConfig.validate.
 */
export function HecateMasteriesWorkspace({ selectedPath, yaml, assets, disabled, onYamlChange }: { selectedPath: string; yaml: string; assets?: AssetCatalog; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const tracks: Record<string, Data> = isMap(data.tracks) ? data.tracks : {};
  const masteries: Record<string, Data> = isMap(data.masteries) ? data.masteries : {};
  const hints = validate(data);
  const serverWorlds = (assets?.worlds ?? []).map((world) => world.id);
  const unknownWorlds = unknownWorldNotes(data, serverWorlds);
  const [newTrack, setNewTrack] = useState('');
  const [newMastery, setNewMastery] = useState('');
  const trackOptions = Object.entries(tracks).map(([id, track]) => ({ value: id, label: track?.name?.en || id }));

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: Array<string>, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    if (value === undefined) doc.deleteIn(path);
    else doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };
  const num = (path: Array<string>, fallback: number) => {
    let value: any = data;
    for (const key of path) value = value?.[key];
    return Number(value ?? fallback);
  };

  return (
    <ScrollArea h="calc(100vh - 54px)">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'masteries.yml'}</Title>
            <Text c="dimmed" size="sm">Account-wide movement masteries</Text>
          </Box>
          <Group gap="xs">
            <Badge variant="outline">Hecate</Badge>
            <Badge color={hints.length === 0 ? 'green' : 'red'} variant="light">{hints.length === 0 ? 'valid' : `${hints.length} problems`}</Badge>
          </Group>
        </Group>
        {parsed.error && <Paper p="md" withBorder><Text c="red" fw={700}>YAML could not be parsed.</Text><Text size="sm">{parsed.error}</Text></Paper>}
        {!parsed.error && (
          <Tabs defaultValue="masteries" className="centerTabs">
            <Tabs.List>
              <Tabs.Tab value="masteries">Masteries</Tabs.Tab>
              <Tabs.Tab value="tracks">Tracks</Tabs.Tab>
              <Tabs.Tab value="movement">Movement tuning</Tabs.Tab>
              <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
            </Tabs.List>
            {hints.length > 0 && <Alert mt="md" color="red" variant="light" title="Problems">{hints.map((hint) => <Text key={hint} size="sm">{hint}</Text>)}</Alert>}
            {unknownWorlds.length > 0 && <Alert mt="md" color="yellow" variant="light" title="Worlds not loaded on the server">{unknownWorlds.map((note) => <Text key={note} size="sm">{note}</Text>)}</Alert>}

            <Tabs.Panel value="masteries" pt="md">
              <Stack gap="md">
                <Alert variant="light" title="How it works">
                  Characters at the level cap keep earning XP. That XP goes to the track of the world the player is in. Every {num(['xpPerPoint'], 2000)} XP gives one point
                  on that track. Players spend points in /mastery. Progress is shared by all characters of an account. Every mastery grants the permission
                  hecate.mastery.&lt;id&gt;, so quests and explorables can check for it.
                </Alert>
                <Paper p="md" withBorder className="slotBox">
                  <SimpleGrid cols={{ base: 1, md: 3 }}>
                    <Switch label="Masteries active" description="While off, no mastery abilities work." checked={data.enabled === true} disabled={disabled}
                      onChange={(event) => setIn(['enabled'], event.currentTarget.checked)} />
                    <NumberInput label="XP per point" value={num(['xpPerPoint'], 2000)} min={1} allowDecimal={false} disabled={disabled}
                      onChange={(value) => setIn(['xpPerPoint'], Math.max(1, Math.floor(Number(value || 1))))} />
                  </SimpleGrid>
                </Paper>
                {Object.entries(masteries).map(([id, mastery]) => (
                  <Paper key={id} p="md" withBorder className="slotBox">
                    <Stack gap="sm">
                      <Group justify="space-between">
                        <Group gap="xs"><Badge>{id}</Badge><Text fw={700}>{mastery?.name?.en || id}</Text>
                          <Badge variant="light" color="gray">{mastery?.cost ?? 1} points · {tracks[mastery?.track]?.name?.en || mastery?.track || 'no track'}</Badge>
                          {mastery?.hidden === true && <Badge variant="light" color="yellow">hidden</Badge>}</Group>
                        <Tooltip label="Remove mastery"><ActionIcon color="red" variant="subtle" disabled={disabled} onClick={() => setIn(['masteries', id], undefined)}>✕</ActionIcon></Tooltip>
                      </Group>
                      <SimpleGrid cols={{ base: 1, md: 2 }}>
                        <TextInput label="Name (English)" value={mastery?.name?.en ?? ''} disabled={disabled} onChange={(event) => setIn(['masteries', id, 'name', 'en'], event.currentTarget.value)} />
                        <TextInput label="Name (German)" value={mastery?.name?.de ?? ''} disabled={disabled} onChange={(event) => setIn(['masteries', id, 'name', 'de'], event.currentTarget.value)} />
                        <TextInput label="Description (English)" value={mastery?.description?.en ?? ''} disabled={disabled} onChange={(event) => setIn(['masteries', id, 'description', 'en'], event.currentTarget.value)} />
                        <TextInput label="Description (German)" value={mastery?.description?.de ?? ''} disabled={disabled} onChange={(event) => setIn(['masteries', id, 'description', 'de'], event.currentTarget.value)} />
                        <Select label="Track" data={trackOptions} value={mastery?.track ?? null} disabled={disabled} allowDeselect={false}
                          onChange={(value) => setIn(['masteries', id, 'track'], value ?? '')} />
                        <NumberInput label="Cost (points)" value={Number(mastery?.cost ?? 1)} min={0} allowDecimal={false} disabled={disabled}
                          onChange={(value) => setIn(['masteries', id, 'cost'], Math.max(0, Math.floor(Number(value || 0))))} />
                        <Select label="Effect" description="Built-in movement ability, or none for content-gated masteries." data={EFFECTS} value={String(mastery?.effect ?? 'NONE').toUpperCase()}
                          disabled={disabled} allowDeselect={false} onChange={(value) => setIn(['masteries', id, 'effect'], value ?? 'NONE')} />
                        <TextInput label="Icon" description="Minecraft item, e.g. FEATHER." value={mastery?.icon ?? 'FEATHER'} disabled={disabled}
                          onChange={(event) => setIn(['masteries', id, 'icon'], event.currentTarget.value.trim().toUpperCase())} />
                        <MultiSelect label="Previous steps" data={Object.keys(masteries).filter((other) => other !== id)} value={Array.isArray(mastery?.requires) ? mastery.requires.map(String) : []}
                          disabled={disabled} onChange={(value) => setIn(['masteries', id, 'requires'], value.length ? value : undefined)} />
                        <TextInput label="Permission" description={`Empty means hecate.mastery.${id}`} value={mastery?.permission ?? ''} disabled={disabled}
                          onChange={(event) => setIn(['masteries', id, 'permission'], event.currentTarget.value.trim() || undefined)} />
                        <Switch label="Hidden" description="Not shown in /mastery and cannot be bought, e.g. until content checks its permission. Players who already have it keep it."
                          checked={mastery?.hidden === true} disabled={disabled} onChange={(event) => setIn(['masteries', id, 'hidden'], event.currentTarget.checked || undefined)} />
                      </SimpleGrid>
                    </Stack>
                  </Paper>
                ))}
                <Group>
                  <TextInput placeholder="new_mastery_id" value={newMastery} disabled={disabled} onChange={(event) => setNewMastery(event.currentTarget.value.toLowerCase())}
                    error={newMastery && !ID.test(newMastery) ? 'Lowercase letters, digits and underscores' : newMastery && masteries[newMastery] ? 'Already exists' : undefined} />
                  <Button disabled={disabled || !ID.test(newMastery) || Boolean(masteries[newMastery]) || trackOptions.length === 0} onClick={() => {
                    setIn(['masteries', newMastery], { name: { en: newMastery, de: '' }, description: { en: '', de: '' }, icon: 'FEATHER', track: trackOptions[0]?.value ?? '', cost: 1, effect: 'NONE' });
                    setNewMastery('');
                  }}>Add mastery</Button>
                </Group>
              </Stack>
            </Tabs.Panel>

            <Tabs.Panel value="tracks" pt="md">
              <Stack gap="md">
                <Paper p="md" withBorder className="slotBox">
                  <Select label="Default track" description="Used for worlds that no track lists." data={trackOptions} value={data.defaultTrack ?? null} disabled={disabled} allowDeselect={false}
                    onChange={(value) => setIn(['defaultTrack'], value ?? '')} />
                </Paper>
                {Object.entries(tracks).map(([id, track]) => (
                  <Paper key={id} p="md" withBorder className="slotBox">
                    <Stack gap="sm">
                      <Group justify="space-between">
                        <Group gap="xs"><Badge>{id}</Badge><Text fw={700}>{track?.name?.en || id}</Text></Group>
                        <Tooltip label="Remove track"><ActionIcon color="red" variant="subtle" disabled={disabled} onClick={() => setIn(['tracks', id], undefined)}>✕</ActionIcon></Tooltip>
                      </Group>
                      <SimpleGrid cols={{ base: 1, md: 3 }}>
                        <TextInput label="Name (English)" value={track?.name?.en ?? ''} disabled={disabled} onChange={(event) => setIn(['tracks', id, 'name', 'en'], event.currentTarget.value)} />
                        <TextInput label="Name (German)" value={track?.name?.de ?? ''} disabled={disabled} onChange={(event) => setIn(['tracks', id, 'name', 'de'], event.currentTarget.value)} />
                        <TagsInput label="Worlds" description="Pick loaded worlds or type a world folder name and press Enter." data={serverWorlds} value={Array.isArray(track?.worlds) ? track.worlds.map(String) : []} disabled={disabled}
                          onChange={(value) => setIn(['tracks', id, 'worlds'], value)} />
                      </SimpleGrid>
                    </Stack>
                  </Paper>
                ))}
                <Group>
                  <TextInput placeholder="new_track_id" value={newTrack} disabled={disabled} onChange={(event) => setNewTrack(event.currentTarget.value.toLowerCase())}
                    error={newTrack && !ID.test(newTrack) ? 'Lowercase letters, digits and underscores' : newTrack && tracks[newTrack] ? 'Already exists' : undefined} />
                  <Button disabled={disabled || !ID.test(newTrack) || Boolean(tracks[newTrack])} onClick={() => {
                    setIn(['tracks', newTrack], { name: { en: newTrack, de: '' }, worlds: [] });
                    setNewTrack('');
                  }}>Add track</Button>
                </Group>
              </Stack>
            </Tabs.Panel>

            <Tabs.Panel value="movement" pt="md">
              <Stack gap="md">
                <Alert variant="light">None of these abilities work in combat mode or in regions at war while PvP is on.</Alert>
                <Paper p="md" withBorder className="slotBox">
                  <Text fw={700} mb="xs">Wind step</Text>
                  <SimpleGrid cols={{ base: 1, md: 3 }}>
                    <NumberInput label="Cooldown (ticks)" value={num(['windStep', 'cooldownTicks'], 60)} min={0} allowDecimal={false} disabled={disabled}
                      onChange={(value) => setIn(['windStep', 'cooldownTicks'], Math.max(0, Math.floor(Number(value || 0))))} />
                    <NumberInput label="Forward push" value={num(['windStep', 'forward'], 0.6)} min={0} max={3} step={0.05} decimalScale={2} disabled={disabled}
                      onChange={(value) => setIn(['windStep', 'forward'], Number(value || 0))} />
                    <NumberInput label="Lift" value={num(['windStep', 'lift'], 0.75)} min={0} max={3} step={0.05} decimalScale={2} disabled={disabled}
                      onChange={(value) => setIn(['windStep', 'lift'], Number(value || 0))} />
                  </SimpleGrid>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Text fw={700} mb="xs">Glider</Text>
                  <Text size="sm" c="dimmed" mb="xs">With the mastery, pressing jump in mid-air (after the wind step) opens a glide. Firework rockets never boost it.</Text>
                  <SimpleGrid cols={{ base: 1, md: 3 }}>
                    <NumberInput label="Free air below (blocks)" value={num(['glider', 'minHeight'], 6)} min={0} max={64} allowDecimal={false} disabled={disabled}
                      onChange={(value) => setIn(['glider', 'minHeight'], Math.max(0, Math.floor(Number(value || 0))))} />
                  </SimpleGrid>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Text fw={700} mb="xs">Mount</Text>
                  <SimpleGrid cols={{ base: 1, md: 2 }}>
                    <NumberInput label="Speed" description="Vanilla horses: 0.11–0.34" value={num(['mount', 'speed'], 0.3)} min={0.01} max={1.5} step={0.01} decimalScale={2} disabled={disabled}
                      onChange={(value) => setIn(['mount', 'speed'], Number(value || 0.01))} />
                    <NumberInput label="Jump strength" description="Vanilla horses: 0.4–1.0" value={num(['mount', 'jump'], 0.7)} min={0} max={2} step={0.05} decimalScale={2} disabled={disabled}
                      onChange={(value) => setIn(['mount', 'jump'], Number(value || 0))} />
                    <NumberInput label="Slowness after a hit (seconds)" value={num(['mount', 'slowSecondsOnHit'], 3)} min={0} max={30} allowDecimal={false} disabled={disabled}
                      onChange={(value) => setIn(['mount', 'slowSecondsOnHit'], Math.max(0, Math.floor(Number(value || 0))))} />
                    <TagsInput label="Blocked worlds" description="War regions with PvP block mounts automatically." data={serverWorlds} value={Array.isArray(data.mount?.blockedWorlds) ? data.mount.blockedWorlds.map(String) : []}
                      disabled={disabled} onChange={(value) => setIn(['mount', 'blockedWorlds'], value)} />
                  </SimpleGrid>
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

/** Worlds a track or the mount list names that the server does not have loaded: XP there falls to the default track. */
function unknownWorldNotes(data: Data, serverWorlds: string[]): string[] {
  if (serverWorlds.length === 0) return [];
  const notes: string[] = [];
  const tracks: Record<string, Data> = isMap(data.tracks) ? data.tracks : {};
  for (const [id, track] of Object.entries(tracks)) {
    for (const world of Array.isArray(track?.worlds) ? track.worlds.map(String) : []) {
      if (!serverWorlds.includes(world)) notes.push(`Track '${id}' lists '${world}', which is not loaded on the server.`);
    }
  }
  return notes;
}

function validate(data: Data): string[] {
  const hints: string[] = [];
  if (typeof data.enabled !== 'boolean') hints.push('enabled must be true or false.');
  if (!Number.isInteger(data.xpPerPoint) || data.xpPerPoint < 1) hints.push('xpPerPoint must be a whole number of at least 1.');
  const tracks: Record<string, Data> = isMap(data.tracks) ? data.tracks : {};
  const trackIds = Object.keys(tracks);
  if (trackIds.length === 0) hints.push('At least one track is needed.');
  const worlds = new Set<string>();
  for (const [id, track] of Object.entries(tracks)) {
    if (!ID.test(id)) hints.push(`Track id '${id}' may only use a-z, 0-9 and _.`);
    for (const world of Array.isArray(track?.worlds) ? track.worlds.map(String) : []) {
      if (worlds.has(world)) hints.push(`World '${world}' belongs to more than one track.`);
      worlds.add(world);
    }
  }
  if (trackIds.length > 0 && !trackIds.includes(String(data.defaultTrack ?? ''))) hints.push(`defaultTrack '${data.defaultTrack ?? ''}' is not a track.`);
  const masteries: Record<string, Data> = isMap(data.masteries) ? data.masteries : {};
  const ids = Object.keys(masteries);
  const companionEffects = new Set<string>();
  for (const [id, mastery] of Object.entries(masteries)) {
    const where = `masteries.${id}: `;
    if (!ID.test(id)) hints.push(`${where}the id may only use a-z, 0-9 and _.`);
    if (!isMap(mastery)) { hints.push(`${where}must be a section.`); continue; }
    if (!trackIds.includes(String(mastery.track ?? ''))) hints.push(`${where}track '${mastery.track ?? ''}' does not exist.`);
    if (!Number.isInteger(mastery.cost) || mastery.cost < 0) hints.push(`${where}cost must be a whole number of at least 0.`);
    if (!ITEM.test(String(mastery.icon ?? 'FEATHER'))) hints.push(`${where}icon '${mastery.icon}' is not an item.`);
    if (!EFFECTS.some((effect) => effect.value === String(mastery.effect ?? 'NONE').toUpperCase())) hints.push(`${where}unknown movement effect.`);
    const effect = String(mastery.effect ?? 'NONE').toUpperCase();
    const companion = /^(WYRM|RAY|STRIDER|GEODE)_([12])$/.exec(effect);
    if (companion) {
      if (companionEffects.has(effect)) hints.push(where + 'duplicate mount effect ' + effect + '.');
      companionEffects.add(effect);
      const parent = companion[2] === '2' ? companion[1] + '_1'
        : companion[1] === 'STRIDER' ? 'GALLOP' : companion[1] === 'GEODE' ? 'HIGH_LEAP' : 'MOUNT';
      if (!Array.isArray(mastery.requires) || !mastery.requires.some((key: string) =>
        String(masteries[key]?.effect ?? '').toUpperCase() === parent)) {
        hints.push(where + 'must require the mastery with effect ' + parent + '.');
      }
    }
    for (const required of Array.isArray(mastery.requires) ? mastery.requires.map(String) : []) {
      if (required === id) hints.push(`${where}cannot require itself.`);
      else if (!ids.includes(required)) hints.push(`${where}requires unknown mastery '${required}'.`);
    }
    if (mastery.hidden !== undefined && typeof mastery.hidden !== 'boolean') hints.push(`${where}hidden must be true or false.`);
    if (!String(mastery.name?.en ?? '').trim()) hints.push(`${where}needs an English name.`);
  }
  const lift = Number(data.windStep?.lift ?? 0.75);
  if (lift < 0 || lift > 3) hints.push('windStep.lift must be between 0 and 3.');
  const speed = Number(data.mount?.speed ?? 0.3);
  if (speed <= 0 || speed > 1.5) hints.push('mount.speed must be above 0 and at most 1.5.');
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
