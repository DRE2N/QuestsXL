import { useEffect, useMemo, useState } from 'react';
import { MultiSelect, NumberInput, Select, Slider } from '@mantine/core';
import { api } from '../../api/client';
import type { AssetCatalog } from '../../api/types';
import { asRecord } from '../../lib/values';
import { AddButton, Card, EditorFrame, EmptyNote, OtherFields, RemoveButton, useYamlForm, type FieldChange } from '../editor/EditorFrame';
import { AssetSelect, assetChoices, withCurrent } from '../fields/AssetSelect';
import { FieldLabel } from '../fields/FieldLabel';
import { PlainTranslationField } from '../fields/TranslationField';
import type { WorkspaceProps } from '../workspaces';
import { DungeonExample } from './DungeonExample';
import { BLOCKS, GROUP_ROLES, KINDS, PATTERNS, ROLES, dungeonProblems, mixShares } from './dungeon';
import './ariadne.css';

const KNOWN = ['name', 'level', 'itemLevel', 'maxPlayers', 'floors', 'chambersPerFloor', 'hordes', 'creatures', 'mixes', 'blocks', 'handmade'];
type SectionProps = { data: Record<string, any>; assets: AssetCatalog; disabled: boolean; update: FieldChange };

/** Editor for one dungeon. What a chamber looks like in detail is built in the game or generated. */
export function DungeonWorkspace({ selectedPath, yaml, assets, disabled, onYamlChange }: WorkspaceProps) {
  const { data, error, update, patch } = useYamlForm(yaml, onYamlChange);
  const problems = useMemo(() => dungeonProblems(data), [data]);
  const props = { data, assets, disabled, update };
  const id = selectedPath.split('/').at(-1)!.replace(/\.ya?ml$/, '');
  return (
    <EditorFrame title={data.name?.en || id || 'New dungeon'} path={selectedPath} yaml={yaml} disabled={disabled} error={error} onYamlChange={onYamlChange}
      tabs={[{ id: 'example', label: 'Example', content: <DungeonExample id={id} yaml={yaml} /> }]}
      sections={[
        { id: 'about', label: 'About', problems: problems.about, render: () => <><About {...props} /><OtherFields data={data} known={KNOWN} disabled={disabled} onChange={patch} /></> },
        { id: 'enemies', label: 'Enemies', problems: problems.enemies, render: () => <Enemies {...props} /> },
        { id: 'fights', label: 'Fights', problems: problems.fights, render: () => <Fights {...props} /> },
        { id: 'chambers', label: 'Chambers', problems: problems.chambers, render: () => <Chambers {...props} /> },
        { id: 'look', label: 'Look', problems: problems.look, render: () => <Look {...props} /> }
      ]} />
  );
}

function Whole({ label, hint, value, min, max, disabled, onChange }: { label: string; hint?: string; value: unknown; min: number; max: number; disabled: boolean; onChange: (value: number) => void }) {
  return <NumberInput label={label} description={hint} min={min} max={max} allowDecimal={false} value={value == null ? '' : Number(value)} disabled={disabled} onChange={(next) => next !== '' && onChange(Number(next))} />;
}

function About({ data, disabled, update }: SectionProps) {
  const chambers = Number(data.floors ?? 1) * Number(data.chambersPerFloor ?? 6);
  return <>
    <Card title="About">
      <PlainTranslationField label="Name" value={data.name} disabled={disabled} onChange={(language, text) => update(`name.${language}`, text)} />
      <div className="fieldRow">
        <Whole label="Level" hint="Everyone plays at this level, whatever level they have outside." min={1} max={100} value={data.level} disabled={disabled} onChange={(value) => update('level', value)} />
        <Whole label="Gear level" hint="Gear counts as if it had this level." min={1} max={100} value={data.itemLevel} disabled={disabled} onChange={(value) => update('itemLevel', value)} />
        <Whole label="Players at most" min={1} max={4} value={data.maxPlayers} disabled={disabled} onChange={(value) => update('maxPlayers', value)} />
      </div>
    </Card>
    <Card title="Length">
      <div className="fieldRow">
        <Whole label="Floors" hint="Each floor ends with a guardian." min={1} max={10} value={data.floors} disabled={disabled} onChange={(value) => update('floors', value)} />
        <Whole label="Chambers on each floor" hint="The last ones are always a horde, a place to rest and the guardian." min={3} max={12} value={data.chambersPerFloor} disabled={disabled} onChange={(value) => update('chambersPerFloor', value)} />
      </div>
      <EmptyNote>{`${chambers} chambers, about ${Math.round(chambers * 1.6)} minutes.`}</EmptyNote>
    </Card>
  </>;
}

