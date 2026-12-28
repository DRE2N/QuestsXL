import { useEffect, useMemo, useRef, useState } from 'react';
import { ActionIcon, Button, Code, CopyButton, Group, Loader, Menu, Modal, Stack, Text, TextInput } from '@mantine/core';
import { IconArrowDown, IconArrowUp, IconChevronRight, IconDotsVertical, IconHistory, IconLink, IconPencil, IconPlus, IconRobot, IconSearch, IconTrash } from '@tabler/icons-react';
import { api } from '../../api/client';
import { PUBLIC_PAGES, REFERENCES, docsSlug, docsTrail, docsTree, pageLink, readDraft, writeDraft, type DocsDraft, type DocsEntry, type DocsHit, type DocsPage as Page } from '../../model/docs';
import { timeAgo } from '../../model/editBuffers';
import { DiffView } from '../drafts/DiffView';
import { useDocs } from './DocsContext';
import { DocsEditor } from './DocsEditor';
import { DocsReferencePage } from './DocsReference';
import { DocsText, docsHeadings } from './DocsText';
import { draftOf, useDocsPage } from './useDocsPage';
import './docs.css';

/** The draft of a page that has no address before it is saved. */
const NEW = '+new';
const errorText = (error: unknown) => error instanceof Error ? error.message : String(error);

/** The documentation of the team: the contents on the left and one page. */
export function DocsPage({ slug, anchor }: { slug: string; anchor: string }) {
  const { entries, error, canEdit, openPage } = useDocs();
  const [query, setQuery] = useState('');
  const [hits, setHits] = useState<DocsHit[] | null>(null);
  const [toolsOpen, setToolsOpen] = useState(false);
  const [deletedOpen, setDeletedOpen] = useState(false);
  const rows = useMemo(() => docsTree(entries ?? []), [entries]);
  const [open, setOpen] = useState<Set<string>>(new Set());
  const main = useRef<HTMLDivElement>(null);
  const trail = useMemo(() => new Set(docsTrail(entries ?? [], slug).map((entry) => entry.slug)), [entries, slug]);
  useEffect(() => { setOpen((current) => new Set([...current, ...trail, slug])); }, [trail, slug]);
  useEffect(() => { if (!anchor) main.current?.scrollTo(0, 0); }, [slug]);
  useEffect(() => {
    const text = query.trim();
    if (!text) { setHits(null); return; }
    let gone = false;
    const timer = window.setTimeout(() => void api<DocsHit[]>(`/api/docs/search?q=${encodeURIComponent(text)}`).then((found) => { if (!gone) setHits(found); }).catch(() => undefined), 180);
    return () => { gone = true; window.clearTimeout(timer); };
  }, [query]);

  if (!entries) return error
    ? <div className="docsMissing"><h1>Docs</h1><p>{error === 'Not found' || error === 'Not Found' ? 'The docs are only in the online Hermes.' : error}</p><Button component="a" href="https://hermes.erethon.de/?view=docs" target="_blank" rel="noreferrer" variant="light">Open the online docs</Button></div>
    : <div className="docsMissing"><Loader size="sm" /></div>;

  const visible = rows.filter(({ entry }) => docsTrail(entries, entry.slug).every((above) => open.has(above.slug)));
  const toggle = (id: string) => setOpen((current) => { const next = new Set(current); if (!next.delete(id)) next.add(id); return next; });
  const deleted = entries.filter((entry) => entry.deleted && !entry.slug.startsWith('ref-'));
  const reference = REFERENCES.some((entry) => entry.slug === slug);
  const item = (id: string, title: string, depth: number, children: number) => (
    <li key={id} style={{ paddingLeft: depth * 14 }}>
      {children > 0 ? <button type="button" className="docsFold" aria-label={open.has(id) ? `Close ${title}` : `Open ${title}`} aria-expanded={open.has(id)} onClick={() => toggle(id)}><IconChevronRight size={14} /></button> : <span className="docsFold" />}
      <a href={pageLink(id)} aria-current={id === slug ? 'page' : undefined} onClick={(event) => { if (event.ctrlKey || event.metaKey || event.shiftKey) return; event.preventDefault(); openPage(id); }}>{title}</a>
    </li>
  );
  return (
    <div className={`docsLayout ${slug ? '' : 'contents'}`}>
      <nav className="docsNav" aria-label="Contents">
        <TextInput aria-label="Search the docs" placeholder="Search the docs" leftSection={<IconSearch size={16} />} value={query} onChange={(event) => setQuery(event.currentTarget.value)} />
        {canEdit && <Button variant="light" leftSection={<IconPlus size={16} />} onClick={() => {
          const below = reference ? '' : slug;
          if (!readDraft(NEW)) writeDraft(NEW, { title: '', body: '', parent: entries.some((entry) => entry.slug === below) ? below : '', topics: [], version: 0 });
          openPage(NEW);
        }}>New page</Button>}
        {hits ? <div className="docsHits">
          {hits.map((hit) => {
            const component = REFERENCES.find(({ category }) => hit.slug.startsWith(`ref-${category}-`));
            return <button key={hit.slug} type="button" onClick={() => component ? openPage(component.slug, hit.slug.slice(`ref-${component.category}-`.length)) : openPage(hit.slug)}><b>{hit.title}</b><small>{hit.snippet}</small></button>;
          })}
          {hits.length === 0 && <p className="emptyNote">Nothing found.</p>}
        </div> : <>
          <ul>{visible.map(({ entry, depth, children }) => item(entry.slug, entry.title, depth, children))}</ul>
          <h2>QuestsXL reference</h2>
          <ul>{REFERENCES.map((entry) => item(entry.slug, entry.title, 0, 0))}</ul>
          <footer>
            {canEdit && deleted.length > 0 && <button type="button" onClick={() => setDeletedOpen(true)}><IconTrash size={14} />Deleted pages</button>}
            <button type="button" onClick={() => setToolsOpen(true)}><IconRobot size={14} />Link for AI tools</button>
          </footer>
        </>}
      </nav>
      <main className="docsMain" ref={main}>
        <button type="button" className="docsBack" onClick={() => openPage('')}>Contents</button>
        {reference ? <DocsReferencePage slug={slug} anchor={anchor} /> : slug === NEW ? <NewPage /> : slug ? <OnePage key={slug} slug={slug} anchor={anchor} /> : <Start rows={rows} />}
      </main>
      <AiLink opened={toolsOpen} onClose={() => setToolsOpen(false)} />
      <DeletedPages opened={deletedOpen} pages={deleted} onClose={() => setDeletedOpen(false)} />
    </div>
  );
}

