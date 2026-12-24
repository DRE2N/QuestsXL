package de.erethon.questsxl.livingworld;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.QRegistries;
import de.erethon.questsxl.common.script.QConfigLoader;
import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.event.QEventCompleteEvent;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.configuration.ConfigurationSection;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class EventRewards {
    private final Map<Integer, Set<QAction>> tiers = new LinkedHashMap<>();
    private boolean giveAll;
    private int dispatches;

    void load(QEvent event, ConfigurationSection cfg, String source) {
        giveAll = cfg.getBoolean("giveAllRewards", true);
        if (!cfg.contains("rewards")) return;
        var section = cfg.getConfigurationSection("rewards");
        if (section == null) throw new IllegalArgumentException("Expected a rewards mapping.");
        for (String key : section.getKeys(false)) {
            Set<QAction> actions = new LinkedHashSet<>();
            for (var component : QConfigLoader.load(event, key, section, QRegistries.ACTIONS, source)) {
                if (component instanceof QAction action) actions.add(action);
            }
            tiers.put(Integer.parseInt(key), actions);
        }
    }

    void resetDispatches() {
        dispatches = 0;
    }

    int dispatches() {
        return dispatches;
    }

    void dispatch(QEvent event) {
        if (event.isPlaytest()) {
            event.getParticipants().forEach((player, points) -> event.getTrace().add("reward",
                    player.getName() + " would get the rewards for " + reached(points)));
            return;
        }
        for (var entry : event.getParticipants().entrySet()) {
            QPlayer player = entry.getKey();
            int points = entry.getValue();
            new QEventCompleteEvent(player.getPlayer(), player, event, points).callEvent();
            creditAuthor(event, player);
            reached(points).forEach(threshold -> dispatchTier(event, player, tiers.get(threshold)));
        }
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
                FriendlyError error = new FriendlyError("Event: " + event.getId(), "Failed to execute reward action",
                        exception.getMessage(), "Action: " + action.getClass().getSimpleName());
                error.addPlayer(player);
                error.addStacktrace(exception.getStackTrace());
                QuestsXL.get().getErrors().add(error);
            }
        }
    }
}
