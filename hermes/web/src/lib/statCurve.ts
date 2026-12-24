import { parseDocument } from 'yaml';

/** value(level) = base × multiplier × (1 + growth × (level − 1)) ^ exponent. Mirrors HClass.AttributeCurve and MobAttributeCurve. */
export type StatCurve = { base: number; multiplier?: number; growth: number; exponent: number };

export const MAX_LEVEL = 20;
/** The level whose handle bends the curve. */
export const SHAPE_LEVEL = 10;
export const MIN_EXPONENT = 0.2;
export const MAX_EXPONENT = 10;

export function curveStart(curve: StatCurve) {
  return curve.base * (curve.multiplier ?? 1);
}

export function curveValue(curve: StatCurve, level: number) {
  const gained = Math.min(Math.max(level, 1), MAX_LEVEL) - 1;
  return curveStart(curve) * Math.pow(1 + curve.growth * gained, curve.exponent);
}

/** Moves level 1 and keeps the max level value. A class multiplier is changed instead of the base all classes share. */
export function withStart(curve: StatCurve, value: number): StatCurve {
  const end = curveValue(curve, MAX_LEVEL);
  const target = Math.max(value, 0);
  const next = curve.multiplier !== undefined && curve.base > 0
    ? { ...curve, multiplier: Math.max(round(target / curve.base, 3), 0.001) }
    : { ...curve, base: round(target, 3) };
  return withEnd(next, end);
}

/** Moves the max level value and keeps level 1 and the exponent. Curves never fall. */
export function withEnd(curve: StatCurve, value: number): StatCurve {
  const start = curveStart(curve);
  if (start <= 0) return curve;
  const ratio = Math.max(value / start, 1);
  return { ...curve, growth: growthFor(ratio, curve.exponent) };
}

/** Bends the curve through the given value at SHAPE_LEVEL and keeps both ends. */
export function withShape(curve: StatCurve, value: number): StatCurve {
  const start = curveStart(curve);
  const ratio = curveValue(curve, MAX_LEVEL) / start;
  if (!canBend(curve)) return curve;
  const progress = (SHAPE_LEVEL - 1) / (MAX_LEVEL - 1);
  const middle = (exponent: number) => Math.pow(1 + (Math.pow(ratio, 1 / exponent) - 1) * progress, exponent);
  // A higher exponent always lowers the middle, so bisect.
  let low = Math.log(MIN_EXPONENT), high = Math.log(MAX_EXPONENT);
  for (let i = 0; i < 40; i++) {
    const mid = (low + high) / 2;
    if (middle(Math.exp(mid)) > value / start) low = mid;
    else high = mid;
  }
  const exponent = round(Math.exp((low + high) / 2), 3);
  return { ...curve, exponent, growth: growthFor(ratio, exponent) };
}

export function canBend(curve: StatCurve) {
  const start = curveStart(curve);
  return start > 0 && curveValue(curve, MAX_LEVEL) / start > 1.001;
}

export function readCurve(value: unknown): StatCurve | null {
  if (!value || typeof value !== 'object') return null;
  const raw = value as Record<string, unknown>;
  const numbers = [raw.base, raw.growth, raw.exponent, ...(raw.multiplier === undefined ? [] : [raw.multiplier])];
  if (!numbers.every((entry) => typeof entry === 'number' && Number.isFinite(entry))) return null;
  return raw as StatCurve;
}

/** Problems with an attributeCurves section, using the same rules as the plugins. */
export function curveProblems(curves: unknown): string[] {
  if (curves === undefined || curves === null) return [];
  if (typeof curves !== 'object' || Array.isArray(curves)) return ['Expected an attributeCurves section.'];
  const problems: string[] = [];
  for (const [attribute, raw] of Object.entries(curves)) {
    const curve = readCurve(raw);
    const isHealth = attribute.replace(/^minecraft:/, '') === 'max_health';
    if (!curve || curve.base < 0 || curve.growth < 0 || curve.exponent <= 0 || (curve.multiplier !== undefined && curve.multiplier <= 0)
        || (isHealth && curve.base <= 0) || !Number.isFinite(curveValue(curve, MAX_LEVEL))) {
      problems.push(`Invalid base, multiplier, growth, or exponent for ${attribute}.`);
    }
  }
  return problems;
}

/** Writes one curve, or removes it, and keeps the comments and layout of the file. */
export function setCurveInYaml(yaml: string, attribute: string, curve: StatCurve | undefined) {
  const doc = parseDocument(yaml || '{}');
  const path = ['attributeCurves', attribute];
  if (!curve) {
    doc.deleteIn(path);
  } else if (readCurve(doc.toJS()?.attributeCurves?.[attribute])) {
    for (const [key, value] of Object.entries(curve)) {
      if (doc.getIn([...path, key]) !== value) doc.setIn([...path, key], value);
    }
  } else {
    doc.setIn(path, doc.createNode(curve, { flow: true }));
  }
  return doc.toString({ lineWidth: 0, flowCollectionPadding: /\{ /.test(yaml) });
}

const ATTRIBUTE_LABELS: Record<string, string> = { stat_cdr: 'Cooldown reduction', stat_healingpower: 'Healing power', stat_crit_chance: 'Critical hit chance', stat_crit_damage: 'Critical hit damage', stat_energy_regen: 'Energy regeneration', stat_health_regen: 'Health regeneration' };

export function attributeLabel(attribute: string) {
  const known = ATTRIBUTE_LABELS[attribute.replace(/^minecraft:/, '')];
  if (known) return known;
  const name = attribute.replace(/^minecraft:/, '').replace(/^stat_/, '').replaceAll('_', ' ');
  return name.charAt(0).toUpperCase() + name.slice(1);
}

export function formatStat(value: number) {
  if (!Number.isFinite(value)) return '–';
  return String(round(value, value >= 100 ? 0 : value >= 10 ? 1 : 2));
}

function growthFor(ratio: number, exponent: number) {
  return round((Math.pow(ratio, 1 / exponent) - 1) / (MAX_LEVEL - 1), 5);
}

function round(value: number, digits: number) {
  const factor = 10 ** digits;
  return Math.round(value * factor) / factor;
}
