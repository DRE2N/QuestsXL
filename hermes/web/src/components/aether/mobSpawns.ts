import type { AssetCatalog } from '../../api/types';
import { asRecord } from '../../lib/values';
import { humanize } from '../../model/labels';
import type { Choice } from '../fields/AssetSelect';

export type PlaceKind = 'regions' | 'biomes';

/** The regions or biomes to choose from. Regions are known by their name, and regions with the same name share their monsters. */
export function placeChoices(kind: PlaceKind, assets: AssetCatalog): Choice[] {
  if (kind === 'regions') return [...new Set((assets.factionsRegions ?? []).map((region) => region.name ?? '').filter(Boolean))].map((name) => ({ value: name, label: name }));
  return (assets.biomes ?? []).map(({ id }) => ({ value: id, label: placeLabel(kind, id) })).sort((left, right) => Number(left.value.startsWith('minecraft:')) - Number(right.value.startsWith('minecraft:')));
}

export function placeLabel(kind: PlaceKind, id: string): string {
  if (kind === 'regions') return id;
  return id.startsWith('minecraft:') ? `${humanize(id)} (Minecraft)` : humanize(id);
}

/** Mistakes of all regions or biomes. Mirrors MobSpawnValidator. Things are only looked up if the server sent a list of them. */
export function mobSpawnProblems(data: Record<string, any>, assets: AssetCatalog, kind: PlaceKind): string[] {
  const places = placeChoices(kind, assets).map((choice) => choice.value);
  const mobs = new Set(assets.mobs.map((mob) => mob.id.toLowerCase()));
  return Object.entries(asRecord(data[kind])).flatMap(([id, value]) => {
    const place = asRecord(value), share = place.spawnChance, label = placeLabel(kind, id);
    const problems: string[] = [];
    if (places.length > 0 && !places.includes(id)) problems.push(`${label}: does not exist.`);
    if (share != null && !(typeof share === 'number' && share >= 0 && share <= 1)) problems.push(`${label}: camp places in use must be from 0 to 100 %.`);
    if (place.underground != null && kind === 'regions') problems.push(`${label}: only biomes can be underground.`);
    else if (place.underground != null && typeof place.underground !== 'boolean') problems.push(`${label}: underground must be on or off.`);
    for (const [mob, weight] of Object.entries(asRecord(place.mobs))) {
      if (mobs.size > 0 && !mobs.has(mob.toLowerCase())) problems.push(`${label}: ${mob} does not exist.`);
      if (!Number.isInteger(weight) || Number(weight) < 1) problems.push(`${label}: the weight of ${mob} must be a whole number of at least 1.`);
    }
    return problems;
  });
}
