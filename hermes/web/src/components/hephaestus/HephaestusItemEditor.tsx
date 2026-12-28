import { Checkbox, NumberInput, Select, Table, TagsInput } from '@mantine/core';
import type { AssetCatalog } from '../../api/types';
import { asRecord, isPlainObject } from '../../lib/values';
import { Advanced, Card, OtherFields, RemoveButton, type EditorSection, type FieldChange } from '../editor/EditorFrame';
import { AssetSelect, assetChoices } from '../fields/AssetSelect';
import { LocalizedText } from '../fields/LocalizedText';
import { attributeLabel } from '../../lib/statCurve';
import { ValueField } from '../fields/ValueField';
import { HephaestusBlockDropsEditor } from './HephaestusDropAndCosmeticEditors';
import { craftingItems } from './HephaestusWorkspace';

type Props = { data: Record<string, any>; disabled: boolean; assets: AssetCatalog; onFieldChange: FieldChange };
const KNOWN = ['key', 'baseItem', 'model', 'tags', 'name', 'category', 'flavour', 'patch', 'vanilla', 'random', 'interactions', 'blockDrops', 'baseAttributes', 'bonus', 'warSupplies'];

export function itemSections(props: Props): EditorSection[] {
  const { data, disabled, assets, onFieldChange } = props;
  const errors = validateHephaestusItem(data, assets);
  const about = Object.entries(errors).filter(([field]) => !field.startsWith('interactions') && !field.startsWith('bonus') && !field.startsWith('baseAttributes')).map(([, message]) => message);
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
          {(durability(data.patch) ?? durability(data.vanilla)) !== undefined && isJson(data.patch || '{}') && <NumberInput label="Durability" description="Uses until the item breaks. Empty means the same as the item it is based on." min={1} allowDecimal={false} placeholder={String(durability(data.vanilla) ?? '')} value={durability(data.patch) ?? ''} disabled={disabled} onChange={(value) => onFieldChange('patch', withDurability(data.patch, value === '' ? undefined : Number(value)))} />}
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
    { id: 'stats', label: 'Stats', problems: problemsOf(errors, 'baseAttributes'), render: () => <BaseStats {...props} /> },
    { id: 'use', label: 'Use', problems: problemsOf(errors, 'bonus'), render: () => <Use {...props} /> },
    { id: 'smelting', label: 'Smelting', problems: Object.entries(errors).filter(([field]) => field.startsWith('interactions')).map(([, message]) => message), render: () => <Smelting {...props} /> },
    { id: 'drops', label: 'Mining', render: () => <HephaestusBlockDropsEditor {...props} /> }
  ];
}

const MAX_DAMAGE = 'minecraft:max_damage';

/** The durability in a set of components, if it says anything about it. */
export function durability(components: unknown): number | undefined {
  if (!isJson(components)) return undefined;
  const value = asRecord(JSON.parse(String(components)))[MAX_DAMAGE];
  return typeof value === 'number' ? value : undefined;
}

export function withDurability(components: unknown, value: number | undefined): string {
  const { [MAX_DAMAGE]: _old, ...rest } = asRecord(JSON.parse(String(components || '{}')));
  return JSON.stringify(value === undefined ? rest : { [MAX_DAMAGE]: value, ...rest }, null, 2);
}

const problemsOf = (errors: Record<string, string>, prefix: string) => Object.entries(errors).filter(([field]) => field.startsWith(prefix)).map(([, message]) => message);
const WEAPON_STRENGTH = 'hephaestus:weapon_strength';
const statName = (id: string) => id === WEAPON_STRENGTH ? 'Weapon strength' : attributeLabel(id);

function statChoices(assets: AssetCatalog, strength: boolean) {
  return [...(strength ? [{ value: WEAPON_STRENGTH, label: 'Weapon strength' }] : []), ...(assets.attributes ?? []).map(({ id }) => ({ value: id.replace('minecraft:', ''), label: attributeLabel(id) }))];
}

