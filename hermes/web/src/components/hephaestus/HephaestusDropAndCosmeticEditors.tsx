import { useEffect, useState, type ReactNode } from 'react';
import { Accordion, Autocomplete, Button, Checkbox, Group, NumberInput, Stack, TagsInput, Text, TextInput } from '@mantine/core';
import type { AssetCatalog } from '../../api/types';

type Entries = Record<string, unknown>;
type EditorProps = {
  data: Entries;
  disabled: boolean;
  assets: AssetCatalog;
  onFieldChange: (field: string, value: unknown) => void;
};

export function HephaestusCosmeticsEditor({ data, disabled, assets, onFieldChange }: EditorProps) {
  const itemOptions = itemIds(assets);
  return (
    <EntryList entries={data} disabled={disabled} label="Cosmetic ID" noun="cosmetic"
      validId={(id) => /^[a-z0-9][a-z0-9_-]*$/.test(id)}
      initialValue={() => ({ name: { en: '', de: '' }, model: '', items: [] })}
      onChange={(entries) => onFieldChange('$replace', entries)}
      render={(raw, update) => {
        const entry = asRecord(raw);
        const name = asRecord(entry.name);
        return (
          <Stack>
            <Group grow align="start">
              <TextInput label="English name" value={String(name.en ?? '')} disabled={disabled}
                onChange={(event) => update({ ...entry, name: { ...name, en: event.currentTarget.value } })} />
              <TextInput label="German name" value={String(name.de ?? '')} disabled={disabled}
                onChange={(event) => update({ ...entry, name: { ...name, de: event.currentTarget.value } })} />
            </Group>
            <TextInput label="Item model" description="Use a vanilla model ID or an item model from the server resource pack."
              value={String(entry.model ?? '')} disabled={disabled}
              onChange={(event) => update({ ...entry, model: event.currentTarget.value })} />
            <TagsInput label="Compatible item IDs" data={itemOptions} limit={20}
              value={stringList(entry.items)} disabled={disabled} onChange={(items) => update({ ...entry, items })} />
            <Checkbox label="Unlocked by default" checked={entry['unlocked-by-default'] === true} disabled={disabled}
              onChange={(event) => update({ ...entry, 'unlocked-by-default': event.currentTarget.checked })} />
          </Stack>
        );
      }} />
  );
}

export function HephaestusSilkDropsEditor({ data, disabled, assets, onFieldChange }: EditorProps) {
  const blocks = (assets.blocks ?? []).map((block) => block.id).filter((id) => id.startsWith('minecraft:'));
  const itemOptions = itemIds(assets);
  return (
    <Stack>
      <ChanceInput label="Default chance" description="Chance used when a block has no override. A successful roll replaces its normal drops when mined without Silk Touch."
        value={data.defaultChance} placeholder="0.05" disabled={disabled}
        onChange={(value) => onFieldChange('$patch', { defaultChance: value })} />
      <ChanceInput label="Sapling chance" description="Share of saplings from leaves that are kept, for broken and decaying leaves. 1 is vanilla."
        value={data.saplingChance} placeholder="0.5" disabled={disabled}
        onChange={(value) => onFieldChange('$patch', { saplingChance: value })} />
      <EntryList entries={asRecord(data.blocks)} disabled={disabled} label="Minecraft block ID" noun="block"
        suggestions={[...new Set(blocks)]} validId={(id) => /^minecraft:[a-z0-9_/.-]+$/.test(id)}
        initialValue={() => ({})} onChange={(entries) => onFieldChange('blocks', entries)}
        render={(raw, update, id) => {
          const entry = asRecord(raw);
          return (
            <Stack>
              <Autocomplete label="Drop item ID" description="Leave blank to drop the block itself."
                data={itemOptions} limit={20} placeholder={id} value={String(entry.item ?? '')} disabled={disabled}
                onChange={(value) => update(withOptionalField(entry, 'item', value || undefined))} />
              <ChanceInput label="Chance override" value={entry.chance} placeholder={String(data.defaultChance ?? 0.05)}
                disabled={disabled} onChange={(value) => update(withOptionalField(entry, 'chance', value))} />
            </Stack>
          );
        }} />
    </Stack>
  );
}

