import { parseDocument, stringify } from 'yaml';
import type { Catalog, EntryCategory, QxlEntry } from '../api/types';
import { parseEntryCollection as parseComponentCollection, serializeEntries as serializeComponentCollection } from './qxlDocument';

export type DialogueSelection =
  | { kind: 'root' }
  | { kind: 'stage'; stageKey: string }
  | { kind: 'message'; stageKey: string; index: number }
  | { kind: 'option'; stageKey: string; index: number };

export type DialogueDocument = {
  sender: unknown;
  npcId?: unknown;
  canStartFromNPC: boolean;
  conditions: QxlEntry[];
  stages: DialogueStage[];
  extras: Record<string, unknown>;
  parseError?: string;
};

export type DialogueStage = {
  key: string;
  id: string;
  messages: DialogueMessage[];
  autoNext: boolean;
  conditions: QxlEntry[];
  actions: QxlEntry[];
  options: DialogueOption[];
  extras: Record<string, unknown>;
};

export type DialogueMessage = {
  text: string;
  delay: number | '';
};

export type DialogueOption = {
  text: string;
  hint: string;
  next: string;
  default: boolean;
  actions: QxlEntry[];
  extras: string[];
  raw?: string;
};

export function parseDialogueDocument(yaml: string, catalog: Catalog): DialogueDocument {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    if (!isPlainObject(parsed)) return emptyDialogue('Root YAML value must be a map.');
    const source = asRecord(parsed);
    const stages = asRecord(source.stages);
    const extras = { ...source };
    delete extras.sender;
    delete extras.npcId;
    delete extras.canStartFromNPC;
    delete extras.conditions;
    delete extras.stages;
    return {
      sender: source.sender ?? '',
      npcId: source.npcId,
      canStartFromNPC: source.canStartFromNPC !== false,
      conditions: parseComponentCollection(source.conditions, 'condition', 'conditions', catalog),
      stages: Object.entries(stages).map(([key, raw]) => parseStage(key, raw, catalog)).sort((left, right) => Number(left.key) - Number(right.key)),
      extras
    };
  } catch (error) {
    return emptyDialogue(error instanceof Error ? error.message : 'Invalid YAML');
  }
}

function emptyDialogue(parseError?: string): DialogueDocument {
  return { sender: '', canStartFromNPC: true, conditions: [], stages: [], extras: {}, parseError };
}

function parseStage(key: string, raw: unknown, catalog: Catalog): DialogueStage {
  const source = asRecord(raw);
  const extras = { ...source };
  for (const field of ['id', 'messages', 'autoNext', 'conditions', 'actions', 'options']) delete extras[field];
  return {
    key,
    id: String(source.id ?? `stage_${key}`),
    messages: listValue(source.messages).map(parseMessageLine),
    autoNext: source.autoNext !== false,
    conditions: parseComponentCollection(source.conditions, 'condition', `stages.${key}.conditions`, catalog),
    actions: parseComponentCollection(source.actions, 'action', `stages.${key}.actions`, catalog),
    options: listValue(source.options).map((line, index) => parseDialogueOption(line, `stages.${key}.options.${index}`, catalog)),
    extras
  };
}

function parseMessageLine(line: string): DialogueMessage {
  const match = line.match(/^(.*)\|(\d+)$/s);
  return match ? { text: match[1], delay: Number(match[2]) } : { text: line, delay: '' };
}

function serializeMessageLine(message: DialogueMessage) {
  return message.delay === '' ? message.text : `${message.text}|${message.delay}`;
}

function parseDialogueOption(line: string, path: string, catalog: Catalog): DialogueOption {
  const option: DialogueOption = { text: '', hint: '', next: '', default: false, actions: [], extras: [] };
  for (const part of splitOptionParts(line)) {
    const index = part.indexOf('=');
    if (index <= 0) {
      option.extras.push(part);
      continue;
    }
    const key = part.slice(0, index).trim();
    const value = part.slice(index + 1).trim();
    if (key === 'text') option.text = value;
    else if (key === 'hint') option.hint = value;
    else if (key === 'next') option.next = value;
    else if (key === 'default') option.default = value === 'true';
    else if (key === 'actions') option.actions = parseInlineActions(value, `${path}.actions`, catalog);
    else option.extras.push(part);
  }
  return option;
}

function splitOptionParts(line: string) {
  return String(line ?? '').split('|').map((part) => part.trim()).filter(Boolean);
}

