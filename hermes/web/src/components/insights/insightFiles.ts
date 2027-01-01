import type { IndexEntry } from '../../model/contentIndex';

/** What Argus records, with the type of the files that define it. */
const TYPES = { skills: 'spellbookSpells', disciplines: 'hecateTraitlines', enemies: 'aetherMobs', quests: 'quests', events: 'events' } as const;

/** Only named in the insights, without values of their own. */
const FILE_TYPES = { ...TYPES, items: 'hephaestusItems', effects: 'spellbookEffects', traits: 'spellbookTraits', dungeons: 'ariadneDungeons', chambers: 'ariadneChambers' } as const;

/** Where the server keeps the files of a type. Longer folders come first. */
const FOLDERS: Array<[string, string]> = [
  ['Spellbook/spells/', 'spellbookSpells'], ['Spellbook/traits/', 'spellbookTraits'], ['Spellbook/effects/', 'spellbookEffects'],
  ['Aether/creatures/', 'aetherMobs'], ['Hephaestus/items/', 'hephaestusItems'], ['Hephaestus/upgrades/', 'hephaestusUpgrades'],
  ['Hephaestus/recipes/', 'hephaestusJobRecipes'], ['Hephaestus/shops/', 'hephaestusShops'], ['Hecate/classes/', 'hecateClasses'], ['Hecate/traitlines/', 'hecateTraitlines'],
  ['QuestsXL/quests/', 'quests'], ['QuestsXL/events/', 'events'], ['QuestsXL/interactions/', 'interactions'], ['QuestsXL/macros/', 'macros'], ['QuestsXL/dialogues/', 'dialogues'],
  ['Factions/buildings/', 'factionsBuildings'], ['Factions/palettes/', 'factionsPalettes'], ['Ariadne/dungeons/', 'ariadneDungeons'], ['Ariadne/chambers/', 'ariadneChambers']
];

/** Types that are a single file. */
const SINGLE_FILES: Record<string, string> = {
  'Aether/mob-attribute-curves.yml': 'aetherCurves', 'Aether/mob-spawns.yml': 'aetherSpawns', 'Hephaestus/cosmetics.yml': 'hephaestusCosmetics', 'Hephaestus/silk_drops.yml': 'hephaestusSilkDrops', 'Hephaestus/refining.yml': 'hephaestusRefining', 'Hephaestus/repair.yml': 'hephaestusRepair', 'Hephaestus/materials.yml': 'hephaestusMaterials',
  'Hecate/combat.yml': 'hecateCombat', 'Hecate/masteries.yml': 'hecateMasteries', 'Hecate/trials.yml': 'hecateTrials', 'Hecate/travelLooks.yml': 'hecateTravelLooks',
  'QuestsXL/worldPoints.yml': 'worldPoints', 'QuestsXL/eventChains.yml': 'eventChains', 'Factions/buildingTags.yml': 'factionsBuildingTags', 'Factions/home/home.yml': 'factionsHome', 'Factions/titles.yml': 'factionsTitles',
  'Factions/hunger.yml': 'factionsHunger', 'Ariadne/powers.yml': 'ariadnePowers', 'Ariadne/trials.yml': 'ariadneTrials', 'Factions/living/living.yml': 'factionsLiving', 'QuestsXL/incidents.yml': 'incidents',
  ...Object.fromEntries(['upgrades:WarUpgrades', 'logistics', 'campaign', 'scoring', 'edicts', 'population', 'gear', 'metas', 'landsturm', 'economy', 'charters', 'quarter'].map((entry) => {
    const [file, type = file[0].toUpperCase() + file.slice(1)] = entry.split(':');
    return [`Factions/war/${file}.yml`, `factions${type}`];
  }))
};

export type InsightKind = keyof typeof TYPES;
export type FileKind = keyof typeof FILE_TYPES;
export type ContentFileRef = { type: string; path: string };

export const nameOf = (path: string) => path.split('/').at(-1)!.replace(/\.ya?ml$/i, '');
export const kindOf = (type: string) => (Object.keys(TYPES) as InsightKind[]).find((kind) => TYPES[kind] === type);

/** The file behind a recorded name. Variants of an event have the name of its file in front. */
export function findInsightFile(index: IndexEntry[], kind: FileKind, name: string): ContentFileRef | undefined {
  const files = index.filter((entry) => entry.type === FILE_TYPES[kind]);
  if (kind === 'items') {
    // Two namespaces can have an item with the same name.
    const [namespace, key] = name.includes(':') ? name.split(':') : ['erethon', name];
    const same = files.filter((file) => nameOf(file.path) === key);
    return same.find((file) => file.path.split('/').includes(namespace)) ?? (namespace === 'minecraft' ? undefined : same[0]);
  }
  return files.find((file) => nameOf(file.path) === name) ?? (kind === 'events'
    ? files.filter((file) => name.startsWith(`${nameOf(file.path)}_`)).sort((left, right) => nameOf(right.path).length - nameOf(left.path).length)[0] : undefined);
}

/** The editor for a file of the server, if there is one. */
export function findChangedFile(index: IndexEntry[], path: string): ContentFileRef | undefined {
  // The list of a single file has nothing else, so its editor opens it without a path.
  if (SINGLE_FILES[path]) return { type: SINGLE_FILES[path], path: '' };
  const folder = FOLDERS.find(([start]) => path.startsWith(start));
  if (!folder) return undefined;
  const rest = path.slice(folder[0].length);
  return index.find((entry) => entry.type === folder[1] && entry.path === rest);
}

/** The part of the address that shows something, such as `skill=fireball`. */
export function insightHash(type: string, path: string) {
  const kind = kindOf(type), name = encodeURIComponent(nameOf(path));
  if (!kind) return undefined;
  return { skills: `skill=${name}`, enemies: `enemy=${name}`, quests: `quest=${name}`, disciplines: 'disciplines', events: `event=${name}` }[kind];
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
