import { useEffect, useMemo, useState } from 'react';
import { Button, Loader, Text } from '@mantine/core';
import { IconAlertTriangle, IconCircleCheck, IconPlus } from '@tabler/icons-react';
import type { BundleCheck, BundleIssue, Matches } from '../../model/authoring';
import { plainText } from '../../model/describe';
import { humanize } from '../../model/labels';
import { ChangedEvents } from './ChangedEvents';
import { ask, errorText } from './draft';
import { typeName } from './UsedBy';
import './authoring.css';

export type BundleItem = { type: string; path: string; yaml: string };
const MATCHED = ['quests', 'events', 'incidents'];

/** One entry for each problem, with all the places that have it. */
export function groupIssues(issues: BundleIssue[]) {
  const groups = new Map<string, BundleIssue & { count: number }>();
  for (const issue of issues) {
    const key = [issue.title, issue.title === 'Missing translation' ? '' : issue.message, issue.title === 'Still used' ? '' : `${issue.type}/${issue.path}`].join('\n');
    const known = groups.get(key);
    if (known) {
      known.count++;
      known.affects = [...new Set([...known.affects, ...issue.affects])];
    } else groups.set(key, { ...issue, count: 1 });
  }
  return [...groups.values()].sort((left, right) => Number(right.error) - Number(left.error));
}

/** What the files mean for everything else, together and before they go live. */
export function BundleReport({ items, onAdd, onOpen }: { items: BundleItem[]; /** Takes another draft along. */ onAdd?: (file: { type: string; path: string }) => void; onOpen?: (file: { type: string; path: string }) => void }) {
  const [state, setState] = useState<{ check?: BundleCheck; matches: Array<{ path: string; matches: Matches }>; error?: string }>();
  const [pending, setPending] = useState(true);
  const question = JSON.stringify(items);
  useEffect(() => {
    if (items.length === 0) { setState({ matches: [] }); setPending(false); return; }
    const controller = new AbortController();
    setPending(true);
    const timer = window.setTimeout(async () => {
      try {
        const [check, ...matches] = await Promise.all([
          ask<BundleCheck>('check', { items }, controller.signal),
          ...items.filter(({ type }) => MATCHED.includes(type)).slice(0, 20).map(async (item) => ({ path: item.path, matches: await ask<Matches>('matches', item, controller.signal).catch(() => ({ selections: [], quests: [] })) }))
        ]);
        if (!controller.signal.aborted) setState({ check, matches });
      } catch (failure) {
        if (!controller.signal.aborted) setState({ matches: [], error: errorText(failure) });
      } finally {
        if (!controller.signal.aborted) setPending(false);
      }
    }, 350);
    return () => { window.clearTimeout(timer); controller.abort(); };
  }, [question]);
  const issues = useMemo(() => groupIssues(state?.check?.issues ?? []), [state]);
  if (items.length === 0) return null;
  if (!state) return <Text size="sm" c="dimmed"><Loader size={12} mr={8} />Checking what else depends on it…</Text>;
  const users = new Map((state.check?.uses ?? []).flatMap(({ users }) => users).filter((use) => !items.some((item) => item.type === use.type && item.path === use.path)).map((use) => [`${use.type}/${use.path}/${use.id}`, use]));
  const changes = state.matches.flatMap(({ path, matches }) => [
    ...matches.selections.filter(({ added, removed }) => added.length + removed.length > 0).map((selection) => ({ key: `${path} ${selection.path}`, label: `Events that count in ${nameOf(path)}`, selection })),
    ...matches.quests.filter(({ change }) => change !== 'same').map((quest) => ({ key: `${path} ${quest.quest} ${quest.event}`, label: `${quest.name || quest.quest}${quest.period ? ` (${quest.period})` : ''}`, selection: { added: quest.change === 'added' ? [quest.event] : [], removed: quest.change === 'removed' ? [quest.event] : [] } }))
  ]);
  return (
    <section className="bundleReport" aria-busy={pending} aria-live="polite">
      {state.error && <Text size="sm" c="red">The check failed: {state.error}</Text>}
      {!state.error && issues.length === 0 && <p className="fine"><IconCircleCheck size={17} aria-hidden />Everything these files need is there.</p>}
      {issues.length > 0 && <ul>{issues.map((issue, index) => <li key={index} className={issue.error ? 'error' : 'warning'}>
        <IconAlertTriangle size={17} aria-hidden />
        <div><b>{issue.title}{issue.count > 1 && ` (${issue.count})`}</b><span>{issue.message}</span>
          <small>{[nameOf(issue.path), issue.affects.length > 0 && `Players notice it in ${issue.affects.map((name) => plainText(name)).join(', ')}`].filter(Boolean).join(' · ')}</small></div>
        {issue.needed && onAdd ? <Button size="compact-xs" variant="light" leftSection={<IconPlus size={13} />} onClick={() => onAdd(issue.needed!)}>Take along</Button>
          : onOpen && <Button size="compact-xs" variant="subtle" onClick={() => onOpen(issue)}>Open</Button>}
      </li>)}</ul>}
      {changes.length > 0 && <div className="matched">{changes.map(({ key, label, selection }) => <div key={key}><b>{label}</b><ChangedEvents selection={selection} /></div>)}</div>}
      {users.size > 0 && <details><summary>Used by {users.size} {users.size === 1 ? 'other thing' : 'other things'}</summary>
        <ul className="plainList">{[...users.values()].map((use) => <li key={`${use.type}/${use.path}/${use.id}`}>{plainText(use.name) || humanize(use.id)}<small>{typeName(use.type)}</small></li>)}</ul></details>}
    </section>
  );
}

const nameOf = (path: string) => path.split('/').at(-1)!.replace(/\.ya?ml$/i, '');
