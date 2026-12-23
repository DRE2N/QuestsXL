import { useMemo, useState } from 'react';
import { ActionIcon, Alert, Badge, Box, Button, Code, Group, NumberInput, Paper, ScrollArea, Select, SimpleGrid, Stack, Switch, Tabs, Text, Title, TextInput, Textarea, Tooltip } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';
import type { AssetCatalog } from '../../api/types';

type Data = Record<string, any>;
type Path = Array<string | number>;

const ID = /^[a-z0-9_]{1,40}$/;

/** Editor for plugins/QuestsXL/worldPoints.yml. Mirrors WorldPointsConfig.validate. */
export function WorldPointsWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; assets?: AssetCatalog; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const titles: Data[] = Array.isArray(data.titles) ? data.titles : [];
  const towers: Record<string, Data> = isMap(data.watchtowers) ? data.watchtowers : {};
  const courses: Record<string, Data> = isMap(data.courses) ? data.courses : {};
  const hints = parsed.error ? [] : validate(titles, towers, courses);

  // Edit through the YAML document so the comments in the file survive.
  const setIn = (path: Path, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    if (value === undefined) doc.deleteIn(path);
    else doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };

  return (
    <ScrollArea h="calc(100vh - 54px)">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'worldPoints.yml'}</Title>
            <Text c="dimmed" size="sm">Watchtowers, flight and riding courses, explorer titles</Text>
          </Box>
          <Group gap="xs">
            <Badge variant="outline">QuestsXL</Badge>
            <Badge color={hints.length === 0 ? 'green' : 'red'} variant="light">{hints.length === 0 ? 'valid' : `${hints.length} problems`}</Badge>
          </Group>
        </Group>
        {parsed.error && <Paper p="md" withBorder><Text c="red" fw={700}>YAML could not be parsed.</Text><Text size="sm">{parsed.error}</Text></Paper>}
        <Tabs defaultValue="towers" className="centerTabs">
          <Tabs.List>
            <Tabs.Tab value="towers">Watchtowers</Tabs.Tab>
            <Tabs.Tab value="courses">Courses</Tabs.Tab>
            <Tabs.Tab value="titles">Explorer titles</Tabs.Tab>
            <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
          </Tabs.List>
          {hints.length > 0 && <Alert mt="md" color="red" variant="light" title="Problems">{hints.map((hint) => <Text key={hint} size="sm">{hint}</Text>)}</Alert>}
          <Tabs.Panel value="towers" pt="md">
            <Stack gap="md">
              <Alert variant="light" title="How it works">
                Reaching the top gives a mastery point once, unlocks the waypoint and labels undiscovered places, other towers and course starts on the horizon.
                Stand at the top and run <Code>/q worldpoint tower set &lt;id&gt;</Code>. That also creates the waypoint.
              </Alert>
              {Object.entries(towers).map(([id, tower]) => (
                <Entry key={id} id={id} entry={tower} path={['watchtowers', id]} disabled={disabled} setIn={setIn}>
                  <TextInput label="Position" description="x, y, z" value={tower?.position ?? ''} disabled={disabled} onChange={(event) => setIn(['watchtowers', id, 'position'], event.currentTarget.value)} />
                  <TextInput label="Waypoint" description="Respawn point unlocked here. Empty for none." value={tower?.respawnPoint ?? ''} disabled={disabled} onChange={(event) => setIn(['watchtowers', id, 'respawnPoint'], event.currentTarget.value || undefined)} />
                  <Numeric label="Radius" description="How close counts as reached, in blocks." value={tower?.radius ?? 4} min={1} max={20} disabled={disabled} onChange={(value) => setIn(['watchtowers', id, 'radius'], value)} />
                  <Numeric label="View distance" description="Places this close are revealed, in blocks." value={tower?.panorama ?? 500} min={50} max={2000} disabled={disabled} onChange={(value) => setIn(['watchtowers', id, 'panorama'], value)} />
                </Entry>
              ))}
              {Object.keys(towers).length === 0 && <Text c="dimmed">No watchtowers yet. Create the first one in-game.</Text>}
            </Stack>
          </Tabs.Panel>
          <Tabs.Panel value="courses" pt="md">
            <Stack gap="md">
              <Alert variant="light" title="How it works">
                Finishing gives one mastery point, finishing within the good time another. Each counts once. Set the rings in-game:
                {' '}<Code>/q worldpoint course create &lt;id&gt; &lt;flight|ride&gt;</Code>, then <Code>course gate &lt;id&gt;</Code> for every further ring.
                A new course stays closed until you open it.
              </Alert>
              {Object.entries(courses).map(([id, course]) => (
                <Entry key={id} id={id} entry={course} path={['courses', id]} disabled={disabled} setIn={setIn}>
                  <Select label="Type" data={[{ value: 'FLIGHT', label: 'Flight, with the glider' }, { value: 'RIDE', label: 'Riding, on a horse' }]} value={String(course?.type ?? '').toUpperCase() || null} disabled={disabled} allowDeselect={false} onChange={(value) => value && setIn(['courses', id, 'type'], value)} />
                  <Numeric label="Ring radius" description="In blocks." value={course?.radius ?? 6} min={2} max={30} disabled={disabled} onChange={(value) => setIn(['courses', id, 'radius'], value)} />
                  <Numeric label="Good time" description="Seconds for the second mastery point." value={course?.goodSeconds ?? 60} min={5} max={1800} disabled={disabled} onChange={(value) => setIn(['courses', id, 'goodSeconds'], Math.round(value))} />
                  <Numeric label="Time limit" description="The attempt ends after this many seconds." value={course?.maxSeconds ?? 180} min={6} max={1800} disabled={disabled} onChange={(value) => setIn(['courses', id, 'maxSeconds'], Math.round(value))} />
                  <Gates value={Array.isArray(course?.gates) ? course.gates.map(String) : []} disabled={disabled} onChange={(gates) => setIn(['courses', id, 'gates'], gates)} />
                </Entry>
              ))}
              {Object.keys(courses).length === 0 && <Text c="dimmed">No courses yet. Create the first one in-game.</Text>}
            </Stack>
          </Tabs.Panel>
          <Tabs.Panel value="titles" pt="md">
            <Stack gap="md">
              <Text size="sm" c="dimmed">Every found place, climbed watchtower and finished course counts as one discovery. Keep the list sorted.</Text>
              {titles.map((title, index) => (
                <Group key={index} align="flex-end" wrap="nowrap">
                  <Numeric label="From discoveries" value={title?.from ?? 0} min={0} max={10000} disabled={disabled} onChange={(value) => setIn(['titles', index, 'from'], Math.round(value))} />
                  <TextInput flex={1} label="Name (English)" value={title?.name?.en ?? ''} disabled={disabled} onChange={(event) => setIn(['titles', index, 'name', 'en'], event.currentTarget.value)} />
                  <TextInput flex={1} label="Name (German)" value={title?.name?.de ?? ''} disabled={disabled} onChange={(event) => setIn(['titles', index, 'name', 'de'], event.currentTarget.value)} />
                  <Tooltip label="Remove title"><ActionIcon aria-label="Remove title" mb={4} color="red" variant="subtle" disabled={disabled} onClick={() => setIn(['titles', index], undefined)}>✕</ActionIcon></Tooltip>
                </Group>
              ))}
              <Group><Button variant="light" disabled={disabled} onClick={() => setIn(['titles'], [...titles, { from: Number(titles.at(-1)?.from ?? -10) + 10, name: { en: 'New title', de: 'Neuer Titel' } }])}>Add title</Button></Group>
            </Stack>
          </Tabs.Panel>
          <Tabs.Panel value="yaml" pt="md">
            <RawYamlEditor value={yaml} disabled={disabled} minRows={20} onChange={onYamlChange} />
          </Tabs.Panel>
        </Tabs>
      </Box>
    </ScrollArea>
  );
}

