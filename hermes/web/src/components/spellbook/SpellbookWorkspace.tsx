import { useMemo, useState } from 'react';
import { Box, Button, Group, NumberInput, Select, Table, Text, TextInput } from '@mantine/core';
import type { AssetCatalog } from '../../api/types';
import { attributeLabel } from '../../lib/statCurve';
import { readTranslation } from '../../lib/translations';
import { asRecord, isPlainObject, omit } from '../../lib/values';
import { plainText } from '../../model/describe';
import { humanize } from '../../model/labels';
import { findScalingHint, findSpellHint, hasSpellHints, spellHintType, spellValueUnit, statMeaning, unsetSpellValues, type SpellHints, type SpellHintType } from '../../model/spellHints';
import { Advanced, Card, EditorFrame, RemoveButton, useYamlForm } from '../editor/EditorFrame';
import { Hint } from '../fields/FieldLabel';
import { LocalizedText } from '../fields/LocalizedText';
import { TranslationPairField } from '../fields/TranslationField';
import { ValueField } from '../fields/ValueField';
import type { WorkspaceProps } from '../workspaces';
import { SkillTooltipCard } from './SkillTooltipCard';
import { useSpellHints } from './useSpellHints';

type SpellPlaceholder = { index: string; name: string };
const COMMON = ['class', 'name', 'description', 'tooltip', 'cooldown', 'duration', 'coefficients', 'availablePlaceholders'];

/** Spells, traits and effects. Their code decides which other values they have. */
export function SpellbookWorkspace({ selectedType, selectedPath, yaml, assets, disabled, onYamlChange }: WorkspaceProps) {
  const { data, error, update } = useYamlForm(yaml, onYamlChange);
  const spell = selectedType === 'spellbookSpells';
  const effect = selectedType === 'spellbookEffects';
  const values = Object.entries(omit(data, spell ? COMMON : ['class', 'name', 'description', 'availablePlaceholders']));
  const hints = useSpellHints();
  const type = spellHintType(selectedType);
  // Read from the form, so the hints follow a class that was just changed.
  const known = hasSpellHints(hints, type, data.class);
  const hintOf = (key: string) => findSpellHint(hints, type, data.class, key);
  const patch = (key: string, next: unknown) => update('$patch', { [key]: next });
  const field = (key: string, value: unknown) => {
    const hint = hintOf(key);
    const input = <ValueField key={key} label={key} value={value} description={hint?.hint ?? (known ? 'Unknown value, check the spelling.' : undefined)} unit={spellValueUnit(hint?.kind, value)}
      kind={isStructure(value) ? 'raw' : typeof value === 'boolean' ? 'boolean' : typeof value === 'number' ? 'number' : 'string'} disabled={disabled} onChange={(next) => patch(key, next)} />;
    if (!hint?.unused) return input;
    return <div key={key} className="unusedValue">{input}<button type="button" className="textButton" disabled={disabled} onClick={() => patch(key, undefined)}>Remove</button></div>;
  };
  const unset = unsetSpellValues(hints, type, data.class, data);
  return (
    <EditorFrame title={plainText(readTranslation(data.name).en || readTranslation(data.name).any) || selectedPath} path={selectedPath} yaml={yaml} disabled={disabled} error={error} onYamlChange={onYamlChange} sections={[
      {
        id: 'about', label: 'About', problems: data.class ? [] : ['The code of this file is missing. A developer has to set it under Advanced.'], render: () => <>
          <Card title="About">
            <LocalizedText label="Name" value={data.name} disabled={disabled} onChange={(value) => update('name', value)} />
            {(!spell || data.description != null) && <SpellDescription data={data} label={spell ? 'Old description, replaced by the short text' : effect ? 'Short text' : 'Description'} hint={effect ? 'What the effect does, on its card below the player list in combat. About 27 characters fit. Leave the name or this empty to use the text of the plugin.' : undefined} disabled={disabled} onChange={update} />}
          </Card>
          {spell && <SkillTooltipCard data={data} disabled={disabled} onChange={update} />}
          <Advanced>
            <ValueField label="Code" description="The Java class that runs this. It must exist in the plugin." value={data.class} disabled={disabled} onChange={(value) => update('class', value)} />
            {data.availablePlaceholders != null && <ValueField label="Values for the description" value={data.availablePlaceholders} kind="raw" disabled={disabled} onChange={(value) => update('availablePlaceholders', value)} />}
          </Advanced>
        </>
      },
      {
        id: 'values', label: 'Values', render: () => (
          <Card title="Values">
            <div className={known ? 'fieldRow hinted' : 'fieldRow'}>
              {spell && <ValueField label="cooldown" value={data.cooldown ?? 0} description={hintOf('cooldown')?.hint} kind="duration" disabled={disabled} onChange={(value) => update('cooldown', value)} />}
              {/* What a duration counts depends on the skill, so only its hint names a unit. */}
              {spell && (data.duration != null || !known) && field('duration', data.duration ?? 0)}
              {values.filter(([, value]) => !isStructure(value)).map(([key, value]) => field(key, value))}
            </div>
            {values.filter(([, value]) => isStructure(value)).map(([key, value]) => field(key, value))}
            {unset.length > 0 && (
              <details className="addValue">
                <summary>Add a value</summary>
                <p className="emptyNote">These run on a built-in number. Add one to change it.</p>
                {unset.map((entry) => (
                  <div key={entry.key} className="addValueRow">
                    <div><strong>{humanize(entry.key)}</strong><span>{entry.hint}</span></div>
                    <Button variant="light" size="xs" disabled={disabled} onClick={() => patch(entry.key, entry.value)}>Add with {String(entry.value)}</Button>
                  </div>
                ))}
              </details>
            )}
          </Card>
        )
      },
      ...(spell ? [{ id: 'scaling', label: 'Scaling', render: () => <Card title="Scaling" hint="How much stronger the spell gets for each point of a stat."><SpellCoefficientEditor value={data.coefficients || {}} hints={hints} type={type} className={data.class} assets={assets} disabled={disabled} onChange={(value) => update('coefficients', value)} /></Card> }] : [])
    ]} />
  );
}

