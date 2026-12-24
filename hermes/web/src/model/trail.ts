import type { QxlDocument, QxlEntry, Selection } from '../api/types';
import { describeEntry, phraseText, plainText, type Names } from './describe';
import { humanize } from './labels';

export type TrailPart = { label: string; selection: Selection };

const SINGULAR: Record<string, string> = { events: 'Event', quests: 'Quest', interactions: 'Interactions', macros: 'Macros', periodicQuests: 'Periodic quests', globalObjectives: 'Global objectives' };

/** The way from the whole file to the selected step. */
export function selectionTrail(doc: QxlDocument, selection: Selection, names: Names): TrailPart[] {
  const root: TrailPart = { label: plainText(doc.metadata.displayName) || SINGULAR[doc.type] || humanize(doc.type), selection: { kind: 'root' } };
  if (selection.kind === 'stage') return [root, stagePart(selection.id)];
  if (selection.kind === 'interaction') return [root, { label: humanize(selection.id), selection }];
  if (selection.kind === 'root') return [root];
  const find = (entries: QxlEntry[]): TrailPart[] | null => {
    for (const entry of entries) {
      const part: TrailPart = { label: phraseText(describeEntry(entry, names).title), selection: { kind: 'entry', id: entry.id } };
      if (entry.id === selection.id) return [part];
      const nested = Object.values(entry.slots).map(find).find(Boolean);
      if (nested) return [part, ...nested];
    }
    return null;
  };
  for (const stage of doc.stages) {
    const found = find([...stage.conditions, ...stage.onStart, ...stage.objectives, ...stage.onFinish]);
    if (found) return [root, stagePart(stage.id), ...found];
  }
  for (const interaction of doc.interactions) {
    const found = find(interaction.objectives);
    if (found) return [root, { label: humanize(interaction.id), selection: { kind: 'interaction', id: interaction.id } }, ...found];
  }
  for (const reward of doc.rewards) {
    const found = find(reward.actions);
    if (found) return [root, { label: `Reward ${reward.threshold}+`, selection: { kind: 'root' } }, ...found];
  }
  return [root, ...(find(Object.values(doc.rootSlots).flat()) ?? [])];
}

function stagePart(id: string): TrailPart {
  return { label: `Stage ${id}`, selection: { kind: 'stage', id } };
}
