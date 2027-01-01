import { useEffect, useMemo, useState } from 'react';
import { ActionIcon, Checkbox, MultiSelect, NumberInput, SegmentedControl, Select, Slider, Switch } from '@mantine/core';
import { IconArrowDown, IconArrowUp } from '@tabler/icons-react';
import { api } from '../../api/client';
import type { AssetCatalog } from '../../api/types';
import { asRecord, isPlainObject, omit } from '../../lib/values';
import { MobSettingFields } from '../aether/MobSettingFields';
import { settingsOf, withValue } from '../aether/mobSettings';
import { AddButton, Advanced, Card, EditorFrame, EmptyNote, OtherFields, RemoveButton, useYamlForm, type FieldChange } from '../editor/EditorFrame';
import { AssetMultiSelect, AssetSelect, assetChoices, withCurrent } from '../fields/AssetSelect';
import { FieldLabel } from '../fields/FieldLabel';
import { PlainTranslationField } from '../fields/TranslationField';
import type { WorkspaceProps } from '../workspaces';
import { DungeonExample } from './DungeonExample';
import { type BuiltChamber, BLOCKS, GROUP_ROLES, DOORS, HAZARDS, KINDS, LEVELS, LEVEL_RULES, OATHS, PATTERNS, ROLES, TRIALS, TWISTS, attacksOf, withAttacks, type Attack, MAX_RAID_PLAYERS, asRaid, doorsToFights, dungeonProblems, floorsOf, isPiece, raidOf, mixShares } from './dungeon';
import './ariadne.css';

const KNOWN = ['name', 'level', 'itemLevel', 'maxPlayers', 'floors', 'chambersPerFloor', 'hordes', 'creatures', 'mixes', 'blocks', 'handmade', 'minLevel', 'difficulty', 'shop', 'twists', 'doors', 'secrets', 'rewards', 'floorStyles', 'hazards', 'trials', 'raid'];
type SectionProps = { data: Record<string, any>; assets: AssetCatalog; disabled: boolean; update: FieldChange };

/** Editor for one dungeon. What a chamber looks like in detail is built in the game or generated. */
export function DungeonWorkspace({ selectedPath, yaml, assets, disabled, onYamlChange }: WorkspaceProps) {
  const { data, error, update, patch } = useYamlForm(yaml, onYamlChange);
  const problems = useMemo(() => dungeonProblems(data, assets), [data, assets]);
  const props = { data, assets, disabled, update };
  const id = selectedPath.split('/').at(-1)!.replace(/\.ya?ml$/, '');
  return (
    <EditorFrame title={data.name?.en || id || 'New dungeon'} path={selectedPath} yaml={yaml} disabled={disabled} error={error} onYamlChange={onYamlChange}
      tabs={[{ id: 'example', label: 'Example', content: <DungeonExample id={id} yaml={yaml} levels={levelsOf(data)} most={Math.max(1, Number(data.maxPlayers ?? 4))} /> }]}
      sections={[
        { id: 'about', label: 'About', problems: problems.about, render: () => <><About {...props} patch={patch} /><OtherFields data={data} known={KNOWN} disabled={disabled} onChange={patch} /></> },
        { id: 'enemies', label: 'Enemies', problems: problems.enemies, render: () => <Enemies {...props} /> },
        { id: 'fights', label: 'Fights', problems: problems.fights, render: () => <Fights {...props} /> },
        { id: 'difficulty', label: 'Difficulty', problems: problems.difficulty, render: () => <DifficultyRules {...props} /> },
        { id: 'finds', label: 'Shop, twists, dangers', problems: problems.finds, render: () => <Finds {...props} /> },
        { id: 'rewards', label: 'Rewards', problems: problems.rewards, render: () => <Rewards {...props} /> },
        { id: 'chambers', label: 'Chambers', problems: problems.chambers, render: () => <Chambers {...props} /> },
        { id: 'look', label: 'Look', problems: problems.look, render: () => <Look {...props} /> }
      ]} />
  );
}

/** Without the section, a dungeon only has the normal level. */
const levelsOf = (data: Record<string, any>) => isPlainObject(data.difficulty) ? Math.max(0, Math.min(5, Number(data.difficulty.levels ?? 5))) : 0;

/** Chooses between what the whole dungeon has and what a single floor has instead. */
function FloorPicker({ floors, floor, onChange }: { floors: number; floor: number; onChange: (floor: number) => void }) {
  if (floors < 2) return null;
  return <>
    <SegmentedControl size="xs" w="fit-content" aria-label="Floor" value={String(floor)} onChange={(value) => onChange(Number(value))}
      data={[{ value: '0', label: 'All floors' }, ...Array.from({ length: floors }, (_, index) => ({ value: String(index + 1), label: `Floor ${index + 1}` }))]} />
    {floor > 0 && <EmptyNote>{`What you leave empty here is the same as on all floors.`}</EmptyNote>}
  </>;
}

/** Where a floor keeps its own settings. Floor 0 is the whole dungeon. */
const floorPath = (floor: number) => floor === 0 ? '' : `floorStyles.${floor}.`;
const floorData = (data: Record<string, any>, floor: number) => floor === 0 ? data : asRecord(asRecord(data.floorStyles)[floor]);

