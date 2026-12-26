import { expect, test } from 'bun:test';
import { describeInsight, findInsightFile, insightHash } from '../src/components/insights/insightFiles';

const index = [
  { type: 'spellbookSpells', path: 'mage/Fireball.yml', id: 'Fireball' },
  { type: 'events', path: 'camp.yml', id: 'camp' },
  { type: 'events', path: 'camp_north.yml', id: 'camp_north' }
];

test('finds the file behind a recorded name', () => {
  expect(findInsightFile(index, 'skills', 'Fireball')?.path).toBe('mage/Fireball.yml');
  expect(findInsightFile(index, 'enemies', 'Fireball')).toBeUndefined();
  expect(findInsightFile(index, 'events', 'camp_north_3')?.path).toBe('camp_north.yml');
  expect(findInsightFile(index, 'events', 'campfire')).toBeUndefined();
});

test('links only to what is recorded', () => {
  expect(insightHash('spellbookSpells', 'mage/Fireball.yml')).toBe('skill=Fireball');
  expect(insightHash('hephaestusItems', 'sword.yml')).toBeUndefined();
});

test('describes how a file did', () => {
  expect(describeInsight('skills', 'Fireball', [{ spell: 'Fireball', casts: 100, damage: 1500, landed: 45, healing: 0 }])).toBe('100 uses · 15 damage per use · 45% hit rate');
  expect(describeInsight('events', 'camp', [{ event: 'camp_1', runs: 3, completed: 1 }, { event: 'camp_2', runs: 1, completed: 1 }])).toBe('4 runs · 50% completed');
  expect(describeInsight('quests', 'unknown', [])).toBeUndefined();
});
