import { isPlainObject, parseScalar } from './values';

export type Coordinate = { relative: boolean; value: number };

/** Reads a location in all its forms: a map, `x=1; y=2` or `1 2 3`. */
export function parseLocationValue(value: unknown): Record<string, unknown> {
  if (isPlainObject(value)) return value;
  if (typeof value !== 'string') return {};
  const text = value.trim();
  if (!text) return {};
  const keyed: Record<string, unknown> = {};
  for (const part of text.split(/[;,]/)) {
    const index = part.indexOf('=');
    if (index <= 0) continue;
    const key = part.slice(0, index).trim();
    const raw = part.slice(index + 1).trim();
    keyed[key] = parseScalar(raw);
  }
  if (Object.keys(keyed).length > 0) return keyed;
  const parts = text.split(/\s+/).filter(Boolean);
  if (parts.length >= 3) {
    return { x: parseScalar(parts[0]), y: parseScalar(parts[1]), z: parseScalar(parts[2]) };
  }
  return {};
}

export function readCoordinate(value: unknown): Coordinate {
  const text = value == null ? '0' : String(value);
  const relative = text.startsWith('~');
  return { relative, value: Number((relative ? text.slice(1) : text) || 0) || 0 };
}

export function writeCoordinate({ relative, value }: Coordinate) {
  return relative ? `~${value}` : value;
}
