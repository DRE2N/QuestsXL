package de.erethon.hermes;

import org.bukkit.Bukkit;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Which content names which other content, across all plugins. It goes by the names of the settings, so it also finds
 * what no plugin checks. A file is only read again after it has changed.
 */
final class ContentUses {

    /** @param at where in the file, as a path of keys */
    record Reference(HermesContentType type, String id, String at) {}

    /** @param defines ids that the file has besides its own, for example the recipes of the incidents
     *  @param halfTranslated texts that exist in only one language */
    record File(HermesContentType type, String path, String id, String name, List<Reference> references, Set<String> defines, List<String> halfTranslated) {}

    private record Known(String version, File file) {}

    private static final Map<String, HermesContentType> KEYS = Map.ofEntries(
            Map.entry("mob", HermesContentType.AETHER_MOBS), Map.entry("mobs", HermesContentType.AETHER_MOBS), Map.entry("mobid", HermesContentType.AETHER_MOBS),
            Map.entry("attackers", HermesContentType.AETHER_MOBS), Map.entry("defenders", HermesContentType.AETHER_MOBS), Map.entry("boss", HermesContentType.AETHER_MOBS),
            Map.entry("bosses", HermesContentType.AETHER_MOBS), Map.entry("enemies", HermesContentType.AETHER_MOBS), Map.entry("archers", HermesContentType.AETHER_MOBS),
            Map.entry("friends", HermesContentType.AETHER_MOBS), Map.entry("traveller", HermesContentType.AETHER_MOBS), Map.entry("enemy", HermesContentType.AETHER_MOBS), Map.entry("npc", HermesContentType.AETHER_MOBS),
            Map.entry("npcid", HermesContentType.AETHER_MOBS), Map.entry("companion", HermesContentType.AETHER_MOBS), Map.entry("captiveof", HermesContentType.AETHER_MOBS), Map.entry("helper", HermesContentType.AETHER_MOBS),
            Map.entry("item", HermesContentType.HEPHAESTUS_ITEMS), Map.entry("items", HermesContentType.HEPHAESTUS_ITEMS), Map.entry("itemid", HermesContentType.HEPHAESTUS_ITEMS),
            Map.entry("weapon", HermesContentType.HEPHAESTUS_ITEMS), Map.entry("weapons", HermesContentType.HEPHAESTUS_ITEMS), Map.entry("result", HermesContentType.HEPHAESTUS_ITEMS),
            Map.entry("ingredients", HermesContentType.HEPHAESTUS_ITEMS), Map.entry("drops", HermesContentType.HEPHAESTUS_ITEMS), Map.entry("loot", HermesContentType.HEPHAESTUS_ITEMS),
            Map.entry("baseitemid", HermesContentType.HEPHAESTUS_ITEMS), Map.entry("hand", HermesContentType.HEPHAESTUS_ITEMS), Map.entry("offhand", HermesContentType.HEPHAESTUS_ITEMS),
            Map.entry("helmet", HermesContentType.HEPHAESTUS_ITEMS), Map.entry("chestplate", HermesContentType.HEPHAESTUS_ITEMS), Map.entry("leggings", HermesContentType.HEPHAESTUS_ITEMS), Map.entry("boots", HermesContentType.HEPHAESTUS_ITEMS),
            Map.entry("unobtainable", HermesContentType.HEPHAESTUS_ITEMS), Map.entry("grantedupgrade", HermesContentType.HEPHAESTUS_UPGRADES), Map.entry("event", HermesContentType.EVENTS), Map.entry("events", HermesContentType.EVENTS), Map.entry("entry", HermesContentType.EVENTS), Map.entry("finaleevent", HermesContentType.EVENTS),
            Map.entry("quest", HermesContentType.QUESTS), Map.entry("quests", HermesContentType.QUESTS), Map.entry("questpool", HermesContentType.QUESTS),
            Map.entry("dialogue", HermesContentType.DIALOGUES), Map.entry("dialogues", HermesContentType.DIALOGUES), Map.entry("shop", HermesContentType.HEPHAESTUS_SHOPS),
            Map.entry("spell", HermesContentType.SPELLBOOK_SPELLS), Map.entry("spells", HermesContentType.SPELLBOOK_SPELLS), Map.entry("skills", HermesContentType.SPELLBOOK_SPELLS),
            Map.entry("trait", HermesContentType.SPELLBOOK_TRAITS), Map.entry("traits", HermesContentType.SPELLBOOK_TRAITS), Map.entry("effect", HermesContentType.SPELLBOOK_EFFECTS),
            Map.entry("scenery", HermesContentType.SCENERY), Map.entry("modelid", HermesContentType.DAEDALUS_MODELS), Map.entry("animation", HermesContentType.ANIMATIONS), Map.entry("dungeon", HermesContentType.ARIADNE_DUNGEONS),
            Map.entry("resident", HermesContentType.FACTIONS_HOME), Map.entry("pattern", HermesContentType.INCIDENT_PATTERNS));
    /** Sections of single files whose keys are ids that others name. */
    private static final Map<HermesContentType, String> SECTIONS = Map.of(HermesContentType.INCIDENTS, "recipes", HermesContentType.INCIDENT_PATTERNS, "patterns", HermesContentType.FACTIONS_HOME, "residents");
    private static final Set<HermesContentType> SKIPPED = Set.of(HermesContentType.TRANSLATIONS, HermesContentType.WIKI_ARTICLES, HermesContentType.DAEDALUS_MODELS,
            HermesContentType.HEPHAESTUS_JOBS, HermesContentType.HEPHAESTUS_VANILLA_RECIPES, HermesContentType.BALANCE_PROFILES);
    private static final Pattern ID = Pattern.compile("(?:[a-z0-9_.-]+:)?[A-Za-z0-9_.-]{2,100}");
    /** The short form of steps, such as "give_item: item=erethon:beer; amount=1" in the answers of dialogues. */
    private static final Pattern SHORT = Pattern.compile("\\b(mobs?|item|quest|event|dialogue|shop)=([A-Za-z0-9_:.,-]+)(?=\\s*(?:;|\\||$))");
    private static final Pattern LANGUAGE = Pattern.compile("(?:^|;)\\s*(en|de)=");

