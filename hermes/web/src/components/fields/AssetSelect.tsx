import { useState } from 'react';
import { MultiSelect, Select, TagsInput, TextInput, type ComboboxItem, type OptionsFilter } from '@mantine/core';
import type { AssetOption } from '../../api/types';
import { plainText } from '../../model/describe';
import { humanize } from '../../model/labels';
import { fileButton } from './OpenFile';

export type Choice = { value: string; label: string };

/** Choices with the names players see. Two things with the same name also show their id. */
export function assetChoices(options: AssetOption[] | undefined): Choice[] {
  const byId = new Map((options ?? []).filter((option) => option.id).map((option) => [option.id, labelOf(option)]));
  const count = new Map<string, number>();
  for (const label of byId.values()) count.set(label, (count.get(label) ?? 0) + 1);
  return [...byId].map(([value, label]) => ({ value, label: count.get(label)! > 1 && label !== value ? `${label} (${value})` : label }));
}

/** The name for players, or the ID in words. Other labels are only used if they say more than the ID or the file. */
function labelOf({ id, label, displayName }: AssetOption) {
  const name = plainText(displayName);
  if (name) return name;
  const technical = !label || label === id || /\.ya?ml$/i.test(label) || label.endsWith(`/${id}`);
  return technical ? humanize(id.split('/').at(-1)!) : label;
}

/** Finds choices by their name as well as by their ID. */
const byNameOrId: OptionsFilter = ({ options, search, limit }) => {
  const words = search.toLowerCase().split(/\s+/).filter(Boolean);
  return (options as ComboboxItem[]).filter(({ label, value }) => words.every((word) => `${label} ${value}`.toLowerCase().includes(word))).slice(0, limit);
};

/** Keeps values that are not in the list, so that nothing gets lost. */
export function withCurrent(choices: Choice[], values: string[]): Choice[] {
  const missing = values.filter((value) => value && !choices.some((choice) => choice.value === value));
  return missing.length > 0 ? [...choices, ...missing.map((value) => ({ value, label: `${value} (not found)` }))] : choices;
}

type Props = { label: string; hideLabel?: boolean; hint?: string; error?: string; choices: Choice[]; disabled: boolean; placeholder?: string };

export function AssetSelect({ label, hideLabel, hint, error, choices, value, disabled, placeholder, allowOther, opens, onChange }: Props & {
  value: unknown;
  /** Also takes an ID that is typed. The list only has what is published, so this is how a draft is referred to. */
  allowOther?: boolean;
  /** The type of content it names, to open what is chosen. */
  opens?: string;
  onChange: (value: string) => void;
}) {
  const [typed, setTyped] = useState('');
  const current = value == null ? '' : String(value);
  const labels = { ...(hideLabel ? { 'aria-label': label } : { label }), description: hideLabel ? undefined : hint, error, disabled, placeholder, inputContainer: fileButton(opens, current) };
  // Without a catalog, such as offline, the id can still be typed.
  if (choices.length === 0) return <TextInput {...labels} value={current} onChange={(event) => onChange(event.currentTarget.value)} />;
  if (allowOther) {
    // What is typed is offered as an ID if it can be one. A search for a name with spaces is not.
    const others = [...new Set([current, /^[\w:.-]+$/.test(typed.trim()) ? typed.trim() : ''])].filter((id) => id && !choices.some((choice) => choice.value === id || choice.label === id));
    return <Select {...labels} searchable clearable filter={byNameOrId} limit={100} nothingFoundMessage="Nothing found" value={current || null} data={[...choices, ...others.map((id) => ({ value: id, label: id }))]} onSearchChange={setTyped} onChange={(next) => onChange(next ?? '')} />;
  }
  return <Select {...labels} searchable clearable filter={byNameOrId} limit={100} nothingFoundMessage="Nothing found" value={current || null} data={withCurrent(choices, [current])} onChange={(next) => onChange(next ?? '')} />;
}

export function AssetMultiSelect({ label, hint, error, choices, value, disabled, placeholder, onChange }: Props & { value: unknown; onChange: (value: string[]) => void }) {
  const current = Array.isArray(value) ? value.map(String) : [];
  const shared = { label, description: hint, error, disabled, value: current, onChange };
  // Without a catalog, such as offline, the ids can still be typed.
  if (choices.length === 0) return <TagsInput {...shared} placeholder={current.length === 0 ? 'Type an ID and press Enter' : undefined} acceptValueOnBlur />;
  return <MultiSelect {...shared} placeholder={current.length === 0 ? placeholder ?? 'Search' : undefined} searchable clearable filter={byNameOrId} limit={100} nothingFoundMessage="Nothing found" data={withCurrent(choices, current)} />;
}
