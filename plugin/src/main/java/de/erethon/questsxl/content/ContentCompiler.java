package de.erethon.questsxl.content;

import de.erethon.questsxl.language.ComponentSyntax;
import de.erethon.questsxl.language.LanguageException;
import de.erethon.questsxl.language.NamedTemplates;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.MarkedYAMLException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Side-effect-free compiler front-end. It never activates content or touches Bukkit runtime state. */
public final class ContentCompiler {
    private static final Map<String, ContentKind> REFERENCE_KEYS = Map.of(
            "quest", ContentKind.QUEST,
            "event", ContentKind.EVENT,
            "dialogue", ContentKind.DIALOGUE,
            "macro", ContentKind.MACRO, "ref", ContentKind.NAMED_LOCATION);

    private final ContentValidatorRegistry validators;

    public ContentCompiler() {
        this(ContentValidatorRegistry.global());
    }

    public ContentCompiler(ContentValidatorRegistry validators) {
        this.validators = validators;
    }

    public ContentCompilation compile(List<ContentSource> sources) {
        List<ContentDiagnostic> diagnostics = new ArrayList<>();
        List<CompiledContent> documents = new ArrayList<>();
        Map<ContentKind, Map<String, ContentSymbol>> symbols = new EnumMap<>(ContentKind.class);

        for (ContentSource source : sources) {
            String normalizedId = normalize(source.id());
            ContentSymbol previous = symbols.computeIfAbsent(source.kind(), ignored -> new LinkedHashMap<>())
                    .putIfAbsent(normalizedId, new ContentSymbol(source.kind(), source.id(), source.path()));
            if (previous != null) {
                diagnostics.add(ContentDiagnostic.error("QXL-DUPLICATE-ID",
                        "Duplicate " + source.kind().name().toLowerCase(Locale.ROOT) + " id '" + source.id()
                                + "' (first declared in " + previous.source() + ")", source, ""));
            }
            YamlConfiguration yaml = new YamlConfiguration();
            try {
                loadSafe(yaml, source.yaml());
                documents.add(new CompiledContent(source, yaml));
                if (source.kind() == ContentKind.EVENT && de.erethon.questsxl.livingworld.EventVariants.hasVariants(yaml)) {
                    Map<String, ContentSymbol> events = symbols.get(ContentKind.EVENT);
                    for (String variant : yaml.getConfigurationSection(de.erethon.questsxl.livingworld.EventVariants.VARIANTS).getKeys(false)) {
                        String variantId = source.id() + "_" + variant;
                        events.putIfAbsent(normalize(variantId), new ContentSymbol(ContentKind.EVENT, variantId, source.path()));
                    }
                }
            } catch (RuntimeException exception) {
                diagnostics.add(new ContentDiagnostic("QXL-YAML-PARSE", DiagnosticSeverity.ERROR,
                        safeMessage(exception), "Fix the YAML syntax before publishing.", source.kind(), source.id(),
                        source.path(), "", line(exception), column(exception), null, null));
            }
        }

        // The region file only declares ids, none of it is a script. Without the file nothing is known about
        // regions, and references to them are not checked.
        List<CompiledContent> regions = documents.stream().filter(document -> document.source().kind() == ContentKind.REGION).toList();
        documents.removeAll(regions);
        symbols.remove(ContentKind.REGION);
        for (CompiledContent document : regions) {
            Map<String, ContentSymbol> declared = symbols.computeIfAbsent(ContentKind.REGION, ignored -> new LinkedHashMap<>());
            for (String id : document.document().getKeys(false)) {
                declared.putIfAbsent(normalize(id), new ContentSymbol(ContentKind.REGION, id, document.source().path()));
            }
        }

        // Patterns are only read through the recipes that they become.
        List<CompiledContent> patterns = documents.stream().filter(document -> document.source().kind() == ContentKind.INCIDENT_PATTERNS).toList();
        documents.removeAll(patterns);
        WorldContentChecks.expandPatterns(documents, patterns, diagnostics);

        Map<String, Object> templates = new LinkedHashMap<>();
        for (CompiledContent document : documents) {
            for (LanguageException problem : NamedTemplates.validateDefinitions(QxlDocuments.raw(document.document(), "templates"))) {
                diagnostics.add(ContentDiagnostic.error("QXL-TEMPLATE-DEFINITION", problem.getMessage(),
                        document.source(), problem.path()));
            }
            if (document.source().kind() == ContentKind.MACRO) {
                QxlDocuments.tree(document.document().getConfigurationSection("templates")).forEach((id, definition) -> {
                    if (templates.putIfAbsent(id, definition) != null) diagnostics.add(ContentDiagnostic.error(
                            "QXL-DUPLICATE-TEMPLATE", "Duplicate template '" + id + "'.", document.source(), "templates." + id));
                });
            }
        }
        Set<ContentSource> languageFailures = new HashSet<>();
        for (CompiledContent document : documents) {
            if (document.source().kind() == ContentKind.MACRO) continue;
            Map<String, Object> normalized = null;
            try {
                normalized = ComponentSyntax.normalize(QxlDocuments.tree(document.document()));
                QxlDocuments.replaceTree(document.document(), NamedTemplates.expand(normalized, templates));
            } catch (LanguageException exception) {
                languageFailures.add(document.source());
                if (normalized != null) QxlDocuments.replaceTree(document.document(), normalized);
                diagnostics.add(ContentDiagnostic.error("QXL-LANGUAGE", exception.getMessage(), document.source(), exception.path()));
            }
        }
        validateExploration(documents, symbols, diagnostics);
        for (CompiledContent document : documents) {
            if (document.source().kind() != ContentKind.NAMED_LOCATION) continue;
            Map<String, ContentSymbol> named = symbols.computeIfAbsent(ContentKind.NAMED_LOCATION, ignored -> new LinkedHashMap<>());
            for (Map<?, ?> location : document.document().getMapList("locations")) {
                Object id = location.get("id");
                if (id instanceof String name && !name.isBlank()) named.putIfAbsent(normalize(name),
                        new ContentSymbol(ContentKind.NAMED_LOCATION, name, document.source().path()));
            }
        }

        List<ContentReference> references = new ArrayList<>();
        for (CompiledContent document : documents) {
            if (document.source().kind() != ContentKind.MACRO && !languageFailures.contains(document.source())) {
                collectReferences(document.document(), "", document.source(), references);
            }
        }
        WorldContentChecks.validate(documents, diagnostics, references);
        validateStageLinks(documents, languageFailures, diagnostics);
        List<CompiledContent> readable = documents.stream().filter(document -> !languageFailures.contains(document.source())).toList();
        LogicChecks.validate(readable, diagnostics);
        SimulationChecks.validate(readable, diagnostics);
        SymbolGraph graph = new SymbolGraph(symbols, references);
        ValidationContext context = new ValidationContext(graph);

        for (CompiledContent document : documents) {
            if (languageFailures.contains(document.source())) continue;
            validateShape(document, diagnostics);
            validateComponents(document.document(), "", document.source(), context, diagnostics);
            for (ContentValidator<CompiledContent> validator : validators.validators(document.source().kind())) {
                validator.validate(document, context, diagnostics::add);
            }
        }
        for (ContentReference reference : references) {
            if (reference.required() && !graph.contains(reference.targetKind(), reference.targetId())
                    && (reference.targetKind() != ContentKind.NAMED_LOCATION || symbols.containsKey(ContentKind.NAMED_LOCATION))) {
                ContentSource source = sources.stream().filter(candidate -> candidate.path().equals(reference.source()))
                        .findFirst().orElse(new ContentSource(ContentKind.OTHER, "unknown", reference.source(), ""));
                diagnostics.add(new ContentDiagnostic("QXL-UNRESOLVED-REFERENCE", DiagnosticSeverity.ERROR,
                        "Unknown " + reference.targetKind().name().toLowerCase(Locale.ROOT) + " '" + reference.targetId() + "'",
                        "Create the referenced content or correct the id.", source.kind(), source.id(), source.path(),
                        reference.path(), null, null, null, reference.targetId()));
            }
        }

        documents.addAll(patterns);
        documents.addAll(regions);
        Map<String, SourceMarks> marks = new LinkedHashMap<>();
        for (CompiledContent document : documents) {
            if (diagnostics.stream().anyMatch(diagnostic -> diagnostic.line() == null
                    && document.source().path().equals(diagnostic.source()))) {
                marks.put(document.source().path(), new SourceMarks(document.source().yaml()));
            }
        }
        diagnostics.replaceAll(diagnostic -> {
            SourceMarks locator = marks.get(diagnostic.source());
            return locator == null ? diagnostic : locator.locate(diagnostic);
        });
        boolean valid = diagnostics.stream().noneMatch(diagnostic -> diagnostic.severity() == DiagnosticSeverity.ERROR);
        // Semantic diagnostics must not discard the parsed candidate. Hermes can
        // still reject publication via valid(), while the server may deliberately
        // use the candidate for tolerant, per-content runtime loading. A parse
        // failure remains snapshot-less because it is not a complete source set.
        boolean completelyParsed = documents.size() == sources.size();
        return new ContentCompilation(completelyParsed
                ? Optional.of(new ContentSnapshot(documents, graph)) : Optional.empty(), diagnostics);
    }

