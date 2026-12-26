import { useMemo } from 'react';
import { Alert, Badge, Box, Button, Group, MultiSelect, NumberInput, Paper, ScrollArea, Select, Stack, Tabs, Text, Title, TextInput } from '@mantine/core';
import { parseDocument, stringify } from 'yaml';
import type { AssetCatalog } from '../../api/types';
import { asRecord, isPlainObject } from '../../lib/values';
import { humanize } from '../../model/labels';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type PaletteData = Record<string, any>;

const MAX_BLOCKS = 45;
const KNOWN_FIELDS = ['displayName', 'icon', 'resource', 'unitsPerStack', 'stackSize', 'dailyFreeStacks', 'heronesPerStack', 'requiredBuilding', 'blocks', 'blockPrices'];

/**
 * Editor for a Factions build palette (plugins/Factions/palettes/<id>.yml).
 * Mirrors the checks in BuildPalette.validate so problems show before publish.
 */
export function FactionsPaletteWorkspace({ selectedPath, yaml, assets, disabled, onYamlChange }: { selectedPath: string; yaml: string; assets: AssetCatalog; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parsePaletteYaml(yaml), [yaml]);
  const data = parsed.data;
  const updateField = (field: string, value: unknown) => {
    const next: PaletteData = { ...data };
    if (value === '' || value === null || value === undefined) delete next[field];
    else next[field] = value;
    onYamlChange(stringify(next));
  };
  const prices = priceRows(data.blockPrices);
  const updatePrices = (rows: PriceRow[]) => updateField('blockPrices', rows.length > 0 ? Object.fromEntries(rows) : undefined);
  // A block that is no longer in the palette cannot keep its price.
  const updateBlocks = (value: string[]) => {
    const kept = prices.filter(([block]) => value.some((other) => materialKey(other) === materialKey(block)));
    const next: PaletteData = { ...data, blocks: value };
    if (kept.length > 0) next.blockPrices = Object.fromEntries(kept);
    else delete next.blockPrices;
    onYamlChange(stringify(next));
  };
  const materialOptions = useMemo(() => Array.from(new Set((assets.materials || []).map((material) => materialKey(material.id)))), [assets.materials]);
  const resourceOptions = (assets.factionsResources || []).map((resource) => ({ value: resource.id, label: resource.label || resource.id }));
  const buildingOptions = (assets.factionsBuildings || []).map((building) => ({ value: building.id, label: building.label || building.id }));
  const blocks = Array.isArray(data.blocks) ? data.blocks.map(String) : [];
  const blockData = useMemo(() => Array.from(new Set([...materialOptions, ...blocks])), [materialOptions, blocks]);
  const hints = validatePalette(data, assets);
  const units = Number(data.unitsPerStack ?? 1);
  const stackSize = Number(data.stackSize ?? 64);
  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'New build palette'}</Title>
            <Text c="dimmed" size="sm">Blocks members can take from the Builder's Depot (/f depot)</Text>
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
                    <Text fw={700}>Palette</Text>
                    <Group grow align="start">
                      <TextInput label="displayName" description="Name shown in the depot menu." value={String(data.displayName ?? '')} disabled={disabled} onChange={(event) => updateField('displayName', event.currentTarget.value)} />
                      <Select label="icon" description="Item shown for this palette in the overview." data={blockData} value={data.icon ? String(data.icon) : null} searchable clearable disabled={disabled} limit={100} onChange={(value) => updateField('icon', value)} />
                    </Group>
                    <Group grow align="start">
                      <Select label="resource" description="Town storage resource that pays for the blocks." data={resourceOptions} value={data.resource ? String(data.resource) : null} searchable disabled={disabled} onChange={(value) => updateField('resource', value)} />
                      <Select label="requiredBuilding" description="The town needs this finished building to open the palette. Leave empty for none." data={buildingOptions} value={data.requiredBuilding ? String(data.requiredBuilding) : null} searchable clearable disabled={disabled} onChange={(value) => updateField('requiredBuilding', value)} />
                    </Group>
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Cost and allowance</Text>
                    <Group grow align="start">
                      <NumberInput label="unitsPerStack" description="Resource units taken from town storage per stack." value={units} min={1} max={10000} disabled={disabled} onChange={(value) => updateField('unitsPerStack', Number(value || 1))} />
                      <NumberInput label="stackSize" description="Blocks handed out per withdrawal (1-64)." value={stackSize} min={1} max={64} disabled={disabled} onChange={(value) => updateField('stackSize', Number(value || 1))} />
                    </Group>
                    <Group grow align="start">
                      <NumberInput label="dailyFreeStacks" description="Free stacks per member per day. The town still pays the resource." value={Number(data.dailyFreeStacks ?? 0)} min={0} max={10000} disabled={disabled} onChange={(value) => updateField('dailyFreeStacks', Number(value || 0))} />
                      <NumberInput label="heronesPerStack" description="Price per stack after the free allowance, paid into the town treasury. 0 disables paid stacks." value={Number(data.heronesPerStack ?? 0)} min={0} max={1000000} disabled={disabled} onChange={(value) => updateField('heronesPerStack', Number(value || 0))} />
                    </Group>
                    <Text size="sm" c="dimmed">One stack: {stackSize} blocks for {units} {String(data.resource ?? 'resource')}.</Text>
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Blocks</Text>
                    <MultiSelect description={`Placeable blocks in this palette (1-${MAX_BLOCKS}). Each one is a slot in the depot menu.`} data={blockData} value={blocks} searchable clearable disabled={disabled} limit={100} maxValues={MAX_BLOCKS} onChange={updateBlocks} />
                    <Text size="sm" c="dimmed">{blocks.length} / {MAX_BLOCKS} blocks</Text>
                  </Stack>
                </Paper>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text fw={700}>Blocks with their own price</Text>
                    <Text size="sm" c="dimmed">All other blocks cost {units} {String(data.resource ?? 'resource')} and {Number(data.heronesPerStack ?? 0)} herones per stack.</Text>
                    {prices.map(([block, price], index) => {
                      const set = (field: string, value: number) => updatePrices(prices.map((row, other) => other === index ? [block, { ...price, [field]: value }] : row));
                      return (
                        <Group key={block} align="end">
                          <Text w={220} pb={8}>{humanize(block)}</Text>
                          <NumberInput label={`${String(data.resource ?? 'resource')} per stack`} w={160} value={Number(price.unitsPerStack ?? units)} min={1} max={10000} allowDecimal={false} disabled={disabled} onChange={(value) => set('unitsPerStack', Number(value || 1))} />
                          <NumberInput label="Herones per stack" w={160} value={Number(price.heronesPerStack ?? data.heronesPerStack ?? 0)} min={0} max={1000000} allowDecimal={false} disabled={disabled} onChange={(value) => set('heronesPerStack', Number(value || 0))} />
                          <Button variant="subtle" color="red" disabled={disabled} onClick={() => updatePrices(prices.filter((_, other) => other !== index))}>Remove</Button>
                        </Group>
                      );
                    })}
                    {!disabled && <Select w={260} aria-label="Add a block with its own price" placeholder="Add a block" searchable limit={100} nothingFoundMessage="Nothing found" value={null}
                      data={blocks.filter((block) => !prices.some(([other]) => materialKey(other) === materialKey(block))).map((block) => ({ value: block, label: humanize(block) }))}
                      onChange={(block) => block && updatePrices([...prices, [block, { unitsPerStack: units }]])} />}
                  </Stack>
                </Paper>
                {Object.keys(data).some((key) => !KNOWN_FIELDS.includes(key)) && (
                  <Alert color="yellow" variant="light" title="Unknown fields">
                    <Text size="sm">Factions ignores these fields: {Object.keys(data).filter((key) => !KNOWN_FIELDS.includes(key)).join(', ')}</Text>
                  </Alert>
                )}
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

