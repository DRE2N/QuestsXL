import { yaml, type Answers, type Question, type Template } from './shared';

const GOODS = 'Goods';
const LIFE = 'Town life';
const DEFENSE = 'Storage and defense';

type Extent = 'small' | 'medium' | 'large';
const SIZES: Record<Extent, { size: number; blocks: Record<string, number> }> = {
  small: { size: 6, blocks: { WALL: 48, ROOF: 30, DOORS: 1, CHEAP_WINDOW: 4, LIGHT_AND_WARMTH: 2, FURNITURE: 3 } },
  medium: { size: 8, blocks: { WALL: 170, ROOF: 85, DOORS: 2, WINDOW: 6, LIGHT_AND_WARMTH: 8, FURNITURE: 9 } },
  large: { size: 12, blocks: { WALL: 320, ROOF: 150, DOORS: 4, WINDOW: 10, LIGHT_AND_WARMTH: 18, FURNITURE: 16 } }
};
const extent = (value: Extent): Question => ({ id: 'extent', label: 'Size', kind: 'choice', value, options: [{ value: 'small', label: 'Small' }, { value: 'medium', label: 'Medium' }, { value: 'large', label: 'Large' }] });
const NEEDS: Question = { id: 'needs', label: 'Needs this building first', kind: 'building', value: 'village_center', optional: true };
const LEVEL: Question = { id: 'level', label: 'From faction level', kind: 'choice', value: 'HAMLET', options: ['HAMLET', 'VILLAGE', 'TOWN', 'CITY', 'METROPOLIS'].map((value) => ({ value, label: value[0] + value.slice(1).toLowerCase() })) };
const POPULATION = (value: string, id = 'population', label = 'For'): Question => ({ id, label, kind: 'population', value });
const goods = (id: string, label: string, value: string, amount: number, optional = false): Question[] => [{ id, label, kind: 'resource', value, optional }, { id: `${id}Amount`, label: 'Amount per day', kind: 'number', value: amount }];
const NAME = 'Add the name for players under Translations, Factions.';

function building(name: string, answers: Answers, icon: string, effects: Record<string, object>, blocks: Record<string, number> = {}, fields: object = {}) {
  const { size, blocks: usual } = SIZES[answers.extent as Extent];
  return yaml({
    displayName: name, size, ...(answers.level !== 'HAMLET' ? { requiredLevel: answers.level } : {}), icon, allowOverlap: true, ...fields,
    ...(answers.needs ? { requiredBuildings: { [answers.needs]: 1 } } : {}), requiredBlocks: { ...usual, ...blocks }, effects
  });
}
const produces = ({ makes, makesAmount }: Answers) => ({ ResourceProduction: { displayName: 'Production', production: { [makes]: makesAmount } } });
/** Nice for the people who live there, or a nuisance. */
const happiness = (levels: Record<string, string | number>) => ({ AddHappiness: { displayName: 'Happiness', levels } });