/** The latest changes, for those who did not come for a certain page. */
function Start({ rows }: { rows: ReturnType<typeof docsTree> }) {
  const { openPage } = useDocs();
  const latest = rows.map(({ entry }) => entry).sort((left, right) => right.updatedAt.localeCompare(left.updatedAt)).slice(0, 8);
  return <article className="docsPage"><header className="docsHead"><h1>Docs</h1></header>
    {latest.length === 0 ? <p className="emptyNote">There are no pages yet.</p> : <><h2>Last changed</h2>
      {latest.map((entry) => <button key={entry.slug} type="button" className="categoryLink" onClick={() => openPage(entry.slug)}>{entry.title}<small>{entry.updatedBy}, {timeAgo(entry.updatedAt)}</small></button>)}</>}
  </article>;
}

function NewPage() {
  const { entries, canEdit, openPage, refresh, notify } = useDocs();
  const [draft, setDraft] = useState<DocsDraft | undefined>(() => readDraft(NEW));
  const [saving, setSaving] = useState(false);
  if (!canEdit || !draft) return <p className="emptyNote">There is nothing to write here.</p>;
  const change = (next: DocsDraft) => { writeDraft(NEW, next); setDraft(next); };
  const save = async () => {
    if (saving || !draft.title.trim()) return;
    setSaving(true);
    try {
      const page = await api<Page>(`/api/docs/page/${docsSlug(draft.title, entries ?? [])}`, { method: 'PUT', body: JSON.stringify({ ...draft, version: 0 }) });
      writeDraft(NEW, null);
      await refresh();
      openPage(page.slug);
    } catch (error) {
      notify(`The page could not be saved: ${errorText(error)}`, 'error');
      setSaving(false);
    }
  };
  return <DocsEditor slug={NEW} draft={draft} saving={saving} onChange={change} onSave={() => void save()} onCancel={() => { writeDraft(NEW, null); openPage(''); }} />;
}

