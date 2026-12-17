package de.erethon.questsxl.command;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.bedrock.command.ECommand;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.livingworld.respawn.RespawnPoint;
import de.erethon.questsxl.livingworld.respawn.RespawnPointUnlockMode;
import de.erethon.questsxl.livingworld.worldpoints.WorldPointsConfig;
import de.erethon.questsxl.livingworld.worldpoints.WorldPointsManager;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Places watchtowers and course gates where the admin stands. Names, times and titles are edited in Hermes. */
public class WorldPointCommand extends ECommand {

    private static final String USAGE = "/q worldpoint <list | tower set|delete|tp <id> | course create <id> <flight|ride> "
            + "| course gate|undo|open|close|delete|tp <id> | course time <id> <good seconds> <max seconds>>";

    private final QuestsXL plugin = QuestsXL.get();

    public WorldPointCommand() {
        setCommand("worldpoint");
        setAliases("wp");
        setMinArgs(0);
        setMaxArgs(6);
        setPlayerCommand(true);
        setHelp(USAGE);
        setPermission("qxl.admin.worldpoint");
    }

    @Override
    public void onExecute(String[] args, CommandSender sender) {
        Player player = (Player) sender;
        if (args.length == 2 && args[1].equalsIgnoreCase("list")) {
            list(player);
            return;
        }
        if (args.length < 4) {
            usage(player);
            return;
        }
        String kind = args[1].toLowerCase(Locale.ROOT);
        String action = args[2].toLowerCase(Locale.ROOT);
        String id = args[3].toLowerCase(Locale.ROOT);
        if (!id.matches(WorldPointsConfig.ID_PATTERN)) {
            error(player, "IDs may only contain lowercase letters, digits and underscores.");
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(plugin.getWorldPointsManager().getFile());
        } catch (IOException | InvalidConfigurationException ex) {
            error(player, "worldPoints.yml cannot be read: " + ex.getMessage());
            return;
        }
        String message = switch (kind) {
            case "tower" -> tower(player, yaml, action, id);
            case "course" -> course(player, yaml, action, id, args);
            default -> {
                usage(player);
                yield null;
            }
        };
        if (message == null) return;
        try {
            yaml.save(plugin.getWorldPointsManager().getFile());
        } catch (IOException ex) {
            error(player, "Could not save: " + ex.getMessage());
            return;
        }
        plugin.getWorldPointsManager().reload();
        MessageUtil.sendMessage(player, "&7" + message);
    }

    /** @return what was changed, or null if nothing has to be saved */
    private String tower(Player player, YamlConfiguration yaml, String action, String id) {
        String path = "watchtowers." + id;
        boolean exists = yaml.isConfigurationSection(path);
        if (!exists && !action.equals("set")) {
            error(player, "Unknown watchtower: " + id);
            return null;
        }
        switch (action) {
            case "set" -> {
                yaml.set(path + ".world", player.getWorld().getName());
                yaml.set(path + ".position", format(player.getLocation()));
                if (!exists) {
                    names(yaml, path, id);
                    String respawn = "tower_" + id;
                    yaml.set(path + ".respawnPoint", respawn);
                    if (plugin.getRespawnPointManager().getRespawnPoint(respawn) == null) {
                        RespawnPoint point = new RespawnPoint(respawn, player.getLocation());
                        String name = pretty(id);
                        point.setDisplayName(QTranslatable.fromString("en=" + name + "; de=" + name));
                        point.setUnlockMode(RespawnPointUnlockMode.ACTION);
                        plugin.getRespawnPointManager().addRespawnPoint(point);
                        plugin.getRespawnPointManager().save();
                    }
                }
                return exists ? "Watchtower &a" + id + " &7moved here. Its waypoint stays where it was."
                        : "Watchtower &a" + id + " &7created here, with waypoint &atower_" + id + "&7. Set its name in Hermes.";
            }
            case "delete" -> {
                yaml.set(path, null);
                return "Watchtower &a" + id + " &7deleted. Its waypoint is still there.";
            }
            case "tp" -> teleport(player, yaml.getString(path + ".world"), yaml.getString(path + ".position"));
            default -> usage(player);
        }
        return null;
    }