export const BUILDINGS: Template[] = [
  {
    id: 'producer', label: 'Raw materials', group: GOODS, description: 'Makes the same amount of a resource every day, like a mine or a hunting lodge.',
    questions: [...goods('makes', 'Makes', 'stone', 40), extent('small'), NEEDS, LEVEL], next: NAME,
    build: (_id, name, answers) => building(name, answers, 'IRON_PICKAXE', produces(answers), { CRAFTING: 2 })
  },
  {
    id: 'workshop', label: 'Workshop', group: GOODS, description: 'Turns up to two resources into another one. With too few goods it makes less.',
    questions: [...goods('uses', 'Uses', 'iron', 40), ...goods('second', 'Also uses', 'coal', 20, true), ...goods('makes', 'Makes', 'weapons', 20), extent('medium'), { ...NEEDS, value: 'citizen_house' }, LEVEL], next: NAME,
    build: (_id, name, answers) => building(name, answers, 'ANVIL', {
      ResourceConsumption: { displayName: 'Consumption', consumption: { [answers.uses]: answers.usesAmount, ...(answers.second ? { [answers.second]: answers.secondAmount } : {}) }, disableBuilding: false },
      ...produces(answers)
    }, { CRAFTING: 4 })
  },
  {
    id: 'field', label: 'Field or plantation', group: GOODS, description: 'Makes more the more of a certain block players plant or place there.',
    questions: [{ id: 'makes', label: 'Makes', kind: 'resource', value: 'vegetables' }, { id: 'block', label: 'Block that counts', kind: 'block', value: 'minecraft:carrots' }, { id: 'each', label: 'Amount for each block', kind: 'number', value: 0.3, min: 0 }, { id: 'most', label: 'Counts at most', kind: 'number', value: 200 }, extent('medium'), NEEDS, LEVEL],
    next: NAME,
    build: (_id, name, answers) => yaml({
      displayName: name, size: SIZES[answers.extent as Extent].size, ...(answers.level !== 'HAMLET' ? { requiredLevel: answers.level } : {}), icon: 'WHEAT', ...(answers.needs ? { requiredBuildings: { [answers.needs]: 1 } } : {}),
      requiredBlocks: { FENCES: 24, [String(answers.block).replace('minecraft:', '')]: 30 },
      effects: { BlockDependentResourceProduction: { displayName: 'Harvest', production: { [answers.makes]: 1 }, blockModifiers: { [String(answers.block).replace('minecraft:', '')]: answers.each }, maximumCountedBlocks: answers.most } }
    })
  },
  {
    id: 'supplier', label: 'Makes items', group: GOODS, description: 'Puts items into a chest for the members from time to time.',
    questions: [{ id: 'item', label: 'Item', kind: 'item' }, { id: 'amount', label: 'How many', kind: 'number', value: 1 }, { id: 'minutes', label: 'Every (minutes)', kind: 'number', value: 30 }, extent('small'), NEEDS, LEVEL], next: NAME,
    build: (_id, name, answers) => building(name, answers, 'CHEST', { ItemProduction: { displayName: 'Items', production: { [answers.item]: answers.amount }, interval: Math.max(1, Math.round(Number(answers.minutes) * 60)) } }, { CRAFTING: 2 })
  },
  {
    id: 'home', label: 'Home', group: LIFE, description: 'People move in and pay taxes. Can become a better home later.',
    questions: [POPULATION('peasant', 'population', 'Who lives there'), { id: 'homes', label: 'How many', kind: 'number', value: 12 }, { id: 'tax', label: 'Tax for each person', kind: 'number', value: 0.1, min: 0 }, { id: 'upgrade', label: 'Can become', kind: 'building', optional: true }, extent('small'), NEEDS, LEVEL], next: NAME,
    build: (_id, name, answers) => building(name, answers, 'OAK_DOOR', {
      AddHousing: { displayName: 'Homes', level: answers.population, amount: answers.homes, citizenSpawnChance: 0.9 }, PopulationTax: { displayName: 'Taxes', taxes: { [answers.population]: answers.tax } }
    }, {}, answers.upgrade ? { upgrade: { targetBuilding: answers.upgrade, requiredSatisfiedPaydays: 3, requiredBlocks: SIZES[answers.extent === 'small' ? 'medium' : 'large'].blocks } } : {})
  },
  {
    id: 'meeting', label: 'Place for the people', group: LIFE, description: 'Makes two groups of people happier, like an inn or a theater.',
    questions: [POPULATION('citizen'), { id: 'happy', label: 'Happier by (%)', kind: 'number', value: 4 }, POPULATION('patrician', 'others', 'Also for'), { id: 'othersHappy', label: 'Happier by (%)', kind: 'number', value: 2 }, extent('medium'), { ...NEEDS, value: 'citizen_house' }, LEVEL], next: NAME,
    build: (_id, name, answers) => building(name, answers, 'BELL', happiness({ [answers.others]: answers.othersHappy, [answers.population]: answers.happy }))
  },
  {
    id: 'decoration', label: 'Decoration', group: LIFE, description: 'Something small and pretty, like a garden or a statue. No roof or walls needed.',
    questions: [{ id: 'block', label: 'Made of', kind: 'block', value: 'minecraft:stone_bricks' }, { id: 'blocks', label: 'How many blocks', kind: 'number', value: 24 }, { id: 'flowers', label: 'How many flowers', kind: 'number', value: 10, min: 0 }, POPULATION('citizen'), { id: 'happy', label: 'Happier by (%)', kind: 'number', value: 2 }, NEEDS, LEVEL], next: NAME,
    build: (_id, name, answers) => yaml({
      displayName: name, size: 5, ...(answers.level !== 'HAMLET' ? { requiredLevel: answers.level } : {}), icon: 'FLOWER_POT', allowOverlap: true, ...(answers.needs ? { requiredBuildings: { [answers.needs]: 1 } } : {}),
      requiredBlocks: { [String(answers.block).replace('minecraft:', '')]: answers.blocks, ...(Number(answers.flowers) > 0 ? { FLOWERS: answers.flowers } : {}) }, effects: happiness({ [answers.population]: answers.happy })
    })
  },
  {
    id: 'storage', label: 'Storage', group: DEFENSE, description: 'The town can store more of up to three resources.',
    questions: [{ id: 'first', label: 'More room for', kind: 'resource', value: 'grain' }, { id: 'second', label: 'And for', kind: 'resource', optional: true }, { id: 'third', label: 'And for', kind: 'resource', optional: true }, { id: 'room', label: 'How much more', kind: 'number', value: 512 }, extent('medium'), NEEDS, LEVEL], next: NAME,
    build: (_id, name, answers) => building(name, answers, 'BARREL', { IncreaseResourceStorage: { displayName: 'Storage', storageIncrease: Object.fromEntries([answers.first, answers.second, answers.third].filter(Boolean).map((resource) => [resource, answers.room])) } })
  },
  {
    id: 'lookout', label: 'Lookout', group: DEFENSE, description: 'Warns the town when enemies come close.', questions: [{ id: 'range', label: 'How far it sees (blocks)', kind: 'number', value: 128 }, extent('medium'), { ...NEEDS, value: 'barracks' }, LEVEL], next: NAME,
    build: (_id, name, answers) => building(name, answers, 'SPYGLASS', { EnemyRadar: { displayName: 'Lookout', range: answers.range } })
  }
];
