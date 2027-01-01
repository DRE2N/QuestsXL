package de.erethon.questsxl.content;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * All content as it was in the files at one moment. Reading it changes nothing and works on any thread.
 *
 * @param files the texts of the files that the compiler does not know, by their path
 */
public record ContentState(ContentCompilation compilation, Map<String, String> files) {

    public static final String GLOBAL_OBJECTIVES = "globalObjectives.yml";
    public static final String RESPAWN_POINTS = "respawnPoints.yml";
    public static final String WORLD_POINTS = "worldPoints.yml";
    public static final String ANIMATIONS = "animations/";
    public static final String SCENERY = "scenery/";

    public static ContentState read(Path root) throws IOException {
        ContentCompilation compilation = new ContentCompiler().compileDirectory(root);
        Map<String, String> files = new TreeMap<>();
        for (String name : List.of(GLOBAL_OBJECTIVES, RESPAWN_POINTS, WORLD_POINTS)) {
            Path file = root.resolve(name);
            if (Files.isRegularFile(file)) files.put(name, Files.readString(file, StandardCharsets.UTF_8));
        }
        for (String folder : List.of(ANIMATIONS, SCENERY)) {
            if (!Files.isDirectory(root.resolve(folder))) continue;
            try (var content = Files.list(root.resolve(folder))) {
                for (Path file : content.filter(path -> Files.isRegularFile(path) && QxlDocuments.isYaml(path.getFileName().toString())).toList()) {
                    files.put(folder + file.getFileName(), Files.readString(file, StandardCharsets.UTF_8));
                }
            }
        }
        List<ContentDiagnostic> diagnostics = new ArrayList<>(compilation.diagnostics());
        files.forEach((path, text) -> {
            try {
                new YamlConfiguration().loadFromString(text);
            } catch (InvalidConfigurationException exception) {
                diagnostics.add(ContentDiagnostic.error("QXL-YAML-PARSE", String.valueOf(exception.getMessage()),
                        new ContentSource(ContentKind.OTHER, path, path, text), ""));
            }
        });
        return new ContentState(new ContentCompilation(compilation.snapshot(), diagnostics), files);
    }

    public List<ContentDiagnostic> errors() {
        return compilation.diagnostics().stream().filter(diagnostic -> diagnostic.severity() == DiagnosticSeverity.ERROR).toList();
    }

    /** @return the paths of the {@link #files} that are new, different or gone */
    public Set<String> changedFiles(ContentState before) {
        Set<String> result = new TreeSet<>(files.keySet());
        result.addAll(before.files.keySet());
        result.removeIf(path -> files.containsKey(path) && files.get(path).equals(before.files.get(path)));
        return result;
    }
}
