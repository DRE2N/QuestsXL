import { useState } from 'react';
import type { KeyboardEvent, PointerEvent } from 'react';
import { MAX_LEVEL, formatStat } from '../../lib/statCurve';

export const WIDTH = 720, HEIGHT = 320;
const PLOT = { left: 48, right: 24, top: 20, bottom: 36 };
export const TICK_LEVELS = [1, 5, 10, 15, 20];
const LEVELS = Array.from({ length: MAX_LEVEL }, (_, index) => index + 1);
/** Fixed order, checked for colour blindness on the chart background. Further series are grey. */
export const SERIES_COLORS = ['#338ced', '#e76624', '#00a888', '#d28e05', '#e24d8b'];

export type Range = { min?: number; max: number };
export type Handle<Curve> = { id: 'start' | 'shape' | 'end'; level: number; label: string; apply: (curve: Curve, value: number) => Curve; locked?: (curve: Curve) => boolean };

/** A value by level that is shaped by dragging its points. */
export function LevelChart<Curve>({ name, curve, handles, valueOf, range, steps, disabled, onChange }: {
  name: string; curve: Curve; handles: Array<Handle<Curve>>; valueOf: (curve: Curve, level: number) => number; range: Range; steps?: boolean; disabled: boolean; onChange: (curve: Curve) => void;
}) {
  const [drag, setDrag] = useState<{ handle: string; curve: Curve; range: Range } | null>(null);
  const [hover, setHover] = useState<number | null>(null);
  const shown = drag?.curve ?? curve;
  // The scale stays put during a drag, so the handle keeps following the pointer.
  const shownRange = drag?.range ?? range;

  const move = (event: PointerEvent<SVGElement>) => {
    const svg = event.currentTarget instanceof SVGSVGElement ? event.currentTarget : event.currentTarget.ownerSVGElement!;
    const box = svg.getBoundingClientRect();
    if (!drag) {
      setHover(levelAt((event.clientX - box.left) / box.width * WIDTH));
      return;
    }
    const value = valueAt((event.clientY - box.top) / box.height * HEIGHT, shownRange);
    // Always bend the curve from before the drag, so rounding does not add up.
    setDrag({ ...drag, curve: handles.find((handle) => handle.id === drag.handle)!.apply(curve, value) });
  };
  const finish = () => {
    if (drag && JSON.stringify(drag.curve) !== JSON.stringify(curve)) onChange(drag.curve);
    setDrag(null);
  };
  const nudge = (event: KeyboardEvent, handle: Handle<Curve>) => {
    const direction = event.key === 'ArrowUp' ? 1 : event.key === 'ArrowDown' ? -1 : 0;
    if (!direction || disabled) return;
    event.preventDefault();
    onChange(handle.apply(curve, valueOf(curve, handle.level) + direction * (range.max - (range.min ?? 0)) * (event.shiftKey ? 0.05 : 0.01)));
  };

  return (
    <svg className="curveChart" viewBox={`0 0 ${WIDTH} ${HEIGHT}`} role="group" aria-label={`${name} by level`}
      onPointerMove={move} onPointerUp={finish} onPointerCancel={() => setDrag(null)} onPointerLeave={() => setHover(null)}>
      <Axes {...shownRange} />
      {drag && <path className="curveBefore" d={linePath((level) => valueOf(curve, level), shownRange, steps)} />}
      <path className="curveLine" stroke={SERIES_COLORS[0]} d={linePath((level) => valueOf(shown, level), shownRange, steps)} />
      {hover !== null && !drag && <Tooltip level={hover} range={shownRange} rows={[{ label: name, value: valueOf(shown, hover), color: SERIES_COLORS[0] }]} />}
      {handles.map((handle) => {
        const locked = disabled || Boolean(handle.locked?.(shown));
        const value = valueOf(shown, handle.level);
        const cx = x(handle.level), cy = y(value, shownRange);
        const active = drag?.handle === handle.id;
        return (
          <g key={handle.id} className={`curveHandle${locked ? ' locked' : ''}${active ? ' active' : ''}`} role="slider" tabIndex={locked ? -1 : 0}
            aria-label={`${name}, ${handle.label}`} aria-orientation="vertical" aria-valuemin={shownRange.min ?? 0} aria-valuemax={shownRange.max} aria-valuenow={Number(formatStat(value))} aria-disabled={locked}
            onKeyDown={(event) => { if (!locked) nudge(event, handle); }}
            onPointerDown={(event) => {
              if (locked) return;
              event.preventDefault();
              event.currentTarget.focus();
              event.currentTarget.ownerSVGElement!.setPointerCapture(event.pointerId);
              setHover(null);
              setDrag({ handle: handle.id, curve, range });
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

export function Axes({ max, min = 0 }: Range) {
  return (
    <g className="curveAxes">
      {[0, 0.25, 0.5, 0.75, 1].map((part) => (
        <g key={part}>
          <line x1={PLOT.left} x2={WIDTH - PLOT.right} y1={y(min + (max - min) * part, { min, max })} y2={y(min + (max - min) * part, { min, max })} />
          <text x={PLOT.left - 10} y={y(min + (max - min) * part, { min, max }) + 4} textAnchor="end">{formatStat(min + (max - min) * part)}</text>
        </g>
      ))}
      {TICK_LEVELS.map((level) => <text key={level} x={x(level)} y={HEIGHT - 12} textAnchor="middle">{level === 1 ? 'Level 1' : level}</text>)}
    </g>
  );
}

export function Tooltip({ level, range, rows }: { level: number; range: Range; rows: { label: string; value: number; color: string }[] }) {
  const width = 168, height = 26 + rows.length * 18;
  const left = x(level) + 12 + width > WIDTH - PLOT.right ? x(level) - 12 - width : x(level) + 12;
  return (
    <g className="curveTooltip" pointerEvents="none">
      <line x1={x(level)} x2={x(level)} y1={PLOT.top} y2={HEIGHT - PLOT.bottom} />
      {rows.map((row) => <circle key={row.label} cx={x(level)} cy={y(row.value, range)} r={4} fill={row.color} />)}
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

export function Sparkline({ value }: { value: (level: number) => number }) {
  const values = LEVELS.map(value);
  const min = Math.min(0, ...values), max = Math.max(0, ...values);
  const points = values.map((entry, index) => `${index / (MAX_LEVEL - 1) * 44 + 1},${21 - (entry - min) / (max - min || 1) * 20}`).join(' ');
  return <svg width={46} height={22} aria-hidden="true"><polyline points={points} fill="none" stroke="currentColor" strokeWidth={1.5} /></svg>;
}

function x(level: number) {
  return PLOT.left + (level - 1) / (MAX_LEVEL - 1) * (WIDTH - PLOT.left - PLOT.right);
}

function y(value: number, { min = 0, max }: Range) {
  return HEIGHT - PLOT.bottom - Math.min(Math.max((value - min) / (max - min), 0), 1) * (HEIGHT - PLOT.top - PLOT.bottom);
}

export function levelAt(position: number) {
  const part = (position - PLOT.left) / (WIDTH - PLOT.left - PLOT.right);
  return Math.min(Math.max(Math.round(part * (MAX_LEVEL - 1)) + 1, 1), MAX_LEVEL);
}

function valueAt(position: number, { min = 0, max }: Range) {
  const part = (HEIGHT - PLOT.bottom - position) / (HEIGHT - PLOT.top - PLOT.bottom);
  return min + Math.min(Math.max(part, 0), 1) * (max - min);
}

/** `steps` draws a stair instead of a line between the levels. */
export function linePath(value: (level: number) => number, range: Range, steps = false) {
  return LEVELS.map((level, index) => {
    const at = y(value(level), range).toFixed(1);
    return index && steps ? `H${x(level).toFixed(1)} V${at}` : `${index ? 'L' : 'M'}${x(level).toFixed(1)} ${at}`;
  }).join(' ');
}

export function niceMax(value: number) {
  if (!(value > 0) || !Number.isFinite(value)) return 1;
  const unit = 10 ** Math.floor(Math.log10(value));
  return [1, 1.2, 1.6, 2, 2.4, 3.2, 4, 5, 6, 8, 10].find((step) => step * unit >= value * 0.9999)! * unit;
}
