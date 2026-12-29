import { useEffect, useState } from 'react';
import { Badge, Box, Button, Checkbox, Code, Collapse, Group, Modal, Paper, PasswordInput, Stack, Text, TextInput } from '@mantine/core';
import type { WebUser } from '../../api/types';
import { CheckMessageCard, type CheckMessage } from '../checks/CheckMessageCard';

type GitDirtyFile = { path: string; livePath?: string; deleted?: boolean; updatedAt?: string; changedInGit?: boolean };
type PullFile = { path: string; change: 'new' | 'changed' | 'deleted'; changedInGit?: boolean; replaceable?: boolean };
export type GitStatus = {
  enabled: boolean;
  configured: boolean;
  repoUrl: string;
  branch: string;
  authorName: string;
  authorEmail: string;
  clonePath: string;
  dirtyFiles: GitDirtyFile[];
  lastPushAt?: string;
  lastCommit?: string;
  lastPullAt?: string;
  lastPullCommit?: string;
  lastError?: string;
  canUndoPull?: boolean;
  errors?: CheckMessage[];
  warnings?: CheckMessage[];
};

export type GitPullPreview = GitStatus & { unsaved?: PullFile[]; incoming?: PullFile[] };

function PullFileList({ files }: { files: PullFile[] }) {
  return (
    <Stack gap={4} mah={200} style={{ overflow: 'auto' }}>
      {files.map((file) => (
        <Group key={file.path} justify="space-between" wrap="nowrap">
          <Code>{file.path}</Code>
          <Group gap={4} wrap="nowrap">
            {file.changedInGit && <Badge color="orange">also changed in Git</Badge>}
            <Badge variant="light" color={file.change === 'deleted' ? 'red' : file.change === 'new' ? 'green' : 'blue'}>{file.change}</Badge>
          </Group>
        </Group>
      ))}
    </Stack>
  );
}

