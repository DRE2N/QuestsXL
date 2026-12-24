import { useEffect, useMemo, useState } from 'react';
import { ActionIcon, Button, Checkbox, NumberInput, Select, Tooltip } from '@mantine/core';
import { IconCopy, IconEye, IconFocusCentered, IconRefresh, IconRun, IconTargetArrow, IconX } from '@tabler/icons-react';
import { api } from '../../api/client';
import type { QxlDocument, Selection } from '../../api/types';
import type { Names } from '../../model/describe';
import { collectPlaces, movePlace, placeAreas, selectionOf, type Place } from '../../model/places';
import { JOIN_FIRST, useInGame } from '../ingame/InGame';
import type { MutateDoc } from '../qxl/graph/GraphContext';
import { WorldMap, type MapMarker, type MapPoint } from './WorldMap';
import './map.css';

type Dot = { name: string; kind: 'you' | 'player' | 'mob'; x: number; y: number; z: number };

const groundAt = (world: string, { x, z }: MapPoint, top?: number) =>
  api<{ y: number }>(`/api/world/ground?world=${encodeURIComponent(world)}&x=${x}&z=${z}${top == null ? '' : `&top=${top}`}`).then(({ y }) => y, () => null);

/** All places of an event or quest on the map. */
export function MapView({ doc, eventId, names, selection, disabled, onSelect, onMutate }: {
  doc: QxlDocument; eventId?: string; names: Names; selection: Selection; disabled: boolean; onSelect: (selection: Selection) => void; onMutate: MutateDoc;
}) {
  const game = useInGame();
  const { places, lost } = useMemo(() => collectPlaces(doc, names, game.named), [doc, names, game.named]);
  const [stage, setStage] = useState<string | null>(null);
  const [cut, setCut] = useState<number>();
  const [version, setVersion] = useState(0);
  const [live, setLive] = useState(true);
  const [dots, setDots] = useState<Dot[]>([]);
  const [point, setPoint] = useState<MapPoint & { y: number | null }>();
  const [picked, setPicked] = useState<string>();
  const [visit, setVisit] = useState(0);

  const starts = places.filter((place) => place.kind === 'start');
  const start = starts.length === 1 ? starts[0] : undefined;
  const [areaIndex, setArea] = useState(0);
  // The range of an event is one area, even if something in it is far away from the rest.
  const areas = useMemo(() => {
    const groups = placeAreas(places);
    return start ? groups.sort((left, right) => Number(right.includes(start)) - Number(left.includes(start))) : groups;
  }, [places, start]);
  const here = areas[Math.min(areaIndex, areas.length - 1)] ?? [];
  const world = here[0]?.world ?? 'Erethon';
  const located = here.length > 0;
  const focus = useMemo(() => {
    if (start && here.includes(start)) return { x: start.x, z: start.z, radius: start.radius ?? 32 };
    const xs = here.map((place) => place.x), zs = here.map((place) => place.z);
    const [left, right, top, bottom] = [Math.min(...xs), Math.max(...xs), Math.min(...zs), Math.max(...zs)];
    return { x: (left + right) / 2, z: (top + bottom) / 2, radius: Math.max(24, (right - left) / 2, (bottom - top) / 2) };
    // Moving a place must not move the map.
  }, [located, visit, areaIndex]);
  const shown = here.filter((place) => place.kind === 'start' || stage == null || place.stage === stage);
  const selected = here.find((place) => place.key === picked) ?? here.find((place) => selection.kind === 'entry' ? place.entryId === selection.id : selection.kind === 'interaction' && place.interactionId === selection.id);

  useEffect(() => {
    if (!live || !located || !game.canTeleport) { setDots([]); return; }
    const query = new URLSearchParams({ world, x: String(Math.round(focus.x)), z: String(Math.round(focus.z)), radius: String(Math.round(Math.max(128, focus.radius * 2))), ...(eventId ? { event: eventId } : {}) });
    let gone = false;
    const refresh = () => { if (document.visibilityState === 'visible') void api<Dot[]>(`/api/world/dots?${query}`).then((next) => { if (!gone) setDots(next); }).catch(() => undefined); };
    refresh();
    const timer = window.setInterval(refresh, 2000);
    return () => { gone = true; window.clearInterval(timer); };
  }, [live, located, world, focus, eventId, game.canTeleport]);

  const select = (place: Place) => {
    setPicked(place.key);
    setPoint(undefined);
    onSelect(selectionOf(place));
  };
  /** Keeps a place on the ground if it was there. Others, such as places on a roof, keep their height. */
  const move = async (place: Place, to: MapPoint) => {
    const [before, after] = await Promise.all([groundAt(world, { x: Math.floor(place.x), z: Math.floor(place.z) }, cut), groundAt(world, to, cut)]);
    const y = before != null && after != null && Math.abs(place.y - before) <= 2 ? place.y - before + after : place.y;
    onMutate((draft) => movePlace(draft, place, { ...to, y }));
  };
  const choosePoint = (at: MapPoint) => {
    setPoint({ ...at, y: null });
    void groundAt(world, at, cut).then((y) => setPoint((current) => current && current.x === at.x && current.z === at.z ? { ...current, y } : current));
  };

  if (!located) return <div className="mapEmpty"><b>Nothing here has a location yet.</b><p>Set the location of a step with coordinates, a named location, or your position in game.</p></div>;

  const markers: MapMarker[] = [
    ...shown.map((place) => ({
      key: place.key, x: place.x, z: place.z, label: place.label, radius: place.radius, movable: !disabled,
      className: `${place.kind} ${selected?.key === place.key ? 'selected' : ''}`
    })),
    ...dots.map((dot, index) => ({ key: `dot ${dot.kind} ${dot.name} ${index}`, x: dot.x - .5, z: dot.z - .5, label: dot.kind === 'you' ? 'You' : dot.name, className: `dot ${dot.kind}` })),
    ...(point ? [{ key: 'point', x: point.x, z: point.z, label: `${point.x}, ${point.z}`, className: 'point' }] : [])
  ];

  return (
    <div className="mapView">
      <div className="mapTools">
        {doc.stages.length > 1 && <Select size="xs" w={150} aria-label="Stage" placeholder="All stages" clearable value={stage} onChange={setStage} data={doc.stages.map(({ id }) => ({ value: id, label: `Stage ${id}` }))} />}
        {areas.length > 1 && <Select size="xs" w={210} aria-label="Area" allowDeselect={false} value={String(Math.min(areaIndex, areas.length - 1))} onChange={(next) => { setArea(Number(next)); setPoint(undefined); }}
          data={areas.map((area, index) => ({ value: String(index), label: `${area.length} ${area.length === 1 ? 'place' : 'places'} near ${Math.round(area[0].x)}, ${Math.round(area[0].z)}` }))} />}
        <Checkbox size="xs" label="Look below" checked={cut != null} onChange={(event) => setCut(event.currentTarget.checked ? Math.round(selected?.y ?? start?.y ?? here[0].y) + 3 : undefined)} />
        {cut != null && <NumberInput size="xs" w={90} aria-label="Hide everything above this height" value={cut} onChange={(next) => typeof next === 'number' && setCut(next)} />}
        {game.canTeleport && <Checkbox size="xs" label="Players and mobs" checked={live} onChange={(event) => setLive(event.currentTarget.checked)} />}
        <span className="mapSpace" />
        <Tooltip label={game.online ? 'Marks these places in game for a minute' : JOIN_FIRST}><Button size="xs" variant="light" leftSection={<IconEye size={15} />} data-disabled={!game.online || undefined} onClick={() => game.online && void game.show(shown.slice(0, 60))}>Show in game</Button></Tooltip>
        <Tooltip label="Draw the map again"><ActionIcon variant="subtle" aria-label="Draw the map again" onClick={() => setVersion(Date.now())}><IconRefresh size={17} /></ActionIcon></Tooltip>
        <Tooltip label="Back to the start"><ActionIcon variant="subtle" aria-label="Back to the start" onClick={() => setVisit((count) => count + 1)}><IconFocusCentered size={17} /></ActionIcon></Tooltip>
      </div>
      <WorldMap world={world} focus={focus} top={cut} version={version} markers={markers} onPoint={choosePoint}
        onMarker={(key) => { const place = places.find((each) => each.key === key); if (place) select(place); }}
        onMove={(key, to) => { const place = places.find((each) => each.key === key); if (place) void move(place, to); }}>
        {(point || selected) && <div className="mapOverlay mapDetail">
          <div>
            <b>{point ? 'This block' : selected!.label}</b>
            <span>{point ? `${point.x}, ${point.y ?? '…'}, ${point.z}` : `${selected!.x}, ${selected!.y}, ${selected!.z}${selected!.ref ? ` · from ${selected!.ref}` : ''}`}</span>
          </div>
          {point && selected && !disabled && <Button size="compact-sm" variant="light" leftSection={<IconTargetArrow size={15} />} onClick={() => { void move(selected, point); setPoint(undefined); }}>Move “{shorten(selected.label)}” here</Button>}
          {game.canTeleport && <Tooltip label={game.online ? 'Teleport me there' : JOIN_FIRST}><ActionIcon variant="subtle" aria-label="Teleport me there" data-disabled={!game.online || undefined}
            onClick={() => { if (!game.online) return; if (!point) void game.teleport(selected!); else if (point.y != null) void game.teleport({ world, x: point.x, y: point.y, z: point.z }); }}><IconRun size={17} /></ActionIcon></Tooltip>}
          <Tooltip label="Copy the coordinates"><ActionIcon variant="subtle" aria-label="Copy the coordinates" onClick={() => { const at = point ?? selected!; void navigator.clipboard?.writeText(`${at.x} ${at.y ?? ''} ${at.z}`); }}><IconCopy size={17} /></ActionIcon></Tooltip>
          <ActionIcon variant="subtle" color="gray" aria-label="Close" onClick={() => { if (point) setPoint(undefined); else { setPicked(undefined); onSelect({ kind: 'root' }); } }}><IconX size={17} /></ActionIcon>
        </div>}
      </WorldMap>
      {lost.length > 0 && <p className="mapNote">Not on the map, because the named location does not exist: {lost.map((place) => <button key={place.key} type="button" onClick={() => onSelect(selectionOf(place))}>{place.ref}</button>)}</p>}
    </div>
  );
}

const shorten = (text: string) => text.length > 28 ? `${text.slice(0, 27)}…` : text;
