import { useEffect, useState } from 'react';
import { Button, NumberInput, Select, TextInput } from '@mantine/core';
import { api } from '../../api/client';
import type { ContentItem } from '../../api/types';
import { asRecord, omit } from '../../lib/values';
import { humanize } from '../../model/labels';
import { Card, EditorFrame, EmptyNote, OtherFields, RemoveButton, useYamlForm, type EditorSection } from '../editor/EditorFrame';
import { AssetSelect, assetChoices, type Choice } from '../fields/AssetSelect';
import type { WorkspaceProps } from '../workspaces';
import { TWISTS, type BuiltChamber } from './dungeon';
import { TASKS, TRIAL_ID, chamberKind, soloTrialProblems } from './soloTrials';

const KNOWN = ['dungeon', 'floor', 'task', 'strength', 'twist', 'companion', 'chamber'];

/** Editor for Ariadne's trials.yml: the chambers behind the trials of Hecate. */
export function SoloTrialsWorkspace({ selectedPath, yaml, assets, disabled, onYamlChange }: WorkspaceProps) {
  const { data, error, update } = useYamlForm(yaml, onYamlChange);
  const [added, setAdded] = useState('');
  const [dungeons, setDungeons] = useState<Choice[]>([]);
  const [chambers, setChambers] = useState<BuiltChamber[]>([]);
  useEffect(() => { void api<BuiltChamber[]>('/api/dungeons/chambers').then(setChambers).catch(() => undefined); }, []);
  useEffect(() => {
    let active = true;
    // Without the list, the ID can still be typed.
    api<ContentItem[]>('/api/content/ariadneDungeons').then((files) => active && setDungeons(files.map(({ path }) => path.split('/').at(-1)!.replace(/\.ya?ml$/, '')).map((id) => ({ value: id, label: humanize(id) })))).catch(() => undefined);
    return () => { active = false; };
  }, []);
  const trials = asRecord(data.trials);
  const taken = added in trials;
  const sections: EditorSection[] = Object.entries(trials).map(([id, value]) => {
    const trial = asRecord(value);
    const change = (fields: Record<string, unknown>) => {
      const next: Record<string, unknown> = { ...trial, ...fields };
      for (const key of Object.keys(next)) if (next[key] === undefined || next[key] === '') delete next[key];
      update('trials', { ...trials, [id]: next });
    };
    const task = String(trial.task ?? '').toLowerCase();
    return {
      id, label: humanize(id), problems: soloTrialProblems(id, value),
      render: () => <>
        <Card title={humanize(id)} hint={`Put the way in into the world with /dungeon entrance create trial:${id}. Name and hint are in Hecate, Trials.`}
          action={<RemoveButton label="Remove trial" disabled={disabled} onClick={() => update('trials', omit(trials, [id]))} />}>
          <Select label="Task" description={TASKS.find((entry) => entry.value === task)?.hint} allowDeselect={false} disabled={disabled} data={TASKS.map(({ value, label }) => ({ value, label }))} value={task || null}
            onChange={(next) => next && change({ task: next, companion: next === 'companion' ? trial.companion : undefined, chamber: chamberKind(next) === chamberKind(task) ? trial.chamber : undefined })} />
          {task === 'companion' && <AssetSelect label="Who to protect" opens="aetherMobs" choices={assetChoices(assets.mobs)} value={trial.companion} disabled={disabled} onChange={(next) => change({ companion: next })} />}
          <Select label="Twist" description={TWISTS.find((entry) => entry.value === trial.twist)?.hint} placeholder="None" clearable disabled={disabled} data={TWISTS.map(({ value, label }) => ({ value, label }))}
            value={trial.twist ? String(trial.twist).toLowerCase() : null} onChange={(next) => change({ twist: next ?? undefined })} />
        </Card>
        <Card title="Chamber">
          <AssetSelect label="Built chamber" hint="The same one every time. Without it, one is generated from the blocks of the dungeon." value={trial.chamber} disabled={disabled} onChange={(chamber) => change({ chamber })}
            choices={chambers.filter((chamber) => chamber.kind === chamberKind(task)).map(({ name }) => ({ value: name, label: humanize(name) }))} />
        </Card>
        <Card title="Enemies and look">
          <AssetSelect label="Dungeon" opens="ariadneDungeons" hint="Its enemies, blocks and level are used." choices={dungeons} value={trial.dungeon} disabled={disabled} onChange={(dungeon) => change({ dungeon })} />
          <div className="fieldRow">
            <NumberInput label="Floor" min={1} max={10} allowDecimal={false} value={Number(trial.floor ?? 1)} disabled={disabled} onChange={(next) => next !== '' && change({ floor: Number(next) === 1 ? undefined : Number(next) })} />
            <NumberInput label="Strength of the enemies" suffix=" %" min={10} max={1000} step={10} value={Math.round(Number(trial.strength ?? 1) * 100)} disabled={disabled}
              onChange={(next) => next !== '' && change({ strength: Number(next) === 100 ? undefined : Number(next) / 100 })} />
          </div>
        </Card>
        <OtherFields data={trial} known={KNOWN} disabled={disabled} onChange={change} />
      </>
    };
  });
  sections.push({
    id: '+', label: 'New trial', render: () => (
      <Card title="New trial" hint="Use the ID of a trial from Hecate, Trials, so that passing it counts there.">
        {Object.keys(trials).length === 0 && <EmptyNote>There are no trials yet.</EmptyNote>}
        <div className="listRow">
          <TextInput label="ID" placeholder="old_master" value={added} disabled={disabled} error={added && !TRIAL_ID.test(added) ? 'Small letters, digits and _' : taken ? 'Already exists' : undefined} onChange={(event) => setAdded(event.currentTarget.value.toLowerCase())} />
          <Button className="narrow" disabled={disabled || !TRIAL_ID.test(added) || taken} onClick={() => { update('trials', { ...trials, [added]: { dungeon: 'buried_halls', task: 'hold' } }); setAdded(''); }}>Add</Button>
        </div>
      </Card>
    )
  });
  return <EditorFrame title="Solo trials" path={selectedPath} yaml={yaml} disabled={disabled} error={error} sections={sections} onYamlChange={onYamlChange} />;
}
