package de.erethon.questsxl.content;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Side-effect-free compiler front-end. It never activates content or touches Bukkit runtime state. */
public final class ContentCompiler {
    private static final Set<String> COMPONENT_SLOTS = Set.of(
            "actions", "conditions", "objectives", "onStart", "onFinish", "onComplete", "onFail",
            "onConditionFail", "onProgress", "onExpire", "onUpdate", "startConditions", "runAfter");
    private static final Map<String, ContentKind> REFERENCE_KEYS = Map.of(
            "quest", ContentKind.QUEST,
            "event", ContentKind.EVENT,
            "dialogue", ContentKind.DIALOGUE,
            "macro", ContentKind.MACRO);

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
            } catch (RuntimeException exception) {
                diagnostics.add(new ContentDiagnostic("QXL-YAML-PARSE", DiagnosticSeverity.ERROR,
                        safeMessage(exception), "Fix the YAML syntax before publishing.", source.kind(), source.id(),
                        source.path(), "", line(exception), column(exception), null, null));
            }
        }

        validateExploration(documents, symbols, diagnostics);

        List<ContentReference> references = new ArrayList<>();
        for (CompiledContent document : documents) {
            collectReferences(document.document(), "", document.source(), references);
        }
        SymbolGraph graph = new SymbolGraph(symbols, references);
        ValidationContext context = new ValidationContext(graph);

        for (CompiledContent document : documents) {
            validateShape(document, diagnostics);
            validateComponents(document.document(), "", document.source(), context, diagnostics);
            for (ContentValidator<CompiledContent> validator : validators.validators(document.source().kind())) {
                validator.validate(document, context, diagnostics::add);
            }
        }
        for (ContentReference reference : references) {
            if (reference.required() && !graph.contains(reference.targetKind(), reference.targetId())) {
                ContentSource source = sources.stream().filter(candidate -> candidate.path().equals(reference.source()))
                        .findFirst().orElse(new ContentSource(ContentKind.OTHER, "unknown", reference.source(), ""));
                diagnostics.add(new ContentDiagnostic("QXL-UNRESOLVED-REFERENCE", DiagnosticSeverity.ERROR,
                        "Unknown " + reference.targetKind().name().toLowerCase(Locale.ROOT) + " '" + reference.targetId() + "'",
                        "Create the referenced content or correct the id.", source.kind(), source.id(), source.path(),
                        reference.path(), null, null, null, reference.targetId()));
            }
        }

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
                    .filter(path -> path.getFileName().toString().endsWith(".yml")).sorted().toList()) {
                Path relative = root.relativize(file);
                String first = relative.getNameCount() > 1 ? relative.getName(0).toString() : "other";
                ContentKind kind = ContentKind.fromDirectory(first);
                if (kind == ContentKind.OTHER && relative.getNameCount() == 1) {
                    String rootName = file.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (rootName.equals("explorables.yml")) kind = ContentKind.EXPLORABLE;
                    if (rootName.equals("explorationsets.yml")) kind = ContentKind.EXPLORATION_SET;
                }
                if (kind == ContentKind.OTHER) continue;
                String fileName = file.getFileName().toString();
                sources.add(new ContentSource(kind,
                        fileName.substring(0, fileName.length() - 4), relative.toString().replace('\\', '/'),
                        Files.readString(file, StandardCharsets.UTF_8)));
            }
        }
        return compile(sources);
    }

    public ContentCompilation compileOverlay(List<ContentSource> current, ContentSource overlay) {
        List<ContentSource> combined = new ArrayList<>(current.size() + 1);
        current.stream().filter(source -> !source.path().equals(overlay.path())).forEach(combined::add);
        combined.add(overlay);
        return compile(combined);
    }

    private void validateShape(CompiledContent content, List<ContentDiagnostic> diagnostics) {
        if ((content.source().kind() == ContentKind.QUEST || content.source().kind() == ContentKind.EVENT
                || content.source().kind() == ContentKind.DIALOGUE)
                && !content.document().isConfigurationSection("stages")) {
            if (content.source().kind() == ContentKind.QUEST
                    && content.source().id().equalsIgnoreCase("periodicQuests")
                    && (content.document().contains("daily") || content.document().contains("weekly"))) return;
            diagnostics.add(ContentDiagnostic.error("QXL-MISSING-STAGES", "Content requires a stages section",
                    content.source(), "stages"));
            return;
        }
        ConfigurationSection stages = content.document().getConfigurationSection("stages");
        if (stages != null) {
            if (stages.getKeys(false).isEmpty()) {
                diagnostics.add(ContentDiagnostic.error("QXL-EMPTY-STAGES",
                        "Quest/event requires at least one stage", content.source(), "stages"));
            }
            for (String key : stages.getKeys(false)) {
                ConfigurationSection stage = stages.getConfigurationSection(key);
                if (stage == null) {
                    diagnostics.add(ContentDiagnostic.error("QXL-INVALID-STAGE",
                            "Stage '" + key + "' must be a section", content.source(), "stages." + key));
                    continue;
                }
                try {
                    Integer.parseInt(key);
                } catch (NumberFormatException exception) {
                    diagnostics.add(ContentDiagnostic.error("QXL-INVALID-STAGE-ID",
                            "Stage id must be an integer: '" + key + "'", content.source(), "stages." + key));
                }
                if (content.source().kind() == ContentKind.DIALOGUE) {
                    validateDialogueStage(content.source(), stages, stage, key, diagnostics);
                }
            }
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
            if (COMPONENT_SLOTS.contains(key)) {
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
                String type = config == null ? key : config.getString("type", key);
                Map<String, String> parameters = config == null && value instanceof String text
                        ? parseComponentParameters(type, text) : Map.of();
                validateComponent(type, path + "." + key, source, config, parameters, context, diagnostics);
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
                if (type != null) validateComponent(type, path + "[" + index + "]", source, null, parameters,
                        context, diagnostics);
            }
        }
    }

    private void validateComponent(String type, String path, ContentSource source, ConfigurationSection config,
                                   Map<String, String> parameters, ValidationContext context,
                                   List<ContentDiagnostic> diagnostics) {
        ComponentDescriptor descriptor = validators.component(type);
        if (descriptor == null) {
            if (validators.hasComponents()) {
                diagnostics.add(new ContentDiagnostic("QXL-UNKNOWN-COMPONENT", DiagnosticSeverity.ERROR,
                        "Unknown component type '" + type + "'", "Register the component or correct its type.",
                        source.kind(), source.id(), source.path(), path, null, null, type, null));
            }
            return;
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
            if (kind != null && value instanceof String text) {
                String target = text.trim();
                if (!target.isEmpty() && !target.equalsIgnoreCase("clear") && !target.equalsIgnoreCase("current")) {
                    references.add(new ContentReference(kind, target, source.path(), childPath, true));
                }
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
                if (kind != null && entry.getValue() instanceof String text) {
                    String target = text.trim();
                    if (!target.isEmpty() && !target.equalsIgnoreCase("clear") && !target.equalsIgnoreCase("current")) {
                        references.add(new ContentReference(kind, target, source.path(), childPath, true));
                    }
                }
                collectReferencesObject(entry.getValue(), childPath, source, references);
            }
        } else if (value instanceof List<?> list) {
            for (int index = 0; index < list.size(); index++) {
                collectReferencesObject(list.get(index), path + "[" + index + "]", source, references);
            }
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
