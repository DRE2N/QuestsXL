import { asRecord } from '../../lib/values';

/** They use the clock of a behavior state, so moves cannot have them. The same as in BehaviorLoader of Aether. */
export const NEEDS_STATE = ['state_time_at_least', 'cooldown_ready', 'set_cooldown', 'cast_spell'];

export const INTERRUPTS = [
  { value: 'never', label: 'Nothing but a stun' },
  { value: 'heavy', label: 'A heavy blow' },
  { value: 'any', label: 'Any hit' }
];

const WHOLE = [['ticks', 'Length', 1], ['rest', 'Rest', 0], ['actsAt', 'Acts at', 0], ['interruptibleUntil', 'Can be stopped until', 0]] as const;
const LONGEST = 12000;

function lines(value: unknown): string[] {
  return Array.isArray(value) ? value.map(String) : value == null ? [] : [String(value)];
}

function isWhole(value: unknown, min: number) {
  return Number.isInteger(value) && Number(value) >= min && Number(value) <= LONGEST;
}

/** What is wrong with the special attacks in `ai.moves`, by their path in the file. */
export function moveProblems(mob: Record<string, unknown>, spells: string[] = []): Record<string, string> {
  const problems: Record<string, string> = {};
  const ai = asRecord(mob.ai);
  if (ai.movePause != null && !isWhole(ai.movePause, 1)) problems['ai.movePause'] = 'The time between two attacks must be a whole number of ticks.';
  if (ai.staggerTicks != null && !isWhole(ai.staggerTicks, 1)) problems['ai.staggerTicks'] = 'The time it staggers must be a whole number of ticks.';
  for (const [id, raw] of Object.entries(asRecord(ai.moves))) {
    const move = asRecord(raw), path = `ai.moves.${id}`;
    const actions = lines(move.actions);
    if (!move.spell && actions.length === 0) problems[`${path}.spell`] = `${id} needs a skill or something else to do.`;
    if (move.spell && spells.length > 0 && !spells.includes(String(move.spell))) problems[`${path}.spell`] = `The skill ${move.spell} of ${id} does not exist.`;
    if (move.ticks == null) problems[`${path}.ticks`] = `${id} needs a length.`;
    if (!move.spell && move.actsAt == null) problems[`${path}.actsAt`] = `${id} has no skill, so it needs a tick at which it acts.`;
    for (const [key, label, min] of WHOLE) {
      if (move[key] != null && !isWhole(move[key], min)) problems[`${path}.${key}`] = `${label} of ${id} must be a whole number of ticks.`;
    }
    if (isWhole(move.actsAt, 0) && isWhole(move.ticks, 1) && move.actsAt >= move.ticks) problems[`${path}.actsAt`] = `${id} must act before its end.`;
    if (move.interrupt != null && !INTERRUPTS.some(({ value }) => value === String(move.interrupt).toLowerCase())) problems[`${path}.interrupt`] = `Choose what stops ${id}.`;
    const wrong = [...lines(move.conditions), ...actions].map((line) => line.split(';')[0].toLowerCase()).find((type) => NEEDS_STATE.includes(type));
    if (wrong) problems[`${path}.conditions`] = `${wrong} of ${id} only works in behavior states.`;
  }
  return problems;
}