    public ContentCompilation compileDirectory(Path root) throws IOException {
        List<ContentSource> sources = new ArrayList<>();
        if (!Files.isDirectory(root)) return compile(sources);
        try (var paths = Files.walk(root)) {
            for (Path file : paths.filter(Files::isRegularFile)
                    .filter(path -> QxlDocuments.isYaml(path.getFileName().toString())).sorted().toList()) {
                Path relative = root.relativize(file);
                String first = relative.getNameCount() > 1 ? relative.getName(0).toString() : "other";
                ContentKind kind = ContentKind.fromDirectory(first);
                if (kind == ContentKind.OTHER && relative.getNameCount() == 1) {
                    String rootName = file.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (rootName.equals("explorables.yml")) kind = ContentKind.EXPLORABLE;
                    if (rootName.equals("explorationsets.yml")) kind = ContentKind.EXPLORATION_SET;
                    if (rootName.equals("locations.yml")) kind = ContentKind.NAMED_LOCATION;
                    if (rootName.equals("regions.yml")) kind = ContentKind.REGION;
                    if (rootName.equals("periodicquests.yml")) kind = ContentKind.QUEST;
                    ContentKind worldKind = worldConfigKind(rootName);
                    if (worldKind != ContentKind.OTHER) kind = worldKind;
                }
                if (kind == ContentKind.OTHER) continue;
                String fileName = file.getFileName().toString();
                sources.add(new ContentSource(kind,
                        fileName.substring(0, fileName.lastIndexOf('.')), relative.toString().replace('\\', '/'),
                        Files.readString(file, StandardCharsets.UTF_8)));
            }
        }
        return compile(sources);
    }

