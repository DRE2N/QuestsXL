package de.erethon.questsxl.livingworld;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.event.QEventRunEndEvent;
import de.erethon.questsxl.livingworld.incident.IncidentManager;
import de.erethon.questsxl.livingworld.chain.EventChainManager;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class QEventManager {

    Set<QEvent> events = new LinkedHashSet<>();
    /** The first event of each id, for {@link #getByID}. */
    private final Map<String, QEvent> byId = new HashMap<>();
    /** Ids of the events by the file they are in, which has several for an event with variants. */
    private final Map<String, List<String>> idsByFile = new HashMap<>();
    /** New versions of events that are running, null if the event is gone. */
    private final Map<String, QEvent> waiting = new HashMap<>();
    private EventUpdater updater;
    private final EventRunMetrics metrics = new EventRunMetrics(
            QuestsXL.get().getDataFolder().toPath().resolve("event-runs.tsv"), QuestsXL.get().getLogger());
    private boolean held;
    private final EventChainManager chains = new EventChainManager(QuestsXL.get(), this);
    private final Map<String, EventParticipationProfile> profiles = new HashMap<>();
    private final IncidentManager incidents = new IncidentManager(QuestsXL.get(), this);

    public QEventManager() {
        updater = new EventUpdater();
        updater.runTaskTimer(QuestsXL.get(), 100, 100); // Update events every 5 seconds
    }

    public void shutdown() {
        incidents.shutdown();
        events.forEach(QEvent::retire);
        if (updater != null) {
            updater.cancel();
            updater = null;
        }
    }

    /** While new content waits for the running events, no new ones begin. */
    public void setHeld(boolean held) {
        this.held = held;
    }

    public boolean isHeld() {
        return held;
    }

    public QEvent getByID(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        QEvent known = byId.get(id);
        // The set is handed out by getEvents(), so one that is not known here is looked for in it
        return known != null ? known : events.stream().filter(event -> id.equals(event.getId())).findFirst().orElse(null);
    }

    public void load(File file)  {
        incidents.shutdown();
        events.forEach(QEvent::retire);
        events.clear();
        byId.clear();
        idsByFile.clear();
        waiting.clear();
        File root = QuestsXL.get().getDataFolder();
        loadProfiles(new File(root, "participationProfiles.yml"));
        loadDirectory(file);
        chains.load(root);
        events.forEach(event -> QuestsXL.get().getDatabaseManager().loadEventState(event));
        QuestsXL.log("Loaded " + events.size() + " events.");
        incidents.load(new File(QuestsXL.get().getDataFolder(), "incidents.yml"));
    }

    private void loadDirectory(File directory) {
        File[] files = directory.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (file.isDirectory()) {
                loadDirectory(file);
                continue;
            }
            if (!file.getName().endsWith(".yml") && !file.getName().endsWith(".yaml")) {
                continue;
            }
            List<QEvent> loaded;
            try {
                loaded = read(file);
            } catch (Throwable e) {
                QuestsXL.log("Failed to load event from " + file.getName());
                e.printStackTrace();
                FriendlyError error = new FriendlyError(file.getName(), "Failed to load event " + file.getName(), e, "");
                QuestsXL.get().addRuntimeError(error);
                continue;
            }
            loaded.removeIf(event -> !event.isValid());
            loaded.forEach(this::addEvent);
            idsByFile.put(idOf(file), loaded.stream().map(QEvent::getId).toList());
        }
    }

    private static String idOf(File file) {
        return file.getName().replaceFirst("\\.ya?ml$", "");
    }

    /** Reads an event file with all its variants, without using it yet. */
    public List<QEvent> read(File file) {
        List<QEvent> loaded = new ArrayList<>();
        YamlConfiguration configuration = YamlConfiguration.loadConfiguration(file);
        if (EventVariants.hasVariants(configuration) || configuration.isConfigurationSection(EventVariants.VARIABLES)) {
            for (EventVariants.Variant variant : EventVariants.expand(idOf(file), configuration)) {
                if (!variant.unresolved().isEmpty()) {
                    QuestsXL.get().addRuntimeError(new FriendlyError(file.getName(), "Event " + variant.id()
                            + " uses undefined variables", String.join(", ", variant.unresolved()), "Define them under 'variables'."));
                }
                loaded.add(QEvent.fromConfiguration(variant.id(), file.getName(), variant.configuration()));
            }
        } else {
            loaded.add(new QEvent(file));
        }
        return loaded;
    }

    /**
     * Puts the events of a file in the place of those it had before. An event that is running finishes first.
     *
     * @param file         the name of the file without its ending
     * @param replacements empty if the file is gone
     * @return the events that have to finish first
     */
    public List<String> replace(String file, List<QEvent> replacements) {
        Map<String, QEvent> next = new LinkedHashMap<>();
        idsByFile.getOrDefault(file, List.of()).forEach(id -> next.put(id, null));
        replacements.forEach(event -> next.put(event.getId(), event));
        if (replacements.isEmpty()) idsByFile.remove(file);
        else idsByFile.put(file, replacements.stream().map(QEvent::getId).toList());
        List<String> running = new ArrayList<>();
        next.forEach((id, event) -> {
            waiting.put(id, event);
            QEvent old = getByID(id);
            if (old != null && old.getState() == EventState.ACTIVE) running.add(id);
        });
        replaceFinished();
        return running;
    }

    private void replaceFinished() {
        for (String id : List.copyOf(waiting.keySet())) {
            QEvent old = getByID(id);
            if (old != null && old.getState() == EventState.ACTIVE) continue;
            QEvent replacement = waiting.remove(id);
            if (old != null) {
                events.remove(old);
                byId.remove(id, old);
            }
            if (replacement != null) {
                addEvent(replacement);
                if (old != null && old.isReady()) replacement.restoreState(old.getState(), old.getTimeLastCompleted());
                else QuestsXL.get().getDatabaseManager().loadEventState(replacement);
            }
            if (old == null) continue;
            old.retire();
            for (QPlayer player : QuestsXL.get().getDatabaseManager().getPlayers()) player.replaceTrackedEvent(old, replacement);
        }
    }

    /** @return brings back the profiles as they were */
    public Runnable reloadProfiles() {
        Map<String, EventParticipationProfile> before = Map.copyOf(profiles);
        loadProfiles(new File(QuestsXL.get().getDataFolder(), "participationProfiles.yml"));
        return () -> {
            profiles.clear();
            profiles.putAll(before);
        };
    }

    public Set<QEvent> getEvents() {
        return events;
    }

    public Set<QEvent> getActiveEvents() {
        return events.stream().filter(event -> event.getState() == EventState.ACTIVE).collect(HashSet::new, HashSet::add, HashSet::addAll);
    }

    public List<String> getEventIDs() {
        List<String> ids = new ArrayList<>();
        for (QEvent event : events) {
            ids.add(event.getId());
        }
        return ids;
    }

    public void addEvent(QEvent event) {
        if (events.add(event)) byId.putIfAbsent(event.getId(), event);
    }

    private void loadProfiles(File file) {
        profiles.clear();
        var yaml = YamlConfiguration.loadConfiguration(file);
        for (String id : yaml.getKeys(false)) {
            try {
                var section = yaml.getConfigurationSection(id);
                if (section == null) throw new IllegalArgumentException("Expected a profile mapping.");
                profiles.put(id, EventParticipationProfile.read(section));
            } catch (IllegalArgumentException exception) {
                QuestsXL.get().getLogger().warning("Participation profile " + id + " — " + exception.getMessage());
            }
        }
    }

    public EventParticipationProfile participationProfile(String id) {
        if (id == null) return EventParticipationProfile.NONE;
        EventParticipationProfile profile = profiles.get(id);
        if (profile == null) throw new IllegalArgumentException("Unknown participation profile '" + id + "'.");
        return profile;
    }

    public void recordRun(QEvent event, String outcome) {
        // Later, as the event is still ending
        if (waiting.containsKey(event.getId()) && QuestsXL.get().isEnabled()) {
            QuestsXL.get().getServer().getScheduler().runTask(QuestsXL.get(), this::replaceFinished);
        }
        if (event.getRunId() == null || event.isPlaytest()) return;
        IncidentManager.RunSite site = incidents.runSite(event);
        metrics.record(site == null ? event.getId() : site.recipe(), site == null ? "" : site.center(),
                event.getRunId(), outcome, event.getRewardTiersPaid(),
                event.getRunStartedAt() <= 0 ? 0 : (System.currentTimeMillis() - event.getRunStartedAt()) / 1000L,
                event.getParticipants().size(),
                event.getCurrentStage() == null ? "" : Integer.toString(event.getCurrentStage().getId()));
        new QEventRunEndEvent(event, site == null ? event.getId() : site.recipe(), site == null ? "" : site.center(), outcome,
                event.getPresentInRun(), event.getContributors()).callEvent();
    }

    /** @return the id of the event, or of its recipe for an incident */
    public String contentId(QEvent event) {
        IncidentManager.RunSite site = incidents.runSite(event);
        return site == null ? event.getId() : site.recipe();
    }

    public EventChainManager chains() {
        return chains;
    }

    public IncidentManager getIncidentManager() {
        return incidents;
    }

    public void removeIncident(QEvent event) {
        if (event.isIncident() && events.remove(event)) {
            byId.remove(event.getId(), event);
            event.retire();
        }
    }

    public List<String> getActiveEventIDs() {
        List<String> ids = new ArrayList<>();
        for (QEvent event : events) {
            if (event.getState() == EventState.ACTIVE) {
                ids.add(event.getId());
            }
        }
        return ids;
    }

    class EventUpdater extends BukkitRunnable {
        @Override
        public void run() {
            replaceFinished();
            for (QEvent event : List.copyOf(events)) {
                try {
                    event.update();
                } catch (RuntimeException exception) {
                    QuestsXL.get().addRuntimeError(new FriendlyError("Event: " + event.getId(),
                            "Failed to update event", exception.getMessage(), "").addStacktrace(exception.getStackTrace()));
                }
            }
            chains.update();
            incidents.update();
        }
    }

}
