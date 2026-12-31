import { expect, test } from 'bun:test';
import { mobSpawnProblems } from '../src/components/aether/mobSpawns';
import { patchYaml } from '../src/model/yamlPatch';

const assets = { mobs: [{ id: 'Bandit' }], factionsRegions: [{ id: 'x/1', name: 'Dorf' }], biomes: [{ id: 'erethon:coast' }] } as never;

test('monster camps: finds mistakes', () => {
  const good = { regions: { Dorf: { mobs: { bandit: 2 }, spawnChance: 0 } }, biomes: { 'erethon:coast': { mobs: { Bandit: 1 }, underground: true } } };
  expect([...mobSpawnProblems(good, assets, 'regions'), ...mobSpawnProblems(good, assets, 'biomes')]).toEqual([]);
  expect(mobSpawnProblems({ regions: { Nowhere: { mobs: { Bandit: 0, Nobody: 1 }, spawnChance: 2 } } }, assets, 'regions').length).toBe(4);
  expect(mobSpawnProblems({ regions: { Dorf: { underground: true } }, biomes: { 'erethon:coast': { underground: 1 } } }, assets, 'regions').length).toBe(1);
  expect(mobSpawnProblems({ biomes: { 'erethon:coast': { underground: 1 } } }, assets, 'biomes').length).toBe(1);
});

test('monster camps: a new file can be filled', () => {
  expect(patchYaml('regions: {}\nbiomes: {}\n', '{regions: {}, biomes: {}}', '{regions: {}, biomes: {"erethon:coast": {mobs: {Bandit: 1}}}}')).toContain('erethon:coast');
});
