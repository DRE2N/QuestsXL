import { readTranslation, type Language } from '../../lib/translations';
import { asRecord, isPlainObject } from '../../lib/values';
import { TranslationField, TranslationPairField } from './TranslationField';

/** A text that is saved as a map of languages. Long ones can be saved as a list of lines. */
export function LocalizedText({ label, hint, error, value, long = false, lines = false, disabled, placeholders, onChange }: {
  label: string; hint?: string; error?: string; value: unknown; long?: boolean; lines?: boolean; disabled: boolean; placeholders?: string[]; onChange: (value: Record<string, unknown>) => void;
}) {
  const field = { label, hint, error, disabled, placeholders, compact: !long };
  const map = asRecord(value);
  const texts = readTranslation(value);
  // Files can also have one text for all languages.
  if (!isPlainObject(value) && texts.any !== undefined) return <TranslationField {...field} value={value} onChange={(next) => {
    const written = readTranslation(next);
    onChange((written.any ?? { en: written.en, de: written.de }) as Record<string, unknown>);
  }} />;
  const change = (language: Language, text: string) => {
    const key = `${language}_${language === 'en' ? 'us' : 'de'}` in map ? `${language}_${language === 'en' ? 'us' : 'de'}` : language;
    onChange({ ...map, [key]: lines || Array.isArray(map[key]) ? text.split('\n') : text });
  };
  return <TranslationPairField {...field} en={texts.en} de={texts.de} onChange={change} />;
}

