package de.erethon.questsxl.command;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.bedrock.command.ECommand;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.EventState;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.location.NamedLocation;
import de.erethon.questsxl.location.NamedLocationEntry;
import de.erethon.questsxl.player.QPlayer;
import io.papermc.paper.entity.TeleportFlag;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;

public class EventCommand extends ECommand {

    QuestsXL plugin = QuestsXL.get();

    public EventCommand() {
        setCommand("event");
        setAliases("e");
        setMinArgs(0);
        setMaxArgs(5);
        setPlayerCommand(true);
        setHelp("Help.");
        setPermission("qxl.admin.event");
    }

    @Override
    public void onExecute(String[] args, CommandSender commandSender) {
        if (args.length < 2) {
            MessageUtil.sendMessage(commandSender, QuestsXL.ERROR + "Bitte gebe eine Event-ID an.");
            return;
        }
        QEvent event = plugin.getEventManager().getByID(args[1]);
        if (event == null) {
            MessageUtil.sendMessage(commandSender, QuestsXL.ERROR + "Dieses Event existiert nicht.");
            return;
        }
        if (args.length > 2 && (args[2].equalsIgnoreCase("location") || args[2].equalsIgnoreCase("loc"))) {
            handleLocation(args, (Player) commandSender, event);
            return;
        }
        if (args.length > 2 && args[2].equalsIgnoreCase("active")) {
            if (event.forceStart()) MessageUtil.sendMessage(commandSender, "&7Das Event &a" + event.getName() + " &7ist nun aktiv");
            return;
        }
        if (args.length > 2 && args[2].equalsIgnoreCase("complete")) {
            if (!event.stop(false)) return;
            MessageUtil.sendMessage(commandSender, "&7Das Event &a" + event.getName() + " &7wurde abgeschlossen.");
            return;
        }
        if (args.length > 2 && args[2].equalsIgnoreCase("fail")) {
            if (!event.stop(true)) return;
            MessageUtil.sendMessage(commandSender, "&7Das Event &a" + event.getName() + " &7ist gescheitert.");
            return;
        }
        if (args.length > 2 && args[2].equalsIgnoreCase("disable")) {
            event.setState(EventState.DISABLED);
            MessageUtil.sendMessage(commandSender, "&7Das Event &a" + event.getName() + " &7wurde deaktiviert.");
            return;
        }
        if (args.length > 2 && args[2].equalsIgnoreCase("inactive")) {
            event.setState(EventState.NOT_STARTED);
            MessageUtil.sendMessage(commandSender, "&7Das Event &a" + event.getName() + " &7ist nun inaktiv.");
            return;
        }
        if (args.length > 2 && (args[2].equalsIgnoreCase("teleport") || args[2].equalsIgnoreCase("tp"))) {
            Player player = (Player) commandSender;
            player.teleportAsync(event.getLocation(), PlayerTeleportEvent.TeleportCause.PLUGIN);
            MessageUtil.sendMessage(commandSender, "&7Du wurdest zum Event &a" + event.getName() + " &7teleportiert.");
            return;
        }
        if (args.length > 2 && args[2].equalsIgnoreCase("stage")) {
            if (args.length != 4) {
                commandSender.sendMessage(Component.text("Usage: /qxl event <id> stage <number>"));
                return;
            }
            try {
                boolean changed = event.setCurrentStage(Integer.parseInt(args[3]));
                commandSender.sendMessage(Component.text(changed ? "Entered stage " + args[3] + "."
                        : "Stage change rejected. Check the event and stage conditions."));
            } catch (IllegalArgumentException exception) {
                commandSender.sendMessage(Component.text(exception.getMessage()));
            }
            return;
        }
        if (args.length > 2 && args[2].equalsIgnoreCase("trace")) {
            String chain = plugin.getEventManager().chains().describe(event);
            if (!chain.isEmpty()) commandSender.sendMessage(Component.text(chain));
            showTrace(commandSender, event.inspectRun());
            return;
        }
        if (args.length > 2 && args[2].equalsIgnoreCase("info")) {
            try {
                MessageUtil.sendMessage(commandSender, "&8&m               &r &a" + event.getName() + " &8&m               &r");
                MessageUtil.sendMessage(commandSender, "&7Location&8: &a" + event.getLocation().getX() + " &8/&a " + event.getLocation().getY() + " &8/&a " + event.getLocation().getZ());
                MessageUtil.sendMessage(commandSender, "&7Range&8: &a" + event.getRange());
                MessageUtil.sendMessage(commandSender, "&7State&8: &a" + event.getState());
                int cooldown = event.getRemainingCooldownSeconds();
                if (cooldown > 0) {
                    MessageUtil.sendMessage(commandSender, "&7Cooldown&8: &a" + cooldown + " seconds");
                } else {
                    MessageUtil.sendMessage(commandSender, "&7Cooldown&8: &aNone");
                }
                if (event.getCurrentStage() == null) {
                    MessageUtil.sendMessage(commandSender, "&7Stage&8: &aNone");
                } else {
                    MessageUtil.sendMessage(commandSender, "&7Stage&8: &a" + event.getCurrentStage().getId());
                }
                Component players = getPlayerHoverParticipation(event);
                MessageUtil.sendMessage(commandSender, players);
                if (event.getTopPlayer() == null) {
                    MessageUtil.sendMessage(commandSender, "&7Top Player&8: &aNone");
                } else {
                    MessageUtil.sendMessage(commandSender, "&7Top Player&8: &a" + event.getTopPlayer().getName());
                }
            }
            catch (Exception e) {
                MessageUtil.sendMessage(commandSender, QuestsXL.ERROR + "Ein Fehler ist aufgetreten: " + e.getMessage());
            }
            return;
        }
        MessageUtil.sendMessage(commandSender, QuestsXL.ERROR + "Bitte gebe eine gültige Aktion an: active, complete, disable, inactive, info");
    }

