import { MAX_LEVEL } from './statCurve';
import { asRecord } from './values';

/** What a traitline adds to an attribute by level. Mirrors Hecate's LevelBonus. */
export type LevelBonus = { from: number; to: number; bend: number; every: number };

/** The level whose handle bends the curve. */
export const BEND_LEVEL = 10;
const round = (value: number) => Number(value.toFixed(3));

function progress(level: number, every: number) {
  return every <= 1 ? (level - 1) / (MAX_LEVEL - 1) : Math.floor(level / every) / Math.floor(MAX_LEVEL / every);
}

export function bonusValue({ from, to, bend, every }: LevelBonus, level: number) {
  return from + (to - from) * progress(Math.min(Math.max(level, 1), MAX_LEVEL), every) ** bend;
}

export function readBonus(raw: unknown): LevelBonus | null {
  if (typeof raw === 'number') return { from: raw, to: raw, bend: 1, every: 1 };
  const { from, to, bend = 1, every = 1 } = asRecord(raw);
  return [from, to, bend, every].every((value) => typeof value === 'number' && Number.isFinite(value)) && bend > 0 && every >= 1 && every <= MAX_LEVEL ? { from, to, bend, every } : null;
}

/** Leaves out what does not matter. */
export function writeBonus({ from, to, bend, every }: LevelBonus) {
  if (from === to) return from;
  return { from, to, ...(bend === 1 ? {} : { bend }), ...(every === 1 ? {} : { every }) };
}

export function canBendBonus(bonus: LevelBonus) {
  const part = progress(BEND_LEVEL, bonus.every);
  return bonus.from !== bonus.to && part > 0 && part < 1;
}

/** Bends the curve through a value at BEND_LEVEL and keeps both ends. */
export function bendThrough(bonus: LevelBonus, value: number): LevelBonus {
  if (!canBendBonus(bonus)) return bonus;
  const part = Math.min(Math.max((value - bonus.from) / (bonus.to - bonus.from), 0.001), 0.999);
  return { ...bonus, bend: Number(Math.min(Math.max(Math.log(part) / Math.log(progress(BEND_LEVEL, bonus.every)), 0.2), 6).toFixed(2)) };
}

/**
 * Turns the old table, which has what every single level adds, into curves.
 * `off` is how far a curve is from the table at most.
 */
export function bonusesFromTable(table: unknown, skip: ReadonlySet<string> = new Set()): Array<{ attribute: string; bonus: LevelBonus; off: number }> {
  const totals = new Map<string, number[]>();
  for (const [level, row] of Object.entries(asRecord(table))) {
    if (Number(level) < 1 || Number(level) > MAX_LEVEL) continue;
    for (const [attribute, gain] of Object.entries(asRecord(asRecord(row).attributes))) {
      const values = totals.get(attribute) ?? Array<number>(MAX_LEVEL).fill(0);
      for (let index = Number(level) - 1; index < MAX_LEVEL; index++) values[index] += Number(gain) || 0;
      totals.set(attribute, values);
    }
  }
  return [...totals].filter(([attribute, values]) => !skip.has(attribute.replace(/^minecraft:/, '')) && values.some((value) => value !== 0)).map(([attribute, values]) => {
    const ends = { from: round(values[0]), to: round(values[MAX_LEVEL - 1]), bend: 1 };
    const tries = [1, 2, 4, 5, 10].flatMap((every) => {
      const straight = { ...ends, every };
      return [straight, bendThrough(straight, values[BEND_LEVEL - 1])];
    });
    const rated = tries.map((bonus) => ({ attribute, bonus, off: round(Math.max(...values.map((value, index) => Math.abs(value - bonusValue(bonus, index + 1))))) }));
    return rated.reduce((best, next) => next.off < best.off ? next : best);
  });
}
