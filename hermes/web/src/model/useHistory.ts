import { useRef, useState } from 'react';

type History = { past: string[]; future: string[]; changedAt: number };

const LIMIT = 200;
/** Changes in quick succession, such as typing a word, are undone together. */
const TYPING_PAUSE = 700;

/** Remembers earlier versions of every open file. */
export function useHistory() {
  const histories = useRef(new Map<string, History>());
  const [, refresh] = useState(0);
  const of = (key: string) => {
    let history = histories.current.get(key);
    if (!history) histories.current.set(key, history = { past: [], future: [], changedAt: 0 });
    return history;
  };
  const step = (key: string, from: 'past' | 'future', to: 'past' | 'future', current: string) => {
    const history = of(key);
    const previous = history[from].pop();
    if (previous === undefined) return undefined;
    history[to].push(current);
    history.changedAt = 0;
    refresh((count) => count + 1);
    return previous;
  };
  return {
    record: (key: string, before: string, after: string) => {
      if (before === after) return;
      const history = of(key);
      const now = Date.now();
      if (now - history.changedAt > TYPING_PAUSE || history.past.length === 0) history.past.push(before);
      if (history.past.length > LIMIT) history.past.shift();
      history.changedAt = now;
      history.future = [];
    },
    /** The next change is undone on its own, also if it follows quickly. */
    separate: (key: string) => { of(key).changedAt = 0; },
    undo: (key: string, current: string) => step(key, 'past', 'future', current),
    redo: (key: string, current: string) => step(key, 'future', 'past', current),
    canUndo: (key: string) => (histories.current.get(key)?.past.length ?? 0) > 0,
    canRedo: (key: string) => (histories.current.get(key)?.future.length ?? 0) > 0
  };
}
