import { yaml, type Question, type Template } from './shared';

const GEAR = 'Equipment';
const USE = 'To use';
const OTHER = 'Materials and more';

const label = (value: string, text: string) => ({ value, label: text });
const LEVEL: Question = { id: 'level', label: 'Item level', kind: 'number', value: 10 };
const RARITY: Question = { id: 'rarity', label: 'Rarity', kind: 'choice', value: 'RARE', options: [label('COMMON', 'Common'), label('UNCOMMON', 'Uncommon'), label('RARE', 'Rare'), label('EPIC', 'Epic'), label('LEGENDARY', 'Legendary')] };
const SOCKETS: Question = { id: 'sockets', label: 'Sockets for orbs', kind: 'choice', value: 'RG', options: [label('-', 'None'), label('R', 'Red'), label('RG', 'Red, green'), label('RGB', 'Red, green, blue'), label('RGBP', 'Red, green, blue, any')] };

type Fields = { base: string; category: [string, string]; components?: object } & Record<string, unknown>;

function item(id: string, name: string, { base, category: [en, de], components, ...rest }: Fields) {
  const key = `erethon:${id.toLowerCase()}`;
  const patch = JSON.stringify({ ...components, 'minecraft:custom_data': `{hephaestus-id:"${key}"}`, DataVersion: 5141 }, null, 2);
  return yaml({ key, baseItem: `minecraft:${base}`, name: { en: name, de: name }, category: { en, de }, flavour: { en: '', de: '' }, ...rest, patch });
}

/** One level and rarity with a fixed set of sockets. */
const rolled = (level: string | number, rarity: string | number, sockets: string | number = '-') => ({
  level: [{ min: level, max: level, weight: 100 }],
  rarity: { [level]: { [rarity]: 100 } },
  ...(sockets !== '-' ? { socketPatterns: { [String(rarity).toLowerCase()]: { [level]: { [sockets]: 100 } } } } : {})
});

const WEAPONS: Record<string, { name: string; base: string; tag?: string }> = {
  sword: { name: 'Sword', base: 'iron_sword' }, shortsword: { name: 'Shortsword', base: 'iron_sword', tag: 'sword' }, greatsword: { name: 'Greatsword', base: 'iron_sword' }, dagger: { name: 'Dagger', base: 'iron_sword' },
  axe: { name: 'Battle axe', base: 'iron_axe' }, glaive: { name: 'Glaive', base: 'iron_sword' }, spear: { name: 'Spear', base: 'trident' }, seeker: { name: 'Seeker', base: 'iron_sword' }, shield: { name: 'Shield', base: 'shield' }
};
const FOOD = [label('bread', 'Bread'), label('rabbit_stew', 'Stew'), label('cooked_beef', 'Roast'), label('pumpkin_pie', 'Pie'), label('cookie', 'Biscuit'), label('apple', 'Fruit')];
const COLORS = [label('16776960', 'Yellow'), label('13382451', 'Red'), label('3368652', 'Blue'), label('3381555', 'Green'), label('8073150', 'Purple'), label('14277081', 'White')];
const BONUS = (stat: string, amount: number, minutes: number): Question[] => [{ id: 'stat', label: 'Improves', kind: 'stat', value: stat }, { id: 'bonus', label: 'By', kind: 'number', value: amount }, { id: 'minutes', label: 'Lasts (minutes)', kind: 'number', value: minutes }];
const bonus = (kind: string, { stat, bonus, minutes }: Record<string, string | number>) => ({ kind, minutes, attributes: { [stat]: bonus } });

