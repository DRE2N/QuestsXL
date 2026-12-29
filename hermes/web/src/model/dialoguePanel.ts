/**
 * Sets the dialogue panel like DialoguePanel and DialogueLayout do in the game. All numbers are GUI pixels and have to
 * match those classes, dialogue_art.py and dialogue.glsl.
 */
export const WIDTH = 360, MARGIN = 14, ANSWER_INDENT = 14, ROW = 12;
export const TEXT_SIZE = 11, HINT_SIZE = 8;
const PADDING = 22, LOWEST = 10, MIN_ROWS = 3, MAX_ROWS = 12, MOST_TEXT_ROWS = 3, GAP = 10;
const LIFTS = { text: 0, line: 3, name: 7 };
/** How far the letters get in one tick. */
export const PACE = 11, SOFT = 22;
const LINE_PAUSE = 3;

export type Ink = 'body' | 'gold' | 'quiet' | 'bright' | 'warning' | 'green' | 'blue';
export const INKS: Record<Ink, string> = {
  body: '#f1ece2', gold: '#f0c878', quiet: '#c3c9c8', bright: '#ffffff', warning: '#e07a5f', green: '#80d9a9', blue: '#8fb8de'
};
export type Run = { text: string; ink: Ink; bold: boolean };
export type Row = { runs: Run[]; width: number };
/** Measures text as the client draws it. */
export type Measure = (text: string, size: number, bold: boolean) => number;
export type PanelAnswer = { rows: Row[]; hint?: Row; hintBelow: boolean };
export type Panel = { rows: number; height: number; /** Pages of every line. */ lines: Row[][][]; answers: PanelAnswer[] };

const COLORS: Record<string, string> = {
  black: '#000000', dark_blue: '#0000aa', dark_green: '#00aa00', dark_aqua: '#00aaaa', dark_red: '#aa0000', dark_purple: '#aa00aa',
  gold: '#ffaa00', gray: '#aaaaaa', grey: '#aaaaaa', dark_gray: '#555555', dark_grey: '#555555', blue: '#5555ff', green: '#55ff55',
  aqua: '#55ffff', red: '#ff5555', light_purple: '#ff55ff', yellow: '#ffff55', white: '#ffffff'
};

/** The ink for a color that an author chose. */
export function inkNear(color: string | undefined): Ink {
  if (!color) return 'body';
  const [r, g, b] = [1, 3, 5].map((at) => parseInt(color.slice(at, at + 2), 16) / 255);
  const most = Math.max(r, g, b), range = most - Math.min(r, g, b);
  if (most === 0 || range / most < 0.2) return most > 0.97 ? 'bright' : most > 0.85 ? 'body' : 'quiet';
  const sixth = most === r ? ((g - b) / range + 6) % 6 : most === g ? (b - r) / range + 2 : (r - g) / range + 4;
  const hue = sixth * 60;
  return hue < 25 || hue > 300 ? 'warning' : hue < 70 ? 'gold' : hue < 170 ? 'green' : 'blue';
}

