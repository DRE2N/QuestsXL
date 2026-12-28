import { useState } from 'react';
import { Button, TagsInput, TextInput } from '@mantine/core';
import { asRecord } from '../../lib/values';
import { AddButton, Card, EditorFrame, RemoveButton, useYamlForm, type EditorSection } from '../editor/EditorFrame';
import { AssetSelect, assetChoices } from '../fields/AssetSelect';
import { ContentGraph } from '../qxl/graph/ContentGraph';
import type { GraphProps } from '../qxl/VisualWorkspace';
import type { WorkspaceProps } from '../workspaces';
import { NEW_RECIPE, incidentName, isRecipeId, recipeProblems } from './incidents';

/** Editor for incidents.yml. An incident is an event that happens at places picked by their tags, so it is edited as one. */
export function IncidentsWorkspace({ selectedPath, yaml, catalog, assets, disabled, onYamlChange, graph }: WorkspaceProps & { graph: GraphProps }) {
  const { doc, contentId, selection, issues, incident: chosen, onIncident, onSelect, onMutate } = graph;
  const { data, error, update } = useYamlForm(yaml, onYamlChange);
  const [added, setAdded] = useState('');
  const recipes = asRecord(data.recipes);
  const id = doc.incident?.id;
  const sites: Array<Record<string, any>> = Array.isArray(data.sites) ? data.sites.map(asRecord) : [];
  const sections: EditorSection[] = [];
  if (id !== undefined) sections.push({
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
    id: '+new', label: 'New incident', render: () => (
      <Card title="New incident" hint="To start from a similar one, use “Make a copy” in the menu next to it.">
        <div className="listRow">
          <TextInput label="ID" placeholder="living_new_hunt" value={added} disabled={disabled} error={added && !isRecipeId(added) ? 'Small letters, digits, _ and -' : added in recipes ? 'Already exists' : undefined} onChange={(event) => setAdded(event.currentTarget.value.toLowerCase())} />
          <Button className="narrow" disabled={disabled || !isRecipeId(added) || added in recipes} onClick={() => { update('recipes', { ...recipes, [added]: NEW_RECIPE }); onIncident(added); setAdded(''); }}>Add</Button>
        </div>
      </Card>
    )
  });
  return <EditorFrame title={sections[0].label} path={id ?? selectedPath} yaml={yaml} disabled={disabled} error={error} sections={sections} onYamlChange={onYamlChange} />;
}
