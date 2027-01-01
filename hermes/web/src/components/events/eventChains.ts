import { asRecord } from '../../lib/values';

/** The outcome that ends a chain. */
export const RESET = 'reset';
export const CHAIN_ID = /^[a-zA-Z0-9_-]+$/;
export const PAUSES = {
  transitionSeconds: { usual: 5, min: 0, max: 300 },
  cooldownSeconds: { usual: 300, min: 0, max: 86400 },
  timeoutSeconds: { usual: 600, min: 30, max: 7200 }
} as const;
export type Pause = keyof typeof PAUSES;
export type Outcome = 'success' | 'failure';
type Chain = Record<string, any>;

export const pauseOf = (chain: Chain, pause: Pause) => chain[pause] == null ? PAUSES[pause].usual : Number(chain[pause]);

export const targetOf = (chain: Chain, event: string, outcome: Outcome) => String(asRecord(asRecord(chain.steps)[event])[outcome] ?? '');

/** The events in the order in which a group that wins meets them, then what follows a defeat. Events that nothing leads to come last. */
export function orderedSteps(chain: Chain): string[] {
  const steps = asRecord(chain.steps), order: string[] = [];
  const visit = (event: string) => {
    if (!Object.hasOwn(steps, event) || order.includes(event)) return;
    order.push(event);
    visit(targetOf(chain, event, 'success'));
    visit(targetOf(chain, event, 'failure'));
  };
  visit(String(chain.entry ?? ''));
  return [...order, ...Object.keys(steps).filter((event) => !order.includes(event))];
}

/** What has to end, and how, for an event to start. */
export function startedBy(chain: Chain, event: string): Array<{ event: string; outcome: Outcome | 'either' }> {
  return orderedSteps(chain).flatMap((before) => {
    const won = targetOf(chain, before, 'success') === event, lost = targetOf(chain, before, 'failure') === event;
    return won || lost ? [{ event: before, outcome: won && lost ? 'either' as const : won ? 'success' as const : 'failure' as const }] : [];
  });
}

/** Whether an event comes some time after another one. */
function follows(chain: Chain, event: string, from: string, seen = new Set<string>()): boolean {
  if (event === from) return true;
  if (seen.has(from) || !Object.hasOwn(asRecord(chain.steps), from)) return false;
  seen.add(from);
  return follows(chain, event, targetOf(chain, from, 'success'), seen) || follows(chain, event, targetOf(chain, from, 'failure'), seen);
}

/** The events that can come next without the chain running in circles. */
export const possibleTargets = (chain: Chain, event: string) => orderedSteps(chain).filter((target) => !follows(chain, event, target));

/** Sets what comes after an event. One that is new to the chain becomes its last step. */
export function withTarget(chain: Chain, event: string, outcome: Outcome, target: string): Chain {
  const steps = asRecord(chain.steps);
  const added = target === RESET || Object.hasOwn(steps, target) ? {} : { [target]: { success: RESET, failure: RESET } };
  return { ...chain, steps: { ...steps, [event]: { ...asRecord(steps[event]), [outcome]: target }, ...added } };
}

/** Adds an event after the last victory. */
export function withStep(chain: Chain, event: string): Chain {
  const seen = new Set<string>();
  let last = String(chain.entry ?? '');
  while (!seen.has(last) && Object.hasOwn(asRecord(chain.steps), targetOf(chain, last, 'success'))) {
    seen.add(last);
    last = targetOf(chain, last, 'success');
  }
  return withTarget(chain, last, 'success', event);
}

/** Removes an event. What led to it leads to the event after it. */
export function withoutStep(chain: Chain, event: string): Chain {
  const next = targetOf(chain, event, 'success') || RESET, other = targetOf(chain, event, 'failure');
  const steps = Object.fromEntries(Object.entries(asRecord(chain.steps)).filter(([id]) => id !== event).map(([id, step]) => [id, redirected(step, event, next)]));
  return { ...chain, entry: chain.entry === event ? next === RESET ? other : next : chain.entry, steps };
}

