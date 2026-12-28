import { useEffect, useMemo, useState } from 'react';
import { ActionIcon, Button, Select, Text } from '@mantine/core';
import { IconChevronLeft, IconChevronRight, IconCurrentLocation, IconRoute } from '@tabler/icons-react';
import { api } from '../../api/client';
import type { Spot } from '../../model/authoring';
import { ROUTE_PARTS, type Route, type RoutePart } from '../../model/patterns';
import { ask, errorText } from '../authoring/draft';
import { JOIN_FIRST, useInGame } from '../ingame/InGame';
import { WorldMap, type MapLine, type MapMarker, type MapPoint } from '../map/WorldMap';
import '../map/map.css';

type Point = { x: number; y: number; z: number };
type Suggestion = Record<RoutePart, Point> & { climb: number };
type Blocked = { from: string; to: string; reason: string; at: Point };
const WORLD = 'Erethon';

/** A road that is chosen on the map. The server looks for good places along it, and every part can be dragged. */
export function RouteField({ value, disabled, onChange }: { value: Route | undefined; disabled: boolean; onChange: (route: Route | undefined) => void }) {
  const game = useInGame();
  const [focus, setFocus] = useState<MapPoint & { radius: number }>(() => value?.center ? { x: value.center.x, z: value.center.z, radius: 40 } : { x: 0, z: 0, radius: 200 });
  const [point, setPoint] = useState<MapPoint>();
  const [suggestions, setSuggestions] = useState<Suggestion[]>();
  const [shown, setShown] = useState(0);
  const [blocked, setBlocked] = useState<Blocked[]>([]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const world = value?.center?.world ?? WORLD;
  const suggestion = suggestions?.[shown];
  const route: Partial<Record<RoutePart, Point>> | undefined = suggestion ?? value;
  const named = useMemo(() => [...game.named.values()].filter((location) => location.world === world).map(({ id }) => id).sort(), [game.named, world]);

  const question = value && ROUTE_PARTS.some(({ id }) => value[id]) && !suggestion ? JSON.stringify({ world, route: value }) : '';
  useEffect(() => {
    setBlocked([]);
    if (!question || !value?.center) return;
    const controller = new AbortController();
    const timer = window.setTimeout(() => void ask<Blocked[]>('route-check', JSON.parse(question), controller.signal).then(setBlocked, (failure) => { if (!controller.signal.aborted) setError(errorText(failure)); }), 500);
    return () => { window.clearTimeout(timer); controller.abort(); };
  }, [question]);

  const suggest = async (at: MapPoint) => {
    setPoint(at);
    setSuggestions(undefined);
    setError('');
    setBusy(true);
    try {
      const found = await ask<Suggestion[]>('routes', { world, x: at.x, z: at.z });
      setSuggestions(found);
      setShown(0);
      if (found.length === 0) setError('No road fits here. The ground is too steep or something is in the way. Try a spot further along.');
    } catch (failure) {
      setError(errorText(failure));
    } finally {
      setBusy(false);
    }
  };
  const take = () => {
    if (!suggestion) return;
    onChange(Object.fromEntries(ROUTE_PARTS.map(({ id }) => [id, { world, ...suggestion[id] }])) as Route);
    setSuggestions(undefined);
    setPoint(undefined);
  };
  const move = async (key: string, to: MapPoint) => {
    const part = key as RoutePart, before = value?.[part];
    if (!before) return;
    setError('');
    const ground = await api<{ y: number }>(`/api/world/ground?world=${encodeURIComponent(world)}&x=${to.x}&z=${to.z}`).then(({ y }) => y, () => before.y);
    onChange({ ...value, [part]: { world, x: to.x, y: ground, z: to.z } satisfies Spot });
  };
  const go = (at: MapPoint) => setFocus({ x: at.x, z: at.z, radius: 60 });

  const place = (part: RoutePart) => route?.[part] && { key: part, x: route[part]!.x, z: route[part]!.z };
  const markers: MapMarker[] = [
    ...ROUTE_PARTS.flatMap(({ id, label }) => { const at = place(id); return at ? [{ ...at, label, className: `${id === 'camp' ? 'mob' : id === 'end' ? 'objective' : id === 'center' ? 'start' : 'action'} named`, movable: !disabled && !suggestion }] : []; }),
    ...blocked.map(({ at, reason }, index) => ({ key: `blocked ${index}`, x: at.x, z: at.z, label: reason, className: 'blocked named' })),
    ...(point && !suggestion ? [{ key: 'point', x: point.x, z: point.z, label: '', className: 'point' }] : [])
  ];
  const points = (...parts: RoutePart[]) => parts.flatMap((part) => place(part) ?? []);
  const lines: MapLine[] = route ? [{ className: blocked.length > 0 ? 'blocked' : '', points: points('near', 'center', 'far') }, { className: 'way', points: points('near', 'center', 'far', 'end') }, { className: 'faint', points: points('camp', 'center') }] : [];
  return (
    <div className="patternForm">
      <div className="authoringTools">
        <Select size="xs" w={230} searchable aria-label="Go to a place" placeholder="Go to a place" data={named} value={null} limit={100} onChange={(id) => { const at = id ? game.named.get(id.toLowerCase()) : undefined; if (at?.x != null && at.z != null) go({ x: at.x, z: at.z }); }} />
        <Button size="xs" variant="light" leftSection={<IconCurrentLocation size={15} />} disabled={!game.online} title={game.online ? undefined : JOIN_FIRST} onClick={() => void game.position().then((at) => at && go(at))}>Where I stand</Button>
        <Text size="sm" c="dimmed">{disabled ? '' : value ? 'Drag a part to move it, or click another road.' : 'Click a road on the map.'}</Text>
      </div>
      <div className="routeMap">
        <WorldMap world={world} focus={focus} version={0} markers={markers} lines={lines} onMarker={() => undefined} onMove={(key, to) => void move(key, to)} onPoint={(at) => { if (!disabled && !busy) void suggest(at); }}>
          {(busy || suggestion) && <div className="mapOverlay mapDetail">
            {busy ? <div><b>Looking for a road…</b></div> : <>
              <ActionIcon variant="subtle" aria-label="Previous suggestion" disabled={shown === 0} onClick={() => setShown(shown - 1)}><IconChevronLeft size={17} /></ActionIcon>
              <div><b>Suggestion {shown + 1} of {suggestions!.length}</b><span>{suggestion!.climb === 0 ? 'Flat' : `${suggestion!.climb} ${suggestion!.climb === 1 ? 'block' : 'blocks'} up and down`}</span></div>
              <ActionIcon variant="subtle" aria-label="Next suggestion" disabled={shown === suggestions!.length - 1} onClick={() => setShown(shown + 1)}><IconChevronRight size={17} /></ActionIcon>
              <Button size="compact-sm" leftSection={<IconRoute size={15} />} onClick={take}>Take this road</Button>
              <Button size="compact-sm" variant="subtle" onClick={() => { setSuggestions(undefined); setPoint(undefined); }}>Cancel</Button>
            </>}
          </div>}
        </WorldMap>
      </div>
      {error && <Text size="sm" c="red" role="alert">{error}</Text>}
      {blocked.length > 0 && <ul className="routeProblems">{blocked.map(({ from, to, reason }, index) => <li key={index}>{partName(from)} to {partName(to).toLowerCase()}: {reason}</li>)}</ul>}
    </div>
  );
}

const partName = (id: string) => ROUTE_PARTS.find((part) => part.id === id)?.label ?? id;
