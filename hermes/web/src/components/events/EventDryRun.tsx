import { useEffect, useRef, useState } from 'react';
import { Alert, Badge, Button, Group, NumberInput, Paper, Stack, Text } from '@mantine/core';
import { api } from '../../api/client';
import type { EventPreview } from './eventAuthoringTypes';
import { DefenseTimeline } from './DefenseTimeline';

export function EventDryRun({ path, yaml, disabled = false }: { path: string; yaml: string; disabled?: boolean }) {
  const [seed, setSeed] = useState<number | string>('');
  const [result, setResult] = useState<EventPreview>();
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const request = useRef<AbortController | null>(null);

  useEffect(() => {
    setResult(undefined);
    setError('');
    setLoading(false);
    return () => request.current?.abort();
  }, [path, yaml, seed]);

  const run = async () => {
    request.current?.abort();
    const controller = new AbortController();
    request.current = controller;
    setLoading(true);
    setError('');
    setResult(undefined);
    try {
      const preview = await api<EventPreview>('/api/events/preview', {
        method: 'POST',
        signal: controller.signal,
        body: JSON.stringify({ path, yaml, ...(seed === '' ? {} : { seed }) })
      });
      if (!controller.signal.aborted) setResult(preview);
    } catch (exception) {
      if (!controller.signal.aborted) setError(exception instanceof Error ? exception.message : String(exception));
    } finally {
      if (!controller.signal.aborted) setLoading(false);
    }
  };

  return <Stack gap="sm">
    <Group align="end">
      <NumberInput label="Preview seed" description="Leave blank to use the draft’s fixed seed or sample seed 0."
        min={-2147483648} max={2147483647} allowDecimal={false} allowLeadingZeros={false} value={seed} onChange={setSeed} />
      <Button onClick={() => void run()} loading={loading} disabled={disabled || !path || !yaml}>Run preview</Button>
    </Group>
    {error && <Alert color="red" title="Preview unavailable" role="alert">{error}</Alert>}
    {result && <Stack gap="sm" aria-live="polite">
      <Badge color={result.validation.valid ? 'green' : 'red'} variant="light">{result.validation.valid ? 'Validation passed' : 'Validation found errors'}</Badge>
      {[...(result.validation.errors ?? []), ...(result.validation.warnings ?? [])].map((check, index) =>
        <Text key={index} size="sm">{[check.location, check.message || check.title].filter(Boolean).join(' · ')}</Text>)}
      {result.notes.map((note) => <Alert key={note} color="yellow">{note}</Alert>)}
      {result.defenses.map((defense) => <Paper key={defense.path} p="sm" withBorder>
        <Stack gap="xs">
          <Text fw={600}>{defense.path}</Text>
          <Text size="sm">Allowed kill budget {defense.minimumKills}–{defense.maximumKills} · {defense.fixedSeed ? 'Fixed seed configured' : 'New seed on each live run'}</Text>
          <DefenseTimeline plan={defense.plan} />
        </Stack>
      </Paper>)}
      {result.scriptedStages.map((stage) => <Paper key={stage.id} p="sm" withBorder>
        <Stack gap="xs">
          <Text fw={600}>Stage {stage.id} · Scripted estimate</Text>
          {stage.timerSeconds != null && <Text size="sm">First authored timer · {stage.timerSeconds}s</Text>}
          {stage.partial && <Text size="sm" c="dimmed">Some scripted actions could not be resolved statically.</Text>}
          {stage.spawns.map((spawn, index) =>
            <Text key={index} size="sm">{spawn.atTicks / 20}s · {spawn.count} × {spawn.mob}</Text>)}
          {stage.goals.map((goal, index) => {
            const label = `${goal.mobs.join(', ')} · ${goal.target} required · ${goal.listedSpawns} listed spawns${stage.timerSeconds == null ? '' : ' before the first timer'}`;
            return goal.listedSpawns < goal.target ? <Alert key={index} color="yellow">{label}</Alert>
              : <Text key={index} size="sm">{label}</Text>;
          })}
        </Stack>
      </Paper>)}
      <Text fw={600}>Reward tiers</Text>
      {result.rewards.length ? result.rewards.map((reward) => <Text key={reward.threshold} size="sm">{reward.threshold} participation · {reward.actions} actions</Text>)
        : <Text size="sm" c="dimmed">No reward tiers configured.</Text>}
      <Text fw={600}>Outcomes and follow-ups</Text>
      {result.outcomes.map((outcome) => <Text key={outcome} size="sm">
        {outcome} → {result.transitions.filter((link) => link.trigger === outcome).map((link) => link.target).join(', ') || 'End of event'}
      </Text>)}
      {result.transitions.filter((link) => !result.outcomes.includes(link.trigger)).map((link) =>
        <Text key={link.path} size="sm">{link.trigger} → {link.target} ({link.path})</Text>)}
    </Stack>}
  </Stack>;
}
