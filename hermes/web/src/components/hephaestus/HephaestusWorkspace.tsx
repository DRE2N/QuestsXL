import { ActionIcon, Checkbox, Menu, NumberInput, Select, Table, TextInput } from '@mantine/core';
import { IconPlus } from '@tabler/icons-react';
import type { AssetCatalog } from '../../api/types';
import { attributeLabel } from '../../lib/statCurve';
import { readTranslation, type Translation } from '../../lib/translations';
import { asRecord, omit } from '../../lib/values';
import { plainText } from '../../model/describe';
import { humanize } from '../../model/labels';
import { AddButton, Advanced, Card, EditorFrame, EmptyNote, OtherFields, RemoveButton, useYamlForm, type EditorSection, type FieldChange } from '../editor/EditorFrame';
import { AssetMultiSelect, AssetSelect, assetChoices, type Choice } from '../fields/AssetSelect';
import { FieldLabel } from '../fields/FieldLabel';
import { LocalizedText } from '../fields/LocalizedText';
import { TranslationPairField } from '../fields/TranslationField';
import { ValueField } from '../fields/ValueField';
import type { WorkspaceProps } from '../workspaces';
import { HephaestusMaterialsEditor, validateMaterials } from './HephaestusMaterialsEditor';
import { HephaestusRefiningEditor, validateRefining } from './HephaestusRefiningEditor';
import { HephaestusRepairEditor, validateRepair } from './HephaestusRepairEditor';
import { HephaestusCosmeticsEditor, HephaestusSilkDropsEditor } from './HephaestusDropAndCosmeticEditors';
import { itemSections } from './HephaestusItemEditor';
import './hephaestus.css';

type FormProps = { data: Record<string, any>; disabled: boolean; assets: AssetCatalog; onFieldChange: FieldChange };

/** Items, jobs, recipes, shops and everything else of Hephaestus. */
export function HephaestusWorkspace({ selectedType, selectedPath, yaml, assets, disabled, onYamlChange }: WorkspaceProps) {
  const { data, error, update } = useYamlForm(yaml, onYamlChange);
  const form: FormProps = { data, disabled, assets, onFieldChange: update };
  const single = (label: string, Form: (props: FormProps) => React.ReactNode, problems?: string[]): EditorSection[] => [{ id: 'main', label, problems, render: () => <Form {...form} /> }];
  const sections: Record<string, () => EditorSection[]> = {
    hephaestusItems: () => itemSections(form),
    hephaestusCosmetics: () => single('Cosmetics', HephaestusCosmeticsEditor),
    hephaestusSilkDrops: () => single('Silk drops', HephaestusSilkDropsEditor),
    hephaestusRefining: () => single('Reinforcing and orbs', HephaestusRefiningEditor, validateRefining(data)),
    hephaestusRepair: () => single('Repairs', HephaestusRepairEditor, validateRepair(data)),
    hephaestusMaterials: () => single('Materials', HephaestusMaterialsEditor, validateMaterials(data)),
    hephaestusUpgrades: () => single('Upgrade', UpgradeForm),
    hephaestusJobs: () => single('Job', JobForm),
    hephaestusVanillaRecipes: () => single('Recipe', VanillaRecipeForm),
    hephaestusJobRecipes: () => single('Recipe', JobRecipeForm),
    hephaestusShops: () => single('Shop', ShopForm)
  };
  const name = plainText(data.displayName ?? data.name) || jobText(data, 'name').en;
  return <EditorFrame title={name || selectedPath || 'New content'} path={selectedPath} yaml={yaml} disabled={disabled} error={error} onYamlChange={onYamlChange} sections={sections[selectedType]()} />;
}

