import { useMemo } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Group, NumberInput, Paper, ScrollArea, Select, SimpleGrid, Stack, Switch, Table, Tabs, Text, Title } from '@mantine/core';
import { parseDocument } from 'yaml';
import type { AssetCatalog } from '../../api/types';
import { humanize } from '../../model/labels';
import { AssetMultiSelect, AssetSelect } from '../fields/AssetSelect';
import { RawYamlEditor } from '../fields/RawYamlEditor';
import { craftingItems } from '../hephaestus/HephaestusWorkspace';
import { deliveryItem, deliveryProblems } from './deliveries';
import { RESOURCES, resourceProblem } from './factionsResources';
import { projectProblems } from './projects';
import { TownProjects } from './TownProjects';

type Data = Record<string, any>;

/**
 * Editor for plugins/Factions/war/economy.yml: offline safety, territory upkeep, the member economy view and
 * the items members can deliver. Mirrors EconomyRules.validate.
 */
export function FactionsEconomyWorkspace({ selectedPath, yaml, assets, disabled, onYamlChange }: { selectedPath: string; yaml: string; assets: AssetCatalog; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const upkeep: Data = data.upkeep && typeof data.upkeep === 'object' ? data.upkeep : {};
  const disbanding: Data = data.disbanding && typeof data.disbanding === 'object' ? data.disbanding : {};
  const town: Data = data.townContracts && typeof data.townContracts === 'object' ? data.townContracts : {};
  const deliveries: Data = data.deliveries && typeof data.deliveries === 'object' ? data.deliveries : {};
  const items = craftingItems(assets);
  const known = useMemo(() => new Set(items.map(({ value }) => value)), [items]);
  const hidden = Array.isArray(data.hiddenResources) ? data.hiddenResources.map((resource: unknown) => String(resource).toUpperCase()) : [];
  const hints = validate(data, known);

  const setIn = (path: Array<string>, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };
  const deleteIn = (path: Array<string>) => {
    const doc = parseDocument(yaml || '{}');
    doc.deleteIn(path);
    onYamlChange(doc.toString());
  };
  const renameDelivery = (from: string, to: string) => {
    if (!to || to === from || to in deliveries) return;
    const doc = parseDocument(yaml || '{}');
    const entry = deliveries[from];
    doc.deleteIn(['deliveries', from]);
    doc.setIn(['deliveries', to], doc.createNode(entry));
    onYamlChange(doc.toString());
  };
  const unused = RESOURCES.filter((resource) => !(resource in deliveries));

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'economy.yml'}</Title>
            <Text c="dimmed" size="sm">Town economy rules</Text>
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
              <Tabs.Tab value="deliveries">Deliveries</Tabs.Tab>
              <Tabs.Tab value="contracts">Town contracts</Tabs.Tab>
              <Tabs.Tab value="projects">Town projects</Tabs.Tab>
              <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
            </Tabs.List>
            <Tabs.Panel value="editor" pt="md">
              <Stack gap="md">
                {hints.length > 0 && <Alert color="red" variant="light" title="Problems">{hints.map((hint) => <Text key={hint} size="sm">{hint}</Text>)}</Alert>}
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Away from the game</Text>
                    <Text size="sm" c="dimmed">When on, unmet needs only cost bonuses: less tax and no promotions. Citizens are never demoted for it, and revolts only start while a member of the town is online. A town left alone for weeks stays where it was.</Text>
                    <Switch label="Offline-safe economy" checked={data.offlineSafe !== false} disabled={disabled} onChange={(event) => setIn(['offlineSafe'], event.currentTarget.checked)} />
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Member view</Text>
                    <Text size="sm" c="dimmed">Members who are not leaders or officers see three numbers (prosperity, alliance war supplies, perks) and one task: deliver the good the town lacks most. Leaders and officers keep the full economy pages; anyone can open them with /f economy full.</Text>
                    <Switch label="Short view for members" checked={data.memberView !== false} disabled={disabled} onChange={(event) => setIn(['memberView'], event.currentTarget.checked)} />
                    <NumberInput label="Items per delivery click" description="Most items taken from a player at once." value={Number(data.deliveryBatch ?? 64)} min={1} max={2304} disabled={disabled}
                      onChange={(value) => setIn(['deliveryBatch'], Math.floor(Number(value || 1)))} maw={260} />
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Unfinished goods</Text>
                    <AssetMultiSelect label="Hidden from players" hint="Menus leave these goods out, unless a town still has some, and no building costs them. Take one out of the list when it is ready." placeholder="None" choices={RESOURCES.map((resource) => ({ value: resource, label: humanize(resource) }))} value={hidden} disabled={disabled}
                      onChange={(next) => next.length > 0 ? setIn(['hiddenResources'], next) : deleteIn(['hiddenResources'])} />
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Group gap="xs"><Text fw={700}>Territory upkeep</Text><Badge color={upkeep.enabled === true ? 'green' : 'gray'} variant="light">{upkeep.enabled === true ? 'on' : 'off'}</Badge></Group>
                    <Text size="sm" c="dimmed">Each economy cycle a town pays Herone for land beyond its free regions: cost per region × (regions − free regions) ^ growth. A town that cannot pay produces less in that cycle; nothing else is lost.</Text>
                    <Switch label="Charge upkeep" checked={upkeep.enabled === true} disabled={disabled} onChange={(event) => setIn(['upkeep', 'enabled'], event.currentTarget.checked)} />
                    <SimpleGrid cols={{ base: 1, md: 4 }}>
                      <NumberInput label="Free regions" value={Number(upkeep.freeRegions ?? 3)} min={0} max={1000} disabled={disabled} onChange={(value) => setIn(['upkeep', 'freeRegions'], Math.floor(Number(value || 0)))} />
                      <NumberInput label="Herone per region" value={Number(upkeep.heronePerRegion ?? 25)} min={0} max={100000} decimalScale={2} disabled={disabled} onChange={(value) => setIn(['upkeep', 'heronePerRegion'], Number(value || 0))} />
                      <NumberInput label="Growth" description="1 = linear" value={Number(upkeep.growth ?? 1.3)} min={1} max={3} step={0.05} decimalScale={2} disabled={disabled} onChange={(value) => setIn(['upkeep', 'growth'], Number(value || 1))} />
                      <NumberInput label="Unpaid production loss" description="0.25 = 25 % less" value={Number(upkeep.unpaidProductionPenalty ?? 0.25)} min={0} max={1} step={0.05} decimalScale={2} disabled={disabled} onChange={(value) => setIn(['upkeep', 'unpaidProductionPenalty'], Number(value || 0))} />
                    </SimpleGrid>
                    <Text size="sm" c="dimmed">Examples (regions → Herone per cycle): {[2, 4, 6, 10, 15, 25].map((regions) => `${regions} → ${upkeepCost(upkeep, regions)}`).join(' · ')}</Text>
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Group gap="xs"><Text fw={700}>Abandoned towns</Text><Badge color={disbanding.enabled === true ? 'green' : 'gray'} variant="light">{disbanding.enabled === true ? 'on' : 'off'}</Badge></Group>
                    <Text size="sm" c="dimmed">A town where no member has been online for the set number of days pays upkeep every cycle, even if territory upkeep is off, and the amount grows each further week. When the treasury cannot pay, the town disbands: its stock goes to the alliance war chest, only former members may claim its land during the protection period, and the buildings stay as ruins anyone can claim and repair. Unclaimed ruins are returned to the original terrain afterwards.</Text>
                    <Switch label="Disband abandoned towns" checked={disbanding.enabled === true} disabled={disabled} onChange={(event) => setIn(['disbanding', 'enabled'], event.currentTarget.checked)} />
                    <SimpleGrid cols={{ base: 1, md: 3 }}>
                      <NumberInput label="Days without a member online" value={Number(disbanding.inactiveDays ?? 21)} min={7} max={365} disabled={disabled} onChange={(value) => setIn(['disbanding', 'inactiveDays'], Math.floor(Number(value || 21)))} />
                      <NumberInput label="Minimum upkeep (Herone)" value={Number(disbanding.minimumUpkeep ?? 25)} min={0} max={100000} disabled={disabled} onChange={(value) => setIn(['disbanding', 'minimumUpkeep'], Number(value || 0))} />
                      <NumberInput label="Increase per week" description="0.5 = +50 % per week" value={Number(disbanding.escalationPerWeek ?? 0.5)} min={0} max={10} step={0.1} decimalScale={2} disabled={disabled} onChange={(value) => setIn(['disbanding', 'escalationPerWeek'], Number(value || 0))} />
                      <NumberInput label="Former members' protection (days)" value={Number(disbanding.protectionDays ?? 14)} min={0} max={365} disabled={disabled} onChange={(value) => setIn(['disbanding', 'protectionDays'], Math.floor(Number(value || 0)))} />
                      <NumberInput label="Ruins last (days)" value={Number(disbanding.ruinDays ?? 90)} min={0} max={3650} disabled={disabled} onChange={(value) => setIn(['disbanding', 'ruinDays'], Math.floor(Number(value || 0)))} />
                      <Switch mt="xl" label="Return unclaimed ruins to nature" checked={disbanding.renature !== false} disabled={disabled} onChange={(event) => setIn(['disbanding', 'renature'], event.currentTarget.checked)} />
                    </SimpleGrid>
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="xs">
                    <Text fw={700}>Town policies</Text>
                    <Text size="sm" c="dimmed">Buildings grant policies with the AddPolicy effect (Buildings editor, parameter "policy"). Town policies that work with these rules:</Text>
                    <Text size="sm"><b>LIGHT_UPKEEP</b>: 25 % less territory upkeep · <b>CALM_CITIZENS</b>: 25 % less unrest · <b>BUSTLING_MARKETS</b>: 15 % more tax income · <b>REDUCE_TAXES</b>: 20 % lower region tax · <b>INCREASE_RESOURCE_PRODUCTION</b>: 20 % more production</Text>
                  </Stack>
                </Paper>
              </Stack>
            </Tabs.Panel>
            <Tabs.Panel value="deliveries" pt="md">
              <Stack gap="sm">
                <Text size="sm" c="dimmed">Items members can hand in for a town resource. The member view asks for the delivered resource with the largest shortage. Items with a name of their own are taken as well. For our iron and copper ingots, the vanilla ones count too. Items from the builder's depot need at least as many per unit as the depot gives for it; the server raises lower numbers.</Text>
                <Table withTableBorder>
                  <Table.Thead><Table.Tr><Table.Th>Resource</Table.Th><Table.Th>Item</Table.Th><Table.Th>Items per unit</Table.Th><Table.Th /></Table.Tr></Table.Thead>
                  <Table.Tbody>
                    {Object.keys(deliveries).map((key) => {
                      const entry: Data = deliveries[key] && typeof deliveries[key] === 'object' ? deliveries[key] : {};
                      return (
                        <Table.Tr key={key}>
                          <Table.Td><Select data={[key, ...unused]} value={key} disabled={disabled} searchable onChange={(value) => value && renameDelivery(key, value)} /></Table.Td>
                          <Table.Td><AssetSelect label={`Item for ${humanize(key)}`} hideLabel opens="hephaestusItems" placeholder="Choose an item" choices={items} value={deliveryItem(entry.item)} disabled={disabled} onChange={(item) => item !== deliveryItem(entry.item) && setIn(['deliveries', key, 'item'], item)} /></Table.Td>
                          <Table.Td><NumberInput value={Number(entry.itemsPerUnit ?? 1)} min={1} max={2304} disabled={disabled} onChange={(value) => setIn(['deliveries', key, 'itemsPerUnit'], Math.floor(Number(value || 1)))} /></Table.Td>
                          <Table.Td><ActionIcon color="red" variant="subtle" disabled={disabled} onClick={() => deleteIn(['deliveries', key])} aria-label="Remove">✕</ActionIcon></Table.Td>
                        </Table.Tr>
                      );
                    })}
                  </Table.Tbody>
                </Table>
                <Group>
                  <Button variant="light" disabled={disabled || unused.length === 0} onClick={() => setIn(['deliveries', unused[0]], { item: '', itemsPerUnit: 1 })}>Add delivery</Button>
                </Group>
              </Stack>
            </Tabs.Panel>
            <Tabs.Panel value="contracts" pt="md">
              <Paper p="md" withBorder className="slotBox">
                <Stack gap="sm">
                  <Text size="sm" c="dimmed">Leaders and officers can ask for goods on the contract boards. Players of the alliance deliver them and are paid from the town treasury. The goods are those listed under Deliveries.</Text>
                  <Switch label="Towns can post contracts" checked={town.enabled !== false} disabled={disabled} onChange={(event) => setIn(['townContracts', 'enabled'], event.currentTarget.checked)} />
                  <SimpleGrid cols={{ base: 1, md: 2 }}>
                    <NumberInput label="Open contracts per town" value={Number(town.perTown ?? 5)} min={1} max={100} disabled={disabled} onChange={(value) => setIn(['townContracts', 'perTown'], Math.floor(Number(value || 1)))} />
                    <NumberInput label="Days until a contract ends" description="What is left of the reward goes back to the town." value={Number(town.days ?? 7)} min={1} max={60} disabled={disabled} onChange={(value) => setIn(['townContracts', 'days'], Math.floor(Number(value || 1)))} />
                    <NumberInput label="Most units per contract" value={Number(town.maximumUnits ?? 1000)} min={1} max={100000} disabled={disabled} onChange={(value) => setIn(['townContracts', 'maximumUnits'], Math.floor(Number(value || 1)))} />
                    <NumberInput label="Most Herone per unit" description="Keeps officers from emptying the treasury for a friend." value={Number(town.maximumPerUnit ?? 20)} min={0.01} max={10000} decimalScale={2} disabled={disabled} onChange={(value) => setIn(['townContracts', 'maximumPerUnit'], Number(value || 0.01))} />
                  </SimpleGrid>
                </Stack>
              </Paper>
            </Tabs.Panel>
            <Tabs.Panel value="projects" pt="md"><TownProjects data={data} disabled={disabled} setIn={setIn} deleteIn={deleteIn} /></Tabs.Panel>
            <Tabs.Panel value="yaml" pt="md">
              <RawYamlEditor value={yaml} disabled={disabled} onChange={onYamlChange} />
            </Tabs.Panel>
          </Tabs>
        )}
      </Box>
    </ScrollArea>
  );
}