function serializeDialogueOption(option: DialogueOption, catalog: Catalog) {
  const parts = [`text=${option.text || 'en=;de='}`];
  if (option.hint) parts.push(`hint=${option.hint}`);
  if (option.next) parts.push(`next=${option.next}`);
  if (option.default) parts.push('default=true');
  const actions = serializeInlineActions(option.actions, catalog);
  if (actions) parts.push(`actions=${actions}`);
  parts.push(...option.extras);
  return parts.join('|');
}

function parseInlineActions(value: string, path: string, catalog: Catalog) {
  return value.split(';;').map((part, index) => parseInlineAction(part.trim(), `${path}.${index}`, catalog)).filter(Boolean) as QxlEntry[];
}

function parseInlineAction(value: string, path: string, catalog: Catalog): QxlEntry | null {
  if (!value) return null;
  const [type, rest = ''] = value.split(/:(.*)/s);
  const cleanType = type.trim();
  return makeEntry(path, cleanType, cleanType, 'action', parseInlineParams(cleanType, 'action', rest.trim(), catalog), {}, {});
}

function serializeInlineActions(entries: QxlEntry[], catalog: Catalog) {
  return entries.map((entry) => {
    const params = { ...entry.params, ...entry.extras };
    const body = serializeInlineParams(params);
    return body ? `${entry.type}: ${body}` : entry.type;
  }).join(';;');
}

function serializeInlineParams(params: Record<string, unknown>) {
  return Object.entries(params)
    .filter(([, value]) => value !== undefined && value !== '')
    .map(([key, value]) => `${key}=${inlineScalar(value)}`)
    .join('; ');
}

function inlineScalar(value: unknown): string {
  if (Array.isArray(value)) return value.map(String).join(',');
  if (isPlainObject(value)) return stringify(value, { lineWidth: 0 }).trim();
  return String(value ?? '');
}

function parseInlineParams(type: string, category: EntryCategory, source: string, catalog: Catalog): Record<string, unknown> {
  if (!source) return {};
  const knownNames = inlineParamNames(type, category, catalog);
  const known = splitKnownInlineParams(source, knownNames);
  if (Object.keys(known).length > 0) return known;
  const generic = splitGenericInlineParams(source);
  if (Object.keys(generic).length > 0) return generic;
  return { value: parseScalar(source) };
}

function splitKnownInlineParams(source: string, names: string[]) {
  if (names.length === 0) return {};
  const escaped = names.map(escapeRegex).join('|');
  const pattern = new RegExp(`(^|;\\s*)(${escaped})=`, 'g');
  const matches = Array.from(source.matchAll(pattern));
  if (matches.length === 0 || matches[0].index !== 0) return {};
  const result: Record<string, unknown> = {};
  for (let index = 0; index < matches.length; index++) {
    const match = matches[index];
    const name = match[2];
    const valueStart = (match.index || 0) + match[0].length;
    const nextStart = matches[index + 1]?.index ?? source.length;
    result[name] = parseScalar(source.slice(valueStart, nextStart).replace(/;\s*$/, '').trim());
  }
  return result;
}

function splitGenericInlineParams(source: string) {
  const result: Record<string, unknown> = {};
  for (const part of source.split(/;\s*/)) {
    const index = part.indexOf('=');
    if (index <= 0) return {};
    result[part.slice(0, index).trim()] = parseScalar(part.slice(index + 1).trim());
  }
  return result;
}

function inlineParamNames(type: string, category: EntryCategory, catalog: Catalog) {
  return (catalogFor(catalog, category).find((entry) => entry.id === type)?.params || [])
    .filter((param) => !param.slotCategory)
    .map((param) => param.name)
    .sort((left, right) => right.length - left.length);
}

export function serializeDialogueDocument(doc: DialogueDocument, catalog: Catalog) {
  const root: Record<string, unknown> = { ...doc.extras };
  if (doc.sender !== undefined && doc.sender !== '') root.sender = doc.sender;
  if (doc.npcId !== undefined && doc.npcId !== '') root.npcId = doc.npcId;
  root.canStartFromNPC = doc.canStartFromNPC;
  if (doc.conditions.length > 0) root.conditions = serializeComponentCollection(doc.conditions, catalog);
  root.stages = Object.fromEntries(doc.stages.map((stage) => [stage.key, serializeStage(stage, catalog)]));
  return stringify(root, { lineWidth: 0 });
}

function serializeStage(stage: DialogueStage, catalog: Catalog) {
  const out: Record<string, unknown> = { ...stage.extras, id: stage.id, messages: stage.messages.map(serializeMessageLine), autoNext: stage.autoNext };
  if (stage.conditions.length > 0) out.conditions = serializeComponentCollection(stage.conditions, catalog);
  if (stage.actions.length > 0) out.actions = serializeComponentCollection(stage.actions, catalog);
  out.options = stage.options.map((option) => serializeDialogueOption(option, catalog));
  return out;
}