function UpgradeForm({ data, disabled, assets, onFieldChange }: FormProps) {
  const rows = flattenAttributeRows(data.attributes || {});
  const save = (next: AttributeRow[]) => onFieldChange('attributes', attributesFromRows(next));
  const change = (index: number, fields: Partial<AttributeRow>) => save(rows.map((row, other) => other === index ? { ...row, ...fields } : row));
  const upgrades = assetChoices(assets.hephaestusUpgrades);
  return (
    <>
      <Card title="About">
        <LocalizedText label="Name" value={data.name} disabled={disabled} onChange={(value) => onFieldChange('name', value)} />
        <div className="fieldRow">
          <ItemIds label="Fits on" hint="Items or item tags." assets={assets} value={data.validItems} disabled={disabled} onChange={(value) => onFieldChange('validItems', value)} />
          <NumberInput label="From item level" min={0} value={Number(data.minimumLevel || 0)} disabled={disabled} onChange={(value) => onFieldChange('minimumLevel', Number(value || 0))} />
        </div>
        <AssetMultiSelect label="Needs these upgrades first" choices={upgrades} value={data.requiredUpgrades} disabled={disabled} placeholder="None" onChange={(value) => onFieldChange('requiredUpgrades', value)} />
        <AssetMultiSelect label="Does not work together with" choices={upgrades} value={data.incompatibleUpgrades} disabled={disabled} placeholder="None" onChange={(value) => onFieldChange('incompatibleUpgrades', value)} />
      </Card>
      {String(data.type || 'attribute_modifying') === 'attribute_modifying' && (
        <Card title="Stats it can give" hint="A higher weight makes a result more likely. The value is picked between min and max.">
          {rows.length > 0 && <Table>
            <Table.Thead><Table.Tr><Table.Th>Stat</Table.Th><Table.Th w={110}>From level</Table.Th><Table.Th w={100}>Min</Table.Th><Table.Th w={100}>Max</Table.Th><Table.Th w={100}>Weight</Table.Th><Table.Th w={50} /></Table.Tr></Table.Thead>
            <Table.Tbody>
              {rows.map((row, index) => (
                <Table.Tr key={index}>
                  <Table.Td><AssetSelect hideLabel label="Stat" choices={(assets.attributes ?? []).map(({ id }) => ({ value: id, label: attributeLabel(id) }))} value={row.attribute} disabled={disabled} onChange={(attribute) => attribute && change(index, { attribute })} /></Table.Td>
                  {(['level', 'min', 'max', 'weight'] as const).map((field) => <Table.Td key={field}><NumberInput aria-label={humanize(field)} value={row[field]} disabled={disabled} onChange={(value) => change(index, { [field]: Number(value || 0) })} /></Table.Td>)}
                  <Table.Td><RemoveButton label="Remove this stat" disabled={disabled} onClick={() => save(rows.filter((_, other) => other !== index))} /></Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>}
          <AddButton disabled={disabled} onClick={() => save([...rows, { attribute: 'minecraft:max_health', level: 0, min: 1, max: 1, weight: 100 }])}>Stat</AddButton>
        </Card>
      )}
      <Advanced>
        <TextInput label="ID" description="Other files refer to the upgrade by this. Changing it breaks them." value={String(data.id || '')} disabled={disabled} onChange={(event) => onFieldChange('id', event.currentTarget.value)} />
        <AssetSelect label="Kind of upgrade" choices={(assets.hephaestusUpgradeTypes ?? []).map(({ id }) => ({ value: id, label: humanize(id) }))} value={data.type || 'attribute_modifying'} disabled={disabled} onChange={(value) => onFieldChange('type', value)} />
      </Advanced>
      <OtherFields data={data} known={['id', 'type', 'name', 'minimumLevel', 'validItems', 'requiredUpgrades', 'incompatibleUpgrades', 'attributes']} disabled={disabled} onChange={(fields) => onFieldChange('$patch', fields)} />
    </>
  );
}

function JobForm({ data, disabled, assets, onFieldChange }: FormProps) {
  const text = (field: 'name' | 'description', label: string) => {
    const { en, de } = jobText(data, field);
    return <TranslationPairField label={label} en={en} de={de} disabled={disabled} compact={field === 'name'} onChange={(language, next) => {
      const { [field]: _nested, ...rest } = asRecord(data.translations);
      onFieldChange('translations', { ...rest, [`${field}.en`]: en, [`${field}.de`]: de, [`${field}.${language}`]: next });
    }} />;
  };
  return (
    <>
      <Card title="About">
        {text('name', 'Name')}
        {text('description', 'Description')}
        <div className="fieldRow">
          <NumberInput label="Highest level" min={1} value={Number(data.maxLevel || 100)} disabled={disabled} onChange={(value) => onFieldChange('maxLevel', Number(value || 1))} />
          <AssetSelect label="Workbench" hint="Players of this job right-click this block to craft. Without one they craft anywhere with /craft." placeholder="No special block" choices={assetChoices(assets.materials)} value={data.block === 'minecraft:bedrock' ? '' : data.block} disabled={disabled} onChange={(value) => onFieldChange('block', value || undefined)} />
        </div>
      </Card>
      <Advanced>
        <TextInput label="ID" description="Recipes and the progress of players refer to the job by this. Changing it breaks them." value={String(data.id || '')} disabled={disabled} onChange={(event) => onFieldChange('id', event.currentTarget.value)} />
        <ValueField label="Properties" value={data.properties || {}} kind="raw" disabled={disabled} onChange={(value) => onFieldChange('properties', value)} />
      </Advanced>
      <OtherFields data={data} known={['id', 'description', 'translations', 'maxLevel', 'block', 'properties']} disabled={disabled} onChange={(fields) => onFieldChange('$patch', fields)} />
    </>
  );
}

function VanillaRecipeForm({ data, disabled, assets, onFieldChange }: FormProps) {
  const shapeless = String(data.type || 'shaped').toLowerCase() === 'shapeless';
  const items = craftingItems(assets);
  const result = Object.keys(asRecord(data.result)).length > 0 ? data.result : { item: '', amount: 1 };
  const ingredients = shapeless ? listValue(data.ingredients) : [];
  return (
    <>
      <Card title="Result">
        <div className="listRow">
          <div className="wide"><AssetSelect opens="hephaestusItems" label="Item" choices={items} value={result.item} disabled={disabled} onChange={(item) => onFieldChange('result', { ...result, item })} /></div>
          <NumberInput className="narrow" label="Amount" min={1} value={Number(result.amount || 1)} disabled={disabled} onChange={(amount) => onFieldChange('result', { ...result, amount: Number(amount || 1) })} />
        </div>
        <ResultLevel result={result} disabled={disabled} onChange={(value) => onFieldChange('result', value)} />
      </Card>
      <Card title="Ingredients">
        <Checkbox label="The place in the grid matters" checked={!shapeless} disabled={disabled} onChange={(event) => {
          if (event.currentTarget.checked) onFieldChange('$patch', { type: 'shaped', ...shapedFrom(ingredients) });
          else onFieldChange('$patch', { type: 'shapeless', pattern: undefined, ingredients: patternRows(data.pattern).join('').split('').filter((symbol) => symbol.trim()).map((symbol) => String(asRecord(data.ingredients)[symbol] ?? '')).filter(Boolean) });
        }} />
        {!shapeless && <CraftingGrid pattern={patternRows(data.pattern)} ingredients={asRecord(data.ingredients)} items={items} disabled={disabled} onChange={(pattern, next) => onFieldChange('$patch', { pattern, ingredients: next })} />}
        {ingredients.map((ingredient, index) => (
          <div key={index} className="listRow">
            <div><AssetSelect opens="hephaestusItems" hideLabel label={`Ingredient ${index + 1}`} placeholder="Choose an item" choices={items} value={ingredient} disabled={disabled} onChange={(value) => onFieldChange('ingredients', ingredients.map((old, other) => other === index ? value : old))} /></div>
            <RemoveButton label="Remove this ingredient" disabled={disabled} onClick={() => onFieldChange('ingredients', ingredients.filter((_, other) => other !== index))} />
          </div>
        ))}
        {shapeless && <AddButton disabled={disabled || ingredients.length >= 9} onClick={() => onFieldChange('ingredients', [...ingredients, ''])}>Ingredient</AddButton>}
      </Card>
      <OtherFields data={data} known={['id', 'type', 'result', 'pattern', 'ingredients']} disabled={disabled} onChange={(fields) => onFieldChange('$patch', fields)} />
    </>
  );
}

function shapedFrom(items: string[]) {
  const symbols = new Map([...new Set(items.filter(Boolean))].map((item, index) => [item, String.fromCharCode(65 + index)]));
  const cells = items.filter(Boolean).map((item) => symbols.get(item)!).join('').padEnd(9, ' ').slice(0, 9);
  return { pattern: [0, 3, 6].map((start) => cells.slice(start, start + 3)), ingredients: Object.fromEntries([...symbols].map(([item, symbol]) => [symbol, item])) };
}

function ResultLevel({ result, disabled, onChange }: { result: Record<string, any>; disabled: boolean; onChange: (result: Record<string, unknown>) => void }) {
  const range = typeof result.level === 'object' && result.level ? result.level : parseLevelString(String(result.level ?? '0'));
  const set = (min: number, max: number) => onChange(max <= 0 ? omit(result, ['level']) : { ...result, level: min === max ? min : { min, max } });
  return (
    <div className="fieldRow">
      <NumberInput label="Lowest item level" description="Leave both at 0 if the item has no level." min={0} value={Number(range.min || 0)} disabled={disabled} onChange={(value) => set(Number(value || 0), Math.max(Number(value || 0), Number(range.max || 0)))} />
      <NumberInput label="Highest item level" min={0} value={Number(range.max || 0)} disabled={disabled} onChange={(value) => set(Math.min(Number(value || 0), Number(range.min || 0)), Number(value || 0))} />
    </div>
  );
}

function JobRecipeForm({ data, disabled, assets, onFieldChange }: FormProps) {
  const ingredients = objectList(data.ingredients);
  const byTier = Object.keys(asRecord(data.resultModifier)).length > 0 || String(data.resultType || '').toLowerCase() === 'dynamic';
  const save = (next: Record<string, any>[]) => onFieldChange('ingredients', listToObject(next));
  const items = craftingItems(assets);
  const setByTier = (next: boolean) => onFieldChange('$patch', next ? {
    resultType: 'dynamic', resultModifier: { baseItemId: data.result?.itemId || data.result?.item || '', baseAmount: data.result?.amount || 1, tierModifiers: {} }
  } : {
    resultType: 'fixed', resultModifier: undefined,
    result: Object.keys(asRecord(data.result)).length > 0 ? data.result : { itemId: data.resultModifier?.baseItemId || '', amount: data.resultModifier?.baseAmount || 1, itemLevel: 0, rarity: 'COMMON' }
  });
  const result = Object.keys(asRecord(data.result)).length > 0 ? data.result : { itemId: '', amount: 1, itemLevel: 0, rarity: 'COMMON' };
  return (
    <>
      <Card title="About">
        <div className="fieldRow">
          <TextInput label="Name" value={String(data.displayName ?? '')} disabled={disabled} onChange={(event) => onFieldChange('displayName', event.currentTarget.value)} />
          <AssetSelect label="Job" choices={assetChoices(assets.hephaestusJobs)} value={data.jobId} disabled={disabled} onChange={(value) => onFieldChange('jobId', value)} />
        </div>
        <div className="fieldRow">
          <NumberInput label="From job level" min={0} value={Number(data.requiredLevel || 0)} disabled={disabled} onChange={(value) => onFieldChange('requiredLevel', Number(value || 0))} />
          <NumberInput label="Experience" min={0} value={Number(data.baseExperience || 0)} disabled={disabled} onChange={(value) => onFieldChange('baseExperience', Number(value || 0))} />
          <NumberInput label="Takes (seconds)" min={0} decimalScale={2} value={Number(data.craftingTime || 0) / 20} disabled={disabled} onChange={(value) => onFieldChange('craftingTime', Math.round(Number(value || 0) * 20))} />
        </div>
        <Checkbox label="Players can discover it" checked={data.discoverable !== false} disabled={disabled} onChange={(event) => onFieldChange('discoverable', event.currentTarget.checked)} />
      </Card>
      <Card title="Ingredients">
        {ingredients.map((ingredient, index) => <Ingredient key={index} value={ingredient} items={items} disabled={disabled} onChange={(next) => save(ingredients.map((old, other) => other === index ? next : old))} onRemove={() => save(ingredients.filter((_, other) => other !== index))} />)}
        {ingredients.length === 0 && <EmptyNote>Players need nothing for this yet.</EmptyNote>}
        <AddButton disabled={disabled} onClick={() => save([...ingredients, { type: 'fixed', itemId: '', amount: 1, minLevel: 0, consumeOnCraft: true }])}>Ingredient</AddButton>
      </Card>
      <Card title="Result">
        <Checkbox label="Better ingredients give a better result" description="Uses the quality of the ingredients that players can choose from." checked={byTier} disabled={disabled} onChange={(event) => setByTier(event.currentTarget.checked)} />
        {byTier ? <ResultByTier value={asRecord(data.resultModifier)} items={items} assets={assets} disabled={disabled} onChange={(value) => onFieldChange('resultModifier', value)} /> : (
          <>
            <div className="listRow">
              <div className="wide"><AssetSelect opens="hephaestusItems" label="Item" choices={items} value={result.itemId ?? result.item} disabled={disabled} onChange={(itemId) => onFieldChange('result', { ...omit(result, ['item']), itemId })} /></div>
              <NumberInput className="narrow" label="Amount" min={1} value={Number(result.amount || 1)} disabled={disabled} onChange={(amount) => onFieldChange('result', { ...result, amount: Number(amount || 1) })} />
            </div>
            <ItemQuality value={result} assets={assets} disabled={disabled} onChange={(value) => onFieldChange('result', value)} />
          </>
        )}
      </Card>
      <Advanced>
        <TextInput label="ID" description="The progress of players refers to the recipe by this. Changing it breaks that." value={String(data.id || '')} disabled={disabled} onChange={(event) => onFieldChange('id', event.currentTarget.value)} />
        <Rarity label="Lowest rarity" assets={assets} value={data.minRarity} disabled={disabled} onChange={(value) => onFieldChange('minRarity', value)} />
      </Advanced>
      <OtherFields data={data} known={['id', 'displayName', 'jobId', 'requiredLevel', 'baseExperience', 'craftingTime', 'minRarity', 'discoverable', 'ingredients', 'result', 'resultType', 'resultModifier']} disabled={disabled} onChange={(fields) => onFieldChange('$patch', fields)} />
    </>
  );
}

function Ingredient({ value, items, disabled, onChange, onRemove }: { value: Record<string, any>; items: Choice[]; disabled: boolean; onChange: (value: Record<string, any>) => void; onRemove: () => void }) {
  const choice = value.type === 'choice';
  const options = objectList(asRecord(value.choice).options);
  const setOptions = (next: Record<string, any>[]) => onChange({ ...value, choice: { ...asRecord(value.choice), options: listToObject(next) } });
  const setOption = (index: number, fields: Record<string, unknown>) => setOptions(options.map((option, other) => other === index ? { ...option, ...fields } : option));
  const more = Number(value.minLevel || 0) > 0 || value.consumeOnCraft === false;
  return (
    <div className="listBox">
      <div className="listRow">
        {choice ? <TextInput label="Name of the choice" value={String(asRecord(value.choice).choiceId ?? '')} disabled={disabled} onChange={(event) => onChange({ ...value, choice: { ...asRecord(value.choice), choiceId: event.currentTarget.value } })} />
          : <div><AssetSelect opens="hephaestusItems" label="Item" choices={items} value={value.itemId} disabled={disabled} onChange={(itemId) => onChange({ ...value, itemId })} /></div>}
        <NumberInput className="narrow" label="Amount" min={1} value={Number(value.amount || 1)} disabled={disabled} onChange={(amount) => onChange({ ...value, amount: Number(amount || 1) })} />
        <RemoveButton label="Remove this ingredient" disabled={disabled} onClick={onRemove} />
      </div>
      {choice && options.map((option, index) => (
        <div key={index} className="listRow">
          <div><AssetSelect opens="hephaestusItems" label="One of" choices={items} value={option.itemId} disabled={disabled} onChange={(itemId) => setOption(index, { itemId })} /></div>
          <NumberInput className="narrow" label="Quality" value={Number(option.tier || 0)} disabled={disabled} onChange={(tier) => setOption(index, { tier: Number(tier || 0) })} />
          <NumberInput className="narrow" label="From item level" min={0} value={Number(option.minLevel || 0)} disabled={disabled} onChange={(minLevel) => setOption(index, { minLevel: Number(minLevel || 0) })} />
          <RemoveButton label="Remove this option" disabled={disabled} onClick={() => setOptions(options.filter((_, other) => other !== index))} />
        </div>
      ))}
      {choice && <AddButton disabled={disabled} onClick={() => setOptions([...options, { itemId: '', tier: options.length, minLevel: 0 }])}>Option</AddButton>}
      <details open={more || undefined}>
        <summary className="textButton">More</summary>
        <div className="fieldRow" style={{ marginTop: 8, alignItems: 'end' }}>
          <Checkbox label="Players can choose between items" checked={choice} disabled={disabled} onChange={(event) => onChange(event.currentTarget.checked
            ? { ...omit(value, ['itemId']), type: 'choice', choice: { choiceId: 'choice', options: listToObject(value.itemId ? [{ itemId: value.itemId, tier: 0, minLevel: 0 }] : []) } }
            : { ...omit(value, ['choice']), type: 'fixed', itemId: options[0]?.itemId ?? '' })} />
          <Checkbox label="Is used up" checked={value.consumeOnCraft !== false} disabled={disabled} onChange={(event) => onChange({ ...value, consumeOnCraft: event.currentTarget.checked })} />
          <NumberInput label="From item level" min={0} value={Number(value.minLevel || 0)} disabled={disabled} onChange={(minLevel) => onChange({ ...value, minLevel: Number(minLevel || 0) })} />
        </div>
      </details>
    </div>
  );
}

function ItemQuality({ value, assets, disabled, onChange }: { value: Record<string, any>; assets: AssetCatalog; disabled: boolean; onChange: (value: Record<string, any>) => void }) {
  return (
    <div className="fieldRow">
      <NumberInput label="Item level" min={0} value={Number(value.itemLevel || 0)} disabled={disabled} onChange={(itemLevel) => onChange({ ...value, itemLevel: Number(itemLevel || 0) })} />
      <Rarity label="Rarity" assets={assets} value={value.rarity} disabled={disabled} onChange={(rarity) => onChange({ ...value, rarity })} />
      <Sockets value={value.socketPattern} disabled={disabled} onChange={(socketPattern) => onChange(socketPattern ? { ...value, socketPattern } : omit(value, ['socketPattern']))} />
    </div>
  );
}

function ResultByTier({ value, items, assets, disabled, onChange }: { value: Record<string, any>; items: Choice[]; assets: AssetCatalog; disabled: boolean; onChange: (value: Record<string, unknown>) => void }) {
  const rows: Record<string, any>[] = Object.entries(asRecord(value.tierModifiers)).map(([tier, raw]) => ({ tier: Number(tier), ...asRecord(raw) }));
  const save = (next: Record<string, any>[]) => onChange({ ...value, tierModifiers: Object.fromEntries(next.map((row) => [String(row.tier), omit(row, ['tier'])])) });
  const change = (index: number, next: Record<string, any>) => save(rows.map((row, other) => other === index ? next : row));
  return (
    <>
      <div className="listRow">
        <div className="wide"><AssetSelect opens="hephaestusItems" label="Item" choices={items} value={value.baseItemId} disabled={disabled} onChange={(baseItemId) => onChange({ ...value, baseItemId })} /></div>
        <NumberInput className="narrow" label="Amount" min={1} value={Number(value.baseAmount || 1)} disabled={disabled} onChange={(amount) => onChange({ ...value, baseAmount: Number(amount || 1) })} />
      </div>
      {rows.map((row, index) => (
        <div key={index} className="listBox">
          <div className="listRow">
            <NumberInput className="narrow" label="From quality" value={row.tier} disabled={disabled} onChange={(tier) => typeof tier === 'number' && !rows.some((other) => other.tier === tier) && change(index, { ...row, tier })} />
            <div><AssetSelect label="Different item" placeholder="The same item" choices={items} value={row.itemId} disabled={disabled} onChange={(itemId) => change(index, itemId ? { ...row, itemId } : omit(row, ['itemId']))} /></div>
            <NumberInput className="narrow" label="Amount" min={0} value={Number(row.amount || 0) || ''} placeholder="Same" disabled={disabled} onChange={(amount) => change(index, amount ? { ...row, amount: Number(amount) } : omit(row, ['amount']))} />
            <RemoveButton label="Remove this quality" disabled={disabled} onClick={() => save(rows.filter((_, other) => other !== index))} />
          </div>
          <ItemQuality value={row} assets={assets} disabled={disabled} onChange={(next) => change(index, next)} />
        </div>
      ))}
      <AddButton disabled={disabled} onClick={() => save([...rows, { tier: nextTier(rows), itemLevel: 0, rarity: 'COMMON' }])}>Quality</AddButton>
    </>
  );
}

const TRADES = [{ value: 'BUY', label: 'Players buy' }, { value: 'SELL', label: 'Players sell' }, { value: 'BOTH', label: 'Both' }];

function ShopForm({ data, disabled, assets, onFieldChange }: FormProps) {
  const rows = shopRows(data.items);
  const save = (next: Record<string, any>[]) => onFieldChange('items', shopItemsFromRows(next));
  const items = craftingItems(assets).filter((item) => !rows.some((row) => row.itemId === item.value));
  const all = craftingItems(assets);
  const number = (index: number, field: string, label: string, off = false) => (
    <Table.Td>{!off && <NumberInput aria-label={label} min={0} value={Number(rows[index][field] || 0)} disabled={disabled} onChange={(value) => save(rows.map((row, other) => other === index ? { ...row, [field]: Number(value || 0) } : row))} />}</Table.Td>
  );
  return (
    <>
      <Card title="About"><TextInput label="Name" value={String(data.name || '')} disabled={disabled} onChange={(event) => onFieldChange('name', event.currentTarget.value)} /></Card>
      <Card title="Items">
        {rows.length > 0 && <Table>
          <Table.Thead><Table.Tr><Table.Th>Item</Table.Th><Table.Th w={150} /><Table.Th w={100}>Costs</Table.Th><Table.Th w={100}>Pays</Table.Th><Table.Th w={190}><FieldLabel label="Stock" hint="How many the shop has and after how many minutes it is full again. Empty means there are always enough." /></Table.Th><Table.Th w={50} /></Table.Tr></Table.Thead>
          <Table.Tbody>
            {rows.map((row, index) => {
              const trade = String(row.type || 'BUY').toUpperCase();
              const limited = Number(row.restockAmount ?? -1) >= 0;
              const set = (fields: Record<string, unknown>) => save(rows.map((old, other) => other === index ? { ...old, ...fields } : old));
              return (
                <Table.Tr key={row.itemId}>
                  <Table.Td>{all.find((item) => item.value === row.itemId)?.label ?? `${row.itemId} (not found)`}</Table.Td>
                  <Table.Td><Select aria-label="Trade" allowDeselect={false} value={trade} disabled={disabled} data={TRADES} onChange={(type) => set({ type })} /></Table.Td>
                  {number(index, 'buyPrice', 'Costs', trade === 'SELL')}
                  {number(index, 'sellPrice', 'Pays', trade === 'BUY')}
                  <Table.Td><div className="listRow">
                    <NumberInput aria-label="Stock" min={0} placeholder="∞" value={limited ? Number(row.restockAmount) : ''} disabled={disabled} onChange={(value) => set({ restockAmount: value === '' ? -1 : Number(value) })} />
                    {limited && <NumberInput aria-label="Minutes until it is full again" min={1} suffix=" min" value={Number(row.restockTime || 60)} disabled={disabled} onChange={(value) => set({ restockTime: Number(value || 1) })} />}
                  </div></Table.Td>
                  <Table.Td><RemoveButton label="Remove this item" disabled={disabled} onClick={() => save(rows.filter((_, other) => other !== index))} /></Table.Td>
                </Table.Tr>
              );
            })}
          </Table.Tbody>
        </Table>}
        {!disabled && <Select aria-label="Add an item" placeholder="Add an item" leftSection={<IconPlus size={14} />} searchable limit={100} nothingFoundMessage="Nothing found" value={null} data={items}
          onChange={(itemId) => itemId && save([...rows, { itemId, type: 'BUY', buyPrice: 10, sellPrice: 0, restockAmount: -1, restockTime: 60 }])} />}
      </Card>
      <OtherFields data={data} known={['id', 'name', 'items']} disabled={disabled} onChange={(fields) => onFieldChange('$patch', fields)} />
    </>
  );
}

function ItemIds({ assets, value, ...props }: { label: string; hint?: string; assets: AssetCatalog; value: unknown; disabled: boolean; onChange: (value: string[]) => void }) {
  return <AssetMultiSelect {...props} choices={craftingItems(assets)} value={value} placeholder="Everything" />;
}

function Rarity({ assets, value, onChange, ...props }: { label: string; assets: AssetCatalog; value: unknown; disabled: boolean; onChange: (value: string) => void }) {
  const ids = assets.hephaestusRarities?.length ? assets.hephaestusRarities.map(({ id }) => id) : ['COMMON', 'UNCOMMON', 'RARE', 'EPIC', 'LEGENDARY'];
  return <Select {...props} allowDeselect={false} value={String(value || 'COMMON')} data={ids.map((id) => ({ value: id, label: humanize(id) }))} onChange={(next) => onChange(next || 'COMMON')} />;
}

const itemChoices = new WeakMap<AssetCatalog, Choice[]>();

/** Our own items and the ones of the game. */
export function craftingItems(assets: AssetCatalog): Choice[] {
  let choices = itemChoices.get(assets);
  if (!choices) itemChoices.set(assets, choices = assetChoices([...new Map([...assets.materials, ...assets.items].map((item) => [item.id, item])).values()]));
  return choices;
}

/** Jobs save their texts as `name.en` in a section of their own. */
function jobText(data: Record<string, any>, field: string): Translation {
  const map = asRecord(data.translations);
  const nested = readTranslation(asRecord(map[field]));
  return { en: String(map[`${field}.en`] ?? map[`${field}.en_us`] ?? nested.en), de: String(map[`${field}.de`] ?? map[`${field}.de_de`] ?? nested.de) };
}

const SOCKETS = [{ id: 'R', label: 'Red' }, { id: 'G', label: 'Green' }, { id: 'B', label: 'Blue' }, { id: 'P', label: 'Any color' }];

function Sockets({ value, disabled, onChange }: { value: unknown; disabled: boolean; onChange: (value: string | undefined) => void }) {
  const pattern = String(value ?? '').toUpperCase().replace(/\s+/g, '');
  return (
    <div className="sockets">
      <FieldLabel label="Sockets" hint="Click a socket to remove it." />
      <div>
        {[...pattern].map((socket, index) => <button key={index} type="button" data-socket={socket} disabled={disabled} aria-label={`Remove the socket ${SOCKETS.find(({ id }) => id === socket)?.label ?? socket}`} onClick={() => onChange(pattern.slice(0, index) + pattern.slice(index + 1) || undefined)} />)}
        {!disabled && <Menu position="bottom-start"><Menu.Target><ActionIcon variant="light" aria-label="Add a socket"><IconPlus size={15} /></ActionIcon></Menu.Target>
          <Menu.Dropdown>{SOCKETS.map(({ id, label }) => <Menu.Item key={id} onClick={() => onChange(pattern + id)}>{label}</Menu.Item>)}</Menu.Dropdown></Menu>}
        {disabled && !pattern && <span>None</span>}
      </div>
    </div>
  );
}

function CraftingGrid({ pattern, ingredients, disabled, items, onChange }: { pattern: string[]; ingredients: Record<string, unknown>; disabled: boolean; items: Choice[]; onChange: (pattern: string[], ingredients: Record<string, unknown>) => void }) {
  const cellItem = (row: number, col: number) => {
    const symbol = pattern[row]?.[col] || ' ';
    return symbol.trim() ? String(ingredients[symbol] || '') : '';
  };
  const setCell = (row: number, col: number, item: string) => {
    const rows = patternRows(pattern);
    const nextIngredients = { ...ingredients };
    if (!item) {
      rows[row] = replaceAt(rows[row], col, ' ');
      onChange(rows, pruneIngredients(rows, nextIngredients));
      return;
    }
    let symbol = Object.entries(nextIngredients).find(([, value]) => value === item)?.[0] || nextSymbol(nextIngredients);
    nextIngredients[symbol] = item;
    rows[row] = replaceAt(rows[row], col, symbol);
    onChange(rows, pruneIngredients(rows, nextIngredients));
  };
  return (
    <div className="craftingGrid">
      {[0, 1, 2].map((row) => [0, 1, 2].map((col) => (
        <AssetSelect key={`${row}-${col}`} hideLabel label={`Row ${row + 1}, column ${col + 1}`} placeholder="Empty" choices={items} value={cellItem(row, col)} disabled={disabled} onChange={(value) => setCell(row, col, value)} />
      )))}
    </div>
  );
}

type AttributeRow = { attribute: string; level: number; min: number; max: number; weight: number };

function flattenAttributeRows(attributes: Record<string, any>): AttributeRow[] {
  const rows: AttributeRow[] = [];
  for (const [attribute, levels] of Object.entries(asRecord(attributes))) {
    for (const [level, raw] of Object.entries(asRecord(levels))) {
      if (Array.isArray(raw)) {
        raw.forEach((entry) => rows.push({ attribute, level: Number(level), min: Number(asRecord(entry).min || 0), max: Number(asRecord(entry).max || 0), weight: Number(asRecord(entry).weight || 0) }));
      } else {
        for (const [value, weight] of Object.entries(asRecord(raw))) rows.push({ attribute, level: Number(level), min: Number(value), max: Number(value), weight: Number(weight || 0) });
      }
    }
  }
  return rows;
}

function attributesFromRows(rows: AttributeRow[]) {
  const result: Record<string, Record<string, Array<{ min: number; max: number; weight: number }>>> = {};
  rows.forEach((row) => {
    if (!result[row.attribute]) result[row.attribute] = {};
    const level = String(row.level || 0);
    if (!result[row.attribute][level]) result[row.attribute][level] = [];
    result[row.attribute][level].push({ min: row.min, max: row.max, weight: row.weight });
  });
  return result;
}

function listValue(value: unknown): string[] {
  if (Array.isArray(value)) return value.map(String);
  if (value == null || value === '') return [];
  return String(value).split(',').map((part) => part.trim()).filter(Boolean);
}

function objectList(value: unknown): Record<string, any>[] {
  if (Array.isArray(value)) return value.map(asRecord);
  return Object.entries(asRecord(value)).sort(([left], [right]) => Number(left) - Number(right)).map(([, raw]) => asRecord(raw));
}

function listToObject(rows: Record<string, any>[]) {
  return Object.fromEntries(rows.map((row, index) => [String(index), row]));
}

function patternRows(value: unknown): string[] {
  const rows = Array.isArray(value) ? value.map(String) : [];
  return [0, 1, 2].map((index) => (rows[index] || '').padEnd(3, ' ').slice(0, 3));
}

function replaceAt(value: string, index: number, next: string) {
  return value.slice(0, index) + next + value.slice(index + 1);
}

function nextSymbol(ingredients: Record<string, unknown>) {
  for (const symbol of 'ABCDEFGHIJKLMNOPQRSTUVWXYZ') if (!ingredients[symbol]) return symbol;
  return 'Z';
}

function pruneIngredients(pattern: string[], ingredients: Record<string, unknown>) {
  const used = new Set(pattern.join('').split('').filter((symbol) => symbol.trim()));
  return Object.fromEntries(Object.entries(ingredients).filter(([symbol]) => used.has(symbol)));
}

function parseLevelString(value: string) {
  const [min, max = min] = value.split('-').map((part) => Number(part.trim() || 0));
  return { min, max };
}

function nextTier(rows: Record<string, any>[]) {
  return rows.reduce((max, row) => Math.max(max, Number(row.tier || 0)), 0) + 1;
}

function shopRows(value: unknown): Record<string, any>[] {
  return Object.entries(asRecord(value)).map(([itemId, raw]) => ({ itemId, ...asRecord(raw) }));
}

function shopItemsFromRows(rows: Record<string, any>[]) {
  const result: Record<string, Record<string, unknown>> = {};
  rows.forEach((row) => {
    const itemId = String(row.itemId || '').trim();
    if (!itemId) return;
    result[itemId] = omit(row, ['itemId']);
  });
  return result;
}
