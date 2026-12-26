import { useEffect, useRef } from 'react';
import type { IndexEntry } from '../../model/contentIndex';
import { findChangedFile, findInsightFile } from './insightFiles';
import { showInsights } from './page.js';
import './insights.css';

/** What Argus has recorded about skills, enemies, quests and money. */
export function InsightsPage({ index, onOpenFile }: { index: IndexEntry[]; onOpenFile: (type: string, path: string) => void }) {
  const root = useRef<HTMLDivElement>(null);
  const latest = useRef({ index, onOpenFile });
  latest.current = { index, onOpenFile };
  const ready = index.length > 0;
  useEffect(() => showInsights(root.current!, {
    findFile: (kind, name) => findInsightFile(latest.current.index, kind, name),
    findChangedFile: (path) => findChangedFile(latest.current.index, path),
    openFile: (type, path) => latest.current.onOpenFile(type, path)
  }), [ready]);
  return <div className="insights" ref={root} />;
}