function Whole({ label, hint, value, min, max, disabled, onChange }: { label: string; hint?: string; value: unknown; min: number; max: number; disabled: boolean; onChange: (value: number) => void }) {
  return <NumberInput label={label} description={hint} min={min} max={max} allowDecimal={false} value={value == null ? '' : Number(value)} disabled={disabled} onChange={(next) => next !== '' && onChange(Number(next))} />;
}

function About({ data, disabled, update, patch }: SectionProps & { patch: (next: Record<string, any>) => void }) {
  const raid = raidOf(data);
  const chambers = floorsOf(data) * Number(data.chambersPerFloor ?? 6);
  return <>
    <Card title="About">
      <PlainTranslationField label="Name" value={data.name} disabled={disabled} onChange={(language, text) => update(`name.${language}`, text)} />
      <div className="fieldRow">
        <Whole label="Level" hint="Everyone plays at this level, whatever level they have outside." min={1} max={100} value={data.level} disabled={disabled} onChange={(value) => update('level', value)} />
        <Whole label="Gear level" hint="Gear counts as if it had this level." min={1} max={100} value={data.itemLevel} disabled={disabled} onChange={(value) => update('itemLevel', value)} />
        <Whole label="Players at most" min={1} max={raid ? MAX_RAID_PLAYERS : 4} value={data.maxPlayers} disabled={disabled} onChange={(value) => update('maxPlayers', value)} />
        <Whole label="Lowest level to enter" min={1} max={100} value={data.minLevel ?? 5} disabled={disabled} onChange={(value) => update('minLevel', value)} />
      </div>
    </Card>
    <Card title="Length">
      <SegmentedControl size="xs" w="fit-content" aria-label="Kind" disabled={disabled} value={raid ? 'raid' : 'dungeon'} onChange={(value) => patch(asRaid(data, value === 'raid'))}
        data={[{ value: 'dungeon', label: 'Dungeon' }, { value: 'raid', label: 'Raid' }]} />
      {raid ? <EmptyNote>{`The same ${raid.length === 1 ? 'chamber' : `${raid.length} chambers`} every time, for up to ${MAX_RAID_PLAYERS} players. Choose them under Chambers.`}</EmptyNote> : <>
      <div className="fieldRow">
        <Whole label="Floors" hint="Each floor ends with a guardian." min={1} max={10} value={data.floors} disabled={disabled} onChange={(value) => update('floors', value)} />
        <Whole label="Chambers on each floor" hint="The last ones are always a horde, a place to rest and the guardian." min={3} max={12} value={data.chambersPerFloor} disabled={disabled} onChange={(value) => update('chambersPerFloor', value)} />
      </div>
      <EmptyNote>{`${chambers} chambers, about ${Math.round(chambers * 1.6)} minutes.`}</EmptyNote>
      </>}
    </Card>
  </>;
}

function Enemies({ data, assets, disabled, update }: SectionProps) {
  const [role, setRole] = useState('swarm');
  const floors = floorsOf(data);
  const [picked, setFloor] = useState(0);
  const floor = picked <= floors ? picked : 0;
  const mobs = asRecord(floorData(data, floor).creatures);
  const shown = ROLES.find(({ id }) => id === role)!;
  const creatures: Array<Record<string, any>> = mobs[role] ?? [];
  const raid = raidOf(data);
  const built = useBuiltChambers();
  // Chambers that are not built yet can still be chosen.
  const arenas = (raid ?? []).filter((name) => name && (built.find((chamber) => chamber.name === name)?.kind ?? 'guardian') === 'guardian');
  const save = (next: Array<Record<string, any>>) => update(`${floorPath(floor)}creatures.${role}`, next.length > 0 ? next : undefined);
  const change = (index: number, field: string, value: unknown) => save(creatures.map((creature, other) => {
    if (other !== index) return creature;
    const next = { ...creature, [field]: value };
    if (value === undefined) delete next[field];
    return next;
  }));
  const strong = role === 'elite' || role === 'guardian' || role === 'bruiser' || role === 'controller';
  return (
    <Card title="Enemies" hint="Each fight picks at random from the mobs of a kind.">
      <FloorPicker floors={floors} floor={floor} onChange={setFloor} />
      <div className="roleTabs" role="tablist">
        {ROLES.map(({ id, label }) => <button key={id} type="button" role="tab" aria-selected={id === role} onClick={() => setRole(id)}>{label}<small>{mobs[id]?.length ?? 0}</small></button>)}
      </div>
      <EmptyNote>{shown.hint}</EmptyNote>
      {creatures.map((creature, index) => (
        <div key={index} className="listBox">
          <div className="listRow">
            <AssetSelect label="Mob" choices={assetChoices(assets.mobs)} value={creature.id} opens="aetherMobs" disabled={disabled}
              onChange={(value) => save(creatures.map((other, at) => at === index ? { ...omit(other, ['settings']), id: value } : other))} />
            <RemoveButton label="Remove mob" disabled={disabled} onClick={() => save(creatures.filter((_, other) => other !== index))} />
          </div>
          <div className="fieldRow">
            {([['health', 'Health'], ['damage', 'Damage'], ['size', 'Size']] as const).map(([field, label]) => (
              <NumberInput key={field} label={label} description="Compared to the mob outside of the dungeon." suffix=" %" min={field === 'size' ? 20 : 1} max={field === 'size' ? 500 : undefined} step={10} value={Math.round(Number(creature[field] ?? 1) * 100)} disabled={disabled}
                onChange={(value) => value !== '' && change(index, field, Number(value) === 100 && field === 'size' ? undefined : Number(value) / 100)} />
            ))}
            {(role === 'elite' && asRecord(data.hordes).eliteHealthPerPlayer == null || role === 'guardian' && asRecord(data.hordes).guardianHealthPerPlayer == null) && <NumberInput label="Health for a full group" description="The last player adds the most health. Less than 100 % softens that." suffix=" %" min={10} max={100} step={5} value={Math.round(Number(creature.fullGroup ?? 1) * 100)} disabled={disabled}
              onChange={(value) => value !== '' && change(index, 'fullGroup', Number(value) === 100 ? undefined : Number(value) / 100)} />}
          </div>
          {role === 'guardian' && raid && <Select label="Only in chamber" description="Without one it can appear in every guardian chamber." placeholder="Every chamber" clearable disabled={disabled}
            data={withCurrent(arenas.map((name) => ({ value: name, label: name })), creature.chamber ? [creature.chamber] : [])} value={creature.chamber ?? null} onChange={(value) => change(index, 'chamber', value ?? undefined)} />}
          {(strong || attacksOf(creature).length > 0) && <Attacks attacks={attacksOf(creature)} spells={assetChoices(assets.spellbookSpells)} phases={role === 'guardian'} disabled={disabled}
            onChange={(attacks) => save(creatures.map((other, at) => at === index ? withAttacks(other, attacks) : other))} />}
          <MobSettings creature={creature} assets={assets} disabled={disabled} onChange={(settings) => change(index, 'settings', settings)} />
        </div>
      ))}
      {creatures.length === 0 && <EmptyNote>No mobs of this kind yet.</EmptyNote>}
      <AddButton disabled={disabled} onClick={() => save([...creatures, { id: '', health: 1, damage: 1 }])}>Mob</AddButton>
    </Card>
  );
}

