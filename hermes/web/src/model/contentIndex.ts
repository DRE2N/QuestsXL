import type { AssetCatalog, AssetOption, ContentItem } from '../api/types';
import { plainText } from './describe';

/** One file that can be opened, with the name players see if it has one. */
export type IndexEntry = { type: string; path: string; id: string; name?: string };

const RECENT_KEY = 'hermes.recent';
const RECENT_COUNT = 12;

export function displayNameOf({ id, name }: { id: string; name?: string }) {
  // Entries of a job have the job in front of their ID.
  return plainText(name) || id.split('/').at(-1)!;
}

/** Files that have every word in their name or ID. Those that start with the search come first. */
export function searchIndex(entries: IndexEntry[], query: string, limit = 40): IndexEntry[] {
  const words = query.toLowerCase().split(/\s+/).filter(Boolean);
  if (words.length === 0) return [];
  const found: Array<{ entry: IndexEntry; rank: number; title: string }> = [];
  for (const entry of entries) {
    const title = displayNameOf(entry).toLowerCase();
    const text = `${title} ${entry.name ?? ''} ${entry.id} ${entry.path}`.toLowerCase();
    if (!words.every((word) => text.includes(word))) continue;
    const id = entry.id.toLowerCase();
    const start = words[0];
    found.push({ entry, title, rank: title.startsWith(start) || id.startsWith(start) ? 0 : title.includes(start) ? 1 : 2 });
  }
  return found.sort((left, right) => left.rank - right.rank || left.title.length - right.title.length || left.title.localeCompare(right.title)).slice(0, limit).map(({ entry }) => entry);
}

const ASSET_KEYS: Record<string, string> = { hephaestusItems: 'items', aetherMobs: 'mobs' };

/** Adds the names of the files to the assets, so that pickers show them instead of file paths. */
export function withNames(assets: AssetCatalog, index: IndexEntry[]): AssetCatalog {
  const names = new Map<string, Map<string, string>>();
  for (const entry of index) {
    if (!entry.name) continue;
    const key = ASSET_KEYS[entry.type] ?? entry.type;
    if (!names.has(key)) names.set(key, new Map());
    names.get(key)!.set(entry.id.split('/').at(-1)!.toLowerCase(), plainText(entry.name));
  }
  const next: Record<string, unknown> = { ...assets };
  for (const [key, known] of names) {
    const options = next[key];
    if (!Array.isArray(options)) continue;
    next[key] = options.map((option: AssetOption) => option.displayName ? option : { ...option, displayName: known.get(option.id.replace(/^erethon:/, '').toLowerCase()) });
  }
  return next as AssetCatalog;
}

/** Finds the file of something by its ID, with or without the namespace of our items. */
export function fileFinder(index: IndexEntry[]): (type: string, id: string) => string | undefined {
  const key = (type: string, id: string) => `${type}/${id.replace(/^erethon:/, '').toLowerCase()}`;
  const paths = new Map(index.map(({ type, id, path }) => [key(type, id.split('/').at(-1)!), path]));
  return (type, id) => paths.get(key(type, id));
}

export function recentFiles(): IndexEntry[] {
  try {
    const saved = JSON.parse(localStorage.getItem(RECENT_KEY) ?? '[]');
    return Array.isArray(saved) ? saved.filter((entry) => entry?.type && entry?.path && entry?.id) : [];
  } catch {
    return [];
  }
}

export function rememberFile(type: string, path: string) {
  const id = (path.split('#').at(-1) ?? path).split('/').at(-1)!.replace(/\.[a-z]+$/i, '');
  const next = [{ type, path, id }, ...recentFiles().filter((entry) => entry.type !== type || entry.path !== path)].slice(0, RECENT_COUNT);
  localStorage.setItem(RECENT_KEY, JSON.stringify(next));
}

export function folderOf(path: string) {
  return path.includes('#') ? path.slice(0, path.indexOf('#')) : path.split('/').slice(0, -1).join('/');
}

export type TreeRow =
  | { kind: 'folder'; path: string; label: string; depth: number; count: number; open: boolean }
  | { kind: 'file'; item: ContentItem; depth: number };

/** The visible rows of the file tree. Entries that share one file are shown in a folder of its name. */
export function treeRows(items: ContentItem[], isOpen: (folder: string) => boolean): TreeRow[] {
  type Folder = { path: string; label: string; folders: Map<string, Folder>; files: ContentItem[]; count: number };
  const create = (path: string, label: string): Folder => ({ path, label, folders: new Map(), files: [], count: 0 });
  const root = create('', '');
  for (const item of items) {
    let folder = root;
    for (const part of folderOf(item.path).split('/').filter(Boolean)) {
      if (!folder.folders.has(part)) folder.folders.set(part, create(folder.path ? `${folder.path}/${part}` : part, part.replace(/\.ya?ml$/i, '')));
      folder = folder.folders.get(part)!;
      folder.count++;
    }
    folder.files.push(item);
  }
  const compare = (left: string, right: string) => left.localeCompare(right, undefined, { numeric: true });
  const rows: TreeRow[] = [];
  const add = (folder: Folder, depth: number) => {
    // A folder with nothing but one other folder in it only costs a click.
    for (let child of [...folder.folders.values()].sort((left, right) => compare(left.label, right.label))) {
      let label = child.label;
      while (child.files.length === 0 && child.folders.size === 1) {
        child = [...child.folders.values()][0];
        label += ` / ${child.label}`;
      }
      const open = isOpen(child.path);
      rows.push({ kind: 'folder', path: child.path, label, depth, count: child.count, open });
      if (open) add(child, depth + 1);
    }
    for (const item of [...folder.files].sort((left, right) => compare(displayNameOf(left), displayNameOf(right)))) rows.push({ kind: 'file', item, depth });
  };
  add(root, 0);
  return rows;
}
