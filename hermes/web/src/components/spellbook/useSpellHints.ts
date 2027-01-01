import { useEffect, useState } from 'react';
import { api } from '../../api/client';
import type { SpellHints } from '../../model/spellHints';

const NONE: SpellHints = {};
let loading: Promise<SpellHints> | undefined;

/** Asked once per visit. Without hints the editor works as before. */
export function useSpellHints() {
  const [hints, setHints] = useState(NONE);
  useEffect(() => {
    let shown = true;
    loading ??= api<SpellHints>('/api/spellbook/hints').catch(() => {
      loading = undefined;
      return NONE;
    });
    loading.then((loaded) => { if (shown) setHints(loaded); });
    return () => { shown = false; };
  }, []);
  return hints;
}
