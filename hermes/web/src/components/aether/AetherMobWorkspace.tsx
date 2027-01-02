import { useMemo, useState } from 'react';
import { ActionIcon, Box, Button, Checkbox, Group, NumberInput, Paper, Select, Stack, Table, TagsInput, Text, TextInput } from '@mantine/core';
import { IconArrowDown, IconArrowUp, IconCopy, IconPlus, IconTrash } from '@tabler/icons-react';
import type { AssetCatalog, AssetOption, Catalog, QxlEntry } from '../../api/types';
import { asRecord, isPlainObject, omit } from '../../lib/values';
import { plainText } from '../../model/describe';
import { humanize, slotLabel } from '../../model/labels';
import { mobClass } from '../../model/mobs';
import { idFromEditorPath, parseEntryCollection, serializeEntries } from '../../model/qxlDocument';
import { Advanced, Card, EditorFrame, EmptyNote, OtherFields, useYamlForm } from '../editor/EditorFrame';
import { AssetSelect, assetChoices } from '../fields/AssetSelect';
import { LocalizedText } from '../fields/LocalizedText';
import { FileLink, fileButton } from '../fields/OpenFile';
import { ValueField } from '../fields/ValueField';
import { craftingItems } from '../hephaestus/HephaestusWorkspace';
import { QxlSlotEditor } from '../qxl/QxlSlotEditor';
import type { WorkspaceProps } from '../workspaces';
import { INTERRUPTS, moveProblems, NEEDS_STATE } from './mobMoves';
import { MobSettingFields } from './MobSettingFields';
import { callersOf, settingProblems, settingsOf } from './mobSettings';

type MobData = Record<string, any>;
type GoalRow = { priority: number; type: string; args: string[]; raw: string };
type LootItemRow = { item: string; chance: number };
type AttributeRow = { key: string; id: string; value?: number; min?: number; max?: number; extras: Record<string, unknown> };
type LevelRow = { level: string; weight: number; xpMin: number; xpMax: number; xpMode: 'value' | 'range'; items: LootItemRow[]; attributes: AttributeRow[]; extras: Record<string, unknown> };
type SpellTrigger = 'onAttack' | 'onDamaged' | 'onDeath' | 'onTarget';
type SpellRow = { spell: string; chance: number; extras: Record<string, unknown> };
type BehaviorLine = { type: string; args: string[]; raw: string };
type GoalArgSpec = { name: string; kind: 'entity' | 'spell' | 'boolean' | 'enum' | 'number' | 'string'; default?: string | number | boolean; /** The server takes no line without it. */ required?: boolean; options?: string[]; description?: string };
type GoalSpec = { id: string; args: GoalArgSpec[] };
type BehaviorSpec = { id: string; hint: string; args?: GoalArgSpec[] };

const SPELL_TRIGGERS: SpellTrigger[] = ['onAttack', 'onDamaged', 'onDeath', 'onTarget'];
const BEHAVIOR_ACTION_SLOTS = ['onEnter', 'onExit', 'onTick', 'onDamaged', 'onAttack', 'onTarget', 'onDeath'];
const TRIGGER_LABELS: Record<SpellTrigger, string> = { onAttack: 'When it attacks', onDamaged: 'When it takes damage', onDeath: 'When it dies', onTarget: 'When it finds a target' };

export function AetherMobWorkspace({ selectedPath, yaml, catalog, assets, disabled, onYamlChange }: WorkspaceProps) {
  const { data, error, update, patch } = useYamlForm(yaml, onYamlChange);
  const errors = useMemo(() => validateMob(data, assets), [data, assets]);
  const own = settingsOf(data, assets);
  const problems = (...prefixes: string[]) => Object.entries(errors).filter(([field]) => prefixes.some((prefix) => field.startsWith(prefix))).map(([, message]) => message);
  const props = { data, assets, disabled, update, replace: (field: string, value: unknown) => patch({ [field]: value }), patch };
  return (
    <EditorFrame title={plainText(data.name) || selectedPath || 'New mob'} path={selectedPath} yaml={yaml} disabled={disabled} error={error} onYamlChange={onYamlChange} notice={<CalledBy id={idFromEditorPath(selectedPath)} assets={assets} />} sections={[
      { id: 'about', label: 'About', problems: problems('class', 'displayType'), render: () => <AboutSection {...props} /> },
      { id: 'equipment', label: 'Equipment', render: () => <EquipmentSection {...props} /> },
      { id: 'stats', label: 'Stats and levels', wide: true, problems: problems('leveling'), render: () => <><AttributeTable title="Stats" value={data.attributes || {}} assets={assets} disabled={disabled} onChange={(value) => update('attributes', value)} /><LevelingSection {...props} /></> },
      { id: 'loot', label: 'Loot', problems: problems('loot'), render: () => <LootSection {...props} /> },
      { id: 'skills', label: 'Skills', render: () => <Card title="Skills" hint="What the mob casts, and how likely it is each time."><SpellTriggersEditor spells={asRecord(data.spells)} assets={assets} disabled={disabled} onChange={(value) => update('spells', value)} /></Card> },
      { id: 'talk', label: 'NPC', wide: true, render: () => <QxlSection data={data} catalog={catalog} assets={assets} disabled={disabled} update={update} /> },
      { id: 'boss', label: 'Boss', problems: problems('boss'), render: () => <BossSection {...props} /> },
      ...(own.length > 0 ? [{ id: 'own', label: 'Special', problems: Object.values(settingProblems(data, own)), render: () => <MobSettingFields groups={own} values={data} assets={assets} disabled={disabled} onChange={update} /> }] : []),
      { id: 'ai', label: 'Behavior', wide: true, problems: problems('ai', 'fightingStyle', 'chaseDistance'), render: () => <><AiSection {...props} /><Advanced label="Behavior states"><BehaviorSection {...props} /></Advanced></> },
      { id: 'advanced', label: 'Advanced', render: () => <AdvancedSection {...props} /> }
    ]} />
  );
}

/** Bosses decide themselves how strong the creatures are that they call. */
function CalledBy({ id, assets }: { id: string; assets: AssetCatalog }) {
  const callers = callersOf(id, assets);
  if (callers.length === 0) return null;
  const names = assetChoices(assets.mobs);
  return <div className="emptyNote">{'Part of a fight against a boss, whose file also says how strong it is there:'}{callers.map((boss) => <FileLink key={boss} type="aetherMobs" id={boss}>{names.find(({ value }) => value === boss)?.label ?? boss}</FileLink>)}</div>;
}

const ELEMENTS = [{ value: 'fire', label: 'Fire' }, { value: 'water', label: 'Water' }, { value: 'earth', label: 'Earth' }, { value: 'air', label: 'Air' }];
const RANKS = ['minion', 'trash', 'dungeon', 'veteran', 'elite', 'boss'];

function AboutSection({ data, assets, disabled, update, replace, patch }: SectionProps) {
  const look = (fields: Record<string, unknown>) => patch({ ...fields, class: mobClass({ ...data, ...fields }) });
  const isPlayer = String(data.displayType) === 'player';
  return (
    <Card title="About">
      <LocalizedText label="Name" value={data.name} disabled={disabled} onChange={(value) => update('name', value)} />
      <div className="fieldRow">
        <AssetSelect label="Looks like" choices={entityChoices(assets)} value={stripMinecraft(data.displayType || 'pig')} disabled={disabled} onChange={(value) => look({ displayType: value || 'pig' })} />
        <Select label="Rank" description="Stronger ranks have more health and damage at the same level." placeholder="Trash" clearable data={[...new Set([...RANKS, ...(data.rank ? [String(data.rank)] : [])])].map((rank) => ({ value: rank, label: humanize(rank) }))}
          value={data.rank ? String(data.rank) : null} disabled={disabled} onChange={(value) => replace('rank', value || undefined)} />
        <Select label="Weak to" description="Players with a coating of this element deal more damage to it." placeholder="Nothing" clearable data={ELEMENTS}
          value={data.weakness ? String(data.weakness).toLowerCase() : null} disabled={disabled} onChange={(value) => replace('weakness', value || undefined)} />
      </div>
      {(isPlayer || data.skin) && <TextInput label="Skin" description="The ID or address of a skin on mineskin.org." value={String(data.skin ?? '')} disabled={disabled} onChange={(event) => replace('skin', event.currentTarget.value || undefined)} />}
      {(isPlayer || data.skins) && <TagsInput label="More skins" description="Each mob gets one of them at random." value={listValue(data.skins)} disabled={disabled} onChange={(value) => replace('skins', value.length > 0 ? value : undefined)} />}
      <TextInput label="Custom model" description="The ID of a model from Models." placeholder="None" value={String(data.modelId ?? '')} disabled={disabled} onChange={(event) => look({ modelId: event.currentTarget.value || undefined })} />
      {data.modelId && <NumberInput label="Size of the model" suffix=" %" min={10} max={1000} step={10} maw={240} value={Math.round(Number(data.modelScale ?? 1) * 100)} disabled={disabled} onChange={(value) => value !== '' && replace('modelScale', Number(value) === 100 ? undefined : Number(value) / 100)} />}
    </Card>
  );
}

const EQUIPMENT = { hand: 'Hand', offhand: 'Other hand', helmet: 'Head', chest: 'Chest', leggings: 'Legs', boots: 'Feet' };

function EquipmentSection({ data, assets, disabled, update }: SectionProps) {
  return (
    <Card title="Equipment">
      <div className="fieldRow" style={{ gridTemplateColumns: 'repeat(2, minmax(0, 1fr))' }}>
        {Object.entries(EQUIPMENT).map(([slot, label]) => {
          const item = asRecord(data.equipment)[slot];
          return <AssetSelect key={slot} label={label} placeholder="Nothing" opens="hephaestusItems" choices={craftingItems(assets)} value={item === 'minecraft:air' ? '' : item} disabled={disabled} onChange={(value) => update(`equipment.${slot}`, value || 'minecraft:air')} />;
        })}
      </div>
    </Card>
  );
}

