import { useCallback, useEffect, useState } from 'react';
import { api } from '../../api/client';
import { readDraft, writeDraft, type DocsDraft, type DocsPage } from '../../model/docs';
import { useDocs } from './DocsContext';

const isMissing = (error: unknown) => error instanceof Error && error.message === 'This page does not exist.';

/** One page and what is typed for it. `missing` is set if there is no such page yet. */
export function useDocsPage(slug: string, wanted = true) {
  const { refresh, notify } = useDocs();
  const [page, setPage] = useState<DocsPage | null>(null);
  const [missing, setMissing] = useState(false);
  const [error, setError] = useState('');
  const [draft, setDraft] = useState<DocsDraft | undefined>();
  const [saving, setSaving] = useState(false);
  const [theirs, setTheirs] = useState<DocsPage | null>(null);

  const load = useCallback(async () => {
    try {
      setPage(await api<DocsPage>(`/api/docs/page/${encodeURIComponent(slug)}`));
      setMissing(false);
      setError('');
    } catch (problem) {
      setPage(null);
      setMissing(isMissing(problem));
      setError(isMissing(problem) ? '' : problem instanceof Error ? problem.message : String(problem));
    }
  }, [slug]);
  useEffect(() => {
    setPage(null);
    setMissing(false);
    setError('');
    setTheirs(null);
    setDraft(readDraft(slug));
    if (slug && wanted) void load();
  }, [slug, wanted]);

  const change = (next: DocsDraft | null) => {
    writeDraft(slug, next);
    setDraft(next ?? undefined);
  };
  /** @return whether it was saved */
  const save = async (from: DocsDraft, version = from.version) => {
    if (saving) return false;
    setSaving(true);
    try {
      const response = await fetch(`/api/docs/page/${encodeURIComponent(slug)}`, { method: 'PUT', credentials: 'include', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ ...from, version }) });
      const result = await response.json().catch(() => ({}));
      if (response.status === 409 && result.page) {
        setTheirs(result.page);
        return false;
      }
      if (!response.ok) throw new Error(result.error || response.statusText);
      setPage(result);
      setMissing(false);
      setTheirs(null);
      change(null);
      await refresh();
      return true;
    } catch (problem) {
      notify(`The page could not be saved: ${problem instanceof Error ? problem.message : String(problem)}`, 'error');
      return false;
    } finally {
      setSaving(false);
    }
  };
  return { page, missing, error, draft, saving, theirs, change, save, load, setTheirs };
}

export const draftOf = ({ title, body, parent, topics, version }: DocsPage): DocsDraft => ({ title, body, parent, topics, version });
