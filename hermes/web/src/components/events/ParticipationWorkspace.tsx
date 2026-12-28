import { useState } from 'react';
import { Button, NumberInput, TextInput } from '@mantine/core';
import { asRecord, omit } from '../../lib/values';
import { Card, EditorFrame, EmptyNote, RemoveButton, useYamlForm } from '../editor/EditorFrame';
import type { WorkspaceProps } from '../workspaces';

const POINTS = [{ key: 'mobKill', label: 'Killing a mob' }, { key: 'interaction', label: 'Using something' }, { key: 'support', label: 'Healing others' }];

/** Editor for participationProfiles.yml: what counts as taking part in an event. */
export function ParticipationWorkspace({ selectedPath, yaml, disabled, onYamlChange }: WorkspaceProps) {
  const { data, error, update } = useYamlForm(yaml, onYamlChange);
  const [added, setAdded] = useState('');
  const taken = added in data, valid = /^[a-z][a-z0-9_-]{0,47}$/.test(added);
  return <EditorFrame title="Participation rules" path={selectedPath} yaml={yaml} disabled={disabled} error={error} onYamlChange={onYamlChange} sections={[{ id: 'rules', label: 'Rules', render: () => (
    <Card title="Points for taking part" hint="Events choose one of these. Healing somebody who takes part counts at most once every ten seconds.">
      {Object.keys(data).length === 0 && <EmptyNote>No rules yet.</EmptyNote>}
      {Object.entries(data).map(([id, value]) => <div key={id} className="listRow">
        <TextInput label="ID" value={id} readOnly />
        {POINTS.map(({ key, label }) => <NumberInput key={key} label={label} min={0} max={1000} allowDecimal={false} value={Number(asRecord(value)[key] ?? 0)} disabled={disabled}
          onChange={(points) => update('$patch', { [id]: { ...asRecord(value), [key]: Math.round(Number(points) || 0) } })} />)}
        <RemoveButton label={`Remove ${id}`} disabled={disabled} onClick={() => update('$replace', omit(data, [id]))} />
      </div>)}
      {!disabled && <div className="listRow">
        <TextInput aria-label="ID of new rules" placeholder="ID of new rules" value={added} error={taken ? 'Already exists' : added && !valid ? 'Small letters, digits, _ and -' : undefined} onChange={(event) => setAdded(event.currentTarget.value.toLowerCase())} />
        <Button className="narrow" variant="light" disabled={!valid || taken} onClick={() => { update('$patch', { [added]: { mobKill: 1, interaction: 2, support: 1 } }); setAdded(''); }}>Add</Button>
      </div>}
    </Card>
  ) }]} />;
}
