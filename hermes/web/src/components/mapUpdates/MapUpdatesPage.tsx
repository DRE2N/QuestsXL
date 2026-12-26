import { useCallback, useEffect, useState } from 'react';
import { Badge, Box, Button, CloseButton, Group, Loader, Select, Text, Title } from '@mantine/core';
import { IconPlus } from '@tabler/icons-react';
import { api } from '../../api/client';
import { timeAgo } from '../../model/editBuffers';
import { STATES, type MapRegion, type UpdateStatus } from '../../model/mapUpdates';
import { MapUpload } from './MapUpload';
import { NewUpdate } from './NewUpdate';
import { UpdatePreview } from './UpdatePreview';
import '../map/map.css';
import './mapUpdates.css';

const NEW = 'new';

/** Brings new versions of the WorldPainter map into regions of the world. */
export function MapUpdatesPage({ role, onOpenServer, notify }: { role: string; onOpenServer: () => void; notify: (message: string, kind?: 'error') => void }) {
  const isAdmin = role === 'ADMIN', isEditor = isAdmin || role === 'EDITOR';
  const [status, setStatus] = useState<UpdateStatus>();
  const [regions, setRegions] = useState<MapRegion[]>([]);
  const [problem, setProblem] = useState('');
  const [open, setOpen] = useState(() => new URLSearchParams(window.location.search).get('update') ?? '');
  const [origin, setOrigin] = useState<string | null>(null);
  const onError = useCallback((message: string) => notify(message, 'error'), [notify]);

  const load = useCallback(async () => {
    try {
      setStatus(await api<UpdateStatus>('/api/map-updates/status'));
      setProblem('');
    } catch (error) {
      setProblem(error instanceof Error ? error.message : String(error));
    }
  }, []);
  const running = status?.updates.some((update) => update.state === 'RUNNING');
  useEffect(() => {
    void load();
    const timer = window.setInterval(load, running ? 2000 : 15000);
    return () => window.clearInterval(timer);
  }, [load, running]);
  useEffect(() => { api<MapRegion[]>('/api/map-updates/regions').then(setRegions).catch((error) => onError(error.message)); }, []);
  useEffect(() => {
    const url = new URL(window.location.href);
    if (open) url.searchParams.set('update', open); else url.searchParams.delete('update');
    window.history.replaceState({}, '', url);
  }, [open]);
  // Other pages must not carry it along
  useEffect(() => () => {
    const url = new URL(window.location.href);
    url.searchParams.delete('update');
    window.history.replaceState({}, '', url);
  }, []);

  const post = async (path: string, body: object) => {
    try {
      await api(`/api/map-updates/${path}`, { method: 'POST', body: JSON.stringify(body) });
      await load();
    } catch (error) {
      onError(error instanceof Error ? error.message : String(error));
    }
  };

  if (!status) return <div className="mapUpdateWaiting">{problem ? <b>{problem}</b> : <Loader size="sm" />}</div>;
  const update = status.updates.find(({ id }) => id === open);
  if (open === NEW && isEditor && status.origin) {
    if (!regions.length) return <div className="mapUpdateWaiting"><Loader size="sm" /></div>;
    return <NewUpdate status={status} regions={regions} onUploaded={load} onBack={() => setOpen('')} onError={onError} onStarted={(started) => { void load().then(() => setOpen(started.id)); }} />;
  }
  if (update) {
    return <UpdatePreview key={update.id} update={update} isEditor={isEditor} isAdmin={isAdmin} onBack={() => setOpen('')} onChanged={load} onOpenServer={onOpenServer} onError={onError} />;
  }

  return (
    <Box className="dashboardShell">
      <div className="mapUpdateList">
        <Group justify="space-between" mb="lg">
          <Title order={1}>Map updates</Title>
          {isEditor && status.installed && status.origin && <Button leftSection={<IconPlus size={16} />} onClick={() => setOpen(NEW)}>New update</Button>}
        </Group>
        {!status.installed && <p className="mapNoteText">Map updates are not installed on this server. The README of Penelope explains how to add them.</p>}
        {status.installed && !status.origin && <section className="mapUpdateSetup">
          <Title order={3} mb={4}>Current map</Title>
          <Text size="sm" c="dimmed" mb="md">Upload the WorldPainter file that the world was made from. Updates compare new maps with it.</Text>
          {isAdmin ? <Group align="flex-end">
            {status.maps.length > 0 && <Select aria-label="Current map" placeholder="Choose map" data={status.maps.map(({ name }) => name)} value={origin} onChange={setOrigin} />}
            {origin && <Button onClick={() => void post('origin', { map: origin })}>Use this map</Button>}
            <MapUpload label={status.maps.length ? 'Upload another map' : 'Upload map'} onUploaded={async (name) => { await load(); setOrigin(name); }} onError={onError} />
          </Group> : <Text size="sm">An admin has to do this once.</Text>}
        </section>}
        {status.origin && status.updates.length === 0 && <p className="mapNoteText">No updates yet. A new update shows a preview first and changes nothing in the world.</p>}
        {status.updates.map((entry) => <button key={entry.id} type="button" className="mapUpdateRow" onClick={() => setOpen(entry.id)}>
          <span><b>{entry.names.join(', ')}</b><small>{entry.newMap}, {entry.author}, {timeAgo(entry.createdAt)}</small></span>
          <Badge color={STATES[entry.state].color}>{STATES[entry.state].label}</Badge>
        </button>)}

        {status.maps.length > 0 && status.origin && <section className="mapUpdateMaps">
          <Title order={3} mb={6}>Maps</Title>
          {status.maps.map((map) => <Group key={map.name} className="mapFile" wrap="nowrap" justify="space-between">
            <span>{map.name}<small>{Math.round(map.size / 1048576)} MB{map.uploadedBy && `, ${map.uploadedBy}`}, {timeAgo(map.uploadedAt)}</small></span>
            {map.name === status.origin ? <Text size="sm" c="dimmed">Current map</Text>
              : isAdmin && <CloseButton size="sm" aria-label={`Delete ${map.name}`} onClick={() => { if (window.confirm(`Delete ${map.name}?`)) void post('delete-map', { map: map.name }); }} />}
          </Group>)}
        </section>}
      </div>
    </Box>
  );
}
