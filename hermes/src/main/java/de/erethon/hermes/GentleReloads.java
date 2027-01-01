package de.erethon.hermes;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.content.PublishResult;
import de.erethon.questsxl.livingworld.QEvent;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Loads published content. Events that players are in the middle of end with the rules they began with. QuestsXL takes
 * care of that for its own content. For everything else that events are made of, nothing is loaded and no new event
 * begins until then, so that the change goes live as one. Only used on the main thread.
 */
final class GentleReloads {
    private static final long LONGEST_MILLIS = 15 * 60_000;
    private static final String QUESTS = HermesContentType.QUESTS.id();
    /** What running events are made of, apart from the content of QuestsXL. */
    private static final Set<String> EVENT_GROUPS = Set.of("aetherMobs", "hephaestusItems", "hecateClasses", "hecateCombat", "factionsLiving");

    /** @param last the reload that waited last, null if none did */
    record Waiting(List<String> events, List<String> groups, long since, Finished last) {}

    record Finished(long at, List<Map<String, Object>> errors, PublishResult content) {}

    /** @param content what QuestsXL made of it, null for the content of other plugins */
    record Loaded(List<Map<String, Object>> errors, PublishResult content) {}

    private final Hermes plugin;
    private final Function<String, CompletableFuture<Loaded>> reload;
    private final Set<String> groups = new LinkedHashSet<>();
    /** No longer waiting, but not in use yet. */
    private final Set<String> loading = new LinkedHashSet<>();
    private BukkitTask task;
    private long since;
    private Finished last;

    /** @param reload loads a group. Has to complete on the main thread and must not fail */
    GentleReloads(Hermes plugin, Function<String, CompletableFuture<Loaded>> reload) {
        this.plugin = plugin;
        this.reload = reload;
    }

    /** @return what became of every group, or null if they are loaded later */
    CompletableFuture<Map<String, Loaded>> request(Set<String> wanted) {
        // Quests only wait if some are already waiting for the enemies or items that were published with them.
        boolean joins = task != null && (groups.contains(QUESTS) || !wanted.equals(Set.of(QUESTS)));
        boolean waits = joins || wanted.stream().anyMatch(EVENT_GROUPS::contains) && !running().isEmpty();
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

    /** Loads everything now. Running events go on with it. */
    void finish() {
        if (task == null) return;
        task.cancel();
        task = null;
        Set<String> wanted = new LinkedHashSet<>(groups);
        groups.clear();
        hold(false);
        loading.addAll(wanted);
        run(wanted).thenAccept(results -> {
            loading.removeAll(wanted);
            List<Map<String, Object>> errors = new ArrayList<>();
            results.values().forEach(loaded -> errors.addAll(loaded.errors()));
            last = new Finished(System.currentTimeMillis(), errors, results.containsKey(QUESTS) ? results.get(QUESTS).content() : null);
            errors.forEach(error -> plugin.getLogger().warning("Reload: " + error.get("title") + " - " + error.get("message")));
        });
    }

    Waiting state() {
        Set<String> open = new LinkedHashSet<>(groups);
        open.addAll(loading);
        return new Waiting(task == null ? List.of() : running(), List.copyOf(open), open.isEmpty() ? 0 : since, last);
    }

    private CompletableFuture<Map<String, Loaded>> run(Set<String> wanted) {
        Map<String, Loaded> results = new LinkedHashMap<>();
        CompletableFuture<Void> all = CompletableFuture.completedFuture(null);
        // Quests and events last, because they look up everything else.
        for (String group : wanted.stream().sorted(java.util.Comparator.comparing(QUESTS::equals)).toList()) {
            all = all.thenCompose(ignored -> reload.apply(group)).thenAccept(loaded -> results.put(group, loaded));
        }
        return all.thenApply(ignored -> results);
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
