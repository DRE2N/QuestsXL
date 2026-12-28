import { useMemo, useState } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Group, NumberInput, Paper, ScrollArea, Select, SimpleGrid, Stack, Switch, Tabs, TagsInput, Text, Title, TextInput } from '@mantine/core';
import { IconPlus, IconTrash } from '@tabler/icons-react';
import { parseDocument } from 'yaml';
import type { AssetCatalog } from '../../api/types';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;
type Path = Array<string | number>;

const MAX_TIERS = 5;
const MAX_GOALS = 10;
const SUPPLIES = 'supplies';
const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];
const EVENTS: Array<{ key: string; label: string; help: string }> = [
  { key: 'kill', label: 'Kill', help: 'Enemy player killed on war ground (front track).' },
  { key: 'capture', label: 'Capture', help: 'Objective occupied (front track).' },
  { key: 'escort', label: 'Escort', help: 'Near an arriving caravan (logistics track).' },
  { key: 'raid', label: 'Raid', help: 'Enemy caravan destroyed (logistics track).' },
  { key: 'donation', label: 'Donation (per 10 goods)', help: 'War chest or war effort donation (homefront track).' },
  { key: 'project', label: 'Town project', help: 'Share in a finished town project (craft track).' },
  { key: 'repair', label: 'Repair', help: 'War objective repaired (craft track).' }
];
const TRACKS: Array<{ key: string; label: string }> = [
  { key: 'front', label: 'Front' },
  { key: 'logistics', label: 'Logistics' },
  { key: 'homefront', label: 'Homefront' },
  { key: 'craft', label: 'Craft' }
];

/**
 * Editor for plugins/Factions/war/campaign.yml: resource nodes, the alliance war effort board,
 * contribution tracks and the weekly war chronicle. Mirrors CampaignConfig.validate.
 */
