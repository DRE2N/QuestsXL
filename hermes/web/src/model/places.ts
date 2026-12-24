import type { NamedLocation, QxlDocument, QxlEntry, Selection } from '../api/types';
import { describeEntry, phraseText, type Names } from './describe';
import { findEntry } from './qxlDocument';

export type Point = { world: string; x: number; y: number; z: number };
type Path = Array<string | number>;
/** A location that is written down in the content. */
export type Place = Point & {
  key: string;
  /** The step it belongs to. The start of an event has none. */
  entryId?: string;
  interactionId?: string;
  path: Path;
  label: string;
  kind: 'start' | 'action' | 'objective' | 'condition';
  stage?: string;
  radius?: number;
  /** Set if it follows a named location, so moving it changes the offset. */
  ref?: string;
};
/** A step that names a location that does not exist. */
export type LostPlace = { key: string; entryId?: string; label: string; ref: string };

const isRecord = (value: unknown): value is Record<string, unknown> => Boolean(value) && typeof value === 'object' && !Array.isArray(value);

/** Reads both ways to write a location: the mapping and `x=1; y=2; z=3`. */
export function locationParts(value: unknown): Record<string, unknown> | null {
  if (isRecord(value)) return value.ref || ['x', 'y', 'z'].every((axis) => value[axis] != null) ? value : null;
  if (typeof value !== 'string') return null;
  const parts = Object.fromEntries(value.split(/[;,]/).map((part) => part.split('=').map((side) => side.trim())).filter((pair) => pair.length === 2));
  return parts.ref || ['x', 'y', 'z'].every((axis) => /^~?-?\d*(\.\d+)?$/.test(parts[axis] ?? '?')) ? parts : null;
}

/** Where a location is in the world. Relative ones start at the origin. */
export function resolvePoint(value: unknown, origin: Point | undefined, named: ReadonlyMap<string, NamedLocation>): Point | null {
  const parts = locationParts(value);
  if (!parts) return null;
  if (parts.ref) {
    const base = named.get(String(parts.ref).toLowerCase());
    if (!base?.set && base?.x == null || !base) return null;
    const offset = (axis: 'x' | 'y' | 'z') => (base[axis] ?? 0) + (Number(String(parts[axis] ?? 0).replace('~', '')) || 0);
    return { world: base.world || 'Erethon', x: offset('x'), y: offset('y'), z: offset('z') };
  }
  const at = (axis: 'x' | 'y' | 'z') => {
    const text = String(parts[axis]);
    return text.startsWith('~') ? origin ? origin[axis] + (Number(text.slice(1)) || 0) : NaN : Number(text);
  };
  const point = { world: String(parts.w ?? parts.world ?? origin?.world ?? 'Erethon'), x: at('x'), y: at('y'), z: at('z') };
  return [point.x, point.y, point.z].every(Number.isFinite) ? point : null;
}

/** Moves a location without changing how it is written: relative ones stay relative and named ones get an offset. */
export function moveLocation(value: unknown, from: Point, to: { x: number; y: number; z: number }): unknown {
  const parts = locationParts(value);
  if (!parts) return value;
  const next = { ...parts };
  for (const axis of ['x', 'y', 'z'] as const) {
    const text = String(parts[axis] ?? 0);
    const relative = text.startsWith('~');
    const moved = Math.round(((Number(text.replace('~', '')) || 0) + to[axis] - from[axis]) * 100) / 100;
    if (moved !== (Number(text.replace('~', '')) || 0) || parts[axis] != null) next[axis] = relative ? `~${moved}` : moved;
  }
  return typeof value === 'string' ? Object.entries(next).map(([key, part]) => `${key}=${part}`).join('; ') : next;
}

export function originOf(doc: QxlDocument, named: ReadonlyMap<string, NamedLocation>): Point | undefined {
  return resolvePoint(doc.metadata.startLocation, undefined, named) ?? undefined;
}

