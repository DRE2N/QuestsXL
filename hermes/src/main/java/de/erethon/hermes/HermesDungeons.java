package de.erethon.hermes;

import java.util.stream.Collectors;
import java.util.Objects;
import de.erethon.spellbook.api.SpellbookAPI;
import de.erethon.ariadne.dungeon.Attack;
import java.util.function.Consumer;
import de.erethon.ariadne.run.RunOptions;
import de.erethon.aether.Aether;
import de.erethon.aether.combat.MobSettingsRegistry;
import de.erethon.aether.creature.NPCData;
import de.erethon.ariadne.Ariadne;
import de.erethon.ariadne.dungeon.Difficulty;
import de.erethon.ariadne.dungeon.Dungeon;
import de.erethon.ariadne.dungeon.DungeonPreview;
import de.erethon.ariadne.dungeon.Extras;
import de.erethon.ariadne.dungeon.SoloTrial;
import de.erethon.ariadne.generate.BuiltChamber;
import de.erethon.ariadne.power.PowerBook;
import de.erethon.hephaestus.Hephaestus;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/** Dungeons of the Ariadne plugin. Only use this if the plugin is there. */
final class HermesDungeons {

    private static final int TRIED_RUNS = 1000;
    /** The server must not stand still for the check. */
    private static final int TRIED_RUNS_ON_MAIN_THREAD = 50;

    private HermesDungeons() {}

