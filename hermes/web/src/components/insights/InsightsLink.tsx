import { createContext, useContext, useEffect, useState, type MouseEvent } from 'react';
import { api } from '../../api/client';
import { describeInsight, insightHash, kindOf, nameOf } from './insightFiles';

/** The file that is open and how to get to the insights. */
export const InsightsContext = createContext<{ type: string; path: string; open: (hash: string) => void }>({ type: '', path: '', open: () => undefined });

const KEPT_MILLIS = 60_000;
const lists = new Map<string, { time: number; rows: Promise<Record<string, any>[]> }>();

function load(query: string) {
  const known = lists.get(query);
  if (known && Date.now() - known.time < KEPT_MILLIS) return known.rows;
  const rows = api<Record<string, any>[]>(`/api/insights/${query}`);
  lists.set(query, { time: Date.now(), rows });
  return rows;
}

function Link({ hash, children }: { hash: string; children: string }) {
  const { open } = useContext(InsightsContext);
  return <a className="insightsLink" href={`?view=insights#${hash}`} onClick={(event: MouseEvent) => {
    if (event.ctrlKey || event.metaKey || event.shiftKey) return;
    event.preventDefault();
    open(hash);
  }}>{children}</a>;
}

/** Leads to what was recorded about a file. Shows nothing for files that nothing is recorded about. */
export function InsightsLink({ type, path }: { type: string; path: string }) {
  const hash = insightHash(type, path);
  return hash ? <Link hash={hash}>Insights</Link> : null;
}

/** How the open file did in the last days. Shows nothing without data. */
export function InsightsSummary() {
  const { type, path } = useContext(InsightsContext);
  const [text, setText] = useState('');
  useEffect(() => {
    setText('');
    const kind = kindOf(type);
    if (!kind || !path) return;
    let gone = false;
    const describe = async () => {
      const name = nameOf(path);
      const played = describeInsight(kind, name, await load(kind));
      const tested = played ? undefined : describeInsight(kind, name, await load(`${kind}?marked=1`));
      if (!gone) setText(played ? `7 days: ${played}` : tested ? `7 days, team only: ${tested}` : '');
    };
    describe().catch(() => undefined);
    return () => { gone = true; };
  }, [type, path]);
  const hash = insightHash(type, path);
  return text && hash ? <Link hash={hash}>{text}</Link> : null;
}
