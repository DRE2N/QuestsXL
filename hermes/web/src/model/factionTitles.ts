export type TitleText = { en: string; de: string };
export type TitleSet = { officer: TitleText; member: TitleText; levels: Record<string, { faction: TitleText; leader: TitleText }> };

export const TITLE_LEVELS = ['hamlet', 'village', 'town', 'city', 'metropolis'] as const;
export const MAX_TITLE_LENGTH = 40;

export function emptyTitleSet(): TitleSet {
  return {
    officer: { en: 'Officer', de: 'Offizier' },
    member: { en: 'Member', de: 'Mitglied' },
    levels: Object.fromEntries(TITLE_LEVELS.map((level) => [level, { faction: { en: 'Faction', de: 'Fraktion' }, leader: { en: 'Leader', de: 'Anführer' } }]))
  };
}

/** Mirrors FactionTitles.validate. */
export function validateTitles(data: Record<string, any>): string[] {
  const alliances = data.alliances;
  if (!alliances || typeof alliances !== 'object' || Array.isArray(alliances)) return ["Missing 'alliances'."];
  const hints: string[] = [];
  if (!alliances.default) hints.push("Missing 'alliances.default'.");
  for (const [id, set] of Object.entries<any>(alliances)) {
    if (id !== 'default' && !/^\d{1,9}$/.test(id)) hints.push(`alliances.${id}: use an alliance ID or 'default'.`);
    const texts: Array<[string, any]> = [['officer', set?.officer], ['member', set?.member],
      ...TITLE_LEVELS.flatMap((level): Array<[string, any]> => [[`levels.${level}.faction`, set?.levels?.[level]?.faction], [`levels.${level}.leader`, set?.levels?.[level]?.leader]])];
    for (const [path, text] of texts) {
      for (const language of ['en', 'de']) {
        const value = String(text?.[language] ?? '');
        if (!value.trim()) hints.push(`Missing 'alliances.${id}.${path}.${language}'.`);
        else if (value.length > MAX_TITLE_LENGTH) hints.push(`alliances.${id}.${path}.${language} must not be longer than ${MAX_TITLE_LENGTH} characters.`);
      }
    }
  }
  return hints;
}
