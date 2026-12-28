import type { AssetCatalog, AssetOption, Catalog, VariableOption } from '../api/types';

type Filled = { label: string; /** Stands for it in a sentence. */ word: string; /** The pickers that offer it. */ source?: string; /** The number fields that offer it. */ fields?: string[]; text?: boolean };

/** What living regions fill in for `{{...}}` when an incident starts. */
export const FILLED: Record<string, Filled> = {
  enemy: { label: 'Enemy of the region', word: 'enemy', source: 'aether.mobs' },
  archer: { label: 'Archer of the region', word: 'archer', source: 'aether.mobs' },
  leader: { label: 'Leader of the region', word: 'leader', source: 'aether.mobs' },
  friend: { label: 'Friendly person', word: 'friendly person', source: 'aether.mobs' },
  leader_traits: { label: 'Traits of the leader', word: 'traits of the leader', source: 'spellbook.traits' },
  level: { label: 'Level of the players there', word: 'of the players', fields: ['level'] },
  count: { label: 'Many, 3 to 8 depending on players', word: 'many', fields: ['amount', 'goal', 'count'] },
  few: { label: 'A few, 1 to 4 depending on players', word: 'a few', fields: ['amount', 'goal', 'count'] },
  leader_health: { label: 'Health of the leader', word: 'health of the leader' },
  leader_damage: { label: 'Damage of the leader', word: 'damage of the leader' },
  leader_speed: { label: 'Speed of the leader', word: 'speed of the leader' },
  region: { label: 'Name of the region', word: 'the region', text: true },
  leader_name: { label: 'Name of the leader', word: 'leader name', text: true },
  leader_name_en: { label: 'Name of the leader, English', word: 'leader name', text: true },
  leader_name_de: { label: 'Name of the leader, German', word: 'leader name', text: true },
  theme_en: { label: 'Name of the enemies, English', word: 'enemies', text: true },
  theme_de: { label: 'Name of the enemies, German', word: 'enemies', text: true }
};

const TOKEN = /\{\{\s*([A-Za-z0-9_.-]+)\s*}}/g;

/** The name in a value that consists of nothing but `{{name}}`. */
export function filledName(value: unknown): string | undefined {
  return typeof value === 'string' ? /^\s*\{\{\s*([A-Za-z0-9_.-]+)\s*}}\s*$/.exec(value)?.[1] : undefined;
}

/** Puts words in place of what is only known in the game. */
export function filledWords(text: string) {
  return text.replace(TOKEN, (token, name) => FILLED[name]?.word ?? token);
}

/** What a number field can be filled with, as choices. */
export function filledNumbers(field: string, value: unknown) {
  const current = filledName(value);
  return Object.entries(FILLED).filter(([name, { fields }]) => name === current || fields?.includes(field)).map(([name, { label }]) => ({ value: `{{${name}}}`, label }));
}

/** Offers what living regions fill in along with the mobs and traits. */
export function withFilledAssets(assets: AssetCatalog): AssetCatalog {
  const options = (source: string): AssetOption[] => Object.entries(FILLED).filter(([, filled]) => filled.source === source).map(([name, { label }]) => ({ id: `{{${name}}}`, displayName: label }));
  const add = (source: string, known: AssetOption[] | undefined) => [...options(source), ...known ?? []];
  const mobs = add('aether.mobs', assets.sources?.['aether.mobs'] ?? assets.mobs), traits = add('spellbook.traits', assets.sources?.['spellbook.traits'] ?? assets.spellbookTraits);
  return { ...assets, mobs, spellbookTraits: traits, sources: { ...assets.sources, 'aether.mobs': mobs, 'spellbook.traits': traits } };
}

/** Offers the names of the region and its enemies in texts. */
export function withFilledTexts(catalog: Catalog): Catalog {
  const texts: VariableOption[] = Object.entries(FILLED).filter(([, { text }]) => text).map(([name, { label }]) => ({ id: name, token: `{{${name}}}`, source: label }));
  return { ...catalog, variables: { ...catalog.variables, builtins: [...texts, ...catalog.variables?.builtins ?? []] } };
}
