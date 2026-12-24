import type { ReactNode } from 'react';
import { Tooltip } from '@mantine/core';
import { IconHelpCircle } from '@tabler/icons-react';

/** The name of a field with help on demand, and room for a small control at the end. */
export function FieldLabel({ label, hint, children }: { label: string; hint?: string; children?: ReactNode }) {
  return (
    <div className="fieldLabel">
      <span>{label}</span>
      {hint && <Hint text={hint} />}
      {children && <div>{children}</div>}
    </div>
  );
}

export function Hint({ text }: { text: string }) {
  return <Tooltip label={text} multiline maw={320} events={{ hover: true, focus: true, touch: true }}><button type="button" className="hintButton" aria-label={text}><IconHelpCircle size={14} /></button></Tooltip>;
}
