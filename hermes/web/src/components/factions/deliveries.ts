import { asRecord } from '../../lib/values';
import { resourceProblem } from './factionsResources';

/** Our items that took the place of a vanilla one. Both are taken. Mirrors EconomyRules.Delivery. */
const TWINS: Record<string, string> = { 'erethon:iron_ingot': 'minecraft:iron_ingot', 'erethon:copper_ingot': 'minecraft:copper_ingot' };

/** The ID of an item. Vanilla items can also be written like `WHEAT`. */
export function deliveryItem(value: unknown): string {
  const item = String(value ?? '').trim();
  if (!item || item.includes(':') && !/^minecraft:/i.test(item)) return item;
  return `minecraft:${item.replace(/^minecraft:/i, '').toLowerCase()}`;
}

/**
 * Mistakes in the goods that members can hand in. Mirrors EconomyRules.validate.
 * @param known the items there are, empty if the server sent no list
 */
export function deliveryProblems(deliveries: unknown, known: ReadonlySet<string>): string[] {
  const problems: string[] = [], used = new Set<string>();
  for (const [key, value] of Object.entries(asRecord(deliveries))) {
    const entry = asRecord(value), item = deliveryItem(entry.item), where = `deliveries.${key}: `;
    const problem = resourceProblem(key);
    if (problem) problems.push(`${where}${problem}.`);
    const accepted = [item, TWINS[item]].filter(Boolean);
    if (!item) problems.push(`${where}choose an item.`);
    else if (!/^[a-z0-9_.-]+:[a-z0-9_./-]+$/.test(item) || known.size > 0 && !known.has(item)) problems.push(`${where}there is no item ${entry.item}.`);
    else if (accepted.some((id) => used.has(id))) problems.push(`${where}${item} is already used for another resource.`);
    else accepted.forEach((id) => used.add(id));
    if ('itemsPerUnit' in entry && (!Number.isInteger(entry.itemsPerUnit) || entry.itemsPerUnit < 1)) problems.push(`${where}itemsPerUnit must be a whole number of at least 1.`);
  }
  return problems;
}
