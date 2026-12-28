import { asRecord } from '../../lib/values';

export type NumberField = { key: string; label: string; hint?: string; min: number; max: number; whole?: boolean; share?: boolean; advanced?: boolean; optional?: boolean };

/** The numbers of living.yml. Limits are those of LivingConfig.validate. */
export const LIVING_FIELDS: Record<string, NumberField[]> = {
  activeRegions: [
    { key: 'minimum', label: 'At least', min: 0, max: 30, whole: true },
    { key: 'maximum', label: 'At most', min: 0, max: 30, whole: true },
    { key: 'playersPerRegion', label: 'Players for one more', hint: 'One more region for this many players online.', min: 1, max: 500, whole: true }
  ],
  threat: [
    { key: 'risePerHour', label: 'Rises per hour', hint: 'Only while someone is online.', min: 0, max: 100 },
    { key: 'occupiedNeighbour', label: 'More per occupied neighbour', min: 0, max: 100 },
    { key: 'leader', label: 'More with a leader', min: 0, max: 100 },
    { key: 'completed', label: 'Falls after an incident', min: 0, max: 100 },
    { key: 'failed', label: 'Rises after a failed one', min: 0, max: 100 },
    { key: 'contract', label: 'Falls after a contract', min: 0, max: 100 },
    { key: 'leaderDefeated', label: 'Falls when a leader dies', min: 0, max: 100 },
    { key: 'caravanArrived', label: 'Falls when a caravan arrives', min: 0, max: 100, advanced: true },
    { key: 'lostBattle', label: 'Rises after a lost battle next to it', min: 0, max: 100, advanced: true },
    { key: 'caravanLoss', label: 'Load caravans lose', hint: 'In each occupied region on their way.', min: 0, max: 1, share: true, advanced: true }
  ],
  influence: [
    { key: 'perPlayer', label: 'Per player', hint: 'For each player who takes part in a finished incident.', min: 0, max: 100 },
    { key: 'maximumPerIncident', label: 'At most per incident', min: 0, max: 100 },
    { key: 'homeShare', label: 'Share of the home alliance', hint: 'What it has if nobody does anything.', min: 0, max: 100 },
    { key: 'driftPerDay', label: 'Goes back per day', min: 0, max: 100 },
    { key: 'tolerated', label: 'Tolerated from', min: 0, max: 100, whole: true },
    { key: 'present', label: 'Present from', min: 0, max: 100, whole: true },
    { key: 'dominant', label: 'Dominant from', min: 0, max: 100, whole: true },
    { key: 'presentBonus', label: 'More experience when present', min: 0, max: 5, share: true },
    { key: 'dominantSupplies', label: 'Repair supplies per day when dominant', hint: 'In a region of another alliance.', min: 0, max: 10000, whole: true }
  ],
  incidents: [
    { key: 'perRegion', label: 'At once in a region', min: 1, max: 10, whole: true },
    { key: 'cooldownMinutes', label: 'Rest for a place', hint: 'In minutes.', min: 1, max: 1440, whole: true },
    { key: 'contractCooldownMinutes', label: 'Rest with a contract', hint: 'In minutes, for players with a contract for the place.', min: 1, max: 1440, whole: true },
    { key: 'radius', label: 'Distance to start', hint: 'In blocks.', min: 24, max: 96, whole: true, advanced: true },
    { key: 'chance', label: 'Chance every five seconds', min: 0, max: 1, share: true, advanced: true },
    { key: 'sitesPerRegion', label: 'Places in a region', min: 1, max: 30, whole: true, advanced: true }
  ],
  contracts: [
    { key: 'home', label: 'In own regions', hint: 'Per day, for the whole alliance.', min: 0, max: 10, whole: true },
    { key: 'foreign', label: 'In regions of others', hint: 'Per day, for the whole alliance.', min: 0, max: 10, whole: true },
    { key: 'solo', label: 'Of these for one player', min: 0, max: 10, whole: true },
    { key: 'group', label: 'Of these for a group', min: 0, max: 10, whole: true },
    { key: 'groupBonus', label: 'Extra pay for group contracts', min: 0, max: 10, share: true },
    { key: 'reach', label: 'Levels above the player', hint: 'Weaker players can start contracts up to this many levels above them. Empty is 2.', min: 0, max: 100, whole: true, optional: true }
  ],
  hotspot: [
    { key: 'everyMinutes', label: 'Minutes between two', min: 10, max: 1440, whole: true },
    { key: 'arrivalMinutes', label: 'Minutes to get there', min: 0, max: 60, whole: true },
    { key: 'openMinutes', label: 'Minutes to do it', min: 5, max: 1440, whole: true },
    { key: 'bonus', label: 'Extra pay', min: 0, max: 10, share: true }
  ],
  leaders: [
    { key: 'maximumPerAlliance', label: 'At most per alliance', min: 0, max: 20, whole: true },
    { key: 'chance', label: 'Chance per day', hint: 'In each threatened region, and after a failed incident.', min: 0, max: 1, share: true },
    { key: 'moveDays', label: 'Days until they move on', min: 1, max: 60, whole: true },
    { key: 'finaleAfterMoves', label: 'Moves until they stay', min: 1, max: 50, whole: true }
  ]
};

