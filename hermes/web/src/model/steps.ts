import type { QxlDocument } from '../api/types';
import { walkEntries } from './qxlDocument';

export type StepIssue = { severity: 'error' | 'warning'; message: string };

/** The ids of all entries and, as `stage:<id>`, of the stages. */
export function stepIds(doc: QxlDocument): Set<string> {
  const known = new Set<string>();
  walkEntries(doc, (entry) => known.add(entry.id));
  doc.stages.forEach((stage) => known.add(`stage:${stage.id}`));
  return known;
}

/** Finds the entry or stage each problem belongs to. */
export function issuesByStep(doc: QxlDocument, messages: Array<{ message: string; hint?: string; severity?: string; path?: string }>) {
  const known = stepIds(doc);
  const issues = new Map<string, StepIssue[]>();
  for (const { message, hint, severity, path } of messages) {
    if (!path || severity === 'info') continue;
    const id = stepAtPath(path, known, doc.type);
    if (id) issues.set(id, [...issues.get(id) ?? [], { severity: severity === 'warning' ? 'warning' : 'error', message: hint ? `${message} ${hint}` : message }]);
  }
  return issues;
}

/** The step a path of the server points to, or the closest one around it. */
export function stepAtPath(path: string, known: ReadonlySet<string>, docType: string): string | null {
  let current = path.replace(/\[(\d+)\]/g, '.@$1');
  while (current) {
    const candidates = [`entry:${current}`, ...(docType === 'interactions' ? [`entry:interactions.${current}`] : []), current.replace(/^stages\.([^.]+)$/, 'stage:$1')];
    const found = candidates.find((candidate) => known.has(candidate));
    if (found) return found;
    if (!current.includes('.')) return null;
    current = current.slice(0, current.lastIndexOf('.'));
  }
  return null;
}
