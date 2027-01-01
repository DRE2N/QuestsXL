import { useEffect, useMemo, useState } from 'react';
import { Button, Checkbox, Menu, MultiSelect, NumberInput, Select, TextInput } from '@mantine/core';
import { IconPlus } from '@tabler/icons-react';
import type { AssetCatalog, AssetOption } from '../../api/types';
import { asRecord, isPlainObject, omit } from '../../lib/values';
import { plainText } from '../../model/describe';
import { humanize } from '../../model/labels';
import { AddButton, Card, EditorFrame, EmptyNote, OtherFields, RemoveButton, useYamlForm } from '../editor/EditorFrame';
import { AssetMultiSelect, AssetSelect, assetChoices, withCurrent, type Choice } from '../fields/AssetSelect';
import { FieldLabel } from '../fields/FieldLabel';
import { MiniMessageField } from '../fields/MiniMessageField';
import { StructuredValueField } from '../fields/StructuredValueField';
import type { WorkspaceProps } from '../workspaces';
import { BUILDING_TAGS_PATH, normalizeTag, parseBuildingTags, serializeBuildingTags, stripMinecraft, uniqueTagId, type BuildingTagRow } from './buildingTags';

const KNOWN = ['displayName', 'description', 'stages', 'size', 'allowOverlap', 'coreRequired', 'warBuilding', 'unique', 'showInBuildingMenu', 'hidden', 'requiredLevel', 'icon',
  'requiredPopulation', 'requiredRegionTypes', 'unlockCost', 'upgrade', 'requiredBuildings', 'requiredBlocks', 'effects'];
const LEVELS = ['HAMLET', 'VILLAGE', 'TOWN', 'CITY', 'METROPOLIS'].map((level) => ({ value: level, label: humanize(level) }));

