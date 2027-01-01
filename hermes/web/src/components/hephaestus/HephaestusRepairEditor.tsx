import { NumberInput } from '@mantine/core';
import type { AssetCatalog } from '../../api/types';
import { asRecord } from '../../lib/values';
import { humanize } from '../../model/labels';
import { Card, OtherFields, type FieldChange } from '../editor/EditorFrame';

type Props = { data: Record<string, any>; disabled: boolean; assets: AssetCatalog; onFieldChange: FieldChange };
const RARITIES = ['TRASH', 'COMMON', 'UNCOMMON', 'RARE', 'EPIC', 'LEGENDARY', 'MYTHIC'];
/** What Hephaestus uses for a field that is missing. */
const DEFAULTS = { weaponHits: 6000, armorHits: 2500, death: 0.1, base: 2, perLevel: 0.5, amount: 4, discount: 0.5 };

function rules(data: Record<string, any>) {
  const wear = asRecord(data.wear), price = asRecord(data.price), material = asRecord(data.material);
  const number = (section: Record<string, unknown>, field: keyof typeof DEFAULTS) => Number(section[field] ?? DEFAULTS[field]);
  return {
    weaponHits: number(wear, 'weaponHits'), armorHits: number(wear, 'armorHits'), death: number(wear, 'death'), base: number(price, 'base'), perLevel: number(price, 'perLevel'),
    amount: number(material, 'amount'), discount: number(material, 'discount'), rarity: RARITIES.map((id) => Number(asRecord(price.rarity)[id] ?? 1))
  };
}

/** How fast gear wears out and what a repair costs. */
export function HephaestusRepairEditor({ data, disabled, onFieldChange }: Props) {
  const { weaponHits, armorHits, death, base, perLevel, amount, discount, rarity } = rules(data);
  const set = (section: 'wear' | 'price' | 'material', fields: Record<string, unknown>) => onFieldChange(section, { ...asRecord(data[section]), ...fields });
  const example = Math.max(1, Math.ceil((base + perLevel * 20) * rarity[RARITIES.indexOf('RARE')] - 1e-9));
  return (
    <>
      <Card title="Wear" hint="Gear never breaks. Once it is worn out, it gives no stats until it is repaired.">
        <div className="fieldRow">
          <NumberInput label="Hits with a weapon" description="Until a new one is worn out." min={1} allowDecimal={false} thousandSeparator=" " value={weaponHits} disabled={disabled} onChange={(value) => set('wear', { weaponHits: Number(value || 1) })} />
          <NumberInput label="Hits taken in armor" description="Until a new piece is worn out." min={1} allowDecimal={false} thousandSeparator=" " value={armorHits} disabled={disabled} onChange={(value) => set('wear', { armorHits: Number(value || 1) })} />
          <NumberInput label="Lost on death" description="Of the full durability, for worn and held gear." suffix=" %" min={0} max={100} value={percent(death)} disabled={disabled} onChange={(value) => set('wear', { death: share(value) })} />
        </div>
      </Card>
      <Card title="Price" hint={`For an item that is completely worn out. Half the wear costs half. A rare item of level 20 costs ${example} herone at the moment.`}>
        <div className="fieldRow">
          <NumberInput label="Base price" description="Every item costs at least this much." suffix=" herone" min={0} step={0.5} value={base} disabled={disabled} onChange={(value) => set('price', { base: Number(value || 0) })} />
          <NumberInput label="More for each item level" description="Makes better gear more expensive." suffix=" herone" min={0} step={0.1} value={perLevel} disabled={disabled} onChange={(value) => set('price', { perLevel: Number(value || 0) })} />
        </div>
        <p className="emptyNote">The rarity multiplies the price. At 1 it changes nothing.</p>
        <div className="fieldRow">
          {RARITIES.map((id, index) => <NumberInput key={id} label={humanize(id.toLowerCase())} prefix="x " min={0} step={0.25} value={rarity[index]} disabled={disabled} onChange={(value) => set('price', { rarity: { ...asRecord(asRecord(data.price).rarity), [id]: Number(value || 0) } })} />)}
        </div>
      </Card>
      <Card title="Paying with ingots" hint="Players can bring ingots to pay less. It is the ingot that also reinforces the item, see Reinforcing and Orbs. If one of the two is 0, repairs only cost money.">
        <div className="fieldRow">
          <NumberInput label="Ingots" description="For an item that is completely worn out." min={0} allowDecimal={false} value={amount} disabled={disabled} onChange={(value) => set('material', { amount: Number(value || 0) })} />
          <NumberInput label="Saves" description="Of the price." suffix=" %" min={0} max={100} value={percent(discount)} disabled={disabled} onChange={(value) => set('material', { discount: share(value) })} />
        </div>
      </Card>
      <OtherFields data={data} known={['wear', 'price', 'material']} disabled={disabled} onChange={(fields) => onFieldChange('$patch', fields)} />
    </>
  );
}

const percent = (value: number) => Math.round(value * 1000) / 10;
const share = (value: number | string) => Math.round(Number(value || 0) * 10) / 1000;

/** Mirrors RepairConfig.validate. */
export function validateRepair(data: Record<string, any>): string[] {
  const { weaponHits, armorHits, death, base, perLevel, amount, discount, rarity } = rules(data);
  const problems: string[] = [];
  if (!(weaponHits >= 1 && armorHits >= 1)) problems.push('Gear must last for at least 1 hit.');
  if (!(death >= 0 && death <= 1)) problems.push('A death can cost 0 to 100 % of the durability.');
  if (![base, perLevel, ...rarity].every((value) => value >= 0)) problems.push('Prices must not be negative.');
  if (!(amount >= 0)) problems.push('The ingots for a repair must not be negative.');
  if (!(discount >= 0 && discount <= 1)) problems.push('Ingots can save 0 to 100 % of the price.');
  return problems;
}
