import { useState } from 'react';
import { Button, Popover, ScrollArea, Text } from '@mantine/core';
import { IconArrowRight } from '@tabler/icons-react';
import type { Use } from '../../model/authoring';
import { plainText } from '../../model/describe';
import { humanize } from '../../model/labels';
import { useDraft, useDraftAnswer } from './draft';
import './authoring.css';

/** The files that name something from the open one, across all plugins. */
export function useUses(enabled = true) {
  return useDraftAnswer<Use[]>('uses', {}, { enabled, delay: 1500 });
}

export function UseList({ uses, grouped = false }: { uses: Use[]; grouped?: boolean }) {
  const { open } = useDraft();
  if (uses.length === 0) return <Text size="sm" c="dimmed">Nothing else on the server needs this.</Text>;
  return <>{uses.map((use) => <button key={`${use.type}/${use.path}/${use.id}/${use.target}`} type="button" className="connectionButton" onClick={() => open(use.type, use.path)}>
    <span>{plainText(use.name) || humanize(use.id)}<small>{[!grouped && typeName(use.type), use.target, use.times > 1 && `${use.times} times`].filter(Boolean).join(' · ')}</small></span><IconArrowRight size={16} aria-hidden />
  </button>)}</>;
}

/** Such as “Mobs” for `aetherMobs`. */
export const typeName = (type: string) => humanize(type.replace(/^(aether|hephaestus|hecate|spellbook|factions|ariadne)(?=[A-Z])/, ''));

/** Everything that uses the open file, by kind, for editors without a panel at the side. */
export function UsedByTab() {
  const { result, error } = useUses();
  if (!result) return <div className="usedByTab"><Text size="sm" c={error ? 'red' : 'dimmed'}>{error ?? 'Looking…'}</Text></div>;
  const kinds = [...new Set(result.map(({ type }) => type))];
  return (
    <div className="usedByTab">
      {kinds.length === 0 && <UseList uses={[]} />}
      {kinds.map((kind) => <section key={kind}><h3>{typeName(kind)}</h3><UseList grouped uses={result.filter(({ type }) => type === kind)} /></section>)}
    </div>
  );
}

/** Answers "who uses this?" next to the title. */
export function UsedByButton() {
  const [opened, setOpened] = useState(false);
  const { draft } = useDraft();
  const { result, error } = useUses(opened);
  if (!draft?.path) return null;
  return (
    <Popover opened={opened} onChange={setOpened} position="bottom-start" width={380} withinPortal>
      <Popover.Target><Button size="compact-xs" variant="subtle" aria-expanded={opened} onClick={() => setOpened(!opened)}>Who uses this?</Button></Popover.Target>
      <Popover.Dropdown><ScrollArea.Autosize mah={420}>{error ? <Text size="sm" c="red">{error}</Text> : result ? <UseList uses={result} /> : <Text size="sm" c="dimmed">Looking…</Text>}</ScrollArea.Autosize></Popover.Dropdown>
    </Popover>
  );
}