/** Stats by item level. An item uses the last level that is not above its own. */
function BaseStats({ data, disabled, assets, onFieldChange }: Props) {
  const stats = asRecord(data.baseAttributes);
  const simple = Object.entries(stats).filter(([, value]) => typeof value === 'number' || Object.values(asRecord(value)).every((entry) => typeof entry === 'number'));
  const other = Object.entries(stats).filter(([id]) => !simple.some(([known]) => known === id));
  const byLevel = (value: unknown): Record<string, number> => typeof value === 'number' ? { 0: value } : asRecord(value) as Record<string, number>;
  const levels = [...new Set(simple.flatMap(([, value]) => Object.keys(byLevel(value)).map(Number)))].sort((left, right) => left - right);
  const save = (next: Record<string, unknown>) => onFieldChange('baseAttributes', Object.keys(next).length > 0 ? next : undefined);
  const set = (id: string, level: number, value: number | undefined) => {
    const values = { ...byLevel(stats[id]) };
    if (value === undefined) delete values[level]; else values[level] = value;
    save({ ...stats, [id]: values });
  };
  return (
    <Card title="Base stats" hint="Every item of a level has the same stats. Between two levels the lower one counts. A weapon strength of 200 doubles the power of the player.">
      {simple.length > 0 && <Table>
        <Table.Thead><Table.Tr><Table.Th>Stat</Table.Th>{levels.map((level) => <Table.Th key={level} w={95}>Level {level}</Table.Th>)}<Table.Th w={50} /></Table.Tr></Table.Thead>
        <Table.Tbody>{simple.map(([id, value]) => (
          <Table.Tr key={id}>
            <Table.Td>{statName(id)}</Table.Td>
            {levels.map((level) => <Table.Td key={level}><NumberInput aria-label={`${statName(id)} at level ${level}`} value={byLevel(value)[level] ?? ''} disabled={disabled} onChange={(next) => set(id, level, next === '' ? undefined : Number(next))} /></Table.Td>)}
            <Table.Td><RemoveButton label="Remove this stat" disabled={disabled} onClick={() => save(Object.fromEntries(Object.entries(stats).filter(([known]) => known !== id)))} /></Table.Td>
          </Table.Tr>
        ))}</Table.Tbody>
      </Table>}
      {!disabled && <div className="fieldRow">
        <AssetSelect label="Add a stat" choices={statChoices(assets, true).filter(({ value }) => !(value in stats) && !(`minecraft:${value}` in stats))} value="" disabled={disabled} onChange={(id) => id && save({ ...stats, [id]: Object.fromEntries((levels.length > 0 ? levels : [1]).map((level) => [level, 1])) })} />
        {simple.length > 0 && <Select label="Add a level" placeholder="Level" searchable value={null} data={Array.from({ length: 50 }, (_, index) => String(index + 1)).filter((level) => !levels.includes(Number(level)))}
          onChange={(level) => level && save({ ...stats, ...Object.fromEntries(simple.map(([id, value]) => { const values = byLevel(value); const lower = Object.keys(values).map(Number).filter((known) => known <= Number(level)).sort((left, right) => right - left)[0]; return [id, { ...values, [level]: values[lower] ?? 1 }]; })) })} />}
      </div>}
      {other.map(([id, value]) => <ValueField key={id} label={`${statName(id)} (random)`} value={value} kind="raw" disabled={disabled} onChange={(next) => save({ ...stats, [id]: next })} />)}
    </Card>
  );
}

const KINDS = [{ value: 'food', label: 'Meal' }, { value: 'potion', label: 'Potion' }, { value: 'coating', label: 'Weapon oil' }];

function Use({ data, disabled, assets, onFieldChange }: Props) {
  const enabled = isPlainObject(data.bonus);
  const bonus = asRecord(data.bonus);
  const attributes = asRecord(bonus.attributes);
  const change = (fields: Record<string, unknown>) => onFieldChange('bonus', { ...bonus, ...fields });
  return (
    <>
      <Card title="Bonus" hint="Stats the player has for a while after using the item. One meal, one potion and one weapon oil work at the same time.">
        <Checkbox label="Gives a bonus when it is used" checked={enabled} disabled={disabled} onChange={(event) => onFieldChange('bonus', event.currentTarget.checked ? { kind: 'food', minutes: 30, attributes: { max_health: 100 } } : undefined)} />
        {enabled && <>
          <div className="fieldRow">
            <Select label="Kind" allowDeselect={false} data={KINDS} value={String(bonus.kind ?? '')} disabled={disabled} onChange={(kind) => change({ kind })} />
            <NumberInput label="Lasts" suffix=" min" min={1} max={240} allowDecimal={false} value={Number(bonus.minutes ?? 30)} disabled={disabled} onChange={(minutes) => change({ minutes: Math.max(1, Number(minutes || 1)) })} />
          </div>
          {Object.entries(attributes).map(([id, value]) => <div className="listRow" key={id}>
            <div className="wide"><NumberInput label={attributeLabel(id)} value={Number(value)} disabled={disabled} onChange={(next) => change({ attributes: { ...attributes, [id]: Number(next || 0) } })} /></div>
            <RemoveButton label="Remove this stat" disabled={disabled} onClick={() => change({ attributes: Object.fromEntries(Object.entries(attributes).filter(([known]) => known !== id)) })} />
          </div>)}
          {!disabled && <AssetSelect label="Add a stat" choices={statChoices(assets, false).filter(({ value }) => !(value in attributes))} value="" disabled={disabled} onChange={(id) => id && change({ attributes: { ...attributes, [id]: 10 } })} />}
        </>}
      </Card>
      <Card title="War supplies">
        <NumberInput label="Supplies for the war chest" description="Players hand it in with a right click on land of their alliance. 0 means it cannot be handed in." min={0} allowDecimal={false} value={Number(data.warSupplies ?? 0)} disabled={disabled} onChange={(value) => onFieldChange('warSupplies', Number(value || 0) || undefined)} />
      </Card>
    </>
  );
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
  const uses = durability(data.patch);
  if (uses !== undefined && !(Number.isInteger(uses) && uses >= 1)) errors.durability = 'The durability must be a whole number above 0.';
  if (data.random != null && !isPlainObject(data.random)) errors.random = 'The random values must be a map.';
  if (data.bonus != null) {
    const bonus = asRecord(data.bonus);
    if (!KINDS.some(({ value }) => value === bonus.kind)) errors['bonus.kind'] = 'Choose the kind of the bonus.';
    if (!(Number(bonus.minutes) >= 1 && Number(bonus.minutes) <= 240)) errors['bonus.minutes'] = 'The bonus must last from 1 to 240 minutes.';
    if (Object.keys(asRecord(bonus.attributes)).length === 0) errors['bonus.attributes'] = 'The bonus needs at least one stat.';
  }
  for (const [id, value] of Object.entries(asRecord(data.baseAttributes))) {
    if (id === WEAPON_STRENGTH && (typeof value === 'number' ? [value] : Object.values(asRecord(value))).some((strength) => typeof strength === 'number' && strength <= 0)) errors['baseAttributes.strength'] = 'The weapon strength must be above 0.';
  }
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
