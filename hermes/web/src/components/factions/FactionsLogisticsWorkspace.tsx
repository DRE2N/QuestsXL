import { useMemo } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Group, NumberInput, Paper, ScrollArea, SimpleGrid, Stack, Tabs, Text, Title } from '@mantine/core';
import { IconPlus, IconTrash } from '@tabler/icons-react';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;
type Field = { path: string[]; label: string; help: string; min: number; max: number; decimal?: boolean; step?: number; fallback?: number };

const MAX_SHARE_OPTIONS = 4;
const SECTIONS: Array<{ title: string; help: string; fields: Field[] }> = [
  {
    title: 'Muster orders',
    help: 'Factions pick a front and a share per good in the ledger (War tab). Caravans leave the alliance capital on this timer.',
    fields: [
      { path: ['muster', 'dispatchIntervalMinutes'], label: 'Minutes between caravans', help: 'Per faction.', min: 5, max: 1440 },
      { path: ['muster', 'minCargoPerCaravan'], label: 'Minimum cargo', help: 'A caravan waits until it carries at least this many goods.', min: 1, max: 100000 },
      { path: ['muster', 'maxCargoPerCaravan'], label: 'Maximum cargo', help: 'Goods and supplies together, per caravan.', min: 1, max: 100000 }
    ]
  },
  {
    title: 'Caravans',
    help: 'The carrier players escort and raid while it travels.',
    fields: [
      { path: ['caravan', 'blocksPerMinute'], label: 'Blocks per minute', help: 'Speed while no player is near. Where players are, it walks.', min: 10, max: 1000, step: 10, fallback: 120 },
      { path: ['caravan', 'health'], label: 'Health', help: 'A player at level 20 has about 4,000.', min: 1, max: 100000 },
      { path: ['caravan', 'strongerCaravansHealthBonus'], label: '"Stronger caravans" bonus', help: '0.5 = +50% health for alliances with the policy.', min: 0, max: 10, decimal: true, step: 0.05 }
    ]
  },
  {
    title: 'Raids',
    help: 'When enemy players destroy a caravan.',
    fields: [
      { path: ['raid', 'lootShare'], label: 'Loot share', help: 'Share of the cargo moved to the raiders\' nearest front depot. 0 destroys it all.', min: 0, max: 1, decimal: true, step: 0.05 },
      { path: ['raid', 'warScore'], label: 'War score', help: 'For the raiding alliance, while the phase counts score.', min: 0, max: 1000 }
    ]
  },
  {
    title: 'Escorts',
    help: 'Players near a caravan when it arrives.',
    fields: [
      { path: ['escort', 'radius'], label: 'Radius (blocks)', help: 'Alliance players this close to the arriving caravan count as escorts.', min: 1, max: 128 },
      { path: ['escort', 'warScore'], label: 'War score', help: 'For the alliance when an escorted caravan arrives.', min: 0, max: 1000 }
    ]
  },
  {
    title: 'Camps',
    help: 'On war nights, a held camp sends supplies to the tower or castle of its alliance that needs them most.',
    fields: [
      { path: ['camps', 'supplies'], label: 'Supplies per caravan', help: '0 = camps send nothing.', min: 0, max: 100000, step: 10, fallback: 40 },
      { path: ['camps', 'intervalMinutes'], label: 'Minutes between caravans', help: 'Per camp.', min: 1, max: 1440, fallback: 10 }
    ]
  },
  {
    title: 'War chest',
    help: 'The alliance store fed by town donations, quest rewards (faction_war_supply action) and disbanded towns. Faction leaders send it to a front from the ledger (War > War chest).',
    fields: [
      { path: ['warChest', 'capacity'], label: 'Capacity per good', help: 'Most of each good, and of supplies, one alliance’s chest holds.', min: 0, max: 1000000 },
      { path: ['warChest', 'dailyPlayerCap'], label: 'Daily cap per player', help: 'Goods one player can add per day through quest and dungeon rewards. 0 turns PvE war supply off.', min: 0, max: 100000 },
      { path: ['warChest', 'disbandedTownShare'], label: 'Disbanded town share', help: 'Share of a disbanded town’s war goods and rations that goes into the chest. 1 = all.', min: 0, max: 1, decimal: true, step: 0.05 }
    ]
  }
];
const FIELDS = SECTIONS.flatMap((section) => section.fields);

/**
 * Editor for plugins/Factions/war/logistics.yml: muster order timing, caravan health, raid loot
 * escort rewards and the alliance war chest. Mirrors LogisticsConfig.validate.
 */
