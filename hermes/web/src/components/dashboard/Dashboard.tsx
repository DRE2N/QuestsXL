import { useEffect, useMemo, useState } from 'react';
import { Badge, Box, Button, Group, Paper, Stack, Text, Title } from '@mantine/core';
import { api } from '../../api/client';
import { typeOptions } from '../../catalog/normalizeCatalog';
import { IncidentPreview } from '../incidents/IncidentPreview';
import { EventTelemetryPanel } from '../events/EventTelemetryPanel';
import { OpenDrafts } from '../drafts/OpenDrafts';
import type { DraftSummary } from '../../model/editBuffers';
import type { ContentType } from '../../api/types';
import { displayNameOf, recentFiles, type IndexEntry } from '../../model/contentIndex';

type ServerStatus = {
  name?: string;
  version?: string;
  bukkitVersion?: string;
  onlinePlayers?: number;
  maxPlayers?: number;
  tps?: number[];
  mspt?: number;
  memoryUsed?: number;
  memoryMax?: number;
  uptimeMs?: number;
  worlds?: Array<{ name: string; players: number; loadedChunks: number; entities: number }>;
};

const GROUP_LABELS: Record<string, string> = { QXL: 'QuestsXL' };

const STATUS_INTERVAL_MS = 5000;

type MetricSample = { at: number; tps: number; mspt: number };

export function Dashboard({ types, drafts, index, onOpenFile, onOpenType, onOpenServer }: { types: ContentType[]; drafts: DraftSummary[]; index: IndexEntry[]; onOpenFile: (type: string, path: string) => void; onOpenType: (type: string) => void | Promise<void>; onOpenServer: () => void }) {
  const [status, setStatus] = useState<ServerStatus | null>(null);
  const [samples, setSamples] = useState<MetricSample[]>([]);

  useEffect(() => {
    let cancelled = false;
    const load = async () => {
      if (document.hidden) return;
      try {
        const next = await api<ServerStatus>('/api/server/status');
        if (cancelled) return;
        setStatus(next);
        setSamples((current) => [...current, { at: Date.now(), tps: firstTps(next), mspt: Number(next.mspt || 0) }].slice(-48));
      } catch {
        if (!cancelled) setStatus(null);
      }
    };
    load();
    const handle = window.setInterval(load, STATUS_INTERVAL_MS);
    document.addEventListener('visibilitychange', load);
    return () => {
      cancelled = true;
      window.clearInterval(handle);
      document.removeEventListener('visibilitychange', load);
    };
  }, []);

  const groups = useMemo(() => typeOptions(types), [types]);
  const counts = useMemo(() => new Map(types.map((type) => [type.id, type.count])), [types]);
  const tps = firstTps(status);
  const mspt = Number(status?.mspt || 0);

  return (
    <Box className="dashboardShell">
      <Stack gap={40}>
        <div className="dashboardLayout">
          <Box>
            <Group justify="space-between" mb="lg">
              <Title order={1}>Content</Title>
              <IncidentPreview />
            </Group>
            <OpenDrafts drafts={drafts} types={types} onOpen={(draft) => onOpenFile(draft.type, draft.path)} />
            <RecentFiles index={index} types={types} onOpen={onOpenFile} />
            <div className="categoryGroups">
              {groups.map((group) => (
                <section key={group.group} className="categoryGroup">
                  <Title order={3} mb={6}>{GROUP_LABELS[group.group] ?? group.group}</Title>
                  {group.items.map((item) => (
                    <button key={item.value} type="button" className="categoryLink" onClick={() => { void onOpenType(item.value); }}>
                      {item.label}
                      {counts.get(item.value) != null && <small>{counts.get(item.value)}</small>}
                    </button>
                  ))}
                </section>
              ))}
            </div>
          </Box>

          <Paper p="md" withBorder component="aside" aria-label="Server status">
            <Group justify="space-between" mb="sm">
              <Title order={3}>Server</Title>
              <Badge color={!status ? 'gray' : tps >= 19 ? 'green' : tps >= 17 ? 'yellow' : 'red'}>{!status ? 'No data' : tps >= 19 ? 'Healthy' : tps >= 17 ? 'Slow' : 'Overloaded'}</Badge>
            </Group>
            <PerformanceGraph samples={samples} />
            <dl className="statList" style={{ marginTop: 14 }}>
              <dt><span className="legendKey" style={{ background: 'var(--mantine-color-green-4)' }} />TPS</dt><dd>{tps ? tps.toFixed(2) : '–'}</dd>
              <dt><span className="legendKey" style={{ background: 'var(--mantine-color-orange-4)' }} />MSPT</dt><dd>{mspt ? mspt.toFixed(2) : '–'}</dd>
              <dt>Players</dt><dd>{status ? `${status.onlinePlayers ?? 0} / ${status.maxPlayers ?? 0}` : '–'}</dd>
              <dt>Memory</dt><dd>{formatMemory(status?.memoryUsed || 0, status?.memoryMax || 0)}</dd>
              <dt>Uptime</dt><dd>{formatUptime(status?.uptimeMs || 0)}</dd>
              <dt>Build</dt><dd>{status?.bukkitVersion || '–'}</dd>
            </dl>
            {Boolean(status?.worlds?.length) && <>
              <Title order={3} mt="lg" mb="xs">Worlds</Title>
              <Stack gap="xs">
                {status!.worlds!.map((world) => (
                  <Box key={world.name}>
                    <Group justify="space-between" gap="xs"><Text size="sm">{world.name}</Text><Text size="sm">{world.players} {world.players === 1 ? 'player' : 'players'}</Text></Group>
                    <Text size="xs" c="dimmed">{world.loadedChunks} chunks, {world.entities} entities</Text>
                  </Box>
                ))}
              </Stack>
            </>}
            <Button variant="light" fullWidth mt="lg" onClick={onOpenServer}>Open server control</Button>
          </Paper>
        </div>

        <EventTelemetryPanel />
      </Stack>
    </Box>
  );
}