function isStructure(value: unknown) {
  return isPlainObject(value) || Array.isArray(value);
}

function SpellDescription({ data, label, hint, disabled, onChange }: { data: Record<string, any>; label: string; hint?: string; disabled: boolean; onChange: (field: string, value: unknown) => void }) {
  const placeholders = useMemo(() => spellPlaceholders(data.availablePlaceholders), [data.availablePlaceholders]);
  const description = asRecord(data.description);
  return <TranslationPairField label={label} hint={hint} en={spellDescriptionText(description.en, placeholders)} de={spellDescriptionText(description.de, placeholders)} disabled={disabled}
    placeholders={placeholders.map(({ name }) => `{${name}}`)} onChange={(language, text) => onChange(`description.${language}`, serializeSpellDescription(text, placeholders))} />;
}

function SpellCoefficientEditor({ value, hints, type, className, assets, disabled, onChange }: { value: unknown; hints: SpellHints; type: SpellHintType; className: unknown; assets: AssetCatalog; disabled: boolean; onChange: (value: Record<string, unknown>) => void }) {
  const model = useMemo(() => normalizeCoefficients(value), [value]);
  const [manualAttribute, setManualAttribute] = useState('');
  const [manualMetric, setManualMetric] = useState('');
  const attributeOptions = (assets.attributes || []).map((attribute) => ({ value: attribute.id, label: attributeLabel(attribute.id) }));
  const rowKey = (row: CoefficientRow) => `${row.metric}\u0000${row.attribute}`;
  const usedKeys = new Set(model.rows.map(rowKey));
  const availableOptions = attributeOptions.filter((option) => !usedKeys.has(`${manualMetric.trim()}\u0000${option.value}`));
  const commitRows = (rows: CoefficientRow[]) => onChange(serializeCoefficients(rows, model.extras));
  const update = (row: CoefficientRow, side: 'players' | 'entities', next: unknown) => {
    const numeric = next === '' ? undefined : Number(next || 0);
    commitRows(model.rows.map((item) => rowKey(item) === rowKey(row) ? { ...item, [side]: numeric } : item));
  };
  const sectionHint = (metric: string) => findScalingHint(hints, type, className, metric)?.hint;
  const remove = (row: CoefficientRow) => commitRows(model.rows.filter((item) => rowKey(item) !== rowKey(row)));
  const add = () => {
    if (!manualAttribute.trim()) return;
    const row = { metric: manualMetric.trim(), attribute: manualAttribute.trim().toLowerCase(), players: 0, entities: 0 };
    if (!usedKeys.has(rowKey(row))) commitRows([...model.rows, row]);
    setManualAttribute('');
    setManualMetric('');
  };
  return (
    <Box>
      <Table>
        <Table.Thead>
          <Table.Tr><Table.Th w={180}>Of</Table.Th><Table.Th>Stat</Table.Th><Table.Th w={150}>Players</Table.Th><Table.Th w={150}>Mobs</Table.Th><Table.Th w={50} /></Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {model.rows.map((row, index) => [
            <Table.Tr key={rowKey(row)}>
              <Table.Td>{row.metric ? humanize(row.metric) : 'The spell'}</Table.Td>
              <Table.Td><span className="scalingStat">{attributeLabel(row.attribute)}{statMeaning(hints, row.attribute) && <Hint text={statMeaning(hints, row.attribute)!} />}</span></Table.Td>
              <Table.Td><NumberInput value={row.players ?? ''} disabled={disabled} onChange={(next) => update(row, 'players', next)} /></Table.Td>
              <Table.Td><NumberInput value={row.entities ?? ''} disabled={disabled} onChange={(next) => update(row, 'entities', next)} /></Table.Td>
              <Table.Td><RemoveButton label="Remove" disabled={disabled} onClick={() => remove(row)} /></Table.Td>
            </Table.Tr>,
            // One line below the last stat of each part.
            model.rows[index + 1]?.metric !== row.metric && sectionHint(row.metric) && (
              <Table.Tr key={`${rowKey(row)}\u0000hint`} className="scalingHint"><Table.Td colSpan={5}>{sectionHint(row.metric)}</Table.Td></Table.Tr>
            )
          ])}
          {model.rows.length === 0 && (
            <Table.Tr><Table.Td colSpan={5}><Text size="sm" c="dimmed">This spell does not grow with any stat.</Text></Table.Td></Table.Tr>
          )}
        </Table.Tbody>
      </Table>
      <Group mt="sm" align="end">
        <TextInput label="Of" placeholder="The spell" disabled={disabled} value={manualMetric} onChange={(event) => setManualMetric(event.currentTarget.value)} />
        {availableOptions.length > 0 ? (
          <Select label="Stat" searchable clearable data={availableOptions} disabled={disabled} value={manualAttribute || null} onChange={(next) => setManualAttribute(next || '')} />
        ) : (
          <TextInput label="Stat" placeholder="generic.attack_damage" disabled={disabled} value={manualAttribute} onChange={(event) => setManualAttribute(event.currentTarget.value)} />
        )}
        <Button variant="light" disabled={disabled || !manualAttribute.trim()} onClick={add}>Add</Button>
      </Group>
      {Object.keys(model.extras).length > 0 && (
        <Box mt="sm">
          <ValueField label="Unsupported coefficient data" value={model.extras} kind="raw" disabled={disabled} onChange={(next) => onChange(mergeCoefficientExtras(serializeCoefficients(model.rows, {}), next))} />
        </Box>
      )}
    </Box>
  );
}

