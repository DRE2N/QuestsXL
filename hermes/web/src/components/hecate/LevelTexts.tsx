import { NumberInput } from '@mantine/core';
import { MAX_LEVEL } from '../../lib/statCurve';
import { asRecord } from '../../lib/values';
import { AddButton, RemoveButton } from '../editor/EditorFrame';
import { LocalizedText } from '../fields/LocalizedText';

/** The text for a new level: one for all levels, and others for the levels that are special. */
export function LevelTexts({ data, disabled, onChange }: { data: Record<string, any>; disabled: boolean; onChange: (fields: Record<string, unknown>) => void }) {
  const special = Object.entries(asRecord(data.levelMessages)).sort(([left], [right]) => Number(left) - Number(right));
  const save = (rows: Array<[string, unknown]>) => onChange({ levelMessages: rows.length > 0 ? Object.fromEntries(rows) : undefined });
  const taken = new Set(special.map(([level]) => Number(level)));
  const free = [10, 20, 5, 15, ...Array.from({ length: MAX_LEVEL }, (_, index) => index + 1)].find((level) => !taken.has(level));
  return (
    <>
      <LocalizedText label="Text for every level" hint="Players see it below “Level 7” when they reach a level. Leave it empty for no text. <level> becomes the number." value={data.levelUpMessage} disabled={disabled} placeholders={['<level>']}
        onChange={(value) => onChange({ levelUpMessage: Object.values(value).some(Boolean) ? value : undefined })} />
      {special.map(([level, text], index) => (
        <div key={index} className="listRow">
          <NumberInput className="narrow" label="At level" min={1} max={MAX_LEVEL} allowDecimal={false} value={Number(level)} disabled={disabled}
            onChange={(next) => typeof next === 'number' && !taken.has(next) && save(special.map((row, other) => other === index ? [String(next), text] : row))} />
          <div><LocalizedText label="Text instead" value={text ?? { en: '', de: '' }} disabled={disabled} onChange={(value) => save(special.map((row, other) => other === index ? [level, value] : row))} /></div>
          <RemoveButton label={`Remove the text for level ${level}`} disabled={disabled} onClick={() => save(special.filter((_, other) => other !== index))} />
        </div>
      ))}
      {free && <AddButton disabled={disabled} onClick={() => save([...special, [String(free), { en: '', de: '' }]])}>Text for a special level</AddButton>}
    </>
  );
}
