export type DefenseSpawn = { mob: string; point: string; level: number };
export type DefensePlan = {
  seed: number;
  deadlineSeconds: number;
  lossLimit: number;
  killGoal: number;
  defenders: DefenseSpawn[];
  waves: { atSeconds: number; attackers: DefenseSpawn[] }[];
};

export type PlannedDefense = { path: string; minimumKills: number; maximumKills: number; fixedSeed: boolean; plan: DefensePlan };

export type EventRun = {
  eventId: string;
  state: string;
  stage?: number;
  /** Authors try it out, so nobody is rewarded. */
  playtest: boolean;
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
