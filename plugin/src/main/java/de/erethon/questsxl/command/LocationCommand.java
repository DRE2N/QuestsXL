package de.erethon.questsxl.command;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.bedrock.command.ECommand;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.location.NamedLocation;
import de.erethon.questsxl.location.NamedLocationEntry;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class LocationCommand extends ECommand {

    private final QuestsXL plugin = QuestsXL.get();

    public LocationCommand() {
        setCommand("location");
        setAliases("loc");
        setMinArgs(0);
        setMaxArgs(6);
        setPlayerCommand(true);
        setHelp("/q location <set|tp|info|list|delete> [id] | move <group> <x> <y> <z>");
        setPermission("qxl.admin.location");
    }

    @Override
    public void onExecute(String[] args, CommandSender sender) {
        if (args.length < 2) {
            sendUsage(sender);
            return;
        }
        Player player = (Player) sender;
        String action = args[1].toLowerCase(Locale.ROOT);
        if (action.equals("list")) {
            String prefix = args.length > 2 ? args[2] : "";
            showList(player, prefix);
            return;
        }
        if (args.length < 3) {
            sendUsage(sender);
            return;
        }
        String id;
        try {
            id = NamedLocation.requireValidId(args[2]);
        } catch (IllegalArgumentException exception) {
            MessageUtil.sendMessage(sender, QuestsXL.ERROR + exception.getMessage());
            return;
        }
        switch (action) {
            case "set" -> save(player, id);
            case "tp", "teleport" -> teleport(player, id);
            case "info" -> showInfo(player, id);
            case "delete", "remove" -> delete(player, id);
            case "move" -> move(player, id, args);
            default -> sendUsage(sender);
        }
    }

    private void save(Player player, String id) {
        Location location = player.getLocation().clone();
        String description = plugin.getNamedLocationRegistry().get(id)
                .map(NamedLocation::description)
                .orElse("");
        NamedLocation named = NamedLocation.fromBukkit(id, location, description, player.getName());
        try {
            NamedLocation saved = plugin.getNamedLocationRegistry().save(named);
            MessageUtil.sendMessage(player, "&7Location &a" + saved.id() + " &7wurde gespeichert.");
        } catch (RuntimeException exception) {
            MessageUtil.sendMessage(player, QuestsXL.ERROR + "Location konnte nicht gespeichert werden: " + rootMessage(exception));
        }
    }

    private void teleport(Player player, String id) {
        plugin.getNamedLocationRegistry().get(id).ifPresentOrElse(named ->
                        player.teleportAsync(named.toBukkitLocation(), PlayerTeleportEvent.TeleportCause.PLUGIN)
                                .thenAccept(success -> Bukkit.getScheduler().runTask(plugin, () -> {
                                    if (success) {
                                        MessageUtil.sendMessage(player, "&7Teleportiert zu &a" + named.id() + "&7.");
                                    }
                                })),
                () -> MessageUtil.sendMessage(player, QuestsXL.ERROR + unavailableMessage(id)));
    }

    private void showInfo(Player player, String id) {
        plugin.getNamedLocationRegistry().get(id).ifPresentOrElse(named -> {
            MessageUtil.sendMessage(player, "&8&m               &r &a" + named.id() + " &8&m               &r");
            MessageUtil.sendMessage(player, "&7Welt&8: &a" + named.world());
            MessageUtil.sendMessage(player, "&7Position&8: &a" + format(named.x()) + " &8/&a " + format(named.y()) + " &8/&a " + format(named.z()));
            MessageUtil.sendMessage(player, "&7Rotation&8: &a" + format(named.yaw()) + " &8/&a " + format(named.pitch()));
            if (!named.description().isBlank()) {
                MessageUtil.sendMessage(player, "&7Beschreibung&8: &a" + named.description());
            }
        }, () -> MessageUtil.sendMessage(player, QuestsXL.ERROR + unavailableMessage(id)));
    }

    private void showList(Player player, String prefix) {
        List<NamedLocationEntry> matches = plugin.getNamedLocationRegistry().getEntries().stream()
                .filter(entry -> entry.id().toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT)))
                .limit(50)
                .toList();
        MessageUtil.sendMessage(player, "&7Named Locations &8(" + matches.size() + (matches.size() == 50 ? "+" : "") + ")&8:");
        for (NamedLocationEntry entry : matches) {
            String state = entry.resolved().map(location -> location.world()).orElse("&eNicht gesetzt");
            MessageUtil.sendMessage(player, "&8- &a" + entry.id() + " &8(&7" + state + "&8)");
        }
    }

    private void delete(Player player, String id) {
        try {
            if (plugin.getNamedLocationRegistry().delete(id)) {
                MessageUtil.sendMessage(player, "&7Location &a" + id + " &7wurde gelöscht.");
            } else {
                MessageUtil.sendMessage(player, QuestsXL.ERROR + "Unbekannte Location: " + id);
            }
        } catch (RuntimeException exception) {
            MessageUtil.sendMessage(player, QuestsXL.ERROR + "Location konnte nicht gelöscht werden: " + rootMessage(exception));
        }
    }

    private void move(Player player, String group, String[] args) {
        double[] offset = new double[3];
        try {
            for (int i = 0; i < 3; i++) offset[i] = Double.parseDouble(args[3 + i]);
            int moved = plugin.getNamedLocationRegistry().move(group, offset[0], offset[1], offset[2], player.getName());
            if (moved == 0) {
                MessageUtil.sendMessage(player, QuestsXL.ERROR + "Keine Locations in der Gruppe: " + group);
            } else {
                MessageUtil.sendMessage(player, "&a" + moved + " &7Locations aus &a" + group + " &7wurden verschoben.");
            }
        } catch (ArrayIndexOutOfBoundsException | NumberFormatException exception) {
            sendUsage(player);
        } catch (RuntimeException exception) {
            MessageUtil.sendMessage(player, QuestsXL.ERROR + "Locations konnten nicht verschoben werden: " + rootMessage(exception));
        }
    }

    private void sendUsage(CommandSender sender) {
        MessageUtil.sendMessage(sender, QuestsXL.ERROR + "Verwendung: /q location <set|tp|info|list|delete> [id] | move <group> <x> <y> <z>");
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, String[] args) {
        if (args.length == 2) {
            return filter(List.of("set", "tp", "info", "list", "delete", "move"), args[1]);
        }
        if (args.length == 3) {
            if (args[1].equalsIgnoreCase("move")) {
                return filter(plugin.getNamedLocationRegistry().getLocations().stream().map(NamedLocation::id)
                        .filter(id -> id.contains(".")).map(id -> id.substring(0, id.lastIndexOf('.'))).distinct().toList(), args[2]);
            }
            List<String> ids = args[1].equalsIgnoreCase("delete") || args[1].equalsIgnoreCase("remove")
                    ? plugin.getNamedLocationRegistry().getLocations().stream().map(NamedLocation::id).toList()
                    : plugin.getNamedLocationRegistry().getKnownIds();
            return filter(ids, args[2]);
        }
        return super.onTabComplete(sender, args);
    }

    private String unavailableMessage(String id) {
        return plugin.getNamedLocationRegistry().isReferenced(id)
                ? "Location ist referenziert, aber noch nicht gesetzt: " + id
                : "Unbekannte Location: " + id;
    }

    private static List<String> filter(List<String> values, String prefix) {
        String normalized = prefix.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>(values);
        result.removeIf(value -> !value.toLowerCase(Locale.ROOT).startsWith(normalized));
        return result;
    }
}
