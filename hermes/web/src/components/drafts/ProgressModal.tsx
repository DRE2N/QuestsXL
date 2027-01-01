import { Button, Group, Modal, Stack, Text } from '@mantine/core';
import type { ProgressLoss } from '../../model/authoring';
import { humanize } from '../../model/labels';

/** Asks before characters lose progress because of what is published. */
export function ProgressModal({ losses, onAnswer }: { losses: ProgressLoss[] | null; onAnswer: (publish: boolean) => void }) {
  const quests = [...new Set((losses ?? []).map(({ path }) => path))];
  return (
    <Modal opened={Boolean(losses)} onClose={() => onAnswer(false)} title="Characters lose progress" size="lg">
      <Stack>
        <Text size="sm">Characters are at parts of a quest that are gone or have a new ID. If you publish, their progress there is lost.</Text>
        {quests.map((path) => <div key={path}>
          <Text size="sm" fw={600} style={{ overflowWrap: 'anywhere' }}>{path}</Text>
          {losses!.filter((loss) => loss.path === path).map(({ stage, objective, type, characters }) => <Text key={`${stage}/${objective ?? ''}`} size="sm">
            {objective ? `Stage ${stage}, ${humanize(type ?? objective)} (${objective})` : `Stage ${stage}`}: {characters} {characters === 1 ? 'character' : 'characters'}
          </Text>)}
        </div>)}
        <Text size="sm" c="dimmed">To keep it, go back and restore the part, or give it its old ID again.</Text>
        <Group justify="flex-end">
          <Button variant="subtle" onClick={() => onAnswer(false)}>Back</Button>
          <Button color="red" onClick={() => onAnswer(true)}>Publish anyway</Button>
        </Group>
      </Stack>
    </Modal>
  );
}
