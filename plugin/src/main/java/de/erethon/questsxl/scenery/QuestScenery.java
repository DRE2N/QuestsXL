package de.erethon.questsxl.scenery;

import de.erethon.questsxl.common.QStage;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.QQuest;
import de.erethon.questsxl.runtime.RuntimeScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Scenery that a quest shows to one player until the stage is over. */
public final class QuestScenery {

    private static final int CHECK_TICKS = 10;

    private record Key(UUID character, Object step) {
    }

    private record Shown(PlacedScenery scenery, RuntimeScope scope) {
    }

    private static final Map<Key, Shown> shown = new HashMap<>();

    private QuestScenery() {
    }

    /**
     * @param stage null to show it until the quest is over
     * @param step what shows it. If that shows it again, it takes the place of the last time
     */
    public static void show(@NotNull QPlayer player, @NotNull QQuest quest, @Nullable QStage stage, @NotNull Object step, @NotNull PlacedScenery scenery) {
        Key key = new Key(player.getCharacterId(), step);
        Shown before = shown.remove(key);
        if (before != null) {
            before.scenery().remove();
            before.scope().close();
        }
        RuntimeScope scope = new RuntimeScope();
        Shown now = new Shown(scenery, scope);
        shown.put(key, now);
        scenery.onlyFor(player).start(scope);
        scope.repeating(() -> {
            if (isWanted(player, quest, stage)) return;
            shown.remove(key, now);
            scope.close();
        }, CHECK_TICKS, CHECK_TICKS);
    }

    private static boolean isWanted(QPlayer player, QQuest quest, @Nullable QStage stage) {
        if (player.isClosed()) return false;
        var active = player.getActiveQuest(quest);
        return active != null && (stage == null || active.getCurrentStage() == stage);
    }
}
