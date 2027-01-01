import type { AssetCatalog } from '../../api/types';
import { humanize } from '../../model/labels';
import { settingProblems, settingsOf } from '../aether/mobSettings';

/** The words the editor uses for what a dungeon file contains. */
export const ROLES: Array<{ id: string; label: string; hint: string }> = [
  { id: 'swarm', label: 'Swarm', hint: 'Weak on their own. Most enemies are of this kind.' },
  { id: 'rusher', label: 'Fast', hint: 'Reach the players first.' },
  { id: 'shooter', label: 'Ranged', hint: 'Attack from a distance.' },
  { id: 'bruiser', label: 'Heavy', hint: 'Slow and tough.' },
  { id: 'support', label: 'Healers', hint: 'Heal other enemies every few seconds.' },
  { id: 'controller', label: 'Hinderers', hint: 'Hold players in place.' },
  { id: 'elite', label: 'Elites', hint: 'Wait behind elite doors. Without any, heavy enemies take their place.' },
  { id: 'guardian', label: 'Guardians', hint: 'The boss at the end of each floor.' }
];

/** Roles that can be part of an ordinary group of enemies. */
export const GROUP_ROLES = ROLES.filter(({ id }) => id !== 'elite' && id !== 'guardian');

export const PATTERNS = [
  { value: 'slam', label: 'Slam around itself' }, { value: 'rings', label: 'Rings that spread' }, { value: 'cross', label: 'Cross' },
  { value: 'rain', label: 'Rain from above' }, { value: 'charge', label: 'Charge' }, { value: 'snare', label: 'Snare' }
];

/** A pattern on the ground or a spell, with the phase of a guardian from which on it is used. */
export type Attack = { pattern?: string; spell?: string; from?: number; often?: number };

/** Attacks as they are in the file: names of patterns, or sections. Older files call the list patterns. */
export function attacksOf(creature: Record<string, any>): Attack[] {
  const list = creature.attacks ?? creature.patterns;
  return Array.isArray(list) ? list.map((entry) => entry && typeof entry === 'object' ? { ...entry, ...(entry.pattern && { pattern: String(entry.pattern).toLowerCase() }) } : { pattern: String(entry).toLowerCase() }) : [];
}

export function withAttacks(creature: Record<string, any>, attacks: Attack[]): Record<string, any> {
  const { attacks: _, patterns: __, ...rest } = creature;
  const written = attacks.map(({ from, often, ...attack }) => {
    const extra = { ...(from != null && from !== 1 && { from }), ...(often != null && often !== 2 && { often }) };
    return attack.pattern && Object.keys(extra).length === 0 ? attack.pattern : { ...attack, ...extra };
  });
  return written.length > 0 ? { ...rest, attacks: written } : rest;
}

export const BLOCKS: Array<{ id: string; label: string }> = [
  { id: 'floor', label: 'Floor' }, { id: 'accent', label: 'Floor pattern' }, { id: 'wall', label: 'Walls' }, { id: 'ceiling', label: 'Ceiling' },
  { id: 'pillar', label: 'Pillars' }, { id: 'cover', label: 'Rubble' }, { id: 'light', label: 'Lights' }, { id: 'door', label: 'Doors' }
];

export const KINDS: Record<string, string> = {
  piece: 'On the floor', wall_piece: 'At a wall', ceiling_piece: 'On the ceiling',
  fight: 'Fight', horde: 'Horde', elite: 'Elite', trial: 'Trial', shrine: 'Shrine', rest: 'Rest', secret: 'Secret', guardian: 'Guardian'
};

export const REWARDS: Record<string, string> = {
  wolf: 'Wolf', bear: 'Bear', serpent: 'Serpent', raven: 'Raven', any: 'any boon', evolution: 'an evolution', bargain: 'a bargain'
};

export const LEVELS = ['Normal', 'Challenge I', 'Challenge II', 'Challenge III', 'Challenge IV', 'Challenge V'];

/** What each challenge level adds to those before it. */
export const LEVEL_RULES = ['More enemies at once', 'Elites have two traits and come more often', 'Attacks come faster, with less warning', 'Guardians change once more and call an elite', 'Nobody saves a fallen group'];

export const OATHS = [
  { value: 'haste', label: 'Haste', hint: 'Enemies are 20 % faster' }, { value: 'drought', label: 'Drought', hint: 'Healing is halved' },
  { value: 'narrow', label: 'Narrow path', hint: 'One power less to choose from' }, { value: 'company', label: 'Company', hint: 'An elite stands with each guardian' },
  { value: 'alone', label: 'On your own', hint: 'Nobody can be helped up in a fight' }, { value: 'ground', label: 'Restless ground', hint: 'Strong enemies explode' }
];

export const DOORS = [
  { id: 'elites', label: 'Of 100, to an elite', usual: 22 }, { id: 'trials', label: 'Of 100, to a trial', usual: 16 }, { id: 'shrines', label: 'Of 100, to a shrine', usual: 10 }
];

