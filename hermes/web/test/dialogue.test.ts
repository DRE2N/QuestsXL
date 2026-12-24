import { expect, test } from 'bun:test';
import type { Catalog } from '../src/api/types';
import { parseDialogueDocument } from '../src/model/dialogue';
import { playDialogue, type Talk } from '../src/model/dialogueTalk';
import { textIn } from '../src/model/describe';

const catalog = { actions: [{ id: 'start_quest', params: [{ name: 'quest' }] }], conditions: [{ id: 'job', params: [{ name: 'job' }] }], objectives: [] } as unknown as Catalog;
const doc = parseDialogueDocument(`
sender: Smith
stages:
  "0":
    id: hello
    messages: ["en=Hi;de=Hallo|40", "en=Well?;de=Und?"]
    autoNext: false
    options:
      - "text=en=Work;de=Arbeit|actions=start_quest: quest=Smithing"
      - text=en=More;de=Mehr|next=1
  "1":
    id: more
    messages: ["en=I forge.|60"]
    conditions: [{key: a, type: job, job: smith}]
    autoNext: false
    options: ["text=en=Back|next=0"]
`, catalog);
const told = (talk: Talk) => talk.lines.map((line) => line.kind === 'line' ? textIn(line.text, 'en') : line.kind === 'action' ? line.entry.type : line.kind);

test('waits for an answer and ends without a next stage', () => {
  const start = playDialogue(doc, []);
  expect(told(start)).toEqual(['Hi', 'Well?']);
  expect(start.options).toHaveLength(2);
  expect(start.lines[0]).toMatchObject({ seconds: 2 });
  expect(told(playDialogue(doc, [0]))).toEqual(['Hi', 'Well?', 'choice', 'start_quest', 'end']);
});

test('repeats only the last line of a stage', () => {
  expect(told(playDialogue(doc, [1, 0]))).toEqual(['Hi', 'Well?', 'choice', 'conditions', 'I forge.', 'choice', 'Well?']);
});

test('is cancelled by a stage whose conditions are not met', () => {
  expect(playDialogue(doc, [1], new Set(['1'])).lines.at(-1)).toEqual({ kind: 'end', cancelled: true });
});

test('reads one language of a text', () => {
  expect(textIn('de=Ja; en=Yes', 'en')).toBe('Yes');
  expect(textIn('en=Yes', 'de')).toBeUndefined();
  expect(textIn('Same', 'de')).toBe('Same');
});
