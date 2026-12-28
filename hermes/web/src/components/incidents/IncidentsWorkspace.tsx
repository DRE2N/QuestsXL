import { useEffect, useMemo, useState } from 'react';
import { Button, TagsInput, Text, TextInput } from '@mantine/core';
import { parse, stringify } from 'yaml';
import type { Selection } from '../../api/types';
import { asRecord } from '../../lib/values';
import { createNames } from '../../model/describe';
import { newestVersion, patternUse } from '../../model/patterns';
import { parseQxlDocument } from '../../model/qxlDocument';
import { stepAtPath, stepIds } from '../../model/steps';
import { DraftProvider, useDraft } from '../authoring/draft';
import { BrokenPromise, JourneysView } from '../authoring/JourneysView';
import { PayoutView } from '../authoring/PayoutView';
import { PlacesView } from '../authoring/PlacesView';
import { RehearsalView, type Place } from '../authoring/RehearsalView';
import { AddButton, Card, EditorFrame, RemoveButton, useYamlForm, type EditorSection, type ExtraTab } from '../editor/EditorFrame';
import { AssetSelect, assetChoices } from '../fields/AssetSelect';
import { PatternRecipe, useExpanded } from '../patterns/PatternRecipe';
import { usePatterns } from '../patterns/usePatterns';
import { ContentGraph } from '../qxl/graph/ContentGraph';
import type { GraphProps } from '../qxl/VisualWorkspace';
import type { WorkspaceProps } from '../workspaces';
import { NEW_RECIPE, incidentName, isRecipeId, recipeProblems } from './incidents';

/** Editor for incidents.yml. An incident is an event that happens at places picked by their tags, so it is edited as one. */
export function IncidentsWorkspace({ selectedPath, yaml, catalog, assets, disabled, onYamlChange, graph }: WorkspaceProps & { graph: GraphProps }) {
  const { doc, contentId, selection, issues, incident: chosen, onIncident, onSelect, onMutate } = graph;
  const { data, error, update } = useYamlForm(yaml, onYamlChange);
  const [place, setPlace] = useState<Place>();
  const [tab, setTab] = useState('editor');
  const access = useDraft();
  const recipes = asRecord(data.recipes);
  const id = doc.incident?.id ?? doc.patternRecipe;
  const use = doc.patternRecipe ? patternUse(recipes[doc.patternRecipe]) : null;
  const patterns = usePatterns();
  const expanded = useExpanded(id ?? '', use && recipes[id!]);
  // The steps that a pattern leads to can be looked at, but not changed one by one.
  const steps = useMemo(() => use ? parseQxlDocument(stringify(asRecord(readYaml(expanded.result?.yaml).event)), 'events', catalog) : doc, [use !== null, expanded.result?.yaml, doc, catalog]);
  const [viewed, setViewed] = useState<Selection>({ kind: 'root' });
  const names = useMemo(() => createNames(assets, contentId), [assets, contentId]);
  const sites: Array<Record<string, any>> = Array.isArray(data.sites) ? data.sites.map(asRecord) : [];
  const sections: EditorSection[] = [];
  if (id !== undefined && use) sections.push({
    id, label: incidentName(id, recipes[id]), render: () => <PatternRecipe id={id} use={use} recipes={recipes} known={patterns.result} expanded={expanded.result} assets={assets} disabled={disabled} onChange={(next) => update('recipes', next)} />
  });
  else if (id !== undefined) sections.push({
    id, label: incidentName(id, recipes[id]), problems: recipeProblems(id, recipes[id]), wide: true,
    render: () => <ContentGraph key={id} doc={doc} contentId={contentId} catalog={catalog} assets={assets} selection={selection} disabled={disabled} issues={issues} onSelect={onSelect} onMutate={onMutate} />
  });
  else if (chosen === '+places') sections.push({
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
  });
  else sections.push({
    id: '+new', label: 'New incident', render: () => <NewIncident taken={recipes} patterns={patterns.result} disabled={disabled} onAdd={(added, recipe) => { update('recipes', { ...recipes, [added]: recipe }); onIncident(added); }} />
  });
  useEffect(() => { setTab('editor'); setPlace(undefined); setViewed({ kind: 'root' }); }, [id]);
  const selected = use ? viewed : selection;
  const go = (next: Selection) => { (use ? setViewed : onSelect)(next); setTab(use ? 'steps' : 'editor'); };
  /** Problems in the steps of a pattern are shown there. The answers that lead to them are in the form. */
  const jump = (path: string) => {
    if (!use) { access.jump(path); setTab('editor'); return; }
    const step = stepAtPath(path, stepIds(steps), steps.type);
    if (step) go(step.startsWith('stage:') ? { kind: 'stage', id: step.slice('stage:'.length) } : { kind: 'entry', id: step });
    else setTab('editor');
  };
  const tabs: ExtraTab[] = id === undefined ? [] : [
    ...(use ? [{ id: 'steps', label: 'Steps', content: expanded.result?.error ? <Text c="red">{expanded.result.error}</Text> : <ContentGraph key={id} doc={steps} contentId={contentId} catalog={catalog} assets={assets} selection={viewed} disabled issues={new Map()} onSelect={setViewed} onMutate={() => undefined} /> }] : []),
    { id: 'payout', label: 'Payout', content: <PayoutView key={id} /> },
    { id: 'journeys', label: 'Players', content: <JourneysView key={id} doc={steps} names={names} selection={selected} onSelect={go} /> },
    { id: 'places', label: 'Places', content: <PlacesView key={id} onRehearse={disabled ? undefined : (center, seed) => { setPlace({ center, seed }); setTab('rehearsal'); }} /> },
    ...(disabled ? [] : [{ id: 'rehearsal', label: 'Rehearsal', content: <RehearsalView key={`${id} ${place?.center}`} doc={steps} names={names} place={place} onSelect={go} /> }])
  ];
  return <DraftProvider value={{ ...access, jump }}><EditorFrame title={sections[0].label} path={id ?? selectedPath} yaml={yaml} disabled={disabled} error={error} sections={sections} tabs={tabs} tab={tab} onTab={setTab} notice={id !== undefined && <BrokenPromise />} onYamlChange={onYamlChange} /></DraftProvider>;
}

