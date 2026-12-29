import type { QxlEntry } from '../api/types';
import type { DialogueDocument, DialogueOption } from './dialogue';
import { textIn, withoutTags } from './describe';

export type TalkLine =
  | { kind: 'line'; stage: string; index: number; text: string; /** How long it stays before the next one, if nobody clicks. */ seconds?: number }
  | { kind: 'conditions'; stage: string; entries: QxlEntry[]; met: boolean }
  | { kind: 'action'; stage: string; entry: QxlEntry }
  | { kind: 'choice'; stage: string; index: number; option: DialogueOption }
  | { kind: 'end'; cancelled: boolean };
export type Talk = { lines: TalkLine[]; /** What the player can choose now. */ stage?: string; options: DialogueOption[] };

/** What the panel in the game has room for, see DialogueChecks. */
const LONG_LINE = 190, MOST_OPTIONS = 4;
const MOST_STAGES = 200;

/**
 * Plays a dialogue like ActiveDialogue does.
 * @param choices the options the player clicked so far
 * @param refused the stages whose conditions are not met, `root` for the ones of the dialogue
 */
export function playDialogue(doc: DialogueDocument, choices: readonly number[], refused: ReadonlySet<string> = new Set()): Talk {
  const lines: TalkLine[] = [];
  const visited = new Set<string>();
  const left = [...choices];
  const end = (cancelled = false): Talk => { lines.push({ kind: 'end', cancelled }); return { lines, options: [] }; };
  const passes = (stage: string, entries: QxlEntry[]) => {
    if (entries.length > 0) lines.push({ kind: 'conditions', stage, entries, met: !refused.has(stage) });
    return entries.length === 0 || !refused.has(stage);
  };

  if (!passes('root', doc.conditions)) return end(true);
  // An NPC gives players a bit more time.
  const nearNpc = Boolean(doc.npcId) && doc.canStartFromNPC;
  let key = '0';
  for (let count = 0; count < MOST_STAGES; count++) {
    const stage = doc.stages.find((candidate) => candidate.key === key);
    if (!stage) return end();
    if (!passes(key, stage.conditions)) return end(true);
    // Who comes back to a stage only gets its last line again.
    const first = visited.has(key) ? Math.max(0, stage.messages.length - 1) : 0;
    visited.add(key);
    stage.messages.slice(first).forEach((message, offset) => {
      const index = first + offset;
      const delay = Number(message.delay) || 0, reading = readingTicks(message.text);
      const ticks = nearNpc ? Math.max(delay, reading) + 40 : delay || reading;
      lines.push({ kind: 'line', stage: key, index, text: message.text, seconds: index < stage.messages.length - 1 || stage.autoNext ? Math.round(ticks / 2) / 10 : undefined });
    });
    stage.actions.forEach((entry) => lines.push({ kind: 'action', stage: key, entry }));
    if (stage.autoNext) {
      key = String(Number(key) + 1);
      continue;
    }
    if (stage.options.length === 0) return end();
    const choice = left.shift();
    const option = choice == null ? undefined : stage.options[choice];
    if (!option) return { lines, stage: key, options: stage.options };
    lines.push({ kind: 'choice', stage: key, index: choice!, option });
    option.actions.forEach((entry) => lines.push({ kind: 'action', stage: key, entry }));
    if (!option.next) return end();
    key = option.next;
  }
  return end();
}

export function spokenLength(text: string) {
  return Math.max(...(['en', 'de'] as const).map((language) => withoutTags(textIn(text, language) ?? '').trim().length));
}

function readingTicks(text: string) {
  return 40 + Math.floor(spokenLength(text) * 20 / 15);
}

/** What works, but reads badly in the game. */
export function dialogueAdvice(doc: DialogueDocument): { stage: string; index?: number; text: string }[] {
  return doc.stages.flatMap((stage) => [
    ...stage.messages.flatMap((message, index) => spokenLength(message.text) > LONG_LINE ? [{ stage: stage.key, index, text: `Message ${index + 1} needs more than one page. Better split it.` }] : []),
    ...(!stage.autoNext && stage.options.length > MOST_OPTIONS ? [{ stage: stage.key, text: `Only the first ${MOST_OPTIONS} answers have a number key.` }] : [])
  ]);
}
