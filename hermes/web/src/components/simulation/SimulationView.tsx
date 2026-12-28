import { useMemo, useState } from 'react';
import { Alert, Button, Group, NumberInput, Switch, Text } from '@mantine/core';
import { IconAlertTriangle, IconCheck, IconCircleCheck, IconCircleX, IconClock, IconGraph, IconPlayerSkipForward, IconSkull } from '@tabler/icons-react';
import type { QxlDocument, QxlEntry, Selection } from '../../api/types';
import { describeEntry, type Names } from '../../model/describe';
import { walkEntries } from '../../model/qxlDocument';
import { clock, outcomeLabel, outcomeTone, runSections, scenarioLabel, type RunRow, type SimulatedRun } from '../../model/simulation';
import { stepAtPath, stepIds } from '../../model/steps';
import { DefenseList, SeedInput } from '../events/PlannedWaves';
import { PhraseView } from '../qxl/graph/StepList';
import { StepIcon } from '../qxl/graph/stepIcons';
import type { Simulation } from './useSimulation';
import './simulation.css';

export function SimulationView({ doc, names, result, error, scenario, players, seed, selection, onScenario, onPlayers, onSeed, onSelect, onShowGraph }: {
  doc: QxlDocument; names: Names; result?: Simulation; error?: string; scenario: string; players: number; seed?: number; selection: Selection;
  onScenario: (id: string) => void; onPlayers: (count: number) => void; onSeed: (seed?: number) => void; onSelect: (selection: Selection) => void; onShowGraph: () => void;
}) {
  const [everything, setEverything] = useState(false);
  const steps = useSteps(doc, names, selection, onSelect);
  if (error) return <Alert color="red" role="alert">{error}</Alert>;
  if (!result) return <Text c="dimmed">Playing it through…</Text>;
  const { report, defenses } = result;
  const run = report.runs.find((each) => each.scenario.id === scenario) ?? report.runs[0];
  const { select } = steps;
  const isEvent = doc.type === 'events';
  return (
    <div className="simulation">
      <Group justify="space-between" align="end">
        <Text size="sm" c="dimmed" maw={560}>Plays the draft through without the game. Simulated players get something done every three seconds, so real runs take longer.</Text>
        {isEvent && <NumberInput label="Players" size="xs" w={90} min={1} max={40} allowDecimal={false} value={players} onChange={(value) => { if (typeof value === 'number') onPlayers(value); }} />}
      </Group>
      <div className="scenarios" role="group" aria-label="Scenarios">
        {report.runs.map((each) => (
          <button key={each.scenario.id} type="button" className={`${outcomeTone(each)} ${each === run ? 'active' : ''}`} aria-pressed={each === run} onClick={() => onScenario(each.scenario.id)}>
            <OutcomeIcon run={each} />
            <span><b>{outcomeLabel(each)}</b><small>{scenarioLabel(each.scenario)}</small></span>
          </button>
        ))}
      </div>
      {report.findings.length > 0 && (
        <ul className="findings">
          {report.findings.map((finding) => (
            <li key={`${finding.path}${finding.message}`}>
              <button type="button" onClick={() => { onScenario(finding.scenario); select(finding.path); }}>
                <IconAlertTriangle size={16} aria-hidden />
                <span>{finding.message} {finding.hint}<small><StepName path={finding.path} steps={steps} /></small></span>
              </button>
            </li>
          ))}
        </ul>
      )}
      <Group justify="space-between">
        <Button size="compact-sm" variant="light" leftSection={<IconGraph size={15} />} onClick={onShowGraph}>Show on the graph</Button>
        <Switch size="sm" label="Every single step" checked={everything} onChange={(event) => setEverything(event.currentTarget.checked)} />
      </Group>
      <Timeline run={run} everything={everything} steps={steps} noun={isEvent ? 'event' : 'quest'} />
      {isEvent && <Participants run={run} />}
      {defenses.length > 0 && <section><h3>Waves</h3><SeedInput value={seed} onChange={onSeed} /><DefenseList defenses={defenses} /></section>}
      <PathList title="Never ran in any scenario" hint="Side branches, or steps that nothing leads to." paths={report.neverRan} steps={steps} />
      <PathList title="Taken as given" hint="These depend on the world or the player, so the simulation assumes they work out." paths={report.assumed} steps={steps} />
    </div>
  );
}

