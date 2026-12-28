import { describe, expect, test } from 'bun:test';
import { parse } from 'yaml';
import { soloTrialProblems } from '../src/components/ariadne/soloTrials';
import { livingProblems } from '../src/components/factions/living';
import { NEW_RECIPE } from '../src/components/incidents/IncidentsWorkspace';
import { incidentName, recipeProblems, scenerySteps } from '../src/components/incidents/incidents';
import { starterYaml } from '../src/model/starters';

const starter = (type: string) => parse(starterYaml(type, 'x.yml', {} as never));

describe('living regions', () => {
  test('a new file has no mistakes', () => {
    expect(Object.values(livingProblems(starter('factionsLiving'))).flat()).toEqual([]);
  });

  test('mistakes show in their section', () => {
    const data = starter('factionsLiving');
    data.influence.present = 10;
    data.contracts.bands.push({ from: 25, to: 30, xp: 1, supplies: 1 });
    data.leaders.chance = 2;
    data.themes.bandits.enemies = [];
    const problems = livingProblems(data);
    expect([problems.regions.length, problems.incidents.length, problems.contracts.length, problems.leaders.length, problems.enemies.length]).toEqual([1, 0, 1, 1, 1]);
    expect(problems.contracts[0]).toContain('21');
  });
});

describe('solo trials', () => {
  test('finds mistakes', () => {
    for (const [id, trial] of Object.entries(starter('ariadneTrials').trials)) expect(soloTrialProblems(id, trial)).toEqual([]);
    expect(soloTrialProblems('side_by_side', { dungeon: 'a', task: 'companion' }).length).toBe(1);
    expect(soloTrialProblems('Bad Id', { floor: 11, strength: 0, twist: 'rain' }).length).toBe(6);
  });
});

describe('incidents', () => {
  test('changes scenery deep inside the stages only', () => {
    const stages = [{ id: 0, objectives: [{ key: 'mark', type: 'use_prop', scenery: 'marker_broken', onComplete: [{ key: 'restored', type: 'place_scenery', scenery: 'marker' }] }] }];
    const steps = scenerySteps(stages);
    expect(steps.map((step) => step.key)).toEqual(['mark', 'restored']);
    expect(steps[1].set('planks')).toEqual([{ id: 0, objectives: [{ ...stages[0].objectives[0], onComplete: [{ key: 'restored', type: 'place_scenery', scenery: 'planks' }] }] }]);
  });
  test('a new incident has no mistakes', () => expect(recipeProblems('living_new', NEW_RECIPE)).toEqual([]));

  test('names have words for what is only known in the game', () => {
    const named = (displayName: string) => incidentName('living_hunt', { event: { displayName } });
    expect([named('en={{theme_en}} on the road; de=x'), named('en={{leader_name_en}}; de=x'), incidentName('living_hunt', {})]).toEqual(['Enemies on the road', 'Leader name', 'Living hunt']);
  });

  test('finds mistakes in places and variables', () => {
    expect(recipeProblems('a', { ...NEW_RECIPE, regional: undefined, slots: { spot: { tags: [], minDistance: 9, within: 5 } } }).length).toBeGreaterThan(2);
    const { regional, ...plain } = NEW_RECIPE;
    expect(recipeProblems('a', plain).every((problem) => problem.includes('living regions'))).toBe(true);
    expect(recipeProblems('a', { ...NEW_RECIPE, regional: { ...regional, reason: 'en={{nobody}}' } })).toEqual(['{{nobody}} does not exist.']);
  });
});
