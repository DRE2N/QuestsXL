package de.erethon.questsxl.command;

import de.erethon.bedrock.command.ECommand;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.gui.ChronicleDialog;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class ChronicleCommand extends ECommand {

    public ChronicleCommand() {
        setCommand("chronicle");
        setRegisterSeparately(true);
        setMinArgs(0);
        setMaxArgs(0);
        setPlayerCommand(true);
        setHelp("Open the chronicle: marks, rerolls and the weekly offers");
        setPermission("qxl.user.daily");
    }

    @Override
    public void onExecute(String[] args, CommandSender commandSender) {
        QPlayer qPlayer = QuestsXL.get().getDatabaseManager().getCurrentPlayer((Player) commandSender);
        if (qPlayer != null) ChronicleDialog.open(qPlayer);
    }
}