const FLAGS: Array<[string, string]> = [['nametagVisible', 'Name is always visible'], ['collision', 'Can be pushed'], ['gravity', 'Falls down'], ['glowing', 'Glows'], ['invulnerable', 'Cannot take damage'], ['invulnerableToPlayers', 'Players cannot hurt it'], ['persistent', 'Stays after a restart']];
const KNOWN = ['class', 'displayType', 'version', 'team', 'rank', 'weakness', 'fightingStyle', 'chaseDistance', 'name', 'model', 'modelId', 'modelScale', 'skin', 'skins', 'equipment', 'attributes', 'spells', 'instancable', 'mobCategory', 'naturalSpawnType', 'config', 'homeLocation', 'boss', 'qxl', 'ai', 'loot', 'leveling'];

function AdvancedSection({ data, assets, disabled, update, replace }: SectionProps) {
  const config = asRecord(data.config);
  return (
    <>
      <Card title="Rules">
        <div className="fieldRow">{FLAGS.map(([field, label]) => <Checkbox key={field} label={label} checked={Boolean(config[field] ?? defaultConfigFlag(field))} disabled={disabled} onChange={(event) => update(`config.${field}`, event.currentTarget.checked)} />)}</div>
        <Checkbox label="Every player has one of their own" checked={Boolean(data.instancable)} disabled={disabled} onChange={(event) => update('instancable', event.currentTarget.checked)} />
        <div className="fieldRow">
          <NumberInput label="Time between two hits (ticks)" min={0} value={Number(config.noDamageTicks ?? 3)} disabled={disabled} onChange={(value) => update('config.noDamageTicks', Number(value || 0))} />
          <NumberInput label="Breath under water (ticks)" min={0} value={Number(config.maximumAir ?? 20)} disabled={disabled} onChange={(value) => update('config.maximumAir', Number(value || 0))} />
          <TextInput label="Team" value={String(data.team ?? '')} disabled={disabled} onChange={(event) => replace('team', event.currentTarget.value || undefined)} />
        </div>
      </Card>
      <Card title="Natural spawning">
        <div className="fieldRow">
          <Select label="Counts as" allowDeselect={false} data={MOB_CATEGORIES.map((category) => ({ value: category, label: humanize(category) }))} value={String(data.mobCategory || 'MONSTER')} disabled={disabled} onChange={(value) => update('mobCategory', value)} />
        </div>
      </Card>
      <Card title="For developers">
        <TextInput label="Code" description="The Java class of the mob." value={String(data.class ?? '')} placeholder="de.erethon.aether.creature.AetherBaseMob" disabled={disabled} onChange={(event) => update('class', event.currentTarget.value)} />
        <NumberInput label="Version" w={160} value={Number(data.version ?? 1)} disabled={disabled} onChange={(value) => update('version', Number(value || 1))} />
        {data.homeLocation && <ValueField label="Home" value={data.homeLocation} kind="raw" disabled={disabled} onChange={(value) => update('homeLocation', value)} />}
      </Card>
      <OtherFields data={data} known={[...KNOWN, ...settingsOf(data, assets).flatMap(({ fields }) => fields.map(({ path }) => path.split('.')[0]))]} disabled={disabled} onChange={(fields) => Object.keys(fields).length > 0 && update('$patch', fields)} />
    </>
  );
}

function entityChoices(assets: AssetCatalog) {
  return (assets.entityTypes ?? []).map(({ id }) => ({ value: stripMinecraft(id), label: humanize(id) }));
}

const BREAKBAR_FIELDS: { key: string; label: string; fallback: number; min: number; max: number; whole: boolean; description: string }[] = [
  { key: 'max', label: 'Bar size', fallback: 100, min: 1, max: 10000, whole: false, description: 'Pressure needed to break the boss during one window.' },
  { key: 'windowTicks', label: 'Window (ticks)', fallback: 140, min: 20, max: 1200, whole: true, description: 'How long players have to fill the bar once it opens.' },
  { key: 'intervalTicks', label: 'Interval (ticks)', fallback: 280, min: 40, max: 12000, whole: true, description: 'Time between automatic windows. Must be at least window + 20.' },
  { key: 'brokenTicks', label: 'Broken (ticks)', fallback: 120, min: 20, max: 600, whole: true, description: 'How long the boss stays stunned and exposed after breaking.' },
  { key: 'damageMultiplier', label: 'Exposed damage multiplier', fallback: 1.5, min: 1, max: 5, whole: false, description: 'Damage taken while broken.' },
  { key: 'viewRadius', label: 'View radius', fallback: 32, min: 8, max: 128, whole: false, description: 'The breakbar only opens while a player is within this range.' },
  { key: 'ccPressurePerSecond', label: 'CC pressure per second', fallback: 20, min: 0, max: 1000, whole: false, description: 'Stuns and fears the boss ignores add this much pressure per second of duration; slows, silences and blinds count half. 0 disables.' }
];

const BLOW_WARNINGS = [
  { value: 'none', label: 'Never' },
  { value: 'charged', label: 'Charged blows' },
  { value: 'all', label: 'Every blow' }
];

function BossSection({ data, disabled, update }: SectionProps) {
  const boss = asRecord(data.boss);
  const breakbar = asRecord(boss.breakbar);
  return (
    <Stack gap="sm">
      <Paper p="md" withBorder className="slotBox">
        <Select label="Marks its blows on the ground" description="Shows players where a blow lands before it does. Only for bosses that fight with moves, such as the Gilded, the Broodmother and Strix. Charged blows are those that hurt most." allowDeselect={false} data={BLOW_WARNINGS} value={String(asRecord(data.boss).blowWarnings ?? 'none').toLowerCase()} disabled={disabled} onChange={(value) => update('boss.blowWarnings', value || 'none')} />
      </Paper>
      <Paper p="md" withBorder className="slotBox">
        <Stack gap="sm">
          <Group grow>
            <ValueField label="Has a breakbar" value={breakbar.enabled ?? false} kind="boolean" disabled={disabled} onChange={(value) => update('boss.breakbar.enabled', value)} />
            <ValueField label="Opens by itself" value={breakbar.autoWindow ?? true} kind="boolean" disabled={disabled} onChange={(value) => update('boss.breakbar.autoWindow', value)} />
          </Group>
          {BREAKBAR_FIELDS.map((field) => (
            <NumberInput key={field.key} label={field.label} description={field.description} value={Number(breakbar[field.key] ?? field.fallback)} min={field.min} max={field.max} step={field.whole ? 1 : 0.1} allowDecimal={!field.whole} disabled={disabled} onChange={(value) => update(`boss.breakbar.${field.key}`, typeof value === 'number' ? value : field.fallback)} />
          ))}
        </Stack>
      </Paper>
    </Stack>
  );
}

function QxlSection({ data, catalog, assets, disabled, update }: { data: MobData; catalog: Catalog; assets: AssetCatalog; disabled: boolean; update: (path: string, value: unknown) => void }) {
  const qxl = asRecord(data.qxl);
  const setSlot = (slot: string, entries: QxlEntry[]) => {
    update(`qxl.${slot}`, serializeEntries(entries, catalog));
  };
  const setExtras = (value: unknown) => {
    const next = clone(qxl);
    applyCustomFields(next, value, QXL_SLOT_NAMES);
    update('qxl', next);
  };
  return (
    <Stack gap="sm">
      <Paper p="md" withBorder className="slotBox">
        <Text fw={700} mb="xs">When it is there</Text>
        <div className="sectionGrid">
          {QXL_CONDITION_SLOTS.map((slot) => (
            <QxlSlotEditor
              key={slot.name}
              title={slot.title}
              slot={slot.name}
              category="condition"
              entries={parseEntryCollection(qxl[slot.name], 'condition', `qxl.${slot.name}`, catalog)}
              catalog={catalog}
              assets={assets}
              disabled={disabled}
              onChange={(entries) => setSlot(slot.name, entries)}
            />
          ))}
        </div>
      </Paper>
      <Paper p="md" withBorder className="slotBox">
        <Text fw={700} mb="xs">Talking to it</Text>
        <div className="sectionGrid">
          {QXL_INTERACTION_ACTION_SLOTS.map((slot) => (
            <QxlSlotEditor
              key={slot.name}
              title={slot.title}
              slot={slot.name}
              category="action"
              entries={parseEntryCollection(qxl[slot.name], 'action', `qxl.${slot.name}`, catalog)}
              catalog={catalog}
              assets={assets}
              disabled={disabled}
              onChange={(entries) => setSlot(slot.name, entries)}
            />
          ))}
        </div>
      </Paper>
      <Paper p="md" withBorder className="slotBox">
        <Text fw={700} mb="xs">Its life</Text>
        <div className="sectionGrid">
          {QXL_LIFECYCLE_ACTION_SLOTS.map((slot) => (
            <QxlSlotEditor
              key={slot.name}
              title={slot.title}
              slot={slot.name}
              category="action"
              entries={parseEntryCollection(qxl[slot.name], 'action', `qxl.${slot.name}`, catalog)}
              catalog={catalog}
              assets={assets}
              disabled={disabled}
              onChange={(entries) => setSlot(slot.name, entries)}
            />
          ))}
        </div>
      </Paper>
      {Object.keys(customFields(qxl, QXL_SLOT_NAMES)).length > 0 && <ValueField label="Other fields" value={customFields(qxl, QXL_SLOT_NAMES)} kind="raw" disabled={disabled} onChange={setExtras} />}
    </Stack>
  );
}

const STYLES: Record<string, { label: string; hint: string }> = {
  beast: { label: 'Beast', hint: 'Surrounds its prey and pounces. The pack scatters when its leader falls.' },
  raider: { label: 'Raider', hint: 'Attacks from the sides, lures and throws nets. The last one may run for help.' },
  soldier: { label: 'Soldier', hint: 'Holds a line and protects its archers. Gets furious when its leader falls.' },
  mindless: { label: 'Mindless', hint: 'Comes straight at players, all at once, and never retreats.' }
};

