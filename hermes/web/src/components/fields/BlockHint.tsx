import { useEffect, useState } from 'react';
import { api } from '../../api/client';
import { humanize } from '../../model/labels';
import type { Point } from '../../model/places';

type Found = { block: string; beside?: { block: string; x: number; z: number } };

/** Names the block at a place. A block at -490.6 is block -491, which is easily read as -490. */
export function BlockHint({ point, used, onMove }: {
  point: Point | null;
  /** Players use the block, so there has to be one. */
  used?: boolean;
  onMove?: (to: { x: number; z: number }) => void;
}) {
  const [found, setFound] = useState<{ key: string; result: Found | null }>();
  const key = point ? `world=${encodeURIComponent(point.world)}&x=${Math.floor(point.x)}&y=${Math.floor(point.y)}&z=${Math.floor(point.z)}` : '';
  useEffect(() => {
    if (!key) return;
    let gone = false;
    const timer = window.setTimeout(() => void api<Found>(`/api/world/block?${key}`).then((result) => result, () => null)
      .then((result) => { if (!gone) setFound({ key, result }); }), 400);
    return () => { gone = true; window.clearTimeout(timer); };
  }, [key]);
  if (!key || found?.key !== key || !found.result) return null;
  const { block, beside } = found.result;
  const empty = block === 'air';
  if (!used || !empty) return <p className="blockHint">Block: {empty ? 'none' : humanize(block)}</p>;
  return <p className="blockHint missing">
    There is no block here.
    {beside && ` ${humanize(beside.block)} is at ${beside.x}, ${beside.z}.`}
    {beside && onMove && <> <button type="button" className="textButton" onClick={() => onMove({ x: beside.x, z: beside.z })}>Use it</button></>}
  </p>;
}
