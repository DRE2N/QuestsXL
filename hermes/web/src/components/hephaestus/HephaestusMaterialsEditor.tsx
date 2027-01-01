import type { AssetCatalog } from '../../api/types';
import { asRecord } from '../../lib/values';
import { AddButton, Card, EmptyNote, OtherFields, RemoveButton, type FieldChange } from '../editor/EditorFrame';
import { AssetMultiSelect, AssetSelect, assetChoices } from '../fields/AssetSelect';
import { craftingItems } from './HephaestusWorkspace';

type Props = { data: Record<string, any>; disabled: boolean; assets: AssetCatalog; onFieldChange: FieldChange };

/** Materials that exist twice, and those that players cannot get. */
export function HephaestusMaterialsEditor({ data, disabled, assets, onFieldChange }: Props) {
  const rows = Object.entries(asRecord(data.replace)).map(([vanilla, own]) => [vanilla, String(own ?? '')] as const);
  const save = (next: ReadonlyArray<readonly [string, string]>) => onFieldChange('replace', Object.fromEntries(next));
  const change = (index: number, vanilla: string, own: string) => save(rows.map((row, other) => other === index ? [vanilla, own] as const : row));
  const game = assetChoices(assets.materials);
  const ours = assetChoices(assets.items.filter(({ id }) => !id.startsWith('minecraft:')));
  return (
    <>
      <Card title="One item instead of two" hint="Some materials exist in the game and as an item of ours. Players only ever get ours. What they already have turns into ours, and furnaces and workbenches make ours as well.">
        {rows.length === 0 && <EmptyNote>Nothing is replaced.</EmptyNote>}
        {rows.map(([vanilla, own], index) => (
          <div key={index} className="listRow">
            <AssetSelect label="Item of the game" choices={game.filter(({ value }) => value === vanilla || !rows.some(([used]) => used === value))} value={vanilla} disabled={disabled} onChange={(value) => change(index, value, own)} />
            <AssetSelect label="Becomes" opens="hephaestusItems" choices={ours} value={own} disabled={disabled} onChange={(value) => change(index, vanilla, value)} />
            <RemoveButton label="Keep the item of the game" disabled={disabled} onClick={() => save(rows.filter((_, other) => other !== index))} />
          </div>
        ))}
        <AddButton disabled={disabled || rows.some(([vanilla]) => !vanilla)} onClick={() => save([...rows, ['', '']])}>Item</AddButton>
      </Card>
      <Card title="Not available yet" hint="Nobody can get these at the moment. Job recipes that need them are hidden, and so are recipes that need what only those make.">
        <AssetMultiSelect label="Items without a source" hint="Take an item out once players can get it, such as from a mob, a shop or a recipe. Its recipes show up again right after publishing." choices={craftingItems(assets)} value={data.unobtainable} disabled={disabled} placeholder="Everything can be found" onChange={(value) => onFieldChange('unobtainable', value)} />
      </Card>
      <OtherFields data={data} known={['replace', 'unobtainable']} disabled={disabled} onChange={(fields) => onFieldChange('$patch', fields)} />
    </>
  );
}

/** Mirrors the check in HermesContentService. */
export function validateMaterials(data: Record<string, any>): string[] {
  const problems: string[] = [];
  for (const [vanilla, own] of Object.entries(asRecord(data.replace))) {
    if (!vanilla) problems.push('Choose the item of the game that is replaced.');
    else if (!/^minecraft:[a-z0-9_]+$/.test(vanilla)) problems.push(`Only items of the game can be replaced, not ${vanilla}.`);
    else if (!/^[a-z0-9_.-]+:[a-z0-9_./-]+$/.test(String(own ?? '')) || String(own).startsWith('minecraft:')) problems.push(`Choose the item of ours that takes the place of ${vanilla}.`);
  }
  return problems;
}
