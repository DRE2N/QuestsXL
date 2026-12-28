import type { SimulatedRun } from './simulation';

/** What the server says about a draft before it is published. */

export type JourneyId = 'solo' | 'group' | 'losing' | 'idle' | 'bystander' | 'late' | 'healer' | 'disconnect' | 'veteran' | 'townless' | 'cooldown';
export type JourneyState = 'KEPT' | 'BROKEN' | 'NOTE' | 'SKIPPED';
export type Journey = { id: JourneyId; state: JourneyState; message: string; path: string; run?: SimulatedRun };
export type Journeys = { journeys: Journey[]; assumed: string[] };

export type ReceiptLine = { certainty: 'GUARANTEED' | 'CONDITIONAL' | 'UNKNOWN'; what: string; path: string; experience: number; usual: number; most: number; herone: number };
export type ReceiptTotal = { experience: number; herone: number; usualExperience: number; mostExperience: number; mostHerone: number; incomplete: boolean };
export type ReceiptRole = { role: string; name: string; participation: number; paid: boolean; total: ReceiptTotal; lines: ReceiptLine[] };
export type Receipt = { level: number; players: number; nextLevel: number; roles: ReceiptRole[]; assumed: string[] };

export type Selection = { path: string; matched: Array<{ id: string; name: string }>; skipped: Array<{ id: string; name: string; reason: string }>; added: string[]; removed: string[] };
export type CountedQuest = { event: string; quest: string; name: string; period: string; change: 'added' | 'removed' | 'same' };
export type Matches = { selections: Selection[]; quests: CountedQuest[] };

export type Use = { type: string; path: string; id: string; name: string; target: string; at: string; times: number };
export type BundleIssue = { error: boolean; title: string; message: string; type: string; path: string; at: string; needed?: { type: string; path: string; author: string } | null; affects: string[] };
export type BundleCheck = { uses: Array<{ type: string; path: string; users: Use[] }>; issues: BundleIssue[] };
export type PublishedBundle = { id: string; author: string; at: number; restored: string; changes: Array<{ type: string; path: string; kind: 'new' | 'removed' | 'changed' }> };
export type WaitingReload = { events: string[]; groups: string[]; since: number; last?: { at: number; errors: Array<{ title?: string; message?: string }> } | null };

export type Spot = { world: string; x: number; y: number; z: number };
export type Trial = { center: string; name: string; placement: { seed: string | number; outcome: 'FOUND' | 'NONE' | 'LIMITED'; bindings: Record<string, Spot & { id: string }>; rejected: Array<{ site: Spot & { id: string }; reason: string }> } };
export type PlacesPreview = { possible: number; trials: Trial[] };

export const JOURNEY_NAMES: Record<JourneyId, string> = {
  solo: 'One player alone', group: 'A group', losing: 'A group that loses', idle: 'Nobody does anything', bystander: 'Someone who only watches', late: 'Someone who joins halfway',
  healer: 'A healer who never hits', disconnect: 'Someone who loses the connection', veteran: 'A veteran who helps a friend', townless: 'Someone without a town', cooldown: 'Someone who comes too late'
};

export const firstBroken = (journeys: Journeys | undefined) => journeys?.journeys.find((journey) => journey.state === 'BROKEN');

/** Experience as a part of what the next level needs. */
export function levelShare(experience: number, nextLevel: number) {
  if (!nextLevel || experience <= 0) return '';
  const percent = experience / nextLevel * 100;
  return percent < 1 ? 'under 1 % of a level' : `${Math.round(percent)} % of a level`;
}

export const amount = (value: number) => Math.round(value).toLocaleString('en');

/** From the least to the most, or one number if both are the same. */
export const spread = (least: number, most: number) => most > least ? `${amount(least)}–${amount(most)}` : amount(least);

/** What somebody gets, in a few words. */
export function payText({ total, paid }: ReceiptRole) {
  const parts = [total.mostExperience > 0 && `${spread(total.experience, total.mostExperience)} XP`, total.mostHerone > 0 && `${spread(total.herone, total.mostHerone)} Herone`].filter(Boolean);
  if (parts.length === 0) return total.incomplete ? 'Unknown' : paid ? 'No XP or money' : 'Nothing';
  return parts.join(' · ') + (total.incomplete ? ' + unknown' : '');
}
