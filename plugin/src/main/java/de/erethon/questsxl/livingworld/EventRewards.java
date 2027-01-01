package de.erethon.questsxl.livingworld;

import com.google.gson.Gson;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.progression.ExperienceReward;
import de.erethon.hecate.progression.LevelUtil;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.QRegistries;
import de.erethon.questsxl.common.script.QConfigLoader;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.event.QEventCompleteEvent;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.PendingReward;
import de.erethon.tyche.TychePlugin;
import de.erethon.tyche.models.OwnerType;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.ConfigurationSection;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What the participants of an event get. */
public final class EventRewards {
    private static final Gson GSON = new Gson();

    private final Map<Integer, Set<QAction>> tiers = new LinkedHashMap<>();
    private final Map<Integer, Fixed> fixed = new LinkedHashMap<>();
    private final Map<UUID, Payout> payouts = new LinkedHashMap<>();
    private boolean giveAll;
    private EventBudget budget;
    private int dispatches;

    void load(QEvent event, ConfigurationSection cfg, String source) {
        giveAll = cfg.getBoolean("giveAllRewards", true);
        if (cfg.contains(EventBudget.KEY)) {
            var section = cfg.getConfigurationSection(EventBudget.KEY);
            if (section == null) throw new IllegalArgumentException("Expected a budget mapping.");
            budget = EventBudget.read(section);
        }
        if (!cfg.contains("rewards")) return;
        var section = cfg.getConfigurationSection("rewards");
        if (section == null) throw new IllegalArgumentException("Expected a rewards mapping.");
        for (String key : section.getKeys(false)) {
            Set<QAction> actions = new LinkedHashSet<>();
            for (var component : QConfigLoader.load(event, key, section, QRegistries.ACTIONS, source)) {
                if (component instanceof QAction action) actions.add(action);
            }
            tiers.put(Integer.parseInt(key), actions);
            fixed.put(Integer.parseInt(key), fixed(section.getConfigurationSection(key)));
        }
    }

    void resetDispatches() {
        dispatches = 0;
        payouts.clear();
    }

    int dispatches() {
        return dispatches;
    }

    /** What an event paid to a character. Rewards that depend on conditions are not in it. */
    public record Payout(int participation, long experience, long herone) {}

    Map<UUID, Payout> payouts() {
        return Map.copyOf(payouts);
    }

    /** What a tier pays to everyone who reaches it. */
    private record Fixed(long herone, List<Experience> experience) {}
    private record Experience(ExperienceReward size, int level, double percent) {}

    private static Fixed fixed(ConfigurationSection tier) {
        long herone = 0;
        List<Experience> experience = new ArrayList<>();
        for (String key : tier == null ? Set.<String>of() : tier.getKeys(false)) {
            ConfigurationSection action = tier.getConfigurationSection(key);
            if (action == null || action.contains("conditions")) continue;
            String type = action.getString("type", key);
            if (type.equals("give_currency") && action.getString("currency", EventBudget.CURRENCY).equals(EventBudget.CURRENCY)) herone += action.getInt("amount");
            ExperienceReward size = type.equals("give_experience") ? ExperienceReward.byName(action.getString("size", "side_quest")) : null;
            if (size != null) experience.add(new Experience(size, action.getInt("level"), 100));
        }
        return new Fixed(herone, experience);
    }

    void dispatch(QEvent event) {
        if (event.isPlaytest()) {
            event.getParticipants().forEach((player, points) -> event.getTrace().add("reward", player.getName() + " would get "
                    + (budget == null ? "" : budget.share(points) + "% of the budget and ") + "the rewards for " + reached(points)));
            return;
        }
        for (var entry : event.getParticipants().entrySet()) {
            QPlayer player = entry.getKey();
            int points = entry.getValue();
            new QEventCompleteEvent(player.getPlayer(), player, event, points).callEvent();
            creditAuthor(event, player);
            try {
                pay(event, player, points);
            } catch (RuntimeException exception) {
                // One player's payout must not cost the others theirs.
                report(event, player, "Failed to pay the rewards", "", exception);
            }
        }
        noteLeft(event);
    }

    private void pay(QEvent event, QPlayer player, int points) {
        HCharacter character = Hecate.getInstance().getDatabaseManager().getCurrentCharacter(player.getPlayer());
        int level = character == null ? 1 : character.getLevel();
        long experience = 0, herone = 0;
        int share = budget == null ? 0 : budget.share(points);
        if (share > 0) {
            dispatches++;
            experience = budget.experience(share, level);
            herone = budget.money(share);
            if (character != null) LevelUtil.giveCharacterXp(character, experience);
            if (herone > 0) deposit(player, herone, event.getId());
        }
        for (int threshold : reached(points)) {
            dispatchTier(event, player, tiers.get(threshold));
            Fixed paid = fixed.get(threshold);
            herone += paid.herone();
            for (Experience each : paid.experience()) experience += each.size().amount(each.level(), level);
        }
        payouts.put(player.getCharacterId(), new Payout(points, experience, herone));
    }