type PriceRow = [string, PaletteData];

function priceRows(value: unknown): PriceRow[] {
  return Object.entries(asRecord(value)).map(([block, price]) => [block, asRecord(price)]);
}

export function validatePalette(data: PaletteData, assets: AssetCatalog): string[] {
  const hints: string[] = [];
  const resources = new Set((assets.factionsResources || []).map((resource) => resource.id.toLowerCase()));
  const materials = new Set((assets.materials || []).map((material) => materialKey(material.id)));
  const resource = String(data.resource ?? '').trim();
  if (!resource) hints.push('resource is required.');
  else if (resources.size > 0 && !resources.has(resource.toLowerCase())) hints.push(`Unknown resource: ${resource}.`);
  const blocks = Array.isArray(data.blocks) ? data.blocks.map(String) : [];
  if (blocks.length === 0) hints.push('Add at least one block.');
  if (blocks.length > MAX_BLOCKS) hints.push(`A palette can hold at most ${MAX_BLOCKS} blocks.`);
  if (materials.size > 0) {
    for (const block of blocks) {
      if (!materials.has(materialKey(block))) hints.push(`Unknown material: ${block}.`);
    }
    if (data.icon && !materials.has(materialKey(String(data.icon)))) hints.push(`Unknown icon material: ${data.icon}.`);
  }
  checkRange(hints, data, 'unitsPerStack', 1, 10000);
  checkRange(hints, data, 'stackSize', 1, 64);
  checkRange(hints, data, 'dailyFreeStacks', 0, 10000);
  checkRange(hints, data, 'heronesPerStack', 0, 1000000);
  if (data.blockPrices != null && !isPlainObject(data.blockPrices)) hints.push('blockPrices must list blocks with their prices.');
  for (const [block, price] of priceRows(data.blockPrices)) {
    if (!blocks.some((other) => materialKey(other) === materialKey(block))) hints.push(`${humanize(block)} has a price, but is not in this palette.`);
    const problems: string[] = [];
    checkRange(problems, price, 'unitsPerStack', 1, 10000);
    checkRange(problems, price, 'heronesPerStack', 0, 1000000);
    hints.push(...problems.map((problem) => `${humanize(block)}: ${problem}`));
  }
  const building = String(data.requiredBuilding ?? '').trim();
  if (building && assets.factionsBuildings?.length && !assets.factionsBuildings.some((option) => option.id === building)) {
    hints.push(`Unknown building: ${building}.`);
  }
  return hints;
}

/** Bukkit accepts STONE, stone and minecraft:stone alike; palette files use STONE. */
function materialKey(id: string) {
  return id.trim().replace(/^minecraft:/i, '').toUpperCase();
}

function checkRange(hints: string[], data: PaletteData, key: string, min: number, max: number) {
  if (data[key] === undefined) return;
  const value = Number(data[key]);
  if (!Number.isInteger(value) || value < min || value > max) hints.push(`${key} must be a whole number from ${min} to ${max}.`);
}

function parsePaletteYaml(yaml: string): { data: PaletteData; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed as PaletteData : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
