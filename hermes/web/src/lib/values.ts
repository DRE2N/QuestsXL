export function isPlainObject(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

export function asRecord(value: unknown): Record<string, any> {
  return isPlainObject(value) ? value : {};
}

/** Reads what somebody typed as the value that YAML would make of it. */
export function parseScalar(text: string): unknown {
  if (text === 'true') return true;
  if (text === 'false') return false;
  if (text.trim() !== '' && !Number.isNaN(Number(text))) return Number(text);
  return text;
}

/** The parts of a map that an editor has no fields for. */
export function omit(source: Record<string, any>, known: readonly string[]): Record<string, any> {
  return Object.fromEntries(Object.entries(source).filter(([key]) => !known.includes(key)));
}
