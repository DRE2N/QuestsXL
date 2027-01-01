import { mobClass } from '../mobs';
import { ADVANCED, yaml, type Answers, type Question, type Template } from './shared';

const ENEMIES = 'Enemies';
const PEOPLE = 'People';
const ANIMALS = 'Animals';

const SKIN = 'https://minesk.in/';
const FIGHTERS = [
  { value: '05da1152e81a4b8b975e04ca53ad454f', label: 'Bandit' }, { value: 'c728ab365ec94f61af0a56a923a3eaa3', label: 'Bandit leader' },
  { value: '197f02b409d344058650720278f12fe2', label: 'Bandit captain' }, { value: '716f33f468a74271aec8205066142328', label: 'Soldier' }
];
const CIVILIANS = [
  { value: '58a0ff5bc8a24ea988c414cd62be6a5c', label: 'Villager' }, { value: '8f404e401716448192c8edc1125065d1', label: 'Citizen' },
  { value: 'edaac7f9a67748008640e647c78015e0', label: 'Baker' }, { value: '37acc19d15ca443ba9fda81629f320a1', label: 'Guard' }
];
const skin = (options: typeof FIGHTERS): Question => ({ id: 'skin', label: 'Looks like', kind: 'choice', value: options[0].value, options });
const look = (value: string): Question => ({ id: 'look', label: 'Looks like', kind: 'entity', value });
const weapon = (value: string): Question => ({ id: 'weapon', label: 'Weapon', kind: 'item', value, optional: true });
const spell = (value: string, label = 'Special attack', id = 'spell'): Question => ({ id, label, kind: 'spell', value });
const LEVEL: Question = { id: 'level', label: 'Usual level', kind: 'number', value: 5 };
const RANK: Question = { id: 'rank', label: 'How strong', kind: 'choice', value: 'trash', options: [{ value: 'minion', label: 'Very weak, comes in swarms' }, { value: 'trash', label: 'Normal' }, { value: 'dungeon', label: 'Normal in a dungeon' }, { value: 'veteran', label: 'Strong' }, { value: 'elite', label: 'Very strong' }] };
const TEAM: Question = { id: 'team', label: 'Team, does not fight each other', kind: 'text', value: 'bandits' };
const LOOT: Question[] = [{ id: 'drop', label: 'Drops', kind: 'item', optional: true }, { id: 'chance', label: 'Chance in percent', kind: 'number', value: 20 }];
const STRENGTH = 'The rank and the level decide how strong it is.';

const TARGETS = ['0;hurt_target', '1;nearest_attackable;player;false'];
const MELEE = ['0;float', '1;melee_attack;1;false', '2;random_stroll;1;20;false', '3;look_at_players;8;0.1'];

/** @param speed how fast it walks, players walk at about 0.25 */
function enemy(name: string, answers: Answers, speed: number, fields: Record<string, unknown>) {
  const displayType = answers.skin ? 'player' : String(answers.look);
  const { level, rank, team, drop, chance } = answers;
  return yaml({
    displayType, class: mobClass({ displayType }), name: { en: name, de: name }, version: 1, rank, team: String(team).trim() || undefined, level,
    ...(answers.skin ? { skin: SKIN + answers.skin } : {}), ...(answers.weapon ? { equipment: { hand: answers.weapon } } : {}), ...fields,
    leveling: { 1: { weight: 100, loot: { xp: { min: 1, max: 1 }, items: drop ? [`${drop};${chance}`] : [] }, attributes: { 0: { id: 'movement_speed', value: speed } } } }
  });
}

const npc = (name: string, answers: Answers, goals: string[], fields: Record<string, unknown> = {}) => yaml({
  displayType: 'player', class: mobClass({ displayType: 'player' }), name: { en: name, de: name }, version: 1, skin: SKIN + answers.skin,
  config: { persistent: true, invulnerable: true }, ...(answers.weapon ? { equipment: { hand: answers.weapon } } : {}), ai: { goals, targets: {} }, ...fields
});
const STANDS = ['0;look_at_players;20;1'];