function Entry({ id, entry, path, disabled, setIn, children }: { id: string; entry: Data; path: Path; disabled: boolean; setIn: (path: Path, value: unknown) => void; children: React.ReactNode }) {
  return (
    <Paper p="md" withBorder className="slotBox">
      <Stack gap="sm">
        <Group justify="space-between">
          <Group gap="xs"><Badge>{id}</Badge><Text fw={700}>{entry?.name?.en || id}</Text><Text size="sm" c="dimmed">{entry?.world}</Text></Group>
          <Group gap="xs">
            <Switch label="Open to players" checked={entry?.enabled !== false} disabled={disabled} onChange={(event) => setIn([...path, 'enabled'], event.currentTarget.checked)} />
            <Tooltip label="Remove"><ActionIcon aria-label={`Remove ${id}`} color="red" variant="subtle" disabled={disabled} onClick={() => setIn(path, undefined)}>✕</ActionIcon></Tooltip>
          </Group>
        </Group>
        <SimpleGrid cols={{ base: 1, md: 2 }}>
          <TextInput label="Name (English)" value={entry?.name?.en ?? ''} disabled={disabled} onChange={(event) => setIn([...path, 'name', 'en'], event.currentTarget.value)} />
          <TextInput label="Name (German)" value={entry?.name?.de ?? ''} disabled={disabled} onChange={(event) => setIn([...path, 'name', 'de'], event.currentTarget.value)} />
          {children}
        </SimpleGrid>
      </Stack>
    </Paper>
  );
}

