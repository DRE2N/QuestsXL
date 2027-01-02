import { api, apiRaw } from '../api/client';
import type { Catalog, ComponentEntry, EntryCategory } from '../api/types';
import { freeId, idFromName } from './copyContent';

export type DocsEntry = { slug: string; parent: string; title: string; position: number; topics: string[]; version: number; updatedAt: string; updatedBy: string; deleted: boolean };
export type DocsPage = DocsEntry & { body: string };
export type DocsHit = { slug: string; title: string; heading?: string; snippet: string };
export type DocsReference = Pick<Catalog, 'actions' | 'conditions' | 'objectives'> & { updatedAt: string | null; live: boolean };
/** What is typed but not saved. `version` is the one it was based on, 0 for a new page. */
export type DocsDraft = { title: string; body: string; parent: string; topics: string[]; version: number };

/** Pages that are made from what the server knows. */
export const REFERENCES: Array<{ slug: string; category: EntryCategory; title: string }> = [
  { slug: 'reference-actions', category: 'action', title: 'Actions' },
  { slug: 'reference-conditions', category: 'condition', title: 'Conditions' },
  { slug: 'reference-objectives', category: 'objective', title: 'Objectives' }
];

/** The team's own words about a generated entry are a page that the contents leave out. */
export const noteSlug = (category: EntryCategory, id: string) => `ref-${category}-${id.toLowerCase()}`;
const isNote = (slug: string) => /^ref-(action|condition|objective)-/.test(slug);

export const componentsOf = (reference: DocsReference | Catalog | null, category: EntryCategory): ComponentEntry[] => reference?.[`${category}s`] ?? [];

/** The pages in the order of the contents, with how deep they are in it. */
export function docsTree(entries: DocsEntry[]) {
  const shown = entries.filter((entry) => !entry.deleted && !isNote(entry.slug));
  const known = new Set(shown.map(({ slug }) => slug));
  const rows: Array<{ entry: DocsEntry; depth: number; children: number }> = [];
  const below = (parent: string) => shown.filter((entry) => (known.has(entry.parent) ? entry.parent : '') === parent).sort((left, right) => left.position - right.position || left.title.localeCompare(right.title));
  const add = (parent: string, depth: number) => below(parent).forEach((entry) => {
    const row = { entry, depth, children: 0 };
    rows.push(row);
    const before = rows.length;
    add(entry.slug, depth + 1);
    row.children = rows.length - before;
  });
  add('', 0);
  return rows;
}

/** The pages that a page is in, from the top. */
export function docsTrail(entries: DocsEntry[], slug: string) {
  const trail: DocsEntry[] = [];
  let current = entries.find((entry) => entry.slug === slug);
  while (current?.parent && trail.length < 20) {
    const parent = current.parent;
    current = entries.find((entry) => entry.slug === parent && !entry.deleted);
    if (current) trail.unshift(current);
  }
  return trail;
}

export const docsSlug = (title: string, entries: DocsEntry[]) =>
  freeId(idFromName(title).toLowerCase().replace(/_/g, '-').replace(/^-+/, '').slice(0, 80) || 'page', [...entries.map(({ slug }) => slug), ...REFERENCES.map(({ slug }) => slug)]).toLowerCase();

/** Addresses of the old site look like `aether/ai_goals/` and are used for its pages here as well. */
export const cleanSlug = (address: string) => address.toLowerCase().replace(/^\/+|\/+$/g, '').replace(/[/_]+/g, '-');

export const headingId = (text: string) => text.toLowerCase().replace(/[^\p{L}\p{N}\s_-]/gu, '').trim().replace(/\s/g, '-');

/** The parts of Hermes that a page can link to, next to the content. */
export const LINKED_VIEWS = { locations: 'Locations', balance: 'Balance', insights: 'Insights', maps: 'Map updates', server: 'Server' } as const;
export type LinkedView = keyof typeof LINKED_VIEWS;