/** What the file of a mob says about the creatures it calls and its attacks, and what is different in this dungeon. */
function MobSettings({ creature, assets, disabled, onChange }: { creature: Record<string, any>; assets: AssetCatalog; disabled: boolean; onChange: (settings: Record<string, unknown> | undefined) => void }) {
  const mob = assets.mobs.find(({ id }) => id === creature.id);
  const groups = settingsOf(mob ?? {}, assets).filter(({ fields }) => fields.length > 0);
  if (groups.length === 0) return null;
  const values = asRecord(creature.settings);
  const fields = (shown: typeof groups) => <MobSettingFields groups={shown} values={values} instead={mob?.settings ?? {}} assets={assets} disabled={disabled} onChange={(path, value) => onChange(withValue(values, path, value))} />;
  const called = groups.filter(({ mobs }) => mobs?.length);
  const others = groups.filter(({ mobs }) => !mobs?.length);
  return <>
    {called.length > 0 && <div><FieldLabel label="Creatures it calls" hint="What you leave empty is the same as in the file of the mob." />{fields(called)}</div>}
    {others.length > 0 && <Advanced label={called.length > 0 ? 'Its other settings in this dungeon' : 'Its settings in this dungeon'}><EmptyNote>What you leave empty is the same as in the file of the mob.</EmptyNote>{fields(others)}</Advanced>}
  </>;
}

function useBuiltChambers() {
  const [built, setBuilt] = useState<BuiltChamber[]>([]);
  useEffect(() => { void api<BuiltChamber[]>('/api/dungeons/chambers').then(setBuilt).catch(() => undefined); }, []);
  return built;
}

const PHASES = [{ value: '1', label: 'From the start' }, { value: '2', label: 'From phase 2' }, { value: '3', label: 'From phase 3' }, { value: '4', label: 'From phase 4' }];
const OFTEN = [{ value: '1', label: 'Rarely' }, { value: '2', label: 'Normal' }, { value: '3', label: 'More often' }, { value: '4', label: 'Often' }];

function Attacks({ attacks, spells, phases, disabled, onChange }: { attacks: Attack[]; spells: Array<{ value: string; label: string }>; phases: boolean; disabled: boolean; onChange: (attacks: Attack[]) => void }) {
  const change = (index: number, next: Attack) => onChange(attacks.map((attack, other) => other === index ? next : attack));
  return (
    <div>
      <FieldLabel label="Special attacks" hint={`Patterns show on the ground before they hit. Spells are those of the players, and any made for mobs under Spells.${phases ? ' A guardian changes its phase as it loses health. Phase 4 only exists on the higher challenge levels.' : ''}`} />
      {attacks.map((attack, index) => {
        const { pattern: _, spell: __, ...rest } = attack;
        const often = String(attack.often ?? 2);
        return (
          <div key={index} className="listRow">
            <Select aria-label="Attack" placeholder="Choose an attack" searchable allowDeselect={false} limit={200} disabled={disabled} value={attack.pattern ? `pattern:${attack.pattern}` : attack.spell ? `spell:${attack.spell}` : null}
              data={[{ group: 'On the ground', items: PATTERNS.map(({ value, label }) => ({ value: `pattern:${value}`, label })) },
                { group: 'Spells', items: withCurrent(spells, attack.spell ? [attack.spell] : []).map(({ value, label }) => ({ value: `spell:${value}`, label })) }]}
              onChange={(value) => value && change(index, value.startsWith('spell:') ? { ...rest, spell: value.slice(6) } : { ...rest, pattern: value.slice(8) })} />
            {phases && <Select aria-label="Phase" allowDeselect={false} disabled={disabled} data={PHASES} value={String(attack.from ?? 1)} onChange={(value) => change(index, { ...attack, from: Number(value) })} />}
            <Select aria-label="How often" allowDeselect={false} disabled={disabled} data={OFTEN.some(({ value }) => value === often) ? OFTEN : [...OFTEN, { value: often, label: `${often} times` }]} value={often} onChange={(value) => change(index, { ...attack, often: Number(value) })} />
            <RemoveButton label="Remove attack" disabled={disabled} onClick={() => onChange(attacks.filter((_, other) => other !== index))} />
          </div>
        );
      })}
      <AddButton disabled={disabled} onClick={() => onChange([...attacks, {}])}>Special attack</AddButton>
    </div>
  );
}

