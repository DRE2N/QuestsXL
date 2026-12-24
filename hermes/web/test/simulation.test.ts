import { describe, expect, test } from 'bun:test';
import { clock, runMarks, runSections, type RunEntry, type SimulatedRun } from '../src/model/simulation';

const entry = (seconds: number, kind: RunEntry['kind'], path: string, detail = ''): RunEntry => ({ seconds, kind, path, detail });

const run: SimulatedRun = {
  scenario: { id: 'together', players: 3, active: true, losing: false }, outcome: 'COMPLETED', seconds: 20, stage: '0', endedBy: 'stages.0',
  waiting: [], participants: [], guardedSpawned: 0, guardedLost: 0,
  entries: [
    entry(0, 'STAGE', 'stages.0'),
    entry(0, 'SPAWN', 'stages.0.onStart.wolves', '2 × Wolf'),
    entry(5, 'DEATH', '', 'Wolf, killed by Player 1'),
    entry(5, 'PROGRESS', 'stages.0.objectives.kill', '1 of 2'),
    entry(5, 'STEP', 'stages.0.objectives.kill.onProgress.points'),
    entry(5, 'CREDIT', 'stages.0.objectives.kill.onProgress.points', 'Player 1 +1 (1)'),
    entry(20, 'DEATH', '', 'Wolf, killed by Player 2'),
    entry(20, 'PROGRESS', 'stages.0.objectives.kill', '2 of 2'),
    entry(20, 'STEP', 'stages.0.objectives.kill.onProgress.points'),
    entry(20, 'CREDIT', 'stages.0.objectives.kill.onProgress.points', 'Player 2 +1 (1)'),
    entry(20, 'DONE', 'stages.0.objectives.kill'),
    entry(20, 'SKIPPED', 'stages.0.onFinish.late', 'stages.0.onFinish.late.conditions.score'),
    entry(20, 'END', '', 'Completed')
  ]
};

describe('simulated runs', () => {
  test('lists each step once with how often it ran', () => {
    const [stage, end] = runSections(run);
    expect(stage.stage).toBe('0');
    expect(stage.rows.map(({ kind, detail, count, done, seconds, until }) => [kind, detail, count, done, seconds, until])).toEqual([
      ['SPAWN', '2 × Wolf', 1, false, 0, 0],
      ['DEATH', 'Wolf', 2, false, 5, 20],
      ['PROGRESS', '2 of 2', 2, true, 5, 20],
      ['STEP', '', 2, false, 5, 20],
      ['SKIPPED', 'stages.0.onFinish.late.conditions.score', 1, false, 20, 20]
    ]);
    expect(end).toMatchObject({ ended: true, rows: [] });
    expect(runSections(run, true)[0].rows).toHaveLength(11);
  });

  test('marks what ran on the graph', () => {
    const known = new Set(['stage:0', 'entry:stages.0.onStart.wolves', 'entry:stages.0.objectives.kill', 'entry:stages.0.objectives.kill.onProgress.points', 'entry:stages.0.onFinish.late']);
    const marks = runMarks(run, known, 'events');
    expect(marks.get('entry:stages.0.objectives.kill.onProgress.points')).toEqual({ count: 2, seconds: 5, skipped: 0 });
    expect(marks.get('entry:stages.0.onFinish.late')).toEqual({ count: 0, seconds: 20, skipped: 1 });
    expect(marks.get('stage:0')?.seconds).toBe(0);
  });

  test('writes times the way people read them', () => {
    expect([clock(4.6), clock(60), clock(605)]).toEqual(['5 s', '1:00 min', '10:05 min']);
  });
});
