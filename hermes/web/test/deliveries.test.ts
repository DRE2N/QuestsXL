import { expect, test } from 'bun:test';
import { deliveryItem, deliveryProblems } from '../src/components/factions/deliveries';

test('deliveries take vanilla items in the old form and our own', () => {
  expect([deliveryItem('WHEAT'), deliveryItem('minecraft:wheat'), deliveryItem('erethon:iron_ingot')]).toEqual(['minecraft:wheat', 'minecraft:wheat', 'erethon:iron_ingot']);
  const known = new Set(['minecraft:wheat', 'minecraft:iron_ingot', 'erethon:iron_ingot']);
  expect(deliveryProblems({ GRAIN: { item: 'WHEAT' }, IRON: { item: 'erethon:iron_ingot', itemsPerUnit: 2 } }, known)).toEqual([]);
  // The vanilla ingot counts as ours, so it cannot stand for something else.
  expect(deliveryProblems({ IRON: { item: 'erethon:iron_ingot' }, COPPER: { item: 'IRON_INGOT' } }, known).length).toBe(1);
  expect(deliveryProblems({ GRAIN: { item: 'erethon:nothing' }, IRON: { item: '' } }, known).length).toBe(2);
});
