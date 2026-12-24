import { parseDocument, stringify } from 'yaml';
import type { AssetCatalog } from '../../api/types';
import { asRecord } from '../../lib/values';

/** A named group of blocks that buildings can ask for, such as all kinds of walls. */
export type BuildingTagRow = { id: string; minecraftTags: string[]; materials: string[]; references: string[] };
export const BUILDING_TAGS_PATH = 'buildingTags.yml';

export function parseBuildingTags(yaml: string, assets: AssetCatalog): BuildingTagRow[] {
  const assetRows = (assets.factionsBuildingTags || []).map((tag) => normalizeTag({
    id: tag.id,
    minecraftTags: tag.minecraftTags || [],
    materials: tag.materials || [],
    references: tag.references || []
  }));
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    const root = asRecord(parsed);
    const tags = asRecord(root.tags);
    const rows = Object.entries(tags).map(([id, raw]) => {
      const section = asRecord(raw);
      return normalizeTag({
        id,
        minecraftTags: stringList(section.minecraftTags).map((value) => value.toUpperCase()),
        materials: stringList(section.materials).map((value) => stripMinecraft(value).toUpperCase()),
        references: stringList(section.references).map((value) => value.toUpperCase())
      });
    });
    if ('tags' in root) return rows;
  } catch {
    return [];
  }
  return assetRows;
}

export function serializeBuildingTags(rows: BuildingTagRow[]) {
  const tags = Object.fromEntries(rows.filter((row) => row.id.trim()).map((row) => {
    const tag = normalizeTag(row);
    const value: Record<string, string[]> = {};
    if (tag.minecraftTags.length > 0) value.minecraftTags = tag.minecraftTags;
    if (tag.materials.length > 0) value.materials = tag.materials;
    if (tag.references.length > 0) value.references = tag.references;
    return [tag.id, value];
  }));
  return stringify({ tags }, { lineWidth: 0 });
}

export function normalizeTag(tag: BuildingTagRow): BuildingTagRow {
  const id = tag.id.toUpperCase().replace(/[^A-Z0-9_]/g, '_');
  return {
    id,
    minecraftTags: uniqueStrings(tag.minecraftTags.map((value) => value.toUpperCase())),
    materials: uniqueStrings(tag.materials.map((value) => stripMinecraft(value).toUpperCase())),
    references: uniqueStrings(tag.references.map((value) => value.toUpperCase()).filter((value) => value !== id))
  };
}

export function uniqueTagId(tags: BuildingTagRow[], base: string) {
  const used = new Set(tags.map((tag) => tag.id));
  const normalized = base.toUpperCase().replace(/[^A-Z0-9_]/g, '_') || 'NEW_TAG';
  if (!used.has(normalized)) return normalized;
  for (let index = 2; index < 1000; index++) {
    const next = `${normalized}_${index}`;
    if (!used.has(next)) return next;
  }
  return `${normalized}_${Date.now()}`;
}

function stringList(value: unknown): string[] {
  return Array.isArray(value) ? value.map(String) : [];
}

function uniqueStrings(values: string[]) {
  return Array.from(new Set(values.map((value) => value.trim()).filter(Boolean)));
}

export function stripMinecraft(value: string) {
  return value.startsWith('minecraft:') ? value.slice('minecraft:'.length) : value;
}
