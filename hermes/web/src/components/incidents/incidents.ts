import { readTranslation } from '../../lib/translations';
import { asRecord } from '../../lib/values';
import { FILLED, filledWords } from '../../model/filled';
import { humanize } from '../../model/labels';
import { patternUse } from '../../model/patterns';

export const TASKS = ['hunt', 'escort', 'rescue', 'scout', 'repair', 'recover', 'defend'];
export const SIDES = [{ value: 'any', label: 'All alliances' }, { value: 'home', label: 'The alliance of the region' }, { value: 'foreign', label: 'The other alliances' }];
export const GROUPS = [{ value: 'any', label: 'Any number' }, { value: 'solo', label: 'One player' }, { value: 'group', label: 'A group' }];
export const THREATS = ['Calm', 'Uneasy', 'Threatened', 'Occupied'];

const KEY = /^[a-z][a-z0-9_-]{0,47}$/;
export const isRecipeId = (id: string) => KEY.test(id);

/** Its name for a list, with words in place of what is only known in the game. */
export function incidentName(id: string, value: unknown): string {
  const use = patternUse(value);
  const { en, any } = readTranslation(use ? use.values.name : asRecord(asRecord(value).event).displayName);
  const name = filledWords(en || any || humanize(id));
  return name.charAt(0).toUpperCase() + name.slice(1);
}

const SCENERY_STEPS = ['use_prop', 'location', 'place_scenery'];

export const needsScenery = (type: string) => SCENERY_STEPS.includes(type);

/** The steps at places where nothing can be seen. */
export function stepsWithoutScenery(value: unknown, name = ''): string[] {
  if (Array.isArray(value)) return value.flatMap((entry) => stepsWithoutScenery(entry));
  if (!value || typeof value !== 'object') return [];
  const step = value as Record<string, unknown>;
  const own = needsScenery(String(step.type)) && !step.scenery ? [String(step.key ?? name)] : [];
  return [...own, ...Object.entries(step).flatMap(([key, child]) => key === 'location' ? [] : stepsWithoutScenery(child, key))];
}

/** The most common mistakes in a recipe. The server checks the steps as well. */
export function recipeProblems(id: string, value: unknown): string[] {
  const recipe = asRecord(value), event = asRecord(recipe.event), slots = asRecord(recipe.slots);
  const problems: string[] = [];
  if (!KEY.test(id)) problems.push('The ID may only use small letters, digits, _ and -.');
  // The server fills in the rest, and checks that as well.
  if (patternUse(value)) return problems;
  if (!('center' in slots)) problems.push('A place called “center” is needed.');
  if (Object.keys(slots).length > 6) problems.push('At most six places are possible.');
  for (const [role, slot] of Object.entries(slots)) {
    const { tags, minDistance = 0, within } = asRecord(slot);
    if (!Array.isArray(tags) || tags.length === 0) problems.push(`Place “${role}” needs at least one tag.`);
    if (within != null && minDistance > within) problems.push(`Place “${role}”: the least distance is above the most.`);
    if (within > Number(event.range ?? 32)) problems.push(`Place “${role}” can be further away than the range of the incident.`);
  }
  if (Object.keys(asRecord(event.stages)).length === 0 && !(Array.isArray(event.stages) && event.stages.length > 0)) problems.push('At least one stage is needed.');
  if ('regional' in recipe) {
    const regional = asRecord(recipe.regional);
    if (recipe.automatic === true) problems.push('An incident for living regions cannot start by itself as well.');
    if (Number(regional.minThreat ?? 0) > Number(regional.maxThreat ?? 3)) problems.push('The lowest threat is above the highest.');
  }
  if ('regional' in recipe) for (const step of stepsWithoutScenery(event.stages)) problems.push(`Players cannot see where “${step}” is. Pick its scenery.`);
  const used = JSON.stringify([event, recipe.regional ?? null]).matchAll(/\{\{\s*([A-Za-z0-9_.-]+)\s*}}/g);
  for (const name of new Set([...used].map((match) => match[1]))) {
    if (!('regional' in recipe)) problems.push(`{{${name}}} only works in living regions.`);
    else if (!(name in FILLED)) problems.push(`{{${name}}} does not exist.`);
  }
  return problems;
}

/** What a new incident starts with. */
export const NEW_RECIPE = {
  regional: { task: 'hunt', reason: 'en=Enemies were seen in {{region}}.; de=In {{region}} wurden Feinde gesehen.' },
  durationSeconds: 480,
  slots: { center: { tags: ['site'] } },
  event: {
    displayName: 'en=Enemy camp; de=Feindliches Lager', range: 64,
    stages: [{
      id: 0,
      onStart: [{ key: 'enemies', type: 'spawn_mob', mob: '{{enemy}}', level: '{{level}}', amount: '{{count}}', location: { incidentSite: 'center' } }],
      objectives: [{ key: 'defeat', type: 'kill_mob', display: 'en=Defeat the enemies; de=Besiegt die Feinde', mobs: ['{{enemy}}'], goal: '{{count}}' }]
    }]
  }
};
