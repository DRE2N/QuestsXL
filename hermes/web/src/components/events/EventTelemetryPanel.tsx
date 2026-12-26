import { useEffect, useMemo, useState } from 'react';
import { Badge, Group, Paper, SegmentedControl, Table, Text, TextInput, Title } from '@mantine/core';
import { api } from '../../api/client';
import { InsightsLink } from '../insights/InsightsLink';

type TelemetryRow = {
  content: string;
  runs: number;
  /** Runs that recorded duration, players and stage; older runs did not. */
  detailedRuns: number;
  completed: number;
  failed: number;
  abandoned: number;
  successRate: number;
  averageParticipants: number | null;
  medianDurationSeconds: number | null;
  commonFailStage: string | null;
  rewardTiersPaid: number;
  lastRun: string | null;
  flags: string[];
};

type TelemetrySummary = {
  days: number;
  rows: number;
  flagSuccessRate: number;
  flagMedianSeconds: number;
  flagMinRuns: number;
  events: TelemetryRow[];
};

/** Marks values that only cover part of the runs, because older runs did not record them. */
function partial(row: TelemetryRow) {
  if (row.detailedRuns >= row.runs || row.detailedRuns === 0) return null;
  return <Text span size="xs" c="dimmed" title={`Older runs did not record this. Based on ${row.detailedRuns} of ${row.runs} runs.`}> ({row.detailedRuns}/{row.runs})</Text>;
}

export function EventTelemetryPanel() {
  const [days, setDays] = useState('30');
  const [filter, setFilter] = useState('');
  const [summary, setSummary] = useState<TelemetrySummary | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    api<TelemetrySummary>(`/api/telemetry/events?days=${days}`)
      .then((next) => { if (!cancelled) { setSummary(next); setError(null); } })
      .catch((reason) => { if (!cancelled) setError(String(reason?.message || reason)); });
    return () => { cancelled = true; };
  }, [days]);

  const rows = useMemo(() => (summary?.events || []).filter((row) => row.content.toLowerCase().includes(filter.toLowerCase())), [summary, filter]);
  const flagged = (summary?.events || []).filter((row) => row.flags.length > 0).length;

  return (
    <Paper withBorder p="md">
      <Group justify="space-between" align="start" mb="sm">
        <div>
          <Group gap="sm" align="baseline"><Title order={3}>Event telemetry</Title><InsightsLink type="events" path="" /></Group>
          <Text size="xs" c="dimmed" maw={760}>
            {summary ? `${summary.rows} runs, ${summary.events.length} events and incident recipes, ${flagged} flagged. ` : ''}
            Flagged: success below {Math.round((summary?.flagSuccessRate ?? 0.4) * 100)} % (at least {summary?.flagMinRuns ?? 5} runs) or median duration above {Math.round((summary?.flagMedianSeconds ?? 900) / 60)} min. Duration, participants and fail stage are recorded for runs since this update.
          </Text>
        </div>
        <Group gap="xs">
          <TextInput size="xs" placeholder="Filter" value={filter} onChange={(event) => setFilter(event.currentTarget.value)} />
          <SegmentedControl size="xs" value={days} onChange={setDays} data={[{ label: '7 d', value: '7' }, { label: '30 d', value: '30' }, { label: '90 d', value: '90' }, { label: 'All', value: '0' }]} />
        </Group>
      </Group>
      {error && <Text c="red" size="sm">{error}</Text>}
      {!error && rows.length === 0 && <Text size="sm" c="dimmed">No event runs recorded in this period.</Text>}
      {rows.length > 0 && (
        <Table.ScrollContainer minWidth={900}>
          <Table highlightOnHover verticalSpacing={4} fz="xs">
            <Table.Thead>
              <Table.Tr>
                <Table.Th>Event</Table.Th>
                <Table.Th ta="right">Runs</Table.Th>
                <Table.Th ta="right">Success</Table.Th>
                <Table.Th ta="right">Failed</Table.Th>
                <Table.Th ta="right">Abandoned</Table.Th>
                <Table.Th ta="right">Avg. players</Table.Th>
                <Table.Th ta="right">Median time</Table.Th>
                <Table.Th>Common fail stage</Table.Th>
                <Table.Th ta="right">Reward tiers</Table.Th>
                <Table.Th>Last run</Table.Th>
                <Table.Th>Flags</Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {rows.map((row) => (
                <Table.Tr key={row.content}>
                  <Table.Td ff="monospace">{row.content}</Table.Td>
                  <Table.Td ta="right">{row.runs}</Table.Td>
                  <Table.Td ta="right" c={row.successRate < (summary?.flagSuccessRate ?? 0.4) && row.runs >= (summary?.flagMinRuns ?? 5) ? 'red' : undefined}>{Math.round(row.successRate * 100)} %</Table.Td>
                  <Table.Td ta="right">{row.failed}</Table.Td>
                  <Table.Td ta="right">{row.abandoned}</Table.Td>
                  <Table.Td ta="right">{row.averageParticipants == null ? '–' : row.averageParticipants.toFixed(1)}{partial(row)}</Table.Td>
                  <Table.Td ta="right">{formatDuration(row.medianDurationSeconds)}{partial(row)}</Table.Td>
                  <Table.Td>{row.commonFailStage == null ? '–' : `Stage ${row.commonFailStage}`}</Table.Td>
                  <Table.Td ta="right">{row.rewardTiersPaid}</Table.Td>
                  <Table.Td>{row.lastRun ? new Date(row.lastRun).toLocaleString() : '–'}</Table.Td>
                  <Table.Td>
                    <Group gap={4}>
                      {row.flags.includes('lowSuccess') && <Badge size="xs" color="red" variant="light">Low success</Badge>}
                      {row.flags.includes('slow') && <Badge size="xs" color="orange" variant="light">Too long</Badge>}
                    </Group>
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
    </Paper>
  );
}

function formatDuration(seconds: number | null) {
  if (seconds == null) return '–';
  const minutes = Math.floor(seconds / 60);
  return minutes > 0 ? `${minutes} min ${seconds % 60} s` : `${seconds} s`;
}
