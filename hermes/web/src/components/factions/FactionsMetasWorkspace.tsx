import { useMemo, useState } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Group, NumberInput, Paper, ScrollArea, Select, SimpleGrid, Stack, Switch, Tabs, TagsInput, Text, Title, TextInput, Tooltip } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;

const ALLIANCES = [
  { value: '-1', label: 'Neutral ground' },
  { value: '0', label: 'Alliance 0 (red)' },
  { value: '1', label: 'Alliance 1 (green)' },
  { value: '2', label: 'Alliance 2 (blue)' }
];
const COLORS: Record<string, string> = { '-1': 'gray', '0': 'red', '1': 'green', '2': 'blue' };
const TIME = /^([01]\d|2[0-3]):[0-5]\d$/;
const ID = /^[a-z0-9_]+$/;
const EVENT_ID = /^[a-zA-Z0-9_-]+$/;

/**
 * Editor for plugins/Factions/war/metas.yml: the world-boss timetable.
 * Mirrors MetaTimetableConfig.validate; Hermes additionally checks that each event exists.
 */
export function FactionsMetasWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const metas: Record<string, Data> = data.metas && typeof data.metas === 'object' ? data.metas : {};
  const hints = validate(data);
  const [newId, setNewId] = useState('');

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: Array<string>, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    if (value === undefined) doc.deleteIn(path);
    else doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };
  const addMeta = () => {
    if (!ID.test(newId) || metas[newId]) return;
    setIn(['metas', newId], { name: { en: newId, de: '' }, alliance: -1, event: '', durationMinutes: 75, times: ['18:00'] });
    setNewId('');
  };

  return (
    <ScrollArea h="calc(100vh - 54px)">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'metas.yml'}</Title>
            <Text c="dimmed" size="sm">World bosses on a timetable</Text>
          </Box>
          <Group gap="xs">
            <Badge variant="outline">Factions</Badge>
            <Badge color={hints.length === 0 ? 'green' : 'red'} variant="light">{hints.length === 0 ? 'valid' : `${hints.length} problems`}</Badge>
          </Group>
        </Group>
        {parsed.error && <Paper p="md" withBorder><Text c="red" fw={700}>YAML could not be parsed.</Text><Text size="sm">{parsed.error}</Text></Paper>}
        {!parsed.error && (
          <Tabs defaultValue="timetable" className="centerTabs">
            <Tabs.List>
              <Tabs.Tab value="timetable">Timetable</Tabs.Tab>
              <Tabs.Tab value="editor">Editor</Tabs.Tab>
              <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
            </Tabs.List>
            <Tabs.Panel value="timetable" pt="md">
              <Timetable data={data} metas={metas} />
            </Tabs.Panel>
            <Tabs.Panel value="editor" pt="md">
              <Stack gap="md">
                {hints.length > 0 && <Alert color="red" variant="light" title="Problems">{hints.map((hint) => <Text key={hint} size="sm">{hint}</Text>)}</Alert>}
                <Alert variant="light" title="How it works">Each meta starts a QuestsXL event at fixed times (server time, Europe/Berlin). Use the first event of an event chain so the run continues into the boss. Scheduled events no longer start when players walk by. Players see the next start in the sidebar and all starts with /timetable.</Alert>
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Switch label="Timetable active" checked={data.enabled !== false} disabled={disabled} onChange={(event) => setIn(['enabled'], event.currentTarget.checked)} />
                    <Switch label="Skip war nights" description="Starts whose run would overlap a war phase with PvP are skipped." checked={data.skipWarNights !== false} disabled={disabled}
                      onChange={(event) => setIn(['skipWarNights'], event.currentTarget.checked)} />
                    <SimpleGrid cols={{ base: 1, md: 3 }}>
                      <NumberInput label="Announce before start (minutes)" description="0 turns the chat announcement off." value={Number(data.announceMinutes ?? 10)} min={0} max={60}
                        allowDecimal={false} disabled={disabled} onChange={(value) => setIn(['announceMinutes'], Math.floor(Number(value || 0)))} />
                    </SimpleGrid>
                  </Stack>
                </Paper>
                {Object.entries(metas).map(([id, meta]) => (
                  <Paper key={id} p="md" withBorder className="slotBox">
                    <Stack gap="sm">
                      <Group justify="space-between">
                        <Group gap="xs"><Badge color={COLORS[String(meta?.alliance ?? -1)] ?? 'gray'}>{id}</Badge><Text fw={700}>{meta?.name?.en || id}</Text></Group>
                        <Tooltip label="Remove meta"><ActionIcon color="red" variant="subtle" disabled={disabled} onClick={() => setIn(['metas', id], undefined)}>✕</ActionIcon></Tooltip>
                      </Group>
                      <SimpleGrid cols={{ base: 1, md: 2 }}>
                        <TextInput label="Name (English)" value={meta?.name?.en ?? ''} disabled={disabled} onChange={(event) => setIn(['metas', id, 'name', 'en'], event.currentTarget.value)} />
                        <TextInput label="Name (German)" value={meta?.name?.de ?? ''} disabled={disabled} onChange={(event) => setIn(['metas', id, 'name', 'de'], event.currentTarget.value)} />
                        <Select label="Hosted by" description="Every alliance has at most one meta." data={ALLIANCES} value={String(meta?.alliance ?? -1)} disabled={disabled} allowDeselect={false}
                          onChange={(value) => setIn(['metas', id, 'alliance'], Number(value ?? -1))} />
                        <TextInput label="QuestsXL event" description="The first event of the chain." value={meta?.event ?? ''} disabled={disabled}
                          onChange={(event) => setIn(['metas', id, 'event'], event.currentTarget.value.trim())} />
                        <NumberInput label="Duration (minutes)" description="Start times must be at least this far apart." value={Number(meta?.durationMinutes ?? 75)} min={15} max={180}
                          allowDecimal={false} disabled={disabled} onChange={(value) => setIn(['metas', id, 'durationMinutes'], Math.floor(Number(value || 15)))} />
                        <TagsInput label="Start times" description="HH:mm, press Enter after each." value={Array.isArray(meta?.times) ? meta.times.map(String) : []} disabled={disabled}
                          onChange={(value) => setIn(['metas', id, 'times'], [...new Set(value.map((time) => time.trim()))].sort())} />
                      </SimpleGrid>
                    </Stack>
                  </Paper>
                ))}
                <Group>
                  <TextInput placeholder="new_meta_id" value={newId} disabled={disabled} onChange={(event) => setNewId(event.currentTarget.value.toLowerCase())}
                    error={newId && !ID.test(newId) ? 'Lowercase letters, digits and underscores' : newId && metas[newId] ? 'Already exists' : undefined} />
                  <Button disabled={disabled || !ID.test(newId) || Boolean(metas[newId])} onClick={addMeta}>Add meta</Button>
                </Group>
              </Stack>
            </Tabs.Panel>
            <Tabs.Panel value="yaml" pt="md">
              <RawYamlEditor value={yaml} disabled={disabled} minRows={16} onChange={onYamlChange} />
            </Tabs.Panel>
          </Tabs>
        )}
      </Box>
    </ScrollArea>
  );
}

