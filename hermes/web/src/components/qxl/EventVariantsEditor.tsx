import { useState } from 'react';
import { stringify, parse } from 'yaml';
import { ActionIcon, Button, Group, Paper, Stack, Text, TextInput, Textarea } from '@mantine/core';
import { IconTrash } from '@tabler/icons-react';
import type { AssetCatalog, QxlDocument, Selection } from '../../api/types';
import { ValueField } from '../fields/ValueField';
import { asRecord } from '../../model/qxlDocument';

const SUGGESTED_VARIANTS = ['Arvis', 'Greel', 'Rotter'];
const COMMON_OVERRIDES: Array<{ key: string; kind: 'translatable' | 'location' | 'number' }> = [
  { key: 'displayName', kind: 'translatable' },
  { key: 'startLocation', kind: 'location' },
  { key: 'range', kind: 'number' }
];

type Mutate = (mutator: (draft: QxlDocument) => Selection | void) => void;

/**
 * Edits the shared variables of an event and its per-alliance variants. Every variant is loaded as its own event
 * named "<file>_<variant>"; it inherits everything from the base and only stores what differs.
 */
export function EventVariantsEditor({ doc, disabled, onMutate, assets }: { doc: QxlDocument; disabled: boolean; onMutate: Mutate; assets: AssetCatalog }) {
  const [newVariant, setNewVariant] = useState('');
  const variables = asRecord(doc.metadata.variables);
  const variants = asRecord(doc.metadata.variants);
  const variantIds = Object.keys(variants);
  const addVariant = (id: string) => {
    const clean = id.trim().replace(/[^A-Za-z0-9_-]/g, '_');
    if (!clean || clean in variants) return;
    onMutate((draft) => {
      const next = { ...asRecord(draft.metadata.variants) };
      next[clean] = { variables: Object.fromEntries(Object.keys(asRecord(draft.metadata.variables)).map((name) => [name, ''])) };
      draft.metadata.variants = next;
    });
  };
  const setVariant = (id: string, value: Record<string, unknown> | undefined) => onMutate((draft) => {
    const next = { ...asRecord(draft.metadata.variants) };
    if (value === undefined) delete next[id];
    else next[id] = value;
    if (Object.keys(next).length === 0) delete draft.metadata.variants;
    else draft.metadata.variants = next;
  });
  return (
    <Paper p="sm" withBorder className="slotBox">
      <Text fw={600}>Alliance variants</Text>
      <Text size="xs" c="dimmed" mb="xs">
        Write the event once and play it for every alliance. Each variant becomes its own event named
        "file id_variant" and only stores what differs. Use {'{{name}}'} in any text, mob, NPC or location id and give each variant its own value.
      </Text>
      <VariableTable title="Shared variables (defaults)" values={variables} disabled={disabled}
        onChange={(next) => onMutate((draft) => { if (Object.keys(next).length === 0) delete draft.metadata.variables; else draft.metadata.variables = next; })} />
      <Stack gap="sm" mt="sm">
        {variantIds.map((id) => (
          <VariantCard key={id} id={id} value={asRecord(variants[id])} sharedVariables={variables} disabled={disabled} assets={assets}
            onChange={(next) => setVariant(id, next)} />
        ))}
      </Stack>
      <Group align="end" gap="xs" mt="sm">
        <TextInput size="xs" label="New variant id" placeholder="Arvis" value={newVariant} disabled={disabled} onChange={(event) => setNewVariant(event.currentTarget.value)} />
        <Button size="xs" variant="light" disabled={disabled || !newVariant.trim()} onClick={() => { addVariant(newVariant); setNewVariant(''); }}>Add variant</Button>
        {variantIds.length === 0 && <Button size="xs" variant="subtle" disabled={disabled} onClick={() => onMutate((draft) => {
          const shared = Object.keys(asRecord(draft.metadata.variables));
          draft.metadata.variants = Object.fromEntries(SUGGESTED_VARIANTS.map((name) => [name, { variables: Object.fromEntries(shared.map((key) => [key, ''])) }]));
        })}>Add {SUGGESTED_VARIANTS.join(', ')}</Button>}
      </Group>
    </Paper>
  );
}

