import { stepAtPath } from './steps';

export type RunKind = 'STAGE' | 'STEP' | 'SKIPPED' | 'SPAWN' | 'DEATH' | 'PROGRESS' | 'DONE' | 'CREDIT' | 'SCORE' | 'REWARD' | 'END' | 'ERROR';
export type RunOutcome = 'COMPLETED' | 'FAILED' | 'STUCK' | 'RUNNING' | 'NOT_STARTED';
export type RunEntry = { seconds: number; kind: RunKind; path: string; detail: string };
export type SimulatedRun = {
  scenario: { id: 'together' | 'alone' | 'losing' | 'idle'; players: number; active: boolean; losing: boolean };
  outcome: RunOutcome;
  seconds: number;
  stage?: string;
  endedBy: string;
  entries: RunEntry[];
  waiting: { path: string; progress: number; goal: number; reason: string }[];
  participants: { name: string; participation: number; tiers: number[] }[];
  guardedSpawned: number;
  guardedLost: number;
};
export type SimulationReport = {
  runs: SimulatedRun[];
  findings: { scenario: string; path: string; message: string; hint: string }[];
  assumed: string[];
  neverRan: string[];
};

/** One line of the timeline. */
export type RunRow = { kind: RunKind; path: string; detail: string; seconds: number; until: number; count: number; done: boolean };
export type RunSection = { stage?: string; ended: boolean; seconds: number; rows: RunRow[] };

/** The run by stage. Unless every entry is asked for, each step is listed once with how often it ran. */
export function runSections(run: SimulatedRun, everything = false): RunSection[] {
  const sections: RunSection[] = [{ ended: false, seconds: 0, rows: [] }];
  let known = new Map<string, RunRow>();
  for (const entry of run.entries) {
    if (entry.kind === 'STAGE' || entry.kind === 'END') {
      sections.push({ stage: entry.kind === 'STAGE' ? entry.path.replace(/^stages\./, '') : undefined, ended: entry.kind === 'END', seconds: entry.seconds, rows: [] });
      known = new Map();
      continue;
    }
    const rows = sections[sections.length - 1].rows;
    const row: RunRow = { ...entry, until: entry.seconds, count: 1, done: entry.kind === 'DONE' };
    if (everything) {
      rows.push(row);
      continue;
    }
    const mob = entry.kind === 'DEATH' ? entry.detail.split(',')[0] : '';
    const key = entry.kind === 'SKIPPED' || entry.kind === 'ERROR' || entry.kind === 'REWARD' ? `${entry.kind}:${entry.path}:${entry.detail}` : mob ? `DEATH:${mob}` : entry.path;
    const previous = known.get(key);
    if (!previous) {
      if (mob) row.detail = mob;
      if (entry.kind === 'CREDIT') row.detail = '';
      known.set(key, row);
      rows.push(row);
      continue;
    }
    previous.until = entry.seconds;
    if (entry.kind === 'DONE') previous.done = true;
    else if (entry.kind === 'SCORE' || entry.kind === 'PROGRESS') previous.detail = entry.detail;
    // The result of a step is logged on its own.
    if (entry.kind !== 'DONE' && entry.kind !== 'SCORE' && entry.kind !== 'CREDIT') previous.count++;
  }
  return sections.filter((section) => section.stage != null || section.ended || section.rows.length > 0);
}

export type StepMark = { count: number; seconds: number; skipped: number };

/** What a run did, by the id of the step or, as `stage:<id>`, of the stage. */
export function runMarks(run: SimulatedRun, known: ReadonlySet<string>, docType: string): Map<string, StepMark> {
  const marks = new Map<string, StepMark>();
  for (const { kind, path, seconds } of run.entries) {
    if (!['STAGE', 'STEP', 'SPAWN', 'PROGRESS', 'DONE', 'SKIPPED'].includes(kind)) continue;
    const id = stepAtPath(path, known, docType);
    if (!id) continue;
    const mark = marks.get(id) ?? { count: 0, seconds, skipped: 0 };
    if (kind === 'SKIPPED') mark.skipped++;
    else if (kind !== 'DONE' || mark.count === 0) {
      if (mark.count === 0) mark.seconds = seconds;
      mark.count++;
    }
    marks.set(id, mark);
  }
  return marks;
}

export function scenarioLabel({ id, players }: SimulatedRun['scenario']) {
  if (id === 'together') return players === 1 ? 'Everything is done' : `${players} players do everything`;
  if (id === 'alone') return 'One player does the main goals';
  if (id === 'losing') return 'Nobody protects anyone';
  return 'Nobody does anything';
}

export function clock(seconds: number) {
  const whole = Math.round(seconds);
  return whole < 60 ? `${whole} s` : `${Math.floor(whole / 60)}:${String(whole % 60).padStart(2, '0')} min`;
}

export function outcomeLabel(run: SimulatedRun) {
  const at = clock(run.seconds);
  if (run.outcome === 'COMPLETED') return `Completed after ${at}`;
  if (run.outcome === 'FAILED') return `Failed after ${at}`;
  if (run.outcome === 'NOT_STARTED') return 'Does not start';
  if (run.outcome === 'RUNNING') return `Still in stage ${run.stage} after an hour`;
  return run.scenario.active ? `Stuck in stage ${run.stage}` : `Waits in stage ${run.stage}`;
}

/** Whether a scenario went the way an author would want it to. */
export function outcomeTone(run: SimulatedRun): 'good' | 'bad' | 'neutral' {
  if (run.scenario.losing) return run.outcome === 'FAILED' ? 'good' : run.guardedLost === run.guardedSpawned ? 'bad' : 'neutral';
  if (!run.scenario.active) return 'neutral';
  return run.outcome === 'COMPLETED' ? 'good' : 'bad';
}
