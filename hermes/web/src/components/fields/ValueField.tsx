import { useEffect, useState, type ReactNode } from 'react';
import { Checkbox, Group, Menu, MultiSelect, NumberInput, Select, TextInput, Textarea } from '@mantine/core';
import { IconBraces } from '@tabler/icons-react';
import type { AssetCatalog, AssetOption, ComponentParam, EditorKind, VariableOption } from '../../api/types';
import { assetBinding } from '../../catalog/assetSources';
import { variableSelectData } from '../../catalog/variables';
import { isPlainObject, parseScalar } from '../../lib/values';
import { filledName, filledNumbers } from '../../model/filled';
import { humanize } from '../../model/labels';
import { IncidentFieldsProvider, useIncidentFields } from './IncidentFields';
import { LocationField } from './LocationField';
import { MiniMessageField } from './MiniMessageField';
import { StructuredValueField } from './StructuredValueField';
import { TranslationField } from './TranslationField';
import './fields.css';

const UNSET_PLACEHOLDER = 'Not set';

type ValueFieldProps = { /** Decides the kind of field if the label is a readable one. */ name?: string; /** A location of a block, not of a spot to stand on. */ block?: boolean; label: string; value: unknown; description?: string; error?: string; kind?: EditorKind; param?: ComponentParam; disabled: boolean; onChange: (value: unknown) => void; assets?: AssetCatalog; variables?: VariableOption[] };

/** A field for any kind of value. Technical names such as `displayName` are shown as words. */
export function ValueField({ label, name, ...props }: ValueFieldProps) {
  return <TypedField {...props} name={name ?? label} label={/^[a-z][\w.]*$/.test(label) ? humanize(label.replace(/^config\./, '')) : label} />;
}

function TypedField(props: ValueFieldProps) {
  const { name, block, label, value, description, error, kind, param, disabled, onChange, assets = emptyAssets(), variables = [] } = props;
  const incident = useIncidentFields();
  const lower = (param?.name ?? name ?? label).toLowerCase();
  const currentValue = value ?? defaultDisplayValue(param);
  const inferred = kind || (typeof currentValue === 'boolean' ? 'boolean' : typeof currentValue === 'number' || ['x', 'y', 'z', 'range', 'radius', 'cooldown', 'goal', 'amount', 'duration'].includes(lower) ? 'number' : 'string');
  const filled = incident?.regional && (inferred === 'number' || filledName(currentValue) && inferred === 'string') ? filledNumbers(lower, currentValue) : [];
  if (filled.length > 0) return <FilledField label={label} description={description} error={error} choices={filled} value={currentValue} disabled={disabled} onChange={onChange}>
    <IncidentFieldsProvider value={null}><TypedField {...props} /></IncidentFieldsProvider>
  </FilledField>;
  if (inferred === 'location') return <LocationField label={label} block={block} turned={lower === 'target'} value={currentValue} description={description} error={error} disabled={disabled} assets={assets} onChange={onChange} />;
  const plainField = (kind: string) => kind === 'boolean'
    ? <Checkbox label={label} description={description} error={error} checked={Boolean(currentValue)} disabled={disabled} onChange={(event) => onChange(event.currentTarget.checked)} />
    : <NumberInput label={label} description={description} error={error} value={currentValue == null || currentValue === '' ? '' : Number(currentValue)} placeholder={UNSET_PLACEHOLDER} disabled={disabled} onChange={(next) => onChange(next === '' ? undefined : Number(next))} />;
  const binding = assetBinding(assets, inferred, param?.optionsSource, param?.multiple);
  if (binding) {
    const Field = binding.multiple ? (inferred === 'blockList' ? CommaSeparatedListPickerField : ListPickerField) : PickerField;
    return <Field label={label} value={currentValue} description={description} error={error} disabled={disabled}
      options={binding.options} fallbackPlaceholder={label} onChange={onChange} />;
  }
  if (inferred === 'enum') return <EnumField label={label} value={currentValue} description={description} error={error} disabled={disabled} options={param?.options || []} onChange={onChange} />;
  if (inferred === 'duration' || inferred === 'ticksDuration') return <DurationField label={label} value={currentValue} description={description} error={error} disabled={disabled} baseUnit={inferred === 'ticksDuration' ? 'ticks' : 'seconds'} variables={param?.supportsVariables ? variables : []} onChange={onChange} />;
  if (inferred === 'translatable') return <TranslationField label={label} value={currentValue} hint={description} error={error} disabled={disabled} compact={isCompactMiniMessageLabel(lower)} variables={variables} onChange={onChange} />;
  if (inferred === 'minimessage') return <MiniMessageField label={label} value={currentValue} description={description} error={error} disabled={disabled} compact={isCompactMiniMessageLabel(param?.name ?? name ?? label)} variables={variables} onChange={onChange} />;
  if (inferred === 'json') return <JsonTextField label={label} value={currentValue} description={description} error={error} disabled={disabled} onChange={onChange} />;
  // A number or a switch can also hold an expression with variables.
  if (param?.supportsVariables && ['boolean', 'number'].includes(inferred)) return <ExpressionField label={label} description={description} error={error} value={currentValue} disabled={disabled} variables={variables} onChange={onChange}>{plainField(inferred)}</ExpressionField>;
  if (inferred === 'boolean' || inferred === 'number') return plainField(inferred);
  if (inferred === 'raw' || isPlainObject(currentValue) || Array.isArray(currentValue)) return <StructuredValueField label={label} value={currentValue} disabled={disabled} onChange={onChange} />;
  if (param?.supportsVariables) return <TextWithVariables label={label} description={description} error={error} value={currentValue} disabled={disabled} variables={variables} onChange={(next) => onChange(parseScalar(next))} />;
  return <TextInput label={label} description={description} error={error} value={currentValue == null ? '' : String(currentValue)} disabled={disabled} onChange={(event) => onChange(parseScalar(event.currentTarget.value))} />;
}

