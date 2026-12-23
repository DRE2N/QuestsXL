import { useState } from 'react';
import type { KeyboardEvent, PointerEvent } from 'react';
import { Button, Group, NumberInput, Select, Stack, Text } from '@mantine/core';
import { IconPlus, IconTrash } from '@tabler/icons-react';
import { MAX_LEVEL, SHAPE_LEVEL, attributeLabel, canBend, curveStart, curveValue, formatStat, readCurve, withEnd, withShape, withStart } from '../../lib/statCurve';
import type { StatCurve } from '../../lib/statCurve';

const WIDTH = 720, HEIGHT = 320;
const PLOT = { left: 48, right: 24, top: 20, bottom: 36 };
const TICK_LEVELS = [1, 5, 10, 15, 20];
const LEVELS = Array.from({ length: MAX_LEVEL }, (_, index) => index + 1);
/** Fixed order, checked for colour blindness on the chart background. Further series are grey. */
const SERIES_COLORS = ['#338ced', '#e76624', '#00a888', '#d28e05', '#e24d8b'];

type HandleId = 'start' | 'shape' | 'end';
type Drag = { handle: HandleId; curve: StatCurve; max: number };
export type CurveSeries = { label: string; multiplier: number };

const HANDLES: { id: HandleId; level: number; label: string; apply: (curve: StatCurve, value: number) => StatCurve }[] = [
  { id: 'start', level: 1, label: 'Level 1', apply: withStart },
  { id: 'shape', level: SHAPE_LEVEL, label: 'Bend', apply: withShape },
  { id: 'end', level: MAX_LEVEL, label: `Level ${MAX_LEVEL}`, apply: withEnd }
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
            <Sparkline curve={readCurve(curves[attribute])} />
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
            <CurveChart key={selected} name={attributeLabel(selected)} curve={curve} disabled={disabled} onChange={(next) => onChange(selected, next)} />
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

function CurveChart({ name, curve, disabled, onChange }: { name: string; curve: StatCurve; disabled: boolean; onChange: (curve: StatCurve) => void }) {
  const [drag, setDrag] = useState<Drag | null>(null);
  const [hover, setHover] = useState<number | null>(null);
  const shown = drag?.curve ?? curve;
  // The scale stays put during a drag, so the handle keeps following the pointer.
  const max = drag?.max ?? niceMax(curveValue(curve, MAX_LEVEL) * 1.25);

  const move = (event: PointerEvent<SVGElement>) => {
    const svg = event.currentTarget instanceof SVGSVGElement ? event.currentTarget : event.currentTarget.ownerSVGElement!;
    const box = svg.getBoundingClientRect();
    if (!drag) {
      setHover(levelAt((event.clientX - box.left) / box.width * WIDTH));
      return;
    }
    const value = valueAt((event.clientY - box.top) / box.height * HEIGHT, max);
    // Always bend the curve from before the drag, so rounding does not add up.
    setDrag({ ...drag, curve: HANDLES.find((handle) => handle.id === drag.handle)!.apply(curve, value) });
  };
  const finish = () => {
    if (drag && JSON.stringify(drag.curve) !== JSON.stringify(curve)) onChange(drag.curve);
    setDrag(null);
  };
  const nudge = (event: KeyboardEvent, handle: typeof HANDLES[number]) => {
    const direction = event.key === 'ArrowUp' ? 1 : event.key === 'ArrowDown' ? -1 : 0;
    if (!direction || disabled) return;
    event.preventDefault();
    onChange(handle.apply(curve, curveValue(curve, handle.level) + direction * max * (event.shiftKey ? 0.05 : 0.01)));
  };

  return (
    <svg className="curveChart" viewBox={`0 0 ${WIDTH} ${HEIGHT}`} role="group" aria-label={`${name} by level`}
      onPointerMove={move} onPointerUp={finish} onPointerCancel={() => setDrag(null)} onPointerLeave={() => setHover(null)}>
      <Axes max={max} />
      {drag && <path className="curveBefore" d={linePath((level) => curveValue(curve, level), max)} />}
      <path className="curveLine" stroke={SERIES_COLORS[0]} d={linePath((level) => curveValue(shown, level), max)} />
      {hover !== null && !drag && <Tooltip level={hover} max={max} rows={[{ label: name, value: curveValue(shown, hover), color: SERIES_COLORS[0] }]} />}
      {HANDLES.map((handle) => {
        const locked = disabled || (handle.id === 'shape' && !canBend(shown)) || (handle.id === 'end' && curveStart(shown) <= 0);
        const value = curveValue(shown, handle.level);
        const cx = x(handle.level), cy = y(value, max);
        const active = drag?.handle === handle.id;
        return (
          <g key={handle.id} className={`curveHandle${locked ? ' locked' : ''}${active ? ' active' : ''}`} role="slider" tabIndex={locked ? -1 : 0}
            aria-label={`${name}, ${handle.label}`} aria-orientation="vertical" aria-valuemin={0} aria-valuemax={max} aria-valuenow={Number(formatStat(value))} aria-disabled={locked}
            onKeyDown={(event) => { if (!locked) nudge(event, handle); }}
            onPointerDown={(event) => {
              if (locked) return;
              event.preventDefault();
              event.currentTarget.focus();
              event.currentTarget.ownerSVGElement!.setPointerCapture(event.pointerId);
              setHover(null);
              setDrag({ handle: handle.id, curve, max });
            }}>
            <circle cx={cx} cy={cy} r={18} fill="transparent" />
            {handle.id === 'shape'
              ? <rect x={cx - 6} y={cy - 6} width={12} height={12} rx={2} transform={`rotate(45 ${cx} ${cy})`} />
              : <circle className="dot" cx={cx} cy={cy} r={7} />}
            {(handle.id !== 'shape' || active) && (
              <text x={handle.id === 'start' ? cx + 2 : handle.id === 'end' ? cx + 8 : cx} y={cy - 16} textAnchor={handle.id === 'start' ? 'start' : handle.id === 'end' ? 'end' : 'middle'}>{formatStat(value)}</text>
            )}
          </g>
        );
      })}
    </svg>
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
    <Stack gap={6}>
      <Text size="xs" c="dimmed">
        Drag the round points to set level 1 and level {MAX_LEVEL}, and the diamond to bend the curve. Arrow keys work too.
        {curve.multiplier !== undefined && ' Level 1 changes the class multiplier and leaves the shared base alone.'}
      </Text>
      <Group gap="xs" align="end">
        {fields.map((field) => (
          <NumberInput key={field.key} size="xs" w={118} label={field.label} value={curve[field.key]} min={field.min} step={field.step} decimalScale={5} disabled={disabled}
            onChange={(value) => { if (typeof value === 'number' && value >= field.min) onChange({ ...curve, [field.key]: value }); }} />
        ))}
      </Group>
    </Stack>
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
        {rows.map((row) => <path key={row.label} className="curveLine" stroke={row.color} d={linePath((level) => at(row.multiplier, level), max)} />)}
        {hover !== null && <Tooltip level={hover} max={max} rows={rows.map((row) => ({ label: row.label, value: at(row.multiplier, hover), color: row.color })).sort((a, b) => b.value - a.value)} />}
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

function Axes({ max }: { max: number }) {
  return (
    <g className="curveAxes">
      {[0, 0.25, 0.5, 0.75, 1].map((part) => (
        <g key={part}>
          <line x1={PLOT.left} x2={WIDTH - PLOT.right} y1={y(max * part, max)} y2={y(max * part, max)} />
          <text x={PLOT.left - 10} y={y(max * part, max) + 4} textAnchor="end">{formatStat(max * part)}</text>
        </g>
      ))}
      {TICK_LEVELS.map((level) => <text key={level} x={x(level)} y={HEIGHT - 12} textAnchor="middle">{level === 1 ? 'Level 1' : level}</text>)}
    </g>
  );
}

function Tooltip({ level, max, rows }: { level: number; max: number; rows: { label: string; value: number; color: string }[] }) {
  const width = 168, height = 26 + rows.length * 18;
  const left = x(level) + 12 + width > WIDTH - PLOT.right ? x(level) - 12 - width : x(level) + 12;
  return (
    <g className="curveTooltip" pointerEvents="none">
      <line x1={x(level)} x2={x(level)} y1={PLOT.top} y2={HEIGHT - PLOT.bottom} />
      {rows.map((row) => <circle key={row.label} cx={x(level)} cy={y(row.value, max)} r={4} fill={row.color} />)}
      <rect x={left} y={PLOT.top} width={width} height={height} rx={6} />
      <text className="muted" x={left + 10} y={PLOT.top + 17}>Level {level}</text>
      {rows.map((row, index) => (
        <g key={row.label} transform={`translate(${left + 10} ${PLOT.top + 35 + index * 18})`}>
          <line x1={0} x2={12} y1={-4} y2={-4} style={{ stroke: row.color, strokeWidth: 2 }} />
          <text x={18}>{formatStat(row.value)}</text>
          <text className="muted" x={62}>{row.label.length > 14 ? `${row.label.slice(0, 13)}…` : row.label}</text>
        </g>
      ))}
    </g>
  );
}

function Sparkline({ curve }: { curve: StatCurve | null }) {
  if (!curve) return null;
  const max = curveValue(curve, MAX_LEVEL) || 1;
  const points = LEVELS.map((level) => `${(level - 1) / (MAX_LEVEL - 1) * 44 + 1},${21 - curveValue(curve, level) / max * 20}`).join(' ');
  return <svg width={46} height={22} aria-hidden="true"><polyline points={points} fill="none" stroke="currentColor" strokeWidth={1.5} /></svg>;
}

function rangeText(curve: StatCurve | null) {
  return curve ? `${formatStat(curveValue(curve, 1))} → ${formatStat(curveValue(curve, MAX_LEVEL))}` : 'invalid';
}

function x(level: number) {
  return PLOT.left + (level - 1) / (MAX_LEVEL - 1) * (WIDTH - PLOT.left - PLOT.right);
}

function y(value: number, max: number) {
  return HEIGHT - PLOT.bottom - Math.min(value / max, 1) * (HEIGHT - PLOT.top - PLOT.bottom);
}

function levelAt(position: number) {
  const part = (position - PLOT.left) / (WIDTH - PLOT.left - PLOT.right);
  return Math.min(Math.max(Math.round(part * (MAX_LEVEL - 1)) + 1, 1), MAX_LEVEL);
}

function valueAt(position: number, max: number) {
  const part = (HEIGHT - PLOT.bottom - position) / (HEIGHT - PLOT.top - PLOT.bottom);
  return Math.min(Math.max(part, 0), 1) * max;
}

function linePath(value: (level: number) => number, max: number) {
  return LEVELS.map((level, index) => `${index ? 'L' : 'M'}${x(level).toFixed(1)} ${y(value(level), max).toFixed(1)}`).join(' ');
}

function niceMax(value: number) {
  if (!(value > 0) || !Number.isFinite(value)) return 1;
  const unit = 10 ** Math.floor(Math.log10(value));
  return [1, 1.2, 1.6, 2, 2.4, 3.2, 4, 5, 6, 8, 10].find((step) => step * unit >= value * 0.9999)! * unit;
}