    private void showTrace(CommandSender sender, de.erethon.questsxl.livingworld.EventRunTrace.Snapshot run) {
        sender.sendMessage(Component.text(run.eventId() + " · " + run.state() + " · " + run.queuedActions() + " queued tasks"));
        if (run.defense() != null) {
            var defense = run.defense();
            sender.sendMessage(Component.text("Seed " + defense.plan().seed() + " · Waves " + defense.wavesSpawned()
                    + "/" + defense.plan().waves().size() + " · Kills " + defense.attackersDefeated()
                    + "/" + defense.plan().killGoal() + " · Losses " + defense.defendersLost()
                    + "/" + defense.plan().lossLimit() + " · " + defense.secondsLeft() + "s left"));
        }
        run.objectives().forEach(objective -> sender.sendMessage(Component.text(
                objective.objective() + " " + objective.progress() + "/" + objective.goal())));
        run.entries().stream().skip(Math.max(0, run.entries().size() - 12)).forEach(entry ->
                sender.sendMessage(Component.text("[" + entry.kind() + "] " + entry.detail())));
    }

    private void handleLocation(String[] args, Player player, QEvent event) {
        if (args.length < 4) {
            sendLocationUsage(player);
            return;
        }
        String action = args[3].toLowerCase(Locale.ROOT);
        String prefix = "event." + event.getId() + ".";
        if (action.equals("list")) {
            List<NamedLocationEntry> locations = plugin.getNamedLocationRegistry().getEntries().stream()
                    .filter(location -> location.id().regionMatches(true, 0, prefix, 0, prefix.length()))
                    .toList();
            MessageUtil.sendMessage(player, "&7Locations für &a" + event.getId() + "&8:");
            for (NamedLocationEntry location : locations) {
                MessageUtil.sendMessage(player, "&8- &a" + location.id().substring(prefix.length())
                        + (location.isSet() ? "" : " &8(&eNicht gesetzt&8)"));
            }
            if (locations.isEmpty()) {
                MessageUtil.sendMessage(player, "&8- &7Keine");
            }
            return;
        }
        if (args.length < 5) {
            sendLocationUsage(player);
            return;
        }
        String id;
        try {
            id = NamedLocation.eventId(event.getId(), args[4]);
        } catch (IllegalArgumentException exception) {
            MessageUtil.sendMessage(player, QuestsXL.ERROR + exception.getMessage());
            return;
        }
        switch (action) {
            case "set" -> {
                Location captured = player.getLocation().clone();
                String description = plugin.getNamedLocationRegistry().get(id)
                        .map(NamedLocation::description)
                        .orElse("Event location for " + event.getId());
                NamedLocation location = NamedLocation.fromBukkit(id, captured, description, player.getName());
                try {
                    plugin.getNamedLocationRegistry().save(location);
                    MessageUtil.sendMessage(player, "&7Event-Location &a" + args[4] + " &7wurde gespeichert.");
                } catch (RuntimeException exception) {
                    MessageUtil.sendMessage(player, QuestsXL.ERROR + "Location konnte nicht gespeichert werden: " + rootMessage(exception));
                }
            }
            case "tp", "teleport" -> plugin.getNamedLocationRegistry().get(id).ifPresentOrElse(location ->
                            player.teleportAsync(location.toBukkitLocation(), PlayerTeleportEvent.TeleportCause.PLUGIN),
                    () -> MessageUtil.sendMessage(player, QuestsXL.ERROR
                            + (plugin.getNamedLocationRegistry().isReferenced(id)
                            ? "Event-Location ist noch nicht gesetzt: " : "Unbekannte Event-Location: ") + args[4]));
            case "delete", "remove" -> {
                try {
                    if (plugin.getNamedLocationRegistry().delete(id)) {
                        MessageUtil.sendMessage(player, "&7Event-Location &a" + args[4] + " &7wurde gelöscht.");
                    } else {
                        MessageUtil.sendMessage(player, QuestsXL.ERROR + "Unbekannte Event-Location: " + args[4]);
                    }
                } catch (RuntimeException exception) {
                    MessageUtil.sendMessage(player, QuestsXL.ERROR + "Location konnte nicht gelöscht werden: " + rootMessage(exception));
                }
            }
            case "info" -> plugin.getNamedLocationRegistry().get(id).ifPresentOrElse(location -> {
                MessageUtil.sendMessage(player, "&7ID&8: &a" + location.id());
                MessageUtil.sendMessage(player, "&7Welt&8: &a" + location.world());
                MessageUtil.sendMessage(player, "&7Position&8: &a" + location.x() + " &8/&a " + location.y() + " &8/&a " + location.z());
            }, () -> MessageUtil.sendMessage(player, plugin.getNamedLocationRegistry().isReferenced(id)
                    ? "&7ID&8: &a" + id + "\n&7Status&8: &eNoch nicht gesetzt"
                    : QuestsXL.ERROR + "Unbekannte Event-Location: " + args[4]));
            default -> sendLocationUsage(player);
        }
    }

