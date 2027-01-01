package de.erethon.hermes;

import de.erethon.questsxl.QuestsXL;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.Locale;
import java.util.function.Supplier;

public enum HermesContentType {
    QUESTS("quests", "Quests", true, () -> QuestsXL.QUESTS),
    EVENTS("events", "Events", true, () -> QuestsXL.EVENTS),
    INTERACTIONS("interactions", "Interactions", true, () -> QuestsXL.INTERACTIONS),
    MACROS("macros", "Macros", true, () -> QuestsXL.MACROS),
    DIALOGUES("dialogues", "Dialogues", true, () -> QuestsXL.DIALOGUES),
    ANIMATIONS("animations", "Animations", true, () -> QuestsXL.ANIMATIONS),
    BLOCKS("blocks", "Block Collections", true, () -> QuestsXL.IBCS),
    SCENERY("scenery", "Scenery", true, () -> QuestsXL.SCENERY),
    REGIONS("regions", "Regions", false, () -> QuestsXL.REGIONS),
    RESPAWNS("respawns", "Respawn Points", false, () -> QuestsXL.RESPAWNS),
    EXPLORABLES("explorables", "Explorables", false, () -> QuestsXL.EXPLORABLES),
    EXPLORATION_SETS("explorationSets", "Exploration Sets", false, () -> QuestsXL.EXPLORATION_SETS),
    LOCATIONS("locations", "Named Locations", false, () -> QuestsXL.LOCATIONS),
    GLOBAL_OBJECTIVES("globalObjectives", "Global Objectives", false, () -> QuestsXL.GLOBAL_OBJ),
    PERIODIC_QUESTS("periodicQuests", "Periodic Quests", false, () -> QuestsXL.PERIODIC_QUESTS),
    EVENT_CHAINS("eventChains", "Event chains", false, () -> pluginDataFolder("QuestsXL", "eventChains.yml")),
    INCIDENT_PATTERNS("incidentPatterns", "Incident patterns", false, () -> pluginDataFolder("QuestsXL", "incidentPatterns.yml")),
    INCIDENTS("incidents", "Incidents", false, () -> pluginDataFolder("QuestsXL", "incidents.yml")),
    PARTICIPATION_PROFILES("participationProfiles", "Participation rules", false, () -> pluginDataFolder("QuestsXL", "participationProfiles.yml")),
    WORLD_POINTS("worldPoints", "Watchtowers & Courses", false, () -> pluginDataFolder("QuestsXL", "worldPoints.yml")),
    AETHER_MOBS("aetherMobs", "Mobs", true, () -> pluginDataFolder("Aether", "creatures")),
    AETHER_CURVES("aetherCurves", "Mob Curves", false, () -> pluginDataFolder("Aether", "mob-attribute-curves.yml")),
    AETHER_SPAWNS("aetherSpawns", "Monster Camps", false, () -> pluginDataFolder("Aether", "mob-spawns.yml")),
    HEPHAESTUS_ITEMS("hephaestusItems", "Items", true, () -> pluginDataFolder("Hephaestus", "items")),
    HEPHAESTUS_UPGRADES("hephaestusUpgrades", "Item Upgrades", true, () -> pluginDataFolder("Hephaestus", "upgrades")),
    HEPHAESTUS_JOBS("hephaestusJobs", "Jobs", true, () -> pluginDataFolder("Hephaestus", "")),
    HEPHAESTUS_VANILLA_RECIPES("hephaestusVanillaRecipes", "Vanilla Recipes", true, () -> pluginDataFolder("Hephaestus", "")),
    HEPHAESTUS_JOB_RECIPES("hephaestusJobRecipes", "Job Recipes", true, () -> pluginDataFolder("Hephaestus", "recipes")),
    HEPHAESTUS_SHOPS("hephaestusShops", "Shops", true, () -> pluginDataFolder("Hephaestus", "shops")),
    HEPHAESTUS_COSMETICS("hephaestusCosmetics", "Cosmetics", false, () -> pluginDataFolder("Hephaestus", "cosmetics.yml")),
    HEPHAESTUS_SILK_DROPS("hephaestusSilkDrops", "Silk Drops", false, () -> pluginDataFolder("Hephaestus", "silk_drops.yml")),
    HEPHAESTUS_REFINING("hephaestusRefining", "Reinforcing and Orbs", false, () -> pluginDataFolder("Hephaestus", "refining.yml")),
    HEPHAESTUS_REPAIR("hephaestusRepair", "Repairs", false, () -> pluginDataFolder("Hephaestus", "repair.yml")),
    HEPHAESTUS_MATERIALS("hephaestusMaterials", "Materials", false, () -> pluginDataFolder("Hephaestus", "materials.yml")),
    HECATE_CLASSES("hecateClasses", "Classes", true, () -> pluginDataFolder("Hecate", "classes")),
    HECATE_TRAITLINES("hecateTraitlines", "Traitlines", true, () -> pluginDataFolder("Hecate", "traitlines")),
    HECATE_COMBAT("hecateCombat", "Combat Tuning", false, () -> pluginDataFolder("Hecate", "combat.yml")),
    HECATE_MASTERIES("hecateMasteries", "Masteries", false, () -> pluginDataFolder("Hecate", "masteries.yml")),
    HECATE_TRIALS("hecateTrials", "Trials", false, () -> pluginDataFolder("Hecate", "trials.yml")),
    HECATE_TRAVEL_LOOKS("hecateTravelLooks", "Travel looks", false, () -> pluginDataFolder("Hecate", "travelLooks.yml")),
    SPELLBOOK_SPELLS("spellbookSpells", "Spells", true, () -> pluginDataFolder("Spellbook", "spells")),
    SPELLBOOK_TRAITS("spellbookTraits", "Traits", true, () -> pluginDataFolder("Spellbook", "traits")),
    SPELLBOOK_EFFECTS("spellbookEffects", "Spell Effects", true, () -> pluginDataFolder("Spellbook", "effects")),
    BALANCE_PROFILES("balanceProfiles", "Balance Profiles", false, () -> new File("plugins", "docs/balance.yml")),
    FACTIONS_BUILDINGS("factionsBuildings", "Buildings", true, () -> pluginDataFolder("Factions", "buildings")),
    FACTIONS_BUILDING_TAGS("factionsBuildingTags", "Building Tags", false, () -> pluginDataFolder("Factions", "buildingTags.yml")),
    FACTIONS_PALETTES("factionsPalettes", "Build Palettes", true, () -> pluginDataFolder("Factions", "palettes")),
    FACTIONS_WAR_UPGRADES("factionsWarUpgrades", "War Upgrades", false, () -> pluginDataFolder("Factions", "war/upgrades.yml")),
    FACTIONS_LOGISTICS("factionsLogistics", "War Logistics", false, () -> pluginDataFolder("Factions", "war/logistics.yml")),
    FACTIONS_CAMPAIGN("factionsCampaign", "War Campaign", false, () -> pluginDataFolder("Factions", "war/campaign.yml")),
    FACTIONS_SCORING("factionsScoring", "War Scoring", false, () -> pluginDataFolder("Factions", "war/scoring.yml")),
    FACTIONS_OBJECTIVES("factionsObjectives", "War Objectives", false, () -> pluginDataFolder("Factions", "war/objectives.yml")),
    FACTIONS_EDICTS("factionsEdicts", "Imperial Edicts", false, () -> pluginDataFolder("Factions", "war/edicts.yml")),
    FACTIONS_POPULATION("factionsPopulation", "Alliance Balance", false, () -> pluginDataFolder("Factions", "war/population.yml")),
    FACTIONS_GEAR("factionsGear", "War Gear", false, () -> pluginDataFolder("Factions", "war/gear.yml")),
    FACTIONS_METAS("factionsMetas", "World Bosses", false, () -> pluginDataFolder("Factions", "war/metas.yml")),
    FACTIONS_LANDSTURM("factionsLandsturm", "Landsturm & Mercenaries", false, () -> pluginDataFolder("Factions", "war/landsturm.yml")),
    FACTIONS_ECONOMY("factionsEconomy", "Economy Rules", false, () -> pluginDataFolder("Factions", "war/economy.yml")),
    FACTIONS_CHARTERS("factionsCharters", "Town Charters", false, () -> pluginDataFolder("Factions", "war/charters.yml")),
    FACTIONS_QUARTER("factionsQuarter", "Capital Quarter", false, () -> pluginDataFolder("Factions", "war/quarter.yml")),
    FACTIONS_HOME("factionsHome", "Hearth & Residents", false, () -> pluginDataFolder("Factions", "home/home.yml")),
    FACTIONS_TITLES("factionsTitles", "Faction Titles", false, () -> pluginDataFolder("Factions", "titles.yml")),
    FACTIONS_HUNGER("factionsHunger", "Hunger", false, () -> pluginDataFolder("Factions", "hunger.yml")),
    FACTIONS_LIVING("factionsLiving", "Living Regions", false, () -> pluginDataFolder("Factions", "living/living.yml")),
    ARIADNE_DUNGEONS("ariadneDungeons", "Dungeons", true, () -> pluginDataFolder("Ariadne", "dungeons")),
    ARIADNE_POWERS("ariadnePowers", "Powers", false, () -> pluginDataFolder("Ariadne", "powers.yml")),
    ARIADNE_TRIALS("ariadneTrials", "Solo Trials", false, () -> pluginDataFolder("Ariadne", "trials.yml")),
    ARIADNE_CHAMBERS("ariadneChambers", "Dungeon Chambers", true, () -> pluginDataFolder("Ariadne", "chambers")),
    DAEDALUS_MODELS("daedalusModels", "Models", true, () -> pluginDataFolder("Daedalus", "models")),
    WIKI_ARTICLES("wikiArticles", "Wiki", true, () -> pluginDataFolder("Athena", "pages")),
    TRANSLATIONS("translations", "Translations", false, () -> new File("plugins"));

