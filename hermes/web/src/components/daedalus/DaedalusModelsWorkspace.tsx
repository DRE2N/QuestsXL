import { useEffect, useRef, useState } from 'react';
import { Alert, Box, Button, Code, CopyButton, Group, Paper, Select, Stack, Table, Text, Title } from '@mantine/core';
import { IconDownload, IconTrash, IconUpload } from '@tabler/icons-react';
import { api, apiRaw } from '../../api/client';
import type { ContentItem, DaedalusModelItem } from '../../api/types';
import type { Use } from '../../model/authoring';
import { useAnswer } from '../authoring/draft';
import { UseList } from '../authoring/UsedBy';
import type { CheckMessage } from '../checks/CheckMessageCard';
import { ModelViewer } from './ModelViewer';

const STILL = 'Stands still';

export function DaedalusModelsWorkspace({ selectedPath, selectedItem, disabled, onRefreshItems, onOpenPath, onChecks }: {
  selectedPath: string;
  selectedItem?: ContentItem;
  disabled: boolean;
  onRefreshItems: () => Promise<ContentItem[]>;
  onOpenPath: (path: string) => void | Promise<void>;
  onChecks: (checks: CheckMessage[]) => void;
}) {
  const fileInput = useRef<HTMLInputElement | null>(null);
  const [animation, setAnimation] = useState(STILL);
  const model = selectedItem as DaedalusModelItem | undefined;
  const [animations, setAnimations] = useState<string[]>([]);
  const uses = useAnswer<Use[]>('uses', selectedPath ? { type: 'daedalusModels', path: selectedPath, yaml: '' } : null, selectedPath);
  useEffect(() => { setAnimation(STILL); setAnimations([]); }, [selectedPath]);

  const download = async () => {
    const response = await apiRaw(`/api/files/daedalusModels/download?path=${encodeURIComponent(selectedPath)}`);
    const url = URL.createObjectURL(await response.blob());
    const link = document.createElement('a');
    link.href = url;
    link.download = selectedPath.split('/').pop() || 'model.bbmodel';
    link.click();
    URL.revokeObjectURL(url);
  };
  const replace = async (file?: File) => {
    if (!file) return;
    try {
      const result = await api<{ success?: boolean; errors?: CheckMessage[] }>(`/api/files/daedalusModels/upload?path=${encodeURIComponent(selectedPath)}&overwrite=true`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/octet-stream' },
        body: await file.arrayBuffer()
      });
      const done = { title: 'Upload completed', message: 'Players get it with the next update of the resource pack, in about 10 seconds.', location: selectedPath };
      onChecks([...(result.success ? [done] : []), ...(result.errors ?? [])]);
      await onRefreshItems();
    } catch (error) {
      onChecks([{ title: 'Upload failed', message: error instanceof Error ? error.message : String(error), location: selectedPath }]);
    } finally {
      if (fileInput.current) fileInput.current.value = '';
    }
  };
  const validate = async () => {
    const result = await api<{ valid: boolean; errors?: CheckMessage[] }>(`/api/files/daedalusModels/validate?path=${encodeURIComponent(selectedPath)}`, { method: 'POST', body: '' });
    onChecks(result.errors?.length ? result.errors : [{ title: 'Validation passed', message: 'The model looks fine.', location: selectedPath }]);
  };
  const remove = async () => {
    const users = uses.result?.length ? ` It is used by ${uses.result.map(({ id }) => id).join(', ')}.` : '';
    if (!confirm(`Delete ${selectedPath}?${users} Mobs, scenery and props that use it lose their look. Hermes keeps a backup.`)) return;
    const result = await api<{ success: boolean; errors?: CheckMessage[] }>('/api/files/daedalusModels/delete', {
      method: 'POST',
      body: JSON.stringify({ path: selectedPath })
    });
    onChecks(result.errors?.length ? result.errors : [{ title: 'Delete completed', message: `${selectedPath} was deleted.`, location: selectedPath }]);
    const loaded = await onRefreshItems();
    if (loaded[0]) await onOpenPath(loaded[0].path);
  };

  if (!selectedPath) {
    return <Box p="lg">
      <Title order={2}>Models</Title>
      <Text c="dimmed" size="sm">Upload .bbmodel files from Blockbench with the button on the left. They can be used for mobs, as props, and as scenery in events, quests and incidents.</Text>
    </Box>;
  }

  const animated = animation !== STILL && !!model?.propAnimations?.includes(animation);
  const command = `/prop place ${model?.propId}${animated ? ` ${animation}` : ''}`;
  return (
    <Box p="lg">
      <Group justify="space-between" mb="md">
        <Title order={2}>{model?.modelName || selectedPath}</Title>
        <Group gap="xs">
          <Button variant="light" leftSection={<IconDownload size={16} />} onClick={download}>Download</Button>
          <Button variant="light" leftSection={<IconUpload size={16} />} disabled={disabled} onClick={() => fileInput.current?.click()}>Replace</Button>
          <Button variant="light" onClick={validate}>Check</Button>
          <Button color="red" variant="light" leftSection={<IconTrash size={16} />} disabled={disabled} onClick={remove}>Delete</Button>
          <input ref={fileInput} hidden type="file" accept=".bbmodel" onChange={(event) => void replace(event.currentTarget.files?.[0])} />
        </Group>
      </Group>

      <Stack gap="md">
        {model?.validationMessage && <Alert color="red" variant="light">{model.validationMessage}</Alert>}
        {model?.propProblems?.map((problem) => <Alert key={problem} color="yellow" variant="light">{problem}</Alert>)}

        <Paper p="md" withBorder>
          {animations.length > 0 && <Select label="Animation" w={320} data={[STILL, ...new Set(animations)]} value={animation} allowDeselect={false} onChange={(value) => setAnimation(value ?? STILL)} />}
          <ModelViewer path={selectedPath} version={model?.updatedAt} animation={animation} onLoaded={setAnimations} />
        </Paper>

        <Paper p="md" withBorder>
          <Text fw={700}>Place as a prop</Text>
          {model?.propId ? <Stack gap="sm" mt="xs">
            <Text size="sm" c="dimmed">Enter this in the game, look where the prop should go and click. F switches to moving, rotating and scaling it.</Text>
            <Group gap="xs">
              <Code fz="sm" p="xs">{command}</Code>
              <CopyButton value={command}>{({ copied, copy }) => <Button size="xs" variant="light" onClick={copy}>{copied ? 'Copied' : 'Copy'}</Button>}</CopyButton>
            </Group>
            {animated && <Text size="xs" c="dimmed">An animated prop costs more performance, so only use it where it matters.</Text>}
            <Text size="sm" c="dimmed">In events, quests and incidents, pick {model.propId} as scenery.</Text>
          </Stack> : <Text size="sm" c="dimmed" mt="xs">The server could not load this model, or it has no cubes with a texture.</Text>}
        </Paper>

        <Paper p="md" withBorder>
          <Text fw={700} mb="xs">Used by</Text>
          {uses.result ? <UseList uses={uses.result} /> : <Text size="sm" c={uses.error ? 'red' : 'dimmed'}>{uses.error ?? 'Looking…'}</Text>}
        </Paper>

        <Paper p="md" withBorder>
          <Text fw={700} mb="xs">File</Text>
          <Table>
            <Table.Tbody>
              <Detail label="Path" value={selectedPath} />
              <Detail label="Size" value={formatBytes(model?.size)} />
              <Detail label="Last change" value={model?.updatedAt && new Date(model.updatedAt).toLocaleString()} />
              <Detail label="Cubes" value={model?.elementsCount} />
              <Detail label="Textures" value={model?.texturesCount} />
              <Detail label="Animations" value={model?.animationsCount ?? 0} />
            </Table.Tbody>
          </Table>
        </Paper>
      </Stack>
    </Box>
  );
}

function Detail({ label, value }: { label: string; value: unknown }) {
  return <Table.Tr><Table.Td w={180}><Text size="sm" c="dimmed">{label}</Text></Table.Td><Table.Td><Text size="sm">{value == null || value === '' ? '-' : String(value)}</Text></Table.Td></Table.Tr>;
}

function formatBytes(bytes?: number) {
  if (!bytes) return '0 B';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}
