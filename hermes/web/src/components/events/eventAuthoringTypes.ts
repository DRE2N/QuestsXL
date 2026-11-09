import type { CheckMessage } from '../checks/CheckMessageCard';

export type DefenseSpawn = { mob: string; point: string; level: number };
export type DefensePlan = {
  seed: number;
  deadlineSeconds: number;
  lossLimit: number;
  killGoal: number;
  defenders: DefenseSpawn[];
  waves: { atSeconds: number; attackers: DefenseSpawn[] }[];
};

export type EventPreview = {
  validation: { valid: boolean; errors?: CheckMessage[]; warnings?: CheckMessage[] };
  defenses: { path: string; minimumKills: number; maximumKills: number; fixedSeed: boolean; plan: DefensePlan }[];
  scriptedStages: {
    id: string;
    spawns: { atTicks: number; mob: string; count: number }[];
    goals: { mobs: string[]; target: number; listedSpawns: number }[];
    timerSeconds?: number;
    partial: boolean;
  }[];
  rewards: { threshold: number; actions: number }[];
  outcomes: string[];
  transitions: { trigger: string; target: string; path: string }[];
  notes: string[];
};

export type EventRun = {
  eventId: string;
  state: string;
  stage?: number;
  cooldownSeconds: number;
  nearbyPlayers: number;
  ownedMobs: number;
  queuedActions: number;
  runId?: string;
  startedAt: number;
  defense?: {
    plan: DefensePlan;
    wavesSpawned: number;
    attackersDefeated: number;
    defendersLost: number;
    secondsLeft: number;
  };
  objectives: { objective: string; progress: number; goal: number; complete: boolean }[];
  credit: { player: string; points: number }[];
  entries: { at: number; kind: string; detail: string }[];
};
