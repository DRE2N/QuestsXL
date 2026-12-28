import { IconPlayerPlay } from '@tabler/icons-react';
import { InsightsSummary } from '../insights/InsightsLink';
import { useEffect, useMemo, useState } from 'react';
import { Badge, Box, Button, Group, Modal, Paper, ScrollArea, Tabs, Text, Title } from '@mantine/core';
import { api } from '../../api/client';
import type { ContentItem, QxlDocument, Selection } from '../../api/types';
import type { CheckMessage } from '../checks/CheckMessageCard';
import { DaedalusModelsWorkspace } from '../daedalus/DaedalusModelsWorkspace';
import { LiveRun } from '../events/LiveRun';
import { JOIN_FIRST, useInGame } from '../ingame/InGame';
import { MapView } from '../map/MapView';
import { IncidentsWorkspace } from '../incidents/IncidentsWorkspace';
import { RawYamlEditor } from '../fields/RawYamlEditor';
import { createNames } from '../../model/describe';
import { outcomeLabel, runMarks, scenarioLabel } from '../../model/simulation';
import { stepIds } from '../../model/steps';
import { SimulationView } from '../simulation/SimulationView';
import { useSimulation } from '../simulation/useSimulation';
import { GRAPH_TYPES, RawWorkspace, WORKSPACES, type WorkspaceProps } from '../workspaces';
import { ContentGraph } from './graph/ContentGraph';
import type { Issue, MutateDoc } from './graph/GraphContext';

export type GraphProps = {
  doc: QxlDocument;
  contentId: string;
  selection: Selection;
  issues: Map<string, Issue[]>;
  sourceJump?: { line: number; column?: number };
  onSelect: (selection: Selection) => void;
  onMutate: MutateDoc;
  /** Whether the server runs something else than what is open here. */
  changed: boolean;
  /** @return whether the open file was published */
  onPublish: () => Promise<boolean>;
  notify: (message: string, tone?: 'success' | 'error') => void;
  /** The part of the incidents file that is open. */
  incident: string;
  onIncident: (id: string) => void;
};

/** The editor that fits the type of the open file. */
export function VisualWorkspace({ graph, selectedItem, onRefreshItems, onOpenPath, onChecks, ...props }: WorkspaceProps & {
  graph: GraphProps;
  selectedItem?: ContentItem;
  onRefreshItems: () => Promise<ContentItem[]>;
  onOpenPath: (path: string) => void | Promise<void>;
  onChecks: (checks: CheckMessage[]) => void;
}) {
  const { selectedType, selectedPath, disabled } = props;
  if (GRAPH_TYPES.includes(selectedType)) return <GraphWorkspace {...props} {...graph} />;
  if (selectedType === 'incidents') return <IncidentsWorkspace {...props} graph={graph} />;
  if (selectedType === 'daedalusModels') {
    return <DaedalusModelsWorkspace selectedPath={selectedPath} selectedItem={selectedItem} disabled={disabled} onRefreshItems={onRefreshItems} onOpenPath={onOpenPath} onChecks={onChecks} />;
  }
  const Workspace = WORKSPACES[selectedType] ?? RawWorkspace;
  return <Workspace key={selectedType === 'dialogues' ? selectedPath : selectedType} {...props} onOpenPath={onOpenPath} />;
}

