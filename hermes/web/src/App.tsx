import { InGameProvider } from './components/ingame/InGame';
import { useEffect, useMemo, useRef, useState } from 'react';
import {
  ActionIcon,
  AppShell,
  Badge,
  Box,
  Button,
  Checkbox,
  Code,
  Collapse,
  Divider,
  Group,
  Loader,
  MantineProvider,
  Modal,
  Paper,
  PasswordInput,
  Select,
  Stack,
  Text,
  TextInput,
  Tooltip
} from '@mantine/core';
import {
  IconArrowBackUp,
  IconArrowForwardUp,
  IconKeyboard,
  IconPlus,
  IconReload,
  IconSearch,
  IconUsers
} from '@tabler/icons-react';
import { theme } from './theme';
import { api } from './api/client';
import type { AssetCatalog, Catalog, ContentItem, ContentType, QxlDocument, Selection, WebUser } from './api/types';
import { normalizeCatalog, typeOptions } from './catalog/normalizeCatalog';
import { readRouteFromUrl, writeRouteToUrl } from './routing/urlState';
import {
  cloneDoc,
  deleteEntry,
  duplicateEntry,
  findEntry,
  findEntryParent,
  moveEntry,
  parseQxlDocument,
  selectionExists,
  serializeQxlDocument,
  walkEntries
} from './model/qxlDocument';
import { LoginScreen } from './components/auth/LoginScreen';
import { CheckMessageCard, type CheckMessage } from './components/checks/CheckMessageCard';
import { Dashboard } from './components/dashboard/Dashboard';
import { ContentList, type FileMark } from './components/layout/ContentList';
import { EditPanel } from './components/qxl/EditPanel';
import { issuesByStep, stepAtPath } from './model/steps';
import { ConnectionList, ProblemList, SidePanel, type PanelTab } from './components/qxl/SidePanel';
import { GRAPH_TYPES } from './components/workspaces';
import { ServerControlPage } from './components/server/ServerControlPage';
import { NamedLocationsWorkspace } from './components/locations/NamedLocationsWorkspace';
import { BalanceWorkspace } from './components/balance/BalanceWorkspace';
import { ReviewQueueModal, type ReviewQueue } from './components/review/ReviewQueueModal';
import { VisualWorkspace } from './components/qxl/VisualWorkspace';
import { TimedDefenseWizard } from './components/events/TimedDefenseWizard';
import { patchYaml } from './model/yamlPatch';
import {
  STATE_COLORS,
  STATE_LABELS,
  bufferFromFile,
  bufferKey,
  bufferState,
  editBuffer,
  isChanged,
  isUnsaved,
  keepMine,
  newBuffer,
  publishedBuffer,
  savedBuffer,
  takeTheirs,
  timeAgo,
  versionsOf,
  type Conflict,
  type ContentFile,
  type DraftSummary,
  type EditBuffer,
  type UsedBy
} from './model/editBuffers';
import { ConflictModal, type OpenConflict } from './components/drafts/ConflictModal';
import { DiscardModal } from './components/drafts/DiscardModal';
import { PublishModal } from './components/drafts/PublishModal';
import { ShortcutHelp, useShortcuts } from './components/layout/shortcuts';
import { Toasts, useToasts } from './components/layout/Toasts';
import { createNames } from './model/describe';
import { starterYaml } from './model/starters';
import { copiedStep, copyStep, pasteStep } from './model/stepClipboard';
import { useHistory } from './model/useHistory';

const EMPTY_ASSETS: AssetCatalog = { quests: [], events: [], items: [], blocks: [], mobs: [], dialogues: [], hecateClasses: [], hecateTraitlines: [], spellbookSpells: [], spellbookTraits: [], spellbookEffects: [], entityTypes: [], worlds: [], namedLocations: [], materials: [], attributes: [] };

type GitDirtyFile = { path: string; livePath?: string; deleted?: boolean; updatedAt?: string };
type GitStatus = {
  enabled: boolean;
  configured: boolean;
  repoUrl: string;
  branch: string;
  authorName: string;
  authorEmail: string;
  clonePath: string;
  dirtyFiles: GitDirtyFile[];
  lastPushAt?: string;
  lastCommit?: string;
  lastPullAt?: string;
  lastPullCommit?: string;
  lastError?: string;
  errors?: CheckMessage[];
  warnings?: CheckMessage[];
};
type ValidationResponse = { valid: boolean; errors: CheckMessage[]; warnings?: CheckMessage[]; usedBy?: UsedBy[] };
/** Content that the server compiles as a whole, so that a check finds broken references and logic mistakes. */
const COMPILED_TYPES = ['quests', 'events', 'interactions', 'macros', 'dialogues', 'respawns', 'explorables', 'explorationSets', 'globalObjectives', 'periodicQuests', 'worldPoints'];
type BatchPublishFileResult = { type: string; path: string; success: boolean; errors: CheckMessage[]; conflict?: Conflict };
type BatchPublishResult = {
  success: boolean;
  files: BatchPublishFileResult[];
  reloads: Array<{ plugin: string; success: boolean; errors: CheckMessage[] }>;
  errors: CheckMessage[];
};

