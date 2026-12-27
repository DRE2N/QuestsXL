import { useRef } from 'react';
import { Select, Textarea } from '@mantine/core';
import { asRecord } from '../../lib/values';
import { humanize } from '../../model/labels';
import { paragraphsToText, reachValues, scalingParts, skillValues, textToParagraphs, type SkillDetail } from '../../model/skillText';
import { AddButton, Card, EmptyNote, RemoveButton } from '../editor/EditorFrame';
import { FieldLabel } from '../fields/FieldLabel';
import { LanguageSwitch, PlainTranslationField, useTextLanguage } from '../fields/TranslationField';

type Props = { data: Record<string, any>; disabled: boolean; onChange: (field: string, value: unknown) => void };

/** What players read about a skill: a short text, and rows that they can open with F. */
export function SkillTooltipCard({ data, disabled, onChange }: Props) {
  const tooltip = asRecord(data.tooltip);
  const details: SkillDetail[] = Array.isArray(tooltip.details) ? tooltip.details.map(asRecord) : [];
  const parts = scalingParts(data);
  const setDetails = (next: SkillDetail[]) => onChange('tooltip.details', next.length ? next : undefined);
  const change = (index: number, detail: SkillDetail) => setDetails(details.map((row, at) => at === index ? detail : row));
  return <>
    <Card title="Short text" hint="One to three short sentences. Speak to the player: “Leap at an enemy, dealing …”.">
      <ShortText data={data} disabled={disabled} onChange={onChange} />
      <div className="fieldRow">
        <PlainTranslationField label="Type" hint="One word next to the discipline, such as AoE, Dash or Heal." value={tooltip.kind} disabled={disabled} onChange={(language, text) => onChange(`tooltip.kind.${language}`, text)} />
        <Select label="Range next to the cooldown" placeholder="None" clearable data={options([...reachValues(data), tooltip.reach])} value={tooltip.reach ?? null} disabled={disabled} onChange={(value) => onChange('tooltip.reach', value ?? undefined)} />
      </div>
    </Card>
    <Card title="Details" hint="Rows that players see after pressing F.">
      {details.length === 0 && <EmptyNote>No details yet.</EmptyNote>}
      {details.map((detail, index) => (
        <div className="fieldRow" key={index}>
          <PlainTranslationField label="Name" value={languages(detail.label)} disabled={disabled} onChange={(language, text) => change(index, { ...detail, label: { ...languages(detail.label), [language]: text } })} />
          {detail.scaling != null
            ? <Select label="Creatures and players" data={options([...parts, detail.scaling])} value={detail.scaling} allowDeselect={false} disabled={disabled} onChange={(value) => value && change(index, { ...detail, scaling: value })} />
            : <PlainTranslationField label="Value" value={languages(detail.value)} disabled={disabled} onChange={(language, text) => change(index, { ...detail, value: { ...languages(detail.value), [language]: text } })} />}
          <RemoveButton label="Remove" disabled={disabled} onClick={() => setDetails(details.filter((_, at) => at !== index))} />
        </div>
      ))}
      <div className="fieldRow">
        {parts.length > 0 && <AddButton disabled={disabled} onClick={() => setDetails([...details, { scaling: parts[0] }])}>Damage or healing</AddButton>}
        <AddButton disabled={disabled} onClick={() => setDetails([...details, { label: { en: '', de: '' }, value: { en: '', de: '' } }])}>Other value</AddButton>
      </div>
    </Card>
  </>;
}

function ShortText({ data, disabled, onChange }: Props) {
  const [language] = useTextLanguage();
  const area = useRef<HTMLTextAreaElement>(null);
  const texts = asRecord(asRecord(data.tooltip).text);
  const text = paragraphsToText(texts[language]);
  const other = language === 'en' ? 'de' : 'en';
  const write = (next: string) => onChange(`tooltip.text.${language}`, textToParagraphs(next));
  const insert = (name: string) => {
    const at = area.current?.selectionStart ?? text.length;
    const end = area.current?.selectionEnd ?? at;
    write(`${text.slice(0, at)}{${name}}${text.slice(end)}`);
    area.current?.focus();
  };
  return (
    <div className="translationField">
      <FieldLabel label="Text" hint="An empty line starts a new paragraph. Put a trigger such as **Recast:** between stars to highlight it, and the mechanic of the skill between underscores, such as _block_. {name:percent}, {name:more} and {name:seconds} change how a value is written."><LanguageSwitch missing={!text && texts[other] ? language : undefined} /></FieldLabel>
      <Textarea ref={area} aria-label={`Text, ${language === 'en' ? 'English' : 'German'}`} autosize minRows={4} value={text} placeholder={paragraphsToText(texts[other])} disabled={disabled} onChange={(event) => write(event.currentTarget.value)} />
      {!disabled && <Select aria-label="Insert a value" placeholder="Insert a value" searchable value={null} data={options(skillValues(data))} onChange={(name) => name && insert(name)} />}
    </div>
  );
}

function options(names: unknown[]) {
  return [...new Set(names.filter((name): name is string => typeof name === 'string' && name !== ''))].map((name) => ({ value: name, label: humanize(name) }));
}

/** A file can also have one text for both languages. */
function languages(value: unknown): Record<string, unknown> {
  return typeof value === 'string' || typeof value === 'number' ? { en: String(value), de: String(value) } : asRecord(value);
}
