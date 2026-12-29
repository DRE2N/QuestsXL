import { useEffect, useMemo, useRef, useState } from 'react';
import { Button, SegmentedControl } from '@mantine/core';
import { IconArrowBackUp, IconRefresh } from '@tabler/icons-react';
import type { DialogueDocument, DialogueSelection } from '../../model/dialogue';
import { playDialogue, type TalkLine } from '../../model/dialogueTalk';
import { describeEntry, textIn, withoutTags, type Names } from '../../model/describe';
import { PhraseView } from '../qxl/graph/StepList';
import { StepIcon } from '../qxl/graph/stepIcons';
import './talk.css';

type Language = 'en' | 'de';
/** A calm reader needs about a second for 15 characters. */
const READING_SPEED = 15;

/** Talks to the NPC without the game. */
export function DialogueTalk({ doc, names, selection, onSelect }: { doc: DialogueDocument; names: Names; selection: DialogueSelection; onSelect: (selection: DialogueSelection) => void }) {
  const [language, setLanguage] = useState<Language>('en');
  const [choices, setChoices] = useState<number[]>([]);
  const [refused, setRefused] = useState<ReadonlySet<string>>(new Set());
  const talk = useMemo(() => playDialogue(doc, choices, refused), [doc, choices, refused]);
  const end = useRef<HTMLDivElement>(null);
  useEffect(() => { if (choices.length > 0) end.current?.scrollIntoView({ block: 'nearest' }); }, [choices]);
  const sender = textIn(doc.sender, language) ?? textIn(doc.sender, 'en') ?? '';
  const question = talk.options.length > 0 ? [...talk.lines].reverse().find((line) => line.kind === 'line') : undefined;
  const first = Math.max(0, talk.options.findIndex((option) => option.default));
  const flip = (stage: string) => setRefused((current) => { const next = new Set(current); if (!next.delete(stage)) next.add(stage); return next; });

  return (
    <div className="talk">
      <header>
        <SegmentedControl size="xs" aria-label="Language" value={language} onChange={(next) => setLanguage(next as Language)} data={[{ value: 'en', label: 'English' }, { value: 'de', label: 'German' }]} />
        <span />
        <Button size="compact-sm" variant="subtle" leftSection={<IconArrowBackUp size={15} />} disabled={choices.length === 0} onClick={() => setChoices(choices.slice(0, -1))}>Undo answer</Button>
        <Button size="compact-sm" variant="subtle" leftSection={<IconRefresh size={15} />} disabled={choices.length === 0 && refused.size === 0} onClick={() => { setChoices([]); setRefused(new Set()); }}>Start over</Button>
      </header>
      <h3>{withoutTags(sender) || 'No name yet'}</h3>
      <ol>{talk.lines.filter((line) => line !== question).map((line, index) => <Line key={index} line={line} language={language} names={names} selection={selection} onSelect={onSelect} onFlip={flip} />)}</ol>
      {question && <section className="talkPanel" aria-label="In the game">
        <header><b>{withoutTags(sender) || 'No name yet'}</b><small>{language === 'de' ? 'Mausrad oder 1–' : 'Scroll or 1–'}{Math.min(4, talk.options.length)}</small></header>
        <p><Spoken text={question.text} language={language} /></p>
        {talk.options.map((option, index) => (
          <button key={index} type="button" className={index === first ? 'first' : ''} onClick={() => setChoices([...choices, index])}>
            <b>{index + 1}</b><span><Spoken text={option.text} language={language} /></span>
            {option.hint && <small>{withoutTags(textIn(option.hint, language) ?? textIn(option.hint, 'en') ?? '')}</small>}
          </button>
        ))}
      </section>}
      <div ref={end} />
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