function NewIncident({ taken, patterns, disabled, onAdd }: { taken: Record<string, unknown>; patterns: ReturnType<typeof usePatterns>['result']; disabled: boolean; onAdd: (id: string, recipe: unknown) => void }) {
  const [added, setAdded] = useState('');
  const [start, setStart] = useState('');
  const known = Object.values(patterns?.patterns ?? {});
  const problem = added && !isRecipeId(added) ? 'Small letters, digits, _ and -' : added in taken ? 'Already exists' : undefined;
  return (
    <Card title="New incident" hint="To start from a similar one, use “Make a copy” in the menu next to it.">
      <div className="templateCards" role="radiogroup" aria-label="Start with">
        {known.map(({ id, name, description }) => <button key={id} type="button" role="radio" aria-checked={start === id} onClick={() => setStart(id)}><strong>{name}</strong><span>{description}</span></button>)}
        <button type="button" role="radio" aria-checked={start === ''} onClick={() => setStart('')}><strong>Empty</strong><span>Enemies at one place, to build on.</span></button>
      </div>
      <div className="listRow">
        <TextInput label="ID" placeholder={start ? `${start}_1` : 'living_new_hunt'} value={added} disabled={disabled} error={problem} onChange={(event) => setAdded(event.currentTarget.value.toLowerCase())} />
        <Button className="narrow" disabled={disabled || !added || Boolean(problem)} onClick={() => onAdd(added, start ? { pattern: start, version: newestVersion(patterns!.patterns[start]) } : NEW_RECIPE)}>Add</Button>
      </div>
    </Card>
  );
}

function readYaml(yaml: string | undefined) {
  return asRecord(yaml ? parse(yaml) : {});
}