/** A number that can also depend on the region and the players in it. */
function FilledField({ label, description, error, choices, value, disabled, onChange, children }: { label: string; description?: string; error?: string; choices: Array<{ value: string; label: string }>; value: unknown; disabled: boolean; onChange: (value: unknown) => void; children: ReactNode }) {
  const current = filledName(value);
  if (current) return <Select label={label} description={description} error={error} clearable data={choices} value={`{{${current}}}`} disabled={disabled} onChange={(next) => onChange(next ?? undefined)} />;
  return <div className="filledField">{children}<Select label="Or by region" placeholder="Fixed" data={choices} value={null} disabled={disabled} onChange={(next) => next && onChange(next)} /></div>;
}

export function PickerField({ label, value, description, error, disabled, options, fallbackPlaceholder, onChange }: { label: string; value: unknown; description?: string; error?: string; disabled: boolean; options: AssetOption[]; fallbackPlaceholder: string; onChange: (value: unknown) => void }) {
  const current = value == null ? '' : String(value);
  const optionData = uniqueAssetOptions(options).map((option) => ({ value: option.id, label: optionLabel(option) }));
  const data = current && !optionData.some((option) => option.value === current) ? [...optionData, { value: current, label: current }] : optionData;
  if (data.length === 0) {
    return <TextInput label={label} description={description} error={error} placeholder={fallbackPlaceholder} value={current} disabled={disabled} onChange={(event) => onChange(event.currentTarget.value)} />;
  }
  return <Select label={label} description={description} error={error} value={current} disabled={disabled} data={data} searchable clearable nothingFoundMessage="No matches" onChange={(next) => onChange(next || '')} />;
}

function ListPickerField({ label, value, description, error, disabled, options, fallbackPlaceholder, onChange }: { label: string; value: unknown; description?: string; error?: string; disabled: boolean; options: AssetOption[]; fallbackPlaceholder: string; onChange: (value: unknown) => void }) {
  const current = listValue(value);
  const optionData = uniqueAssetOptions(options).map((option) => ({ value: option.id, label: optionLabel(option) }));
  const data = [
    ...optionData,
    ...current.filter((item) => !optionData.some((option) => option.value === item)).map((item) => ({ value: item, label: item }))
  ];
  if (optionData.length === 0) {
    return <TextInput label={label} description={description} error={error} placeholder={fallbackPlaceholder} value={current.join(', ')} disabled={disabled} onChange={(event) => onChange(listValue(event.currentTarget.value))} />;
  }
  return (
    <MultiSelect
      label={label}
      description={description}
      error={error}
      value={current}
      disabled={disabled}
      data={data}
      searchable
      clearable
      hidePickedOptions={false}
      maxDropdownHeight={320}
      nothingFoundMessage="No matches"
      onChange={onChange}
    />
  );
}

