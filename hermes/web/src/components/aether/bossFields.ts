import { asRecord } from '../../lib/values';

/** A number below `boss` in the file of a mob. */
export type BossField = { path: string; label: string; fallback: number; min: number; max: number; step: number; whole: boolean; description: string };
/** Something below `boss` that is on unless it is turned off. */
export type BossSwitch = { path: string; label: string; description: string };
export type BossGroup = { title: string; fields?: BossField[]; switches?: BossSwitch[] };

export const STRIX = 'de.erethon.aether.creature.boss.StrixBoss';

// The same numbers as in StrixSettings of Aether
export const STRIX_GROUPS: BossGroup[] = [
  { title: 'Trials in the library and the court', fields: [
    { path: 'trials.roundDamagePercent', label: 'A solved round costs her (%)', fallback: 5, min: 0, max: 11, step: 1, whole: false, description: 'Share of the health of Strix.' },
    { path: 'trials.roundsToPass', label: 'Rounds to pass a trial', fallback: 2, min: 1, max: 3, step: 1, whole: true, description: 'Out of three. A passed trial takes one of her attacks in the finale away.' },
    { path: 'trials.failDamagePercent', label: 'A lost round costs the players (%)', fallback: 40, min: 0, max: 95, step: 5, whole: false, description: 'Share of the health of each player it hits. In the library a wave hits everybody, in the court her verdict hits everybody.' }
  ] },
  { title: 'Library: the Dictation', fields: [
    { path: 'dictation.neededTimePercent', label: 'Time a perfect group needs (%)', fallback: 60, min: 20, max: 95, step: 5, whole: false, description: 'How much of a round is over when a group is done that makes no mistake and never hesitates. The way to the desks decides how long that is. Lower it to give everybody more time.' },
    { path: 'dictation.splashDamagePercent', label: 'Damage at a wrong desk (%)', fallback: 30, min: 0, max: 95, step: 5, whole: false, description: 'Share of the health of each player who stands there when the ink splashes.' },
    { path: 'dictation.dropDamagePercent', label: 'Damage of a drop of ink (%)', fallback: 30, min: 0, max: 95, step: 5, whole: false, description: 'Share of the health of each player it hits. Drops fall from the second round on.' }
  ] },
  { title: 'Court: the Scales', fields: [
    { path: 'scales.neededTimePercent', label: 'Time to carry the weights (%)', fallback: 60, min: 20, max: 95, step: 5, whole: false, description: 'How much of a round is over when a group is done that knows the solution and never hesitates. The riddle and the way to the weights decide how long that is. Lower it to give everybody more time.' }
  ] },
  { title: 'Arena: the Games', fields: [
    { path: 'games.seconds', label: 'Time for all duels (seconds)', fallback: 100, min: 10, max: 300, step: 5, whole: false, description: 'The trial is passed if every gladiator is broken by then.' },
    { path: 'games.damagePercent', label: 'All won duels cost her (%)', fallback: 15, min: 0, max: 33, step: 1, whole: false, description: 'Share of the health of Strix. Each won duel costs her an equal part of it.' },
    { path: 'games.healthPerPlayerPercent', label: 'Her extra health per further player (%)', fallback: 20, min: 0, max: 300, step: 5, whole: false, description: 'Use the same value as for the guardians of her dungeon. It does not change her health, it only keeps duels equally long in every group.' }
  ] },
  { title: 'Her gaze', fields: [
    { path: 'gaze.everySeconds', label: 'Gazes every (seconds)', fallback: 25, min: 8, max: 120, step: 1, whole: false, description: 'Only in the finale. Before that she gazes at fixed moments.' },
    { path: 'gaze.angle', label: 'Catches players who look closer than (degrees)', fallback: 55, min: 10, max: 120, step: 5, whole: false, description: 'Measured from her head. The larger it is, the further players have to turn away.' },
    { path: 'gaze.porcelainSeconds', label: 'Players are porcelain for (seconds)', fallback: 3, min: 0.5, max: 5, step: 0.5, whole: false, description: 'They cannot move in that time.' },
    { path: 'gaze.porcelainDamagePercent', label: 'More damage taken as porcelain (%)', fallback: 50, min: 0, max: 300, step: 10, whole: false, description: 'On top of all damage they take in that time.' },
    { path: 'gaze.damagePercent', label: 'Damage of the gaze (%)', fallback: 30, min: 0, max: 95, step: 5, whole: false, description: 'Share of the health of each player it catches. Only in the finale, where the damage of the finale multiplies it. From her perch it does not hurt.' }
  ] },
  { title: 'Porcelain figures', fields: [
    { path: 'guardians.bailiffHealthPercent', label: 'Health of the Bailiff (%)', fallback: 35, min: 0.1, max: 200, step: 1, whole: false, description: 'Share of the health of Strix. He fights after the library and again after the court.' },
    { path: 'guardians.figurineHealthPercent', label: 'Health of the Figurine (%)', fallback: 25, min: 0.1, max: 200, step: 1, whole: false, description: 'Share of the health of Strix. She fights beside the Bailiff after the court.' },
    { path: 'guardians.gladiatorHealthPercent', label: 'Health of a gladiator (%)', fallback: 16, min: 0.1, max: 200, step: 1, whole: false, description: 'Share of the health of Strix against four players. In the duels of a smaller group it is a larger share.' },
    { path: 'guardians.gladiatorDamagePercent', label: 'Damage of a gladiator (%)', fallback: 150, min: 10, max: 400, step: 10, whole: false, description: 'Multiplies the damage of all attacks of the gladiators, in their duels and in the finale.' }
  ] },
  { title: 'What a lost trial costs', switches: [
    { path: 'penalties.ink', label: 'Library: ink over the eyes', description: 'Ink covers part of the screen during the fight against the Bailiff.' },
    { path: 'penalties.chains', label: 'Court: in chains', description: 'Players can only dodge once before they have to wait, during the fight against the Bailiff and the Figurine.' },
    { path: 'penalties.gladiators', label: 'Arena: gladiators stay', description: 'Gladiators that still stand fight for her in the finale, with the health they have left.' }
  ] },
  { title: 'Finale: her own attacks', fields: [
    { path: 'finale.damagePercent', label: 'Damage in the finale (%)', fallback: 150, min: 10, max: 400, step: 10, whole: false, description: 'Multiplies the damage of everything she does herself. A single hit never takes more than 90 % of the health of a player, except for the end of her verdict.' },
    { path: 'finale.rainEverySeconds', label: 'Rain of feathers every (seconds)', fallback: 35, min: 12, max: 300, step: 5, whole: false, description: 'Feathers fall on every player for four seconds while she goes on fighting.' },
    { path: 'finale.beamEverySeconds', label: 'Beam from her eyes every (seconds)', fallback: 40, min: 12, max: 300, step: 5, whole: false, description: 'It turns once around her. It never comes together with her gaze.' }
  ] },
  { title: 'Finale: attacks she keeps after a lost trial', fields: [
    { path: 'finale.nightEverySeconds', label: 'Night falls every (seconds)', fallback: 45, min: 15, max: 300, step: 5, whole: false, description: 'Only if the trial in the library was lost.' },
    { path: 'finale.nightSeconds', label: 'Night lasts (seconds)', fallback: 10, min: 2, max: 60, step: 1, whole: false, description: 'Her attacks are marked later while it is dark.' },
    { path: 'finale.verdictEverySeconds', label: 'Verdict every (seconds)', fallback: 30, min: 10, max: 300, step: 5, whole: false, description: 'Three blows with her hammer, then the sentence on one player. Only if the trial in the court was lost.' }
  ] }
];

