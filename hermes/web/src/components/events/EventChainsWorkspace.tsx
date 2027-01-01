import { useEffect, useMemo, useState } from 'react';
import { Button, Select, TextInput } from '@mantine/core';
import { api } from '../../api/client';
import { asRecord } from '../../lib/values';
import type { DraftSummary } from '../../model/editBuffers';
import { humanize } from '../../model/labels';
import { Card, EditorFrame, EmptyNote, OtherFields, RemoveButton, useYamlForm, type EditorSection } from '../editor/EditorFrame';
import { AssetSelect, assetChoices, withCurrent, type Choice } from '../fields/AssetSelect';
import { ValueField } from '../fields/ValueField';
import type { WorkspaceProps } from '../workspaces';
import { CHAIN_ID, PAUSES, PAUSE_LABELS, RESET, chainProblems, durationText, orderedSteps, pauseOf, possibleTargets, problemList, startedBy, targetOf, withOtherEvent, withStep, withTarget, withoutStep, type ChainProblems, type Outcome, type Pause } from './eventChains';

const KNOWN = ['entry', 'steps', ...Object.keys(PAUSES)];
const PAUSE_HINTS: Record<Pause, string> = {
  transitionSeconds: 'How long players wait after one event before the next one starts. At most 5 minutes.',
  cooldownSeconds: 'How long it is quiet after the chain has ended, before its first event can start again. At most a day.',
  timeoutSeconds: 'An event that still runs after this time counts as lost. If nobody is there to start the next one, the chain ends. 30 seconds to 2 hours.'
};
const OUTCOMES: Array<{ outcome: Outcome; label: string }> = [{ outcome: 'success', label: 'After a victory' }, { outcome: 'failure', label: 'After a defeat' }];

/** Editor for eventChains.yml: events that follow each other. */
export function EventChainsWorkspace({ selectedPath, yaml, assets, disabled, onYamlChange }: WorkspaceProps) {
  const { data: chains, error, update } = useYamlForm(yaml, onYamlChange);
  const [added, setAdded] = useState('');
  const [first, setFirst] = useState('');
  const [drafts, setDrafts] = useState<string[]>([]);
  useEffect(() => {
    let active = true;
    // The list of events only has what is published.
    api<DraftSummary[]>('/api/drafts').then((all) => active && setDrafts(all.filter(({ type, isNew }) => type === 'events' && isNew).map(({ path }) => path.split('/').at(-1)!.replace(/\.ya?ml$/, '')))).catch(() => undefined);
    return () => { active = false; };
  }, []);
  const events = useMemo<Choice[]>(() => {
    const published = assetChoices(assets.events);
    return [...published, ...drafts.filter((id) => !published.some(({ value }) => value === id)).map((id) => ({ value: id, label: `${humanize(id)} (draft)` }))];
  }, [assets.events, drafts]);
  const known = useMemo(() => assets.events?.length ? new Set(events.map(({ value }) => value)) : null, [assets.events, events]);
  const used = new Set(Object.values(chains).flatMap((chain) => Object.keys(asRecord(asRecord(chain).steps))));
  const free = events.filter(({ value }) => !used.has(value));
  const taken = Object.hasOwn(chains, added);

  const sections: EditorSection[] = Object.keys(chains).map((id) => {
    const problems = chainProblems(id, chains, known);
    return {
      id, label: humanize(id), problems: problemList(problems),
      render: () => <ChainForm id={id} chain={asRecord(chains[id])} problems={problems} events={events} free={free} disabled={disabled}
        onChange={(next) => update('$patch', { [id]: next })} onRemove={() => update('$patch', { [id]: undefined })} />
    };
  });
  sections.push({
    id: '+', label: 'New chain', render: () => (
      <Card title="New chain" hint="A chain lets events follow each other. What comes next depends on whether the players win.">
        {Object.keys(chains).length === 0 && <EmptyNote>There are no chains yet.</EmptyNote>}
        <TextInput label="ID" description="Only the team sees it." placeholder="stolen_cargo" value={added} disabled={disabled} error={added && !CHAIN_ID.test(added) ? 'Letters, digits, _ and -' : taken ? 'Already exists' : undefined} onChange={(event) => setAdded(event.currentTarget.value)} />
        <AssetSelect label="First event" hint="It starts on its own, as it does without a chain. Events that are in a chain already are not in the list." choices={free} value={first} disabled={disabled} onChange={setFirst} />
        <Button w="fit-content" disabled={disabled || !CHAIN_ID.test(added) || taken || !first || used.has(first)}
          onClick={() => { update('$patch', { [added]: { entry: first, steps: { [first]: { success: RESET, failure: RESET } } } }); setAdded(''); setFirst(''); }}>Add chain</Button>
      </Card>
    )
  });
  return <EditorFrame title="Event chains" path={selectedPath} yaml={yaml} disabled={disabled} error={error} sections={sections} onYamlChange={onYamlChange} />;
}