export function FactionsBuildingWorkspace({ selectedPath, yaml, assets, disabled, onYamlChange, contentAccess }: WorkspaceProps) {
  const [tagsYaml, setTagsYaml] = useState('');
  const { data, error, update, patch } = useYamlForm(yaml, onYamlChange);
  const tags = useMemo(() => parseBuildingTags(tagsYaml, assets), [tagsYaml, assets]);
  useEffect(() => {
    if (!contentAccess) return;
    let current = true;
    contentAccess.load('factionsBuildingTags', BUILDING_TAGS_PATH).then((loaded) => { if (current) setTagsYaml(loaded.yaml || 'tags: {}\n'); }).catch(() => undefined);
    return () => { current = false; };
  }, []);
  const saveTags = (next: BuildingTagRow[]) => {
    const nextYaml = serializeBuildingTags(next);
    setTagsYaml(nextYaml);
    contentAccess?.update('factionsBuildingTags', BUILDING_TAGS_PATH, nextYaml);
  };
  const { errors, effectErrors } = validateBuilding(data, assets, selectedPath, tags);
  const blocks = useMemo(() => blockChoices(assets, tags), [assets, tags]);
  const buildings = assetChoices(assets.factionsBuildings);
  const upgrade = asRecord(data.upgrade);
  const setUpgrade = (fields: Record<string, unknown>) => update('upgrade', { ...upgrade, ...fields });
  const flag = (field: string, label: string, hint?: string, fallback = false) => <Checkbox label={label} description={hint} checked={Boolean(data[field] ?? fallback)} disabled={disabled} onChange={(event) => update(field, event.currentTarget.checked === fallback ? undefined : event.currentTarget.checked)} />;
  return (
    <EditorFrame title={plainText(data.displayName) || selectedPath || 'New building'} path={selectedPath} yaml={yaml} disabled={disabled} error={error} onYamlChange={onYamlChange}
      tabs={[{ id: 'groups', label: 'Block groups', content: <BlockGroups tags={tags} assets={assets} disabled={disabled} onChange={saveTags} /> }]}
      sections={[
        {
          id: 'building', label: 'Building', problems: errors, render: () => <>
            <Card title="Building">
              <div className="fieldRow">
                <NumberInput label="Size" description="Blocks from the middle to each side." min={1} value={Number(data.size ?? 1)} disabled={disabled} onChange={(value) => update('size', Number(value || 1))} />
                <Select label="From faction level" data={LEVELS} allowDeselect={false} value={String(data.requiredLevel ?? 'HAMLET').toUpperCase()} disabled={disabled} onChange={(value) => update('requiredLevel', value === 'HAMLET' ? undefined : value)} />
                <AssetSelect label="Icon in the menu" placeholder="Chest" choices={materialChoices(assets)} value={data.icon} disabled={disabled} onChange={(value) => update('icon', value || undefined)} />
              </div>
              {flag('unique', 'Only one per faction')}
              {flag('allowOverlap', 'Can overlap with other buildings')}
              {flag('coreRequired', 'Must stand in the core region')}
              {flag('warBuilding', 'Is a war building')}
              {flag('showInBuildingMenu', 'Players see it in the building menu', undefined, true)}
              {flag('hidden', 'Not finished yet, hidden from players', 'It is gone from all menus, and no other building needs it or can become it. Those that stand keep working.')}
            </Card>
            <OtherFields data={data} known={KNOWN} disabled={disabled} onChange={patch} />
          </>
        },
        {
          id: 'needs', label: 'Needs', render: () => <>
            <Card title="Blocks" hint="What players have to build with. The tab Block groups has the groups."><Amounts value={data.requiredBlocks} choices={blocks} add="Block" disabled={disabled} onChange={(value) => update('requiredBlocks', value)} /></Card>
            <Card title="Other buildings"><Amounts value={data.requiredBuildings} choices={buildings} add="Building" disabled={disabled} onChange={(value) => update('requiredBuildings', value)} /></Card>
            <Card title="Cost"><Amounts value={data.unlockCost} choices={assetChoices(assets.factionsResources)} add="Resource" disabled={disabled} onChange={(value) => update('unlockCost', value)} /></Card>
            <Card title="Population"><Amounts value={data.requiredPopulation} choices={assetChoices(assets.factionsPopulationLevels)} add="Population level" disabled={disabled} onChange={(value) => update('requiredPopulation', value)} /></Card>
            <Card title="Place"><AssetMultiSelect label="Kinds of regions" placeholder="Everywhere" choices={assetChoices(assets.factionsRegionTypes)} value={mapKeysOrList(data.requiredRegionTypes)} disabled={disabled} onChange={(next) => update('requiredRegionTypes', next.length > 0 ? Object.fromEntries(next.map((key) => [key, true])) : undefined)} /></Card>
          </>
        },
        { id: 'effects', label: 'Effects', problems: effectErrors, render: () => <Effects value={asRecord(data.effects)} disabled={disabled} assets={assets} blocks={blocks} onChange={(value) => update('effects', value)} /> },
        {
          id: 'upgrade', label: 'Upgrade', render: () => (
            <Card title="Upgrade">
              <AssetSelect label="Can become" placeholder="No upgrade" choices={buildings.filter(({ value }) => value !== buildingIdFromPath(selectedPath))} value={upgrade.targetBuilding} disabled={disabled} onChange={(value) => value ? setUpgrade({ targetBuilding: value }) : update('upgrade', undefined)} />
              {upgrade.targetBuilding && <>
                <NumberInput label="After this many paydays with satisfied citizens" min={0} w={330} value={Number(upgrade.requiredSatisfiedPaydays ?? 3)} disabled={disabled} onChange={(value) => setUpgrade({ requiredSatisfiedPaydays: Number(value || 0) })} />
                <FieldLabel label="Blocks it needs" />
                <Amounts value={upgrade.requiredBlocks} choices={blocks} add="Block" disabled={disabled} onChange={(value) => setUpgrade({ requiredBlocks: value })} />
              </>}
            </Card>
          )
        }
      ]} />
  );
}

