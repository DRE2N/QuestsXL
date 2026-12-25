/** Resources offered in the editors. Mirrors Resource.active() in Factions. */
export const RESOURCES = ['GRAIN', 'FRUIT', 'VEGETABLES', 'FISH', 'BREAD', 'MEAT', 'CHEESE', 'BEER', 'WINE', 'IRON', 'COPPER', 'WAX', 'BARRELS',
  'COAL', 'STONE', 'WOOD', 'LEATHER', 'SALT', 'SAND', 'QUARTZ', 'CALCITE', 'GRAVEL', 'CLAY', 'BRICKS', 'GLASS', 'CANDLES', 'MITHRIL', 'HORSES', 'SIEGE_EQUIPMENT', 'WEAPONS', 'ARMOR'];

/** No longer part of the economy. The server still accepts them, but nothing produces or uses them. */
const RETIRED_RESOURCES = ['COWS', 'PIGS', 'SHEEP', 'CHICKENS', 'GOLD', 'TOOLS', 'CLOTH', 'SILK', 'SPICES', 'JEWELRY', 'FURNITURE', 'BOOKS',
  'PAPER', 'INK'];

export function resourceProblem(key: string): string | null {
  const id = key.toUpperCase();
  if (RESOURCES.includes(id)) return null;
  return RETIRED_RESOURCES.includes(id) ? `${key} is no longer used, choose another resource` : `unknown resource ${key}`;
}