function useSteps(doc: QxlDocument, names: Names, selection: Selection, onSelect: (selection: Selection) => void): Steps {
  const entries = useMemo(() => {
    const byId = new Map<string, QxlEntry>();
    walkEntries(doc, (entry) => byId.set(entry.id, entry));
    return byId;
  }, [doc]);
  const known = useMemo(() => stepIds(doc), [doc]);
  const find = (path: string) => stepAtPath(path, known, doc.type);
  const select = (path: string) => {
    const id = find(path);
    if (id?.startsWith('stage:')) onSelect({ kind: 'stage', id: id.slice(6) });
    else if (id) onSelect({ kind: 'entry', id });
  };
  return { doc, names, entries, find, select, selected: selection.kind === 'entry' ? selection.id : undefined };
}

/** What happens in one run, for other views than the simulation. */
export function RunTimeline({ run, doc, names, selection, onSelect }: { run: SimulatedRun; doc: QxlDocument; names: Names; selection: Selection; onSelect: (selection: Selection) => void }) {
  return <div className="simulation"><Timeline run={run} everything={false} steps={useSteps(doc, names, selection, onSelect)} noun="event" /></div>;
}

type Steps = { doc: QxlDocument; names: Names; entries: Map<string, QxlEntry>; find: (path: string) => string | null; select: (path: string) => void; selected?: string };

function OutcomeIcon({ run }: { run: SimulatedRun }) {
  const Glyph = run.outcome === 'COMPLETED' ? IconCircleCheck : run.outcome === 'FAILED' ? IconCircleX : run.scenario.active ? IconAlertTriangle : IconClock;
  return <Glyph size={18} aria-hidden />;
}

function StepName({ path, steps }: { path: string; steps: Steps }) {
  const id = steps.find(path);
  const entry = id && steps.entries.get(id);
  if (entry) return <PhraseView phrase={describeEntry(entry, steps.names).title} />;
  if (id?.startsWith('stage:')) return <>Stage {id.slice(6)}</>;
  return path === 'timeoutSeconds' ? <>The time limit of the event</> : <>{path}</>;
}

function Timeline({ run, everything, steps, noun }: { run: SimulatedRun; everything: boolean; steps: Steps; noun: string }) {
  const sections = useMemo(() => runSections(run, everything), [run, everything]);
  if (run.outcome === 'NOT_STARTED') return <p>It does not start, because this is not met: <StepName path={run.endedBy} steps={steps} /></p>;
  return (
    <div className="timeline">
      {sections.map((section, index) => (
        <section key={index}>
          <h3>{section.stage != null ? `Stage ${section.stage}` : section.ended ? `The ${noun} ${run.outcome === 'FAILED' ? 'fails' : 'is completed'}` : 'Start'}<small>{clock(section.seconds)}</small></h3>
          {section.ended && run.endedBy && !run.endedBy.match(/^stages\.[^.]+$/) && <p>Ended by <StepName path={run.endedBy} steps={steps} /></p>}
          <ol>{section.rows.map((row, position) => <Row key={position} row={row} steps={steps} />)}</ol>
        </section>
      ))}
      {run.waiting.length > 0 && (
        <section>
          <h3>{run.scenario.active ? 'Nothing happens any more' : 'Waiting for the players'}</h3>
          <ol>{run.waiting.map((open) => (
            <li key={open.path}><button type="button" onClick={() => steps.select(open.path)}><span className="rowIcon"><IconClock size={16} aria-hidden /></span>
              <span className="rowText"><StepName path={open.path} steps={steps} /><small>{[open.goal > 0 && `${open.progress} of ${open.goal}`, run.scenario.active && open.reason].filter(Boolean).join(' · ')}</small></span></button></li>
          ))}</ol>
        </section>
      )}
    </div>
  );
}

