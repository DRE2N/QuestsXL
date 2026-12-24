import { useState, type DragEvent } from 'react';
import { Tooltip } from '@mantine/core';
import { IconAlertTriangle, IconChevronDown, IconChevronRight, IconPlus } from '@tabler/icons-react';
import type { EntryCategory, QxlEntry } from '../../../api/types';
import { moveEntryTo, slotNamesFor, type AddTarget } from '../../../model/qxlDocument';
import { describeEntry, isWatcher, phraseText, type Phrase } from '../../../model/describe';
import { componentLabel, slotLabel } from '../../../model/labels';
import { clock, type StepMark } from '../../../model/simulation';
import { AddStepMenu } from './AddStepMenu';
import { targetFor, useGraph, type Issue } from './GraphContext';
import { StepIcon } from './stepIcons';

const SLOT_ORDER = ['conditions', 'actions', 'onProgress', 'onComplete', 'onExpire', 'onSuccess', 'runAfter', 'onFail', 'onConditionFail'];

export type Section = { target: AddTarget; label: string; entries: QxlEntry[]; adds: string };

/** The filled lists of an owner, followed by buttons for the ones that are still empty. */
export function StepSections({ sections, offerEmpty = true }: { sections: Section[]; offerEmpty?: boolean }) {
  const { disabled, dragged } = useGraph();
  const empty = sections.filter((section) => section.entries.length === 0);
  return (
    <>
      {sections.filter((section) => section.entries.length > 0).map((section) => <StepList key={section.target.id} {...section} />)}
      {offerEmpty && !disabled && empty.length > 0 && (
        <div className="emptySlots">
          {empty.map((section) => <EmptySlot key={section.target.id} section={section} receives={dragged?.category === section.target.category} />)}
        </div>
      )}
    </>
  );
}

function EmptySlot({ section, receives }: { section: Section; receives: boolean }) {
  const drop = useDropTarget(section.target, null);
  return (
    <span {...drop.handlers} className={`${receives ? 'receives' : ''} ${drop.over ? 'dropInside' : ''}`}>
      <AddStepMenu target={section.target} label={section.adds}><IconPlus size={12} />{section.label || section.adds}</AddStepMenu>
    </span>
  );
}

export function StepList({ target, label, entries, adds }: Section) {
  const end = useDropTarget(target, null);
  return (
    <section className={`stepList ${target.category}`}>
      <header>
        <span>{label}</span>
        <AddStepMenu target={target} label={adds} className="addStep iconOnly"><IconPlus size={14} /></AddStepMenu>
      </header>
      <ol {...end.handlers} className={end.over ? 'dropAtEnd' : ''}>
        {entries.map((entry) => <Step key={entry.id} entry={entry} target={target} />)}
      </ol>
    </section>
  );
}

