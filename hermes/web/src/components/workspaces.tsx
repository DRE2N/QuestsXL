import type { ComponentType } from 'react';
import type { AssetCatalog, Catalog, ContentItem } from '../api/types';
import { AetherCurvesWorkspace } from './aether/AetherCurvesWorkspace';
import { AetherMobWorkspace } from './aether/AetherMobWorkspace';
import { AetherSpawnsWorkspace } from './aether/AetherSpawnsWorkspace';
import { DungeonWorkspace } from './ariadne/DungeonWorkspace';
import { PowersWorkspace } from './ariadne/PowersWorkspace';
import { SoloTrialsWorkspace } from './ariadne/SoloTrialsWorkspace';
import { DialogueWorkspace } from './dialogue/DialogueWorkspace';
import { ExplorablesWorkspace } from './exploration/ExplorablesWorkspace';
import { WorldPointsWorkspace } from './exploration/WorldPointsWorkspace';
import { FactionsBuildingWorkspace } from './factions/FactionsBuildingWorkspace';
import { FactionsCampaignWorkspace } from './factions/FactionsCampaignWorkspace';
import { FactionsChartersWorkspace } from './factions/FactionsChartersWorkspace';
import { FactionsEconomyWorkspace } from './factions/FactionsEconomyWorkspace';
import { FactionsEdictsWorkspace } from './factions/FactionsEdictsWorkspace';
import { FactionsGearWorkspace } from './factions/FactionsGearWorkspace';
import { FactionsHomeWorkspace } from './factions/FactionsHomeWorkspace';
import { FactionsHungerWorkspace } from './factions/FactionsHungerWorkspace';
import { FactionsLandsturmWorkspace } from './factions/FactionsLandsturmWorkspace';
import { FactionsLivingWorkspace } from './factions/FactionsLivingWorkspace';
import { FactionsLogisticsWorkspace } from './factions/FactionsLogisticsWorkspace';
import { FactionsMetasWorkspace } from './factions/FactionsMetasWorkspace';
import { FactionsPaletteWorkspace } from './factions/FactionsPaletteWorkspace';
import { FactionsPopulationWorkspace } from './factions/FactionsPopulationWorkspace';
import { FactionsQuarterWorkspace } from './factions/FactionsQuarterWorkspace';
import { FactionsObjectivesWorkspace } from './factions/FactionsObjectivesWorkspace';
import { FactionsScoringWorkspace } from './factions/FactionsScoringWorkspace';
import { FactionsTitlesWorkspace } from './factions/FactionsTitlesWorkspace';
import { FactionsWarUpgradesWorkspace } from './factions/FactionsWarUpgradesWorkspace';
import { HecateClassWorkspace } from './hecate/HecateClassWorkspace';
import { HecateCombatWorkspace } from './hecate/HecateCombatWorkspace';
import { HecateLooksWorkspace } from './hecate/HecateLooksWorkspace';
import { HecateMasteriesWorkspace } from './hecate/HecateMasteriesWorkspace';
import { HecateTraitlineWorkspace } from './hecate/HecateTraitlineWorkspace';
import { HecateTrialsWorkspace } from './hecate/HecateTrialsWorkspace';
import { EventChainsWorkspace } from './events/EventChainsWorkspace';
import { ParticipationWorkspace } from './events/ParticipationWorkspace';
import { PatternsWorkspace } from './patterns/PatternsWorkspace';
import { EditorFrame } from './editor/EditorFrame';
import { RawYamlEditor } from './fields/RawYamlEditor';
import { HephaestusWorkspace } from './hephaestus/HephaestusWorkspace';
import { SpellbookWorkspace } from './spellbook/SpellbookWorkspace';
import { TranslationWorkspace } from './translations/TranslationWorkspace';
import { WikiWorkspace } from './wiki/WikiWorkspace';

export type SecondaryContentAccess = {
  load: (type: string, path: string) => Promise<{ yaml: string; baseYaml: string; path: string; type: string }>;
  update: (type: string, path: string, yaml: string) => void;
  /** Adds a file next to the open one. Missing if the user may not do that. */
  create?: (type: string, path: string, yaml: string) => void;
};

