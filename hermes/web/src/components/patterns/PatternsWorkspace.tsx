import { Text, TextInput } from '@mantine/core';
import { parse } from 'yaml';
import { asRecord } from '../../lib/values';
import { newestVersion } from '../../model/patterns';
import { AddButton, Card, EditorFrame, useYamlForm, type EditorSection } from '../editor/EditorFrame';
import { RawYamlEditor } from '../fields/RawYamlEditor';
import type { WorkspaceProps } from '../workspaces';
import { usePatterns } from './usePatterns';
import '../authoring/authoring.css';

/** Versions that were published with other content. Incidents rely on them staying as they are. */
export function rewrittenVersions(before: unknown, after: unknown): number[] {
  const old = asRecord(asRecord(before).versions), next = asRecord(asRecord(after).versions);
  return Object.keys(old).filter((number) => JSON.stringify(old[number]) !== JSON.stringify(next[number])).map(Number);
}

/** Editor for incidentPatterns.yml. What a pattern consists of is written as YAML, as its steps have placeholders. */
export function PatternsWorkspace({ selectedPath, yaml, baseYaml, disabled, onYamlChange }: WorkspaceProps) {
  const { data, error, update } = useYamlForm(yaml, onYamlChange);
  const { result } = usePatterns();
  const patterns = asRecord(data.patterns);
  const published = asRecord(safeParse(baseYaml).patterns);
  const sections: EditorSection[] = Object.entries(patterns).map(([id, value]) => {
    const pattern = asRecord(value), versions = asRecord(pattern.versions);
    const newest = Math.max(0, ...Object.keys(versions).map(Number));
    const problems = [...result?.errors.filter((message) => message.startsWith(`Pattern ${id} `)) ?? [], ...rewrittenVersions(published[id], pattern).map((number) => `Version ${number} is published already. Incidents that use it would change without anybody noticing. Add a new version for this.`)];
    const known = result?.patterns[id];
    return {
      id, label: String(pattern.displayName ?? id), problems, render: () => <>
        <Card title="Pattern">
          <TextInput label="Name" value={String(pattern.displayName ?? '')} disabled={disabled} onChange={(event) => update(`patterns.${id}.displayName`, event.currentTarget.value)} />
          <TextInput label="Description" value={String(pattern.description ?? '')} disabled={disabled} onChange={(event) => update(`patterns.${id}.description`, event.currentTarget.value)} />
        </Card>
        {Object.keys(versions).map(Number).sort((left, right) => right - left).map((number) => {
          const version = asRecord(versions[number]), open = !(String(number) in asRecord(asRecord(published[id]).versions));
          return <Card key={number} title={`Version ${number}`} hint={open ? undefined : 'Published, so it stays as it is.'} action={number === newest && !open ? <AddButton disabled={disabled} onClick={() => update('patterns', { ...patterns, [id]: { ...pattern, versions: { ...versions, [number + 1]: { ...structuredClone(version), changes: '' } } } })}>New version</AddButton> : undefined}>
            <TextInput label="What is new" placeholder="Shown when somebody upgrades" value={String(version.changes ?? '')} disabled={disabled || !open} onChange={(event) => update('patterns', withVersion(patterns, id, number, { ...version, changes: event.currentTarget.value }))} />
            <Text size="sm" c="dimmed">{[`${Object.keys(asRecord(version.parameters)).length} questions`, `${Object.keys(asRecord(version.examples)).length} examples`, known && number === newestVersion(known) && 'used for new incidents'].filter(Boolean).join(' · ')}</Text>
          </Card>;
        })}
        <Text size="sm" c="dimmed">Questions, examples and steps are written under Raw YAML.</Text>
      </>
    };
  });
  if (sections.length === 0) sections.push({ id: 'yaml', label: 'Patterns', render: () => <RawYamlEditor value={yaml} disabled={disabled} minRows={28} onChange={onYamlChange} /> });
  return <EditorFrame title="Incident patterns" path={selectedPath} yaml={yaml} disabled={disabled} error={error} sections={sections} onYamlChange={onYamlChange} />;
}

function withVersion(patterns: Record<string, any>, id: string, number: number, version: unknown) {
  return { ...patterns, [id]: { ...patterns[id], versions: { ...asRecord(patterns[id].versions), [number]: version } } };
}

function safeParse(yaml: string): Record<string, any> {
  try {
    return asRecord(parse(yaml || '{}'));
  } catch {
    return {};
  }
}