    public static ContentKind worldConfigKind(String filename) {
        return switch (filename.toLowerCase(Locale.ROOT)) {
            case "incidents.yml" -> ContentKind.INCIDENTS;
            case "incidentpatterns.yml" -> ContentKind.INCIDENT_PATTERNS;
            case "eventchains.yml" -> ContentKind.EVENT_CHAINS;
            case "participationprofiles.yml" -> ContentKind.PARTICIPATION_PROFILES;
            default -> ContentKind.OTHER;
        };
    }

    public ContentCompilation compileOverlay(List<ContentSource> current, ContentSource overlay) {
        List<ContentSource> combined = new ArrayList<>(current.size() + 1);
        current.stream().filter(source -> !source.path().equals(overlay.path())).forEach(combined::add);
        combined.add(overlay);
        return compile(combined);
    }

    private void validateShape(CompiledContent content, List<ContentDiagnostic> diagnostics) {
        if (content.source().kind() == ContentKind.EVENT) {
            for (String problem : de.erethon.questsxl.livingworld.EventVariants.validate(content.document())) {
                diagnostics.add(ContentDiagnostic.error("QXL-EVENT-VARIANT", problem, content.source(), "variants"));
            }
        }
        if ((content.source().kind() == ContentKind.QUEST || content.source().kind() == ContentKind.EVENT
                || content.source().kind() == ContentKind.DIALOGUE)
                && !content.document().isConfigurationSection("stages")) {
            if (content.source().kind() == ContentKind.QUEST
                    && content.source().id().equalsIgnoreCase("periodicQuests")
                    && (content.document().contains("daily") || content.document().contains("weekly"))) {
                for (String problem : de.erethon.questsxl.quest.ChronicleSettings.validate(content.document().getConfigurationSection("chronicle"))) {
                    diagnostics.add(ContentDiagnostic.error("QXL-CHRONICLE", problem, content.source(), "chronicle"));
                }
                return;
            }
            diagnostics.add(ContentDiagnostic.error("QXL-MISSING-STAGES", "Content requires a stages section",
                    content.source(), "stages"));
            return;
        }
        validateRewardThresholds(content, diagnostics);
        ConfigurationSection stages = content.document().getConfigurationSection("stages");
        if (stages != null) {
            if (stages.getKeys(false).isEmpty()) {
                diagnostics.add(ContentDiagnostic.error("QXL-EMPTY-STAGES",
                        "Quest/event requires at least one stage", content.source(), "stages"));
            }
            Set<Integer> stageIds = new java.util.HashSet<>();
            for (String key : stages.getKeys(false)) {
                ConfigurationSection stage = stages.getConfigurationSection(key);
                if (stage == null) {
                    diagnostics.add(ContentDiagnostic.error("QXL-INVALID-STAGE",
                            "Stage '" + key + "' must be a section", content.source(), "stages." + key));
                    continue;
                }
                try {
                    if (!stageIds.add(Integer.parseInt(key))) diagnostics.add(ContentDiagnostic.error(
                            "QXL-DUPLICATE-STAGE", "Duplicate numeric stage ID " + key, content.source(), "stages." + key));
                } catch (NumberFormatException exception) {
                    diagnostics.add(ContentDiagnostic.error("QXL-INVALID-STAGE-ID",
                            "Stage id must be an integer: '" + key + "'", content.source(), "stages." + key));
                }
                if (content.source().kind() == ContentKind.QUEST) checkObjectiveKeys(content.source(), stage, key, diagnostics);
                if (content.source().kind() == ContentKind.DIALOGUE) {
                    validateDialogueStage(content.source(), stages, stage, key, diagnostics);
                }
            }
            if (content.source().kind() == ContentKind.DIALOGUE) DialogueChecks.validate(content.source(), stages, diagnostics);
        }
    }

