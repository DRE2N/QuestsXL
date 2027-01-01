import type { ReactNode } from 'react';
import { NumberInput, Paper, Select, Stack, Text } from '@mantine/core';
import type { AssetCatalog, MobSetting, MobSettingGroup } from '../../api/types';
import { assetChoices } from '../fields/AssetSelect';
import { FileLink } from '../fields/OpenFile';
import { ValueField } from '../fields/ValueField';
import { shownValue, valueAt } from './mobSettings';

type Props = {
  groups: MobSettingGroup[]; values: Record<string, unknown>; assets: Pick<AssetCatalog, 'mobs'>; disabled: boolean; onChange: (path: string, value: unknown) => void;
  /** What counts where nothing is set, by path, if the values only replace those of the file of the mob. */
  instead?: Record<string, unknown>;
};

/** What the class of a mob has registered in Aether, for its own file or for somebody who changes it. */
export function MobSettingFields({ groups, values, assets, disabled, instead, onChange }: Props) {
  const names = assetChoices(assets.mobs);
  return <Stack gap="sm">{groups.map(({ title, mobs = [], fields }) => {
    const all = fields.map((field) => {
      const props = { field, value: valueAt(values, field.path), disabled, onChange: (value: unknown) => onChange(field.path, value) };
      return instead ? <OtherValue key={field.path} {...props} usual={instead[field.path] ?? field.fallback} /> : <OwnValue key={field.path} {...props} />;
    });
    const head = <div className="settingHead"><Text fw={600}>{title}</Text>{mobs.map((id) => <FileLink key={id} type="aetherMobs" id={id}>{names.find(({ value }) => value === id)?.label ?? id}</FileLink>)}</div>;
    return <Group key={title} boxed={!instead}>{head}{instead ? <div className="fieldRow">{all}</div> : all}</Group>;
  })}</Stack>;
}

function Group({ boxed, children }: { boxed: boolean; children: ReactNode }) {
  const inner = <Stack gap="sm">{children}</Stack>;
  return boxed ? <Paper p="md" withBorder className="slotBox">{inner}</Paper> : inner;
}

type FieldProps = { field: MobSetting; value: unknown; disabled: boolean; onChange: (value: unknown) => void };

function OwnValue({ field, value, disabled, onChange }: FieldProps) {
  const { label, description, fallback } = field;
  const current = value ?? fallback;
  if (field.type === 'switch') return <ValueField label={label} description={description} value={current} kind="boolean" disabled={disabled} onChange={onChange} />;
  if (field.type === 'choice') return <Select label={label} description={description} allowDeselect={false} data={field.choices} value={String(current).toLowerCase()} disabled={disabled} onChange={(next) => onChange(next || fallback)} />;
  return <NumberInput label={label} description={description} value={Number(current)} min={field.min} max={field.max} step={field.step} allowDecimal={!field.whole} disabled={disabled} onChange={(next) => onChange(typeof next === 'number' ? next : fallback)} />;
}

/** Empty as long as it is the same as in the file of the mob. */
function OtherValue({ field, value, usual, disabled, onChange }: FieldProps & { usual: unknown }) {
  const { label, description } = field;
  const props = { label, description, disabled, placeholder: shownValue(field, usual) };
  if (field.type === 'number') return <NumberInput {...props} value={value == null ? '' : Number(value)} min={field.min} max={field.max} step={field.step} startValue={Number(usual)} allowDecimal={!field.whole} onChange={(next) => onChange(typeof next === 'number' ? next : undefined)} />;
  const choices = field.type === 'choice' ? field.choices : [{ value: 'true', label: 'On' }, { value: 'false', label: 'Off' }];
  return <Select {...props} clearable data={choices} value={value == null ? null : String(value).toLowerCase()} onChange={(next) => onChange(next == null ? undefined : field.type === 'switch' ? next === 'true' : next)} />;
}