export function HephaestusBlockDropsEditor({ data, disabled, assets, onFieldChange }: EditorProps) {
  const itemOptions = itemIds(assets);
  return (
    <Stack>
      <Text fw={700}>Block drops</Text>
      <Text size="sm">Sets replacement drops when mining the block for this item. Tool tags can limit which drops apply.</Text>
      <EntryList entries={asRecord(data.blockDrops)} disabled={disabled} label="Drop rule ID" noun="drop"
        suggestions={itemOptions} validId={(id) => /^[a-z0-9_:/-]+$/.test(id)}
        initialValue={(id) => ({ itemId: id, chance: 1, minAmount: 1, maxAmount: 1 })}
        onChange={(entries) => onFieldChange('blockDrops', entries)}
        render={(raw, update, id) => {
          const entry = typeof raw === 'number' ? { chance: raw } : asRecord(raw);
          return (
            <Stack>
              <Autocomplete label="Drop item ID" description="Defaults to the drop rule ID." data={itemOptions} limit={20}
                placeholder={id} value={String(entry.itemId ?? '')} disabled={disabled}
                onChange={(value) => update(withOptionalField(entry, 'itemId', value || undefined))} />
              <ChanceInput label="Chance" value={entry.chance} placeholder="1" disabled={disabled}
                onChange={(value) => update(withOptionalField(entry, 'chance', value))} />
              <Group grow align="start">
                <NumberInput label="Minimum amount" min={1} allowDecimal={false} disabled={disabled}
                  value={numberValue(entry.minAmount)} placeholder="1"
                  onChange={(value) => update(withOptionalField(entry, 'minAmount', typeof value === 'number' ? value : undefined))} />
                <NumberInput label="Maximum amount" min={1} allowDecimal={false} disabled={disabled}
                  value={numberValue(entry.maxAmount)} placeholder="1"
                  onChange={(value) => update(withOptionalField(entry, 'maxAmount', typeof value === 'number' ? value : undefined))} />
              </Group>
              <TagsInput label="Required tool tags" value={stringList(entry.requiredToolTags)} disabled={disabled}
                onChange={(value) => update({ ...entry, requiredToolTags: value })} />
            </Stack>
          );
        }} />
    </Stack>
  );
}

function ChanceInput({ label, description, value, placeholder, disabled, onChange }: {
  label: string;
  description?: string;
  value: unknown;
  placeholder: string;
  disabled: boolean;
  onChange: (value: number | undefined) => void;
}) {
  const [input, setInput] = useState<string | number>(() => numberValue(value));
  useEffect(() => setInput(numberValue(value)), [value]);
  return <NumberInput label={label} description={description} value={input} placeholder={placeholder}
    min={0} max={1} step={0.05} disabled={disabled}
    onChange={(next) => {
      setInput(next);
      if (typeof next === 'number') onChange(next);
      else if (next === '') onChange(undefined);
    }}
    onBlur={() => setInput(numberValue(value))} />;
}

function EntryList({ entries, disabled, label, noun, suggestions, validId, initialValue, onChange, render }: {
  entries: Entries;
  disabled: boolean;
  label: string;
  noun: string;
  suggestions?: string[];
  validId: (id: string) => boolean;
  initialValue: (id: string) => unknown;
  onChange: (entries: Entries) => void;
  render: (entry: unknown, update: (value: unknown) => void, id: string) => ReactNode;
}) {
  const [newId, setNewId] = useState('');
  const [openId, setOpenId] = useState<string | null>(null);
  const id = newId.trim();
  const duplicate = Object.hasOwn(entries, id);
  const Field = suggestions ? Autocomplete : TextInput;
  return (
    <Stack>
      <Group align="end">
        <Field label={label} value={newId} disabled={disabled} onChange={setFieldValue}
          {...(suggestions ? { data: suggestions, limit: 20 } : {})}
          error={duplicate ? `This ${noun} already exists.` : undefined} />
        <Button disabled={disabled || !validId(id) || duplicate} onClick={() => {
          onChange({ ...entries, [id]: initialValue(id) });
          setOpenId(id);
          setNewId('');
        }}>Add {noun}</Button>
      </Group>
      <Accordion value={openId} onChange={setOpenId} variant="separated">
        {Object.entries(entries).map(([id, entry]) => (
          <Accordion.Item key={id} value={id}>
            <Accordion.Control>{id}</Accordion.Control>
            <Accordion.Panel>
              <Stack>
                {render(entry, (value) => onChange({ ...entries, [id]: value }), id)}
                <Group justify="flex-end">
                  <Button variant="light" color="red" disabled={disabled} aria-label={`Remove ${noun} ${id}`}
                    onClick={() => {
                      const next = { ...entries };
                      delete next[id];
                      onChange(next);
                      setOpenId(null);
                    }}>Remove {noun}</Button>
                </Group>
              </Stack>
            </Accordion.Panel>
          </Accordion.Item>
        ))}
      </Accordion>
    </Stack>
  );

  function setFieldValue(value: string | React.ChangeEvent<HTMLInputElement>) {
    setNewId(typeof value === 'string' ? value : value.currentTarget.value);
  }
}

function asRecord(value: unknown): Entries {
  return value && typeof value === 'object' && !Array.isArray(value) ? value as Entries : {};
}

function itemIds(assets: AssetCatalog) {
  return [...new Set([...assets.items, ...assets.materials].map((item) => item.id))].sort();
}

function stringList(value: unknown) {
  return Array.isArray(value) ? value.filter((entry): entry is string => typeof entry === 'string') : [];
}

function numberValue(value: unknown) {
  return typeof value === 'number' ? value : '';
}

function withOptionalField(entry: Entries, key: string, value: unknown) {
  const next = { ...entry };
  if (value === undefined) delete next[key];
  else next[key] = value;
  return next;
}