function VariantCard({ id, value, sharedVariables, disabled, assets, onChange }: { id: string; value: Record<string, unknown>; sharedVariables: Record<string, unknown>; disabled: boolean; assets: AssetCatalog; onChange: (value: Record<string, unknown> | undefined) => void }) {
  const { variables, ...overrides } = value;
  const ownVariables = asRecord(variables);
  const extraKeys = Object.keys(overrides).filter((key) => !COMMON_OVERRIDES.some((common) => common.key === key));
  const extra = Object.fromEntries(extraKeys.map((key) => [key, overrides[key]]));
  const [extraText, setExtraText] = useState(extraKeys.length ? stringify(extra, { lineWidth: 0 }) : '');
  const [extraError, setExtraError] = useState<string | null>(null);
  const update = (patch: Record<string, unknown>) => {
    const next: Record<string, unknown> = { ...value, ...patch };
    Object.keys(next).forEach((key) => { if (next[key] === undefined) delete next[key]; });
    onChange(next);
  };
  return (
    <Paper p="xs" withBorder>
      <Group justify="space-between" mb={4}>
        <Text fw={600} size="sm">{id}</Text>
        <ActionIcon color="red" variant="subtle" disabled={disabled} onClick={() => onChange(undefined)}><IconTrash size={14} /></ActionIcon>
      </Group>
      <VariableTable title="Variable values" values={ownVariables} placeholders={sharedVariables} disabled={disabled}
        onChange={(next) => update({ variables: Object.keys(next).length ? next : undefined })} />
      {COMMON_OVERRIDES.map((common) => (
        <Group key={common.key} align="end" gap="xs" wrap="nowrap">
          {common.key in overrides
            ? <>
                <div style={{ flex: 1 }}>
                  <ValueField label={common.key} kind={common.kind} value={overrides[common.key]} disabled={disabled} assets={assets} onChange={(next) => update({ [common.key]: next })} />
                </div>
                <ActionIcon variant="subtle" color="gray" disabled={disabled} onClick={() => update({ [common.key]: undefined })} title="Use base value"><IconTrash size={14} /></ActionIcon>
              </>
            : <Button size="compact-xs" variant="subtle" disabled={disabled} onClick={() => update({ [common.key]: common.kind === 'number' ? 32 : common.kind === 'location' ? { world: 'Erethon', x: 0, y: 64, z: 0 } : `en=${id}; de=${id}` })}>Override {common.key}</Button>}
        </Group>
      ))}
      <Textarea mt="xs" size="xs" autosize minRows={2} label="Other overrides (YAML)" description="Any other part of the event, for example stages or onStart. Maps are merged into the base, everything else replaces it."
        value={extraText} error={extraError} disabled={disabled}
        onChange={(event) => setExtraText(event.currentTarget.value)}
        onBlur={() => {
          try {
            const parsed = extraText.trim() ? parse(extraText) : {};
            if (parsed !== null && (typeof parsed !== 'object' || Array.isArray(parsed))) throw new Error('Expected a map of keys.');
            setExtraError(null);
            const cleared = Object.fromEntries(extraKeys.map((key) => [key, undefined]));
            update({ ...cleared, ...(parsed || {}) });
          } catch (error) {
            setExtraError(error instanceof Error ? error.message : 'Invalid YAML');
          }
        }} />
    </Paper>
  );
}

function VariableTable({ title, values, placeholders, disabled, onChange }: { title: string; values: Record<string, unknown>; placeholders?: Record<string, unknown>; disabled: boolean; onChange: (next: Record<string, unknown>) => void }) {
  const [name, setName] = useState('');
  const keys = Array.from(new Set([...Object.keys(placeholders || {}), ...Object.keys(values)]));
  return (
    <Stack gap={4}>
      <Text size="xs" fw={600}>{title}</Text>
      {keys.map((key) => (
        <Group key={key} gap="xs" wrap="nowrap">
          <Text size="xs" ff="monospace" w={140} truncate>{`{{${key}}}`}</Text>
          <TextInput size="xs" style={{ flex: 1 }} value={values[key] == null ? '' : String(values[key])} placeholder={placeholders && placeholders[key] != null ? String(placeholders[key]) : ''} disabled={disabled}
            onChange={(event) => {
              const next = { ...values };
              if (event.currentTarget.value === '' && placeholders) delete next[key];
              else next[key] = event.currentTarget.value;
              onChange(next);
            }} />
          {!placeholders && <ActionIcon size="sm" color="red" variant="subtle" disabled={disabled} onClick={() => { const next = { ...values }; delete next[key]; onChange(next); }}><IconTrash size={12} /></ActionIcon>}
        </Group>
      ))}
      {!placeholders && (
        <Group gap="xs">
          <TextInput size="xs" placeholder="enemy_mob" value={name} disabled={disabled} onChange={(event) => setName(event.currentTarget.value)} />
          <Button size="compact-xs" variant="light" disabled={disabled || !/^[A-Za-z0-9_.-]+$/.test(name.trim()) || name.trim() in values}
            onClick={() => { onChange({ ...values, [name.trim()]: '' }); setName(''); }}>Add variable</Button>
        </Group>
      )}
    </Stack>
  );
}
