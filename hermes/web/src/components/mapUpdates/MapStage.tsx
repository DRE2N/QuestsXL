import { useCallback, useEffect, useLayoutEffect, useRef, useState, type CSSProperties, type PointerEvent as ReactPointerEvent, type ReactNode } from 'react';
import type { Box } from '../../model/mapUpdates';

type Point = { x: number; z: number };
type View = Point & { scale: number };
const MAX_SCALE = 24;

/** A plane in blocks to move and zoom, for pictures of the world that are ready made. */
export function MapStage({ focus, drawing, onPoint, onHover, onArea, children, overlay }: {
  /** What to show. A new object moves the plane there. */
  focus: Box;
  /** Dragging draws an area and doesn't move the plane. */
  drawing?: 'keep' | 'take';
  onPoint?: (point: Point) => void;
  onHover?: (point: Point | undefined) => void;
  onArea?: (from: Point, to: Point) => void;
  children: (place: (box: Box) => CSSProperties, scale: number) => ReactNode;
  overlay?: ReactNode;
}) {
  const box = useRef<HTMLDivElement>(null);
  const [size, setSize] = useState({ width: 0, height: 0 });
  const [view, setView] = useState<View>();
  const [hover, setHover] = useState<Point>();
  const [area, setArea] = useState<{ from: Point; to: Point }>();
  const drag = useRef<{ x: number; y: number; view: View; moved: boolean; from?: Point } | null>(null);
  const least = useRef(.01);

  useLayoutEffect(() => {
    const element = box.current!;
    const measure = () => setSize({ width: element.clientWidth, height: element.clientHeight });
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(element);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    if (!size.width || !focus.width) return;
    const scale = Math.min(MAX_SCALE, size.width / focus.width * .92, size.height / focus.depth * .92);
    least.current = Math.min(least.current === .01 ? Infinity : least.current, scale / 2);
    setView({ x: focus.x + focus.width / 2, z: focus.z + focus.depth / 2, scale });
  }, [focus, size.width > 0]);

  const zoom = useCallback((factor: number, clientX?: number, clientY?: number) => setView((current) => {
    if (!current) return current;
    const bounds = box.current!.getBoundingClientRect();
    const dx = clientX == null ? 0 : clientX - bounds.left - bounds.width / 2, dy = clientY == null ? 0 : clientY - bounds.top - bounds.height / 2;
    const scale = Math.min(MAX_SCALE, Math.max(least.current, current.scale * factor));
    return { scale, x: current.x + dx / current.scale - dx / scale, z: current.z + dy / current.scale - dy / scale };
  }), []);

  useEffect(() => {
    const element = box.current!;
    // React listens passively, which would scroll the page as well.
    const wheel = (event: WheelEvent) => { event.preventDefault(); zoom(Math.exp(-event.deltaY * .0015), event.clientX, event.clientY); };
    element.addEventListener('wheel', wheel, { passive: false });
    return () => element.removeEventListener('wheel', wheel);
  }, [zoom]);

  const at = (event: ReactPointerEvent): Point => {
    const bounds = box.current!.getBoundingClientRect();
    return { x: Math.floor(view!.x + (event.clientX - bounds.left - bounds.width / 2) / view!.scale), z: Math.floor(view!.z + (event.clientY - bounds.top - bounds.height / 2) / view!.scale) };
  };
  const place = (target: Box): CSSProperties => ({
    left: (target.x - view!.x) * view!.scale + size.width / 2, top: (target.z - view!.z) * view!.scale + size.height / 2,
    width: target.width * view!.scale, height: target.depth * view!.scale
  });

  const down = (event: ReactPointerEvent) => {
    if (event.button !== 0 || !view || (event.target as HTMLElement).closest('.mapOverlay, button')) return;
    drag.current = { x: event.clientX, y: event.clientY, view, moved: false, from: drawing ? at(event) : undefined };
    box.current!.setPointerCapture(event.pointerId);
  };
  const move = (event: ReactPointerEvent) => {
    if (!view) return;
    const active = drag.current;
    if (!active) { const point = at(event); setHover(point); onHover?.(point); return; }
    const dx = event.clientX - active.x, dy = event.clientY - active.y;
    if (!active.moved && Math.hypot(dx, dy) < 4) return;
    active.moved = true;
    if (active.from) setArea({ from: active.from, to: at(event) });
    else setView({ ...active.view, x: active.view.x - dx / active.view.scale, z: active.view.z - dy / active.view.scale });
  };
  const up = (event: ReactPointerEvent) => {
    const active = drag.current;
    drag.current = null;
    setArea(undefined);
    if (!active || event.type === 'pointercancel') return;
    if (!active.moved) onPoint?.(at(event));
    else if (active.from) onArea?.(active.from, at(event));
  };

  return (
    <div ref={box} className={`worldMap mapStage ${drawing ? 'drawing' : ''}`} onPointerDown={down} onPointerMove={move} onPointerUp={up} onPointerCancel={up} onPointerLeave={() => { setHover(undefined); onHover?.(undefined); }}>
      {view && children(place, view.scale)}
      {view && area && <span className={`mapZone ${drawing}`} style={place(boxBetween(area.from, area.to))} />}
      <div className="mapOverlay mapZoom">
        <button type="button" aria-label="Zoom in" onClick={() => zoom(1.5)}>+</button>
        <button type="button" aria-label="Zoom out" onClick={() => zoom(1 / 1.5)}>−</button>
      </div>
      {hover && <span className="mapPosition">{hover.x}, {hover.z}</span>}
      {overlay}
    </div>
  );
}

export const boxBetween = (from: Point, to: Point): Box => ({
  x: Math.min(from.x, to.x), z: Math.min(from.z, to.z), width: Math.abs(from.x - to.x) + 1, depth: Math.abs(from.z - to.z) + 1
});