function GraphWorkspace({ doc, contentId, selection, issues, sourceJump, changed, onSelect, onMutate, onPublish, notify, selectedType, selectedPath, yaml, catalog, assets, disabled, onYamlChange }: WorkspaceProps & GraphProps) {
  const [view, setView] = useState<string | null>('editor');
  const [scenario, setScenario] = useState('together');
  const [players, setPlayers] = useState(3);
  const [seed, setSeed] = useState<number>();
  const [onGraph, setOnGraph] = useState(false);
  useEffect(() => { setView('editor'); setOnGraph(false); setSeed(undefined); }, [selectedPath]);
  useEffect(() => { if (sourceJump) setView('yaml'); }, [sourceJump]);
  const isEvent = selectedType === 'events';
  const canSimulate = isEvent || selectedType === 'quests' && doc.stages.length > 0;
  const hasMap = ['events', 'quests', 'interactions'].includes(selectedType);
  const game = useInGame();
  const [asking, setAsking] = useState(false);
  const [starting, setStarting] = useState(false);
  const [note, setNote] = useState('');
  const startTest = async () => {
    setStarting(true);
    try {
      if (changed && !await onPublish()) return;
      const result = await api<{ started: boolean; note: string }>('/api/events/test', { method: 'POST', body: JSON.stringify({ id: contentId }) });
      if (!result.started) notify(result.note, 'error');
      else {
        setNote(result.note);
        setView('run');
      }
    } catch (failure) {
      notify(failure instanceof Error ? failure.message : String(failure), 'error');
    } finally {
      setStarting(false);
      setAsking(false);
    }
  };
  const test = () => {
    if (!game.online) notify(`${JOIN_FIRST}.`, 'error');
    else if (changed) setAsking(true);
    else void startTest();
  };
  const stopTest = async () => {
    try {
      await api('/api/events/test', { method: 'DELETE', body: JSON.stringify({ id: contentId }) });
    } catch (failure) {
      notify(failure instanceof Error ? failure.message : String(failure), 'error');
    }
  };
  const names = useMemo(() => createNames(assets, contentId), [assets, contentId]);
  const { result, error } = useSimulation({ type: selectedType, path: selectedPath, yaml, players, seed, enabled: canSimulate && !doc.parseError && (view === 'simulation' || onGraph) });
  const run = result?.report.runs.find((each) => each.scenario.id === scenario) ?? result?.report.runs[0];
  const marks = useMemo(() => onGraph && run ? runMarks(run, stepIds(doc), doc.type) : undefined, [onGraph, run, doc]);
  const [folder, name] = useMemo(() => {
    const slash = selectedPath.lastIndexOf('/');
    return [selectedPath.slice(0, Math.max(slash, 0)), selectedPath.slice(slash + 1).replace(/\.ya?ml$/i, '')];
  }, [selectedPath]);
  return (
    <Box px="lg" pt="md">
      <Group gap="xs" align="baseline" mb={4}>
        <Title order={2}>{name || 'No content selected'}</Title>
        {folder && <Text c="dimmed" size="sm">{folder}</Text>}
        {disabled && <Badge color="gray" variant="light">Read only</Badge>}
        <InsightsSummary />
        {isEvent && !disabled && view !== 'run' && <Button size="xs" ml="auto" variant="light" leftSection={<IconPlayerPlay size={15} />} loading={starting} disabled={Boolean(doc.parseError)}
          title={game.online ? 'Takes you there and starts the event without rewards' : JOIN_FIRST} onClick={test}>Test in game</Button>}
      </Group>
      <Modal opened={asking} onClose={() => setAsking(false)} title="Publish and test?">
        <Text size="sm">The server only knows the published version of {name}. Your changes go live for everybody on the server, and the test starts right after.</Text>
        <Group justify="flex-end" mt="md">
          <Button variant="subtle" onClick={() => setAsking(false)}>Cancel</Button>
          <Button loading={starting} onClick={() => void startTest()}>Publish and test</Button>
        </Group>
      </Modal>
      <Tabs value={view} onChange={setView} className="centerTabs" keepMounted={false}>
        <Tabs.List>
          <Tabs.Tab value="editor">Editor</Tabs.Tab>
          {hasMap && <Tabs.Tab value="map">Map</Tabs.Tab>}
          <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
          {canSimulate && <Tabs.Tab value="simulation">Simulation</Tabs.Tab>}
          {isEvent && !disabled && <Tabs.Tab value="run">Live run</Tabs.Tab>}
        </Tabs.List>
        <Tabs.Panel value="editor" pt="md">
          <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px) - 111px)" type="auto">
            {marks && run && <div className="runBar"><span>Simulated: <b>{scenarioLabel(run.scenario)}</b> · {outcomeLabel(run)}</span>
              <Button size="compact-xs" variant="light" onClick={() => setView('simulation')}>Timeline</Button>
              <Button size="compact-xs" variant="subtle" color="gray" onClick={() => setOnGraph(false)}>Hide</Button></div>}
            {doc.parseError
              ? <Paper p="md" withBorder><Text c="red" fw={700}>The YAML has an error, so the graph can't be shown.</Text><Text size="sm">{doc.parseError}</Text></Paper>
              : <ContentGraph key={selectedPath} doc={doc} contentId={contentId} catalog={catalog} assets={assets} selection={selection} disabled={disabled} issues={issues} marks={marks} onSelect={onSelect} onMutate={onMutate} />}
          </ScrollArea>
        </Tabs.Panel>
        {hasMap && <Tabs.Panel value="map" pt="md">
          {doc.parseError ? <Text c="red">The YAML has an error, so the map can't be shown.</Text>
            : <MapView key={selectedPath} doc={doc} eventId={isEvent ? contentId : undefined} names={names} selection={selection} disabled={disabled} onSelect={onSelect} onMutate={onMutate} />}
        </Tabs.Panel>}
        <Tabs.Panel value="yaml" pt="md">
          <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px) - 111px)"><RawYamlEditor value={yaml} focusPosition={sourceJump} onChange={onYamlChange} minRows={32} disabled={disabled} /></ScrollArea>
        </Tabs.Panel>
        {canSimulate && <Tabs.Panel value="simulation" pt="md">
          <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px) - 111px)" type="auto">
            <SimulationView doc={doc} names={names} result={result} error={doc.parseError ? 'The YAML has an error. Fix it to simulate this script.' : error} scenario={scenario} players={players} seed={seed}
              selection={selection} onScenario={setScenario} onPlayers={setPlayers} onSeed={setSeed} onSelect={onSelect} onShowGraph={() => { setOnGraph(true); setView('editor'); }} />
          </ScrollArea>
        </Tabs.Panel>}
        {isEvent && !disabled && <Tabs.Panel value="run" pt="md">
          <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px) - 111px)"><LiveRun key={contentId} eventId={contentId} doc={doc} names={names} note={note} onStart={test} onStop={stopTest} onSelect={onSelect} /></ScrollArea>
        </Tabs.Panel>}
      </Tabs>
    </Box>
  );
}