export function FactionsCampaignWorkspace({ selectedPath, yaml, assets, disabled, onYamlChange }: { selectedPath: string; yaml: string; assets: AssetCatalog; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const resources = useMemo(() => (assets.factionsResources || []).map((resource) => resource.id.toLowerCase()), [assets.factionsResources]);
  const materials = useMemo(() => Array.from(new Set((assets.materials || []).map((material) => material.id.replace(/^minecraft:/i, '').toUpperCase()))), [assets.materials]);
  const hints = validate(data, resources, materials);
  const [newNode, setNewNode] = useState('');

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: Path, value: unknown, flow = false) => {
    const doc = parseDocument(yaml || '{}');
    const node = doc.createNode(value) as any;
    if (flow && node && typeof node === 'object') node.flow = true;
    doc.setIn(path, node);
    onYamlChange(doc.toString());
  };
  const deleteIn = (path: Path) => {
    const doc = parseDocument(yaml || '{}');
    doc.deleteIn(path);
    onYamlChange(doc.toString());
  };
  // Maps with user-chosen keys (production, goals, titles) are written whole.
  const setMap = (path: Path, entries: Array<[string | number, unknown]>) => setIn(path, new Map(entries));

  const nodes: Data = isObject(data.nodes) ? data.nodes : {};
  const goals: Array<[string, number]> = isObject(data.effort?.goals) ? Object.entries(data.effort.goals).map(([key, value]) => [key, Number(value)]) : [];
  const tiers: Data[] = Array.isArray(data.effort?.tiers) ? data.effort.tiers : [];
  const goodOptions = [SUPPLIES, ...resources];
  const newNodeId = newNode.trim().toLowerCase();

  const numberField = (path: Path, label: string, help: string, min: number, max: number, decimal = false, step = 1) => (
    <NumberInput key={path.join('.')} label={label} description={help} value={Number(get(data, path) ?? 0)} min={min} max={max} step={step}
      decimalScale={decimal ? 2 : 0} allowDecimal={decimal} disabled={disabled}
      onChange={(value) => { const number = Number(value || 0); setIn(path, decimal ? Math.round(number * 100) / 100 : Math.floor(number)); }} />
  );

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'campaign.yml'}</Title>
            <Text c="dimmed" size="sm">Resource nodes, the war effort board, contribution tracks and the weekly chronicle</Text>
          </Box>
          <Group gap="xs">
            <Badge variant="outline">Factions</Badge>
            <Badge color={hints.length === 0 ? 'green' : 'red'} variant="light">{hints.length === 0 ? 'valid' : `${hints.length} problems`}</Badge>
          </Group>
        </Group>
        {parsed.error && <Paper p="md" withBorder><Text c="red" fw={700}>YAML could not be parsed.</Text><Text size="sm">{parsed.error}</Text></Paper>}
        {!parsed.error && (
          <Tabs defaultValue="nodes" className="centerTabs">
            <Tabs.List>
              <Tabs.Tab value="nodes">Resource nodes</Tabs.Tab>
              <Tabs.Tab value="effort">War effort</Tabs.Tab>
              <Tabs.Tab value="tracks">Tracks</Tabs.Tab>
              <Tabs.Tab value="council">War council</Tabs.Tab>
              <Tabs.Tab value="chronicle">Chronicle</Tabs.Tab>
              <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
            </Tabs.List>
            {hints.length > 0 && <Alert mt="md" color="red" variant="light" title="Problems">{hints.map((hint) => <Text key={hint} size="sm">{hint}</Text>)}</Alert>}

            <Tabs.Panel value="nodes" pt="md">
              <Stack gap="md">
                <Alert variant="light" title="Placing nodes">Place a node in a war region in game with <code>/f region structure create resource &lt;name&gt; resourceType:CAMP node:&lt;id&gt;</code>. While an alliance holds the region, each of its towns gets the production on payday. A palette that no node lists stays open to everyone.</Alert>
                {Object.entries(nodes).map(([id, node]) => {
                  const production: Array<[string, number]> = isObject(node?.production) ? Object.entries(node.production).map(([key, value]) => [key, Number(value)]) : [];
                  const free = resources.filter((resource) => !production.some(([key]) => key === resource));
                  return (
                    <Paper key={id} p="md" withBorder className="slotBox">
                      <Stack gap="sm">
                        <Group justify="space-between">
                          <Text fw={700}>{id}</Text>
                          <ActionIcon variant="subtle" color="red" disabled={disabled} aria-label="Remove node" onClick={() => deleteIn(['nodes', id])}><IconTrash size={16} /></ActionIcon>
                        </Group>
                        <SimpleGrid cols={{ base: 1, md: 3 }}>
                          <TextInput label="Display name" description="Shown on the war effort page." value={String(node?.displayName ?? '')} disabled={disabled} onChange={(event) => setIn(['nodes', id, 'displayName'], event.currentTarget.value)} />
                          <Select label="Icon" description="Item shown for the node." data={Array.from(new Set([...materials, ...(node?.icon ? [String(node.icon)] : [])]))} value={node?.icon ? String(node.icon) : null} searchable disabled={disabled} onChange={(value) => value ? setIn(['nodes', id, 'icon'], value) : deleteIn(['nodes', id, 'icon'])} />
                          <TagsInput label="Palettes" description="Builders' depot palette IDs that only open while the alliance holds this node." value={Array.isArray(node?.palettes) ? node.palettes.map(String) : []} disabled={disabled} onChange={(values) => setIn(['nodes', id, 'palettes'], values.map((value) => value.trim().toLowerCase()).filter(Boolean), true)} />
                        </SimpleGrid>
                        <Text size="sm" fw={500}>Production per payday, for each town of the holding alliance</Text>
                        {production.map(([resource, amount], index) => (
                          <Group key={resource} gap="xs" wrap="nowrap">
                            <Select data={Array.from(new Set([resource, ...free]))} value={resource} searchable disabled={disabled} style={{ flex: 1 }}
                              onChange={(value) => value && setMap(['nodes', id, 'production'], production.map((entry, i) => (i === index ? [value, entry[1]] : entry)))} />
                            <NumberInput value={amount} min={0} max={100000} allowDecimal={false} disabled={disabled} style={{ width: 140 }}
                              onChange={(value) => setMap(['nodes', id, 'production'], production.map((entry, i) => (i === index ? [entry[0], Math.floor(Number(value || 0))] : entry)))} />
                            <ActionIcon variant="subtle" color="red" disabled={disabled} aria-label="Remove resource" onClick={() => setMap(['nodes', id, 'production'], production.filter((_, i) => i !== index))}><IconTrash size={16} /></ActionIcon>
                          </Group>
                        ))}
                        {free.length > 0 && <Button size="xs" variant="light" w="fit-content" leftSection={<IconPlus size={14} />} disabled={disabled} onClick={() => setMap(['nodes', id, 'production'], [...production, [free[0], 8]])}>Add resource</Button>}
                      </Stack>
                    </Paper>
                  );
                })}
                <Group align="flex-end">
                  <TextInput label="New node ID" description="Lower case letters, digits and _." value={newNode} disabled={disabled} onChange={(event) => setNewNode(event.currentTarget.value)} />
                  <Button leftSection={<IconPlus size={14} />} disabled={disabled || !/^[a-z0-9_]+$/.test(newNodeId) || newNodeId in nodes}
                    onClick={() => { setIn(['nodes', newNodeId], { displayName: newNode.trim(), icon: 'STONE', production: { [resources[0] ?? 'stone']: 8 }, palettes: [] }); setNewNode(''); }}>Add node</Button>
                </Group>
              </Stack>
            </Tabs.Panel>

            <Tabs.Panel value="effort" pt="md">
              <Stack gap="md">
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Goals</Text>
                    <Text size="sm" c="dimmed">Goods the board asks for, with the amount for tier 1. Each higher tier needs goal x its factor. "supplies" come from the town's rations.</Text>
                    {goals.map(([good, amount], index) => (
                      <Group key={good} gap="xs" wrap="nowrap">
                        <Select data={Array.from(new Set([good, ...goodOptions.filter((option) => !goals.some(([key]) => key === option))]))} value={good} searchable disabled={disabled} style={{ flex: 1 }}
                          onChange={(value) => value && setMap(['effort', 'goals'], goals.map((entry, i) => (i === index ? [value, entry[1]] : entry)))} />
                        <NumberInput value={amount} min={1} max={10000000} allowDecimal={false} disabled={disabled} style={{ width: 160 }}
                          onChange={(value) => setMap(['effort', 'goals'], goals.map((entry, i) => (i === index ? [entry[0], Math.floor(Number(value || 0))] : entry)))} />
                        <ActionIcon variant="subtle" color="red" disabled={disabled || goals.length <= 1} aria-label="Remove goal" onClick={() => setMap(['effort', 'goals'], goals.filter((_, i) => i !== index))}><IconTrash size={16} /></ActionIcon>
                      </Group>
                    ))}
                    {goals.length < MAX_GOALS && (
                      <Button size="xs" variant="light" w="fit-content" leftSection={<IconPlus size={14} />} disabled={disabled}
                        onClick={() => { const next = goodOptions.find((option) => !goals.some(([key]) => key === option)); if (next) setMap(['effort', 'goals'], [...goals, [next, 100]]); }}>Add goal</Button>
                    )}
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Tiers</Text>
                    <Text size="sm" c="dimmed">Up to {MAX_TIERS} tiers. The factor must rise from tier to tier, and the bonuses of all reached tiers add up.</Text>
                    {tiers.map((tier, index) => {
                      const at = ['effort', 'tiers', index];
                      return (
                        <Group key={index} gap="xs" align="flex-end" wrap="nowrap">
                          <TextInput label={index === 0 ? 'Name' : undefined} value={String(tier?.name ?? '')} disabled={disabled} style={{ flex: 1 }} onChange={(event) => setIn([...at, 'name'], event.currentTarget.value)} />
                          <NumberInput label={index === 0 ? 'Factor' : undefined} value={Number(tier?.factor ?? 1)} min={0.1} max={100} step={0.5} decimalScale={2} disabled={disabled} style={{ width: 110 }} onChange={(value) => setIn([...at, 'factor'], Math.round(Number(value || 0) * 100) / 100)} />
                          <NumberInput label={index === 0 ? 'Chest room' : undefined} value={Number(tier?.chestCapacity ?? 0)} min={0} max={1000000} allowDecimal={false} disabled={disabled} style={{ width: 130 }} onChange={(value) => setIn([...at, 'chestCapacity'], Math.floor(Number(value || 0)))} />
                          <NumberInput label={index === 0 ? 'Node production' : undefined} value={Number(tier?.nodeProduction ?? 0)} min={0} max={10} step={0.05} decimalScale={2} disabled={disabled} style={{ width: 140 }} onChange={(value) => setIn([...at, 'nodeProduction'], Math.round(Number(value || 0) * 100) / 100)} />
                          <NumberInput label={index === 0 ? 'Upgrade discount' : undefined} value={Number(tier?.upgradeDiscount ?? 0)} min={0} max={0.9} step={0.05} decimalScale={2} disabled={disabled} style={{ width: 140 }} onChange={(value) => setIn([...at, 'upgradeDiscount'], Math.round(Number(value || 0) * 100) / 100)} />
                          <ActionIcon variant="subtle" color="red" mb={6} disabled={disabled || tiers.length <= 1} aria-label="Remove tier" onClick={() => deleteIn(at)}><IconTrash size={16} /></ActionIcon>
                        </Group>
                      );
                    })}
                    <Text size="xs" c="dimmed">Chest room: extra war chest capacity per good. Node production: 0.1 = +10% from held nodes. Upgrade discount: share taken off front depot upgrades.</Text>
                    {tiers.length < MAX_TIERS && (
                      <Button size="xs" variant="light" w="fit-content" leftSection={<IconPlus size={14} />} disabled={disabled}
                        onClick={() => setIn(['effort', 'tiers'], [...tiers, { name: `Tier ${tiers.length + 1}`, factor: Number(tiers[tiers.length - 1]?.factor ?? 0) + 1, chestCapacity: 0, nodeProduction: 0, upgradeDiscount: 0 }])}>Add tier</Button>
                    )}
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <SimpleGrid cols={{ base: 1, md: 2 }}>
                    {numberField(['effort', 'dailyTownCap'], 'Daily cap per town', 'Goods each town may give per day. 0 = no limit.', 0, 1000000)}
                    {numberField(['effort', 'leaderFactor'], 'Leader factor', 'The alliance with the highest war score needs this much more from tier 2 on.', 1, 10, true, 0.05)}
                  </SimpleGrid>
                </Paper>
              </Stack>
            </Tabs.Panel>

            <Tabs.Panel value="tracks" pt="md">
              <Stack gap="md">
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Points per event</Text>
                    <SimpleGrid cols={{ base: 1, md: 3 }}>
                      {EVENTS.map((event) => numberField(['tracks', 'points', event.key], event.label, event.help, 0, 100000))}
                    </SimpleGrid>
                  </Stack>
                </Paper>
                <SimpleGrid cols={{ base: 1, md: 2 }}>
                  {TRACKS.map((track) => {
                    const titles: Array<[number, string]> = isObject(data.tracks?.titles?.[track.key]) ? Object.entries(data.tracks.titles[track.key]).map(([points, title]) => [Number(points), String(title ?? '')]) : [];
                    const path = ['tracks', 'titles', track.key];
                    return (
                      <Paper key={track.key} p="md" withBorder className="slotBox">
                        <Stack gap="xs">
                          <Text fw={700}>{track.label} titles</Text>
                          <Text size="xs" c="dimmed">Titles by points reached in the current war season.</Text>
                          {titles.map(([points, title], index) => (
                            <Group key={index} gap="xs" wrap="nowrap">
                              <NumberInput value={points} min={0} max={999999999} allowDecimal={false} disabled={disabled} style={{ width: 120 }}
                                onChange={(value) => setMap(path, titles.map((entry, i) => (i === index ? [Math.floor(Number(value || 0)), entry[1]] : entry)))} />
                              <TextInput value={title} disabled={disabled} style={{ flex: 1 }} onChange={(event) => { const text = event.currentTarget.value; setMap(path, titles.map((entry, i) => (i === index ? [entry[0], text] : entry))); }} />
                              <ActionIcon variant="subtle" color="red" disabled={disabled} aria-label="Remove title" onClick={() => setMap(path, titles.filter((_, i) => i !== index))}><IconTrash size={16} /></ActionIcon>
                            </Group>
                          ))}
                          <Button size="xs" variant="light" w="fit-content" leftSection={<IconPlus size={14} />} disabled={disabled}
                            onClick={() => setMap(path, [...titles, [(titles[titles.length - 1]?.[0] ?? 0) + 100, 'New title']])}>Add title</Button>
                        </Stack>
                      </Paper>
                    );
                  })}
                </SimpleGrid>
              </Stack>
            </Tabs.Panel>

            <Tabs.Panel value="council" pt="md">
              <Paper p="md" withBorder className="slotBox">
                <Stack gap="sm">
                  <Text size="sm" c="dimmed">An alliance meta can end with the action <code>faction_war_council: buff=guard_health; alliance=0</code> (or <code>buff=repairs</code>). The buff waits for the alliance's next war night, lasts that night and then ends. Failing a meta never takes one away.</Text>
                  <SimpleGrid cols={{ base: 1, md: 2 }}>
                    {numberField(['council', 'guardHealth'], 'Guard health bonus', 'Share added to objective guard health, 0.1 = +10%. 0 to 1.', 0, 1, true, 0.05)}
                    {numberField(['council', 'repairSaving'], 'Free repairs', 'Share of castle blocks repaired without using supplies. 0 to 0.9.', 0, 0.9, true, 0.05)}
                  </SimpleGrid>
                </Stack>
              </Paper>
            </Tabs.Panel>

            <Tabs.Panel value="chronicle" pt="md">
              <Paper p="md" withBorder className="slotBox">
                <Stack gap="sm">
                  <Text size="sm" c="dimmed">Once a week the server sums up the week's battles, raids, deliveries, track leaders and war effort tiers, broadcasts it, saves it and posts it in German to Discord.</Text>
                  <Switch label="Publish the weekly chronicle" checked={data.chronicle?.enabled !== false} disabled={disabled} onChange={(event) => setIn(['chronicle', 'enabled'], event.currentTarget.checked)} />
                  <SimpleGrid cols={{ base: 1, md: 3 }}>
                    <Select label="Day" description="Server time." data={DAYS} value={String(data.chronicle?.day ?? 'SUNDAY').toUpperCase()} disabled={disabled} onChange={(value) => value && setIn(['chronicle', 'day'], value)} />
                    {numberField(['chronicle', 'hour'], 'Hour', '0 to 23, server time.', 0, 23)}
                    <TextInput label="Discord channel ID" description="Leave empty to only broadcast and save." value={String(data.chronicle?.discordChannelId ?? '')} disabled={disabled} onChange={(event) => setIn(['chronicle', 'discordChannelId'], event.currentTarget.value.trim())} />
                  </SimpleGrid>
                </Stack>
              </Paper>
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

function validate(data: Data, resources: string[], materials: string[]): string[] {
  const hints: string[] = [];
  const knownResource = (key: string) => resources.length === 0 || resources.includes(key.toLowerCase());
  const number = (raw: unknown, path: string, min: number, max: number, whole: boolean) => {
    if (raw === undefined || raw === null) return;
    if (typeof raw !== 'number' || !Number.isFinite(raw) || (whole && !Number.isInteger(raw))) { hints.push(`${path} must be ${whole ? 'a whole number' : 'a number'}.`); return; }
    if (raw < min || raw > max) hints.push(`${path} must be between ${min} and ${max}.`);
  };

  if (data.nodes !== undefined && !isObject(data.nodes)) hints.push('nodes must be a section of node types.');
  if (isObject(data.nodes)) {
    for (const [id, node] of Object.entries<any>(data.nodes)) {
      if (!isObject(node)) { hints.push(`nodes.${id} must be a section.`); continue; }
      if (!/^[a-z0-9_]+$/.test(id)) hints.push(`nodes.${id}: IDs use lower case letters, digits and _ only.`);
      if (node.icon !== undefined && materials.length > 0 && !materials.includes(String(node.icon).toUpperCase())) hints.push(`nodes.${id}: unknown icon '${node.icon}'.`);
      let produces = false;
      if (isObject(node.production)) {
        for (const [key, value] of Object.entries(node.production)) {
          if (!knownResource(key)) hints.push(`nodes.${id}.production: unknown resource '${key}'.`);
          else if (typeof value !== 'number' || !Number.isInteger(value) || value < 0 || value > 100000) hints.push(`nodes.${id}.production.${key} must be a whole number from 0 to 100000.`);
          else if (value > 0) produces = true;
        }
      }
      const palettes = Array.isArray(node.palettes) ? node.palettes : [];
      if (node.palettes !== undefined && !Array.isArray(node.palettes)) hints.push(`nodes.${id}.palettes must be a list of palette IDs.`);
      if (!produces && palettes.length === 0) hints.push(`nodes.${id} neither produces goods nor opens a palette.`);
    }
  }

  const goals = data.effort?.goals;
  if (!isObject(goals) || Object.keys(goals).length === 0) hints.push('effort.goals must list at least one good.');
  else {
    if (Object.keys(goals).length > MAX_GOALS) hints.push(`effort.goals can list at most ${MAX_GOALS} goods.`);
    for (const [key, value] of Object.entries(goals)) {
      if (key.toLowerCase() !== SUPPLIES && !knownResource(key)) hints.push(`effort.goals: unknown good '${key}'.`);
      else if (typeof value !== 'number' || !Number.isInteger(value) || value < 1 || value > 10000000) hints.push(`effort.goals.${key} must be a whole number from 1 to 10000000.`);
    }
  }
  const tiers = Array.isArray(data.effort?.tiers) ? data.effort.tiers : [];
  if (tiers.length === 0) hints.push('effort.tiers must list at least one tier.');
  if (tiers.length > MAX_TIERS) hints.push(`effort.tiers can list at most ${MAX_TIERS} tiers.`);
  let previous = 0;
  tiers.forEach((tier: any, index: number) => {
    const at = `effort.tiers[${index + 1}]`;
    if (typeof tier?.name !== 'string' || !tier.name.trim()) hints.push(`${at} needs a name.`);
    if (typeof tier?.factor !== 'number' || tier.factor <= 0) hints.push(`${at}.factor must be a positive number.`);
    else if (tier.factor <= previous) hints.push(`${at}.factor must be larger than the tier before it.`);
    else previous = tier.factor;
    number(tier?.chestCapacity, `${at}.chestCapacity`, 0, 1000000, true);
    number(tier?.nodeProduction, `${at}.nodeProduction`, 0, 10, false);
    number(tier?.upgradeDiscount, `${at}.upgradeDiscount`, 0, 0.9, false);
  });
  number(data.effort?.dailyTownCap, 'effort.dailyTownCap', 0, 1000000, true);
  number(data.effort?.leaderFactor, 'effort.leaderFactor', 1, 10, false);

  for (const event of EVENTS) number(data.tracks?.points?.[event.key], `tracks.points.${event.key}`, 0, 100000, true);
  if (isObject(data.tracks?.points)) {
    for (const key of Object.keys(data.tracks.points)) if (key !== 'paletteStack' && !EVENTS.some((event) => event.key === key)) hints.push(`tracks.points: unknown event '${key}'.`);
  }
  if (isObject(data.tracks?.titles)) {
    for (const [trackKey, titles] of Object.entries<any>(data.tracks.titles)) {
      if (!TRACKS.some((track) => track.key === trackKey)) { hints.push(`tracks.titles: unknown track '${trackKey}'.`); continue; }
      if (!isObject(titles)) { hints.push(`tracks.titles.${trackKey} must map points to titles.`); continue; }
      for (const [key, title] of Object.entries(titles)) {
        if (!/^\d{1,9}$/.test(key)) hints.push(`tracks.titles.${trackKey}: '${key}' must be a whole number of points.`);
        else if (!String(title ?? '').trim()) hints.push(`tracks.titles.${trackKey}.${key} needs a title.`);
      }
    }
  }

  const day = data.chronicle?.day;
  if (day !== undefined && !DAYS.includes(String(day).toUpperCase())) hints.push('chronicle.day must be a weekday like SUNDAY.');
  number(data.chronicle?.hour, 'chronicle.hour', 0, 23, true);
  number(data.council?.guardHealth, 'council.guardHealth', 0, 1, false);
  number(data.council?.repairSaving, 'council.repairSaving', 0, 0.9, false);
  const channel = String(data.chronicle?.discordChannelId ?? '');
  if (channel.trim() && !/^\d{5,25}$/.test(channel.trim())) hints.push('chronicle.discordChannelId must be a Discord channel ID (digits only) or empty.');
  return Array.from(new Set(hints));
}

function isObject(value: unknown): value is Data {
  return !!value && typeof value === 'object' && !Array.isArray(value);
}

function get(data: Data, path: Path): unknown {
  let current: any = data;
  for (const key of path) {
    if (!current || typeof current !== 'object') return undefined;
    current = current[key];
  }
  return current;
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: isObject(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
