import { Button, Group, Modal, Stack, Text } from '@mantine/core';
import { isUnsaved, timeAgo, type EditBuffer } from '../../model/editBuffers';
import { DiffView } from './DiffView';

export function DiscardModal({ buffer, onClose, onBackToDraft, onDiscard }: {
  buffer: EditBuffer | null;
  onClose: () => void;
  onBackToDraft: (buffer: EditBuffer) => void;
  onDiscard: (buffer: EditBuffer) => void;
}) {
  const draft = buffer?.draft;
  return (
    <Modal opened={Boolean(buffer)} onClose={onClose} title="Discard changes" size="lg">
      {buffer && <Stack>
        <Text size="sm">{buffer.isNew
          ? <>{buffer.path} was never published, so discarding removes it completely.</>
          : <>{buffer.path} goes back to its published version.</>}</Text>
        {draft && <Text size="sm" c="dimmed">This also deletes the draft{draft.author ? ` by ${draft.author}` : ''} from {timeAgo(draft.updatedAt)}.</Text>}
        <div style={{ maxHeight: '40vh', overflow: 'auto' }}><DiffView before={buffer.baseYaml} after={buffer.yaml} /></div>
        <Group justify="flex-end">
          <Button variant="subtle" onClick={onClose}>Cancel</Button>
          {draft && isUnsaved(buffer) && <Button variant="light" onClick={() => onBackToDraft(buffer)}>Go back to the saved draft</Button>}
          <Button color="red" onClick={() => onDiscard(buffer)}>Discard</Button>
        </Group>
      </Stack>}
    </Modal>
  );
}
