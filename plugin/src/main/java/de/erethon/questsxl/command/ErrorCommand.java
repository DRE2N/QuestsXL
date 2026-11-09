package de.erethon.questsxl.command;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.bedrock.command.ECommand;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.error.FriendlyError;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ErrorCommand extends ECommand {

    public ErrorCommand() {
        setCommand("error");
        setAliases("errors");
        setMinArgs(0);
        setMaxArgs(1);
        setPlayerCommand(true);
        setConsoleCommand(true);
        setHelp("/q error [stacktrace]");
        setPermission("qxl.admin.info");
    }

    @Override
    public void onExecute(String[] args, CommandSender sender) {
        boolean includeStacktraces = args.length > 1 && args[1].equalsIgnoreCase("stacktrace");
        if (args.length > 1 && !includeStacktraces) {
            MessageUtil.sendMessage(sender, QuestsXL.ERROR + "Usage: /q error [stacktrace]");
            return;
        }

        List<FriendlyError> errors = List.copyOf(QuestsXL.get().getErrors());
        if (errors.isEmpty()) {
            MessageUtil.sendMessage(sender, "&aNo QXL errors are currently recorded.");
            return;
        }

        MessageUtil.sendMessage(sender, "&4QXL errors &8(&c" + errors.size() + "&8):");
        boolean previousStacktraceSetting = QuestsXL.get().isShowStacktraces();
        QuestsXL.get().setShowStacktraces(includeStacktraces);
        try {
            for (FriendlyError error : errors) {
                MessageUtil.sendMessage(sender, error.getMessage());
            }
        } finally {
            QuestsXL.get().setShowStacktraces(previousStacktraceSetting);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, String[] args) {
        if (args.length == 2) {
            String input = args[1].toLowerCase(Locale.ROOT);
            List<String> suggestions = new ArrayList<>(List.of("stacktrace"));
            suggestions.removeIf(suggestion -> !suggestion.startsWith(input));
            return suggestions;
        }
        return super.onTabComplete(sender, args);
    }
}
