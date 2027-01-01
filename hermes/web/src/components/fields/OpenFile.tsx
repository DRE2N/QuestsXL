import type { ReactNode } from 'react';
import { ActionIcon } from '@mantine/core';
import { IconArrowRight } from '@tabler/icons-react';
import { useDraft } from '../authoring/draft';
import './fields.css';

/** Where something with this ID can be edited, or nothing if that is no file of its own or already open. */
function useFile(type: string | undefined, id: unknown) {
  const { draft, find, open } = useDraft();
  const path = type && id ? find(type, String(id)) : undefined;
  return !path || draft?.type === type && draft?.path === path ? undefined : () => open(type!, path);
}

/** Opens the file of something that is named in a text. Only the text is left if there is no such file. */
export function FileLink({ type, id, children }: { type: string; id: string; children: string }) {
  const open = useFile(type, id);
  return open ? <button type="button" className="textButton fileLink" title={`Open ${children}`} onClick={open}>{children}<IconArrowRight size={14} aria-hidden /></button> : <span>{children}</span>;
}

/** An input with a button that opens the file of what is chosen in it. */
function WithFile({ type, id, children }: { type: string; id: unknown; children: ReactNode }) {
  const open = useFile(type, id);
  return <div className="inputWithFile">{children}{open && <ActionIcon variant="default" size={36} aria-label="Open what is chosen" title="Open" onClick={open}><IconArrowRight size={16} /></ActionIcon>}</div>;
}

/** For the `inputContainer` of a field that names other content. */
export const fileButton = (type: string | undefined, id: unknown) => type ? (input: ReactNode) => <WithFile type={type} id={id}>{input}</WithFile> : undefined;
