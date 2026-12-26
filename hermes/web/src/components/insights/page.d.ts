import type { ContentFileRef, FileKind } from './insightFiles';

/** @return removes everything again that outlives the element */
export function showInsights(root: HTMLElement, options: {
  findFile: (kind: FileKind, name: string) => ContentFileRef | undefined;
  /** The path begins with the folder of the plugin. */
  findChangedFile: (path: string) => ContentFileRef | undefined;
  openFile: (type: string, path: string) => void;
}): () => void;