    /** The progress of players is saved by the key. Without one it is the position, and the next change can mix it up. */
    private void checkObjectiveKeys(ContentSource source, ConfigurationSection stage, String stageKey, List<ContentDiagnostic> diagnostics) {
        ConfigurationSection objectives = stage.getConfigurationSection("objectives");
        if (objectives == null) return;
        for (String key : objectives.getKeys(false)) {
            if (!key.matches(".*@\\d+")) continue;
            String path = "stages." + stageKey + ".objectives" + (key.startsWith("@") ? key : "." + key).replaceAll("@(\\d+)", "[$1]");
            diagnostics.add(new ContentDiagnostic("QXL-OBJECTIVE-WITHOUT-KEY", DiagnosticSeverity.WARNING,
                    "This objective has no key. Players can lose their progress in it when the list changes.",
                    "Give it a 'key' that is unique in its stage and stays the same.", source.kind(), source.id(), source.path(),
                    path, null, null, objectives.getString(key + ".type"), null));
        }
    }

    private void validateStageLinks(List<CompiledContent> documents, Set<ContentSource> languageFailures,
                                    List<ContentDiagnostic> diagnostics) {
        Map<ContentKind, Map<String, ConfigurationSection>> stages = new EnumMap<>(ContentKind.class);
        for (CompiledContent content : documents) {
            var section = content.document().getConfigurationSection("stages");
            if (section != null) stages.computeIfAbsent(content.source().kind(), ignored -> new LinkedHashMap<>())
                    .putIfAbsent(normalize(content.source().id()), section);
        }
        for (CompiledContent content : documents) {
            if (!languageFailures.contains(content.source())) {
                validateStageLinks(content, content.document(), "", stages, diagnostics);
            }
        }
    }

    private void validateStageLinks(CompiledContent content, ConfigurationSection section, String path,
                                    Map<ContentKind, Map<String, ConfigurationSection>> stages,
                                    List<ContentDiagnostic> diagnostics) {
        String parent = section.getParent() == null ? "" : section.getParent().getName();
        if ("stage".equals(section.getString("type")) && section.contains("stage")) {
            boolean condition = parent.equals("conditions") || parent.equals("startConditions");
            ContentKind kind = condition || content.source().kind() != ContentKind.EVENT ? ContentKind.QUEST : ContentKind.EVENT;
            String target = section.getString(condition ? "quest" : "id");
            if (!condition && (target == null || target.isBlank()) && content.source().kind() == kind) target = content.source().id();
            String id = section.getString("stage");
            if (target != null && !target.isBlank() && !target.contains("%") && id != null && id.matches("-?\\d+")) {
                ConfigurationSection destination = stages.getOrDefault(kind, Map.of()).get(normalize(target));
                if (destination == null || !destination.isConfigurationSection(id)) {
                    diagnostics.add(ContentDiagnostic.error("QXL-UNKNOWN-STAGE-TARGET",
                            "No stage " + id + " in " + target + ".", content.source(), path + ".stage"));
                }
            }
        }
        for (String key : section.getKeys(false)) {
            ConfigurationSection nested = section.getConfigurationSection(key);
            if (nested != null) validateStageLinks(content, nested, path.isEmpty() ? key : path + "." + key, stages, diagnostics);
        }
    }