function TeamworkCard({ data, disabled, replace }: SectionProps) {
  const style = String(data.fightingStyle ?? '').toLowerCase();
  return (
    <Card title="Fighting in a group" hint="Bosses and mobs in dungeons ignore this.">
      <div className="fieldRow">
        <Select label="Fighting style" description={STYLES[style]?.hint ?? 'Follows from what the mob looks like.'} placeholder="Automatic" clearable data={Object.entries(STYLES).map(([value, { label }]) => ({ value, label }))}
          value={STYLES[style] ? style : null} disabled={disabled} onChange={(value) => replace('fightingStyle', value || undefined)} />
        <NumberInput label="Follows players for" description="How far from its camp. A bit further while they still fight." placeholder="24" suffix=" blocks" min={8} max={64} allowDecimal={false} disabled={disabled}
          value={data.chaseDistance == null ? '' : Number(data.chaseDistance)} onChange={(value) => replace('chaseDistance', value === '' ? undefined : Number(value))} />
      </div>
    </Card>
  );
}

function AiSection(props: SectionProps) {
  const { data, assets, disabled, update } = props;
  const ai = asRecord(data.ai);
  return (
    <Stack gap="sm">
      <TeamworkCard {...props} />
      <GoalTable title="What it does" value={listValue(ai.goals)} assets={assets} disabled={disabled} onChange={(value) => update('ai.goals', value)} />
      <GoalTable title="Whom it attacks" value={listValue(ai.targets)} assets={assets} disabled={disabled} onChange={(value) => update('ai.targets', value)} />
      <MovesCard {...props} />
    </Stack>
  );
}

/** Special attacks. What one of them does to others is in its skill. */
function MovesCard({ data, assets, disabled, update }: SectionProps) {
  const ai = asRecord(data.ai);
  const moves = asRecord(ai.moves);
  const ids = Object.keys(moves);
  const commit = (next: Record<string, unknown>) => update('ai.moves', Object.keys(next).length > 0 ? next : undefined);
  const change = (id: string, field: string, value: unknown) => {
    const move = { ...asRecord(moves[id]), [field]: value };
    if (value === undefined) delete move[field];
    commit({ ...moves, [id]: move });
  };
  const ticks = (id: string, field: string, label: string, description: string, placeholder?: string) => (
    <NumberInput label={label} description={description} placeholder={placeholder} min={field === 'ticks' ? 1 : 0} max={12000} allowDecimal={false} disabled={disabled}
      value={asRecord(moves[id])[field] ?? ''} onChange={(value) => change(id, field, value === '' ? undefined : Number(value))} />
  );
  return (
    <Card title="Special attacks" hint="From time to time it does one of them instead of an ordinary blow. 20 ticks are one second.">
      {ids.length > 0 && <div className="fieldRow">
        <NumberInput label="Between two attacks (ticks)" description="At least that long, and up to twice as long." placeholder="50" min={1} max={12000} allowDecimal={false} disabled={disabled}
          value={ai.movePause ?? ''} onChange={(value) => update('ai.movePause', value === '' ? undefined : Number(value))} />
        <NumberInput label="Staggers for (ticks)" description="After somebody has stopped one of them." placeholder="20" min={1} max={12000} allowDecimal={false} disabled={disabled}
          value={ai.staggerTicks ?? ''} onChange={(value) => update('ai.staggerTicks', value === '' ? undefined : Number(value))} />
      </div>}
      {ids.map((id) => {
        const move = asRecord(moves[id]);
        return (
          <Paper key={id} p="sm" withBorder>
            <Stack gap="sm">
              <Group justify="space-between">
                <Text fw={600}>{humanize(id)}</Text>
                <ActionIcon color="red" variant="subtle" aria-label={`Delete ${id}`} disabled={disabled} onClick={() => commit(omit(moves, [id]))}><IconTrash size={16} /></ActionIcon>
              </Group>
              <div className="fieldRow">
                <PickerField label="Skill" description="Decides whom it hits, and shows the area before." value={move.spell} options={assets.spellbookSpells || []} opens="spellbookSpells" disabled={disabled} fallback="None" onChange={(value) => change(id, 'spell', value || undefined)} />
                <TextInput label="Animation" description="Of its model." placeholder="None" value={String(move.animation ?? '')} disabled={disabled} onChange={(event) => change(id, 'animation', event.currentTarget.value || undefined)} />
              </div>
              <div className="fieldRow">
                {ticks(id, 'ticks', 'Length (ticks)', 'Of the animation.')}
                {ticks(id, 'rest', 'Rest (ticks)', 'Until it does the same again.', '0')}
                {ticks(id, 'actsAt', 'Acts at (tick)', 'When the actions below happen.', move.spell ? 'As the skill' : undefined)}
              </div>
              <div className="fieldRow">
                <Select label="What stops it" data={INTERRUPTS} allowDeselect={false} value={String(move.interrupt ?? 'heavy').toLowerCase()} disabled={disabled} onChange={(value) => change(id, 'interrupt', value === 'heavy' ? undefined : value || undefined)} />
                {ticks(id, 'interruptibleUntil', 'Can be stopped until (tick)', 'Afterwards it goes through with it.', 'As the skill')}
              </div>
              <Checkbox label="Comes before the others" description="For attacks that keep somebody away. They do not wait for the time between two attacks." checked={move.urgent === true} disabled={disabled} onChange={(event) => change(id, 'urgent', event.currentTarget.checked || undefined)} />
              <BehaviorLineList title="Only if" kind="condition" without={NEEDS_STATE} value={listValue(move.conditions)} assets={assets} disabled={disabled} onChange={(value) => change(id, 'conditions', value.length > 0 ? value : undefined)} />
              <BehaviorLineList title="Also does" kind="action" without={NEEDS_STATE} value={listValue(move.actions)} assets={assets} disabled={disabled} onChange={(value) => change(id, 'actions', value.length > 0 ? value : undefined)} />
            </Stack>
          </Paper>
        );
      })}
      {ids.length === 0 && <EmptyNote>None.</EmptyNote>}
      <NewMove ids={ids} disabled={disabled} onAdd={(id) => commit({ ...moves, [id]: { ticks: 30, rest: 100, conditions: ['target_distance_lt;4'] } })} />
    </Card>
  );
}

function NewMove({ ids, disabled, onAdd }: { ids: string[]; disabled: boolean; onAdd: (id: string) => void }) {
  const [name, setName] = useState('');
  const add = () => {
    onAdd(nextKey(ids, name.trim() || 'attack'));
    setName('');
  };
  return (
    <Group align="end">
      <TextInput label="New attack" placeholder="Name" value={name} disabled={disabled} onChange={(event) => setName(event.currentTarget.value)} />
      <Button variant="light" leftSection={<IconPlus size={14} />} disabled={disabled} onClick={add}>Add</Button>
    </Group>
  );
}

function BehaviorSection({ data, assets, disabled, update }: SectionProps) {
  const behavior = asRecord(asRecord(data.ai).behavior);
  const states = asRecord(behavior.states);
  const stateIds = Object.keys(states);
  const [selectedState, setSelectedState] = useState(stateIds[0] || '');
  const currentState = selectedState && states[selectedState] ? asRecord(states[selectedState]) : {};
  const setBehavior = (next: Record<string, unknown>) => update('ai.behavior', next);
  const mutateBehavior = (mutator: (draft: Record<string, any>) => void) => {
    const draft = clone(behavior);
    if (!isPlainObject(draft.states)) draft.states = {};
    mutator(draft);
    setBehavior(draft);
  };
  const addState = () => {
    const id = nextKey(stateIds, 'state');
    mutateBehavior((draft) => {
      draft.states[id] = { onEnter: [], onTick: [], transitions: {} };
      if (!draft.initialState) draft.initialState = id;
    });
    setSelectedState(id);
  };
  return (
    <Stack gap="sm">
      <Paper p="md" withBorder className="slotBox">
        <Group grow>
          <ValueField label="Checks every (ticks)" value={behavior.tickInterval ?? 2} kind="number" disabled={disabled} onChange={(value) => mutateBehavior((draft) => { draft.tickInterval = value; })} />
          <Select label="Starts with" data={stateIds} value={String(behavior.initialState || '')} disabled={disabled} searchable onChange={(value) => mutateBehavior((draft) => { draft.initialState = value || ''; })} />
        </Group>
      </Paper>
      <div className="behaviorWorkspace">
        <Paper p="md" withBorder className="behaviorGraph">
          <Group justify="space-between" mb="sm">
            <Text fw={700}>States</Text>
            <Button size="xs" variant="light" leftSection={<IconPlus size={14} />} disabled={disabled} onClick={addState}>State</Button>
          </Group>
          <Stack gap="sm">
            {stateIds.map((stateId) => {
              const state = asRecord(states[stateId]);
              const transitionCount = Object.keys(asRecord(state.transitions)).length;
              return (
                <button key={stateId} type="button" className={`behaviorStateCard ${selectedState === stateId ? 'selectedNode' : ''}`} onClick={() => setSelectedState(stateId)}>
                  <span>{stateId}</span>
                  <small>{transitionCount} transitions</small>
                </button>
              );
            })}
            {stateIds.length === 0 && <EmptyNote>Nothing.</EmptyNote>}
          </Stack>
        </Paper>
        <Paper p="md" withBorder className="behaviorInspector">
          {selectedState ? (
            <Stack gap="sm">
              <Group justify="space-between">
                <Text fw={700}>State {selectedState}</Text>
                <Button size="xs" color="red" variant="subtle" disabled={disabled} onClick={() => {
                  mutateBehavior((draft) => {
                    delete draft.states[selectedState];
                    if (draft.initialState === selectedState) draft.initialState = Object.keys(draft.states)[0] || '';
                  });
                  setSelectedState('');
                }}>Delete</Button>
              </Group>
              <TextInput label="State id" value={selectedState} disabled={disabled} onChange={(event) => {
                const nextId = event.currentTarget.value.trim();
                if (!nextId || nextId === selectedState || stateIds.includes(nextId)) return;
                mutateBehavior((draft) => {
                  draft.states[nextId] = draft.states[selectedState];
                  delete draft.states[selectedState];
                  if (draft.initialState === selectedState) draft.initialState = nextId;
                  for (const state of Object.values(draft.states).map(asRecord)) {
                    for (const transition of Object.values(asRecord(state.transitions)).map(asRecord)) {
                      if (transition.to === selectedState) transition.to = nextId;
                    }
                  }
                });
                setSelectedState(nextId);
              }} />
              {BEHAVIOR_ACTION_SLOTS.map((slot) => (
                <BehaviorLineList key={`${selectedState} ${slot}`} title={slotLabel(slot)} kind="action" value={listValue(currentState[slot])} assets={assets} disabled={disabled} onChange={(value) => mutateBehavior((draft) => { draft.states[selectedState][slot] = value; })} />
              ))}
              <TransitionEditor stateId={selectedState} states={states} assets={assets} disabled={disabled} onChange={(next) => mutateBehavior((draft) => { draft.states[selectedState].transitions = next; })} />
              <ValueField label="Raw state extras" value={customFields(currentState, [...BEHAVIOR_ACTION_SLOTS, 'transitions'])} kind="raw" disabled={disabled} onChange={(value) => mutateBehavior((draft) => { applyCustomFields(draft.states[selectedState], value, [...BEHAVIOR_ACTION_SLOTS, 'transitions']); })} />
            </Stack>
          ) : (
            <Text c="dimmed">Select or add a behavior state.</Text>
          )}
        </Paper>
      </div>
      <GoalProfilesEditor behavior={behavior} assets={assets} disabled={disabled} onChange={(value) => mutateBehavior((draft) => { draft.goalProfiles = value; })} />
    </Stack>
  );
}