/** Things with a number each. */
function Amounts({ value, choices, add, disabled, allowDecimal = false, onChange }: { value: unknown; choices: Choice[]; add: string; disabled: boolean; allowDecimal?: boolean; onChange: (value: Record<string, unknown>) => void }) {
  const rows = Object.entries(asRecord(value));
  const free = choices.filter((choice) => !rows.some(([key]) => key.toLowerCase() === choice.value.toLowerCase()));
  const save = (next: Array<[string, unknown]>) => onChange(Object.fromEntries(next));
  const nameOf = (key: string) => choices.find((choice) => choice.value.toLowerCase() === key.toLowerCase())?.label ?? `${key} (not found)`;
  return (
    <div className="editorCard" style={{ gap: 6 }}>
      {rows.map(([key, amount], index) => (
        <div key={key} className="amountRow">
          <span>{nameOf(key)}</span>
          <NumberInput aria-label={`Amount of ${nameOf(key)}`} allowDecimal={allowDecimal} value={Number(amount ?? 0)} disabled={disabled} onChange={(next) => save(rows.map((row, other) => other === index ? [key, Number(next || 0)] : row))} />
          <RemoveButton label={`Remove ${nameOf(key)}`} disabled={disabled} onClick={() => save(rows.filter((_, other) => other !== index))} />
        </div>
      ))}
      {rows.length === 0 && <EmptyNote>Nothing.</EmptyNote>}
      {!disabled && (choices.length > 0
        ? <Select w={260} size="sm" aria-label={`Add: ${add}`} placeholder={add} leftSection={<IconPlus size={14} />} searchable limit={100} nothingFoundMessage="Nothing found" value={null} data={free} onChange={(key) => key && save([...rows, [key, 1]])} />
        : <TextInput w={260} size="sm" aria-label={`Add: ${add}`} placeholder={`${add} ID, then Enter`} onKeyDown={(event) => { const key = event.currentTarget.value.trim(); if (event.key === 'Enter' && key) { save([...rows.filter(([old]) => old !== key), [key, 1]]); event.currentTarget.value = ''; } }} />)}
    </div>
  );
}

