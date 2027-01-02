import { useState, type ReactNode } from 'react';
import { ActionIcon, Group, Select, Stack, Text, Tooltip } from '@mantine/core';
import { IconArrowDown, IconArrowUp, IconCopy, IconTrash } from '@tabler/icons-react';
import type { AssetCatalog, Catalog, ComponentParam, QxlEntry, VariableOption } from '../../api/types';
import { asRecord, catalogFor, changeEntryType, deleteEntry, duplicateEntry, findEntry, findEntryParent, mergeParams, moveEntry } from '../../model/qxlDocument';
import { componentChoices, componentLabel, paramLabel } from '../../model/labels';
import { EVENT_CHOICE_PARAMS, EventChoice } from '../authoring/EventChoice';
import { CommitInput } from '../fields/CommitInput';
import { StructuredValueField } from '../fields/StructuredValueField';
import { ValueField } from '../fields/ValueField';
import type { MutateDoc } from './graph/GraphContext';
import { TemplateArguments } from './TemplateArguments';

/** Settings worth seeing even while they are not set. All other unset ones are behind "More settings". */
const PROMINENT_PARAMS: Record<string, string[]> = {
  spawn_mob: ['mob', 'amount', 'level', 'location'], kill_mob: ['mobs', 'goal', 'display'], event_participation: ['amount'], give_item: ['item', 'amount'],
  give_currency: ['currency', 'amount'], give_experience: ['size', 'level'], score: ['score', 'scope', 'operation', 'value'], event_score: ['score', 'mode', 'value'], global_score: ['score', 'mode', 'value'],
  player_score: ['score', 'mode', 'value'], repeat: ['repetitions', 'delay'], stop_event: ['event', 'failed'], run_as: ['mode', 'value'], message: ['message'],
  remove_mob: ['mobs', 'range'], location: ['location', 'range', 'scenery'], block_interact: ['location', 'display', 'holdTime'], interact_mob: ['mob', 'display'],
  place_scenery: ['scenery', 'location', 'rotation', 'label'], use_prop: ['scenery', 'location', 'rotation', 'display', 'holdTime'], escort_mob: ['mob', 'location', 'destination', 'display'],
  catch_fish: ['item', 'goal', 'display'], deliver_item: ['item', 'mob', 'goal', 'display'], timer: ['time'], title: ['title', 'subtitle']
};

/** The settings of a single step. What the step contains is edited in the graph next to it. */
export function EntryEditor({ entry, docType, catalog, assets, variables, templates, templateParameters = [], disabled, onMutate }: {
  entry: QxlEntry;
  docType: string;
  catalog: Catalog;
  assets: AssetCatalog;
  variables: VariableOption[];
  templates?: Record<string, unknown>;
  /** Names that can stand in for a value, inside of a template. */
  templateParameters?: string[];
  disabled: boolean;
  onMutate: MutateDoc;
}) {
  const catalogEntry = catalogFor(catalog, entry.category).find((item) => item.id === entry.type);
  const choosesEvents = entry.category === 'objective' && entry.type === 'complete_event';
  const params = mergeParams(entry, catalogEntry).filter((param) => !param.slotCategory && !(choosesEvents && EVENT_CHOICE_PARAMS.includes(param.name)) && !(entry.type === 'use_template' && ['template', 'arguments'].includes(param.name)));
  // Decided once, so that a field doesn't jump away while it is being cleared.
  const [prominent] = useState(() => new Set(params.filter((param) => param.required || isSet(entry, param) || PROMINENT_PARAMS[entry.type]?.includes(param.name)).map((param) => param.name)));
  const change = (mutator: (target: QxlEntry) => void) => onMutate((draft) => { const target = findEntry(draft, entry.id)?.entry; if (target) mutator(target); });
  const order = PROMINENT_PARAMS[entry.type] ?? [];
  const rank = (param: ComponentParam) => order.includes(param.name) ? order.indexOf(param.name) : order.length;
  const main = params.filter((param) => prominent.has(param.name)).sort((left, right) => rank(left) - rank(right));
  const more = params.filter((param) => !prominent.has(param.name));
  const choices = componentChoices(catalogFor(catalog, entry.category), entry.category, docType).filter((choice) => templates || choice.id !== 'use_template');
  const field = (param: ComponentParam) => (
    <ParamField key={param.name} entry={entry} param={param} assets={assets} variables={variables} templateParameters={templateParameters} disabled={disabled}
      onChange={(next) => change((target) => { if (next === undefined) delete target.params[param.name]; else target.params[param.name] = next; })} />
  );
  return (
    <Stack gap="sm">
      <Group gap={4} align="end" wrap="nowrap">
        <Select flex={1} label="What it does" value={entry.type} disabled={disabled} searchable allowDeselect={false} maxDropdownHeight={380}
          data={choices.some((choice) => choice.id === entry.type) ? choices.map(option) : [{ value: entry.type, label: componentLabel(entry.category, entry.type) }, ...choices.map(option)]}
          onChange={(value) => value && value !== entry.type && onMutate((draft) => changeEntryType(draft, entry.id, value, catalog))} />
        <Tool label="Move up (Alt+↑)" disabled={disabled} onClick={() => onMutate((draft) => moveEntry(draft, entry.id, -1))}><IconArrowUp size={16} /></Tool>
        <Tool label="Move down (Alt+↓)" disabled={disabled} onClick={() => onMutate((draft) => moveEntry(draft, entry.id, 1))}><IconArrowDown size={16} /></Tool>
        <Tool label="Duplicate (Ctrl+D)" disabled={disabled} onClick={() => onMutate((draft) => duplicateEntry(draft, entry.id))}><IconCopy size={16} /></Tool>
        <Tool label="Delete (Del)" color="red" disabled={disabled} onClick={() => onMutate((draft) => deleteEntry(draft, entry.id))}><IconTrash size={16} /></Tool>
      </Group>
      {catalogEntry?.description && <Text size="sm" c="dimmed">{catalogEntry.description}</Text>}
      {!catalogEntry && <Text size="sm" c="yellow">The server does not know “{entry.type}”.</Text>}
      {entry.type === 'use_template' && templates && <>
        <Select label="Template" searchable value={String(entry.params.template ?? '')} disabled={disabled}
          data={Object.entries(templates).filter(([, template]) => (asRecord(template).kind ?? 'action') === entry.category).map(([id]) => id)}
          onChange={(value) => change((target) => { target.params = { template: value ?? '', arguments: {} }; })} />
        <TemplateArguments definitions={templates} name={String(entry.params.template ?? '')} value={entry.params.arguments} forwardParameters={templateParameters}
          assets={assets} disabled={disabled} onChange={(value) => change((target) => { target.params.arguments = value; })} />
      </>}
      {choosesEvents && <EventChoice entry={entry} assets={assets} disabled={disabled} onChange={(next) => change((target) => {
        for (const [name, value] of Object.entries(next)) if (value === undefined) delete target.params[name]; else target.params[name] = value;
      })} />}
      {main.map(field)}
      <MoreSettings count={more.length}>
        {more.map(field)}
        <CommitInput label="ID of this step" description="Only needed for translations and to find the step in the YAML." value={entry.key} disabled={disabled} onCommit={(next) => onMutate((draft) => {
          const parent = findEntryParent(draft, entry.id);
          if (!parent || parent.entries.some((item) => item.key === next)) return;
          parent.entries[parent.index].key = next;
          return { kind: 'entry', id: entry.id.slice(0, entry.id.length - entry.key.length) + next };
        })} />
        <ExtrasEditor value={entry.extras} disabled={disabled} onChange={(value) => change((target) => { target.extras = value; })} />
      </MoreSettings>
    </Stack>
  );
}