/** How many of 100 further doors stay ordinary fights. Below 0 is a mistake. */
export const doorsToFights = (data: Record<string, any>) => DOORS.reduce((left, { id, usual }) => left - Number(data.doors?.[id] ?? usual), 100);

export const TWISTS = [
  { value: 'darkness', label: 'Darkness', hint: 'Players see only what is close' }, { value: 'collapse', label: 'Crumbling floor', hint: 'Parts of the floor fall away for a while' },
  { value: 'braziers', label: 'Dying fires', hint: 'Enemies are protected until all fires burn' }
];

export const HAZARDS = [
  { value: 'barrels', label: 'Barrels', hint: 'Explode after a hit' }, { value: 'spikes', label: 'Spikes', hint: 'Shoot up when a player steps on them' },
  { value: 'pillars', label: 'Loose pillars', hint: 'Fall away from whoever hits them' }, { value: 'pits', label: 'Pits', hint: 'Ordinary enemies that are pushed in are gone' }
];

export const TRIALS = [
  { value: 'hold', label: 'The circle', hint: 'Hold a circle until it is full' }, { value: 'rifts', label: 'The rifts', hint: 'Destroy the rifts the enemies come from' },
  { value: 'embers', label: 'The embers', hint: 'Carry embers from the edges to the middle' }, { value: 'shelter', label: 'The shelter', hint: 'Stay in a circle that gets smaller' }
];

export const MAX_RAID_PLAYERS = 10;

export type BuiltChamber = { name: string; kind: string; problems: string[] };

/** The chambers of a raid in their order, or null for a dungeon that is different every time. */
export const raidOf = (data: Record<string, any>): string[] | null => data.raid && typeof data.raid === 'object' ? (Array.isArray(data.raid.chambers) ? data.raid.chambers.map(String) : []) : null;

/** A raid is a single floor, whatever is left in the file from before. */
export const floorsOf = (data: Record<string, any>): number => raidOf(data) ? 1 : Number(data.floors ?? 1);

/** Turns a dungeon into a raid or back. */
export function asRaid(data: Record<string, any>, on: boolean): Record<string, any> {
  const { raid: _, ...rest } = data;
  if (on) return { ...rest, raid: { chambers: [] }, maxPlayers: MAX_RAID_PLAYERS };
  // Only a raid can bind a guardian to a chamber.
  const guardians = rest.creatures?.guardian?.map(({ chamber: __, ...creature }: Record<string, any>) => creature);
  if (guardians) rest.creatures = { ...rest.creatures, guardian: guardians };
  return { ...rest, raid: undefined, maxPlayers: Math.min(4, Number(data.maxPlayers ?? 4)), floors: data.floors ?? 1, chambersPerFloor: data.chambersPerFloor ?? 6 };
}

/** Set pieces stand in generated chambers, and are no chambers themselves. */
export const isPiece = (kind: string) => kind.endsWith('piece');

export type ExampleChamber = {
  trial?: string; pieces: string[];
  floor: number; number: number; kind: string; name: string; map: string[]; doors: Array<{ kind: string; reward: string; taken: boolean; twist?: string }>;
  waves: number[]; enemies: Record<string, number>; endless: boolean; atOnce: number; traits: string[];
};

export type Problems = Record<'about' | 'enemies' | 'fights' | 'look' | 'chambers' | 'difficulty' | 'finds' | 'rewards', string[]>;

const between = (value: unknown, min: number, max: number) => Number.isInteger(value) && Number(value) >= min && Number(value) <= max;

