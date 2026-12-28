import { useEffect, useState } from 'react';
import { ActionIcon, Button, Loader, ScrollArea } from '@mantine/core';
import { IconExternalLink, IconX } from '@tabler/icons-react';
import type { ComponentEntry, EntryCategory } from '../../api/types';
import { docsTree, writeDraft } from '../../model/docs';
import { useDocs } from './DocsContext';
import { ComponentHelp } from './DocsReference';
import { DocsText } from './DocsText';
import { useDocsPage } from './useDocsPage';

/** The docs beside an editor: about the selected step, and the pages for this kind of content. */
export function HelpPanel({ type, label, step, onClose }: { type: string; label: string; step?: { category: EntryCategory; entry: ComponentEntry }; onClose: () => void }) {
  const { entries, error, canEdit, openPage } = useDocs();
  const pages = docsTree(entries ?? []).map(({ entry }) => entry).filter((entry) => entry.topics.includes(type));
  const [chosen, setChosen] = useState('');
  useEffect(() => setChosen(''), [type]);
  const shown = pages.find((entry) => entry.slug === chosen) ?? (step ? undefined : pages[0]);
  return (
    <div className="docsHelp">
      <header><h2>Help</h2><ActionIcon variant="subtle" aria-label="Close help" onClick={onClose}><IconX size={17} /></ActionIcon></header>
      {(pages.length > 1 || (step && pages.length > 0)) && <nav aria-label="Pages">
        {step && <button type="button" aria-current={!shown} onClick={() => setChosen('')}>Selected step</button>}
        {pages.map((entry) => <button key={entry.slug} type="button" aria-current={entry === shown} onClick={() => setChosen(entry.slug)}>{entry.title}</button>)}
      </nav>}
      <ScrollArea className="docsHelpBody" type="auto">
        {shown ? <HelpPage key={shown.slug} slug={shown.slug} /> : step ? <section className="docsComponent"><ComponentHelp key={`${step.category}:${step.entry.id}`} {...step} /></section>
          : !entries ? error ? <p className="emptyNote">The docs are not available: {error}</p> : <Loader size="sm" />
          : <><p className="emptyNote">There is no page about {label} yet.</p>
            {canEdit && <Button mt="sm" size="xs" variant="light" onClick={() => { writeDraft('+new', { title: label, body: '', parent: '', topics: [type], version: 0 }); openPage('+new'); }}>Write one</Button>}</>}
      </ScrollArea>
    </div>
  );
}

function HelpPage({ slug }: { slug: string }) {
  const { openPage } = useDocs();
  const { page, error } = useDocsPage(slug);
  if (error) return <p className="emptyNote">{error}</p>;
  if (!page) return <Loader size="sm" />;
  return <><div className="docsHelpTitle"><h1>{page.title}</h1><Button size="compact-xs" variant="subtle" leftSection={<IconExternalLink size={14} />} onClick={() => openPage(slug)}>Open in Docs</Button></div><DocsText body={page.body} /></>;
}