function LootSection({ data, assets, disabled, update }: SectionProps) {
  const loot = asRecord(data.loot);
  return (
    <Stack gap="sm">
      <Paper p="md" withBorder className="slotBox">
        <Checkbox label="Gives experience" description="How much depends on its level and health." checked={Number(loot.xp ?? 0) > 0} disabled={disabled} onChange={(event) => update('loot.xp', event.currentTarget.checked ? 1 : 0)} />
      </Paper>
      <LootItemsEditor value={listValue(loot.items).map(parseLootItem)} assets={assets} disabled={disabled} onChange={(rows) => update('loot.items', rows.map(serializeLootItem))} />
    </Stack>
  );
}

function LevelingSection({ data, assets, disabled, update }: SectionProps) {
  const levels = normalizeLevels(data.leveling);
  const commit = (rows: LevelRow[]) => update('leveling', serializeLevels(rows));
  const addLevel = () => {
    const level = nextNumericKey(levels.map((row) => row.level), '1');
    commit([...levels, { level, weight: 100, xpMin: 0, xpMax: 0, xpMode: 'range', items: [], attributes: [], extras: {} }]);
  };
  return (
    <Stack gap="sm">
      <Group justify="space-between">
          <Button size="xs" variant="light" leftSection={<IconPlus size={14} />} disabled={disabled} onClick={addLevel}>Level</Button>
      </Group>
      {levels.map((level, index) => (
        <LevelCard
          key={`${level.level}-${index}`}
          level={level}
          levels={levels}
          index={index}
          assets={assets}
          disabled={disabled}
          onChange={(next) => commit(levels.map((row, rowIndex) => rowIndex === index ? next : row))}
          onDelete={() => commit(levels.filter((_, rowIndex) => rowIndex !== index))}
          onDuplicate={() => {
            const copy = clone(level);
            copy.level = nextNumericKey(levels.map((row) => row.level), String(Number(level.level || 0) + 1 || 1));
            commit([...levels.slice(0, index + 1), copy, ...levels.slice(index + 1)]);
          }}
        />
      ))}
      {levels.length === 0 && <Paper p="md" withBorder><Text c="dimmed">It always has the level it is spawned with.</Text></Paper>}
    </Stack>
  );
}

type SectionProps = {
  data: MobData;
  assets: AssetCatalog;
  disabled: boolean;
  update: (path: string, value: unknown) => void;
  replace: (field: string, value: unknown) => void;
  patch: (fields: Record<string, unknown>) => void;
};

function GoalTable({ title, value, assets, disabled, onChange }: { title: string; value: string[]; assets: AssetCatalog; disabled: boolean; onChange: (value: string[]) => void }) {
  const rows = value.map(parseGoalLine);
  const commit = (next: GoalRow[]) => onChange(next.map(serializeGoalLine));
  const update = (index: number, row: GoalRow) => commit(rows.map((item, itemIndex) => itemIndex === index ? row : item));
  return (
    <Paper p="md" withBorder className="slotBox">
      <Group justify="space-between" mb="sm">
        <Text fw={700}>{title}</Text>
        <Button size="xs" variant="light" leftSection={<IconPlus size={14} />} disabled={disabled} onClick={() => commit([...rows, { priority: rows.length, type: 'float', args: [], raw: '' }])}>Goal</Button>
      </Group>
      <Table>
        <Table.Thead><Table.Tr><Table.Th w={90}>Priority</Table.Th><Table.Th w={220}>Type</Table.Th><Table.Th>Settings</Table.Th><Table.Th w={130} /></Table.Tr></Table.Thead>
        <Table.Tbody>
          {rows.map((row, index) => (
            <Table.Tr key={index}>
              <Table.Td><NumberInput value={row.priority} disabled={disabled} onChange={(value) => update(index, { ...row, priority: Number(value || 0) })} /></Table.Td>
              <Table.Td><Select data={GOAL_TYPES.map((type) => ({ value: type.id, label: humanize(type.id) }))} value={row.type} disabled={disabled} searchable onChange={(value) => update(index, { priority: row.priority, type: value || 'float', args: defaultGoalArgs(value || 'float'), raw: '' })} /></Table.Td>
              <Table.Td><GoalArgsEditor row={row} assets={assets} disabled={disabled} onChange={(args) => update(index, { ...row, args, raw: '' })} /></Table.Td>
              <Table.Td><RowActions disabled={disabled} index={index} length={rows.length} onUp={() => commit(moveArray(rows, index, -1))} onDown={() => commit(moveArray(rows, index, 1))} onDelete={() => commit(rows.filter((_, itemIndex) => itemIndex !== index))} /></Table.Td>
            </Table.Tr>
          ))}
          {rows.length === 0 && <Table.Tr><Table.Td colSpan={4}><Text size="sm" c="dimmed">Nothing.</Text></Table.Td></Table.Tr>}
        </Table.Tbody>
      </Table>
    </Paper>
  );
}

function GoalArgsEditor({ row, assets, disabled, onChange }: { row: GoalRow; assets: AssetCatalog; disabled: boolean; onChange: (args: string[]) => void }) {
  const spec = GOAL_TYPES.find((goal) => goal.id === row.type);
  if (!spec) return <TextInput value={row.raw || row.args.join(';')} disabled={disabled} onChange={(event) => onChange(event.currentTarget.value.split(';'))} />;
  return (
    <div className="aetherArgsGrid">
      {spec.args.map((arg, index) => {
        const value = row.args[index] ?? '';
        const update = (next: unknown) => {
          const args = [...row.args];
          args[index] = String(next ?? '');
          onChange(args);
        };
        if (arg.kind === 'entity') return <EntityTypeField key={arg.name} label={humanize(arg.name)} value={value} assets={assets} disabled={disabled} onChange={(next) => update(stripMinecraft(next))} />;
        if (arg.kind === 'spell') return <PickerField key={arg.name} label={humanize(arg.name)} value={value} options={assets.spellbookSpells || []} opens="spellbookSpells" disabled={disabled} fallback="Spell id" onChange={update} />;
        if (arg.kind === 'boolean') return <EnumField key={arg.name} label={humanize(arg.name)} value={value || 'false'} options={['true', 'false']} disabled={disabled} onChange={update} />;
        if (arg.kind === 'enum') return <EnumField key={arg.name} label={humanize(arg.name)} value={value} options={[...(arg.options || [])]} disabled={disabled} onChange={update} />;
        if (arg.kind === 'number') return <NumberInput key={arg.name} label={humanize(arg.name)} value={Number(value || 0)} disabled={disabled} onChange={(next) => update(next)} />;
        return <TextInput key={arg.name} label={humanize(arg.name)} value={value} disabled={disabled} onChange={(event) => update(event.currentTarget.value)} />;
      })}
    </div>
  );
}

function SpellTriggersEditor({ spells, assets, disabled, onChange }: { spells: Record<string, any>; assets: AssetCatalog; disabled: boolean; onChange: (value: Record<string, unknown>) => void }) {
  // The file names every row by its spell, so a new row waits here until one is chosen.
  const [blank, setBlank] = useState<Partial<Record<SpellTrigger, SpellRow>>>({});
  const updateTrigger = (trigger: SpellTrigger, rows: SpellRow[]) => {
    setBlank((current) => ({ ...current, [trigger]: rows.find((row) => !row.spell) }));
    const named = Object.fromEntries(rows.filter((row) => row.spell).map((row) => [row.spell, { ...row.extras, chance: row.chance }]));
    // Only the waiting row changed
    if (JSON.stringify(named) === JSON.stringify(asRecord(spells[trigger]))) return;
    const next = clone(spells);
    next[trigger] = named;
    onChange(next);
  };
  return (
    <Stack gap="sm">
      {SPELL_TRIGGERS.map((trigger) => {
        const saved: SpellRow[] = Object.entries(asRecord(spells[trigger])).map(([spell, raw]) => ({ spell, chance: Number(asRecord(raw).chance ?? 0), extras: omit(asRecord(raw), ['chance']) }));
        const waiting = blank[trigger];
        const rows = waiting ? [...saved, waiting] : saved;
        return (
          <Paper key={trigger} p="md" withBorder className="slotBox">
            <Group justify="space-between" mb="sm">
              <Text fw={600}>{TRIGGER_LABELS[trigger]}</Text>
              <Button size="xs" variant="light" leftSection={<IconPlus size={14} />} disabled={disabled || Boolean(waiting)} onClick={() => setBlank((current) => ({ ...current, [trigger]: { spell: '', chance: 100, extras: {} } }))}>Spell</Button>
            </Group>
            <Stack gap="xs">
              {rows.map((row, index) => (
                <Group key={index} align="end" grow>
                  <PickerField label="Skill" value={row.spell} options={assets.spellbookSpells || []} opens="spellbookSpells" disabled={disabled} fallback="Spell id" onChange={(value) => updateTrigger(trigger, rows.map((item, itemIndex) => itemIndex === index ? { ...item, spell: String(value || '') } : item))} />
                  <NumberInput label="Chance in %" value={row.chance} disabled={disabled} min={0} max={100} onChange={(value) => updateTrigger(trigger, rows.map((item, itemIndex) => itemIndex === index ? { ...item, chance: Number(value || 0) } : item))} />
                  <ActionIcon color="red" variant="subtle" disabled={disabled} onClick={() => updateTrigger(trigger, rows.filter((_, itemIndex) => itemIndex !== index))}><IconTrash size={16} /></ActionIcon>
                </Group>
              ))}
              {rows.length === 0 && <EmptyNote>Nothing.</EmptyNote>}
            </Stack>
          </Paper>
        );
      })}
    </Stack>
  );
}