export type DocsTarget = { kind: 'page'; slug: string; anchor: string } | { kind: 'content'; type: string; path: string } | { kind: 'view'; view: LinkedView } | { kind: 'anchor'; anchor: string } | { kind: 'website'; url: string };

export const pageLink = (slug: string, anchor = '') => `?view=docs&page=${slug}${anchor && `#${anchor}`}`;
/** Everybody can read these without an account. The server has the same list. */
export const PUBLIC_PAGES: ReadonlySet<string> = new Set(['grundlagen']);

const FILES = '/api/docs/files/';
export const isFileLink = (href: string) => href.startsWith(FILES);

export function fileSize(bytes: number) {
  const units = ['B', 'KB', 'MB', 'GB'];
  const unit = bytes > 0 ? Math.min(units.length - 1, Math.floor(Math.log2(bytes) / 10)) : 0;
  const value = bytes / 1024 ** unit;
  return `${value.toLocaleString('en', { maximumFractionDigits: value < 10 && unit > 0 ? 1 : 0, useGrouping: false })} ${units[unit]}`;
}

/** The server takes pieces up to this size. */
const FILE_PART = 4 * 1024 * 1024;

/** Sends a file of any size and returns the address to download it. */
export async function uploadFile(file: File, signal: AbortSignal, onProgress: (share: number) => void): Promise<string> {
  const { id } = await api<{ id: string }>('/api/docs/files', { method: 'POST', body: JSON.stringify({ name: file.name, size: file.size }), signal });
  for (let part = 0; part * FILE_PART < file.size; part++) {
    const data = file.slice(part * FILE_PART, (part + 1) * FILE_PART);
    await apiRaw(`${FILES}${id}/${part}`, { method: 'PUT', headers: { 'Content-Type': 'application/octet-stream' }, body: data, signal });
    onProgress(Math.min(1, (part + 1) * FILE_PART / file.size));
  }
  return (await api<{ url: string }>(`${FILES}${id}`, { method: 'POST', signal })).url;
}

/** Without a path it leads to the list of that type. */
export const contentLink = (type: string, path = '') => `?type=${encodeURIComponent(type)}${path && `&path=${encodeURIComponent(path)}`}`;
export const viewLink = (view: LinkedView) => `?view=${view}`;

/** Where a link in a page leads. */
export function docsTarget(href: string, origin: string): DocsTarget | null {
  if (href.startsWith('#')) return { kind: 'anchor', anchor: decode(href.slice(1)) };
  let url: URL;
  try {
    url = new URL(href, `${origin}/`);
  } catch {
    return null;
  }
  if (url.origin !== origin) return ['http:', 'https:', 'mailto:'].includes(url.protocol) ? { kind: 'website', url: url.href } : null;
  const page = url.searchParams.get('page'), type = url.searchParams.get('type'), path = url.searchParams.get('path');
  if (url.searchParams.get('view') === 'docs' && page) return { kind: 'page', slug: cleanSlug(page), anchor: decode(url.hash.slice(1)) };
  if (type) return { kind: 'content', type, path: path ?? '' };
  const view = url.searchParams.get('view') ?? '';
  if (Object.hasOwn(LINKED_VIEWS, view)) return { kind: 'view', view: view as LinkedView };
  return { kind: 'website', url: url.href };
}

function decode(text: string) {
  try {
    return decodeURIComponent(text);
  } catch {
    return text;
  }
}

const DRAFTS = 'hermes.docs.drafts';

function drafts(): Record<string, DocsDraft> {
  try {
    return JSON.parse(localStorage.getItem(DRAFTS) || '{}');
  } catch {
    return {};
  }
}

/** Unsaved text stays in this browser, so that nothing is lost by leaving the page. */
export const readDraft = (slug: string): DocsDraft | undefined => drafts()[slug];

export function writeDraft(slug: string, draft: DocsDraft | null) {
  const { [slug]: _, ...others } = drafts();
  try {
    localStorage.setItem(DRAFTS, JSON.stringify(draft ? { ...others, [slug]: draft } : others));
  } catch {
    // Without storage, the text is only kept while the editor is open.
  }
}
