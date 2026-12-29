package de.erethon.questsxl.command;

import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.Region;
import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.bedrock.command.ECommand;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.scenery.PlacedScenery;
import de.erethon.questsxl.scenery.Scenery;
import de.erethon.questsxl.scenery.SceneryLibrary;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.util.BlockVector;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Lets builders turn what they have built into scenery for events and contracts. */
public class SceneryCommand extends ECommand {

    private static final List<String> ACTIONS = List.of("save", "show", "list", "tp", "delete");
    private static final int SHOWN_SECONDS = 30;

    private final QuestsXL plugin = QuestsXL.get();

    public SceneryCommand() {
        setCommand("scenery");
        setMinArgs(0);
        setMaxArgs(3);
        setPlayerCommand(true);
        setHelp("/q scenery <save|show|list|tp|delete> [name]");
        setPermission("qxl.admin.scenery");
    }

    @Override
    public void onExecute(String[] args, CommandSender sender) {
        Player player = (Player) sender;
        SceneryLibrary library = plugin.getSceneryLibrary();
        String action = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        if (action.equals("list")) {
            MessageUtil.sendMessage(player, "&7Built by the team: &a" + names(library, true));
            MessageUtil.sendMessage(player, "&7Part of the plugin: &f" + names(library, false));
            MessageUtil.sendMessage(player, "&7Models: &b" + names(library.all().stream().filter(Scenery::isModel).map(Scenery::id)));
            return;
        }
        if (args.length < 3 || !ACTIONS.contains(action)) {
            explain(player);
            return;
        }
        String id = args[2].toLowerCase(Locale.ROOT);
        try {
            switch (action) {
                case "save" -> save(player, library, id);
                case "show" -> show(player, library.get(id));
                case "tp" -> {
                    Location place = requireBuilt(library, id);
                    if (place == null || !place.isWorldLoaded()) throw new IllegalArgumentException("The world it was built in is not loaded.");
                    player.teleportAsync(place);
                }
                case "delete" -> {
                    requireBuilt(library, id);
                    library.delete(id);
                    MessageUtil.sendMessage(player, "&7Scenery &a" + id + " &7deleted. The original blocks are still there.");
                }
            }
        } catch (IllegalArgumentException exception) {
            MessageUtil.sendMessage(player, QuestsXL.ERROR + exception.getMessage());
        } catch (IOException exception) {
            MessageUtil.sendMessage(player, QuestsXL.ERROR + "Could not save: " + exception.getMessage());
        }
    }

    private static Location requireBuilt(SceneryLibrary library, String id) {
        if (!library.isBuilt(id)) throw new IllegalArgumentException("The team has not built any scenery called '" + id + "'.");
        return library.builtAt(id);
    }

    private void save(Player player, SceneryLibrary library, String id) throws IOException {
        if (!id.matches(SceneryLibrary.ID_PATTERN)) throw new IllegalArgumentException("Names may only contain small letters, digits and underscores.");
        boolean replaced = library.all().stream().anyMatch(scenery -> scenery.id().equals(id) && !scenery.isModel());
        Scenery saved;
        try {
            Region selection = WorldEdit.getInstance().getSessionManager().get(BukkitAdapter.adapt(player)).getSelection(BukkitAdapter.adapt(player.getWorld()));
            saved = library.save(id, player.getWorld(), corner(selection.getMinimumPoint()), corner(selection.getMaximumPoint()));
        } catch (IncompleteRegionException exception) {
            throw new IllegalArgumentException("Select what you have built with WorldEdit first.");
        }
        MessageUtil.sendMessage(player, "&7Scenery &a" + id + " &7" + (replaced ? "replaced" : "saved") + " with " + saved.parts().size() + " blocks. Look at it with &f/q scenery show " + id);
    }

    private static BlockVector corner(BlockVector3 point) {
        return new BlockVector(point.x(), point.y(), point.z());
    }

    private void show(Player player, Scenery scenery) {
        Location place = player.getLocation();
        place.setPitch(0);
        place.add(place.getDirection().multiply(scenery.width() / 2 + 3));
        PlacedScenery.preview(place, scenery, SHOWN_SECONDS * 20);
        MessageUtil.sendMessage(player, "&7Shown for " + SHOWN_SECONDS + " seconds. It is turned differently at every place.");
    }

    private void explain(Player player) {
        Stream.of("&6Scenery for quests, events and incidents",
                "&f1. &7Build it anywhere, at most " + SceneryLibrary.MAXIMUM_SIZE + " blocks wide and high.",
                "&f2. &7Select it with the WorldEdit wand (&f//wand&7), without the ground below.",
                "&f3. &f/q scenery save <name> &7takes a copy. Save it again after changes.",
                "&f4. &f/q scenery show <name> &7shows it as players will see it.",
                "&f5. &7Pick the name in Hermes, in a step such as “Show scenery” or “Use shown scenery”.",
                "&7Models work as well, without building anything. &f/prop place <name> &7puts any of it into the world for good.",
                "&7Also: &f/q scenery list&7, &f/q scenery tp <name>&7, &f/q scenery delete <name>").forEach(line -> MessageUtil.sendMessage(player, line));
    }

    private static String names(SceneryLibrary library, boolean built) {
        return names(library.all().stream().filter(scenery -> !scenery.isModel()).map(Scenery::id).filter(id -> library.isBuilt(id) == built));
    }

    private static String names(Stream<String> ids) {
        String names = ids.collect(Collectors.joining(", "));
        return names.isEmpty() ? "nothing yet" : names;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, String[] args) {
        SceneryLibrary library = plugin.getSceneryLibrary();
        if (args.length == 2) return ACTIONS.stream().filter(action -> action.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        if (args.length != 3) return List.of();
        boolean onlyBuilt = !args[1].equalsIgnoreCase("show");
        return library.all().stream().map(Scenery::id).filter(id -> (!onlyBuilt || library.isBuilt(id)) && id.startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
    }
}