function Numeric({ onChange, ...props }: { label: string; description?: string; value: number; min: number; max: number; disabled: boolean; onChange: (value: number) => void }) {
  return <NumberInput {...props} onChange={(value) => typeof value === 'number' && onChange(value)} />;
}

/** One ring per line. Kept as a draft while typing, so half-finished lines are not cleaned away. */
function Gates({ value, disabled, onChange }: { value: string[]; disabled: boolean; onChange: (gates: string[]) => void }) {
  const [draft, setDraft] = useState<string | null>(null);
  return (
    <Textarea label={`Rings (${value.length})`} description="One per line as x, y, z. The first starts the course, the last ends it." autosize minRows={3} maxRows={16}
      value={draft ?? value.join('\n')} disabled={disabled} onChange={(event) => setDraft(event.currentTarget.value)}
      onBlur={() => {
        if (draft !== null) onChange(draft.split('\n').map((line) => line.trim()).filter(Boolean));
        setDraft(null);
      }} />
  );
}

function validate(titles: Data[], towers: Record<string, Data>, courses: Record<string, Data>): string[] {
  const hints: string[] = [];
  let last = -1;
  titles.forEach((title, index) => {
    const from = title?.from;
    if (typeof from !== 'number' || from < 0) hints.push(`Title ${index + 1} needs a number of discoveries.`);
    else if (from <= last) hints.push(`Title ${index + 1} must need more discoveries than the one before it.`);
    else last = from;
    if (!named(title)) hints.push(`Title ${index + 1} needs an English and a German name.`);
  });
  for (const [id, tower] of Object.entries(towers)) {
    const where = `Watchtower ${id}: `;
    common(where, id, tower, hints);
    if (!isPosition(tower?.position)) hints.push(`${where}the position must look like x, y, z.`);
    range(where, 'radius', tower?.radius ?? 4, 1, 20, hints);
    range(where, 'view distance', tower?.panorama ?? 500, 50, 2000, hints);
  }
  for (const [id, course] of Object.entries(courses)) {
    const where = `Course ${id}: `;
    common(where, id, course, hints);
    if (!['FLIGHT', 'RIDE'].includes(String(course?.type ?? '').toUpperCase())) hints.push(`${where}choose flight or riding.`);
    range(where, 'ring radius', course?.radius ?? 6, 2, 30, hints);
    const gates: unknown[] = Array.isArray(course?.gates) ? course.gates : [];
    gates.forEach((gate, index) => { if (!isPosition(gate)) hints.push(`${where}ring ${index + 1} must look like x, y, z.`); });
    if (course?.enabled !== false && gates.length < 2) hints.push(`${where}an open course needs at least 2 rings.`);
    const good = Number(course?.goodSeconds ?? 0);
    const max = Number(course?.maxSeconds ?? 0);
    if (good < 5) hints.push(`${where}the good time must be at least 5 seconds.`);
    if (max <= good || max > 1800) hints.push(`${where}the time limit must be longer than the good time and at most 1800 seconds.`);
  }
  return hints;
}

function common(where: string, id: string, entry: Data, hints: string[]) {
  if (!ID.test(id)) hints.push(`${where}the ID may only use a-z, 0-9 and _, up to 40 characters.`);
  if (!named(entry)) hints.push(`${where}needs an English and a German name.`);
  if (!String(entry?.world ?? '').trim()) hints.push(`${where}the world is missing.`);
}

function range(where: string, label: string, value: unknown, min: number, max: number, hints: string[]) {
  if (typeof value !== 'number' || value < min || value > max) hints.push(`${where}${label} must be between ${min} and ${max}.`);
}

function named(entry: Data): boolean {
  return Boolean(String(entry?.name?.en ?? '').trim() && String(entry?.name?.de ?? '').trim());
}

function isPosition(value: unknown): boolean {
  const parts = String(value ?? '').split(',');
  return parts.length === 3 && parts.every((part) => part.trim() !== '' && Number.isFinite(Number(part)));
}

function isMap(value: unknown): value is Data {
  return Boolean(value) && typeof value === 'object' && !Array.isArray(value);
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const doc = parseDocument(yaml || '{}');
    if (doc.errors.length > 0) return { data: {}, error: doc.errors[0].message };
    const parsed = doc.toJS();
    return { data: isMap(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
