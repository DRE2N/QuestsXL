import { asRecord } from '../../lib/values';

export const PROJECT_EFFECTS: Record<string, { label: string; strength?: string; most?: number }> = {
  FOOD: { label: 'Fills up hunger' },
  HEAL: { label: 'Heals outside of combat', strength: 'Health per second', most: 100 },
  SPEED: { label: 'Faster walking', strength: 'Faster by', most: 50 }
};

/** Mirrors ProjectRules.validate. */
export function projectProblems(value: unknown): string[] {
  if (value == null) return [];
  const projects = asRecord(value), services = Object.entries(asRecord(projects.services)), problems: string[] = [];
  const whole = (entry: Record<string, any>, key: string, label: string, min: number, max: number) => {
    if (key in entry && (!Number.isInteger(entry[key]) || entry[key] < min || entry[key] > max)) problems.push(`${label} must be a whole number between ${min} and ${max}.`);
  };
  whole(projects, 'days', 'Projects: the days to collect goods', 1, 60);
  whole(projects, 'serviceDays', 'Projects: the days a service runs', 1, 60);
  whole(projects, 'minimumUnits', 'Projects: the least units', 1, 100000);
  const share = Number(projects.minimumShare ?? 0);
  if (!(share >= 0 && share <= 1)) problems.push('Projects: the share for points must be between 0 and 100 %.');
  if (services.length < 2) problems.push('Projects need at least two services to choose from.');
  for (const [id, entry] of services) {
    const service = asRecord(entry), name = service.name?.en || id, effect = PROJECT_EFFECTS[String(service.effect)];
    if (!service.name?.en?.trim() || !service.name?.de?.trim()) problems.push(`${name}: needs a name in both languages.`);
    if (!effect) problems.push(`${name}: choose an effect.`);
    else if (effect.most && !(service.strength >= 1 && service.strength <= effect.most)) problems.push(`${name}: the strength must be between 1 and ${effect.most} %.`);
    whole(service, 'radius', `${name}: the blocks around the place`, 4, 48);
    whole(service, 'minutes', `${name}: the minutes after leaving`, 0, 120);
  }
  return problems;
}