/** A 24-hour strip per meta, showing when each run starts and how long it lasts. */
function Timetable({ data, metas }: { data: Data; metas: Record<string, Data> }) {
  const entries = Object.entries(metas);
  if (data.enabled === false) return <Alert variant="light">The timetable is turned off.</Alert>;
  if (entries.length === 0) return <Alert variant="light">No metas yet. Add one in the Editor tab.</Alert>;
  const all = entries.flatMap(([id, meta]) => (Array.isArray(meta?.times) ? meta.times : []).filter((time: unknown) => TIME.test(String(time)))
    .map((time: string) => ({ id, meta, time, minute: toMinutes(time) }))).sort((a, b) => a.minute - b.minute);
  return (
    <Stack gap="md">
      <Paper p="md" withBorder className="slotBox">
        <Group gap={0} mb={4} wrap="nowrap">
          <Box w={180} />
          <Box style={{ flex: 1, position: 'relative', height: 16 }}>
            {[0, 3, 6, 9, 12, 15, 18, 21].map((hour) => (
              <Text key={hour} size="xs" c="dimmed" style={{ position: 'absolute', left: `${(hour / 24) * 100}%` }}>{String(hour).padStart(2, '0')}:00</Text>
            ))}
          </Box>
        </Group>
        {entries.map(([id, meta]) => {
          const duration = Number(meta?.durationMinutes ?? 75);
          const color = COLORS[String(meta?.alliance ?? -1)] ?? 'gray';
          return (
            <Group key={id} gap={0} mb={6} wrap="nowrap">
              <Text w={180} size="sm" truncate>{meta?.name?.en || id}</Text>
              <Box style={{ flex: 1, position: 'relative', height: 22, background: 'var(--mantine-color-default-hover)', borderRadius: 4 }}>
                {(Array.isArray(meta?.times) ? meta.times : []).filter((time: unknown) => TIME.test(String(time))).map((time: string) => {
                  const start = toMinutes(time);
                  return (
                    <Tooltip key={time} label={`${time} – ${fromMinutes(start + duration)}`}>
                      <Box style={{ position: 'absolute', left: `${(start / 1440) * 100}%`, width: `${(Math.min(duration, 1440 - start) / 1440) * 100}%`, top: 2, bottom: 2,
                        background: `var(--mantine-color-${color}-6)`, borderRadius: 3 }} />
                    </Tooltip>
                  );
                })}
              </Box>
            </Group>
          );
        })}
        <Text size="xs" c="dimmed" mt="xs">{data.skipWarNights !== false ? 'Runs that overlap a war phase with PvP are skipped in game.' : 'Runs also start during war nights.'}</Text>
      </Paper>
      <Paper p="md" withBorder className="slotBox">
        <Text fw={700} mb="xs">Daily order</Text>
        {all.map((entry) => (
          <Group key={`${entry.id}-${entry.time}`} gap="sm">
            <Text size="sm" ff="monospace">{entry.time}</Text>
            <Badge size="sm" color={COLORS[String(entry.meta?.alliance ?? -1)] ?? 'gray'} variant="light">{ALLIANCES.find((option) => option.value === String(entry.meta?.alliance ?? -1))?.label}</Badge>
            <Text size="sm">{entry.meta?.name?.en || entry.id}</Text>
          </Group>
        ))}
      </Paper>
    </Stack>
  );
}

