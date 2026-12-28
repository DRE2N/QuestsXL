import { useEffect, useState } from 'react';
import { Badge, Button, Checkbox, Group, Loader, Modal, Stack, Text } from '@mantine/core';
import { stringify } from 'yaml';
import { usesOf, type Pattern } from '../../model/patterns';
import { clock } from '../../model/simulation';
import { ask, errorText, useDraft } from '../authoring/draft';
import { DiffView } from '../drafts/DiffView';
import { incidentName } from '../incidents/incidents';

type Expanded = { yaml: string; error?: string | null };
type Changed = { recipe: string; before: Expanded; after: Expanded; same: boolean };
type Result = { seconds: number; broken: string[]; error?: string | null };
type Replay = { example: string; before: Result; after: Result; same: boolean };

/** Brings incidents to another version of their pattern, after showing what that changes in each of them. */
export function UpgradeDialog({ pattern, version, recipes, opened, onClose, onUpgrade }: {
  pattern: Pattern; version: number; recipes: Record<string, unknown>; opened: boolean; onClose: () => void; onUpgrade: (ids: string[]) => void;
}) {
  const { draft } = useDraft();
  const [changed, setChanged] = useState<Changed[]>();
  const [replays, setReplays] = useState<Replay[]>();
  const [error, setError] = useState('');
  const [skipped, setSkipped] = useState<Set<string>>(new Set());
  const [compared, setCompared] = useState('');
  const old = usesOf(recipes, pattern.id).filter(({ use }) => use.version < version);
  const from = Math.max(0, ...old.map(({ use }) => use.version));
  useEffect(() => {
    if (!opened || old.length === 0) return;
    const controller = new AbortController(), patterns = draft?.patterns;
    setChanged(undefined);
    setReplays(undefined);
    setError('');
    setSkipped(new Set());
    Promise.all([
      ask<Changed[]>('pattern-compare', { patterns, version, uses: Object.fromEntries(old.map(({ id }) => [id, stringify(recipes[id])])) }, controller.signal).then(setChanged),
      ask<Replay[]>('pattern-replay', { patterns, pattern: pattern.id, from, to: version }, controller.signal).then(setReplays)
    ]).catch((failure) => { if (!controller.signal.aborted) setError(errorText(failure)); });
    return () => controller.abort();
  }, [opened, pattern.id, version]);
  const possible = changed?.filter(({ after }) => !after.error) ?? [];
  const chosen = possible.filter(({ recipe }) => !skipped.has(recipe));
  return (
    <Modal opened={opened} onClose={onClose} title={`${pattern.name}: version ${version}`} size="xl">
      <Stack>
        <Text size="sm">{pattern.versions[version]?.changes}</Text>
        {error && <Text size="sm" c="red" role="alert">{error}</Text>}
        {!error && (!changed || !replays) && <Text size="sm" c="dimmed"><Loader size={12} mr={8} />Comparing…</Text>}
        {changed && <div className="upgradeList">{changed.map(({ recipe, before, after, same }) => <div key={recipe}>
          <Group justify="space-between" wrap="nowrap">
            <Checkbox checked={!after.error && !skipped.has(recipe)} disabled={Boolean(after.error)} label={incidentName(recipe, recipes[recipe])}
              onChange={() => setSkipped((current) => { const next = new Set(current); if (!next.delete(recipe)) next.add(recipe); return next; })} />
            {after.error ? <Badge color="red" variant="light">Does not fit</Badge> : same ? <Badge color="gray" variant="light">Stays the same</Badge>
              : <Button size="compact-xs" variant="subtle" aria-expanded={compared === recipe} onClick={() => setCompared(compared === recipe ? '' : recipe)}>{compared === recipe ? 'Hide changes' : 'Show changes'}</Button>}
          </Group>
          {after.error && <Text size="sm" c="red">{after.error}</Text>}
          {compared === recipe && <DiffView before={before.yaml} after={after.yaml} />}
        </div>)}</div>}
        {replays && replays.length > 0 && <div>
          <Text fw={600} size="sm">Examples played with both versions</Text>
          <table className="replays"><thead><tr><th>Example</th><th>Version {from}</th><th>Version {version}</th></tr></thead>
            <tbody>{replays.map(({ example, before, after, same }) => <tr key={example}><td>{example}</td><td>{resultText(before)}</td><td>{same ? 'The same' : resultText(after)}</td></tr>)}</tbody></table>
        </div>}
        <Group justify="flex-end">
          <Button variant="subtle" onClick={onClose}>Cancel</Button>
          <Button disabled={chosen.length === 0} onClick={() => { onUpgrade(chosen.map(({ recipe }) => recipe)); onClose(); }}>Change {chosen.length} {chosen.length === 1 ? 'incident' : 'incidents'}</Button>
        </Group>
      </Stack>
    </Modal>
  );
}

function resultText({ seconds, broken, error }: Result) {
  if (error) return error;
  return [seconds < 0 ? 'Is not completed' : `Done after ${clock(seconds)}`, ...broken].join('. ');
}