function AttributeTable({ title, value, assets, disabled, onChange }: { title: string; value: unknown; assets: AssetCatalog; disabled: boolean; onChange: (value: Record<string, unknown>) => void }) {
  const rows = normalizeAttributes(value);
  const commit = (next: AttributeRow[]) => onChange(serializeAttributes(next));
  const update = (index: number, row: AttributeRow) => commit(rows.map((item, itemIndex) => itemIndex === index ? row : item));
  return (
    <Paper p="md" withBorder className="slotBox">
      <Group justify="space-between" mb="sm">
        <Text fw={700}>{title}</Text>
        <Button size="xs" variant="light" leftSection={<IconPlus size={14} />} disabled={disabled} onClick={() => commit([...rows, { key: String(rows.length), id: 'max_health', value: 1, extras: {} }])}>Stat</Button>
      </Group>
      <Table>
        <Table.Thead><Table.Tr><Table.Th>Stat</Table.Th><Table.Th w={130} /><Table.Th w={130}>Value</Table.Th><Table.Th w={130}>Min</Table.Th><Table.Th w={130}>Max</Table.Th><Table.Th w={130} /></Table.Tr></Table.Thead>
        <Table.Tbody>
          {rows.map((row, index) => {
            const mode = row.min != null || row.max != null ? 'range' : 'value';
            return (
              <Table.Tr key={`${row.key}-${index}`}>
                <Table.Td><PickerField label="" value={row.id} options={assets.attributes || []} disabled={disabled} fallback="attribute" onChange={(value) => update(index, { ...row, id: stripMinecraft(value) })} /></Table.Td>
                <Table.Td><Select data={[{ value: 'value', label: 'Fixed' }, { value: 'range', label: 'Random' }]} value={mode} disabled={disabled} onChange={(next) => update(index, next === 'range' ? { ...row, value: undefined, min: row.value ?? row.min ?? 0, max: row.value ?? row.max ?? 0 } : { ...row, value: row.min ?? row.value ?? 0, min: undefined, max: undefined })} /></Table.Td>
                <Table.Td><NumberInput value={row.value ?? ''} disabled={disabled || mode !== 'value'} onChange={(value) => update(index, { ...row, value: Number(value || 0) })} /></Table.Td>
                <Table.Td><NumberInput value={row.min ?? ''} disabled={disabled || mode !== 'range'} onChange={(value) => update(index, { ...row, min: Number(value || 0) })} /></Table.Td>
                <Table.Td><NumberInput value={row.max ?? ''} disabled={disabled || mode !== 'range'} onChange={(value) => update(index, { ...row, max: Number(value || 0) })} /></Table.Td>
                <Table.Td><RowActions disabled={disabled} index={index} length={rows.length} onUp={() => commit(moveArray(rows, index, -1))} onDown={() => commit(moveArray(rows, index, 1))} onDelete={() => commit(rows.filter((_, itemIndex) => itemIndex !== index))} /></Table.Td>
              </Table.Tr>
            );
          })}
          {rows.length === 0 && <Table.Tr><Table.Td colSpan={6}><Text size="sm" c="dimmed">The rank and the level decide.</Text></Table.Td></Table.Tr>}
        </Table.Tbody>
      </Table>
    </Paper>
  );
}

function LootItemsEditor({ value, assets, disabled, onChange }: { value: LootItemRow[]; assets: AssetCatalog; disabled: boolean; onChange: (rows: LootItemRow[]) => void }) {
  return (
    <Paper p="md" withBorder className="slotBox">
      <Group justify="space-between" mb="sm">
        <Text fw={600}>Items</Text>
        <Button size="xs" variant="light" leftSection={<IconPlus size={14} />} disabled={disabled} onClick={() => onChange([...value, { item: '', chance: 100 }])}>Item</Button>
      </Group>
      <Stack gap="xs">
        {value.map((row, index) => (
          <Group key={index} align="end" grow>
            <PickerField label="Item" value={row.item} options={assets.items} opens="hephaestusItems" disabled={disabled} fallback="item id" onChange={(item) => onChange(value.map((entry, entryIndex) => entryIndex === index ? { ...entry, item: String(item || '') } : entry))} />
            <NumberInput label="Chance in %" value={row.chance} disabled={disabled} min={0} onChange={(chance) => onChange(value.map((entry, entryIndex) => entryIndex === index ? { ...entry, chance: Number(chance || 0) } : entry))} />
            <ActionIcon color="red" variant="subtle" disabled={disabled} onClick={() => onChange(value.filter((_, entryIndex) => entryIndex !== index))}><IconTrash size={16} /></ActionIcon>
          </Group>
        ))}
        {value.length === 0 && <Text size="sm" c="dimmed">Nothing.</Text>}
      </Stack>
    </Paper>
  );
}

function LevelCard({ level, levels, index, assets, disabled, onChange, onDelete, onDuplicate }: { level: LevelRow; levels: LevelRow[]; index: number; assets: AssetCatalog; disabled: boolean; onChange: (level: LevelRow) => void; onDelete: () => void; onDuplicate: () => void }) {
  const [levelDraft, setLevelDraft] = useState(level.level);
  const normalizedDraft = normalizeLevelKey(levelDraft);
  const levelError = !normalizedDraft
    ? 'Level must be a number'
    : levels.some((row, rowIndex) => rowIndex !== index && normalizeLevelKey(row.level) === normalizedDraft)
      ? 'Duplicate level'
      : undefined;
  const commitLevel = () => {
    if (levelError || normalizedDraft === level.level) {
      setLevelDraft(level.level);
      return;
    }
    onChange({ ...level, level: normalizedDraft });
  };
  return (
    <Paper p="md" withBorder className="slotBox">
      <Group justify="space-between" mb="sm">
        <Text fw={700}>Level {level.level}</Text>
        <Group gap={4}>
          <ActionIcon variant="subtle" disabled={disabled} onClick={onDuplicate}><IconCopy size={16} /></ActionIcon>
          <ActionIcon color="red" variant="subtle" disabled={disabled} onClick={onDelete}><IconTrash size={16} /></ActionIcon>
        </Group>
      </Group>
      <Group grow align="end">
        <TextInput
          label="Level"
          value={levelDraft}
          disabled={disabled}
          inputMode="numeric"
          error={levelError}
          onChange={(event) => setLevelDraft(event.currentTarget.value.replace(/[^\d]/g, ''))}
          onBlur={commitLevel}
          onKeyDown={(event) => {
            if (event.key === 'Enter') event.currentTarget.blur();
            if (event.key === 'Escape') setLevelDraft(level.level);
          }}
        />
        <NumberInput label="How often" value={level.weight} disabled={disabled} min={0} onChange={(value) => onChange({ ...level, weight: Number(value || 0) })} />
        <Checkbox label="Gives experience" description="How much depends on its level and health." checked={level.xpMax > 0} disabled={disabled}
          onChange={(event) => { const xp = event.currentTarget.checked ? 1 : 0; onChange({ ...level, xpMode: 'value', xpMin: xp, xpMax: xp }); }} />
      </Group>
      <Box mt="md">
        <LootItemsEditor value={level.items} assets={assets} disabled={disabled} onChange={(items) => onChange({ ...level, items })} />
      </Box>
      <Box mt="md">
        <AttributeTable title="Stats at this level" value={serializeAttributes(level.attributes)} assets={assets} disabled={disabled} onChange={(value) => onChange({ ...level, attributes: normalizeAttributes(value) })} />
      </Box>
      {Object.keys(level.extras).length > 0 && <Box mt="md"><ValueField label="Level extras" value={level.extras} kind="raw" disabled={disabled} onChange={(value) => onChange({ ...level, extras: asRecord(value) })} /></Box>}
    </Paper>
  );
}

function normalizeLevelKey(value: string) {
  const trimmed = String(value ?? '').trim();
  if (!/^\d+$/.test(trimmed)) return '';
  return String(Number(trimmed));
}

function BehaviorLineList({ title, kind, without = [], value, assets, disabled, onChange }: { title: string; kind: 'action' | 'condition'; without?: string[]; value: string[]; assets: AssetCatalog; disabled: boolean; onChange: (value: string[]) => void }) {
  const specs = (kind === 'action' ? BEHAVIOR_ACTIONS : BEHAVIOR_CONDITIONS).filter((spec) => !without.includes(spec.id));
  // A row that the server would not take yet waits here, and the file keeps the line it had.
  const [waiting, setWaiting] = useState<Record<number, { row: BehaviorLine; line: string }>>({});
  const rows = value.map((line, index) => waiting[index]?.line === line ? waiting[index].row : parseBehaviorLine(line));
  /** Forgets the row that waits at a place. Those after it move up if the place itself goes. */
  const settle = (index: number, gone = false) => setWaiting((current) => Object.fromEntries(Object.entries(current)
    .filter(([place]) => Number(place) !== index).map(([place, entry]) => [gone && Number(place) > index ? Number(place) - 1 : Number(place), entry] as const)));
  const update = (index: number, row: BehaviorLine) => {
    const written = writtenBehaviorLine(row, specs);
    if (written.missing.length > 0) {
      setWaiting((current) => ({ ...current, [index]: { row, line: value[index] } }));
      return;
    }
    settle(index);
    onChange(value.map((line, itemIndex) => itemIndex === index ? written.line : line));
  };
  return (
    <Paper p="sm" withBorder className="slotBox">
      <Group justify="space-between" mb="xs">
        <Text fw={600} size="sm">{title}</Text>
        <Button size="compact-xs" variant="subtle" disabled={disabled} onClick={() => {
          const type = specs[0]?.id || '';
          settle(value.length);
          onChange([...value, writtenBehaviorLine({ type, args: defaultBehaviorArgs(specs, type), raw: '' }, specs).line]);
        }}>Add</Button>
      </Group>
      <Stack gap="xs">
        {rows.map((row, index) => {
          const spec = specs.find((item) => item.id === row.type);
          return (
            <Paper key={index} p="xs" withBorder>
              <Group align="end" wrap="nowrap">
                <Select label="type" data={specs.map((item) => ({ value: item.id, label: humanize(item.id) }))} value={row.type} disabled={disabled} searchable onChange={(value) => update(index, { type: value || '', args: defaultBehaviorArgs(specs, value || ''), raw: '' })} />
                <Box style={{ flex: 1 }}>
                  <BehaviorArgsEditor row={row} spec={spec} missing={writtenBehaviorLine(row, specs).missing} assets={assets} disabled={disabled} onChange={(args) => update(index, { ...row, args, raw: '' })} />
                </Box>
                <ActionIcon color="red" variant="subtle" disabled={disabled} onClick={() => { settle(index, true); onChange(value.filter((_, itemIndex) => itemIndex !== index)); }}><IconTrash size={16} /></ActionIcon>
              </Group>
            </Paper>
          );
        })}
        {rows.length === 0 && <Text size="sm" c="dimmed">No entries.</Text>}
      </Stack>
    </Paper>
  );
}

