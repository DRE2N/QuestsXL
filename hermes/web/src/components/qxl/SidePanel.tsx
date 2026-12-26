import { useMemo, type ReactNode } from 'react';
import { Badge, ScrollArea, Stack, Tabs, Text } from '@mantine/core';
import { IconAlertTriangle, IconArrowRight, IconCircleCheck } from '@tabler/icons-react';
import type { Catalog, ContentType, QxlDocument } from '../../api/types';
import type { Names } from '../../model/describe';
import { outgoingConnections } from '../../model/connections';
import type { UsedBy } from '../../model/editBuffers';
import type { CheckMessage } from '../checks/CheckMessageCard';

export type PanelTab = 'edit' | 'problems' | 'connections';

export function SidePanel({ tab, onTab, edit, problems, checked, connections }: { tab: PanelTab; onTab: (tab: PanelTab) => void; edit?: ReactNode; problems: CheckMessage[]; checked: ReactNode; connections: ReactNode }) {
  const open = problems.filter((problem) => problem.severity !== 'info').length;
  const failed = problems.some((problem) => (problem.severity ?? 'error') === 'error');
  return (
    <Tabs value={edit || tab !== 'edit' ? tab : 'problems'} onChange={(value) => onTab((value as PanelTab) ?? 'edit')} className="sidePanel">
      <Tabs.List grow>
        {edit && <Tabs.Tab value="edit">Edit</Tabs.Tab>}
        <Tabs.Tab value="problems" rightSection={open > 0 ? <Badge size="sm" color={failed ? 'red' : 'yellow'} variant="filled" autoContrast>{open}</Badge> : undefined}>Problems</Tabs.Tab>
        <Tabs.Tab value="connections">Connections</Tabs.Tab>
      </Tabs.List>
      {edit && <Tabs.Panel value="edit"><Scroll>{edit}</Scroll></Tabs.Panel>}
      <Tabs.Panel value="problems"><Scroll>{checked}</Scroll></Tabs.Panel>
      <Tabs.Panel value="connections"><Scroll>{connections}</Scroll></Tabs.Panel>
    </Tabs>
  );
}

function Scroll({ children }: { children: ReactNode }) {
  return <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px) - 44px)" type="auto">{children}</ScrollArea>;
}

const SEVERITY_ORDER = { error: 0, warning: 1, info: 2 };

export function ProblemList({ messages, checked, onNavigate }: { messages: CheckMessage[]; checked: boolean; onNavigate: (message: CheckMessage) => void }) {
  const sorted = [...messages].sort((left, right) => SEVERITY_ORDER[left.severity ?? 'error'] - SEVERITY_ORDER[right.severity ?? 'error']);
  if (sorted.length === 0) return <p className="panelEmpty">{checked ? <><IconCircleCheck size={18} aria-hidden />No problems found. The file is checked again after every change.</> : 'This file was not checked yet.'}</p>;
  return (
    <ul className="problemList">
      {sorted.map((message, index) => {
        const target = Boolean(message.path || message.line);
        const details = (message.stacktrace || message.stackPreview || '').trim();
        return (
          <li key={index} className={message.severity ?? 'error'}>
            <button type="button" disabled={!target} onClick={() => onNavigate(message)}>
              {message.severity === 'info' ? <IconCircleCheck size={17} aria-hidden /> : <IconAlertTriangle size={17} aria-hidden />}
              <span>
                <b>{message.message || message.title}</b>
                {message.hint && <span>{message.hint}</span>}
                <small>{[message.path ?? message.location, message.line && `line ${message.line}`].filter(Boolean).join(', ')}</small>
              </span>
            </button>
            {details && <details><summary>Technical details</summary><pre>{details}</pre></details>}
          </li>
        );
      })}
    </ul>
  );
}

export function ConnectionList({ doc, catalog, names, usedBy, path, types, onOpenId, onOpenPath }: {
  doc: QxlDocument; catalog: Catalog; names: Names; usedBy: UsedBy[]; path: string; types: ContentType[];
  onOpenId: (type: string, id: string) => void; onOpenPath: (type: string, path: string) => void;
}) {
  const uses = useMemo(() => outgoingConnections(doc, catalog, names), [doc, catalog, names]);
  const label = (type: string) => types.find((item) => item.id === type)?.label ?? type;
  const users = Array.from(new Set(usedBy.map((use) => use.source))).filter((source) => source !== path && source.includes('/'));
  return (
    <Stack p="md" gap={4}>
      <Text fw={600}>Used by</Text>
      {users.length === 0 && <Text size="sm" c="dimmed">No other file refers to this one.</Text>}
      {users.map((source) => {
        const slash = source.indexOf('/');
        return <ConnectionButton key={source} label={source.slice(slash + 1).replace(/\.ya?ml$/, '')} kind={label(source.slice(0, slash))} onClick={() => onOpenPath(source.slice(0, slash), source.slice(slash + 1))} />;
      })}
      <Text fw={600} mt="md">Uses</Text>
      {uses.length === 0 && <Text size="sm" c="dimmed">No mobs, items, quests or dialogues yet.</Text>}
      {uses.map((use) => <ConnectionButton key={`${use.type}/${use.id}`} label={use.label} kind={label(use.type)} onClick={() => onOpenId(use.type, use.id)} />)}
    </Stack>
  );
}

function ConnectionButton({ label, kind, onClick }: { label: string; kind: string; onClick: () => void }) {
  return <button type="button" className="connectionButton" onClick={onClick}><span>{label}<small>{kind}</small></span><IconArrowRight size={16} aria-hidden /></button>;
}