export function nested(record: Record<string, unknown>, path: string) {
  const [section, key] = path.split('.');
  return asRecord(record[section])[key];
}

/** What is wrong with these numbers, by their path in the file. */
export function numberProblems(boss: Record<string, unknown>, fields: BossField[]) {
  const problems: Record<string, string> = {};
  for (const field of fields) {
    const set = nested(boss, field.path);
    if (set == null) continue;
    const value = Number(set);
    if (!Number.isFinite(value) || (field.whole && !Number.isInteger(value))) problems[`boss.${field.path}`] = `${field.label} must be ${field.whole ? 'a whole number' : 'a number'}.`;
    else if (value < field.min || value > field.max) problems[`boss.${field.path}`] = `${field.label} must be between ${field.min} and ${field.max}.`;
  }
  return problems;
}

/** The same for all settings of Strix. */
export function strixProblems(boss: Record<string, unknown>) {
  const problems = numberProblems(boss, STRIX_GROUPS.flatMap(({ fields = [] }) => fields));
  for (const { path, label } of STRIX_GROUPS.flatMap(({ switches = [] }) => switches)) {
    const set = nested(boss, path);
    if (set != null && typeof set !== 'boolean') problems[`boss.${path}`] = `${label} must be on or off.`;
  }
  return problems;
}
