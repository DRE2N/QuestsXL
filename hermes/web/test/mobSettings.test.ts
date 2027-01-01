import { describe, expect, test } from 'bun:test';
import type { MobSettingGroup } from '../src/api/types';
import { callersOf, settingProblems, settingsOf, valueAt, withValue } from '../src/components/aether/mobSettings';

const groups: MobSettingGroup[] = [
  { title: 'Howling', fields: [
    { type: 'number', path: 'howl.seconds', label: 'Howls for (seconds)', description: 'How long.', fallback: 2.5, min: 1, max: 10, step: 0.5, whole: false },
    { type: 'number', path: 'howl.wolves', label: 'Wolves it calls', description: 'How many.', fallback: 3, min: 0, max: 8, step: 1, whole: true }
  ] },
  { title: 'Sound', fields: [
    { type: 'switch', path: 'howl.at.night', label: 'Only at night', description: 'Quiet by day.', fallback: false },
    { type: 'choice', path: 'howl.pitch', label: 'Pitch', description: 'How it sounds.', fallback: 'low', choices: [{ value: 'low', label: 'Low' }, { value: 'high', label: 'High' }] }
  ] }
];
const assets = { mobSettings: [{ id: 'some.Wolf', groups }] };

describe('settings of single mobs', () => {
  test('only the class that registered them has them', () => {
    expect(settingsOf({ class: 'some.Wolf' }, assets)).toBe(groups);
    expect(settingsOf({ class: 'some.Sheep' }, assets)).toEqual([]);
    expect(settingsOf({}, assets)).toEqual([]);
    expect(settingsOf({ class: 'some.Wolf' }, {})).toEqual([]);
  });

  test('values are found at any depth', () => {
    expect(valueAt({ howl: { at: { night: true } } }, 'howl.at.night')).toBe(true);
    expect(valueAt({ howl: 3 }, 'howl.at.night')).toBeUndefined();
  });

  test('nothing and good values are fine', () => {
    expect(settingProblems({}, groups)).toEqual({});
    expect(settingProblems({ howl: { seconds: 1.5, wolves: 0, at: { night: false }, pitch: 'High' } }, groups)).toEqual({});
  });

  test('values that make no sense are named', () => {
    expect(settingProblems({ howl: { seconds: 11, wolves: 1.5, at: { night: 'maybe' }, pitch: 'shrill' } }, groups)).toEqual({
      'howl.seconds': 'Howls for (seconds) must be between 1 and 10.',
      'howl.wolves': 'Wolves it calls must be a whole number.',
      'howl.at.night': 'Only at night must be on or off.',
      'howl.pitch': 'Pitch must be Low or High.'
    });
    expect(settingProblems({ howl: { seconds: 'long' } }, groups)).toEqual({ 'howl.seconds': 'Howls for (seconds) must be a number.' });
  });

  test('values are set without leaving empty sections', () => {
    const before = { howl: { seconds: 2 } };
    expect(withValue(before, 'howl.at.night', true)).toEqual({ howl: { seconds: 2, at: { night: true } } });
    expect(before).toEqual({ howl: { seconds: 2 } });
    expect(withValue({ howl: { seconds: 2, at: { night: true } } }, 'howl.at.night', undefined)).toEqual({ howl: { seconds: 2 } });
    expect(withValue(before, 'howl.seconds', undefined)).toBeUndefined();
  });

  test('creatures know who calls them', () => {
    const mobs = [{ id: 'Alpha', class: 'some.Wolf' }, { id: 'Pup', class: 'some.Sheep' }];
    const mobSettings = [{ id: 'some.Wolf', groups: [{ title: 'Pups', mobs: ['Pup'], fields: [] }] }];
    expect(callersOf('Pup', { mobs, mobSettings })).toEqual(['Alpha']);
    expect(callersOf('Alpha', { mobs, mobSettings })).toEqual([]);
  });
});
