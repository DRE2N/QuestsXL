import { Checkbox, NumberInput, TagsInput } from '@mantine/core';
import type { AssetCatalog } from '../../api/types';
import { asRecord, isPlainObject } from '../../lib/values';
import { Advanced, Card, OtherFields, type EditorSection, type FieldChange } from '../editor/EditorFrame';
import { AssetSelect, assetChoices } from '../fields/AssetSelect';
import { LocalizedText } from '../fields/LocalizedText';
import { ValueField } from '../fields/ValueField';
import { HephaestusBlockDropsEditor } from './HephaestusDropAndCosmeticEditors';
import { craftingItems } from './HephaestusWorkspace';

type Props = { data: Record<string, any>; disabled: boolean; assets: AssetCatalog; onFieldChange: FieldChange };
const KNOWN = ['key', 'baseItem', 'model', 'tags', 'name', 'category', 'flavour', 'patch', 'vanilla', 'random', 'interactions', 'blockDrops'];

export function itemSections(props: Props): EditorSection[] {
  const { data, disabled, assets, onFieldChange } = props;
  const errors = validateHephaestusItem(data, assets);
  const about = Object.entries(errors).filter(([field]) => !field.startsWith('interactions')).map(([, message]) => message);
  const tags = [...new Set(assets.items.flatMap((item) => item.tags ?? []))].sort();
  return [
    {
      id: 'about', label: 'About', problems: about, render: () => <>
        <Card title="About">
          <LocalizedText label="Name" value={data.name} disabled={disabled} onChange={(value) => onFieldChange('name', value)} />
          <LocalizedText label="Category" value={data.category} disabled={disabled} onChange={(value) => onFieldChange('category', value)} />
          <LocalizedText label="Flavor text" long value={data.flavour} disabled={disabled} onChange={(value) => onFieldChange('flavour', value)} />
        </Card>
        <Card title="Item">
          <AssetSelect label="Based on" hint="The item of the game whose look and behavior it starts with." choices={assetChoices(assets.materials)} value={data.baseItem} disabled={disabled} onChange={(value) => onFieldChange('baseItem', value)} />
          <TagsInput label="Tags" description="Decide which classes can wear the item and which upgrades fit. Items with the tag ring or necklace go into the jewelry slots." data={tags} value={tagList(data.tags)} disabled={disabled} onChange={(value) => onFieldChange('tags', value)} />
        </Card>
        <Advanced>
          <ValueField label="ID" description="Other content refers to the item by this. Changing it breaks that." value={data.key} disabled={disabled} onChange={(value) => onFieldChange('key', value)} />
          {data.model !== undefined && <ValueField label="Model" value={data.model} disabled={disabled} onChange={(value) => onFieldChange('model', value)} />}
          <ValueField label="Random values" description="How likely each level, rarity and socket pattern is." value={data.random || {}} kind="raw" disabled={disabled} onChange={(value) => onFieldChange('random', value)} />
          <ValueField label="Component changes" description="JSON that is applied on top of the item it is based on." value={data.patch} kind="json" disabled={disabled} onChange={(value) => onFieldChange('patch', value)} />
          <OtherFields data={data} known={KNOWN} disabled={disabled} onChange={(fields) => onFieldChange('$patch', fields)} />
        </Advanced>
      </>
    },
    { id: 'smelting', label: 'Smelting', problems: Object.entries(errors).filter(([field]) => field.startsWith('interactions')).map(([, message]) => message), render: () => <Smelting {...props} /> },
    { id: 'drops', label: 'Mining', render: () => <HephaestusBlockDropsEditor {...props} /> }
  ];
}

const FURNACES = [{ id: 'furnace', label: 'Furnace' }, { id: 'blast_furnace', label: 'Blast furnace' }, { id: 'smoker', label: 'Smoker' }];