function Fights({ data, disabled, update }: SectionProps) {
  const hordes = asRecord(data.hordes);
  const floors = floorsOf(data);
  const atOnce: number[] = Array.isArray(hordes.atOnce) ? hordes.atOnce : [];
  const amount = (floor: number) => atOnce[Math.min(floor, atOnce.length - 1)] ?? 25;
  const extraPowers = Number(hordes.boonEvery ?? 0) > 0;
  const doors = asRecord(data.doors);
  const mixes: Array<Record<string, number>> = Array.isArray(data.mixes) ? data.mixes : [];
  const saveMix = (index: number, mix: Record<string, number>) => update('mixes', mixes.map((old, other) => other === index ? mix : old));
  return <>
    <Card title="How strong">
      <NumberInput label="Strength of all enemies" description="Their health and damage, special attacks included. 200 % is twice as strong." maw={420} suffix=" %" min={10} max={1000} step={10} value={Math.round(Number(hordes.strength ?? 1) * 100)} disabled={disabled} onChange={(value) => value !== '' && update('hordes.strength', Number(value) / 100)} />
      <div>
        <FieldLabel label="Strength for a single player" hint={raidOf(data) ? 'Larger groups are in between, the largest gets the full strength.' : 'Groups of two and three are in between, four get the full strength.'} />
        <Slider mt={6} mb={18} maw={420} min={10} max={100} step={5} label={(value) => `${value} %`} marks={[{ value: 10, label: '10 %' }, { value: 50, label: 'half' }, { value: 100, label: 'all' }]} value={Math.round(Number(hordes.soloStrength ?? 1) * 100)} disabled={disabled} onChange={(value) => update('hordes.soloStrength', value / 100)} />
      </div>
      <NumberInput label="Guardian health per further player" description="Share of the health against a single player. The largest group meets the health set for the guardian, smaller ones less. Below 100 % a guardian is harder alone. Empty: it follows the strength and number of enemies." placeholder="Like the other enemies" maw={420} suffix=" %" min={0} max={300} step={5} value={hordes.guardianHealthPerPlayer == null ? '' : Math.round(Number(hordes.guardianHealthPerPlayer) * 100)} disabled={disabled} onChange={(value) => update('hordes.guardianHealthPerPlayer', value === '' ? undefined : Number(value) / 100)} />
      <NumberInput label="Elite health per further player" description="A single player meets the health set for the elite, and each further one adds this share of it. There is one elite for every two players. Empty: it follows the strength and number of enemies." placeholder="Like the other enemies" maw={420} suffix=" %" min={0} max={300} step={5} value={hordes.eliteHealthPerPlayer == null ? '' : Math.round(Number(hordes.eliteHealthPerPlayer) * 100)} disabled={disabled} onChange={(value) => update('hordes.eliteHealthPerPlayer', value === '' ? undefined : Number(value) / 100)} />
    </Card>
    <Card title="How many" hint={`${raidOf(data) ? 'For the largest group.' : 'For four players.'} The more enemies, the wilder it gets.`}>
      <div className="fieldRow">
        {Array.from({ length: floors }, (_, floor) => <Whole key={floor} label={floors === 1 ? 'Enemies at once' : `Enemies at once, floor ${floor + 1}`} min={1} max={150} value={amount(floor)} disabled={disabled}
          onChange={(value) => update('hordes.atOnce', Array.from({ length: Math.max(floors, atOnce.length) }, (__, other) => other === floor ? value : amount(other)))} />)}
      </div>
      <div>
        <FieldLabel label="A single player gets" hint="Larger groups are in between." />
        <Slider mt={6} mb={18} maw={420} min={10} max={100} step={5} label={(value) => `${value} %`} marks={[{ value: 10, label: '10 %' }, { value: 50, label: 'half' }, { value: 100, label: 'all' }]} value={Math.round(Number(hordes.soloShare ?? 0.5) * 100)} disabled={disabled} onChange={(value) => update('hordes.soloShare', value / 100)} />
      </div>
    </Card>
    <Card title="Powers" hint="What players may choose during a run. More powers make the dungeon easier.">
      <div className="fieldRow">
        <Whole label="Powers after each chamber" hint="Trials give twice as many." min={0} max={5} value={hordes.boonsPerChamber ?? 1} disabled={disabled} onChange={(value) => update('hordes.boonsPerChamber', value)} />
      </div>
      <Switch label="Extra powers for defeating many enemies" checked={extraPowers} disabled={disabled} onChange={(event) => update('hordes.boonEvery', event.currentTarget.checked ? 3 : 0)} />
      {extraPowers && <NumberInput label="One extra power" description="For a full group on the first floor. Smaller groups and other floors follow their number of enemies." prefix="after " suffix=" enemies" maw={420} min={1} allowDecimal={false} value={Math.round(Number(hordes.boonEvery) * amount(0))} disabled={disabled}
        onChange={(value) => Number(value) > 0 && update('hordes.boonEvery', Math.max(0.01, Math.round((Number(value) / amount(0)) * 100) / 100))} />}
    </Card>
    <Card title="Groups" hint="Each wave is one of these groups. The numbers say how the enemies are split.">
      {mixes.map((mix, index) => (
        <div key={index} className="listBox">
          <div className="mixBar" aria-hidden="true">{mixShares(mix).map(({ id, label, share }) => <i key={id} data-role={id} style={{ flexGrow: share }} title={`${label} ${share} %`}>{share >= 14 ? `${label} ${share} %` : ''}</i>)}</div>
          <div className="listRow">
            {GROUP_ROLES.map(({ id, label }) => <NumberInput key={id} label={label} min={0} allowDecimal={false} hideControls value={Number(mix[id] ?? 0)} disabled={disabled} onChange={(value) => {
              const next = { ...mix, [id]: Number(value || 0) };
              if (!next[id]) delete next[id];
              saveMix(index, next);
            }} />)}
            <RemoveButton label="Remove group" disabled={disabled} onClick={() => update('mixes', mixes.filter((_, other) => other !== index))} />
          </div>
        </div>
      ))}
      <AddButton disabled={disabled} onClick={() => update('mixes', [...mixes, { swarm: 8, rusher: 2 }])}>Group</AddButton>
    </Card>
    {!raidOf(data) && <Card title="Doors" hint="After each chamber, one door leads to an ordinary fight. The others can lead to something special.">
      <div className="fieldRow">
        {DOORS.map(({ id, label, usual }) => <Whole key={id} label={label} min={0} max={100} value={doors[id] ?? usual} disabled={disabled} onChange={(value) => update(`doors.${id}`, value)} />)}
      </div>
      <EmptyNote>{`Out of 100 of these doors, ${doorsToFights(data)} lead to an ordinary fight.`}</EmptyNote>
    </Card>}
    <Card title="Trials" hint="The door shows what waits there. Trials pay twice.">
      <Rules label="Possible trials" all={TRIALS} value={data.trials} disabled={disabled} onChange={(value) => update('trials', value)} />
    </Card>
  </>;
}

