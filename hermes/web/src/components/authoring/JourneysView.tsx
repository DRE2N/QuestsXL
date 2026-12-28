import { useState } from 'react';
import { Alert, Button, NumberInput, Text } from '@mantine/core';
import { IconAlertTriangle, IconCircleCheck, IconInfoCircle, IconMinus } from '@tabler/icons-react';
import type { QxlDocument, Selection } from '../../api/types';
import { JOURNEY_NAMES, firstBroken, type Journey, type JourneyState, type Journeys } from '../../model/authoring';
import type { Names } from '../../model/describe';
import { RunTimeline } from '../simulation/SimulationView';
import { useDraft, useDraftAnswer, useKept } from './draft';
import './authoring.css';

const ICONS: Record<JourneyState, typeof IconMinus> = { KEPT: IconCircleCheck, BROKEN: IconAlertTriangle, NOTE: IconInfoCircle, SKIPPED: IconMinus };
const STATES: Record<JourneyState, string> = { KEPT: 'Works', BROKEN: 'Broken promise', NOTE: 'Worth knowing', SKIPPED: 'Does not apply' };

/** What the draft is like for all kinds of players. */
export function JourneysView({ doc, names, selection, onSelect }: { doc: QxlDocument; names: Names; selection: Selection; onSelect: (selection: Selection) => void }) {
  const { jump } = useDraft();
  const [players, setPlayers] = useKept('payout.players', 3);
  const [opened, setOpened] = useState('');
  const { result, error, pending } = useDraftAnswer<Journeys>('journeys', { players });
  if (error && !result) return <Alert color="red" role="alert">{error}</Alert>;
  if (!result) return <Text c="dimmed">Playing it as different players…</Text>;
  const first = firstBroken(result);
  const applying = result.journeys.filter(({ state }) => state !== 'SKIPPED'), skipped = result.journeys.filter(({ state }) => state === 'SKIPPED');
  const row = (journey: Journey) => {
    const Icon = ICONS[journey.state], open = opened === journey.id;
    return <li key={journey.id} className={`${journey.state.toLowerCase()} ${journey === first ? 'first' : ''}`}>
      <Icon size={18} role="img" aria-label={STATES[journey.state]} />
      <div>
        <b>{JOURNEY_NAMES[journey.id] ?? journey.id}</b><p>{journey.message}</p>
        {open && journey.run && <RunTimeline run={journey.run} doc={doc} names={names} selection={selection} onSelect={onSelect} />}
      </div>
      <span>
        {journey.path && <Button size="compact-xs" variant={journey.state === 'BROKEN' ? 'light' : 'subtle'} onClick={() => jump(journey.path)}>Go there</Button>}
        {journey.run && <Button size="compact-xs" variant="subtle" aria-expanded={open} onClick={() => setOpened(open ? '' : journey.id)}>{open ? 'Hide' : 'What happens'}</Button>}
      </span>
    </li>;
  };
  return (
    <section className="authoring" aria-busy={pending}>
      <div className="authoringTools">
        <NumberInput label="Players" size="xs" w={90} min={1} max={40} allowDecimal={false} value={players} onChange={(next) => typeof next === 'number' && setPlayers(next)} />
        <Text size="sm" c={first ? 'red' : 'dimmed'}>{first ? `First broken promise: ${JOURNEY_NAMES[first.id]}` : 'Everybody gets what the event promises.'}</Text>
      </div>
      {error && <Alert color="red" role="alert">{error}</Alert>}
      <ul className="journeys">{applying.map(row)}</ul>
      {skipped.length > 0 && <details><summary>Does not apply ({skipped.length})</summary><ul className="journeys">{skipped.map(row)}</ul></details>}
    </section>
  );
}

/** The first thing that is wrong for a player, checked again after every change. Shows nothing if there is nothing. */
export function BrokenPromise() {
  const { jump } = useDraft();
  const [players] = useKept('payout.players', 3);
  const { result } = useDraftAnswer<Journeys>('journeys', { players }, { delay: 1200 });
  const broken = firstBroken(result);
  if (!broken) return null;
  return <div className="brokenPromise" role="status"><IconAlertTriangle size={17} aria-hidden /><span><b>{JOURNEY_NAMES[broken.id]}:</b> {broken.message}</span>
    {broken.path && <Button size="compact-xs" variant="light" onClick={() => jump(broken.path)}>Go there</Button>}</div>;
}
