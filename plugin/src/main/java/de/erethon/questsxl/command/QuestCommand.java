package de.erethon.questsxl.command;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.bedrock.command.ECommand;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.component.objective.QObjective;
import de.erethon.questsxl.gui.QuestLogDialog;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.ActiveQuest;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;

public class QuestCommand extends ECommand {

    QuestsXL plugin = QuestsXL.get();

    public QuestCommand() {
        setCommand("info");
        setAliases("q", "quest");
        setMinArgs(0);
        setMaxArgs(4);
        setPlayerCommand(true);
        setHelp("Help.");
        setPermission("qxl.user.quest");
    }

    @Override
    public void onExecute(String[] args, CommandSender commandSender) {
        Player player = (Player) commandSender;
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (args.length > 1 && args[1].equalsIgnoreCase("gui")) {
            QuestLogDialog.open(qPlayer);
            return;
        }
        if (args.length > 1 && args[1].equalsIgnoreCase("track")) {
            if (args.length < 3) {
                player.sendMessage(Component.translatable("qxl.quest.command.missing"));
                return;
            }
            ActiveQuest quest = qPlayer.getActive(args[2]);
            if (quest == null) {
                player.sendMessage(Component.translatable("qxl.quest.command.notActive"));
                return;
            }
            qPlayer.setTrackedQuest(quest.getQuest(), 99);
            qPlayer.setDisplayed(quest);
            player.sendMessage(Component.translatable("qxl.quest.command.tracked", quest.getQuest().displayName().get()));
            return;
        }
        ActiveQuest active = qPlayer.getDisplayed();
        if (active == null) {
            if (args.length < 2) {
                player.sendMessage(Component.translatable("qxl.quest.command.noneTracked"));
                return;
            }
            ActiveQuest quest = qPlayer.getActive(args[1]);
            if (quest == null) {
                player.sendMessage(Component.translatable("qxl.quest.command.notActive"));
                return;
            }
            MessageUtil.sendMessage(player, "&8&m               &r &2" +  quest.getQuest().displayName().getAsString() + " &8&m               &r");
            MessageUtil.sendMessage(player, "&7&a" + quest.getCurrentStage().getDescription());
            for (QObjective objective : quest.getCurrentStage().getGoals()) {
                if (objective.isPersistent() && objective.isOptional()) {
                    continue;
                }
                MessageUtil.sendMessage(player, "&8- &a" + objective.getDisplayText(player));
            }
            return;
        }
        MessageUtil.sendMessage(player, "&8&m               &r &2" + active.getQuest().displayName().getAsString() + " &8&m               &r");
        MessageUtil.sendMessage(player, "&7&a" + active.getCurrentStage().getDescription());
        for (QObjective objective : active.getCurrentStage().getGoals()) {
            if (objective.isPersistent() && objective.isOptional()) {
                continue;
            }
            MessageUtil.sendMessage(player, "&8- &a" + objective.getDisplayText(player));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, String[] args) {
        if (args.length == 2) {
            List<String> names = plugin.getQuestManager().getQuestNames();
            names.removeIf(name -> !name.toLowerCase().startsWith(args[1].toLowerCase()));
            return names;
        }
        return super.onTabComplete(sender, args);
    }
}