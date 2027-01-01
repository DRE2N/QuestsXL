/** What a value of a spell, trait or effect changes in game, as the plugin that runs it describes it. */
export type SpellHint = { hint: string; kind?: string; default?: unknown; unused?: boolean; appliesTo?: string[] };
export type SpellHintType = 'spells' | 'traits' | 'effects';
export type SpellHints = { attributes?: Record<string, string>; common?: Record<string, SpellHint> } & Partial<Record<SpellHintType, Record<string, Record<string, SpellHint>>>>;

export function spellHintType(contentType: string): SpellHintType {
  return contentType === 'spellbookTraits' ? 'traits' : contentType === 'spellbookEffects' ? 'effects' : 'spells';
}

/** Whether the plugin describes this class at all. Only then a value without a hint is a likely typo. */
export function hasSpellHints(hints: SpellHints, type: SpellHintType, className: unknown) {
  return typeof className === 'string' && hints[type]?.[className] != null;
}

/** The hint of the class wins. The shared ones only count for the kinds of file they name. */
export function findSpellHint(hints: SpellHints, type: SpellHintType, className: unknown, key: string): SpellHint | undefined {
  const own = typeof className === 'string' ? hints[type]?.[className]?.[key] : undefined;
  if (own) return own;
  const common = hints.common?.[key];
  return common && (!common.appliesTo || common.appliesTo.includes(type)) ? common : undefined;
}

/** @param section the named part the numbers scale, or empty for stats written directly below players and mobs */
export function findScalingHint(hints: SpellHints, type: SpellHintType, className: unknown, section: string) {
  return findSpellHint(hints, type, className, section ? `coefficients.${section}` : 'coefficients');
}

export function statMeaning(hints: SpellHints, attribute: string) {
  return hints.attributes?.[attribute.includes(':') ? attribute : `minecraft:${attribute}`];
}

/** Values the class uses with a built-in number because the file does not set them. */
export function unsetSpellValues(hints: SpellHints, type: SpellHintType, className: unknown, data: Record<string, unknown>) {
  const own = typeof className === 'string' ? hints[type]?.[className] ?? {} : {};
  return Object.entries(own)
    .filter(([key, hint]) => !(key in data) && !hint.unused && !key.startsWith('coefficients')
      && (typeof hint.default === 'number' || typeof hint.default === 'boolean' || typeof hint.default === 'string' && hint.kind === 'text'))
    .map(([key, hint]) => ({ key, hint: hint.hint, value: hint.default }));
}

const UNITS: Record<string, string> = { seconds: 's', blocks: 'blocks', percent: '%', multiplier: '×', degrees: '°' };

/** The unit to show beside a number. The number itself is never converted. */
export function spellValueUnit(kind: string | undefined, value: unknown) {
  if (kind !== 'ticks') return kind ? UNITS[kind] : undefined;
  return typeof value === 'number' && Number.isFinite(value) ? `ticks = ${Number((value / 20).toFixed(2))} s` : 'ticks';
}
