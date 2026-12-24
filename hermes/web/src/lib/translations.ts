import { textIn } from '../model/describe';

export type Language = 'en' | 'de';
export const LANGUAGES: Array<{ id: Language; label: string }> = [{ id: 'en', label: 'English' }, { id: 'de', label: 'German' }];
/** `any` is a text that is the same in all languages, or the key of one in a language file. */
export type Translation = { en: string; de: string; any?: string };

/** Reads `en=…; de=…`, a map of languages (also `en_us` and lists of lines) or a plain text. */
export function readTranslation(value: unknown): Translation {
  if (value && typeof value === 'object' && !Array.isArray(value)) {
    const map = value as Record<string, unknown>;
    return { en: lines(map.en ?? map.en_us), de: lines(map.de ?? map.de_de) };
  }
  const text = lines(value);
  if (!/(?:^|;)\s*(?:en|de)=/.test(text)) return text ? { en: '', de: '', any: text } : { en: '', de: '' };
  return { en: (textIn(text, 'en') ?? '').trim(), de: (textIn(text, 'de') ?? '').trim() };
}

/** Writes the form `en=…; de=…`. */
export function writeTranslation({ en, de, any }: Translation) {
  const parts = [en && `en=${en}`, de && `de=${de}`].filter(Boolean);
  return parts.length > 0 ? parts.join('; ') : any ?? '';
}

function lines(value: unknown) {
  return Array.isArray(value) ? value.map(String).join('\n') : value == null ? '' : String(value);
}