function validate(data: Data): string[] {
  const hints: string[] = [];
  for (const key of ['enabled', 'skipWarNights']) {
    if (data[key] !== undefined && typeof data[key] !== 'boolean') hints.push(`${key} must be true or false.`);
  }
  const announce = data.announceMinutes;
  if (announce !== undefined && (!Number.isInteger(announce) || announce < 0 || announce > 60)) hints.push('announceMinutes must be a whole number between 0 and 60.');
  const metas = data.metas;
  if (metas === undefined || metas === null) return hints;
  if (typeof metas !== 'object' || Array.isArray(metas)) return [...hints, 'metas must be a mapping.'];
  const events = new Set<string>();
  const alliances = new Map<number, string>();
  for (const [id, meta] of Object.entries<Data>(metas)) {
    const where = `metas.${id}`;
    if (!ID.test(id)) hints.push(`${where}: id may only contain lowercase letters, digits and underscores.`);
    if (!meta || typeof meta !== 'object') { hints.push(`${where} must be a section.`); continue; }
    if (!String(meta.name?.en ?? '').trim()) hints.push(`${where}.name.en is required.`);
    const event = String(meta.event ?? '');
    if (!EVENT_ID.test(event)) hints.push(`${where}.event must be a QuestsXL event ID.`);
    else if (events.has(event)) hints.push(`${where}.event '${event}' is already used by another meta.`);
    else events.add(event);
    const alliance = meta.alliance ?? -1;
    if (!Number.isInteger(alliance) || alliance < -1) hints.push(`${where}.alliance must be an alliance ID or -1 for neutral ground.`);
    else if (alliance >= 0) {
      if (alliances.has(alliance)) hints.push(`${where}: alliance ${alliance} already has the meta ${alliances.get(alliance)}.`);
      else alliances.set(alliance, id);
    }
    const duration = meta.durationMinutes ?? 75;
    if (!Number.isInteger(duration) || duration < 15 || duration > 180) hints.push(`${where}.durationMinutes must be a whole number between 15 and 180.`);
    const times: string[] = Array.isArray(meta.times) ? meta.times.map(String) : [];
    if (times.length === 0) hints.push(`${where}.times needs at least one start time (HH:mm).`);
    const valid = times.filter((time) => {
      if (!TIME.test(time)) hints.push(`${where}.times: '${time}' is not a time like 18:30.`);
      return TIME.test(time);
    }).map(toMinutes).sort((a, b) => a - b);
    for (let i = 1; i < valid.length; i++) {
      if (valid[i] === valid[i - 1]) hints.push(`${where}.times: ${fromMinutes(valid[i])} is listed twice.`);
      else if (Number.isInteger(duration) && valid[i] - valid[i - 1] < duration) hints.push(`${where}.times: ${fromMinutes(valid[i - 1])} and ${fromMinutes(valid[i])} are closer than the duration of ${duration} minutes.`);
    }
  }
  return hints;
}

function toMinutes(time: string): number {
  const [hours, minutes] = time.split(':').map(Number);
  return hours * 60 + minutes;
}

function fromMinutes(total: number): string {
  const wrapped = ((total % 1440) + 1440) % 1440;
  return `${String(Math.floor(wrapped / 60)).padStart(2, '0')}:${String(wrapped % 60).padStart(2, '0')}`;
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
