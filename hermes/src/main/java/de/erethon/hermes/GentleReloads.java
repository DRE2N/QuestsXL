package de.erethon.hermes;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.QEvent;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Loads published content. Events that players are in the middle of end with the rules they began with: until then
 * nothing is loaded and no new event begins, so that the change goes live as one. Only used on the main thread.
 */
final class GentleReloads {
    private static final long LONGEST_MILLIS = 15 * 60_000;
    /** What running events are made of. */
    private static final Set<String> EVENT_GROUPS = Set.of("quests", "aetherMobs", "hephaestusItems", "hecateClasses", "hecateCombat", "factionsLiving");

    /** @param last the reload that waited last, null if none did */
    record Waiting(List<String> events, List<String> groups, long since, Finished last) {}

    record Finished(long at, List<Map<String, Object>> errors) {}

    private final Hermes plugin;
    private final Function<String, List<Map<String, Object>>> reload;
    private final Set<String> groups = new LinkedHashSet<>();
    private BukkitTask task;
    private long since;
    private Finished last;

    GentleReloads(Hermes plugin, Function<String, List<Map<String, Object>>> reload) {
        this.plugin = plugin;
        this.reload = reload;
    }

    /** @return the errors of every group, or null if they are loaded later */
    Map<String, List<Map<String, Object>>> request(Set<String> wanted) {
        boolean waits = task != null || wanted.stream().anyMatch(EVENT_GROUPS::contains) && !running().isEmpty();
        if (!waits) return run(wanted);
        groups.addAll(wanted);
        if (task == null) {
            since = System.currentTimeMillis();
            hold(true);
            task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                hold(true);
                if (running().isEmpty() || System.currentTimeMillis() - since >= LONGEST_MILLIS) finish();
            }, 20, 20);
        }
        return null;
    }

    /** Loads everything now. Running events are interrupted. */
    void finish() {
        if (task == null) return;
        task.cancel();
        task = null;
        Set<String> wanted = new LinkedHashSet<>(groups);
        groups.clear();
        hold(false);
        List<Map<String, Object>> errors = new ArrayList<>();
        run(wanted).values().forEach(errors::addAll);
        last = new Finished(System.currentTimeMillis(), errors);
        errors.forEach(error -> plugin.getLogger().warning("Reload: " + error.get("title") + " - " + error.get("message")));
    }

    Waiting state() {
        return new Waiting(task == null ? List.of() : running(), List.copyOf(groups), task == null ? 0 : since, last);
    }

    private Map<String, List<Map<String, Object>>> run(Set<String> wanted) {
        Map<String, List<Map<String, Object>>> results = new LinkedHashMap<>();
        // Quests and events last, because they look up everything else.
        wanted.stream().sorted(java.util.Comparator.comparing("quests"::equals)).forEach(group -> results.put(group, reload.apply(group)));
        return results;
    }

    private static void hold(boolean held) {
        var manager = QuestsXL.get().getEventManager();
        if (manager != null) manager.setHeld(held);
    }

    /** The names of the events that somebody is in. */
    private static List<String> running() {
        var manager = QuestsXL.get().getEventManager();
        if (manager == null) return List.of();
        return manager.getActiveEvents().stream().filter(event -> !event.isPlaytest() && !event.getPlayersInRange().isEmpty()).map(GentleReloads::name).sorted().toList();
    }

    private static String name(QEvent event) {
        return QuestsXL.get().getEventManager().contentId(event);
    }
}
