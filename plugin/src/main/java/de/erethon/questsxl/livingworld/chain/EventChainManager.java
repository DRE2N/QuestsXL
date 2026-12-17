package de.erethon.questsxl.livingworld.chain;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.EventState;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.livingworld.QEventManager;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class EventChainManager {
    private final QuestsXL plugin;
    private final QEventManager events;
    private final Map<String, EventChain> definitions = new LinkedHashMap<>();
    private final Map<String, EventChain> membership = new LinkedHashMap<>();
    private final Map<String, Cursor> cursors = new LinkedHashMap<>();
    private final Map<String, Long> lastOccupied = new LinkedHashMap<>();
    // Set by other plugins (the Factions timetable), so it survives a QXL content reload.
    private final Set<String> scheduledEntries = new java.util.HashSet<>();
    private Path stateFile;

    private record Cursor(String event, long availableAt, long expiresAt) {}

    public EventChainManager(QuestsXL plugin, QEventManager events) {
        this.plugin = plugin;
        this.events = events;
    }

    public void load(File root) {
        definitions.clear();
        membership.clear();
        cursors.clear();
        lastOccupied.clear();
        stateFile = root.toPath().resolve("event-chain-state.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new File(root, "eventChains.yml"));
        Set<String> ids = Set.copyOf(events.getEventIDs());
        for (String id : yaml.getKeys(false)) {
            try {
                var section = yaml.getConfigurationSection(id);
                if (section == null) throw new IllegalArgumentException("Expected a chain mapping.");
                EventChain chain = EventChain.read(id, section, ids);
                if (chain.steps().keySet().stream().anyMatch(membership::containsKey)) {
                    throw new IllegalArgumentException("An event already belongs to a different chain.");
                }
                definitions.put(id, chain);
                chain.steps().keySet().forEach(event -> membership.put(event, chain));
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Event chain " + id + " — " + exception.getMessage());
            }
        }
        YamlConfiguration saved = YamlConfiguration.loadConfiguration(stateFile.toFile());
        for (EventChain chain : definitions.values()) {
            var state = saved.getConfigurationSection(chain.id());
            if (state == null) continue;
            String event = state.getString("event", EventChain.RESET);
            if (event.equals(EventChain.RESET) || chain.steps().containsKey(event)) {
                cursors.put(chain.id(), new Cursor(event, state.getLong("availableAt"), state.getLong("expiresAt")));
            }
        }
    }

    public boolean permitsStart(QEvent event) {
        EventChain chain = membership.get(event.getId());
        if (chain == null || event.isIncident()) return true;
        Cursor cursor = cursors.get(chain.id());
        return cursor == null ? chain.entry().equals(event.getId())
                : cursor.event().equals(event.getId()) && cursor.availableAt() <= System.currentTimeMillis();
    }

    public boolean permitsAutoStart(QEvent event) {
        if (scheduledEntries.contains(event.getId())) return false;
        EventChain chain = membership.get(event.getId());
        return chain == null || (!cursors.containsKey(chain.id()) && chain.entry().equals(event.getId()));
    }

    public void started(QEvent event) {
        EventChain chain = membership.get(event.getId());
        if (chain == null) return;
        long now = System.currentTimeMillis();
        lastOccupied.put(chain.id(), now);
        if (cursors.containsKey(chain.id())) return;
        checkpoint(chain, new Cursor(event.getId(), now, now + chain.timeoutMillis()));
    }

    public void finished(QEvent event, boolean failed) {
        EventChain chain = membership.get(event.getId());
        if (chain == null) return;
        Cursor current = cursors.get(chain.id());
        if (current == null || !current.event().equals(event.getId())) return;
        EventChain.Step step = chain.steps().get(event.getId());
        enqueue(chain, failed ? step.failure() : step.success(), System.currentTimeMillis());
    }

    /**
     * @return the first event of the chain if winning this event finishes it, the event itself if it has no chain,
     * or null if the chain goes on
     */
    public String entryIfFinal(String eventId) {
        EventChain chain = membership.get(eventId);
        if (chain == null) return eventId;
        return EventChain.RESET.equals(chain.steps().get(eventId).success()) ? chain.entry() : null;
    }

    public void interrupted(QEvent event) {
        EventChain chain = membership.get(event.getId());
        if (chain == null) return;
        Cursor cursor = cursors.get(chain.id());
        if (cursor != null && event.getId().equals(cursor.event())) {
            enqueue(chain, EventChain.RESET, System.currentTimeMillis());
        }
    }

    /**
     * Events another plugin starts on a timetable. They no longer start because players walk by;
     * once started, a chain continues through its steps as usual.
     */
    public void setScheduledEntries(java.util.Collection<String> eventIds) {
        scheduledEntries.clear();
        scheduledEntries.addAll(eventIds);
    }

    /**
     * Starts a scheduled event now, ending any chain cooldown first.
     *
     * @return false if the event is unknown, disabled, or its chain is already running
     */
    public boolean startScheduled(String eventId) {
        QEvent event = events.getByID(eventId);
        if (event == null || event.getState() == EventState.DISABLED || event.getState() == EventState.ACTIVE) return false;
        EventChain chain = membership.get(eventId);
        if (chain != null) {
            if (!chain.entry().equals(eventId)) return false;
            Cursor cursor = cursors.get(chain.id());
            if (cursor != null && !cursor.event().equals(EventChain.RESET)) return false;
            if (cursor != null) checkpoint(chain, null);
        }
        return event.forceStart();
    }

    /** True while the chain that starts with this event is between its entry and its reset. */
    public boolean isRunning(String eventId) {
        QEvent event = events.getByID(eventId);
        if (event != null && event.getState() == EventState.ACTIVE) return true;
        EventChain chain = membership.get(eventId);
        if (chain == null) return false;
        Cursor cursor = cursors.get(chain.id());
        return cursor != null && !cursor.event().equals(EventChain.RESET);
    }

    public String describe(QEvent event) {
        EventChain chain = membership.get(event.getId());
        if (chain == null) return "";
        Cursor cursor = cursors.get(chain.id());
        return chain.id() + " · " + (cursor == null ? "waiting for " + chain.entry()
                : cursor.event().equals(EventChain.RESET) ? "cooling down" : "current step " + cursor.event());
    }

    public void update() {
        long now = System.currentTimeMillis();
        for (EventChain chain : definitions.values()) {
            Cursor cursor = cursors.get(chain.id());
            if (cursor == null || cursor.availableAt() > now) continue;
            if (cursor.event().equals(EventChain.RESET)) {
                checkpoint(chain, null);
                continue;
            }
            QEvent event = events.getByID(cursor.event());
            if (event == null || event.getState() == EventState.DISABLED) {
                enqueue(chain, EventChain.RESET, now);
            } else if (now >= cursor.expiresAt()) {
                if (event.getState() == EventState.ACTIVE) event.stop(true);
                else enqueue(chain, EventChain.RESET, now);
            } else if (event.getState() == EventState.ACTIVE) {
                if (!event.getPlayersInRange().isEmpty()) lastOccupied.put(chain.id(), now);
                else if (now - lastOccupied.getOrDefault(chain.id(), now) >= 90_000L) {
                    event.setState(EventState.NOT_STARTED);
                }
            } else if (event.hasNearbyParticipants()) {
                event.startFromChain();
            }
        }
    }

    private void enqueue(EventChain chain, String next, long now) {
        lastOccupied.remove(chain.id());
        long available = now + (next.equals(EventChain.RESET) ? chain.cooldownMillis() : chain.transitionMillis());
        checkpoint(chain, new Cursor(next, available, available + chain.timeoutMillis()));
    }

    private void checkpoint(EventChain chain, Cursor cursor) {
        if (cursor == null) cursors.remove(chain.id());
        else cursors.put(chain.id(), cursor);
        YamlConfiguration yaml = new YamlConfiguration();
        cursors.forEach((id, state) -> {
            yaml.set(id + ".event", state.event());
            yaml.set(id + ".availableAt", state.availableAt());
            yaml.set(id + ".expiresAt", state.expiresAt());
        });
        Path temporary = null;
        try {
            temporary = Files.createTempFile(stateFile.getParent(), "event-chain-", ".tmp");
            yaml.save(temporary.toFile());
            Files.move(temporary, stateFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException exception) {
            plugin.getLogger().warning("Could not persist event chain " + chain.id() + " — " + exception.getMessage());
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException exception) {
                    plugin.getLogger().fine("Could not delete temporary event chain state — " + exception.getMessage());
                }
            }
        }
    }
}