export function validateDialogue(doc: DialogueDocument) {
  const errors: Record<string, string> = {};
  if (doc.parseError) return errors;
  if (doc.stages.length === 0) errors.stages = 'At least one stage is required.';
  if (!doc.stages.some((stage) => stage.key === '0')) errors['stages.0'] = 'Stage 0 is required as the dialogue entry point.';
  const keys = new Set(doc.stages.map((stage) => stage.key));
  doc.stages.forEach((stage) => {
    if (!stage.id.trim()) errors[`stages.${stage.key}.id`] = 'Stage id is required.';
    if (stage.messages.length === 0) errors[`stages.${stage.key}.messages`] = 'At least one message is required.';
    stage.options.forEach((option, index) => {
      if (option.next && !keys.has(option.next)) errors[`stages.${stage.key}.options.${index}.next`] = `Target stage ${option.next} does not exist.`;
    });
  });
  return errors;
}

export function addStage(doc: DialogueDocument): DialogueSelection {
  const key = nextNumericKey(doc.stages.map((stage) => stage.key));
  doc.stages.push({ key, id: `stage_${key}`, messages: [{ text: 'en=New message;de=Neue Nachricht', delay: '' }], autoNext: false, conditions: [], actions: [], options: [], extras: {} });
  refreshDialogueIds(doc);
  return { kind: 'stage', stageKey: key };
}

export function deleteStage(doc: DialogueDocument, key: string): DialogueSelection {
  doc.stages = doc.stages.filter((stage) => stage.key !== key);
  doc.stages.forEach((stage) => stage.options.forEach((option) => { if (option.next === key) option.next = ''; }));
  refreshDialogueIds(doc);
  return { kind: 'root' };
}

export function renameStage(doc: DialogueDocument, oldKey: string, newKey: string): DialogueSelection {
  if (!newKey.trim() || doc.stages.some((stage) => stage.key === newKey && stage.key !== oldKey)) return { kind: 'stage', stageKey: oldKey };
  findStage(doc, oldKey).key = newKey;
  doc.stages.forEach((stage) => stage.options.forEach((option) => { if (option.next === oldKey) option.next = newKey; }));
  refreshDialogueIds(doc);
  return { kind: 'stage', stageKey: newKey };
}

export function addMessage(doc: DialogueDocument, stageKey: string): DialogueSelection {
  const stage = findStage(doc, stageKey);
  stage.messages.push({ text: 'en=New message;de=Neue Nachricht', delay: '' });
  return { kind: 'message', stageKey, index: stage.messages.length - 1 };
}

export function deleteMessage(doc: DialogueDocument, stageKey: string, index: number): DialogueSelection {
  findStage(doc, stageKey).messages.splice(index, 1);
  return { kind: 'stage', stageKey };
}

export function moveMessage(doc: DialogueDocument, stageKey: string, index: number, direction: number): DialogueSelection {
  moveItem(findStage(doc, stageKey).messages, index, direction);
  return { kind: 'message', stageKey, index: index + direction };
}

export function addOption(doc: DialogueDocument, stageKey: string): DialogueSelection {
  const stage = findStage(doc, stageKey);
  stage.options.push({ text: 'en=New option;de=Neue Option', hint: '', next: '', default: false, actions: [], extras: [] });
  refreshDialogueIds(doc);
  return { kind: 'option', stageKey, index: stage.options.length - 1 };
}

export function deleteOption(doc: DialogueDocument, stageKey: string, index: number): DialogueSelection {
  findStage(doc, stageKey).options.splice(index, 1);
  return { kind: 'stage', stageKey };
}

export function moveOption(doc: DialogueDocument, stageKey: string, index: number, direction: number): DialogueSelection {
  moveItem(findStage(doc, stageKey).options, index, direction);
  refreshDialogueIds(doc);
  return { kind: 'option', stageKey, index: index + direction };
}

function makeEntry(path: string, key: string, type: string, category: EntryCategory, params: Record<string, unknown>, slots: Record<string, QxlEntry[]>, extras: Record<string, unknown>): QxlEntry {
  return { id: `entry:${path}`, key, type, category, params, slots, extras };
}

