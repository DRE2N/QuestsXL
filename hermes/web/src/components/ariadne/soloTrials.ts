import { asRecord } from '../../lib/values';
import { TRIALS } from './dungeon';

export const TASKS = [
  { value: 'duel', label: 'Duel', hint: 'Defeat one strong enemy that also knows skills of the player' },
  ...TRIALS,
  { value: 'fire', label: 'The fire', hint: 'Keep a fire burning with embers from the edges' },
  { value: 'path', label: 'The path of light', hint: 'Reach one light after the other before it goes out' },
  { value: 'companion', label: 'The companion', hint: 'Bring someone through the chamber alive' }
];

const TWISTS = ['darkness', 'collapse', 'braziers'];
export const TRIAL_ID = /^[a-z0-9_]{1,80}$/;

/** A duel needs a chamber for a guardian. */
export const chamberKind = (task: string) => task === 'duel' ? 'guardian' : 'trial';

/** Mistakes in one trial. Mirrors SoloTrial.load. */
export function soloTrialProblems(id: string, value: unknown): string[] {
  const trial = asRecord(value);
  const problems: string[] = [];
  const floor = Number(trial.floor ?? 1);
  const strength = Number(trial.strength ?? 1);
  if (!TRIAL_ID.test(id)) problems.push('The ID may only use small letters, digits and _.');
  if (!String(trial.dungeon ?? '').trim()) problems.push('Choose a dungeon.');
  if (!TASKS.some((task) => task.value === String(trial.task ?? '').toLowerCase())) problems.push('Choose a task.');
  if (!(floor >= 1 && floor <= 10)) problems.push('The floor must be from 1 to 10.');
  if (!(strength >= 0.1 && strength <= 10)) problems.push('The strength must be from 10 % to 1000 %.');
  if (trial.twist && !TWISTS.includes(String(trial.twist).toLowerCase())) problems.push('This twist does not exist.');
  if (String(trial.task).toLowerCase() === 'companion' && !String(trial.companion ?? '').trim()) problems.push('Choose who to protect.');
  return problems;
}
