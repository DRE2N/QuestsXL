import { Textarea, TextInput } from '@mantine/core';
import { useSyncExternalStore } from 'react';
import type { VariableOption } from '../../api/types';
import { readTranslation, writeTranslation, LANGUAGES, type Language } from '../../lib/translations';
import { withoutTags } from '../../model/describe';
import { humanize } from '../../model/labels';
import { FieldLabel } from './FieldLabel';
import { MiniMessageField } from './MiniMessageField';

const STORAGE_KEY = 'hermes.language';
const listeners = new Set<() => void>();
let current: Language = typeof localStorage !== 'undefined' && localStorage.getItem(STORAGE_KEY) === 'de' ? 'de' : 'en';

/** The language of all text fields. Changing it in one changes it everywhere, so that a whole file can be translated in one go. */
export function useTextLanguage(): [Language, (language: Language) => void] {
  const language = useSyncExternalStore((listener) => { listeners.add(listener); return () => listeners.delete(listener); }, () => current);
  return [language, (next) => { current = next; localStorage.setItem(STORAGE_KEY, next); listeners.forEach((listener) => listener()); }];
}

export function LanguageSwitch({ missing }: { missing?: Language }) {
  const [language, setLanguage] = useTextLanguage();
  return (
    <span className="languageSwitch" role="group" aria-label="Language">
      {LANGUAGES.map(({ id, label }) => (
        <button key={id} type="button" aria-pressed={language === id} className={missing === id ? 'missing' : ''}
          title={missing === id ? `The ${label} text is missing` : label} onClick={() => setLanguage(id)}>{id.toUpperCase()}</button>
      ))}
    </span>
  );
}

type Props = { label: string; hint?: string; error?: string; disabled: boolean; compact?: boolean; placeholders?: string[]; variables?: VariableOption[] };

/** One text in two languages, of which one is shown at a time. */
export function TranslationPairField({ label, hint, error, en, de, onChange, ...field }: Props & { en: string; de: string; onChange: (language: Language, text: string) => void }) {
  const [language] = useTextLanguage();
  const texts = { en, de };
  const other = language === 'en' ? 'de' : 'en';
  const missing = !texts.en.trim() && texts.de.trim() ? 'en' : !texts.de.trim() && texts.en.trim() ? 'de' : undefined;
  return (
    <div className="translationField">
      <FieldLabel label={humanize(label)} hint={hint}><LanguageSwitch missing={missing} /></FieldLabel>
      <MiniMessageField key={language} label={`${humanize(label)}, ${language === 'en' ? 'English' : 'German'}`} hideLabel {...field} value={texts[language]}
        onChange={(next) => onChange(language, next)} />
      {missing === language && <p className="translationOther">{other === 'en' ? 'English' : 'German'}: {withoutTags(texts[other])}</p>}
      {error && <p className="fieldError">{error}</p>}
    </div>
  );
}

/** A text without formatting in two languages, of which one is shown at a time. */
export function PlainTranslationField({ label, hint, value, long = false, maxLength, disabled, onChange }: { label: string; hint?: string; value: unknown; long?: boolean; maxLength?: number; disabled: boolean; onChange: (language: Language, text: string) => void }) {
  const [language] = useTextLanguage();
  const texts = readTranslation(value);
  const missing = !texts.en.trim() && texts.de.trim() ? 'en' : !texts.de.trim() && texts.en.trim() ? 'de' : undefined;
  const field = { 'aria-label': `${label}, ${language === 'en' ? 'English' : 'German'}`, value: texts[language], placeholder: missing === language ? texts[language === 'en' ? 'de' : 'en'] : undefined, maxLength, disabled };
  return (
    <div className="translationField">
      <FieldLabel label={label} hint={hint}><LanguageSwitch missing={missing} /></FieldLabel>
      {long ? <Textarea {...field} autosize minRows={2} onChange={(event) => onChange(language, event.currentTarget.value)} /> : <TextInput {...field} onChange={(event) => onChange(language, event.currentTarget.value)} />}
    </div>
  );
}

/** A text that is saved as `en=…; de=…`. */
export function TranslationField({ value, onChange, ...props }: Props & { value: unknown; onChange: (value: string) => void }) {
  const texts = readTranslation(value);
  if (texts.any === undefined) return <TranslationPairField {...props} en={texts.en} de={texts.de} onChange={(language, text) => onChange(writeTranslation({ ...texts, [language]: text }))} />;
  const { label, hint, error, ...field } = props;
  return (
    <div className="translationField">
      <FieldLabel label={humanize(label)} hint={hint}>
        <button type="button" className="textButton" disabled={props.disabled} title="Write a separate text for each language" onClick={() => onChange(writeTranslation({ en: texts.any!, de: '' }))}>Translate</button>
      </FieldLabel>
      <MiniMessageField label={humanize(label)} hideLabel {...field} value={texts.any} onChange={(next) => onChange(next)} />
      {error && <p className="fieldError">{error}</p>}
    </div>
  );
}