    /** What somebody gets who left before the end. Only money and experience, the rest needs the player at the event. */
    private record Left(String event, long herone, List<Experience> experience) {}

    /** Notes the reduced rewards of everybody who did enough for one and is not there any more. */
    private void noteLeft(QEvent event) {
        var config = QuestsXL.get().getConfig();
        int part = Math.clamp(config.getInt("eventRewards.leftShare", 50), 0, 100);
        if (part == 0) return;
        long expiresAt = System.currentTimeMillis() + Duration.ofDays(Math.max(1, config.getInt("eventRewards.leftExpiryDays", 14))).toMillis();
        Set<UUID> present = new HashSet<>();
        event.getParticipants().keySet().forEach(player -> present.add(player.getCharacterId()));
        event.getContributions().forEach((characterId, points) -> {
            if (present.contains(characterId)) return;
            Left left = left(event, points, part);
            if (left.herone() == 0 && left.experience().isEmpty()) return;
            QuestsXL.get().getPendingRewards().add(PendingReward.of(characterId, PendingReward.Kind.EVENT, event.getId(), GSON.toJson(left), expiresAt));
        });
    }

    private Left left(QEvent event, int points, int part) {
        List<Experience> experience = new ArrayList<>();
        long herone = 0;
        int share = budget == null ? 0 : budget.share(points);
        if (share > 0) {
            herone = budget.money(share);
            if (budget.size() != null) experience.add(new Experience(budget.size(), budget.level(), share * part / 100.0));
        }
        for (int threshold : reached(points)) {
            Fixed tier = fixed.get(threshold);
            herone += tier.herone();
            tier.experience().forEach(each -> experience.add(new Experience(each.size(), each.level(), part)));
        }
        return new Left(event.displayName() == null ? event.getId() : event.displayName().toString(), herone * part / 100, experience);
    }

    public static void payLeft(QPlayer player, PendingReward reward) {
        Left left = GSON.fromJson(reward.data(), Left.class);
        HCharacter character = Hecate.getInstance().getDatabaseManager().getCurrentCharacter(player.getPlayer());
        long experience = 0;
        if (character != null) {
            for (Experience each : left.experience()) experience += Math.round(each.size().amount(each.level(), character.getLevel()) * each.percent() / 100);
            if (experience > 0) LevelUtil.giveCharacterXp(character, experience);
        }
        if (left.herone() > 0) deposit(player, left.herone(), reward.source());
        player.sendMessage(Component.translatable("qxl.event.left", QTranslatable.fromString(left.event()).get(), Component.text(left.herone()), Component.text(experience)));
    }

    private static void deposit(QPlayer player, long herone, String event) {
        TychePlugin.getEconomyService().deposit(player.getPlayer().getUniqueId(), OwnerType.PLAYER, EventBudget.CURRENCY, herone, "QXL", null)
                .exceptionally(error -> {
                    QuestsXL.get().getLogger().warning("Could not pay " + player.getName() + " for " + event + ": " + error.getMessage());
                    return null;
                });
    }

    private List<Integer> reached(int points) {
        List<Integer> reached = tiers.keySet().stream().filter(threshold -> threshold <= points).toList();
        return giveAll || reached.isEmpty() ? reached : List.of(Collections.max(reached));
    }

    private void creditAuthor(QEvent event, QPlayer player) {
        if (event.author() == null || player.getPlayer() == null) return;
        boolean german = player.getPlayer().locale().getLanguage().equals("de");
        String text = german ? "<dark_gray>Dieses Ereignis wurde von <gray><author></gray> aus der Community geschrieben."
                : "<dark_gray>This event was written by community member <gray><author></gray>.";
        player.getPlayer().sendMessage(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(text,
                net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("author", event.author())));
    }

    private void dispatchTier(QEvent event, QPlayer player, Set<QAction> actions) {
        dispatches++;
        for (QAction action : actions) {
            try {
                action.play(player);
            } catch (Exception exception) {
                report(event, player, "Failed to execute reward action", "Action: " + action.getClass().getSimpleName(), exception);
            }
        }
    }

    private static void report(QEvent event, QPlayer player, String title, String hint, Exception exception) {
        FriendlyError error = new FriendlyError("Event: " + event.getId(), title, exception.getMessage(), hint);
        error.addPlayer(player);
        error.addStacktrace(exception.getStackTrace());
        QuestsXL.get().getErrors().add(error);
    }
}
