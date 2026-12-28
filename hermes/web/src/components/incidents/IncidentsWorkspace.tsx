import { useState } from 'react';
import { Button, NumberInput, Select, Switch, TagsInput, TextInput } from '@mantine/core';
import { stringify } from 'yaml';
import { asRecord, omit } from '../../lib/values';
import { humanize } from '../../model/labels';
import { AddButton, Advanced, Card, EditorFrame, OtherFields, RemoveButton, useYamlForm, type EditorSection } from '../editor/EditorFrame';
import { AssetSelect, assetChoices } from '../fields/AssetSelect';
import { StructuredValueField } from '../fields/StructuredValueField';
import { TranslationField } from '../fields/TranslationField';
import type { WorkspaceProps } from '../workspaces';
import { GROUPS, SIDES, TASKS, THREATS, VARIABLES, incidentName, isRecipeId, recipeProblems, scenerySteps } from './incidents';

type RecipeProps = { recipe: Record<string, any>; disabled: boolean; change: (fields: Record<string, unknown>) => void };

const withoutEmpty = (value: Record<string, unknown>) => Object.fromEntries(Object.entries(value).filter(([, entry]) => entry !== undefined));

/** Editor for incidents.yml. An incident is an event that happens at places picked by their tags. */
export function IncidentsWorkspace({ selectedPath, yaml, catalog, assets, disabled, onYamlChange }: WorkspaceProps) {
  const { data, error, update } = useYamlForm(yaml, onYamlChange);
  const [added, setAdded] = useState('');
  const recipes = asRecord(data.recipes);
  const scenery = catalog.objectives.find((entry) => entry.id === 'use_prop')?.params.find((param) => param.name === 'scenery')?.options ?? [];
  const add = (id: string, recipe: unknown) => update('recipes', { ...recipes, [id]: recipe });
  const freeCopy = (id: string) => { let number = 2; while (`${id}_${number}` in recipes) number++; return `${id}_${number}`; };
  const sections: EditorSection[] = Object.entries(recipes).map(([id, value]) => {
    const recipe = asRecord(value);
    const change = (fields: Record<string, unknown>) => add(id, withoutEmpty({ ...recipe, ...fields }));
    const props = { recipe, disabled, change };
    return {
      id, label: incidentName(id, recipe), problems: recipeProblems(id, value),
      render: () => <>
        <About {...props} id={id} onCopy={() => add(freeCopy(id), structuredClone(recipe))} onRemove={() => update('recipes', omit(recipes, [id]))} />
        <Regional {...props} />
        <Places {...props} />
        <SceneryCard {...props} options={scenery} />
        <Card title="Stages" hint={`Goals and steps as in an event. A location can be “incidentSite” with the name of a place.${recipe.regional ? ` Living regions fill in ${VARIABLES.map((name) => `{{${name}}}`).join(', ')}.` : ''}`}>
          <Advanced label="Edit stages"><StructuredValueField label="Stages" value={recipe.event?.stages ?? []} disabled={disabled} onChange={(stages) => change({ event: { ...asRecord(recipe.event), stages } })} /></Advanced>
          <pre className="incidentSteps">{stringify(recipe.event?.stages ?? [])}</pre>
        </Card>
        <OtherFields data={asRecord(recipe.event)} known={['displayName', 'range', 'stages']} disabled={disabled} onChange={(fields) => change({ event: withoutEmpty({ ...asRecord(recipe.event), ...fields }) })} />
      </>
    };
  });
  const sites: Array<Record<string, any>> = Array.isArray(data.sites) ? data.sites.map(asRecord) : [];
  sections.push({
    id: '+places', label: 'Tags of places', render: () => (
      <Card title="Tags of places" hint="Incidents outside of living regions find their places by these tags. Living regions look for places by themselves and use the tags “site” and “spot”.">
        {sites.map((site, index) => <div key={index} className="listRow">
          <AssetSelect label="Place" choices={assetChoices(assets.namedLocations)} value={site.ref} disabled={disabled} onChange={(ref) => update('sites', sites.map((other, at) => at === index ? { ...other, ref } : other))} />
          <TagsInput label="Tags" value={Array.isArray(site.tags) ? site.tags.map(String) : []} disabled={disabled} onChange={(tags) => update('sites', sites.map((other, at) => at === index ? { ...other, tags } : other))} />
          <RemoveButton label="Remove place" disabled={disabled} onClick={() => update('sites', sites.filter((_, at) => at !== index))} />
        </div>)}
        <AddButton disabled={disabled} onClick={() => update('sites', [...sites, { ref: '', tags: [] }])}>Place</AddButton>
      </Card>
    )
  }, {
    id: '+new', label: 'New incident', render: () => (
      <Card title="New incident" hint="To start from a similar one, open that and use Copy.">
        <div className="listRow">
          <TextInput label="ID" placeholder="living_new_hunt" value={added} disabled={disabled} error={added && !isRecipeId(added) ? 'Small letters, digits, _ and -' : added in recipes ? 'Already exists' : undefined} onChange={(event) => setAdded(event.currentTarget.value.toLowerCase())} />
          <Button className="narrow" disabled={disabled || !isRecipeId(added) || added in recipes} onClick={() => { add(added, NEW_RECIPE); setAdded(''); }}>Add</Button>
        </div>
      </Card>
    )
  });
  return <EditorFrame title="Incidents" path={selectedPath} yaml={yaml} disabled={disabled} error={error} sections={sections} onYamlChange={onYamlChange} />;
}

