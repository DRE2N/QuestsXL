import { DocsProvider, useDocs } from './components/docs/DocsContext';
import { DocsPage } from './components/docs/DocsPage';
import { PublicPage } from './components/docs/PublicPage';
import { HelpPanel } from './components/docs/HelpPanel';
import { PUBLIC_PAGES, cleanSlug, componentsOf, docsTree } from './model/docs';
import { ContentNotice, PublishedChanges, WaitingNotice } from './components/authoring/PublishedChanges';
import { inUse, type ProgressLoss, type PublishedContent, type WaitingReload } from './model/authoring';
import { DraftProvider, ask } from './components/authoring/draft';
import { InGameProvider } from './components/ingame/InGame';
import { useEffect, useMemo, useRef, useState, type ComponentProps } from 'react';
import {
  ActionIcon,
  AppShell,
  Badge,
  Box,
  Button,
  Code,
  Divider,
  Group,
  Kbd,
  Loader,
  MantineProvider,
  Modal,
  Paper,
  Select,
  Stack,
  Text,
  TextInput,
  Tooltip
} from '@mantine/core';
import { useMediaQuery } from '@mantine/hooks';
import {
  IconArrowBackUp,
  IconArrowForwardUp,
  IconHelp,
  IconKeyboard,
  IconPlus,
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
  serializeQxlDocument
} from './model/qxlDocument';
import { LoginScreen } from './components/auth/LoginScreen';
import { CheckMessageCard, type CheckMessage } from './components/checks/CheckMessageCard';
import { Dashboard } from './components/dashboard/Dashboard';
import { ContentList, type FileMark } from './components/layout/ContentList';
import { EditPanel } from './components/qxl/EditPanel';
import { addSceneryIssues, incidentMessages, incidentPath, parseIncident, writeIncident } from './components/incidents/incidentDocument';
import { IncidentList } from './components/incidents/IncidentList';
import { IncidentFieldsProvider } from './components/fields/IncidentFields';
import { withFilledAssets, withFilledTexts } from './model/filled';
import { issuesByStep, stepAtPath, stepIds } from './model/steps';
import { ConnectionList, ProblemList, SidePanel, type PanelTab } from './components/qxl/SidePanel';
import { GRAPH_TYPES } from './components/workspaces';
import { MapUpdatesPage } from './components/mapUpdates/MapUpdatesPage';
import { ServerControlPage } from './components/server/ServerControlPage';
import { NamedLocationsWorkspace } from './components/locations/NamedLocationsWorkspace';
import { InsightsPage } from './components/insights/InsightsPage';
import { InsightsContext } from './components/insights/InsightsLink';
import { BalanceWorkspace } from './components/balance/BalanceWorkspace';
import { ReviewQueueModal, type ReviewQueue } from './components/review/ReviewQueueModal';
import { VisualWorkspace } from './components/qxl/VisualWorkspace';
import { withObjectiveIds } from './model/objectiveIds';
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
import { ProgressModal } from './components/drafts/ProgressModal';
import { PublishModal } from './components/drafts/PublishModal';
import { GitModal, type GitPullPreview, type GitStatus } from './components/layout/GitModal';
import { NewContentDialog, type CopySource } from './components/layout/NewContentDialog';
import { QuickOpen } from './components/layout/QuickOpen';
import { UsersModal } from './components/layout/UsersModal';
import { ShortcutHelp, useShortcuts } from './components/layout/shortcuts';
import { Toasts, useToasts } from './components/layout/Toasts';
import { createNames } from './model/describe';
import { fileFinder, folderOf, rememberFile, withNames, type IndexEntry } from './model/contentIndex';
import { copiedStep, copyStep, pasteStep } from './model/stepClipboard';
import { useHistory } from './model/useHistory';
import { WIKI, articleName } from './model/wiki';

const EMPTY_ASSETS: AssetCatalog = { quests: [], events: [], items: [], blocks: [], mobs: [], dialogues: [], hecateClasses: [], hecateTraitlines: [], spellbookSpells: [], spellbookTraits: [], spellbookEffects: [], entityTypes: [], worlds: [], namedLocations: [], materials: [], attributes: [] };