function CommaSeparatedListPickerField({ onChange, ...props }: { label: string; value: unknown; description?: string; error?: string; disabled: boolean; options: AssetOption[]; fallbackPlaceholder: string; onChange: (value: unknown) => void }) {
  return <ListPickerField {...props} onChange={(next) => onChange(listValue(next).join(','))} />;
}

function EnumField({ label, value, description, error, disabled, options, onChange }: { label: string; value: unknown; description?: string; error?: string; disabled: boolean; options: string[]; onChange: (value: unknown) => void }) {
  if (options.length === 0) return <TextInput label={label} description={description} error={error} value={value == null ? '' : String(value)} disabled={disabled} onChange={(event) => onChange(event.currentTarget.value)} />;
  return <Select label={label} description={description} error={error} value={value == null ? '' : String(value)} disabled={disabled} data={options.map((option) => ({ value: option, label: option }))} searchable nothingFoundMessage="No matches" onChange={(next) => onChange(next || '')} />;
}

type Unit = 'ticks' | 'seconds' | 'minutes' | 'hours';
const UNIT_SECONDS: Record<Unit, number> = { ticks: 0.05, seconds: 1, minutes: 60, hours: 3600 };

/** The largest unit that shows the value as a whole number. */
function readableUnit(value: unknown, baseUnit: 'seconds' | 'ticks'): Unit {
  const number = Number(value);
  if (baseUnit === 'ticks') return number > 0 && number % 20 === 0 ? 'seconds' : 'ticks';
  return number > 0 && number % 3600 === 0 ? 'hours' : number > 0 && number % 60 === 0 ? 'minutes' : 'seconds';
}

function DurationField({ label, value, description, error, disabled, baseUnit, variables = [], onChange }: { label: string; value: unknown; description?: string; error?: string; disabled: boolean; baseUnit: 'seconds' | 'ticks'; variables?: VariableOption[]; onChange: (value: unknown) => void }) {
  // Stays the same while typing. The value itself can arrive after the field.
  const [chosenUnit, setUnit] = useState<Unit>();
  const unit = chosenUnit ?? readableUnit(value, baseUnit);
  const inBase = UNIT_SECONDS[unit] / (baseUnit === 'ticks' ? 0.05 : 1);
  const field = (
    <Group gap={6} align="end" wrap="nowrap">
      <NumberInput style={{ flex: 1, minWidth: 0 }} label={label} description={description} error={error} value={value == null || value === '' ? '' : Number((Number(value) / inBase).toFixed(3))} placeholder={UNSET_PLACEHOLDER} disabled={disabled}
        onChange={(next) => { setUnit(unit); onChange(next === '' ? undefined : baseUnit === 'ticks' ? Math.round(Number(next) * inBase) : Number(next) * inBase); }} />
      <Select w={105} aria-label={`Unit of ${label}`} allowDeselect={false} value={unit} disabled={disabled} onChange={(next) => setUnit(next as Unit)} data={baseUnit === 'ticks' ? ['ticks', 'seconds'] : ['seconds', 'minutes', 'hours']} />
    </Group>
  );
  return variables.length > 0 ? <ExpressionField label={label} description={description} error={error} value={value} disabled={disabled} variables={variables} onChange={onChange}>{field}</ExpressionField> : field;
}

/** A plain field that can be switched to a text with variables. */
function ExpressionField({ children, ...props }: TextWithVariablesProps & { children: ReactNode }) {
  const text = props.value == null ? '' : String(props.value);
  const [expression, setExpression] = useState(text.includes('%') || typeof props.value === 'string' && text !== '' && !/^(?:true|false)$/.test(text) && Number.isNaN(Number(text)));
  if (expression) return <TextWithVariables {...props} onPlain={() => setExpression(false)} onChange={(next) => props.onChange(parseScalar(String(next)))} />;
  return (
    <div className="variableField">
      {children}
      {props.variables.length > 0 && !props.disabled && <button type="button" className="variableButton textButton" title="Use a variable" aria-label={`Use a variable for ${props.label}`} onClick={() => setExpression(true)}><IconBraces size={15} /></button>}
    </div>
  );
}

