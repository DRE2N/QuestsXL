import { useDeferredValue, useEffect, useRef, useState } from 'react';
import {
  Alert,
  Badge,
  Box,
  Button,
  Checkbox,
  Group,
  Modal,
  NumberInput,
  Paper,
  ScrollArea,
  Select,
  SimpleGrid,
  Stack,
  Table,
  Text, Title,
  TextInput
} from '@mantine/core';
import { IconCalculator, IconRefresh, IconScale, IconTransform } from '@tabler/icons-react';
import { parseDocument } from 'yaml';
import { api } from '../../api/client';
import { InsightsLink } from '../insights/InsightsLink';
import type { BalanceCatalog, BalanceEdit, BalanceRow, BalanceSnapshot } from '../../api/types';

type ContentAccess = {
  load: (type: string, path: string) => Promise<{ yaml: string; baseYaml: string; path: string; type: string }>;
  update: (type: string, path: string, yaml: string) => void;
};

type Overlay = { type: string; path: string; yaml: string; baseYaml: string };

export function BalanceWorkspace({ canEdit, contentAccess, overlays }: {
  canEdit: boolean;
  contentAccess: ContentAccess;
  overlays: Overlay[];
}) {
  const [catalog, setCatalog] = useState<BalanceCatalog | null>(null);
  const [snapshot, setSnapshot] = useState<BalanceSnapshot | null>(null);
  const [profile, setProfile] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [search, setSearch] = useState('');
  const [plugin, setPlugin] = useState('');
  const [kind, setKind] = useState('');
  const [side, setSide] = useState('');
  const [modeled, setModeled] = useState('');
  const [level, setLevel] = useState('');
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [draftValues, setDraftValues] = useState<Record<string, number>>({});
  const [bulkMode, setBulkMode] = useState<'percent' | 'absolute'>('percent');
  const [bulkValue, setBulkValue] = useState(10);
  const [reviewOpen, setReviewOpen] = useState(false);
  const [cursor, setCursor] = useState('');
  const [cursorHistory, setCursorHistory] = useState<string[]>([]);
  const requestSequence = useRef(0);
  const deferredSearch = useDeferredValue(search);

  const loadCatalog = async () => {
    setLoading(true);
    setError('');
    try {
      const nextCatalog = await api<BalanceCatalog>('/api/balance/catalog');
      setCatalog(nextCatalog);
      const nextProfile = profile || nextCatalog.profiles[0]?.id || '';
      setProfile(nextProfile);
    } catch (nextError) {
      setError(nextError instanceof Error ? nextError.message : 'Could not load the balance catalog.');
    } finally {
      setLoading(false);
    }
  };

  const loadSnapshot = async (profileId: string, pageCursor: string) => {
    if (!profileId) return;
    const request = ++requestSequence.current;
    setLoading(true);
    setError('');
    try {
      const parameters = new URLSearchParams({ profile: profileId, limit: '100' });
      if (pageCursor) parameters.set('cursor', pageCursor);
      if (plugin) parameters.set('plugin', plugin);
      if (kind) parameters.set('kind', kind);
      if (side) parameters.set('side', side);
      if (level) parameters.set('level', level);
      if (modeled) parameters.set('modeled', modeled);
      if (deferredSearch) parameters.set('search', deferredSearch);
      const next = await api<BalanceSnapshot>(`/api/balance/snapshot?${parameters}`);
      if (request !== requestSequence.current) return;
      setSnapshot(next);
      setDraftValues({});
    } catch (nextError) {
      if (request !== requestSequence.current) return;
      setError(nextError instanceof Error ? nextError.message : 'Could not build the balance snapshot.');
    } finally {
      if (request === requestSequence.current) setLoading(false);
    }
  };

  const preview = async () => {
    setLoading(true);
    setError('');
    try {
      const result = await api<{ after: BalanceRow[]; warnings: Array<{ source: string; message: string }> }>('/api/balance/preview', {
        method: 'POST',
        body: JSON.stringify({ profile, items: overlays.map(({ type, path, yaml }) => ({ type, path, yaml })) })
      });
      setSnapshot((current) => current ? { ...current, rows: result.after, warnings: result.warnings } : current);
      setDraftValues({});
    } catch (nextError) {
      setError(nextError instanceof Error ? nextError.message : 'Could not preview staged balance changes.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void loadCatalog();
  }, []);
  useEffect(() => {
    setCursor('');
    setCursorHistory([]);
    setSelected(new Set());
  }, [profile, plugin, kind, side, level, modeled, deferredSearch]);
  useEffect(() => {
    if (profile) void loadSnapshot(profile, cursor);
  }, [profile, plugin, kind, side, level, modeled, deferredSearch, cursor]);

  const rows = snapshot?.rows || [];
  const visibleAverage = rows.length ? rows.reduce((sum, row) => sum + valueFor(row, draftValues), 0) / rows.length : 0;
  const selectedRows = rows.filter((row) => selected.has(row.id) && row.editable && row.edit);

  const stageUpdates = async (updates: Array<{ row: BalanceRow; value: number }>) => {
    const grouped = new Map<string, Array<{ row: BalanceRow; value: number }>>();
    for (const update of updates) {
      const key = `${update.row.type}:${update.row.path}`;
      grouped.set(key, [...(grouped.get(key) || []), update]);
    }
    for (const group of grouped.values()) {
      const first = group[0].row;
      const content = await contentAccess.load(first.type, first.path);
      const document = parseDocument(content.yaml);
      for (const update of group) {
        if (update.row.edit) patchDocument(document, update.row.edit, update.value);
      }
      contentAccess.update(first.type, first.path, document.toString({ lineWidth: 0 }));
    }
    setDraftValues((current) => {
      const next = { ...current };
      updates.forEach(({ row, value }) => { next[row.id] = value; });
      return next;
    });
  };

  const applyBulk = async () => {
    if (!selectedRows.length) return;
    const updates = selectedRows.map((row) => ({
      row,
      value: bulkMode === 'percent'
        ? valueFor(row, draftValues) * (1 + bulkValue / 100)
        : valueFor(row, draftValues) + bulkValue
    }));
    await stageUpdates(updates);
  };

  const plugins = unique((catalog?.contentTypes || []).map((item) => item.plugin));
  const kinds = unique((catalog?.contentTypes || []).map((item) => item.kind));
  const levels = Array.from(new Set((catalog?.profiles || []).map((item) => item.level)))
    .sort((left, right) => left - right)
    .map((value) => ({ value: String(value), label: String(value) }));
  const allVisibleSelected = selectedRows.length > 0
    && rows.filter((row) => row.editable && row.edit).every((row) => selected.has(row.id));

  const nextPage = () => {
    const nextCursor = snapshot?.nextCursor || '';
    if (!nextCursor) return;
    setCursorHistory((current) => [...current, cursor]);
    setCursor(nextCursor);
    setSelected(new Set());
  };

  const previousPage = () => {
    if (!cursorHistory.length) return;
    const previous = cursorHistory[cursorHistory.length - 1];
    setCursorHistory((current) => current.slice(0, -1));
    setCursor(previous);
    setSelected(new Set());
  };

  return (
    <Box p="lg">
      <Group justify="space-between" mb="md">
        <Box>
          <Group gap="xs"><IconScale size={22} /><Title order={2}>Combat Balance</Title></Group>
          <Text c="dimmed" size="sm">Cross-file Spellbook, Aether, Hecate, and Hephaestus values</Text>
        </Box>
        <Group gap="xs">
          <Badge variant="light">{rows.length} loaded</Badge>
          <Badge variant="light" color={overlays.length ? 'yellow' : 'gray'}>{overlays.length} staged files</Badge>
          <Button variant="light" leftSection={<IconCalculator size={16} />} onClick={preview} disabled={loading}>Preview staged</Button>
          <Button variant="subtle" leftSection={<IconRefresh size={16} />} onClick={() => {
            void loadCatalog();
            if (profile) void loadSnapshot(profile, cursor);
          }} disabled={loading}>Refresh</Button>
        </Group>
      </Group>

      {error && <Alert color="red" mb="md">{error}</Alert>}
      {catalog?.warnings?.map((warning, index) => (
        <Alert key={`${warning.source}-${index}`} color="yellow" mb="xs" title={warning.source}>{warning.message}</Alert>
      ))}

      <Paper p="md" withBorder mb="md">
        <SimpleGrid cols={{ base: 2, md: 4, xl: 7 }} spacing="md">
          <Select label="Profile" value={profile} data={(catalog?.profiles || []).map((item) => ({ value: item.id, label: item.label }))}
                  onChange={(value) => setProfile(value || '')} />
          <TextInput label="Search" placeholder="File or content ID…" value={search} onChange={(event) => setSearch(event.currentTarget.value)} />
          <Select label="Plugin" clearable value={plugin} data={plugins} onChange={(value) => setPlugin(value || '')} />
          <Select label="Kind" clearable value={kind} data={kinds} onChange={(value) => setKind(value || '')} />
          <Select label="Target" clearable value={side} data={[{ value: 'players', label: 'PvP / players' }, { value: 'entities', label: 'PvE / mobs' }]} onChange={(value) => setSide(value || '')} />
          <Select label="Level" clearable value={level} data={levels} onChange={(value) => setLevel(value || '')} />
          <Select label="Model" clearable value={modeled} data={[{ value: 'modeled', label: 'Modeled' }, { value: 'unmodeled', label: 'Unmodeled' }]} onChange={(value) => setModeled(value || '')} />
        </SimpleGrid>
      </Paper>

      <Paper p="sm" withBorder mb="md">
        <Group align="end">
          <Select label="Bulk operation" value={bulkMode} data={[{ value: 'percent', label: 'Scale by percent' }, { value: 'absolute', label: 'Add value' }]}
                  onChange={(value) => setBulkMode((value || 'percent') as 'percent' | 'absolute')} />
          <NumberInput label={bulkMode === 'percent' ? 'Percent' : 'Amount'} value={bulkValue} onChange={(value) => setBulkValue(Number(value) || 0)} />
          <Button leftSection={<IconTransform size={16} />} disabled={!canEdit || !selectedRows.length} onClick={applyBulk}>
            Apply to {selectedRows.length}
          </Button>
          <Button variant="light" disabled={!overlays.length} onClick={() => setReviewOpen(true)}>Review staged files</Button>
          <Text size="sm" c="dimmed">Loaded-page average: {format(visibleAverage)}</Text>
        </Group>
      </Paper>

      <Paper withBorder>
        <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px) - 271px)">
          <Table striped highlightOnHover stickyHeader miw={900}>
            <Table.Thead>
              <Table.Tr>
                <Table.Th>
                  <Checkbox checked={allVisibleSelected} onChange={(event) => {
                    const next = new Set(selected);
                    rows.filter((row) => row.editable && row.edit).forEach((row) => event.currentTarget.checked ? next.add(row.id) : next.delete(row.id));
                    setSelected(next);
                  }} />
                </Table.Th>
                <Table.Th>Content</Table.Th>
                <Table.Th>Field</Table.Th>
                <Table.Th>Target / level</Table.Th>
                <Table.Th>Value</Table.Th>
                <Table.Th>Derived</Table.Th>
                <Table.Th>Cohort delta</Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {rows.map((row) => {
                const value = valueFor(row, draftValues);
                return (
                  <Table.Tr key={row.id}>
                    <Table.Td><Checkbox disabled={!row.editable || !row.edit} checked={selected.has(row.id)} onChange={(event) => {
                      const next = new Set(selected);
                      event.currentTarget.checked ? next.add(row.id) : next.delete(row.id);
                      setSelected(next);
                    }} /></Table.Td>
                    <Table.Td>
                      <Text size="sm" fw={600}>{row.path}</Text>
                      <Group gap={4}><Badge size="xs" variant="outline">{row.plugin}</Badge><Badge size="xs" variant="light">{row.kind}</Badge><Text size="xs" c="dimmed">{row.group}</Text><InsightsLink type={row.type} path={row.path} /></Group>
                    </Table.Td>
                    <Table.Td>
                      <Text size="sm">{row.label}</Text>
                      <Text size="xs" c="dimmed" ff="monospace">{row.field}</Text>
                      {!row.modeled && <Badge size="xs" color="gray">unmodeled</Badge>}
                      {row.outlier && <Badge size="xs" color="yellow" ml={4}>outlier</Badge>}
                    </Table.Td>
                    <Table.Td><Text size="sm">{row.side === 'players' ? 'PvP' : row.side === 'entities' ? 'PvE' : 'Both'}{row.level != null ? ` · L${row.level}` : ''}</Text></Table.Td>
                    <Table.Td miw={150}>
                      <NumberInput value={value} decimalScale={3} disabled={!canEdit || !row.editable || !row.edit}
                                   onChange={(next) => setDraftValues((current) => ({ ...current, [row.id]: Number(next) || 0 }))}
                                   onBlur={() => {
                                     const next = draftValues[row.id];
                                     if (next != null && next !== row.value) void stageUpdates([{ row, value: next }]);
                                   }}
                                   rightSection={<Text size="xs" c="dimmed">{row.unit}</Text>} rightSectionWidth={70} />
                      {row.note && <Text size="xs" c="dimmed">{row.note}</Text>}
                    </Table.Td>
                    <Table.Td>{derivedText(row)}</Table.Td>
                    <Table.Td><Text size="sm" c={value > visibleAverage ? 'teal' : value < visibleAverage ? 'orange' : undefined}>{format(value - visibleAverage)}</Text></Table.Td>
                  </Table.Tr>
                );
              })}
              {!rows.length && <Table.Tr><Table.Td colSpan={7}><Text c="dimmed" ta="center" py="xl">No balance values match these filters.</Text></Table.Td></Table.Tr>}
            </Table.Tbody>
          </Table>
        </ScrollArea>
      </Paper>
      <Group justify="space-between" mt="sm">
        <Text size="sm" c="dimmed">Page {cursorHistory.length + 1} · up to {snapshot?.limit || 100} values per page</Text>
        <Group gap="xs">
          <Button variant="light" disabled={loading || !cursorHistory.length} onClick={previousPage}>Previous</Button>
          <Button variant="light" disabled={loading || !snapshot?.hasMore} onClick={nextPage}>Next</Button>
        </Group>
      </Group>

      <Modal opened={reviewOpen} onClose={() => setReviewOpen(false)} title="Staged balance changes" size="xl">
        <Stack>
          {overlays.map((overlay) => (
            <Paper key={`${overlay.type}:${overlay.path}`} p="sm" withBorder>
              <Text fw={600}>{overlay.type} / {overlay.path}</Text>
              <Text component="pre" ff="monospace" size="xs" style={{ whiteSpace: 'pre-wrap', maxHeight: 240, overflow: 'auto' }}>
                {lineDiff(overlay.baseYaml, overlay.yaml)}
              </Text>
            </Paper>
          ))}
          {!overlays.length && <Text c="dimmed">No files are staged.</Text>}
        </Stack>
      </Modal>
    </Box>
  );
}

