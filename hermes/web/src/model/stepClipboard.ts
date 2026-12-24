import type { Catalog, QxlDocument, QxlEntry, Selection } from '../api/types';
import { targetFor } from '../components/qxl/graph/GraphContext';
import { findEntry, findEntryParent, firstCompatibleEntrySlot, insertAfter, insertEntry, rootSlotNames, stageSlotFor } from './qxlDocument';

const KEY = 'hermes.copiedStep';

/** Kept in the browser, so that a step can be pasted into another file or tab. */
export function copyStep(entry: QxlEntry) {
  localStorage.setItem(KEY, JSON.stringify(entry));
}

export function copiedStep(): QxlEntry | null {
  try {
    return JSON.parse(localStorage.getItem(KEY) ?? 'null');
  } catch {
    return null;
  }
}

/** Pastes next to the selected step if that is of the same kind, otherwise into the selection. */
export function pasteStep(doc: QxlDocument, selection: Selection, entry: QxlEntry, catalog: Catalog): Selection | null {
  if (selection.kind === 'entry') {
    const parent = findEntryParent(doc, selection.id);
    if (!parent) return null;
    if (parent.entries[parent.index].category === entry.category) {
      return insertAfter(doc, parent, entry);
    }
    const slot = firstCompatibleEntrySlot(findEntry(doc, selection.id)!.entry, entry.category, catalog);
    return slot && insertEntry(doc, targetFor('entry', selection.id, slot.name, slot.category), entry);
  }
  if (selection.kind === 'stage') {
    const slot = stageSlotFor(entry.category);
    return slot && insertEntry(doc, targetFor('stage', selection.id, slot, entry.category), entry);
  }
  if (selection.kind === 'interaction') return insertEntry(doc, targetFor('interaction', selection.id, 'objectives', 'objective'), entry);
  const slot = rootSlotNames(doc.type).find((item) => item.category === entry.category);
  return slot ? insertEntry(doc, targetFor('root', undefined, slot.name, slot.category), entry) : null;
}
