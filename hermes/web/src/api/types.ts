export type WebUser = { playerId: string; playerName: string; role: 'NONE' | 'VIEWER' | 'AUTHOR' | 'EDITOR' | 'ADMIN' };
/** `count` is missing while the server is still counting, and for types that are a single file. */
export type ContentType = { id: string; label: string; directory: boolean; count?: number };
/** `isNew` marks files that exist only as a draft or in this browser. */
export type ContentItem = { type: string; path: string; id: string; updatedAt?: string; size?: number; isNew?: boolean; name?: string };
export type EditorKind = 'string' | 'number' | 'boolean' | 'enum' | 'location' | 'actionList' | 'conditionList' | 'objectiveList' | 'raw' | 'item' | 'itemList' | 'blockList' | 'mob' | 'mobList' | 'quest' | 'event' | 'questOrEvent' | 'dialogue' | 'shop' | 'spell' | 'spellList' | 'trait' | 'traitList' | 'effect' | 'effectList' | 'hecateClass' | 'traitline' | 'traitlineList' | 'material' | 'world' | 'duration' | 'ticksDuration' | 'translatable' | 'minimessage' | 'json';
export type EntryCategory = 'action' | 'condition' | 'objective';
export type VariableOption = { id: string; token?: string; type?: string; source?: string; label?: string };
export type ComponentParam = { name: string; /** The lowest number that makes sense. */ min?: number; required: boolean; defaultValue: string; description: string; javaType: string; editorKind?: EditorKind; slotCategory?: EntryCategory | ''; options?: string[]; optionsSource?: string; multiple?: boolean; baseUnit?: string; supportsVariables?: boolean };
export type ComponentEntry = { id: string; label: string; description: string; shortExample?: string; longExample?: string[]; params: ComponentParam[]; providedVariables?: VariableOption[]; contexts?: string[] };
export type Catalog = { actions: ComponentEntry[]; conditions: ComponentEntry[]; objectives: ComponentEntry[]; variables?: { builtins?: VariableOption[] } };
export type AssetOption = { id: string; label?: string; set?: boolean; baseItem?: string; modelKey?: string; tags?: string[]; minecraftTags?: string[]; materials?: string[]; references?: string[]; displayName?: string; displayType?: string; /** The class of a mob. */ class?: string; /** What the file of a mob sets of the settings of its class, by path. */ settings?: Record<string, unknown>; category?: string; version?: number; /** The level most mobs of this kind have. */ level?: number; name?: string; mode?: string };
export type DaedalusModelItem = ContentItem & { valid?: boolean; validationMessage?: string; modelName?: string; modelId?: string; loadedId?: string; loadedName?: string; formatVersion?: string; texturesCount?: number; elementsCount?: number; outlinerCount?: number; animationsCount?: number; propId?: string; propAnimations?: string[]; propProblems?: string[] };
type MobSettingBase = { /** From the top of the file, such as `boss.skulls.seconds`. */ path: string; label: string; description: string };
export type MobSetting = MobSettingBase & (
  | { type: 'number'; fallback: number; min: number; max: number; step: number; whole: boolean }
  | { type: 'switch'; fallback: boolean }
  | { type: 'choice'; fallback: string; choices: Array<{ value: string; label: string }> }
);
export type MobSettingGroup = { title: string; /** The creatures they are about, if the mob calls others. */ mobs?: string[]; fields: MobSetting[] };
export type AssetCatalog = { /** What classes of mobs have registered in Aether, by the name of the class. */ mobSettings?: Array<{ id: string; groups: MobSettingGroup[] }>; sources?: Record<string, AssetOption[]>; templates?: Record<string, unknown>; quests?: AssetOption[]; events?: AssetOption[]; items: AssetOption[]; blocks?: AssetOption[]; hephaestusUpgrades?: AssetOption[]; hephaestusJobs?: AssetOption[]; hephaestusVanillaRecipes?: AssetOption[]; hephaestusJobRecipes?: AssetOption[]; hephaestusShops?: AssetOption[]; hephaestusCosmetics?: AssetOption[]; hephaestusRarities?: AssetOption[]; hephaestusUpgradeTypes?: AssetOption[]; mobs: AssetOption[]; dialogues: AssetOption[]; hecateClasses?: AssetOption[]; hecateTraitlines?: AssetOption[]; spellbookSpells?: AssetOption[]; spellbookTraits?: AssetOption[]; spellbookEffects?: AssetOption[]; factionsBuildings?: AssetOption[]; factionsBuildingEffects?: AssetOption[]; factionsResources?: AssetOption[]; factionsPopulationLevels?: AssetOption[]; factionsRegionTypes?: AssetOption[]; factionsBuildingTags?: AssetOption[]; factionsMinecraftTags?: AssetOption[]; factionsAttributes?: AssetOption[]; factionsRegions?: AssetOption[]; biomes?: AssetOption[]; entityTypes?: AssetOption[]; worlds: AssetOption[]; namedLocations?: AssetOption[]; materials: AssetOption[]; attributes?: AssetOption[]; warnings?: Array<{ source: string; message: string }> };
export type NamedLocation = {
  id: string;
  set: boolean;
  world?: string;
  x?: number;
  y?: number;
  z?: number;
  yaw?: number;
  pitch?: number;
  description?: string;
  updatedBy?: string;
  updatedAt?: number;
  yaml?: string;
};
export type BalanceEdit =
  | { kind: 'yaml'; path: Array<string | number> }
  | { kind: 'semicolon'; path: Array<string | number>; index: number; token: number }
  | { kind: 'json'; path: Array<string | number>; jsonPath: Array<string | number> };
