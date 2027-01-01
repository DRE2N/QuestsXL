package de.erethon.hermes;

import de.erethon.hecate.Hecate;
import de.erethon.aether.Aether;
import de.erethon.factions.Factions;
import de.erethon.hephaestus.refining.RefiningConfig;
import de.erethon.hephaestus.repair.RepairConfig;
import de.erethon.hephaestus.supplies.ItemBonus;
import de.erethon.hephaestus.Hephaestus;
import de.erethon.hephaestus.blocks.HBlockLibrary;
import de.erethon.hephaestus.cosmetics.CosmeticWardrobe;
import de.erethon.hephaestus.crafting.VanillaRecipe;
import de.erethon.hephaestus.items.BlockDropEntry;
import de.erethon.hephaestus.items.upgrades.HItemUpgrade;
import de.erethon.hephaestus.jobs.HJob;
import de.erethon.hephaestus.jobs.crafting.JobRecipe;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.content.ContentCompilation;
import de.erethon.questsxl.content.ContentCompiler;
import de.erethon.questsxl.content.ContentDiagnostic;
import de.erethon.questsxl.content.ContentKind;
import de.erethon.questsxl.content.ContentSource;
import de.erethon.questsxl.content.DiagnosticSeverity;
import de.erethon.questsxl.content.PublishResult;
import de.erethon.questsxl.content.SavedProgress;
import de.erethon.questsxl.livingworld.worldpoints.WorldPointsConfig;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

public class HermesContentService {

    private static final DateTimeFormatter BACKUP_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final Hermes plugin;
    private final QuestsXL qxl;
    private final Path draftRoot;
    private final HermesDrafts drafts;
    private static final long INDEX_MILLIS = 60_000;
    private final Path backupRoot;
    private final ContentCompiler qxlCompiler = new ContentCompiler();
    private final HermesContentCounts counts = new HermesContentCounts(
            Arrays.stream(HermesContentType.values()).filter(type -> type.visibleInWebEditor() && type.directory()).toList(),
            this::countItems, ForkJoinPool.commonPool());
    private final ContentNames names = new ContentNames();
    private List<Map<String, String>> index = List.of();
    private long indexedAt;
    private final ContentUses uses = new ContentUses();
    private final PublishedBundles bundles;
    private final GentleReloads reloads;

    public HermesContentService(Hermes plugin) {
        this.plugin = plugin;
        this.qxl = QuestsXL.get();
        this.draftRoot = plugin.getDataFolder().toPath().resolve("web-drafts");
        this.drafts = new HermesDrafts(draftRoot);
        this.backupRoot = plugin.getDataFolder().toPath().resolve("web-backups");
        this.bundles = new PublishedBundles(plugin.getDataFolder().toPath().resolve("bundles"));
        this.reloads = new GentleReloads(plugin, this::reloadByKey);
        counts.refreshIfOutdated();
    }

    public List<Map<String, Object>> listTypes() {
        counts.refreshIfOutdated();
        List<Map<String, Object>> result = new ArrayList<>();
        for (HermesContentType type : HermesContentType.values()) {
            if (!type.visibleInWebEditor()) {
                continue;
            }
            Map<String, Object> dto = new LinkedHashMap<>();
            dto.put("id", type.id());
            dto.put("label", type.label());
            dto.put("directory", type.directory());
            counts.get(type).ifPresent(count -> dto.put("count", count));
            result.add(dto);
        }
        return result;
    }

