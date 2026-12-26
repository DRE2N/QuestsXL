import { expect, test } from 'bun:test';
import { boxOf, byFile, gridOf, labelOf, notesOf, regionAt, sameZones, uploadMap, type MapRegion, type UpdateResult } from '../src/model/mapUpdates';

const regions: MapRegion[] = [
  { id: '1', name: 'Jorin', chunks: 5, rows: [[-1, -2, -1], [0, -2, -2, 1, 2]] },
  { id: '2', name: 'Elsin', chunks: 1, rows: [[0, 0, 0]] }
];

test('finds the region at a block', () => {
  const grid = gridOf(regions);
  expect(regionAt(grid, -32, -16)).toBe(0);
  expect(regionAt(grid, -17, 5)).toBe(0);
  expect(regionAt(grid, -16, 5)).toBe(-1);
  expect(regionAt(grid, 15, 15)).toBe(1);
  expect(regionAt(grid, 47, 0)).toBe(0);
  expect(regionAt(grid, 48, 0)).toBe(-1);
  expect(regionAt(gridOf([]), 0, 0)).toBe(-1);
});

test('measures regions in blocks', () => {
  expect(boxOf(regions)).toEqual({ x: -32, z: -16, width: 80, depth: 32 });
  expect(labelOf(regions[0])).toEqual({ x: 32, z: 8, width: 32 });
});

const quiet: UpdateResult = {
  outsideChunks: 0, bounds: [0, 0, 16, 16], applied: 0, kept: 0, moved: 0, conflicts: 0, heldBack: 0, changedChunks: 0, unfitChunks: 0, upToDateChunks: 0, missingChunks: 0,
  lostContents: 0, removedContents: 0, seamColumns: 0, highestSeam: 0, lowestMove: 0, highestMove: 0, builds: 0, pieces: [], positions: [], unreadable: []
};

test('only mentions what matters', () => {
  expect(notesOf(quiet)).toEqual([]);
  expect(notesOf({ ...quiet, conflicts: 1 })).toEqual(['1 block was changed both in the world and on the new map. The world keeps its version.']);
});

test('puts files to check first', () => {
  const position = { label: '', x: 0, y: 0, z: 0, by: 1 };
  const files = byFile([{ ...position, file: 'a/one.yml', check: false }, { ...position, file: 'a/b/two.yml', check: false }, { ...position, file: 'a/b/two.yml', check: true }]);
  expect(files.map(({ name, folder, entries }) => [name, folder, entries.length])).toEqual([['two', 'a/b', 2], ['one', 'a', 1]]);
});

test('compares areas by content', () => {
  const zone = { keep: true, x1: 0, z1: 0, x2: 5, z2: 5 };
  expect(sameZones([zone], [{ z2: 5, x2: 5, z1: 0, x1: 0, keep: true }])).toBe(true);
  expect(sameZones([zone], [])).toBe(false);
});

test('sends maps in parts and goes on where the server is', async () => {
  const size = 20 * 1024 * 1024, offsets: number[] = [];
  let has = 0;
  await uploadMap(new File([new Uint8Array(size)], 'new map.world'), () => undefined, async (path, part) => {
    offsets.push(Number(new URL(path, 'http://x').searchParams.get('offset')));
    has += part.size;
    return { received: has };
  });
  expect(has).toBe(size);
  expect(offsets).toEqual([0, 8388608, 16777216]);
  expect(uploadMap(new File(['abc'], 'a.world'), () => undefined, async () => ({ received: 0 }))).rejects.toThrow();
});
