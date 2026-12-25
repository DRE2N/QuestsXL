import { describe, expect, test } from 'bun:test';
import { parse } from 'yaml';
import { dungeonProblems, mixShares } from '../src/components/ariadne/dungeon';
import { fillText, groupOf, isShare, powerProblems } from '../src/components/ariadne/powers';
import { starterYaml } from '../src/model/starters';

describe('dungeons', () => {
  const dungeon = () => parse(starterYaml('ariadneDungeons', 'Crypt.yml', {} as never));

  test('a new dungeon has no mistakes', () => {
    expect(Object.values(dungeonProblems(dungeon())).flat()).toEqual([]);
  });

  test('mistakes show in their section', () => {
    const broken = { ...dungeon(), level: 0, mixes: [{}], creatures: { swarm: [{ id: '' }] } };
    const problems = dungeonProblems(broken);
    expect([problems.about.length, problems.enemies.length, problems.fights.length, problems.look.length]).toEqual([1, 1, 1, 0]);
  });

  test('shows how a group is split', () => {
    expect(mixShares({ rusher: 1, swarm: 3 }).map(({ id, share }) => [id, share])).toEqual([['swarm', 75], ['rusher', 25]]);
  });
});

describe('powers', () => {
  const power = { kind: 'boon', patron: 'wolf', values: { damage: 0.25, seconds: 4 }, name: { en: 'A', de: 'B' }, text: { en: '{damage%} for {seconds}', de: '{damage%} und {nothing}' } };

  test('fills texts like the game', () => expect(fillText(power.text.en, power.values)).toBe('25% for 4'));
  test('knows percentages', () => expect([isShare('damage', power), isShare('seconds', power)]).toEqual([true, false]));
  test('finds numbers that are missing', () => expect(powerProblems(power)).toEqual(['the German description uses {nothing}, which has no number.']));
  test('sorts powers', () => expect([groupOf(power), groupOf({ kind: 'pact' }), groupOf({ kind: 'boon' })]).toEqual(['wolf', 'bargain', 'free']));
});
