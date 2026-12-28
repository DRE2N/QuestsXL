import { parseDocument, parse, stringify } from 'yaml';
import type { Catalog, QxlDocument } from '../../api/types';
import { asRecord } from '../../lib/values';
import { parseQxlDocument, serializeQxlDocument, starterDoc, walkEntries } from '../../model/qxlDocument';
import { patternUse } from '../../model/patterns';
import type { StepIssue } from '../../model/steps';
import { patchYaml } from '../../model/yamlPatch';
import { needsScenery } from './incidents';

/** One recipe of incidents.yml as an event. `chosen` can also be another section of the editor, then there is no recipe. */
export function parseIncident(source: string, chosen: string, catalog: Catalog): QxlDocument {
  const none: QxlDocument = { ...starterDoc('events'), type: 'incidents', stages: [], metadata: {} };
  const syntax = parseDocument(source || '{}');
  if (syntax.errors.length > 0) return { ...none, parseError: syntax.errors[0].message };
  const recipes = asRecord(asRecord(syntax.toJS()).recipes);
  const id = chosen in recipes ? chosen : chosen.startsWith('+') ? undefined : Object.keys(recipes)[0];
  if (id === undefined) return none;
  if (patternUse(recipes[id])) return { ...none, patternRecipe: id };
  const { event, ...recipe } = asRecord(recipes[id]);
  return { ...parseQxlDocument(stringify(asRecord(event)), 'events', catalog), incident: { id, recipe } };
}

/** Writes the changes of one recipe back. Everything else in the file stays as it is. */
export function writeIncident(source: string, before: QxlDocument, after: QxlDocument, catalog: Catalog) {
  const file = (doc: QxlDocument) => stringify({ recipes: { [doc.incident!.id]: { ...doc.incident!.recipe, event: parse(serializeQxlDocument(doc, catalog)) } } });
  return patchYaml(source, file(before), file(after));
}

/** A path of the server, split into the recipe and the path inside of its event. */
export function incidentPath(path: string | undefined) {
  const match = /^recipes\.([^.]+)(?:\.event)?(?:\.(.*))?$/.exec(path ?? '');
  return match ? { id: match[1], path: match[2] ?? '' } : null;
}

/** The problems of one recipe, with paths inside of its event. */
export function incidentMessages<T extends { path?: string }>(id: string, messages: T[]): T[] {
  return messages.flatMap((message) => {
    const target = incidentPath(message.path);
    return target?.id === id ? [{ ...message, path: target.path }] : [];
  });
}

/** Marks the steps that players cannot see yet. */
export function addSceneryIssues(doc: QxlDocument, issues: Map<string, StepIssue[]>) {
  if (!doc.incident?.recipe.regional) return issues;
  const all = new Map(issues);
  walkEntries(doc, (entry) => {
    if (needsScenery(entry.type) && !entry.params.scenery) all.set(entry.id, [...all.get(entry.id) ?? [], { severity: 'warning', message: 'Players cannot see where this is. Pick its scenery.' }]);
  });
  return all;
}
