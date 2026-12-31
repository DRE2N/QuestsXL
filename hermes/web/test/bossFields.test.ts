import { describe, expect, test } from 'bun:test';
import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { STRIX_GROUPS, strixProblems } from '../src/components/aether/bossFields';

const fields = STRIX_GROUPS.flatMap(({ fields = [] }) => fields);
const switches = STRIX_GROUPS.flatMap(({ switches = [] }) => switches);

describe('settings of Strix', () => {
  test('nothing and all defaults are fine', () => {
    expect(strixProblems({})).toEqual({});
    const boss: Record<string, Record<string, unknown>> = {};
    for (const { path, value } of [...fields.map(({ path, fallback }) => ({ path, value: fallback })), ...switches.map(({ path }) => ({ path, value: true }))]) {
      const [group, key] = path.split('.');
      (boss[group] ??= {})[key] = value;
    }
    expect(strixProblems(boss)).toEqual({});
  });

  test('values outside their limits are named', () => {
    expect(strixProblems({ trials: { roundsToPass: 1.5 }, gaze: { angle: 300 }, scales: { neededTimePercent: 'short' }, penalties: { ink: 'maybe', chains: false } })).toEqual({
      'boss.trials.roundsToPass': 'Rounds to pass a trial must be a whole number.',
      'boss.gaze.angle': 'Catches players who look closer than (degrees) must be between 10 and 120.',
      'boss.scales.neededTimePercent': 'Time to carry the weights (%) must be a number.',
      'boss.penalties.ink': 'Library: ink over the eyes must be on or off.'
    });
  });

  test('the finale and the gladiators have limits as well', () => {
    expect(strixProblems({ finale: { damagePercent: 5, rainEverySeconds: 11, beamEverySeconds: 40 }, guardians: { gladiatorDamagePercent: 401 } })).toEqual({
      'boss.finale.damagePercent': 'Damage in the finale (%) must be between 10 and 400.',
      'boss.finale.rainEverySeconds': 'Rain of feathers every (seconds) must be between 12 and 300.',
      'boss.guardians.gladiatorDamagePercent': 'Damage of a gladiator (%) must be between 10 and 400.'
    });
  });

  // Only where Aether is checked out next to QuestsXL, as in the workspace
  const aether = join(import.meta.dir, '../../../../Aether/src/main/java/de/erethon/aether/combat/StrixSettings.java');
  test.skipIf(!existsSync(aether))('they are the same as in Aether', () => {
    const source = readFileSync(aether, 'utf8');
    const ranges = [...source.matchAll(/RANGES\.put\("boss\.([\w.]+)", new Range\(([\d.]+), ([\d.]+), ([\d.]+), (true|false)\)\)/g)]
      .map(([, path, fallback, min, max, whole]) => ({ path, fallback: Number(fallback), min: Number(min), max: Number(max), whole: whole === 'true' }));
    const byPath = (left: { path: string }, right: { path: string }) => left.path.localeCompare(right.path);
    expect(fields.map(({ path, fallback, min, max, whole }) => ({ path, fallback, min, max, whole })).sort(byPath)).toEqual(ranges.sort(byPath));
    const known = [...source.matchAll(/SWITCHES = List\.of\(([^)]*)\)/g)].flatMap(([, list]) => [...list.matchAll(/"boss\.([\w.]+)"/g)].map(([, path]) => path));
    expect(switches.map(({ path }) => path).sort()).toEqual(known.sort());
  });
});