/** Checkboxes for rules that all are allowed until someone chooses. */
function Rules({ label, all, value, disabled, onChange }: { label: string; all: typeof OATHS; value: unknown; disabled: boolean; onChange: (value: string[]) => void }) {
  return <Checkbox.Group label={label} value={Array.isArray(value) ? value.map((entry) => String(entry).toLowerCase()) : all.map((rule) => rule.value)} onChange={onChange}>
    <div className="ruleList">{all.map((rule) => <Checkbox key={rule.value} value={rule.value} label={rule.label} description={rule.hint} disabled={disabled} />)}</div>
  </Checkbox.Group>;
}

function DifficultyRules({ data, disabled, update }: SectionProps) {
  const difficulty = asRecord(data.difficulty);
  const levels = levelsOf(data);
  return <>
    <Card title="Challenge levels" hint="Winning on one level opens the next. Each level keeps the rules of those before it.">
      <Select label="Highest level" w={220} allowDeselect={false} data={LEVELS.map((label, value) => ({ value: String(value), label: value === 0 ? 'Only normal' : label }))} value={String(levels)} disabled={disabled} onChange={(value) => update('difficulty.levels', Number(value))} />
      {levels > 0 && <ol className="levelRules">{LEVEL_RULES.slice(0, levels).map((rule, index) => <li key={rule}><b>{LEVELS[index + 1]}</b> {rule}</li>)}</ol>}
      {levels > 0 && <div className="fieldRow">
        <NumberInput label="More enemies" description="From Challenge I on." prefix="+" suffix=" %" min={0} max={100} step={5} value={Math.round((Number(difficulty.crowded ?? 1.25) - 1) * 100)} disabled={disabled} onChange={(value) => value !== '' && update('difficulty.crowded', 1 + Number(value) / 100)} />
        {levels > 2 && <NumberInput label="Time between attacks" description="From Challenge III on." suffix=" %" min={30} max={100} step={5} value={Math.round(Number(difficulty.pause ?? 0.7) * 100)} disabled={disabled} onChange={(value) => value !== '' && update('difficulty.pause', Number(value) / 100)} />}
        {levels > 2 && <NumberInput label="Time to get out of the way" description="From Challenge III on." suffix=" %" min={50} max={100} step={5} value={Math.round(Number(difficulty.warning ?? 0.8) * 100)} disabled={disabled} onChange={(value) => value !== '' && update('difficulty.warning', Number(value) / 100)} />}
      </div>}
    </Card>
    {levels > 0 && <Card title="Oaths" hint="Groups can add them to a challenge level for a better place in the rankings.">
      <Rules label="Groups can choose" all={OATHS} value={difficulty.oaths} disabled={disabled} onChange={(value) => update('difficulty.oaths', value)} />
    </Card>}
  </>;
}

