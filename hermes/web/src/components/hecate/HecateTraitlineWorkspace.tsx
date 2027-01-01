import { useEffect, useMemo, useState } from 'react';
import { Button, ColorInput, NumberInput, TagsInput, TextInput } from '@mantine/core';
import { parse } from 'yaml';
import { bonusesFromTable, writeBonus } from '../../lib/levelBonus';
import { attributeLabel } from '../../lib/statCurve';
import { readTranslation } from '../../lib/translations';
import { asRecord } from '../../lib/values';
import { plainText } from '../../model/describe';
import { Card, EditorFrame, EmptyNote, OtherFields, useYamlForm } from '../editor/EditorFrame';
import { AssetMultiSelect, AssetSelect, assetChoices } from '../fields/AssetSelect';
import { LocalizedText } from '../fields/LocalizedText';
import type { WorkspaceProps } from '../workspaces';
import { HecateTraitSlotsEditor } from './HecateTraitSlotsEditor';
import { LevelBonusEditor } from './LevelBonusEditor';
import { LevelTexts } from './LevelTexts';
import { SkillBarEditor } from './SkillBarEditor';

const KNOWN = ['class', 'displayName', 'description', 'attackModifierDescription', 'spells', 'defaultSpellSlots', 'spellUnlockLevels', 'ultimate', 'specialActionKeys', 'innateTraits', 'traitSlots',
  'energyColor', 'energySymbol', 'armorTags', 'weaponTags', 'accessoryTags', 'levelBonuses', 'healthMultiplier', 'playerDamageMultiplier', 'levelUpMessage', 'levelMessages', 'characterLevels', 'initialLevelRequirement'];
const STATS = ['attack_speed', 'max_health', 'advantage_physical', 'advantage_magical', 'resistance_physical', 'resistance_magical', 'penetration_physical', 'penetration_magical',
  'stat_health_regen', 'stat_healingpower', 'stat_crit_chance', 'stat_crit_damage', 'stat_cdr', 'stat_tenacity', 'stat_energy', 'stat_energy_regen', 'movement_speed'];
const ARMOR = ['armor.light', 'armor.medium', 'armor.heavy'];
const WEAPONS = ['sword', 'shortsword', 'greatsword', 'axe', 'hammer', 'dagger', 'spear', 'glaive', 'shield', 'seeker'].map((weapon) => `weapon.${weapon}`);

