import { parse } from 'yaml';
import type { Catalog } from '../src/api/types';
import { parseIncident, writeIncident } from '../src/components/incidents/incidentDocument';
import { cloneDoc } from '../src/model/qxlDocument';
import { describe, expect, test } from 'bun:test';
import { parse } from 'yaml';
import { soloTrialProblems } from '../src/components/ariadne/soloTrials';
import { projectProblems } from '../src/components/factions/projects';
import { livingProblems } from '../src/components/factions/living';
import { NEW_RECIPE, incidentName, recipeProblems } from '../src/components/incidents/incidents';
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

test('town projects need two complete services', () => {
  const { projects } = starter('factionsEconomy');
  expect(projectProblems(projects)).toEqual([]);
  delete projects.services.kitchen;
  projects.services.way_station.strength = 80;
  expect(projectProblems(projects).length).toBe(2);
});

describe('solo trials', () => {
  test('finds mistakes', () => {
    for (const [id, trial] of Object.entries(starter('ariadneTrials').trials)) expect(soloTrialProblems(id, trial)).toEqual([]);
    expect(soloTrialProblems('side_by_side', { dungeon: 'a', task: 'companion' }).length).toBe(1);
    expect(soloTrialProblems('Bad Id', { floor: 11, strength: 0, twist: 'rain' }).length).toBe(6);
  });
});

describe('incidents', () => {
  test('changes one step of one recipe only', () => {
    const recipe = (location: string) => `
    slots:
      center:
        tags: [site] # the middle
    event:
      displayName: x
      stages:
        - id: 0
          objectives:
            - key: mark
              type: use_prop
              location: {${location}}
`;
    const source = `recipes:\n  first:${recipe('incidentSite: center')}  second:${recipe('incidentSite: center')}`;
    const catalog = { actions: [], conditions: [], objectives: [{ id: 'use_prop', params: [{ name: 'location' }, { name: 'scenery' }] }] } as unknown as Catalog;
    const before = parseIncident(source, 'second', catalog), after = cloneDoc(before);
    after.stages[0].objectives[0].params.location = { incidentSite: 'other' };
    after.incident!.recipe.durationSeconds = 60;
    expect(writeIncident(source, before, before, catalog)).toBe(source);
    const expected = parse(source);
    expected.recipes.second.event.stages[0].objectives[0].location.incidentSite = 'other';
    expected.recipes.second.durationSeconds = 60;
    expect(parse(writeIncident(source, before, after, catalog))).toEqual(expected);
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