function patchDocument(document: ReturnType<typeof parseDocument>, edit: BalanceEdit, value: number) {
  if (edit.kind === 'yaml') {
    document.setIn(edit.path, value);
    return;
  }
  if (edit.kind === 'semicolon') {
    const encoded = String(document.getIn([...edit.path, edit.index]) ?? '');
    const tokens = encoded.split(';');
    tokens[edit.token] = String(value);
    document.setIn([...edit.path, edit.index], tokens.join(';'));
    return;
  }
  const raw = String(document.getIn(edit.path) ?? '{}');
  const parsed = JSON.parse(raw);
  setJsonValue(parsed, edit.jsonPath, value);
  document.setIn(edit.path, JSON.stringify(parsed, null, 2));
}

function setJsonValue(target: any, path: Array<string | number>, value: number) {
  let current = target;
  for (let index = 0; index < path.length - 1; index++) {
    current = current[path[index] as keyof typeof current];
  }
  current[path[path.length - 1] as keyof typeof current] = value;
}

function valueFor(row: BalanceRow, drafts: Record<string, number>) {
  return drafts[row.id] ?? row.value;
}

function unique(values: string[]) {
  return Array.from(new Set(values.filter(Boolean))).sort().map((value) => ({ value, label: value }));
}

function format(value: number) {
  if (!Number.isFinite(value)) return '—';
  return Math.abs(value) >= 100 ? value.toFixed(1) : value.toFixed(2);
}

function derivedText(row: BalanceRow) {
  const entries = Object.entries(row.derived || {});
  if (!entries.length) return <Text size="sm" c="dimmed">—</Text>;
  return <Stack gap={0}>{entries.map(([key, value]) => <Text key={key} size="xs"><b>{key}</b>: {format(value)}</Text>)}</Stack>;
}

function lineDiff(before: string, after: string) {
  const previous = before.split(/\r?\n/);
  const next = after.split(/\r?\n/);
  const lines: string[] = [];
  const max = Math.max(previous.length, next.length);
  for (let index = 0; index < max; index++) {
    if (previous[index] === next[index]) continue;
    if (previous[index] != null) lines.push(`- ${previous[index]}`);
    if (next[index] != null) lines.push(`+ ${next[index]}`);
  }
  return lines.join('\n') || 'No textual changes.';
}