    private static void sendLocationUsage(Player player) {
        MessageUtil.sendMessage(player, QuestsXL.ERROR + "Verwendung: /q event <id> location <set|tp|info|list|delete> [name]");
    }

    private static String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private static @NotNull Component getPlayerHoverParticipation(QEvent event) {
        Component players = Component.text("Players in Range", NamedTextColor.GRAY).append(Component.text(":", NamedTextColor.DARK_GRAY));
        Component playerHover = Component.empty();
        for (QPlayer player : event.getPlayersInRange()) {
            int participation =  event.getEventParticipation(player);
            playerHover = playerHover.append(Component.text(player.getName(), NamedTextColor.GREEN))
                    .append(Component.text(": ", NamedTextColor.DARK_GRAY)
                    .append(Component.text(participation, NamedTextColor.GREEN)));
        }
        players = players.append(Component.text(" " + event.getPlayersInRange().size(), NamedTextColor.GREEN).hoverEvent(playerHover));
        return players;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, String[] args) {
        if (args.length == 2) {
            List<String> ids = plugin.getEventManager().getEventIDs();
            ids.removeIf(id -> !id.startsWith(args[1]));
            return ids;
        }
        if (args.length == 3) {
            List<String> completes = new java.util.ArrayList<>(List.of("active", "complete", "fail", "disable", "inactive", "info", "stage", "trace", "teleport", "location"));
            completes.removeIf(id -> !id.startsWith(args[2]));
            return completes;
        }
        if (args.length == 4 && (args[2].equalsIgnoreCase("location") || args[2].equalsIgnoreCase("loc"))) {
            List<String> completes = new java.util.ArrayList<>(List.of("set", "tp", "info", "list", "delete"));
            completes.removeIf(id -> !id.startsWith(args[3]));
            return completes;
        }
        if (args.length == 5 && (args[2].equalsIgnoreCase("location") || args[2].equalsIgnoreCase("loc"))) {
            String prefix = "event." + args[1] + ".";
            boolean resolvedOnly = args[3].equalsIgnoreCase("delete") || args[3].equalsIgnoreCase("remove");
            List<String> locationIds = resolvedOnly
                    ? plugin.getNamedLocationRegistry().getLocations().stream().map(NamedLocation::id).toList()
                    : plugin.getNamedLocationRegistry().getKnownIds();
            List<String> names = new java.util.ArrayList<>(locationIds.stream()
                    .filter(id -> id.regionMatches(true, 0, prefix, 0, prefix.length()))
                    .map(id -> id.substring(prefix.length()))
                    .toList());
            if (args[3].equalsIgnoreCase("set")
                    && names.stream().noneMatch("center"::equalsIgnoreCase)) {
                names.add(0, "center");
            }
            names.removeIf(id -> !id.toLowerCase(Locale.ROOT).startsWith(args[4].toLowerCase(Locale.ROOT)));
            return names;
        }
        return super.onTabComplete(sender, args);
    }
}
