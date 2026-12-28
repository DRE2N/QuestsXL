import { useMemo, useState, type ReactNode } from 'react';
import { ActionIcon, Button, Tabs, Title } from '@mantine/core';
import { IconPlus, IconTrash } from '@tabler/icons-react';
import { parseDocument, stringify } from 'yaml';
import { asRecord, isPlainObject, omit } from '../../lib/values';
import { patchYaml } from '../../model/yamlPatch';
import { Hint } from '../fields/FieldLabel';
import { RawYamlEditor } from '../fields/RawYamlEditor';
import { StructuredValueField } from '../fields/StructuredValueField';
import { UsedByTab } from '../authoring/UsedBy';
import { useDraft } from '../authoring/draft';
import { InsightsSummary } from '../insights/InsightsLink';
import './editor.css';

export type FieldChange = (field: string, value: unknown) => void;
export type EditorSection = { id: string; label: string; problems?: string[]; wide?: boolean; render: () => ReactNode };
export type ExtraTab = { id: string; label: string; content: ReactNode };

/** One file as a form. Only one section of it is shown at a time. */
export function EditorFrame({ title, path, yaml, disabled, error, sections, tabs = [], tab, onTab, notice, onYamlChange }: {
  title: string; path: string; yaml: string; disabled: boolean; error?: string; sections: EditorSection[]; tabs?: ExtraTab[]; /** The open tab, if something else can change it. */ tab?: string; onTab?: (tab: string) => void; notice?: ReactNode; onYamlChange: (yaml: string) => void;
}) {
  const [chosen, setChosen] = useState('');
  const section = sections.find((entry) => entry.id === chosen) ?? sections[0];
  const single = sections.length === 1;
  const { draft } = useDraft();
  const shown = draft?.path ? [...tabs, { id: 'connections', label: 'Connections', content: <UsedByTab /> }] : tabs;
  return (
    <div className="editorFrame">
      <header><Title order={2}>{title}</Title>{path && path !== title && <small>{path}</small>}<InsightsSummary /></header>
      {notice}
      <Tabs {...(onTab ? { value: tab === 'yaml' || shown.some(({ id }) => id === tab) ? tab : 'editor', onChange: (next: string | null) => onTab(next ?? 'editor') } : { defaultValue: 'editor' })} keepMounted={false}>
        <Tabs.List>
          <Tabs.Tab value="editor">Editor</Tabs.Tab>
          {shown.map((tab) => <Tabs.Tab key={tab.id} value={tab.id}>{tab.label}</Tabs.Tab>)}
          <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
        </Tabs.List>
        <Tabs.Panel value="editor">
          {error ? <ul className="editorProblems"><li>This file has a mistake that must be fixed in Raw YAML first: {error}</li></ul> : (
            <div className={`editorBody ${[single && 'single', section?.wide && 'wide'].filter(Boolean).join(' ')}`}>
              {!single && <nav className="editorNav" aria-label="Sections">
                {sections.map((entry) => <button key={entry.id} type="button" aria-current={entry === section} onClick={() => setChosen(entry.id)}>{entry.label}{!!entry.problems?.length && <i role="img" aria-label="Has problems" />}</button>)}
              </nav>}
              <div className="editorPane" key={`${path}:${section?.id}`}>
                {!!section?.problems?.length && <ul className="editorProblems">{section.problems.map((problem) => <li key={problem}>{problem}</li>)}</ul>}
                {section?.render()}
              </div>
            </div>
          )}
        </Tabs.Panel>
        {shown.map((tab) => <Tabs.Panel key={tab.id} value={tab.id}>{tab.content}</Tabs.Panel>)}
        <Tabs.Panel value="yaml"><RawYamlEditor value={yaml} disabled={disabled} minRows={28} onChange={onYamlChange} /></Tabs.Panel>
      </Tabs>
    </div>
  );
}

/** The content of a file and how to change it. Comments and the order of untouched parts stay as they are. */
export function useYamlForm(yaml: string, onYamlChange: (yaml: string) => void) {
  const { data, error } = useMemo(() => parseForm(yaml), [yaml]);
  const write = (next: Record<string, unknown>) => onYamlChange(patchYaml(yaml, stringify(data), stringify(next)));
  /** Changes top-level fields. `undefined` removes one. */
  const patch = (fields: Record<string, unknown>) => {
    const next: Record<string, unknown> = { ...data, ...fields };
    for (const [key, value] of Object.entries(next)) if (value === undefined) delete next[key];
    write(next);
  };
  /** Changes one field by its path, such as `name.en`. */
  const update: FieldChange = (field, value) => {
    if (field === '$replace') write(asRecord(value));
    else if (field === '$patch') patch(asRecord(value));
    else {
      const next = structuredClone(data);
      setPath(next, field, value);
      write(next);
    }
  };
  return { data, error, update, patch };
}

function parseForm(yaml: string): { data: Record<string, any>; error?: string } {
  const doc = parseDocument(yaml || '{}');
  if (doc.errors.length > 0) return { data: {}, error: doc.errors[0].message };
  return { data: asRecord(doc.toJS()) };
}

export function setPath(target: Record<string, any>, path: string, value: unknown) {
  const parts = path.split('.');
  const last = parts.pop()!;
  let current = target;
  for (const part of parts) {
    if (!isPlainObject(current[part])) current[part] = {};
    current = current[part];
  }
  if (value === undefined) delete current[last];
  else current[last] = value;
}

/** A group of fields that belong together. */
export function Card({ title, hint, action, children }: { title: string; hint?: string; action?: ReactNode; children: ReactNode }) {
  return <section className="editorCard"><header><h3>{title}</h3>{hint && <Hint text={hint} />}{action}</header>{children}</section>;
}

/** Fields that authors rarely need. */
export function Advanced({ label = 'Advanced', children }: { label?: string; children: ReactNode }) {
  return <details className="editorAdvanced"><summary>{label}</summary><div className="editorCard">{children}</div></details>;
}

/** What a file has beyond the fields of its editor. Shows nothing if there is nothing. */
export function OtherFields({ data, known, disabled, onChange }: { data: Record<string, unknown>; known: readonly string[]; disabled: boolean; onChange: (fields: Record<string, unknown>) => void }) {
  const others = omit(data, known);
  if (Object.keys(others).length === 0) return null;
  return <Advanced label="Other fields in this file"><StructuredValueField label="Other fields" value={others} disabled={disabled} onChange={(next) => {
    const removed = Object.fromEntries(Object.keys(others).map((key) => [key, undefined]));
    onChange({ ...removed, ...omit(asRecord(next), known) });
  }} /></Advanced>;
}

export function AddButton({ children, disabled, onClick }: { children: string; disabled: boolean; onClick: () => void }) {
  if (disabled) return null;
  return <Button size="compact-sm" variant="light" w="fit-content" leftSection={<IconPlus size={14} />} onClick={onClick}>{children}</Button>;
}

export function RemoveButton({ label, disabled, onClick }: { label: string; disabled: boolean; onClick: () => void }) {
  return <ActionIcon variant="subtle" size="lg" aria-label={label} title={label} disabled={disabled} onClick={onClick}><IconTrash size={16} /></ActionIcon>;
}

export function EmptyNote({ children }: { children: ReactNode }) {
  return <p className="emptyNote">{children}</p>;
}