    private String course(Player player, YamlConfiguration yaml, String action, String id, String[] args) {
        String path = "courses." + id;
        boolean exists = yaml.isConfigurationSection(path);
        if (exists == action.equals("create")) {
            error(player, exists ? "This course already exists: " + id : "Unknown course: " + id);
            return null;
        }
        List<String> gates = new ArrayList<>(yaml.getStringList(path + ".gates"));
        switch (action) {
            case "create" -> {
                String type = args.length > 4 ? args[4].toUpperCase(Locale.ROOT) : "";
                if (!type.equals("FLIGHT") && !type.equals("RIDE")) {
                    error(player, "/q worldpoint course create <id> <flight|ride>");
                    return null;
                }
                names(yaml, path, id);
                yaml.set(path + ".enabled", false);
                yaml.set(path + ".type", type);
                yaml.set(path + ".world", player.getWorld().getName());
                yaml.set(path + ".radius", WorldPointsConfig.DEFAULT_GATE_RADIUS);
                yaml.set(path + ".goodSeconds", 60);
                yaml.set(path + ".maxSeconds", 180);
                yaml.set(path + ".gates", List.of(format(player.getLocation())));
                return "Course &a" + id + " &7created, the first ring is here. Add more with &a/q worldpoint course gate " + id
                        + "&7, then open it.";
            }
            case "gate" -> {
                if (!player.getWorld().getName().equals(yaml.getString(path + ".world"))) {
                    error(player, "This course is in another world.");
                    return null;
                }
                gates.add(format(player.getLocation()));
                yaml.set(path + ".gates", gates);
                return "Ring &a" + gates.size() + " &7of &a" + id + " &7is here.";
            }
            case "undo" -> {
                if (gates.isEmpty()) {
                    error(player, "This course has no rings.");
                    return null;
                }
                gates.removeLast();
                yaml.set(path + ".gates", gates);
                if (gates.size() < 2) yaml.set(path + ".enabled", false);
                return "Removed the last ring of &a" + id + "&7, &a" + gates.size() + " &7left.";
            }
            case "time" -> {
                try {
                    int good = Integer.parseInt(args[4]);
                    int max = Integer.parseInt(args[5]);
                    yaml.set(path + ".goodSeconds", good);
                    yaml.set(path + ".maxSeconds", max);
                } catch (NumberFormatException | ArrayIndexOutOfBoundsException ex) {
                    error(player, "/q worldpoint course time <id> <good seconds> <max seconds>");
                    return null;
                }
                return valid(player, yaml, path) ? "Times of &a" + id + " &7changed." : null;
            }
            case "open" -> {
                yaml.set(path + ".enabled", true);
                return valid(player, yaml, path) ? "Course &a" + id + " &7is open." : null;
            }
            case "close" -> {
                yaml.set(path + ".enabled", false);
                return "Course &a" + id + " &7is closed.";
            }
            case "delete" -> {
                yaml.set(path, null);
                return "Course &a" + id + " &7deleted.";
            }
            case "tp" -> teleport(player, yaml.getString(path + ".world"), gates.isEmpty() ? null : gates.getFirst());
            default -> usage(player);
        }
        return null;
    }

    private boolean valid(Player player, YamlConfiguration yaml, String path) {
        for (String problem : WorldPointsConfig.validate(yaml)) {
            if (problem.startsWith(path + ":")) {
                error(player, problem.substring(path.length() + 2));
                return false;
            }
        }
        return true;
    }

    private void list(Player player) {
        WorldPointsManager manager = plugin.getWorldPointsManager();
        MessageUtil.sendMessage(player, "&7Watchtowers&8:");
        manager.getConfig().watchtowers().values().forEach(tower -> MessageUtil.sendMessage(player,
                "&8- &a" + tower.id() + (tower.enabled() ? "" : " &8(&eclosed&8)")));
        MessageUtil.sendMessage(player, "&7Courses&8:");
        manager.getConfig().courses().values().forEach(course -> MessageUtil.sendMessage(player,
                "&8- &a" + course.id() + " &8(&7" + course.type().name().toLowerCase(Locale.ROOT) + ", " + course.gates().size()
                        + " rings" + (course.enabled() ? "" : ", &eclosed") + "&8)"));
    }

    private void teleport(Player player, String world, String position) {
        var vector = WorldPointsConfig.vector(position);
        var target = world == null ? null : org.bukkit.Bukkit.getWorld(world);
        if (vector == null || target == null) {
            error(player, "This place has no valid position.");
            return;
        }
        player.teleportAsync(vector.toLocation(target, player.getYaw(), player.getPitch()));
    }

    private static void names(YamlConfiguration yaml, String path, String id) {
        yaml.set(path + ".name.en", pretty(id));
        yaml.set(path + ".name.de", pretty(id));
    }

    private static String pretty(String id) {
        StringBuilder name = new StringBuilder();
        for (String word : id.split("_+")) {
            if (word.isEmpty()) continue;
            if (!name.isEmpty()) name.append(' ');
            name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return name.isEmpty() ? id : name.toString();
    }

    private static String format(Location location) {
        return String.format(Locale.ROOT, "%.1f, %.1f, %.1f", location.getX(), location.getY(), location.getZ());
    }

    private static void usage(Player player) {
        error(player, USAGE);
    }

    private static void error(Player player, String text) {
        MessageUtil.sendMessage(player, QuestsXL.ERROR + text);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, String[] args) {
        List<String> options = switch (args.length) {
            case 2 -> List.of("list", "tower", "course");
            case 3 -> args[1].equalsIgnoreCase("tower") ? List.of("set", "delete", "tp")
                    : args[1].equalsIgnoreCase("course")
                    ? List.of("create", "gate", "undo", "time", "open", "close", "delete", "tp") : List.of();
            case 4 -> {
                ConfigurationSection section = YamlConfiguration.loadConfiguration(plugin.getWorldPointsManager().getFile())
                        .getConfigurationSection(args[1].equalsIgnoreCase("tower") ? "watchtowers" : "courses");
                yield section == null ? List.of() : List.copyOf(section.getKeys(false));
            }
            case 5 -> args[2].equalsIgnoreCase("create") ? List.of("flight", "ride") : List.of();
            default -> List.of();
        };
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.startsWith(prefix)).toList();
    }
}
