import { Checkbox, NumberInput, SegmentedControl, Select } from '@mantine/core';
import type { AssetCatalog } from '../../api/types';
import { readCoordinate, parseLocationValue, writeCoordinate } from '../../lib/locations';
import { useInGame } from '../ingame/InGame';
import { PlaceButtons } from '../ingame/PlaceButtons';
import { humanize } from '../../model/labels';
import { BlockHint } from './BlockHint';
import { FieldLabel } from './FieldLabel';
import { useIncidentFields } from './IncidentFields';
import { PickerField } from './ValueField';

const AXES = ['x', 'y', 'z'] as const;

export function LocationField({ label, block, used, turned, value, description, error, disabled, assets, onChange }: { label: string; block?: boolean; /** Players use that block. */ used?: boolean; /** The direction matters as well. */ turned?: boolean; value: unknown; description?: string; error?: string; disabled: boolean; assets: AssetCatalog; onChange: (value: unknown) => void }) {
  const game = useInGame();
  const current = parseLocationValue(value);
  const incident = useIncidentFields();
  const picked = current.incidentSite != null;
  const named = !picked && current.ref != null;
  const inline = !picked && !named;
  const worldKey = current.world != null ? 'world' : 'w';
  const world = String(current[worldKey] ?? 'Erethon');
  const axes = AXES.map((axis) => ({ axis, ...readCoordinate(current[axis]) }));
  const relative = axes.filter((axis) => axis.relative).length;
  const spread = Number(current.randomxz ?? 0) || Number(current.randomy ?? 0);
  const update = (patch: Record<string, unknown>) => onChange({ ...current, ...patch });
  // 0 is the same as not set.
  const optional = (key: string, next: number | string) => {
    const { [key]: _old, ...rest } = current;
    onChange(Number(next) ? { ...rest, [key]: Number(next) } : rest);
  };
  /** Keeps the place where it is if the start is known. */
  const setRelative = (next: boolean) => {
    const here = game.resolve(value);
    const start = game.resolve({ x: '~0', y: '~0', z: '~0' });
    update(Object.fromEntries(axes.map((axis) => {
      const moved = axis.relative === next || !here || !start ? axis.value : next ? here[axis.axis] - start[axis.axis] : here[axis.axis];
      return [axis.axis, writeCoordinate({ relative: next, value: moved })];
    })));
  };
  const useKind = (kind: string) => {
    if (kind === 'picked') return onChange({ incidentSite: incident?.places[0] ?? 'center' });
    const here = game.resolve(value);
    onChange(kind === 'named' ? { ref: '' } : here ? { [worldKey]: here.world, x: here.x, y: here.y, z: here.z } : { w: 'Erethon', x: 0, y: 0, z: 0 });
  };
  return (
    <div className="fieldGroup">
      <FieldLabel label={label} hint={description}>
        <SegmentedControl size="xs" value={picked ? 'picked' : named ? 'named' : 'inline'} disabled={disabled} aria-label={`Kind of ${label}`}
          data={[...(incident || picked ? [{ value: 'picked', label: 'Place' }] : []), { value: 'inline', label: 'Coordinates' }, { value: 'named', label: 'Saved place' }]} onChange={useKind} />
      </FieldLabel>
      {!disabled && inline && <PlaceButtons label={label} point={game.resolve(value)} block={block} disabled={disabled} onChange={({ world: chosen, x, y, z, yaw, pitch }) => {
        const { ref: _ref, x: _x, y: _y, z: _z, ...rest } = current;
        onChange({ ...rest, [worldKey]: chosen, x: Math.floor(x), y: Math.floor(y), z: Math.floor(z), ...(turned || current.yaw != null ? { yaw, pitch } : {}) });
      }} />}
      {picked && <Select aria-label={label} allowDeselect={false} disabled={disabled} value={String(current.incidentSite)} onChange={(next) => next && update({ incidentSite: next })}
        data={[...new Set([...incident?.places ?? [], String(current.incidentSite)])].map((name) => ({ value: name, label: humanize(name) }))} />}
      {named && <PickerField label="Saved place" value={current.ref} disabled={disabled} options={assets.namedLocations || []} fallbackPlaceholder="event.example.center" onChange={(next) => update({ ref: next })} />}
      {inline && <div className="fieldRow locationAxes">
        {axes.map(({ axis, ...part }) => <NumberInput key={axis} aria-label={axis.toUpperCase()} leftSection={<small>{axis.toUpperCase()}</small>} prefix={part.relative && part.value >= 0 ? '+' : undefined} hideControls value={part.value} disabled={disabled}
          onChange={(next) => update({ [axis]: writeCoordinate({ relative: part.relative, value: Number(next || 0) }) })} />)}
      </div>}
      {block && !picked && !spread && <BlockHint point={game.resolve(value)} used={used} onMove={disabled || !inline || relative > 0 ? undefined : update} />}
      {error && <p className="fieldError">{error}</p>}
      <details>
        <summary>{[spread && `spread ${current.randomxz ?? 0}`, inline && relative > 0 && 'relative to the start', inline && world !== 'Erethon' && `world ${world}`, named && axes.some((axis) => axis.value) && 'moved'].filter(Boolean).join(', ').replace(/^./, (first) => first.toUpperCase()) || 'More'}</summary>
        <div className="fieldGroup">
          {named && <div className="fieldRow">{axes.map(({ axis, value: offset }) => <NumberInput key={axis} label={`Move ${axis.toUpperCase()} by`} value={offset} disabled={disabled} onChange={(next) => optional(axis, next)} />)}</div>}
          <div className="fieldRow">
            <NumberInput label="Spread sideways" description="Picks a random spot up to this many blocks away, each time." min={0} value={Number(current.randomxz ?? 0)} disabled={disabled} onChange={(next) => optional('randomxz', next)} />
            <NumberInput label="Spread up and down" min={0} value={Number(current.randomy ?? 0)} disabled={disabled} onChange={(next) => optional('randomy', next)} />
          </div>
          {inline && <Checkbox label="Relative to the start" description="Counts from the start location, so the place moves along with it." checked={relative === 3} indeterminate={relative > 0 && relative < 3} disabled={disabled} onChange={(event) => setRelative(event.currentTarget.checked)} />}
          {inline && (assets.worlds.length > 1 || world !== 'Erethon') && <PickerField label="World" value={world} disabled={disabled} options={assets.worlds} fallbackPlaceholder="Erethon" onChange={(next) => update({ [worldKey]: next || 'Erethon' })} />}
        </div>
      </details>
    </div>
  );
}
