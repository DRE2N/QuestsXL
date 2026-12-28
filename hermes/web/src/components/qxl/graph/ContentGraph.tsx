import { useEffect, useMemo, useState, type ReactNode } from 'react';
import { Button, Group, Text } from '@mantine/core';
import { IconArrowBigRightLines, IconCircleCheck, IconCircleX, IconFlag, IconPlus } from '@tabler/icons-react';
import type { AssetCatalog, Catalog, EntryCategory, QxlDocument, QxlEntry, QxlInteraction, QxlStage, Selection } from '../../../api/types';
import { addInteraction, addRewardSlot, addStage, rootSlotsForInspector, walkEntries } from '../../../model/qxlDocument';
import { createNames, duration, place, plainText, stageOutcomes, type Outcome } from '../../../model/describe';
import { humanize, slotLabel } from '../../../model/labels';
import { clock, type StepMark } from '../../../model/simulation';
import { GraphProvider, targetFor, useGraph, type Graph, type Issue, type MutateDoc } from './GraphContext';
import { addLabel, IssueMark, StepSections, type Section } from './StepList';

export function ContentGraph({ doc, contentId, catalog, assets, selection, disabled, issues, marks, onSelect, onMutate }: {
  doc: QxlDocument; contentId: string; catalog: Catalog; assets: AssetCatalog; selection: Selection; disabled: boolean;
  issues: Map<string, Issue[]>; marks?: Map<string, StepMark>; onSelect: (selection: Selection) => void; onMutate: MutateDoc;
}) {
  const names = useMemo(() => createNames(assets, contentId), [assets, contentId]);
  const [collapsed, setCollapsed] = useState<ReadonlySet<string>>(new Set());
  const [dragged, setDragged] = useState<Graph['dragged']>(null);
  const nested = useMemo(() => {
    const ids: string[] = [];
    walkEntries(doc, (entry) => { if (Object.values(entry.slots).some((entries) => entries.length > 0)) ids.push(entry.id); });
    return ids;
  }, [doc]);
  useEffect(() => {
    // A step selected from outside, for example from a problem, may be folded away or far down.
    if (selection.kind === 'root') return;
    const { id } = selection;
    if (selection.kind === 'entry') setCollapsed((current) => {
      const open = Array.from(current).filter((closed) => !id.startsWith(`${closed}.`));
      return open.length === current.size ? current : new Set(open);
    });
    const selector = selection.kind === 'entry' ? `[data-step="${CSS.escape(id)}"]` : `[data-stage="${CSS.escape(id)}"]`;
    const frame = requestAnimationFrame(() => {
      const element = document.querySelector(selector);
      const box = element?.getBoundingClientRect();
      if (box && (box.bottom < 120 || box.top > window.innerHeight - 60)) element!.scrollIntoView({ block: 'center' });
    });
    return () => cancelAnimationFrame(frame);
  }, [selection]);
  const graph: Graph = {
    doc, docType: doc.type, catalog, names, selection, disabled, issues, marks, collapsed, dragged, templates: true, onSelect, onMutate, onDrag: setDragged,
    onToggle: (id) => setCollapsed((current) => { const next = new Set(current); if (!next.delete(id)) next.add(id); return next; })
  };
  const staged = doc.type === 'events' || doc.type === 'quests';
  const allClosed = nested.length > 0 && nested.every((id) => collapsed.has(id));
  return (
    <GraphProvider value={graph}>
      <div className="graph">
        {nested.length > 0 && <Button className="graphFold" size="compact-xs" variant="subtle" color="gray" onClick={() => setCollapsed(new Set(allClosed ? [] : nested))}>{allClosed ? 'Show nested steps' : 'Hide nested steps'}</Button>}
        {staged ? <StagedGraph /> : doc.type === 'interactions' ? <Interactions /> : <Lists />}
      </div>
    </GraphProvider>
  );
}

function rootSection(doc: QxlDocument, name: string, category: EntryCategory, label = slotLabel(name)): Section {
  return { target: targetFor('root', undefined, name, category), label, entries: doc.rootSlots[name] ?? [], adds: addLabel(category) };
}

