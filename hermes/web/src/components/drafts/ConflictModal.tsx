import { Button, Group, Modal, Stack, Text } from '@mantine/core';
import { timeAgo, type Conflict, type EditBuffer } from '../../model/editBuffers';
import { DiffView } from './DiffView';

export type OpenConflict = { buffer: EditBuffer; conflict: Conflict; action: 'save' | 'publish' };

export function ConflictModal({ open, onClose, onKeepMine, onTakeTheirs }: {
  open: OpenConflict | null;
  onClose: () => void;
  onKeepMine: () => void;
  onTakeTheirs: () => void;
}) {
  const conflict = open?.conflict;
  const who = conflict?.author || 'Somebody';
  return (
    <Modal opened={Boolean(open)} onClose={onClose} title={open?.buffer.path} size="xl">
      {open && conflict && <Stack>
        <Text size="sm">{conflict.kind === 'draft'
          ? `${who} saved another draft of this file${conflict.updatedAt ? ` ${timeAgo(conflict.updatedAt)}` : ''}.`
          : conflict.version ? 'Somebody published another version of this file since you opened it.' : 'Somebody deleted this file since you opened it.'}</Text>
        <Text size="sm" c="dimmed">Red lines are only in their version, green lines only in yours.</Text>
        <div style={{ maxHeight: '50vh', overflow: 'auto' }}><DiffView before={conflict.yaml} after={open.buffer.yaml} /></div>
        <Group justify="flex-end">
          <Button variant="subtle" onClick={onClose}>Decide later</Button>
          {conflict.version && <Button variant="light" onClick={onTakeTheirs}>Use their version</Button>}
          <Button color="red" onClick={onKeepMine}>{open.action === 'save' ? 'Replace theirs with my draft' : 'Publish mine anyway'}</Button>
        </Group>
      </Stack>}
    </Modal>
  );
}
