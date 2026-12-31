import { describe, expect, test } from 'bun:test';
import { moveProblems } from '../src/components/aether/mobMoves';

const lash = { spell: 'MyceliumLash', animation: 'lash', ticks: 34, rest: 110, conditions: ['target_distance_lt;3'] };
const call = { animation: 'call', ticks: 48, rest: 500, actsAt: 14, interrupt: 'any', actions: ['enrage;160;16'] };

describe('special attacks of mobs', () => {
  test('mobs without them and good ones are fine', () => {
    expect(moveProblems({})).toEqual({});
    expect(moveProblems({ ai: { movePause: 50, staggerTicks: 28, moves: { lash, call } } }, ['MyceliumLash'])).toEqual({});
    expect(moveProblems({ ai: { moves: { lash } } })).toEqual({});
  });

  test('what makes no sense is named', () => {
    expect(moveProblems({ ai: { movePause: 0, moves: {
      nothing: { ticks: 20 },
      lash: { ...lash, spell: 'Whip', ticks: 3.5 },
      call: { ...call, actsAt: 48, interrupt: 'sometimes' },
      clock: { ...lash, conditions: ['cooldown_ready;lash'] }
    } } }, ['MyceliumLash'])).toEqual({
      'ai.movePause': 'The time between two attacks must be a whole number of ticks.',
      'ai.moves.nothing.spell': 'nothing needs a skill or something else to do.',
      'ai.moves.nothing.actsAt': 'nothing has no skill, so it needs a tick at which it acts.',
      'ai.moves.lash.spell': 'The skill Whip of lash does not exist.',
      'ai.moves.lash.ticks': 'Length of lash must be a whole number of ticks.',
      'ai.moves.call.actsAt': 'call must act before its end.',
      'ai.moves.call.interrupt': 'Choose what stops call.',
      'ai.moves.clock.conditions': 'cooldown_ready of clock only works in behavior states.'
    });
  });
});
