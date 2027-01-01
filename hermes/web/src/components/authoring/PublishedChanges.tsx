import { useEffect, useState } from 'react';
import { Button, Modal, Stack, Text } from '@mantine/core';
import { api } from '../../api/client';
import { notInUse, type PublishedBundle, type PublishedContent, type WaitingReload } from '../../model/authoring';
import { timeAgo } from '../../model/editBuffers';
import { errorText } from './draft';
import './authoring.css';

const KINDS = { new: 'new', removed: 'removed', changed: '' };

/** What was published lately. Everything that went live together can be taken back together. */
export function PublishedChanges({ opened, canEdit, onClose, onRestored }: { opened: boolean; canEdit: boolean; onClose: () => void; onRestored: (changes: PublishedBundle['changes'], waiting?: WaitingReload, content?: PublishedContent) => void }) {
  const [bundles, setBundles] = useState<PublishedBundle[]>();
  const [asked, setAsked] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const refresh = () => api<PublishedBundle[]>('/api/authoring/bundles').then(setBundles).catch((failure) => setError(errorText(failure)));
  useEffect(() => { if (opened) { setAsked(''); setError(''); void refresh(); } }, [opened]);
  const restore = async (bundle: PublishedBundle) => {
    setBusy(true);
    setError('');
    try {
      const result = await api<{ success: boolean; bundle?: string; errors?: Array<{ title?: string; message?: string }>; files?: Array<{ path: string; errors?: Array<{ message?: string }> }>; waiting?: WaitingReload; content?: PublishedContent }>('/api/authoring/bundles/restore', { method: 'POST', body: JSON.stringify({ id: bundle.id }) });
      if (!result.bundle) {
        const file = result.files?.find(({ errors }) => errors?.length);
        setError(file ? `${file.path}: ${file.errors![0].message}` : result.errors?.[0]?.message ?? 'It could not be taken back.');
        return;
      }
      setAsked('');
      onRestored(bundle.changes, result.waiting, result.content);
      await refresh();
    } catch (failure) {
      setError(errorText(failure));
    } finally {
      setBusy(false);
    }
  };
  return (
    <Modal opened={opened} onClose={onClose} title="Published changes" size="lg">
      <Stack>
        <Text size="sm" c="dimmed">Taking back brings the files to how they were before. What players earned in the meantime stays theirs.</Text>
        {error && <Text size="sm" c="red" role="alert">{error}</Text>}
        {!bundles && !error && <Text size="sm" c="dimmed">Loading…</Text>}
        {bundles?.length === 0 && <Text size="sm" c="dimmed">Nothing was published yet.</Text>}
        <ul className="bundles">{bundles?.map((bundle) => <li key={bundle.id}>
          <div><b>{bundle.restored ? 'Taken back' : `${bundle.changes.length} ${bundle.changes.length === 1 ? 'file' : 'files'}`}</b> <small>{[bundle.author, timeAgo(new Date(bundle.at).toISOString())].filter(Boolean).join(', ')}</small>
            <details><summary>{bundle.changes.slice(0, 3).map(({ path }) => path).join(', ')}{bundle.changes.length > 3 && ` and ${bundle.changes.length - 3} more`}</summary>
              <ul className="plainList">{bundle.changes.map(({ type, path, kind }) => <li key={`${type}/${path}`}>{path}<small>{[type, KINDS[kind]].filter(Boolean).join(', ')}</small></li>)}</ul></details></div>
          {canEdit && (asked === bundle.id
            ? <span><Button size="compact-xs" variant="subtle" onClick={() => setAsked('')}>Cancel</Button><Button size="compact-xs" color="red" loading={busy} onClick={() => void restore(bundle)}>Really take back</Button></span>
            : <Button size="compact-xs" variant="subtle" onClick={() => setAsked(bundle.id)}>Take back</Button>)}
        </li>)}</ul>
      </Stack>
    </Modal>
  );
}

/** Says what of the published changes is not in use. */
export function ContentNotice({ content, onClose }: { content: PublishedContent; onClose: () => void }) {
  const notes = notInUse(content);
  if (notes.length === 0) return null;
  return <div className="draftNotice" role={content.applied ? 'status' : 'alert'}>
    <div>{notes.map((note) => <div key={note}>{note}</div>)}</div>
    <Button size="compact-xs" variant="light" onClick={onClose}>Close</Button>
  </div>;
}

/** Says that enemies, items and classes load as soon as the running events are over. Quests and events do not wait. */
export function WaitingNotice({ waiting, onChange }: { waiting: WaitingReload; onChange: (waiting: WaitingReload) => void }) {
  const [busy, setBusy] = useState(false);
  const open = waiting.groups.length > 0;
  useEffect(() => {
    if (!open) return;
    const timer = window.setInterval(() => void api<WaitingReload>('/api/authoring/reload').then(onChange).catch(() => undefined), 5000);
    return () => window.clearInterval(timer);
  }, [open]);
  if (!open) return null;
  return <div className="draftNotice" role="status">
    <span>Published. Enemies, items or classes of a running event changed, so this loads when {waiting.events.length > 0 ? waiting.events.join(', ') : 'the running event'} {waiting.events.length > 1 ? 'end' : 'ends'}, or 15 minutes after publishing.</span>
    <Button size="compact-xs" variant="light" loading={busy} title="Running events go on with the changes" onClick={() => {
      setBusy(true);
      void api<WaitingReload>('/api/authoring/reload', { method: 'POST', body: '{}' }).then(onChange).catch(() => undefined).finally(() => setBusy(false));
    }}>Load now</Button>
  </div>;
}
