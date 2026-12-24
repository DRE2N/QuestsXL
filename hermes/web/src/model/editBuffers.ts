import type { CheckMessage } from '../components/checks/CheckMessageCard';

/** An unpublished version on the server. There is one per file for the whole team. */
export type ServerDraft = { yaml: string; version: string; author: string; updatedAt: string; baseVersion?: string };
export type DraftSummary = { type: string; path: string; author: string; updatedAt: string; version: string; isNew: boolean; outdated: boolean };
export type ContentFile = {
  type: string; path: string; yaml: string; exists: boolean; version?: string;
  draft?: Partial<ServerDraft> & { exists: boolean };
};
/** The version of somebody else that saving or publishing would replace. */
export type Conflict = { kind: 'draft' | 'published'; yaml: string; version: string; author?: string; updatedAt?: string };
export type UsedBy = { source: string; path: string };

export type EditBuffer = {
  type: string;
  path: string;
  /** What the editor shows. */
  yaml: string;
  /** What is published, empty for a new file. */
  baseYaml: string;
  /** The published version this text started from. */
  baseVersion?: string;
  isNew: boolean;
  draft?: ServerDraft;
  check?: 'valid' | 'invalid';
  justPublished?: boolean;
  messages: CheckMessage[];
  usedBy: UsedBy[];
  lastTouched: number;
};

export type BufferState = 'clean' | 'unsaved' | 'draft' | 'invalid' | 'published';
export const STATE_LABELS: Record<BufferState, string> = {
  clean: 'No changes', unsaved: 'Unsaved changes', draft: 'Draft', invalid: 'Check failed', published: 'Published'
};
export const STATE_COLORS: Record<BufferState, string> = {
  clean: 'gray', unsaved: 'yellow', draft: 'orange', invalid: 'red', published: 'green'
};

export const bufferKey = (type: string, path: string) => `${type}:${path}`;

export function bufferFromFile(file: ContentFile): EditBuffer {
  const draft = file.draft?.exists && file.draft.yaml != null ? {
    yaml: file.draft.yaml,
    version: file.draft.version ?? '',
    author: file.draft.author ?? '',
    updatedAt: file.draft.updatedAt ?? '',
    baseVersion: file.draft.baseVersion
  } : undefined;
  return {
    type: file.type,
    path: file.path,
    yaml: draft?.yaml ?? file.yaml,
    baseYaml: file.yaml,
    baseVersion: draft?.baseVersion ?? file.version,
    isNew: !file.exists,
    draft,
    messages: [],
    usedBy: [],
    lastTouched: Date.now()
  };
}

export function newBuffer(type: string, path: string, yaml: string): EditBuffer {
  return { type, path, yaml, baseYaml: '', baseVersion: '', isNew: true, messages: [], usedBy: [], lastTouched: Date.now() };
}

/** Differs from what is published, so it can be published. */
export const isChanged = (buffer: EditBuffer) => buffer.isNew || buffer.yaml !== buffer.baseYaml;

/** Would be lost by closing the page. */
export const isUnsaved = (buffer: EditBuffer) => buffer.draft ? buffer.yaml !== buffer.draft.yaml : isChanged(buffer);

export function bufferState(buffer: EditBuffer): BufferState {
  if (buffer.check === 'invalid') return 'invalid';
  if (isUnsaved(buffer)) return 'unsaved';
  if (buffer.draft) return 'draft';
  return buffer.justPublished ? 'published' : 'clean';
}

export function editBuffer(buffer: EditBuffer, yaml: string): EditBuffer {
  if (yaml === buffer.yaml) return buffer;
  return { ...buffer, yaml, check: undefined, justPublished: false, lastTouched: Date.now() };
}

export function savedBuffer(buffer: EditBuffer, yaml: string, version: string, author: string): EditBuffer {
  return { ...buffer, draft: { yaml, version, author, updatedAt: new Date().toISOString(), baseVersion: buffer.baseVersion } };
}

export function publishedBuffer(buffer: EditBuffer, yaml: string): EditBuffer {
  // Undefined versions skip the conflict check until the new one was read from the server.
  return { ...buffer, baseYaml: yaml, baseVersion: undefined, isNew: false, draft: undefined, check: undefined, justPublished: true };
}

/** What the server needs to notice that somebody else changed the file. */
export const versionsOf = (buffer: EditBuffer) => ({
  baseVersion: buffer.baseVersion,
  draftVersion: buffer.draft?.version ?? ''
});

/** Keeps the own text although somebody else changed the file. */
export function keepMine(buffer: EditBuffer, conflict: Conflict): EditBuffer {
  if (conflict.kind === 'published') return { ...buffer, baseYaml: conflict.yaml, baseVersion: conflict.version, isNew: conflict.version === '' };
  return { ...buffer, draft: { yaml: conflict.yaml, version: conflict.version, author: conflict.author ?? '', updatedAt: conflict.updatedAt ?? '', baseVersion: buffer.baseVersion } };
}

export function takeTheirs(buffer: EditBuffer, conflict: Conflict): EditBuffer {
  return { ...keepMine(buffer, conflict), yaml: conflict.yaml, check: undefined, messages: [] };
}

export function timeAgo(iso: string, now = Date.now()) {
  const minutes = Math.round((now - Date.parse(iso)) / 60000);
  if (!Number.isFinite(minutes)) return '';
  if (minutes < 1) return 'just now';
  if (minutes < 60) return `${minutes} min ago`;
  if (minutes < 60 * 24) return `${Math.round(minutes / 60)} h ago`;
  const days = Math.round(minutes / 60 / 24);
  return days === 1 ? 'yesterday' : `${days} days ago`;
}
