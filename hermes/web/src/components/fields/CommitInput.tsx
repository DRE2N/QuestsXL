import { useEffect, useState } from 'react';
import { TextInput } from '@mantine/core';

/** A text field for ids. The change is applied on Enter or when leaving the field, as every step of typing would be another id. */
export function CommitInput({ label, description, value, disabled, validate, onCommit }: {
  label: string; description?: string; value: string; disabled: boolean; validate?: (next: string) => string | undefined; onCommit: (next: string) => void;
}) {
  const [text, setText] = useState(value);
  useEffect(() => setText(value), [value]);
  const next = text.trim();
  const error = next === value ? undefined : next ? validate?.(next) : 'Required';
  return (
    <TextInput label={label} description={description} value={text} disabled={disabled} error={error}
      onChange={(event) => setText(event.currentTarget.value)}
      onKeyDown={(event) => { if (event.key === 'Enter') event.currentTarget.blur(); if (event.key === 'Escape') setText(value); }}
      onBlur={() => { if (next !== value && !error) onCommit(next); else setText(value); }} />
  );
}