export const ITEMS: Template[] = [
  {
    id: 'weapon', label: 'Weapon', group: GEAR, description: 'With level, rarity, sockets and durability.',
    questions: [{ id: 'kind', label: 'Weapon', kind: 'choice', value: 'sword', options: Object.entries(WEAPONS).map(([value, { name }]) => label(value, name)) }, LEVEL, RARITY, SOCKETS, { id: 'durability', label: 'Durability', kind: 'number', value: 12500 }],
    next: 'Special stats can be added under Stats.',
    build: (id, name, { kind, level, rarity, sockets, durability }) => {
      const { base, tag } = WEAPONS[kind];
      return item(id, name, { base, model: `erethon:${kind}`, category: ['Weapon', 'Waffe'], tags: ['equipment.weapon', `weapon.${tag ?? kind}`], random: rolled(level, rarity, sockets), components: { 'minecraft:max_damage': durability } });
    }
  },
  {
    id: 'armor', label: 'Armor', group: GEAR, description: 'One piece of light or heavy armor. Decides which classes can wear it.',
    questions: [
      { id: 'weight', label: 'Kind', kind: 'choice', value: 'light', options: [label('light', 'Light'), label('heavy', 'Heavy')] }, { id: 'piece', label: 'Piece', kind: 'choice', value: 'chestplate', options: [label('helmet', 'Helmet'), label('chestplate', 'Chestplate'), label('leggings', 'Leggings'), label('boots', 'Boots')] },
      LEVEL, RARITY, { ...SOCKETS, value: 'R' }
    ],
    next: 'Special stats can be added under Stats.',
    build: (id, name, { weight, piece, level, rarity, sockets }) => item(id, name, { base: `${weight === 'light' ? 'leather' : 'iron'}_${piece}`, category: ['Armor', 'Rüstung'], tags: ['equipment.armor', `armor.${weight}`], random: rolled(level, rarity, sockets) })
  },
  {
    id: 'jewelry', label: 'Jewelry', group: GEAR, description: 'A ring or a necklace that improves one stat.',
    questions: [{ id: 'kind', label: 'Kind', kind: 'choice', value: 'ring', options: [label('ring', 'Ring'), label('necklace', 'Necklace')] }, LEVEL, RARITY, { id: 'stat', label: 'Improves', kind: 'stat', value: 'max_health' }, { id: 'bonus', label: 'By', kind: 'number', value: 20 }],
    build: (id, name, { kind, level, rarity, stat, bonus: amount }) => item(id, name, { base: 'gold_nugget', category: ['Accessories', 'Zubehör'], tags: ['accessories', kind], random: rolled(level, rarity), baseAttributes: { [stat]: { [level]: amount } }, components: { 'minecraft:max_stack_size': 1 } })
  },
  {
    id: 'orb', label: 'Orb', group: GEAR, description: 'Goes into a socket of the same color and improves the equipment.',
    questions: [{ id: 'upgrade', label: 'What it improves', kind: 'upgrade' }, { id: 'color', label: 'Color', kind: 'choice', value: 'red', options: [label('red', 'Red'), label('green', 'Green'), label('blue', 'Blue')] }, LEVEL, RARITY],
    build: (id, name, { upgrade, color, level, rarity }) => item(id, name, { base: { red: 'red_dye', green: 'green_dye', blue: 'cyan_dye' }[color as string]!, category: ['Orb', 'Orb'], orbColor: color, grantedUpgrade: upgrade, random: rolled(level, rarity) })
  },
  {
    id: 'meal', label: 'Meal', group: USE, description: 'Fills up and improves a stat for a while.',
    questions: [{ id: 'look', label: 'Looks like', kind: 'choice', value: 'rabbit_stew', options: FOOD }, { id: 'nutrition', label: 'Fills up by (half drumsticks)', kind: 'number', value: 8 }, ...BONUS('max_health', 100, 30)],
    build: (id, name, answers) => item(id, name, { base: String(answers.look), category: ['Food', 'Essen'], tags: ['food'], bonus: bonus('food', answers), components: { 'minecraft:consumable': { sound: 'minecraft:entity.generic.eat' }, 'minecraft:food': { nutrition: answers.nutrition, saturation: Number(answers.nutrition) } } })
  },
  {
    id: 'potion', label: 'Drink or potion', group: USE, description: 'Improves a stat for a short time. Works together with a meal.',
    questions: [{ id: 'color', label: 'Color', kind: 'choice', value: '13382451', options: COLORS }, ...BONUS('advantage_physical', 10, 10)],
    build: (id, name, answers) => item(id, name, { base: 'potion', category: ['Potions', 'Tränke'], tags: ['potion'], bonus: bonus('potion', answers), components: { 'minecraft:potion_contents': { custom_color: Number(answers.color) } } })
  },
  {
    id: 'oil', label: 'Weapon oil', group: USE, description: 'Players put it on their weapon to make it better for a while.',
    questions: BONUS('advantage_physical', 10, 15),
    build: (id, name, answers) => item(id, name, { base: 'slime_ball', category: ['Weapon oils', 'Waffenöle'], tags: ['oil'], bonus: bonus('coating', answers) })
  },
  {
    id: 'questItem', label: 'Quest item', group: OTHER, description: 'A key, a letter or a relic. It glows and does not stack.',
    questions: [{ id: 'look', label: 'Looks like', kind: 'choice', value: 'paper', options: [label('paper', 'Letter'), label('book', 'Book'), label('tripwire_hook', 'Key'), label('amethyst_shard', 'Crystal'), label('bone', 'Bone'), label('gold_nugget', 'Jewelry'), label('filled_map', 'Map')] }],
    next: 'Write a short flavor text, so that players know what it is.',
    build: (id, name, { look }) => item(id, name, { base: String(look), category: ['Quest item', 'Questgegenstand'], tags: ['quest'], components: { 'minecraft:max_stack_size': 1, 'minecraft:enchantment_glint_override': true } })
  },
  {
    id: 'material', label: 'Crafting material', group: OTHER, description: 'Can be used in recipes. Rare ones are easy to recognize by their color.',
    questions: [
      { id: 'look', label: 'Looks like', kind: 'choice', value: 'leather', options: [label('iron_ingot', 'Ingot'), label('iron_nugget', 'Metal part'), label('leather', 'Leather'), label('string', 'Thread'), label('feather', 'Cloth'), label('emerald', 'Gemstone'), label('stick', 'Wood'), label('gunpowder', 'Powder')] },
      { id: 'rarity', label: 'Color of the name', kind: 'choice', value: 'common', options: [label('common', 'White'), label('uncommon', 'Yellow'), label('rare', 'Light blue'), label('epic', 'Purple')] }
    ],
    next: 'Add a recipe that uses it, or let a mob drop it.',
    build: (id, name, { look, rarity }) => item(id, name, { base: String(look), category: ['Crafting', 'Handwerk'], components: rarity === 'common' ? {} : { 'minecraft:rarity': rarity } })
  },
  {
    id: 'tool', label: 'Tool', group: OTHER, description: 'For mining and farming, with its own durability.',
    questions: [
      { id: 'tool', label: 'Tool', kind: 'choice', value: 'pickaxe', options: [label('pickaxe', 'Pickaxe'), label('axe', 'Axe'), label('shovel', 'Shovel'), label('hoe', 'Hoe')] },
      { id: 'speed', label: 'As fast as', kind: 'choice', value: 'iron', options: [label('stone', 'Stone'), label('iron', 'Iron'), label('diamond', 'Diamond'), label('netherite', 'Netherite')] }, { id: 'durability', label: 'Durability', kind: 'number', value: 500 }
    ],
    build: (id, name, { tool, speed, durability }) => item(id, name, { base: `${speed}_${tool}`, category: ['Tool', 'Werkzeug'], components: { 'minecraft:max_damage': durability } })
  }
];