function Enemies({ data, assets, disabled, update }: SectionProps) {
  const [role, setRole] = useState('swarm');
  const shown = ROLES.find(({ id }) => id === role)!;
  const creatures: Array<Record<string, any>> = asRecord(data.creatures)[role] ?? [];
  const save = (next: Array<Record<string, any>>) => update(`creatures.${role}`, next.length > 0 ? next : undefined);
  const change = (index: number, field: string, value: unknown) => save(creatures.map((creature, other) => {
    if (other !== index) return creature;
    const next = { ...creature, [field]: value };
    if (value === undefined) delete next[field];
    return next;
  }));
  const strong = role === 'elite' || role === 'guardian' || role === 'bruiser' || role === 'controller';
  return (
    <Card title="Enemies" hint="Each fight picks at random from the mobs of a kind.">
      <div className="roleTabs" role="tablist">
        {ROLES.map(({ id, label }) => <button key={id} type="button" role="tab" aria-selected={id === role} onClick={() => setRole(id)}>{label}<small>{asRecord(data.creatures)[id]?.length ?? 0}</small></button>)}
      </div>
      <EmptyNote>{shown.hint}</EmptyNote>
      {creatures.map((creature, index) => (
        <div key={index} className="listBox">
          <div className="listRow">
            <AssetSelect label="Mob" choices={assetChoices(assets.mobs)} value={creature.id} disabled={disabled} onChange={(value) => change(index, 'id', value)} />
            <RemoveButton label="Remove mob" disabled={disabled} onClick={() => save(creatures.filter((_, other) => other !== index))} />
          </div>
          <div className="fieldRow">
            {([['health', 'Health'], ['damage', 'Damage'], ['size', 'Size']] as const).map(([field, label]) => (
              <NumberInput key={field} label={label} description="Compared to the mob outside of the dungeon." suffix=" %" min={field === 'size' ? 20 : 1} max={field === 'size' ? 500 : undefined} step={10} value={Math.round(Number(creature[field] ?? 1) * 100)} disabled={disabled}
                onChange={(value) => value !== '' && change(index, field, Number(value) === 100 && field === 'size' ? undefined : Number(value) / 100)} />
            ))}
          </div>
          {(strong || creature.patterns) && <MultiSelect label="Special attacks" description="They show on the ground before they hit, so players can dodge." data={PATTERNS} value={(creature.patterns ?? []).map((pattern: unknown) => String(pattern).toLowerCase())} disabled={disabled}
            onChange={(value) => change(index, 'patterns', value.length > 0 ? value : undefined)} />}
        </div>
      ))}
      {creatures.length === 0 && <EmptyNote>No mobs of this kind yet.</EmptyNote>}
      <AddButton disabled={disabled} onClick={() => save([...creatures, { id: '', health: 1, damage: 1 }])}>Mob</AddButton>
    </Card>
  );
}

