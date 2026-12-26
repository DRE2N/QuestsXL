import { useMemo, useState } from 'react';
import { Button, CloseButton, Group, Select, Stack, Text, TextInput, Title } from '@mantine/core';
import { IconArrowLeft, IconSearch } from '@tabler/icons-react';
import { api } from '../../api/client';
import { MOST_CHUNKS, type MapRegion, type MapUpdate, type UpdateStatus } from '../../model/mapUpdates';
import { MapUpload } from './MapUpload';
import { RegionMap } from './RegionMap';

export function NewUpdate({ status, regions, onUploaded, onBack, onStarted, onError }: {
  status: UpdateStatus; regions: MapRegion[]; onUploaded: () => Promise<void>; onBack: () => void; onStarted: (update: MapUpdate) => void; onError: (message: string) => void;
}) {
  const maps = status.maps.filter((map) => map.name !== status.origin);
  const [map, setMap] = useState<string | null>(maps[0]?.name ?? null);
  const [selected, setSelected] = useState<string[]>([]);
  const [search, setSearch] = useState('');
  const [focused, setFocused] = useState<string>();
  const [starting, setStarting] = useState(false);
  const chosen = useMemo(() => regions.filter(({ id }) => selected.includes(id)), [regions, selected]);
  const found = useMemo(() => {
    const text = search.trim().toLowerCase();
    return text ? regions.filter((region) => region.name.toLowerCase().includes(text) || region.id === text).slice(0, 8) : [];
  }, [regions, search]);
  const chunks = chosen.reduce((sum, region) => sum + region.chunks, 0);
  const outside = Boolean(map) && map !== status.outside;
  const toggle = (id: string) => setSelected((current) => current.includes(id) ? current.filter((other) => other !== id) : [...current, id]);

  const start = async () => {
    setStarting(true);
    try {
      onStarted(await api<MapUpdate>('/api/map-updates/start', { method: 'POST', body: JSON.stringify({ newMap: map, regions: selected }) }));
    } catch (error) {
      onError(error instanceof Error ? error.message : String(error));
      setStarting(false);
    }
  };

  return (
    <div className="mapUpdateLayout">
      <RegionMap regions={regions} selected={selected} focused={focused} onToggle={toggle} />
      <aside className="mapUpdatePanel">
        <div className="mapUpdateScroll">
          <Button variant="subtle" size="compact-sm" leftSection={<IconArrowLeft size={15} />} onClick={onBack} ml={-8} mb="xs">All updates</Button>
          <Title order={2} mb="lg">New map update</Title>
          <Stack gap="xl">
            <section>
              <Title order={3} mb={6}>New map</Title>
              {maps.length > 0 && <Select aria-label="New map" data={maps.map(({ name }) => name)} value={map} onChange={setMap} allowDeselect={false} mb="xs" />}
              <MapUpload onUploaded={async (name) => { await onUploaded(); setMap(name); }} onError={onError} label={maps.length ? 'Upload another map' : 'Upload map'} />
            </section>
            <section>
              <Title order={3} mb={6}>Regions</Title>
              <TextInput aria-label="Search regions" placeholder="Click the map or search" leftSection={<IconSearch size={15} />} value={search} onChange={(event) => setSearch(event.currentTarget.value)}
                onKeyDown={(event) => { if (event.key === 'Enter' && found.length) { toggle(found[0].id); setFocused(found[0].id); setSearch(''); } }} />
              {found.map((region) => <button key={region.id} type="button" className="categoryLink regionFound" onClick={() => { if (!selected.includes(region.id)) toggle(region.id); setFocused(region.id); setSearch(''); }}>
                {region.name}<small>{region.chunks.toLocaleString('en')} chunks</small>
              </button>)}
              <div className="regionChosen">
                {chosen.map((region) => <Group key={region.id} gap={4} wrap="nowrap" justify="space-between">
                  <button type="button" className="categoryLink" onClick={() => setFocused(region.id)}>{region.name}<small>{region.chunks.toLocaleString('en')} chunks</small></button>
                  <CloseButton size="sm" aria-label={`Remove ${region.name}`} onClick={() => toggle(region.id)} />
                </Group>)}
              </div>
              {outside && <Text size="sm" c="dimmed" mt="sm">Everything outside of the regions also gets the new map, without keeping changes.</Text>}
            </section>
          </Stack>
        </div>
        <footer>
          {chunks > MOST_CHUNKS && <Text size="sm" c="red.3" mb="xs">Too large for one update: {chunks.toLocaleString('en')} of {MOST_CHUNKS.toLocaleString('en')} chunks.</Text>}
          <Button fullWidth disabled={!map || !chosen.length && !outside || chunks > MOST_CHUNKS} loading={starting} onClick={() => void start()}>Create preview</Button>
          <Text size="xs" c="dimmed" mt={6}>Nothing in the world changes yet.</Text>
        </footer>
      </aside>
    </div>
  );
}
