/** Each row is a Z, followed by the first and last X of every run of chunks. */
export type MapRegion = { id: string; name: string; chunks: number; rows: number[][] };
export type Zone = { keep: boolean; x1: number; z1: number; x2: number; z2: number };
export type UpdateState = 'RUNNING' | 'FAILED' | 'READY' | 'SCHEDULED' | 'APPLYING' | 'APPLIED' | 'UNDO_SCHEDULED' | 'UNDOING' | 'UNDONE';
export type MapUpdate = {
  id: string; state: UpdateState; message: string; regions: string[]; names: string[]; oldMap: string; newMap: string; outsideMap: string; zones: Zone[];
  author: string; createdAt: string; scheduledBy: string; appliedAt: string;
};
export type UploadedMap = { name: string; size: number; uploadedBy: string; uploadedAt: string };
export type UpdateStatus = { installed: boolean; maps: UploadedMap[]; origin: string; outside: string; originByRegion: Record<string, string>; updates: MapUpdate[] };
export type Piece = { box: [number, number, number, number]; by: number; low: number; high: number; pinned: boolean; check: boolean };
export type MovedPosition = { file: string; label: string; x: number; y: number; z: number; by: number; check: boolean };
export type UpdateResult = {
  /** Chunks that belong to no region. If nothing else changes, the result only has these and the positions. */
  outsideChunks: number;
  bounds?: [number, number, number, number];
  applied: number; kept: number; moved: number; conflicts: number; heldBack: number;
  changedChunks: number; unfitChunks: number; upToDateChunks: number; missingChunks: number;
  lostContents: number; removedContents: number; seamColumns: number; highestSeam: number; lowestMove: number; highestMove: number;
  builds: number; pieces: Piece[]; positions: MovedPosition[]; unreadable: string[];
};
export type Box = { x: number; z: number; width: number; depth: number };

/** One update can't have more, see MapUpdates in the plugin. */
export const MOST_CHUNKS = 6000;

export const STATES: Record<UpdateState, { label: string; color: string }> = {
  RUNNING: { label: 'Creating preview', color: 'blue' },
  FAILED: { label: 'Preview failed', color: 'red' },
  READY: { label: 'Ready to review', color: 'gold' },
  SCHEDULED: { label: 'Applies at the next restart', color: 'violet' },
  APPLYING: { label: 'Being applied', color: 'blue' },
  APPLIED: { label: 'In the world', color: 'green' },
  UNDO_SCHEDULED: { label: 'Undone at the next restart', color: 'violet' },
  UNDOING: { label: 'Being undone', color: 'blue' },
  UNDONE: { label: 'Undone', color: 'gray' }
};

/** The regions as a grid with a cell for each chunk. Cells hold the index of the region + 1, or 0. */
export type RegionGrid = { x: number; z: number; width: number; depth: number; cells: Uint16Array };

export function gridOf(regions: MapRegion[]): RegionGrid {
  let minX = Infinity, minZ = Infinity, maxX = -Infinity, maxZ = -Infinity;
  for (const { rows } of regions) for (const row of rows) {
    minZ = Math.min(minZ, row[0]); maxZ = Math.max(maxZ, row[0]);
    minX = Math.min(minX, row[1]); maxX = Math.max(maxX, row[row.length - 1]);
  }
  if (minX > maxX) return { x: 0, z: 0, width: 0, depth: 0, cells: new Uint16Array() };
  const width = maxX - minX + 1, depth = maxZ - minZ + 1, cells = new Uint16Array(width * depth);
  regions.forEach(({ rows }, index) => {
    for (const row of rows) for (let run = 1; run < row.length; run += 2) {
      const start = (row[0] - minZ) * width - minX;
      cells.fill(index + 1, start + row[run], start + row[run + 1] + 1);
    }
  });
  return { x: minX, z: minZ, width, depth, cells };
}

/** The index of the region at a block, or -1. */
export function regionAt(grid: RegionGrid, blockX: number, blockZ: number) {
  const x = Math.floor(blockX / 16) - grid.x, z = Math.floor(blockZ / 16) - grid.z;
  return x < 0 || z < 0 || x >= grid.width || z >= grid.depth ? -1 : grid.cells[z * grid.width + x] - 1;
}