export const NEW_RECIPE = {
  regional: { task: 'hunt', reason: 'en=Enemies were seen in {{region}}.; de=In {{region}} wurden Feinde gesehen.' },
  durationSeconds: 480,
  slots: { center: { tags: ['site'] } },
  event: {
    displayName: 'en=Enemy camp; de=Feindliches Lager', range: 64,
    stages: [{
      id: 0,
      onStart: [{ key: 'enemies', type: 'spawn_mob', mob: '{{enemy}}', level: '{{level}}', amount: '{{count}}', location: { incidentSite: 'center' } }],
      objectives: [{ key: 'defeat', type: 'kill_mob', display: 'en=Defeat the enemies; de=Besiegt die Feinde', mobs: ['{{enemy}}'], goal: '{{count}}' }]
    }]
  }
};

function Whole({ label, hint, value, usual, min, max, disabled, onChange }: { label: string; hint?: string; value: unknown; usual: number; min: number; max: number; disabled: boolean; onChange: (value: number) => void }) {
  return <NumberInput label={label} description={hint} inputWrapperOrder={['label', 'input', 'description']} min={min} max={max} allowDecimal={false} value={Number(value ?? usual)} disabled={disabled} onChange={(next) => next !== '' && onChange(Number(next))} />;
}

function About({ recipe, disabled, change, id, onCopy, onRemove }: RecipeProps & { id: string; onCopy: () => void; onRemove: () => void }) {
  const event = asRecord(recipe.event);
  const range = Number(event.range ?? 32);
  return (
    <Card title={humanize(id)} action={<span><Button size="compact-sm" variant="subtle" disabled={disabled} onClick={onCopy}>Copy</Button><RemoveButton label="Remove incident" disabled={disabled} onClick={onRemove} /></span>}>
      <TranslationField label="Name" compact value={event.displayName} disabled={disabled} onChange={(displayName) => change({ event: { ...event, displayName } })} />
      <div className="fieldRow">
        <Whole label="Time limit" hint="In seconds." usual={300} min={10} max={1800} value={recipe.durationSeconds} disabled={disabled} onChange={(durationSeconds) => change({ durationSeconds })} />
        <Whole label="Range" hint="In blocks around the center." usual={32} min={8} max={128} value={event.range} disabled={disabled} onChange={(next) => change({ event: { ...event, range: next } })} />
        {!recipe.regional && <Whole label="Rest for its places" hint="In seconds." usual={180} min={15} max={3600} value={recipe.cooldownSeconds} disabled={disabled} onChange={(cooldownSeconds) => change({ cooldownSeconds })} />}
        {!recipe.regional && <Whole label="Distance to start" hint="In blocks." usual={range} min={1} max={range} value={recipe.activationRange} disabled={disabled} onChange={(activationRange) => change({ activationRange })} />}
      </div>
      {!recipe.regional && <Switch label="Starts by itself when players come close" checked={recipe.automatic === true} disabled={disabled} onChange={(next) => change({ automatic: next.currentTarget.checked })} />}
    </Card>
  );
}

