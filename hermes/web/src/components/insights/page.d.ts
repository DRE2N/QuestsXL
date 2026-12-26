import type { ContentFileRef, InsightKind } from './insightFiles';

/** @return removes everything again that outlives the element */
export function showInsights(root: HTMLElement, options: {
  findFile: (kind: InsightKind, name: string) => ContentFileRef | undefined;
  openFile: (type: string, path: string) => void;
}): () => void;