export function FactionsLogisticsWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const hints = validate(data);

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: Array<string | number>, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };
  const shares: number[] = Array.isArray(data.muster?.shareOptions) ? data.muster.shareOptions.map((value: unknown) => Number(value)) : [];
  const setShares = (values: number[]) => {
    const doc = parseDocument(yaml || '{}');
    const node = doc.createNode(values);
    node.flow = true;
    doc.setIn(['muster', 'shareOptions'], node);
    onYamlChange(doc.toString());
  };

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'logistics.yml'}</Title>
            <Text c="dimmed" size="sm">Automatic supply caravans, raids, escorts and the war chest</Text>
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
                <Alert variant="light" title="Caravan routes">Caravans find their own way along the roads, just like the navigation on the map. There is nothing to set up. They start in the capital of the alliance, which is its largest city.</Alert>
                {SECTIONS.map((section) => (
                  <Paper key={section.title} p="md" withBorder className="slotBox">
                    <Stack gap="sm">
                      <Text fw={700}>{section.title}</Text>
                      <Text size="sm" c="dimmed">{section.help}</Text>
                      <SimpleGrid cols={{ base: 1, md: 3 }}>
                        {section.fields.map((field) => (
                          <NumberInput key={field.path.join('.')} label={field.label} description={field.help} value={Number(get(data, field.path) ?? field.fallback ?? 0)}
                            min={field.min} max={field.max} step={field.step ?? 1} decimalScale={field.decimal ? 2 : 0} allowDecimal={!!field.decimal} disabled={disabled}
                            onChange={(value) => {
                              const number = Number(value || 0);
                              setIn(field.path, field.decimal ? Math.round(number * 100) / 100 : Math.floor(number));
                            }} />
                        ))}
                        {section.title === 'Muster orders' && (
                          <Box>
                            <Text size="sm" fw={500}>Share buttons (%)</Text>
                            <Text size="xs" c="dimmed" mb={4}>Options per good in the ledger, 1 to {MAX_SHARE_OPTIONS}.</Text>
                            <Stack gap={4}>
                              {shares.map((share, index) => (
                                <Group key={index} gap="xs" wrap="nowrap">
                                  <NumberInput value={share} min={0} max={100} allowDecimal={false} disabled={disabled} style={{ flex: 1 }}
                                    onChange={(value) => setShares(shares.map((s, i) => (i === index ? Math.floor(Number(value || 0)) : s)))} />
                                  <ActionIcon variant="subtle" color="red" disabled={disabled || shares.length <= 1} aria-label="Remove share" onClick={() => setShares(shares.filter((_, i) => i !== index))}><IconTrash size={16} /></ActionIcon>
                                </Group>
                              ))}
                              {shares.length < MAX_SHARE_OPTIONS && (
                                <Button size="xs" variant="light" leftSection={<IconPlus size={14} />} disabled={disabled}
                                  onClick={() => setShares([...shares, Math.min(100, (shares[shares.length - 1] ?? 0) + 25)])}>Add share</Button>
                              )}
                            </Stack>
                          </Box>
                        )}
                      </SimpleGrid>
                    </Stack>
                  </Paper>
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

function validate(data: Data): string[] {
  const hints: string[] = [];
  for (const field of FIELDS) {
    const path = field.path.join('.');
    const raw = get(data, field.path);
    if (raw === undefined && field.fallback !== undefined) continue;
    if (raw === undefined) { hints.push(`Missing '${path}'.`); continue; }
    const value = Number(raw);
    if (typeof raw !== 'number' || !Number.isFinite(value) || (!field.decimal && !Number.isInteger(value))) { hints.push(`${path} must be ${field.decimal ? 'a number' : 'a whole number'}.`); continue; }
    if (value < field.min || value > field.max) hints.push(`${path} must be between ${field.min} and ${field.max}.`);
  }
  const min = Number(get(data, ['muster', 'minCargoPerCaravan']));
  const max = Number(get(data, ['muster', 'maxCargoPerCaravan']));
  if (Number.isInteger(min) && Number.isInteger(max) && min > max) hints.push('muster.minCargoPerCaravan must not be larger than muster.maxCargoPerCaravan.');
  const shares = get(data, ['muster', 'shareOptions']);
  if (!Array.isArray(shares)) hints.push(`muster.shareOptions must be a list of 1 to ${MAX_SHARE_OPTIONS} percentages.`);
  else {
    if (shares.length === 0 || shares.length > MAX_SHARE_OPTIONS) hints.push(`muster.shareOptions must contain 1 to ${MAX_SHARE_OPTIONS} percentages.`);
    const seen = new Set<number>();
    for (const share of shares) {
      if (typeof share !== 'number' || !Number.isInteger(share) || share < 0 || share > 100) hints.push(`muster.shareOptions: '${share}' must be a whole percentage from 0 to 100.`);
      else if (seen.has(share)) hints.push(`muster.shareOptions: ${share} is listed twice.`);
      else seen.add(share);
    }
  }
  return Array.from(new Set(hints));
}

function get(data: Data, path: string[]): unknown {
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
    return { data: parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