type CoefficientRow = {
  metric: string;
  attribute: string;
  players?: number;
  entities?: number;
};

function normalizeCoefficients(value: unknown): { rows: CoefficientRow[]; extras: Record<string, unknown> } {
  const source = asRecord(value);
  const rows = new Map<string, CoefficientRow>();
  const extras: Record<string, unknown> = {};
  const sideExtras: Record<string, unknown> = {};
  for (const [key, raw] of Object.entries(source)) {
    if (key !== 'players' && key !== 'entities') {
      extras[key] = raw;
      continue;
    }
    collectCoefficientSide(key as 'players' | 'entities', raw, rows, sideExtras);
  }
  if (Object.keys(sideExtras).length > 0) {
    Object.assign(extras, sideExtras);
  }
  return { rows: Array.from(rows.values()).sort((left, right) => (left.metric || '').localeCompare(right.metric || '') || left.attribute.localeCompare(right.attribute)), extras };
}

function collectCoefficientSide(side: 'players' | 'entities', raw: unknown, rows: Map<string, CoefficientRow>, extras: Record<string, unknown>) {
  const sideMap = asRecord(raw);
  if (Object.keys(sideMap).length === 0 && raw != null && !isPlainObject(raw)) {
    extras[side] = raw;
    return;
  }
  for (const [key, value] of Object.entries(sideMap)) {
    if (isNumericLike(value)) {
      setCoefficientRow(rows, '', key.toLowerCase(), side, Number(value));
      continue;
    }
    if (isPlainObject(value)) {
      for (const [attribute, nestedValue] of Object.entries(value)) {
        if (isNumericLike(nestedValue)) setCoefficientRow(rows, key, attribute.toLowerCase(), side, Number(nestedValue));
        else setNestedExtra(extras, [side, key, attribute], nestedValue);
      }
      continue;
    }
    setNestedExtra(extras, [side, key], value);
  }
}