const OPERATIONS = [{ value: 'ADD_NUMBER', label: 'Add the value' }, { value: 'ADD_SCALAR', label: 'Multiply by the value' }, { value: 'MULTIPLY_SCALAR_1', label: 'Add a share (0.25 is 25% more)' }];
type EffectField = { name: string; label: string; hint?: string; kind?: 'number' | 'flag' | 'text' | 'tags' | 'resources' | 'shares' | 'buildings' | 'population' | 'blocks' | 'mob' | 'attribute' | 'operation' | 'level' | 'data'; fallback?: unknown };
const disables: EffectField = { name: 'disableBuilding', label: 'The building stops if there is not enough', kind: 'flag', fallback: true };
/** What can be set for each effect, with the values Factions uses if it is not set. */
const EFFECTS: Record<string, EffectField[]> = {
  AddHappiness: [{ name: 'levels', label: 'Happiness by population level', hint: 'In percent. 5 makes them 5% happier, -5 less happy.', kind: 'population' }],
  AddHousing: [{ name: 'level', label: 'For', kind: 'level', fallback: 'peasant' }, { name: 'amount', label: 'Homes', fallback: 0 }, { name: 'citizenSpawnChance', label: 'Chance that a citizen appears', hint: 'From 0 to 1.', fallback: 0.1 }],
  AddMemberPermission: [{ name: 'permissions', label: 'Permissions', kind: 'tags' }],
  AddPolicy: [{ name: 'policy', label: 'Policy', kind: 'text' }],
  AdditionalEntityDrops: [{ name: 'drops', label: 'Drops', kind: 'tags' }, { name: 'friendlyOnly', label: 'Only for members and allies', kind: 'flag', fallback: false }],
  BlockDependentResourceProduction: [{ name: 'production', label: 'Produces', kind: 'resources' }, { name: 'blockModifiers', label: 'More for each of these blocks', kind: 'blocks' }, { name: 'maximumCountedBlocks', label: 'Counts at most this many blocks', fallback: 200 }],
  ChangeAttribute: [{ name: 'attribute', label: 'Attribute', kind: 'attribute' }, { name: 'value', label: 'Value', fallback: 1 }, { name: 'operation', label: 'How', kind: 'operation', fallback: 'ADD_NUMBER' }],
  DecreaseHunger: [{ name: 'modifier', label: 'Hunger is multiplied by', fallback: 0.5 }],
  EnemyRadar: [{ name: 'range', label: 'Range in blocks', fallback: 128 }, { name: 'tickRate', label: 'Looks every (ticks)', fallback: 60 }, { name: 'announcementDelay', label: 'Time between warnings', fallback: 300 }, { name: 'locationFuzz', label: 'Position is off by up to (blocks)', fallback: 50 }],
  EntityDependentResourceProduction: [{ name: 'production', label: 'Produces', kind: 'resources' }, { name: 'entityModifiers', label: 'More for each of these animals', kind: 'data' }, { name: 'maximumCountedEntities', label: 'Counts at most', fallback: 50 }, { name: 'range', label: 'Range in blocks', fallback: 10 }],
  IncreaseResourceStorage: [{ name: 'storageIncrease', label: 'More room for', kind: 'resources' }],
  ItemConversion: [{ name: 'conversion', label: 'Turns items into others', kind: 'data' }, { name: 'buildingTicksPerItem', label: 'Building ticks for each item', fallback: 20 }],
  ItemProduction: [{ name: 'production', label: 'Items', kind: 'data' }, { name: 'interval', label: 'Every (seconds)', fallback: 60 }],
  ModifyProduction: [{ name: 'buildings', label: 'For these buildings', hint: 'Empty for all buildings of the town.', kind: 'buildings' }, { name: 'production', label: 'They make more', hint: 'As a share: 0.5 is half more, -0.5 is half less.', kind: 'shares' }, { name: 'consumption', label: 'They use more', hint: 'As a share. -0.5 for the goods of a 4:1 building makes it 2:1.', kind: 'shares' }],
  MoneyConsumption: [{ name: 'amount', label: 'Costs', fallback: 0 }, disables],
  PopulationTax: [{ name: 'taxes', label: 'Tax for each citizen', kind: 'population' }, { name: 'maximumTotal', label: 'At most in total', fallback: 10 }],
  RegeneratingMine: [{ name: 'ores', label: 'Ores', kind: 'data' }],
  Regeneration: [{ name: 'amount', label: 'Amount', fallback: 0.1 }],
  ResourceConsumption: [{ name: 'consumption', label: 'Uses', kind: 'resources' }, { ...disables, hint: 'Otherwise it makes less: with half of the goods it uses those and produces half.' }],
  ResourceProduction: [{ name: 'production', label: 'Produces', kind: 'resources' }],
  SpawnHorses: [{ name: 'interval', label: 'Every (seconds)', fallback: 60 }, { name: 'maxHorses', label: 'At most', fallback: 3 }, { name: 'checkRadius', label: 'Range in blocks', fallback: 16 }, { name: 'jumpStrengthBoost', label: 'Jump boost', fallback: 0.5 }, { name: 'speedBoost', label: 'Speed boost', fallback: 0.2 }],
  SpawnNPC: [{ name: 'id', label: 'NPC', kind: 'mob' }],
  SpeedBoost: [{ name: 'amount', label: 'Amount', fallback: 0.1 }],
  WateringEffect: [{ name: 'cycleDuration', label: 'Length of a cycle', fallback: 60 }, { name: 'increasePerCycle', label: 'More water each cycle', fallback: 1 }, { name: 'maxDistance', label: 'Range in blocks', fallback: 10 }]
};