function StagedGraph() {
  const { doc, disabled, onMutate } = useGraph();
  const isEvent = doc.type === 'events';
  return (
    <>
      <StartCard />
      {doc.stages.map((stage) => <StageCard key={stage.id} stage={stage} />)}
      {doc.stages.length === 0 && <><Connector /><Text c="dimmed" size="sm">{doc.incident ? 'An incident needs at least one stage.' : isEvent ? 'An event needs at least one stage.' : 'A quest needs at least one stage.'}</Text></>}
      <Connector>{!disabled && <Button size="compact-xs" variant="light" leftSection={<IconPlus size={13} />} onClick={() => onMutate(addStage)}>Stage</Button>}</Connector>
      <div className="graphEnds">
        <EndCard success />
        {isEvent && <EndCard success={false} />}
      </div>
      {isEvent && <Rewards />}
    </>
  );
}

function Connector({ children }: { children?: ReactNode }) {
  return <div className="graphConnector">{children}</div>;
}

function StartCard() {
  const { doc, selection, onSelect } = useGraph();
  const isEvent = doc.type === 'events';
  const sections = isEvent
    ? [rootSection(doc, 'startConditions', 'condition'), rootSection(doc, 'onStart', 'action'), rootSection(doc, 'onUpdate', 'action')]
    : [rootSection(doc, 'conditions', 'condition', 'Can start if'), rootSection(doc, 'onStart', 'action')];
  const { startLocation, range, cooldown, autoStart, description } = doc.metadata;
  const recipe = doc.incident?.recipe;
  const facts = recipe ? [
    `${duration(recipe.durationSeconds ?? 300)} time`,
    `${range ?? 32} blocks around the center`,
    `places: ${Object.keys(recipe.slots ?? {}).map((name) => humanize(name)).join(', ') || 'none'}`
  ].join(' · ') : isEvent ? [
    place(startLocation) ? `At ${place(startLocation)}` : 'No location yet',
    range != null && `${range} blocks around it`,
    cooldown != null && `again after ${duration(cooldown)}`,
    String(autoStart) === 'false' && 'does not start by itself'
  ].filter(Boolean).join(' · ') : plainText(description);
  return (
    <article className={`graphCard clickable ${selection.kind === 'root' ? 'selected' : ''}`} onClick={() => onSelect({ kind: 'root' })}>
      <header><IconFlag size={18} /><h3>{plainText(doc.metadata.displayName) || (isEvent ? 'Event' : 'Quest')}</h3></header>
      {facts && <p>{facts}</p>}
      <StepSections sections={sections} />
    </article>
  );
}

function StageCard({ stage }: { stage: QxlStage }) {
  const { doc, names, selection, issues, marks, onSelect } = useGraph();
  const mark = marks?.get(`stage:${stage.id}`);
  const selected = selection.kind === 'stage' && selection.id === stage.id;
  const outcomes = stageOutcomes(doc, stage.id, names);
  const section = (slot: keyof QxlStage & string, category: EntryCategory): Section => ({
    target: targetFor('stage', stage.id, slot, category), label: slotLabel(slot), entries: stage[slot] as QxlEntry[], adds: addLabel(category)
  });
  const intro = plainText(stage.extras.startMessage) || plainText(stage.extras.description);
  return (
    <>
      <Connector />
        <article data-stage={stage.id} className={`graphCard clickable ${selected ? 'selected' : ''} ${marks && !mark ? 'untouched' : ''}`} onClick={() => onSelect({ kind: 'stage', id: stage.id })}>
          <header><h3>Stage {stage.id}</h3><IssueMark issues={issues.get(`stage:${stage.id}`)} />{marks && <span className="stageMark">{mark ? `reached after ${clock(mark.seconds)}` : 'not reached'}</span>}</header>
          {intro && <p>“{intro}”</p>}
          {outcomes.length > 0 && <ul className="graphOutcomes">{outcomes.map((outcome) => <OutcomeItem key={outcome.entryId} outcome={outcome} />)}</ul>}
          <StepSections sections={[section('conditions', 'condition'), section('onStart', 'action'), section('objectives', 'objective'), section('onFinish', 'action')]} />
        </article>
    </>
  );
}