function Smelting({ data, disabled, assets, onFieldChange }: Props) {
  const interactions = asRecord(data.interactions);
  const enabled = isPlainObject(interactions.smelting);
  const smelting = normalizeSmelting(interactions.smelting);
  const change = (fields: Record<string, unknown>) => onFieldChange('interactions', { ...interactions, smelting: { ...smelting, ...fields } });
  return (
    <Card title="Smelting">
      <Checkbox label="Players can smelt this item" checked={enabled} disabled={disabled} onChange={(event) => {
        const { smelting: _old, ...rest } = interactions;
        onFieldChange('interactions', event.currentTarget.checked ? { ...interactions, smelting } : Object.keys(rest).length > 0 ? rest : undefined);
      }} />
      {enabled && <>
        <div className="listRow">
          <div className="wide"><AssetSelect label="Turns into" choices={craftingItems(assets)} value={smelting.result} disabled={disabled} onChange={(result) => change({ result })} /></div>
          <NumberInput className="narrow" label="Amount" min={1} value={Number(smelting.amount)} disabled={disabled} onChange={(value) => change({ amount: Math.max(1, Number(value || 1)) })} />
        </div>
        <div className="fieldRow">
          <NumberInput label="Takes (seconds)" min={0.05} decimalScale={2} value={Number(smelting.cookingTime) / 20} disabled={disabled} onChange={(value) => change({ cookingTime: Math.max(1, Math.round(Number(value || 0) * 20)) })} />
          <NumberInput label="Experience" min={0} decimalScale={2} value={Number(smelting.experience)} disabled={disabled} onChange={(value) => change({ experience: Math.max(0, Number(value || 0)) })} />
        </div>
        <div className="fieldRow">{FURNACES.map(({ id, label }) => <Checkbox key={id} label={label} checked={Boolean(smelting[id])} disabled={disabled} onChange={(event) => change({ [id]: event.currentTarget.checked })} />)}</div>
      </>}
    </Card>
  );
}

function tagList(value: unknown) {
  return (Array.isArray(value) ? value.map(String) : String(value ?? '').split(',')).map((tag) => tag.trim()).filter(Boolean);
}

function validateHephaestusItem(data: Record<string, any>, assets: AssetCatalog) {
  const errors: Record<string, string> = {};
  const key = String(data.key || '').trim();
  if (!key) errors.key = 'Give the item an ID under Advanced, such as erethon:iron_key.';
  else if (!/^[a-z0-9_.-]+:[a-z0-9_./-]+$/.test(key)) errors.key = 'The ID needs the form erethon:iron_key, in lowercase.';
  const baseItem = String(data.baseItem || '').trim();
  if (!baseItem) errors.baseItem = 'Choose the item it is based on.';
  else if (assets.materials.length > 0 && !assets.materials.some((item) => item.id === baseItem)) errors.baseItem = 'The item it is based on does not exist.';
  if (data.tags != null && !Array.isArray(data.tags)) errors.tags = 'The tags must be a list.';
  if (Array.isArray(data.tags) && data.tags.some((tag) => typeof tag !== 'string')) errors.tags = 'Every tag must be a text.';
  if (data.vanilla && !isJson(data.vanilla)) errors.vanilla = 'The generated components are not valid JSON.';
  if (data.patch && !isJson(data.patch)) errors.patch = 'The component changes are not valid JSON.';
  if (data.random != null && !isPlainObject(data.random)) errors.random = 'The random values must be a map.';
  const smelting = asRecord(data.interactions).smelting;
  if (smelting != null && !isPlainObject(smelting)) errors['interactions.smelting'] = 'The smelting recipe must be a map.';
  if (isPlainObject(smelting)) {
    const normalized = normalizeSmelting(smelting);
    if (!String(normalized.result || '').trim()) errors['interactions.smelting.result'] = 'Choose what the item turns into when smelted.';
    if (!normalized.furnace && !normalized.blast_furnace && !normalized.smoker) errors['interactions.smelting.furnaces'] = 'Choose a furnace for smelting.';
    if (Number(normalized.amount || 0) < 1) errors['interactions.smelting.amount'] = 'Smelting must give at least 1 item.';
    if (Number(normalized.cookingTime || 0) < 1) errors['interactions.smelting.cookingTime'] = 'Smelting must take some time.';
    if (Number(normalized.experience || 0) < 0) errors['interactions.smelting.experience'] = 'The smelting experience must not be negative.';
  }
  return errors;
}

function isJson(value: unknown) {
  try {
    JSON.parse(String(value));
    return true;
  } catch {
    return false;
  }
}

function normalizeSmelting(value: unknown): Record<string, any> {
  const source = isPlainObject(value) ? value : {};
  return {
    furnace: source.furnace ?? true,
    blast_furnace: source.blast_furnace ?? source.blastFurnace ?? false,
    smoker: source.smoker ?? false,
    result: source.result ?? '',
    amount: source.amount ?? 1,
    experience: source.experience ?? 0,
    cookingTime: source.cookingTime ?? 200
  };
}