function BehaviorArgsEditor({ row, spec, missing, assets, disabled, onChange }: { row: BehaviorLine; spec?: BehaviorSpec; /** The places that have to be filled before the line is saved. */ missing: number[]; assets: AssetCatalog; disabled: boolean; onChange: (args: string[]) => void }) {
  if (!spec?.args) {
    return <TextInput label="args" value={row.args.join(';')} disabled={disabled} onChange={(event) => onChange(event.currentTarget.value.split(';').filter(Boolean))} description={spec?.hint || 'Semicolon-separated arguments'} />;
  }
  if (spec.args.length === 0) {
    return <TextInput label="args" value="" disabled description="No arguments" readOnly />;
  }
  return (
    <div className="aetherArgsGrid">
      {spec.args.map((arg, index) => {
        const value = row.args[index] ?? String(arg.default ?? '');
        const error = missing.includes(index) ? 'Needed. The line is saved once this is filled.' : undefined;
        const update = (next: unknown) => {
          const args = spec.args!.map((item, itemIndex) => row.args[itemIndex] ?? String(item.default ?? ''));
          args[index] = String(next ?? '');
          onChange(args);
        };
        if (arg.kind === 'spell') return <PickerField key={arg.name} label={humanize(arg.name)} value={value} options={assets.spellbookSpells || []} opens="spellbookSpells" disabled={disabled} fallback="Spell id" description={arg.description} error={error} onChange={update} />;
        if (arg.kind === 'entity') return <EntityTypeField key={arg.name} label={humanize(arg.name)} value={value} assets={assets} disabled={disabled} description={arg.description} onChange={(next) => update(stripMinecraft(next))} />;
        if (arg.kind === 'boolean') return <EnumField key={arg.name} label={humanize(arg.name)} value={value || 'false'} options={['true', 'false']} disabled={disabled} onChange={update} />;
        if (arg.kind === 'enum') return <EnumField key={arg.name} label={humanize(arg.name)} value={value} options={[...(arg.options || [])]} disabled={disabled} onChange={update} />;
        if (arg.kind === 'number') return <NumberInput key={arg.name} label={humanize(arg.name)} description={arg.description} error={error} value={Number(value || 0)} disabled={disabled} onChange={(next) => update(next)} />;
        return <TextInput key={arg.name} label={humanize(arg.name)} description={arg.description} error={error} value={value} disabled={disabled} onChange={(event) => update(event.currentTarget.value)} />;
      })}
    </div>
  );
}

function TransitionEditor({ stateId, states, assets, disabled, onChange }: { stateId: string; states: Record<string, any>; assets: AssetCatalog; disabled: boolean; onChange: (value: Record<string, unknown>) => void }) {
  const transitions = asRecord(asRecord(states[stateId]).transitions);
  const stateOptions = Object.keys(states);
  const updateTransition = (id: string, next: Record<string, unknown>) => onChange({ ...transitions, [id]: next });
  const removeTransition = (id: string) => {
    const next = { ...transitions };
    delete next[id];
    onChange(next);
  };
  const addTransition = () => {
    const id = nextKey(Object.keys(transitions), 'transition');
    updateTransition(id, { to: stateOptions.find((item) => item !== stateId) || stateId, priority: 10, conditions: [] });
  };
  return (
    <Paper p="sm" withBorder className="slotBox">
      <Group justify="space-between" mb="xs">
        <Text fw={600}>Transitions</Text>
        <Button size="compact-xs" variant="subtle" disabled={disabled} onClick={addTransition}>Add</Button>
      </Group>
      <Stack gap="sm">
        {Object.entries(transitions).map(([id, raw]) => {
          const transition = asRecord(raw);
          return (
            <Paper key={id} p="xs" withBorder>
              <Group justify="space-between">
                <Text fw={600} size="sm">{id}</Text>
                <ActionIcon color="red" variant="subtle" disabled={disabled} onClick={() => removeTransition(id)}><IconTrash size={16} /></ActionIcon>
              </Group>
              <Group grow align="end">
                <Select label="to" data={stateOptions} value={String(transition.to || '')} disabled={disabled} searchable onChange={(value) => updateTransition(id, { ...transition, to: value || '' })} />
                <NumberInput label="priority" value={Number(transition.priority ?? 10)} disabled={disabled} onChange={(value) => updateTransition(id, { ...transition, priority: Number(value || 0) })} />
              </Group>
              <Box mt="sm">
                <BehaviorLineList title="conditions" kind="condition" value={listValue(transition.conditions)} assets={assets} disabled={disabled} onChange={(value) => updateTransition(id, { ...transition, conditions: value })} />
              </Box>
            </Paper>
          );
        })}
        {Object.keys(transitions).length === 0 && <Text size="sm" c="dimmed">No transitions.</Text>}
      </Stack>
    </Paper>
  );
}

function GoalProfilesEditor({ behavior, assets, disabled, onChange }: { behavior: Record<string, any>; assets: AssetCatalog; disabled: boolean; onChange: (value: Record<string, unknown>) => void }) {
  const profiles = asRecord(behavior.goalProfiles);
  const updateProfile = (id: string, next: Record<string, unknown>) => onChange({ ...profiles, [id]: next });
  const add = () => updateProfile(nextKey(Object.keys(profiles), 'profile'), { goals: [], targets: [] });
  return (
    <Paper p="md" withBorder className="slotBox">
      <Group justify="space-between" mb="sm">
        <Text fw={700}>Behavior goal profiles</Text>
        <Button size="xs" variant="light" disabled={disabled} onClick={add}>Profile</Button>
      </Group>
      <Stack gap="sm">
        {Object.entries(profiles).map(([id, raw]) => {
          const profile = asRecord(raw);
          return (
            <Paper key={id} p="sm" withBorder>
              <Text fw={600}>{id}</Text>
              <GoalTable title="Profile goals" value={listValue(profile.goals)} assets={assets} disabled={disabled} onChange={(goals) => updateProfile(id, { ...profile, goals })} />
              <Box mt="sm"><GoalTable title="Profile targets" value={listValue(profile.targets)} assets={assets} disabled={disabled} onChange={(targets) => updateProfile(id, { ...profile, targets })} /></Box>
            </Paper>
          );
        })}
        {Object.keys(profiles).length === 0 && <Text c="dimmed" size="sm">No goal profiles.</Text>}
      </Stack>
    </Paper>
  );
}

function EntityTypeField({ label, value, description, assets, disabled, onChange }: { label: string; value: unknown; description?: string; assets: AssetCatalog; disabled: boolean; onChange: (value: unknown) => void }) {
  return <PickerField label={label} value={String(value ?? '')} options={assets.entityTypes || []} disabled={disabled} fallback="entity type" onChange={onChange} description={description} />;
}

function PickerField({ label, value, options, disabled, fallback, description, error, opens, onChange }: { label: string; value: unknown; options: AssetOption[]; disabled: boolean; fallback: string; description?: string; error?: string; opens?: string; onChange: (value: unknown) => void }) {
  const current = value == null ? '' : String(value);
  const data = uniqueOptions(options).map((option) => ({ value: option.id, label: optionLabel(option) }));
  const withCurrent = current && !data.some((option) => option.value === current) ? [...data, { value: current, label: current }] : data;
  if (withCurrent.length === 0) return <TextInput label={label} description={description} error={error} placeholder={fallback} value={current} disabled={disabled} onChange={(event) => onChange(event.currentTarget.value)} />;
  return <Select label={label} description={description} error={error} value={current} data={withCurrent} disabled={disabled} searchable clearable inputContainer={fileButton(opens, current)} nothingFoundMessage="No matches" onChange={(value) => onChange(value || '')} />;
}

function EnumField({ label, value, options, disabled, onChange }: { label: string; value: unknown; options: string[]; disabled: boolean; onChange: (value: unknown) => void }) {
  return <Select label={label} value={String(value ?? '')} data={options} disabled={disabled} searchable onChange={(value) => onChange(value || '')} />;
}

function RowActions({ disabled, index, length, onUp, onDown, onDelete }: { disabled: boolean; index: number; length: number; onUp: () => void; onDown: () => void; onDelete: () => void }) {
  return (
    <Group gap={4}>
      <ActionIcon variant="subtle" disabled={disabled || index === 0} onClick={onUp}><IconArrowUp size={16} /></ActionIcon>
      <ActionIcon variant="subtle" disabled={disabled || index === length - 1} onClick={onDown}><IconArrowDown size={16} /></ActionIcon>
      <ActionIcon color="red" variant="subtle" disabled={disabled} onClick={onDelete}><IconTrash size={16} /></ActionIcon>
    </Group>
  );
}

