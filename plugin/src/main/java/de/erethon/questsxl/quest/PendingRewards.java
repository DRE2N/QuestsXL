package de.erethon.questsxl.quest;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import de.erethon.hecate.Hecate;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.data.QDatabaseManager;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.livingworld.EventRewards;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.player.QPlayerDao;
import de.erethon.questsxl.runtime.MainThreadExecutor;
import net.kyori.adventure.text.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

/**
 * Pays rewards that are noted in the database before. What the server could not pay any more is paid at the next login of
 * the character. All methods belong to the main thread.
 */
public final class PendingRewards {

    private static final Gson GSON = new Gson();

    private final QuestsXL plugin;
    private final QDatabaseManager database;
    /** Paid or about to be. They stay here, as the database can still have them when the player joins again quickly. */
    private final Set<UUID> settled = new HashSet<>();

    private record Completed(List<PendingReward> rewards, PeriodicQuestManager.Update periodic) {
    }

    public PendingRewards(QuestsXL plugin, QDatabaseManager database) {
        this.plugin = plugin;
        this.database = database;
        database.read(() -> {
            database.getPendingRewardDao().removeExpired(System.currentTimeMillis());
            return null;
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "Could not remove expired rewards", error);
            return null;
        });
    }

    /** Completes a quest and pays it as soon as that is saved. If it cannot be saved, the character still has the quest. */
    public void completeQuest(QPlayer player, QQuest quest, long completedAt) {
        UUID characterId = player.getCharacterId();
        Map<String, String> variables = new HashMap<>();
        ExecutionContext.snapshotVariables().forEach((name, value) -> variables.put(name, value.asString()));
        String data = GSON.toJson(variables);
        PeriodicQuestManager manager = plugin.getPeriodicQuestManager();
        PeriodicQuestManager.Completion periodic = manager == null ? null : manager.complete(player, quest);
        database.completeQuest(characterId, quest, completedAt, handle -> {
            List<PendingReward> rewards = new ArrayList<>();
            rewards.add(PendingReward.of(characterId, PendingReward.Kind.QUEST, quest.getName(), data, null));
            PeriodicQuestManager.Update update = periodic == null ? null : periodic.store(handle.attach(QPlayerDao.class));
            if (update != null) update.earned().forEach(kind -> rewards.add(PendingReward.of(characterId, kind, quest.getName(), "", null)));
            PendingRewardDao dao = handle.attach(PendingRewardDao.class);
            rewards.forEach(dao::add);
            return new Completed(rewards, update);
        }).thenAccept(completed -> later(() -> {
            if (completed.periodic() != null && plugin.getPeriodicQuestManager() != null) {
                plugin.getPeriodicQuestManager().stored(characterId, completed.periodic());
            }
            settle(player, completed.rewards());
        }));
    }

    /** Notes a reward and pays it right away if the character is there. */
    public void add(PendingReward reward) {
        database.submitCharacterOperation(reward.characterId(), () -> {
            database.getPendingRewardDao().add(reward);
            return null;
        }).whenComplete((ignored, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.SEVERE, "Could not note this reward: " + reward, error);
                return;
            }
            later(() -> {
                QPlayer player = database.getLoadedCharacter(reward.characterId());
                if (player != null) settle(player, List.of(reward));
            });
        });
    }

    /** What is noted while the server stops waits for the next login. */
    private void later(Runnable action) {
        if (plugin.isEnabled()) MainThreadExecutor.execute(action);
    }

    /** Pays everything that the character has not got yet. */
    public void settle(QPlayer player) {
        UUID characterId = player.getCharacterId();
        database.submitCharacterOperation(characterId, () -> database.getPendingRewardDao().find(characterId, System.currentTimeMillis()))
                .whenComplete((rewards, error) -> {
                    if (error != null) plugin.getLogger().log(Level.WARNING, "Could not read the pending rewards of " + characterId, error);
                    else if (!rewards.isEmpty()) later(() -> settle(player, rewards));
                });
    }

    private void settle(QPlayer player, List<PendingReward> rewards) {
        if (database.getLoadedCharacter(player.getCharacterId()) != player) return;
        List<UUID> paid = new ArrayList<>();
        for (PendingReward reward : rewards) {
            if (settled.contains(reward.id()) || !isPayable(reward)) continue;
            settled.add(reward.id());
            paid.add(reward.id());
            try {
                pay(player, reward);
            } catch (RuntimeException exception) {
                // Not again: a part of it may have been paid
                FriendlyError error = new FriendlyError("Reward: " + reward.source(), "Failed to pay " + reward.kind(), exception, reward.data());
                error.addPlayer(player);
                plugin.addRuntimeError(error);
            }
        }
        if (!paid.isEmpty()) forget(player, paid);
    }

    private boolean isPayable(PendingReward reward) {
        return switch (reward.kind()) {
            // The quest may come back
            case QUEST -> plugin.getQuestManager().getByName(reward.source()) != null;
            case DAILY, WEEKLY, DAILY_BONUS, WEEKLY_BONUS -> plugin.getPeriodicQuestManager() != null;
            case EVENT, MARKS -> true;
        };
    }

    private void pay(QPlayer player, PendingReward reward) {
        switch (reward.kind()) {
            case QUEST -> payQuest(player, reward);
            case DAILY, WEEKLY, DAILY_BONUS, WEEKLY_BONUS -> plugin.getPeriodicQuestManager().pay(player, reward.kind());
            case EVENT -> EventRewards.payLeft(player, reward);
            case MARKS -> {
                int marks = Integer.parseInt(reward.data());
                player.addScore(reward.source(), marks);
                player.sendMessage(Component.translatable("qxl.chronicle.refund", Component.text(marks)));
            }
        }
    }

    private void payQuest(QPlayer player, PendingReward reward) {
        QQuest quest = plugin.getQuestManager().getByName(reward.source());
        Map<String, String> saved = GSON.fromJson(reward.data(), new TypeToken<Map<String, String>>() {}.getType());
        Map<String, QVariable> variables = new HashMap<>();
        if (saved != null) saved.forEach((name, value) -> variables.put(name, new QVariable(value)));
        try (var frame = ExecutionContext.rebind(player, quest)) {
            ExecutionContext.publishVariables(variables);
            quest.reward(player);
        }
    }

    /** Only once the inventory is saved, so that a crash in between does not take the items. */
    private void forget(QPlayer player, List<UUID> paid) {
        player.saveToDatabase();
        var character = Hecate.getInstance().getDatabaseManager().getCurrentCharacter(player.getPlayer());
        var saved = character == null ? CompletableFuture.<Void>completedFuture(null) : character.saveToDatabase();
        saved.handle((ignored, error) -> null).thenCompose(ignored -> database.submitCharacterOperation(player.getCharacterId(), () -> {
            paid.forEach(database.getPendingRewardDao()::remove);
            return null;
        })).whenComplete((ignored, error) -> {
            if (error != null) plugin.getLogger().log(Level.SEVERE, "These rewards are paid, but still noted for " + player.getCharacterId() + ": " + paid, error);
        });
    }
}
