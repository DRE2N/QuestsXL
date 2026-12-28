import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { Button, Loader, Progress } from '@mantine/core';
import { IconPlayerStop } from '@tabler/icons-react';
import { api } from '../../api/client';
import type { QxlDocument, Selection } from '../../api/types';
import { describeEntry, phraseText, type Names } from '../../model/describe';
import { findEntry } from '../../model/qxlDocument';
import { clock } from '../../model/simulation';
import { stepAtPath, stepIds } from '../../model/steps';
import { DefenseTimeline } from './DefenseTimeline';
import type { EventRun } from './eventAuthoringTypes';
import './liveRun.css';

const RESULTS: Record<string, string> = { COMPLETED: 'Completed', NOT_STARTED: 'Not running', DISABLED: 'Turned off' };

/** What the event does on the server at this moment. */
export function LiveRun({ eventId, doc, names, note, actions, onStop, onEnded, onSelect }: {
  eventId: string; doc: QxlDocument; names: Names; note?: string; /** Buttons for a run that is over. */ actions?: (run: EventRun) => ReactNode;
  onStop: () => Promise<void>; /** Called once when the run is over. */ onEnded?: () => void; onSelect: (selection: Selection) => void;
}) {
  const [run, setRun] = useState<EventRun>();
  const [error, setError] = useState('');
  const [stopping, setStopping] = useState(false);

  useEffect(() => {
    let gone = false, waiting = false;
    const refresh = async () => {
      if (waiting || document.visibilityState !== 'visible') return;
      waiting = true;
      try {
        const snapshot = await api<EventRun>(`/api/events/run?id=${encodeURIComponent(eventId)}`);
        if (!gone) { setRun(snapshot); setError(''); }
      } catch (exception) {
        if (!gone) setError(exception instanceof Error ? exception.message : String(exception));
      } finally {
        waiting = false;
      }
    };
    void refresh();
    const timer = window.setInterval(() => void refresh(), 1500);
    return () => { gone = true; window.clearInterval(timer); };
  }, [eventId]);

  const reported = useRef(false);
  useEffect(() => {
    if (!run || run.state === 'ACTIVE' || !run.startedAt || reported.current) return;
    reported.current = true;
    onEnded?.();
  }, [run]);

  const known = useMemo(() => stepIds(doc), [doc]);
  if (error && !run) return <div className="liveRun"><p>{error}</p></div>;
  if (!run) return <Loader size="sm" />;

  const active = run.state === 'ACTIVE';
  const goal = (path: string) => {
    const id = stepAtPath(path, known, doc.type);
    const entry = id?.startsWith('entry:') ? findEntry(doc, id)?.entry : undefined;
    return { id: entry?.id, label: entry ? phraseText(describeEntry(entry, names).title) : path };
  };
  const started = run.startedAt || run.entries[0]?.at || 0;
  const last = run.entries.at(-1)?.at ?? started;
  const outcome = run.entries.filter((entry) => entry.kind === 'outcome').at(-1)?.detail;
  const title = active ? `${run.playtest ? 'Test' : 'Event'} running · stage ${run.stage ?? '–'}`
    : started ? `Last run: ${outcome ? outcome.toLowerCase() : 'ended'} after ${clock((last - started) / 1000)}` : RESULTS[run.state] ?? run.state;

  return (
    <div className="liveRun">
      <header>
        <span className={active ? 'liveDot on' : 'liveDot'} aria-hidden />
        <h3>{title}</h3>
        {active && <time>{clock((Date.now() - started) / 1000)}</time>}
        {active && run.playtest
          ? <Button size="xs" color="red" variant="light" leftSection={<IconPlayerStop size={15} />} loading={stopping} onClick={() => { setStopping(true); void onStop().finally(() => setStopping(false)); }}>Stop test</Button>
          : !active && actions?.(run)}
      </header>
      {error && <p className="liveNote">The server does not answer: {error}</p>}
      {note && active && <p className="liveNote">{note}</p>}
      <p>{[
        active && run.playtest ? 'Nobody gets rewards' : '',
        `${run.nearbyPlayers} ${run.nearbyPlayers === 1 ? 'player' : 'players'} in range`,
        active || run.ownedMobs > 0 ? `${run.ownedMobs} ${run.ownedMobs === 1 ? 'mob' : 'mobs'} of the event` : '',
        !active && run.cooldownSeconds > 0 ? `starts again in ${clock(run.cooldownSeconds)} at the earliest` : ''
      ].filter(Boolean).join(' · ')}</p>

      {run.objectives.length > 0 && <section>
        <h4>Goals</h4>
        {run.objectives.map((objective) => {
          const { id, label } = goal(objective.objective);
          return <button key={objective.objective} type="button" className="liveGoal" onClick={() => id && onSelect({ kind: 'entry', id })}>
            <span>{label}</span><b>{objective.complete ? 'Done' : `${objective.progress} of ${objective.goal}`}</b>
            <Progress size="sm" color={objective.complete ? 'teal' : 'gold'} value={objective.complete ? 100 : objective.goal > 0 ? objective.progress / objective.goal * 100 : 0} aria-label={label} />
          </button>;
        })}
      </section>}
      {run.defense && <section>
        <h4>Defense</h4>
        <p>{run.defense.wavesSpawned} of {run.defense.plan.waves.length} waves · {run.defense.attackersDefeated} of {run.defense.plan.killGoal} attackers defeated · {run.defense.defendersLost} defenders lost{active ? ` · ${clock(run.defense.secondsLeft)} left` : ''}</p>
        <DefenseTimeline plan={run.defense.plan} />
      </section>}
      {run.credit.length > 0 && <section>
        <h4>Participation</h4>
        <p>{[...run.credit].sort((left, right) => right.points - left.points).map((entry) => `${entry.player} ${entry.points}`).join(' · ')}</p>
      </section>}
      {run.entries.length > 0 && <section>
        <h4>What happened</h4>
        <ol>{[...run.entries].reverse().map((entry, index) => <li key={`${entry.at}-${index}`} className={entry.kind}>
          <time>{clock(Math.max(0, entry.at - started) / 1000)}</time><span>{entry.detail}</span>
        </li>)}</ol>
      </section>}
    </div>
  );
}
