import { createContext, useContext } from 'react';
import type { Catalog, EntryCategory, QxlDocument, Selection } from '../../../api/types';
import type { AddTarget } from '../../../model/qxlDocument';
import type { Names } from '../../../model/describe';
import type { StepMark } from '../../../model/simulation';
import type { StepIssue } from '../../../model/steps';

export type MutateDoc = (mutator: (draft: QxlDocument) => Selection | void) => void;
export type Issue = StepIssue;

export type Graph = {
  doc: QxlDocument;
  /** Decides which components are offered. Differs from the type of the document in dialogues and mobs. */
  docType: string;
  catalog: Catalog;
  names: Names;
  selection: Selection;
  disabled: boolean;
  /** Problems by the id of the entry or, as `stage:<id>`, of the stage. */
  issues: Map<string, Issue[]>;
  /** What the simulated run that is shown did. */
  marks?: Map<string, StepMark>;
  collapsed: ReadonlySet<string>;
  dragged: { id: string; category: EntryCategory } | null;
  /** Without it `use_template` is not offered. */
  templates: boolean;
  onSelect: (selection: Selection) => void;
  onMutate: MutateDoc;
  onToggle: (id: string) => void;
  onDrag: (dragged: Graph['dragged']) => void;
};

const Context = createContext<Graph | null>(null);

export const GraphProvider = Context.Provider;

export function useGraph() {
  const graph = useContext(Context);
  if (!graph) throw new Error('Steps can only be shown inside of a graph.');
  return graph;
}

export function targetFor(kind: AddTarget['kind'], ownerId: string | undefined, slot: string, category: EntryCategory): AddTarget {
  return { id: `${kind}:${ownerId ?? ''}:${slot}`, label: slot, kind, ownerId, slot, category, ...(kind === 'reward' ? { threshold: ownerId } : {}) };
}