    private void validateRewardThresholds(CompiledContent content, List<ContentDiagnostic> diagnostics) {
        if (content.source().kind() != ContentKind.EVENT) return;
        ConfigurationSection rewards = content.document().getConfigurationSection("rewards");
        if (rewards == null) return;
        Set<Integer> thresholds = new java.util.HashSet<>();
        for (String key : rewards.getKeys(false)) {
            try {
                int threshold = Integer.parseInt(key);
                if (threshold >= 0 && thresholds.add(threshold)) continue;
            } catch (NumberFormatException ignored) { }
            diagnostics.add(ContentDiagnostic.error("QXL-REWARD-THRESHOLD",
                    "Reward tiers require distinct non-negative integer thresholds.", content.source(), "rewards." + key));
        }
    }

    private void validateDialogueStage(ContentSource source, ConfigurationSection stages, ConfigurationSection stage,
                                       String stageKey, List<ContentDiagnostic> diagnostics) {
        String path = "stages." + stageKey;
        if (stage.getString("id") == null || stage.getString("id").isBlank()) {
            diagnostics.add(ContentDiagnostic.error("QXL-DIALOGUE-STAGE-MISSING-ID",
                    "The dialogue stage does not have an id.", source, path + ".id"));
        }
        if (stage.getStringList("messages").isEmpty()) {
            diagnostics.add(ContentDiagnostic.error("QXL-DIALOGUE-STAGE-MISSING-MESSAGES",
                    "The dialogue stage does not have any messages.", source, path + ".messages"));
        }
        List<String> options = stage.getStringList("options");
        for (int index = 0; index < options.size(); index++) {
            String option = options.get(index);
            for (String part : option.split("\\|")) {
                if (!part.trim().startsWith("next=")) continue;
                String rawNext = part.trim().substring("next=".length()).trim();
                try {
                    int next = Integer.parseInt(rawNext);
                    if (next < 0 || !stages.isConfigurationSection(String.valueOf(next))) {
                        diagnostics.add(ContentDiagnostic.error("QXL-DIALOGUE-INVALID-NEXT-STAGE",
                                "The next stage index is invalid: " + next, source,
                                path + ".options[" + index + "].next"));
                    }
                } catch (NumberFormatException exception) {
                    diagnostics.add(ContentDiagnostic.error("QXL-DIALOGUE-INVALID-NEXT-STAGE",
                            "Invalid next stage number: " + rawNext, source,
                            path + ".options[" + index + "].next"));
                }
            }
        }
    }