function upkeepCost(upkeep: Data, regions: number): number {
  if (upkeep.enabled !== true) return 0;
  const taxed = Math.max(0, regions - Number(upkeep.freeRegions ?? 3));
  return taxed > 0 ? Math.round(Number(upkeep.heronePerRegion ?? 25) * Math.pow(taxed, Number(upkeep.growth ?? 1.3))) : 0;
}

function validate(data: Data, known: ReadonlySet<string>): string[] {
  const problems: string[] = [];
  for (const key of ['offlineSafe', 'memberView']) {
    if (key in data && typeof data[key] !== 'boolean') problems.push(`${key} must be true or false.`);
  }
  if ('deliveryBatch' in data && (!Number.isInteger(data.deliveryBatch) || data.deliveryBatch < 1 || data.deliveryBatch > 2304)) {
    problems.push('deliveryBatch must be a whole number between 1 and 2304.');
  }
  const upkeep = data.upkeep;
  if (upkeep && typeof upkeep === 'object') {
    if ('freeRegions' in upkeep && (!Number.isInteger(upkeep.freeRegions) || upkeep.freeRegions < 0)) problems.push('upkeep.freeRegions must be a whole number of at least 0.');
    if (Number(upkeep.heronePerRegion ?? 25) < 0) problems.push('upkeep.heronePerRegion must be at least 0.');
    const growth = Number(upkeep.growth ?? 1.3);
    if (!(growth >= 1 && growth <= 3)) problems.push('upkeep.growth must be between 1 and 3.');
    const penalty = Number(upkeep.unpaidProductionPenalty ?? 0.25);
    if (!(penalty >= 0 && penalty <= 1)) problems.push('upkeep.unpaidProductionPenalty must be between 0 and 1.');
  }
  const town = data.townContracts;
  if (town && typeof town === 'object') {
    if ('enabled' in town && typeof town.enabled !== 'boolean') problems.push('townContracts.enabled must be true or false.');
    for (const [key, most] of Object.entries({ perTown: 100, days: 60, maximumUnits: 100000 })) {
      if (key in town && (!Number.isInteger(town[key]) || town[key] < 1 || town[key] > most)) problems.push(`townContracts.${key} must be a whole number between 1 and ${most}.`);
    }
    const price = Number(town.maximumPerUnit ?? 20);
    if (!(price >= 0.01 && price <= 10000)) problems.push('townContracts.maximumPerUnit must be between 0.01 and 10000.');
  }
  problems.push(...projectProblems(data.projects));
  const dis = data.disbanding;
  if (dis && typeof dis === 'object') {
    for (const key of ['inactiveDays', 'protectionDays', 'ruinDays']) {
      const min = key === 'inactiveDays' ? 1 : 0;
      if (key in dis && (!Number.isInteger(dis[key]) || dis[key] < min)) problems.push(`disbanding.${key} must be a whole number of at least ${min}.`);
    }
    if (Number(dis.inactiveDays ?? 21) < 7) problems.push('disbanding.inactiveDays below 7 would disband towns of players on a short holiday.');
    if (Number(dis.escalationPerWeek ?? 0.5) < 0) problems.push('disbanding.escalationPerWeek must be at least 0.');
    if (Number(dis.minimumUpkeep ?? 25) < 0) problems.push('disbanding.minimumUpkeep must be at least 0.');
  }
  problems.push(...deliveryProblems(data.deliveries, known));
  if (data.hiddenResources != null && !Array.isArray(data.hiddenResources)) problems.push('hiddenResources must be a list.');
  for (const key of Array.isArray(data.hiddenResources) ? data.hiddenResources : []) {
    const problem = resourceProblem(String(key));
    if (problem) problems.push(`hiddenResources: ${problem}.`);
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
