import { useEffect, useMemo, useRef, useState } from 'react';
import { Button, TextInput } from '@mantine/core';
import { IconPencil, IconSearch } from '@tabler/icons-react';
import type { ComponentEntry, EntryCategory } from '../../api/types';
import { REFERENCES, componentsOf, noteSlug } from '../../model/docs';
import { timeAgo } from '../../model/editBuffers';
import { componentLabel } from '../../model/labels';
import { useDocs, useReference } from './DocsContext';
import { DocsEditor } from './DocsEditor';
import { DocsText, scrollToAnchor } from './DocsText';
import { draftOf, useDocsPage } from './useDocsPage';

/** A page made from what the server knows, with remarks of the team. */
export function DocsReferencePage({ slug, anchor }: { slug: string; anchor: string }) {
  const { category, title } = REFERENCES.find((entry) => entry.slug === slug)!;
  const { reference, error } = useReference();
  const [query, setQuery] = useState('');
  const host = useRef<HTMLDivElement>(null);
  const entries = componentsOf(reference, category);
  const words = query.toLowerCase().split(/\s+/).filter(Boolean);
  const shown = useMemo(() => entries.filter((entry) => words.every((word) => `${entry.id} ${componentLabel(category, entry.id)} ${entry.description}`.toLowerCase().includes(word))), [entries, query]);
  useEffect(() => setQuery(''), [slug, anchor]);
  useEffect(() => { if (anchor && reference) scrollToAnchor(host.current, anchor); }, [anchor, reference, slug]);
  return (
    <article className="docsPage" ref={host}>
      <header className="docsHead"><h1>{title}</h1></header>
      {reference && <p className="docsMeta">{reference.live ? 'Taken from the running server.' : reference.updatedAt ? `The server does not answer. This is how it was ${timeAgo(reference.updatedAt)}.` : 'The server has not answered yet, so there is nothing to show.'}</p>}
      {error && <p className="docsMeta">{error}</p>}
      {entries.length > 0 && <TextInput aria-label={`Search ${title.toLowerCase()}`} placeholder={`Search ${entries.length} ${title.toLowerCase()}`} leftSection={<IconSearch size={16} />} value={query} onChange={(event) => setQuery(event.currentTarget.value)} mb="lg" />}
      {shown.map((entry) => <section key={entry.id} id={entry.id} className="docsComponent"><ComponentHelp category={category} entry={entry} /></section>)}
      {entries.length > 0 && shown.length === 0 && <p className="emptyNote">Nothing found.</p>}
    </article>
  );
}

export function ComponentHelp({ category, entry }: { category: EntryCategory; entry: ComponentEntry }) {
  const example = entry.longExample?.length ? entry.longExample.join('\n') : '';
  return <>
    <h2>{componentLabel(category, entry.id)} <code>{entry.id}</code></h2>
    {entry.description && <p>{entry.description}</p>}
    {entry.params.length > 0 && <dl className="docsFields">
      {entry.params.map((param) => <div key={param.name}>
        <dt><code>{param.name}</code>{param.required && <small>required</small>}</dt>
        <dd>{param.description}{param.defaultValue && <span> (default <code>{param.defaultValue}</code>)</span>}</dd>
      </div>)}
    </dl>}
    {entry.shortExample && entry.shortExample !== '<no short syntax>' && <pre className="docsExample">{entry.shortExample}</pre>}
    {example && <pre className="docsExample">{example}</pre>}
    <Remark category={category} id={entry.id} />
  </>;
}

function Remark({ category, id }: { category: EntryCategory; id: string }) {
  const { entries, canEdit } = useDocs();
  const slug = noteSlug(category, id);
  const known = entries?.find((entry) => entry.slug === slug);
  const exists = Boolean(known && !known.deleted);
  const { page, draft, saving, theirs, change, save, setTheirs } = useDocsPage(slug, exists);
  const start = () => change(page && !page.deleted ? draftOf(page) : { title: id, body: '', parent: '', topics: [], version: known?.version ?? 0 });
  if (draft && canEdit) {
    return <>
      {theirs && <div className="docsNotice" role="alert"><span>{theirs.updatedBy} changed this remark in the meantime.</span>
        <Button size="compact-xs" variant="light" onClick={() => void save(draft, theirs.version)}>Replace it with mine</Button>
        <Button size="compact-xs" variant="subtle" onClick={() => { change(draftOf(theirs)); setTheirs(null); }}>Take theirs</Button></div>}
      <DocsEditor key={slug} slug={slug} draft={draft} placed={false} saving={saving} onChange={change} onSave={() => void save(draft)} onCancel={() => change(null)} />
    </>;
  }
  return <>
    {page && !page.deleted && <div className="docsRemark"><DocsText body={page.body} /></div>}
    {canEdit && <Button className="docsAdd" size="compact-xs" variant="subtle" leftSection={<IconPencil size={14} />} disabled={exists && !page} onClick={start}>{exists ? 'Edit remark' : 'Add a remark'}</Button>}
  </>;
}
