import { useState } from 'react';
import { Button, Group, NumberInput, Select, Stack, Text } from '@mantine/core';
import { IconPlus, IconTrash } from '@tabler/icons-react';
import { MAX_LEVEL, SHAPE_LEVEL, attributeLabel, canBend, curveStart, curveValue, formatStat, readCurve, withEnd, withShape, withStart } from '../../lib/statCurve';
import type { StatCurve } from '../../lib/statCurve';
import { Axes, HEIGHT, LevelChart, SERIES_COLORS, Sparkline, TICK_LEVELS, Tooltip, WIDTH, levelAt, linePath, niceMax, type Handle } from './LevelChart';

export type CurveSeries = { label: string; multiplier: number };

const HANDLES: Array<Handle<StatCurve>> = [
  { id: 'start', level: 1, label: 'Level 1', apply: withStart },
  { id: 'shape', level: SHAPE_LEVEL, label: 'Bend', apply: withShape, locked: (curve) => !canBend(curve) },
  { id: 'end', level: MAX_LEVEL, label: `Level ${MAX_LEVEL}`, apply: withEnd, locked: (curve) => curveStart(curve) <= 0 }
];

/** Edits an attributeCurves section by dragging. Pass addable attributes to allow adding and removing curves. */
export function StatCurveEditor({ curves, disabled, addable, onChange }: { curves: Record<string, unknown>; disabled: boolean; addable?: string[]; onChange: (attribute: string, curve: StatCurve | undefined) => void }) {
  const attributes = Object.keys(curves);
  const [chosen, setChosen] = useState<string | null>(null);
  const selected = chosen && attributes.includes(chosen) ? chosen : attributes[0];
  const missing = (addable || []).filter((attribute) => !attributes.some((existing) => attributeLabel(existing) === attributeLabel(attribute)));
  const curve = selected ? readCurve(curves[selected]) : null;

  return (
    <div className="curveEditor">
      <Stack gap={4}>
        {attributes.map((attribute) => (
          <button key={attribute} type="button" className={`curveTab${attribute === selected ? ' active' : ''}`} aria-pressed={attribute === selected} onClick={() => setChosen(attribute)}>
            <span>
              <strong>{attributeLabel(attribute)}</strong>
              <small>{rangeText(readCurve(curves[attribute]))}</small>
            </span>
            <CurveSparkline curve={readCurve(curves[attribute])} />
          </button>
        ))}
        {missing.length > 0 && !disabled && (
          <Select size="xs" mt={4} aria-label="Add curve" placeholder="Add curve" leftSection={<IconPlus size={14} />} searchable value={null}
            data={missing.map((attribute) => ({ value: attribute, label: attributeLabel(attribute) }))}
            onChange={(attribute) => { if (attribute) { onChange(attribute, { base: 1, growth: 0.02, exponent: 1 }); setChosen(attribute); } }} />
        )}
      </Stack>
      <div>
        {!selected && <Text size="sm" c="dimmed">No curves yet. Stats without a curve use the traitline's level bonuses.</Text>}
        {selected && !curve && <Text size="sm" c="red">This curve has missing or invalid numbers. Fix it in Raw YAML.</Text>}
        {selected && curve && (
          <Stack gap="sm">
            <LevelChart key={selected} name={attributeLabel(selected)} curve={curve} handles={HANDLES} valueOf={curveValue} range={{ max: niceMax(curveValue(curve, MAX_LEVEL) * 1.25) }} disabled={disabled} onChange={(next) => onChange(selected, next)} />
            <CurveNumbers curve={curve} disabled={disabled} onChange={(next) => onChange(selected, next)} />
          </Stack>
        )}
        {selected && addable && !disabled && (
          <Button mt="sm" size="xs" variant="subtle" color="red" leftSection={<IconTrash size={14} />} onClick={() => onChange(selected, undefined)}>Remove this curve</Button>
        )}
      </div>
    </div>
  );
}

function CurveNumbers({ curve, disabled, onChange }: { curve: StatCurve; disabled: boolean; onChange: (curve: StatCurve) => void }) {
  const fields: { key: keyof StatCurve; label: string; step: number; min: number }[] = [
    { key: 'base', label: curve.multiplier === undefined ? 'Base' : 'Shared base', step: 0.1, min: 0 },
    ...(curve.multiplier === undefined ? [] : [{ key: 'multiplier' as const, label: 'Class multiplier', step: 0.05, min: 0.001 }]),
    { key: 'growth', label: 'Growth', step: 0.001, min: 0 },
    { key: 'exponent', label: 'Exponent', step: 0.05, min: 0.01 }
  ];
  return (
    <details>
      <summary className="textButton">Exact numbers</summary>
      <Group gap="xs" align="end" mt="xs">
        {fields.map((field) => (
          <NumberInput key={field.key} size="xs" w={118} label={field.label} value={curve[field.key]} min={field.min} step={field.step} decimalScale={5} disabled={disabled}
            onChange={(value) => { if (typeof value === 'number' && value >= field.min) onChange({ ...curve, [field.key]: value }); }} />
        ))}
      </Group>
    </details>
  );
}

/** Read-only comparison of one curve scaled by several multipliers. */
export function CurveComparison({ name, curve, series }: { name: string; curve: StatCurve; series: CurveSeries[] }) {
  const [hover, setHover] = useState<number | null>(null);
  const max = niceMax(Math.max(...series.map((entry) => entry.multiplier), 0) * curveValue(curve, MAX_LEVEL) * 1.05);
  const rows = series.map((entry, index) => ({ ...entry, color: SERIES_COLORS[index] || '#8b94a3' }));
  const at = (multiplier: number, level: number) => curveValue(curve, level) * multiplier;
  return (
    <div>
      <Group gap="md" mb={6}>
        {rows.map((row) => <span key={row.label} className="curveLegend"><i style={{ background: row.color }} />{row.label}</span>)}
      </Group>
      <svg className="curveChart" viewBox={`0 0 ${WIDTH} ${HEIGHT}`} role="img" aria-label={`${name} by level and rank`}
        onPointerMove={(event) => { const box = event.currentTarget.getBoundingClientRect(); setHover(levelAt((event.clientX - box.left) / box.width * WIDTH)); }} onPointerLeave={() => setHover(null)}>
        <Axes max={max} />
        {rows.map((row) => <path key={row.label} className="curveLine" stroke={row.color} d={linePath((level) => at(row.multiplier, level), { max })} />)}
        {hover !== null && <Tooltip level={hover} range={{ max }} rows={rows.map((row) => ({ label: row.label, value: at(row.multiplier, hover), color: row.color })).sort((a, b) => b.value - a.value)} />}
      </svg>
      <details className="curveValues">
        <summary>Show values</summary>
        <table>
          <thead><tr><th>Rank</th>{TICK_LEVELS.map((level) => <th key={level}>Level {level}</th>)}</tr></thead>
          <tbody>{rows.map((row) => <tr key={row.label}><td>{row.label}</td>{TICK_LEVELS.map((level) => <td key={level}>{formatStat(at(row.multiplier, level))}</td>)}</tr>)}</tbody>
        </table>
      </details>
    </div>
  );
}

function CurveSparkline({ curve }: { curve: StatCurve | null }) {
  return curve && <Sparkline value={(level) => curveValue(curve, level)} />;
}

function rangeText(curve: StatCurve | null) {
  return curve ? `${formatStat(curveValue(curve, 1))} → ${formatStat(curveValue(curve, MAX_LEVEL))}` : 'invalid';
}