function Regional({ recipe, disabled, change }: RecipeProps) {
  const regional = asRecord(recipe.regional);
  const on = 'regional' in recipe;
  const set = (fields: Record<string, unknown>) => change({ regional: withoutEmpty({ ...regional, ...fields }) });
  const choice = (key: string, label: string, data: Array<{ value: string; label: string }>, usual: string) => (
    <Select label={label} allowDeselect={false} data={data} value={String(regional[key] ?? usual).toLowerCase()} disabled={disabled} onChange={(next) => next && set({ [key]: next })} />
  );
  const threat = (key: string, label: string, usual: number) => (
    <Select label={label} allowDeselect={false} data={THREATS.map((name, index) => ({ value: String(index), label: name }))} value={String(regional[key] ?? usual)} disabled={disabled} onChange={(next) => next && set({ [key]: Number(next) })} />
  );
  return (
    <Card title="Living regions" hint="Lets it happen in regions that nobody can claim, and appear on contract boards.">
      <Switch label="Happens in living regions" checked={on} disabled={disabled} onChange={(event) => change(event.currentTarget.checked ? { regional: { task: 'hunt' }, automatic: undefined } : { regional: undefined })} />
      {on && <>
        <TranslationField label="Reason" hint="On the contract board. {{region}} is the name of the region." value={regional.reason} disabled={disabled} onChange={(reason) => set({ reason })} />
        <div className="fieldRow">
          {choice('task', 'Kind of task', TASKS.map((value) => ({ value, label: humanize(value) })), 'hunt')}
          {choice('side', 'For', SIDES, 'any')}
          {choice('group', 'Made for', GROUPS, 'any')}
          {threat('minThreat', 'From threat', 0)}
          {threat('maxThreat', 'Up to threat', 3)}
          <Whole label="Rough duration" hint="In minutes." usual={10} min={1} max={60} value={regional.minutes} disabled={disabled} onChange={(minutes) => set({ minutes })} />
        </div>
        <Switch label="Needs a named leader" checked={regional.leader === true} disabled={disabled} onChange={(event) => set({ leader: event.currentTarget.checked || undefined })} />
        <Advanced>
          <TagsInput label="Only with these enemies" description="IDs from Living Regions, Enemies. Empty for all." value={Array.isArray(regional.themes) ? regional.themes.map(String) : []} disabled={disabled} onChange={(themes) => set({ themes: themes.length > 0 ? themes : undefined })} />
          <div className="fieldRow">
            <Whole label="How often" hint="10 is normal." usual={10} min={1} max={100} value={regional.weight} disabled={disabled} onChange={(weight) => set({ weight })} />
            <Whole label="Waits for players" hint="Seconds until it ends when everyone has left." usual={180} min={30} max={900} value={regional.abandonSeconds} disabled={disabled} onChange={(abandonSeconds) => set({ abandonSeconds })} />
          </div>
        </Advanced>
      </>}
    </Card>
  );
}

function SceneryCard({ recipe, disabled, change, options }: RecipeProps & { options: string[] }) {
  const event = asRecord(recipe.event), steps = scenerySteps(event.stages);
  if (steps.length === 0) return null;
  return (
    <Card title="Scenery" hint="What players see at the places. It appears with the incident and does not change the map.">
      <div className="fieldRow">
        {steps.map((step, index) => <Select key={index} label={humanize(step.key)} placeholder="Nothing" clearable={step.type === 'location'} allowDeselect={false} searchable data={[...new Set([...options, ...(step.scenery ? [step.scenery] : [])])].map((value) => ({ value, label: humanize(value) }))}
          value={step.scenery ?? null} disabled={disabled} onChange={(next) => change({ event: { ...event, stages: step.set(next ?? undefined) } })} />)}
      </div>
    </Card>
  );
}

function Places({ recipe, disabled, change }: RecipeProps) {
  const slots = asRecord(recipe.slots);
  const range = Number(recipe.event?.range ?? 32);
  const [added, setAdded] = useState('');
  const set = (role: string, fields: Record<string, unknown>) => change({ slots: { ...slots, [role]: withoutEmpty({ ...asRecord(slots[role]), ...fields }) } });
  return (
    <Card title="Places" hint="A new place is picked for each run. It needs all of the tags. Distances are from the center.">
      {Object.entries(slots).map(([role, value]) => {
        const slot = asRecord(value);
        return <div key={role} className="listRow">
          <TagsInput label={humanize(role)} value={Array.isArray(slot.tags) ? slot.tags.map(String) : []} disabled={disabled} onChange={(tags) => set(role, { tags })} />
          {role !== 'center' && <NumberInput className="narrow" label="From blocks" min={0} max={range} allowDecimal={false} value={Number(slot.minDistance ?? 0)} disabled={disabled} onChange={(next) => next !== '' && set(role, { minDistance: Number(next) })} />}
          {role !== 'center' && <NumberInput className="narrow" label="To blocks" min={1} max={range} allowDecimal={false} value={Number(slot.within ?? range)} disabled={disabled} onChange={(next) => next !== '' && set(role, { within: Number(next) })} />}
          {role !== 'center' && <RemoveButton label="Remove place" disabled={disabled} onClick={() => change({ slots: omit(slots, [role]) })} />}
        </div>;
      })}
      {Object.keys(slots).length < 6 && <div className="listRow">
        <TextInput aria-label="Name of a new place" placeholder="Name of a new place" value={added} disabled={disabled} onChange={(event) => setAdded(event.currentTarget.value.toLowerCase())} />
        <Button className="narrow" variant="light" disabled={disabled || !isRecipeId(added) || added in slots} onClick={() => { set(added, { tags: [recipe.regional ? 'spot' : ''].filter(Boolean) }); setAdded(''); }}>Add</Button>
      </div>}
    </Card>
  );
}