function OnePage({ slug, anchor }: { slug: string; anchor: string }) {
  const { entries, canEdit, openPage, refresh, notify } = useDocs();
  const { page, missing, error, draft, saving, theirs, change, save, load, setTheirs } = useDocsPage(slug);
  const [versionsOpen, setVersionsOpen] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const headings = useMemo(() => page ? docsHeadings(page.body).filter(({ level }) => level <= 3) : [], [page]);
  if (missing || page?.deleted) return <div className="docsMissing"><h1>This page does not exist</h1><p>{page?.deleted ? `${page.updatedBy} deleted it ${timeAgo(page.updatedAt)}.` : 'The link may be old. The search finds pages by their text.'}</p></div>;
  if (error) return <p className="docsMeta">{error}</p>;
  if (!page) return <Loader size="sm" />;
  if (draft && canEdit) {
    return <>
      {(theirs ?? (draft.version !== page.version ? page : null)) && <div className="docsNotice" role="alert">
        <span>{(theirs ?? page).updatedBy} changed this page {timeAgo((theirs ?? page).updatedAt)}, after you started.</span>
        <Button size="compact-xs" variant="light" onClick={() => void save(draft, (theirs ?? page).version)}>Save mine instead</Button>
        <Button size="compact-xs" variant="subtle" onClick={() => { change(null); setTheirs(null); void load(); }}>Take theirs</Button>
        <details><summary>Show the difference</summary><DiffView before={(theirs ?? page).body} after={draft.body} /></details>
      </div>}
      <DocsEditor slug={slug} draft={draft} saving={saving} onChange={change} onSave={() => void save(draft)} onCancel={() => { change(null); setTheirs(null); }} />
    </>;
  }
  const siblings = docsTree(entries ?? []).map(({ entry }) => entry).filter((entry) => entry.parent === page.parent);
  const place = siblings.findIndex((entry) => entry.slug === slug);
  const move = async (by: number) => {
    const slugs = siblings.map((entry) => entry.slug);
    [slugs[place], slugs[place + by]] = [slugs[place + by], slugs[place]];
    try {
      await api('/api/docs/order', { method: 'PUT', body: JSON.stringify({ parent: page.parent, slugs }) });
      await refresh();
    } catch (problem) {
      notify(`The page could not be moved: ${errorText(problem)}`, 'error');
    }
  };
  const remove = async () => {
    try {
      await api(`/api/docs/page/${slug}`, { method: 'DELETE' });
      setDeleting(false);
      await refresh();
      openPage(page.parent);
      notify('Page deleted. It can be restored under “Deleted pages”.');
    } catch (problem) {
      notify(`The page could not be deleted: ${errorText(problem)}`, 'error');
    }
  };
  const trail = docsTrail(entries ?? [], slug);
  const below = docsTree(entries ?? []).map(({ entry }) => entry).filter((entry) => entry.parent === slug);
  return (
    <div className="docsReading">
      <article className="docsPage">
        {trail.length > 0 && <nav className="docsTrail" aria-label="Where this page is">{trail.map((entry) => <button key={entry.slug} type="button" onClick={() => openPage(entry.slug)}>{entry.title}</button>)}</nav>}
        <header className="docsHead">
          <h1>{page.title}</h1>
          <Group gap={4} wrap="nowrap">
            {canEdit && <Button size="xs" variant="light" leftSection={<IconPencil size={15} />} onClick={() => change(draftOf(page))}>Edit</Button>}
            <Menu position="bottom-end">
              <Menu.Target><ActionIcon variant="subtle" size="lg" aria-label="More for this page"><IconDotsVertical size={17} /></ActionIcon></Menu.Target>
              <Menu.Dropdown>
                <Menu.Item leftSection={<IconLink size={15} />} onClick={() => void navigator.clipboard.writeText(`${window.location.origin}/${pageLink(slug)}`).then(() => notify('Link copied.'))}>Copy link</Menu.Item>
                <Menu.Item leftSection={<IconHistory size={15} />} onClick={() => setVersionsOpen(true)}>Older versions</Menu.Item>
                {canEdit && <>
                  <Menu.Item leftSection={<IconArrowUp size={15} />} disabled={place <= 0} onClick={() => void move(-1)}>Move up</Menu.Item>
                  <Menu.Item leftSection={<IconArrowDown size={15} />} disabled={place < 0 || place === siblings.length - 1} onClick={() => void move(1)}>Move down</Menu.Item>
                  <Menu.Divider />
                  <Menu.Item color="red" leftSection={<IconTrash size={15} />} onClick={() => setDeleting(true)}>Delete</Menu.Item>
                </>}
              </Menu.Dropdown>
            </Menu>
          </Group>
        </header>
        <p className="docsMeta">Changed {timeAgo(page.updatedAt)} by {page.updatedBy}{PUBLIC_PAGES.has(slug) && '. Everybody can read this page without an account.'}</p>
        {page.body ? <DocsText body={page.body} anchor={anchor} /> : below.length === 0 && <p className="emptyNote">There is no text yet.</p>}
        {below.length > 0 && <section className="docsBelow"><h2>In this section</h2>{below.map((entry) => <button key={entry.slug} type="button" className="categoryLink" onClick={() => openPage(entry.slug)}>{entry.title}</button>)}</section>}
      </article>
      {headings.length > 2 && <nav className="docsOutline" aria-label="On this page"><b>On this page</b>{headings.map((heading) => <a key={heading.id} href={pageLink(slug, heading.id)} className={`level${heading.level}`} onClick={(event) => { event.preventDefault(); openPage(slug, heading.id); }}>{heading.text}</a>)}</nav>}
      <Versions opened={versionsOpen} page={page} canEdit={canEdit} onClose={() => setVersionsOpen(false)} onRestore={async (version) => { if (await save({ ...draftOf(page), title: version.title, body: version.body })) { setVersionsOpen(false); notify('Older version restored.'); } }} />
      <Modal opened={deleting} onClose={() => setDeleting(false)} title="Delete page"><Stack>
        <Text>Delete “{page.title}”?{below.length > 0 && ' The pages below it stay and move up.'}</Text>
        <Group justify="flex-end"><Button variant="subtle" onClick={() => setDeleting(false)}>Cancel</Button><Button color="red" onClick={() => void remove()}>Delete</Button></Group>
      </Stack></Modal>
    </div>
  );
}

