import { expect, test } from 'bun:test';
import { findScalingHint, findSpellHint, hasSpellHints, spellValueUnit, unsetSpellValues, type SpellHints } from '../src/model/spellHints';

const hints: SpellHints = {
  common: {
    cooldown: { hint: 'Shared cooldown', kind: 'seconds', appliesTo: ['spells'] },
    icon: { hint: 'Effect icon', appliesTo: ['effects'] },
    coefficients: { hint: 'Shared scaling', appliesTo: ['spells', 'traits', 'effects'] }
  },
  spells: {
    'warrior.Stomp': {
      cooldown: { hint: 'Per charge', kind: 'seconds' },
      stunTicks: { hint: 'Stun', kind: 'ticks' },
      slabs: { hint: 'Slabs', kind: 'count', default: 6 },
      old: { hint: 'Not used by the code.', unused: true, default: 1 },
      'coefficients.damage': { hint: 'Stomp damage' }
    }
  },
  traits: { 'guardian.Rooted': { cooldown: { hint: 'Ward pause', kind: 'ticks' } } }
};

test('the hint of the class wins, then the shared one for that kind of file', () => {
  expect(findSpellHint(hints, 'spells', 'warrior.Stomp', 'cooldown')?.hint).toBe('Per charge');
  expect(findSpellHint(hints, 'spells', 'warrior.Other', 'cooldown')?.hint).toBe('Shared cooldown');
  expect(findSpellHint(hints, 'traits', 'guardian.Rooted', 'cooldown')?.hint).toBe('Ward pause');
  expect(findSpellHint(hints, 'traits', 'guardian.Other', 'cooldown')).toBeUndefined();
  expect(findSpellHint(hints, 'spells', 'warrior.Stomp', 'icon')).toBeUndefined();
  expect(findSpellHint(hints, 'spells', 'warrior.Stomp', 'stunTicsk')).toBeUndefined();
  expect(findScalingHint(hints, 'spells', 'warrior.Stomp', 'damage')?.hint).toBe('Stomp damage');
  expect(findScalingHint(hints, 'spells', 'warrior.Stomp', '')?.hint).toBe('Shared scaling');
  expect(hasSpellHints(hints, 'spells', 'warrior.Stomp')).toBe(true);
  expect(hasSpellHints(hints, 'traits', 'warrior.Stomp')).toBe(false);
  expect(findSpellHint({}, 'spells', undefined, 'cooldown')).toBeUndefined();
});

test('only values that are missing and in use are offered, and units never change the number', () => {
  expect(unsetSpellValues(hints, 'spells', 'warrior.Stomp', { cooldown: 3 })).toEqual([{ key: 'slabs', hint: 'Slabs', value: 6 }]);
  expect(unsetSpellValues(hints, 'spells', 'warrior.Stomp', { slabs: 2 })).toEqual([]);
  expect(spellValueUnit('ticks', 50)).toBe('ticks = 2.5 s');
  expect(spellValueUnit('seconds', 8)).toBe('s');
  expect(spellValueUnit('count', 8)).toBeUndefined();
});
