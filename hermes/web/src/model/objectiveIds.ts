import { isMap, isScalar, isSeq, parseDocument, type Document, type Node, type YAMLMap, type YAMLSeq } from 'yaml';
import { asRecord, isPlainObject } from '../lib/values';
import { writeYaml } from './yamlPatch';

/** An objective as the plugin reads it: its type and settings, without the ID. */
type Objective = { key?: string; body: Record<string, unknown> };

/**
 * Gives every objective of a quest an ID, so that the progress of characters stays with it when others are added,
 * moved or removed. Without one, the plugin saves progress by position, as `@0`. Objectives that are live keep exactly
 * that as their ID. IDs that are there never change.
 */
export function withObjectiveIds(yaml: string, liveYaml: string): string {
  if (!yaml.trim()) return yaml;
  const doc = parseDocument(yaml);
  const root: unknown = doc.contents;
  if (doc.errors.length > 0 || !isMap(root)) return yaml;
  const written = objectivesByStage(doc), live = liveObjectives(liveYaml);
  let changed = false;
  for (const [id, stage] of stages(root.get('stages', true))) {
    const list: unknown = stage.get('objectives', true), items = written.get(id);
    if (isSeq(list) && Array.isArray(items) && addIds(doc, list as YAMLSeq<Node>, items, live.get(id) ?? [])) changed = true;
  }
  return changed ? writeYaml(doc, yaml) : yaml;
}

function stages(node: unknown): Array<[string, YAMLMap]> {
  if (isSeq(node)) return node.items.flatMap((stage) => isMap(stage) ? [[String(stage.get('id')), stage] as [string, YAMLMap]] : []);
  if (isMap(node)) return node.items.flatMap(({ key, value }) => isMap(value) ? [[String(isScalar(key) ? key.value : key), value] as [string, YAMLMap]] : []);
  return [];
}

function objectivesByStage(doc: Document.Parsed): Map<string, unknown> {
  const all: unknown = asRecord(doc.toJS()).stages;
  return new Map(Array.isArray(all) ? all.map((stage): [string, unknown] => [String(asRecord(stage).id), asRecord(stage).objectives])
    : Object.entries(asRecord(all)).map(([id, stage]): [string, unknown] => [id, asRecord(stage).objectives]));
}

/** The objectives of every stage with the IDs that the progress of characters is saved under. */
function liveObjectives(yaml: string): Map<string, Objective[]> {
  const doc = parseDocument(yaml || '{}'), live = new Map<string, Objective[]>();
  if (doc.errors.length > 0) return live;
  for (const [id, raw] of objectivesByStage(doc)) {
    if (Array.isArray(raw)) live.set(id, raw.flatMap((item, index) => { const read = readObjective(item); return read ? [{ key: `@${index}`, ...read }] : []; }));
    else live.set(id, Object.entries(asRecord(raw)).map(([key, value]) => ({ key, body: component(key, value) })));
  }
  return live;
}

/** @return whether something changed. A list with something in it that is no objective stays as it is, since IDs by position only work if all have one. */
function addIds(doc: Document.Parsed, list: YAMLSeq<Node>, items: unknown[], live: Objective[]): boolean {
  const objectives = items.map(readObjective);
  if (objectives.some((objective) => !objective) || objectives.every((objective) => objective!.key !== undefined)) return false;
  const ids = objectives.map((objective) => objective!.key);
  const taken = new Set<string | undefined>(ids);
  const claim = (matches: (objective: Objective, before: Objective, index: number) => boolean) => objectives.forEach((objective, index) => {
    if (ids[index] !== undefined) return;
    const before = live.find((candidate) => !taken.has(candidate.key) && matches(objective!, candidate, index));
    if (before) taken.add(ids[index] = before.key!);
  });
  // The same objective first, wherever it is now. Then one that was edited, which only counts for IDs by position.
  claim((objective, before) => canonical(objective.body) === canonical(before.body));
  claim((objective, before, index) => before.key === `@${index}` && objective.body.type === before.body.type);
  claim((objective, before) => before.key!.startsWith('@') && objective.body.type === before.body.type);
  // An ID that was live is not given to something else, or it would take over its progress.
  const used = new Set([...taken, ...live.map(({ key }) => key!)]);
  objectives.forEach((objective, index) => {
    if (ids[index] !== undefined) return;
    const type = String(objective!.body.type).replace(/[^A-Za-z0-9_-]+/g, '_');
    let number = 1;
    while (used.has(`${type}_${number}`)) number++;
    used.add(ids[index] = `${type}_${number}`);
  });
  objectives.forEach((objective, index) => { if (objective!.key === undefined) list.items[index] = withId(doc, list.items[index], objective!, ids[index]!); });
  return true;
}