function Effects({ value, disabled, assets, blocks, onChange }: { value: Record<string, any>; disabled: boolean; assets: AssetCatalog; blocks: Choice[]; onChange: (value: Record<string, any>) => void }) {
  const types = [...new Set([...(assets.factionsBuildingEffects ?? []).map(({ id }) => id), ...(assets.factionsBuildingEffects?.length ? [] : Object.keys(EFFECTS))])].sort();
  const entries = Object.entries(value);
  // The same effect can be there more than once, as `Type_2`.
  const add = (type: string) => {
    let key = type;
    for (let index = 2; value[key]; index++) key = `${type}_${index}`;
    onChange({ ...value, [key]: { displayName: humanize(type) } });
  };
  return (
    <>
      {entries.map(([key, raw]) => {
        const type = key.replace(/_.*/, '');
        const effect = asRecord(raw);
        const save = (next: Record<string, any>) => onChange(Object.fromEntries(entries.map(([other, old]) => [other, other === key ? next : old])));
        const fields = EFFECTS[type] ?? [];
        const others = omit(effect, ['displayName', 'isTickable', ...fields.map(({ name }) => name)]);
        return (
          <Card key={key} title={humanize(type)} action={<RemoveButton label="Remove this effect" disabled={disabled} onClick={() => onChange(omit(value, [key]))} />}>
            <MiniMessageField label="Name for players" value={effect.displayName ?? ''} compact disabled={disabled} onChange={(displayName) => save({ ...effect, displayName })} />
            <div className="fieldRow">{fields.filter(isSmall).map((field) => <EffectInput key={field.name} field={field} effect={effect} assets={assets} blocks={blocks} disabled={disabled} onChange={save} />)}</div>
            {fields.filter((field) => !isSmall(field)).map((field) => <EffectInput key={field.name} field={field} effect={effect} assets={assets} blocks={blocks} disabled={disabled} onChange={save} />)}
            {Object.keys(others).length > 0 && <details><summary className="textButton">Other fields</summary><StructuredValueField label="Other fields" value={others} disabled={disabled} onChange={(next) => save({ ...omit(effect, Object.keys(others)), ...asRecord(next) })} /></details>}
          </Card>
        );
      })}
      {entries.length === 0 && <EmptyNote>This building does nothing yet.</EmptyNote>}
      {!disabled && <Menu position="bottom-start"><Menu.Target><Button size="compact-sm" variant="light" w="fit-content" leftSection={<IconPlus size={14} />}>Effect</Button></Menu.Target>
        <Menu.Dropdown mah={360} style={{ overflowY: 'auto' }}>{types.map((type) => <Menu.Item key={type} onClick={() => add(type)}>{humanize(type)}</Menu.Item>)}</Menu.Dropdown></Menu>}
    </>
  );
}

function isSmall({ kind = 'number' }: EffectField) {
  return !['tags', 'buildings', 'resources', 'shares', 'population', 'blocks', 'data', 'flag'].includes(kind);
}

function EffectInput({ field: { name, label, hint, kind = 'number', fallback }, effect, assets, blocks, disabled, onChange }: { field: EffectField; effect: Record<string, any>; assets: AssetCatalog; blocks: Choice[]; disabled: boolean; onChange: (effect: Record<string, any>) => void }) {
  const value = effect[name] ?? fallback;
  const set = (next: unknown) => onChange({ ...effect, [name]: next });
  const select = (options: AssetOption[] | undefined) => <AssetSelect label={label} hint={hint} choices={assetChoices(options)} value={value} disabled={disabled} onChange={set} />;
  const amounts = (choices: Choice[], add: string, allowDecimal = false) => <div><FieldLabel label={label} hint={hint} /><Amounts value={value} choices={choices} add={add} allowDecimal={allowDecimal} disabled={disabled} onChange={set} /></div>;
  switch (kind) {
    case 'number': return <NumberInput label={label} description={hint} value={Number(value ?? 0)} disabled={disabled} onChange={(next) => set(Number(next || 0))} />;
    case 'flag': return <Checkbox label={label} description={hint} checked={Boolean(value)} disabled={disabled} onChange={(event) => set(event.currentTarget.checked)} />;
    case 'text': return <TextInput label={label} value={String(value ?? '')} disabled={disabled} onChange={(event) => set(event.currentTarget.value)} />;
    case 'tags': return <AssetMultiSelect label={label} choices={[]} value={value} disabled={disabled} onChange={set} />;
    case 'mob': return select(assets.mobs);
    case 'attribute': return select(assets.factionsAttributes);
    case 'level': return select(assets.factionsPopulationLevels);
    case 'operation': return <Select label={label} allowDeselect={false} data={OPERATIONS} value={String(value).toUpperCase()} disabled={disabled} onChange={set} />;
    case 'resources': return amounts(assetChoices(assets.factionsResources), 'Resource');
    case 'shares': return amounts(assetChoices(assets.factionsResources), 'Resource', true);
    case 'buildings': return <AssetMultiSelect label={label} hint={hint} placeholder="All" choices={assetChoices(assets.factionsBuildings)} value={value} disabled={disabled} onChange={set} />;
    case 'population': return amounts(assetChoices(assets.factionsPopulationLevels), 'Population level', true);
    case 'blocks': return amounts(blocks, 'Block', true);
    case 'data': return <StructuredValueField label={label} value={value ?? {}} disabled={disabled} onChange={set} />;
  }
}

