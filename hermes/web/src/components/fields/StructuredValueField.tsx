import { useState } from 'react';
import { ActionIcon, Button, Checkbox, Group, NumberInput, Paper, Select, Stack, Text, TextInput } from '@mantine/core';
import { IconTrash } from '@tabler/icons-react';

const types = ['Text', 'Number', 'Boolean', 'List', 'Object'];
const initial = (type: string | null): unknown => {
  if (type === 'Number') return 0;
  if (type === 'Boolean') return false;
  if (type === 'List') return [];
  if (type === 'Object') return {};
  return '';
};

export function StructuredValueField({ label, description, value, disabled, onChange }: {
  label: string; description?: string; value: unknown; disabled: boolean; onChange: (value: unknown) => void;
}) {
  const [key, setKey] = useState('');
  const list = Array.isArray(value) ? value : null;
  const object = value && typeof value === 'object' && !list ? value as Record<string, unknown> : null;
  const type = list ? 'List' : object ? 'Object' : typeof value === 'boolean' ? 'Boolean' : typeof value === 'number' ? 'Number' : 'Text';

  return <Paper p="xs" withBorder>
    <Stack gap="xs">
      <Group justify="space-between" align="end">
        <div style={{ flex: 1, minWidth: 0 }}><Text size="sm" fw={600}>{label}</Text>{description && <Text size="xs" c="dimmed">{description}</Text>}</div>
        <Select aria-label={`Type for ${label}`} data={types} value={type} disabled={disabled}
          allowDeselect={false} onChange={(next) => onChange(initial(next))} w={110} />
      </Group>
      {type === 'Text' && <TextInput aria-label={label} value={value == null ? '' : String(value)} disabled={disabled}
        onChange={(event) => onChange(event.currentTarget.value)} />}
      {type === 'Number' && <NumberInput aria-label={label} value={Number(value)} disabled={disabled}
        onChange={(next) => onChange(next === '' ? undefined : Number(next))} />}
      {type === 'Boolean' && <Checkbox label="Enabled" checked={value === true} disabled={disabled}
        onChange={(event) => onChange(event.currentTarget.checked)} />}
      {list?.map((entry, index) => <Group key={index} align="start" wrap="nowrap">
        <div style={{ flex: 1 }}><StructuredValueField label={`Item ${index + 1}`} value={entry} disabled={disabled}
          onChange={(next) => onChange(list.map((item, i) => i === index ? next : item))} /></div>
        <ActionIcon aria-label={`Remove item ${index + 1}`} disabled={disabled} variant="subtle"
          onClick={() => onChange(list.filter((_, i) => i !== index))}><IconTrash size={16} /></ActionIcon>
      </Group>)}
      {list && <Button variant="light" size="xs" disabled={disabled} onClick={() => onChange([...list, ''])}>Add item</Button>}
      {object && Object.entries(object).map(([name, entry]) => <Group key={name} align="start" wrap="nowrap">
        <div style={{ flex: 1 }}><StructuredValueField label={name} value={entry} disabled={disabled}
          onChange={(next) => onChange({ ...object, [name]: next })} /></div>
        <ActionIcon aria-label={`Remove ${name}`} disabled={disabled} variant="subtle"
          onClick={() => onChange(Object.fromEntries(Object.entries(object).filter(([field]) => field !== name)))}><IconTrash size={16} /></ActionIcon>
      </Group>)}
      {object && <Group align="end">
        <TextInput label="New field name" value={key} disabled={disabled} onChange={(event) => setKey(event.currentTarget.value)} />
        <Button variant="light" size="xs" disabled={disabled || !key.trim() || Object.hasOwn(object, key.trim())}
          onClick={() => { onChange({ ...object, [key.trim()]: '' }); setKey(''); }}>Add field</Button>
      </Group>}
    </Stack>
  </Paper>;
}
