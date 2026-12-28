import { useEffect, useMemo, useState } from 'react';
import { Badge, Box, Button, Checkbox, Collapse, Group, Modal, Paper, Stack, Text } from '@mantine/core';
import { IconUpload } from '@tabler/icons-react';
import type { ContentType } from '../../api/types';
import { STATE_COLORS, STATE_LABELS, bufferKey, bufferState, timeAgo, type DraftSummary, type EditBuffer } from '../../model/editBuffers';
import { BundleReport } from '../authoring/BundleReport';
import { DiffView } from './DiffView';

type FileRef = { type: string; path: string };

/** Files edited in this browser are selected. Drafts that are only on the server have to be ticked. */
export function PublishModal({ opened, onClose, buffers, drafts, types, publishing, onOpen, onDiscard, onLoad, onPublish, onShowPublished }: {
  opened: boolean;
  onClose: () => void;
  buffers: EditBuffer[];
  drafts: DraftSummary[];
  types: ContentType[];
  publishing: boolean;
  onOpen: (file: FileRef) => void;
  onDiscard: (file: FileRef) => void;
  onLoad: (file: FileRef) => Promise<unknown>;
  onPublish: (files: FileRef[]) => Promise<void>;
  /** Shows what went live before. */
  onShowPublished: () => void;
}) {
  const [excluded, setExcluded] = useState<Set<string>>(new Set());
  const [included, setIncluded] = useState<Set<string>>(new Set());
  const [compared, setCompared] = useState('');
  const typeLabels = useMemo(() => new Map(types.map((type) => [type.id, type.label])), [types]);
  const loaded = useMemo(() => new Map(buffers.map((buffer) => [bufferKey(buffer.type, buffer.path), buffer])), [buffers]);
  // Comparing a draft loads it, which must not move it to the files that are selected by default.
  const [serverKeys, setServerKeys] = useState<Set<string>>(new Set());
  useEffect(() => {
    if (!opened) return;
    setExcluded(new Set());
    setIncluded(new Set());
    setCompared('');
    setServerKeys(new Set(drafts.map((draft) => bufferKey(draft.type, draft.path)).filter((key) => !loaded.has(key))));
  }, [opened]);

  const own = buffers.filter((buffer) => !serverKeys.has(bufferKey(buffer.type, buffer.path)));
  const others = drafts.filter((draft) => serverKeys.has(bufferKey(draft.type, draft.path)));
  const selected: FileRef[] = [
    ...own.filter((buffer) => !excluded.has(bufferKey(buffer.type, buffer.path))),
    ...others.filter((draft) => included.has(bufferKey(draft.type, draft.path)))
  ].map(({ type, path }) => ({ type, path }));

  // The check needs the text of drafts that are only on the server so far.
  const items = selected.flatMap(({ type, path }) => { const buffer = loaded.get(bufferKey(type, path)); return buffer ? [{ type, path, yaml: buffer.yaml }] : []; });
  const unread = selected.filter(({ type, path }) => !loaded.has(bufferKey(type, path)));
  useEffect(() => { if (opened) for (const file of unread) void onLoad(file); }, [opened, unread.map(({ type, path }) => bufferKey(type, path)).join('\n')]);

  const toggle = (set: Set<string>, key: string) => {
    const next = new Set(set);
    if (!next.delete(key)) next.add(key);
    return next;
  };
  const compare = async (file: FileRef) => {
    const key = bufferKey(file.type, file.path);
    if (compared === key) return setCompared('');
    if (!loaded.has(key)) await onLoad(file);
    setCompared(key);
  };

  const row = (file: FileRef, checked: boolean, onToggle: () => void, details: React.ReactNode) => {
    const key = bufferKey(file.type, file.path);
    const buffer = loaded.get(key);
    return (
      <Paper key={key} p="sm" withBorder>
        <Group justify="space-between" wrap="nowrap" align="center">
          <Checkbox checked={checked} onChange={onToggle} styles={{ body: { alignItems: 'center' } }} label={
            <Box>
              <Text size="sm" fw={600} style={{ overflowWrap: 'anywhere' }}>{file.path}</Text>
              <Group gap="xs"><Text size="xs" c="dimmed">{typeLabels.get(file.type) || file.type}</Text>{details}</Group>
            </Box>
          } />
          <Group gap={4} wrap="nowrap">
            <Button size="compact-xs" variant="subtle" aria-expanded={compared === key} onClick={() => void compare(file)}>{compared === key ? 'Hide changes' : 'Show changes'}</Button>
            <Button size="compact-xs" variant="subtle" onClick={() => onOpen(file)}>Open</Button>
            <Button size="compact-xs" variant="subtle" color="red" onClick={() => onDiscard(file)}>Discard</Button>
          </Group>
        </Group>
        <Collapse in={compared === key && Boolean(buffer)}>
          {buffer && compared === key && <Box mt="sm"><DiffView before={buffer.baseYaml} after={buffer.yaml} /></Box>}
        </Collapse>
      </Paper>
    );
  };

  return (
    <Modal opened={opened} onClose={onClose} title="Publish changes" size="xl">
      <Stack>
        <Stack gap="xs" mah="60vh" style={{ overflow: 'auto' }}>
          {own.map((buffer) => {
            const key = bufferKey(buffer.type, buffer.path);
            const state = bufferState(buffer);
            return row(buffer, !excluded.has(key), () => setExcluded((current) => toggle(current, key)),
              <><Badge size="xs" color={STATE_COLORS[state]}>{STATE_LABELS[state]}</Badge>{buffer.isNew && <Badge size="xs" color="green">New file</Badge>}</>);
          })}
          {own.length === 0 && <Text c="dimmed" size="sm">You have not changed anything in this browser.</Text>}
          {others.length > 0 && <Text fw={600} mt="sm">Other drafts on the server</Text>}
          {others.map((draft) => {
            const key = bufferKey(draft.type, draft.path);
            return row(draft, included.has(key), () => setIncluded((current) => toggle(current, key)),
              <Text size="xs" c="dimmed">{[draft.author && `by ${draft.author}`, timeAgo(draft.updatedAt), draft.isNew && 'new file', draft.outdated && 'the published file changed since'].filter(Boolean).join(', ')}</Text>);
          })}
        </Stack>
        {opened && <BundleReport items={items} onOpen={onOpen} onAdd={(file) => { const key = bufferKey(file.type, file.path); setIncluded((current) => new Set(current).add(key)); setExcluded((current) => { const next = new Set(current); next.delete(key); return next; }); }} />}
        <Group justify="flex-end">
          <Button variant="subtle" mr="auto" onClick={onShowPublished}>Published changes</Button>
          <Button variant="subtle" onClick={onClose}>Cancel</Button>
          <Button leftSection={<IconUpload size={16} />} disabled={selected.length === 0} loading={publishing} onClick={() => void onPublish(selected)}>
            Publish {selected.length} file{selected.length === 1 ? '' : 's'}
          </Button>
        </Group>
      </Stack>
    </Modal>
  );
}
