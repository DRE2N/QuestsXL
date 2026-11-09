package de.erethon.questsxl.livingworld;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.livingworld.incident.IncidentManager;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class QEventManager {

    Set<QEvent> events = new LinkedHashSet<>();
    private EventUpdater updater;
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

    public QEvent getByID(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        return events.stream().filter(event -> id.equals(event.getId())).findFirst().orElse(null);
    }

    public void load(File file)  {
        incidents.shutdown();
        events.forEach(QEvent::retire);
        events.clear();
        loadDirectory(file);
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
            QEvent event = null;
            try {
                event = new QEvent(file);
            } catch (Throwable e) {
                QuestsXL.log("Failed to load event from " + file.getName());
                e.printStackTrace();
                FriendlyError error = new FriendlyError(file.getName(), "Failed to load event " + file.getName(), e.getMessage(), "").addStacktrace(e.getStackTrace());
                QuestsXL.get().addRuntimeError(error);
                continue;
            }
            if (event.isValid()) {
                events.add(event);
            }
        }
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
        events.add(event);
    }

    public IncidentManager getIncidentManager() {
        return incidents;
    }

    public void removeIncident(QEvent event) {
        if (event.isIncident() && events.remove(event)) {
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
            for (QEvent event : List.copyOf(events)) {
                try {
                    event.update();
                } catch (RuntimeException exception) {
                    QuestsXL.get().addRuntimeError(new FriendlyError("Event: " + event.getId(),
                            "Failed to update event", exception.getMessage(), "").addStacktrace(exception.getStackTrace()));
                }
            }
            incidents.update();
        }
    }

}