/** Splits MiniMessage into parts that look the same. */
export function runsOf(text: string): Run[] {
  const runs: Run[] = [];
  const open: { tag: string; ink?: Ink; bold?: boolean }[] = [];
  const add = (part: string) => {
    if (part) runs.push({ text: part, ink: [...open].reverse().find((style) => style.ink)?.ink ?? 'body', bold: open.some((style) => style.bold) });
  };
  let from = 0;
  for (const match of text.matchAll(/<(\/?)([#!a-zA-Z][^<>]*)>/g)) {
    add(text.slice(from, match.index));
    from = match.index + match[0].length;
    const tag = match[2].toLowerCase();
    if (match[1]) {
      const at = open.map((style) => style.tag).lastIndexOf(tag);
      if (at >= 0) open.length = at;
      continue;
    }
    const color = tag.replace(/^(?:color|colour|c):/, '');
    const hex = /^#[0-9a-f]{6}$/.test(color) ? color : COLORS[color];
    if (tag === 'br' || tag === 'newline') runs.push({ text: '\n', ink: 'body', bold: false });
    else if (tag === 'reset') open.length = 0;
    else open.push({ tag, ink: hex ? inkNear(hex) : undefined, bold: tag === 'bold' || tag === 'b' });
  }
  add(text.slice(from));
  return runs;
}

export function plainRow(text: string, ink: Ink, bold: boolean, size: number, measure: Measure): Row {
  return rowOf([{ text, ink, bold }], size, measure);
}

function rowOf(runs: Run[], size: number, measure: Measure): Row {
  const joined: Run[] = [];
  let end = runs.length;
  while (end > 0 && !runs[end - 1].text.trim()) end--;
  for (const run of runs.slice(0, end)) {
    const last = joined.at(-1);
    if (last && last.ink === run.ink && last.bold === run.bold) last.text += run.text;
    else joined.push({ ...run });
  }
  return { runs: joined, width: joined.reduce((sum, run) => sum + measure(run.text, size, run.bold), 0) };
}

export function wrap(runs: Run[], width: number, measure: Measure): Row[] {
  const wide = (word: Run[]) => word.reduce((sum, run) => sum + measure(run.text, TEXT_SIZE, run.bold), 0);
  const rows: Row[] = [];
  let row: Run[] = [], used = 0;
  const finish = () => { rows.push(rowOf(row, TEXT_SIZE, measure)); row = []; used = 0; };
  for (let word of words(runs)) {
    if (word[0].text === '\n') { finish(); continue; }
    const space = word[0].text === ' ';
    let needs = wide(word);
    if (!space && row.length > 0 && used + needs > width) finish();
    if (space && row.length === 0) continue;
    // A word that is longer than a row
    while (needs > width) {
      const [first, ...others] = word;
      let fits = 1;
      while (fits < first.text.length && measure(first.text.slice(0, fits + 1), TEXT_SIZE, first.bold) <= width) fits++;
      rows.push(rowOf([{ ...first, text: first.text.slice(0, fits) }], TEXT_SIZE, measure));
      word = fits < first.text.length ? [{ ...first, text: first.text.slice(fits) }, ...others] : others;
      needs = wide(word);
    }
    row.push(...word);
    used += needs;
  }
  if (row.length > 0 || rows.length === 0) finish();
  return rows;
}

/** Words can consist of several runs, such as a colored name followed by a comma. */
function words(runs: Run[]): Run[][] {
  const all: Run[][] = [];
  let word: Run[] = [];
  const finish = () => { if (word.length > 0) all.push(word); word = []; };
  for (const run of runs) {
    for (const part of run.text.split(/(\s)/)) {
      if (!part) continue;
      if (/^\s$/.test(part)) { finish(); all.push([{ ...run, text: part === '\n' ? '\n' : ' ' }]); }
      else word.push({ ...run, text: part });
    }
  }
  finish();
  return all;
}

export function setPanel(lines: string[], answers: { text: string; hint?: string }[], measure: Measure): Panel {
  const textWidth = WIDTH - 2 * MARGIN, answerWidth = textWidth - ANSWER_INDENT;
  const set = answers.map((answer): PanelAnswer => {
    const rows = wrap(runsOf(answer.text), answerWidth, measure);
    let words = runsOf(answer.hint ?? '').map((run) => run.text).join('').trim();
    if (!words) return { rows, hintBelow: false };
    while (words.length > 2 && measure(words, HINT_SIZE, false) > answerWidth) words = `${words.slice(0, -2).trimEnd()}…`;
    const hint = plainRow(words, 'quiet', false, HINT_SIZE, measure);
    return { rows, hint, hintBelow: rows.at(-1)!.width + GAP + hint.width > answerWidth };
  });
  const answerRows = set.reduce((sum, answer) => sum + answerHeight(answer), 0);
  const most = Math.min(MOST_TEXT_ROWS, Math.max(1, MAX_ROWS - 1 - answerRows));
  const pages = lines.map((line) => {
    const wrapped = wrap(runsOf(line), textWidth, measure);
    return Array.from({ length: Math.ceil(wrapped.length / most) }, (_, page) => wrapped.slice(page * most, (page + 1) * most));
  });
  const textRows = Math.max(1, ...pages.flat().map((page) => page.length));
  const rows = Math.min(MAX_ROWS, Math.max(MIN_ROWS, 1 + textRows + answerRows));
  return { rows, height: rows * ROW + PADDING, lines: pages, answers: set };
}

export function answerHeight(answer: PanelAnswer) {
  return answer.rows.length + (answer.hintBelow ? 1 : 0);
}

/** Where the text of a row stands, from the top of the panel. */
export function baseline(panel: Panel, row: number, part: keyof typeof LIFTS) {
  return panel.height - LOWEST - (panel.rows - 1 - row) * ROW - LIFTS[part];
}

/** Ticks until the last letter of a row is there. */
export function pace(row: Row) {
  return Math.ceil((MARGIN + row.width) / PACE) + LINE_PAUSE;
}