type Version = { version: number; title: string; author: string; savedAt: string };

function Versions({ opened, page, canEdit, onClose, onRestore }: { opened: boolean; page: Page; canEdit: boolean; onClose: () => void; onRestore: (version: Version & { body: string }) => Promise<void> }) {
  const [list, setList] = useState<Version[]>([]);
  const [chosen, setChosen] = useState<(Version & { body: string }) | null>(null);
  const [error, setError] = useState('');
  const show = async (version: number) => {
    try {
      setChosen(await api(`/api/docs/page/${page.slug}/versions/${version}`));
    } catch (problem) {
      setError(errorText(problem));
    }
  };
  useEffect(() => {
    if (!opened) return;
    setChosen(null);
    setError('');
    void api<Version[]>(`/api/docs/page/${page.slug}/versions`).then((versions) => {
      setList(versions);
      if (versions[1]) void show(versions[1].version);
    }).catch((problem) => setError(errorText(problem)));
  }, [opened, page.version]);
  return (
    <Modal opened={opened} onClose={onClose} title={`Older versions of “${page.title}”`} size="90%">
      {error && <Text size="sm" c="red">{error}</Text>}
      <div className="docsVersions">
        <nav aria-label="Versions">{list.map((entry) => <button key={entry.version} type="button" aria-current={entry.version === chosen?.version} onClick={() => void show(entry.version)}>{timeAgo(entry.savedAt)}<small>{entry.author}{entry.version === page.version ? ', current' : ''}</small></button>)}</nav>
        {chosen ? <div>
          <Group justify="space-between" mb="sm"><Text size="sm" c="dimmed">What changed from this version to the current one</Text>
            {canEdit && chosen.version !== page.version && <Button size="xs" onClick={() => void onRestore(chosen)}>Restore this version</Button>}</Group>
          <DiffView before={`# ${chosen.title}\n\n${chosen.body}`} after={`# ${page.title}\n\n${page.body}`} />
        </div> : list.length === 1 && <p className="emptyNote">This page has no older versions.</p>}
      </div>
    </Modal>
  );
}

function DeletedPages({ opened, pages, onClose }: { opened: boolean; pages: DocsEntry[]; onClose: () => void }) {
  const { refresh, openPage, notify } = useDocs();
  const restore = async (slug: string) => {
    try {
      const page = await api<Page>(`/api/docs/page/${slug}`);
      await api(`/api/docs/page/${slug}`, { method: 'PUT', body: JSON.stringify(draftOf(page)) });
      await refresh();
      onClose();
      openPage(slug);
    } catch (error) {
      notify(`The page could not be restored: ${errorText(error)}`, 'error');
    }
  };
  return <Modal opened={opened} onClose={onClose} title="Deleted pages"><Stack gap="xs">
    {pages.map((page) => <Group key={page.slug} justify="space-between" wrap="nowrap"><div><Text>{page.title}</Text><Text size="xs" c="dimmed">{page.updatedBy}, {timeAgo(page.updatedAt)}</Text></div><Button size="xs" variant="light" onClick={() => void restore(page.slug)}>Restore</Button></Group>)}
  </Stack></Modal>;
}

/** An address that AI tools can read without a login. */
function AiLink({ opened, onClose }: { opened: boolean; onClose: () => void }) {
  const [url, setUrl] = useState('');
  const [error, setError] = useState('');
  useEffect(() => { if (!opened) { setUrl(''); setError(''); } }, [opened]);
  const create = async () => {
    try {
      const { key } = await api<{ key: string }>('/api/docs/key', { method: 'POST', body: '{}' });
      setUrl(`${window.location.origin}/llms.txt?key=${key}`);
    } catch (problem) {
      setError(errorText(problem));
    }
  };
  return <Modal opened={opened} onClose={onClose} title="Link for AI tools"><Stack>
    <Text size="sm">Claude and similar tools can read all pages with this link. Whoever has it can read them too, so keep it in the team. A new link replaces your old one.</Text>
    {url ? <><Code block>{url}</Code><CopyButton value={url}>{({ copied, copy }) => <Button onClick={copy}>{copied ? 'Copied' : 'Copy link'}</Button>}</CopyButton></> : <Button onClick={() => void create()}>Create link</Button>}
    {error && <Text size="sm" c="red">{error}</Text>}
  </Stack></Modal>;
}
