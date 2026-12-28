import type { AssetCatalog, AssetOption, ComponentParam, EditorKind } from '../api/types';

const sources: Record<string, keyof AssetCatalog> = {
  'qxl.quests': 'quests', 'qxl.events': 'events', 'qxl.dialogues': 'dialogues',
  'qxl.locations': 'namedLocations', 'qxl.blocks': 'blocks',
  'aether.mobs': 'mobs', 'hephaestus.items': 'items', 'hephaestus.shops': 'hephaestusShops',
  'spellbook.spells': 'spellbookSpells', 'spellbook.traits': 'spellbookTraits', 'spellbook.effects': 'spellbookEffects',
  'hecate.classes': 'hecateClasses', 'hecate.traitlines': 'hecateTraitlines',
  'bukkit.worlds': 'worlds', 'bukkit.materials': 'materials', 'bukkit.entityTypes': 'entityTypes'
};

const legacy: Partial<Record<EditorKind, [string, boolean?]>> = {
  quest: ['qxl.quests'], event: ['qxl.events'], questOrEvent: ['qxl.quests,qxl.events'],
  dialogue: ['qxl.dialogues'], mob: ['aether.mobs'], mobList: ['aether.mobs', true],
  item: ['hephaestus.items'], itemList: ['hephaestus.items', true], blockList: ['qxl.blocks', true],
  shop: ['hephaestus.shops'], spell: ['spellbook.spells'], spellList: ['spellbook.spells', true],
  trait: ['spellbook.traits'], traitList: ['spellbook.traits', true], effect: ['spellbook.effects'],
  effectList: ['spellbook.effects', true], hecateClass: ['hecate.classes'],
  traitline: ['hecate.traitlines'], traitlineList: ['hecate.traitlines', true],
  world: ['bukkit.worlds'], material: ['bukkit.materials']
};

/** Some steps read several values from a single text with commas instead of a list. */
export function isCommaText(kind: EditorKind | undefined, param?: ComponentParam) {
  return kind === 'blockList' || Boolean(param?.multiple) && param?.javaType === 'Set';
}

export function assetBinding(assets: AssetCatalog, kind: EditorKind | undefined, source?: string, multiple?: boolean) {
  const binding = kind ? legacy[kind] : undefined;
  const sourceNames = (source || binding?.[0] || '').split(',').map((name) => name.trim()).filter(Boolean);
  if (sourceNames.length === 0) return null;
  const options = sourceNames.flatMap((name): AssetOption[] => {
    const direct = assets[sources[name]];
    const catalog = assets.sources?.[name] ?? direct;
    return Array.isArray(catalog) ? catalog.filter((entry): entry is AssetOption => 'id' in entry) : [];
  });
  return { options, multiple: multiple ?? binding?.[1] ?? false };
}
