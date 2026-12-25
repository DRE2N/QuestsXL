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

export const BLOCKS: Array<{ id: string; label: string }> = [
  { id: 'floor', label: 'Floor' }, { id: 'accent', label: 'Floor pattern' }, { id: 'wall', label: 'Walls' }, { id: 'ceiling', label: 'Ceiling' },
  { id: 'pillar', label: 'Pillars' }, { id: 'cover', label: 'Rubble' }, { id: 'light', label: 'Lights' }, { id: 'door', label: 'Doors' }
];

export const KINDS: Record<string, string> = {
  fight: 'Fight', horde: 'Horde', elite: 'Elite', trial: 'Trial', shrine: 'Shrine', rest: 'Rest', secret: 'Secret', guardian: 'Guardian'
};

export const REWARDS: Record<string, string> = {
  wolf: 'Wolf', bear: 'Bear', serpent: 'Serpent', raven: 'Raven', any: 'any boon', evolution: 'an evolution', bargain: 'a bargain'
};

export type ExampleChamber = {
  floor: number; number: number; kind: string; name: string; map: string[]; doors: Array<{ kind: string; reward: string; taken: boolean }>;
  waves: number[]; enemies: Record<string, number>; endless: boolean;
};

export type Problems = Record<'about' | 'enemies' | 'fights' | 'look' | 'chambers', string[]>;

const between = (value: unknown, min: number, max: number) => Number.isInteger(value) && Number(value) >= min && Number(value) <= max;

/** The mistakes that can be found without the server. The server checks everything again. */
export function dungeonProblems(data: Record<string, any>): Problems {
  const problems: Problems = { about: [], enemies: [], fights: [], look: [], chambers: [] };
  if (!String(data.name?.en ?? '').trim()) problems.about.push('The dungeon needs an English name.');
  if (!between(data.level, 1, 100) || !between(data.itemLevel, 1, 100)) problems.about.push('Both levels must be from 1 to 100.');
  if (!between(data.maxPlayers, 1, 4)) problems.about.push('Groups have 1 to 4 players.');
  if (!between(data.floors, 1, 10)) problems.about.push('A dungeon has 1 to 10 floors.');
  if (!between(data.chambersPerFloor, 3, 12)) problems.about.push('A floor has 3 to 12 chambers.');
  if (!(data.creatures?.swarm?.length > 0)) problems.enemies.push('Choose at least one mob for the swarm.');
  for (const { id, label } of ROLES) {
    for (const creature of data.creatures?.[id] ?? []) {
      if (!creature?.id) problems.enemies.push(`${label}: choose a mob.`);
      else if (!((creature.health ?? 1) > 0) || !((creature.damage ?? 1) > 0)) problems.enemies.push(`${label}: health and damage must be above 0.`);
    }
  }
  const atOnce = data.hordes?.atOnce;
  if (!Array.isArray(atOnce) || atOnce.length === 0 || atOnce.some((amount) => !between(amount, 1, 150))) problems.fights.push('There can be 1 to 150 enemies at once.');
  if (!Array.isArray(data.mixes) || data.mixes.length === 0 || data.mixes.some((mix) => !mix || Object.keys(mix).length === 0)) problems.fights.push('There must be at least one group, and no group can be empty.');
  for (const { id, label } of BLOCKS) if (!(data.blocks?.[id]?.length > 0)) problems.look.push(`${label}: choose at least one block.`);
  return problems;
}

/** What the group of a fight looks like in words, such as "8 of 11 swarm". */
export function mixShares(mix: Record<string, number>): Array<{ id: string; label: string; share: number }> {
  const total = Object.values(mix).reduce((sum, amount) => sum + Number(amount || 0), 0) || 1;
  return ROLES.filter(({ id }) => mix[id]).map(({ id, label }) => ({ id, label, share: Math.round((mix[id] / total) * 100) }));
}
