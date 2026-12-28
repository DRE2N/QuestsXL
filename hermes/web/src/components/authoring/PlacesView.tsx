import { useMemo, useState } from 'react';
import { Alert, Button, Checkbox, Text } from '@mantine/core';
import { IconArrowsShuffle, IconPlayerPlay } from '@tabler/icons-react';
import type { PlacesPreview, Trial } from '../../model/authoring';
import { humanize } from '../../model/labels';
import { WorldMap, type MapLine, type MapMarker } from '../map/WorldMap';
import '../map/map.css';
import { useDraftAnswer } from './draft';
import './authoring.css';

const OUTCOMES: Record<Trial['placement']['outcome'], string> = { FOUND: 'Fits', NONE: 'Nothing fits here', LIMITED: 'Search stopped too early' };

/** Where the incident would happen, tried with real places and the rules of the game. */
export function PlacesView({ onRehearse }: { onRehearse?: (center: string, seed: string) => void }) {
  const [seed, setSeed] = useState(1);
  const [chosen, setChosen] = useState('');
  const [showRejected, setRejected] = useState(true);
  const { result, error, pending } = useDraftAnswer<PlacesPreview>('places', { seed: String(seed), count: 12 }, { delay: 900 });
  const trial = result?.trials.find(({ center }) => center === chosen) ?? result?.trials.find(({ placement }) => placement.outcome === 'FOUND') ?? result?.trials[0];
  const spots = Object.entries(trial?.placement.bindings ?? {});
  const center = trial?.placement.bindings.center ?? trial?.placement.rejected[0]?.site;
  const focus = useMemo(() => center && { x: center.x, z: center.z, radius: Math.max(24, ...spots.map(([, spot]) => Math.hypot(spot.x - center.x, spot.z - center.z))) }, [trial]);
  if (error && !result) return <Alert color="red" role="alert">{error}</Alert>;
  if (!result) return <Text c="dimmed">Trying real places…</Text>;
  const found = result.trials.filter(({ placement }) => placement.outcome === 'FOUND').length;
  const limited = result.trials.filter(({ placement }) => placement.outcome === 'LIMITED').length;
  const { bindings = {}, rejected = [], outcome } = trial?.placement ?? {};
  const markers: MapMarker[] = [
    ...(showRejected ? rejected.filter(({ site }) => site.world === center?.world).map(({ site, reason }, index) => ({ key: `rejected ${index}`, x: site.x, z: site.z, label: reason, className: 'rejected' })) : []),
    ...Object.entries(bindings).map(([slot, spot]) => ({ key: slot, x: spot.x, z: spot.z, label: humanize(slot), className: `${slot === 'center' ? 'start' : 'action'} named` }))
  ];
  const lines: MapLine[] = bindings.near_mark && bindings.end ? [{ className: 'way', points: [bindings.near_mark, bindings.center, bindings.end].filter(Boolean) }] : [];
  return (
    <div className="authoring places" aria-busy={pending}>
      <div className="authoringTools">
        <Text size="sm">{result.possible === 0 ? 'No place in the world has what it needs.' : `${found} of ${result.trials.length} tried places fit. ${result.possible} are possible.`}
          {limited > 0 && ` In ${limited}, the search stopped before it was done.`}</Text>
        <span className="mapSpace" />
        <Button size="xs" variant="light" leftSection={<IconArrowsShuffle size={15} />} loading={pending} onClick={() => { setSeed(seed + 1); setChosen(''); }}>Try others</Button>
      </div>
      {error && <Alert color="red" role="alert">{error}</Alert>}
      {trial && <div className="placesBody">
        <ul className="placeList">{result.trials.map((each) => <li key={each.center}><button type="button" aria-pressed={each === trial} className={each.placement.outcome.toLowerCase()} onClick={() => setChosen(each.center)}>
          {each.name || each.center}<small>{OUTCOMES[each.placement.outcome]}</small></button></li>)}</ul>
        <div className="placesMap">
          {center && focus ? <WorldMap world={center.world} focus={focus} version={0} markers={markers} lines={lines} onMarker={() => undefined} onMove={() => undefined} onPoint={() => undefined}>
            <div className="mapOverlay mapDetail">
              <div><b>{trial.name || trial.center}</b><span>{outcome === 'LIMITED' ? 'The search stopped before it tried everything. A place may still exist.' : outcome === 'NONE' ? reasons(rejected) : `${center.x}, ${center.y}, ${center.z}`}</span></div>
              {rejected.length > 0 && <Checkbox size="xs" label={`${rejected.length} rejected`} checked={showRejected} onChange={(event) => setRejected(event.currentTarget.checked)} />}
              {outcome === 'FOUND' && onRehearse && <Button size="compact-sm" variant="light" leftSection={<IconPlayerPlay size={15} />} onClick={() => onRehearse(trial.center, String(trial.placement.seed))}>Rehearse here</Button>}
            </div>
          </WorldMap> : <Text c="dimmed">{outcome === 'LIMITED' ? 'The search stopped before it tried everything.' : reasons(rejected) || 'Nothing here has the needed tags.'}</Text>}
        </div>
      </div>}
    </div>
  );
}

/** Why most of the spots were not taken. */
function reasons(rejected: Array<{ reason: string }>) {
  const count = new Map<string, number>();
  for (const { reason } of rejected) count.set(reason, (count.get(reason) ?? 0) + 1);
  return [...count].sort((left, right) => right[1] - left[1]).slice(0, 2).map(([reason, times]) => `${times} × ${reason}`).join(', ');
}
