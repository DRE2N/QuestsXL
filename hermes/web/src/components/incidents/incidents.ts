import { readTranslation } from '../../lib/translations';
import { asRecord } from '../../lib/values';
import { humanize } from '../../model/labels';

export const TASKS = ['hunt', 'escort', 'rescue', 'scout', 'repair', 'recover', 'defend'];
export const SIDES = [{ value: 'any', label: 'All alliances' }, { value: 'home', label: 'The alliance of the region' }, { value: 'foreign', label: 'The other alliances' }];
export const GROUPS = [{ value: 'any', label: 'Any number' }, { value: 'solo', label: 'One player' }, { value: 'group', label: 'A group' }];
export const THREATS = ['Calm', 'Uneasy', 'Threatened', 'Occupied'];

/** What living regions fill in for {{...}}. */
export const VARIABLES = ['enemy', 'archer', 'leader', 'leader_name', 'leader_name_en', 'leader_name_de', 'leader_health', 'leader_damage', 'leader_speed', 'leader_traits', 'friend', 'level', 'count', 'few', 'region', 'theme_en', 'theme_de'];

const KEY = /^[a-z][a-z0-9_-]{0,47}$/;
export const isRecipeId = (id: string) => KEY.test(id);

/** Its name for a list, with words in place of what is only known in the game. */
export function incidentName(id: string, value: unknown): string {
  const { en, any } = readTranslation(asRecord(asRecord(value).event).displayName);
  const name = (en || any || humanize(id)).replace(/\{\{\s*([a-z_]+?)(?:_en|_de)?\s*}}/g, (_, variable) => variable === 'theme' ? 'enemies' : humanize(variable).toLowerCase());
  return name.charAt(0).toUpperCase() + name.slice(1);
}

const SCENERY_STEPS = ['use_prop', 'location', 'place_scenery'];

export type SceneryStep = { key: string; type: string; scenery?: string; set: (scenery: string | undefined) => unknown };

/** Every step of the stages that can show scenery. `set` returns the stages with another choice. */
export function scenerySteps(stages: unknown): SceneryStep[] {
  const steps: SceneryStep[] = [];
  const visit = (value: unknown, replace: (next: unknown) => unknown, name = '') => {
    if (Array.isArray(value)) value.forEach((entry, at) => visit(entry, (next) => replace(value.map((other, index) => index === at ? next : other))));
    else if (value && typeof value === 'object') {
      const step = value as Record<string, unknown>;
      if (SCENERY_STEPS.includes(String(step.type))) {
        const { scenery, ...rest } = step;
        steps.push({
          key: String(step.key ?? name), type: String(step.type), scenery: scenery == null ? undefined : String(scenery),
          set: (next) => replace(next ? { ...rest, scenery: next } : rest)
        });
      }
      for (const [key, child] of Object.entries(step)) if (key !== 'location') visit(child, (next) => replace({ ...step, [key]: next }), key);
    }
  };
  visit(stages, (next) => next);
  return steps;
}

/** The most common mistakes in a recipe. The server checks the steps as well. */
export function recipeProblems(id: string, value: unknown): string[] {
  const recipe = asRecord(value), event = asRecord(recipe.event), slots = asRecord(recipe.slots);
  const problems: string[] = [];
  if (!KEY.test(id)) problems.push('The ID may only use small letters, digits, _ and -.');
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
  if ('regional' in recipe) for (const step of scenerySteps(event.stages)) {
    if (!step.scenery) problems.push(`Players cannot see where “${step.key}” is. Pick its scenery.`);
  }
  const used = JSON.stringify([event, recipe.regional ?? null]).matchAll(/\{\{\s*([A-Za-z0-9_.-]+)\s*}}/g);
  for (const name of new Set([...used].map((match) => match[1]))) {
    if (!('regional' in recipe)) problems.push(`{{${name}}} only works in living regions.`);
    else if (!VARIABLES.includes(name)) problems.push(`{{${name}}} does not exist.`);
  }
  return problems;
}