export const MOBS: Template[] = [
  {
    id: 'fighter', label: 'Fighter', group: ENEMIES, description: 'A human enemy who attacks players from close by.',
    questions: [skin(FIGHTERS), weapon('erethon:iron_sword'), LEVEL, RANK, TEAM, ...LOOT], next: STRENGTH,
    build: (_id, name, answers) => enemy(name, answers, 0.25, { ai: { goals: MELEE, targets: TARGETS } })
  },
  {
    id: 'archer', label: 'Archer', group: ENEMIES, description: 'Keeps its distance and shoots with a bow.',
    questions: [skin(FIGHTERS), LEVEL, RANK, TEAM, ...LOOT], next: STRENGTH,
    build: (_id, name, answers) => enemy(name, { ...answers, weapon: 'minecraft:bow' }, 0.25, { ai: { goals: ['0;float', '1;ranged_bow_attack;1;30;16', '2;random_stroll;1;20;false', '3;look_at_players;20;0.1'], targets: TARGETS } })
  },
  {
    id: 'monster', label: 'Monster', group: ENEMIES, description: 'A creature that attacks players, such as a wolf, a spider or a skeleton.',
    questions: [look('wolf'), { ...weapon(''), label: 'Holds' }, LEVEL, RANK, { ...TEAM, value: 'monsters' }, ...LOOT], next: STRENGTH,
    build: (_id, name, answers) => enemy(name, answers, 0.3, { ai: { goals: MELEE, targets: TARGETS } })
  },
  {
    id: 'brute', label: 'Brute', group: ADVANCED, description: 'Slow and tough. Uses a heavy attack again and again that players have to dodge.',
    questions: [skin([...FIGHTERS].reverse()), weapon('erethon:iron_greatsword'), spell('WarStomp', 'Heavy attack'), { id: 'pause', label: 'Seconds between two', kind: 'number', value: 12 }, LEVEL, { ...RANK, value: 'veteran' }, TEAM, ...LOOT], next: STRENGTH,
    build: (_id, name, answers) => enemy(name, answers, 0.22, {
      ai: { goals: MELEE, targets: TARGETS, behavior: { tickInterval: 2, initialState: 'fight', states: { fight: { onAttack: [`cast_spell;${answers.spell};TARGET;${Number(answers.pause) * 20};8`] } } } }
    })
  },
  {
    id: 'healer', label: 'Healer', group: ADVANCED, description: 'Heals the others. Players should defeat it first. It retreats when it is hurt.',
    questions: [skin(FIGHTERS), spell('WaveOfHealing', 'Healing spell'), LEVEL, RANK, TEAM, ...LOOT], next: 'Let it appear together with fighters of the same team.',
    build: (_id, name, answers) => enemy(name, answers, 0.24, {
      ai: {
        goals: MELEE, targets: TARGETS,
        behavior: {
          tickInterval: 2, initialState: 'support',
          states: {
            support: {
              onAttack: [`cast_spell;${answers.spell};SELF;160`], onDamaged: [`cast_spell;${answers.spell};SELF;160`],
              transitions: { hurt: { to: 'retreat', priority: 10, conditions: ['health_below_pct;50', 'attacker_distance_lt;6', 'cooldown_ready;retreat'] } }
            },
            retreat: {
              onEnter: ['set_cooldown;retreat;200'], onTick: ['move_away_from_attacker;10;1.2'],
              transitions: { back: { to: 'support', priority: 10, minStateTicks: 60, conditions: ['always'] } }
            }
          }
        }
      }
    })
  },
  {
    id: 'coward', label: 'Coward', group: ADVANCED, description: 'Fights at first, but runs away when it has little health left. Good for thieves.',
    questions: [skin(FIGHTERS), weapon('erethon:iron_dagger'), { id: 'health', label: 'Runs away below (% health)', kind: 'number', value: 35 }, LEVEL, RANK, TEAM, ...LOOT], next: STRENGTH,
    build: (_id, name, answers) => enemy(name, answers, 0.27, {
      ai: {
        goals: MELEE, targets: TARGETS,
        behavior: {
          tickInterval: 2, initialState: 'fight',
          states: {
            fight: { transitions: { afraid: { to: 'flee', priority: 10, conditions: [`health_below_pct;${answers.health}`] } } },
            flee: { onEnter: ['clear_target'], onTick: ['move_away_from_attacker;16;1.3'] }
          }
        }
      }
    })
  },
  {
    id: 'boss', label: 'Boss', group: ADVANCED, description: 'With two phases. In the second one it is faster and has another attack. Players can break its guard.',
    questions: [look('wither_skeleton'), weapon('minecraft:netherite_sword'), { ...LEVEL, label: 'Level' }, spell('WarStomp'), spell('DaggerThrow', 'Attack in the second phase', 'second'), { id: 'health', label: 'Second phase below (% health)', kind: 'number', value: 50 }, { ...TEAM, value: 'boss' }, ...LOOT],
    next: 'Try it with a full group. Health and damage come from the rank Boss and the level.',
    build: (_id, name, answers) => enemy(name, { ...answers, rank: 'boss' }, 0.26, {
      config: { persistent: true }, boss: { breakbar: { enabled: true } },
      ai: {
        goals: MELEE, targets: TARGETS,
        behavior: {
          tickInterval: 2, initialState: 'calm', goalProfiles: { fast: { goals: ['0;float', '1;melee_attack;1.3;true', '3;look_at_players;8;0.1'], targets: TARGETS } },
          states: {
            calm: { onAttack: [`cast_spell;${answers.spell};TARGET;240;10`], transitions: { angry: { to: 'angry', priority: 10, conditions: [`health_below_pct;${answers.health}`] } } },
            angry: { onEnter: ['apply_goal_profile;fast'], onAttack: [`cast_spell;${answers.second};TARGET;120;16`, `cast_spell;${answers.spell};TARGET;200;10`] }
          }
        }
      }
    })
  },
  {
    id: 'speaker', label: 'Somebody to talk to', group: PEOPLE, description: 'Stands still, looks at players and cannot be hurt.', questions: [skin(CIVILIANS), { ...weapon(''), label: 'Holds' }],
    next: 'Create a dialogue and choose this NPC there.', build: (_id, name, answers) => npc(name, answers, STANDS)
  },
  {
    id: 'trader', label: 'Trader', group: PEOPLE, description: 'Opens a shop when players click them.', questions: [skin(CIVILIANS), { ...weapon(''), label: 'Holds' }, { id: 'shop', label: 'Shop', kind: 'shop' }],
    build: (_id, name, answers) => npc(name, answers, STANDS, { qxl: { rightClickActions: { open_shop: { type: 'open_shop', shop: answers.shop } } } })
  },
  {
    id: 'resident', label: 'Resident', group: PEOPLE, description: 'Walks around to bring a town to life. Cannot be hurt.', questions: [skin(CIVILIANS)],
    build: (_id, name, answers) => npc(name, answers, ['0;random_stroll;1;120;false', '1;look_at_players;8;0.1'])
  },
  {
    id: 'victim', label: 'Somebody to protect', group: PEOPLE, description: 'For events. Enemies can hurt them, players cannot.', questions: [skin(CIVILIANS), LEVEL, { ...TEAM, value: 'villagers' }],
    next: 'Use them in an event, for example with the template Defend a place.',
    build: (_id, name, answers) => enemy(name, { ...answers, rank: 'veteran' }, 0.23, { config: { persistent: true, invulnerableToPlayers: true }, ai: { goals: ['0;float', '1;random_stroll;1;60;false', '2;look_at_players;8;0.1'], targets: {} } })
  },
  {
    id: 'prey', label: 'Shy animal', group: ANIMALS, description: 'Runs away from players and when it is hurt. Can be hunted.', questions: [look('pig'), LEVEL, ...LOOT], next: STRENGTH,
    build: (_id, name, answers) => enemy(name, { ...answers, rank: 'trash', team: '' }, 0.25, { ai: { goals: ['0;float', '1;panic;1.5', '2;avoid_target;player;8;1.1;1.4', '3;random_stroll;1;60;false', '4;random_look_around'], targets: {} } })
  },
  {
    id: 'wild', label: 'Defends itself', group: ANIMALS, description: 'Leaves players alone, but fights back when somebody hurts it.', questions: [look('pig'), LEVEL, RANK, ...LOOT], next: STRENGTH,
    build: (_id, name, answers) => enemy(name, { ...answers, team: '' }, 0.27, { ai: { goals: ['0;float', '1;melee_attack;1.2;false', '2;random_stroll;1;60;false', '3;random_look_around'], targets: ['0;hurt_target'] } })
  }
];
