import { useMemo, useState } from 'react';
import { Button, Checkbox, NumberInput, Select } from '@mantine/core';
import { asRecord, omit } from '../../lib/values';
import { Card, EditorFrame, EmptyNote, RemoveButton, useYamlForm } from '../editor/EditorFrame';
import { AssetSelect, assetChoices, withCurrent } from '../fields/AssetSelect';
import { FileLink } from '../fields/OpenFile';
import type { WorkspaceProps } from '../workspaces';
import { DENSITIES, densityOf, densityText, mobSpawnProblems, placeChoices, placeLabel, type PlaceKind } from './mobSpawns';

/** Editor for mob-spawns.yml: the monsters that live in camps in a region or biome. */
export function AetherSpawnsWorkspace({ selectedPath, yaml, assets, disabled, onYamlChange }: WorkspaceProps) {
  const { data, error, update } = useYamlForm(yaml, onYamlChange);
  const section = (kind: PlaceKind, label: string) => ({
    id: kind, label, problems: mobSpawnProblems(data, assets, kind),
    render: () => <Places key={kind} kind={kind} places={asRecord(data[kind])} assets={assets} disabled={disabled} onChange={(places) => update(kind, places)} />
  });
  return <EditorFrame title="Monster camps" path={selectedPath} yaml={yaml} disabled={disabled} error={error} onYamlChange={onYamlChange} sections={[section('regions', 'Regions'), section('biomes', 'Biomes')]} />;
}

