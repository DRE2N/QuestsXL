import type { Catalog, QxlDocument } from '../api/types';
import { catalogFor, walkEntries } from './qxlDocument';
import type { Names } from './describe';
import { humanize } from './labels';

export type Connection = { type: string; id: string; label: string; entryId: string };

/** The content that kinds of fields name. */
export const KINDS: Record<string, string> = { mob: 'aetherMobs', mobList: 'aetherMobs', item: 'hephaestusItems', itemList: 'hephaestusItems', dialogue: 'dialogues', quest: 'quests', event: 'events', shop: 'hephaestusShops' };

/** Other content the steps of a document refer to, each once. */
export function outgoingConnections(doc: QxlDocument, catalog: Catalog, names: Names): Connection[] {
  const found = new Map<string, Connection>();
  walkEntries(doc, (entry) => {
    const params = catalogFor(catalog, entry.category).find((item) => item.id === entry.type)?.params ?? [];
    for (const param of params) {
      const type = KINDS[param.editorKind ?? ''];
      const value = entry.params[param.name];
      if (!type || value == null) continue;
      for (const raw of Array.isArray(value) ? value : String(value).split(',')) {
        const id = String(raw).trim().replace(/^erethon:/, '');
        if (!id || /[%${:]/.test(id) || id.toLowerCase() === names.self.toLowerCase()) continue;
        const key = `${type}/${id.toLowerCase()}`;
        if (!found.has(key)) found.set(key, { type, id, entryId: entry.id, label: type === 'aetherMobs' ? names.mob(id) : type === 'hephaestusItems' ? names.item(`erethon:${id}`) : humanize(id) });
      }
    }
  });
  return Array.from(found.values()).sort((left, right) => left.type.localeCompare(right.type) || left.label.localeCompare(right.label));
}