function validateMob(data: MobData, assets: AssetCatalog) {
  const errors: Record<string, string> = {};
  if (!String(data.class || '').trim()) errors.class = 'The code of the mob is missing. Use de.erethon.aether.creature.AetherBaseMob under Advanced.';
  if (!String(data.displayType || '').trim()) errors.displayType = 'Choose what the mob looks like.';
  const warnings = asRecord(data.boss).blowWarnings;
  if (warnings != null && !BLOW_WARNINGS.some(({ value }) => value === String(warnings).toLowerCase())) errors['boss.blowWarnings'] = 'Choose never, charged blows or every blow.';
  if (data.fightingStyle != null && !STYLES[String(data.fightingStyle).toLowerCase()]) errors.fightingStyle = `The fighting style ${data.fightingStyle} does not exist.`;
  if (data.chaseDistance != null && !(Number.isInteger(data.chaseDistance) && data.chaseDistance >= 8 && data.chaseDistance <= 64)) errors.chaseDistance = 'Mobs can follow players for 8 to 64 blocks.';
  const breakbar = asRecord(asRecord(data.boss).breakbar);
  for (const field of BREAKBAR_FIELDS) {
    if (breakbar[field.key] == null) continue;
    const value = Number(breakbar[field.key]);
    if (!Number.isFinite(value) || (field.whole && !Number.isInteger(value))) errors[`boss.breakbar.${field.key}`] = `${field.label} must be ${field.whole ? 'a whole number' : 'a number'}.`;
    else if (value < field.min || value > field.max) errors[`boss.breakbar.${field.key}`] = `${field.label} must be between ${field.min} and ${field.max}.`;
  }
  if (breakbar.intervalTicks != null && Number(breakbar.intervalTicks) < Number(breakbar.windowTicks ?? 140) + 20) errors['boss.breakbar.intervalTicks'] = 'The interval must be at least 20 ticks longer than the window.';
  for (const level of normalizeLevels(data.leveling)) {
    if (!/^\d+$/.test(level.level)) errors[`leveling.${level.level}`] = 'Level keys must be numeric.';
    if (level.xpMode === 'range' && level.xpMin > level.xpMax) errors[`leveling.${level.level}.xp`] = 'XP min cannot be greater than XP max.';
    level.attributes.forEach((attribute, index) => {
      if (!attribute.id) errors[`leveling.${level.level}.attributes.${index}`] = 'Attribute id is required.';
      if (attribute.value == null && (attribute.min == null || attribute.max == null)) errors[`leveling.${level.level}.attributes.${index}`] = 'Use either value or min/max.';
    });
  }
  const availableItems = new Set((assets.items || []).map((item) => item.id));
  if (availableItems.size > 0) {
    listValue(asRecord(data.loot).items).map(parseLootItem).forEach((item, index) => {
      if (item.item && !availableItems.has(item.item)) errors[`loot.items.${index}`] = `${item.item} in the loot does not exist.`;
    });
  }
  const behavior = asRecord(asRecord(data.ai).behavior);
  const states = asRecord(behavior.states);
  for (const [stateId, state] of Object.entries(states).map(([key, raw]) => [key, asRecord(raw)] as const)) {
    for (const [transitionId, transition] of Object.entries(asRecord(state.transitions)).map(([key, raw]) => [key, asRecord(raw)] as const)) {
      if (transition.to && !states[String(transition.to)]) errors[`ai.behavior.${stateId}.${transitionId}.to`] = `Target state ${transition.to} does not exist.`;
    }
  }
  return Object.assign(errors, moveProblems(data, (assets.spellbookSpells || []).map((spell) => spell.id)));
}

function normalizeAttributes(value: unknown): AttributeRow[] {
  return Object.entries(asRecord(value)).map(([key, raw]) => {
    const row = asRecord(raw);
    return {
      key,
      id: String(row.id || ''),
      value: row.value == null ? undefined : Number(row.value),
      min: row.min == null ? undefined : Number(row.min),
      max: row.max == null ? undefined : Number(row.max),
      extras: omit(row, ['id', 'value', 'min', 'max'])
    };
  });
}

function serializeAttributes(rows: AttributeRow[]) {
  return Object.fromEntries(rows.map((row, index) => {
    const body: Record<string, unknown> = { ...row.extras, id: stripMinecraft(row.id) };
    if (row.min != null || row.max != null) {
      body.min = row.min ?? 0;
      body.max = row.max ?? row.min ?? 0;
    } else {
      body.value = row.value ?? 0;
    }
    return [String(index), body];
  }));
}

function normalizeLevels(value: unknown): LevelRow[] {
  return Object.entries(asRecord(value)).map(([level, raw]) => {
    const row = asRecord(raw);
    const loot = asRecord(row.loot);
    const xp = loot.xp;
    const xpRecord = asRecord(xp);
    const xpIsValue = typeof xp === 'number' || xpRecord.value != null;
    const xpValue = typeof xp === 'number' ? xp : Number(xpRecord.value ?? 0);
    return {
      level,
      weight: Number(row.weight ?? 100),
      xpMin: xpIsValue ? xpValue : Number(xpRecord.min ?? 0),
      xpMax: xpIsValue ? xpValue : Number(xpRecord.max ?? 0),
      xpMode: xpIsValue ? 'value' as const : 'range' as const,
      items: listValue(loot.items).map(parseLootItem),
      attributes: normalizeAttributes(row.attributes),
      extras: omit(row, ['weight', 'loot', 'attributes'])
    };
  }).sort((left, right) => Number(left.level) - Number(right.level));
}

function serializeLevels(rows: LevelRow[]) {
  return Object.fromEntries(rows.map((row) => {
    const body: Record<string, unknown> = { ...row.extras, weight: row.weight };
    const loot: Record<string, unknown> = {};
    loot.xp = row.xpMode === 'value' ? { value: row.xpMin } : { min: row.xpMin, max: row.xpMax };
    if (row.items.length > 0) loot.items = row.items.map(serializeLootItem);
    body.loot = loot;
    if (row.attributes.length > 0) body.attributes = serializeAttributes(row.attributes);
    return [row.level, body];
  }));
}

function parseGoalLine(line: string): GoalRow {
  const parts = String(line ?? '').split(';');
  return { priority: Number(parts[0] || 0), type: parts[1] || '', args: parts.slice(2), raw: line };
}

function joinLine(parts: unknown[]) {
  const texts = parts.map((part) => part == null ? '' : String(part));
  while (texts.at(-1) === '') texts.pop();
  return texts.join(';');
}

/**
 * The server finds every argument by its place and takes no line with an empty one before a filled one, so those get
 * their default. Empty ones at the end are left out, unless the server needs them.
 * @return also the places that have no default and so have to be filled first
 */
function writtenArgs(args: unknown[], specs?: GoalArgSpec[]) {
  const given = args.map((arg) => arg == null ? '' : String(arg));
  const filled = (text: string) => text !== '';
  // Of a type that is not listed here, and of more arguments than a type has, no default is known. Those are left out.
  if (!specs) return { texts: given.filter(filled), missing: [] as number[] };
  const texts = [...specs.map((_, index) => given[index] ?? ''), ...given.slice(specs.length).filter(filled)];
  const missing: number[] = [];
  const fill = (index: number) => {
    const fallback = String(specs[index]?.default ?? '');
    if (fallback) texts[index] = fallback;
    else missing.push(index);
  };
  specs.forEach((spec, index) => { if (spec.required && texts[index] === '') fill(index); });
  while (texts.at(-1) === '') texts.pop();
  texts.forEach((text, index) => { if (text === '' && !missing.includes(index)) fill(index); });
  return { texts, missing };
}

function serializeGoalLine(row: GoalRow) {
  return joinLine([row.priority, row.type, ...writtenArgs(row.args, GOAL_TYPES.find((goal) => goal.id === row.type)?.args).texts]);
}

function defaultGoalArgs(type: string) {
  return GOAL_TYPES.find((goal) => goal.id === type)?.args.map((arg) => String(arg.default ?? '')) || [];
}

function parseBehaviorLine(line: string): BehaviorLine {
  const parts = String(line ?? '').split(';');
  return { type: parts[0] || '', args: parts.slice(1), raw: line };
}

/** @return the line as the file gets it, and the places of the arguments that have to be filled before that */
function writtenBehaviorLine(row: BehaviorLine, specs: BehaviorSpec[]) {
  const { texts, missing } = writtenArgs(row.args, specs.find((spec) => spec.id === row.type)?.args);
  return { line: joinLine([row.type, ...texts]), missing };
}

function defaultBehaviorArgs(specs: BehaviorSpec[], type: string) {
  return specs.find((spec) => spec.id === type)?.args?.map((arg) => String(arg.default ?? '')) || [];
}

function parseLootItem(value: string): LootItemRow {
  const [item = '', chance = '100'] = String(value ?? '').split(';');
  return { item, chance: Number(chance || 100) };
}

function serializeLootItem(row: LootItemRow) {
  return `${row.item};${row.chance}`;
}

function listValue(value: unknown): string[] {
  if (Array.isArray(value)) return value.map(String);
  if (value == null || isPlainObject(value)) return [];
  return [String(value)];
}

function customFields(data: Record<string, any>, known: string[]) {
  return Object.fromEntries(Object.entries(data).filter(([key]) => !known.includes(key)));
}

function applyCustomFields(target: Record<string, any>, value: unknown, known: string[]) {
  for (const key of Object.keys(target)) {
    if (!known.includes(key)) delete target[key];
  }
  if (isPlainObject(value)) {
    for (const [key, fieldValue] of Object.entries(value)) target[key] = fieldValue;
  }
}

function stripMinecraft(value: unknown) {
  const text = String(value ?? '');
  return text.startsWith('minecraft:') ? text.slice('minecraft:'.length) : text;
}

function defaultConfigFlag(field: string) {
  return !['persistent', 'invulnerable', 'invulnerableToPlayers', 'glowing', 'nametagVisible'].includes(field);
}

function optionLabel(option: AssetOption) {
  const secondary = option.baseItem || option.displayType || option.modelKey || option.category || '';
  const primary = option.label || option.displayName || option.id;
  const details = [option.id !== primary ? option.id : '', secondary].filter(Boolean).join(', ');
  return details ? `${primary} (${details})` : primary;
}