    public CompletableFuture<List<Map<String, Object>>> reloadAfterGitPull() {
        CompletableFuture<List<Map<String, Object>>> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            List<Map<String, Object>> issues = new ArrayList<>();
            issues.addAll(reloadAether());
            issues.addAll(reloadAllHephaestusContent());
            issues.addAll(reloadHecate());
            issues.addAll(reloadAriadne());
            issues.addAll(reloadWiki());
            issues.addAll(reloadFactionsBuildings());
            issues.addAll(reloadFactionsBuildingTags());
            issues.addAll(reloadFactionsPalettes());
            issues.addAll(reloadFactionsWarUpgrades());
            issues.addAll(reloadFactionsLogistics());
            issues.addAll(reloadFactionsCampaign());
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_SCORING));
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_OBJECTIVES));
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_EDICTS));
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_POPULATION));
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_GEAR));
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_METAS));
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_LANDSTURM));
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_ECONOMY));
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_CHARTERS));
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_QUARTER));
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_HOME));
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_TITLES));
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_HUNGER));
            issues.addAll(reloadFactionsWarConfig(HermesContentType.FACTIONS_LIVING));
            publishQxlContent().thenAccept(loaded -> {
                issues.addAll(loaded.errors());
                issues.addAll(notInUse(loaded.content()));
                future.complete(issues);
            });
        });
        return future;
    }

    public List<Map<String, Object>> listItems(HermesContentType type) throws IOException {
        List<Map<String, Object>> items = readItems(type);
        counts.set(type, items.size());
        return items;
    }

    /** Everything that can be opened in the editor, for the search across all types. */
    public synchronized List<Map<String, String>> index() throws IOException {
        if (System.currentTimeMillis() - indexedAt < INDEX_MILLIS) return index;
        List<Map<String, String>> result = new ArrayList<>();
        for (HermesContentType type : HermesContentType.values()) {
            if (!type.visibleInWebEditor() || !type.directory()) continue;
            for (Map<String, Object> item : readItems(type)) {
                Map<String, String> entry = new LinkedHashMap<>();
                for (String key : List.of("type", "path", "id", "name")) {
                    if (item.get(key) != null) entry.put(key, String.valueOf(item.get(key)));
                }
                result.add(entry);
            }
        }
        index = result;
        indexedAt = System.currentTimeMillis();
        return result;
    }

    private int countItems(HermesContentType type) throws IOException {
        if (isVirtualHephaestusType(type)) {
            return listVirtualHephaestusItems(type).size();
        }
        if (type == HermesContentType.WIKI_ARTICLES) {
            return wiki().ids().size();
        }
        Path root = requireRoot(type);
        if (!Files.exists(root)) {
            return 0;
        }
        try (var files = contentFiles(type, root)) {
            return Math.toIntExact(files.count());
        }
    }

    private static Stream<Path> contentFiles(HermesContentType type, Path root) throws IOException {
        return Files.find(root, Integer.MAX_VALUE, (path, attributes) -> attributes.isRegularFile() && matchesContentExtension(type, path));
    }

    private List<Map<String, Object>> readItems(HermesContentType type) throws IOException {
        if (type == HermesContentType.TRANSLATIONS) {
            return listTranslationItems();
        }
        if (isVirtualHephaestusType(type)) {
            return listVirtualHephaestusItems(type);
        }
        if (type == HermesContentType.WIKI_ARTICLES) {
            return listWikiArticles();
        }
        List<Map<String, Object>> result = new ArrayList<>();
        if (!type.directory()) {
            File root = type.root();
            result.add(itemDto(type, root.getName(), root.toPath(), Files.exists(root.toPath())));
            return result;
        }
        Path root = requireRoot(type);
        if (!Files.exists(root)) {
            Files.createDirectories(root);
        }
        try (var stream = contentFiles(type, root)) {
            stream.sorted(Comparator.comparing(path -> root.relativize(path).toString()))
                    .forEach(path -> result.add(itemDto(type, normalize(root.relativize(path)), path, true)));
        }
        names.addTo(root, result);
        return result;
    }

    public Map<String, Object> read(HermesContentType type, String itemPath) throws IOException {
        if (type == HermesContentType.TRANSLATIONS) {
            return readTranslations(itemPath);
        }
        if (isVirtualHephaestusType(type)) {
            return readVirtualHephaestus(type, itemPath);
        }
        if (type == HermesContentType.WIKI_ARTICLES) {
            String id = WikiArticles.id(itemPath);
            if (wiki().files(id).isEmpty()) {
                throw new IllegalArgumentException("Wiki article does not exist: " + id);
            }
            return Map.of("type", type.id(), "path", displayPath(type, itemPath), "yaml", WikiArticles.toYaml(wiki().read(id)),
                    "exists", true, "draft", readDraft(type, itemPath));
        }
        Path path = resolveContentPath(type, itemPath, false);
        String yaml = Files.exists(path) ? Files.readString(path, StandardCharsets.UTF_8) : "";
        return Map.of(
                "type", type.id(),
                "path", displayPath(type, itemPath),
                "yaml", yaml,
                "exists", Files.exists(path),
                "draft", readDraft(type, itemPath)
        );
    }

    /** The published file with its draft. A new file has only a draft, and its published text is empty. */
    public Map<String, Object> readForEditing(HermesContentType type, String itemPath) throws IOException {
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            result.putAll(read(type, itemPath));
        } catch (IllegalArgumentException exception) {
            Map<String, Object> draft = readDraft(type, itemPath);
            if (!Boolean.TRUE.equals(draft.get("exists"))) throw exception;
            result.putAll(Map.of("type", type.id(), "path", displayPath(type, itemPath), "yaml", "", "exists", false, "draft", draft));
        }
        result.put("version", versionOf(result));
        return result;
    }

    private static String versionOf(Map<String, Object> read) {
        return Boolean.FALSE.equals(read.get("exists")) ? HermesDrafts.MISSING : HermesDrafts.version(String.valueOf(read.get("yaml")));
    }

    private String liveVersion(HermesContentType type, String itemPath) throws IOException {
        try {
            return versionOf(read(type, itemPath));
        } catch (IllegalArgumentException missing) {
            return HermesDrafts.MISSING;
        }
    }

    public List<Map<String, Object>> listDrafts() throws IOException {
        List<Map<String, Object>> result = new ArrayList<>();
        for (HermesDrafts.Draft draft : drafts.list()) {
            HermesContentType type;
            String live;
            try {
                type = HermesContentType.byId(draft.type());
                live = liveVersion(type, draft.path());
            } catch (IllegalArgumentException unknown) {
                continue;
            }
            Map<String, Object> dto = draftDto(draft);
            dto.put("type", type.id());
            dto.put("path", displayPath(type, draft.path()));
            dto.put("isNew", live.isEmpty());
            dto.put("outdated", draft.baseVersion() != null && !draft.baseVersion().equals(live));
            result.add(dto);
        }
        return result;
    }

    /**
     * @param author the player who saves it
     * @param baseVersion the published version the draft is based on, null if unknown
     * @param knownDraftVersion the draft the author has seen, null to replace whatever is there
     */
    public Map<String, Object> saveDraft(HermesContentType type, String itemPath, String yaml, String author,
                                         String baseVersion, String knownDraftVersion) throws IOException {
        ValidationResult validation = validateYaml(yaml);
        String relative = draftFile(type, itemPath);
        HermesDrafts.Draft conflict = drafts.save(type.id(), relative, displayPath(type, itemPath), yaml, author,
                baseVersion == null ? liveVersion(type, itemPath) : baseVersion, knownDraftVersion);
        if (conflict != null) {
            return Map.of("success", false, "valid", validation.valid(), "errors", List.of(), "conflict", draftConflict(conflict));
        }
        return Map.of(
                "success", true,
                "valid", validation.valid(),
                "errors", validation.errors(),
                "version", HermesDrafts.version(yaml),
                "draftPath", type.id() + "/" + relative
        );
    }

    /** @return the conflict if somebody saved another draft in the meantime */
    public Map<String, Object> discardDraft(HermesContentType type, String itemPath, String knownDraftVersion) throws IOException {
        HermesDrafts.Draft existing = drafts.read(type.id(), draftFile(type, itemPath));
        if (HermesDrafts.isUnseen(existing, null, knownDraftVersion)) {
            return Map.of("success", false, "conflict", draftConflict(existing));
        }
        drafts.delete(type.id(), draftFile(type, itemPath));
        return Map.of("success", true);
    }

    private static Map<String, Object> draftConflict(HermesDrafts.Draft draft) {
        Map<String, Object> conflict = draftDto(draft);
        conflict.put("kind", "draft");
        conflict.put("yaml", draft.yaml());
        return conflict;
    }

    private static Map<String, Object> draftDto(HermesDrafts.Draft draft) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("author", draft.author());
        dto.put("updatedAt", draft.updatedAt());
        dto.put("version", draft.version());
        if (draft.baseVersion() != null) dto.put("baseVersion", draft.baseVersion());
        return dto;
    }

    /** Finds changes of others that publishing would drop. Null versions are not checked. */
    private Map<String, Object> publishConflict(HermesContentType type, String itemPath, String yaml, String baseVersion,
                                                String draftVersion) throws IOException {
        if (baseVersion != null) {
            String live = liveVersion(type, itemPath);
            if (!live.equals(baseVersion) && !live.equals(HermesDrafts.version(yaml))) {
                Map<String, Object> conflict = new LinkedHashMap<>();
                conflict.put("kind", "published");
                conflict.put("version", live);
                conflict.put("yaml", live.isEmpty() ? "" : String.valueOf(read(type, itemPath).get("yaml")));
                return conflict;
            }
        }
        HermesDrafts.Draft draft = drafts.read(type.id(), draftFile(type, itemPath));
        return HermesDrafts.isUnseen(draft, yaml, draftVersion) ? draftConflict(draft) : null;
    }

    public Map<String, Object> validate(HermesContentType type, String itemPath, String yaml) {
        ValidationResult syntax = validateYaml(yaml);
        if (!syntax.valid()) {
            return Map.of("valid", false, "errors", syntax.errors());
        }
        if (isQxlScriptContent(type)) {
            QxlOverlay overlay = validateQxlOverlay(type, itemPath, yaml);
            ContentCompilation compilation = overlay.compilation();
            String source = qxlSourcePath(type, itemPath);
            List<Map<String, Object>> errors = qxlOverlayErrors(overlay, type, itemPath);
            List<Map<String, Object>> warnings = objectiveNotes(qxlDiagnostics(compilation, DiagnosticSeverity.WARNING, source), yaml);
            List<Map<String, String>> usedBy = new ArrayList<>();
            List<Map<String, String>> references = new ArrayList<>();
            compilation.snapshot().ifPresent(snapshot -> {
                for (var ref : snapshot.symbolGraph().references()) {
                    var entry = Map.of("source", ref.source(), "path", ref.path(), "target", ref.targetId(),
                            "kind", ref.targetKind().name().toLowerCase(java.util.Locale.ROOT));
                    if (ref.source().equals(source)) references.add(entry);
                    if (ref.targetKind() == qxlKind(type) && ref.targetId().equalsIgnoreCase(idFromPath(itemPath))) usedBy.add(entry);
                }
            });
            return Map.of("valid", errors.isEmpty(), "errors", errors, "warnings", warnings,
                    "references", references, "usedBy", usedBy);
        }
        List<Map<String, Object>> warnings = new ArrayList<>();
        if (type == HermesContentType.AETHER_MOBS) {
            BalanceValidation balanceValidation = validateAetherBalance(itemPath, yaml);
            if (!balanceValidation.errors().isEmpty()) {
                return Map.of("valid", false, "errors", balanceValidation.errors(),
                        "warnings", balanceValidation.warnings());
            }
            warnings.addAll(balanceValidation.warnings());
        }
        if (type == HermesContentType.BALANCE_PROFILES) {
            BalanceValidation balanceValidation = validateBalanceProfiles(yaml);
            if (!balanceValidation.errors().isEmpty()) {
                return Map.of("valid", false, "errors", balanceValidation.errors(),
                        "warnings", balanceValidation.warnings());
            }
            warnings.addAll(balanceValidation.warnings());
        }
        if ((type == HermesContentType.QUESTS || type == HermesContentType.EVENTS) && !yaml.contains("stages:")) {
            warnings.add(error("Missing stages", "Quest and event files usually need a stages section.", displayPath(type, itemPath)));
        }
        if (type == HermesContentType.INTERACTIONS && !yaml.contains("objectives:")) {
            warnings.add(error("Missing objectives", "Interaction files usually define objectives.", displayPath(type, itemPath)));
        }
        if (type == HermesContentType.TRANSLATIONS) {
            TranslationValidation translationValidation = validateTranslations(itemPath, yaml);
            if (!translationValidation.errors().isEmpty()) {
                return Map.of("valid", false, "errors", translationValidation.errors());
            }
            warnings.addAll(translationValidation.warnings());
        }
        if (type == HermesContentType.HEPHAESTUS_ITEMS) {
            ValidationResult itemValidation = validateHephaestusItem(yaml);
            if (!itemValidation.valid()) {
                return Map.of("valid", false, "errors", itemValidation.errors());
            }
        }
        if (isHephaestusContent(type)) {
            ValidationResult hephaestusValidation = validateHephaestusContent(type, itemPath, yaml);
            if (!hephaestusValidation.valid()) {
                return Map.of("valid", false, "errors", hephaestusValidation.errors());
            }
            warnings.addAll(hephaestusValidation.errors());
        }
        if (type == HermesContentType.FACTIONS_BUILDINGS) {
            ValidationResult buildingValidation = validateFactionsBuilding(itemPath, yaml);
            if (!buildingValidation.valid()) {
                return Map.of("valid", false, "errors", buildingValidation.errors());
            }
            warnings.addAll(buildingValidation.errors());
        }
        if (type == HermesContentType.FACTIONS_PALETTES) {
            ValidationResult paletteValidation = validateFactionsPalette(itemPath, yaml);
            if (!paletteValidation.valid()) {
                return Map.of("valid", false, "errors", paletteValidation.errors());
            }
        }
        if (type == HermesContentType.FACTIONS_WAR_UPGRADES) {
            ValidationResult upgradeValidation = validateFactionsWarUpgrades(itemPath, yaml);
            if (!upgradeValidation.valid()) {
                return Map.of("valid", false, "errors", upgradeValidation.errors());
            }
        }
        if (isFactionsWarConfig(type)) {
            ValidationResult logisticsValidation = validateFactionsWarConfig(type, itemPath, yaml);
            if (!logisticsValidation.valid()) {
                return Map.of("valid", false, "errors", logisticsValidation.errors());
            }
        }
        if (type == HermesContentType.AETHER_SPAWNS) {
            return validateMobSpawns(itemPath, yaml, Set.of());
        }
        if (type == HermesContentType.ARIADNE_DUNGEONS || type == HermesContentType.ARIADNE_POWERS || type == HermesContentType.ARIADNE_TRIALS) {
            ValidationResult dungeonValidation = validateDungeons(type, itemPath, yaml, false);
            if (!dungeonValidation.valid()) {
                return Map.of("valid", false, "errors", dungeonValidation.errors());
            }
        }
        if (type == HermesContentType.WIKI_ARTICLES) {
            return validateWikiArticle(itemPath, yaml);
        }
        return Map.of("valid", true, "errors", List.of(), "warnings", warnings);
    }

    private BalanceValidation validateAetherBalance(String itemPath, String yaml) {
        YamlConfiguration configuration = new YamlConfiguration();
        try {
            configuration.loadFromString(yaml);
        } catch (InvalidConfigurationException exception) {
            return new BalanceValidation(List.of(exceptionError("Invalid mob YAML", exception, itemPath)), List.of());
        }
        List<Map<String, Object>> errors = new ArrayList<>();
        List<Map<String, Object>> warnings = new ArrayList<>();
        validateAetherAttributeSection(configuration.getConfigurationSection("attributes"),
                "attributes", itemPath, errors, warnings);
        ConfigurationSection leveling = configuration.getConfigurationSection("leveling");
        if (leveling != null) {
            for (String level : leveling.getKeys(false)) {
                validateAetherAttributeSection(leveling.getConfigurationSection(level + ".attributes"),
                        "leveling." + level + ".attributes", itemPath, errors, warnings);
            }
        }
        for (String problem : de.erethon.aether.combat.BreakbarSettings.validate(configuration.getConfigurationSection("boss.breakbar"))) {
            errors.add(error("Invalid boss breakbar", problem, itemPath));
        }
        for (String problem : de.erethon.aether.combat.BlowWarnings.validate(configuration)) {
            errors.add(error("Invalid marks of blows", problem, itemPath));
        }
        for (String problem : de.erethon.aether.combat.MobSettingsRegistry.validate(configuration)) {
            errors.add(error("Invalid settings of this mob", problem, itemPath));
        }
        for (String problem : de.erethon.aether.creature.moves.Move.validate(configuration)) {
            errors.add(error("Invalid special attack", problem, itemPath));
        }
        double modelScale = configuration.getDouble("modelScale", 1);
        if (modelScale < 0.1 || modelScale > 10) {
            errors.add(error("Invalid model size", "The size of the model must be from 10 % to 1000 %.", itemPath));
        }
        String rank = configuration.getString("rank");
        if (rank != null && Bukkit.getPluginManager().getPlugin("Aether") instanceof Aether aether
                && aether.isEnabled() && !aether.getMobRanks().hasRank(rank)) {
            errors.add(error("Unknown mob rank", "Rank '" + rank + "' is not defined in Mob Curves.", itemPath));
        }
        String weakness = configuration.getString("weakness");
        if (weakness != null && de.erethon.aether.combat.Weakness.byName(weakness) == null) {
            errors.add(error("Unknown weakness", "'" + weakness + "' is not an element. Use fire, water, earth or air.", itemPath));
        }
        String style = configuration.getString("fightingStyle");
        if (style != null && de.erethon.aether.ai.tactics.FightingStyle.byName(style) == null) {
            errors.add(error("Unknown fighting style", "'" + style + "' is not a fighting style. Use beast, raider, soldier or mindless.", itemPath));
        }
        int nearest = de.erethon.aether.creature.NPCData.MIN_CHASE_DISTANCE;
        int farthest = de.erethon.aether.creature.NPCData.MAX_CHASE_DISTANCE;
        if (configuration.contains("chaseDistance") && !(configuration.get("chaseDistance") instanceof Integer distance && distance >= nearest && distance <= farthest)) {
            errors.add(error("Invalid chase distance", "Mobs can follow players for " + nearest + " to " + farthest + " blocks.", itemPath));
        }
        return new BalanceValidation(errors, warnings);
    }

    private void validateAetherAttributeSection(ConfigurationSection attributes, String field, String itemPath,
                                                List<Map<String, Object>> errors,
                                                List<Map<String, Object>> warnings) {
        if (attributes == null) {
            return;
        }
        Set<String> ids = new LinkedHashSet<>();
        for (String key : attributes.getKeys(false)) {
            ConfigurationSection attribute = attributes.getConfigurationSection(key);
            if (attribute == null) {
                continue;
            }
            String id = attribute.getString("id", "");
            if (!id.isBlank() && !ids.add(id.toLowerCase(java.util.Locale.ROOT))) {
                warnings.add(error("Duplicate mob attribute",
                        field + " contains '" + id + "' more than once; the later entry may replace the earlier value.",
                        itemPath));
            }
            if (attribute.contains("min") && attribute.contains("max")
                    && attribute.getDouble("min") > attribute.getDouble("max")) {
                errors.add(error("Invalid mob attribute range",
                        field + "." + key + " has min greater than max.", itemPath));
            }
        }
    }

    private BalanceValidation validateBalanceProfiles(String yaml) {
        YamlConfiguration configuration = new YamlConfiguration();
        try {
            configuration.loadFromString(yaml);
        } catch (InvalidConfigurationException exception) {
            return new BalanceValidation(List.of(exceptionError("Invalid balance profile YAML", exception,
                    "docs/balance.yml")), List.of());
        }
        List<Map<String, Object>> errors = new ArrayList<>();
        List<Map<String, Object>> warnings = new ArrayList<>();
        if (configuration.getInt("version", 0) != 1) {
            errors.add(error("Unsupported balance profile version",
                    "docs/balance.yml must declare version: 1.", "docs/balance.yml"));
        }
        ConfigurationSection profiles = configuration.getConfigurationSection("profiles");
        if (profiles == null || profiles.getKeys(false).isEmpty()) {
            errors.add(error("Missing balance profiles",
                    "Define at least one profile under profiles.", "docs/balance.yml"));
            return new BalanceValidation(errors, warnings);
        }
        for (String id : profiles.getKeys(false)) {
            ConfigurationSection profile = profiles.getConfigurationSection(id);
            if (profile == null) {
                continue;
            }
            if (profile.getInt("level", 0) < 1) {
                errors.add(error("Invalid balance profile level",
                        "Profile '" + id + "' must use a level of at least 1.", "docs/balance.yml"));
            }
            for (String side : List.of("pvp", "pve")) {
                ConfigurationSection attributes = profile.getConfigurationSection(side + ".caster.attributes");
                if (attributes == null || attributes.getKeys(false).isEmpty()) {
                    warnings.add(error("Incomplete balance profile",
                            "Profile '" + id + "' has no " + side + " caster attributes.", "docs/balance.yml"));
                    continue;
                }
                for (String attribute : attributes.getKeys(false)) {
                    if (!attributes.isDouble(attribute) && !attributes.isInt(attribute)) {
                        errors.add(error("Invalid balance profile attribute",
                                id + "." + side + ".caster.attributes." + attribute + " must be numeric.",
                                "docs/balance.yml"));
                    }
                }
            }
        }
        return new BalanceValidation(errors, warnings);
    }

    public CompletableFuture<Map<String, Object>> publish(HermesContentType type, String itemPath, String yaml) {
        ValidationResult validation = validateYaml(yaml);
        if (!validation.valid()) {
            return CompletableFuture.completedFuture(Map.of("success", false, "errors", validation.errors()));
        }
        if (isQxlScriptContent(type)) {
            List<Map<String, Object>> errors = qxlOverlayErrors(validateQxlOverlay(type, itemPath, yaml), type, itemPath);
            if (!errors.isEmpty()) {
                return CompletableFuture.completedFuture(Map.of("success", false, "errors", errors));
            }
        }
        if (type == HermesContentType.TRANSLATIONS) {
            TranslationValidation translationValidation = validateTranslations(itemPath, yaml);
            if (!translationValidation.errors().isEmpty()) {
                return CompletableFuture.completedFuture(Map.of("success", false, "errors", translationValidation.errors()));
            }
            return publishTranslations(itemPath, yaml);
        }
        if (type == HermesContentType.HEPHAESTUS_ITEMS) {
            ValidationResult itemValidation = validateHephaestusItem(yaml);
            if (!itemValidation.valid()) {
                return CompletableFuture.completedFuture(Map.of("success", false, "errors", itemValidation.errors()));
            }
        }
        if (isHephaestusContent(type)) {
            ValidationResult hephaestusValidation = validateHephaestusContent(type, itemPath, yaml);
            if (!hephaestusValidation.valid()) {
                return CompletableFuture.completedFuture(Map.of("success", false, "errors", hephaestusValidation.errors()));
            }
        }
        if (type == HermesContentType.FACTIONS_BUILDINGS) {
            ValidationResult buildingValidation = validateFactionsBuilding(itemPath, yaml);
            if (!buildingValidation.valid()) {
                return CompletableFuture.completedFuture(Map.of("success", false, "errors", buildingValidation.errors()));
            }
        }
        if (type == HermesContentType.FACTIONS_PALETTES) {
            ValidationResult paletteValidation = validateFactionsPalette(itemPath, yaml);
            if (!paletteValidation.valid()) {
                return CompletableFuture.completedFuture(Map.of("success", false, "errors", paletteValidation.errors()));
            }
        }
        if (type == HermesContentType.FACTIONS_WAR_UPGRADES) {
            ValidationResult upgradeValidation = validateFactionsWarUpgrades(itemPath, yaml);
            if (!upgradeValidation.valid()) {
                return CompletableFuture.completedFuture(Map.of("success", false, "errors", upgradeValidation.errors()));
            }
        }
        if (isFactionsWarConfig(type)) {
            ValidationResult logisticsValidation = validateFactionsWarConfig(type, itemPath, yaml);
            if (!logisticsValidation.valid()) {
                return CompletableFuture.completedFuture(Map.of("success", false, "errors", logisticsValidation.errors()));
            }
        }
        if (type == HermesContentType.ARIADNE_DUNGEONS || type == HermesContentType.ARIADNE_POWERS || type == HermesContentType.ARIADNE_TRIALS) {
            ValidationResult dungeonValidation = validateDungeons(type, itemPath, yaml, true);
            if (!dungeonValidation.valid()) {
                return CompletableFuture.completedFuture(Map.of("success", false, "errors", dungeonValidation.errors()));
            }
        }
        if (type == HermesContentType.AETHER_MOBS || type == HermesContentType.AETHER_SPAWNS || type == HermesContentType.BALANCE_PROFILES) {
            Map<String, Object> balanceValidation = validate(type, itemPath, yaml);
            if (!Boolean.TRUE.equals(balanceValidation.get("valid"))) {
                return CompletableFuture.completedFuture(Map.of("success", false,
                        "errors", validationMessages(balanceValidation, "errors")));
            }
        }
        if (type == HermesContentType.WIKI_ARTICLES) {
            List<Map<String, Object>> problems = validationMessages(validateWikiArticle(itemPath, yaml), "errors");
            if (!problems.isEmpty()) {
                return CompletableFuture.completedFuture(Map.of("success", false, "errors", problems));
            }
        }
        CompletableFuture<Map<String, Object>> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                writeBatch(List.of(new BatchItem(type, itemPath, yaml)), List.of(), "", "").thenAccept(written -> {
                    List<Map<String, Object>> rows = validationMessages(written, "files");
                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("success", !rows.isEmpty() && Boolean.TRUE.equals(rows.getFirst().get("success")));
                    result.put("errors", written.get("errors"));
                    result.put("path", displayPath(type, itemPath));
                    if (written.containsKey("waiting")) result.put("waiting", written.get("waiting"));
                    if (written.containsKey("content")) result.put("content", written.get("content"));
                    future.complete(result);
                }).exceptionally(failure -> {
                    future.completeExceptionally(failure);
                    return null;
                });
            } catch (Throwable e) {
                future.complete(Map.of("success", false, "errors", List.of(exceptionError("Publish failed", e, displayPath(type, itemPath)))));
            }
        });
        return future;
    }

    public CompletableFuture<Map<String, Object>> publishBatch(List<Map<String, String>> items) {
        return publishBatch(items, List.of(), "", "");
    }

    /**
     * Publishes all files or none of them.
     *
     * @param deletions files to remove together with it
     * @param restored  the bundle that this takes back, or empty
     */
    private CompletableFuture<Map<String, Object>> publishBatch(List<Map<String, String>> items, List<PublishedBundles.Change> deletions, String author, String restored) {
        List<BatchItem> batchItems = new ArrayList<>();
        List<Map<String, Object>> fileResults = new ArrayList<>();
        Set<String> newMobs = mobIds(items.stream().filter(item -> HermesContentType.AETHER_MOBS.id().equalsIgnoreCase(item.get("type")))
                .map(item -> item.getOrDefault("path", "")));
        for (Map<String, String> item : items) {
            HermesContentType type;
            String path = item.getOrDefault("path", "");
            String yaml = item.getOrDefault("yaml", "");
            try {
                type = HermesContentType.byId(item.getOrDefault("type", ""));
            } catch (Throwable e) {
                Map<String, Object> result = fileResult(item.getOrDefault("type", ""), path, false, List.of(exceptionError("Invalid content type", e, path)));
                fileResults.add(result);
                continue;
            }
            List<Map<String, Object>> validationErrors = isQxlScriptContent(type)
                    ? validateYaml(yaml).errors() : validateForPublish(type, path, yaml, newMobs);
            if (!validationErrors.isEmpty()) {
                fileResults.add(fileResult(type.id(), displayPathSafe(type, path), false, validationErrors));
                continue;
            }
            batchItems.add(new BatchItem(type, path, yaml, item.get("baseVersion"), item.get("draftVersion")));
        }
        List<BatchItem> qxlItems = new ArrayList<>(batchItems.stream()
                .filter(item -> isQxlScriptContent(item.type())).toList());
        boolean rejectedQxlItem;
        do {
            rejectedQxlItem = false;
            if (qxlItems.isEmpty()) break;
            QxlOverlay overlay = validateQxlOverlays(qxlItems);
            List<Map<String, Object>> globalErrors = qxlDiagnostics(overlay.compilation(), DiagnosticSeverity.ERROR, "batch");
            if (!globalErrors.isEmpty()) {
                for (BatchItem item : qxlItems) {
                    fileResults.add(fileResult(item.type().id(), displayPathSafe(item.type(), item.path()),
                            false, globalErrors));
                }
                batchItems.removeAll(qxlItems);
                qxlItems.clear();
                break;
            }
            for (BatchItem item : List.copyOf(qxlItems)) {
                List<Map<String, Object>> itemErrors = qxlOverlayErrors(overlay, item.type(), item.path());
                if (itemErrors.isEmpty()) continue;
                fileResults.add(fileResult(item.type().id(), displayPathSafe(item.type(), item.path()),
                        false, itemErrors));
                qxlItems.remove(item);
                batchItems.remove(item);
                rejectedQxlItem = true;
            }
            // Recompile the remaining overlay set against the unchanged live versions of rejected files.
            // This catches valid-looking files whose references only resolved through a rejected new file.
        } while (rejectedQxlItem);
        if (!fileResults.isEmpty()) return CompletableFuture.completedFuture(refused(fileResults, batchItems));
        CompletableFuture<Map<String, Object>> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                writeBatch(batchItems, deletions, author, restored).thenAccept(future::complete).exceptionally(failure -> {
                    future.completeExceptionally(failure);
                    return null;
                });
            } catch (Throwable e) {
                future.complete(Map.of("success", false, "files", fileResults, "reloads", List.of(), "errors", List.of(exceptionError("Batch publish failed", e, "Hermes"))));
            }
        });
        return future;
    }

    /** Files without an error of their own are held back, because they could need those that have one. */
    private Map<String, Object> refused(List<Map<String, Object>> fileResults, List<BatchItem> held) {
        for (BatchItem item : held) {
            Map<String, Object> result = fileResult(item.type().id(), displayPathSafe(item.type(), item.path()), false, List.of());
            result.put("held", true);
            fileResults.add(result);
        }
        return Map.of("success", false, "files", fileResults, "reloads", List.of(),
                "errors", fileResults.stream().flatMap(result -> validationMessages(result, "errors").stream()).toList());
    }

    /** Completes on the main thread, once the server uses the files or knows that it has to wait. */
    private CompletableFuture<Map<String, Object>> writeBatch(List<BatchItem> items, List<PublishedBundles.Change> deletions, String author, String restored) throws IOException {
        List<Map<String, Object>> fileResults = new ArrayList<>();
        List<BatchItem> held = new ArrayList<>();
        for (BatchItem item : items) {
            Map<String, Object> conflict = publishConflict(item.type(), item.path(), item.yaml(), item.baseVersion(), item.draftVersion());
            if (conflict == null) {
                held.add(item);
                continue;
            }
            String path = displayPathSafe(item.type(), item.path());
            Map<String, Object> refused = fileResult(item.type().id(), path, false, List.of(error("Changed by somebody else",
                    "This file changed since you opened it. Compare both versions before you publish.", path)));
            refused.put("conflict", conflict);
            fileResults.add(refused);
        }
        if (!fileResults.isEmpty()) return CompletableFuture.completedFuture(refused(fileResults, held));

        List<PublishedBundles.Change> changes = new ArrayList<>();
        List<HermesDrafts.Draft> dropped = new ArrayList<>();
        Set<String> reloadGroups = new LinkedHashSet<>();
        String bundle;
        try {
            for (BatchItem item : items) {
                String before = liveYaml(item.type(), item.path());
                HermesDrafts.Draft draft = drafts.read(item.type().id(), draftFile(item.type(), item.path()));
                if (draft != null) dropped.add(draft);
                changes.add(new PublishedBundles.Change(item.type().id(), item.path(), before, item.yaml()));
                PublishWriteResult writeResult = publishWithoutReload(item.type(), item.path(), item.yaml());
                // Some types are not written exactly as they came.
                changes.set(changes.size() - 1, new PublishedBundles.Change(item.type().id(), item.path(), before, liveYaml(item.type(), item.path())));
                if (item.draftVersion() != null) drafts.delete(item.type().id(), draftFile(item.type(), item.path()));
                reloadGroups.add(reloadKey(item.type(), item.path()));
                fileResults.add(fileResult(item.type().id(), writeResult.path(), true, writeResult.errors()));
            }
            for (PublishedBundles.Change deletion : deletions) {
                HermesContentType type = HermesContentType.byId(deletion.type());
                changes.add(new PublishedBundles.Change(deletion.type(), deletion.path(), deletion.after(), null));
                removeLive(type, deletion.path());
                reloadGroups.add(reloadKey(type, deletion.path()));
                fileResults.add(fileResult(type.id(), displayPathSafe(type, deletion.path()), true, List.of()));
            }
            // Without its entry in the published changes nobody could take this back, so it fails as a whole.
            bundle = bundles.save(author, restored, changes);
        } catch (Throwable failure) {
            undo(changes, dropped);
            String path = changes.isEmpty() ? "Hermes" : changes.getLast().path();
            return CompletableFuture.completedFuture(Map.of("success", false, "files", List.of(), "reloads", List.of(),
                    "errors", List.of(exceptionError("Publish failed, nothing was changed", failure, path))));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> errors = new ArrayList<>(fileResults.stream().flatMap(file -> validationMessages(file, "errors").stream()).toList());
        List<Map<String, Object>> reloadResults = new ArrayList<>();
        var reloaded = reloads.request(reloadGroups);
        if (reloaded == null) {
            result.put("waiting", reloads.state());
            reloaded = CompletableFuture.completedFuture(Map.of());
        }
        return reloaded.thenApply(groups -> {
            groups.forEach((group, loaded) -> {
                reloadResults.add(reloadResult(group.startsWith(TRANSLATIONS_KEY) ? group.substring(TRANSLATIONS_KEY.length()) : HermesContentType.byId(group).label(), loaded.errors()));
                errors.addAll(loaded.errors());
                if (loaded.content() != null) result.put("content", loaded.content());
            });
            result.put("success", errors.isEmpty());
            result.put("bundle", bundle);
            result.put("files", fileResults);
            result.put("reloads", reloadResults);
            result.put("errors", errors);
            return result;
        });
    }

    /** @return null if there is no such file */
    private String liveYaml(HermesContentType type, String itemPath) throws IOException {
        return liveVersion(type, itemPath).isEmpty() ? null : String.valueOf(read(type, itemPath).get("yaml"));
    }

    private void undo(List<PublishedBundles.Change> changes, List<HermesDrafts.Draft> dropped) {
        for (PublishedBundles.Change change : changes) {
            HermesContentType type = HermesContentType.byId(change.type());
            try {
                if (change.before() != null) publishWithoutReload(type, change.path(), change.before());
                else if (liveYaml(type, change.path()) != null) removeLive(type, change.path());
            } catch (Throwable failure) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "Could not bring back " + change.type() + "/" + change.path() + ". Its backup is in web-backups.", failure);
            }
        }
        for (HermesDrafts.Draft draft : dropped) {
            try {
                HermesContentType type = HermesContentType.byId(draft.type());
                drafts.save(draft.type(), draftFile(type, draft.path()), draft.path(), draft.yaml(), draft.author(), draft.baseVersion(), null);
            } catch (IOException failure) {
                plugin.getLogger().warning("Could not bring back the draft of " + draft.path() + ": " + failure.getMessage());
            }
        }
    }

    private void removeLive(HermesContentType type, String itemPath) throws Exception {
        if (isVirtualHephaestusType(type)) {
            deleteVirtualHephaestus(type, itemPath);
            plugin.getGitExportService().markDirty(type, displayPath(type, itemPath), virtualContentPath(type, itemPath), false);
            return;
        }
        requireDirectoryType(type, "Delete");
        Path live = resolveContentPath(type, itemPath, false);
        backup(live, type, itemPath);
        Files.deleteIfExists(live);
        plugin.getGitExportService().markDirty(type, displayPath(type, itemPath), live, true);
    }

    public CompletableFuture<Map<String, Object>> publishBundle(String author, List<Map<String, String>> items) {
        return publishBatch(items, List.of(), author, "");
    }

    List<PublishedBundles.Bundle> publishedBundles() throws IOException {
        return bundles.list();
    }

    /** Publishes what was there before a bundle. What players earned since then is theirs and is not touched. */
    public CompletableFuture<Map<String, Object>> restoreBundle(String id, String author) throws IOException {
        PublishedBundles.Bundle bundle = bundles.get(id);
        List<Map<String, Object>> changed = new ArrayList<>();
        List<Map<String, String>> items = new ArrayList<>();
        List<PublishedBundles.Change> deletions = new ArrayList<>();
        for (PublishedBundles.Change change : bundle.changes()) {
            HermesContentType type = HermesContentType.byId(change.type());
            String live = liveYaml(type, change.path());
            if (!HermesDrafts.version(live).equals(HermesDrafts.version(change.after()))) {
                changed.add(fileResult(change.type(), displayPathSafe(type, change.path()), false,
                        List.of(error("Changed since then", "Somebody published this file again. Take that back first, or change the file by hand.", change.path()))));
            } else if (change.before() == null) deletions.add(change);
            else items.add(Map.of("type", change.type(), "path", change.path(), "yaml", change.before()));
        }
        if (!changed.isEmpty()) return CompletableFuture.completedFuture(refused(changed, List.of()));
        return publishBatch(items, deletions, author, id);
    }

    /** What the change means for the rest of the content. */
    BundleCheck checkBundle(List<Map<String, String>> items) throws IOException {
        List<ContentUses.File> live = uses.files();
        List<BundleCheck.Item> bundle = new ArrayList<>();
        Map<String, ContentUses.File> known = new HashMap<>();
        live.forEach(file -> known.put(file.type().id() + "/" + file.path(), file));
        for (Map<String, String> item : items) {
            HermesContentType type = HermesContentType.byId(item.getOrDefault("type", ""));
            if (!ContentUses.isChecked(type)) continue;
            String path = displayPathSafe(type, item.getOrDefault("path", ""));
            try {
                bundle.add(new BundleCheck.Item(known.get(type.id() + "/" + path), ContentUses.read(type, path, item.getOrDefault("yaml", ""))));
            } catch (IllegalArgumentException unreadable) {
                // The validation reports it.
            }
        }
        Map<ContentUses.File, String> others = new LinkedHashMap<>();
        for (HermesDrafts.Draft draft : drafts.list()) {
            try {
                HermesContentType type = HermesContentType.byId(draft.type());
                if (ContentUses.isChecked(type)) others.put(ContentUses.read(type, displayPath(type, draft.path()), draft.yaml()), draft.author());
            } catch (IllegalArgumentException unreadable) {
                // Nobody can need it yet.
            }
        }
        return BundleCheck.of(bundle, live, others, BundleCheck::isVanilla);
    }

    /** What characters would lose if these quests went live. Other types are left out.
     *  @param seconds how long to wait for the database */
    QuestProgress.Answer runningProgress(List<Map<String, String>> items, int seconds) throws IOException {
        var macros = qxl.getMacroRegistry();
        Map<String, Object> templates = macros == null ? Map.of() : macros.getTemplates();
        List<CompletableFuture<List<QuestProgress.Loss>>> questions = new ArrayList<>();
        try {
            for (Map<String, String> item : items) {
                if (!HermesContentType.QUESTS.id().equals(item.get("type"))) continue;
                String path = displayPathSafe(HermesContentType.QUESTS, item.get("path"));
                String live = liveYaml(HermesContentType.QUESTS, path);
                List<QuestProgress.Part> removed = live == null ? List.of() : QuestProgress.removed(live, item.getOrDefault("yaml", ""), templates);
                if (removed.isEmpty()) continue;
                String quest = idFromPath(path);
                questions.add(SavedProgress.of(quest).thenApply(saved -> QuestProgress.losses(path, quest, removed, saved)));
            }
            CompletableFuture.allOf(questions.toArray(CompletableFuture[]::new)).orTimeout(seconds, TimeUnit.SECONDS).join();
        } catch (RuntimeException unanswered) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Could not count the characters with progress in the published quests", unanswered);
            return new QuestProgress.Answer(List.of(), false);
        }
        return new QuestProgress.Answer(questions.stream().flatMap(question -> question.join().stream()).toList(), true);
    }

    /** What names a file, in the content of every plugin. */
    List<ContentUses.Use> usesOf(HermesContentType type, String itemPath, String yaml) throws IOException {
        if (type == HermesContentType.DAEDALUS_MODELS) return ContentUses.of(ContentUses.model(itemPath), uses.files());
        return ContentUses.isChecked(type) ? ContentUses.of(ContentUses.read(type, displayPath(type, itemPath), yaml), uses.files()) : List.of();
    }

    /** The quests and events as they are, and as they would be with a draft. */
    EventMatches eventMatches(HermesContentType type, String itemPath, String yaml) throws IOException {
        var live = qxlCompiler.compile(qxlSources()).snapshot();
        var draft = compileQxlOverlays(List.of(new BatchItem(type, itemPath, yaml))).compilation().snapshot();
        if (live.isEmpty() || draft.isEmpty()) throw new IllegalArgumentException("Some YAML has an error. Fix it first.");
        return EventMatches.of(live.get(), draft.get(), qxlSourcePath(type, itemPath));
    }

    /** The published patterns, or an empty text. */
    String patterns() throws IOException {
        Path file = HermesContentType.INCIDENT_PATTERNS.root().toPath();
        return Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
    }

    GentleReloads.Waiting waitingReload() {
        return plugin.getInGameLink().onServer(reloads::state);
    }

    void reloadNow() {
        plugin.getInGameLink().onServer(() -> {
            reloads.finish();
            return null;
        });
    }

    /**
     * A content file on the server. Files that Hermes edits entry by entry, like recipes and translations, are
     * {@code whole}: their item path is the path of the file.
     */
    public record ContentFile(HermesContentType type, String itemPath, Path live, boolean whole) {
    }

    /**
     * Finds the content type that owns a live file.
     * @return null if Hermes doesn't manage the file
     */
    public ContentFile contentFile(Path file) {
        Path live = file.toAbsolutePath().normalize();
        Path articles = HermesContentType.WIKI_ARTICLES.root().toPath().toAbsolutePath().normalize();
        if (live.startsWith(articles)) {
            return isWikiFile(articles.relativize(live)) ? new ContentFile(HermesContentType.WIKI_ARTICLES, normalize(articles.relativize(live)), live, true) : null;
        }
        if (!live.getFileName().toString().endsWith(".yml")) {
            return null;
        }
        Path plugins = plugin.getDataFolder().toPath().toAbsolutePath().normalize().getParent();
        if (isTranslationFile(live.getFileName().toString()) && live.startsWith(plugins) && !isIgnoredTranslationPath(live)) {
            return new ContentFile(HermesContentType.TRANSLATIONS, normalize(plugins.relativize(live)), live, true);
        }
        for (HermesContentType type : HermesContentType.values()) {
            if (type == HermesContentType.TRANSLATIONS || type == HermesContentType.DAEDALUS_MODELS) {
                continue;
            }
            boolean aggregate = type == HermesContentType.HEPHAESTUS_JOBS || type == HermesContentType.HEPHAESTUS_VANILLA_RECIPES;
            Path root = (aggregate ? virtualRootFile(type) : type.root().toPath()).toAbsolutePath().normalize();
            if (aggregate || !type.directory()) {
                if (live.equals(root)) {
                    return new ContentFile(type, root.getFileName().toString(), live, aggregate);
                }
            } else if (live.startsWith(root)) {
                return new ContentFile(type, normalize(root.relativize(live)), live, isVirtualHephaestusType(type));
            }
        }
        return null;
    }

    /** Whether someone has an unpublished draft of a file, or of an entry in it. */
    public boolean hasDraft(ContentFile file) throws IOException {
        if (!file.whole()) {
            return Files.exists(resolveDraftPath(file.type(), file.itemPath()));
        }
        if (file.type() == HermesContentType.WIKI_ARTICLES) {
            // The web editor has one draft for both languages.
            return Files.exists(resolveDraftPath(file.type(), idFromPath(file.itemPath())));
        }
        Path drafts = draftRoot.resolve(file.type().id());
        if (!Files.isDirectory(drafts)) {
            return false;
        }
        String prefix = file.type() == HermesContentType.TRANSLATIONS
                ? file.itemPath().substring(0, file.itemPath().indexOf('/')) : file.itemPath();
        try (Stream<Path> files = Files.walk(drafts)) {
            return files.filter(Files::isRegularFile).anyMatch(path -> normalize(drafts.relativize(path)).startsWith(prefix));
        }
    }

    /**
     * Publishes files that were edited outside of the web editor like a batch from it: validated, with a backup, and
     * queued for the next git push. Every type of content is reloaded once.
     * @return the errors of every file, and whether it was published
     */
    public CompletableFuture<Map<ContentFile, FileOutcome>> publishFiles(Map<ContentFile, String> files) {
        Map<ContentFile, FileOutcome> outcomes = new LinkedHashMap<>();
        Map<ContentFile, String> direct = new LinkedHashMap<>();
        List<ContentFile> scripts = new ArrayList<>();
        Set<String> newMobs = mobIds(files.keySet().stream().filter(file -> file.type() == HermesContentType.AETHER_MOBS).map(ContentFile::itemPath));
        files.forEach((file, yaml) -> {
            if (!file.whole() && isQxlScriptContent(file.type())) {
                scripts.add(file);
                return;
            }
            List<Map<String, Object>> errors = file.type() == HermesContentType.WIKI_ARTICLES ? validateWikiFile(file, yaml)
                    : file.whole() ? validateYaml(yaml).errors()
                    : validateForPublish(file.type(), file.itemPath(), yaml, newMobs);
            if (errors.isEmpty()) {
                direct.put(file, yaml);
            } else {
                outcomes.put(file, new FileOutcome(false, errors));
            }
        });
        if (!outcomes.isEmpty()) {
            files.keySet().forEach(file -> outcomes.putIfAbsent(file, new FileOutcome(false, List.of(error("Held back", "Another file of this change has an error.", file.itemPath())))));
            return CompletableFuture.completedFuture(outcomes);
        }
        CompletableFuture<Map<String, Object>> batch = scripts.isEmpty() ? CompletableFuture.completedFuture(Map.of())
                : publishBatch(scripts.stream().map(file -> Map.of("type", file.type().id(), "path", file.itemPath(),
                        "yaml", files.get(file))).toList());
        CompletableFuture<Map<ContentFile, FileOutcome>> future = new CompletableFuture<>();
        batch.whenComplete((result, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
            for (ContentFile file : scripts) {
                outcomes.put(file, scriptOutcome(file, result, error));
            }
            if (outcomes.values().stream().anyMatch(outcome -> !outcome.published())) {
                direct.keySet().forEach(file -> outcomes.put(file, new FileOutcome(false, List.of(error("Held back", "Another file of this change has an error.", file.itemPath())))));
                future.complete(outcomes);
                return;
            }
            Map<String, ContentFile> changed = new LinkedHashMap<>();
            direct.forEach((file, yaml) -> {
                try {
                    outcomes.put(file, new FileOutcome(true, new ArrayList<>(writeFile(file, yaml))));
                    changed.put(reloadKey(file.type(), file.itemPath()), file);
                } catch (Throwable e) {
                    outcomes.put(file, new FileOutcome(false, List.of(exceptionError("Publish failed", e, file.itemPath()))));
                }
            });
            if (!scripts.isEmpty()) {
                List<Map<String, Object>> notes = outcomes.get(scripts.getFirst()).errors();
                validationMessages(result, "reloads").forEach(reload -> notes.addAll(validationMessages(reload, "errors")));
                notes.addAll(notInUse((PublishResult) result.get("content")));
            }
            var reloaded = changed.isEmpty() ? null : reloads.request(changed.keySet());
            if (reloaded == null) {
                future.complete(outcomes);
                return;
            }
            reloaded.thenAccept(groups -> {
                groups.forEach((key, loaded) -> {
                    List<Map<String, Object>> notes = outcomes.get(changed.get(key)).errors();
                    notes.addAll(loaded.errors());
                    notes.addAll(notInUse(loaded.content()));
                });
                future.complete(outcomes);
            });
        }));
        return future;
    }

    public record FileOutcome(boolean published, List<Map<String, Object>> errors) {
    }

    private FileOutcome scriptOutcome(ContentFile file, Map<String, Object> result, Throwable error) {
        if (error != null) {
            return new FileOutcome(false, List.of(exceptionError("Publish failed", error, file.itemPath())));
        }
        String path = displayPathSafe(file.type(), file.itemPath());
        for (Map<String, Object> row : validationMessages(result, "files")) {
            if (file.type().id().equals(row.get("type")) && path.equals(row.get("path"))) {
                return new FileOutcome(Boolean.TRUE.equals(row.get("success")), new ArrayList<>(validationMessages(row, "errors")));
            }
        }
        return new FileOutcome(false, validationMessages(result, "errors"));
    }

    private List<Map<String, Object>> writeFile(ContentFile file, String yaml) throws IOException, InvalidConfigurationException {
        if (!file.whole()) {
            return publishWithoutReload(file.type(), file.itemPath(), yaml).errors();
        }
        backupAs(file.live(), file.type(), file.itemPath());
        Files.createDirectories(file.live().getParent());
        Files.writeString(file.live(), yaml, StandardCharsets.UTF_8);
        String gitPath = file.type() == HermesContentType.TRANSLATIONS ? file.itemPath() : file.type().gitPath(file.itemPath());
        return plugin.getGitExportService().markDirtyPath(gitPath, file.live(), false);
    }

    public Map<String, Object> validateBatch(List<Map<String, String>> items) {
        List<BatchItem> qxlItems = new ArrayList<>();
        List<BatchItem> otherItems = new ArrayList<>();
        List<Map<String, Object>> fileResults = new ArrayList<>();
        Set<String> targets = new LinkedHashSet<>();

        for (Map<String, String> item : items) {
            String typeId = item.getOrDefault("type", "");
            String path = item.getOrDefault("path", "");
            String yaml = item.getOrDefault("yaml", "");
            HermesContentType type;
            try {
                type = HermesContentType.byId(typeId);
            } catch (Throwable e) {
                fileResults.add(validationFileResult(typeId, path, false,
                        List.of(exceptionError("Invalid content type", e, path)), List.of()));
                continue;
            }

            String target = type.id().toLowerCase(java.util.Locale.ROOT) + "/"
                    + normalizeItemPath(path).toLowerCase(java.util.Locale.ROOT);
            if (!targets.add(target)) {
                fileResults.add(validationFileResult(type.id(), displayPathSafe(type, path), false,
                        List.of(error("Duplicate batch target",
                                "The same content path occurs more than once in this bundle.",
                                displayPathSafe(type, path))), List.of()));
                continue;
            }

            ValidationResult syntax = validateYaml(yaml);
            if (!syntax.valid()) {
                fileResults.add(validationFileResult(type.id(), displayPathSafe(type, path), false,
                        syntax.errors(), List.of()));
                continue;
            }
            if (isQxlScriptContent(type)) {
                qxlItems.add(new BatchItem(type, path, yaml));
            } else {
                otherItems.add(new BatchItem(type, path, yaml));
            }
        }

        QxlOverlay overlay = qxlItems.isEmpty() ? null : validateQxlOverlays(qxlItems);
        ContentCompilation qxlCompilation = overlay == null ? null : overlay.compilation();

        for (BatchItem item : otherItems) {
            Map<String, Object> validation = validateWithOverlay(item.type(), item.path(), item.yaml(), qxlCompilation, otherItems);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> errors =
                    new ArrayList<>((List<Map<String, Object>>) validation.getOrDefault("errors", List.of()));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> warnings =
                    new ArrayList<>((List<Map<String, Object>>) validation.getOrDefault("warnings", List.of()));
            fileResults.add(validationFileResult(item.type().id(), displayPathSafe(item.type(), item.path()),
                    errors.isEmpty(), errors, warnings));
        }

        if (overlay != null) {
            List<Map<String, Object>> globalErrors =
                    qxlDiagnostics(qxlCompilation, DiagnosticSeverity.ERROR, "batch");
            List<Map<String, Object>> globalWarnings =
                    qxlDiagnostics(qxlCompilation, DiagnosticSeverity.WARNING, "batch");
            for (BatchItem item : qxlItems) {
                List<Map<String, Object>> errors = new ArrayList<>(globalErrors);
                errors.addAll(qxlOverlayErrors(overlay, item.type(), item.path()));
                List<Map<String, Object>> warnings = new ArrayList<>(globalWarnings);
                warnings.addAll(objectiveNotes(qxlDiagnostics(qxlCompilation, DiagnosticSeverity.WARNING,
                        qxlSourcePath(item.type(), item.path())), item.yaml()));
                fileResults.add(validationFileResult(item.type().id(),
                        displayPathSafe(item.type(), item.path()), errors.isEmpty(), errors, warnings));
            }
        }

        List<Map<String, Object>> errors = fileResults.stream()
                .flatMap(result -> validationMessages(result, "errors").stream())
                .toList();
        List<Map<String, Object>> warnings = fileResults.stream()
                .flatMap(result -> validationMessages(result, "warnings").stream())
                .toList();
        return Map.of(
                "valid", errors.isEmpty(),
                "files", fileResults,
                "errors", errors,
                "warnings", warnings
        );
    }

    /** @param newMobs the IDs of mobs that are published together with the file */
    private List<Map<String, Object>> validateForPublish(HermesContentType type, String itemPath, String yaml, Set<String> newMobs) {
        ValidationResult validation = validateYaml(yaml);
        if (!validation.valid()) {
            return validation.errors();
        }
        if (type == HermesContentType.AETHER_SPAWNS) {
            return validationMessages(validateMobSpawns(itemPath, yaml, newMobs), "errors");
        }
        if (isQxlScriptContent(type)) {
            return qxlOverlayErrors(validateQxlOverlay(type, itemPath, yaml), type, itemPath);
        }
        if (type == HermesContentType.TRANSLATIONS) {
            TranslationValidation translationValidation = validateTranslations(itemPath, yaml);
            return translationValidation.errors();
        }
        if (type == HermesContentType.HEPHAESTUS_ITEMS) {
            ValidationResult itemValidation = validateHephaestusItem(yaml);
            if (!itemValidation.valid()) {
                return itemValidation.errors();
            }
        }
        if (isHephaestusContent(type)) {
            ValidationResult hephaestusValidation = validateHephaestusContent(type, itemPath, yaml);
            if (!hephaestusValidation.valid()) {
                return hephaestusValidation.errors();
            }
        }
        if (type == HermesContentType.ARIADNE_DUNGEONS || type == HermesContentType.ARIADNE_POWERS || type == HermesContentType.ARIADNE_TRIALS) {
            List<String> problems = HermesDungeons.problemsInBatch(type, yaml);
            if (!problems.isEmpty()) return problems.stream().map(problem -> error("Invalid dungeon", problem, displayPath(type, itemPath))).toList();
        }
        if (type == HermesContentType.FACTIONS_BUILDINGS) {
            ValidationResult buildingValidation = validateFactionsBuilding(itemPath, yaml);
            if (!buildingValidation.valid()) {
                return buildingValidation.errors();
            }
        }
        if (type == HermesContentType.FACTIONS_PALETTES) {
            ValidationResult paletteValidation = validateFactionsPalette(itemPath, yaml);
            if (!paletteValidation.valid()) {
                return paletteValidation.errors();
            }
        }
        if (type == HermesContentType.FACTIONS_WAR_UPGRADES) {
            ValidationResult upgradeValidation = validateFactionsWarUpgrades(itemPath, yaml);
            if (!upgradeValidation.valid()) {
                return upgradeValidation.errors();
            }
        }
        if (isFactionsWarConfig(type)) {
            ValidationResult logisticsValidation = validateFactionsWarConfig(type, itemPath, yaml);
            if (!logisticsValidation.valid()) {
                return logisticsValidation.errors();
            }
        }
        if (type == HermesContentType.AETHER_MOBS || type == HermesContentType.BALANCE_PROFILES) {
            Map<String, Object> balanceValidation = validate(type, itemPath, yaml);
            if (!Boolean.TRUE.equals(balanceValidation.get("valid"))) {
                return validationMessages(balanceValidation, "errors");
            }
        }
        if (type == HermesContentType.WIKI_ARTICLES) {
            return validationMessages(validateWikiArticle(itemPath, yaml), "errors");
        }
        return List.of();
    }

    private QxlOverlay validateQxlOverlay(HermesContentType editedType, String itemPath, String yaml) {
        try {
            return compileQxlOverlays(List.of(new BatchItem(editedType, itemPath, yaml)));
        } catch (Exception exception) {
            ContentSource source = new ContentSource(qxlKind(editedType), idFromPath(itemPath),
                    qxlSourcePath(editedType, itemPath), yaml);
            ContentDiagnostic diagnostic = new ContentDiagnostic("QXL-VALIDATION-IO", DiagnosticSeverity.ERROR,
                    exception.getMessage() == null ? exception.toString() : exception.getMessage(),
                    "Check that the content roots are readable.", source.kind(), source.id(), source.path(), "",
                    null, null, null, null);
            return new QxlOverlay(new ContentCompilation(java.util.Optional.empty(), List.of(diagnostic)), List.of());
        }
    }

    private QxlOverlay validateQxlOverlays(List<BatchItem> overlays) {
        try {
            return compileQxlOverlays(overlays);
        } catch (Exception exception) {
            ContentDiagnostic diagnostic = new ContentDiagnostic("QXL-VALIDATION-IO", DiagnosticSeverity.ERROR,
                    exception.getMessage() == null ? exception.toString() : exception.getMessage(),
                    "Check that the content roots are readable.", ContentKind.OTHER, "batch", "batch", "",
                    null, null, null, null);
            return new QxlOverlay(new ContentCompilation(java.util.Optional.empty(), List.of(diagnostic)), List.of());
        }
    }

    private QxlOverlay compileQxlOverlays(List<BatchItem> overlays) throws IOException {
        List<ContentSource> sources = qxlSources();
        Set<String> replaced = overlays.stream().map(item -> qxlSourcePath(item.type(), item.path()))
                .collect(java.util.stream.Collectors.toSet());
        ContentCompilation baseline = overlays.stream().anyMatch(item -> item.type() == HermesContentType.MACROS)
                ? compileQxl(sources) : null;
        sources.removeIf(source -> replaced.contains(source.path()));
        for (BatchItem item : overlays) {
            sources.add(new ContentSource(qxlKind(item.type()), idFromPath(item.path()),
                    qxlSourcePath(item.type(), item.path()), item.yaml()));
        }
        ContentCompilation candidate = compileQxl(sources);
        return new QxlOverlay(candidate, baseline == null ? List.of()
                : QxlOverlay.newDependentErrors(baseline, candidate, replaced));
    }

    /** On a server that has no region yet, every region that content names is unknown. That does not stop a publish. */
    private ContentCompilation compileQxl(List<ContentSource> sources) {
        ContentCompilation compilation = qxlCompiler.compile(sources);
        if (sources.stream().noneMatch(source -> source.kind() == ContentKind.REGION && declaresNothing(source.yaml()))) {
            return compilation;
        }
        return new ContentCompilation(compilation.snapshot(), compilation.diagnostics().stream()
                .map(found -> !found.code().equals("QXL-UNKNOWN-REGION") ? found : new ContentDiagnostic(found.code(),
                        DiagnosticSeverity.WARNING, found.message(), found.hint(), found.contentType(), found.contentId(),
                        found.source(), found.path(), found.line(), found.column(), found.componentType(),
                        found.referenceTarget())).toList());
    }

    private static boolean declaresNothing(String yaml) {
        try {
            YamlConfiguration file = new YamlConfiguration();
            file.loadFromString(yaml);
            return file.getKeys(false).isEmpty();
        } catch (InvalidConfigurationException e) {
            return false;
        }
    }

    private static List<Map<String, Object>> qxlOverlayErrors(QxlOverlay overlay, HermesContentType type, String itemPath) {
        String source = qxlSourcePath(type, itemPath);
        var errors = qxlDiagnostics(overlay.compilation(), DiagnosticSeverity.ERROR, source);
        if (type != HermesContentType.MACROS || overlay.dependentErrors().isEmpty()) return errors;
        List<Map<String, Object>> combined = new ArrayList<>(errors);
        for (ContentDiagnostic diagnostic : overlay.dependentErrors()) {
            Map<String, Object> message = qxlDiagnostic(diagnostic);
            message.put("relatedTo", source);
            combined.add(message);
        }
        return combined;
    }

    private List<ContentSource> qxlSources() throws IOException {
        List<ContentSource> sources = new ArrayList<>();
        var locationFile = QuestsXL.LOCATIONS.toPath();
        if (Files.isRegularFile(locationFile)) sources.add(new ContentSource(ContentKind.NAMED_LOCATION,
                "locations", "locations.yml", Files.readString(locationFile, StandardCharsets.UTF_8)));
        // Only for the regions that content may name. The file is not edited here, regions are set up in game.
        var regionFile = QuestsXL.REGIONS.toPath();
        if (Files.isRegularFile(regionFile)) sources.add(new ContentSource(ContentKind.REGION,
                "regions", "regions.yml", Files.readString(regionFile, StandardCharsets.UTF_8)));
        for (HermesContentType type : List.of(HermesContentType.QUESTS, HermesContentType.EVENTS,
                HermesContentType.DIALOGUES, HermesContentType.INTERACTIONS, HermesContentType.MACROS,
                HermesContentType.BLOCKS, HermesContentType.EXPLORABLES, HermesContentType.EXPLORATION_SETS,
                HermesContentType.GLOBAL_OBJECTIVES, HermesContentType.PERIODIC_QUESTS, HermesContentType.EVENT_CHAINS, HermesContentType.PARTICIPATION_PROFILES, HermesContentType.INCIDENT_PATTERNS, HermesContentType.INCIDENTS)) {
            File rootFile = type.root();
            if (rootFile == null) {
                continue;
            }
            Path root = rootFile.toPath();
            if (Files.isRegularFile(root)) {
                String itemPath = root.getFileName().toString();
                sources.add(new ContentSource(qxlKind(type), idFromPath(itemPath),
                        type.id() + "/" + itemPath, Files.readString(root, StandardCharsets.UTF_8)));
                continue;
            }
            if (!Files.isDirectory(root)) continue;
            try (var paths = Files.walk(root)) {
                for (Path file : paths.filter(Files::isRegularFile)
                        .filter(path -> de.erethon.questsxl.content.QxlDocuments.isYaml(path.getFileName().toString())).sorted().toList()) {
                    String relative = normalize(root.relativize(file));
                    sources.add(new ContentSource(qxlKind(type), idFromPath(relative), type.id() + "/" + relative,
                            Files.readString(file, StandardCharsets.UTF_8)));
                }
            }
        }
        return sources;
    }

    private static boolean isQxlScriptContent(HermesContentType type) {
        return type == HermesContentType.QUESTS || type == HermesContentType.EVENTS
                || type == HermesContentType.DIALOGUES || type == HermesContentType.INTERACTIONS
                || type == HermesContentType.MACROS || type == HermesContentType.BLOCKS
                || type == HermesContentType.EXPLORABLES
                || type == HermesContentType.EXPLORATION_SETS || type == HermesContentType.GLOBAL_OBJECTIVES
                || type == HermesContentType.PERIODIC_QUESTS || type == HermesContentType.EVENT_CHAINS || type == HermesContentType.INCIDENTS
                || type == HermesContentType.INCIDENT_PATTERNS || type == HermesContentType.PARTICIPATION_PROFILES;
    }

    private static ContentKind qxlKind(HermesContentType type) {
        return switch (type) {
            case QUESTS -> ContentKind.QUEST;
            case EVENTS -> ContentKind.EVENT;
            case DIALOGUES -> ContentKind.DIALOGUE;
            case INTERACTIONS -> ContentKind.INTERACTION;
            case MACROS -> ContentKind.MACRO;
            case BLOCKS -> ContentKind.BLOCK_COLLECTION;
            case EXPLORABLES -> ContentKind.EXPLORABLE;
            case EVENT_CHAINS -> ContentKind.EVENT_CHAINS;
            case INCIDENTS -> ContentKind.INCIDENTS;
            case INCIDENT_PATTERNS -> ContentKind.INCIDENT_PATTERNS;
            case PARTICIPATION_PROFILES -> ContentKind.PARTICIPATION_PROFILES;
            case EXPLORATION_SETS -> ContentKind.EXPLORATION_SET;
            default -> ContentKind.OTHER;
        };
    }

    private static List<Map<String, Object>> qxlDiagnostics(ContentCompilation compilation,
                                                             DiagnosticSeverity severity, String source) {
        String normalizedSource = normalizeItemPath(source);
        return compilation.diagnostics().stream()
                .filter(diagnostic -> diagnostic.severity() == severity)
                .filter(diagnostic -> normalizeItemPath(diagnostic.source()).equals(normalizedSource))
                .map(HermesContentService::qxlDiagnostic).toList();
    }

    /**
     * Hermes adds the IDs of objectives by itself, so there is nothing to do for authors. Objectives that were live
     * without one have their old position as ID, which the compiler cannot tell from a missing one.
     */
    private static List<Map<String, Object>> objectiveNotes(List<Map<String, Object>> warnings, String yaml) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> warning : warnings) {
            if ("QXL-OBJECTIVE-WITHOUT-KEY".equals(warning.get("code"))) {
                var position = java.util.regex.Pattern.compile("\\.objectives\\[(\\d+)]$").matcher(String.valueOf(warning.get("path")));
                boolean own = position.find();
                if (own && java.util.regex.Pattern.compile("\\bkey:\\s*[\"']@" + position.group(1) + "[\"']").matcher(yaml).find()) continue;
                warning.put("title", "Objective without an ID");
                warning.put("message", "The progress of players is saved under the ID of an objective. Without one they can lose it when the quest changes.");
                warning.put("hint", own ? "Nothing to do. Hermes adds the ID when you save or publish." : "This objective comes from a macro. Give it an ID there.");
                if (own) warning.put("severity", "info");
            }
            result.add(warning);
        }
        return result;
    }

    private static String qxlSourcePath(HermesContentType type, String itemPath) {
        return type.id() + "/" + normalizeItemPath(itemPath);
    }

    private static Map<String, Object> qxlDiagnostic(ContentDiagnostic diagnostic) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("title", diagnostic.code());
        result.put("message", diagnostic.message());
        result.put("source", diagnostic.source());
        result.put("path", diagnostic.path());
        result.put("location", diagnostic.source() + (diagnostic.path().isBlank() ? "" : " - " + diagnostic.path()));
        result.put("severity", diagnostic.severity().name().toLowerCase(java.util.Locale.ROOT));
        result.put("code", diagnostic.code());
        if (diagnostic.hint() != null) result.put("hint", diagnostic.hint());
        if (diagnostic.line() != null) result.put("line", diagnostic.line());
        if (diagnostic.column() != null) result.put("column", diagnostic.column());
        if (diagnostic.componentType() != null) result.put("componentType", diagnostic.componentType());
        if (diagnostic.referenceTarget() != null) result.put("referenceTarget", diagnostic.referenceTarget());
        return result;
    }

    private PublishWriteResult publishWithoutReload(HermesContentType type, String itemPath, String yaml) throws IOException, InvalidConfigurationException {
        if (type == HermesContentType.TRANSLATIONS) {
            TranslationWriteResult translation = publishTranslationsWithoutReload(itemPath, yaml);
            return new PublishWriteResult(translation.pluginName(), translation.errors());
        }
        if (isVirtualHephaestusType(type)) {
            publishVirtualHephaestus(type, itemPath, yaml);
            dropPublishedDraft(type, itemPath, yaml);
            List<Map<String, Object>> errors = new ArrayList<>();
            errors.addAll(plugin.getGitExportService().markDirty(type, displayPath(type, itemPath), virtualContentPath(type, itemPath), false));
            return new PublishWriteResult(displayPath(type, itemPath), errors);
        }
        if (type == HermesContentType.WIKI_ARTICLES) {
            String id = WikiArticles.id(itemPath);
            backupWikiArticle(id);
            wiki().write(id, WikiArticles.fromYaml(yaml));
            dropPublishedDraft(type, itemPath, yaml);
            return new PublishWriteResult(displayPath(type, itemPath), markWikiArticleDirty(id));
        }
        Path live = resolveContentPath(type, itemPath, true);
        backup(live, type, itemPath);
        Files.createDirectories(live.getParent());
        Files.writeString(live, yaml, StandardCharsets.UTF_8);
        dropPublishedDraft(type, itemPath, yaml);
        List<Map<String, Object>> errors = new ArrayList<>();
        errors.addAll(plugin.getGitExportService().markDirty(type, displayPath(type, itemPath), live, false));
        return new PublishWriteResult(displayPath(type, itemPath), errors);
    }

    private static final String TRANSLATIONS_KEY = "translations:";

    /** Types that are loaded together have the same key. */
    private String reloadKey(HermesContentType type, String itemPath) {
        if (type == HermesContentType.TRANSLATIONS) return TRANSLATIONS_KEY + translationPluginName(itemPath);
        if (isQxlContent(type)) return HermesContentType.QUESTS.id();
        return switch (type) {
            case AETHER_CURVES -> HermesContentType.AETHER_MOBS.id();
            case HEPHAESTUS_UPGRADES -> HermesContentType.HEPHAESTUS_ITEMS.id();
            case HECATE_TRAITLINES, SPELLBOOK_SPELLS, SPELLBOOK_TRAITS, SPELLBOOK_EFFECTS -> HermesContentType.HECATE_CLASSES.id();
            case ARIADNE_POWERS, ARIADNE_TRIALS, ARIADNE_CHAMBERS -> HermesContentType.ARIADNE_DUNGEONS.id();
            default -> type.id();
        };
    }

    private CompletableFuture<GentleReloads.Loaded> reloadByKey(String key) {
        if (!key.startsWith(TRANSLATIONS_KEY)) return load(HermesContentType.byId(key));
        String pluginName = key.substring(TRANSLATIONS_KEY.length());
        return pluginName.equalsIgnoreCase("QuestsXL") ? publishQxlContent()
                : CompletableFuture.completedFuture(new GentleReloads.Loaded(reloadPluginByName(pluginName), null));
    }

    private CompletableFuture<GentleReloads.Loaded> load(HermesContentType type) {
        return isQxlContent(type) ? publishQxlContent() : CompletableFuture.completedFuture(new GentleReloads.Loaded(reloadSafely(type), null));
    }

    private static boolean isQxlContent(HermesContentType type) {
        return type.gitRootName().equals("QuestsXL");
    }

    /** QuestsXL reads the files on another thread. Completes on the main thread, which must not wait for it. */
    private CompletableFuture<GentleReloads.Loaded> publishQxlContent() {
        CompletableFuture<PublishResult> published;
        try {
            published = qxl.publish();
        } catch (RuntimeException failure) {
            published = CompletableFuture.failedFuture(failure);
        }
        return published.handleAsync((content, failure) -> {
            // What needs a full reload is no error. The result has it as well.
            List<Map<String, Object>> issues = new ArrayList<>(qxl.getErrors().stream()
                    .filter(error -> !"QXL-FULL-RELOAD-NEEDED".equals(error.getTitle())).map(this::errorDto).toList());
            if (failure != null) issues.add(exceptionError("Reload failed", failure.getCause() == null ? failure : failure.getCause(), "QuestsXL"));
            return new GentleReloads.Loaded(issues, content);
        }, task -> {
            if (Bukkit.isPrimaryThread()) task.run();
            else Bukkit.getScheduler().runTask(plugin, task);
        });
    }

    /** What is published but not in use yet, for places that only show a list of messages. */
    private static List<Map<String, Object>> notInUse(PublishResult content) {
        if (content == null) return List.of();
        List<Map<String, Object>> notes = new ArrayList<>();
        if (!content.waiting().isEmpty()) notes.add(error("Changes when the running event ends", String.join(", ", content.waiting()), "QuestsXL"));
        if (!content.needsFullReload().isEmpty()) {
            notes.add(error("Needs a restart or /qxl reload", String.join(", ", content.needsFullReload()), "QuestsXL"));
        }
        return notes;
    }

    private Map<String, Object> fileResult(String type, String path, boolean success, List<Map<String, Object>> errors) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", type);
        result.put("path", path);
        result.put("success", success);
        result.put("errors", errors);
        return result;
    }

    private Map<String, Object> validationFileResult(String type, String path, boolean valid,
                                                     List<Map<String, Object>> errors,
                                                     List<Map<String, Object>> warnings) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", type);
        result.put("path", path);
        result.put("valid", valid);
        result.put("errors", errors);
        result.put("warnings", warnings);
        return result;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> validationMessages(Map<String, Object> result, String key) {
        return (List<Map<String, Object>>) result.getOrDefault(key, List.of());
    }

    private Map<String, Object> reloadResult(String pluginName, List<Map<String, Object>> errors) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("plugin", pluginName);
        result.put("success", errors.isEmpty());
        result.put("errors", errors);
        return result;
    }

    private String displayPathSafe(HermesContentType type, String itemPath) {
        try {
            return displayPath(type, itemPath);
        } catch (Throwable ignored) {
            return itemPath == null ? "" : itemPath;
        }
    }

    public List<Map<String, String>> locationUses(String id) throws IOException {
        return incomingReferences(ContentKind.NAMED_LOCATION, id).stream()
                .map(reference -> Map.of("source", reference.source(), "path", reference.path())).toList();
    }

    private List<de.erethon.questsxl.content.ContentReference> incomingReferences(ContentKind kind, String id) throws IOException {
        return qxlCompiler.compile(qxlSources()).snapshot().stream()
                .flatMap(snapshot -> snapshot.symbolGraph().references().stream())
                .filter(reference -> reference.targetKind() == kind && reference.targetId().equalsIgnoreCase(id))
                .toList();
    }

    public CompletableFuture<Map<String, Object>> delete(HermesContentType type, String itemPath) {
        CompletableFuture<Map<String, Object>> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                if (isVirtualHephaestusType(type)) {
                    deleteVirtualHephaestus(type, itemPath);
                    deleteDraftIfExists(type, itemPath);
                    List<Map<String, Object>> errors = new ArrayList<>(reloadSafely(type));
                    errors.addAll(plugin.getGitExportService().markDirty(type, displayPath(type, itemPath), virtualContentPath(type, itemPath), false));
                    future.complete(Map.of(
                            "success", true,
                            "errors", errors,
                            "path", displayPath(type, itemPath)
                    ));
                    return;
                }
                if (type == HermesContentType.WIKI_ARTICLES) {
                    future.complete(deleteWikiArticle(WikiArticles.id(itemPath)));
                    return;
                }
                requireDirectoryType(type, "Delete");
                Path live = resolveContentPath(type, itemPath, false);
                backup(live, type, itemPath);
                Files.delete(live);
                deleteDraftIfExists(type, itemPath);
                List<Map<String, Object>> dirty = plugin.getGitExportService().markDirty(type, displayPath(type, itemPath), live, true);
                load(type).thenAccept(loaded -> {
                    Map<String, Object> result = new LinkedHashMap<>();
                    List<Map<String, Object>> errors = new ArrayList<>(loaded.errors());
                    errors.addAll(dirty);
                    result.put("success", true);
                    result.put("errors", errors);
                    result.put("path", displayPath(type, itemPath));
                    if (loaded.content() != null) result.put("content", loaded.content());
                    future.complete(result);
                });
            } catch (Throwable e) {
                future.complete(Map.of("success", false, "errors", List.of(exceptionError("Delete failed", e, displayPath(type, itemPath)))));
            }
        });
        return future;
    }

    public CompletableFuture<Map<String, Object>> move(HermesContentType type, String itemPath, String nextPath) {
        CompletableFuture<Map<String, Object>> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                if (isVirtualHephaestusType(type)) {
                    moveVirtualHephaestus(type, itemPath, nextPath);
                    String normalizedNextPath = displayPath(type, nextPath);
                    drafts.move(type.id(), draftFile(type, itemPath), draftFile(type, nextPath), normalizedNextPath);
                    List<Map<String, Object>> errors = new ArrayList<>(reloadSafely(type));
                    errors.addAll(plugin.getGitExportService().markDirty(type, displayPath(type, itemPath), virtualContentPath(type, itemPath), false));
                    errors.addAll(plugin.getGitExportService().markDirty(type, normalizedNextPath, virtualContentPath(type, nextPath), false));
                    future.complete(Map.of(
                            "success", true,
                            "errors", errors,
                            "path", normalizedNextPath,
                            "oldPath", displayPath(type, itemPath)
                    ));
                    return;
                }
                if (type == HermesContentType.WIKI_ARTICLES) {
                    future.complete(moveWikiArticle(WikiArticles.id(itemPath), WikiArticles.id(nextPath)));
                    return;
                }
                requireDirectoryType(type, "Move");
                if ((type == HermesContentType.EVENTS || type == HermesContentType.QUESTS)
                        && !idFromPath(itemPath).equalsIgnoreCase(idFromPath(nextPath))) {
                    var references = incomingReferences(qxlKind(type), idFromPath(itemPath));
                    if (!references.isEmpty()) throw new IllegalArgumentException("This ID is used by "
                            + references.stream().map(reference -> reference.source()).distinct().limit(5).toList()
                            + ". Update those references in Hermes before renaming the ID.");
                }
                Path source = resolveContentPath(type, itemPath, false);
                Path target = resolveContentPath(type, nextPath, true);
                String normalizedNextPath = displayPath(type, nextPath);
                if (Files.exists(target)) {
                    throw new IllegalArgumentException("Target file already exists: " + normalizedNextPath);
                }
                backup(source, type, itemPath);
                Files.createDirectories(target.getParent());
                Files.move(source, target);
                drafts.move(type.id(), draftFile(type, itemPath), draftFile(type, nextPath), normalizedNextPath);
                List<Map<String, Object>> dirty = new ArrayList<>(plugin.getGitExportService().markDirty(type, displayPath(type, itemPath), source, true));
                dirty.addAll(plugin.getGitExportService().markDirty(type, normalizedNextPath, target, false));
                load(type).thenAccept(loaded -> {
                    Map<String, Object> result = new LinkedHashMap<>();
                    List<Map<String, Object>> errors = new ArrayList<>(loaded.errors());
                    errors.addAll(dirty);
                    result.put("success", true);
                    result.put("errors", errors);
                    result.put("path", normalizedNextPath);
                    result.put("oldPath", displayPath(type, itemPath));
                    if (loaded.content() != null) result.put("content", loaded.content());
                    future.complete(result);
                });
            } catch (Throwable e) {
                future.complete(Map.of("success", false, "errors", List.of(exceptionError("Move failed", e, displayPath(type, itemPath)))));
            }
        });
        return future;
    }

    private static WikiArticles wiki() {
        return new WikiArticles(HermesContentType.WIKI_ARTICLES.root().toPath());
    }

    private static boolean isWikiFile(Path relative) {
        return relative.getNameCount() == 2 && WikiArticles.LANGUAGES.contains(relative.getName(0).toString())
                && relative.getFileName().toString().endsWith(".md");
    }

    private List<Map<String, Object>> listWikiArticles() throws IOException {
        WikiArticles wiki = wiki();
        List<Map<String, Object>> result = new ArrayList<>();
        for (String id : wiki.ids()) {
            Map<String, Object> item = itemDto(HermesContentType.WIKI_ARTICLES, id + ".yml", wiki.files(id).getFirst(), true);
            String name = WikiArticles.name(wiki.read(id));
            if (!name.isEmpty()) item.put("name", name);
            result.add(item);
        }
        return result;
    }

    private Map<String, Object> validateWikiArticle(String itemPath, String yaml) {
        String location = displayPath(HermesContentType.WIKI_ARTICLES, itemPath);
        try {
            String id = WikiArticles.id(itemPath);
            WikiArticles.Article article = WikiArticles.fromYaml(yaml);
            List<Map<String, Object>> errors = WikiArticles.problems(id, article).stream().map(problem -> error("Wiki article", problem, location)).toList();
            List<Map<String, Object>> warnings = WikiArticles.warnings(id, article, wiki().ids()).stream().map(warning -> error("Wiki article", warning, location)).toList();
            return Map.of("valid", errors.isEmpty(), "errors", errors, "warnings", warnings);
        } catch (IOException | InvalidConfigurationException | IllegalArgumentException e) {
            return Map.of("valid", false, "errors", List.of(error("Wiki article", e.getMessage(), location)));
        }
    }

    /** Checks the Markdown file of one language, which was edited outside of the web editor. */
    private static List<Map<String, Object>> validateWikiFile(ContentFile file, String markdown) {
        return WikiArticles.title(WikiArticles.withoutSettings(markdown)).isEmpty()
                ? List.of(error("Wiki article", "The text has to start with its title, like “# The World”.", file.itemPath())) : List.of();
    }

    private void backupWikiArticle(String id) throws IOException {
        for (String language : WikiArticles.LANGUAGES) {
            backupAs(wiki().file(language, id), HermesContentType.WIKI_ARTICLES, language + "/" + id + ".md");
        }
    }

    private List<Map<String, Object>> markWikiArticleDirty(String id) {
        List<Map<String, Object>> errors = new ArrayList<>();
        for (String language : WikiArticles.LANGUAGES) {
            Path file = wiki().file(language, id);
            errors.addAll(plugin.getGitExportService().markDirty(HermesContentType.WIKI_ARTICLES, language + "/" + id + ".md", file, !Files.exists(file)));
        }
        return errors;
    }

    private Map<String, Object> deleteWikiArticle(String id) throws IOException {
        List<Path> files = wiki().files(id);
        if (files.isEmpty()) throw new IllegalArgumentException("Wiki article does not exist: " + id);
        List<String> links = wiki().linkingTo(id);
        backupWikiArticle(id);
        for (Path file : files) Files.delete(file);
        deleteDraftIfExists(HermesContentType.WIKI_ARTICLES, id);
        List<Map<String, Object>> errors = new ArrayList<>(reloadWiki());
        errors.addAll(markWikiArticleDirty(id));
        if (!links.isEmpty()) errors.add(error("Used by other articles", "These articles still link to the deleted one or belong to it: " + String.join(", ", links) + ".", id));
        return Map.of("success", true, "errors", errors, "path", id + ".yml");
    }

    private Map<String, Object> moveWikiArticle(String id, String nextId) throws IOException {
        WikiArticles wiki = wiki();
        if (wiki.files(id).isEmpty()) throw new IllegalArgumentException("Wiki article does not exist: " + id);
        if (wiki.ids().stream().anyMatch(nextId::equalsIgnoreCase)) throw new IllegalArgumentException("There is already an article with the ID " + nextId + ".");
        List<String> links = wiki.linkingTo(id);
        if (!links.isEmpty()) throw new IllegalArgumentException("These articles link to it or belong to it: " + String.join(", ", links) + ". Change them first, or change only the title.");
        backupWikiArticle(id);
        wiki.write(nextId, wiki.read(id));
        for (Path file : wiki.files(id)) Files.delete(file);
        drafts.move(HermesContentType.WIKI_ARTICLES.id(), id + ".yml", nextId + ".yml", nextId + ".yml");
        List<Map<String, Object>> errors = new ArrayList<>(reloadWiki());
        errors.addAll(markWikiArticleDirty(id));
        errors.addAll(markWikiArticleDirty(nextId));
        return Map.of("success", true, "errors", errors, "path", nextId + ".yml", "oldPath", id + ".yml");
    }

    private List<Map<String, Object>> reloadWiki() {
        // Servers without the wiki have nothing to reload.
        if (!Bukkit.getPluginManager().isPluginEnabled("Athena")) return List.of();
        List<String> answers = new ArrayList<>();
        var sender = Bukkit.createCommandSender(message ->
                answers.add(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(message)));
        try {
            if (Bukkit.dispatchCommand(sender, "athena:wiki reload") && answers.stream().noneMatch(answer -> answer.contains("failed"))) return List.of();
            return List.of(error("Reload failed", String.join(" ", answers), "Athena"));
        } catch (RuntimeException e) {
            return List.of(exceptionError("Reload failed", e, "Athena"));
        }
    }

    private List<Map<String, Object>> listTranslationItems() throws IOException {
        Set<String> itemPaths = new LinkedHashSet<>();
        for (Plugin installed : Bukkit.getPluginManager().getPlugins()) {
            collectTranslationItems(installed.getName(), installed.getDataFolder().toPath(), itemPaths);
        }
        Path plugins = Path.of("plugins");
        if (Files.isDirectory(plugins)) {
            try (var stream = Files.list(plugins)) {
                stream.filter(Files::isDirectory)
                        .forEach(path -> collectTranslationItems(path.getFileName().toString(), path, itemPaths));
            }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (String itemPath : itemPaths) {
            Path root = translationRoot(itemPath);
            result.add(itemDto(HermesContentType.TRANSLATIONS, itemPath, root, true));
        }
        result.sort(Comparator.comparing(row -> String.valueOf(row.get("id"))));
        return result;
    }

    private Map<String, Object> readTranslations(String itemPath) throws IOException {
        String pluginName = translationPluginName(itemPath);
        YamlConfiguration english = loadLanguage(itemPath, "english.yml");
        YamlConfiguration german = loadLanguage(itemPath, "german.yml");
        Map<String, Map<String, String>> rows = new LinkedHashMap<>();
        flattenTranslations(english).forEach((key, value) -> rows.computeIfAbsent(key, ignored -> new LinkedHashMap<>()).put("english", value));
        flattenTranslations(german).forEach((key, value) -> rows.computeIfAbsent(key, ignored -> new LinkedHashMap<>()).put("german", value));
        YamlConfiguration synthetic = new YamlConfiguration();
        synthetic.set("plugin", pluginName);
        List<Map<String, String>> rowList = new ArrayList<>();
        for (String key : rows.keySet().stream().sorted().toList()) {
            Map<String, String> row = rows.get(key);
            Map<String, String> entry = new LinkedHashMap<>();
            entry.put("key", key);
            entry.put("english", row.getOrDefault("english", ""));
            entry.put("german", row.getOrDefault("german", ""));
            rowList.add(entry);
        }
        synthetic.set("rows", rowList);
        return Map.of(
                "type", HermesContentType.TRANSLATIONS.id(),
                "path", translationItemPath(itemPath),
                "yaml", synthetic.saveToString(),
                "exists", true,
                "draft", readDraft(HermesContentType.TRANSLATIONS, translationItemPath(itemPath))
        );
    }

    private CompletableFuture<Map<String, Object>> publishTranslations(String itemPath, String yaml) {
        CompletableFuture<Map<String, Object>> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                TranslationWriteResult writeResult = publishTranslationsWithoutReload(itemPath, yaml);
                List<Map<String, Object>> errors = new ArrayList<>(reloadPluginByName(writeResult.pluginName()));
                errors.addAll(writeResult.errors());
                future.complete(Map.of(
                        "success", true,
                        "errors", errors,
                        "path", writeResult.pluginName()
                ));
            } catch (Throwable e) {
                future.complete(Map.of("success", false, "errors", List.of(exceptionError("Publish failed", e, translationPluginName(itemPath)))));
            }
        });
        return future;
    }

    private TranslationWriteResult publishTranslationsWithoutReload(String itemPath, String yaml) throws IOException, InvalidConfigurationException {
        String pluginName = translationPluginName(itemPath);
        YamlConfiguration synthetic = new YamlConfiguration();
        synthetic.loadFromString(yaml == null ? "" : yaml);
        String configuredPlugin = synthetic.getString("plugin", pluginName);
        if (!pluginName.equals(configuredPlugin)) {
            throw new IllegalArgumentException("Translation document plugin does not match selected item.");
        }
        String translationItemPath = translationItemPath(itemPath);
        Path root = translationRoot(itemPath);
        Path englishPath = root.resolve("english.yml");
        Path germanPath = root.resolve("german.yml");
        YamlConfiguration english = loadLanguage(itemPath, "english.yml");
        YamlConfiguration german = loadLanguage(itemPath, "german.yml");
        Map<String, String> previousEnglish = flattenTranslations(english);
        Map<String, String> previousGerman = flattenTranslations(german);
        List<Map<String, String>> rows = translationRows(synthetic);
        Set<String> nextKeys = rows.stream().map(row -> row.getOrDefault("key", "")).filter(key -> !key.isBlank()).collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        for (String key : previousEnglish.keySet()) {
            if (!nextKeys.contains(key)) english.set(key, null);
        }
        for (String key : previousGerman.keySet()) {
            if (!nextKeys.contains(key)) german.set(key, null);
        }
        for (Map<String, String> row : rows) {
            String key = row.getOrDefault("key", "").trim();
            if (key.isBlank()) {
                continue;
            }
            english.set(key, languageValue(row.getOrDefault("english", "")));
            german.set(key, languageValue(row.getOrDefault("german", "")));
        }
        backup(englishPath, HermesContentType.TRANSLATIONS, pluginName + "-english.yml");
        backup(germanPath, HermesContentType.TRANSLATIONS, pluginName + "-german.yml");
        Files.createDirectories(root);
        english.save(englishPath.toFile());
        german.save(germanPath.toFile());
        dropPublishedDraft(HermesContentType.TRANSLATIONS, translationItemPath, yaml);
        List<Map<String, Object>> errors = new ArrayList<>();
        errors.addAll(plugin.getGitExportService().markDirtyPath(translationGitPath(itemPath, "english.yml"), englishPath, false));
        errors.addAll(plugin.getGitExportService().markDirtyPath(translationGitPath(itemPath, "german.yml"), germanPath, false));
        return new TranslationWriteResult(pluginName, errors);
    }

    private TranslationValidation validateTranslations(String itemPath, String yaml) {
        List<Map<String, Object>> errors = new ArrayList<>();
        List<Map<String, Object>> warnings = new ArrayList<>();
        String pluginName = translationPluginName(itemPath);
        try {
            YamlConfiguration synthetic = new YamlConfiguration();
            synthetic.loadFromString(yaml == null ? "" : yaml);
            String configuredPlugin = synthetic.getString("plugin", pluginName);
            if (!pluginName.equals(configuredPlugin)) {
                errors.add(error("Plugin mismatch", "Translation document plugin does not match selected item.", pluginName));
            }
            Set<String> seen = new LinkedHashSet<>();
            for (Map<String, String> row : translationRows(synthetic)) {
                String key = row.getOrDefault("key", "").trim();
                if (key.isBlank()) {
                    errors.add(error("Empty translation key", "Translation rows need a non-empty key.", pluginName));
                    continue;
                }
                if (!seen.add(key)) {
                    errors.add(error("Duplicate translation key", "The key '" + key + "' appears more than once.", pluginName));
                }
                if (row.getOrDefault("english", "").isBlank()) {
                    warnings.add(error("Missing English text", key + " has no English value.", pluginName));
                }
                if (row.getOrDefault("german", "").isBlank()) {
                    warnings.add(error("Missing German text", key + " has no German value.", pluginName));
                }
            }
        } catch (InvalidConfigurationException e) {
            errors.add(exceptionError("Invalid translations", e, pluginName));
        }
        return new TranslationValidation(errors, warnings);
    }

    private void collectTranslationItems(String pluginName, Path pluginFolder, Set<String> itemPaths) {
        if (!Files.isDirectory(pluginFolder)) {
            return;
        }
        try (var stream = Files.walk(pluginFolder)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> !isIgnoredTranslationPath(path))
                    .filter(path -> isTranslationFile(path.getFileName().toString()))
                    .map(Path::getParent)
                    .filter(path -> path != null && (Files.isRegularFile(path.resolve("english.yml")) || Files.isRegularFile(path.resolve("german.yml"))))
                    .map(path -> translationItemPath(pluginName, pluginFolder, path))
                    .forEach(itemPaths::add);
        } catch (IOException ignored) {
        }
    }

    private boolean isTranslationFile(String fileName) {
        return fileName.equalsIgnoreCase("english.yml") || fileName.equalsIgnoreCase("german.yml");
    }

    private boolean isIgnoredTranslationPath(Path path) {
        String normalized = normalize(path);
        return normalized.contains("/backups/") || normalized.contains("/git-export/");
    }

    private String translationItemPath(String pluginName, Path pluginFolder, Path translationFolder) {
        String relative = normalize(pluginFolder.relativize(translationFolder));
        return relative.isBlank() || relative.equals(".") || relative.equals("languages") ? pluginName : pluginName + "/" + relative;
    }

    private YamlConfiguration loadLanguage(String itemPath, String fileName) {
        return YamlConfiguration.loadConfiguration(translationRoot(itemPath).resolve(fileName).toFile());
    }

    private Map<String, String> flattenTranslations(YamlConfiguration yaml) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String key : yaml.getKeys(true)) {
            if (yaml.isConfigurationSection(key)) {
                continue;
            }
            Object value = yaml.get(key);
            if (value instanceof List<?> list) {
                result.put(key, String.join("\n", list.stream().map(String::valueOf).toList()));
            } else if (value instanceof String || value instanceof Number || value instanceof Boolean) {
                result.put(key, String.valueOf(value));
            }
        }
        return result;
    }

    private Object languageValue(String value) {
        String text = value == null ? "" : value;
        if (text.contains("\n")) {
            return text.lines().toList();
        }
        return text;
    }

    private List<Map<String, String>> translationRows(YamlConfiguration yaml) {
        List<Map<String, String>> result = new ArrayList<>();
        for (Object raw : yaml.getList("rows", List.of())) {
            if (!(raw instanceof Map<?, ?> map)) {
                continue;
            }
            Map<String, String> row = new LinkedHashMap<>();
            row.put("key", stringValue(map, "key"));
            row.put("english", stringValue(map, "english"));
            row.put("german", stringValue(map, "german"));
            result.add(row);
        }
        return result;
    }

    private static String stringValue(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value == null ? "" : String.valueOf(value);
    }

    private Path translationRoot(String itemPath) {
        TranslationPath path = translationPath(itemPath);
        return pluginDataFolder(path.pluginName()).toPath().resolve(path.relativeFolder());
    }

    private static String translationPluginName(String itemPath) {
        return translationPath(itemPath).pluginName();
    }

    private static String translationItemPath(String itemPath) {
        TranslationPath path = translationPath(itemPath);
        return path.relativeFolder().equals("languages") ? path.pluginName() : path.pluginName() + "/" + path.relativeFolder();
    }

    private static String translationGitPath(String itemPath, String fileName) {
        TranslationPath path = translationPath(itemPath);
        return path.pluginName() + "/" + path.relativeFolder() + "/" + fileName;
    }

    private static TranslationPath translationPath(String itemPath) {
        String name = itemPath == null ? "" : itemPath.replace('\\', '/').trim();
        if (name.endsWith(".yml")) {
            name = name.substring(0, name.length() - ".yml".length());
        }
        if (name.contains("..") || name.isBlank() || name.startsWith("/") || name.endsWith("/")) {
            throw new IllegalArgumentException("Invalid translation plugin name");
        }
        int slash = name.indexOf('/');
        String pluginName = slash < 0 ? name : name.substring(0, slash);
        String relativeFolder = slash < 0 ? "languages" : name.substring(slash + 1);
        if (pluginName.isBlank() || relativeFolder.isBlank()) {
            throw new IllegalArgumentException("Invalid translation plugin name");
        }
        return new TranslationPath(pluginName, relativeFolder);
    }

    private List<Map<String, Object>> reloadSafely(HermesContentType type) {
        try {
            return switch (type) {
                case AETHER_MOBS, AETHER_CURVES -> reloadAether();
                case AETHER_SPAWNS -> reloadMobSpawns();
                case HEPHAESTUS_ITEMS, HEPHAESTUS_UPGRADES -> reloadHephaestusItems();
                case HEPHAESTUS_JOBS -> reloadHephaestusJobs();
                case HEPHAESTUS_VANILLA_RECIPES -> reloadHephaestusVanillaRecipes();
                case HEPHAESTUS_JOB_RECIPES -> reloadHephaestusJobRecipes();
                case HEPHAESTUS_SHOPS -> reloadHephaestusShops();
                case HEPHAESTUS_COSMETICS -> reloadHephaestusCosmetics();
                case HEPHAESTUS_SILK_DROPS -> reloadHephaestusSilkDrops();
                case HEPHAESTUS_REFINING -> reloadHephaestusRefining();
                case HEPHAESTUS_REPAIR -> reloadHephaestusRepair();
                case HEPHAESTUS_MATERIALS -> reloadHephaestusMaterials();
                case HECATE_CLASSES, HECATE_TRAITLINES, SPELLBOOK_SPELLS, SPELLBOOK_TRAITS, SPELLBOOK_EFFECTS -> reloadHecate();
                case HECATE_COMBAT -> reloadHecateCombat();
                case HECATE_MASTERIES -> reloadHecateMasteries();
                case HECATE_TRIALS -> reloadHecateTrials();
                case HECATE_TRAVEL_LOOKS -> reloadHecateTravelLooks();
                case ARIADNE_DUNGEONS, ARIADNE_POWERS, ARIADNE_TRIALS, ARIADNE_CHAMBERS -> reloadAriadne();
                case WIKI_ARTICLES -> reloadWiki();
                case BALANCE_PROFILES -> List.of();
                case FACTIONS_BUILDINGS -> reloadFactionsBuildings();
                case FACTIONS_BUILDING_TAGS -> reloadFactionsBuildingTags();
                case FACTIONS_PALETTES -> reloadFactionsPalettes();
                case FACTIONS_WAR_UPGRADES -> reloadFactionsWarUpgrades();
                case FACTIONS_LOGISTICS -> reloadFactionsLogistics();
                case FACTIONS_CAMPAIGN -> reloadFactionsCampaign();
                case FACTIONS_SCORING, FACTIONS_OBJECTIVES, FACTIONS_EDICTS, FACTIONS_POPULATION, FACTIONS_GEAR, FACTIONS_METAS, FACTIONS_LANDSTURM, FACTIONS_ECONOMY, FACTIONS_CHARTERS, FACTIONS_QUARTER, FACTIONS_HOME, FACTIONS_TITLES, FACTIONS_HUNGER, FACTIONS_LIVING -> reloadFactionsWarConfig(type);
                default -> List.of(error("Reload skipped", "No safe live reload is registered for this content type.", type.label()));
            };
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, type.label()));
        }
    }

    private List<Map<String, Object>> reloadPluginByName(String pluginName) {
        Plugin target = Bukkit.getPluginManager().getPlugin(pluginName);
        if (target == null || !target.isEnabled()) {
            return List.of(error("Reload skipped", pluginName + " is not enabled on this server.", pluginName));
        }
        return switch (pluginName.toLowerCase(java.util.Locale.ROOT)) {
            case "aether" -> reloadAether();
            case "hephaestus" -> reloadAllHephaestusContent();
            case "hecate", "spellbook" -> reloadHecate();
            case "factions" -> reloadFactionsBuildings();
            case "ariadne" -> reloadAriadne();
            case "athena" -> reloadWiki();
            default -> List.of(error("Reload skipped", "Hermes does not know a safe reload path for " + pluginName + ".", pluginName));
        };
    }

    private List<Map<String, Object>> reloadAllHephaestusContent() {
        List<Map<String, Object>> issues = new ArrayList<>();
        issues.addAll(reloadHephaestusItems());
        issues.addAll(reloadHephaestusJobs());
        issues.addAll(reloadHephaestusVanillaRecipes());
        issues.addAll(reloadHephaestusJobRecipes());
        issues.addAll(reloadHephaestusShops());
        issues.addAll(reloadHephaestusCosmetics());
        issues.addAll(reloadHephaestusSilkDrops());
        return issues;
    }

    private List<Map<String, Object>> reloadHephaestusCosmetics() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Hephaestus");
        if (!(target instanceof Hephaestus hephaestus) || !target.isEnabled() || hephaestus.getCosmeticWardrobe() == null) {
            return List.of(error("Reload skipped", "Hephaestus cosmetics are unavailable on this server.", "Cosmetics"));
        }
        try {
            hephaestus.getCosmeticWardrobe().reloadDefinitions();
            return List.of();
        } catch (Exception e) {
            return List.of(exceptionError("Reload failed", e, "Cosmetics"));
        }
    }

    private List<Map<String, Object>> reloadHephaestusRefining() {
        if (!(Bukkit.getPluginManager().getPlugin("Hephaestus") instanceof Hephaestus hephaestus) || !hephaestus.isEnabled()) {
            return List.of(error("Reload skipped", "Hephaestus is not enabled on this server.", "Reinforcing and Orbs"));
        }
        return hephaestus.getRefining().reload() ? List.of()
                : List.of(error("Reload failed", "refining.yml is not valid. The old rules are still in use.", "Reinforcing and Orbs"));
    }

    private List<Map<String, Object>> reloadHephaestusRepair() {
        if (!(Bukkit.getPluginManager().getPlugin("Hephaestus") instanceof Hephaestus hephaestus) || !hephaestus.isEnabled()) {
            return List.of(error("Reload skipped", "Hephaestus is not enabled on this server.", "Repairs"));
        }
        hephaestus.getRepairs().reload();
        return List.of();
    }

    /** Recipes and the items of players depend on the materials, so they start over as well. */
    private List<Map<String, Object>> reloadHephaestusMaterials() {
        if (!(Bukkit.getPluginManager().getPlugin("Hephaestus") instanceof Hephaestus hephaestus) || !hephaestus.isEnabled()) {
            return List.of(error("Reload skipped", "Hephaestus is not enabled on this server.", "Materials"));
        }
        hephaestus.itemsReloaded();
        return List.of();
    }

    private List<Map<String, Object>> reloadHephaestusSilkDrops() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Hephaestus");
        if (!(target instanceof Hephaestus hephaestus) || !target.isEnabled() || hephaestus.getBlockLibrary() == null) {
            return List.of(error("Reload skipped", "Hephaestus silk drops are unavailable on this server.", "Silk Drops"));
        }
        try {
            hephaestus.getBlockLibrary().reloadSilkDrops(hephaestus);
            return List.of();
        } catch (Exception e) {
            return List.of(exceptionError("Reload failed", e, "Silk Drops"));
        }
    }

    private List<Map<String, Object>> reloadFactionsBuildings() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Factions");
        if (!(target instanceof Factions factions) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Factions is not enabled on this server.", "Factions"));
        }
        try {
            factions.getBuildingManager().getTagManager().reload();
            factions.getBuildingManager().getBuildings().clear();
            factions.getBuildingManager().load(HermesContentType.FACTIONS_BUILDINGS.root());
            return List.of(error("Reload warning", "Factions building definitions were reloaded. Existing active building effect instances are not recreated by Hermes.", "Factions"));
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Factions"));
        }
    }

    private List<Map<String, Object>> reloadFactionsPalettes() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Factions");
        if (!(target instanceof Factions factions) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Factions is not enabled on this server.", "Factions"));
        }
        try {
            if (factions.getBuildPaletteManager() == null) {
                return List.of(error("Reload skipped", "Factions has not loaded its build palettes yet.", "Factions build palettes"));
            }
            factions.getBuildPaletteManager().load();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Factions build palettes"));
        }
    }

    private List<Map<String, Object>> reloadFactionsWarUpgrades() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Factions");
        if (!(target instanceof Factions factions) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Factions is not enabled on this server.", "Factions"));
        }
        try {
            factions.loadWarUpgrades();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Factions war upgrades"));
        }
    }

    private List<Map<String, Object>> reloadFactionsLogistics() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Factions");
        if (!(target instanceof Factions factions) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Factions is not enabled on this server.", "Factions"));
        }
        try {
            factions.loadLogistics();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Factions war logistics"));
        }
    }

    private ValidationResult validateDungeons(HermesContentType type, String itemPath, String yaml, boolean publishing) {
        List<Map<String, Object>> issues = (publishing ? HermesDungeons.problemsBeforePublishing(type, yaml) : HermesDungeons.problems(type, yaml)).stream()
                .map(problem -> error(type == HermesContentType.ARIADNE_POWERS ? "Invalid powers" : type == HermesContentType.ARIADNE_TRIALS ? "Invalid solo trials" : "Invalid dungeon", problem, displayPath(type, itemPath))).toList();
        return new ValidationResult(issues.isEmpty(), issues);
    }

    private List<Map<String, Object>> reloadAriadne() {
        // Servers without dungeons have nothing to reload.
        if (!Bukkit.getPluginManager().isPluginEnabled("Ariadne")) return List.of();
        try {
            return HermesDungeons.reload().stream().map(problem -> error("Dungeons have problems", problem, "Ariadne")).toList();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Ariadne"));
        }
    }

    /** Live-reloads one of the simple Factions war configs. */
    private List<Map<String, Object>> reloadFactionsWarConfig(HermesContentType type) {
        Plugin target = Bukkit.getPluginManager().getPlugin("Factions");
        if (!(target instanceof Factions factions) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Factions is not enabled on this server.", "Factions"));
        }
        try {
            switch (type) {
                case FACTIONS_SCORING -> factions.loadScoring();
                case FACTIONS_OBJECTIVES -> factions.loadObjectives();
                case FACTIONS_EDICTS -> factions.loadEdicts();
                case FACTIONS_POPULATION -> factions.loadPopulation();
                case FACTIONS_GEAR -> factions.loadGearNormalization();
                case FACTIONS_METAS -> factions.loadMetas();
                case FACTIONS_LANDSTURM -> factions.loadLandsturm();
                case FACTIONS_ECONOMY -> factions.loadEconomyRules();
                case FACTIONS_CHARTERS -> factions.loadTownCharters();
                case FACTIONS_QUARTER -> factions.loadWinnersQuarter();
                case FACTIONS_HOME -> factions.loadHome();
                case FACTIONS_TITLES -> factions.loadTitles();
                case FACTIONS_HUNGER -> factions.loadHunger();
                case FACTIONS_LIVING -> factions.loadLiving();
                default -> throw new IllegalArgumentException("No reload for " + type.id());
            }
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Factions " + type.label()));
        }
    }

    private List<Map<String, Object>> reloadFactionsCampaign() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Factions");
        if (!(target instanceof Factions factions) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Factions is not enabled on this server.", "Factions"));
        }
        try {
            factions.loadCampaign();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Factions war campaign"));
        }
    }

    private List<Map<String, Object>> reloadFactionsBuildingTags() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Factions");
        if (!(target instanceof Factions factions) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Factions is not enabled on this server.", "Factions"));
        }
        try {
            factions.getBuildingManager().getTagManager().reload();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Factions building tags"));
        }
    }

    private List<Map<String, Object>> reloadHephaestusJobs() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Hephaestus");
        if (!(target instanceof Hephaestus hephaestus) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Hephaestus is not enabled on this server.", "Hephaestus"));
        }
        try {
            if (hephaestus.getJobManager() == null) {
                return List.of(error("Reload skipped", "Hephaestus job manager is not available.", "Hephaestus"));
            }
            hephaestus.getJobManager().reloadJobs();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Hephaestus jobs"));
        }
    }

    private List<Map<String, Object>> reloadHephaestusVanillaRecipes() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Hephaestus");
        if (!(target instanceof Hephaestus hephaestus) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Hephaestus is not enabled on this server.", "Hephaestus"));
        }
        try {
            if (hephaestus.getVanillaRecipeManager() == null) {
                return List.of(error("Reload skipped", "Hephaestus vanilla recipe manager is not available.", "Hephaestus"));
            }
            hephaestus.getVanillaRecipeManager().reload();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Hephaestus vanilla recipes"));
        }
    }

    private List<Map<String, Object>> reloadHephaestusJobRecipes() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Hephaestus");
        if (!(target instanceof Hephaestus hephaestus) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Hephaestus is not enabled on this server.", "Hephaestus"));
        }
        try {
            if (hephaestus.getRecipeManager() == null) {
                return List.of(error("Reload skipped", "Hephaestus job recipe manager is not available.", "Hephaestus"));
            }
            hephaestus.getRecipeManager().reloadRecipes();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Hephaestus job recipes"));
        }
    }

    private List<Map<String, Object>> reloadHephaestusItems() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Hephaestus");
        if (!(target instanceof Hephaestus hephaestus) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Hephaestus is not enabled on this server.", "Hephaestus"));
        }
        try {
            hephaestus.getLibrary().reload();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Hephaestus"));
        }
    }

    private List<Map<String, Object>> reloadHephaestusShops() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Hephaestus");
        if (!(target instanceof Hephaestus hephaestus) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Hephaestus is not enabled on this server.", "Hephaestus"));
        }
        try {
            if (hephaestus.getShopManager() == null) {
                return List.of(error("Reload skipped", "Hephaestus shop manager is not available.", "Hephaestus"));
            }
            hephaestus.getShopManager().reloadShops();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Hephaestus shops"));
        }
    }

    private List<Map<String, Object>> reloadAether() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Aether");
        if (!(target instanceof Aether aether) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Aether is not enabled on this server.", "Aether"));
        }
        try {
            aether.reload();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Aether"));
        }
    }

    private List<Map<String, Object>> reloadMobSpawns() {
        Plugin target = Bukkit.getPluginManager().getPlugin("Aether");
        if (!(target instanceof Aether aether) || !target.isEnabled()) {
            return List.of(error("Reload skipped", "Aether is not enabled on this server.", "Aether"));
        }
        try {
            aether.reloadMobSpawns();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Monster camps"));
        }
    }

    private List<Map<String, Object>> reloadHecateMasteries() {
        Hecate hecate = Hecate.getInstance();
        if (hecate == null || !hecate.isEnabled()) {
            return List.of(error("Reload skipped", "Hecate is not enabled on this server.", "Hecate"));
        }
        try {
            hecate.loadMasteryConfig();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Hecate masteries"));
        }
    }

    private List<Map<String, Object>> reloadHecateTrials() {
        Hecate hecate = Hecate.getInstance();
        if (hecate == null || !hecate.isEnabled()) {
            return List.of(error("Reload skipped", "Hecate is not enabled on this server.", "Hecate"));
        }
        try {
            hecate.loadTrialConfig();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Hecate trials"));
        }
    }

    private List<Map<String, Object>> reloadHecateTravelLooks() {
        Hecate hecate = Hecate.getInstance();
        if (hecate == null || !hecate.isEnabled()) {
            return List.of(error("Reload skipped", "Hecate is not enabled on this server.", "Hecate"));
        }
        try {
            hecate.loadTravelLooks();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Hecate travel looks"));
        }
    }

    private List<Map<String, Object>> reloadHecateCombat() {
        Hecate hecate = Hecate.getInstance();
        if (hecate == null || !hecate.isEnabled()) {
            return List.of(error("Reload skipped", "Hecate is not enabled on this server.", "Hecate"));
        }
        try {
            hecate.loadCombatConfig();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Hecate combat"));
        }
    }

    /** Also reloads the Spellbook library. Reloading only that would leave skills and traits without descriptions. */
    private List<Map<String, Object>> reloadHecate() {
        Hecate hecate = Hecate.getInstance();
        if (hecate == null || !hecate.isEnabled()) {
            return List.of(error("Reload skipped", "Hecate is not enabled on this server.", "Hecate"));
        }
        try {
            hecate.reloadContent();
            return List.of();
        } catch (Throwable e) {
            return List.of(exceptionError("Reload failed", e, "Hecate"));
        }
    }

    private Map<String, Object> errorDto(FriendlyError error) {
        Map<String, Object> dto = new HashMap<>();
        dto.put("title", blankToDefault(error.getTitle(), "QXL load error"));
        dto.put("message", blankToDefault(error.getException(), error.getMessage()));
        dto.put("location", blankToDefault(error.getLocation(), ""));
        dto.put("hint", blankToDefault(error.getHint(), ""));
        return dto;
    }

    private void backup(Path live, HermesContentType type, String itemPath) throws IOException {
        if (!Files.exists(live)) {
            return;
        }
        backupAs(live, type, displayPath(type, itemPath));
    }

    private void backupAs(Path live, HermesContentType type, String name) throws IOException {
        if (!Files.exists(live)) {
            return;
        }
        String safeName = name.replace('\\', '_').replace('/', '_').replace(':', '_');
        Path backup = backupRoot.resolve(type.id()).resolve(LocalDateTime.now().format(BACKUP_FORMAT) + "-" + safeName);
        Files.createDirectories(backup.getParent());
        Files.copy(live, backup, StandardCopyOption.REPLACE_EXISTING);
    }

    private ValidationResult validateYaml(String yaml) {
        try {
            YamlConfiguration configuration = new YamlConfiguration();
            configuration.loadFromString(yaml == null ? "" : yaml);
            return new ValidationResult(true, List.of());
        } catch (InvalidConfigurationException e) {
            return new ValidationResult(false, List.of(error("Invalid YAML", e.getMessage(), "draft")));
        }
    }

    private ValidationResult validateHephaestusItem(String yaml) {
        try {
            YamlConfiguration configuration = new YamlConfiguration();
            configuration.loadFromString(yaml == null ? "" : yaml);
            BlockDropEntry.validateDrops(configuration);
            requireValid(ItemBonus.validate(configuration));
            for (String key : List.of("vanilla", "patch")) {
                String json = configuration.getString(key);
                if (json == null || json.isBlank()) {
                    continue;
                }
                JsonParser.parseString(json);
            }
            return new ValidationResult(true, List.of());
        } catch (Exception e) {
            return new ValidationResult(false, List.of(error("Invalid Hephaestus item", e.getMessage(), "draft")));
        }
    }

    private ValidationResult validateHephaestusContent(HermesContentType type, String itemPath, String yaml) {
        ValidationResult syntax = validateYaml(yaml);
        if (!syntax.valid()) {
            return syntax;
        }
        try {
            YamlConfiguration configuration = new YamlConfiguration();
            configuration.loadFromString(yaml == null ? "" : yaml);
            switch (type) {
                case HEPHAESTUS_UPGRADES -> validateHephaestusUpgrade(itemPath, configuration);
                case HEPHAESTUS_JOBS -> HJob.deserialize(configuration);
                case HEPHAESTUS_VANILLA_RECIPES -> {
                    YamlConfiguration wrapper = new YamlConfiguration();
                    ConfigurationSection recipes = wrapper.createSection("recipes");
                    copySection(configuration, recipes.createSection(virtualKey(type, itemPath)));
                    VanillaRecipe.deserialize(recipes.getConfigurationSection(virtualKey(type, itemPath)));
                }
                case HEPHAESTUS_JOB_RECIPES -> JobRecipe.deserialize(virtualKey(type, itemPath), configuration);
                case HEPHAESTUS_SHOPS -> validateHephaestusShop(configuration);
                case HEPHAESTUS_COSMETICS -> CosmeticWardrobe.validateDefinitions(configuration);
                case HEPHAESTUS_REFINING -> requireValid(RefiningConfig.validate(configuration));
                case HEPHAESTUS_REPAIR -> requireValid(RepairConfig.validate(configuration));
                case HEPHAESTUS_MATERIALS -> requireValid(materialProblems(configuration));
                case HEPHAESTUS_SILK_DROPS -> HBlockLibrary.validateSilkDrops(configuration);
                default -> {
                }
            }
            return new ValidationResult(true, List.of());
        } catch (Exception e) {
            return new ValidationResult(false, List.of(error("Invalid " + type.label(), e.getMessage(), displayPath(type, itemPath))));
        }
    }

    private static List<String> materialProblems(ConfigurationSection configuration) {
        List<String> problems = new ArrayList<>();
        ConfigurationSection replace = configuration.getConfigurationSection("replace");
        if (replace == null && configuration.contains("replace")) {
            problems.add("replace must list Minecraft items with the item of ours that takes their place.");
        }
        for (String vanilla : replace == null ? Set.<String>of() : replace.getKeys(false)) {
            if (!vanilla.matches("minecraft:[a-z0-9_]+")) {
                problems.add("Only Minecraft items can be replaced, not \"" + vanilla + "\".");
            } else if (!isItemId(replace.getString(vanilla)) || replace.getString(vanilla).startsWith("minecraft:")) {
                problems.add("Choose the item of ours that takes the place of " + vanilla + ".");
            }
        }
        if (configuration.contains("unobtainable") && !configuration.isList("unobtainable")) {
            problems.add("unobtainable must be a list of items.");
        }
        configuration.getStringList("unobtainable").stream().filter(id -> !isItemId(id)).forEach(id -> problems.add("\"" + id + "\" is not the ID of an item."));
        return problems;
    }

    private static boolean isItemId(String id) {
        return id != null && id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+");
    }

    private static void requireValid(List<String> problems) {
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ", problems));
        }
    }

    private void validateHephaestusUpgrade(String itemPath, YamlConfiguration configuration) {
        String type = configuration.getString("type", "");
        if (type.isBlank()) {
            throw new IllegalArgumentException("Upgrade type is required.");
        }
        if (configuration.getString("id", "").isBlank()) {
            throw new IllegalArgumentException("Upgrade id is required.");
        }
        File temp = new File(plugin.getDataFolder(), "hermes-validation-" + System.nanoTime() + ".yml");
        try {
            configuration.save(temp);
            HItemUpgrade upgrade = HItemUpgrade.createInstance(temp);
            if (upgrade == null) {
                throw new IllegalArgumentException("Unknown upgrade type: " + type);
            }
            upgrade.load(temp);
        } catch (Exception e) {
            throw new IllegalArgumentException(e.getMessage() == null ? "Invalid upgrade: " + itemPath : e.getMessage(), e);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
        }
    }

    private void validateHephaestusShop(YamlConfiguration configuration) {
        if (configuration.getString("name", "").isBlank()) {
            throw new IllegalArgumentException("Shop name is required.");
        }
        ConfigurationSection items = configuration.getConfigurationSection("items");
        if (items == null) {
            throw new IllegalArgumentException("Shop items section is required.");
        }
        Set<String> knownItems = new LinkedHashSet<>();
        try {
            for (Map<String, Object> item : new QxlAssetCatalogService().items()) {
                Object id = item.get("id");
                if (id != null) {
                    knownItems.add(String.valueOf(id));
                }
            }
        } catch (Throwable ignored) {
        }
        for (String itemId : items.getKeys(false)) {
            ConfigurationSection item = items.getConfigurationSection(itemId);
            if (item == null) {
                throw new IllegalArgumentException("Shop item '" + itemId + "' must be a map.");
            }
            if (!knownItems.isEmpty() && !knownItems.contains(itemId)) {
                throw new IllegalArgumentException("Unknown Hephaestus item in shop: " + itemId);
            }
            String type = item.getString("type", "BUY").toUpperCase(java.util.Locale.ROOT);
            if (!Set.of("BUY", "SELL", "BOTH").contains(type)) {
                throw new IllegalArgumentException("Invalid transaction type for " + itemId + ": " + type);
            }
            for (String numberKey : List.of("buyPrice", "sellPrice", "restockAmount", "restockTime")) {
                if (item.contains(numberKey) && !item.isInt(numberKey) && !item.isDouble(numberKey) && !item.isLong(numberKey)) {
                    throw new IllegalArgumentException(numberKey + " for " + itemId + " must be numeric.");
                }
            }
        }
    }

    private ValidationResult validateFactionsBuilding(String itemPath, String yaml) {
        ValidationResult syntax = validateYaml(yaml);
        if (!syntax.valid()) {
            return syntax;
        }
        List<Map<String, Object>> issues = new ArrayList<>();
        try {
            YamlConfiguration configuration = new YamlConfiguration();
            configuration.loadFromString(yaml == null ? "" : yaml);
            if (!configuration.contains("size")) {
                issues.add(error("Missing size", "Factions buildings should define a positive size.", displayPath(HermesContentType.FACTIONS_BUILDINGS, itemPath)));
            } else if (configuration.getInt("size", 0) <= 0) {
                issues.add(error("Invalid size", "Building size must be greater than 0.", displayPath(HermesContentType.FACTIONS_BUILDINGS, itemPath)));
            }
            var effects = configuration.getConfigurationSection("effects");
            if (effects != null) {
                for (String key : effects.getKeys(false)) {
                    String type = key.replaceAll("_.*$", "");
                    try {
                        Class<?> clazz = Class.forName("de.erethon.factions.building.effects." + type);
                        if (!de.erethon.factions.building.BuildingEffect.class.isAssignableFrom(clazz)) {
                            issues.add(error("Invalid building effect", type + " does not extend BuildingEffect.", "effects." + key));
                        }
                    } catch (ClassNotFoundException e) {
                        issues.add(error("Unknown building effect", "No Factions effect class exists for " + type + ".", "effects." + key));
                    }
                    Object raw = effects.get(key);
                    if (!(raw instanceof ConfigurationSection) && !(raw instanceof Map)) {
                        issues.add(error("Invalid building effect", "Effect " + key + " must be a YAML map.", "effects." + key));
                    }
                }
            }
            return new ValidationResult(issues.isEmpty(), issues);
        } catch (Exception e) {
            return new ValidationResult(false, List.of(error("Invalid Factions building", e.getMessage(), displayPath(HermesContentType.FACTIONS_BUILDINGS, itemPath))));
        }
    }

    private ValidationResult validateFactionsPalette(String itemPath, String yaml) {
        ValidationResult syntax = validateYaml(yaml);
        if (!syntax.valid()) {
            return syntax;
        }
        String location = displayPath(HermesContentType.FACTIONS_PALETTES, itemPath);
        try {
            YamlConfiguration configuration = new YamlConfiguration();
            configuration.loadFromString(yaml == null ? "" : yaml);
            List<Map<String, Object>> issues = new ArrayList<>();
            for (String message : de.erethon.factions.buildpalette.BuildPalette.validate(configuration)) {
                issues.add(error("Invalid build palette", message, location));
            }
            String building = configuration.getString("requiredBuilding", "");
            if (building != null && !building.isBlank() && !factionsBuildingExists(building)) {
                issues.add(error("Unknown building", "requiredBuilding '" + building + "' does not match a Factions building file.", location));
            }
            return new ValidationResult(issues.isEmpty(), issues);
        } catch (Exception e) {
            return new ValidationResult(false, List.of(error("Invalid build palette", e.getMessage(), location)));
        }
    }

    private ValidationResult validateFactionsWarUpgrades(String itemPath, String yaml) {
        ValidationResult syntax = validateYaml(yaml);
        if (!syntax.valid()) {
            return syntax;
        }
        String location = displayPath(HermesContentType.FACTIONS_WAR_UPGRADES, itemPath);
        try {
            YamlConfiguration configuration = new YamlConfiguration();
            configuration.loadFromString(yaml == null ? "" : yaml);
            List<Map<String, Object>> issues = new ArrayList<>();
            for (String message : de.erethon.factions.war.WarUpgradeConfig.validate(configuration)) {
                issues.add(error("Invalid war upgrades", message, location));
            }
            return new ValidationResult(issues.isEmpty(), issues);
        } catch (Exception e) {
            return new ValidationResult(false, List.of(error("Invalid war upgrades", e.getMessage(), location)));
        }
    }

    private static boolean isFactionsWarConfig(HermesContentType type) {
        return type == HermesContentType.FACTIONS_LOGISTICS || type == HermesContentType.FACTIONS_CAMPAIGN
                || type == HermesContentType.FACTIONS_SCORING || type == HermesContentType.FACTIONS_OBJECTIVES || type == HermesContentType.FACTIONS_EDICTS || type == HermesContentType.FACTIONS_POPULATION
                || type == HermesContentType.FACTIONS_GEAR || type == HermesContentType.FACTIONS_METAS || type == HermesContentType.FACTIONS_LANDSTURM || type == HermesContentType.FACTIONS_ECONOMY || type == HermesContentType.FACTIONS_CHARTERS || type == HermesContentType.FACTIONS_QUARTER || type == HermesContentType.FACTIONS_HOME || type == HermesContentType.FACTIONS_TITLES || type == HermesContentType.FACTIONS_HUNGER || type == HermesContentType.FACTIONS_LIVING || type == HermesContentType.HECATE_COMBAT || type == HermesContentType.HECATE_MASTERIES || type == HermesContentType.HECATE_TRIALS || type == HermesContentType.HECATE_CLASSES || type == HermesContentType.HECATE_TRAITLINES || type == HermesContentType.SPELLBOOK_SPELLS || type == HermesContentType.WORLD_POINTS || type == HermesContentType.HECATE_TRAVEL_LOOKS || type == HermesContentType.AETHER_CURVES;
    }

    /** Validates a single-file Factions war config with the plugin's own validator. */
    private ValidationResult validateFactionsWarConfig(HermesContentType type, String itemPath, String yaml) {
        return switch (type) {
            case FACTIONS_CAMPAIGN -> validateFactionsCampaign(itemPath, yaml);
            case FACTIONS_SCORING -> validateFactionsConfig(type, itemPath, yaml, "Invalid war scoring", de.erethon.factions.war.ScoringConfig::validate);
            case FACTIONS_OBJECTIVES -> validateFactionsConfig(type, itemPath, yaml, "Invalid war objectives", de.erethon.factions.war.ObjectiveConfig::validate);
            case FACTIONS_EDICTS -> validateFactionsConfig(type, itemPath, yaml, "Invalid imperial edicts", de.erethon.factions.war.edict.EdictConfig::validate);
            case FACTIONS_POPULATION -> validateFactionsConfig(type, itemPath, yaml, "Invalid alliance balance", de.erethon.factions.alliance.PopulationConfig::validate);
            case FACTIONS_GEAR -> validateFactionsConfig(type, itemPath, yaml, "Invalid war gear settings", de.erethon.factions.war.gear.GearNormalizationConfig::validate);
            case FACTIONS_METAS -> validateFactionsConfig(type, itemPath, yaml, "Invalid world boss timetable", this::validateMetaTimetable);
            case FACTIONS_LANDSTURM -> validateFactionsConfig(type, itemPath, yaml, "Invalid Landsturm settings", de.erethon.factions.war.landsturm.LandsturmConfig::validate);
            case FACTIONS_ECONOMY -> validateFactionsConfig(type, itemPath, yaml, "Invalid economy rules", de.erethon.factions.economy.EconomyRules::validate);
            case FACTIONS_CHARTERS -> validateFactionsConfig(type, itemPath, yaml, "Invalid town charters", de.erethon.factions.economy.charter.TownCharters::validate);
            case FACTIONS_QUARTER -> validateFactionsConfig(type, itemPath, yaml, "Invalid capital quarter", de.erethon.factions.war.WinnersQuarter.Settings::validate);
            case FACTIONS_HOME -> validateFactionsConfig(type, itemPath, yaml, "Invalid hearth settings", de.erethon.factions.home.HomeConfig::validate);
            case FACTIONS_TITLES -> validateFactionsConfig(type, itemPath, yaml, "Invalid faction titles", de.erethon.factions.faction.FactionTitles::validate);
            case FACTIONS_HUNGER -> validateFactionsConfig(type, itemPath, yaml, "Invalid hunger settings", de.erethon.factions.player.Hunger.Settings::validate);
            case FACTIONS_LIVING -> validateFactionsConfig(type, itemPath, yaml, "Invalid living regions", de.erethon.factions.region.living.LivingConfig::validate);
            case HECATE_COMBAT -> validateFactionsConfig(type, itemPath, yaml, "Invalid combat settings", de.erethon.hecate.combat.CombatConfig::validate);
            case HECATE_MASTERIES -> validateFactionsConfig(type, itemPath, yaml, "Invalid masteries", de.erethon.hecate.mastery.MasteryConfig::validate);
            case HECATE_CLASSES -> validateFactionsConfig(type, itemPath, yaml, "Invalid class stat curves", config -> ClassCurveValidator.validate(config,
                    key -> org.bukkit.Registry.ATTRIBUTE.get(key) != null, de.erethon.hecate.progression.LevelUtil.MAX_CHARACTER_LEVEL));
            case HECATE_TRAITLINES -> validateFactionsConfig(type, itemPath, yaml, "Invalid traitline", this::validateTraitline);
            case SPELLBOOK_SPELLS -> validateFactionsConfig(type, itemPath, yaml, "Skill description has mistakes", de.erethon.hecate.ui.SkillText::validate);
            case HECATE_TRIALS -> validateFactionsConfig(type, itemPath, yaml, "Invalid trials", de.erethon.hecate.trait.TrialConfig::validate);
            case WORLD_POINTS -> validateFactionsConfig(type, itemPath, yaml, "Watchtowers and courses have mistakes", WorldPointsConfig::validate);
            case HECATE_TRAVEL_LOOKS -> validateFactionsConfig(type, itemPath, yaml, "Invalid travel looks", de.erethon.hecate.mastery.TravelLookConfig::validate);
            case AETHER_CURVES -> validateFactionsConfig(type, itemPath, yaml, "Invalid mob curves", de.erethon.aether.combat.MobRanks::validate);
            default -> validateFactionsLogistics(itemPath, yaml);
        };
    }

    private List<String> validateTraitline(YamlConfiguration yaml) {
        List<String> problems = new ArrayList<>(de.erethon.hecate.classes.Traitline.validateTraitSlots(yaml));
        problems.addAll(de.erethon.hecate.progression.LevelBonus.validate(yaml));
        double health = yaml.contains("healthMultiplier") ? yaml.getDouble("healthMultiplier", Double.NaN) : 1;
        if (!Double.isFinite(health) || health <= 0) problems.add("healthMultiplier must be greater than 0.");
        double playerDamage = yaml.contains("playerDamageMultiplier") ? yaml.getDouble("playerDamageMultiplier", Double.NaN) : 1;
        if (!Double.isFinite(playerDamage) || playerDamage <= 0) problems.add("playerDamageMultiplier must be greater than 0.");
        var levels = yaml.getConfigurationSection("spellUnlockLevels");
        var slots = yaml.getStringList("defaultSpellSlots");
        String ultimate = yaml.getString("ultimate", "");
        if (slots.isEmpty() && ultimate.isBlank() && !yaml.contains("spellUnlockLevels")) return problems;
        if (levels == null) {
            problems.add("Provide spellUnlockLevels for the hotbar and ultimate.");
            return problems;
        }
        for (int i = 0; i < slots.size(); i++) {
            String id = slots.get(i);
            if (!levels.isInt(id) || levels.getInt(id) != i + 1) {
                problems.add("spellUnlockLevels." + id + " must be " + (i + 1) + " for this hotbar slot.");
            }
        }
        if (!ultimate.isBlank() && (!levels.isInt(ultimate) || levels.getInt(ultimate) != 5)) {
            problems.add("spellUnlockLevels." + ultimate + " must be 5 for the ultimate.");
        }
        return problems;
    }

    /** The timetable's own checks, plus: every meta must name an event QuestsXL knows. */
    private List<String> validateMetaTimetable(YamlConfiguration yaml) {
        return validateMetaTimetable(yaml, null);
    }

    private List<String> validateMetaTimetable(YamlConfiguration yaml, ContentCompilation qxlOverlay) {
        List<String> problems = new ArrayList<>(de.erethon.factions.meta.MetaTimetableConfig.validate(yaml));
        var section = yaml.getConfigurationSection("metas");
        var events = QuestsXL.get() == null ? null : QuestsXL.get().getEventManager();
        if (section == null) return problems;
        for (String id : section.getKeys(false)) {
            String event = section.getString(id + ".event", "");
            if (event.isBlank()) continue;
            boolean knownInOverlay = qxlOverlay != null && qxlOverlay.snapshot()
                    .map(s -> s.symbolGraph().contains(ContentKind.EVENT, event))
                    .orElse(false);
            boolean knownLive = events != null && events.getByID(event) != null;
            if (!knownInOverlay && !knownLive) {
                problems.add("metas." + id + ".event: QuestsXL has no event '" + event + "'.");
            }
        }
        return problems;
    }

    private Map<String, Object> validateWithOverlay(HermesContentType type, String itemPath, String yaml,
                                                      ContentCompilation qxlOverlay, List<BatchItem> batchItems) {
        if (type == HermesContentType.FACTIONS_METAS) {
            ValidationResult metaValidation = validateFactionsConfig(type, itemPath, yaml,
                    "Invalid world boss timetable", cfg -> validateMetaTimetable(cfg, qxlOverlay));
            return Map.of("valid", metaValidation.valid(), "errors", metaValidation.errors(), "warnings", List.of());
        }
        if (type == HermesContentType.AETHER_SPAWNS) {
            return validateMobSpawns(itemPath, yaml, mobIds(batchItems.stream().filter(item -> item.type() == HermesContentType.AETHER_MOBS).map(BatchItem::path)));
        }
        Map<String, Object> base = validate(type, itemPath, yaml);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> errors = new ArrayList<>((List<Map<String, Object>>) base.getOrDefault("errors", List.of()));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> warnings = new ArrayList<>((List<Map<String, Object>>) base.getOrDefault("warnings", List.of()));
        if (type == HermesContentType.WORLD_POINTS) {
            errors.addAll(validateWorldPointRespawns(itemPath, yaml, batchItems));
        }
        if (type == HermesContentType.HECATE_TRIALS) {
            warnings.addAll(validateTrialCrossReferences(itemPath, yaml, qxlOverlay, batchItems));
        }
        return Map.of("valid", errors.isEmpty(), "errors", errors, "warnings", warnings);
    }

    /** @param newMobs the IDs of mobs that are published together with the file, in lower case */
    private Map<String, Object> validateMobSpawns(String itemPath, String yaml, Set<String> newMobs) {
        Map<String, Boolean> monsters = new HashMap<>();
        if (Bukkit.getPluginManager().getPlugin("Aether") instanceof Aether aether && aether.isEnabled()) {
            for (var mob : aether.getCreatureManager().getCreatures()) {
                monsters.put(mob.getID().toLowerCase(java.util.Locale.ROOT), mob.getMobCategoryOverride() == net.minecraft.world.entity.MobCategory.MONSTER);
            }
        }
        Set<String> regions = new java.util.HashSet<>();
        if (Bukkit.getPluginManager().getPlugin("Factions") instanceof Factions factions && factions.isEnabled()) {
            factions.getRegionManager().getCaches().values().forEach(cache -> cache.forEach(region -> regions.add(region.getName())));
        }
        Set<String> biomes = new java.util.HashSet<>(QxlAssetCatalogService.biomeIds());
        ValidationResult result = validateFactionsConfig(HermesContentType.AETHER_SPAWNS, itemPath, yaml, "Invalid monster camps", config -> MobSpawnValidator.validate(config, regions, biomes, mob -> {
            String id = mob.toLowerCase(java.util.Locale.ROOT);
            return monsters.isEmpty() || monsters.containsKey(id) || newMobs.contains(id);
        }));
        // Mobs from the same batch may have become monsters
        ValidationResult others = validateFactionsConfig(HermesContentType.AETHER_SPAWNS, itemPath, yaml, "Not a monster", config -> MobSpawnValidator.notMonsters(config, mob -> {
            String id = mob.toLowerCase(java.util.Locale.ROOT);
            return !newMobs.contains(id) && Boolean.FALSE.equals(monsters.get(id));
        }));
        return Map.of("valid", result.valid(), "errors", result.errors(), "warnings", result.valid() ? others.errors() : List.of());
    }

    private static Set<String> mobIds(Stream<String> paths) {
        return paths.map(path -> idFromPath(path).toLowerCase(java.util.Locale.ROOT)).collect(java.util.stream.Collectors.toSet());
    }

    private List<Map<String, Object>> validateWorldPointRespawns(String itemPath, String yaml, List<BatchItem> batchItems) {
        List<Map<String, Object>> errors = new ArrayList<>();
        try {
            YamlConfiguration cfg = new YamlConfiguration();
            cfg.loadFromString(yaml == null ? "" : yaml);
            ConfigurationSection watchtowers = cfg.getConfigurationSection("watchtowers");
            if (watchtowers == null) return errors;
            Set<String> respawns = knownRespawnIds(batchItems);
            if (respawns.isEmpty()) return errors;
            String location = displayPath(HermesContentType.WORLD_POINTS, itemPath);
            for (String id : watchtowers.getKeys(false)) {
                String respawn = watchtowers.getString(id + ".respawnPoint", "").trim();
                if (!respawn.isEmpty() && !respawns.contains(respawn.toLowerCase(java.util.Locale.ROOT))) {
                    errors.add(error("Unknown watchtower respawn",
                            "watchtowers." + id + ".respawnPoint: Unknown respawn point '" + respawn + "'.", location));
                }
            }
        } catch (InvalidConfigurationException ignored) {
        }
        return errors;
    }

    private Set<String> knownRespawnIds(List<BatchItem> batchItems) {
        Set<String> ids = new java.util.HashSet<>();
        String respawnYaml = batchItems.stream()
                .filter(item -> item.type() == HermesContentType.RESPAWNS)
                .map(BatchItem::yaml)
                .findFirst()
                .orElse(null);
        try {
            YamlConfiguration cfg = new YamlConfiguration();
            if (respawnYaml != null) {
                cfg.loadFromString(respawnYaml);
            } else if (QuestsXL.RESPAWNS != null && QuestsXL.RESPAWNS.isFile()) {
                cfg.loadFromString(Files.readString(QuestsXL.RESPAWNS.toPath(), StandardCharsets.UTF_8));
            }
            for (String key : cfg.getKeys(false)) {
                ids.add(key.toLowerCase(java.util.Locale.ROOT));
            }
        } catch (Exception ignored) {
        }
        return ids;
    }

    private List<Map<String, Object>> validateTrialCrossReferences(String itemPath, String yaml, ContentCompilation qxlOverlay, List<BatchItem> batchItems) {
        List<Map<String, Object>> warnings = new ArrayList<>();
        try {
            YamlConfiguration cfg = new YamlConfiguration();
            cfg.loadFromString(yaml == null ? "" : yaml);
            ConfigurationSection trials = cfg.getConfigurationSection("trials");
            if (trials == null) return warnings;
            Set<String> referenced = collectTraitTrialIds(qxlOverlay);
            referenced.addAll(soloTrialIds(batchItems));
            String location = displayPath(HermesContentType.HECATE_TRIALS, itemPath);
            for (String trialId : trials.getKeys(false)) {
                if ("dead_lands_source".equalsIgnoreCase(trialId)) continue;
                if (!referenced.contains(trialId.toLowerCase(java.util.Locale.ROOT))) {
                    warnings.add(error("Unreferenced trial",
                            "trials." + trialId + ": There is no solo trial with this ID, and no quest, event or interaction uses trait_trial for '" + trialId + "'.",
                            location));
                }
            }
        } catch (Exception ignored) {
        }
        return warnings;
    }

    /** The trials that have a chamber of their own. */
    private static Set<String> soloTrialIds(List<BatchItem> batchItems) {
        YamlConfiguration cfg = new YamlConfiguration();
        try {
            String own = batchItems.stream().filter(item -> item.type() == HermesContentType.ARIADNE_TRIALS).map(BatchItem::yaml).findFirst().orElse(null);
            File file = HermesContentType.ARIADNE_TRIALS.root();
            if (own != null) cfg.loadFromString(own);
            else if (file.isFile()) cfg.load(file);
        } catch (IOException | InvalidConfigurationException e) {
            return Set.of();
        }
        ConfigurationSection trials = cfg.getConfigurationSection("trials");
        return trials == null ? Set.of() : trials.getKeys(false);
    }

    private Set<String> collectTraitTrialIds(ContentCompilation qxlOverlay) throws IOException {
        Set<String> ids = new java.util.HashSet<>();
        ContentCompilation compilation = qxlOverlay != null ? qxlOverlay : qxlCompiler.compile(qxlSources());
        compilation.snapshot().ifPresent(snapshot -> snapshot.documents().forEach(doc ->
                scanTraitTrials(doc.document(), ids)));
        return ids;
    }

    private void scanTraitTrials(Object node, Set<String> ids) {
        if (node instanceof ConfigurationSection section) {
            if ("trait_trial".equalsIgnoreCase(section.getString("type"))
                    || "trait_trial".equalsIgnoreCase(section.getName())) {
                String trial = section.getString("trial", "").trim();
                if (!trial.isEmpty()) ids.add(trial.toLowerCase(java.util.Locale.ROOT));
            }
            for (String key : section.getKeys(false)) {
                scanTraitTrials(section.get(key), ids);
            }
        } else if (node instanceof Map<?, ?> map) {
            if ("trait_trial".equalsIgnoreCase(String.valueOf(map.get("type")))) {
                Object trial = map.get("trial");
                if (trial != null) ids.add(String.valueOf(trial).trim().toLowerCase(java.util.Locale.ROOT));
            }
            for (Object value : map.values()) scanTraitTrials(value, ids);
        } else if (node instanceof List<?> list) {
            for (Object entry : list) scanTraitTrials(entry, ids);
        }
    }

    private ValidationResult validateFactionsConfig(HermesContentType type, String itemPath, String yaml, String title,
                                                    java.util.function.Function<YamlConfiguration, List<String>> validator) {
        ValidationResult syntax = validateYaml(yaml);
        if (!syntax.valid()) {
            return syntax;
        }
        String location = displayPath(type, itemPath);
        try {
            YamlConfiguration configuration = new YamlConfiguration();
            configuration.loadFromString(yaml == null ? "" : yaml);
            List<Map<String, Object>> issues = new ArrayList<>();
            for (String message : validator.apply(configuration)) {
                issues.add(error(title, message, location));
            }
            return new ValidationResult(issues.isEmpty(), issues);
        } catch (Exception e) {
            return new ValidationResult(false, List.of(error(title, e.getMessage(), location)));
        }
    }

    private ValidationResult validateFactionsLogistics(String itemPath, String yaml) {
        ValidationResult syntax = validateYaml(yaml);
        if (!syntax.valid()) {
            return syntax;
        }
        String location = displayPath(HermesContentType.FACTIONS_LOGISTICS, itemPath);
        try {
            YamlConfiguration configuration = new YamlConfiguration();
            configuration.loadFromString(yaml == null ? "" : yaml);
            List<Map<String, Object>> issues = new ArrayList<>();
            for (String message : de.erethon.factions.war.LogisticsConfig.validate(configuration)) {
                issues.add(error("Invalid war logistics", message, location));
            }
            return new ValidationResult(issues.isEmpty(), issues);
        } catch (Exception e) {
            return new ValidationResult(false, List.of(error("Invalid war logistics", e.getMessage(), location)));
        }
    }

    private ValidationResult validateFactionsCampaign(String itemPath, String yaml) {
        ValidationResult syntax = validateYaml(yaml);
        if (!syntax.valid()) {
            return syntax;
        }
        String location = displayPath(HermesContentType.FACTIONS_CAMPAIGN, itemPath);
        try {
            YamlConfiguration configuration = new YamlConfiguration();
            configuration.loadFromString(yaml == null ? "" : yaml);
            List<Map<String, Object>> issues = new ArrayList<>();
            for (String message : de.erethon.factions.war.campaign.CampaignConfig.validate(configuration)) {
                issues.add(error("Invalid war campaign", message, location));
            }
            return new ValidationResult(issues.isEmpty(), issues);
        } catch (Exception e) {
            return new ValidationResult(false, List.of(error("Invalid war campaign", e.getMessage(), location)));
        }
    }

    private boolean factionsBuildingExists(String id) throws IOException {
        Path root = HermesContentType.FACTIONS_BUILDINGS.root().toPath();
        if (!Files.isDirectory(root)) {
            return true; // Cannot check without the buildings folder; the plugin reports it on load.
        }
        String fileName = id + ".yml";
        try (var files = Files.walk(root)) {
            return files.anyMatch(file -> file.getFileName().toString().equalsIgnoreCase(fileName));
        }
    }

    private List<Map<String, Object>> listVirtualHephaestusItems(HermesContentType type) throws IOException {
        List<Map<String, Object>> result = new ArrayList<>();
        if (type == HermesContentType.HEPHAESTUS_JOBS || type == HermesContentType.HEPHAESTUS_VANILLA_RECIPES) {
            Path file = virtualRootFile(type);
            if (!Files.exists(file)) {
                return result;
            }
            YamlConfiguration config = YamlConfiguration.loadConfiguration(file.toFile());
            ConfigurationSection root = config.getConfigurationSection(virtualRootSection(type));
            if (root == null) {
                return result;
            }
            for (String key : root.getKeys(false).stream().sorted().toList()) {
                result.add(virtualItemDto(type, virtualFileName(type) + "#" + key, file, key));
            }
            return result;
        }
        Path root = requireRoot(type);
        if (!Files.exists(root)) {
            Files.createDirectories(root);
        }
        try (var stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".yml") || path.getFileName().toString().endsWith(".yaml"))
                    .sorted(Comparator.comparing(path -> root.relativize(path).toString()))
                    .forEach(path -> collectVirtualRecipeItems(type, root, path, result));
        }
        result.sort(Comparator
                .<Map<String, Object>, String>comparing(row -> String.valueOf(row.get("id")))
                .thenComparing(row -> String.valueOf(row.get("path"))));
        return result;
    }

    private void collectVirtualRecipeItems(HermesContentType type, Path root, Path path, List<Map<String, Object>> result) {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(path.toFile());
        ConfigurationSection recipes = config.getConfigurationSection("recipes");
        if (recipes == null) {
            return;
        }
        String relative = normalize(root.relativize(path));
        for (String key : recipes.getKeys(false).stream().sorted().toList()) {
            String jobId = recipes.getString(key + ".jobId", "");
            String id = jobId == null || jobId.isBlank() ? key : jobId + "/" + key;
            Map<String, Object> dto = virtualItemDto(type, relative + "#" + key, path, id);
            String name = recipes.getString(key + ".displayName", "");
            if (!name.isBlank()) dto.put("name", name);
            result.add(dto);
        }
    }

    private Map<String, Object> readVirtualHephaestus(HermesContentType type, String itemPath) throws IOException {
        VirtualPath virtual = resolveVirtualPath(type, itemPath, false);
        YamlConfiguration config = YamlConfiguration.loadConfiguration(virtual.file().toFile());
        ConfigurationSection root = config.getConfigurationSection(virtualRootSection(type));
        ConfigurationSection section = root == null ? null : root.getConfigurationSection(virtual.key());
        String yaml = section == null ? "" : sectionToYaml(section);
        return Map.of(
                "type", type.id(),
                "path", virtual.displayPath(),
                "yaml", yaml,
                "exists", section != null,
                "draft", readDraft(type, virtual.displayPath())
        );
    }

    private void publishVirtualHephaestus(HermesContentType type, String itemPath, String yaml) throws IOException, InvalidConfigurationException {
        VirtualPath virtual = resolveVirtualPath(type, itemPath, true);
        backup(virtual.file(), type, virtual.displayPath());
        Files.createDirectories(virtual.file().getParent());
        YamlConfiguration config = Files.exists(virtual.file()) ? YamlConfiguration.loadConfiguration(virtual.file().toFile()) : new YamlConfiguration();
        YamlConfiguration entry = new YamlConfiguration();
        entry.loadFromString(yaml == null ? "" : yaml);
        ConfigurationSection root = config.getConfigurationSection(virtualRootSection(type));
        if (root == null) {
            root = config.createSection(virtualRootSection(type));
        }
        root.set(virtual.key(), null);
        copySection(entry, root.createSection(virtual.key()));
        config.save(virtual.file().toFile());
    }

    private void deleteVirtualHephaestus(HermesContentType type, String itemPath) throws IOException {
        VirtualPath virtual = resolveVirtualPath(type, itemPath, false);
        backup(virtual.file(), type, virtual.displayPath());
        YamlConfiguration config = YamlConfiguration.loadConfiguration(virtual.file().toFile());
        ConfigurationSection root = config.getConfigurationSection(virtualRootSection(type));
        if (root != null) {
            root.set(virtual.key(), null);
            config.save(virtual.file().toFile());
        }
    }

    private void moveVirtualHephaestus(HermesContentType type, String itemPath, String nextPath) throws IOException, InvalidConfigurationException {
        VirtualPath source = resolveVirtualPath(type, itemPath, false);
        VirtualPath target = resolveVirtualPath(type, nextPath, true);
        if (Files.exists(target.file())) {
            YamlConfiguration targetConfig = YamlConfiguration.loadConfiguration(target.file().toFile());
            ConfigurationSection targetRoot = targetConfig.getConfigurationSection(virtualRootSection(type));
            if (targetRoot != null && targetRoot.contains(target.key())) {
                throw new IllegalArgumentException("Target entry already exists: " + target.displayPath());
            }
        }
        YamlConfiguration sourceConfig = YamlConfiguration.loadConfiguration(source.file().toFile());
        ConfigurationSection sourceRoot = sourceConfig.getConfigurationSection(virtualRootSection(type));
        ConfigurationSection sourceSection = sourceRoot == null ? null : sourceRoot.getConfigurationSection(source.key());
        if (sourceSection == null) {
            throw new IllegalArgumentException("Source entry does not exist: " + source.displayPath());
        }
        String yaml = sectionToYaml(sourceSection);
        publishVirtualHephaestus(type, target.displayPath(), yaml);
        deleteVirtualHephaestus(type, source.displayPath());
    }

    private VirtualPath resolveVirtualPath(HermesContentType type, String itemPath, boolean allowCreate) throws IOException {
        String normalized = normalizeVirtualItemPath(type, itemPath);
        int hash = normalized.lastIndexOf('#');
        if (hash <= 0 || hash == normalized.length() - 1) {
            throw new IllegalArgumentException("Virtual Hephaestus entries use file.yml#entryId paths.");
        }
        String filePart = normalized.substring(0, hash);
        String key = normalized.substring(hash + 1);
        Path file;
        if (type == HermesContentType.HEPHAESTUS_JOBS || type == HermesContentType.HEPHAESTUS_VANILLA_RECIPES) {
            file = virtualRootFile(type);
            filePart = virtualFileName(type);
        } else {
            Path root = requireRoot(type);
            file = root.resolve(filePart).normalize();
            if (!file.startsWith(root.normalize())) {
                throw new IllegalArgumentException("Invalid content path");
            }
            if (!file.getFileName().toString().endsWith(".yml") && !file.getFileName().toString().endsWith(".yaml")) {
                throw new IllegalArgumentException("Job recipe files must be YAML files.");
            }
        }
        if (!allowCreate && !Files.exists(file)) {
            throw new IllegalArgumentException("Content file does not exist: " + filePart);
        }
        return new VirtualPath(file, key, filePart + "#" + key);
    }

    private Path virtualContentPath(HermesContentType type, String itemPath) throws IOException {
        return resolveVirtualPath(type, itemPath, true).file();
    }

    private Path virtualRootFile(HermesContentType type) {
        Path root = pluginDataFolder("Hephaestus").toPath();
        if (type == HermesContentType.HEPHAESTUS_JOBS) {
            return root.resolve("jobs.yml");
        }
        if (type == HermesContentType.HEPHAESTUS_VANILLA_RECIPES) {
            return root.resolve("vanilla_recipes.yml");
        }
        throw new IllegalArgumentException("No aggregate file for " + type.id());
    }

    private String virtualFileName(HermesContentType type) {
        if (type == HermesContentType.HEPHAESTUS_JOBS) {
            return "jobs.yml";
        }
        if (type == HermesContentType.HEPHAESTUS_VANILLA_RECIPES) {
            return "vanilla_recipes.yml";
        }
        return "";
    }

    private static String virtualRootSection(HermesContentType type) {
        if (type == HermesContentType.HEPHAESTUS_JOBS) {
            return "jobs";
        }
        return "recipes";
    }

    private static String normalizeVirtualItemPath(HermesContentType type, String itemPath) {
        String path = itemPath == null ? "" : itemPath.replace('\\', '/').trim();
        if (path.isBlank()) {
            throw new IllegalArgumentException("Missing item path");
        }
        if (!path.contains("#")) {
            if (type == HermesContentType.HEPHAESTUS_JOBS) {
                return "jobs.yml#" + path.replaceFirst("\\.ya?ml$", "");
            }
            if (type == HermesContentType.HEPHAESTUS_VANILLA_RECIPES) {
                return "vanilla_recipes.yml#" + path.replaceFirst("\\.ya?ml$", "");
            }
            path = (path.endsWith(".yml") || path.endsWith(".yaml")) ? path : path + ".yml";
            return path + "#" + idFromPath(path);
        }
        String file = path.substring(0, path.lastIndexOf('#'));
        String key = path.substring(path.lastIndexOf('#') + 1).trim();
        if (type == HermesContentType.HEPHAESTUS_JOBS) {
            file = "jobs.yml";
        } else if (type == HermesContentType.HEPHAESTUS_VANILLA_RECIPES) {
            file = "vanilla_recipes.yml";
        } else if (!file.endsWith(".yml") && !file.endsWith(".yaml")) {
            file = file + ".yml";
        }
        return file + "#" + key;
    }

    private String sectionToYaml(ConfigurationSection section) {
        YamlConfiguration out = new YamlConfiguration();
        for (String key : section.getKeys(false)) {
            out.set(key, section.get(key));
        }
        return out.saveToString();
    }

    private void copySection(ConfigurationSection from, ConfigurationSection to) {
        for (String key : from.getKeys(false)) {
            Object value = from.get(key);
            if (value instanceof ConfigurationSection child) {
                copySection(child, to.createSection(key));
            } else {
                to.set(key, value);
            }
        }
    }

    private Map<String, Object> virtualItemDto(HermesContentType type, String displayPath, Path path, String id) {
        Map<String, Object> dto = itemDto(type, displayPath, path, true);
        dto.put("id", id);
        return dto;
    }

    private static boolean isHephaestusContent(HermesContentType type) {
        return type == HermesContentType.HEPHAESTUS_UPGRADES
                || type == HermesContentType.HEPHAESTUS_JOBS
                || type == HermesContentType.HEPHAESTUS_VANILLA_RECIPES
                || type == HermesContentType.HEPHAESTUS_JOB_RECIPES
                || type == HermesContentType.HEPHAESTUS_SHOPS
                || type == HermesContentType.HEPHAESTUS_COSMETICS
                || type == HermesContentType.HEPHAESTUS_SILK_DROPS
                || type == HermesContentType.HEPHAESTUS_REFINING
                || type == HermesContentType.HEPHAESTUS_REPAIR
                || type == HermesContentType.HEPHAESTUS_MATERIALS;
    }

    private static boolean isVirtualHephaestusType(HermesContentType type) {
        return type == HermesContentType.HEPHAESTUS_JOBS
                || type == HermesContentType.HEPHAESTUS_VANILLA_RECIPES
                || type == HermesContentType.HEPHAESTUS_JOB_RECIPES;
    }

    private static String virtualKey(HermesContentType type, String itemPath) {
        String normalized = normalizeVirtualItemPath(type, itemPath);
        return normalized.substring(normalized.lastIndexOf('#') + 1);
    }

    private Map<String, Object> readDraft(HermesContentType type, String itemPath) throws IOException {
        HermesDrafts.Draft draft = drafts.read(type.id(), draftFile(type, itemPath));
        if (draft == null) {
            return Map.of("exists", false);
        }
        Map<String, Object> result = draftDto(draft);
        result.put("exists", true);
        result.put("yaml", draft.yaml());
        return result;
    }

    /** Keeps the draft if somebody works on something else than what was published. */
    private void dropPublishedDraft(HermesContentType type, String itemPath, String yaml) throws IOException {
        HermesDrafts.Draft draft = drafts.read(type.id(), draftFile(type, itemPath));
        if (draft != null && draft.version().equals(HermesDrafts.version(yaml))) deleteDraftIfExists(type, itemPath);
    }

    private void deleteDraftIfExists(HermesContentType type, String itemPath) throws IOException {
        drafts.delete(type.id(), draftFile(type, itemPath));
    }

    private static void requireDirectoryType(HermesContentType type, String operation) {
        if (!type.directory()) {
            throw new IllegalArgumentException(operation + " is only supported for file-based content types.");
        }
    }

    private Map<String, Object> itemDto(HermesContentType type, String displayPath, Path path, boolean exists) {
        Map<String, Object> dto = new HashMap<>();
        dto.put("type", type.id());
        dto.put("path", displayPath);
        dto.put("id", idFromPath(displayPath));
        dto.put("exists", exists);
        try {
            // One lookup for both values: with thousands of files on a mounted folder each extra one adds seconds.
            BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
            dto.put("updatedAt", attributes.lastModifiedTime().toInstant().toString());
            dto.put("size", attributes.size());
        } catch (IOException ignored) {
        }
        return dto;
    }

    private Path resolveContentPath(HermesContentType type, String itemPath, boolean allowCreate) throws IOException {
        if (!type.directory()) {
            return type.root().toPath();
        }
        Path root = requireRoot(type);
        String normalized = normalizeItemPath(itemPath);
        if (normalized.isBlank()) {
            throw new IllegalArgumentException("Missing item path");
        }
        Path target = root.resolve(normalized).normalize();
        if (!target.startsWith(root.normalize())) {
            throw new IllegalArgumentException("Invalid content path");
        }
        if (!allowCreate && !Files.exists(target)) {
            throw new IllegalArgumentException("Content file does not exist: " + normalized);
        }
        return target;
    }

    private Path resolveDraftPath(HermesContentType type, String itemPath) {
        return drafts.file(type.id(), draftFile(type, itemPath));
    }

    private static String draftFile(HermesContentType type, String itemPath) {
        String relative = isVirtualHephaestusType(type)
                ? normalizeVirtualItemPath(type, itemPath)
                : type == HermesContentType.TRANSLATIONS ? translationPluginName(itemPath) + ".yml"
                : type.directory() ? normalizeItemPath(itemPath) : type.root().getName();
        return relative.replace('#', '_');
    }

    private Path requireRoot(HermesContentType type) throws IOException {
        Path root = type.root().toPath();
        if (!Files.exists(root)) {
            Files.createDirectories(root);
        }
        return root;
    }

    private static String normalizeItemPath(String itemPath) {
        String path = itemPath == null ? "" : itemPath.replace('\\', '/').trim();
        if (path.isBlank()) {
            return "";
        }
        if (!path.endsWith(".yml") && !path.endsWith(".yaml")) {
            path = path + ".yml";
        }
        return path;
    }

    private static boolean matchesContentExtension(HermesContentType type, Path path) {
        String name = path.getFileName().toString().toLowerCase();
        if (type == HermesContentType.DAEDALUS_MODELS) {
            return name.endsWith(".bbmodel");
        }
        return name.endsWith(".yml") || name.endsWith(".yaml");
    }

    private static String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }

    private static String displayPath(HermesContentType type, String itemPath) {
        if (isVirtualHephaestusType(type)) {
            return normalizeVirtualItemPath(type, itemPath);
        }
        if (type == HermesContentType.TRANSLATIONS) {
            return translationPluginName(itemPath);
        }
        return type.directory() ? normalizeItemPath(itemPath) : type.root().getName();
    }

    private static File pluginDataFolder(String pluginName) {
        Plugin plugin = Bukkit.getPluginManager().getPlugin(pluginName);
        return plugin == null ? new File("plugins", pluginName) : plugin.getDataFolder();
    }

    private static String idFromPath(String path) {
        String file = path.replace('\\', '/');
        int slash = file.lastIndexOf('/');
        if (slash >= 0) {
            file = file.substring(slash + 1);
        }
        int dot = file.lastIndexOf('.');
        return dot > 0 ? file.substring(0, dot) : file;
    }

    private static Map<String, Object> error(String title, String message, String location) {
        return Map.of(
                "title", title == null ? "Error" : title,
                "message", message == null ? "" : message,
                "location", location == null ? "" : location
        );
    }

    private static Map<String, Object> exceptionError(String title, Throwable throwable, String location) {
        Map<String, Object> dto = new HashMap<>();
        dto.put("title", title == null ? "Error" : title);
        dto.put("message", throwable.getMessage() == null ? throwable.toString() : throwable.getMessage());
        dto.put("location", location == null ? "" : location);
        dto.put("hint", "");
        // The trace is for whoever runs the server, not for the browser.
        java.util.logging.Logger.getLogger("Hermes").log(java.util.logging.Level.WARNING, dto.get("title") + " (" + dto.get("location") + ")", throwable);
        return dto;
    }

    private static String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private record ValidationResult(boolean valid, List<Map<String, Object>> errors) {
    }

    private record BalanceValidation(List<Map<String, Object>> errors, List<Map<String, Object>> warnings) {
    }

    private record TranslationValidation(List<Map<String, Object>> errors, List<Map<String, Object>> warnings) {
    }

    private record BatchItem(HermesContentType type, String path, String yaml, String baseVersion, String draftVersion) {
        BatchItem(HermesContentType type, String path, String yaml) {
            this(type, path, yaml, null, null);
        }
    }

    private record PublishWriteResult(String path, List<Map<String, Object>> errors) {
    }

    private record TranslationWriteResult(String pluginName, List<Map<String, Object>> errors) {
    }

    private record TranslationPath(String pluginName, String relativeFolder) {
    }

    private record VirtualPath(Path file, String key, String displayPath) {
    }
}