function refreshDialogueIds(doc: DialogueDocument) {
  doc.conditions.forEach((entry) => assignIds(entry, `conditions.${entry.key}`));
  doc.stages.forEach((stage) => {
    stage.conditions.forEach((entry) => assignIds(entry, `stages.${stage.key}.conditions.${entry.key}`));
    stage.actions.forEach((entry) => assignIds(entry, `stages.${stage.key}.actions.${entry.key}`));
    stage.options.forEach((option, optionIndex) => option.actions.forEach((entry) => assignIds(entry, `stages.${stage.key}.options.${optionIndex}.actions.${entry.key}`)));
  });
}

function assignIds(entry: QxlEntry, path: string) {
  entry.id = `entry:${path}`;
  Object.entries(entry.slots).forEach(([slot, entries]) => entries.forEach((nested) => assignIds(nested, `${path}.${slot}.${nested.key}`)));
}

export function normalizeSelection(selection: DialogueSelection, doc: DialogueDocument): DialogueSelection {
  if (selection.kind === 'stage' && !doc.stages.some((stage) => stage.key === selection.stageKey)) return { kind: 'root' };
  if (selection.kind === 'message') {
    const stage = doc.stages.find((item) => item.key === selection.stageKey);
    if (!stage || !stage.messages[selection.index]) return { kind: 'stage', stageKey: selection.stageKey };
  }
  if (selection.kind === 'option') {
    const stage = doc.stages.find((item) => item.key === selection.stageKey);
    if (!stage || !stage.options[selection.index]) return { kind: 'stage', stageKey: selection.stageKey };
  }
  return selection;
}

export function cloneDialogue(doc: DialogueDocument): DialogueDocument {
  return JSON.parse(JSON.stringify(doc));
}

export function findStage(doc: DialogueDocument, key: string) {
  const stage = doc.stages.find((item) => item.key === key);
  if (!stage) throw new Error(`Stage ${key} does not exist`);
  return stage;
}

function moveItem<T>(items: T[], index: number, direction: number) {
  const target = index + direction;
  if (target < 0 || target >= items.length) return;
  const [item] = items.splice(index, 1);
  items.splice(target, 0, item);
}

export function stageLabel(doc: DialogueDocument, key: string) {
  const stage = doc.stages.find((item) => item.key === key);
  return stage ? `Stage ${stage.key}: ${stage.id}` : `Missing stage ${key}`;
}

export function dialogueNpcOptionLabel(option: { id: string; label?: string; displayName?: string; displayType?: string; category?: string }) {
  const primary = option.label || option.displayName || option.id;
  const details = [option.id !== primary ? option.id : '', option.displayType || option.category || ''].filter(Boolean).join(', ');
  return details ? `${primary} (${details})` : primary;
}

export function uniqueAssetOptions(options: Array<{ id: string }>) {
  const byId = new Map<string, any>();
  for (const option of options || []) {
    if (option.id && !byId.has(option.id)) byId.set(option.id, option);
  }
  return Array.from(byId.values());
}

function catalogFor(catalog: Catalog, category: EntryCategory) {
  if (category === 'action') return catalog.actions;
  if (category === 'condition') return catalog.conditions;
  return catalog.objectives;
}

function listValue(value: unknown): string[] {
  if (Array.isArray(value)) return value.map(String);
  if (value == null) return [];
  return [String(value)];
}

export function translatableFrom(value: unknown) {
  if (typeof value === 'string') return value;
  if (isPlainObject(value)) return ['en', 'de'].map((locale) => value[locale] ? `${locale}=${value[locale]}` : '').filter(Boolean).join('; ');
  return '';
}

export function translatableMap(value: unknown) {
  const result: Record<string, string> = {};
  for (const part of String(value ?? '').split(';')) {
    const index = part.indexOf('=');
    if (index <= 0) continue;
    const locale = part.slice(0, index).trim();
    if (locale === 'en' || locale === 'de') result[locale] = part.slice(index + 1).trim();
  }
  return result;
}

function nextNumericKey(existing: string[]) {
  let index = 0;
  while (existing.includes(String(index))) index++;
  return String(index);
}

function parseScalar(value: string): unknown {
  const trimmed = value.trim();
  if (trimmed === 'true') return true;
  if (trimmed === 'false') return false;
  if (trimmed !== '' && !Number.isNaN(Number(trimmed))) return Number(trimmed);
  return value;
}

function escapeRegex(value: string) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

export function asRecord(value: unknown): Record<string, any> {
  return isPlainObject(value) ? value as Record<string, any> : {};
}

function isPlainObject(value: unknown): value is Record<string, unknown> {
  return Boolean(value) && typeof value === 'object' && !Array.isArray(value);
}