function Finds({ data, disabled, update }: SectionProps) {
  const shop = isPlainObject(data.shop) ? data.shop as Record<string, any> : undefined;
  const twists = isPlainObject(data.twists) ? data.twists as Record<string, any> : undefined;
  const hazards = isPlainObject(data.hazards) ? data.hazards as Record<string, any> : undefined;
  return <>
    <Card title="Shop" hint="Players earn obols during a run and spend them in the chamber before the guardian. What is left is lost. Smaller groups get more for each enemy, because they meet fewer.">
      <Switch label="This dungeon has a shop" checked={!!shop} disabled={disabled} onChange={(event) => update('shop', event.currentTarget.checked ? { perChamber: 25, perKill: 1, power: 220, evolution: 320, reroll: 90 } : undefined)} />
      {shop && <>
        <div className="fieldRow">
          <Whole label="Obols for a chamber" min={0} max={1000} value={shop.perChamber ?? 25} disabled={disabled} onChange={(value) => update('shop.perChamber', value)} />
          <Whole label="Obols for an enemy" min={0} max={100} value={shop.perKill ?? 1} disabled={disabled} onChange={(value) => update('shop.perKill', value)} />
        </div>
        <div className="fieldRow">
          <Whole label="Price of a power" min={1} max={10000} value={shop.power ?? 90} disabled={disabled} onChange={(value) => update('shop.power', value)} />
          <Whole label="Price of an evolution" min={1} max={10000} value={shop.evolution ?? 160} disabled={disabled} onChange={(value) => update('shop.evolution', value)} />
          <Whole label="Price of another choice" min={1} max={10000} value={shop.reroll ?? 40} disabled={disabled} onChange={(value) => update('shop.reroll', value)} />
        </div>
      </>}
    </Card>
    <Card title="Twists" hint="Some fights have a special condition. The door shows which one.">
      <NumberInput label="How often" w={220} suffix=" % of fights" min={0} max={100} step={5} value={twists ? Math.round(Number(twists.chance ?? 0.25) * 100) : 0} disabled={disabled} onChange={(value) => value !== '' && update('twists.chance', Number(value) / 100)} />
      {Number(twists?.chance ?? (twists ? 0.25 : 0)) > 0 && <Rules label="Possible twists" all={TWISTS} value={twists?.allowed} disabled={disabled} onChange={(value) => update('twists.allowed', value)} />}
    </Card>
    <Card title="Dangers" hint="Things in generated chambers that hurt everyone. Players can use them against the enemies. Chambers and set pieces built by hand have their own.">
      <NumberInput label="How often" w={220} suffix=" % of fights" min={0} max={100} step={5} value={hazards ? Math.round(Number(hazards.chance ?? 0.4) * 100) : 0} disabled={disabled} onChange={(value) => value !== '' && update('hazards.chance', Number(value) / 100)} />
      {Number(hazards?.chance ?? (hazards ? 0.4 : 0)) > 0 && <Rules label="Possible dangers" all={HAZARDS} value={hazards?.allowed} disabled={disabled} onChange={(value) => update('hazards.allowed', value)} />}
    </Card>
    <Card title="Hidden treasures" hint="A cleared chamber can hide a door to a treasure.">
      <NumberInput label="How often" w={220} suffix=" % of chambers" min={0} max={100} value={Math.round(Number(data.secrets ?? 0) * 100)} disabled={disabled} onChange={(value) => value !== '' && update('secrets', Number(value) / 100)} />
    </Card>
  </>;
}

function RewardItems({ label, hint, items, assets, disabled, onChange }: { label: string; hint: string; items: Array<Record<string, any>>; assets: AssetCatalog; disabled: boolean; onChange: (items: Array<Record<string, any>>) => void }) {
  const change = (index: number, fields: Record<string, unknown>) => onChange(items.map((item, other) => other === index ? { ...item, ...fields } : item));
  return <div>
    <FieldLabel label={label} hint={hint} />
    {items.map((item, index) => (
      <div key={index} className="listRow">
        <AssetSelect label="Item" opens="hephaestusItems" choices={assetChoices(assets.items)} value={item.item} disabled={disabled} onChange={(value) => change(index, { item: value })} />
        <Whole label="Amount" min={1} max={64} value={item.amount ?? 1} disabled={disabled} onChange={(value) => change(index, { amount: value })} />
        <NumberInput label="Chance" suffix=" %" min={1} max={100} value={Math.round(Number(item.chance ?? 1) * 100)} disabled={disabled} onChange={(value) => Number(value) > 0 && change(index, { chance: Number(value) / 100 })} />
        <RemoveButton label="Remove item" disabled={disabled} onClick={() => onChange(items.filter((_, other) => other !== index))} />
      </div>
    ))}
    <AddButton disabled={disabled} onClick={() => onChange([...items, { item: '', amount: 1, chance: 1 }])}>Item</AddButton>
  </div>;
}

