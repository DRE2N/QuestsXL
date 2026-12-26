import { useEffect, useMemo, useState } from 'react';
import { boxOf, gridOf, labelOf, regionAt, type MapRegion } from '../../model/mapUpdates';
import { MapStage } from './MapStage';

const GOLD = [220, 176, 79], EDGE = [21, 20, 19];

/** All regions of Factions, to choose some with a click. */
export function RegionMap({ regions, selected, focused, onToggle }: { regions: MapRegion[]; selected: string[]; focused?: string; onToggle: (id: string) => void }) {
  // The stage only shows it once it knows its size
  const [canvas, setCanvas] = useState<HTMLCanvasElement | null>(null);
  const [hovered, setHovered] = useState(-1);
  const grid = useMemo(() => gridOf(regions), [regions]);
  const labels = useMemo(() => regions.map(labelOf), [regions]);
  const all = useMemo(() => boxOf(regions), [regions]);
  const focus = useMemo(() => {
    const region = regions.find(({ id }) => id === focused);
    if (!region) return all;
    const { x, z, width, depth } = boxOf([region]), around = Math.max(width, depth);
    return { x: x - around, z: z - around, width: width + around * 2, depth: depth + around * 2 };
  }, [all, regions, focused]);

  useEffect(() => {
    const context = canvas?.getContext('2d');
    if (!context || !grid.width) return;
    const image = context.createImageData(grid.width, grid.depth), { cells, width } = grid;
    const chosen = new Set(selected);
    // Neighbours need to look different without shouting
    const colors = regions.map(({ id }, index) => chosen.has(id) ? GOLD : [58 + index * 37 % 22, 56 + index * 53 % 20, 52 + index * 29 % 18]);
    for (let at = 0; at < cells.length; at++) {
      const index = cells[at] - 1;
      if (index < 0) continue;
      const edge = cells[at + 1] !== cells[at] || cells[at + width] !== cells[at];
      const lit = index === hovered ? 1.35 : 1;
      const color = edge ? EDGE : colors[index];
      for (let channel = 0; channel < 3; channel++) image.data[at * 4 + channel] = Math.min(255, color[channel] * lit);
      image.data[at * 4 + 3] = 255;
    }
    context.putImageData(image, 0, 0);
  }, [canvas, grid, regions, selected, hovered]);

  const toggle = (point: { x: number; z: number }) => { const index = regionAt(grid, point.x, point.z); if (index >= 0) onToggle(regions[index].id); };
  return (
    <MapStage focus={focus} onPoint={toggle} onHover={(point) => setHovered(point ? regionAt(grid, point.x, point.z) : -1)}
      overlay={hovered >= 0 && <div className="mapOverlay mapDetail"><div><b>{regions[hovered].name}</b><span>{regions[hovered].chunks.toLocaleString('en')} chunks</span></div></div>}>
      {(place, scale) => <>
        <canvas ref={setCanvas} width={grid.width} height={grid.depth} className="mapPicture" style={place(all)} />
        {regions.map((region, index) => labels[index].width * scale > region.name.length * 7.5 + 10
          && <span key={region.id} className={`regionName ${selected.includes(region.id) ? 'selected' : ''}`} style={{ ...place({ x: labels[index].x, z: labels[index].z, width: 0, depth: 0 }), width: undefined, height: undefined }}>{region.name}</span>)}
      </>}
    </MapStage>
  );
}
