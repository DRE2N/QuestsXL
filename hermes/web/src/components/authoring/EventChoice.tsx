import { useMemo } from 'react';
import { Select, Text } from '@mantine/core';
import type { AssetCatalog, QxlEntry } from '../../api/types';
import type { Matches, Selection } from '../../model/authoring';
import { stepAtPath } from '../../model/steps';
import { AssetMultiSelect, assetChoices } from '../fields/AssetSelect';
import { useDraftAnswer } from './draft';
import { ChangedEvents } from './ChangedEvents';
import './authoring.css';

const KINDS = [
  { value: 'list', label: 'Only these events' },
  { value: 'world_events', label: 'All public events and incidents' },
  { value: 'fixed_events', label: 'All public events at a fixed place' },
  { value: 'incidents', label: 'All incidents' }
];

/** The parameters of the step that this replaces. */
export const EVENT_CHOICE_PARAMS = ['event', 'events', 'select', 'exclude'];

const ids = (value: unknown) => Array.isArray(value) ? value.map(String) : typeof value === 'string' && value ? value.split(',').map((id) => id.trim()).filter(Boolean) : [];

/** Which events count for a step: a list, or everything of a kind so that new events count as well. */
export function EventChoice({ entry, assets, disabled, onChange }: { entry: QxlEntry; assets: AssetCatalog; disabled: boolean; onChange: (params: Record<string, unknown>) => void }) {
  const { event, events, select, exclude } = entry.params;
  const kind = select ? String(select).toLowerCase() : 'list';
  const choices = assetChoices(assets.events);
  const { result } = useDraftAnswer<Matches>('matches', {}, { enabled: Boolean(select) });
  const known = useMemo(() => new Set([entry.id]), [entry.id]);
  const selection = result?.selections.find(({ path }) => stepAtPath(path, known, 'quests') === entry.id);
  return <>
    <Select label="Which events count" allowDeselect={false} data={KINDS} value={kind} disabled={disabled}
      onChange={(next) => next && next !== kind && onChange(next === 'list' ? { select: undefined, exclude: undefined, event: selection?.matched.map(({ id }) => id) ?? [] } : { select: next, event: undefined, events: undefined })} />
    {kind === 'list'
      ? <AssetMultiSelect label="Events" choices={choices} value={ids(event ?? events)} disabled={disabled} onChange={(next) => onChange({ event: next, events: undefined })} />
      : <AssetMultiSelect label="Except" placeholder="None" choices={choices} value={ids(exclude)} disabled={disabled} onChange={(next) => onChange({ exclude: next.length > 0 ? next : undefined })} />}
    {kind !== 'list' && selection && <Matched selection={selection} />}
  </>;
}

function Matched({ selection }: { selection: Selection }) {
  const { matched, skipped } = selection;
  return <div className="matched">
    <ChangedEvents selection={selection} />
    <details><summary>{matched.length} {matched.length === 1 ? 'event counts' : 'events count'} now</summary><ul>{matched.map(({ id, name }) => <li key={id}>{name || id}<small>{id}</small></li>)}</ul></details>
    {skipped.length > 0 && <details><summary>{skipped.length} left out</summary><ul>{skipped.map(({ id, name, reason }) => <li key={id}>{name || id}<small>{reason}</small></li>)}</ul></details>}
    {matched.length === 0 && <Text size="sm" c="red">No event counts, so nobody can finish this.</Text>}
  </div>;
}
