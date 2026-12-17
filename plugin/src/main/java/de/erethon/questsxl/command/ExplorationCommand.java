package de.erethon.questsxl.command;

import de.erethon.bedrock.command.ECommand;
import de.erethon.questsxl.gui.ExplorerDialog;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;


public class ExplorationCommand extends ECommand {

    public ExplorationCommand() {
        setCommand("exploration");
        setMinArgs(0);
        setMaxArgs(0);
        setPlayerCommand(true);
        setHelp("/exploration");
        setRegisterSeparately(true);
        setPermission("qxl.user.exploration");
    }

    @Override
    public void onExecute(String[] args, CommandSender commandSender) {
        Player player = (Player) commandSender;
        ExplorerDialog.open(player);
    }
}
