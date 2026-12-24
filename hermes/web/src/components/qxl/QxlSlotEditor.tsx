import { useMemo, useState } from 'react';
import { Paper, Text } from '@mantine/core';
import type { AssetCatalog, Catalog, EntryCategory, QxlDocument, QxlEntry, Selection, VariableOption } from '../../api/types';
import { variablesForQxlSelection } from '../../catalog/variables';
import { createNames } from '../../model/describe';
import { cloneDoc, findEntry, refreshIds } from '../../model/qxlDocument';
import { EntryEditor } from './EntryEditor';
import { GraphProvider, targetFor, type Graph, type MutateDoc } from './graph/GraphContext';
import { addLabel, StepSections } from './graph/StepList';

/** A list of steps inside of another editor, such as the actions of a dialogue. The selected step is edited below the list. */
export function QxlSlotEditor({ title, slot, category, entries, catalog, assets, disabled, variableOptions, templateParameters = [], templates, docType = 'other', onChange }: {
  title: string;
  slot: string;
  category: EntryCategory;
  entries: QxlEntry[];
  catalog: Catalog;
  assets: AssetCatalog;
  disabled: boolean;
  variableOptions?: VariableOption[];
  templateParameters?: string[];
  templates?: Record<string, unknown>;
  docType?: string;
  onChange: (entries: QxlEntry[]) => void;
}) {
  const [selection, setSelection] = useState<Selection>({ kind: 'root' });
  const [collapsed, setCollapsed] = useState<ReadonlySet<string>>(new Set());
  const [dragged, setDragged] = useState<Graph['dragged']>(null);
  const names = useMemo(() => createNames(assets, ''), [assets]);
  const doc = useMemo(() => syntheticDoc(slot, entries), [slot, entries]);
  const selected = selection.kind === 'entry' ? findEntry(doc, selection.id)?.entry : undefined;
  const onMutate: MutateDoc = (mutator) => {
    const draft = cloneDoc(doc);
    const next = mutator(draft);
    refreshIds(draft);
    onChange(draft.rootSlots[slot] ?? []);
    if (next) setSelection(next);
  };
  const graph: Graph = {
    doc, docType, catalog, names, selection, disabled, issues: NO_ISSUES, collapsed, dragged, templates: Boolean(templates), onSelect: setSelection, onMutate, onDrag: setDragged,
    onToggle: (id) => setCollapsed((current) => { const next = new Set(current); if (!next.delete(id)) next.add(id); return next; })
  };
  return (
    <GraphProvider value={graph}>
      <Paper p="sm" withBorder className="slotBox">
        <Text fw={600} size="sm">{title}</Text>
        <StepSections sections={[{ target: targetFor('root', undefined, slot, category), label: '', entries: doc.rootSlots[slot] ?? [], adds: addLabel(category) }]} />
        {selected && <div className="slotEntryEditor">
          <EntryEditor key={`${selected.id} ${selected.type}`} entry={selected} docType={docType} catalog={catalog} assets={assets} templates={templates} templateParameters={templateParameters}
            variables={variableOptions ?? variablesForQxlSelection(doc, selection, catalog)} disabled={disabled} onMutate={onMutate} />
        </div>}
      </Paper>
    </GraphProvider>
  );
}

const NO_ISSUES: Graph['issues'] = new Map();

function syntheticDoc(slot: string, entries: QxlEntry[]): QxlDocument {
  const doc: QxlDocument = { type: 'steps', metadata: {}, rootSlots: { [slot]: JSON.parse(JSON.stringify(entries)) }, stages: [], interactions: [], rewards: [], extras: {} };
  refreshIds(doc);
  return doc;
}