    private static Ariadne ariadne() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("Ariadne");
        if (plugin == null || !plugin.isEnabled()) throw new IllegalArgumentException("Ariadne is not running on this server.");
        return (Ariadne) plugin;
    }

    /** @return what is wrong with a file of dungeons or powers, in plain words */
    static List<String> problems(HermesContentType type, String yaml) {
        List<String> problems = new ArrayList<>(problemsInFile(type, yaml));
        if (problems.isEmpty() && type == HermesContentType.ARIADNE_TRIALS) return missingForTrials(yaml);
        if (!problems.isEmpty() || type != HermesContentType.ARIADNE_DUNGEONS) return problems;
        Dungeon dungeon = load("check", yaml);
        problems.addAll(missingContent(dungeon));
        problems.addAll(wrongSettings(dungeon));
        return problems;
    }

    /** Mistakes in the file itself, without looking for its mobs and items. */
    private static List<String> problemsInFile(HermesContentType type, String yaml) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Ariadne")) return List.of("Ariadne is not running on this server.");
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(yaml == null ? "" : yaml);
        } catch (InvalidConfigurationException e) {
            return List.of(e.getMessage());
        }
        if (type == HermesContentType.ARIADNE_POWERS) return PowerBook.validate(config);
        if (type == HermesContentType.ARIADNE_TRIALS) return SoloTrial.validate(config);
        List<String> problems = Dungeon.validate(config);
        return problems.isEmpty() ? DungeonPreview.check(Dungeon.load("check", config), ariadne().chambers().all()) : problems;
    }

    private static List<String> missingForTrials(String yaml) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(yaml);
        } catch (InvalidConfigurationException e) {
            return List.of(e.getMessage());
        }
        List<String> problems = new ArrayList<>();
        for (SoloTrial trial : SoloTrial.load(config).values()) {
            if (!ariadne().dungeons().containsKey(trial.dungeon())) problems.add(trial.id() + ": There is no dungeon called " + trial.dungeon() + ".");
            String chamber = trial.chamberProblem(ariadne().chambers().all());
            if (chamber != null) problems.add(trial.id() + ": " + chamber);
            if (trial.companion() != null && Aether.getInstance().getCreatureManager().getByID(trial.companion()) == null) {
                problems.add(trial.id() + ": There is no mob called " + trial.companion() + ".");
            }
        }
        return problems;
    }

    private static List<String> missingContent(Dungeon dungeon) {
        List<String> problems = new ArrayList<>();
        for (String creature : creatures(dungeon)) {
            if (Aether.getInstance().getCreatureManager().getByID(creature) == null) problems.add("There is no mob called " + creature + ".");
        }
        everyCreature(dungeon).flatMap(creature -> creature.attacks().stream()).map(Attack::spell).filter(Objects::nonNull).distinct()
                .filter(spell -> SpellbookAPI.getInstance().getLibrary().getSpellByID(spell) == null).forEach(spell -> problems.add("There is no spell called " + spell + "."));
        Extras.Payout payout = dungeon.extras().payout();
        Stream.concat(payout.chamber().stream(), payout.win().stream()).map(Extras.Item::id).distinct()
                .filter(item -> Hephaestus.getItem(item) == null).forEach(item -> problems.add("There is no item called " + item + "."));
        if (!payout.looks().isEmpty()) {
            Plugin hephaestus = Bukkit.getPluginManager().getPlugin("Hephaestus");
            Set<String> looks = hephaestus == null ? Set.of() : YamlConfiguration.loadConfiguration(new File(hephaestus.getDataFolder(), "cosmetics.yml")).getKeys(false);
            payout.looks().stream().filter(look -> !looks.contains(look)).forEach(look -> problems.add("There is no cosmetic called " + look + "."));
        }
        return problems;
    }

    /** What the dungeon changes about the settings of its mobs. Mobs that are not there yet are left out. */
    private static List<String> wrongSettings(Dungeon dungeon) {
        List<String> problems = new ArrayList<>();
        everyCreature(dungeon).filter(creature -> !creature.settings().isEmpty()).forEach(creature -> {
            NPCData mob = Aether.getInstance().getCreatureManager().getByID(creature.id());
            if (mob == null || mob.getEntityClass() == null) return;
            MobSettingsRegistry.validateOverrides(mob.getEntityClass().getName(), creature.settings()).forEach(problem -> problems.add(creature.id() + ": " + problem));
        });
        return problems;
    }

    /** Also plays many runs without players, to find what only goes wrong now and then. */
    static List<String> problemsBeforePublishing(HermesContentType type, String yaml) {
        List<String> problems = problems(type, yaml);
        return problems.isEmpty() ? problemsInRuns(type, yaml) : problems;
    }

    /** Like {@link #problemsBeforePublishing}, but new mobs and items may be published together with the dungeon. */
    static List<String> problemsInBatch(HermesContentType type, String yaml) {
        List<String> problems = new ArrayList<>(problemsInFile(type, yaml));
        if (problems.isEmpty() && type == HermesContentType.ARIADNE_DUNGEONS) problems.addAll(wrongSettings(load("check", yaml)));
        return problems.isEmpty() ? problemsInRuns(type, yaml) : problems;
    }

    private static List<String> problemsInRuns(HermesContentType type, String yaml) {
        if (type != HermesContentType.ARIADNE_DUNGEONS) return List.of();
        Ariadne ariadne = ariadne();
        return DungeonPreview.simulate(load("check", yaml), ariadne.powers(), ariadne.chambers().all(), Bukkit.isPrimaryThread() ? TRIED_RUNS_ON_MAIN_THREAD : TRIED_RUNS);
    }

    private static TreeSet<String> creatures(Dungeon dungeon) {
        return everyCreature(dungeon).map(Dungeon.Creature::id).collect(Collectors.toCollection(TreeSet::new));
    }

    private static Stream<Dungeon.Creature> everyCreature(Dungeon dungeon) {
        return Stream.concat(Stream.of(dungeon.creatures()), dungeon.extras().floors().stream().map(Extras.Floor::creatures))
                .flatMap(roles -> roles.values().stream()).flatMap(List::stream);
    }

    /** @return what could not be loaded */
    static List<String> reload() {
        Ariadne ariadne = ariadne();
        List<String> problems = new ArrayList<>();
        if (ariadne.chambers().load() > 0) problems.add("Some chambers could not be read. The console has the details.");
        if (!ariadne.loadPowers()) problems.add("The powers have mistakes, so the old ones stay in use.");
        if (ariadne.loadDungeons() > 0) problems.add("Some dungeons have mistakes and are closed. The console has the details.");
        if (!ariadne.loadTrials()) problems.add("The solo trials have mistakes, so the old ones stay in use.");
        return problems;
    }

    private static Dungeon read(String id, String yaml) {
        List<String> problems = problems(HermesContentType.ARIADNE_DUNGEONS, yaml);
        if (!problems.isEmpty()) throw new IllegalArgumentException(String.join(" ", problems));
        return load(id, yaml);
    }

    private static Dungeon load(String id, String yaml) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(yaml);
        } catch (InvalidConfigurationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
        return Dungeon.load(id, config);
    }

    /** One possible run through a dungeon, which does not have to be published. */
    static List<DungeonPreview.Chamber> example(String id, String yaml, long seed, int players, int level) {
        Ariadne ariadne = ariadne();
        Dungeon dungeon = read(id, yaml);
        int group = Math.clamp(players, 1, dungeon.maxPlayers());
        return DungeonPreview.example(dungeon, ariadne.powers(), ariadne.chambers().all(), seed, group, Difficulty.of(dungeon, level, List.of(), group));
    }

    /**
     * Prepares a run to try a dungeon out, which can take a moment and does not need the main thread.
     *
     * @param chamber the one of the example with this seed to begin with, counted from 0
     * @return sends a player into it, on the main thread
     */
    static Consumer<Player> run(String id, String yaml, long seed, int level, int chamber) {
        Dungeon dungeon = read(id, yaml);
        Ariadne ariadne = ariadne();
        List<DungeonPreview.Chamber> example = DungeonPreview.example(dungeon, ariadne.powers(), ariadne.chambers().all(), seed, 1, Difficulty.of(dungeon, level, List.of(), 1));
        int first = Math.clamp(chamber, 0, example.size() - 1);
        BuiltChamber built = ariadne.chambers().all().get(example.get(first).name());
        RunOptions.Begin begin = first == 0 ? null : new RunOptions.Begin(first, DungeonPreview.doorTo(example, first));
        return player -> {
            String problem = ariadne.runs().start(dungeon, List.of(player), seed, level, built, begin);
            if (problem != null) throw new IllegalArgumentException(problem);
        };
    }

    /** @return a PNG of a chamber of a recorded run from above, or null if it is not known any more */
    static byte[] picture(JsonObject recording, int number, WorldMap colors) {
        return ChamberPictures.draw(ariadne(), recording, number, colors);
    }

    /** The chambers that were built in the game. */
    static List<Map<String, Object>> chambers() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (BuiltChamber chamber : ariadne().chambers().all().values()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", chamber.name());
            row.put("kind", chamber.kind().name().toLowerCase(java.util.Locale.ROOT));
            row.put("problems", chamber.check());
            result.add(row);
        }
        return result;
    }

    /** Passes chambers on to the content repository when they are saved or deleted in the game. */
    static final class ChamberListener implements Listener {
        private final Hermes plugin;

        ChamberListener(Hermes plugin) {
            this.plugin = plugin;
        }

        @EventHandler
        public void onSaved(de.erethon.ariadne.build.ChamberSavedEvent event) {
            event.files().forEach(file -> plugin.getGitExportService().markDirty(HermesContentType.ARIADNE_CHAMBERS, file.getFileName().toString(), file, event.isDeleted())
                    .forEach(error -> plugin.getLogger().warning("Could not queue " + file.getFileName() + " for Git: " + error.get("message"))));
        }
    }
}