function Row({ row, steps }: { row: RunRow; steps: Steps }) {
  const id = steps.find(row.path);
  const entry = id ? steps.entries.get(id) : undefined;
  const times = row.count > 1 ? `${row.count}×` : '';
  const until = row.until - row.seconds >= 1 ? ` – ${clock(row.until)}` : '';
  const time = <time>{clock(row.seconds)}{until}</time>;
  const [dead, killer] = row.kind === 'DEATH' ? row.detail.split(',') : [];
  const mob = dead && steps.names.mob(dead);
  if (row.kind === 'DEATH') return <li className="plain"><span className="rowIcon"><IconSkull size={16} aria-hidden /></span><span className="rowText">{row.count > 1 ? <><b>{row.count} × {mob}</b> die</> : <><b>{mob}</b> dies{killer && `, ${killer.trim()}`}</>}</span>{time}</li>;
  if (row.kind === 'REWARD') return <li className="plain"><span className="rowIcon"><IconCheck size={16} aria-hidden /></span><span className="rowText">{row.detail} gets the reward for <b>{row.path.replace('rewards.', '')}+</b></span>{time}</li>;
  const detail = row.kind === 'SKIPPED' ? <>Skipped, because this is not met: <StepName path={row.detail} steps={steps} /></>
    // Only a scaled spawn differs from what the step says.
    : row.kind === 'SPAWN' && entry?.type === 'spawn_mob' ? !['', 'none', 'health'].includes(String(entry.params.scale ?? '')) && `${row.detail.split(' ')[0]} for this many players`
      : row.kind === 'PROGRESS' && row.done ? '' : row.detail;
  return (
    <li className={`${row.kind.toLowerCase()} ${row.done ? 'done' : ''}`}>
      <button type="button" className={id && id === steps.selected ? 'selected' : ''} onClick={() => steps.select(row.path)}>
        <span className="rowIcon">{row.kind === 'ERROR' ? <IconAlertTriangle size={16} aria-hidden /> : row.kind === 'SKIPPED' ? <IconPlayerSkipForward size={16} aria-hidden /> : row.done ? <IconCheck size={16} aria-hidden /> : entry && <StepIcon category={entry.category} type={entry.type} />}</span>
        <span className="rowText"><StepName path={row.path} steps={steps} />{detail && <small>{detail}</small>}</span>
        {times && <span className="rowCount">{times}</span>}
        {time}
      </button>
    </li>
  );
}

function Participants({ run }: { run: SimulatedRun }) {
  return (
    <section>
      <h3>Participation</h3>
      <ul className="participants">
        {run.participants.map(({ name, participation, tiers }) => (
          <li key={name}><b>{participation}</b> {name}<small>{tiers.length > 0 ? `Rewards for ${tiers.map((tier) => `${tier}+`).join(', ')}` : 'No reward'}</small></li>
        ))}
      </ul>
    </section>
  );
}

function PathList({ title, hint, paths, steps }: { title: string; hint: string; paths: string[]; steps: Steps }) {
  if (paths.length === 0) return null;
  return (
    <details>
      <summary>{title} ({paths.length})</summary>
      <Text size="sm" c="dimmed">{hint}</Text>
      <ol>{paths.map((path) => <li key={path}><button type="button" onClick={() => steps.select(path)}><span className="rowText"><StepName path={path} steps={steps} /><small>{path.startsWith('stages.') ? `Stage ${path.split('.')[1]}` : ''}</small></span></button></li>)}</ol>
    </details>
  );
}
