import { humanize } from '../../model/labels';

export const POWER_GROUPS = [
  { id: 'wolf', label: 'Wolf', hint: 'Fast attacks and a pack.' },
  { id: 'bear', label: 'Bear', hint: 'Toughness and tremors.' },
  { id: 'serpent', label: 'Serpent', hint: 'Poison that spreads.' },
  { id: 'raven', label: 'Raven', hint: 'Dodging, critical hits and storms of feathers.' },
  { id: 'free', label: 'Without a patron', hint: 'Boons that fit everyone.' },
  { id: 'evolution', label: 'Evolutions', hint: 'Change a skill of a discipline. Players find them behind elites and guardians.' },
  { id: 'bargain', label: 'Bargains', hint: 'Pacts are strong and have a price. Fusions need boons of two patrons. Players find both at shrines.' }
];

export function groupOf(power: Record<string, any>): string {
  if (power.kind === 'evolution') return 'evolution';
  if (power.kind === 'pact' || power.kind === 'fusion') return 'bargain';
  return typeof power.patron === 'string' ? power.patron.toLowerCase() : 'free';
}

const LABELS: Record<string, string> = {
  damage: 'Damage', heal: 'Healing', share: 'Share', seconds: 'Seconds', radius: 'Radius in blocks', range: 'Range in blocks', chance: 'Chance', limit: 'At most this many times',
  longest: 'At most this many seconds', targets: 'Enemies hit', kills: 'Defeated enemies needed', cooldown: 'Seconds off cooldowns', slow: 'Slower by', protection: 'Protection',
  extra: 'Seconds for each kill', wolves: 'Wolves', health: 'Health', speed: 'Speed', waves: 'Waves', width: 'Width in blocks'
};
export const valueLabel = (key: string) => LABELS[key] ?? humanize(key);

/** Values that the texts show as a percentage are edited as one, too. */
export function isShare(key: string, power: Record<string, any>): boolean {
  return [power.text, power.short].flatMap((texts) => Object.values(texts ?? {})).some((text) => String(text).includes(`{${key}%}`));
}

export function fillText(text: string, values: Record<string, unknown>): string {
  return text.replace(/\{(\w+)(%?)}/g, (whole, key: string, percent: string) => {
    if (typeof values[key] !== 'number') return whole;
    const value = percent ? Math.round(Number(values[key]) * 1000) / 10 : Number(values[key]);
    return `${value}${percent}`;
  });
}

export function powerProblems(power: Record<string, any>): string[] {
  const problems: string[] = [];
  for (const [language, label] of [['en', 'English'], ['de', 'German']]) {
    if (!String(power.name?.[language] ?? '').trim()) problems.push(`the ${label} name is missing.`);
    const text = String(power.text?.[language] ?? '');
    if (!text.trim()) problems.push(`the ${label} description is missing.`);
    for (const [, key] of text.matchAll(/\{(\w+)%?}/g)) if (typeof power.values?.[key] !== 'number') problems.push(`the ${label} description uses {${key}}, which has no number.`);
    // The player list shows the name of a power without a short effect.
    const short = String(power.short?.[language] ?? '');
    if (power.short && !short.trim()) problems.push(`the ${label} short effect is missing.`);
    if (short.length > 60) problems.push(`the ${label} short effect is too long for the player list.`);
    for (const [, key] of short.matchAll(/\{(\w+)%?}/g)) if (typeof power.values?.[key] !== 'number') problems.push(`the ${label} short effect uses {${key}}, which has no number.`);
  }
  return problems;
}