/** Steps whose location is a block. For all others it is a spot to stand on. */
const BLOCK_STEPS = new Set(['set_block', 'set_instance_block', 'instance_block', 'looking_at', 'block_interact', 'use_prop', 'place_item', 'use_item']);
const USED_BLOCK_STEPS = new Set(['block_interact', 'looking_at']);

function ParamField({ entry, param, assets, variables, templateParameters, disabled, onChange }: {
  entry: QxlEntry; param: ComponentParam; assets: AssetCatalog; variables: VariableOption[]; templateParameters: string[]; disabled: boolean; onChange: (value: unknown) => void;
}) {
  const value = entry.params[param.name];
  const parameter = typeof value === 'string' ? /^\$\{([A-Za-z_][A-Za-z0-9_]*)\}$/.exec(value)?.[1] : undefined;
  const label = paramLabel(param.name);
  return (
    <Stack gap={4}>
      {!parameter && <ValueField label={label} block={BLOCK_STEPS.has(entry.type)} used={USED_BLOCK_STEPS.has(entry.type)} description={param.description} value={value} kind={param.editorKind} param={param} disabled={disabled} assets={assets} variables={variables} onChange={onChange} />}
      {templateParameters.length > 0 && <Select label={`Parameter for ${label}`} placeholder="Use a fixed value" data={templateParameters} value={parameter ?? null} disabled={disabled} clearable
        onChange={(next) => onChange(next ? '${' + next + '}' : undefined)} />}
    </Stack>
  );
}

export function MoreSettings({ count, label = 'More settings', children }: { count?: number; label?: string; children: ReactNode }) {
  return <details className="moreSettings"><summary>{label}{count ? ` (${count})` : ''}</summary><Stack gap="sm" pt="sm">{children}</Stack></details>;
}

export function ExtrasEditor({ value, disabled, onChange }: { value: Record<string, unknown>; disabled: boolean; onChange: (value: Record<string, unknown>) => void }) {
  if (Object.keys(value).length === 0) return null;
  return <StructuredValueField label="Fields Hermes does not know" value={value} disabled={disabled} onChange={(next) => onChange(asRecord(next))} />;
}

export function Tool({ label, children, ...props }: { label: string; children: ReactNode; color?: string; disabled?: boolean; onClick: () => void }) {
  return <Tooltip label={label}><ActionIcon variant="subtle" size="lg" aria-label={label} {...props}>{children}</ActionIcon></Tooltip>;
}

function option(choice: { id: string; label: string }) {
  return { value: choice.id, label: choice.label };
}

function isSet(entry: QxlEntry, param: ComponentParam) {
  const value = entry.params[param.name];
  return value != null && value !== '' && String(value) !== param.defaultValue.replaceAll('`', '');
}