type TextWithVariablesProps = { label: string; value: unknown; description?: string; error?: string; disabled: boolean; variables: VariableOption[]; onChange: (value: any) => void };

function TextWithVariables({ label, value, description, error, disabled, variables, onChange, onPlain }: TextWithVariablesProps & { onPlain?: () => void }) {
  const text = value == null ? '' : String(value);
  return (
    <div className="variableField">
      <TextInput label={label} description={description} error={error} value={text} disabled={disabled} onChange={(event) => onChange(event.currentTarget.value)} />
      {!disabled && (variables.length > 0 || onPlain) && (
        <Menu position="bottom-end" withinPortal>
          <Menu.Target><button type="button" className="variableButton textButton" title="Insert a variable" aria-label={`Insert a variable into ${label}`}><IconBraces size={15} /></button></Menu.Target>
          <Menu.Dropdown mah={320} style={{ overflowY: 'auto' }}>
            {onPlain && <><Menu.Item onClick={() => { onChange(''); onPlain(); }}>Use a fixed value</Menu.Item><Menu.Divider /></>}
            {variableSelectData(variables).map((variable) => <Menu.Item key={variable.value} onClick={() => onChange(text + variable.value)}>{variable.label}</Menu.Item>)}
          </Menu.Dropdown>
        </Menu>
      )}
    </div>
  );
}

function isCompactMiniMessageLabel(label: string) {
  const lower = label.toLowerCase();
  return lower.includes('displayname') || lower === 'name' || lower.endsWith('.name') || lower.endsWith('name.en') || lower.endsWith('name.de') || lower.includes('sender');
}

function JsonTextField({ label, value, description, error, disabled, onChange }: { label: string; value: unknown; description?: string; error?: string; disabled: boolean; onChange: (value: unknown) => void }) {
  const [text, setText] = useState(value == null ? '' : String(value));
  useEffect(() => { setText(value == null ? '' : String(value)); }, [value]);
  let invalid = false;
  if (text.trim()) {
    try { JSON.parse(text); } catch { invalid = true; }
  }
  return <Textarea label={label} description={description} error={invalid ? 'Invalid JSON' : error} value={text} disabled={disabled} autosize minRows={8} onChange={(event) => setText(event.currentTarget.value)} onBlur={() => onChange(text)} />;
}

function emptyAssets(): AssetCatalog {
  return { quests: [], events: [], items: [], blocks: [], hephaestusShops: [], mobs: [], dialogues: [], hecateClasses: [], hecateTraitlines: [], spellbookSpells: [], spellbookTraits: [], spellbookEffects: [], entityTypes: [], worlds: [], namedLocations: [], materials: [], attributes: [] };
}

function defaultDisplayValue(param?: ComponentParam) {
  if (!param?.defaultValue || param.defaultValue === ' ') return undefined;
  return parseScalar(param.defaultValue.replaceAll('`', ''));
}

function optionLabel(option: AssetOption) {
  const secondary = option.baseItem || option.displayType || option.modelKey || option.category || '';
  const primary = option.label || option.displayName || option.id;
  const details = [option.id !== primary && !filledName(option.id) ? option.id : '', secondary].filter(Boolean).join(', ');
  return details ? `${primary} (${details})` : primary;
}

function uniqueAssetOptions(options: AssetOption[]) {
  const byId = new Map<string, AssetOption>();
  for (const option of options) {
    if (!option.id || byId.has(option.id)) {
      continue;
    }
    byId.set(option.id, option);
  }
  return Array.from(byId.values());
}

function listValue(value: unknown): string[] {
  if (Array.isArray(value)) return value.map(String).map((part) => part.trim()).filter(Boolean);
  return String(value ?? '').split(',').map((part) => part.trim()).filter(Boolean);
}