function Rewards({ data, assets, disabled, update }: SectionProps) {
  const rewards = asRecord(data.rewards);
  const list = (name: string): Array<Record<string, any>> => Array.isArray(rewards[name]) ? rewards[name] : [];
  return <>
    <Card title="Experience" hint="For the character of every player. As a part of a level, so it fits every level. A whole run should give about 40 %.">
      <div className="fieldRow">
        <Whole label="% of a level for each cleared chamber" hint="Also if the run fails." min={0} max={100} value={asRecord(rewards.xp).chamber ?? 0} disabled={disabled} onChange={(value) => update('rewards.xp.chamber', value)} />
        <Whole label="% of a level for winning" hint="On top of the chambers." min={0} max={100} value={asRecord(rewards.xp).win ?? 0} disabled={disabled} onChange={(value) => update('rewards.xp.win', value)} />
      </div>
    </Card>
    <Card title="Items" hint="Every player gets their own.">
      <RewardItems label="For each cleared chamber" hint="Also if the run fails." items={list('chamber')} assets={assets} disabled={disabled} onChange={(items) => update('rewards.chamber', items)} />
      <RewardItems label="For winning" hint="On top of the items for the chambers." items={list('win')} assets={assets} disabled={disabled} onChange={(items) => update('rewards.win', items)} />
      <div className="fieldRow">
        <NumberInput label="More on each challenge level" description="Items and XP." prefix="+" suffix=" %" min={0} max={200} step={5} value={Math.round(Number(rewards.perLevel ?? 0.15) * 100)} disabled={disabled} onChange={(value) => value !== '' && update('rewards.perLevel', Number(value) / 100)} />
        <Whole label="Wins that pay in a week" hint="After that, only the chambers pay." min={0} max={1000} value={rewards.weeklyWins ?? 7} disabled={disabled} onChange={(value) => update('rewards.weeklyWins', value)} />
        <Whole label="War supplies" hint="For the player's alliance, for winning." min={0} max={10000} value={rewards.supplies ?? 0} disabled={disabled} onChange={(value) => update('rewards.supplies', value)} />
      </div>
    </Card>
    <Card title="First win">
      <Switch label="Gives a mastery point" checked={isPlainObject(data.rewards) && rewards.mastery !== false} disabled={disabled} onChange={(event) => update('rewards.mastery', event.currentTarget.checked)} />
      <AssetMultiSelect label="Cosmetics" hint="For the wardrobe of the player." choices={assetChoices(assets.hephaestusCosmetics)} value={rewards.looks} disabled={disabled} placeholder="None" onChange={(value) => update('rewards.looks', value)} />
    </Card>
  </>;
}