function uniqueOptions(options: AssetOption[]) {
  const byId = new Map<string, AssetOption>();
  for (const option of options || []) {
    if (option.id && !byId.has(option.id)) byId.set(option.id, option);
  }
  return Array.from(byId.values());
}

function nextKey(existing: string[], base: string) {
  const cleaned = base.replace(/[^A-Za-z0-9_-]/g, '_') || 'entry';
  if (!existing.includes(cleaned)) return cleaned;
  let index = 2;
  while (existing.includes(`${cleaned}_${index}`)) index++;
  return `${cleaned}_${index}`;
}

function nextNumericKey(existing: string[], base: string) {
  let index = Number(base || 1);
  while (existing.includes(String(index))) index++;
  return String(index);
}

function moveArray<T>(items: T[], index: number, direction: number) {
  const next = [...items];
  const target = index + direction;
  if (target < 0 || target >= next.length) return next;
  const [item] = next.splice(index, 1);
  next.splice(target, 0, item);
  return next;
}

function clone<T>(value: T): T {
  return JSON.parse(JSON.stringify(value ?? {}));
}

const QXL_CONDITION_SLOTS = [
  { name: 'visibilityConditions', title: 'Players see it only if' },
  { name: 'spawnConditions', title: 'Spawns only if' }
] as const;

const QXL_INTERACTION_ACTION_SLOTS = [
  { name: 'rightClickActions', title: 'When a player right-clicks it' },
  { name: 'leftClickActions', title: 'When a player left-clicks it' }
] as const;

const QXL_LIFECYCLE_ACTION_SLOTS = [
  { name: 'spawnActions', title: 'When it spawns' },
  { name: 'deathActions', title: 'When it dies' },
  { name: 'damageActions', title: 'When it takes damage' },
  { name: 'attackActions', title: 'When it attacks' }
] as const;

const QXL_SLOT_NAMES = [
  ...QXL_CONDITION_SLOTS.map((slot) => slot.name),
  ...QXL_INTERACTION_ACTION_SLOTS.map((slot) => slot.name),
  ...QXL_LIFECYCLE_ACTION_SLOTS.map((slot) => slot.name)
];

const MOB_CATEGORIES = ['MONSTER', 'CREATURE', 'AMBIENT', 'AXOLOTLS', 'UNDERGROUND_WATER_CREATURE', 'WATER_CREATURE', 'WATER_AMBIENT', 'MISC'];

const GOAL_TYPES: GoalSpec[] = [
  { id: 'float', args: [] },
  { id: 'melee_attack', args: [{ name: 'speed', kind: 'number', default: 1 }, { name: 'followTargetIfNotSeen', kind: 'boolean', default: false }] },
  { id: 'keep_away', args: [{ name: 'closest', kind: 'number', default: 5.5 }, { name: 'farthest', kind: 'number', default: 12 }] },
  { id: 'look_at_players', args: [{ name: 'lookDistance', kind: 'number', default: 20 }, { name: 'probability', kind: 'number', default: 0.02 }] },
  { id: 'random_stroll', args: [{ name: 'speed', kind: 'number', default: 1 }, { name: 'interval', kind: 'number', default: 20 }, { name: 'checkNoActionTime', kind: 'boolean', default: false }] },
  { id: 'random_look_around', args: [] },
  { id: 'random_swim', args: [{ name: 'speed', kind: 'number', default: 1 }, { name: 'interval', kind: 'number', default: 20 }] },
  { id: 'nearest_attackable', args: [{ name: 'target', kind: 'entity', default: 'player' }, { name: 'checkVisibility', kind: 'boolean', default: false }] },
  { id: 'hurt_target', args: [] },
  { id: 'panic', args: [{ name: 'speed', kind: 'number', default: 1 }] },
  { id: 'leap_at', args: [{ name: 'velocity', kind: 'number', default: 0.4 }] },
  { id: 'ranged_bow_attack', args: [{ name: 'speed', kind: 'number', default: 1 }, { name: 'attackIntervalMin', kind: 'number', default: 20 }, { name: 'range', kind: 'number', default: 15 }] },
  { id: 'ranged_crossbow_attack', args: [{ name: 'attackIntervalMin', kind: 'number', default: 20 }, { name: 'range', kind: 'number', default: 15 }] },
  { id: 'restrict_sun', args: [] },
  { id: 'flee_sun', args: [{ name: 'speed', kind: 'number', default: 1 }] },
  { id: 'avoid_water', args: [{ name: 'speed', kind: 'number', default: 1 }, { name: 'interval', kind: 'number', default: 20 }, { name: 'checkNoActionTime', kind: 'boolean', default: false }] },
  { id: 'door_interact', args: [{ name: 'closeDoor', kind: 'boolean', default: true }] },
  { id: 'avoid_target', args: [{ name: 'entity', kind: 'entity', default: 'player' }, { name: 'maxDistance', kind: 'number', default: 8 }, { name: 'walkSpeed', kind: 'number', default: 1 }, { name: 'sprintSpeed', kind: 'number', default: 1.2 }] }
] as const;

const BEHAVIOR_ACTIONS: BehaviorSpec[] = [
  { id: 'set_target_nearest_player', hint: 'range', args: [{ name: 'range', kind: 'number', default: 16 }] },
  { id: 'set_target_last_attacker', hint: '', args: [] },
  { id: 'clear_target', hint: '', args: [] },
  { id: 'look_at_target', hint: 'maxYaw;maxPitch;range', args: [{ name: 'maxYaw', kind: 'number', default: 30 }, { name: 'maxPitch', kind: 'number', default: 30 }, { name: 'range', kind: 'number', default: 0, description: 'Without a target, it turns to the closest player within that many blocks. 0 for not at all.' }] },
  { id: 'move_to_target', hint: 'speed', args: [{ name: 'speed', kind: 'number', default: 1 }] },
  { id: 'move_away_from_attacker', hint: 'distance;speed', args: [{ name: 'distance', kind: 'number', default: 8 }, { name: 'speed', kind: 'number', default: 1 }] },
  {
    id: 'cast_spell',
    hint: 'spell;mode;cooldown;range',
    args: [
      { name: 'spell', kind: 'spell', default: '', required: true },
      { name: 'mode', kind: 'enum', options: ['TARGET', 'NEAREST', 'LAST_DAMAGE', 'SELF'], default: 'TARGET' },
      { name: 'cooldown', kind: 'number', default: 100 },
      { name: 'range', kind: 'number', default: 16 }
    ]
  },
  { id: 'enrage', hint: 'ticks;range', args: [{ name: 'ticks', kind: 'number', default: 140 }, { name: 'range', kind: 'number', default: 0, description: 'Also others of its group. 0 for only itself.' }] },
  { id: 'play_sound', hint: 'sound;volume;pitch', args: [{ name: 'sound', kind: 'string', default: 'minecraft:entity.ravager.roar' }, { name: 'volume', kind: 'number', default: 1 }, { name: 'pitch', kind: 'number', default: 1 }] },
  { id: 'play_animation', hint: 'animation', args: [{ name: 'animation', kind: 'string', default: '', required: true, description: 'Of its model. Played once.' }] },
  { id: 'open_breakbar', hint: '', args: [] },
  { id: 'set_cooldown', hint: 'key;ticks', args: [{ name: 'key', kind: 'string', default: 'default' }, { name: 'ticks', kind: 'number', default: 100 }] },
  { id: 'clear_goals', hint: '', args: [] },
  { id: 'reset_default_goals', hint: '', args: [] },
  { id: 'apply_goal_profile', hint: 'profileId', args: [{ name: 'profileId', kind: 'string', default: 'profile', required: true }] }
];

const BEHAVIOR_CONDITIONS: BehaviorSpec[] = [
  { id: 'always', hint: '', args: [] },
  { id: 'random_chance', hint: 'chancePercent', args: [{ name: 'chance %', kind: 'number', default: 50 }] },
  { id: 'target_distance_lt', hint: 'distance', args: [{ name: 'distance', kind: 'number', default: 8 }] },
  { id: 'target_distance_gt', hint: 'distance', args: [{ name: 'distance', kind: 'number', default: 8 }] },
  { id: 'target_height_lt', hint: 'height', args: [{ name: 'height', kind: 'number', default: 2, description: 'How far above or below it.' }] },
  { id: 'target_reachable', hint: '', args: [] },
  { id: 'target_has_no_effect', hint: 'effect', args: [{ name: 'effect', kind: 'string', default: 'Rooted' }] },
  { id: 'ally_below_pct', hint: 'percent;range', args: [{ name: 'health %', kind: 'number', default: 65 }, { name: 'range', kind: 'number', default: 14 }] },
  { id: 'squad_calm', hint: 'fighting;range', args: [{ name: 'fighting', kind: 'number', default: 2, description: 'So many have to fight.' }, { name: 'range', kind: 'number', default: 16 }] },
  { id: 'player_distance_lt', hint: 'distance', args: [{ name: 'distance', kind: 'number', default: 7, description: 'To a player it sees and could attack, even without a target.' }] },
  { id: 'attacker_distance_lt', hint: 'distance', args: [{ name: 'distance', kind: 'number', default: 8 }] },
  { id: 'attacker_distance_gt', hint: 'distance', args: [{ name: 'distance', kind: 'number', default: 8 }] },
  { id: 'health_below_pct', hint: 'percent', args: [{ name: 'health %', kind: 'number', default: 50 }] },
  { id: 'health_above_pct', hint: 'percent', args: [{ name: 'health %', kind: 'number', default: 50 }] },
  { id: 'state_time_at_least', hint: 'ticks', args: [{ name: 'ticks', kind: 'number', default: 20 }] },
  { id: 'has_target', hint: '', args: [] },
  { id: 'cooldown_ready', hint: 'key', args: [{ name: 'key', kind: 'string', default: 'default' }] },
  { id: 'breakbar_broken', hint: '', args: [] },
  { id: 'breakbar_failed', hint: '', args: [] },
  { id: 'qxl_visibility', hint: '', args: [] },
  { id: 'qxl_spawn', hint: '', args: [] }
];
