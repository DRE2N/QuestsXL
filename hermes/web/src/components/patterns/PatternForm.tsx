import { NumberInput, Select, Switch } from '@mantine/core';
import type { AssetCatalog } from '../../api/types';
import { filledName } from '../../model/filled';
import { shownParameters, valueOf, type PatternParameter, type PatternVersion, type Route } from '../../model/patterns';
import { AssetSelect, assetChoices } from '../fields/AssetSelect';
import { THREATS } from '../incidents/incidents';
import { FieldLabel } from '../fields/FieldLabel';
import { TranslationField } from '../fields/TranslationField';
import { ValueField } from '../fields/ValueField';
import { RouteField } from './RouteField';

/** Shown by their names instead of numbers. */
const THREAT_FIELDS = ['minThreat', 'maxThreat'];


/** The questions of a pattern. Only the ones that matter for the answers so far are shown. */
export function PatternForm({ version, values, assets, disabled, onChange }: { version: PatternVersion; values: Record<string, unknown>; assets: AssetCatalog; disabled: boolean; onChange: (values: Record<string, unknown>) => void }) {
  const set = (id: string, value: unknown) => {
    const next = { ...values, [id]: value };
    if (value === undefined || value === '') delete next[id];
    onChange(next);
  };
  return <div className="patternForm">{shownParameters(version, values).map((parameter) => <Field key={parameter.id} parameter={parameter} value={valueOf(parameter, values)} assets={assets} disabled={disabled} onChange={(value) => set(parameter.id, value)} />)}</div>;
}

function Field({ parameter, value, assets, disabled, onChange }: { parameter: PatternParameter; value: unknown; assets: AssetCatalog; disabled: boolean; onChange: (value: unknown) => void }) {
  const { id, type, label, help, minimum, maximum, suggested, options } = parameter;
  if (type === 'boolean') return <Switch label={label} description={help} checked={value === true} disabled={disabled} onChange={(event) => onChange(event.currentTarget.checked)} />;
  if (type === 'choice') return <Select label={label} description={help} allowDeselect={false} maw={460} data={Object.entries(options ?? {}).map(([option, name]) => ({ value: option, label: String(name) }))} value={String(value ?? '')} disabled={disabled} onChange={(next) => next && onChange(next)} />;
  if (type === 'translatable') return <TranslationField label={label} hint={help} value={value} disabled={disabled} compact onChange={onChange} />;
  if (type === 'number' && THREAT_FIELDS.includes(id)) return <Select label={label} allowDeselect={false} maw={220} data={THREATS.map((name, index) => ({ value: String(index), label: name }))} value={String(value ?? 0)} disabled={disabled} onChange={(next) => next && onChange(Number(next))} />;
  if (type === 'number') return <NumberInput label={label} description={help} maw={220} min={minimum} max={maximum} allowDecimal={false} placeholder={suggested != null ? `Such as ${suggested}` : undefined}
    value={typeof value === 'number' ? value : ''} disabled={disabled} onChange={(next) => onChange(next === '' ? undefined : Math.round(Number(next)))} />;
  if (type === 'mob') return <div style={{ maxWidth: 460 }}><AssetSelect label={label} hint={help} placeholder="Choose" opens="aetherMobs" choices={assetChoices(assets.mobs)} value={filledName(value) ? '' : value} disabled={disabled} onChange={(next) => onChange(next || undefined)} /></div>;
  if (type === 'route') return <div><FieldLabel label={label} hint={help} /><RouteField value={value as Route | undefined} disabled={disabled} onChange={onChange} /></div>;
  return <ValueField name={id} label={label} description={help} value={value} disabled={disabled} assets={assets} onChange={onChange} />;
}