const normalizedPath = (value: string) => value.replace(/\\/g, '/').replace(/^\.\//, '').replace(/^\/+|\/+$/g, '').toLowerCase();

const messagesForFile = (messages: CheckMessage[], type: string, path: string) => {
  if (!path) return [];
  const relativePath = normalizedPath(path);
  const typedPath = normalizedPath(`${type}/${path}`);
  return messages.filter((message) => {
    if (message.relatedTo && normalizedPath(message.relatedTo) === typedPath) return true;
    const source = normalizedPath(message.source || (message.location || '').split(/\s+-\s+/, 1)[0]);
    if (!source) return false;
    return source === relativePath || source === typedPath || source.endsWith(`/${typedPath}`);
  });
};

const scopedMessages = (messages: CheckMessage[], type: string, path: string) => messages.map((message) => ({
  ...message,
  source: message.source || `${type}/${path}`,
  location: message.location && message.location !== 'draft' ? message.location : path
}));

export default function App() {
  const initialRoute = useMemo(readRouteFromUrl, []);
  const [me, setMe] = useState<WebUser | null>(null);
  const [authError, setAuthError] = useState('');
  const [types, setTypes] = useState<ContentType[]>([]);
  const [items, setItems] = useState<ContentItem[]>([]);
  const [catalog, setCatalog] = useState<Catalog>({ actions: [], conditions: [], objectives: [] });
  const [assets, setAssets] = useState<AssetCatalog>(EMPTY_ASSETS);
  const [selectedType, setSelectedType] = useState(initialRoute.type || 'quests');
  const [selectedPath, setSelectedPath] = useState(initialRoute.path || '');
  const [buffers, setBuffers] = useState<Record<string, EditBuffer>>({});
  const [search, setSearch] = useState('');
  const [drafts, setDrafts] = useState<DraftSummary[]>([]);
  const [conflict, setConflict] = useState<OpenConflict | null>(null);
  const [discardTarget, setDiscardTarget] = useState<EditBuffer | null>(null);
  const [saving, setSaving] = useState(false);
  const { toasts, show: showToast, close: closeToast } = useToasts();
  const [messages, setMessages] = useState<CheckMessage[]>([]);
  const [sourceJump, setSourceJump] = useState<{ line: number; column?: number }>();
  const [newOpen, setNewOpen] = useState(false);
  const [users, setUsers] = useState<WebUser[]>([]);
  const [chosen, setSelection] = useState<Selection>({ kind: 'root' });
  const [asideTab, setAsideTab] = useState<PanelTab>('edit');
  const [shortcutsOpen, setShortcutsOpen] = useState(false);
  const history = useHistory();
  const [moveTarget, setMoveTarget] = useState<ContentItem | null>(null);
  const [movePath, setMovePath] = useState('');
  const [deleteTarget, setDeleteTarget] = useState<ContentItem | null>(null);
  const [dashboardOpen, setDashboardOpen] = useState(!initialRoute.view && !initialRoute.type && !initialRoute.path);
  const [serverOpen, setServerOpen] = useState(initialRoute.view === 'server');
  const [locationsOpen, setLocationsOpen] = useState(initialRoute.view === 'locations');
  const [balanceOpen, setBalanceOpen] = useState(initialRoute.view === 'balance');
  // True from the moment a file or content type is requested until its data is on screen.
  const [contentLoading, setContentLoading] = useState(Boolean(initialRoute.type || initialRoute.path));
  const [mobilePane, setMobilePane] = useState<'files' | 'editor' | 'inspector'>('editor');
  const [gitOpen, setGitOpen] = useState(false);
  const [usersOpen, setUsersOpen] = useState(false);
  const [publishOpen, setPublishOpen] = useState(false);
  const [publishing, setPublishing] = useState(false);
  const [reviewOpen, setReviewOpen] = useState(false);
  const [reviewQueue, setReviewQueue] = useState<ReviewQueue | null>(null);
  const [gitStatus, setGitStatus] = useState<GitStatus | null>(null);
  const contentNavigation = useRef(0);
  const daedalusUploadInput = useRef<HTMLInputElement | null>(null);
  const view = serverOpen ? 'server' : locationsOpen ? 'locations' : balanceOpen ? 'balance' : dashboardOpen ? 'dashboard' : 'content';
  const canEdit = me?.role === 'EDITOR' || me?.role === 'ADMIN';
  const isAuthor = me?.role === 'AUTHOR';
  const canAuthorType = isAuthor && Boolean(reviewQueue?.settings.types.includes(selectedType));
  const pendingReviews = canEdit ? (reviewQueue?.submissions.filter((entry) => entry.status === 'PENDING').length || 0) : 0;
  useEffect(() => {
    if (!me || !(canEdit || isAuthor)) return;
    void api<ReviewQueue>('/api/review').then(setReviewQueue).catch(() => undefined);
  }, [me?.playerId, me?.role]);
  const canManageFiles = canEdit && Boolean(types.find((type) => type.id === selectedType)?.directory);
  const currentBuffer = selectedPath ? buffers[bufferKey(selectedType, selectedPath)] : undefined;
  const yaml = currentBuffer?.yaml ?? '';
  const changedBuffers = useMemo(() => Object.values(buffers).filter(isChanged), [buffers]);
  const unsavedBuffers = useMemo(() => Object.values(buffers).filter(isUnsaved), [buffers]);
  const listedItems = useMemo(() => {
    // New files exist only as drafts or in this browser until they are published.
    const known = new Set(items.map((item) => item.path));
    const added = [
      ...drafts.filter((draft) => draft.type === selectedType && draft.isNew),
      ...Object.values(buffers).filter((buffer) => buffer.type === selectedType && buffer.isNew)
    ].filter((file) => !known.has(file.path) && known.add(file.path));
    return [...added.map((file) => ({ type: selectedType, path: file.path, id: eventIdFromPath(file.path.split('#').at(-1) ?? file.path), isNew: true })), ...items] as ContentItem[];
  }, [items, drafts, buffers, selectedType]);
  const fileMarks = useMemo(() => {
    const marks = new Map<string, FileMark>();
    drafts.filter((draft) => draft.type === selectedType).forEach((draft) => marks.set(draft.path, { state: 'draft', author: draft.author, isNew: draft.isNew }));
    Object.values(buffers).filter((buffer) => buffer.type === selectedType).forEach((buffer) => {
      const state = bufferState(buffer);
      if (isUnsaved(buffer) || state === 'invalid') marks.set(buffer.path, { state: isUnsaved(buffer) ? 'unsaved' : 'invalid', isNew: buffer.isNew });
      else if (!buffer.draft) marks.delete(buffer.path);
    });
    return marks;
  }, [drafts, buffers, selectedType]);
  const teammateDraft = drafts.find((draft) => currentBuffer && draft.type === currentBuffer.type && draft.path === currentBuffer.path
    && draft.version !== currentBuffer.draft?.version);
  const changedCount = changedBuffers.length;
  const currentMessages = useMemo(
    () => messagesForFile(messages, selectedType, selectedPath),
    [messages, selectedPath, selectedType]
  );

  const refreshDrafts = async () => {
    try {
      const loaded = await api<DraftSummary[]>('/api/drafts');
      setDrafts(loaded);
      return loaded;
    } catch {
      return drafts;
    }
  };

  const readBuffer = async (type: string, path: string) =>
    bufferFromFile(await api<ContentFile>(`/api/content/${type}/read?path=${encodeURIComponent(path)}`));

  const putBuffer = (buffer: EditBuffer) => setBuffers((current) => ({ ...current, [bufferKey(buffer.type, buffer.path)]: buffer }));

  useEffect(() => {
    if (!me) return;
    const refresh = () => { if (document.visibilityState === 'visible') void refreshDrafts(); };
    refresh();
    const timer = window.setInterval(refresh, 30000);
    window.addEventListener('focus', refresh);
    return () => {
      window.clearInterval(timer);
      window.removeEventListener('focus', refresh);
    };
  }, [me?.playerId]);

  useEffect(() => {
    if (unsavedBuffers.length === 0) return;
    const warn = (event: BeforeUnloadEvent) => event.preventDefault();
    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [unsavedBuffers.length === 0]);

  const loadSession = async () => {
    try {
      const user = await api<WebUser>('/api/me');
      setMe(user);
      setAuthError('');
    } catch (error) {
      setMe(null);
      setAuthError(error instanceof Error ? error.message : 'Not authenticated');
      return;
    }
    const bootMessages: Array<{ title?: string; message: string; location?: string }> = [];
    try {
      setTypes(await api<ContentType[]>('/api/content/types'));
    } catch (error) {
      bootMessages.push({ title: 'Content types unavailable', message: error instanceof Error ? error.message : 'Could not load content types.' });
    }
    try {
      setCatalog(normalizeCatalog(await api<Catalog>('/api/catalog')));
    } catch (error) {
      bootMessages.push({ title: 'QXL catalog unavailable', message: error instanceof Error ? error.message : 'Could not load QXL component metadata.' });
    }
    try {
      setAssets(await api<AssetCatalog>('/api/assets'));
    } catch (error) {
      setAssets(EMPTY_ASSETS);
      bootMessages.push({ title: 'Asset catalog unavailable', message: error instanceof Error ? error.message : 'Could not load designer picker assets.' });
    }
    if (bootMessages.length) {
      setMessages(bootMessages);
    }
  };

  const refreshTypes = async () => {
    try {
      setTypes(await api<ContentType[]>('/api/content/types'));
    } catch {
      // Keep the known types; this only refreshes the numbers in the overview.
    }
  };

  const loadGitStatus = async () => {
    try {
      const loaded = await api<GitStatus>('/api/git/status');
      setGitStatus(loaded);
      return loaded;
    } catch {
      return null;
    }
  };

  const refreshItems = async (type = selectedType) => {
    if (!me) return [];
    const loaded = type === 'daedalusModels' ? await api<ContentItem[]>('/api/files/daedalusModels') : await api<ContentItem[]>(`/api/content/${type}`);
    setItems(loaded);
    return loaded;
  };

  const updateCurrentYaml = (next: string) => {
    if (selectedPath && selectedType !== 'daedalusModels') updateSecondaryContent(selectedType, selectedPath, next);
  };

  const loadSecondaryContent = async (type: string, path: string) => {
    const key = bufferKey(type, path);
    const buffer = buffers[key] ?? await readBuffer(type, path);
    setBuffers((current) => current[key] ? current : { ...current, [key]: buffer });
    return buffer;
  };

  const updateSecondaryContent = (type: string, path: string, next: string) => {
    const key = bufferKey(type, path);
    // No buffer yet means the file is still loading; editing now would replace it with an empty document.
    if (buffers[key]) history.record(key, buffers[key].yaml, next);
    setBuffers((current) => current[key] ? { ...current, [key]: editBuffer(current[key], next) } : current);
  };

  const loadItems = async (type = selectedType) => {
    if (!me) return;
    const request = ++contentNavigation.current;
    setContentLoading(true);
    try {
      await loadItemsFor(request, type);
    } finally {
      if (request === contentNavigation.current) setContentLoading(false);
    }
  };

  const loadItemsFor = async (request: number, type: string) => {
    const loaded = type === 'daedalusModels' ? await api<ContentItem[]>('/api/files/daedalusModels') : await api<ContentItem[]>(`/api/content/${type}`);
    if (request !== contentNavigation.current) return;
    setItems(loaded);
    const route = readRouteFromUrl();
    const preferredPath = route.type === type ? route.path || selectedPath : selectedPath;
    const fallbackPath = loaded[0]?.path || '';
    const nextPath = preferredPath && (loaded.some((item) => item.path === preferredPath) || buffers[bufferKey(type, preferredPath)]
      || (await refreshDrafts()).some((draft) => draft.type === type && draft.path === preferredPath)) ? preferredPath : fallbackPath;
    if (nextPath) {
      try {
        await openItem(type, nextPath, true, !route.path && !selectedPath, request);
      } catch (error) {
        if (request !== contentNavigation.current) return;
        if (fallbackPath && fallbackPath !== nextPath) await openItem(type, fallbackPath, true, !route.path, request);
        else throw error;
      }
    } else {
      if (request !== contentNavigation.current) return;
      setSelectedPath('');
      writeRouteToUrl(type, '', true);
    }
  };

  const openItem = async (type: string, path: string, replaceUrl = false, skipUrl = false, navigationRequest?: number) => {
    const request = navigationRequest ?? ++contentNavigation.current;
    if (request !== contentNavigation.current) return;
    setSourceJump(undefined);
    if (type === 'daedalusModels') {
      setSelectedType(type);
      setSelectedPath(path);
      setMessages([]);
      setSelection({ kind: 'root' });
      if (!skipUrl) {
        writeRouteToUrl(type, path, replaceUrl);
      }
      return;
    }
    const show = (buffer: EditBuffer) => {
      setSelectedType(type);
      setSelectedPath(path);
      setMessages(buffer.messages);
      setSelection({ kind: 'root' });
      if (!skipUrl) writeRouteToUrl(type, path, replaceUrl);
    };
    const existing = buffers[bufferKey(type, path)];
    if (existing && isUnsaved(existing)) {
      show(existing);
      return;
    }
    setContentLoading(true);
    let loaded: EditBuffer;
    try {
      loaded = await readBuffer(type, path);
    } finally {
      if (request === contentNavigation.current) setContentLoading(false);
    }
    if (request !== contentNavigation.current) return;
    // Keep what is known about a file that is still the same.
    const buffer = existing?.yaml === loaded.yaml ? { ...loaded, check: existing.check, messages: existing.messages, usedBy: existing.usedBy } : loaded;
    putBuffer(buffer);
    show(buffer);
  };

  useEffect(() => { loadSession(); }, []);
  const countsPending = types.some((type) => type.directory && type.count == null);
  useEffect(() => {
    if (!me || view !== 'dashboard' || !countsPending) return;
    // Right after a server start the first count is still running.
    const timer = window.setTimeout(() => void refreshTypes(), 1500);
    return () => window.clearTimeout(timer);
  }, [me, view, types]);
  useEffect(() => {
    if (!me) return;
    loadGitStatus().catch(console.error);
    if (view === 'content') {
      loadItems(selectedType).catch(console.error);
    } else {
      // Drop responses for a file that was still loading when its view was left.
      ++contentNavigation.current;
      setContentLoading(false);
    }
  }, [me, selectedType, dashboardOpen, serverOpen, locationsOpen, balanceOpen]);
  useEffect(() => {
    if (!me) return;
    const onPopState = () => {
      const route = readRouteFromUrl();
      if (!route.type && !route.path) {
        setServerOpen(route.view === 'server');
        setLocationsOpen(route.view === 'locations');
        setBalanceOpen(route.view === 'balance');
        setDashboardOpen(!route.view);
        setSelectedPath('');
        setSelection({ kind: 'root' });
        return;
      }
      const nextType = route.type || 'quests';
      setServerOpen(false);
      setLocationsOpen(false);
      setBalanceOpen(false);
      setDashboardOpen(false);
      if (nextType !== selectedType) {
        setItems([]);
      }
      setContentLoading(true);
      setSelectedType(nextType);
      setSelectedPath(route.path || '');
      setSelection({ kind: 'root' });
      if (nextType === selectedType && view === 'content') {
        loadItems(nextType).catch(console.error);
      }
    };
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, [me, view, selectedType, selectedPath]);

  const doc = useMemo(() => parseQxlDocument(yaml, selectedType, catalog), [yaml, selectedType, catalog]);
  // An undo or an edit of the YAML can remove what was selected.
  const selection = useMemo(() => selectionExists(doc, chosen) ? chosen : { kind: 'root' } as const, [doc, chosen]);
  const filteredItems = listedItems.filter((item) => `${item.id} ${item.path}`.toLowerCase().includes(search.toLowerCase()));
  const editableVisual = GRAPH_TYPES.includes(selectedType) && !doc.parseError;
  const structuredContent = !GRAPH_TYPES.includes(selectedType);
  const selectedItem = listedItems.find((item) => item.path === selectedPath);
  const isDaedalus = selectedType === 'daedalusModels';
  const baseYaml = currentBuffer?.baseYaml ?? yaml;

  const commitDoc = (next: QxlDocument, nextSelection = selection) => {
    updateCurrentYaml(patchYaml(yaml, serializeQxlDocument(doc, catalog), serializeQxlDocument(next, catalog)));
    setSelection(nextSelection);
  };

  const mutateDoc = (mutator: (draft: QxlDocument) => Selection | void) => {
    const draft = cloneDoc(doc);
    const nextSelection = mutator(draft) || selection;
    commitDoc(draft, nextSelection);
  };

  const contentId = eventIdFromPath(selectedPath);
  const names = useMemo(() => createNames(assets, contentId), [assets, contentId]);
  const issues = useMemo(() => issuesByStep(doc, currentMessages), [doc, currentMessages]);
  const historyKey = bufferKey(selectedType, selectedPath);

  const travel = (direction: 'undo' | 'redo') => {
    if (!currentBuffer || !canEdit) return;
    const version = history[direction](historyKey, currentBuffer.yaml);
    if (version !== undefined) putBuffer(editBuffer(currentBuffer, version));
  };

  /** Changes the selected step and leaves its neighbour selected when it is gone. */
  const withSelectedStep = (action: (draft: QxlDocument, id: string) => Selection | void) => {
    if (!canEdit || !editableVisual || selection.kind !== 'entry') return;
    const { id } = selection;
    history.separate(historyKey);
    mutateDoc((draft) => action(draft, id));
  };

  const deleteStep = () => withSelectedStep((draft, id) => {
    const parent = findEntryParent(draft, id);
    const neighbour = parent?.entries[parent.index + 1] ?? parent?.entries[parent.index - 1];
    deleteEntry(draft, id);
    return neighbour ? { kind: 'entry', id: neighbour.id } : { kind: 'root' };
  });

  const copySelectedStep = () => {
    const entry = selection.kind === 'entry' ? findEntry(doc, selection.id)?.entry : undefined;
    if (!entry) return;
    copyStep(entry);
    showToast('Step copied. Ctrl+V pastes it, also in another file.');
  };

  const pasteCopiedStep = () => {
    const entry = copiedStep();
    if (!entry || !canEdit || !editableVisual) return;
    const draft = cloneDoc(doc);
    const pasted = pasteStep(draft, selection, entry, catalog);
    history.separate(historyKey);
    if (pasted) commitDoc(draft, pasted);
    else showToast(`Select a place that takes ${entry.category === 'objective' ? 'goals' : entry.category === 'condition' ? 'conditions' : 'steps'} first.`, 'error');
  };

  const openById = async (type: string, id: string) => {
    try {
      const files = await api<ContentItem[]>(`/api/content/${type}`);
      const file = files.find((item) => item.id.toLowerCase() === id.toLowerCase());
      if (file) await openItem(type, file.path);
      else showToast(`${id} has no file of its own in Hermes.`, 'error');
    } catch (error) {
      showToast(`Could not open ${id}: ${errorText(error)}`, 'error');
    }
  };

  const saveDraft = async (targets = unsavedBuffers) => {
    if (isDaedalus || !canEdit || saving) return;
    if (targets.length === 0) {
      showToast('Everything is saved already.');
      return;
    }
    setSaving(true);
    let saved = 0;
    try {
      for (const target of targets) {
        const result = await api<{ success: boolean; valid: boolean; errors: CheckMessage[]; version?: string; conflict?: Conflict }>(`/api/content/${target.type}/draft`, {
          method: 'POST',
          body: JSON.stringify({ path: target.path, yaml: target.yaml, ...versionsOf(target) })
        });
        if (result.conflict) {
          setConflict({ buffer: target, conflict: result.conflict, action: 'save' });
          break;
        }
        saved++;
        const checks = messagesForFile(scopedMessages(result.errors || [], target.type, target.path), target.type, target.path);
        const key = bufferKey(target.type, target.path);
        setBuffers((current) => {
          const buffer = savedBuffer(current[key] ?? target, target.yaml, result.version ?? '', me?.playerName ?? '');
          return { ...current, [key]: result.valid ? buffer : { ...buffer, check: 'invalid', messages: checks } };
        });
        if (!result.valid && target.type === selectedType && target.path === selectedPath) setMessages(checks);
      }
      if (saved > 0) showToast(saved === 1 ? 'Draft saved.' : `${saved} drafts saved.`);
    } catch (error) {
      showToast(`The draft could not be saved: ${errorText(error)}`, 'error');
    } finally {
      setSaving(false);
      void refreshDrafts();
    }
  };

  const openTeammateDraft = async () => {
    if (!currentBuffer) return;
    const fresh = await readBuffer(currentBuffer.type, currentBuffer.path);
    if (!isUnsaved(currentBuffer)) putBuffer(fresh);
    else if (fresh.draft) setConflict({ buffer: currentBuffer, conflict: { kind: 'draft', ...fresh.draft }, action: 'save' });
  };

  const discardChanges = async (buffer: EditBuffer) => {
    if (buffer.draft) {
      const result = await api<{ success: boolean; conflict?: Conflict }>(`/api/content/${buffer.type}/discard`, {
        method: 'POST',
        body: JSON.stringify({ path: buffer.path, draftVersion: buffer.draft.version })
      });
      if (result.conflict) {
        setDiscardTarget(null);
        setConflict({ buffer, conflict: result.conflict, action: 'save' });
        return;
      }
    }
    setDiscardTarget(null);
    void refreshDrafts();
    const selected = buffer.type === selectedType && buffer.path === selectedPath;
    if (buffer.isNew) {
      setBuffers((current) => {
        const next = { ...current };
        delete next[bufferKey(buffer.type, buffer.path)];
        return next;
      });
      if (selected && items[0]) await openItem(selectedType, items[0].path, true);
      else if (selected) setSelectedPath('');
    } else {
      putBuffer(await readBuffer(buffer.type, buffer.path));
      if (selected) {
        setMessages([]);
        setSelection({ kind: 'root' });
      }
    }
    showToast('Changes discarded.');
  };

  const solveConflict = async (mine: boolean) => {
    if (!conflict) return;
    const current = buffers[bufferKey(conflict.buffer.type, conflict.buffer.path)] ?? conflict.buffer;
    const solved = mine ? keepMine(current, conflict.conflict) : takeTheirs(current, conflict.conflict);
    putBuffer(solved);
    setConflict(null);
    if (!mine) {
      setSelection({ kind: 'root' });
      return;
    }
    if (conflict.action === 'save') await saveDraft([solved]);
    else await publishBuffers([solved]);
  };

  const goToCheck = async (message: CheckMessage) => {
    if (message.source && message.source !== `${selectedType}/${selectedPath}`) {
      const slash = message.source.indexOf('/');
      if (slash > 0) {
        const type = message.source.slice(0, slash);
        if (types.some((candidate) => candidate.id === type)) {
          const request = ++contentNavigation.current;
          await openItem(type, message.source.slice(slash + 1), false, false, request);
          if (request === contentNavigation.current && message.line) {
            setSourceJump({ line: message.line, column: message.column });
          }
          return;
        }
      }
    }
    const known = new Set<string>();
    walkEntries(doc, (entry) => known.add(entry.id));
    doc.stages.forEach((stage) => known.add(`stage:${stage.id}`));
    const step = message.path && editableVisual ? stepAtPath(message.path, known, selectedType) : null;
    if (step) {
      setSelection(step.startsWith('stage:') ? { kind: 'stage', id: step.slice('stage:'.length) } : { kind: 'entry', id: step });
      setAsideTab('edit');
      return;
    }
    if (message.line) setSourceJump({ line: message.line, column: message.column });
  };

  const validate = async () => {
    if (isDaedalus) {
      const result = await api<{ valid: boolean; errors: CheckMessage[] }>(`/api/files/daedalusModels/validate?path=${encodeURIComponent(selectedPath)}`, { method: 'POST', body: '' });
      const checks = result.errors?.length ? result.errors : [{ title: 'Validation passed', message: 'Daedalus model structure looks valid.', location: selectedPath }];
      setMessages(checks);
      return;
    }
    if (!selectedPath) return;
    try {
      const result = await checkFile(selectedType, selectedPath, yaml);
      if (!result) return;
      if (result.length === 0) showToast('No problems found.');
      else setAsideTab('problems');
    } catch (error) {
      showToast(`The check failed: ${errorText(error)}`, 'error');
    }
  };

  /** @return the problems, or null if the file was edited in the meantime */
  const checkFile = async (type: string, path: string, text: string) => {
    const result = await api<ValidationResponse>(`/api/content/${type}/validate`, { method: 'POST', body: JSON.stringify({ path, yaml: text }) });
    const key = bufferKey(type, path);
    if (latest.current.buffers[key]?.yaml !== text) return null;
    const checks = messagesForFile(scopedMessages([
      ...(result.errors || []),
      ...(result.warnings || []).map((warning) => ({ ...warning, severity: warning.severity ?? 'warning' as const }))
    ], type, path), type, path);
    const usedBy = (result.usedBy ?? []).filter((use, index, all) => use.source !== `${type}/${path}` && all.findIndex((other) => other.source === use.source) === index);
    setBuffers((current) => current[key]?.yaml !== text ? current
      : { ...current, [key]: { ...current[key], check: result.valid ? 'valid' : 'invalid', messages: checks, usedBy } });
    if (latest.current.selectedType === type && latest.current.selectedPath === path) setMessages(checks);
    return checks;
  };

  // Checks the open file shortly after every change.
  const latest = useRef({ buffers, selectedType, selectedPath });
  latest.current = { buffers, selectedType, selectedPath };
  useEffect(() => {
    if (view !== 'content' || !currentBuffer || currentBuffer.check || !COMPILED_TYPES.includes(selectedType)) return;
    const timer = window.setTimeout(() => void checkFile(selectedType, selectedPath, currentBuffer.yaml).catch(() => undefined), 700);
    return () => window.clearTimeout(timer);
  }, [view, currentBuffer?.yaml, currentBuffer?.check, selectedType, selectedPath]);

  const openPublish = () => {
    if (isDaedalus) {
      void reloadDaedalusModels();
      return;
    }
    if (changedBuffers.length === 0 && drafts.length === 0) {
      showToast('There are no changes to publish.');
      return;
    }
    setPublishOpen(true);
  };

  const submitForReview = async () => {
    if (!selectedPath) return;
    try {
      const result = await api<{ success: boolean; errors?: CheckMessage[] }>('/api/review/submit', {
        method: 'POST',
        body: JSON.stringify({ type: selectedType, path: selectedPath, yaml })
      });
      if (result.success) {
        setMessages([{ title: 'Submitted for review', message: 'The team will look at it. You can follow it under Submissions.', location: selectedPath }]);
        void api<ReviewQueue>('/api/review').then(setReviewQueue).catch(() => undefined);
      } else {
        setMessages(result.errors?.length ? result.errors : [{ title: 'Submission failed', message: 'Unknown error', location: selectedPath }]);
      }
    } catch (error) {
      setMessages([{ title: 'Submission failed', message: error instanceof Error ? error.message : String(error), location: selectedPath }]);
    }
    setAsideTab('problems');
  };

  const reloadDaedalusModels = async () => {
      try {
        const result = await api<{ success: boolean; errors?: CheckMessage[] }>('/api/files/daedalusModels/reload', { method: 'POST', body: '' });
        const checks = result.errors?.length ? result.errors : [{ title: 'Reload complete', message: 'Daedalus models were reloaded.', location: 'Daedalus' }];
        setMessages(checks);
        await refreshItems(selectedType);
        await loadGitStatus();
      } catch (error) {
        setMessages([{ title: 'Reload failed', message: error instanceof Error ? error.message : String(error), location: 'Daedalus' }]);
      }
      return;
  };

  const publishFiles = async (files: Array<{ type: string; path: string }>) => {
    const targets: EditBuffer[] = [];
    for (const file of files) targets.push(await loadSecondaryContent(file.type, file.path));
    await publishBuffers(targets);
  };

  /** @return whether all of them were published */
  const publishBuffers = async (targets: EditBuffer[]): Promise<boolean> => {
    setPublishing(true);
    try {
      const result = await api<BatchPublishResult>('/api/content/batch/publish', {
        method: 'POST',
        body: JSON.stringify({ items: targets.map((target) => ({ type: target.type, path: target.path, yaml: target.yaml, ...versionsOf(target) })) })
      });
      const byKey = new Map((result.files || []).map((file) => [bufferKey(file.type, file.path), file]));
      const updated: Record<string, EditBuffer> = {};
      let published = 0;
      let refused: OpenConflict | null = null;
      for (const target of targets) {
        const key = bufferKey(target.type, target.path);
        const file = byKey.get(key);
        if (!file) continue;
        const checks = messagesForFile(scopedMessages(file.errors || [], target.type, target.path), target.type, target.path);
        if (file.success) {
          published++;
          // The server may normalize what it writes, so take its version.
          const fresh = await readBuffer(target.type, target.path).catch(() => null);
          updated[key] = { ...(fresh && !fresh.draft ? { ...fresh, justPublished: true } : publishedBuffer(target, target.yaml)), messages: checks };
        } else if (file.conflict) {
          refused ??= { buffer: target, conflict: file.conflict, action: 'publish' };
        } else {
          updated[key] = { ...target, check: 'invalid', messages: checks };
        }
      }
      setBuffers((current) => {
        const next = { ...current };
        for (const [key, buffer] of Object.entries(updated)) {
          const target = targets.find((candidate) => bufferKey(candidate.type, candidate.path) === key)!;
          const typed = current[key]?.yaml;
          // Something typed while publishing stays an unsaved change.
          next[key] = typed != null && typed !== target.yaml ? editBuffer(buffer, typed) : buffer;
        }
        return next;
      });
      const selected = updated[bufferKey(selectedType, selectedPath)];
      const reloadProblems = result.reloads?.flatMap((reload) => reload.errors || []) ?? [];
      if (selected) setMessages(selected.messages);
      if (published > 0) showToast(`${published} file${published === 1 ? '' : 's'} published.`);
      const failed = targets.length - published - (refused ? 1 : 0);
      if (failed > 0) {
        const first = targets.find((target) => updated[bufferKey(target.type, target.path)]?.check === 'invalid');
        showToast(`${failed} file${failed === 1 ? ' was' : 's were'} not published${first ? `: ${first.path} has errors` : ''}.`, 'error');
        if (selected?.check === 'invalid') setAsideTab('problems');
      }
      if (reloadProblems.length > 0) showToast(`The server reported a problem while loading: ${reloadProblems[0].message || reloadProblems[0].title}`, 'error');
      setPublishOpen(false);
      setConflict(refused);
      void refreshDrafts();
      await loadGitStatus();
      await refreshItems(selectedType);
      return published === targets.length;
    } catch (error) {
      showToast(`Publishing failed: ${errorText(error)}`, 'error');
      return false;
    } finally {
      setPublishing(false);
    }
  };

  const beginMove = (item: ContentItem) => {
    setMoveTarget(item);
    setMovePath(item.path);
  };

  const moveContent = async () => {
    if (!moveTarget || !movePath.trim()) return;
    const result = await api<{ success: boolean; path?: string; errors?: CheckMessage[] }>(isDaedalus ? '/api/files/daedalusModels/move' : `/api/content/${selectedType}/move`, {
      method: 'POST',
      body: JSON.stringify({ path: moveTarget.path, nextPath: movePath.trim() })
    });
    setMessages(result.errors || []);
    if (!result.success) return;
    await loadGitStatus();
    const nextPath = result.path || movePath.trim();
    if (!isDaedalus) {
      setBuffers((current) => {
        const previousKey = bufferKey(selectedType, moveTarget.path);
        const nextKey = bufferKey(selectedType, nextPath);
        const existing = current[previousKey];
        if (!existing) return current;
        const next = { ...current };
        delete next[previousKey];
        next[nextKey] = { ...existing, path: nextPath, check: undefined };
        return next;
      });
    }
    setMoveTarget(null);
    setMovePath('');
    await refreshItems(selectedType);
    await openItem(selectedType, nextPath);
  };

  const deleteContent = async () => {
    if (!deleteTarget) return;
    const removedPath = deleteTarget.path;
    const result = await api<{ success: boolean; errors?: CheckMessage[] }>(isDaedalus ? '/api/files/daedalusModels/delete' : `/api/content/${selectedType}/delete`, {
      method: 'POST',
      body: JSON.stringify({ path: removedPath })
    });
    setMessages(result.errors || []);
    if (!result.success) return;
    await loadGitStatus();
    setDeleteTarget(null);
    if (!isDaedalus) {
      setBuffers((current) => {
        const next = { ...current };
        delete next[bufferKey(selectedType, removedPath)];
        return next;
      });
    }
    const loaded = await refreshItems(selectedType);
    if (selectedPath === removedPath) {
      const nextPath = loaded[0]?.path || '';
      if (nextPath) {
        await openItem(selectedType, nextPath, true);
      } else {
        setSelectedPath('');
        setSelection({ kind: 'root' });
        writeRouteToUrl(selectedType, '', true);
      }
    }
  };

  const askDiscard = async (file: { type: string; path: string }) => {
    const buffer = await loadSecondaryContent(file.type, file.path);
    if (isChanged(buffer) || buffer.draft) setDiscardTarget(buffer);
  };

  const uploadDaedalusModel = async (file: File | null) => {
    if (!file) return;
    const targetPath = file.name.toLowerCase().endsWith('.bbmodel') ? file.name : `${file.name}.bbmodel`;
    try {
      const result = await api<{ success?: boolean; valid?: boolean; errors?: CheckMessage[]; path?: string }>(`/api/files/daedalusModels/upload?path=${encodeURIComponent(targetPath)}&overwrite=false`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/octet-stream' },
        body: await file.arrayBuffer()
      });
      const checks = result.errors?.length
        ? result.errors
        : [{ title: 'Upload complete', message: `${result.path || targetPath} was uploaded and Daedalus was reloaded.`, location: result.path || targetPath }];
      setMessages(checks);
      await loadGitStatus();
      const loaded = await refreshItems('daedalusModels');
      const nextPath = result.path || targetPath;
      if (loaded.some((item) => item.path === nextPath)) {
        await openItem('daedalusModels', nextPath);
      }
    } catch (error) {
      setMessages([{ title: 'Upload failed', message: error instanceof Error ? error.message : String(error), location: targetPath }]);
    } finally {
      if (daedalusUploadInput.current) {
        daedalusUploadInput.current.value = '';
      }
    }
  };

  const loadUsers = async () => {
    if (me?.role !== 'ADMIN') return;
    setUsers(await api<WebUser[]>('/api/users'));
  };

  const setUserRole = async (playerId: string, role: WebUser['role']) => {
    await api<WebUser>('/api/users/role', { method: 'POST', body: JSON.stringify({ playerId, role }) });
    await loadUsers();
  };

  const openContentType = async (type: string) => {
    const reload = view === 'content' && type === selectedType;
    ++contentNavigation.current;
    setContentLoading(true);
    setItems([]);
    setServerOpen(false);
    setLocationsOpen(false);
    setBalanceOpen(false);
    setDashboardOpen(false);
    setSelectedPath('');
    setSelectedType(type);
    setSelection({ kind: 'root' });
    writeRouteToUrl(type, '', false);
    // The picker catalog takes about a second, so it refreshes alongside. On failure the last one stays in use.
    void api<AssetCatalog>('/api/assets').then(setAssets).catch(() => undefined);
    // Otherwise the effect on view and type loads the files.
    if (reload) await loadItems(type);
  };

  const openDashboard = () => {
    void refreshTypes();
    setServerOpen(false);
    setLocationsOpen(false);
    setBalanceOpen(false);
    setDashboardOpen(true);
    setSelectedPath('');
    setSelection({ kind: 'root' });
    writeRouteToUrl('', '', false);
  };

  const openServer = () => {
    setServerOpen(true);
    setLocationsOpen(false);
    setBalanceOpen(false);
    setDashboardOpen(false);
    setSelectedPath('');
    setSelection({ kind: 'root' });
    writeRouteToUrl('', '', false, 'server');
  };

  const openLocations = () => {
    setServerOpen(false);
    setLocationsOpen(true);
    setBalanceOpen(false);
    setDashboardOpen(false);
    setSelectedPath('');
    setSelection({ kind: 'root' });
    writeRouteToUrl('', '', false, 'locations');
  };

  const openBalance = () => {
    setServerOpen(false);
    setLocationsOpen(false);
    setBalanceOpen(true);
    setDashboardOpen(false);
    setSelectedPath('');
    setSelection({ kind: 'root' });
    writeRouteToUrl('', '', false, 'balance');
  };

  useShortcuts({
    'mod+s': () => void saveDraft(),
    'mod+enter': canEdit ? openPublish : undefined,
    'mod+z': () => travel('undo'),
    'mod+shift+z': () => travel('redo'),
    'mod+y': () => travel('redo'),
    'mod+c': selection.kind === 'entry' && editableVisual ? copySelectedStep : undefined,
    'mod+v': editableVisual && canEdit && copiedStep() ? pasteCopiedStep : undefined,
    'mod+d': selection.kind === 'entry' && editableVisual ? () => withSelectedStep(duplicateEntry) : undefined,
    delete: selection.kind === 'entry' && editableVisual ? deleteStep : undefined,
    'alt+arrowup': editableVisual ? () => withSelectedStep((draft, id) => moveEntry(draft, id, -1)) : undefined,
    'alt+arrowdown': editableVisual ? () => withSelectedStep((draft, id) => moveEntry(draft, id, 1)) : undefined,
    escape: editableVisual ? () => setSelection({ kind: 'root' }) : undefined,
    '?': () => setShortcutsOpen(true)
  }, view === 'content' && Boolean(me));

  if (!me) return <LoginScreen onLogin={loadSession} error={authError} serverPanel={<ServerControlPage compact />} />;
  const showGitButton = me.role === 'ADMIN' || Boolean(gitStatus?.enabled);

  return (
    <MantineProvider theme={theme} forceColorScheme="dark">
      <InGameProvider active={canEdit || isAuthor} canTeleport={canEdit} origin={view === 'content' && editableVisual ? doc.metadata.startLocation : undefined} notify={showToast}>
      <AppShell
        header={{ height: { base: view === 'content' ? 100 : 54, md: 54 } }}
        navbar={view === 'content' ? { width: 280, breakpoint: 'md', collapsed: { mobile: mobilePane !== 'files' } } : undefined}
        aside={view === 'content' && !structuredContent ? { width: 420, breakpoint: 'md', collapsed: { mobile: mobilePane !== 'inspector' } } : undefined}
        padding={0}
      >
        <AppShell.Header className="topbar">
          <Group h="100%" px="md" gap={0} justify="space-between">
            <Group gap="md" h={53} wrap="nowrap">
              <button type="button" className="brandButton" aria-label="Erethon overview" onClick={openDashboard}>
                <img src="https://erethon.de/favicon_32.png" alt="" className="brandIcon" />
                <span>Erethon</span>
              </button>
              <nav className="topNav" aria-label="Main">
                {([['dashboard', 'Overview', openDashboard], ['content', 'Content', () => void openContentType(selectedType)], ['locations', 'Locations', openLocations], ['balance', 'Balance', openBalance], ['server', 'Server', openServer]] as const).map(([id, label, open]) => (
                  <button key={id} type="button" className="topNavLink" aria-current={view === id ? 'page' : undefined} onClick={() => { if (view !== id) open(); }}>{label}</button>
                ))}
              </nav>
            </Group>
            {view === 'content' && <Group gap={6} wrap="nowrap" className="headerActions">
              <Button size="xs" hiddenFrom="md" variant={mobilePane === 'files' ? 'light' : 'subtle'} onClick={() => setMobilePane(mobilePane === 'files' ? 'editor' : 'files')}>Files</Button>
              {!structuredContent && <Button size="xs" hiddenFrom="md" variant={mobilePane === 'inspector' ? 'light' : 'subtle'} onClick={() => setMobilePane(mobilePane === 'inspector' ? 'editor' : 'inspector')}>Edit</Button>}
              {doc.parseError ? <Badge color="red">YAML error</Badge> : currentBuffer && bufferState(currentBuffer) !== 'clean' && <Badge color={STATE_COLORS[bufferState(currentBuffer)]}>{STATE_LABELS[bufferState(currentBuffer)]}</Badge>}
              {showGitButton && <Button size="xs" variant="subtle" onClick={() => { setGitOpen(true); void loadGitStatus(); }}>Git{gitStatus?.dirtyFiles?.length ? ` (${gitStatus.dirtyFiles.length})` : ''}</Button>}
              {(canEdit || isAuthor) && <Button size="xs" variant="subtle" onClick={() => setReviewOpen(true)}>{canEdit ? `Review${pendingReviews ? ` (${pendingReviews})` : ''}` : 'Submissions'}</Button>}
              {canEdit && !isDaedalus && <>
                <Tooltip label="Undo (Ctrl+Z)"><ActionIcon variant="subtle" size="lg" aria-label="Undo" disabled={!history.canUndo(historyKey)} onClick={() => travel('undo')}><IconArrowBackUp size={18} /></ActionIcon></Tooltip>
                <Tooltip label="Redo (Ctrl+Shift+Z)"><ActionIcon variant="subtle" size="lg" aria-label="Redo" disabled={!history.canRedo(historyKey)} onClick={() => travel('redo')}><IconArrowForwardUp size={18} /></ActionIcon></Tooltip>
              </>}
              <Tooltip label="Keyboard shortcuts (?)"><ActionIcon variant="subtle" size="lg" aria-label="Keyboard shortcuts" onClick={() => setShortcutsOpen(true)}><IconKeyboard size={18} /></ActionIcon></Tooltip>
              <Button size="xs" variant="subtle" onClick={validate}>Validate</Button>
              <Button size="xs" variant="light" disabled={!canEdit || isDaedalus || unsavedBuffers.length === 0} loading={saving} onClick={() => void saveDraft()}>{unsavedBuffers.length > 1 ? `Save ${unsavedBuffers.length} drafts` : 'Save draft'}</Button>
              {isAuthor ? <Button size="xs" disabled={!canAuthorType || !selectedPath} onClick={() => void submitForReview()}>Submit for review</Button> :
              <Button size="xs" disabled={!canEdit} onClick={openPublish}>{isDaedalus ? 'Reload' : changedCount > 0 ? `Publish (${changedCount})` : 'Publish'}</Button>}
              {me.role === 'ADMIN' && <Tooltip label={`Manage users as ${me.playerName || me.playerId}`}>
                <ActionIcon variant="subtle" aria-label="Manage users" onClick={() => { setUsersOpen(true); void loadUsers(); }}><IconUsers size={18} /></ActionIcon>
              </Tooltip>}
            </Group>}
          </Group>
        </AppShell.Header>

        {view === 'content' && <AppShell.Navbar className="sidebar">
          <Stack gap="xs" p="sm">
            <Select aria-label="Content type" searchable allowDeselect={false} maxDropdownHeight={480} value={selectedType} onChange={(value) => { void openContentType(value || 'quests'); }} data={typeOptions(types)} />
            <TextInput leftSection={<IconSearch size={16} />} aria-label="Search files" placeholder={items.length ? `Search ${items.length} ${items.length === 1 ? 'file' : 'files'}` : 'Search files'} value={search} onChange={(event) => setSearch(event.currentTarget.value)} />
            <Button variant="light" leftSection={<IconPlus size={16} />} disabled={!canEdit && !canAuthorType} onClick={() => isDaedalus ? daedalusUploadInput.current?.click() : setNewOpen(true)}>{isDaedalus ? 'Upload model' : 'New content'}</Button>
            {isDaedalus && <input ref={daedalusUploadInput} hidden type="file" accept=".bbmodel" onChange={(event) => void uploadDaedalusModel(event.currentTarget.files?.[0] || null)} />}
          </Stack>
          <Divider />
          <ContentList
            items={filteredItems}
            selectedPath={selectedPath}
            canManageFiles={canManageFiles}
            marks={fileMarks}
            loading={contentLoading}
            onOpen={(item) => { setMobilePane('editor'); void openItem(selectedType, item.path); }}
            onRevert={(item) => void askDiscard({ type: selectedType, path: item.path })}
            onMove={beginMove}
            onDelete={setDeleteTarget}
          />
        </AppShell.Navbar>}

        <AppShell.Main className="workspace">
          {serverOpen
            ? <ServerControlPage />
            : locationsOpen
            ? <NamedLocationsWorkspace canEdit={canEdit} worlds={assets.worlds} />
            : balanceOpen
            ? <BalanceWorkspace canEdit={canEdit} contentAccess={{ load: loadSecondaryContent, update: updateSecondaryContent }} overlays={changedBuffers.map(({ type, path, yaml, baseYaml }) => ({ type, path, yaml, baseYaml }))} />
            : dashboardOpen
            ? <Dashboard types={types} onOpenType={openContentType} drafts={drafts} onOpenDraft={(draft) => { setDashboardOpen(false); setSelectedType(draft.type); setSelectedPath(draft.path); writeRouteToUrl(draft.type, draft.path, false); }} onOpenServer={openServer} />
            : <div className="contentStage" aria-busy={contentLoading}>
                {contentLoading && <div className={`contentLoading ${yaml ? 'quick' : ''}`} role="status" aria-label="Loading content"><Loader size="sm" /></div>}
                {teammateDraft && currentBuffer && <div className="draftNotice" role="status">
                  <span>{teammateDraft.author || 'Somebody'} saved a draft of this file {timeAgo(teammateDraft.updatedAt)}.</span>
                  <Button size="compact-xs" variant="light" onClick={() => void openTeammateDraft()}>{isUnsaved(currentBuffer) ? 'Compare with mine' : 'Open it'}</Button>
                </div>}
                {structuredContent && currentMessages.length > 0 && (
                  <Box p="md" pb={0}>
                    <Paper p="sm" withBorder>
                      <Stack gap="xs" className="checkMessageList">
                        {currentMessages.map((message, index) => <CheckMessageCard key={index} message={message} />)}
                      </Stack>
                    </Paper>
                  </Box>
                )}
                <VisualWorkspace selectedType={selectedType} selectedPath={selectedPath} selectedItem={selectedItem} yaml={yaml} baseYaml={baseYaml} catalog={catalog} assets={assets} disabled={!canEdit}
                  graph={{ doc, contentId, selection, issues, sourceJump, onSelect: (next) => { setSelection(next); setAsideTab('edit'); }, onMutate: mutateDoc, notify: showToast,
                    changed: Boolean(currentBuffer && (isChanged(currentBuffer) || currentBuffer.isNew)), onPublish: async () => Boolean(currentBuffer) && publishBuffers([currentBuffer!]) }}
                  contentAccess={{ load: loadSecondaryContent, update: updateSecondaryContent }} onYamlChange={updateCurrentYaml} onRefreshItems={() => refreshItems(selectedType)} onOpenPath={(path) => openItem(selectedType, path)}
                  onChecks={(checks) => { setMessages(checks.length > 0 ? checks : [{ title: 'Operation completed', message: 'No validation messages were reported.', location: selectedPath, severity: 'info' }]); if (checks.length > 0) setAsideTab('problems'); }} />
              </div>}
        </AppShell.Main>

        {view === 'content' && !structuredContent && <AppShell.Aside className="inspector">
          {contentLoading && <div className={`contentLoading ${yaml ? 'quick' : ''}`} />}
          <SidePanel tab={asideTab} onTab={setAsideTab} problems={currentMessages}
            edit={editableVisual && <EditPanel doc={doc} contentId={contentId} selection={selection} catalog={catalog} names={names} issues={issues} disabled={!canEdit} assets={assets} onMutate={mutateDoc} onSelect={setSelection} />}
            checked={<ProblemList messages={currentMessages} checked={Boolean(currentBuffer?.check)} onNavigate={(message) => void goToCheck(message)} />}
            connections={<ConnectionList doc={doc} catalog={catalog} names={names} usedBy={currentBuffer?.usedBy ?? []} path={`${selectedType}/${selectedPath}`} types={types} onOpenId={(type, id) => void openById(type, id)} onOpenPath={(type, path) => void openItem(type, path)} />} />
        </AppShell.Aside>}
        <ShortcutHelp opened={shortcutsOpen} onClose={() => setShortcutsOpen(false)} />
        <ReviewQueueModal opened={reviewOpen} onClose={() => setReviewOpen(false)} canReview={canEdit} onChanged={(queue) => { setReviewQueue(queue); void refreshItems(selectedType); }} />
        <NewContentModal opened={newOpen} onClose={() => setNewOpen(false)} selectedType={selectedType} assets={assets}
          existingEvents={selectedType === 'events'
            ? [...items.filter((item) => item.type === 'events').map((item) => item.id),
              ...Object.values(buffers).filter((buffer) => buffer.type === 'events').map((buffer) => eventIdFromPath(buffer.path))]
            : []}
          onCreate={(path, generatedYaml) => {
          const contentPath = normalizeNewContentPath(selectedType, path);
          const nextYaml = generatedYaml ?? starterYaml(selectedType, contentPath, catalog);
          setNewOpen(false);
          putBuffer(newBuffer(selectedType, contentPath, nextYaml));
          setSelectedPath(contentPath);
          setMessages([]);
          setSelection({ kind: 'root' });
          writeRouteToUrl(selectedType, contentPath, false);
        }} />
        <PublishModal
          opened={publishOpen}
          onClose={() => setPublishOpen(false)}
          buffers={changedBuffers}
          drafts={drafts}
          types={types}
          publishing={publishing}
          onOpen={(file) => {
            setPublishOpen(false);
            void openItem(file.type, file.path);
          }}
          onDiscard={(file) => void askDiscard(file)}
          onLoad={(file) => loadSecondaryContent(file.type, file.path)}
          onPublish={publishFiles}
        />
        <ConflictModal open={conflict} onClose={() => setConflict(null)} onKeepMine={() => void solveConflict(true)} onTakeTheirs={() => void solveConflict(false)} />
        <DiscardModal buffer={discardTarget} onClose={() => setDiscardTarget(null)} onDiscard={(buffer) => void discardChanges(buffer)}
          onBackToDraft={(buffer) => { putBuffer(editBuffer(buffer, buffer.draft!.yaml)); setDiscardTarget(null); setSelection({ kind: 'root' }); }} />
        <Toasts toasts={toasts} onClose={closeToast} />
        <Modal opened={Boolean(moveTarget)} onClose={() => setMoveTarget(null)} title="Rename or move file">
          <Stack>
            <Text size="sm" c="dimmed">Use a new file name or folder path. Existing files are not overwritten.</Text>
            <TextInput label="Current path" value={moveTarget?.path || ''} readOnly />
            <TextInput label="New path" value={movePath} onChange={(event) => setMovePath(event.currentTarget.value)} autoFocus />
            <Group justify="flex-end">
              <Button variant="subtle" onClick={() => setMoveTarget(null)}>Cancel</Button>
              <Button disabled={!movePath.trim() || movePath.trim() === moveTarget?.path} onClick={moveContent}>Move</Button>
            </Group>
          </Stack>
        </Modal>
        <Modal opened={Boolean(deleteTarget)} onClose={() => setDeleteTarget(null)} title="Delete file">
          <Stack>
            <Text>Delete <Code>{deleteTarget?.path}</Code>?</Text>
            <Text size="sm" c="dimmed">The server creates a timestamped backup first and removes any matching draft.</Text>
            <Group justify="flex-end">
              <Button variant="subtle" onClick={() => setDeleteTarget(null)}>Cancel</Button>
              <Button color="red" onClick={deleteContent}>Delete</Button>
            </Group>
          </Stack>
        </Modal>
        <GitExportModal
          opened={gitOpen}
          onClose={() => setGitOpen(false)}
          me={me}
          status={gitStatus}
          onRefresh={loadGitStatus}
          onPush={async (commitMessage) => {
            const result = await api<GitStatus>('/api/git/push', { method: 'POST', body: JSON.stringify({ commitMessage }) });
            setGitStatus(result);
            setMessages(result.errors?.length ? result.errors : [{ title: 'Git push complete', message: result.lastCommit ? `Pushed ${result.lastCommit}` : 'No Git changes needed a commit.', location: result.branch }]);
            return result;
          }}
          onPull={async () => {
            const result = await api<GitStatus>('/api/git/pull', { method: 'POST', body: '' });
            setGitStatus(result);
            if (result.errors?.length) {
              setMessages(result.errors);
              return result;
            }
            setBuffers({});
            setMessages([{ title: 'Git pull complete', message: `Server content now matches ${result.branch} at ${result.lastPullCommit || 'the remote head'}.`, location: result.branch }]);
            setGitOpen(false);
            window.location.reload();
            return result;
          }}
          onSaveConfig={async (values) => {
            const result = await api<GitStatus>('/api/git/config', { method: 'POST', body: JSON.stringify(values) });
            setGitStatus(result);
            return result;
          }}
          onClear={async () => {
            const result = await api<GitStatus>('/api/git/clear', { method: 'POST', body: '' });
            setGitStatus(result);
            return result;
          }}
        />
        {me.role === 'ADMIN' && (
          <UserManagementModal
            opened={usersOpen}
            onClose={() => setUsersOpen(false)}
            users={users}
            onRefresh={loadUsers}
            onSetRole={setUserRole}
          />
        )}
      </AppShell>
      </InGameProvider>
    </MantineProvider>
  );
}

function eventIdFromPath(path: string) {
  return path.split(/[\\/]/).at(-1)?.replace(/\.ya?ml$/i, '') ?? '';
}

function NewContentModal({ opened, onClose, selectedType, assets, existingEvents, onCreate }: {
  opened: boolean; onClose: () => void; selectedType: string; assets: AssetCatalog; existingEvents: string[];
  onCreate: (path: string, generatedYaml?: string) => void;
}) {
  const [path, setPath] = useState('');
  const [template, setTemplate] = useState('blank');
  const isEvent = selectedType === 'events';
  const timedDefense = isEvent && template === 'defense';
  const normalizedPath = path.trim() ? normalizeNewContentPath(selectedType, path) : '';
  const eventId = eventIdFromPath(normalizedPath);
  const pathError = isEvent && normalizedPath && !/^(?:[A-Za-z0-9_-]+\/)*[A-Za-z0-9_-]+\.ya?ml$/i.test(normalizedPath)
    ? 'Use letters, numbers, underscores or hyphens, with optional folders.'
    : isEvent && eventId && existingEvents.some((id) => id.toLowerCase() === eventId.toLowerCase())
      ? 'An event with this ID already exists.' : undefined;
  return (
    <Modal opened={opened} onClose={onClose} title={isEvent ? 'New event' : 'New content'} size={timedDefense ? 'xl' : 'md'}>
      <Stack>
        {isEvent && <Select label="Start from" data={[{ value: 'blank', label: 'Blank event' },
          { value: 'defense', label: 'Timed defense' }]} value={template}
          onChange={(value) => setTemplate(value ?? 'blank')} allowDeselect={false} />}
        <TextInput label="Path / ID" value={path} onChange={(event) => setPath(event.currentTarget.value)}
          error={pathError} placeholder={newContentPlaceholder(selectedType)} />
        {timedDefense
          ? <TimedDefenseWizard assets={assets} path={normalizedPath} pathError={pathError}
              onCreate={(yaml) => onCreate(normalizedPath, yaml)} />
          : <Button onClick={() => onCreate(path)} disabled={!path.trim() || Boolean(pathError)}>Create draft</Button>}
      </Stack>
    </Modal>
  );
}

function UserManagementModal({ opened, onClose, users, onRefresh, onSetRole }: {
  opened: boolean;
  onClose: () => void;
  users: WebUser[];
  onRefresh: () => Promise<void>;
  onSetRole: (playerId: string, role: WebUser['role']) => Promise<void>;
}) {
  useEffect(() => {
    if (opened) void onRefresh();
  }, [opened]);

  return (
    <Modal opened={opened} onClose={onClose} title="User roles" size="lg">
      <Stack>
        <Group justify="space-between">
          <Text size="sm" c="dimmed">Assign Hermes web roles for registered players.</Text>
          <Button size="xs" variant="light" leftSection={<IconReload size={16} />} onClick={() => void onRefresh()}>Refresh users</Button>
        </Group>
        <Stack gap="xs" mah={520} style={{ overflow: 'auto' }}>
          {users.map((user) => (
            <Paper key={user.playerId} p="sm" withBorder>
              <Group justify="space-between">
                <Box>
                  <Text fw={600}>{user.playerName || user.playerId}</Text>
                  <Text size="xs" c="dimmed">{user.playerId}</Text>
                </Box>
                <Select w={140} value={user.role} data={['NONE', 'VIEWER', 'AUTHOR', 'EDITOR', 'ADMIN']} onChange={(role) => role && void onSetRole(user.playerId, role as WebUser['role'])} />
              </Group>
            </Paper>
          ))}
          {users.length === 0 && <Text c="dimmed" ta="center" py="xl">No registered web users found.</Text>}
        </Stack>
      </Stack>
    </Modal>
  );
}

function GitExportModal({ opened, onClose, me, status, onRefresh, onPush, onPull, onSaveConfig, onClear }: {
  opened: boolean;
  onClose: () => void;
  me: WebUser;
  status: GitStatus | null;
  onRefresh: () => Promise<GitStatus | null>;
  onPush: (commitMessage: string) => Promise<GitStatus>;
  onPull: () => Promise<GitStatus>;
  onSaveConfig: (values: Record<string, string>) => Promise<GitStatus>;
  onClear: () => Promise<GitStatus>;
}) {
  const [saving, setSaving] = useState(false);
  const [pushing, setPushing] = useState(false);
  const [pulling, setPulling] = useState(false);
  const [pullConfirmOpen, setPullConfirmOpen] = useState(false);
  const [commitMessage, setCommitMessage] = useState('');
  const [form, setForm] = useState<Record<string, string>>({});
  const [configOpen, setConfigOpen] = useState(false);
  const canAdmin = me.role === 'ADMIN';
  const canPush = me.role === 'EDITOR' || me.role === 'ADMIN';

  useEffect(() => {
    if (!opened || !status) return;
    setForm({
      enabled: String(status.enabled),
      repoUrl: status.repoUrl || '',
      branch: status.branch || 'dev',
      token: '',
      authorName: status.authorName || 'Hermes',
      authorEmail: status.authorEmail || 'hermes@erethon.de',
      clonePath: status.clonePath || 'git-export'
    });
    if (!commitMessage) {
      setCommitMessage('Update content');
    }
    setConfigOpen(false);
  }, [opened, status]);

  const save = async () => {
    setSaving(true);
    try {
      const values = { ...form };
      if (!values.token) {
        delete values.token;
      }
      await onSaveConfig(values);
    } finally {
      setSaving(false);
    }
  };
  const push = async () => {
    setPushing(true);
    try {
      await onPush(commitMessage);
    } finally {
      setPushing(false);
    }
  };
  const pull = async () => {
    setPulling(true);
    try {
      const result = await onPull();
      if (!result.errors?.length) {
        setPullConfirmOpen(false);
      }
    } finally {
      setPulling(false);
    }
  };

  return (
    <Modal opened={opened} onClose={onClose} title="Git integration" size="xl">
      <Stack>
        {!status && <Text c="dimmed">Git status is loading.</Text>}
        {status && (
          <>
            <Group gap="xs">
              <Badge color={status.enabled ? 'green' : 'gray'}>{status.enabled ? 'enabled' : 'disabled'}</Badge>
              <Badge color={status.configured ? 'green' : 'yellow'}>{status.configured ? 'configured' : 'not configured'}</Badge>
              <Badge variant="outline">{status.branch || 'no branch'}</Badge>
              <Badge variant="outline">{status.dirtyFiles?.length || 0} changed</Badge>
            </Group>
            <Paper p="sm" withBorder>
              <Stack gap={4}>
                <Text size="sm"><b>Repository:</b> {status.repoUrl || 'Not configured'}</Text>
                <Text size="sm"><b>Clone:</b> {status.clonePath || 'git-export'}</Text>
                <Text size="sm"><b>Last push:</b> {status.lastPushAt || 'Never'}</Text>
                <Text size="sm"><b>Last commit:</b> {status.lastCommit || '-'}</Text>
                <Text size="sm"><b>Last pull:</b> {status.lastPullAt || 'Never'}</Text>
                <Text size="sm"><b>Last pulled commit:</b> {status.lastPullCommit || '-'}</Text>
                {status.lastError && <Text size="sm" c="red"><b>Last error:</b> {status.lastError}</Text>}
              </Stack>
            </Paper>
            <Paper p="sm" withBorder>
              {canPush && (
                <TextInput
                  label="Commit message"
                  description="Hermes appends: - Hermes Content Update <timestamp>"
                  value={commitMessage}
                  onChange={(event) => setCommitMessage(event.currentTarget.value)}
                  mb="sm"
                />
              )}
              <Group justify="space-between" mb="xs">
                <Text fw={700}>Changed files</Text>
                <Group gap="xs">
                  <Button size="xs" variant="light" onClick={() => void onRefresh()}>Refresh status</Button>
                  {canAdmin && <Button size="xs" variant="subtle" color="red" disabled={!status.dirtyFiles?.length} onClick={() => void onClear()}>Clear queue</Button>}
                  {canAdmin && <Button size="xs" variant="light" color="red" disabled={!status.configured} onClick={() => setPullConfirmOpen(true)}>Pull changes from Git</Button>}
                  <Button size="xs" disabled={!canPush || !status.configured || !status.dirtyFiles?.length} loading={pushing} onClick={push}>Push changes</Button>
                </Group>
              </Group>
              <Stack gap={4} mah={260} style={{ overflow: 'auto' }}>
                {status.dirtyFiles?.length ? status.dirtyFiles.map((file) => (
                  <Group key={file.path} justify="space-between" wrap="nowrap">
                    <Code>{file.path}</Code>
                    {file.deleted && <Badge color="red">delete</Badge>}
                  </Group>
                )) : <Text size="sm" c="dimmed">No changed files are queued.</Text>}
              </Stack>
            </Paper>
            {canAdmin && (
              <Paper p="sm" withBorder>
                <Group justify="space-between" mb={configOpen ? 'sm' : 0}>
                  <Box>
                    <Text fw={700}>Git configuration</Text>
                    <Text size="xs" c="dimmed">Admin-only repository and credential settings.</Text>
                  </Box>
                  <Button size="xs" variant="light" onClick={() => setConfigOpen((current) => !current)}>{configOpen ? 'Hide' : 'Show'}</Button>
                </Group>
                <Collapse in={configOpen}>
                  <Stack gap="xs">
                    <Checkbox label="Enable Git integration" checked={form.enabled === 'true'} onChange={(event) => setForm({ ...form, enabled: String(event.currentTarget.checked) })} />
                    <TextInput label="Repository URL" value={form.repoUrl || ''} onChange={(event) => setForm({ ...form, repoUrl: event.currentTarget.value })} />
                    <TextInput label="Branch" value={form.branch || ''} onChange={(event) => setForm({ ...form, branch: event.currentTarget.value })} />
                    <PasswordInput label="Token" description="Leave blank to keep the current token unchanged only if the server config already contains one." value={form.token || ''} onChange={(event) => setForm({ ...form, token: event.currentTarget.value })} />
                    <Group grow>
                      <TextInput label="Author name" value={form.authorName || ''} onChange={(event) => setForm({ ...form, authorName: event.currentTarget.value })} />
                      <TextInput label="Author email" value={form.authorEmail || ''} onChange={(event) => setForm({ ...form, authorEmail: event.currentTarget.value })} />
                    </Group>
                    <TextInput label="Clone path" value={form.clonePath || ''} onChange={(event) => setForm({ ...form, clonePath: event.currentTarget.value })} />
                    <Button variant="light" loading={saving} onClick={save}>Save Git config</Button>
                  </Stack>
                </Collapse>
              </Paper>
            )}
            {[...(status.errors || []), ...(status.warnings || [])].map((message, index) => <CheckMessageCard key={index} message={message} />)}
            <Modal opened={pullConfirmOpen} onClose={() => !pulling && setPullConfirmOpen(false)} title="Hard reset server content from Git" centered>
              <Stack>
                <Text>This permanently replaces all Hermes-managed server content with <Code>{status.branch}</Code> from Git.</Text>
                <Text size="sm" c="red">Local published changes, queued Git changes, open editor buffers, deleted or untracked managed files, and Hermes drafts will be discarded. This cannot be undone from Hermes.</Text>
                <Group justify="flex-end">
                  <Button variant="subtle" disabled={pulling} onClick={() => setPullConfirmOpen(false)}>Cancel</Button>
                  <Button color="red" loading={pulling} onClick={() => void pull()}>Hard reset from Git</Button>
                </Group>
              </Stack>
            </Modal>
          </>
        )}
      </Stack>
    </Modal>
  );
}

function normalizeNewContentPath(type: string, path: string) {
  const trimmed = path.trim();
  if (type === 'hephaestusJobs') return `jobs.yml#${trimmed.replace(/\.ya?ml$/i, '').replace(/^.*#/, '')}`;
  if (type === 'hephaestusVanillaRecipes') return `vanilla_recipes.yml#${trimmed.replace(/\.ya?ml$/i, '').replace(/^.*#/, '')}`;
  if (type === 'hephaestusJobRecipes') {
    if (trimmed.includes('#')) return trimmed;
    return `recipes.yml#${trimmed.replace(/\.ya?ml$/i, '')}`;
  }
  return trimmed.endsWith('.yml') || trimmed.endsWith('.yaml') ? trimmed : `${trimmed}.yml`;
}

function newContentPlaceholder(type: string) {
  if (type === 'hephaestusJobs') return 'blacksmith';
  if (type === 'hephaestusVanillaRecipes') return 'custom_sword';
  if (type === 'hephaestusJobRecipes') return 'weapons/smithing.yml#iron_blade';
  if (type === 'hephaestusShops') return 'general_shop';
  return `${type}/example`;
}

const errorText = (error: unknown) => error instanceof Error ? error.message : String(error);