export type LivingProblems = Record<'regions' | 'incidents' | 'contracts' | 'leaders' | 'enemies', string[]>;

/** Mistakes by section. Mirrors LivingConfig.validate. */
export function livingProblems(data: Record<string, any>): LivingProblems {
  const numbers = (section: string) => LIVING_FIELDS[section].flatMap(({ key, label, min, max, whole, share, optional }) => {
    const value = asRecord(data[section])[key];
    if (optional && value == null) return [];
    if (typeof value !== 'number' || !Number.isFinite(value) || (whole && !Number.isInteger(value))) return [`${label}: enter a ${whole ? 'whole ' : ''}number.`];
    return value < min || value > max ? [`${label}: must be from ${share ? min * 100 : min} to ${share ? `${max * 100} %` : max}.`] : [];
  });
  const problems: LivingProblems = {
    regions: [...numbers('activeRegions'), ...numbers('threat'), ...numbers('influence')], incidents: numbers('incidents'), contracts: numbers('contracts'), leaders: numbers('leaders'), enemies: []
  };
  if (data.hotspot !== undefined) {
    const hotspot = asRecord(data.hotspot);
    problems.contracts.push(...numbers('hotspot'));
    if (hotspot.arrivalMinutes + hotspot.openMinutes > hotspot.everyMinutes) problems.contracts.push('Shared contract: the next one comes before this one ends.');
  }
  const active = asRecord(data.activeRegions), influence = asRecord(data.influence), contracts = asRecord(data.contracts);
  if (active.minimum > active.maximum) problems.regions.push('Active regions: the most cannot be less than the least.');
  if (influence.tolerated > influence.present || influence.present > influence.dominant) problems.regions.push('Influence: tolerated, present and dominant must rise in this order.');
  if (Number(contracts.solo) + Number(contracts.group) > Number(contracts.home) + Number(contracts.foreign)) problems.contracts.push('There are more solo and group contracts than contracts in all.');
  problems.contracts.push(...bandProblems(Array.isArray(contracts.bands) ? contracts.bands : []));
  if (!filled(data.friends)) problems.incidents.push('Choose at least one mob that needs help.');
  const themes = Object.entries(asRecord(data.themes));
  if (themes.length === 0) problems.enemies.push('Add at least one group of enemies.');
  for (const [id, value] of themes) {
    const theme = asRecord(value);
    const name = theme.name?.en || id;
    if (!/^[a-z][a-z0-9_-]{0,47}$/.test(id)) problems.enemies.push(`${name}: the ID may only use small letters, digits, _ and -.`);
    if (!theme.name?.en || !theme.name?.de) problems.enemies.push(`${name}: needs a name in both languages.`);
    if (!filled(theme.enemies)) problems.enemies.push(`${name}: choose at least one enemy.`);
    if (!filled(theme.leaders)) problems.enemies.push(`${name}: choose at least one mob for leaders.`);
    if (!filled(theme.names)) problems.enemies.push(`${name}: add at least one first name.`);
    const epithets = Array.isArray(theme.epithets) ? theme.epithets : [];
    if (epithets.length === 0 || epithets.some((entry: unknown) => !asRecord(entry).en || !asRecord(entry).de)) problems.enemies.push(`${name}: needs bynames in both languages.`);
    const { minLevel, maxLevel } = theme;
    if (![minLevel, maxLevel].every((level) => Number.isInteger(level) && level >= 1 && level <= 100) || minLevel > maxLevel) problems.enemies.push(`${name}: the levels must be from 1 to 100, lowest first.`);
  }
  return problems;
}

function bandProblems(bands: unknown[]): string[] {
  if (bands.length === 0) return ['Add pay for at least one range of levels.'];
  let next = 1;
  for (const value of bands) {
    const band = asRecord(value);
    if (!Number.isInteger(band.from) || !Number.isInteger(band.to) || band.from > band.to) return ['Pay: each range of levels needs a first and a last level.'];
    if (band.from !== next) return [`Pay: a range of levels must start at ${next}, not ${band.from}.`];
    next = band.to + 1;
    if (![band.xp, band.supplies].every((amount) => Number.isInteger(amount) && amount >= 0)) return [`Pay from level ${band.from}: experience and supplies must be whole numbers.`];
    if (band.xp > 100) return [`Pay from level ${band.from}: experience is a part of a level, 100 % at most.`];
    if (Object.values(asRecord(band.items)).some((amount) => !Number.isInteger(amount) || (amount as number) < 1)) return [`Pay from level ${band.from}: each item needs an amount of 1 or more.`];
  }
  return [];
}

const filled = (value: unknown) => Array.isArray(value) && value.length > 0;
