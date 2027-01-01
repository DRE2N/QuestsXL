import { describe, expect, test } from 'bun:test';
import { parse } from 'yaml';
import { asRaid, attacksOf, floorsOf, doorsToFights, withAttacks, dungeonProblems, mixShares } from '../src/components/ariadne/dungeon';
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

  test('the strength of the enemies has limits', () => {
    const fights = (strength: number) => dungeonProblems({ ...dungeon(), hordes: { ...dungeon().hordes, strength } }).fights.length;
    expect([fights(1.5), fights(2), fights(0), fights(11)]).toEqual([0, 0, 1, 1]);
    const powers = (hordes: Record<string, unknown>) => dungeonProblems({ ...dungeon(), hordes: { ...dungeon().hordes, ...hordes } }).fights.length;
    expect([powers({ boonsPerChamber: 0, boonEvery: 0 }), powers({ boonsPerChamber: 6 }), powers({ boonEvery: -1 })]).toEqual([0, 1, 1]);
    const solo = (soloStrength: number) => dungeonProblems({ ...dungeon(), hordes: { ...dungeon().hordes, soloStrength } }).fights.length;
    expect([solo(0.6), solo(1), solo(0), solo(1.5)]).toEqual([0, 0, 1, 1]);
    const elites = (eliteHealthPerPlayer?: number) => dungeonProblems({ ...dungeon(), hordes: { ...dungeon().hordes, eliteHealthPerPlayer } }).fights.length;
    expect([elites(), elites(0), elites(0.25), elites(-0.1), elites(4)]).toEqual([0, 0, 0, 1, 1]);
  });

  test('mistakes on single floors and in rewards show too', () => {
    const problems = dungeonProblems({ ...dungeon(), floorStyles: { '2': { creatures: { guardian: [{ id: '' }] } } }, rewards: { win: [{ item: '' }] }, shop: { power: 0 }, difficulty: { levels: 9 } });
    expect(problems.enemies).toEqual(['Floor 2, Guardians: choose a mob.']);
    expect([problems.rewards.length, problems.finds.length, problems.difficulty.length]).toEqual([1, 1, 1]);
  });

  test('what a dungeon changes about a mob is checked like its file', () => {
    const assets = { mobs: [{ id: 'Den_Mother', class: 'some.Wolf' }], mobSettings: [{ id: 'some.Wolf', groups: [{ title: 'Pups', fields: [
      { type: 'number' as const, path: 'pup.healthPercent', label: 'Health of a pup (%)', description: 'Share.', fallback: 1, min: 0.1, max: 20, step: 0.1, whole: false }
    ] }] }] };
    const enemies = (healthPercent: number) => dungeonProblems({ ...dungeon(), creatures: { ...dungeon().creatures, guardian: [{ id: 'Den_Mother', settings: { pup: { healthPercent } } }] } }, assets).enemies;
    expect(enemies(3)).toEqual([]);
    expect(enemies(30)).toEqual(['Guardians, Den mother: Health of a pup (%) must be between 0.1 and 20.']);
  });

  test('attacks keep their short form', () => {
    const old = { id: 'a', patterns: ['SLAM', 'rings'] };
    expect(withAttacks(old, attacksOf(old))).toEqual({ id: 'a', attacks: ['slam', 'rings'] });
    const mixed = { id: 'a', attacks: ['slam', { spell: 'HolySmite', from: 2 }, { pattern: 'rain', often: 4 }] };
    expect(withAttacks(mixed, attacksOf(mixed))).toEqual(mixed);
    expect(withAttacks(mixed, [])).toEqual({ id: 'a' });
  });

  test('chambers can only be on floors that exist', () => {
    const on = (floors: number[]) => dungeonProblems({ ...dungeon(), floors: 2, handmade: { chambers: ['crypt'], floors: { crypt: floors } } }).chambers;
    expect([on([1, 2]).length, on([3]).length]).toEqual([0, 1]);
  });

  test('a raid has its own chambers instead of floors', () => {
    const raid = asRaid({ ...dungeon(), floors: 3 }, true);
    expect([raid.maxPlayers, floorsOf(raid), dungeonProblems(raid).chambers.length]).toEqual([10, 1, 1]);
    expect(Object.values(dungeonProblems({ ...raid, floors: undefined, chambersPerFloor: undefined, raid: { chambers: ['gate', 'hall'] } })).flat()).toEqual([]);
    // A guardian can be all there is.
    const alone = (maxPlayers: number) => dungeonProblems({ ...raid, maxPlayers, raid: { chambers: ['hall'] } });
    expect(Object.values(alone(10)).flat()).toEqual([]);
    expect(alone(11).about).toHaveLength(1);
    const back = asRaid(raid, false);
    expect([back.raid, back.maxPlayers, back.floors]).toEqual([undefined, 4, 3]);
  });

  test('special doors leave room for fights', () => {
    expect(doorsToFights({})).toBe(52);
    expect(dungeonProblems({ ...dungeon(), doors: { trials: 90 } }).fights).toHaveLength(1);
  });

  test('trials need something to do', () => {
    expect(dungeonProblems({ ...dungeon(), trials: [] }).fights).toHaveLength(1);
    expect(dungeonProblems({ ...dungeon(), trials: [], doors: { trials: 0 } }).fights).toHaveLength(0);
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
