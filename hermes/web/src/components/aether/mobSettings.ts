import type { AssetCatalog, MobSetting, MobSettingGroup } from '../../api/types';
import { asRecord } from '../../lib/values';

/** The fields that only mobs with this class have. Aether knows them, see MobSettings there. */
export function settingsOf(mob: { class?: unknown }, assets: Pick<AssetCatalog, 'mobSettings'>): MobSettingGroup[] {
  return assets.mobSettings?.find(({ id }) => id === mob.class)?.groups ?? [];
}

/** The mobs that call this one, or have it as a part of them. */
export function callersOf(mob: string, assets: Pick<AssetCatalog, 'mobs' | 'mobSettings'>): string[] {
  return (assets.mobs ?? []).filter((other) => settingsOf(other, assets).some(({ mobs }) => mobs?.includes(mob))).map(({ id }) => id);
}

/** A copy with this value somewhere inside, without sections that are empty then. */
export function withValue(section: Record<string, unknown>, path: string, value: unknown): Record<string, unknown> | undefined {
  const [key, ...rest] = path.split('.');
  const inner = rest.length > 0 ? withValue(asRecord(section[key]), rest.join('.'), value) : value;
  const next = { ...section, [key]: inner };
  if (inner === undefined) delete next[key];
  return Object.keys(next).length > 0 ? next : undefined;
}

/** A value in the words of its field. */
export function shownValue(field: MobSetting, value: unknown) {
  if (field.type === 'switch') return value === true ? 'On' : 'Off';
  return field.type === 'choice' ? field.choices.find((choice) => choice.value === String(value).toLowerCase())?.label ?? String(value) : String(value);
}

export function valueAt(mob: Record<string, unknown>, path: string) {
  return path.split('.').reduce<unknown>((value, key) => asRecord(value)[key], mob);
}

function problem(field: MobSetting, value: unknown) {
  if (field.type === 'switch') return typeof value === 'boolean' ? '' : 'must be on or off';
  if (field.type === 'choice') return field.choices.some((choice) => choice.value === String(value).toLowerCase()) ? '' : `must be ${field.choices.map(({ label }) => label).join(' or ')}`;
  if (typeof value !== 'number' || !Number.isFinite(value) || field.whole && !Number.isInteger(value)) return `must be ${field.whole ? 'a whole number' : 'a number'}`;
  return value < field.min || value > field.max ? `must be between ${field.min} and ${field.max}` : '';
}

/** What is wrong with the values that are set, by their path in the file. */
export function settingProblems(mob: Record<string, unknown>, groups: MobSettingGroup[]) {
  return Object.fromEntries(groups.flatMap(({ fields }) => fields).flatMap((field) => {
    const value = valueAt(mob, field.path);
    const wrong = value == null ? '' : problem(field, value);
    return wrong ? [[field.path, `${field.label} ${wrong}.`]] : [];
  }));
}