    private void validateExploration(List<CompiledContent> documents,
                                     Map<ContentKind, Map<String, ContentSymbol>> symbols,
                                     List<ContentDiagnostic> diagnostics) {
        Map<String, QLine> sets = new LinkedHashMap<>();
        Map<String, ContentSource> setSources = new LinkedHashMap<>();
        for (CompiledContent document : documents) {
            if (document.source().kind() != ContentKind.EXPLORATION_SET) continue;
            List<String> encodedSets = document.document().getStringList("sets");
            for (int index = 0; index < encodedSets.size(); index++) {
                QLine line = parseQLine(encodedSets.get(index));
                String id = normalize(line.id());
                if (id.isEmpty() || sets.putIfAbsent(id, line) != null) {
                    diagnostics.add(ContentDiagnostic.error("QXL-DUPLICATE-EXPLORATION-SET",
                            "Duplicate or empty exploration set id '" + line.id() + "'",
                            document.source(), "sets[" + index + "]"));
                    continue;
                }
                setSources.put(id, document.source());
                symbols.computeIfAbsent(ContentKind.EXPLORATION_SET, ignored -> new LinkedHashMap<>())
                        .put(id, new ContentSymbol(ContentKind.EXPLORATION_SET, line.id(), document.source().path()));
            }
        }

        for (Map.Entry<String, QLine> entry : sets.entrySet()) {
            String parent = normalize(entry.getValue().values().getOrDefault("parentSet", ""));
            if (!parent.isEmpty() && !sets.containsKey(parent)) {
                ContentSource source = setSources.get(entry.getKey());
                diagnostics.add(ContentDiagnostic.error("QXL-UNKNOWN-EXPLORATION-PARENT",
                        "Unknown parent exploration set '" + parent + "' for '" + entry.getValue().id() + "'",
                        source, "sets." + entry.getValue().id() + ".parentSet"));
            }
            if (hasExplorationCycle(entry.getKey(), sets)) {
                ContentSource source = setSources.get(entry.getKey());
                diagnostics.add(ContentDiagnostic.error("QXL-EXPLORATION-SET-CYCLE",
                        "Cyclic exploration set hierarchy at '" + entry.getValue().id() + "'",
                        source, "sets." + entry.getValue().id() + ".parentSet"));
            }
        }

        Map<String, ContentSymbol> explorables = symbols.computeIfAbsent(ContentKind.EXPLORABLE,
                ignored -> new LinkedHashMap<>());
        for (CompiledContent document : documents) {
            if (document.source().kind() != ContentKind.EXPLORABLE) continue;
            for (String slot : List.of("pointsOfInterest", "lootChests")) {
                List<String> entries = document.document().getStringList(slot);
                for (int index = 0; index < entries.size(); index++) {
                    QLine line = parseQLine(entries.get(index));
                    String id = normalize(line.id());
                    String path = slot + "[" + index + "]";
                    if (id.isEmpty() || explorables.putIfAbsent(id,
                            new ContentSymbol(ContentKind.EXPLORABLE, line.id(), document.source().path())) != null) {
                        diagnostics.add(ContentDiagnostic.error("QXL-DUPLICATE-EXPLORABLE",
                                "Duplicate or empty explorable id '" + line.id() + "'", document.source(), path));
                    }
                    String parent = normalize(line.values().getOrDefault("parentSet", ""));
                    if (parent.isEmpty() || !sets.containsKey(parent)) {
                        diagnostics.add(ContentDiagnostic.error("QXL-UNKNOWN-EXPLORATION-PARENT",
                                "Unknown parent exploration set '" + parent + "' for '" + line.id() + "'",
                                document.source(), path + ".parentSet"));
                    }
                    validateFiniteNumber(line, "location.x", document.source(), path, diagnostics);
                    validateFiniteNumber(line, "location.y", document.source(), path, diagnostics);
                    validateFiniteNumber(line, "location.z", document.source(), path, diagnostics);
                }
            }
        }
    }

    private boolean hasExplorationCycle(String start, Map<String, QLine> sets) {
        Set<String> visited = new java.util.HashSet<>();
        String current = start;
        while (current != null && !current.isEmpty()) {
            if (!visited.add(current)) return true;
            QLine line = sets.get(current);
            current = line == null ? null : normalize(line.values().getOrDefault("parentSet", ""));
        }
        return false;
    }

    private void validateFiniteNumber(QLine line, String key, ContentSource source, String path,
                                      List<ContentDiagnostic> diagnostics) {
        String raw = line.values().get(key);
        try {
            if (raw == null || !Double.isFinite(Double.parseDouble(raw))) throw new NumberFormatException();
        } catch (NumberFormatException exception) {
            diagnostics.add(ContentDiagnostic.error("QXL-INVALID-EXPLORABLE-LOCATION",
                    "Explorable '" + line.id() + "' requires a finite " + key,
                    source, path + "." + key));
        }
    }

    private QLine parseQLine(String encoded) {
        String trimmed = encoded == null ? "" : encoded.trim();
        int firstSpace = trimmed.indexOf(' ');
        int firstEquals = trimmed.indexOf('=');
        boolean hasBody = firstSpace >= 0 && (firstEquals < 0 || firstSpace < firstEquals);
        String id = hasBody ? trimmed.substring(0, firstSpace) : trimmed;
        String body = hasBody ? trimmed.substring(firstSpace + 1) : "";
        Map<String, String> values = new LinkedHashMap<>();
        for (String part : body.split(";")) {
            int separator = part.indexOf('=');
            if (separator > 0) values.put(part.substring(0, separator).trim(), part.substring(separator + 1).trim());
        }
        return new QLine(id, values);
    }

    private record QLine(String id, Map<String, String> values) {
    }