export function GitModal({ opened, onClose, me, status, onRefresh, onPush, onPreviewPull, onPull, onUndoPull, onSaveConfig, onClear }: {
  opened: boolean;
  onClose: () => void;
  me: WebUser;
  status: GitStatus | null;
  onRefresh: () => Promise<GitStatus | null>;
  onPush: (commitMessage: string) => Promise<GitStatus>;
  onPreviewPull: () => Promise<GitPullPreview>;
  onPull: (replaceUnsaved: boolean) => Promise<GitStatus>;
  onUndoPull: () => Promise<GitStatus>;
  onSaveConfig: (values: Record<string, string>) => Promise<GitStatus>;
  onClear: () => Promise<GitStatus>;
}) {
  const [saving, setSaving] = useState(false);
  const [pushing, setPushing] = useState(false);
  const [pulling, setPulling] = useState(false);
  const [pullConfirmOpen, setPullConfirmOpen] = useState(false);
  const [preview, setPreview] = useState<GitPullPreview | null>(null);
  const [replaceUnsaved, setReplaceUnsaved] = useState(false);
  const [undoing, setUndoing] = useState(false);
  const [undoConfirmOpen, setUndoConfirmOpen] = useState(false);
  const [commitMessage, setCommitMessage] = useState('');
  const [form, setForm] = useState<Record<string, string>>({});
  const [configOpen, setConfigOpen] = useState(false);
  const canAdmin = me.role === 'ADMIN';
  const canPush = me.role === 'EDITOR' || me.role === 'ADMIN';

  useEffect(() => {
    if (!opened || !status) return;
    setForm({
      enabled: String(status.enabled),
      repoUrl: status.repoUrl || '',
      branch: status.branch || 'dev',
      token: '',
      authorName: status.authorName || 'Hermes',
      authorEmail: status.authorEmail || 'hermes@erethon.de',
      clonePath: status.clonePath || 'git-export'
    });
    if (!commitMessage) {
      setCommitMessage('Update content');
    }
    setConfigOpen(false);
  }, [opened, status]);

  const save = async () => {
    setSaving(true);
    try {
      const values = { ...form };
      if (!values.token) {
        delete values.token;
      }
      await onSaveConfig(values);
    } finally {
      setSaving(false);
    }
  };
  const push = async () => {
    setPushing(true);
    try {
      await onPush(commitMessage);
    } finally {
      setPushing(false);
    }
  };
  const openPull = async () => {
    setPreview(null);
    setReplaceUnsaved(false);
    setPullConfirmOpen(true);
    try {
      setPreview(await onPreviewPull());
      // The preview has fetched the latest state of the repository, so the list behind it may be shorter now.
      void onRefresh();
    } catch (error) {
      setPullConfirmOpen(false);
      throw error;
    }
  };
  const undoPull = async () => {
    setUndoing(true);
    try {
      await onUndoPull();
      setUndoConfirmOpen(false);
    } finally {
      setUndoing(false);
    }
  };
  const pull = async () => {
    setPulling(true);
    try {
      const result = await onPull(replaceUnsaved);
      if (!result.errors?.length) {
        setPullConfirmOpen(false);
      }
    } finally {
      setPulling(false);
    }
  };

  const unsaved = (preview?.unsaved || []).filter((file) => file.replaceable || !replaceUnsaved);
  const incoming = preview?.incoming || [];

  return (
    <Modal opened={opened} onClose={onClose} title="Git integration" size="xl">
      <Stack>
        {!status && <Text c="dimmed">Git status is loading.</Text>}
        {status && (
          <>
            <Group gap="xs">
              <Badge color={status.enabled ? 'green' : 'gray'}>{status.enabled ? 'enabled' : 'disabled'}</Badge>
              <Badge color={status.configured ? 'green' : 'yellow'}>{status.configured ? 'configured' : 'not configured'}</Badge>
              <Badge variant="outline">{status.branch || 'no branch'}</Badge>
              <Badge variant="outline">{status.dirtyFiles?.length || 0} changed</Badge>
            </Group>
            <Paper p="sm" withBorder>
              <Stack gap={4}>
                <Text size="sm"><b>Repository:</b> {status.repoUrl || 'Not configured'}</Text>
                <Text size="sm"><b>Clone:</b> {status.clonePath || 'git-export'}</Text>
                <Text size="sm"><b>Last push:</b> {status.lastPushAt || 'Never'}</Text>
                <Text size="sm"><b>Last commit:</b> {status.lastCommit || '-'}</Text>
                <Text size="sm"><b>Last pull:</b> {status.lastPullAt || 'Never'}</Text>
                <Text size="sm"><b>Last pulled commit:</b> {status.lastPullCommit || '-'}</Text>
                {status.lastError && <Text size="sm" c="red"><b>Last error:</b> {status.lastError}</Text>}
              </Stack>
            </Paper>
            <Paper p="sm" withBorder>
              {canPush && (
                <TextInput
                  label="Commit message"
                  description="Hermes appends: - Hermes Content Update <timestamp>"
                  value={commitMessage}
                  onChange={(event) => setCommitMessage(event.currentTarget.value)}
                  mb="sm"
                />
              )}
              <Group justify="space-between" mb="xs">
                <Text fw={700}>Changed files</Text>
                <Group gap="xs">
                  <Button size="xs" variant="light" onClick={() => void onRefresh()}>Refresh status</Button>
                  {canAdmin && <Button size="xs" variant="subtle" color="red" disabled={!status.dirtyFiles?.length} onClick={() => void onClear()}>Clear queue</Button>}
                  {canAdmin && <Button size="xs" variant="light" color="red" disabled={!status.configured} onClick={() => void openPull()}>Pull changes from Git</Button>}
                  {canAdmin && status.canUndoPull && <Button size="xs" variant="light" onClick={() => setUndoConfirmOpen(true)}>Undo last pull</Button>}
                  <Button size="xs" disabled={!canPush || !status.configured || !status.dirtyFiles?.length} loading={pushing} onClick={push}>Push changes</Button>
                </Group>
              </Group>
              <Stack gap={4} mah={260} style={{ overflow: 'auto' }}>
                {status.dirtyFiles?.length ? status.dirtyFiles.map((file) => (
                  <Group key={file.path} justify="space-between" wrap="nowrap">
                    <Code>{file.path}</Code>
                    {file.changedInGit && <Badge color="orange" title="Not part of a push. A pull shows both.">also changed in Git</Badge>}
                    {file.deleted && <Badge color="red">delete</Badge>}
                  </Group>
                )) : <Text size="sm" c="dimmed">No changed files are queued.</Text>}
              </Stack>
            </Paper>
            {canAdmin && (
              <Paper p="sm" withBorder>
                <Group justify="space-between" mb={configOpen ? 'sm' : 0}>
                  <Box>
                    <Text fw={700}>Git configuration</Text>
                    <Text size="xs" c="dimmed">Admin-only repository and credential settings.</Text>
                  </Box>
                  <Button size="xs" variant="light" onClick={() => setConfigOpen((current) => !current)}>{configOpen ? 'Hide' : 'Show'}</Button>
                </Group>
                <Collapse in={configOpen}>
                  <Stack gap="xs">
                    <Checkbox label="Enable Git integration" checked={form.enabled === 'true'} onChange={(event) => setForm({ ...form, enabled: String(event.currentTarget.checked) })} />
                    <TextInput label="Repository URL" value={form.repoUrl || ''} onChange={(event) => setForm({ ...form, repoUrl: event.currentTarget.value })} />
                    <TextInput label="Branch" value={form.branch || ''} onChange={(event) => setForm({ ...form, branch: event.currentTarget.value })} />
                    <PasswordInput label="Token" description="Leave blank to keep the current token unchanged only if the server config already contains one." value={form.token || ''} onChange={(event) => setForm({ ...form, token: event.currentTarget.value })} />
                    <Group grow>
                      <TextInput label="Author name" value={form.authorName || ''} onChange={(event) => setForm({ ...form, authorName: event.currentTarget.value })} />
                      <TextInput label="Author email" value={form.authorEmail || ''} onChange={(event) => setForm({ ...form, authorEmail: event.currentTarget.value })} />
                    </Group>
                    <TextInput label="Clone path" value={form.clonePath || ''} onChange={(event) => setForm({ ...form, clonePath: event.currentTarget.value })} />
                    <Button variant="light" loading={saving} onClick={save}>Save Git config</Button>
                  </Stack>
                </Collapse>
              </Paper>
            )}
            {[...(status.errors || []), ...(status.warnings || [])].map((message, index) => <CheckMessageCard key={index} message={message} />)}
            <Modal opened={pullConfirmOpen} onClose={() => !pulling && setPullConfirmOpen(false)} title="Pull changes from Git" size="lg" centered>
              <Stack>
                {!preview && <Text c="dimmed">Comparing the server with <Code>{status.branch}</Code>.</Text>}
                {preview?.errors?.map((message, index) => <CheckMessageCard key={index} message={message} />)}
                {preview && !preview.errors?.length && (
                  <>
                    {unsaved.length > 0 && (
                      <Paper p="sm" withBorder>
                        <Text fw={700}>Only on the server ({unsaved.length})</Text>
                        <Text size="sm" c="dimmed" mb="xs">Git never had these versions. They stay and go to Git with the next push.</Text>
                        <PullFileList files={unsaved} />
                        <Checkbox mt="sm" color="red" label="Replace these with the version from Git" checked={replaceUnsaved} onChange={(event) => setReplaceUnsaved(event.currentTarget.checked)} />
                      </Paper>
                    )}
                    <Paper p="sm" withBorder>
                      <Text fw={700}>New from Git ({incoming.length})</Text>
                      {incoming.length ? <PullFileList files={incoming} /> : <Text size="sm" c="dimmed">The server already has everything.</Text>}
                    </Paper>
                    <Text size="sm" c="dimmed">Drafts stay. Replaced files are backed up, and the last pull can be undone.</Text>
                  </>
                )}
                <Group justify="flex-end">
                  <Button variant="subtle" disabled={pulling} onClick={() => setPullConfirmOpen(false)}>Cancel</Button>
                  <Button color={replaceUnsaved ? 'red' : undefined} disabled={!preview || !!preview.errors?.length} loading={pulling} onClick={() => void pull()}>{replaceUnsaved ? `Pull and replace ${unsaved.length} files` : 'Pull'}</Button>
                </Group>
              </Stack>
            </Modal>
            <Modal opened={undoConfirmOpen} onClose={() => !undoing && setUndoConfirmOpen(false)} title="Undo last pull" centered>
              <Stack>
                <Text>The server goes back to the files from before the pull{status.lastPullAt ? ` of ${new Date(status.lastPullAt).toLocaleString()}` : ''}. Files that were edited since then stay as they are.</Text>
                <Group justify="flex-end">
                  <Button variant="subtle" disabled={undoing} onClick={() => setUndoConfirmOpen(false)}>Cancel</Button>
                  <Button loading={undoing} onClick={() => void undoPull()}>Undo pull</Button>
                </Group>
              </Stack>
            </Modal>
          </>
        )}
      </Stack>
    </Modal>
  );
}
