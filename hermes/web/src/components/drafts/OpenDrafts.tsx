import { Text, Title } from '@mantine/core';
import type { ContentType } from '../../api/types';
import { timeAgo, type DraftSummary } from '../../model/editBuffers';

/** Unpublished work of the whole team, for the overview. */
export function OpenDrafts({ drafts, types, onOpen }: { drafts: DraftSummary[]; types: ContentType[]; onOpen: (draft: DraftSummary) => void }) {
  if (drafts.length === 0) return null;
  const labels = new Map(types.map((type) => [type.id, type.label]));
  return (
    <section className="openDrafts">
      <Title order={3} mb={6}>Unpublished drafts</Title>
      {drafts.map((draft) => (
        <button key={`${draft.type}:${draft.path}`} type="button" className="draftLink" onClick={() => onOpen(draft)}>
          <span>{draft.path}</span>
          <Text span size="xs" c="dimmed">{[labels.get(draft.type) ?? draft.type, draft.author, timeAgo(draft.updatedAt), draft.isNew && 'new file', draft.outdated && 'published file changed since'].filter(Boolean).join(' · ')}</Text>
        </button>
      ))}
    </section>
  );
}
