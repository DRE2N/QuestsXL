import { asRecord, isPlainObject } from '../lib/values';

export type SkillDetail = { scaling?: string; label?: unknown; value?: unknown };

/** One paragraph per list entry in the file, an empty line between them in the editor. */
export function paragraphsToText(value: unknown): string {
  return Array.isArray(value) ? value.join('\n\n') : typeof value === 'string' ? value : '';
}

/** Keeps the empty lines at the end, so that the next paragraph can be typed. */
export function textToParagraphs(text: string): string[] {
  return text === '' ? [] : text.split('\n\n');
}

const LISTED_ONLY = new Set(['class', 'name', 'description', 'tooltip', 'coefficients', 'availablePlaceholders']);

/** The names a text can use in braces, the ones that grow with a stat first. */
export function skillValues(data: Record<string, any>): string[] {
  const listed = Object.values(asRecord(data.availablePlaceholders)).map(String).filter((name) => !name.includes('.') && !/(Min|Max)$/.test(name));
  const own = Object.entries(data).filter(([key, value]) => !LISTED_ONLY.has(key) && !isPlainObject(value) && !Array.isArray(value)).map(([key]) => key);
  return [...new Set([...scalingParts(data), ...listed, ...own])];
}

/** The parts of a skill that grow with a stat. A skill with one part calls it after the stat. */
export function scalingParts(data: Record<string, any>): string[] {
  const coefficients = asRecord(data.coefficients);
  const parts = ['players', 'entities'].flatMap((side) => Object.entries(asRecord(coefficients[side])).map(([key, value]) => isPlainObject(value) ? key : key.slice(key.lastIndexOf('_') + 1)));
  return [...new Set(parts)];
}

/** Values in blocks, seconds and so on that can stand next to the cooldown. */
export function reachValues(data: Record<string, any>): string[] {
  return Object.entries(data).filter(([key, value]) => typeof value === 'number' && /range|radius|distance/i.test(key)).map(([key]) => key);
}
