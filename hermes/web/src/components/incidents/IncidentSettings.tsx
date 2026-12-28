import { useState } from 'react';
import { Button, NumberInput, Select, Switch, TagsInput, TextInput } from '@mantine/core';
import type { QxlDocument } from '../../api/types';
import { asRecord, omit } from '../../lib/values';
import { humanize } from '../../model/labels';
import { Advanced, Card, RemoveButton } from '../editor/EditorFrame';
import { TranslationField } from '../fields/TranslationField';
import type { MutateDoc } from '../qxl/graph/GraphContext';
import { GROUPS, SIDES, TASKS, THREATS, isRecipeId } from './incidents';

type RecipeProps = { recipe: Record<string, any>; disabled: boolean; /** Changes fields of the recipe. `undefined` removes one. */ change: (fields: Record<string, unknown>) => void };

const withoutEmpty = (value: Record<string, unknown>) => Object.fromEntries(Object.entries(value).filter(([, entry]) => entry !== undefined));

/** Everything about an incident that is not a step: when and where it happens. */
export function IncidentSettings({ doc, disabled, onMutate }: { doc: QxlDocument; disabled: boolean; onMutate: MutateDoc }) {
  const { recipe } = doc.incident!;
  const range = Number(doc.metadata.range ?? 32);
  const change = (fields: Record<string, unknown>) => onMutate((draft) => {
    draft.incident!.recipe = withoutEmpty({ ...draft.incident!.recipe, ...Object.fromEntries(Object.entries(fields).map(([key, value]) => [key, key === 'regional' && value ? withoutEmpty(asRecord(value)) : value])) });
  });
  const setEvent = (field: string, value: unknown) => onMutate((draft) => { draft.metadata[field] = value; });
  const props = { recipe, disabled, change };
  return (
    <>
      <section className="editorCard">
        <TranslationField label="Name" compact value={doc.metadata.displayName} disabled={disabled} onChange={(name) => setEvent('displayName', name)} />
        <div className="fieldRow">
          <Whole label="Time limit" hint="In seconds." usual={300} min={10} max={1800} value={recipe.durationSeconds} disabled={disabled} onChange={(durationSeconds) => change({ durationSeconds })} />
          <Whole label="Range" hint="In blocks around the center." usual={32} min={8} max={128} value={doc.metadata.range} disabled={disabled} onChange={(next) => setEvent('range', next)} />
          {!recipe.regional && <Whole label="Rest for its places" hint="In seconds." usual={180} min={15} max={3600} value={recipe.cooldownSeconds} disabled={disabled} onChange={(cooldownSeconds) => change({ cooldownSeconds })} />}
          {!recipe.regional && <Whole label="Distance to start" hint="In blocks." usual={range} min={1} max={range} value={recipe.activationRange} disabled={disabled} onChange={(activationRange) => change({ activationRange })} />}
        </div>
        {!recipe.regional && <Switch label="Starts by itself when players come close" checked={recipe.automatic === true} disabled={disabled} onChange={(next) => change({ automatic: next.currentTarget.checked })} />}
      </section>
      <Places {...props} range={range} />
      <Regional {...props} />
    </>
  );
}

function Whole({ label, hint, value, usual, min, max, disabled, onChange }: { label: string; hint?: string; value: unknown; usual: number; min: number; max: number; disabled: boolean; onChange: (value: number) => void }) {
  return <NumberInput label={label} description={hint} inputWrapperOrder={['label', 'input', 'description']} min={min} max={max} allowDecimal={false} value={Number(value ?? usual)} disabled={disabled} onChange={(next) => next !== '' && onChange(Number(next))} />;
}

function Regional({ recipe, disabled, change }: RecipeProps) {
  const regional = asRecord(recipe.regional);
  const on = 'regional' in recipe;
  const set = (fields: Record<string, unknown>) => change({ regional: { ...regional, ...fields } });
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

function Places({ recipe, disabled, change, range }: RecipeProps & { range: number }) {
  const slots = asRecord(recipe.slots);
  const [added, setAdded] = useState('');
  const set = (role: string, fields: Record<string, unknown>) => change({ slots: { ...slots, [role]: { ...asRecord(slots[role]), ...fields } } });
  return (
    <Card title="Places" hint="A new place is picked for each run. It needs all of the tags. Steps can use the places as their location. Distances are from the center.">
      {Object.entries(slots).map(([role, value]) => {
        const slot = asRecord(value);
        return <div key={role} className="listBox">
          <div className="listRow">
            <TagsInput label={humanize(role)} value={Array.isArray(slot.tags) ? slot.tags.map(String) : []} disabled={disabled} onChange={(tags) => set(role, { tags })} />
            {role !== 'center' && <RemoveButton label="Remove place" disabled={disabled} onClick={() => change({ slots: omit(slots, [role]) })} />}
          </div>
          {role !== 'center' && <div className="fieldRow">
            <NumberInput label="From blocks" min={0} max={range} allowDecimal={false} value={Number(slot.minDistance ?? 0)} disabled={disabled} onChange={(next) => next !== '' && set(role, { minDistance: Number(next) })} />
            <NumberInput label="To blocks" min={1} max={range} allowDecimal={false} value={Number(slot.within ?? range)} disabled={disabled} onChange={(next) => next !== '' && set(role, { within: Number(next) })} />
          </div>}
        </div>;
      })}
      {!disabled && Object.keys(slots).length < 6 && <div className="listRow">
        <TextInput aria-label="Name of a new place" placeholder="Name of a new place" value={added} onChange={(event) => setAdded(event.currentTarget.value.toLowerCase())} />
        <Button className="narrow" variant="light" disabled={!isRecipeId(added) || added in slots} onClick={() => { set(added, { tags: ['spot'] }); setAdded(''); }}>Add</Button>
      </div>}
    </Card>
  );
}
