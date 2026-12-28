import { Button, MantineProvider } from '@mantine/core';
import { useEffect, useState, type ReactNode } from 'react';
import { api } from '../../api/client';
import { theme } from '../../theme';
import type { LinkedView } from '../../model/docs';
import { DocsProvider } from './DocsContext';
import { DocsText } from './DocsText';

/** A page for people without an account. Every link to the rest of Hermes leads to the login first. */
export function PublicPage({ slug, anchor, login, openPage, openFile, openView }: { slug: string; anchor: string; login: ReactNode; openPage: (slug: string, anchor?: string) => void; openFile: (type: string, path: string) => void; openView: (view: LinkedView) => void }) {
  const [page, setPage] = useState<{ title: string; body: string } | null>(null);
  const [wantsLogin, setWantsLogin] = useState(false);
  useEffect(() => {
    api<{ title: string; body: string }>(`/api/docs/public/${slug}`).then(setPage).catch(() => setWantsLogin(true));
  }, [slug]);
  if (wantsLogin) return login;
  return (
    <MantineProvider theme={theme} forceColorScheme="dark">
      <div className="docsPublic">
        <header><img src="https://erethon.de/favicon_32.png" alt="" className="brandIcon" /><b>Erethon</b><Button size="xs" variant="default" onClick={() => setWantsLogin(true)}>Anmelden</Button></header>
        {page && <DocsProvider active={false} canEdit={false} index={[]} topics={[]} openPage={openPage} openFile={(type, path) => { openFile(type, path); setWantsLogin(true); }} openView={(view) => { openView(view); setWantsLogin(true); }} notify={() => undefined}>
          <article className="docsPage"><div className="docsHead"><h1>{page.title}</h1></div><DocsText body={page.body} anchor={anchor} /></article>
        </DocsProvider>}
      </div>
    </MantineProvider>
  );
}