/** Puts another event in the place of one. */
export function withOtherEvent(chain: Chain, event: string, other: string): Chain {
  const steps = Object.fromEntries(Object.entries(asRecord(chain.steps)).map(([id, step]) => [id === event ? other : id, redirected(step, event, other)]));
  return { ...chain, entry: chain.entry === event ? other : chain.entry, steps };
}

function redirected(step: unknown, from: string, to: string) {
  const next: Record<string, unknown> = { ...asRecord(step) };
  for (const outcome of ['success', 'failure']) if (next[outcome] === from) next[outcome] = to;
  return next;
}

export type ChainProblems = { /** By the event of the step. */ events: Record<string, string>; outcomes: Record<string, Partial<Record<Outcome, string>>>; pauses: Partial<Record<Pause, string>>; general: string[] };

/**
 * Mistakes in one chain. Mirrors EventChain.read.
 * @param known the events there are, or null if the server sent no list
 */
export function chainProblems(id: string, chains: Record<string, any>, known: ReadonlySet<string> | null): ChainProblems {
  const chain = asRecord(chains[id]), steps = asRecord(chain.steps);
  const problems: ChainProblems = { events: {}, outcomes: {}, pauses: {}, general: [] };
  if (!CHAIN_ID.test(id)) problems.general.push('The ID may only have letters, digits, _ and -.');
  if (!Object.hasOwn(steps, String(chain.entry ?? ''))) problems.general.push('Choose the event the chain starts with.');
  const reached = new Set<string>();
  const reach = (event: string) => {
    if (reached.has(event) || !Object.hasOwn(steps, event)) return;
    reached.add(event);
    reach(targetOf(chain, event, 'success'));
    reach(targetOf(chain, event, 'failure'));
  };
  reach(String(chain.entry ?? ''));
  for (const event of Object.keys(steps)) {
    const other = Object.keys(chains).find((candidate) => candidate !== id && Object.hasOwn(asRecord(asRecord(chains[candidate]).steps), event));
    if (event === RESET || known && !known.has(event)) problems.events[event] = `There is no event ${event}. Choose another one.`;
    else if (other) problems.events[event] = `Already part of the chain ${other}. An event can only be in one.`;
    else if (reached.size > 0 && !reached.has(event)) problems.events[event] = 'Nothing leads to this event. Choose it as what comes after another one, or remove it.';
    for (const outcome of ['success', 'failure'] as const) {
      const target = targetOf(chain, event, outcome);
      const mistake = !target ? 'Choose what comes next.' : target === RESET ? '' : !Object.hasOwn(steps, target) ? `${target} is not part of this chain.`
        : follows(chain, event, target) ? 'The chain would run in circles.' : '';
      if (mistake) (problems.outcomes[event] ??= {})[outcome] = mistake;
    }
  }
  for (const pause of Object.keys(PAUSES) as Pause[]) {
    const { min, max } = PAUSES[pause], value = chain[pause];
    if (value != null && !(Number.isInteger(value) && value >= min && value <= max)) problems.pauses[pause] = `From ${durationText(min)} to ${durationText(max)}.`;
  }
  return problems;
}

/** All of them, for the top of the section. */
export const problemList = ({ events, outcomes, pauses, general }: ChainProblems) => [...new Set([...general, ...Object.values(events),
  ...Object.entries(outcomes).flatMap(([event, found]) => Object.values(found).map((problem) => `${event}: ${problem}`)),
  ...Object.entries(pauses).map(([pause, problem]) => `${PAUSE_LABELS[pause as Pause]}: ${problem}`)])];

export const PAUSE_LABELS: Record<Pause, string> = { transitionSeconds: 'Pause between events', cooldownSeconds: 'Rest after the chain', timeoutSeconds: 'Time for each event' };

export function durationText(seconds: number) {
  const [amount, unit] = seconds > 0 && seconds % 3600 === 0 ? [seconds / 3600, 'hour'] : seconds > 0 && seconds % 60 === 0 ? [seconds / 60, 'minute'] : [seconds, 'second'];
  return `${amount} ${unit}${amount === 1 ? '' : 's'}`;
}
