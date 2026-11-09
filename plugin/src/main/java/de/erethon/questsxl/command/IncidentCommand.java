package de.erethon.questsxl.command;

import de.erethon.bedrock.command.ECommand;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.incident.IncidentManager;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;

import java.util.concurrent.ThreadLocalRandom;

public final class IncidentCommand extends ECommand {

    public IncidentCommand() {
        setCommand("incident");
        setMinArgs(1);
        setMaxArgs(5);
        setPermission("qxl.admin.event");
        setHelp("/qxl incident [list | preview <recipe> [seed] [center] | start <recipe> [seed] [center]]");
    }

    @Override
    public void onExecute(String[] args, CommandSender sender) {
        IncidentManager incidents = QuestsXL.get().getEventManager().getIncidentManager();
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
            var recipes = incidents.recipes();
            sender.sendMessage(Component.text(recipes.isEmpty() ? "No incident recipes are loaded." :
                    "Incident recipes: " + String.join(", ", recipes.stream().map(IncidentManager.RecipeSummary::id).toList())));
            incidents.diagnostics().forEach(message -> sender.sendMessage(Component.text(message)));
            return;
        }
        if (args.length < 3 || (!args[1].equalsIgnoreCase("preview") && !args[1].equalsIgnoreCase("start"))) {
            sender.sendMessage(Component.text("Usage: /qxl incident <preview|start> <recipe> [seed] [center]"));
            return;
        }

        try {
            long seed = args.length >= 4 ? Long.parseLong(args[3]) : ThreadLocalRandom.current().nextLong();
            String center = args.length >= 5 ? args[4] : null;
            if (args[1].equalsIgnoreCase("start")) {
                String runId = incidents.start(args[2], seed, center);
                sender.sendMessage(Component.text(runId == null
                        ? "No eligible site or the event could not start. Seed " + seed + "."
                        : "Started " + runId + " with seed " + seed + "."));
                return;
            }
            IncidentManager.Preview preview = incidents.preview(args[2], seed, center);
            sender.sendMessage(Component.text(preview.recipe() + " with seed " + preview.seed()));
            if (preview.bindings().isEmpty()) {
                sender.sendMessage(Component.text("No compatible layout was found."));
                preview.rejected().stream().limit(5).forEach(rejection ->
                        sender.sendMessage(Component.text(rejection.site() + " — " + rejection.reason())));
            } else {
                preview.bindings().forEach((slot, site) ->
                        sender.sendMessage(Component.text(slot + " — " + site.id() + " in " + site.world())));
            }
        } catch (IllegalArgumentException | IllegalStateException exception) {
            sender.sendMessage(Component.text(exception.getMessage()));
        }
    }
}