type ValidationResponse = { valid: boolean; errors: CheckMessage[]; warnings?: CheckMessage[]; usedBy?: UsedBy[] };
/** Content that the server compiles as a whole, so that a check finds broken references and logic mistakes. */
const COMPILED_TYPES = ['quests', 'events', 'interactions', 'macros', 'dialogues', 'respawns', 'explorables', 'explorationSets', 'globalObjectives', 'periodicQuests', 'eventChains', 'incidents', 'incidentPatterns', 'participationProfiles', 'worldPoints'];
type BatchPublishFileResult = { type: string; path: string; success: boolean; errors: CheckMessage[]; conflict?: Conflict; /** Nothing is wrong with it, but with another file of the same change. */ held?: boolean };
type BatchPublishResult = {
  success: boolean;
  files: BatchPublishFileResult[];
  reloads: Array<{ plugin: string; success: boolean; errors: CheckMessage[] }>;
  errors: CheckMessage[];
  waiting?: WaitingReload;
  content?: PublishedContent;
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

type View = 'dashboard' | 'content' | 'locations' | 'balance' | 'insights' | 'maps' | 'docs' | 'server';
const PAGES: Array<[View, string]> = [['dashboard', 'Overview'], ['content', 'Content'], ['docs', 'Docs'], ['locations', 'Locations'], ['balance', 'Balance'], ['insights', 'Insights'], ['maps', 'Map updates'], ['server', 'Server']];

function viewOf({ view, type, path }: { view: string; type: string; path: string }): View {
  if (view === 'server' || view === 'locations' || view === 'balance' || view === 'insights' || view === 'maps' || view === 'docs') return view;
  return type || path ? 'content' : 'dashboard';
}

export default function App() {
  const initialRoute = useMemo(readRouteFromUrl, []);
  const [me, setMe] = useState<WebUser | null>(null);
  const [authError, setAuthError] = useState('');
  const [types, setTypes] = useState<ContentType[]>([]);
  const [items, setItems] = useState<ContentItem[]>([]);
  const [catalog, setCatalog] = useState<Catalog>({ actions: [], conditions: [], objectives: [] });
  const [loadedAssets, setAssets] = useState<AssetCatalog>(EMPTY_ASSETS);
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
  const [copyOf, setCopyOf] = useState<CopySource | null>(null);
  const [quickOpen, setQuickOpen] = useState(false);
  const [index, setIndex] = useState<IndexEntry[]>([]);
  const [chosen, setSelection] = useState<Selection>({ kind: 'root' });
  const [incident, setIncident] = useState('');
  const [asideTab, setAsideTab] = useState<PanelTab>('edit');
  const [shortcutsOpen, setShortcutsOpen] = useState(false);
  const history = useHistory();
  const [moveTarget, setMoveTarget] = useState<ContentItem | null>(null);
  const [movePath, setMovePath] = useState('');
  const [deleteTarget, setDeleteTarget] = useState<ContentItem | null>(null);
  const [view, setView] = useState<View>(() => viewOf(initialRoute));
  const [docsPage, setDocsPage] = useState({ slug: docsAddress(initialRoute.page), anchor: decodeAnchor(initialRoute.anchor) });
  const [helpOpen, setHelpOpen] = useState(false);
  const narrow = useMediaQuery('(max-width: 1750px)');
  // True from the moment a file or content type is requested until its data is on screen.
  const [contentLoading, setContentLoading] = useState(Boolean(initialRoute.type || initialRoute.path));
  const [mobilePane, setMobilePane] = useState<'files' | 'editor' | 'inspector'>('editor');
  const [gitOpen, setGitOpen] = useState(false);
  const [usersOpen, setUsersOpen] = useState(false);
  const [publishOpen, setPublishOpen] = useState(false);
  const [publishing, setPublishing] = useState(false);
  const [publishedOpen, setPublishedOpen] = useState(false);
  const [progressQuestion, setProgressQuestion] = useState<{ losses: ProgressLoss[]; answer: (publish: boolean) => void } | null>(null);
  const [waiting, setWaiting] = useState<WaitingReload>();
  const [publishedContent, setPublishedContent] = useState<PublishedContent>();
  const [reviewOpen, setReviewOpen] = useState(false);
  const [reviewQueue, setReviewQueue] = useState<ReviewQueue | null>(null);
  const [gitStatus, setGitStatus] = useState<GitStatus | null>(null);
  const assets = useMemo(() => withNames(loadedAssets, index), [loadedAssets, index]);
  const findFile = useMemo(() => fileFinder(index), [index]);
  const contentNavigation = useRef(0);
  const topNav = useRef<HTMLElement>(null);
  // On a phone the pages do not fit next to each other.
  useEffect(() => {
    const nav = topNav.current, here = nav?.querySelector<HTMLElement>('[aria-current]');
    if (nav && here) nav.scrollLeft = here.offsetLeft - nav.offsetLeft - (nav.clientWidth - here.offsetWidth) / 2;
  }, [view, Boolean(me)]);
  const daedalusUploadInput = useRef<HTMLInputElement | null>(null);
  const canEdit = me?.role === 'EDITOR' || me?.role === 'ADMIN';
  const isAuthor = me?.role === 'AUTHOR';
  const canAuthorType = isAuthor && Boolean(reviewQueue?.settings.types.includes(selectedType));
  const pendingReviews = canEdit ? (reviewQueue?.submissions.filter((entry) => entry.status === 'PENDING').length || 0) : 0;
  useEffect(() => {
    if (!me || !(canEdit || isAuthor)) return;
    void api<ReviewQueue>('/api/review').then(setReviewQueue).catch(() => undefined);
  }, [me?.playerId, me?.role]);
  const docsTopics = useMemo(() => typeOptions(types), [types]);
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
    return [...added.map((file) => ({ type: selectedType, path: file.path, id: eventIdFromPath(file.path.split('#').at(-1) ?? file.path), isNew: true,
      name: selectedType === WIKI ? articleName(buffers[bufferKey(selectedType, file.path)]?.yaml ?? '') : undefined })), ...items] as ContentItem[];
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
    void api<IndexEntry[]>('/api/content/index').then(setIndex).catch(() => undefined);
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

  const loadGitStatus = async (fetch = false) => {
    try {
      const loaded = fetch ? await api<GitStatus>('/api/git/refresh', { method: 'POST', body: '' }) : await api<GitStatus>('/api/git/status');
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
      rememberFile(type, path);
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
  }, [me, selectedType, view]);
  useEffect(() => {
    if (!me) return;
    const onPopState = () => {
      const route = readRouteFromUrl();
      if (!route.type && !route.path) {
        setView(viewOf(route));
        setDocsPage({ slug: docsAddress(route.page), anchor: decodeAnchor(route.anchor) });
        setSelectedPath('');
        setSelection({ kind: 'root' });
        return;
      }
      const nextType = route.type || 'quests';
      setView('content');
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

  const doc = useMemo(() => selectedType === 'incidents' ? parseIncident(yaml, incident, catalog) : parseQxlDocument(yaml, selectedType, catalog), [yaml, selectedType, incident, catalog]);
  // Its recipes take the place of the one file in the sidebar.
  const incidentsOpen = selectedType === 'incidents' && Boolean(selectedPath) && !doc.parseError;
  const regional = Boolean(doc.incident?.recipe.regional);
  const graphAssets = useMemo(() => regional ? withFilledAssets(assets) : assets, [regional, assets]);
  const graphCatalog = useMemo(() => regional ? withFilledTexts(catalog) : catalog, [regional, catalog]);
  const incidentFields = useMemo(() => doc.incident ? { places: Object.keys(doc.incident.recipe.slots ?? {}), regional } : null, [doc, regional]);
  // An undo or an edit of the YAML can remove what was selected.
  const selection = useMemo(() => selectionExists(doc, chosen) ? chosen : { kind: 'root' } as const, [doc, chosen]);
  const filteredItems = useMemo(() => {
    const words = search.toLowerCase().split(/\s+/).filter(Boolean);
    return listedItems.filter((item) => words.every((word) => `${item.name ?? ''} ${item.id} ${item.path}`.toLowerCase().includes(word)));
  }, [listedItems, search]);
  const isGraph = GRAPH_TYPES.includes(selectedType) || Boolean(doc.incident);
  const editableVisual = isGraph && !doc.parseError;
  const structuredContent = !isGraph;
  const selectedItem = listedItems.find((item) => item.path === selectedPath);
  const isDaedalus = selectedType === 'daedalusModels';
  const baseYaml = currentBuffer?.baseYaml ?? yaml;

  const commitDoc = (next: QxlDocument, nextSelection = selection) => {
    const text = doc.incident ? writeIncident(yaml, doc, next, catalog) : patchYaml(yaml, serializeQxlDocument(doc, catalog), serializeQxlDocument(next, catalog));
    updateCurrentYaml(selectedType === 'quests' ? withObjectiveIds(text, baseYaml) : text);
    setSelection(nextSelection);
  };

  const mutateDoc = (mutator: (draft: QxlDocument) => Selection | void) => {
    const draft = cloneDoc(doc);
    const nextSelection = mutator(draft) || selection;
    commitDoc(draft, nextSelection);
  };

  const contentId = eventIdFromPath(selectedPath);
  const names = useMemo(() => createNames(graphAssets, contentId), [graphAssets, contentId]);
  const issues = useMemo(() => doc.incident ? addSceneryIssues(doc, issuesByStep(doc, incidentMessages(doc.incident.id, currentMessages))) : issuesByStep(doc, currentMessages), [doc, currentMessages]);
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

  /** Gives the objectives of a quest the IDs they lack before it leaves the browser. */
  const withIds = (buffer: EditBuffer): EditBuffer => {
    const text = buffer.type === 'quests' ? withObjectiveIds(buffer.yaml, buffer.baseYaml) : buffer.yaml;
    if (text === buffer.yaml) return buffer;
    const key = bufferKey(buffer.type, buffer.path);
    setBuffers((current) => current[key]?.yaml === buffer.yaml ? { ...current, [key]: editBuffer(current[key], text) } : current);
    return editBuffer(buffer, text);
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
      for (const target of targets.map(withIds)) {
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

  const openIncident = (section: string) => { setIncident(section); setSelection({ kind: 'root' }); setAsideTab('edit'); setMobilePane('editor'); };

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
    const recipe = selectedType === 'incidents' ? incidentPath(message.path) : null;
    if (recipe) setIncident(recipe.id);
    const target = recipe ? parseIncident(yaml, recipe.id, catalog) : doc;
    const path = recipe ? recipe.path : message.path;
    const step = path && (recipe ? target.incident : editableVisual) ? stepAtPath(path, stepIds(target), target.type) : null;
    if (step) {
      setSelection(step.startsWith('stage:') ? { kind: 'stage', id: step.slice('stage:'.length) } : { kind: 'entry', id: step });
      setAsideTab('edit');
      return;
    }
    if (recipe) {
      setSelection({ kind: 'root' });
      setAsideTab('edit');
      return;
    }
    if (message.line) setSourceJump({ line: message.line, column: message.column });
  };

  const openRecipe = doc.incident?.id ?? doc.patternRecipe;
  const draftAccess = {
    draft: view === 'content' && selectedPath ? { type: selectedType, path: selectedPath, yaml, recipe: openRecipe, patterns: changedBuffers.find(({ type }) => type === 'incidentPatterns')?.yaml } : null,
    find: findFile,
    open: (type: string, path: string) => void openFile(type, path),
    jump: (path: string) => {
      void goToCheck({ title: '', message: '', path: openRecipe ? `recipes.${openRecipe}.event.${path}` : path });
      if (!openRecipe && !stepAtPath(path, stepIds(doc), doc.type)) { setSelection({ kind: 'root' }); setAsideTab('edit'); }
    }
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
    // There is nothing to publish then, but maybe something to take back.
    if (changedBuffers.length === 0 && drafts.length === 0) setPublishedOpen(true);
    else setPublishOpen(true);
  };

  const submitForReview = async () => {
    if (!selectedPath) return;
    try {
      const result = await api<{ success: boolean; errors?: CheckMessage[] }>('/api/review/submit', {
        method: 'POST',
        body: JSON.stringify({ type: selectedType, path: selectedPath, yaml: currentBuffer ? withIds(currentBuffer).yaml : yaml })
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

  /** Asks if characters would lose progress. @return whether to publish */
  const mayLoseProgress = async (targets: Array<{ type: string; path: string; yaml: string; isNew?: boolean }>) => {
    const quests = targets.filter((target) => target.type === 'quests' && !target.isNew);
    if (quests.length === 0) return true;
    const silent = { losses: [] as ProgressLoss[], answered: false };
    const { losses, answered } = await ask<typeof silent>('progress', { items: quests.map(({ type, path, yaml }) => ({ type, path, yaml })) }, AbortSignal.timeout(8000)).catch(() => silent);
    if (!answered) showToast('Could not check whether characters lose progress in these quests.');
    if (losses.length === 0) return true;
    return new Promise<boolean>((resolve) => setProgressQuestion({ losses, answer: (publish) => { setProgressQuestion(null); resolve(publish); } }));
  };

  /** @return whether all of them were published */
  const publishBuffers = async (changed: EditBuffer[]): Promise<boolean> => {
    const targets = changed.map(withIds);
    setPublishing(true);
    try {
      if (!await mayLoseProgress(targets)) return false;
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
        } else if (!file.held) {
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
      if (published > 0) showToast(`${published} file${published === 1 ? '' : 's'} published. ${inUse(result.content)}`.trim());
      const held = (result.files || []).filter((file) => file.held).length;
      const failed = targets.length - published - held - (refused ? 1 : 0);
      if (held > 0) showToast(`Nothing went live. ${held} other ${held === 1 ? 'file waits' : 'files wait'} until ${failed + (refused ? 1 : 0) === 1 ? 'the problem is' : 'the problems are'} solved, so that everything changes together.`, 'error');
      if (failed > 0) {
        const first = targets.find((target) => updated[bufferKey(target.type, target.path)]?.check === 'invalid');
        showToast(`${failed} file${failed === 1 ? ' was' : 's were'} not published${first ? `: ${first.path} has errors` : ''}.`, 'error');
        if (selected?.check === 'invalid') setAsideTab('problems');
      }
      if (reloadProblems.length > 0) showToast(`The server reported a problem while loading: ${reloadProblems[0].message || reloadProblems[0].title}`, 'error');
      setPublishOpen(false);
      setConflict(refused);
      if (result.waiting) setWaiting(result.waiting);
      if (result.content) setPublishedContent(result.content);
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

  /** Files that are open show what is live again, unless somebody is editing them. */
  const afterRestore = async (changes: Array<{ type: string; path: string }>, next?: WaitingReload, content?: PublishedContent) => {
    if (next) setWaiting(next);
    if (content) setPublishedContent(content);
    showToast(`Taken back. ${inUse(content)}`.trim());
    for (const { type, path } of changes) {
      const key = bufferKey(type, path), open = latest.current.buffers[key];
      if (!open || isChanged(open)) continue;
      const fresh = await readBuffer(type, path).catch(() => null);
      setBuffers((current) => {
        const updated = { ...current };
        if (fresh) updated[key] = fresh; else delete updated[key];
        return updated;
      });
    }
    await refreshItems(selectedType);
  };

  const beginMove = (item: ContentItem) => {
    setMoveTarget(item);
    setMovePath(item.path);
  };

  const moveContent = async () => {
    if (!moveTarget || !movePath.trim()) return;
    const result = await api<{ success: boolean; path?: string; errors?: CheckMessage[]; content?: PublishedContent }>(isDaedalus ? '/api/files/daedalusModels/move' : `/api/content/${selectedType}/move`, {
      method: 'POST',
      body: JSON.stringify({ path: moveTarget.path, nextPath: movePath.trim() })
    });
    setMessages(result.errors || []);
    if (!result.success) return;
    if (result.content) setPublishedContent(result.content);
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
    const result = await api<{ success: boolean; errors?: CheckMessage[]; content?: PublishedContent }>(isDaedalus ? '/api/files/daedalusModels/delete' : `/api/content/${selectedType}/delete`, {
      method: 'POST',
      body: JSON.stringify({ path: removedPath })
    });
    setMessages(result.errors || []);
    if (!result.success) return;
    if (result.content) setPublishedContent(result.content);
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

  const uploadDaedalusModels = async (files: File[]) => {
    const folder = folderOf(selectedPath);
    const checks: CheckMessage[] = [];
    let uploaded = '';
    for (const file of files) {
      const name = file.name.toLowerCase().endsWith('.bbmodel') ? file.name : `${file.name}.bbmodel`;
      const targetPath = folder ? `${folder}/${name}` : name;
      try {
        const result = await api<{ success?: boolean; valid?: boolean; errors?: CheckMessage[]; path?: string }>(`/api/files/daedalusModels/upload?path=${encodeURIComponent(targetPath)}&overwrite=false`, {
          method: 'PUT',
          headers: { 'Content-Type': 'application/octet-stream' },
          body: await file.arrayBuffer()
        });
        if (result.success) {
          uploaded = result.path || targetPath;
          checks.push({ title: 'Upload completed', message: 'Players get it with the next update of the resource pack, in about 10 seconds.', location: uploaded });
        }
        checks.push(...(result.errors ?? []));
      } catch (error) {
        checks.push({ title: 'Upload failed', message: error instanceof Error ? error.message : String(error), location: targetPath });
      }
    }
    if (daedalusUploadInput.current) daedalusUploadInput.current.value = '';
    if (files.length === 0) return;
    await loadGitStatus();
    const loaded = await refreshItems('daedalusModels');
    if (loaded.some((item) => item.path === uploaded)) await openItem('daedalusModels', uploaded);
    setMessages(checks);
  };

  const openContentType = async (type: string) => {
    const reload = view === 'content' && type === selectedType;
    ++contentNavigation.current;
    setContentLoading(true);
    setItems([]);
    setView('content');
    setMobilePane('files');
    setSelectedPath('');
    setSelectedType(type);
    setSelection({ kind: 'root' });
    writeRouteToUrl(type, '', false);
    // The picker catalog takes about a second, so it refreshes alongside. On failure the last one stays in use.
    void api<AssetCatalog>('/api/assets').then(setAssets).catch(() => undefined);
    // Otherwise the effect on view and type loads the files.
    if (reload) await loadItems(type);
  };

  const openPage = (page: Exclude<View, 'content'>) => {
    if (page === 'docs') {
      openDocs('');
      return;
    }
    if (page === 'dashboard') void refreshTypes();
    setView(page);
    setSelectedPath('');
    setSelection({ kind: 'root' });
    writeRouteToUrl('', '', false, page === 'dashboard' ? '' : page);
  };

  const openDocs = (slug: string, anchor = '') => {
    setView('docs');
    setSelectedPath('');
    setSelection({ kind: 'root' });
    setDocsPage({ slug, anchor });
    writeRouteToUrl('', '', false, 'docs', anchor, slug);
  };

  const openInsights = (hash: string) => {
    setView('insights');
    setSelectedPath('');
    setSelection({ kind: 'root' });
    writeRouteToUrl('', '', false, 'insights', hash);
  };

  /** Opens a file from any page. */
  const openFile = async (type: string, path: string) => {
    setMobilePane('editor');
    try {
      if (view === 'content') {
        await openItem(type, path);
        return;
      }
      // The effect on the view loads the list and then the file that the address names.
      writeRouteToUrl(type, path, false);
      setSelectedType(type);
      setSelectedPath(path);
      setView('content');
    } catch (error) {
      showToast(`Could not open ${path}: ${errorText(error)}`, 'error');
    }
  };

  const createFile = (path: string, content: string, next?: string) => {
    setNewOpen(false);
    putBuffer(newBuffer(selectedType, path, content));
    setSelectedPath(path);
    setMessages([]);
    setSelection({ kind: 'root' });
    writeRouteToUrl(selectedType, path, false);
    showToast(next ?? 'Created. Players see it after you publish it.');
  };

  const beginCopy = async (item: ContentItem) => {
    try {
      const { yaml: source } = await loadSecondaryContent(selectedType, item.path);
      setCopyOf({ item, yaml: source });
      setNewOpen(true);
    } catch (error) {
      showToast(`Could not read ${item.id}: ${errorText(error)}`, 'error');
    }
  };

  useShortcuts({ 'mod+k': () => setQuickOpen(true) }, Boolean(me));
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

  if (!me) {
    const login = <LoginScreen onLogin={loadSession} error={authError} serverPanel={<ServerControlPage compact />} />;
    return view === 'docs' && PUBLIC_PAGES.has(docsPage.slug)
      ? <PublicPage slug={docsPage.slug} anchor={docsPage.anchor} login={login} openPage={openDocs} openFile={(type, path) => { writeRouteToUrl(type, path); setSelectedType(type); setSelectedPath(path); setView('content'); }} openView={openPage} />
      : login;
  }
  // These editors have no column on the right that the help could take.
  const helpNeedsRoom = Boolean(helpOpen && structuredContent && narrow);
  const selectedEntry = helpOpen && isGraph && selection.kind === 'entry' ? findEntry(doc, selection.id)?.entry : undefined;
  const helpEntry = selectedEntry && componentsOf(catalog, selectedEntry.category).find((entry) => entry.id === selectedEntry.type);
  const typeLabel = types.find((type) => type.id === selectedType)?.label ?? 'this content';
  const showGitButton = me.role === 'ADMIN' || Boolean(gitStatus?.enabled);

  return (
    <MantineProvider theme={theme} forceColorScheme="dark">
      <InGameProvider active={canEdit || isAuthor} canTeleport={canEdit} origin={view === 'content' && editableVisual ? doc.metadata.startLocation : undefined} notify={showToast}>
      <DocsProvider active canEdit={canEdit} index={index} topics={docsTopics} openPage={openDocs} openFile={(type, path) => void (path ? openFile(type, path) : openContentType(type))} openView={openPage} notify={showToast}>
      <DraftProvider value={draftAccess}>
      <InsightsContext.Provider value={{ type: selectedType, path: selectedPath, open: openInsights }}>
      <AppShell
        header={{ height: { base: view === 'content' ? 100 : 54, md: 54 } }}
        navbar={view === 'content' ? { width: 280, breakpoint: 'md', collapsed: { mobile: mobilePane !== 'files', desktop: helpNeedsRoom } } : undefined}
        aside={view === 'content' && (!structuredContent || helpOpen) ? { width: 420, breakpoint: 'md', collapsed: { mobile: !helpOpen && mobilePane !== 'inspector' } } : undefined}
        padding={0}
      >
        <AppShell.Header className="topbar">
          <Group h="100%" px="md" gap={0} justify="space-between" className="headerBar">
            <Group gap="md" h={53} wrap="nowrap" className="headerNav">
              <button type="button" className="brandButton" aria-label="Erethon overview" onClick={() => openPage('dashboard')}>
                <img src="https://erethon.de/favicon_32.png" alt="" className="brandIcon" />
                <span>Erethon</span>
              </button>
              <nav className="topNav" aria-label="Main" ref={topNav}>
                {PAGES.map(([id, label]) => (
                  <button key={id} type="button" className="topNavLink" aria-current={view === id ? 'page' : undefined} onClick={() => { if (view === id) return; if (id === 'content') void openContentType(selectedType); else openPage(id); }}>{label}</button>
                ))}
              </nav>
            </Group>
            <Button className="searchButton" size="xs" variant="default" leftSection={<IconSearch size={14} />} rightSection={<Kbd size="xs">Ctrl K</Kbd>} visibleFrom="xl" onClick={() => setQuickOpen(true)}>Search</Button>
            <ActionIcon className="searchButton" size="lg" variant="default" hiddenFrom="xl" aria-label="Search" title="Search (Ctrl+K)" onClick={() => setQuickOpen(true)}><IconSearch size={16} /></ActionIcon>
            {me.role === 'ADMIN' && <Tooltip label="User roles"><ActionIcon className="usersButton" size="lg" variant="subtle" aria-label="User roles" onClick={() => setUsersOpen(true)}><IconUsers size={18} /></ActionIcon></Tooltip>}
            {view === 'content' && <Group gap={6} wrap="nowrap" className="headerActions">
              <Button size="xs" hiddenFrom="md" variant={mobilePane === 'files' ? 'light' : 'subtle'} onClick={() => setMobilePane('files')}>Files</Button>
              <Button size="xs" hiddenFrom="md" variant={mobilePane === 'editor' ? 'light' : 'subtle'} onClick={() => setMobilePane('editor')}>Editor</Button>
              {!structuredContent && <Button size="xs" hiddenFrom="md" variant={mobilePane === 'inspector' ? 'light' : 'subtle'} onClick={() => setMobilePane('inspector')}>Details</Button>}
              {doc.parseError ? <Badge color="red">YAML error</Badge> : currentBuffer && bufferState(currentBuffer) !== 'clean' && <Badge color={STATE_COLORS[bufferState(currentBuffer)]}>{STATE_LABELS[bufferState(currentBuffer)]}</Badge>}
              {showGitButton && <Button size="xs" variant="subtle" onClick={() => { setGitOpen(true); void loadGitStatus(); }}>Git{gitStatus?.dirtyFiles?.length ? ` (${gitStatus.dirtyFiles.length})` : ''}</Button>}
              {(canEdit || isAuthor) && <Button size="xs" variant="subtle" onClick={() => setReviewOpen(true)}>{canEdit ? `Review${pendingReviews ? ` (${pendingReviews})` : ''}` : 'Submissions'}</Button>}
              {canEdit && !isDaedalus && <>
                <Tooltip label="Undo (Ctrl+Z)"><ActionIcon variant="subtle" size="lg" aria-label="Undo" disabled={!history.canUndo(historyKey)} onClick={() => travel('undo')}><IconArrowBackUp size={18} /></ActionIcon></Tooltip>
                <Tooltip label="Redo (Ctrl+Shift+Z)"><ActionIcon variant="subtle" size="lg" aria-label="Redo" disabled={!history.canRedo(historyKey)} onClick={() => travel('redo')}><IconArrowForwardUp size={18} /></ActionIcon></Tooltip>
              </>}
              <Tooltip label="Keyboard shortcuts (?)"><ActionIcon variant="subtle" size="lg" aria-label="Keyboard shortcuts" visibleFrom="xl" onClick={() => setShortcutsOpen(true)}><IconKeyboard size={18} /></ActionIcon></Tooltip>
              <Button size="xs" variant={helpOpen ? 'light' : 'subtle'} leftSection={<IconHelp size={16} />} aria-pressed={helpOpen} onClick={() => setHelpOpen(!helpOpen)}>Help</Button>
              <Button size="xs" variant="subtle" onClick={validate}>Validate</Button>
              <Button size="xs" variant="light" disabled={!canEdit || isDaedalus || unsavedBuffers.length === 0} loading={saving} onClick={() => void saveDraft()}>{unsavedBuffers.length > 1 ? `Save ${unsavedBuffers.length} drafts` : 'Save draft'}</Button>
              {isAuthor ? <Button size="xs" disabled={!canAuthorType || !selectedPath} onClick={() => void submitForReview()}>Submit for review</Button> :
              <Button size="xs" disabled={!canEdit} onClick={openPublish}>{isDaedalus ? 'Reload' : changedCount > 0 ? `Publish (${changedCount})` : 'Publish'}</Button>}
            </Group>}
          </Group>
        </AppShell.Header>

        {view === 'content' && <AppShell.Navbar className="sidebar">
          <Stack gap="xs" p="sm">
            <Select aria-label="Content type" searchable allowDeselect={false} maxDropdownHeight={480} value={selectedType} onChange={(value) => { void openContentType(value || 'quests'); }} data={typeOptions(types)} />
            <TextInput leftSection={<IconSearch size={16} />} aria-label={incidentsOpen ? 'Search incidents' : 'Search files'} placeholder={incidentsOpen ? 'Search incidents' : items.length ? `Search ${items.length} ${items.length === 1 ? 'file' : 'files'}` : 'Search files'} value={search} onChange={(event) => setSearch(event.currentTarget.value)} />
            {incidentsOpen ? <Button variant="light" leftSection={<IconPlus size={16} />} disabled={!canEdit} onClick={() => openIncident('+new')}>New incident</Button>
            : <Button variant="light" leftSection={<IconPlus size={16} />} disabled={!canEdit && !canAuthorType} onClick={() => isDaedalus ? daedalusUploadInput.current?.click() : (setCopyOf(null), setNewOpen(true))}>{isDaedalus ? 'Upload models' : 'New content'}</Button>}
            {isDaedalus && <input ref={daedalusUploadInput} hidden multiple type="file" accept=".bbmodel" onChange={(event) => void uploadDaedalusModels([...(event.currentTarget.files ?? [])])} />}
          </Stack>
          <Divider />
          {incidentsOpen ? <IncidentList yaml={yaml} chosen={doc.incident?.id ?? doc.patternRecipe ?? incident} search={search} messages={currentMessages} mark={currentBuffer && (isChanged(currentBuffer) || currentBuffer.draft) ? fileMarks.get(selectedPath) : undefined} disabled={!canEdit}
            onChoose={openIncident} onYamlChange={updateCurrentYaml} onDiscard={() => void askDiscard({ type: selectedType, path: selectedPath })} />
          : <ContentList
            type={selectedType}
            searching={Boolean(search.trim())}
            canCreate={!isDaedalus && (canEdit || canAuthorType)}
            onCopy={(item) => void beginCopy(item)}
            items={filteredItems}
            selectedPath={selectedPath}
            canManageFiles={canManageFiles}
            marks={fileMarks}
            loading={contentLoading}
            onOpen={(item) => { setMobilePane('editor'); void openItem(selectedType, item.path); }}
            onRevert={(item) => void askDiscard({ type: selectedType, path: item.path })}
            onMove={beginMove}
            onDelete={setDeleteTarget}
          />}
        </AppShell.Navbar>}

        <AppShell.Main className="workspace">
          {view === 'server'
            ? <ServerControlPage />
            : view === 'maps'
            ? <MapUpdatesPage role={me.role} onOpenServer={() => openPage('server')} notify={showToast} />
            : view === 'docs'
            ? <DocsPage slug={docsPage.slug} anchor={docsPage.anchor} />
            : view === 'locations'
            ? <NamedLocationsWorkspace canEdit={canEdit} worlds={assets.worlds} />
            : view === 'insights'
            ? <InsightsPage index={index} onOpenFile={(type, path) => void openFile(type, path)} />
            : view === 'balance'
            ? <BalanceWorkspace canEdit={canEdit} contentAccess={{ load: loadSecondaryContent, update: updateSecondaryContent }} overlays={changedBuffers.map(({ type, path, yaml, baseYaml }) => ({ type, path, yaml, baseYaml }))} />
            : view === 'dashboard'
            ? <Dashboard types={types} onOpenType={openContentType} drafts={drafts} index={index} onOpenFile={openFile} onOpenServer={() => openPage('server')} />
            : <div className="contentStage" aria-busy={contentLoading}>
                {contentLoading && <div className={`contentLoading ${yaml ? 'quick' : ''}`} role="status" aria-label="Loading content"><Loader size="sm" /></div>}
                {waiting && <WaitingNotice waiting={waiting} onChange={(next) => {
                  setWaiting(next);
                  if (next.groups.length === 0 && next.last?.content) setPublishedContent(next.last.content);
                  const problem = next.groups.length === 0 ? next.last?.errors[0] : undefined;
                  if (problem) showToast(`The server reported a problem while loading: ${problem.message || problem.title}`, 'error');
                }} />}
                {publishedContent && <ContentNotice content={publishedContent} onClose={() => setPublishedContent(undefined)} />}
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
                <VisualWorkspace selectedType={selectedType} selectedPath={selectedPath} selectedItem={selectedItem} yaml={yaml} baseYaml={baseYaml} catalog={graphCatalog} assets={graphAssets} disabled={!canEdit}
                  graph={{ incident, onIncident: openIncident, doc, contentId, selection, issues, sourceJump, onSelect: (next) => { setSelection(next); setAsideTab('edit'); if (next.kind !== 'root') setMobilePane('inspector'); }, onMutate: mutateDoc, notify: showToast }}
                  contentAccess={{ load: loadSecondaryContent, update: updateSecondaryContent, create: canEdit ? (type, path, content) => putBuffer(newBuffer(type, path, content)) : undefined }} files={listedItems} onYamlChange={updateCurrentYaml} onRefreshItems={() => refreshItems(selectedType)} onOpenPath={(path) => openItem(selectedType, path)}
                  onChecks={(checks) => { setMessages(checks.length > 0 ? checks : [{ title: 'Operation completed', message: 'No validation messages were reported.', location: selectedPath, severity: 'info' }]); if (checks.length > 0) setAsideTab('problems'); }} />
              </div>}
        </AppShell.Main>

        {view === 'content' && helpOpen && <AppShell.Aside className="inspector">
          <HelpPanel type={selectedType} label={typeLabel} step={selectedEntry && helpEntry && { category: selectedEntry.category, entry: helpEntry }} onClose={() => setHelpOpen(false)} />
        </AppShell.Aside>}
        {view === 'content' && !structuredContent && !helpOpen && <AppShell.Aside className="inspector">
          {contentLoading && <div className={`contentLoading ${yaml ? 'quick' : ''}`} />}
          <SidePanel tab={asideTab} onTab={setAsideTab} problems={currentMessages}
            edit={editableVisual && <IncidentFieldsProvider value={incidentFields}><EditPanel key={`${selectedPath} ${doc.incident?.id ?? ''}`} doc={doc} contentId={contentId} selection={selection} catalog={graphCatalog} names={names} issues={issues} disabled={!canEdit} assets={graphAssets} onMutate={mutateDoc} onSelect={setSelection} /></IncidentFieldsProvider>}
            checked={<ProblemList messages={currentMessages} checked={Boolean(currentBuffer?.check)} onNavigate={(message) => void goToCheck(message)} />}
            connections={<ConnectionList doc={doc} catalog={catalog} names={names} types={types} onOpenId={(type, id) => void openById(type, id)} />} />
        </AppShell.Aside>}
        <ShortcutHelp opened={shortcutsOpen} onClose={() => setShortcutsOpen(false)} />
        <ReviewQueueModal opened={reviewOpen} onClose={() => setReviewOpen(false)} canReview={canEdit} mayPublish={mayLoseProgress} onChanged={(queue) => { setReviewQueue(queue); void refreshItems(selectedType); }} />
        <QuickOpenWithDocs opened={quickOpen} onClose={() => setQuickOpen(false)} index={index} types={types} onIndex={setIndex} onOpenFile={(type, path) => void openFile(type, path)} onOpenType={(type) => void openContentType(type)}
          pages={PAGES.filter(([id]) => id !== 'content').map(([id, label]) => ({ label, open: () => openPage(id as Exclude<View, 'content'>) }))} />
        <NewContentDialog opened={newOpen} onClose={() => setNewOpen(false)} type={selectedType} typeLabel={types.find((type) => type.id === selectedType)?.label ?? 'content'} folder={folderOf(selectedPath)}
          items={listedItems} copyOf={copyOf} assets={assets} catalog={catalog} onCreate={createFile} />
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
          onShowPublished={() => { setPublishOpen(false); setPublishedOpen(true); }}
        />
        <PublishedChanges opened={publishedOpen} canEdit={canEdit} onClose={() => setPublishedOpen(false)} onRestored={(changes, next) => void afterRestore(changes, next)} />
        <ConflictModal open={conflict} onClose={() => setConflict(null)} onKeepMine={() => void solveConflict(true)} onTakeTheirs={() => void solveConflict(false)} />
        <ProgressModal losses={progressQuestion?.losses ?? null} onAnswer={(publish) => progressQuestion?.answer(publish)} />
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
        <GitModal
          opened={gitOpen}
          onClose={() => setGitOpen(false)}
          me={me}
          status={gitStatus}
          onRefresh={() => loadGitStatus(true)}
          onPush={async (commitMessage) => {
            const result = await api<GitStatus>('/api/git/push', { method: 'POST', body: JSON.stringify({ commitMessage }) });
            setGitStatus(result);
            setMessages(result.errors?.length ? result.errors : [{ title: 'Git push complete', message: result.lastCommit ? `Pushed ${result.lastCommit}` : 'No Git changes needed a commit.', location: result.branch }]);
            return result;
          }}
          onPreviewPull={() => api<GitPullPreview>('/api/git/pull/preview', { method: 'POST', body: '' })}
          onUndoPull={async () => {
            const result = await api<GitStatus & { skipped?: string[] }>('/api/git/pull/undo', { method: 'POST', body: '' });
            setGitStatus(result);
            setMessages(result.errors?.length ? result.errors : [{ title: 'Pull undone', message: result.skipped?.length ? `Edited since the pull and left alone: ${result.skipped.join(', ')}` : 'The server has the files from before the pull again.', location: result.branch }]);
            if (!result.errors?.length) setBuffers({});
            return result;
          }}
          onPull={async (replaceUnsaved) => {
            const result = await api<GitStatus>('/api/git/pull', { method: 'POST', body: JSON.stringify({ replaceUnsaved }) });
            setGitStatus(result);
            if (result.errors?.length) {
              setMessages(result.errors);
              return result;
            }
            setBuffers({});
            setMessages([{ title: 'Git pull complete', message: `The server has the changes of ${result.branch} up to ${result.lastPullCommit || 'the remote head'}.`, location: result.branch }]);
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
          <UsersModal opened={usersOpen} onClose={() => setUsersOpen(false)} ownId={me.playerId} />
        )}
      </AppShell>
      </InsightsContext.Provider>
      </DraftProvider>
      </DocsProvider>
      </InGameProvider>
    </MantineProvider>
  );
}

/** The search over everything also finds the pages of the docs. */
function QuickOpenWithDocs({ pages, ...props }: ComponentProps<typeof QuickOpen>) {
  const { entries, openPage } = useDocs();
  const docs = useMemo(() => docsTree(entries ?? []).map(({ entry }) => ({ label: entry.title, hint: 'Docs', open: () => openPage(entry.slug) })), [entries, openPage]);
  return <QuickOpen {...props} pages={[...pages, ...docs]} />;
}

const docsAddress = (page: string) => page.startsWith('+') ? page : cleanSlug(page);

function decodeAnchor(anchor: string) {
  try {
    return decodeURIComponent(anchor);
  } catch {
    return anchor;
  }
}

function eventIdFromPath(path: string) {
  return path.split(/[\\/]/).at(-1)?.replace(/\.ya?ml$/i, '') ?? '';
}

const errorText = (error: unknown) => error instanceof Error ? error.message : String(error);