function ChainForm({ id, chain, problems, events, free, disabled, onChange, onRemove }: {
  id: string; chain: Record<string, any>; problems: ChainProblems; events: Choice[]; /** The events that are in no chain. */ free: Choice[]; disabled: boolean;
  onChange: (chain: Record<string, unknown>) => void; onRemove: () => void;
}) {
  const steps = orderedSteps(chain);
  const nameOf = (event: string) => events.find(({ value }) => value === event)?.label ?? event;
  const pause = pauseOf(chain, 'transitionSeconds');
  const startOf = (event: string) => {
    if (event === chain.entry) return 'Starts on its own, like an event without a chain.';
    const before = startedBy(chain, event).map(({ event: other, outcome }) => `${nameOf(other)} is ${outcome === 'either' ? 'over' : outcome === 'success' ? 'won' : 'lost'}`);
    return before.length > 0 ? `Starts ${pause > 0 ? `${durationText(pause)} after` : 'as soon as'} ${before.join(', or ')}.` : 'Never starts.';
  };
  return <>
    <Card title={humanize(id)} hint="The events in their order. Each one starts only if the one before ended that way and players are near." action={<RemoveButton label="Remove chain" disabled={disabled} onClick={onRemove} />}>
      {steps.length > 0 && !steps.includes(String(chain.entry ?? '')) && <Select label="First event" description="The event that starts on its own." data={steps.map((event) => ({ value: event, label: nameOf(event) }))} value={null} disabled={disabled} onChange={(entry) => entry && onChange({ ...chain, entry })} />}
      {steps.map((event, index) => <div key={event} className="listBox">
        <div className="listRow">
          <AssetSelect label={`Event ${index + 1}`} hint={startOf(event)} error={problems.events[event]} opens="events" choices={[...events.filter(({ value }) => value === event), ...free]} value={event} disabled={disabled || events.length === 0}
            onChange={(other) => other && other !== event && !steps.includes(other) && onChange(withOtherEvent(chain, event, other))} />
          {steps.length > 1 && <RemoveButton label={`Remove ${nameOf(event)}`} disabled={disabled} onClick={() => onChange(withoutStep(chain, event))} />}
        </div>
        <div className="fieldRow">
          {OUTCOMES.map(({ outcome, label }) => {
            const target = targetOf(chain, event, outcome);
            const inChain = withCurrent([{ value: RESET, label: 'The chain ends' }, ...possibleTargets(chain, event).map((other) => ({ value: other, label: nameOf(other) }))], [target]);
            return <Select key={outcome} label={label} description="What comes next." error={problems.outcomes[event]?.[outcome]} searchable allowDeselect={false} limit={100} nothingFoundMessage="Nothing found" disabled={disabled} value={target || null}
              data={[{ group: 'This chain', items: inChain }, ...(free.length > 0 ? [{ group: 'Add to the chain', items: free.filter(({ value }) => value !== target) }] : [])]} onChange={(next) => next && onChange(withTarget(chain, event, outcome, next))} />;
          })}
        </div>
      </div>)}
      {!disabled && steps.includes(String(chain.entry ?? '')) && free.length > 0 && <AssetSelect key={steps.length} label="Add event" hint="Comes after the last victory. You can change that above." placeholder="Choose an event" choices={free} value="" disabled={disabled} onChange={(event) => event && onChange(withStep(chain, event))} />}
      {steps.length === 0 && free.length === 0 && <EmptyNote>Every event is in a chain already.</EmptyNote>}
      {steps.length === 0 && free.length > 0 && <AssetSelect label="First event" hint="The event that starts on its own." choices={free} value="" disabled={disabled} onChange={(event) => event && onChange({ ...chain, entry: event, steps: { [event]: { success: RESET, failure: RESET } } })} />}
    </Card>
    <Card title="Pauses">
      {(Object.keys(PAUSES) as Pause[]).map((field) => <ValueField key={field} kind="duration" label={PAUSE_LABELS[field]} description={PAUSE_HINTS[field]} error={problems.pauses[field]} value={pauseOf(chain, field)} disabled={disabled}
        onChange={(next) => { const changed: Record<string, unknown> = { ...chain, [field]: next == null ? undefined : Math.round(Number(next)) }; if (next == null) delete changed[field]; onChange(changed); }} />)}
    </Card>
    <OtherFields data={chain} known={KNOWN} disabled={disabled} onChange={(fields) => onChange(Object.fromEntries(Object.entries({ ...chain, ...fields }).filter(([, value]) => value !== undefined)))} />
  </>;
}
