package de.erethon.hermes;

import de.erethon.aether.Aether;
import de.erethon.ariadne.Ariadne;
import de.erethon.ariadne.dungeon.Dungeon;
import de.erethon.ariadne.dungeon.DungeonPreview;
import de.erethon.ariadne.generate.BuiltChamber;
import de.erethon.ariadne.power.PowerBook;
import org.bukkit.Bukkit;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Dungeons of the Ariadne plugin. Only use this if the plugin is there. */
final class HermesDungeons {

    private static final int MAX_PLAYERS = 4;

    private HermesDungeons() {}

    private static Ariadne ariadne() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("Ariadne");
        if (plugin == null || !plugin.isEnabled()) throw new IllegalArgumentException("Ariadne is not running on this server.");
        return (Ariadne) plugin;
    }

    /** @return what is wrong with a file of dungeons or powers, in plain words */
    static List<String> problems(HermesContentType type, String yaml) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Ariadne")) return List.of("Ariadne is not running on this server.");
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(yaml == null ? "" : yaml);
        } catch (InvalidConfigurationException e) {
            return List.of(e.getMessage());
        }
        if (type == HermesContentType.ARIADNE_POWERS) return PowerBook.validate(config);
        List<String> problems = new ArrayList<>(Dungeon.validate(config));
        if (!problems.isEmpty()) return problems;
        Dungeon dungeon = Dungeon.load("check", config);
        problems.addAll(DungeonPreview.check(dungeon, ariadne().chambers().all()));
        for (String creature : creatures(dungeon)) {
            if (Aether.getInstance().getCreatureManager().getByID(creature) == null) problems.add("There is no mob called " + creature + ".");
        }
        return problems;
    }

    private static TreeSet<String> creatures(Dungeon dungeon) {
        TreeSet<String> creatures = new TreeSet<>();
        dungeon.creatures().values().forEach(list -> list.forEach(creature -> creatures.add(creature.id())));
        return creatures;
    }

    /** @return what could not be loaded */
    static List<String> reload() {
        Ariadne ariadne = ariadne();
        List<String> problems = new ArrayList<>();
        if (ariadne.chambers().load() > 0) problems.add("Some chambers could not be read. The console has the details.");
        if (!ariadne.loadPowers()) problems.add("The powers have mistakes, so the old ones stay in use.");
        if (ariadne.loadDungeons() > 0) problems.add("Some dungeons have mistakes and are closed. The console has the details.");
        return problems;
    }

    private static Dungeon read(String id, String yaml) {
        List<String> problems = problems(HermesContentType.ARIADNE_DUNGEONS, yaml);
        if (!problems.isEmpty()) throw new IllegalArgumentException(String.join(" ", problems));
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(yaml);
        } catch (InvalidConfigurationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
        return Dungeon.load(id, config);
    }

    /** One possible run through a dungeon, which does not have to be published. */
    static List<DungeonPreview.Chamber> example(String id, String yaml, long seed, int players) {
        Ariadne ariadne = ariadne();
        return DungeonPreview.example(read(id, yaml), ariadne.powers(), ariadne.chambers().all(), seed, Math.clamp(players, 1, MAX_PLAYERS));
    }

    /** Sends a player into a dungeon to try it out. */
    static void play(Player player, String id, String yaml) {
        String problem = ariadne().runs().start(read(id, yaml), List.of(player), java.util.concurrent.ThreadLocalRandom.current().nextLong());
        if (problem != null) throw new IllegalArgumentException(problem);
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

    /** Puts chambers into the content repository when they are saved in the game. */
    static final class ChamberListener implements Listener {
        private final Hermes plugin;

        ChamberListener(Hermes plugin) {
            this.plugin = plugin;
        }

        @EventHandler
        public void onSaved(de.erethon.ariadne.build.ChamberSavedEvent event) {
            event.files().forEach(file -> plugin.getGitExportService().markDirty(HermesContentType.ARIADNE_CHAMBERS, file.getFileName().toString(), file, false)
                    .forEach(error -> plugin.getLogger().warning("Could not queue " + file.getFileName() + " for Git: " + error.get("message"))));
        }
    }
}
