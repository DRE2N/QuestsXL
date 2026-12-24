import { describe, expect, test } from 'bun:test';
import type { Catalog, QxlDocument } from '../src/api/types';
import { stepAtPath } from '../src/components/qxl/graph/ContentGraph';
import { targetFor } from '../src/components/qxl/graph/GraphContext';
import { createNames, describeEntry, phraseText, plainText, stageOutcomes } from '../src/model/describe';
import { duplicateEntry, findEntry, moveEntryTo, parseQxlDocument, walkEntries } from '../src/model/qxlDocument';
import { pasteStep } from '../src/model/stepClipboard';

const slot = (name: string, slotCategory: string) => ({ name, slotCategory });
const values = (...names: string[]) => names.map((name) => slot(name, ''));
const catalog = {
  actions: [
    { id: 'spawn_mob', params: values('id', 'amount') }, { id: 'stop_event', params: [...values('event', 'failed'), slot('conditions', 'condition')] }, { id: 'repeat', params: [...values('repetitions'), slot('actions', 'action')] }, { id: 'score', params: values('score', 'value') }
  ],
  objectives: [{ id: 'kill_mob', params: [...values('mobs', 'goal', 'optional', 'hidden'), slot('onProgress', 'action'), slot('onComplete', 'action')] }],
  conditions: [{ id: 'event_score', params: values('score', 'mode', 'value') }]
} as unknown as Catalog;

const YAML = `
displayName: en=<gold>Wolves; de=Wölfe
stages:
  - id: 0
    onStart:
      - key: waves
        type: repeat
        repetitions: 3
        actions:
          - key: wolves
            type: spawn_mob
            id: grey_wolf
            amount: 4
    objectives:
      - key: villagers
        type: kill_mob
        mobs: villager
        goal: 1
        optional: true
        hidden: true
        onProgress:
          - key: fail
            type: stop_event
            failed: true
            conditions:
              - key: lost
                type: event_score
                score: lost
                mode: at_least
                value: 5
  - id: 1
    onStart:
      - 'score: score=wave; value=1'
`;
const names = createNames({ mobs: [{ id: 'grey_wolf', displayName: 'Grey Wolf' }], items: [] } as never, 'Wolves');
const parse = () => parseQxlDocument(YAML, 'events', catalog);
const keys = (doc: QxlDocument, stage: number) => doc.stages[stage].onStart.map((entry) => entry.key);
const WOLVES = 'entry:stages.0.onStart.waves.actions.wolves';

describe('step sentences', () => {
  test('names are shown without tags and in English', () => {
    expect(plainText('en=<gold>Wolves; de=Wölfe')).toBe('Wolves');
    expect(plainText({ de: 'Wölfe' })).toBe('Wölfe');
  });

  test('a step names its mob', () => {
    expect(phraseText(describeEntry(findEntry(parse(), WOLVES)!.entry, names).title)).toBe('Spawn 4 × Grey Wolf');
  });

  test('a stage lists how it can fail', () => {
    const [outcome, ...others] = stageOutcomes(parse(), '0', names);
    expect(others).toEqual([]);
    expect(outcome.kind).toBe('fail');
    expect(outcome.when).toContain('at least 5');
  });
});

describe('changing the graph', () => {
  test('a step moves to another stage, before the given one', () => {
    const doc = parse();
    const before = doc.stages[1].onStart[0].id;
    const moved = moveEntryTo(doc, WOLVES, targetFor('stage', '1', 'onStart', 'action'), before);
    expect(moved).toEqual({ kind: 'entry', id: 'entry:stages.1.onStart.wolves' });
    expect(keys(doc, 1)[0]).toBe('wolves');
    expect(findEntry(doc, WOLVES)).toBeNull();
  });

  test('a step never moves into itself or into a list of another kind', () => {
    const doc = parse();
    expect(moveEntryTo(doc, 'entry:stages.0.onStart.waves', targetFor('entry', 'entry:stages.0.onStart.waves', 'actions', 'action'))).toBeNull();
    expect(moveEntryTo(doc, WOLVES, targetFor('stage', '1', 'objectives', 'objective'))).toBeNull();
    expect(findEntry(doc, WOLVES)).not.toBeNull();
  });

  test('copies get a key of their own and are selected', () => {
    const doc = parse();
    expect(duplicateEntry(doc, WOLVES)).toEqual({ kind: 'entry', id: `${WOLVES}_2` });
    expect(duplicateEntry(doc, `${WOLVES}_2`)).toEqual({ kind: 'entry', id: `${WOLVES}_3` });
    const ids: string[] = [];
    walkEntries(doc, (entry) => ids.push(entry.id));
    expect(new Set(ids).size).toBe(ids.length);
  });

  test('a copied step is pasted where its kind fits', () => {
    const doc = parse();
    const { entry } = findEntry(doc, WOLVES)!;
    expect(pasteStep(doc, { kind: 'stage', id: '1' }, entry, catalog)).toEqual({ kind: 'entry', id: 'entry:stages.1.onStart.wolves' });
    const goal = doc.stages[0].objectives[0];
    expect(pasteStep(doc, { kind: 'entry', id: WOLVES }, goal, catalog)).toBeNull();
  });
});

describe('finding the step of a problem', () => {
  const known = new Set([WOLVES, 'stage:0', 'entry:interactions.cat.objectives.@0']);

  test('the closest known step or stage is used', () => {
    expect(stepAtPath('stages.0.onStart.waves.actions.wolves.amount', known, 'events')).toBe(WOLVES);
    expect(stepAtPath('stages.0.objectives', known, 'events')).toBe('stage:0');
    expect(stepAtPath('cooldown', known, 'events')).toBeNull();
  });

  test('list positions and interactions are understood', () => {
    expect(stepAtPath('cat.objectives[0].goal', known, 'interactions')).toBe('entry:interactions.cat.objectives.@0');
  });
});