function RecentFiles({ index, types, onOpen }: { index: IndexEntry[]; types: ContentType[]; onOpen: (type: string, path: string) => void }) {
  const files = useMemo(() => {
    const known = new Map(index.map((entry) => [`${entry.type}/${entry.path}`, entry]));
    return recentFiles().slice(0, 6).map((entry) => known.get(`${entry.type}/${entry.path}`) ?? entry);
  }, [index]);
  if (files.length === 0) return null;
  return (
    <section className="recentFiles" aria-label="Recently opened">
      <Title order={3} mb={6}>Recently opened</Title>
      <div>{files.map((entry) => (
        <button key={`${entry.type}/${entry.path}`} type="button" className="categoryLink" onClick={() => onOpen(entry.type, entry.path)}>
          <span>{displayNameOf(entry)}</span><small>{types.find((type) => type.id === entry.type)?.label ?? entry.type}</small>
        </button>
      ))}</div>
    </section>
  );
}

function PerformanceGraph({ samples }: { samples: MetricSample[] }) {
  const width = 640;
  const height = 170;
  const tpsPoints = linePoints(samples.map((sample) => sample.tps), 0, 20, width, height);
  const msptPoints = linePoints(samples.map((sample) => Math.min(sample.mspt, 100)), 0, 100, width, height);
  return (
    <svg className="performanceGraph" viewBox={`0 0 ${width} ${height}`} preserveAspectRatio="none" role="img" aria-label="Server TPS and MSPT history">
      <line x1="0" y1={height * 0.25} x2={width} y2={height * 0.25} />
      <line x1="0" y1={height * 0.5} x2={width} y2={height * 0.5} />
      <line x1="0" y1={height * 0.75} x2={width} y2={height * 0.75} />
      <polyline points={msptPoints} className="msptLine" />
      <polyline points={tpsPoints} className="tpsLine" />
    </svg>
  );
}

function linePoints(values: number[], min: number, max: number, width: number, height: number) {
  if (values.length === 0) return '';
  return values.map((value, index) => {
    const x = values.length === 1 ? width : (index / (values.length - 1)) * width;
    const normalized = Math.max(0, Math.min(1, (value - min) / (max - min)));
    const y = height - normalized * height;
    return `${x.toFixed(1)},${y.toFixed(1)}`;
  }).join(' ');
}

function firstTps(status: ServerStatus | null) {
  return Number(status?.tps?.[0] || 0);
}

function formatMemory(used: number, max: number) {
  if (!max || max <= 0) return '–';
  return `${toGb(used)} / ${toGb(max)} GB`;
}

function toGb(value: number) {
  return (value / 1024 ** 3).toFixed(1);
}

function formatUptime(ms: number) {
  if (!ms) return '–';
  const hours = Math.floor(ms / 3600000);
  const minutes = Math.floor((ms % 3600000) / 60000);
  return hours ? `${hours}h ${minutes}m` : `${minutes}m`;
}
