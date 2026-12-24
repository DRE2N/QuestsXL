import { expect, test } from 'bun:test';
import type { AssetCatalog, Catalog, NamedLocation } from '../src/api/types';
import { createNames } from '../src/model/describe';
import { collectPlaces, moveLocation, movePlace, placeAreas, resolvePoint, type Place } from '../src/model/places';
import { parseQxlDocument } from '../src/model/qxlDocument';

const component = (id: string, ...params: string[]) => ({ id, params: params.map((name) => ({ name })) });
const catalog = { actions: [component('spawn_mob', 'mob', 'location')], conditions: [], objectives: [component('location', 'location', 'range')] } as unknown as Catalog;
const named = new Map<string, NamedLocation>([['farm.gate', { id: 'farm.gate', set: true, world: 'Erethon', x: 10, y: 60, z: 20 }]]);
const origin = { world: 'Erethon', x: 100, y: 64, z: -50 };

test('reads every way to write a location', () => {
  expect(resolvePoint('x=1; y=2; z=-3', origin, named)).toEqual({ world: 'Erethon', x: 1, y: 2, z: -3 });
  expect(resolvePoint({ x: '~5', y: '~0', z: '~-2' }, origin, named)).toEqual({ world: 'Erethon', x: 105, y: 64, z: -52 });
  expect(resolvePoint({ ref: 'Farm.Gate', x: 1 }, origin, named)).toEqual({ world: 'Erethon', x: 11, y: 60, z: 20 });
  expect(resolvePoint({ ref: 'nowhere' }, origin, named)).toBeNull();
  expect(resolvePoint({ x: '~5', y: 1, z: 1 }, undefined, named)).toBeNull();
  expect(resolvePoint('hello', origin, named)).toBeNull();
});

test('moves a location without changing how it is written', () => {
  const to = { x: 107, y: 65, z: -50 };
  expect(moveLocation({ w: 'Erethon', x: '~5', y: '~0', z: '~0', yaw: 90 }, { ...origin, x: 105 }, to)).toEqual({ w: 'Erethon', x: '~7', y: '~1', z: '~0', yaw: 90 });
  expect(moveLocation({ ref: 'farm.gate' }, { world: 'Erethon', x: 10, y: 60, z: 20 }, { x: 13, y: 60, z: 20 })).toEqual({ ref: 'farm.gate', x: 3 });
  expect(moveLocation('x=100; y=64; z=-50; d=2', origin, to)).toBe('x=107; y=65; z=-50; d=2');
});

test('finds the places of an event and moves one', () => {
  const doc = parseQxlDocument(`
startLocation: {world: Erethon, x: 100, y: 64, z: -50}
range: 40
stages:
- id: 1
  onStart:
    - {key: a, type: spawn_mob, mob: Wolf, location: {x: ~3, y: ~0, z: ~0}}
    - {key: b, type: spawn_mob, mob: Wolf, location: {ref: gone.place}}
  objectives:
    - {key: c, type: location, range: 6, location: "x=90; y=64; z=-40"}
`, 'events', catalog);
  const names = createNames({} as AssetCatalog, 'Test');
  const { places, lost } = collectPlaces(doc, names, named);
  expect(places.map(({ kind, stage, x, radius }) => [kind, stage, x, radius])).toEqual([['start', undefined, 100, 40], ['action', '1', 103, undefined], ['objective', '1', 90, 6]]);
  expect(lost.map((place) => place.ref)).toEqual(['gone.place']);
  movePlace(doc, places[1], { x: 110, y: 64, z: -50 });
  expect(collectPlaces(doc, names, named).places[1].x).toBe(110);
});

test('groups places that are near each other', () => {
  const at = (x: number, world = 'Erethon') => ({ world, x, y: 0, z: 0 }) as Place;
  expect(placeAreas([at(0), at(5000), at(300), at(150), at(0, 'Other')]).map((area) => area.map((place) => place.x))).toEqual([[0, 300, 150], [5000], [0]]);
});