function BlockGroups({ tags, assets, disabled, onChange }: { tags: BuildingTagRow[]; assets: AssetCatalog; disabled: boolean; onChange: (tags: BuildingTagRow[]) => void }) {
  const [chosen, setChosen] = useState('');
  const tag = tags.find(({ id }) => id === chosen) ?? tags[0];
  const change = (fields: Partial<BuildingTagRow>) => onChange(tags.map((old) => old === tag ? normalizeTag({ ...old, ...fields }) : old));
  const add = () => {
    const id = uniqueTagId(tags, 'NEW_GROUP');
    onChange([...tags, { id, minecraftTags: [], materials: [], references: [] }]);
    setChosen(id);
  };
  const picker = (label: string, field: 'materials' | 'minecraftTags' | 'references', choices: Choice[], hint?: string) => (
    <MultiSelect label={label} description={hint} searchable limit={100} nothingFoundMessage="Nothing found" value={tag[field]} data={withCurrent(choices, tag[field])} disabled={disabled} onChange={(value) => change({ [field]: value })} />
  );
  return (
    <div className="editorBody">
      <nav className="editorNav" aria-label="Block groups">
        {tags.map(({ id }) => <button key={id} type="button" aria-current={id === tag?.id} onClick={() => setChosen(id)}>{humanize(id)}</button>)}
        <AddButton disabled={disabled} onClick={add}>Group</AddButton>
      </nav>
      {tag ? (
        <div className="editorPane" key={tag.id}>
          <Card title={humanize(tag.id)} hint="All buildings share these groups." action={<RemoveButton label="Delete this group" disabled={disabled} onClick={() => onChange(tags.filter((old) => old !== tag))} />}>
            <TextInput label="ID" description="Buildings refer to the group by this." defaultValue={tag.id} disabled={disabled} onBlur={(event) => { const { id } = normalizeTag({ ...tag, id: event.currentTarget.value }); if (id && id !== tag.id && !tags.some((old) => old.id === id)) { change({ id }); setChosen(id); } else event.currentTarget.value = tag.id; }} />
            {picker('Blocks', 'materials', materialChoices(assets))}
            {picker('Kinds of blocks', 'minecraftTags', (assets.factionsMinecraftTags ?? []).map(({ id }) => ({ value: id.toUpperCase(), label: humanize(id) })), 'Groups that Minecraft already has, such as all planks.')}
            {picker('Other groups', 'references', tags.filter((old) => old !== tag).map(({ id }) => ({ value: id, label: humanize(id) })))}
          </Card>
        </div>
      ) : <EmptyNote>There are no groups yet.</EmptyNote>}
    </div>
  );
}

function materialChoices(assets: AssetCatalog): Choice[] {
  return assets.materials.map(({ id }) => ({ value: stripMinecraft(id).toUpperCase(), label: humanize(id) }));
}

function blockChoices(assets: AssetCatalog, tags: BuildingTagRow[]): Choice[] {
  const groups = [...new Set([...tags.map(({ id }) => id), ...(assets.factionsBuildingTags ?? []).map(({ id }) => id.toUpperCase())])];
  return [...groups.map((id) => ({ value: id, label: `Any ${humanize(id).toLowerCase()}` })), ...assets.materials.map(({ id }) => ({ value: stripMinecraft(id), label: humanize(id) }))];
}

function mapKeysOrList(value: unknown) {
  if (Array.isArray(value)) return value.map((item) => String(item).toLowerCase());
  if (isPlainObject(value)) return Object.keys(value).map((item) => item.toLowerCase());
  return [];
}

function buildingIdFromPath(path: string) {
  const file = path.replace(/\\/g, '/').split('/').pop() || '';
  return file.replace(/\.ya?ml$/i, '');
}