/** Where the name of a region fits best: the middle of its longest run of chunks near the middle, in blocks. */
export function labelOf(region: MapRegion) {
  const middle = region.rows[Math.floor(region.rows.length / 2)];
  let from = middle[1], to = middle[2];
  for (let run = 3; run < middle.length; run += 2) if (middle[run + 1] - middle[run] > to - from) { from = middle[run]; to = middle[run + 1]; }
  return { x: (from + to + 1) * 8, z: middle[0] * 16 + 8, width: (to - from + 1) * 16 };
}

export function boxOf(regions: MapRegion[]): Box {
  const grid = gridOf(regions);
  return { x: grid.x * 16, z: grid.z * 16, width: grid.width * 16, depth: grid.depth * 16 };
}

/** Fills in what a result without regions leaves out. */
export const completeResult = (result: Partial<UpdateResult>): UpdateResult => ({
  outsideChunks: 0, applied: 0, kept: 0, moved: 0, conflicts: 0, heldBack: 0, changedChunks: 0, unfitChunks: 0, upToDateChunks: 0, missingChunks: 0,
  lostContents: 0, removedContents: 0, seamColumns: 0, highestSeam: 0, lowestMove: 0, highestMove: 0, builds: 0, pieces: [], positions: [], unreadable: [], ...result
});

export const signed = (by: number) => by > 0 ? `up ${by}` : `down ${-by}`;
const count = (amount: number, one: string, many = `${one}s`) => `${amount.toLocaleString('en')} ${amount === 1 ? one : many}`;

/** What a person should know before the update goes into the world. */
export function notesOf(result: UpdateResult): string[] {
  const notes: string[] = [];
  if (result.seamColumns > 0) notes.push(`The ground ends in a step of up to ${count(result.highestSeam, 'block')} at the edge of the regions. Adding the region next to it avoids that.`);
  if (result.conflicts > 0) notes.push(`${count(result.conflicts, 'block was', 'blocks were')} changed both in the world and on the new map. The world keeps its version.`);
  if (result.unfitChunks > 0) notes.push(`${count(result.unfitChunks, 'chunk has', 'chunks have')} little in common with the old map, like a city, and ${result.unfitChunks === 1 ? 'stays' : 'stay'} as is.`);
  if (result.missingChunks > 0) notes.push(`${count(result.missingChunks, 'chunk is', 'chunks are')} missing in the world or on one of the maps and ${result.missingChunks === 1 ? 'stays' : 'stay'} as is.`);
  if (result.removedContents > 0) notes.push(`${count(result.removedContents, 'chest, sign or similar block', 'chests, signs or similar blocks')} will be removed with everything inside.`);
  if (result.lostContents > 0) notes.push(`${count(result.lostContents, 'chest or sign', 'chests and signs')} of the new map will be empty.`);
  if (result.unreadable.length > 0) notes.push(`These content files have errors, so their positions don't move: ${result.unreadable.join(', ')}`);
  return notes;
}

/** Positions by file, the ones to check first. */
export function byFile(positions: MovedPosition[]) {
  const files = new Map<string, MovedPosition[]>();
  for (const position of positions) files.set(position.file, [...files.get(position.file) ?? [], position]);
  return [...files].map(([file, entries]) => ({ file, name: file.split('/').at(-1)!.replace(/\.yml$/, ''), folder: file.split('/').slice(0, -1).join('/'), entries, check: entries.some((entry) => entry.check) }))
    .sort((left, right) => Number(right.check) - Number(left.check));
}

export const sameZones = (left: Zone[], right: Zone[]) => JSON.stringify(left.map(({ keep, x1, z1, x2, z2 }) => [keep, x1, z1, x2, z2])) === JSON.stringify(right.map(({ keep, x1, z1, x2, z2 }) => [keep, x1, z1, x2, z2]));

const PART = 8 * 1024 * 1024;

/** Sends a map in parts, so that a proxy never has to hold all of it. */
export async function uploadMap(file: File, onProgress: (share: number) => void, send: (path: string, part: Blob) => Promise<{ received: number }>) {
  let offset = 0;
  do {
    const { received } = await send(`/api/map-updates/upload?name=${encodeURIComponent(file.name)}&offset=${offset}&total=${file.size}`, file.slice(offset, offset + PART));
    if (received <= offset) throw new Error('The upload got stuck. Try it again.');
    offset = received;
    onProgress(offset / file.size);
  } while (offset < file.size);
}
