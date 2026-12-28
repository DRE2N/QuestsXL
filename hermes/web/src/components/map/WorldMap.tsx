import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState, type PointerEvent as ReactPointerEvent, type ReactNode } from 'react';

const TILE = 64;
const MIN_SCALE = 1;
const MAX_SCALE = 40;

export type MapPoint = { x: number; z: number };
export type MapMarker = MapPoint & { key: string; label: string; className: string; content?: ReactNode; radius?: number; movable?: boolean };
/** Connects points. One that belongs to a marker follows it while it is dragged. */
export type MapLine = { points: Array<MapPoint & { key?: string }>; className: string };
type View = MapPoint & { scale: number };
type Drag = { startX: number; startY: number; view: View; marker?: MapMarker; moved: boolean };

/** The world from above with a pixel for each block. Drag to move, scroll to zoom. */
export function WorldMap({ world, focus, top, version, markers, lines = [], onMarker, onMove, onPoint, children }: {
  world: string;
  /** What to show at first. A new object moves the map there. */
  focus: MapPoint & { radius: number };
  /** Draws nothing above this height. */
  top?: number;
  version: number;
  markers: MapMarker[];
  lines?: MapLine[];
  onMarker: (key: string) => void;
  onMove: (key: string, to: MapPoint) => void;
  onPoint: (point: MapPoint) => void;
  children?: ReactNode;
}) {
  const box = useRef<HTMLDivElement>(null);
  const [size, setSize] = useState({ width: 0, height: 0 });
  const [view, setView] = useState<View>();
  const [hover, setHover] = useState<MapPoint>();
  const [moving, setMoving] = useState<{ key: string } & MapPoint>();
  const drag = useRef<Drag | null>(null);

  useLayoutEffect(() => {
    const element = box.current!;
    const measure = () => setSize({ width: element.clientWidth, height: element.clientHeight });
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(element);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    if (!size.width) return;
    const scale = Math.min(size.width, size.height) / (focus.radius * 2.3);
    setView({ x: focus.x + .5, z: focus.z + .5, scale: Math.min(MAX_SCALE, Math.max(MIN_SCALE, scale)) });
  }, [focus, size.width > 0]);

  const zoom = useCallback((factor: number, clientX?: number, clientY?: number) => setView((current) => {
    if (!current) return current;
    const bounds = box.current!.getBoundingClientRect();
    const dx = clientX == null ? 0 : clientX - bounds.left - bounds.width / 2;
    const dy = clientY == null ? 0 : clientY - bounds.top - bounds.height / 2;
    const scale = Math.min(MAX_SCALE, Math.max(MIN_SCALE, current.scale * factor));
    return { scale, x: current.x + dx / current.scale - dx / scale, z: current.z + dy / current.scale - dy / scale };
  }), []);

  useEffect(() => {
    const element = box.current!;
    // React listens passively, which would scroll the page as well.
    const wheel = (event: WheelEvent) => { event.preventDefault(); zoom(Math.exp(-event.deltaY * .0015), event.clientX, event.clientY); };
    element.addEventListener('wheel', wheel, { passive: false });
    return () => element.removeEventListener('wheel', wheel);
  }, [zoom]);

  const blockAt = (clientX: number, clientY: number): MapPoint => {
    const bounds = box.current!.getBoundingClientRect();
    return { x: Math.floor(view!.x + (clientX - bounds.left - bounds.width / 2) / view!.scale), z: Math.floor(view!.z + (clientY - bounds.top - bounds.height / 2) / view!.scale) };
  };
  const screen = ({ x, z }: MapPoint) => ({ left: (x - view!.x) * view!.scale + size.width / 2, top: (z - view!.z) * view!.scale + size.height / 2 });

  const down = (event: ReactPointerEvent) => {
    if (event.button !== 0 || !view) return;
    const key = (event.target as HTMLElement).closest<HTMLElement>('[data-marker]')?.dataset.marker;
    if (!key && (event.target as HTMLElement).closest('.mapOverlay')) return;
    drag.current = { startX: event.clientX, startY: event.clientY, view, marker: markers.find((marker) => marker.key === key), moved: false };
    box.current!.setPointerCapture(event.pointerId);
  };
  const move = (event: ReactPointerEvent) => {
    if (!view) return;
    const active = drag.current;
    if (!active) return setHover(blockAt(event.clientX, event.clientY));
    const dx = event.clientX - active.startX, dy = event.clientY - active.startY;
    if (!active.moved && Math.hypot(dx, dy) < 4) return;
    active.moved = true;
    if (active.marker?.movable) setMoving({ key: active.marker.key, ...blockAt(event.clientX, event.clientY) });
    else setView({ ...active.view, x: active.view.x - dx / active.view.scale, z: active.view.z - dy / active.view.scale });
  };
  const up = (event: ReactPointerEvent) => {
    const active = drag.current;
    drag.current = null;
    setMoving(undefined);
    if (!active || event.type === 'pointercancel') return;
    if (active.moved) {
      if (active.marker?.movable) onMove(active.marker.key, blockAt(event.clientX, event.clientY));
    } else if (active.marker) onMarker(active.marker.key);
    else onPoint(blockAt(event.clientX, event.clientY));
  };

  const tiles = useMemo(() => {
    if (!view || !size.width) return [];
    const list: Array<{ x: number; z: number }> = [];
    const halfWidth = size.width / 2 / view.scale, halfHeight = size.height / 2 / view.scale;
    for (let z = Math.floor((view.z - halfHeight) / TILE); z <= Math.floor((view.z + halfHeight) / TILE); z++) {
      for (let x = Math.floor((view.x - halfWidth) / TILE); x <= Math.floor((view.x + halfWidth) / TILE); x++) list.push({ x, z });
    }
    // The server draws one at a time, so it starts with what is in the middle.
    const distance = (tile: MapPoint) => Math.hypot((tile.x + .5) * TILE - view.x, (tile.z + .5) * TILE - view.z);
    return list.sort((left, right) => distance(left) - distance(right));
  }, [view, size]);
  const query = `world=${encodeURIComponent(world)}${top == null ? '' : `&top=${top}`}${version ? `&fresh=${version}` : ''}`;

  return (
    <div ref={box} className={`worldMap ${moving ? 'moving' : ''}`} onPointerDown={down} onPointerMove={move} onPointerUp={up} onPointerCancel={up} onPointerLeave={() => setHover(undefined)}>
      {view && tiles.map((tile) => {
        // Whole pixels, or thin lines show between the tiles.
        const from = screen({ x: tile.x * TILE, z: tile.z * TILE }), to = screen({ x: (tile.x + 1) * TILE, z: (tile.z + 1) * TILE });
        const left = Math.round(from.left), start = Math.round(from.top);
        return <Tile key={`${tile.x} ${tile.z} ${query}`} src={`/api/world/tile?${query}&x=${tile.x}&z=${tile.z}`} left={left} top={start} width={Math.round(to.left) - left} height={Math.round(to.top) - start} />;
      })}
      {view && lines.length > 0 && <svg className="mapLines" width={size.width} height={size.height} aria-hidden>
        {lines.map((line, index) => <polyline key={index} className={line.className} points={line.points.map((point) => {
          const at = screen(point.key && moving?.key === point.key ? { x: moving.x + .5, z: moving.z + .5 } : { x: point.x + .5, z: point.z + .5 });
          return `${at.left},${at.top}`;
        }).join(' ')} />)}
      </svg>}
      {view && markers.map((marker) => {
        const at = moving?.key === marker.key ? moving : marker;
        const position = screen({ x: at.x + .5, z: at.z + .5 });
        const diameter = (marker.radius ?? 0) * 2 * view.scale;
        return <div key={marker.key}>
          {diameter > 0 && <span className={`mapRange ${marker.className}`} style={{ ...position, width: diameter, height: diameter }} />}
          <button type="button" data-marker={marker.key} className={`mapMarker ${marker.className} ${marker.movable ? 'movable' : ''}`} style={position} aria-label={marker.label}
            onKeyDown={(event) => { if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); onMarker(marker.key); } }}>
            {marker.content}<span className="mapLabel">{marker.label}</span>
          </button>
        </div>;
      })}
      <div className="mapOverlay mapZoom">
        <button type="button" aria-label="Zoom in" onClick={() => zoom(1.5)}>+</button>
        <button type="button" aria-label="Zoom out" onClick={() => zoom(1 / 1.5)}>−</button>
      </div>
      {(moving ?? hover) && <span className="mapPosition">{(moving ?? hover)!.x}, {(moving ?? hover)!.z}</span>}
      {children}
    </div>
  );
}

function Tile({ src, ...position }: { src: string; left: number; top: number; width: number; height: number }) {
  const [loaded, setLoaded] = useState(false);
  return <img src={src} alt="" draggable={false} className={loaded ? 'loaded' : ''} style={position} onLoad={() => setLoaded(true)} />;
}
