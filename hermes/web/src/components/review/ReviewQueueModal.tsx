import { useEffect, useState } from 'react';
import { Badge, Button, Code, Group, Modal, Paper, ScrollArea, Stack, Text, Textarea } from '@mantine/core';
import { api } from '../../api/client';
import type { CheckMessage } from '../checks/CheckMessageCard';

export type ReviewSubmission = {
  id: string;
  type: string;
  path: string;
  authorName: string;
  submittedAt: number;
  status: 'PENDING' | 'APPROVED' | 'REJECTED';
  reviewer: string;
  note: string;
  overwrites: boolean;
  yaml?: string;
};

export type ReviewSettings = {
  enabled: boolean;
  types: string[];
  forbiddenActions: string[];
  maxCurrencyAmount: number;
  maxItemAmount: number;
};

export type ReviewQueue = { settings: ReviewSettings; submissions: ReviewSubmission[] };

type ActionResult = { success: boolean; errors?: CheckMessage[] };

const statusColor = (status: ReviewSubmission['status']) => status === 'APPROVED' ? 'green' : status === 'REJECTED' ? 'red' : 'yellow';

export function ReviewQueueModal({ opened, onClose, canReview, mayPublish, onChanged }: {
  opened: boolean;
  onClose: () => void;
  canReview: boolean;
  /** Asks if characters would lose progress. */
  mayPublish: (files: Array<{ type: string; path: string; yaml: string }>) => Promise<boolean>;
  onChanged: (queue: ReviewQueue) => void;
}) {
  const [queue, setQueue] = useState<ReviewQueue | null>(null);
  const [expanded, setExpanded] = useState<string | null>(null);
  const [notes, setNotes] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState<string | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});

  const refresh = async () => {
    const next = await api<ReviewQueue>('/api/review');
    setQueue(next);
    onChanged(next);
  };

  useEffect(() => {
    if (opened) void refresh().catch(() => undefined);
  }, [opened]);

  const act = async (submission: ReviewSubmission, action: 'approve' | 'reject') => {
    if (action === 'reject' && !(notes[submission.id] || '').trim()) {
      setErrors((current) => ({ ...current, [submission.id]: 'Tell the author why, so they can improve it.' }));
      return;
    }
    setBusy(submission.id);
    try {
      if (action === 'approve' && !await mayPublish([{ type: submission.type, path: submission.path, yaml: submission.yaml ?? '' }])) return;
      const result = await api<ActionResult>(`/api/review/${action}`, {
        method: 'POST',
        body: JSON.stringify({ id: submission.id, note: notes[submission.id] || '' })
      });
      if (!result.success) {
        setErrors((current) => ({ ...current, [submission.id]: (result.errors || []).map((error) => `${error.title}: ${error.message}`).join('\n') || 'Failed' }));
      } else {
        setErrors((current) => ({ ...current, [submission.id]: '' }));
      }
      await refresh();
    } catch (error) {
      setErrors((current) => ({ ...current, [submission.id]: error instanceof Error ? error.message : String(error) }));
    } finally {
      setBusy(null);
    }
  };

  const submissions = queue?.submissions || [];
  return (
    <Modal opened={opened} onClose={onClose} title={canReview ? 'Community submissions' : 'My submissions'} size="xl">
      <Stack>
        <Group justify="space-between">
          <Text size="sm" c="dimmed">
            {canReview
              ? 'Approving publishes the content immediately and credits the author in game.'
              : 'Your submissions are checked by the team before they go live.'}
          </Text>
          <Button size="xs" variant="light" onClick={() => void refresh()}>Refresh</Button>
        </Group>
        {queue?.settings && <Text size="xs" c="dimmed">
          Allowed: {queue.settings.types.join(', ')} · Rewards up to {queue.settings.maxCurrencyAmount} currency and {queue.settings.maxItemAmount} items per action · Not allowed: {queue.settings.forbiddenActions.join(', ')}
        </Text>}
        {queue && !queue.settings.enabled && <Text c="red" size="sm">Community authoring is turned off on this server.</Text>}
        <Stack gap="xs" mah={600} style={{ overflow: 'auto' }}>
          {submissions.map((submission) => (
            <Paper key={submission.id} p="sm" withBorder>
              <Stack gap="xs">
                <Group justify="space-between">
                  <div>
                    <Group gap="xs">
                      <Text fw={600}>{submission.type}/{submission.path}</Text>
                      <Badge color={statusColor(submission.status)} variant="light">{submission.status}</Badge>
                      {submission.overwrites && <Badge color="orange" variant="light">replaces existing</Badge>}
                    </Group>
                    <Text size="xs" c="dimmed">by {submission.authorName} · {new Date(submission.submittedAt).toLocaleString()}{submission.reviewer ? ` · reviewed by ${submission.reviewer}` : ''}</Text>
                  </div>
                  <Button size="xs" variant="subtle" onClick={() => setExpanded(expanded === submission.id ? null : submission.id)}>
                    {expanded === submission.id ? 'Hide YAML' : 'Show YAML'}
                  </Button>
                </Group>
                {submission.note && <Text size="sm">Team note: {submission.note}</Text>}
                {expanded === submission.id && <ScrollArea.Autosize mah={320}><Code block>{submission.yaml}</Code></ScrollArea.Autosize>}
                {canReview && submission.status === 'PENDING' && <>
                  <Textarea size="xs" placeholder="Note for the author (required when rejecting)" autosize minRows={1}
                    value={notes[submission.id] || ''} onChange={(event) => { const value = event.currentTarget.value; setNotes((current) => ({ ...current, [submission.id]: value })); }} />
                  <Group justify="flex-end" gap="xs">
                    <Button size="xs" color="red" variant="light" loading={busy === submission.id} onClick={() => void act(submission, 'reject')}>Reject</Button>
                    <Button size="xs" color="green" loading={busy === submission.id} onClick={() => void act(submission, 'approve')}>Approve and publish</Button>
                  </Group>
                </>}
                {errors[submission.id] && <Text size="xs" c="red" style={{ whiteSpace: 'pre-wrap' }}>{errors[submission.id]}</Text>}
              </Stack>
            </Paper>
          ))}
          {queue && submissions.length === 0 && <Text c="dimmed" ta="center" py="xl">{canReview ? 'No submissions are waiting for review.' : 'You have not submitted anything yet.'}</Text>}
        </Stack>
      </Stack>
    </Modal>
  );
}