function setCoefficientRow(rows: Map<string, CoefficientRow>, metric: string, attribute: string, side: 'players' | 'entities', value: number) {
  const id = `${metric}\u0000${attribute}`;
  const row = rows.get(id) || { metric, attribute };
  row[side] = value;
  rows.set(id, row);
}

function serializeCoefficients(rows: CoefficientRow[], extras: Record<string, unknown>) {
  const result = JSON.parse(JSON.stringify(extras || {}));
  for (const row of rows) {
    if (row.players != null && !Number.isNaN(row.players)) setCoefficientValue(result, 'players', row.metric, row.attribute, row.players);
    if (row.entities != null && !Number.isNaN(row.entities)) setCoefficientValue(result, 'entities', row.metric, row.attribute, row.entities);
  }
  return result;
}

function setCoefficientValue(target: Record<string, any>, side: 'players' | 'entities', metric: string, attribute: string, value: number) {
  if (!isPlainObject(target[side])) target[side] = {};
  if (metric) {
    if (!isPlainObject(target[side][metric])) target[side][metric] = {};
    target[side][metric][attribute] = value;
  } else {
    target[side][attribute] = value;
  }
}

function mergeCoefficientExtras(base: Record<string, unknown>, extras: unknown) {
  return { ...asRecord(extras), ...base };
}

function setNestedExtra(target: Record<string, unknown>, path: string[], value: unknown) {
  let current: Record<string, any> = target;
  for (const part of path.slice(0, -1)) {
    if (!isPlainObject(current[part])) current[part] = {};
    current = current[part] as Record<string, any>;
  }
  current[path[path.length - 1]] = value;
}

function isNumericLike(value: unknown) {
  return typeof value === 'number' || (typeof value === 'string' && value.trim() !== '' && !Number.isNaN(Number(value)));
}

function spellPlaceholders(value: unknown): SpellPlaceholder[] {
  return placeholderEntries(value)
    .filter((placeholder) => placeholder.index.trim() && placeholder.name.trim())
    .sort((left, right) => Number(left.index) - Number(right.index));
}

function placeholderEntries(value: unknown): SpellPlaceholder[] {
  if (Array.isArray(value)) {
    return value.flatMap((item, index) => placeholderNamesFrom(item).map((name) => ({ index: String(index), name })));
  }
  if (isPlainObject(value)) {
    return Object.entries(value).flatMap(([index, name]) => placeholderNamesFrom(name).map((entryName) => ({ index: String(index), name: entryName })));
  }
  return placeholderNamesFrom(value).map((name, index) => ({ index: String(index), name }));
}

function placeholderNamesFrom(value: unknown): string[] {
  return String(value ?? '')
    .split(/[\r\n]+/)
    .map((part) => part.trim())
    .filter(Boolean)
    .map((part) => part.replace(/^\{/, '').replace(/\}$/, ''));
}

function spellDescriptionText(value: unknown, placeholders: SpellPlaceholder[]) {
  const lines = Array.isArray(value) ? value.map(String) : typeof value === 'string' ? [value] : [];
  return lines.map((line) => placeholderArgsToNames(line, placeholders)).join('\n');
}

function serializeSpellDescription(value: string, placeholders: SpellPlaceholder[]) {
  return value.split('\n').map((line) => {
    const serialized = placeholderNamesToArgs(line, placeholders);
    return serialized.length === 0 ? ' ' : serialized;
  });
}

function placeholderArgsToNames(value: string, placeholders: SpellPlaceholder[]) {
  const byIndex = new Map(placeholders.map((placeholder) => [placeholder.index, placeholder.name]));
  return value.replace(/<arg:(\d+)>/g, (_, index) => {
    const name = byIndex.get(String(index));
    return name ? `{${name}}` : `<arg:${index}>`;
  });
}

function placeholderNamesToArgs(value: string, placeholders: SpellPlaceholder[]) {
  return placeholders.reduce((result, placeholder) => {
    return result.replace(new RegExp(`\\{${escapeRegExp(placeholder.name)}\\}`, 'g'), `<arg:${placeholder.index}>`);
  }, value);
}

function escapeRegExp(value: string) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}
