import type { ComponentType } from 'react';
import type { AssetCatalog, Catalog } from '../api/types';
import { AetherCurvesWorkspace } from './aether/AetherCurvesWorkspace';
import { AetherMobWorkspace } from './aether/AetherMobWorkspace';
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
import { FactionsLogisticsWorkspace } from './factions/FactionsLogisticsWorkspace';
import { FactionsMetasWorkspace } from './factions/FactionsMetasWorkspace';
import { FactionsPaletteWorkspace } from './factions/FactionsPaletteWorkspace';
import { FactionsPopulationWorkspace } from './factions/FactionsPopulationWorkspace';
import { FactionsQuarterWorkspace } from './factions/FactionsQuarterWorkspace';
import { FactionsScoringWorkspace } from './factions/FactionsScoringWorkspace';
import { FactionsTitlesWorkspace } from './factions/FactionsTitlesWorkspace';
import { FactionsWarUpgradesWorkspace } from './factions/FactionsWarUpgradesWorkspace';
import { HecateCombatWorkspace } from './hecate/HecateCombatWorkspace';
import { HecateLooksWorkspace } from './hecate/HecateLooksWorkspace';
import { HecateMasteriesWorkspace } from './hecate/HecateMasteriesWorkspace';
import { HecateTrialsWorkspace } from './hecate/HecateTrialsWorkspace';
import { StructuredContentWorkspace } from './StructuredContentEditor';
import { TranslationWorkspace } from './translations/TranslationWorkspace';

export type SecondaryContentAccess = {
  load: (type: string, path: string) => Promise<{ yaml: string; baseYaml: string; path: string; type: string }>;
  update: (type: string, path: string, yaml: string) => void;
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
  onYamlChange: (yaml: string) => void;
};

/** Types that are edited as a graph of steps. */
export const GRAPH_TYPES = ['quests', 'events', 'interactions', 'macros', 'periodicQuests', 'globalObjectives'];

/** The editors of all types that have one of their own. The others use the form for structured content. */
export const WORKSPACES: Record<string, ComponentType<WorkspaceProps>> = {
  aetherCurves: AetherCurvesWorkspace,
  aetherMobs: AetherMobWorkspace,
  dialogues: DialogueWorkspace,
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
  factionsLogistics: FactionsLogisticsWorkspace,
  factionsMetas: FactionsMetasWorkspace,
  factionsPalettes: FactionsPaletteWorkspace,
  factionsPopulation: FactionsPopulationWorkspace,
  factionsQuarter: FactionsQuarterWorkspace,
  factionsScoring: FactionsScoringWorkspace,
  factionsTitles: FactionsTitlesWorkspace,
  factionsWarUpgrades: FactionsWarUpgradesWorkspace,
  hecateCombat: HecateCombatWorkspace,
  hecateMasteries: HecateMasteriesWorkspace,
  hecateTravelLooks: HecateLooksWorkspace,
  hecateTrials: HecateTrialsWorkspace,
  translations: TranslationWorkspace,
  worldPoints: WorldPointsWorkspace
};

export function structuredWorkspace({ onYamlChange, ...props }: WorkspaceProps) {
  return <StructuredContentWorkspace {...props} onChange={onYamlChange} />;
}
