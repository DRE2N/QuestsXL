import { useEffect, useState } from 'react';
import { api } from '../../api/client';
import type { SimulationReport } from '../../model/simulation';
import type { PlannedDefense } from '../events/eventAuthoringTypes';

export type Simulation = { report: SimulationReport; defenses: PlannedDefense[] };

/** Plays the draft through on the server whenever it changes. The last result stays until the next one is there. */
export function useSimulation({ type, path, yaml, players, seed, enabled = true }: { type: string; path: string; yaml: string; players: number; seed?: number; enabled?: boolean }) {
  const [state, setState] = useState<{ path: string; result?: Simulation; error?: string }>({ path });
  useEffect(() => {
    if (!enabled || !path || !yaml) return;
    const controller = new AbortController();
    const timer = window.setTimeout(() => {
      api<Simulation>('/api/simulate', { method: 'POST', signal: controller.signal, body: JSON.stringify({ type, path, yaml, players, ...(seed == null ? {} : { seed }) }) })
        .then((result) => { if (!controller.signal.aborted) setState({ path, result }); })
        .catch((exception: unknown) => { if (!controller.signal.aborted) setState({ path, error: exception instanceof Error ? exception.message : String(exception) }); });
    }, 350);
    return () => { window.clearTimeout(timer); controller.abort(); };
  }, [type, path, yaml, players, seed, enabled]);
  return state.path === path ? state : { path };
}