function Fights({ data, disabled, update }: SectionProps) {
  const hordes = asRecord(data.hordes);
  const floors = Math.max(1, Number(data.floors ?? 1));
  const atOnce: number[] = Array.isArray(hordes.atOnce) ? hordes.atOnce : [];
  const amount = (floor: number) => atOnce[Math.min(floor, atOnce.length - 1)] ?? 25;
  const mixes: Array<Record<string, number>> = Array.isArray(data.mixes) ? data.mixes : [];
  const saveMix = (index: number, mix: Record<string, number>) => update('mixes', mixes.map((old, other) => other === index ? mix : old));
  return <>
    <Card title="How many" hint="For four players. The more enemies, the wilder it gets.">
      <div className="fieldRow">
        {Array.from({ length: floors }, (_, floor) => <Whole key={floor} label={floors === 1 ? 'Enemies at once' : `Enemies at once, floor ${floor + 1}`} min={1} max={150} value={amount(floor)} disabled={disabled}
          onChange={(value) => update('hordes.atOnce', Array.from({ length: Math.max(floors, atOnce.length) }, (__, other) => other === floor ? value : amount(other)))} />)}
      </div>
      <div>
        <FieldLabel label="A single player gets" hint="Groups of two and three are in between." />
        <Slider mt={6} mb={18} maw={420} min={10} max={100} step={5} label={(value) => `${value} %`} marks={[{ value: 10, label: '10 %' }, { value: 50, label: 'half' }, { value: 100, label: 'all' }]} value={Math.round(Number(hordes.soloShare ?? 0.5) * 100)} disabled={disabled} onChange={(value) => update('hordes.soloShare', value / 100)} />
      </div>
      <div>
        <FieldLabel label="Extra boon" hint="Defeating many enemies gives everyone another boon after the fight." />
        <NumberInput aria-label="Extra boon after this many defeated enemies" prefix="after " suffix=" enemies" maw={220} min={1} allowDecimal={false} value={Math.round(Number(hordes.boonEvery ?? 1) * amount(0))} disabled={disabled}
          onChange={(value) => Number(value) > 0 && update('hordes.boonEvery', Math.round((Number(value) / amount(0)) * 100) / 100)} />
      </div>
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
  </>;
}

type BuiltChamber = { name: string; kind: string; problems: string[] };

function Chambers({ data, disabled, update }: SectionProps) {
  const [built, setBuilt] = useState<BuiltChamber[]>([]);
  useEffect(() => { void api<BuiltChamber[]>('/api/dungeons/chambers').then(setBuilt).catch(() => undefined); }, []);
  const handmade = asRecord(data.handmade);
  const chosen: string[] = Array.isArray(handmade.chambers) ? handmade.chambers.map(String) : [];
  const broken = built.filter(({ name, problems }) => chosen.includes(name) && problems.length > 0);
  return (
    <Card title="Chambers built by hand">
      <EmptyNote>Chambers are generated. You can also build your own in the game: write /ariadne build and a name, mark the entrance and the exits, and save. Then choose them here.</EmptyNote>
      <MultiSelect label="Use these" placeholder={chosen.length === 0 ? 'Only generated chambers' : undefined} searchable disabled={disabled} value={chosen}
        data={withCurrent(built.map(({ name, kind }) => ({ value: name, label: `${name} (${KINDS[kind] ?? kind})` })), chosen)} onChange={(value) => update('handmade.chambers', value)} />
      {broken.map(({ name, problems }) => <p key={name} className="fieldError">{name}: {problems.join(' ')}</p>)}
      {chosen.length > 0 && <div>
        <FieldLabel label="How often" hint="Only where a chamber of the same kind is needed." />
        <Slider mt={6} mb={18} maw={420} min={0} max={100} step={5} label={(value) => `${value} %`} marks={[{ value: 0, label: 'never' }, { value: 50, label: 'half' }, { value: 100, label: 'always' }]} value={Math.round(Number(handmade.share ?? 0.5) * 100)} disabled={disabled} onChange={(value) => update('handmade.share', value / 100)} />
      </div>}
    </Card>
  );
}

function Look({ data, assets, disabled, update }: SectionProps) {
  const materials = useMemo(() => {
    const source = assets.blocks?.length ? assets.blocks : assets.materials;
    return assetChoices(source).map(({ value, label }) => ({ value: value.toLowerCase().replace(/^minecraft:/, ''), label }));
  }, [assets]);
  return (
    <Card title="Blocks" hint="Chambers use these at random. A block that is listed twice comes twice as often.">
      {BLOCKS.map(({ id, label }) => {
        const blocks: string[] = (asRecord(data.blocks)[id] ?? []).map(String);
        return (
          <div key={id} className="blockRow">
            <span>{label}</span>
            <div>
              {blocks.map((block, index) => <button key={index} type="button" disabled={disabled} title="Remove" onClick={() => update(`blocks.${id}`, blocks.filter((_, other) => other !== index))}>{materials.find(({ value }) => value === block)?.label ?? block} ✕</button>)}
              {!disabled && <Select size="xs" w={170} aria-label={`Add a block: ${label}`} placeholder="Add a block" searchable limit={60} nothingFoundMessage="Nothing found" value={null} data={materials} onChange={(value) => value && update(`blocks.${id}`, [...blocks, value])} />}
            </div>
          </div>
        );
      })}
    </Card>
  );
}
