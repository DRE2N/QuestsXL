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
/** A part of a quest that is gone while characters have progress there. Without an objective it is the whole stage. */
export type ProgressLoss = { path: string; quest: string; stage: string; objective?: string | null; type?: string | null; characters: number };
export type PublishedBundle = { id: string; author: string; at: number; restored: string; changes: Array<{ type: string; path: string; kind: 'new' | 'removed' | 'changed' }> };
/** What the server made of published quests, events and everything around them. */
export type PublishedContent = { applied: boolean; added: string[]; changed: string[]; removed: string[]; /** Events that change when they end. */ waiting: string[]; needsFullReload: string[] };
export type WaitingReload = { events: string[]; groups: string[]; since: number; last?: { at: number; errors: Array<{ title?: string; message?: string }>; content?: PublishedContent | null } | null };

/** What is in use now, such as "In use: 1 new, 2 changed." Empty if there is nothing to say. */
export function inUse(content: PublishedContent | null | undefined): string {
  if (!content?.applied) return '';
  const parts = [[content.added, 'new'], [content.changed, 'changed'], [content.removed, 'removed']] as const;
  const text = parts.filter(([files]) => files.length > 0).map(([files, word]) => `${files.length} ${word}`).join(', ');
  return text && `In use now: ${text}.`;
}

/** What is published but not in use, in plain words. */
export function notInUse(content: PublishedContent | null | undefined): string[] {
  if (!content) return [];
  if (!content.applied) return ['The server found an error in the published files and goes on with the old quests and events. Solve it and publish again, or take the files back under Published changes.'];
  return [
    ...(content.waiting.length > 0 ? [`Players are in the middle of ${content.waiting.join(', ')}. It changes when it ends, everything else is in use.`] : []),
    ...(content.needsFullReload.length > 0 ? [`These files only change with the next restart: ${content.needsFullReload.join(', ')}. Everything else is in use.`] : [])
  ];
}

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