    private final Map<Path, Known> known = new ConcurrentHashMap<>();

    static boolean isChecked(HermesContentType type) {
        return !SKIPPED.contains(type);
    }

    /** A model as what the content names, which is not a YAML file. */
    static File model(String path) {
        return new File(HermesContentType.DAEDALUS_MODELS, path, HermesModelFileService.modelId(path), "", List.of(), Set.of(), List.of());
    }

    /** @return every file on the server */
    List<File> files() throws IOException {
        List<Map.Entry<HermesContentType, Path>> found = new ArrayList<>();
        for (HermesContentType type : HermesContentType.values()) {
            if (SKIPPED.contains(type)) continue;
            Path root = type.root().toPath();
            if (!type.directory()) {
                if (Files.isRegularFile(root)) found.add(Map.entry(type, root));
                continue;
            }
            if (!Files.isDirectory(root)) continue;
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(file -> file.getFileName().toString().matches(".*\\.ya?ml")).forEach(file -> found.add(Map.entry(type, file)));
            }
        }
        // One file for all of them, so it is read here, but not checked like the files of one entry.
        Path vanilla = HermesContentType.HEPHAESTUS_VANILLA_RECIPES.root().toPath().resolve("vanilla_recipes.yml");
        if (Files.isRegularFile(vanilla)) found.add(Map.entry(HermesContentType.HEPHAESTUS_VANILLA_RECIPES, vanilla));
        known.keySet().retainAll(found.stream().map(Map.Entry::getValue).collect(java.util.stream.Collectors.toSet()));
        return found.parallelStream().map(entry -> live(entry.getKey(), entry.getValue())).filter(java.util.Objects::nonNull).toList();
    }

    private File live(HermesContentType type, Path file) {
        try {
            String version = Files.getLastModifiedTime(file).toMillis() + "/" + Files.size(file);
            Known last = known.get(file);
            if (last != null && last.version().equals(version)) return last.file();
            String path = type.directory() ? type.root().toPath().relativize(file).toString().replace('\\', '/') : file.getFileName().toString();
            File read = read(type, path, Files.readString(file, StandardCharsets.UTF_8));
            known.put(file, new Known(version, read));
            return read;
        } catch (IOException | IllegalArgumentException unreadable) {
            return null;
        }
    }

    static File read(HermesContentType type, String path, String yaml) {
        YamlConfiguration document = new YamlConfiguration();
        try {
            document.loadFromString(yaml);
        } catch (InvalidConfigurationException exception) {
            throw new IllegalArgumentException("The YAML has an error.", exception);
        }
        String id = path.substring(path.lastIndexOf('/') + 1).replaceFirst("\\.ya?ml$", "");
        List<Reference> references = new ArrayList<>();
        List<String> half = new ArrayList<>();
        document.getValues(false).forEach((key, value) -> collect(key, value, key, null, references, half));
        if (type == HermesContentType.ARIADNE_DUNGEONS) {
            creatures(document, "creatures", references);
            var floors = document.getConfigurationSection("floorStyles");
            if (floors != null) floors.getKeys(false).forEach(floor -> creatures(document, "floorStyles." + floor + ".creatures", references));
        }
        if (type == HermesContentType.EVENT_CHAINS) {
            // The steps are called like their events.
            for (String chain : document.getKeys(false)) {
                var steps = document.getConfigurationSection(chain + ".steps");
                if (steps != null) steps.getKeys(false).forEach(event -> add(HermesContentType.EVENTS, event, chain + ".steps." + event, references));
            }
        }
        if (type == HermesContentType.AETHER_MOBS) called(document.getString("class")).forEach(mob -> add(HermesContentType.AETHER_MOBS, mob, "class", references));
        Set<String> defines = new LinkedHashSet<>();
        var section = SECTIONS.containsKey(type) ? document.getConfigurationSection(SECTIONS.get(type)) : type == HermesContentType.EVENTS ? document.getConfigurationSection("variants") : null;
        if (section != null) section.getKeys(false).forEach(key -> defines.add(type == HermesContentType.EVENTS ? id + "_" + key : key));
        return new File(type, path, id, ContentNames.read(yaml.lines().toList()), references, defines, half);
    }

    /** Dungeons only call them "id", below what they do in a fight. */
    private static void creatures(YamlConfiguration dungeon, String at, List<Reference> references) {
        var roles = dungeon.getConfigurationSection(at);
        if (roles == null) return;
        for (String role : roles.getKeys(false)) {
            List<Map<?, ?>> creatures = roles.getMapList(role);
            for (int index = 0; index < creatures.size(); index++) {
                if (creatures.get(index).get("id") instanceof String id) add(HermesContentType.AETHER_MOBS, id, at + "." + role + "[" + index + "].id", references);
            }
        }
    }

    /** @return the mobs that a mob calls because of its class */
    private static List<String> called(String mob) {
        if (mob == null || Bukkit.getServer() == null || !Bukkit.getPluginManager().isPluginEnabled("Aether")) return List.of();
        var settings = de.erethon.aether.combat.MobSettingsRegistry.all().get(mob);
        return settings == null ? List.of() : settings.groups().stream().flatMap(group -> group.mobs().stream()).distinct().toList();
    }

    private static void collect(String key, Object value, String at, HermesContentType above, List<Reference> references, List<String> half) {
        HermesContentType wanted = KEYS.getOrDefault(key.toLowerCase(Locale.ROOT), above);
        if (value instanceof org.bukkit.configuration.ConfigurationSection section) value = section.getValues(false);
        if (value instanceof Map<?, ?> map) {
            // "items: {wood: 3}" names items as keys, "items: {first: {item: wood}}" does not.
            boolean direct = KEYS.containsKey(key.toLowerCase(Locale.ROOT));
            map.forEach((name, child) -> {
                String next = at + "." + name;
                boolean leaf = !(child instanceof Map<?, ?>) && !(child instanceof List<?>) && !(child instanceof org.bukkit.configuration.ConfigurationSection);
                if (direct && child instanceof Number) add(wanted, String.valueOf(name), next, references);
                // Materials of the game with the item of ours that takes their place.
                if (key.equals("replace") && child instanceof String ours) add(HermesContentType.HEPHAESTUS_ITEMS, ours, next, references);
                collect(String.valueOf(name), child, next, leaf ? null : above, references, half);
            });
        } else if (value instanceof List<?> list) {
            for (int index = 0; index < list.size(); index++) collect(key, list.get(index), at + "[" + index + "]", above, references, half);
        } else if (value instanceof String text) {
            var languages = LANGUAGE.matcher(text).results().map(match -> match.group(1)).distinct().toList();
            if (languages.size() == 1) half.add(at);
            SHORT.matcher(text).results().forEach(match -> {
                for (String id : match.group(2).split(",")) add(KEYS.get(match.group(1)), id, at, references);
            });
            if (wanted != null && languages.isEmpty()) for (String part : text.split(",")) add(wanted, part.strip(), at, references);
        }
    }

    private static void add(HermesContentType type, String id, String at, List<Reference> references) {
        if (type != null && ID.matcher(id).matches()) references.add(new Reference(type, bare(id), at));
    }

    static String bare(String id) {
        return id.startsWith("erethon:") ? id.substring("erethon:".length()) : id;
    }

    static boolean defines(File file, Reference reference) {
        if (file.defines().stream().anyMatch(reference.id()::equalsIgnoreCase)) {
            return file.type() == reference.type() || file.type() == HermesContentType.INCIDENTS && reference.type() == HermesContentType.EVENTS;
        }
        // Models are scenery as well.
        if (file.type() == HermesContentType.DAEDALUS_MODELS && reference.type() == HermesContentType.SCENERY) return file.id().equalsIgnoreCase(reference.id());
        return file.type() == reference.type() && !SECTIONS.containsKey(file.type()) && file.id().equalsIgnoreCase(reference.id());
    }

    /** @param at where the first of them is
     *  @param times how often the file names it */
    record Use(String type, String path, String id, String name, String target, String at, int times) {}

    /** @return the files that name something of this one */
    static List<Use> of(File target, Collection<File> files) {
        List<Use> uses = new ArrayList<>();
        for (File file : files) {
            if (file.type() == target.type() && file.path().equals(target.path())) continue;
            List<Reference> hits = file.references().stream().filter(reference -> defines(target, reference)).toList();
            Map<List<String>, List<Reference>> byEntry = new java.util.LinkedHashMap<>();
            for (Reference hit : hits) byEntry.computeIfAbsent(List.of(recipe(file, hit), hit.id()), ignored -> new ArrayList<>()).add(hit);
            byEntry.forEach((entry, same) -> {
                String recipe = entry.getFirst();
                uses.add(new Use(file.type().id(), recipe.isEmpty() ? file.path() : file.path() + "#" + recipe, recipe.isEmpty() ? file.id() : recipe,
                        recipe.isEmpty() ? file.name() : "", entry.getLast(), same.getFirst().at(), same.size()));
            });
        }
        return uses;
    }

    /** @return the recipe that a reference is in, as recipes share files but are opened one by one, or nothing for other files */
    private static String recipe(File file, Reference reference) {
        if (file.type() != HermesContentType.HEPHAESTUS_JOB_RECIPES && file.type() != HermesContentType.HEPHAESTUS_VANILLA_RECIPES) return "";
        String[] keys = reference.at().split("\\.", 3);
        return keys.length == 3 && keys[0].equals("recipes") ? keys[1] : "";
    }
}