function Chambers({ data, disabled, update }: SectionProps) {
  const built = useBuiltChambers();
  const handmade = asRecord(data.handmade);
  const chosen: string[] = Array.isArray(handmade.chambers) ? handmade.chambers.map(String) : [];
  const floors = floorsOf(data);
  const allowed = asRecord(handmade.floors);
  const pieces = new Set(built.filter(({ kind }) => isPiece(kind)).map(({ name }) => name));
  const save = (names: string[]) => update('handmade', withoutFloors({ ...handmade, chambers: names }, (name) => names.includes(name)));
  const picker = (own: boolean, label: string, none: string) => {
    const mine = chosen.filter((name) => pieces.has(name) === own);
    const others = chosen.filter((name) => pieces.has(name) !== own);
    const broken = built.filter(({ name, problems }) => mine.includes(name) && problems.length > 0);
    return <>
      <MultiSelect label={label} placeholder={mine.length === 0 ? none : undefined} searchable disabled={disabled} value={mine}
        data={withCurrent(built.filter(({ kind }) => isPiece(kind) === own).map(({ name, kind }) => ({ value: name, label: `${name} (${KINDS[kind] ?? kind})` })), mine)} onChange={(value) => save(own ? [...others, ...value] : [...value, ...others])} />
      {broken.map(({ name, problems }) => <p key={name} className="fieldError">{name}: {problems.join(' ')}</p>)}
      {floors > 1 && mine.length > 0 && <div>
        <FieldLabel label="Floors" hint="They keep the blocks they were built with, so choose where they fit. Nothing chosen means every floor." />
        {mine.map((name) => <MultiSelect key={name} mt={6} label={name} placeholder={asFloors(allowed[name]).length === 0 ? 'Every floor' : undefined} disabled={disabled}
          value={asFloors(allowed[name])} data={withCurrent(Array.from({ length: floors }, (_, index) => ({ value: String(index + 1), label: `Floor ${index + 1}` })), asFloors(allowed[name]))}
          onChange={(value) => update('handmade', withoutFloors({ ...handmade, floors: { ...allowed, [name]: value.map(Number).sort((a, b) => a - b) } }, () => true))} />)}
      </div>}
    </>;
  };
  const raid = raidOf(data);
  if (raid) {
    const whole = built.filter(({ kind }) => !isPiece(kind));
    const saveRaid = (names: string[]) => update('raid.chambers', names);
    const swap = (index: number, other: number) => saveRaid(raid.map((name, at) => at === index ? raid[other] : at === other ? raid[index] : name));
    const last = whole.find(({ name }) => name === raid.at(-1));
    return (
      <Card title="Chambers of the raid" hint="Players go through them in this order. The last one is for the guardian.">
        <EmptyNote>Build them in the game: write /dungeon build, a name and a kind, mark the entrance and an exit, and save.</EmptyNote>
        {raid.map((name, index) => (
          <div key={index} className="listRow">
            <Select aria-label={`Chamber ${index + 1}`} placeholder="Choose a chamber" searchable allowDeselect={false} disabled={disabled} value={name || null} style={{ flex: 1 }}
              data={withCurrent(whole.map(({ name: value, kind }) => ({ value, label: `${value} (${KINDS[kind] ?? kind})` })), name ? [name] : [])} onChange={(value) => saveRaid(raid.map((old, at) => at === index ? value ?? '' : old))}
              error={whole.find((chamber) => chamber.name === name)?.problems.join(' ') || undefined} />
            <ActionIcon variant="subtle" aria-label="Move up" disabled={disabled || index === 0} onClick={() => swap(index, index - 1)}><IconArrowUp size={16} /></ActionIcon>
            <ActionIcon variant="subtle" aria-label="Move down" disabled={disabled || index === raid.length - 1} onClick={() => swap(index, index + 1)}><IconArrowDown size={16} /></ActionIcon>
            <RemoveButton label="Remove chamber" disabled={disabled} onClick={() => saveRaid(raid.filter((_, at) => at !== index))} />
          </div>
        ))}
        {last && last.kind !== 'guardian' && <p className="fieldError">The last chamber has to be one for a guardian.</p>}
        <AddButton disabled={disabled} onClick={() => saveRaid([...raid, ''])}>Chamber</AddButton>
      </Card>
    );
  }
  return <>
    <Card title="Set pieces" hint="Small things such as an altar, a shelf or a chandelier. Generated chambers pick some of them and find a place for each.">
      <EmptyNote>Build one in the game with /dungeon build, a name, and piece, wall_piece or ceiling_piece. Then choose it here.</EmptyNote>
      {picker(true, 'Use these set pieces', 'None')}
      {chosen.some((name) => pieces.has(name)) && <Whole label="How many in a chamber" hint="In one of ordinary size. Larger ones get more." min={0} max={20} value={handmade.pieces ?? 6} disabled={disabled} onChange={(value) => update('handmade.pieces', value)} />}
    </Card>
    <Card title="Chambers built by hand">
      <EmptyNote>Chambers are generated. You can also build your own in the game: write /dungeon build and a name, mark the entrance and the exits, and save. Then choose them here.</EmptyNote>
      {picker(false, 'Use these', 'Only generated chambers')}
      {chosen.some((name) => !pieces.has(name)) && <div>
        <FieldLabel label="How often" hint="Only where a chamber of the same kind is needed." />
        <Slider mt={6} mb={18} maw={420} min={0} max={100} step={5} label={(value) => `${value} %`} marks={[{ value: 0, label: 'never' }, { value: 50, label: 'half' }, { value: 100, label: 'always' }]} value={Math.round(Number(handmade.share ?? 0.5) * 100)} disabled={disabled} onChange={(value) => update('handmade.share', value / 100)} />
      </div>}
    </Card>
  </>;
}

const asFloors = (value: unknown): string[] => Array.isArray(value) ? value.map(String) : [];

/** Leaves out the floors of chambers that are gone or fit everywhere. */
function withoutFloors(handmade: Record<string, any>, keep: (name: string) => boolean) {
  const { floors, ...rest } = handmade;
  const left = Object.entries(asRecord(floors)).filter(([name, value]) => keep(name) && asFloors(value).length > 0);
  return left.length === 0 ? rest : { ...rest, floors: Object.fromEntries(left) };
}

function Look({ data, assets, disabled, update }: SectionProps) {
  const materials = useMemo(() => {
    const source = assets.blocks?.length ? assets.blocks : assets.materials;
    return assetChoices(source).map(({ value, label }) => ({ value: value.toLowerCase().replace(/^minecraft:/, ''), label }));
  }, [assets]);
  const floors = floorsOf(data);
  const [picked, setFloor] = useState(0);
  const floor = picked <= floors ? picked : 0;
  const chosen = asRecord(floorData(data, floor).blocks);
  const save = (id: string, blocks: string[]) => update(`${floorPath(floor)}blocks.${id}`, floor > 0 && blocks.length === 0 ? undefined : blocks);
  return (
    <Card title="Blocks" hint="Chambers use these at random. A block that is listed twice comes twice as often.">
      <FloorPicker floors={floors} floor={floor} onChange={setFloor} />
      {BLOCKS.map(({ id, label }) => {
        const blocks: string[] = (chosen[id] ?? []).map(String);
        return (
          <div key={id} className="blockRow">
            <span>{label}</span>
            <div>
              {blocks.map((block, index) => <button key={index} type="button" disabled={disabled} title="Remove" onClick={() => save(id, blocks.filter((_, other) => other !== index))}>{materials.find(({ value }) => value === block)?.label ?? block} ✕</button>)}
              {!disabled && <Select size="xs" w={170} aria-label={`Add a block: ${label}`} placeholder="Add a block" searchable limit={60} nothingFoundMessage="Nothing found" value={null} data={materials} onChange={(value) => value && save(id, [...blocks, value])} />}
            </div>
          </div>
        );
      })}
    </Card>
  );
}
