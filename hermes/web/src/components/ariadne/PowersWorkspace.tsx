import { NumberInput, Slider } from '@mantine/core';
import { asRecord } from '../../lib/values';
import { Card, EditorFrame, useYamlForm, type EditorSection } from '../editor/EditorFrame';
import { FieldLabel } from '../fields/FieldLabel';
import { PlainTranslationField } from '../fields/TranslationField';
import type { WorkspaceProps } from '../workspaces';
import { POWER_GROUPS, fillText, groupOf, powerProblems, valueLabel, isShare } from './powers';
import './ariadne.css';

/** Editor for powers.yml. What a power does is part of the plugin, so there is nothing to add or remove here. */
export function PowersWorkspace({ selectedPath, yaml, disabled, onYamlChange }: WorkspaceProps) {
  const { data, error, update } = useYamlForm(yaml, onYamlChange);
  const powers = Object.entries(data).map(([id, power]) => ({ id, power: asRecord(power) }));
  const sections: EditorSection[] = POWER_GROUPS.map(({ id, label, hint }) => {
    const shown = powers.filter(({ power }) => groupOf(power) === id);
    return {
      id, label, problems: shown.flatMap(({ id: power, power: content }) => powerProblems(content).map((problem) => `${content.name?.en || power}: ${problem}`)),
      render: () => <Card title={label} hint={hint}>{shown.map(({ id: power, power: content }) => <PowerRow key={power} id={power} power={content} disabled={disabled} update={update} />)}</Card>
    };
  }).filter((section) => powers.some(({ power }) => groupOf(power) === section.id));
  return <EditorFrame title="Powers" path={selectedPath} yaml={yaml} disabled={disabled} error={error} sections={sections} onYamlChange={onYamlChange} />;
}

function PowerRow({ id, power, disabled, update }: { id: string; power: Record<string, any>; disabled: boolean; update: (field: string, value: unknown) => void }) {
  const values = asRecord(power.values);
  const boon = power.kind === 'boon';
  return (
    <details className="powerRow">
      <summary><b>{power.name?.en || id}</b>{power.kind === 'threshold' && <small>from {power.at} boons</small>}<span>{fillText(String(power.text?.en ?? ''), values)}</span></summary>
      <div className="editorCard">
        <PlainTranslationField label="Name" value={power.name} disabled={disabled} onChange={(language, text) => update(`${id}.name.${language}`, text)} />
        <PlainTranslationField label="Description" hint="{damage} shows a number and {damage%} shows it as a percentage." long value={power.text} disabled={disabled} onChange={(language, text) => update(`${id}.text.${language}`, text)} />
        <PlainTranslationField label="Short effect" hint={boon ? 'For the player list (Tab). Numbers show the sum of all stacks. Boons with the same short effect become one entry, and a comma separates two effects.' : 'For the player list (Tab).'} value={power.short} disabled={disabled} onChange={(language, text) => update(`${id}.short.${language}`, text)} />
        {(Object.keys(values).length > 0 || power.kind === 'threshold') && <div className="fieldRow">
          {Object.entries(values).map(([key, value]) => {
            const share = isShare(key, power);
            return <NumberInput key={key} label={valueLabel(key)} suffix={share ? ' %' : undefined} value={share ? Math.round(Number(value) * 1000) / 10 : Number(value)} disabled={disabled}
              onChange={(next) => next !== '' && update(`${id}.values.${key}`, share ? Math.round(Number(next) * 10) / 1000 : Number(next))} />;
          })}
          {power.kind === 'threshold' && <NumberInput label="Boons needed" min={1} allowDecimal={false} value={Number(power.at ?? 1)} disabled={disabled} onChange={(next) => Number(next) > 0 && update(`${id}.at`, Number(next))} />}
        </div>}
        {boon && <>
          <NumberInput label="Can be taken" description="Its numbers count again each time." suffix=" times" maw={180} min={1} allowDecimal={false} value={Number(power.max ?? 1)} disabled={disabled} onChange={(next) => Number(next) > 0 && update(`${id}.max`, Number(next))} />
          <div>
            <FieldLabel label="Offered" />
            <Slider mt={6} mb={18} maw={360} min={0.1} max={2} step={0.1} label={(value) => value.toFixed(1)} marks={[{ value: 0.1, label: 'rarely' }, { value: 1, label: 'normal' }, { value: 2, label: 'often' }]} value={Number(power.weight ?? 1)} disabled={disabled}
              onChange={(value) => update(`${id}.weight`, value === 1 ? undefined : value)} />
          </div>
        </>}
      </div>
    </details>
  );
}
