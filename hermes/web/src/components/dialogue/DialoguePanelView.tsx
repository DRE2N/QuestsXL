import { useEffect, useId, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import {
  ANSWER_INDENT, HINT_SIZE, INKS, MARGIN, PACE, SOFT, TEXT_SIZE, WIDTH,
  answerHeight, baseline, pace, plainRow, setPanel, type Ink, type Measure, type Panel, type Row
} from '../../model/dialoguePanel';

const MEDIUM = 'Dialogue Medium', BOLD = 'Dialogue Bold';
const TICK = 50, GAP = 10, KEYS = 4;
/** Someone needs a second for 15 letters. */
const TICKS_PER_LETTER = 20 / 15;
const MARK = { x: 5, width: 350, height: 48, top: 10 };

let fonts: Promise<unknown> | undefined;
function loadFonts() {
  return fonts ??= Promise.all([
    [MEDIUM, new URL('../../assets/dialogue/dialogue_medium.ttf', import.meta.url).href],
    [BOLD, new URL('../../assets/dialogue/dialogue_bold.ttf', import.meta.url).href]
  ].map(async ([name, url]) => document.fonts.add(await new FontFace(name, `url(${url})`).load())));
}

const widths = new Map<string, number>();
let canvas: CanvasRenderingContext2D | null = null;
const measure: Measure = (text, size, bold) => {
  const key = `${bold ? 'b' : 'm'}${text}`;
  let width = widths.get(key);
  if (width == null) {
    canvas ??= document.createElement('canvas').getContext('2d')!;
    canvas.font = `100px "${bold ? BOLD : MEDIUM}"`;
    canvas.fontKerning = 'none';
    width = canvas.measureText(text).width / 100;
    widths.set(key, width);
  }
  return width * size;
};

export type PanelContent = { sender: string; lines: string[]; answers: { text: string; hint?: string }[]; first: number };

const calm = () => matchMedia('(prefers-reduced-motion: reduce)').matches;

/**
 * The panel as players see it, with the pictures and fonts of the game. Mount a new one for every line.
 * @param asks whether the answers follow this line
 * @param timed nobody waits for the player, because no NPC is there
 * @param known the player has read this line before, so it is there at once
 * @param seconds how long the line stays if nobody clicks
 */
export function DialoguePanelView({ content, line, known, asks, timed, leavable, seconds, german, onNext, onChoose }: {
  content: PanelContent; line: number; known: boolean; asks: boolean; timed: boolean; leavable: boolean; seconds?: number; german: boolean; onNext: () => void; onChoose: (index: number) => void;
}) {
  const [ready, setReady] = useState(false);
  useEffect(() => {
    let mounted = true;
    void loadFonts().then(() => { if (mounted) setReady(true); });
    return () => { mounted = false; };
  }, []);
  const key = JSON.stringify(content);
  const panel = useMemo(() => ready ? setPanel(content.lines, content.answers, measure) : null, [ready, key]);
  if (!panel) return <div className="talkScreen" />;
  return <Painted panel={panel} {...{ content, line, known, asks, timed, leavable, seconds, german, onNext, onChoose }} />;
}

function Painted({ panel, content, line, known, asks, timed, leavable, seconds, german, onNext, onChoose }: Parameters<typeof DialoguePanelView>[0] & { panel: Panel }) {
  const id = useId();
  const box = useRef<HTMLDivElement>(null);
  const [opened] = useState(() => performance.now());
  const [now, setNow] = useState(opened);
  const [turn, setTurn] = useState({ page: 0, started: opened, skipped: known || calm() });
  const [selected, setSelected] = useState(content.first);
  const pages = panel.lines[line] ?? [[]];
  const page = Math.min(turn.page, pages.length - 1);
  const rows = pages[page];
  const starts = rows.map((_, index) => rows.slice(0, index).reduce((sum, row) => sum + pace(row), 0));
  const ends = rows.reduce((sum, row) => sum + pace(row), 0);
  const age = turn.skipped ? Infinity : (now - turn.started) / TICK;
  const said = age >= ends;
  const last = page === pages.length - 1;
  const asking = asks && last && said;
  const chosen = Math.min(selected, panel.answers.length - 1);

  useEffect(() => {
    if (said) return;
    let frame = requestAnimationFrame(function step() { setNow(performance.now()); frame = requestAnimationFrame(step); });
    return () => cancelAnimationFrame(frame);
  }, [said]);

  const turnTo = (next: number) => { const time = performance.now(); setNow(time); setTurn({ page: next, started: time, skipped: known || calm() }); };
  const next = useRef(onNext);
  next.current = onNext;
  useEffect(() => {
    const letters = rows.flatMap((row) => row.runs).reduce((sum, run) => sum + run.text.length, 0);
    let wait: number;
    if (!last) wait = turn.started + Math.max(ends, letters * TICKS_PER_LETTER) * TICK;
    else if (!asks && seconds != null) wait = Math.max(opened + seconds * 1000, turn.started + ends * TICK);
    else return;
    const timer = setTimeout(() => last ? next.current() : turnTo(page + 1), Math.max(0, wait - performance.now()));
    return () => clearTimeout(timer);
  }, [page, last, asks, seconds, turn.started, ends]);

  const advance = () => {
    if (!said) setTurn({ ...turn, skipped: true });
    else if (!last) turnTo(page + 1);
    else if (asks) onChoose(chosen);
    else onNext();
  };
  const select = (steps: number) => { if (asking) setSelected((chosen + steps + panel.answers.length) % panel.answers.length); };
  const wheel = useRef(select);
  wheel.current = select;
  useEffect(() => {
    const element = box.current;
    if (!element) return;
    const turnWheel = (event: WheelEvent) => {
      // Without a click before, the wheel still scrolls the page
      if (document.activeElement !== element || event.deltaY === 0) return;
      event.preventDefault();
      wheel.current(Math.sign(event.deltaY));
    };
    element.addEventListener('wheel', turnWheel, { passive: false });
    return () => element.removeEventListener('wheel', turnWheel);
  }, []);
  // The keys work at once, but not while someone writes next to it
  useEffect(() => { if (document.activeElement === document.body) box.current?.focus({ preventScroll: true }); }, []);
  const press = (event: KeyboardEvent) => {
    const number = Number(event.key);
    if (event.key === 'ArrowDown') select(1);
    else if (event.key === 'ArrowUp') select(-1);
    else if (event.key === 'Enter' || event.key === ' ') advance();
    else if (asking && number >= 1 && number <= Math.min(KEYS, panel.answers.length)) onChoose(number - 1);
    else return;
    event.preventDefault();
  };

  const right = WIDTH - MARGIN;
  const name = plainRow(content.sender, 'gold', true, TEXT_SIZE, measure);
  const help = plainRow(helpText(asking, timed, leavable, panel.answers.length, german), 'quiet', false, HINT_SIZE, measure);
  let row = panel.rows - panel.answers.reduce((sum, answer) => sum + answerHeight(answer), 0);
  return (
    <div className="talkScreen" ref={box} tabIndex={0} role="group" aria-label="The dialogue in the game" onKeyDown={press} onClick={() => { box.current?.focus({ preventScroll: true }); advance(); }}>
      <svg viewBox={`0 0 ${WIDTH} ${panel.height}`} aria-live="polite">
        <image href={new URL(`../../assets/dialogue/panel_${panel.rows}.png`, import.meta.url).href} width={WIDTH} height={panel.height} preserveAspectRatio="none" />
        <Text row={name} x={MARGIN} y={baseline(panel, 0, 'name')} />
        {right - help.width > MARGIN + name.width + GAP && <Text row={help} x={right - help.width} y={baseline(panel, 0, 'name')} size={HINT_SIZE} />}
        {rows.map((text, index) => {
          const reached = (age - starts[index]) * PACE, mask = `${id}${index}`;
          const y = baseline(panel, 1 + index, 'line');
          if (reached > WIDTH + SOFT) return <Text key={index} row={text} x={MARGIN} y={y} />;
          if (reached <= 0) return null;
          return <g key={index}>
            <linearGradient id={`${mask}f`} gradientUnits="userSpaceOnUse" x1={reached - SOFT} x2={reached} y1="0" y2="0"><stop stopColor="#fff" /><stop offset="1" stopColor="#000" /></linearGradient>
            <mask id={mask} maskUnits="userSpaceOnUse" x="0" y="0" width={WIDTH} height={panel.height}><rect width={WIDTH} height={panel.height} fill={`url(#${mask}f)`} /></mask>
            <g mask={`url(#${mask})`}><Text row={text} x={MARGIN} y={y} /></g>
          </g>;
        })}
        {asking && panel.answers.map((answer, index) => {
          const top = row, height = answerHeight(answer), bright = index === chosen;
          row += height;
          const y = (part: number) => baseline(panel, top + part, 'text');
          return <g key={index} role="button" aria-label={answer.rows.flatMap((text) => text.runs).map((run) => run.text).join('')} className="talkChoice" onClick={(event) => { event.stopPropagation(); onChoose(index); }} onMouseEnter={() => setSelected(index)}>
            <rect x="0" y={y(0) - 10} width={WIDTH} height={height * 12} fill="transparent" />
            {bright && Array.from({ length: height }, (_, part) => <image key={part} href={new URL('../../assets/dialogue/mark.png', import.meta.url).href} x={MARK.x} y={y(part) - MARK.top} width={MARK.width} height={MARK.height} preserveAspectRatio="none" pointerEvents="none" />)}
            <Text row={plainRow(String(index + 1), 'gold', true, TEXT_SIZE, measure)} x={MARGIN} y={y(0)} ink={bright ? 'gold' : 'quiet'} />
            {answer.rows.map((text, part) => <Text key={part} row={text} x={MARGIN + ANSWER_INDENT} y={y(part)} ink={bright ? 'bright' : 'quiet'} />)}
            {answer.hint && <Text row={answer.hint} x={answer.hintBelow ? MARGIN + ANSWER_INDENT : right - answer.hint.width} y={y(height - 1)} size={HINT_SIZE} ink={bright ? 'gold' : 'quiet'} />}
          </g>;
        })}
      </svg>
    </div>
  );
}

function Text({ row, x, y, size = TEXT_SIZE, ink }: { row: Row; x: number; y: number; size?: number; ink?: Ink }) {
  return <text x={x} y={y} fontSize={size}>{row.runs.map((run, index) => <tspan key={index} fontFamily={`"${run.bold ? BOLD : MEDIUM}"`} fill={INKS[ink ?? run.ink]}>{run.text}</tspan>)}</text>;
}

/** Same as DialoguePanel.help(). */
function helpText(asking: boolean, timed: boolean, leavable: boolean, answers: number, german: boolean) {
  if (!asking && timed) return '';
  const keys = !asking ? german ? 'Klick: Weiter' : 'Click: Continue'
    : answers === 1 ? german ? 'Klick: Antworten' : 'Click: Answer'
      : `${german ? 'Mausrad oder ' : 'Scroll or '}1–${Math.min(KEYS, answers)}${german ? ', Klick' : ', click'}`;
  return leavable ? `${keys}  ·  ${german ? 'Schleichen: Verlassen' : 'Sneak: Leave'}` : keys;
}
