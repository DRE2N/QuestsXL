import type { IndexEntry } from '../../model/contentIndex';

/** What Argus records, with the type of the files that define it. */
const TYPES = { skills: 'spellbookSpells', disciplines: 'hecateTraitlines', enemies: 'aetherMobs', quests: 'quests', events: 'events' } as const;

export type InsightKind = keyof typeof TYPES;
export type ContentFileRef = { type: string; path: string };

export const nameOf = (path: string) => path.split('/').at(-1)!.replace(/\.ya?ml$/i, '');
export const kindOf = (type: string) => (Object.keys(TYPES) as InsightKind[]).find((kind) => TYPES[kind] === type);

/** The file behind a recorded name. Variants of an event have the name of its file in front. */
export function findInsightFile(index: IndexEntry[], kind: InsightKind, name: string): ContentFileRef | undefined {
  const files = index.filter((entry) => entry.type === TYPES[kind]);
  return files.find((file) => nameOf(file.path) === name) ?? (kind === 'events'
    ? files.filter((file) => name.startsWith(`${nameOf(file.path)}_`)).sort((left, right) => nameOf(right.path).length - nameOf(left.path).length)[0] : undefined);
}

/** The part of the address that shows something, such as `skill=fireball`. */
export function insightHash(type: string, path: string) {
  const kind = kindOf(type), name = encodeURIComponent(nameOf(path));
  if (!kind) return undefined;
  return { skills: `skill=${name}`, enemies: `enemy=${name}`, quests: `quest=${name}`, disciplines: 'disciplines', events: 'events' }[kind];
}

type Row = Record<string, any>;
const number = (value: number) => value.toLocaleString('en', { maximumFractionDigits: value < 10 ? 1 : 0 });
const share = (part: number, all: number) => `${Math.round(Math.min(1, part / all) * 100)}%`;

/** The most important values of one row as short labels, undefined if nothing was recorded. */
export function describeInsight(kind: InsightKind, name: string, rows: Row[]): string | undefined {
  const row = rows.find((each) => (each.spell ?? each.discipline ?? each.name ?? each.quest ?? each.event) === name);
  const texts: Array<string | false> = [];
  if (kind === 'events') {
    const runs = rows.filter((each) => each.event === name || each.event.startsWith(`${name}_`));
    const all = runs.reduce((sum, each) => sum + each.runs, 0);
    if (all) texts.push(`${number(all)} runs`, `${share(runs.reduce((sum, each) => sum + each.completed, 0), all)} completed`);
  } else if (!row) return undefined;
  else if (kind === 'skills') texts.push(row.casts > 0 && `${number(row.casts)} uses`, row.casts > 0 && row.damage > 0 && `${number(row.damage / row.casts)} damage per use`,
    row.casts > 0 && row.damage > 0 && `${share(row.landed, row.casts)} hit rate`, row.casts > 0 && row.healing > 0 && `${number(row.healing / row.casts)} healing per use`);
  else if (kind === 'disciplines') texts.push(`${number(row.fights)} fights`, `${number(row.dealt)} damage per second`, `${share(row.falls, 1)} lost`);
  else if (kind === 'enemies') texts.push(`${number(row.kills)} killed`, `${number(row.deaths)} player deaths`);
  else texts.push(`${number(row.runs)} started`, row.runs > 0 && `${share(row.completed, row.runs)} completed`);
  return texts.filter(Boolean).join(' · ') || undefined;
}
