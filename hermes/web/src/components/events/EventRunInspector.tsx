import { useEffect, useRef, useState } from 'react';
import { Alert, Badge, Button, Checkbox, Group, Paper, Stack, Text } from '@mantine/core';
import { api } from '../../api/client';
import { DefenseTimeline } from './DefenseTimeline';
import type { EventRun } from './eventAuthoringTypes';

export function EventRunInspector({ eventId }: { eventId: string }) {
  const [run, setRun] = useState<EventRun>();
  const [error, setError] = useState('');
  const [poll, setPoll] = useState(false);
  const [loading, setLoading] = useState(false);
  const request = useRef<AbortController | null>(null);

  const refresh = async () => {
    if (request.current) return;
    const controller = new AbortController();
    request.current = controller;
    setLoading(true);
    try {
      const snapshot = await api<EventRun>(`/api/events/run?id=${encodeURIComponent(eventId)}`, { signal: controller.signal });
      if (!controller.signal.aborted) {
        setRun(snapshot);
        setError('');
      }
    } catch (exception) {
      if (!controller.signal.aborted) {
        setRun(undefined);
        setError(exception instanceof Error ? exception.message : String(exception));
      }
    } finally {
      if (request.current === controller) {
        request.current = null;
        setLoading(false);
      }
    }
  };

  useEffect(() => {
    void refresh();
    return () => {
      request.current?.abort();
      request.current = null;
    };
  }, [eventId]);

  useEffect(() => {
    if (!poll) return;
    const timer = window.setInterval(() => { void refresh(); }, 3000);
    return () => window.clearInterval(timer);
  }, [eventId, poll]);

  return <Stack gap="sm">
    <Text fw={600}>Live event inspector</Text>
    <Group>
      <Button onClick={() => void refresh()} loading={loading}>Refresh run</Button>
      <Checkbox label="Refresh every 3 seconds" checked={poll} onChange={(event) => setPoll(event.currentTarget.checked)} />
    </Group>
    {error && <Alert color="yellow" title="Run unavailable" role="alert">{error}</Alert>}
    {run && <>
      <Group><Badge variant="light">{run.state}</Badge><Text size="sm">{run.runId ? `Run ${run.runId}` : 'No run recorded since activation'}</Text></Group>
      <Text size="sm">Stage {run.stage ?? '—'} · {run.nearbyPlayers} nearby · {run.ownedMobs} owned mobs · {run.queuedActions} queued tasks · {run.cooldownSeconds}s cooldown</Text>
      {run.defense && <Paper p="sm" withBorder>
        <Stack gap="sm">
          <Text size="sm">{run.defense.wavesSpawned}/{run.defense.plan.waves.length} waves spawned · {run.defense.attackersDefeated}/{run.defense.plan.killGoal} defeated · {run.defense.defendersLost} lost · {run.defense.secondsLeft}s at last update</Text>
          <DefenseTimeline plan={run.defense.plan} />
        </Stack>
      </Paper>}
      {run.objectives.map((objective) => <Text key={objective.objective} size="sm">{objective.objective} · {objective.progress}/{objective.goal}{objective.complete ? ' · Complete' : ''}</Text>)}
      {run.credit.length > 0 && <Text size="sm">Current participation · {run.credit.map((entry) => `${entry.player} ${entry.points}`).join(', ')}</Text>}
      <Text fw={600}>Recent activity</Text>
      {run.entries.length === 0 && <Text size="sm" c="dimmed">No activity recorded.</Text>}
      {[...run.entries].reverse().map((entry, index) => <Text key={`${entry.at}-${index}`} size="sm">
        {new Date(entry.at).toLocaleTimeString()} · {entry.kind} · {entry.detail}
      </Text>)}
    </>}
  </Stack>;
}
