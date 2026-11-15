import { useState } from 'react';
import { Badge, Button, Checkbox, Group, Paper, Select, Stack, Text, TextInput } from '@mantine/core';
import type { AssetCatalog, Catalog, EntryCategory } from '../../api/types';
import { asRecord, parseEntryCollection, serializeEntries } from '../../model/qxlDocument';
import { QxlSlotEditor } from './QxlSlotEditor';
import { TemplateValueField } from './TemplateArguments';

const types = ['text', 'number', 'boolean', 'item', 'mob', 'event', 'quest', 'namedLocation', 'location', 'list'];
const emptyDefaults: Record<string, unknown> = { number: 0, boolean: false, list: [], location: {} };

export function NamedTemplateEditor({ value, assets, catalog, disabled, onChange }: {
  value: unknown; assets: AssetCatalog; catalog: Catalog; disabled: boolean; onChange: (next: Record<string, unknown>) => void;
}) {
  const templates = asRecord(value);
  const [selected, select] = useState<string | null>(null);
  const [name, setName] = useState('');
  const [paramName, setParamName] = useState('');
  const id = selected && Object.hasOwn(templates, selected) ? selected : Object.keys(templates)[0];
  const template = asRecord(id ? templates[id] : undefined);
  const kind = (template.kind ?? 'action') as EntryCategory;
  const slot = kind === 'objective' ? 'objectives' : kind === 'condition' ? 'conditions' : 'actions';
  const parameters = asRecord(template.parameters);
  const change = (patch: Record<string, unknown>) => onChange({ ...templates, [id]: { ...template, ...patch } });
  const validName = /^[A-Za-z_][A-Za-z0-9_-]*$/.test(name) && !Object.hasOwn(templates, name);
  const validParameter = /^[A-Za-z_][A-Za-z0-9_]*$/.test(paramName) && !Object.hasOwn(parameters, paramName);

  return <Paper p="sm" withBorder>
    <Stack gap="sm">
      <Text fw={600}>Reusable templates</Text>
      <Group align="end">
        <TextInput label="New template ID" value={name} disabled={disabled} onChange={(event) => setName(event.currentTarget.value)} />
        <Button size="xs" disabled={disabled || !validName} onClick={() => {
          onChange({ ...templates, [name]: { kind: 'action', parameters: {}, steps: [] } });
          select(name);
          setName('');
        }}>Add template</Button>
      </Group>
      {id && <>
        <Select label="Template" data={Object.keys(templates)} value={id} allowDeselect={false} onChange={select} />
        <Select label="Component category" data={['action', 'condition', 'objective']} value={kind} disabled={disabled || parseEntryCollection(template.steps, kind, slot, catalog).length > 0}
          allowDeselect={false} onChange={(next) => change({ kind: next })} />
        {Object.entries(parameters).map(([key, spec]) => {
          const type = String(asRecord(spec).type ?? spec);
          const hasDefault = Object.hasOwn(asRecord(spec), 'default');
          const setSpec = (next: unknown) => change({ parameters: { ...parameters, [key]: next } });
          return <Stack key={key} gap="xs"><Group align="end">
          <Badge variant="light">{key}</Badge>
          <Select aria-label={`Type for ${key}`} data={types} value={type}
            disabled={disabled} allowDeselect={false} onChange={setSpec} />
          <Button size="xs" variant="subtle" color="red" disabled={disabled}
            onClick={() => change({ parameters: Object.fromEntries(Object.entries(parameters).filter(([field]) => field !== key)) })}>Remove</Button>
        </Group>
          <Checkbox label={`Default for ${key}`} checked={hasDefault} disabled={disabled}
            onChange={(event) => setSpec(event.currentTarget.checked ? { type, default: emptyDefaults[type] ?? '' } : type)} />
          {hasDefault && <TemplateValueField label={`${key} default`} spec={spec} value={asRecord(spec).default}
            assets={assets} disabled={disabled} onChange={(next) => setSpec({ type, default: next ?? emptyDefaults[type] ?? '' })} />}
        </Stack>;
        })}
        <Group align="end">
          <TextInput label="New parameter name" value={paramName} disabled={disabled} onChange={(event) => setParamName(event.currentTarget.value)} />
          <Button size="xs" variant="light" disabled={disabled || !validParameter} onClick={() => {
            change({ parameters: { ...parameters, [paramName]: 'text' } });
            setParamName('');
          }}>Add parameter</Button>
        </Group>
        {Object.keys(parameters).length > 0 && <Text size="sm">Use these named parameters in the steps. Each is required unless it has a default.</Text>}
        <QxlSlotEditor key={id + kind} title="Template steps" slot={slot} category={kind} catalog={catalog} assets={assets}
          disabled={disabled} entries={parseEntryCollection(template.steps, kind, slot, catalog)}
          templateParameters={Object.keys(parameters)} templates={{ ...assets.templates, ...templates }}
          onChange={(entries) => change({ steps: serializeEntries(entries, catalog) })} />
      </>}
    </Stack>
  </Paper>;
}