export function collectPlaces(doc: QxlDocument, names: Names, named: ReadonlyMap<string, NamedLocation>): { places: Place[]; lost: LostPlace[] } {
  const places: Place[] = [];
  const lost: LostPlace[] = [];
  const origin = originOf(doc, named);
  const add = (value: unknown, about: Pick<Place, 'key' | 'entryId' | 'interactionId' | 'path' | 'label' | 'kind' | 'stage' | 'radius'>) => {
    const parts = locationParts(value);
    if (!parts) return false;
    const ref = parts.ref ? String(parts.ref) : undefined;
    const point = resolvePoint(value, origin, named);
    if (point) places.push({ ...about, ...point, radius: about.radius || Number(parts.randomxz) || undefined, ref });
    else if (ref && !ref.includes('%') && !ref.includes('<')) lost.push({ key: about.key, entryId: about.entryId, label: about.label, ref });
    return true;
  };
  add(doc.metadata.startLocation, { key: 'start', path: ['startLocation'], label: 'Start', kind: 'start', radius: Number(doc.metadata.range) || undefined });

  const visit = (entry: QxlEntry, stage?: string) => {
    if (entry.category !== 'action' && entry.category !== 'objective' && entry.category !== 'condition') return;
    const kind = entry.category;
    const label = phraseText(describeEntry(entry, names).title);
    const radius = Number(entry.params.range ?? entry.params.radius) || undefined;
    const search = (value: unknown, path: Path) => {
      if (path.length > 0 && add(value, { key: `${entry.id}/${path.join('/')}`, entryId: entry.id, path, label, kind, stage, radius })) return;
      if (Array.isArray(value)) value.forEach((item, index) => search(item, [...path, index]));
      else if (isRecord(value)) Object.entries(value).forEach(([name, item]) => search(item, [...path, name]));
    };
    search(entry.params, []);
    Object.values(entry.slots).flat().forEach((child) => visit(child, stage));
  };
  Object.values(doc.rootSlots).flat().forEach((entry) => visit(entry));
  doc.stages.forEach((stage) => [...stage.conditions, ...stage.onStart, ...stage.objectives, ...stage.onFinish].forEach((entry) => visit(entry, stage.id)));
  doc.interactions.forEach((interaction) => {
    add(interaction.params, { key: `interaction ${interaction.id}`, interactionId: interaction.id, path: [], label: interaction.id, kind: 'start', radius: Number(interaction.params.radius) || undefined });
    interaction.objectives.forEach((entry) => visit(entry));
  });
  doc.rewards.forEach((reward) => reward.actions.forEach((entry) => visit(entry)));
  return { places, lost };
}

/** Writes a new position into a draft of the document. */
export function movePlace(draft: QxlDocument, place: Place, to: { x: number; y: number; z: number }) {
  const interaction = place.interactionId && draft.interactions.find((candidate) => candidate.id === place.interactionId);
  if (interaction) {
    interaction.params = moveLocation(interaction.params, place, to) as Record<string, unknown>;
    return;
  }
  let holder: unknown = place.entryId ? findEntry(draft, place.entryId)?.entry.params : draft.metadata;
  for (const step of place.path.slice(0, -1)) holder = (holder as Record<string | number, unknown> | undefined)?.[step];
  if (!holder) return;
  const last = place.path.at(-1)!;
  (holder as Record<string | number, unknown>)[last] = moveLocation((holder as Record<string | number, unknown>)[last], place, to);
}

export const selectionOf = (place: Pick<Place, 'entryId' | 'interactionId'>): Selection =>
  place.entryId ? { kind: 'entry', id: place.entryId } : place.interactionId ? { kind: 'interaction', id: place.interactionId } : { kind: 'root' };

/** Groups places that fit on one map, the largest group first. */
export function placeAreas(places: Place[], reach = 160): Place[][] {
  const areas: Place[][] = [];
  for (const place of places) {
    const near = areas.filter((area) => area.some((other) => other.world === place.world && Math.hypot(other.x - place.x, other.z - place.z) <= reach));
    const joined = [...near.flat(), place];
    areas.splice(0, areas.length, ...areas.filter((area) => !near.includes(area)), joined);
  }
  return areas.sort((left, right) => right.length - left.length);
}
