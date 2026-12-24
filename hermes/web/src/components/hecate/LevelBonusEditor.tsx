import { useState } from 'react';
import { Button, Group, NumberInput, Select, Stack } from '@mantine/core';
import { IconPlus } from '@tabler/icons-react';
import { BEND_LEVEL, bendThrough, bonusValue, canBendBonus, readBonus, writeBonus, type LevelBonus } from '../../lib/levelBonus';
import { attributeLabel, formatStat, MAX_LEVEL } from '../../lib/statCurve';
import { EmptyNote } from '../editor/EditorFrame';
import { LevelChart, Sparkline, niceMax, type Handle } from '../fields/LevelChart';

const HANDLES: Array<Handle<LevelBonus>> = [
  { id: 'start', level: 1, label: 'Level 1', apply: (bonus, value) => ({ ...bonus, from: tidy(value) }) },
  { id: 'shape', level: BEND_LEVEL, label: 'Bend', apply: bendThrough, locked: (bonus) => !canBendBonus(bonus) },
  { id: 'end', level: MAX_LEVEL, label: `Level ${MAX_LEVEL}`, apply: (bonus, value) => ({ ...bonus, to: tidy(value) }) }
];

/** What the traitline adds to stats, as one curve for each stat. */
export function LevelBonusEditor({ value, attributes, fromClass, disabled, onChange }: { value: Record<string, unknown>; attributes: string[]; /** Stats that the class decides on its own. */ fromClass: ReadonlySet<string>; disabled: boolean; onChange: (value: Record<string, unknown> | undefined) => void }) {
  const [chosen, setChosen] = useState<string | null>(null);
  const names = Object.keys(value);
  const selected = chosen && names.includes(chosen) ? chosen : names[0];
  const bonus = selected ? readBonus(value[selected]) : null;
  const free = attributes.filter((attribute) => !fromClass.has(plain(attribute)) && !names.some((name) => plain(name) === plain(attribute)));
  const change = (attribute: string, next: LevelBonus | undefined) => {
    const { [attribute]: _old, ...rest } = value;
    const all = next ? { ...value, [attribute]: writeBonus(next) } : rest;
    onChange(Object.keys(all).length > 0 ? all : undefined);
  };
  return (
    <div className="curveEditor">
      <Stack gap={4}>
        {names.map((attribute) => {
          const entry = readBonus(value[attribute]);
          return (
            <button key={attribute} type="button" className={`curveTab${attribute === selected ? ' active' : ''}`} aria-pressed={attribute === selected} onClick={() => setChosen(attribute)}>
              <span><strong>{attributeLabel(attribute)}</strong><small>{!entry ? 'has a mistake' : fromClass.has(plain(attribute)) ? 'set by the class' : rangeText(entry)}</small></span>
              {entry && <Sparkline value={(level) => bonusValue(entry, level)} />}
            </button>
          );
        })}
        {free.length > 0 && !disabled && (
          <Select size="xs" mt={4} aria-label="Add a stat" placeholder="Add a stat" leftSection={<IconPlus size={14} />} searchable value={null} data={free.map((attribute) => ({ value: plain(attribute), label: attributeLabel(attribute) }))}
            onChange={(attribute) => { if (attribute) { change(attribute, { from: 0, to: 10, bend: 1, every: 1 }); setChosen(attribute); } }} />
        )}
      </Stack>
      <div>
        {!selected && <EmptyNote>This traitline adds nothing to the stats of the class.</EmptyNote>}
        {selected && !bonus && <EmptyNote>This bonus has missing or wrong numbers. Remove it and add it again, or fix it in Raw YAML.</EmptyNote>}
        {selected && bonus && <Stack gap="sm">
          {fromClass.has(plain(selected)) && <EmptyNote>The class has its own curve for this stat, so this bonus does nothing.</EmptyNote>}
          <LevelChart key={selected} name={attributeLabel(selected)} curve={bonus} handles={HANDLES} valueOf={bonusValue} range={rangeOf(bonus)} steps={bonus.every > 1} disabled={disabled} onChange={(next) => change(selected, next)} />
          <Group gap="sm" align="end">
            <NumberInput size="xs" w={110} label="At level 1" value={bonus.from} disabled={disabled} onChange={(next) => typeof next === 'number' && change(selected, { ...bonus, from: next })} />
            <NumberInput size="xs" w={110} label={`At level ${MAX_LEVEL}`} value={bonus.to} disabled={disabled} onChange={(next) => typeof next === 'number' && change(selected, { ...bonus, to: next })} />
            <Select size="xs" w={150} label="Changes" allowDeselect={false} value={String(bonus.every)} disabled={disabled || bonus.from === bonus.to} onChange={(next) => change(selected, { ...bonus, every: Number(next) })}
              data={[...new Set([1, 2, 4, 5, 10, bonus.every])].sort((left, right) => left - right).map((every) => ({ value: String(every), label: every === 1 ? 'every level' : `every ${every} levels` }))} />
          </Group>
        </Stack>}
        {selected && !disabled && <Button mt="sm" size="xs" variant="subtle" onClick={() => change(selected, undefined)}>Remove this bonus</Button>}
      </div>
    </div>
  );
}

function plain(attribute: string) {
  return attribute.replace(/^minecraft:/, '');
}

/** Whole numbers for large values, since nobody can drag to 0.1 of 100. */
function tidy(value: number) {
  const size = Math.abs(value);
  return Number(value.toFixed(size >= 20 ? 0 : size >= 2 ? 1 : 2));
}

function rangeOf({ from, to }: LevelBonus) {
  const high = Math.max(from, to, 0), low = Math.min(from, to, 0);
  return { max: high > 0 || low === 0 ? niceMax(high * 1.25) : 0, min: low < 0 ? -niceMax(-low * 1.25) : 0 };
}

function rangeText({ from, to }: LevelBonus) {
  const text = (value: number) => `${value > 0 ? '+' : ''}${formatStat(value)}`;
  return from === to ? `always ${text(from)}` : `${text(from)} → ${text(to)}`;
}
