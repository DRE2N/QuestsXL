import { asRecord } from '../lib/values';
import type { Spot } from './authoring';

export type PatternParameter = {
  id: string; type: string; label: string; help?: string; fallback?: unknown; suggested?: unknown; required: boolean;
  when?: Record<string, unknown>; options?: Record<string, unknown>; minimum: number; maximum: number;
};
export type PatternVersion = { number: number; changes: string; parameters: PatternParameter[]; examples: Record<string, unknown>; recipe: Record<string, unknown> };
export type Pattern = { id: string; name: string; description: string; versions: Record<string, PatternVersion> };
export type Patterns = { patterns: Record<string, Pattern>; errors: string[] };

export type RoutePart = 'center' | 'near' | 'far' | 'camp' | 'end';
export type Route = Partial<Record<RoutePart, Spot>>;
export const ROUTE_PARTS: Array<{ id: RoutePart; label: string }> = [
  { id: 'near', label: 'First marker' }, { id: 'center', label: 'Middle' }, { id: 'far', label: 'Second marker' }, { id: 'camp', label: 'Threat' }, { id: 'end', label: 'Destination of the wagon' }
];

/** An incident that only fills in a pattern. */
export type PatternUse = { pattern: string; version: number; values: Record<string, unknown>; overrides: Record<string, unknown> };

export function patternUse(recipe: unknown): PatternUse | null {
  const { pattern, version, values, overrides } = asRecord(recipe);
  return typeof pattern === 'string' && pattern ? { pattern, version: Number(version ?? 0), values: asRecord(values), overrides: asRecord(overrides) } : null;
}

export const newestVersion = (pattern: Pattern | undefined) => Math.max(0, ...Object.keys(pattern?.versions ?? {}).map(Number));

/** What a parameter is worth, also if nothing was chosen. */
export const valueOf = (parameter: PatternParameter, values: Record<string, unknown>) => values[parameter.id] ?? parameter.fallback;

/** The parameters that matter for what was chosen so far. */
export function shownParameters(version: PatternVersion, values: Record<string, unknown>) {
  const all = new Map(version.parameters.map((parameter) => [parameter.id, parameter]));
  return version.parameters.filter(({ when }) => Object.entries(when ?? {}).every(([id, wanted]) => {
    const parameter = all.get(id);
    return parameter && String(valueOf(parameter, values)) === String(wanted);
  }));
}

/** What still has to be chosen. */
export function missingValues(version: PatternVersion, values: Record<string, unknown>) {
  return shownParameters(version, values).filter((parameter) => {
    if (!parameter.required) return false;
    const value = valueOf(parameter, values);
    // A name in braces is only filled in by living regions, where these parameters are not shown.
    return value == null || value === '' || values[parameter.id] == null && /^\{\{.*}}$/.test(String(value)) || parameter.type === 'route' && ROUTE_PARTS.some(({ id }) => !asRecord(value)[id]);
  });
}

/** The incidents of a file that follow a pattern, by their ID. */
export function usesOf(recipes: Record<string, unknown>, pattern: string) {
  return Object.entries(recipes).flatMap(([id, recipe]) => {
    const use = patternUse(recipe);
    return use?.pattern === pattern ? [{ id, use }] : [];
  });
}