    private final String id;
    private final String label;
    private final boolean directory;
    private final Supplier<File> rootSupplier;

    HermesContentType(String id, String label, boolean directory, Supplier<File> rootSupplier) {
        this.id = id;
        this.label = label;
        this.directory = directory;
        this.rootSupplier = rootSupplier;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public boolean directory() {
        return directory;
    }

    public boolean visibleInWebEditor() {
        return switch (this) {
            // Chambers and scenery are built in the game.
            case ANIMATIONS, BLOCKS, SCENERY, REGIONS, RESPAWNS, EXPLORATION_SETS, LOCATIONS, FACTIONS_BUILDING_TAGS, ARIADNE_CHAMBERS -> false;
            case ARIADNE_DUNGEONS, ARIADNE_POWERS, ARIADNE_TRIALS -> Bukkit.getPluginManager().isPluginEnabled("Ariadne");
            case WIKI_ARTICLES -> Bukkit.getPluginManager().isPluginEnabled("Athena");
            default -> true;
        };
    }

    public File root() {
        return rootSupplier.get();
    }

    public String gitRootName() {
        return switch (this) {
            case QUESTS, EVENTS, INTERACTIONS, MACROS, DIALOGUES, ANIMATIONS, BLOCKS, SCENERY, REGIONS, RESPAWNS,
                    EXPLORABLES, EXPLORATION_SETS, GLOBAL_OBJECTIVES, PERIODIC_QUESTS, EVENT_CHAINS, INCIDENTS, INCIDENT_PATTERNS, PARTICIPATION_PROFILES, WORLD_POINTS -> "QuestsXL";
            case LOCATIONS -> "QuestsXL";
            case AETHER_MOBS, AETHER_CURVES, AETHER_SPAWNS -> "Aether";
            case HEPHAESTUS_ITEMS, HEPHAESTUS_UPGRADES, HEPHAESTUS_JOBS, HEPHAESTUS_VANILLA_RECIPES,
                    HEPHAESTUS_JOB_RECIPES, HEPHAESTUS_SHOPS, HEPHAESTUS_COSMETICS, HEPHAESTUS_SILK_DROPS, HEPHAESTUS_REFINING,
                    HEPHAESTUS_REPAIR, HEPHAESTUS_MATERIALS -> "Hephaestus";
            case HECATE_CLASSES, HECATE_TRAITLINES, HECATE_COMBAT, HECATE_MASTERIES, HECATE_TRIALS, HECATE_TRAVEL_LOOKS -> "Hecate";
            case SPELLBOOK_SPELLS, SPELLBOOK_TRAITS, SPELLBOOK_EFFECTS -> "Spellbook";
            case FACTIONS_BUILDINGS, FACTIONS_BUILDING_TAGS, FACTIONS_PALETTES, FACTIONS_WAR_UPGRADES, FACTIONS_LOGISTICS, FACTIONS_CAMPAIGN, FACTIONS_SCORING, FACTIONS_OBJECTIVES, FACTIONS_EDICTS, FACTIONS_POPULATION, FACTIONS_GEAR, FACTIONS_METAS, FACTIONS_LANDSTURM, FACTIONS_ECONOMY, FACTIONS_CHARTERS, FACTIONS_QUARTER, FACTIONS_HOME, FACTIONS_TITLES, FACTIONS_HUNGER, FACTIONS_LIVING -> "Factions";
            case ARIADNE_DUNGEONS, ARIADNE_POWERS, ARIADNE_TRIALS, ARIADNE_CHAMBERS -> "Ariadne";
            case DAEDALUS_MODELS -> "Daedalus";
            case WIKI_ARTICLES -> "Athena";
            case BALANCE_PROFILES, TRANSLATIONS -> "";
        };
    }

    public String gitRelativePath(String itemPath) {
        String normalized = itemPath == null ? "" : itemPath.replace('\\', '/').trim();
        return switch (this) {
            case QUESTS -> "quests/" + normalized;
            case EVENTS -> "events/" + normalized;
            case INTERACTIONS -> "interactions/" + normalized;
            case MACROS -> "macros/" + normalized;
            case DIALOGUES -> "dialogues/" + normalized;
            case GLOBAL_OBJECTIVES -> "globalObjectives.yml";
            case PERIODIC_QUESTS -> "periodicQuests.yml";
            case EVENT_CHAINS -> "eventChains.yml";
            case INCIDENTS -> "incidents.yml";
            case INCIDENT_PATTERNS -> "incidentPatterns.yml";
            case PARTICIPATION_PROFILES -> "participationProfiles.yml";
            case WORLD_POINTS -> "worldPoints.yml";
            case AETHER_MOBS -> "creatures/" + normalized;
            case AETHER_CURVES -> "mob-attribute-curves.yml";
            case AETHER_SPAWNS -> "mob-spawns.yml";
            case HEPHAESTUS_ITEMS -> "items/" + normalized;
            case HEPHAESTUS_UPGRADES -> "upgrades/" + normalized;
            case HEPHAESTUS_JOBS -> "jobs.yml";
            case HEPHAESTUS_VANILLA_RECIPES -> "vanilla_recipes.yml";
            case HEPHAESTUS_JOB_RECIPES -> {
                int hash = normalized.indexOf('#');
                yield "recipes/" + (hash >= 0 ? normalized.substring(0, hash) : normalized);
            }
            case HEPHAESTUS_SHOPS -> "shops/" + normalized;
            case HEPHAESTUS_COSMETICS -> "cosmetics.yml";
            case HEPHAESTUS_SILK_DROPS -> "silk_drops.yml";
            case HEPHAESTUS_REFINING -> "refining.yml";
            case HEPHAESTUS_REPAIR -> "repair.yml";
            case HEPHAESTUS_MATERIALS -> "materials.yml";
            case HECATE_CLASSES -> "classes/" + normalized;
            case HECATE_TRAITLINES -> "traitlines/" + normalized;
            case HECATE_COMBAT -> "combat.yml";
            case HECATE_MASTERIES -> "masteries.yml";
            case HECATE_TRIALS -> "trials.yml";
            case HECATE_TRAVEL_LOOKS -> "travelLooks.yml";
            case SPELLBOOK_SPELLS -> "spells/" + normalized;
            case SPELLBOOK_TRAITS -> "traits/" + normalized;
            case SPELLBOOK_EFFECTS -> "effects/" + normalized;
            case BALANCE_PROFILES -> "docs/balance.yml";
            case FACTIONS_BUILDINGS -> "buildings/" + normalized;
            case FACTIONS_BUILDING_TAGS -> "buildingTags.yml";
            case FACTIONS_PALETTES -> "palettes/" + normalized;
            case FACTIONS_WAR_UPGRADES -> "war/upgrades.yml";
            case FACTIONS_LOGISTICS -> "war/logistics.yml";
            case FACTIONS_CAMPAIGN -> "war/campaign.yml";
            case FACTIONS_SCORING -> "war/scoring.yml";
            case FACTIONS_OBJECTIVES -> "war/objectives.yml";
            case FACTIONS_GEAR -> "war/gear.yml";
            case FACTIONS_METAS -> "war/metas.yml";
            case FACTIONS_LANDSTURM -> "war/landsturm.yml";
            case FACTIONS_ECONOMY -> "war/economy.yml";
            case FACTIONS_CHARTERS -> "war/charters.yml";
            case FACTIONS_QUARTER -> "war/quarter.yml";
            case FACTIONS_HOME -> "home/home.yml";
            case FACTIONS_TITLES -> "titles.yml";
            case FACTIONS_HUNGER -> "hunger.yml";
            case FACTIONS_LIVING -> "living/living.yml";
            case FACTIONS_EDICTS -> "war/edicts.yml";
            case FACTIONS_POPULATION -> "war/population.yml";
            case ARIADNE_DUNGEONS -> "dungeons/" + normalized;
            case ARIADNE_POWERS -> "powers.yml";
            case ARIADNE_TRIALS -> "trials.yml";
            case ARIADNE_CHAMBERS -> "chambers/" + normalized;
            case DAEDALUS_MODELS -> "models/" + normalized;
            case WIKI_ARTICLES -> "pages/" + normalized;
            case TRANSLATIONS -> normalized;
            case ANIMATIONS -> "animations/" + normalized;
            case BLOCKS -> "blocks/" + normalized;
            case SCENERY -> "scenery/" + normalized;
            case REGIONS -> "regions.yml";
            case RESPAWNS -> "respawnPoints.yml";
            case EXPLORABLES -> "explorables.yml";
            case EXPLORATION_SETS -> "explorationSets.yml";
            case LOCATIONS -> "locations.yml";
        };
    }

    public String gitPath(String itemPath) {
        String root = gitRootName();
        String relative = gitRelativePath(itemPath);
        return root.isBlank() ? relative : root + "/" + relative;
    }

    public static HermesContentType byId(String id) {
        for (HermesContentType type : values()) {
            if (type.id.equalsIgnoreCase(id)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown content type: " + id);
    }

    public String defaultFileName() {
        return id.toLowerCase(Locale.ROOT) + ".yml";
    }

    private static File pluginDataFolder(String pluginName, String child) {
        Plugin plugin = Bukkit.getPluginManager().getPlugin(pluginName);
        File root = plugin == null ? new File("plugins", pluginName) : plugin.getDataFolder();
        return new File(root, child);
    }
}