/** The mistakes that can be found without the server. The server checks everything again. */
export function dungeonProblems(data: Record<string, any>, assets?: Pick<AssetCatalog, 'mobs' | 'mobSettings'>): Problems {
  const problems: Problems = { about: [], enemies: [], fights: [], look: [], chambers: [], difficulty: [], finds: [], rewards: [] };
  if (!String(data.name?.en ?? '').trim()) problems.about.push('The dungeon needs an English name.');
  if (!between(data.level, 1, 100) || !between(data.itemLevel, 1, 100)) problems.about.push('Both levels must be from 1 to 100.');
  const raid = raidOf(data);
  if (!between(data.maxPlayers, 1, raid ? MAX_RAID_PLAYERS : 4)) problems.about.push(`Groups have 1 to ${raid ? MAX_RAID_PLAYERS : 4} players.`);
  if (raid) {
    if (!between(raid.length, 1, 20) || raid.some((name) => !name)) problems.chambers.push('A raid has 1 to 20 chambers, and each has to be chosen.');
  } else {
    if (!between(data.floors, 1, 10)) problems.about.push('A dungeon has 1 to 10 floors.');
    if (!between(data.chambersPerFloor, 3, 12)) problems.about.push('A floor has 3 to 12 chambers.');
  }
  if (!(data.creatures?.swarm?.length > 0)) problems.enemies.push('Choose at least one mob for the swarm.');
  for (const [floor, creatures] of [['', data.creatures], ...Object.entries(data.floorStyles ?? {}).map(([number, style]) => [`Floor ${number}, `, (style as any)?.creatures])] as Array<[string, any]>) {
    for (const { id, label } of ROLES) {
      for (const creature of creatures?.[id] ?? []) {
        if (!creature?.id) problems.enemies.push(`${floor}${label}: choose a mob.`);
        else if (!((creature.health ?? 1) > 0) || !((creature.damage ?? 1) > 0)) problems.enemies.push(`${floor}${label}: health and damage must be above 0.`);
        if (creature?.fullGroup != null && !(creature.fullGroup >= 0.1 && creature.fullGroup <= 1)) problems.enemies.push(`${floor}${label}: the health for a full group must be from 10 to 100 %.`);
        if (creature?.chamber != null && !raid?.includes(creature.chamber)) problems.enemies.push(`${floor}${label}: ${creature.chamber} is not a chamber of the raid.`);
        if (creature && attacksOf(creature).some((attack) => !attack.pattern && !attack.spell)) problems.enemies.push(`${floor}${label}: choose what the special attack is.`);
        const mob = creature?.settings && assets?.mobs.find((other) => other.id === creature.id);
        if (mob) problems.enemies.push(...Object.values(settingProblems(creature.settings, settingsOf(mob, assets!))).map((problem) => `${floor}${label}, ${humanize(mob.id)}: ${problem}`));
      }
    }
  }
  const atOnce = data.hordes?.atOnce;
  if (!Array.isArray(atOnce) || atOnce.length === 0 || atOnce.some((amount) => !between(amount, 1, 150))) problems.fights.push('There can be 1 to 150 enemies at once.');
  if (data.hordes?.strength != null && !(data.hordes.strength >= 0.1 && data.hordes.strength <= 10)) problems.fights.push('The strength of all enemies must be from 10 % to 1000 %.');
  if (data.hordes?.soloStrength != null && !(data.hordes.soloStrength >= 0.1 && data.hordes.soloStrength <= 1)) problems.fights.push('The strength for a single player must be from 10 % to 100 %.');
  if (data.hordes?.guardianHealthPerPlayer != null && !(data.hordes.guardianHealthPerPlayer >= 0 && data.hordes.guardianHealthPerPlayer <= 3)) problems.fights.push('The health each further player adds to a guardian must be from 0 to 300 %.');
  if (data.hordes?.eliteHealthPerPlayer != null && !(data.hordes.eliteHealthPerPlayer >= 0 && data.hordes.eliteHealthPerPlayer <= 3)) problems.fights.push('The health each further player adds to an elite must be from 0 to 300 %.');
  if (data.hordes?.boonsPerChamber != null && !between(data.hordes.boonsPerChamber, 0, 5)) problems.fights.push('There can be 0 to 5 powers after each chamber.');
  if (!(data.hordes?.boonEvery >= 0)) problems.fights.push('Choose whether defeated enemies give extra powers.');
  if (!Array.isArray(data.mixes) || data.mixes.length === 0 || data.mixes.some((mix) => !mix || Object.keys(mix).length === 0)) problems.fights.push('There must be at least one group, and no group can be empty.');
  for (const { id, label } of BLOCKS) if (!(data.blocks?.[id]?.length > 0)) problems.look.push(`${label}: choose at least one block.`);
  for (const [name, floors] of Object.entries(data.handmade?.floors ?? {})) {
    if (Array.isArray(floors) && floors.some((floor) => !between(floor, 1, floorsOf(data)))) problems.chambers.push(`${name} is chosen for a floor that does not exist.`);
  }
  if (Array.isArray(data.trials) && data.trials.length === 0 && Number(data.doors?.trials ?? 16) > 0) problems.fights.push('Choose at least one kind of trial, or let no doors lead to trials.');
  if (doorsToFights(data) < 0) problems.fights.push('The special doors can be at most 100 together.');
  if (data.minLevel != null && !between(data.minLevel, 1, 100)) problems.about.push('The lowest level to enter must be from 1 to 100.');
  if (data.difficulty && !between(data.difficulty.levels ?? 5, 0, 5)) problems.difficulty.push('There are 0 to 5 challenge levels.');
  if (data.shop && [data.shop.power, data.shop.evolution, data.shop.reroll].some((price) => price != null && !(price >= 1))) problems.finds.push('Everything in the shop must cost something.');
  for (const [list, label] of [['chamber', 'For each chamber'], ['win', 'For winning']]) {
    for (const item of data.rewards?.[list] ?? []) if (!item?.item) problems.rewards.push(`${label}: choose an item.`);
  }
  return problems;
}

/** What the group of a fight looks like in words, such as "8 of 11 swarm". */
export function mixShares(mix: Record<string, number>): Array<{ id: string; label: string; share: number }> {
  const total = Object.values(mix).reduce((sum, amount) => sum + Number(amount || 0), 0) || 1;
  return ROLES.filter(({ id }) => mix[id]).map(({ id, label }) => ({ id, label, share: Math.round((mix[id] / total) * 100) }));
}
