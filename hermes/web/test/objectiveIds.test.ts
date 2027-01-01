import { expect, test } from 'bun:test';
import { parse } from 'yaml';
import { withObjectiveIds } from '../src/model/objectiveIds';

const quest = (...objectives: string[]) => `# A quest\nstages:\n  - id: 1\n    objectives:\n${objectives.map((objective) => `      - ${objective}\n`).join('')}`;
const keys = (yaml: string) => parse(yaml).stages[0].objectives.map((objective: { key: string }) => objective.key);

test('live objectives keep the position their progress is saved under', () => {
  const live = quest('kill_mob: mob=Bandit; amount=3', "'talk: npc=Smith'", '{type: location, x: 1}');
  expect(keys(withObjectiveIds(live, live))).toEqual(['@0', '@1', '@2']);
  // One is removed, one is new, and the others move.
  const next = quest('wait: 20', '{type: location, x: 1}', "'talk: npc=Smith'");
  expect(keys(withObjectiveIds(next, live))).toEqual(['wait_1', '@2', '@1']);
  // Edited in place.
  expect(keys(withObjectiveIds(quest('kill_mob: mob=Bandit; amount=5', "'talk: npc=Smith'"), live))).toEqual(['@0', '@1']);
});

test('new objectives get readable IDs that are free', () => {
  const live = quest('{key: kill_mob_1, type: kill_mob, mob: Bandit}');
  const next = quest('{key: kill_mob_2, type: kill_mob, mob: Spider}', 'kill_mob: mob=Wolf', 'kill_mob: {mob: Bear}');
  expect(keys(withObjectiveIds(next, live))).toEqual(['kill_mob_2', 'kill_mob_3', 'kill_mob_4']);
});

test('the short form keeps its meaning and comments stay', () => {
  const text = withObjectiveIds(quest('kill_mob: mob=Bandit; amount=3; display=en=Bandits;de=Banditen # five are too many'), '');
  expect(parse(text).stages[0].objectives[0]).toEqual({ key: 'kill_mob_1', type: 'kill_mob', mob: 'Bandit', amount: 3, display: 'en=Bandits;de=Banditen' });
  expect(text).toContain('# A quest');
  expect(text).toContain('# five are too many');
});

test('nothing changes if all have an ID or one is no objective', () => {
  const named = quest('{key: first, type: kill_mob, mob: Bandit}'), macro = quest('call_hunt: 3', 'kill_mob: mob=Bandit');
  expect(withObjectiveIds(named, '')).toBe(named);
  expect(withObjectiveIds(macro, macro)).toBe(macro);
});
