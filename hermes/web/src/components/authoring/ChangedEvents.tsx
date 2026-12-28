import type { Selection } from '../../model/authoring';

/** Which events count from now on, and which do not any more. */
export function ChangedEvents({ selection: { added, removed } }: { selection: Pick<Selection, 'added' | 'removed'> }) {
  if (added.length + removed.length === 0) return null;
  return <p className="changedEvents">
    {added.length > 0 && <span className="added">+ {added.join(', ')}</span>}
    {removed.length > 0 && <span className="removed">− {removed.join(', ')}</span>}
  </p>;
}
