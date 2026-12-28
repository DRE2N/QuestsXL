import type { Patterns } from '../../model/patterns';
import { useAnswer, useDraft } from '../authoring/draft';

/** All patterns, also what was changed about them in this browser. */
export function usePatterns() {
  const { draft } = useDraft();
  const patterns = draft?.type === 'incidentPatterns' ? draft.yaml : draft?.patterns;
  return useAnswer<Patterns>('patterns', { patterns }, 'patterns');
}