    private void validateComponents(ConfigurationSection section, String path, ContentSource source,
                                    ValidationContext context, List<ContentDiagnostic> diagnostics) {
        for (String key : section.getKeys(false)) {
            String childPath = path.isEmpty() ? key : path + "." + key;
            if (source.kind() == ContentKind.MACRO && key.equals("templates") && path.isEmpty()) continue;
            if (key.equals("rewards") && section.getConfigurationSection(key) instanceof ConfigurationSection tiers) {
                for (String tier : tiers.getKeys(false)) validateComponentSlot(tiers.get(tier), childPath + "." + tier, source, context, diagnostics);
            }
            if (de.erethon.questsxl.language.ComponentSyntax.SLOTS.contains(key)) {
                validateComponentSlot(section.get(key), childPath, source, context, diagnostics);
            }
            ConfigurationSection child = section.getConfigurationSection(key);
            if (child != null) validateComponents(child, childPath, source, context, diagnostics);
        }
    }

    private void validateComponentSlot(Object raw, String path, ContentSource source, ValidationContext context,
                                       List<ContentDiagnostic> diagnostics) {
        if (raw instanceof ConfigurationSection section) {
            for (String key : section.getKeys(false)) {
                ConfigurationSection config = section.getConfigurationSection(key);
                Object value = section.get(key);
                if (config == null && value instanceof List<?>) {
                    validateComponentSlot(value, path + "." + key, source, context, diagnostics);
                    continue;
                }
                if (key.startsWith("call_") && config == null) continue;
                String type = config == null ? key : config.getString("type", key);
                Map<String, String> parameters = config == null && value instanceof String text
                        ? parseComponentParameters(type, text) : Map.of();
                String componentPath = (path + (key.startsWith("@") ? key : "." + key)).replaceAll("@(\\d+)", "[$1]");
                validateComponent(type, path, componentPath, source, config, parameters, context, diagnostics);
            }
        } else if (raw instanceof List<?> list) {
            for (int index = 0; index < list.size(); index++) {
                Object entry = list.get(index);
                String type = null;
                Map<String, String> parameters = Map.of();
                if (entry instanceof String text) {
                    String[] parts = text.split(":", 2);
                    type = parts[0].trim();
                    parameters = parseComponentParameters(type, parts.length > 1 ? parts[1] : "");
                }
                if (entry instanceof Map<?, ?> map && !map.isEmpty()) type = String.valueOf(map.keySet().iterator().next());
                if (entry instanceof Map<?, ?> map && !map.isEmpty()) {
                    parameters = mapParameters(map.values().iterator().next());
                }
                if (type != null) validateComponent(type, path, path + "[" + index + "]", source, null, parameters,
                        context, diagnostics);
            }
        } else if (raw != null) {
            diagnostics.add(ContentDiagnostic.error("QXL-COMPONENT-SLOT",
                    "Expected a component list or mapping.", source, path));
        }
    }

    private void validateComponent(String type, String slotPath, String path, ContentSource source, ConfigurationSection config,
                                   Map<String, String> parameters, ValidationContext context,
                                   List<ContentDiagnostic> diagnostics) {
        String slot = slotPath.substring(slotPath.lastIndexOf('.') + 1);
        String category = switch (slot) {
            case "conditions", "startConditions" -> "condition";
            case "objectives" -> "objective";
            default -> "action";
        };
        ComponentDescriptor descriptor = validators.component(type, category);
        if (descriptor == null) {
            if (validators.hasComponents()) {
                diagnostics.add(new ContentDiagnostic("QXL-UNKNOWN-COMPONENT", DiagnosticSeverity.ERROR,
                        "Unknown component type '" + type + "'", "Register the component or correct its type.",
                        source.kind(), source.id(), source.path(), path, null, null, type, null));
            }
            return;
        }
        String scope = switch (source.kind()) {
            case EVENT -> "events";
            case QUEST -> "quests";
            case DIALOGUE -> "dialogues";
            case INTERACTION -> "interactions";
            default -> "";
        };
        if (!scope.isEmpty() && !descriptor.contexts().isEmpty() && !descriptor.contexts().contains(scope)) {
            diagnostics.add(ContentDiagnostic.error("QXL-COMPONENT-SCOPE",
                    "Component '" + type + "' is unavailable in " + scope + ".", source, path));
        }
        ComponentNode node = new ComponentNode(type, path, source, config, parameters);
        descriptor.validators().forEach(validator -> validator.validate(node, context, diagnostics::add));
    }

    private Map<String, String> parseComponentParameters(String primaryParameter, String raw) {
        Map<String, String> parameters = new LinkedHashMap<>();
        if (!raw.contains("=")) {
            if (!raw.isBlank()) parameters.put(primaryParameter, raw.trim());
            return parameters;
        }
        for (String part : raw.trim().split(";")) {
            int separator = part.indexOf('=');
            if (separator > 0) {
                parameters.put(part.substring(0, separator).trim(), part.substring(separator + 1).trim());
            }
        }
        return parameters;
    }