export type BalanceRow = {
  id: string;
  plugin: string;
  type: string;
  kind: string;
  path: string;
  group: string;
  field: string;
  label: string;
  category: string;
  unit: string;
  value: number;
  editable: boolean;
  modeled?: boolean;
  side?: 'players' | 'entities';
  level?: number;
  attribute?: string;
  metric?: string;
  outlier?: boolean;
  note?: string;
  edit?: BalanceEdit;
  derived?: Record<string, number>;
};
export type BalanceProfile = { id: string; label: string; level: number; pvp?: Record<string, unknown>; pve?: Record<string, unknown> };
export type BalanceCatalog = {
  schemaVersion: number;
  profiles: BalanceProfile[];
  contentTypes: Array<{ id: string; label: string; kind: string; plugin: string }>;
  schemas: Array<Record<string, unknown>>;
  warnings: Array<{ source: string; message: string }>;
};
export type BalanceSnapshot = {
  profile: BalanceProfile;
  rows: BalanceRow[];
  warnings: Array<{ source: string; message: string }>;
  generatedAt: number;
  limit?: number;
  hasMore?: boolean;
  nextCursor?: string;
};
export type Selection = { kind: 'root' } | { kind: 'stage'; id: string } | { kind: 'interaction'; id: string } | { kind: 'entry'; id: string };
export type QxlEntry = { id: string; key: string; category: EntryCategory; type: string; params: Record<string, unknown>; slots: Record<string, QxlEntry[]>; extras: Record<string, unknown> };
export type QxlStage = { id: string; conditions: QxlEntry[]; onStart: QxlEntry[]; objectives: QxlEntry[]; onFinish: QxlEntry[]; extras: Record<string, unknown> };
export type QxlInteraction = { id: string; params: Record<string, unknown>; objectives: QxlEntry[]; extras: Record<string, unknown> };
export type RewardSlot = { threshold: string; actions: QxlEntry[] };
export type QxlDocument = {
  type: string;
  metadata: Record<string, unknown>;
  rootSlots: Record<string, QxlEntry[]>;
  stages: QxlStage[];
  interactions: QxlInteraction[];
  rewards: RewardSlot[];
  extras: Record<string, unknown>;
  parseError?: string;
  /** Set if the document is the event of an incident: its ID and everything around the event. */
  incident?: { id: string; recipe: Record<string, any> };
  /** Set instead if the incident follows a pattern: its ID. */
  patternRecipe?: string;
};
