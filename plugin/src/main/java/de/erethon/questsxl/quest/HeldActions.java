package de.erethon.questsxl.quest;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.component.action.QBaseAction;
import de.erethon.questsxl.component.action.ResumableAction;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.player.QPlayer;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The actions of a quest that wait for their time or for the end of a cutscene. They are saved with the quest, so that they
 * also go on for a player who leaves in between.
 */
public final class HeldActions {

    private static final Gson GSON = new Gson();
    /** A player who has just joined still looks at the loading screen. */
    private static final long RESUME_TICKS = 60;

    /**
     * @param path where the action is in the quest, see {@link QQuest#getResumable}
     * @param due  when it goes on in milliseconds, 0 if it waits for a cutscene
     */
    private record Held(UUID id, String path, long due, Map<String, String> variables) {
    }

    private final ActiveQuest quest;
    private final Map<UUID, Held> held = new LinkedHashMap<>();

    HeldActions(ActiveQuest quest) {
        this.quest = quest;
    }

    /** @return null if the action does not belong to a quest that this player is doing */
    public static HeldActions of(Quester quester, QBaseAction action) {
        if (!(quester instanceof QPlayer player) || !(action.findTopParent() instanceof QQuest owner)) return null;
        ActiveQuest active = player.getActive(owner.getName());
        return active == null ? null : active.getHeld();
    }

    public void holdFor(ResumableAction action, long seconds) {
        Held entry = add(action, System.currentTimeMillis() + seconds * 1000);
        schedule(entry, seconds * 20);
    }

    /** @return to be called when the wait is over */
    public Runnable hold(ResumableAction action) {
        Held entry = add(action, 0);
        return () -> run(entry.id());
    }

    private Held add(ResumableAction action, long due) {
        Map<String, String> variables = new HashMap<>();
        ExecutionContext.snapshotVariables().forEach((name, value) -> variables.put(name, value.asString()));
        Held entry = new Held(UUID.randomUUID(), QQuest.pathOf(action), due, variables);
        held.put(entry.id(), entry);
        save();
        return entry;
    }

    private void schedule(Held entry, long ticks) {
        QuestsXL plugin = QuestsXL.get();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> run(entry.id()), Math.max(0, ticks));
    }

    private void run(UUID id) {
        QPlayer player = quest.getPlayer();
        // It stays saved for the next login
        if (player.isClosed() || !player.getPlayer().isOnline()) return;
        Held entry = held.remove(id);
        if (entry == null) {
            // The quest may have been replaced by a new version since
            ActiveQuest current = player.getActive(quest.getQuest().getName());
            if (current != null && current != quest) current.getHeld().run(id);
            return;
        }
        save();
        ResumableAction action = quest.getQuest().getResumable(entry.path());
        if (action == null) {
            QuestsXL.log("Quest " + quest.getQuest().getName() + " has no action " + entry.path() + " anymore that " + player.getName() + " waited for.");
            return;
        }
        Map<String, QVariable> variables = new HashMap<>();
        entry.variables().forEach((name, value) -> variables.put(name, new QVariable(value)));
        try (var frame = ExecutionContext.rebind(player, action)) {
            ExecutionContext.publishVariables(variables);
            action.resume(player);
        } catch (RuntimeException exception) {
            QuestsXL.get().addRuntimeError(new FriendlyError("Quest: " + quest.getQuest().getName(), "Failed to go on with " + entry.path(), exception, ""));
        }
    }

    /** After a login or a change of the quest. Nobody waits for the entries then, except for a cutscene that is still running. */
    void resume() {
        boolean watching = QuestsXL.get().getAnimationManager().isPlaying(quest.getPlayer().getPlayer());
        long now = System.currentTimeMillis();
        for (Held entry : List.copyOf(held.values())) {
            if (entry.due() == 0 && watching) continue;
            schedule(entry, Math.max(RESUME_TICKS, (entry.due() - now) / 50));
        }
    }

    void takeOver(HeldActions before) {
        held.putAll(before.held);
        before.held.clear();
    }

    /** Forgets what the start of a stage had planned, before it is repeated. */
    public void dropStart(int stage) {
        if (held.values().removeIf(entry -> entry.path().startsWith("stages." + stage + ".onStart"))) save();
    }

    public void clear() {
        held.clear();
    }

    /** @return null if there is nothing to save */
    public String toJson() {
        return held.isEmpty() ? null : GSON.toJson(held.values());
    }

    public void load(String json) {
        if (json == null || json.isBlank()) return;
        try {
            List<Held> saved = GSON.fromJson(json, new TypeToken<List<Held>>() {}.getType());
            saved.forEach(entry -> held.put(entry.id(), entry));
        } catch (RuntimeException exception) {
            QuestsXL.log("Could not read the waiting actions of quest " + quest.getQuest().getName() + ": " + exception.getMessage());
        }
    }

    private void save() {
        // What a finished quest still wants to do is not saved, there is nothing left to save it with
        if (quest.getPlayer().getActiveQuests().containsKey(quest)) QuestsXL.get().getDatabaseManager().saveHeldActions(quest);
    }
}