/** Writes the ID in front of the objective. One in the short form is written out, as only that has room for an ID. */
function withId(doc: Document.Parsed, node: Node, objective: Objective, id: string): Node {
  if (isMap(node) && node.has('type')) {
    node.items.unshift(doc.createPair('key', id));
    return node;
  }
  const pair = isMap(node) ? node.items[0] : undefined;
  const value = pair?.value as Node | null | undefined, key = pair?.key as Node | undefined;
  let written: Node;
  if (isMap(value)) {
    if (!value.has('type')) value.items.unshift(doc.createPair('type', objective.body.type));
    value.items.unshift(doc.createPair('key', id));
    written = value;
  } else written = doc.createNode({ key: id, ...objective.body }) as Node;
  written.comment = node.comment ?? value?.comment;
  written.commentBefore = [node.commentBefore, key?.commentBefore, value?.commentBefore].filter(Boolean).join('\n') || undefined;
  written.spaceBefore = node.spaceBefore;
  return written;
}

/** @return null for what the plugin does not read as an objective of its own, such as a macro */
function readObjective(item: unknown): Objective | null {
  if (typeof item === 'string') {
    const at = item.indexOf(':'), type = (at < 0 ? item : item.slice(0, at)).trim();
    return type && !type.startsWith('call_') ? { body: component(type, at < 0 ? '' : item.slice(at + 1)) } : null;
  }
  if (!isPlainObject(item)) return null;
  if (typeof item.type === 'string') {
    const { key, ...body } = item;
    return key == null ? { body } : { key: String(key), body };
  }
  const entries = Object.entries(item);
  if (entries.length !== 1 || entries[0][0].startsWith('call_') || isPlainObject(entries[0][1]) && 'key' in entries[0][1]) return null;
  return { body: component(...entries[0]) };
}

const ARGUMENT = /^\s*([a-zA-Z_][a-zA-Z_0-9-]*)\s*=\s*([^]*)$/;
const LOCALE = /^[a-z]{2}(?:[-_][a-zA-Z]{2})?$/;
const TEXT_FIELDS = ['message', 'display', 'displayText', 'title', 'subtitle', 'text'];

/** What the plugin makes of the short form `type: value`. Mirrors ComponentSyntax. */
function component(type: string, value: unknown): Record<string, unknown> {
  if (isPlainObject(value)) return { type, ...value };
  if (typeof value === 'string') return { type, ...compact(type, value.trim()) };
  return value == null ? { type } : { type, [type]: value };
}

function compact(type: string, input: string): Record<string, unknown> {
  const first = ARGUMENT.exec(input);
  if (TEXT_FIELDS.includes(type) && first && LOCALE.test(first[1])) return { [type]: input };
  const values: Record<string, unknown> = {};
  let current: string | undefined;
  for (const segment of input.split(';')) {
    const argument = ARGUMENT.exec(segment);
    if (argument && !(current && TEXT_FIELDS.includes(current) && LOCALE.test(argument[1]))) {
      current = argument[1];
      values[current] = scalar(argument[2].trimEnd());
    } else if (segment.trim()) {
      if (current) values[current] = `${values[current]};${segment}`;
      else values[current = type] = segment.trim();
    }
  }
  return values;
}

function scalar(text: string): unknown {
  if (/^(?:true|false)$/i.test(text)) return text.toLowerCase() === 'true';
  return /^-?(?:0|[1-9]\d*)(?:\.\d+)?$/.test(text) && Math.abs(Number(text)) <= Number.MAX_SAFE_INTEGER ? Number(text) : text;
}

/** The same text for the same settings, in whatever order they are. */
function canonical(value: unknown): string {
  if (Array.isArray(value)) return `[${value.map(canonical).join()}]`;
  if (isPlainObject(value)) return `{${Object.keys(value).sort().map((key) => `${JSON.stringify(key)}:${canonical(value[key])}`).join()}}`;
  return JSON.stringify(value) ?? 'null';
}
