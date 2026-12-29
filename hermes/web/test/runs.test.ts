import { expect, test } from 'bun:test';
import { healing, lowMoments, readRun, falls } from '../src/components/insights/runAnalysis';

const names = ['ShadowRanger', 'PaladinGuardian', 'Wave', 'Boss', 'Slam', 'HIT', 'KILL', 'fall'];
const hit = (at: number, applied: number, health: number, result = 5) => [at, null, 3, 0, null, 4, null, result, applied, applied, health];
const recording = {
  names, run: { length_ms: 60000 },
  players: { columns: ['seat', 'discipline'], texts: [1], rows: [[0, 0], [1, 1]] },
  fights: { columns: ['at', 'player', 'health'], texts: [], rows: [[0, 0, 4000], [0, 1, 4000]] },
  moments: { columns: ['at', 'chamber', 'kind', 'player', 'by', 'details'], texts: [2], rows: [[40000, 0, 7, 0, null, null]] },
  hits: { columns: ['at', 'attacker', 'enemy', 'target', 'victim', 'source', 'cast', 'result', 'applied', 'requested', 'health'], texts: [2, 4, 5, 7],
    rows: [hit(10000, 3000, 1000), hit(30000, 2500, 1500), hit(40000, 1500, 0, 6)] },
  heals: { columns: ['at', 'healer', 'target', 'other', 'source', 'cast', 'amount', 'applied'], texts: [3, 4], rows: [[12500, 1, 0, null, 2, 1, 3000, 3000], [12600, 1, 1, null, 2, 1, 1000, 0], [15000, 1, 0, null, 2, 1, 500, 0]] }
};
const run = readRun(recording, (name) => name);

test('measures how long the group takes to react to low health', () => {
  const low = lowMoments(run, [0, 60000], .5);
  expect(low.map(({ at, end, wait }) => [at, end, wait])).toEqual([[10000, 'healed', 2500], [30000, 'fell', null]]);
  expect(falls(run, [0, 60000])[0].recap.map((point) => point.health)).toEqual([0]);
});

test('tells apart what a cast heals at once and later', () => {
  expect(healing(run, [0, 60000], null)).toEqual([expect.objectContaining({ skill: 'Wave', raw: 4500, healed: 3000, self: 0, perCast: 4500, atOnce: 4000, lasting: 2.5 })]);
});