export function HecateTraitlineWorkspace({ selectedPath, yaml, assets, disabled, contentAccess, onYamlChange }: WorkspaceProps) {
  const { data, error, update, patch } = useYamlForm(yaml, onYamlChange);
  const classStats = useClassStats(data.class, contentAccess);
  const name = data.displayName ? plainText(readTranslation(data.displayName).en || readTranslation(data.displayName).any) : '';
  return (
    <EditorFrame title={name || selectedPath || 'New traitline'} path={selectedPath} yaml={yaml} disabled={disabled} error={error} onYamlChange={onYamlChange} sections={[
      {
        id: 'about', label: 'About', problems: [!data.class && 'Choose the class this traitline belongs to.', !data.displayName && 'Give the traitline a name.'].filter((problem) => typeof problem === 'string'),
        render: () => <>
          <Card title="About">
            <LocalizedText label="Name" value={data.displayName} disabled={disabled} onChange={(value) => update('displayName', value)} />
            <LocalizedText label="Description" long lines value={data.description} disabled={disabled} onChange={(value) => update('description', value)} />
            <LocalizedText label="What the basic attack does" long lines value={data.attackModifierDescription} disabled={disabled} onChange={(value) => update('attackModifierDescription', value)} />
            <div className="fieldRow">
              <AssetSelect label="Class" choices={assetChoices(assets.hecateClasses).map((choice) => ({ ...choice, value: choice.value.replace(/\.ya?ml$/, '') }))} value={data.class} disabled={disabled} onChange={(value) => update('class', value)} />
              <NumberInput label="Available from level" min={0} value={Number(data.initialLevelRequirement ?? 0)} disabled={disabled} onChange={(value) => update('initialLevelRequirement', Number(value || 0))} />
            </div>
          </Card>
          <Card title="Energy">
            <div className="fieldRow">
              <ColorInput label="Color" value={String(data.energyColor ?? '#00FF00')} disabled={disabled} onChangeEnd={(value) => update('energyColor', value)} />
              <TextInput label="Symbol" value={String(data.energySymbol ?? '')} placeholder="⚡" disabled={disabled} onChange={(event) => update('energySymbol', event.currentTarget.value || undefined)} />
            </div>
          </Card>
        </>
      },
      { id: 'skills', label: 'Skills', render: () => <Card title="Skill bar" hint="Slots 1 to 4 open at levels 1 to 4 and the ultimate at level 5."><SkillBarEditor data={data} assets={assets} disabled={disabled} onChange={patch} /></Card> },
      {
        id: 'traits', label: 'Traits', render: () => <>
          <Card title="Always active"><AssetMultiSelect label="Traits every player of this traitline has" choices={assetChoices(assets.spellbookTraits)} value={data.innateTraits} disabled={disabled} placeholder="None" onChange={(value) => update('innateTraits', value)} /></Card>
          <Card title="To choose from" hint="Players pick one trait for each slot outside of combat. The first is free, each of the others costs one passed trial."><HecateTraitSlotsEditor value={data.traitSlots} assets={assets} disabled={disabled} onChange={(value) => update('traitSlots', value)} /></Card>
        </>
      },
      {
        id: 'levels', label: 'Levels', render: () => <>
          <Card title="Stats by level" hint={`What this traitline adds to the stats of the class. ${classStats.size > 0 ? `The class itself decides on: ${[...classStats].map(attributeLabel).join(', ')}.` : ''}`}>
            {data.characterLevels ? <OldTable table={data.characterLevels} classStats={classStats} disabled={disabled} onConvert={patch} /> : (
              <LevelBonusEditor value={asRecord(data.levelBonuses)} attributes={STATS} fromClass={classStats} disabled={disabled} onChange={(value) => update('levelBonuses', value)} />
            )}
          </Card>
          <Card title="Health" hint="Compared to the other traitlines of the class. Heals and shields of the caster change with it.">
            <NumberInput label="Share of the class health" suffix=" %" min={1} max={500} value={Math.round(Number(data.healthMultiplier ?? 1) * 1000) / 10} disabled={disabled}
              onChange={(value) => { if (Number(value) > 0) update('healthMultiplier', Number(value) === 100 ? undefined : Math.round(Number(value) * 10) / 1000); }} />
          </Card>
          <Card title="Against players" hint="All damage of this traitline to other players, also of weapon hits. Mobs are not affected. The factor for everyone is in the combat settings.">
            <NumberInput label="Damage to players" suffix=" %" min={1} max={500} value={Math.round(Number(data.playerDamageMultiplier ?? 1) * 1000) / 10} disabled={disabled}
              onChange={(value) => { if (Number(value) > 0) update('playerDamageMultiplier', Number(value) === 100 ? undefined : Math.round(Number(value) * 10) / 1000); }} />
          </Card>
          <Card title="Text for a new level"><LevelTexts data={data} disabled={disabled} onChange={patch} /></Card>
        </>
      },
      {
        id: 'equipment', label: 'Equipment', render: () => (
          <Card title="Equipment" hint="Items need one of these tags to fit.">
            <TagsInput label="Armor" data={ARMOR} value={tags(data.armorTags)} disabled={disabled} onChange={(value) => update('armorTags', value)} />
            <TagsInput label="Weapons" data={WEAPONS} value={tags(data.weaponTags)} disabled={disabled} onChange={(value) => update('weaponTags', value)} />
            <TagsInput label="Rings and necklaces" placeholder={tags(data.accessoryTags).length > 0 ? undefined : 'All of them'} value={tags(data.accessoryTags)} disabled={disabled} onChange={(value) => update('accessoryTags', value.length > 0 ? value : undefined)} />
          </Card>
        )
      },
      ...(Object.keys(data).some((key) => !KNOWN.includes(key)) ? [{ id: 'other', label: 'Other', render: () => <OtherFields data={data} known={KNOWN} disabled={disabled} onChange={patch} /> }] : [])
    ]} />
  );
}

/** Files from before the curves have a table with a row for every level. */
function OldTable({ table, classStats, disabled, onConvert }: { table: unknown; classStats: ReadonlySet<string>; disabled: boolean; onConvert: (fields: Record<string, unknown>) => void }) {
  const bonuses = useMemo(() => bonusesFromTable(table, classStats), [table, classStats]);
  const changed = bonuses.filter(({ off }) => off > 0.011);
  return (
    <>
      <EmptyNote>This traitline still has a table with a row for every level. Turn it into curves to edit it here.
        {changed.length === 0 ? ' No stat changes.' : ` ${changed.map(({ attribute, off }) => `${attributeLabel(attribute)} differs by up to ${off}`).join(', ')}.`} The texts for single levels are removed.</EmptyNote>
      <Button w="fit-content" disabled={disabled} onClick={() => onConvert(convertedLevels(bonuses))}>Turn it into curves</Button>
    </>
  );
}

function convertedLevels(bonuses: ReturnType<typeof bonusesFromTable>) {
  return { characterLevels: undefined, levelBonuses: bonuses.length > 0 ? Object.fromEntries(bonuses.map(({ attribute, bonus }) => [attribute, writeBonus(bonus)])) : undefined };
}

/** The stats that the class has a curve for. */
function useClassStats(id: unknown, access: WorkspaceProps['contentAccess']): ReadonlySet<string> {
  const [stats, setStats] = useState<ReadonlySet<string>>(new Set());
  useEffect(() => {
    if (!id || !access) return;
    let current = true;
    access.load('hecateClasses', `${String(id).replace(/\.ya?ml$/, '')}.yml`)
      .then(({ yaml }) => { if (current) setStats(new Set(Object.keys(asRecord(asRecord(parse(yaml)).attributeCurves)).map((name) => name.replace(/^minecraft:/, '')))); })
      .catch(() => { if (current) setStats(new Set()); });
    return () => { current = false; };
  }, [id]);
  return stats;
}

function tags(value: unknown): string[] {
  return Array.isArray(value) ? value.map(String) : [];
}
