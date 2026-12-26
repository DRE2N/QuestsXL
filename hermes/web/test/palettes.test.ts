import { expect, test } from 'bun:test';
import type { AssetCatalog } from '../src/api/types';
import { validatePalette } from '../src/components/factions/FactionsPaletteWorkspace';

const assets = { materials: [{ id: 'minecraft:oak_log' }, { id: 'minecraft:oak_planks' }], factionsResources: [{ id: 'wood' }] } as unknown as AssetCatalog;
const wood = { resource: 'wood', blocks: ['OAK_LOG', 'OAK_PLANKS'] };

test('blocks can have their own price', () => {
  expect(validatePalette({ ...wood, blockPrices: { OAK_PLANKS: { unitsPerStack: 1, heronesPerStack: 4 } } }, assets)).toEqual([]);
});

test('prices are checked', () => {
  const hints = validatePalette({ ...wood, blockPrices: { OAK_PLANKS: { unitsPerStack: 0 }, STONE: { unitsPerStack: 1 } } }, assets);
  expect(hints).toEqual(['Oak planks: unitsPerStack must be a whole number from 1 to 10000.', 'Stone has a price, but is not in this palette.']);
});
