import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { Button, Loader } from '@mantine/core';
import { api } from '../../api/client';
import type { NamedLocation } from '../../api/types';
import { resolvePoint, type Point } from '../../model/places';
import './ingame.css';

export type InGamePlace = Point & { yaw: number; pitch: number };
type InGame = {
  /** Whether the user's character is on the server right now. */
  online: boolean;
  canTeleport: boolean;
  named: ReadonlyMap<string, NamedLocation>;
  resolve: (value: unknown) => Point | null;
  position: () => Promise<InGamePlace | null>;
  /** Waits until the user clicked a block in game. */
  pick: () => Promise<InGamePlace | null>;
  teleport: (point: Point) => Promise<void>;
  show: (places: Array<Point & { label: string }>) => Promise<void>;
};

const InGameContext = createContext<InGame>({
  online: false, canTeleport: false, named: new Map(), resolve: () => null,
  position: async () => null, pick: async () => null, teleport: async () => undefined, show: async () => undefined
});

export const useInGame = () => useContext(InGameContext);
export const JOIN_FIRST = 'Join the server to use this';

/** Gives every field access to the character of the user on the server. */
export function InGameProvider({ active, canTeleport, origin, notify, children }: {
  active: boolean; canTeleport: boolean; origin: unknown; notify: (message: string, tone?: 'success' | 'error') => void; children: ReactNode;
}) {
  const [online, setOnline] = useState(false);
  const [picking, setPicking] = useState(false);
  const [named, setNamed] = useState<ReadonlyMap<string, NamedLocation>>(new Map());
  const say = useRef(notify);
  say.current = notify;

  useEffect(() => {
    if (!active) return;
    const refresh = () => {
      if (document.visibilityState === 'visible') void api<{ online: boolean }>('/api/ingame/status').then((status) => setOnline(status.online)).catch(() => setOnline(false));
    };
    const locations = () => void api<NamedLocation[]>('/api/locations').then((all) => setNamed(new Map(all.map((location) => [location.id.toLowerCase(), location])))).catch(() => undefined);
    const focus = () => { refresh(); locations(); };
    focus();
    const timer = window.setInterval(refresh, 15000);
    window.addEventListener('focus', focus);
    return () => { window.clearInterval(timer); window.removeEventListener('focus', focus); };
  }, [active]);

  const attempt = useCallback(async <T,>(action: () => Promise<T>): Promise<T | null> => {
    try {
      return await action();
    } catch (error) {
      say.current(error instanceof Error ? error.message : String(error), 'error');
      return null;
    }
  }, []);

  const originKey = JSON.stringify(origin ?? null);
  const value = useMemo<InGame>(() => {
    const start = resolvePoint(origin, undefined, named) ?? undefined;
    return {
      online,
      canTeleport,
      named,
      resolve: (location) => resolvePoint(location, start, named),
      position: () => attempt(() => api<InGamePlace>('/api/ingame/position')),
      pick: async () => {
        setPicking(true);
        try {
          // The answer comes when a block was clicked. An error means that nobody did.
          return await api<InGamePlace>('/api/ingame/pick', { method: 'POST' });
        } catch (error) {
          if (error instanceof Error && error.message !== 'No block was clicked.') say.current(error.message, 'error');
          return null;
        } finally {
          setPicking(false);
        }
      },
      teleport: async ({ world, x, y, z }) => {
        if (await attempt(() => api('/api/ingame/teleport', { method: 'POST', body: JSON.stringify({ world, x, y, z }) }))) say.current('Teleported.');
      },
      show: async (places) => {
        if (places.length === 0) return;
        const shown = await attempt(() => api('/api/ingame/show', { method: 'POST',
          body: JSON.stringify({ world: places[0].world, places: places.map(({ label, x, y, z }) => ({ label, x, y, z })) }) }));
        if (shown) say.current(`${places.length === 1 ? 'It is' : 'They are'} marked in game for a minute.`);
      }
    };
  }, [online, canTeleport, named, originKey, attempt]);

  return <InGameContext.Provider value={value}>
    {children}
    {picking && <div className="pickBar" role="status">
      <Loader size={16} />
      <span>Click a block in game.</span>
      <Button size="compact-sm" variant="subtle" color="gray" onClick={() => void api('/api/ingame/pick', { method: 'DELETE' }).catch(() => undefined)}>Cancel</Button>
    </div>}
  </InGameContext.Provider>;
}