export type WorkspaceProps = {
  selectedType: string;
  selectedPath: string;
  yaml: string;
  baseYaml: string;
  catalog: Catalog;
  assets: AssetCatalog;
  disabled: boolean;
  contentAccess?: SecondaryContentAccess;
  /** The files of the selected type, also those that are not published yet. */
  files?: ContentItem[];
  onOpenPath?: (path: string) => void | Promise<void>;
  onYamlChange: (yaml: string) => void;
};

/** Types that are edited as a graph of steps. */
export const GRAPH_TYPES = ['quests', 'events', 'interactions', 'macros', 'periodicQuests', 'globalObjectives'];

/** The editors of all types that have one of their own. */
export const WORKSPACES: Record<string, ComponentType<WorkspaceProps>> = {
  aetherCurves: AetherCurvesWorkspace,
  aetherMobs: AetherMobWorkspace,
  aetherSpawns: AetherSpawnsWorkspace,
  ariadneDungeons: DungeonWorkspace,
  ariadnePowers: PowersWorkspace,
  ariadneTrials: SoloTrialsWorkspace,
  dialogues: DialogueWorkspace,
  eventChains: EventChainsWorkspace,
  explorables: ExplorablesWorkspace,
  factionsBuildings: FactionsBuildingWorkspace,
  factionsCampaign: FactionsCampaignWorkspace,
  factionsCharters: FactionsChartersWorkspace,
  factionsEconomy: FactionsEconomyWorkspace,
  factionsEdicts: FactionsEdictsWorkspace,
  factionsGear: FactionsGearWorkspace,
  factionsHome: FactionsHomeWorkspace,
  factionsHunger: FactionsHungerWorkspace,
  factionsLandsturm: FactionsLandsturmWorkspace,
  factionsLiving: FactionsLivingWorkspace,
  factionsLogistics: FactionsLogisticsWorkspace,
  factionsMetas: FactionsMetasWorkspace,
  factionsPalettes: FactionsPaletteWorkspace,
  factionsPopulation: FactionsPopulationWorkspace,
  factionsQuarter: FactionsQuarterWorkspace,
  factionsScoring: FactionsScoringWorkspace,
  factionsObjectives: FactionsObjectivesWorkspace,
  factionsTitles: FactionsTitlesWorkspace,
  factionsWarUpgrades: FactionsWarUpgradesWorkspace,
  hecateClasses: HecateClassWorkspace,
  hecateCombat: HecateCombatWorkspace,
  hecateMasteries: HecateMasteriesWorkspace,
  hecateTraitlines: HecateTraitlineWorkspace,
  hecateTravelLooks: HecateLooksWorkspace,
  hecateTrials: HecateTrialsWorkspace,
  hephaestusCosmetics: HephaestusWorkspace,
  hephaestusItems: HephaestusWorkspace,
  hephaestusJobRecipes: HephaestusWorkspace,
  hephaestusJobs: HephaestusWorkspace,
  hephaestusShops: HephaestusWorkspace,
  hephaestusRefining: HephaestusWorkspace,
  hephaestusRepair: HephaestusWorkspace,
  hephaestusMaterials: HephaestusWorkspace,
  hephaestusSilkDrops: HephaestusWorkspace,
  hephaestusUpgrades: HephaestusWorkspace,
  hephaestusVanillaRecipes: HephaestusWorkspace,
  incidentPatterns: PatternsWorkspace,
  participationProfiles: ParticipationWorkspace,
  spellbookEffects: SpellbookWorkspace,
  spellbookSpells: SpellbookWorkspace,
  spellbookTraits: SpellbookWorkspace,
  translations: TranslationWorkspace,
  wikiArticles: WikiWorkspace,
  worldPoints: WorldPointsWorkspace
};

/** For types without an editor of their own. */
export function RawWorkspace({ selectedPath, yaml, disabled, onYamlChange }: WorkspaceProps) {
  return <EditorFrame title={selectedPath} path={selectedPath} yaml={yaml} disabled={disabled} sections={[{ id: 'yaml', label: 'YAML', render: () => <RawYamlEditor value={yaml} disabled={disabled} minRows={28} onChange={onYamlChange} /> }]} onYamlChange={onYamlChange} />;
}