function OutcomeItem({ outcome }: { outcome: Outcome }) {
  const { onSelect } = useGraph();
  const Glyph = outcome.kind === 'fail' ? IconCircleX : outcome.kind === 'finish' ? IconCircleCheck : IconArrowBigRightLines;
  return (
    <li className={outcome.kind}>
      <button type="button" onClick={(event) => {
        event.stopPropagation();
        onSelect({ kind: 'entry', id: outcome.entryId });
        if (outcome.kind === 'jump') document.querySelector(`[data-stage="${CSS.escape(outcome.stage!)}"]`)?.scrollIntoView({ behavior: 'smooth', block: 'center' });
      }}>
        <Glyph size={16} aria-hidden />
        <span><b>{outcome.kind === 'fail' ? 'Fails' : outcome.kind === 'finish' ? 'Ends early' : `Stage ${outcome.stage}`}</b>{outcome.when && ` when ${outcome.when}`}</span>
      </button>
    </li>
  );
}

function EndCard({ success }: { success: boolean }) {
  const { doc } = useGraph();
  const noun = doc.incident ? 'Incident' : doc.type === 'events' ? 'Event' : 'Quest';
  return (
    <article className={`graphCard ${success ? 'success' : 'failure'}`}>
      <header>{success ? <IconCircleCheck size={18} /> : <IconCircleX size={18} />}<h3>{noun} {success ? 'completed' : 'failed'}</h3></header>
      <StepSections sections={[rootSection(doc, success ? 'onFinish' : 'onFail', 'action', 'Steps')]} />
    </article>
  );
}

function Rewards() {
  const { doc, disabled, onMutate, onSelect } = useGraph();
  const tiers = [...doc.rewards].sort((left, right) => Number(left.threshold) - Number(right.threshold));
  const all = String(doc.metadata.giveAllRewards ?? true) !== 'false';
  return (
    <section className="graphRewards">
      <Group gap="sm" align="baseline">
        <h3>Rewards</h3>
        {tiers.length > 0 && <Text size="sm" c="dimmed">{all ? 'Players get every tier they reach.' : 'Players get only the highest tier they reach.'}</Text>}
        {!disabled && <Button size="compact-xs" variant="light" leftSection={<IconPlus size={13} />} onClick={() => onMutate(addRewardSlot)}>Tier</Button>}
      </Group>
      <div className="rewardTiers">
        {tiers.map((tier) => (
          <article key={tier.threshold} className="graphCard clickable" onClick={() => onSelect({ kind: 'root' })}>
            <header><h3>{tier.threshold}+</h3><Text size="sm" c="dimmed">participation</Text></header>
            <StepSections sections={[{ target: targetFor('reward', tier.threshold, 'actions', 'action'), label: 'Gives', entries: tier.actions, adds: 'Add a reward' }]} />
          </article>
        ))}
      </div>
    </section>
  );
}

function Interactions() {
  const { doc, disabled, onMutate } = useGraph();
  return (
    <>
      {doc.interactions.map((interaction) => <InteractionCard key={interaction.id} interaction={interaction} />)}
      {doc.interactions.length === 0 && <Text c="dimmed">No interactions yet.</Text>}
      {!disabled && <Button size="compact-sm" variant="light" leftSection={<IconPlus size={14} />} onClick={() => onMutate(addInteraction)}>Interaction</Button>}
    </>
  );
}

function InteractionCard({ interaction }: { interaction: QxlInteraction }) {
  const { selection, onSelect } = useGraph();
  const { radius, repeatable } = interaction.params;
  return (
    <article className={`graphCard clickable ${selection.kind === 'interaction' && selection.id === interaction.id ? 'selected' : ''}`} onClick={() => onSelect({ kind: 'interaction', id: interaction.id })}>
      <header><h3>{humanize(interaction.id)}</h3></header>
      <p>Within {String(radius ?? 32)} blocks of {place(interaction.params) || '?'} · {String(repeatable) === 'false' ? 'once per player' : 'any number of times'}</p>
      <StepSections sections={[{ target: targetFor('interaction', interaction.id, 'objectives', 'objective'), label: slotLabel('objectives'), entries: interaction.objectives, adds: addLabel('objective') }]} />
    </article>
  );
}

/** Macros, periodic quests and global objectives are named lists of steps without an order between them. */
function Lists() {
  const { doc, selection, onSelect } = useGraph();
  const sections = rootSlotsForInspector(doc).map((slot) => rootSection(doc, slot.name, slot.category, doc.type === 'macros' ? slot.name : humanize(slot.name)));
  return (
    <article className={`graphCard clickable ${selection.kind === 'root' ? 'selected' : ''}`} onClick={() => onSelect({ kind: 'root' })}>
      <header><h3>{plainText(doc.metadata.displayName) || 'Content'}</h3></header>
      <StepSections sections={sections} />
    </article>
  );
}