function Step({ entry, target }: { entry: QxlEntry; target: AddTarget }) {
  const graph = useGraph();
  const { catalog, names, selection, disabled, issues, marks, collapsed, dragged, onSelect, onToggle, onDrag } = graph;
  const drop = useDropTarget(target, entry.id);
  const selected = selection.kind === 'entry' && selection.id === entry.id;
  const text = describeEntry(entry, names);
  const sections = slotNamesFor(entry, catalog)
    .map((slot): Section => ({
      target: targetFor('entry', entry.id, slot.name, slot.category),
      label: entry.type === 'inverted' && slot.name === 'conditions' ? 'Conditions' : slotLabel(slot.name, entry.category),
      entries: entry.slots[slot.name] ?? [],
      adds: addLabel(slot.category)
    }))
    .sort((left, right) => order(left.target.slot) - order(right.target.slot));
  const mark = marks?.get(entry.id);
  const untouched = marks != null && entry.category !== 'condition' && !mark?.count;
  const nested = sections.reduce((count, section) => count + section.entries.length, 0);
  const closed = nested > 0 && collapsed.has(entry.id);
  return (
    <li {...drop.handlers} className={`step ${drop.over ? 'dropBefore' : ''} ${dragged?.id === entry.id ? 'dragged' : ''}`}>
      <div className={`stepRow ${entry.category} ${selected ? 'selected' : ''} ${isWatcher(entry) ? 'watcher' : ''} ${untouched ? 'untouched' : ''}`} data-step={entry.id} draggable={!disabled}
        onDragStart={(event) => { event.stopPropagation(); event.dataTransfer.effectAllowed = 'move'; event.dataTransfer.setData('text/plain', phraseText(text.title)); onDrag({ id: entry.id, category: entry.category }); }}
        onDragEnd={() => onDrag(null)}
        onClick={(event) => { event.stopPropagation(); onSelect({ kind: 'entry', id: entry.id }); }}>
        <StepIcon category={entry.category} type={entry.type} />
        <button type="button" className="stepText" title={componentLabel(entry.category, entry.type)}>
          <PhraseView phrase={text.title} />
          {text.detail && <small>{text.detail}</small>}
        </button>
        {mark && <RunMark mark={mark} />}
        <IssueMark issues={issues.get(entry.id)} />
        {nested > 0 && <button type="button" className="stepToggle" aria-expanded={!closed} aria-label={closed ? `Show ${nested} nested steps` : 'Hide nested steps'} onClick={(event) => { event.stopPropagation(); onToggle(entry.id); }}>
          {closed && <span>{nested}</span>}{closed ? <IconChevronRight size={16} /> : <IconChevronDown size={16} />}
        </button>}
      </div>
      {!closed && (nested > 0 || selected) && <div className="nestedSteps"><StepSections sections={sections} offerEmpty={selected} /></div>}
    </li>
  );
}

function RunMark({ mark: { count, seconds, skipped } }: { mark: StepMark }) {
  const text = count === 0 ? 'skipped' : count === 1 ? clock(seconds) : `${count}×`;
  const label = count === 0 ? `Skipped ${skipped === 1 ? 'once' : `${skipped} times`}, because a condition was not met.`
    : `Ran ${count === 1 ? 'once' : `${count} times`}, first after ${clock(seconds)}.${skipped ? ` Skipped ${skipped} times.` : ''}`;
  return <Tooltip label={label} withArrow><span className="runMark">{text}</span></Tooltip>;
}

export function PhraseView({ phrase }: { phrase: Phrase }) {
  return <span>{phrase.map((part, index) => typeof part === 'string' ? part : <b key={index}>{part.strong}</b>)}</span>;
}

export function IssueMark({ issues }: { issues?: Issue[] }) {
  if (!issues?.length) return null;
  const severity = issues.some((issue) => issue.severity === 'error') ? 'error' : 'warning';
  return (
    <Tooltip multiline maw={380} withArrow label={issues.map((issue) => <div key={issue.message}>{issue.message}</div>)}>
      <span className={`issueMark ${severity}`} role="img" aria-label={issues.map((issue) => issue.message).join(' ')}><IconAlertTriangle size={16} /></span>
    </Tooltip>
  );
}

export function addLabel(category: EntryCategory) {
  return category === 'action' ? 'Add a step' : category === 'objective' ? 'Add a goal' : 'Add a condition';
}

function order(slot = '') {
  const index = SLOT_ORDER.indexOf(slot);
  return index < 0 ? SLOT_ORDER.length : index;
}

/** Lets a dragged step be dropped in front of an entry, or at the end of the list without one. */
function useDropTarget(target: AddTarget, beforeId: string | null) {
  const { dragged, onMutate, onDrag } = useGraph();
  const [over, setOver] = useState(false);
  const accepts = Boolean(dragged) && dragged!.category === target.category && dragged!.id !== beforeId
    && target.ownerId !== dragged!.id && !target.ownerId?.startsWith(`${dragged!.id}.`);
  const handlers = {
    onDragOver: (event: DragEvent) => {
      if (!accepts) return;
      event.preventDefault();
      event.stopPropagation();
      setOver(true);
    },
    onDragLeave: () => setOver(false),
    onDrop: (event: DragEvent) => {
      setOver(false);
      if (!accepts) return;
      event.preventDefault();
      event.stopPropagation();
      onMutate((draft) => moveEntryTo(draft, dragged!.id, target, beforeId) ?? undefined);
      onDrag(null);
    }
  };
  return { over: over && accepts, handlers };
}
