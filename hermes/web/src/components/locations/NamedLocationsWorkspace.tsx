import { useEffect, useMemo, useState } from 'react';
import { Badge, Box, Button, Code, Divider, Group, NumberInput, Paper, ScrollArea, Select, SimpleGrid, Stack, Text, TextInput, Textarea, Title, UnstyledButton } from '@mantine/core';
import { IconCopy, IconMapPin, IconPlus, IconRefresh, IconTrash } from '@tabler/icons-react';
import { api } from '../../api/client';
import type { AssetOption, NamedLocation } from '../../api/types';
import { BlockHint } from '../fields/BlockHint';
import { PlaceButtons } from '../ingame/PlaceButtons';

const emptyLocation = (world: string): NamedLocation => ({
  id: '',
  set: false,
  world,
  x: 0,
  y: 64,
  z: 0,
  yaw: 0,
  pitch: 0,
  description: '',
  updatedBy: '',
  updatedAt: 0
});

const editableLocation = (location: NamedLocation, defaultWorld: string): NamedLocation => ({
  ...emptyLocation(defaultWorld),
  ...location,
  world: location.world || defaultWorld
});

export function NamedLocationsWorkspace({ canEdit, worlds }: { canEdit: boolean; worlds: AssetOption[] }) {
  const defaultWorld = worlds[0]?.id || 'Erethon';
  const [locations, setLocations] = useState<NamedLocation[]>([]);
  const [selectedId, setSelectedId] = useState('');
  const [draft, setDraft] = useState<NamedLocation>(() => emptyLocation(defaultWorld));
  const [search, setSearch] = useState('');
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const [uses, setUses] = useState<{ id: string; entries: Array<{ source: string; path: string }> }>();
  const showUses = async () => {
    try {
      const id = selectedId;
      const entries = await api<Array<{ source: string; path: string }>>(`/api/locations/references?id=${encodeURIComponent(id)}`);
      setUses({ id, entries });
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Could not look up references.');
    }
  };

  const load = async (preferredId = selectedId) => {
    const loaded = await api<NamedLocation[]>('/api/locations');
    setLocations(loaded);
    const selected = loaded.find((location) => location.id === preferredId);
    if (selected) {
      setSelectedId(selected.id);
      setDraft(editableLocation(selected, defaultWorld));
    }
    return loaded;
  };

  useEffect(() => {
    void load().catch((error) => setMessage(error instanceof Error ? error.message : 'Could not load named locations.'));
  }, []);

  const filtered = useMemo(() => {
    const needle = search.trim().toLowerCase();
    if (!needle) return locations;
    return locations.filter((location) =>
      location.id.toLowerCase().includes(needle)
      || (location.description || '').toLowerCase().includes(needle)
      || (location.world || '').toLowerCase().includes(needle));
  }, [locations, search]);

  const choose = (location: NamedLocation) => {
    setSelectedId(location.id);
    setDraft(editableLocation(location, defaultWorld));
    setMessage('');
  };

  const create = () => {
    setSelectedId('');
    setDraft(emptyLocation(defaultWorld));
    setMessage('');
  };

  const save = async () => {
    setBusy(true);
    setMessage('');
    try {
      const saved = await api<NamedLocation>('/api/locations', { method: 'POST', body: JSON.stringify(draft) });
      await load(saved.id);
      setMessage(`Saved ${saved.id}.`);
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Could not save named location.');
    } finally {
      setBusy(false);
    }
  };

  const remove = async () => {
    if (!selectedId) return;
    setBusy(true);
    setMessage('');
    try {
      await api<{ success: boolean }>(`/api/locations?id=${encodeURIComponent(selectedId)}`, { method: 'DELETE' });
      const loaded = await load('');
      setSelectedId('');
      setDraft(emptyLocation(defaultWorld));
      setMessage(`Deleted ${selectedId}. ${loaded.length} locations remain.`);
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Could not delete named location.');
    } finally {
      setBusy(false);
    }
  };

  const update = <K extends keyof NamedLocation>(key: K, value: NamedLocation[K]) => {
    setDraft((current) => ({ ...current, [key]: value }));
  };

  const copyReference = async () => {
    if (!draft.id.trim()) return;
    await navigator.clipboard.writeText(`ref: ${draft.id.trim()}`);
    setMessage(`Copied "ref: ${draft.id.trim()}".`);
  };

  return (
    <Box className="dashboardShell">
      <Stack gap="lg">
        <Group justify="space-between" align="flex-end">
          <Box>
            <Title order={1}>Named locations</Title>
            <Text c="dimmed">Reusable positions for events, actions, objectives</Text>
          </Box>
          <Group>
            <Button variant="light" leftSection={<IconRefresh size={16} />} onClick={() => void load()}>Refresh</Button>
            <Button leftSection={<IconPlus size={16} />} disabled={!canEdit} onClick={create}>New location</Button>
          </Group>
        </Group>

        <SimpleGrid cols={{ base: 1, md: 2 }} spacing="lg">
          <Paper withBorder>
            <Stack gap={0}>
              <Box p="md">
                <TextInput placeholder="Search ID, description, or world" value={search} onChange={(event) => setSearch(event.currentTarget.value)} />
              </Box>
              <Divider />
              <ScrollArea h={600}>
                <Stack gap={2} p="xs">
                  {filtered.map((location) => (
                    <UnstyledButton key={location.id} className={`pickRow ${location.id === selectedId ? 'active' : ''}`} onClick={() => choose(location)}>
                      <Group justify="space-between" wrap="nowrap">
                        <Box>
                          <Group gap="xs">
                            <IconMapPin size={16} />
                            <Text fw={650}>{location.id}</Text>
                          </Group>
                          <Text size="sm" c="dimmed" lineClamp={1}>{location.description || (location.set ? 'No description' : 'Referenced by content')}</Text>
                        </Box>
                        <Badge color={location.set ? 'gray' : 'yellow'}>
                          {location.set ? location.world : 'Not set'}
                        </Badge>
                      </Group>
                    </UnstyledButton>
                  ))}
                  {filtered.length === 0 && <Text c="dimmed" ta="center" py="xl">No locations match.</Text>}
                </Stack>
              </ScrollArea>
            </Stack>
          </Paper>

          <Paper p="lg" withBorder>
            <Stack>
              <Group justify="space-between">
                <Text fw={700}>{selectedId ? (draft.set ? 'Edit location' : 'Set referenced location') : 'Create location'}</Text>
                {draft.id && <Button size="xs" variant="subtle" leftSection={<IconCopy size={14} />} onClick={() => void copyReference()}>Copy YAML ref</Button>}
              </Group>
              <TextInput
                label="ID"
                description="Stable reference such as event.Arvisburg_OverchargedWarden.center"
                value={draft.id}
                disabled={!canEdit || Boolean(selectedId)}
                onChange={(event) => update('id', event.currentTarget.value)}
              />
              {selectedId && <Button variant="subtle" size="xs" onClick={() => void showUses()}>Find uses</Button>}
              {uses?.id === selectedId && <Stack gap={4}>
                <Text size="sm" fw={600}>Used by</Text>
                {uses.entries.length === 0 ? <Text size="sm">No literal references found.</Text>
                  : uses.entries.map((entry) => <Text key={entry.source + entry.path} size="sm">{entry.source} · {entry.path}</Text>)}
              </Stack>}
              {!draft.set && selectedId && (
                <Paper p="sm" withBorder>
                  <Text size="sm" fw={600} c="yellow">Referenced, but not set</Text>
                  <Text size="xs" c="dimmed">
                    This ID was discovered in loaded quest or event content. Capture it in game with <Code>/q location set {draft.id}</Code>, or enter coordinates here.
                  </Text>
                </Paper>
              )}
              <Textarea label="Description" description="Explain what this point is used for so humans and AI can select it correctly." value={draft.description || ''} disabled={!canEdit} autosize minRows={2} onChange={(event) => update('description', event.currentTarget.value)} />
              <Select
                label="World"
                searchable
                value={draft.world || defaultWorld}
                disabled={!canEdit}
                data={worlds.map((world) => ({ value: world.id, label: world.label || world.id }))}
                onChange={(value) => update('world', value || defaultWorld)}
              />
              <PlaceButtons label={draft.id || 'New location'} point={{ world: draft.world || defaultWorld, x: draft.x || 0, y: draft.y || 0, z: draft.z || 0 }} disabled={!canEdit}
                onChange={({ world, x, y, z, yaw, pitch }) => setDraft((current) => ({ ...current, world, x, y, z, yaw, pitch }))} />
              <SimpleGrid cols={3}>
                <NumberInput label="X" decimalScale={3} value={draft.x || 0} disabled={!canEdit} onChange={(value) => update('x', Number(value || 0))} />
                <NumberInput label="Y" decimalScale={3} value={draft.y || 0} disabled={!canEdit} onChange={(value) => update('y', Number(value || 0))} />
                <NumberInput label="Z" decimalScale={3} value={draft.z || 0} disabled={!canEdit} onChange={(value) => update('z', Number(value || 0))} />
              </SimpleGrid>
              {(draft.set || selectedId === '') && <BlockHint point={{ world: draft.world || defaultWorld, x: draft.x || 0, y: draft.y || 0, z: draft.z || 0 }} />}
              <SimpleGrid cols={2}>
                <NumberInput label="Yaw" decimalScale={2} value={draft.yaw || 0} disabled={!canEdit} onChange={(value) => update('yaw', Number(value || 0))} />
                <NumberInput label="Pitch" decimalScale={2} value={draft.pitch || 0} disabled={!canEdit} onChange={(value) => update('pitch', Number(value || 0))} />
              </SimpleGrid>
              {selectedId && draft.set && (
                <Text size="xs" c="dimmed">
                  Last changed by {draft.updatedBy || 'unknown'}{draft.updatedAt ? ` at ${new Date(draft.updatedAt).toLocaleString()}` : ''}.
                </Text>
              )}
              <Paper p="sm" withBorder>
                <Text size="sm" fw={600}>Use from YAML</Text>
                <Code block>{`location:\n  ref: ${draft.id || 'event.example.center'}`}</Code>
                <Text size="xs" c="dimmed" mt="xs">In game: <Code>/q location set {draft.id || '<id>'}</Code></Text>
              </Paper>
              {message && <Text size="sm" c={message.startsWith('Saved') || message.startsWith('Copied') || message.startsWith('Deleted') ? 'green' : 'red'}>{message}</Text>}
              <Group justify="space-between">
                <Button color="red" variant="light" leftSection={<IconTrash size={16} />} disabled={!canEdit || !selectedId || !draft.set} loading={busy} onClick={() => void remove()}>Delete coordinates</Button>
                <Button disabled={!canEdit || !draft.id.trim() || !(draft.world || '').trim()} loading={busy} onClick={() => void save()}>
                  {draft.set ? 'Save location' : 'Set location'}
                </Button>
              </Group>
            </Stack>
          </Paper>
        </SimpleGrid>
      </Stack>
    </Box>
  );
}
