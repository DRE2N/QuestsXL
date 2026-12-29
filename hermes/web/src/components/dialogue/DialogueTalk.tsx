import { useMemo, useRef, useState } from 'react';
import { Button, SegmentedControl } from '@mantine/core';
import { IconArrowBackUp, IconRefresh } from '@tabler/icons-react';
import type { DialogueDocument, DialogueSelection } from '../../model/dialogue';
import { playDialogue, type TalkLine } from '../../model/dialogueTalk';
import { describeEntry, textIn, withoutTags, type Names } from '../../model/describe';
import { PhraseView } from '../qxl/graph/StepList';
import { StepIcon } from '../qxl/graph/stepIcons';
import { DialoguePanelView } from './DialoguePanelView';
import './talk.css';

type Language = 'en' | 'de';
/** A calm reader needs about a second for 15 characters. */
const READING_SPEED = 15;

/** Talks to the NPC without the game: the panel of the game, and below it what was said so far. */
export function DialogueTalk({ doc, names, selection, onSelect }: { doc: DialogueDocument; names: Names; selection: DialogueSelection; onSelect: (selection: DialogueSelection) => void }) {
  const [language, setLanguage] = useState<Language>('en');
  const [choices, setChoices] = useState<number[]>([]);
  /** How many lines the player went on from since the last answer. */
  const [said, setSaid] = useState(0);
  const [refused, setRefused] = useState<ReadonlySet<string>>(new Set());
  const talk = useMemo(() => playDialogue(doc, choices, refused), [doc, choices, refused]);
  const start = talk.lines.map((line) => line.kind).lastIndexOf('choice') + 1;
  const spoken = talk.lines.flatMap((line, index) => index >= start && line.kind === 'line' ? [{ ...line, at: index }] : []);
  const asks = talk.options.length > 0;
  const current = spoken[asks ? Math.min(said, spoken.length - 1) : said];
  const last = current && current === spoken.at(-1);
  const shown = !current ? talk.lines : talk.lines.slice(0, current.at + 1);
  const spokenIn = (text: unknown) => textIn(text, language)?.trim() ? textIn(text, language)! : textIn(text, language === 'en' ? 'de' : 'en') ?? '';
  const stage = current && doc.stages.find((candidate) => candidate.key === current.stage);
  const nearNpc = Boolean(doc.npcId) && doc.canStartFromNPC;
  /** Like in the game, only new lines appear letter by letter. */
  const read = useRef(new Set<string>());
  const text = current && stage ? spokenIn(stage.messages[current.index]?.text) : '';
  const go = (next: number[]) => { setChoices(next); setSaid(0); };
  const flip = (key: string) => { setSaid(0); setRefused((before) => { const next = new Set(before); if (!next.delete(key)) next.add(key); return next; }); };

  return (
    <div className="talk">
      <header>
        <SegmentedControl size="xs" aria-label="Language" value={language} onChange={(next) => setLanguage(next as Language)} data={[{ value: 'en', label: 'English' }, { value: 'de', label: 'German' }]} />
        <span />
        <Button size="compact-sm" variant="subtle" leftSection={<IconArrowBackUp size={15} />} disabled={choices.length === 0} onClick={() => go(choices.slice(0, -1))}>Undo answer</Button>
        <Button size="compact-sm" variant="subtle" leftSection={<IconRefresh size={15} />} disabled={choices.length === 0 && said === 0 && refused.size === 0} onClick={() => { go([]); setRefused(new Set()); read.current.clear(); }}>Start over</Button>
      </header>
      {current && stage && <DialoguePanelView key={`${choices.join()} ${current.at} ${language}`} line={current.index} known={read.current.has(text)} asks={Boolean(last && asks)} timed={!nearNpc} leavable={nearNpc} seconds={current.seconds} german={language === 'de'}
        content={{
          sender: withoutTags(spokenIn(doc.sender)), lines: stage.messages.map((message) => spokenIn(message.text)),
          answers: stage.autoNext ? [] : stage.options.map((option) => ({ text: spokenIn(option.text), hint: spokenIn(option.hint) })),
          first: Math.max(0, stage.options.findIndex((option) => option.default))
        }}
        onNext={() => { read.current.add(text); setSaid((before) => before + 1); }} onChoose={(index) => { read.current.add(text); go([...choices, index]); }} />}
      <ol>{shown.map((line, index) => <Line key={index} line={line} language={language} names={names} selection={selection} onSelect={onSelect} onFlip={flip} />)}</ol>
    </div>
  );
}

function Line({ line, language, names, selection, onSelect, onFlip }: { line: TalkLine; language: Language; names: Names; selection: DialogueSelection; onSelect: (selection: DialogueSelection) => void; onFlip: (stage: string) => void }) {
  if (line.kind === 'end') return <li className="talkNote">{line.cancelled ? 'The dialogue is cancelled here.' : 'The dialogue ends.'}</li>;
  if (line.kind === 'action') return <li className="talkNote"><StepIcon category="action" type={line.entry.type} /><span><PhraseView phrase={describeEntry(line.entry, names).title} /></span></li>;
  if (line.kind === 'conditions') {
    return <li className="talkNote"><span>{line.met ? 'Taken as met: ' : 'Not met: '}{line.entries.map((entry, index) => <span key={entry.id}>{index > 0 && ', '}<PhraseView phrase={describeEntry(entry, names).title} /></span>)}</span>
      <button type="button" className="talkFlip" onClick={() => onFlip(line.stage)}>{line.met ? 'What if not?' : 'What if it is?'}</button></li>;
  }
  const selected = 'stageKey' in selection && selection.stageKey === line.stage && 'index' in selection && selection.index === line.index && (selection.kind === 'message') === (line.kind === 'line');
  if (line.kind === 'choice') return <li className="talkAnswer"><button type="button" className={selected ? 'selected' : ''} onClick={() => onSelect({ kind: 'option', stageKey: line.stage, index: line.index })}><Spoken text={line.option.text} language={language} /></button></li>;
  const length = withoutTags(textIn(line.text, language) ?? '').length;
  const rushed = line.seconds != null && line.seconds < length / READING_SPEED / 2;
  return <li className="talkLine">
    <button type="button" className={selected ? 'selected' : ''} onClick={() => onSelect({ kind: 'message', stageKey: line.stage, index: line.index })}><Spoken text={line.text} language={language} /></button>
    {line.seconds != null && <small className={rushed ? 'rushed' : ''}>{line.seconds} s{rushed && ', too short to read'}</small>}
  </li>;
}

function Spoken({ text, language }: { text: string; language: Language }) {
  const translated = textIn(text, language);
  if (translated?.trim()) return <>{withoutTags(translated)}</>;
  return <><em>Not translated: </em>{withoutTags(textIn(text, language === 'en' ? 'de' : 'en') ?? '')}</>;
}
