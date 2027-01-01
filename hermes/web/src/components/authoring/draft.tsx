import { createContext, useContext, useEffect, useRef, useState } from 'react';
import { api } from '../../api/client';

/** The text that is open in the editor, which the server can be asked about. */
export type Draft = {
  type: string; path: string; yaml: string;
  /** The incident that is open. */
  recipe?: string;
  /** The patterns file, if it was changed in this browser. */
  patterns?: string;
};
type DraftAccess = { draft: Draft | null; /** Where the content with this ID is, if it has a file. */ find: (type: string, id: string) => string | undefined; /** Opens another file. */ open: (type: string, path: string) => void; /** Goes to a component of the draft. */ jump: (path: string) => void };

const Context = createContext<DraftAccess>({ draft: null, find: () => undefined, open: () => undefined, jump: () => undefined });

export const DraftProvider = Context.Provider;
export const useDraft = () => useContext(Context);

export const ask = <T,>(action: string, body: object, signal?: AbortSignal) => api<T>(`/api/authoring/${action}`, { method: 'POST', body: JSON.stringify(body), signal });
export const errorText = (failure: unknown) => failure instanceof Error ? failure.message : String(failure);

/**
 * Asks the server whenever the question changes. The last answer stays until the next one is there.
 * @param about a new subject drops the last answer at once
 */
export function useAnswer<T>(action: string, body: object | null, about: string, delay = 500) {
  const [state, setState] = useState<{ about: string; result?: T; error?: string }>({ about });
  const [pending, setPending] = useState(false);
  const question = body && JSON.stringify(body);
  const asked = useRef('');
  useEffect(() => {
    if (!question) return;
    const controller = new AbortController();
    const first = asked.current !== about;
    asked.current = about;
    setPending(true);
    const timer = window.setTimeout(() => {
      api<T>(`/api/authoring/${action}`, { method: 'POST', body: question, signal: controller.signal })
        .then((result) => { if (!controller.signal.aborted) setState({ about, result }); })
        .catch((failure: unknown) => { if (!controller.signal.aborted) setState((current) => ({ about, result: current.about === about ? current.result : undefined, error: errorText(failure) })); })
        .finally(() => { if (!controller.signal.aborted) setPending(false); });
    }, first ? 0 : delay);
    return () => { window.clearTimeout(timer); controller.abort(); };
  }, [action, question, about, delay]);
  return { ...(state.about === about ? state : { about, result: undefined, error: undefined }), pending };
}

/** Asks about the open draft. */
export function useDraftAnswer<T>(action: string, more: object = {}, { enabled = true, delay }: { enabled?: boolean; delay?: number } = {}) {
  const { draft } = useDraft();
  return useAnswer<T>(action, enabled && draft?.path && draft.yaml ? { ...draft, ...more } : null, draft ? `${draft.type}/${draft.path}/${draft.recipe ?? ''}` : '', delay);
}

/** A number that stays the same between visits. */
export function useKept(key: string, usual: number): [number, (value: number) => void] {
  const [value, setValue] = useState(() => Number(localStorage.getItem(`hermes.${key}`)) || usual);
  return [value, (next) => { localStorage.setItem(`hermes.${key}`, String(next)); setValue(next); }];
}