function validateBuilding(data: Record<string, any>, assets: AssetCatalog, selectedPath: string, customTags: BuildingTagRow[]) {
  const errors: string[] = [], effectErrors: string[] = [];
  if (!Number(data.size)) errors.push('The size must be more than 0.');
  if (data.effects != null && !isPlainObject(data.effects)) errors.push('The effects must be a map.');
  const population = asRecord(data.requiredPopulation);
  const populationIds = new Set((assets.factionsPopulationLevels || []).map((option) => option.id));
  for (const [key, value] of Object.entries(population)) {
    if (populationIds.size > 0 && !populationIds.has(key.toLowerCase())) errors.push(`There is no population level ${key}.`);
    if (!Number.isFinite(Number(value))) errors.push(`The number of ${key} must be a number.`);
  }
  const regionIds = new Set((assets.factionsRegionTypes || []).map((option) => option.id));
  for (const key of mapKeysOrList(data.requiredRegionTypes)) {
    if (regionIds.size > 0 && !regionIds.has(key.toLowerCase())) errors.push(`There is no region type ${key}.`);
  }
  const buildingIds = new Set((assets.factionsBuildings || []).map((option) => option.id));
  for (const [key, value] of Object.entries(asRecord(data.requiredBuildings))) {
    if (buildingIds.size > 0 && !buildingIds.has(key)) errors.push(`The required building ${key} does not exist.`);
    if (!Number.isFinite(Number(value))) errors.push(`The number of the required building ${key} must be a number.`);
  }
  const blockIds = new Set(blockChoices(assets, customTags).map((option) => option.value));
  validateBlockMap(data.requiredBlocks, blockIds, errors);
  const upgrade = asRecord(data.upgrade);
  if (upgrade.targetBuilding && String(upgrade.targetBuilding) === buildingIdFromPath(selectedPath)) errors.push('A building cannot be upgraded to itself.');
  if (upgrade.targetBuilding && buildingIds.size > 0 && !buildingIds.has(String(upgrade.targetBuilding))) errors.push(`The building ${upgrade.targetBuilding} to upgrade to does not exist.`);
  validateBlockMap(upgrade.requiredBlocks, blockIds, errors);
  const operations = new Set(OPERATIONS.map((operation) => operation.value));
  for (const [key, raw] of Object.entries(asRecord(data.effects))) {
    const effect = asRecord(raw);
    const type = key.replace(/_.*/, '');
    if (type === 'ChangeAttribute') {
      if (!String(effect.attribute || '').trim()) effectErrors.push(`${humanize(type)}: choose an attribute.`);
      if (!Number.isFinite(Number(effect.value ?? 1))) effectErrors.push(`${humanize(type)}: the value must be a number.`);
      if (effect.operation && !operations.has(String(effect.operation).toUpperCase())) effectErrors.push(`${humanize(type)}: choose how the value is applied.`);
    }
    if (type === 'SpawnNPC') {
      const id = String(effect.id ?? '').trim();
      if (!id) effectErrors.push(`${humanize(type)}: choose an NPC.`);
      else if (assets.mobs.length > 0 && !assets.mobs.some((mob) => mob.id.toLowerCase() === id.toLowerCase())) effectErrors.push(`${humanize(type)}: there is no NPC ${id}.`);
    }
    if (type === 'ModifyProduction') {
      const shares = [...Object.entries(asRecord(effect.production)), ...Object.entries(asRecord(effect.consumption))];
      if (shares.length === 0) effectErrors.push(`${humanize(type)}: add what changes.`);
      for (const [resource, share] of shares) if (!Number.isFinite(Number(share)) || Number(share) < -1) effectErrors.push(`${humanize(type)}: the share of ${resource} must be a number from -1.`);
      for (const building of Array.isArray(effect.buildings) ? effect.buildings : []) if (buildingIds.size > 0 && !buildingIds.has(String(building))) effectErrors.push(`${humanize(type)}: the building ${building} does not exist.`);
    }
    if (type === 'ResourceProduction' && Object.keys(asRecord(effect.production)).length === 0) effectErrors.push(`${humanize(type)}: add what it produces.`);
    if (type === 'ResourceConsumption' && Object.keys(asRecord(effect.consumption)).length === 0) effectErrors.push(`${humanize(type)}: add what it uses.`);
    if (type === 'BlockDependentResourceProduction') {
      validateBlockMap(effect.blockModifiers, blockIds, effectErrors);
    }
  }
  return { errors, effectErrors };
}

function validateBlockMap(value: unknown, blockIds: Set<string>, errors: string[]) {
  for (const [key, amount] of Object.entries(asRecord(value))) {
    if (blockIds.size > 0 && !blockIds.has(key) && !blockIds.has(key.toUpperCase()) && !blockIds.has(key.toLowerCase())) errors.push(`There is no block or block group ${key}.`);
    if (!Number.isFinite(Number(amount))) errors.push(`The number of ${key} must be a number.`);
  }
}
