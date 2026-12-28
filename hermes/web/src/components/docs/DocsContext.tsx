import { createContext, useContext, type ReactNode } from 'react';
import { useCallback, useEffect, useMemo, useState } from 'react';
import { api } from '../../api/client';
import type { IndexEntry } from '../../model/contentIndex';
import type { DocsEntry, DocsReference, LinkedView } from '../../model/docs';

type DocsState = {
  entries: DocsEntry[] | null;
  /** Why there are no pages. */
  error: string;
  canEdit: boolean;
  index: IndexEntry[];
  topics: Array<{ group: string; items: Array<{ value: string; label: string }> }>;
  refresh: () => Promise<void>;
  openPage: (slug: string, anchor?: string) => void;
  /** Without a path it opens the list of that type. */
  openFile: (type: string, path: string) => void;
  openView: (view: LinkedView) => void;
  notify: (message: string, tone?: 'success' | 'error') => void;
};

const DocsContext = createContext<DocsState>({ entries: null, error: '', canEdit: false, index: [], topics: [], refresh: async () => undefined, openPage: () => undefined, openFile: () => undefined, openView: () => undefined, notify: () => undefined });
export const useDocs = () => useContext(DocsContext);

export function DocsProvider({ active, children, ...rest }: Omit<DocsState, 'entries' | 'error' | 'refresh'> & { active: boolean; children: ReactNode }) {
  const [entries, setEntries] = useState<DocsEntry[] | null>(null);
  const [error, setError] = useState('');
  const refresh = useCallback(async () => {
    try {
      setEntries(await api<DocsEntry[]>('/api/docs'));
      setError('');
    } catch (problem) {
      setError(problem instanceof Error ? problem.message : String(problem));
    }
  }, []);
  useEffect(() => { if (active) void refresh(); }, [active]);
  const value = useMemo(() => ({ entries, error, refresh, ...rest }), [entries, error, refresh, ...Object.values(rest)]);
  return <DocsContext.Provider value={value}>{children}</DocsContext.Provider>;
}

let reference: Promise<DocsReference> | undefined;

/** The components that the server knows. They only change with a restart, so they are loaded once. */
export function useReference(wanted = true) {
  const [loaded, setLoaded] = useState<DocsReference | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    if (!wanted) return;
    let gone = false;
    reference ??= api<DocsReference>('/api/docs/reference');
    reference.then((value) => { if (!gone) setLoaded(value); }).catch((problem) => {
      reference = undefined;
      if (!gone) setError(problem instanceof Error ? problem.message : String(problem));
    });
    return () => { gone = true; };
  }, [wanted]);
  return { reference: loaded, error };
}