    private Map<String, String> mapParameters(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) return Map.of();
        Map<String, String> parameters = new LinkedHashMap<>();
        map.forEach((key, value) -> parameters.put(String.valueOf(key), value == null ? null : String.valueOf(value)));
        parameters.values().removeIf(java.util.Objects::isNull);
        return parameters;
    }

    private void collectReferences(ConfigurationSection section, String path, ContentSource source,
                                   List<ContentReference> references) {
        for (String key : section.getKeys(false)) {
            String childPath = path.isEmpty() ? key : path + "." + key;
            Object value = section.get(key);
            ContentKind kind = REFERENCE_KEYS.get(key);
            if (key.equals("id") && "event_participation".equals(section.getString("type"))) kind = ContentKind.EVENT;
            if ("timed_defense".equals(section.getString("type"))) {
                if (key.equals("rallyPoint")) kind = ContentKind.NAMED_LOCATION;
                if (key.equals("approaches") || key.equals("defensePoints")) {
                    for (String name : section.getStringList(key)) {
                        references.add(new ContentReference(ContentKind.NAMED_LOCATION, name, source.path(), childPath, true));
                    }
                }
            }
            if (kind != null) {
                addReferenceValue(kind, value, childPath, source, references);
            }
            collectReferencesObject(value, childPath, source, references);
        }
    }

    private void collectReferencesObject(Object value, String path, ContentSource source,
                                         List<ContentReference> references) {
        if (value instanceof ConfigurationSection nested) {
            collectReferences(nested, path, source, references);
        } else if (value instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                String childPath = path + "." + key;
                ContentKind kind = REFERENCE_KEYS.get(key);
                if (kind != null) {
                    addReferenceValue(kind, entry.getValue(), childPath, source, references);
                }
                collectReferencesObject(entry.getValue(), childPath, source, references);
            }
        } else if (value instanceof List<?> list) {
            for (int index = 0; index < list.size(); index++) {
                collectReferencesObject(list.get(index), path + "[" + index + "]", source, references);
            }
        }
    }

    private void addReferenceValue(ContentKind kind, Object value, String path, ContentSource source,
                                   List<ContentReference> references) {
        if (value instanceof String text) {
            addSingleReference(kind, text, path, source, references);
        } else if (value instanceof List<?> list) {
            for (int index = 0; index < list.size(); index++) {
                if (list.get(index) instanceof String text) {
                    addSingleReference(kind, text, path + "[" + index + "]", source, references);
                }
            }
        }
    }

    private void addSingleReference(ContentKind kind, String text, String path, ContentSource source,
                                    List<ContentReference> references) {
        String target = text.trim();
        if (!target.isEmpty() && !target.contains("%")
                && !target.equalsIgnoreCase("clear") && !target.equalsIgnoreCase("current")) {
            references.add(new ContentReference(kind, target, source.path(), path, true));
        }
    }

    private static String normalize(String id) {
        return id.trim().toLowerCase(Locale.ROOT);
    }

    private static String safeMessage(Exception exception) {
        return exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
    }

    private static Integer line(Exception exception) {
        if (exception instanceof MarkedYAMLException marked && marked.getProblemMark() != null) {
            return marked.getProblemMark().getLine() + 1;
        }
        var matcher = java.util.regex.Pattern.compile("line (\\d+)").matcher(safeMessage(exception));
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : null;
    }

    private static Integer column(Exception exception) {
        if (exception instanceof MarkedYAMLException marked && marked.getProblemMark() != null) {
            return marked.getProblemMark().getColumn() + 1;
        }
        return null;
    }

    private static void loadSafe(YamlConfiguration target, String yamlText) {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Object loaded = new Yaml(new SafeConstructor(options)).load(yamlText);
        if (loaded == null) return;
        if (!(loaded instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("The YAML document root must be a mapping");
        }
        populate(target, map);
    }

    private static void populate(ConfigurationSection target, Map<?, ?> values) {
        for (Map.Entry<?, ?> entry : values.entrySet()) {
            String key = String.valueOf(entry.getKey());
            if (entry.getValue() instanceof Map<?, ?> nested) {
                populate(target.createSection(key), nested);
            } else {
                target.set(key, entry.getValue());
            }
        }
    }
}