function Places({ kind, places, assets, disabled, onChange }: { kind: PlaceKind; places: Record<string, any>; assets: WorkspaceProps['assets']; disabled: boolean; onChange: (places: Record<string, unknown>) => void }) {
  const used = Object.keys(places);
  const [chosen, setChosen] = useState(used[0] ?? '');
  const region = kind === 'regions';
  const choices = useMemo(() => placeChoices(kind, assets), [kind, assets]);
  const all = withCurrent(choices, [...used, chosen]);
  const mobs = useMemo(() => assetChoices(assets.mobs), [assets.mobs]);
  const categories = useMemo(() => new Map(assets.mobs.map((mob) => [mob.id.toLowerCase(), mob.category])), [assets.mobs]);
  const levels = useMemo(() => new Map(assets.mobs.map((mob) => [mob.id.toLowerCase(), mob.level])), [assets.mobs]);
  const isMonster = (id: string) => (categories.get(id.toLowerCase()) || 'monster') === 'monster';

  const place = asRecord(places[chosen]);
  const entries = Object.entries(asRecord(place.mobs));
  const total = entries.reduce((sum, [id, weight]) => sum + (isMonster(id) ? Number(weight) || 0 : 0), 0);
  const change = (fields: Record<string, unknown>) => {
    const next = Object.fromEntries(Object.entries({ ...place, ...fields }).filter(([, value]) => value !== undefined));
    onChange(Object.keys(next).length > 0 ? { ...places, [chosen]: next } : omit(places, [chosen]));
  };
  const setMobs = (next: Array<[string, unknown]>) => change({ mobs: next.length > 0 ? Object.fromEntries(next) : undefined });
  const modes = region ? (assets.factionsRegions ?? []).filter((entry) => entry.name === chosen).map((entry) => entry.mode) : [];
  const share = Number(place.spawnChance ?? 1);
  const setShare = (next: number) => change({ spawnChance: next === 1 ? undefined : next });
  const levelText = (id: string) => levels.get(id.toLowerCase()) == null ? '' : `, usually level ${levels.get(id.toLowerCase())}`;
  const noCamps = modes.length > 0 && modes.every((mode) => mode === 'PVP' || mode === 'SAFE_ZONE');

  return <>
    <Select label={region ? 'Region' : 'Biome'} description={region ? 'Monsters of a region take the place of those of its biomes.' : 'These monsters live outside of regions, and in regions that have none of their own.'} searchable allowDeselect={false} limit={200} nothingFoundMessage="Nothing found" value={chosen || null} onChange={(next) => next && setChosen(next)} data={[
      { group: 'With settings', items: all.filter((choice) => used.includes(choice.value)) },
      { group: 'Others', items: all.filter((choice) => !used.includes(choice.value)) }
    ]} />
    {!chosen ? <EmptyNote>{region ? 'Choose a region.' : 'Choose a biome.'}</EmptyNote> : <>
      {noCamps ? <EmptyNote>There are no camps in PvP regions and safe zones.</EmptyNote>
        : <EmptyNote>Camps never appear on the land of a faction. They also keep away from buildings and events.</EmptyNote>}
      <Card title="Monsters" hint="The higher the weight, the more often a monster appears. Three to five live in a camp.">
        {entries.length === 0 && <EmptyNote>{region ? 'None of its own. The monsters of the biome live here.' : 'No monsters.'}</EmptyNote>}
        {entries.map(([id, weight]) => <div key={id} className="amountRow">
          <span><FileLink type="aetherMobs" id={id}>{mobs.find((mob) => mob.value.toLowerCase() === id.toLowerCase())?.label ?? `${id} (not found)`}</FileLink> <small>{isMonster(id) ? `${total > 0 ? Math.round((Number(weight) || 0) / total * 100) : 0} %${region ? '' : levelText(id)}` : 'Not a monster, never appears'}</small></span>
          <NumberInput aria-label={`Weight of ${id}`} min={1} allowDecimal={false} value={Number(weight) || 0} disabled={disabled} onChange={(next) => next !== '' && setMobs(entries.map(([other, value]) => [other, other === id ? Number(next) : value]))} />
          <RemoveButton label={`Remove ${id}`} disabled={disabled} onClick={() => setMobs(entries.filter(([other]) => other !== id))} />
        </div>)}
        {!disabled && mobs.length > 0 && <AssetSelect key={entries.length} label="Add monster" hideLabel placeholder="Add monster" disabled={disabled} value=""
          choices={mobs.filter((mob) => isMonster(mob.value) && !entries.some(([id]) => id.toLowerCase() === mob.value.toLowerCase()))} onChange={(id) => id && setMobs([...entries, [id, 1]])} />}
      </Card>
      <Card title="Camps">
        <div className="fieldRow hinted">
          <Select label="How many camps" description={region && share === 1 ? 'As many as the biome has.' : densityText(share)} allowDeselect={false} disabled={disabled}
            data={DENSITIES.map((density) => ({ value: String(density.share), label: region && density.share === 1 ? 'Like the biome' : density.label }))} value={String(region && share < 1 && densityOf(share).share === 1 ? 0.65 : densityOf(share).share)} onChange={(next) => next && setShare(Number(next))} />
          <NumberInput label="Exact share" description={region ? 'The part of all possible camps. At 100 %, the biome decides.' : 'The part of all possible camps. A region can have its own number.'} suffix=" %" min={0} max={100} decimalScale={2} disabled={disabled}
            value={Math.round(share * 10000) / 100} onChange={(next) => next !== '' && setShare(Math.round(Number(next) * 100) / 10000)} />
        </div>
        {!region && <Checkbox label="In caves" description="For biomes below the surface. Their camps are only in caves, not above ground." checked={place.underground === true} disabled={disabled} onChange={(event) => change({ underground: event.currentTarget.checked || undefined })} />}
      </Card>
      {!region && <Card title="Levels">
        <EmptyNote>{place.underground === true ? 'The monsters have the level from their own file, whatever region is above the cave.'
          : 'Outside of regions, monsters have the level from their own file. In a region, they have a level of that region.'} Open a monster above to change its level.</EmptyNote>
      </Card>}
      {used.includes(chosen) && <Button size="compact-sm" variant="subtle" color="red" w="fit-content" disabled={disabled} onClick={() => onChange(omit(places, [chosen]))}>{`Clear ${placeLabel(kind, chosen)}`}</Button>}
    </>}
  </>;
}
