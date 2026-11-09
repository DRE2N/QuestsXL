package de.erethon.questsxl.command;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.bedrock.command.ECommand;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.animation.AnimationManager;
import de.erethon.questsxl.animation.QCutscene;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** In-game keyframe editor. Each staff member has an independent draft. */
public class CutsceneCommand extends ECommand {

    private final AnimationManager manager = QuestsXL.get().getAnimationManager();
    private final Map<UUID, QCutscene> drafts = new HashMap<>();

    public CutsceneCommand() {
        setCommand("cutscene");
        setAliases("c");
        setMinArgs(0);
        setMaxArgs(Integer.MAX_VALUE);
        setPlayerCommand(true);
        setHelp("/q cutscene create|edit|add|remove|overlay|subtitle|removeSubtitle|list|save|play|stop|listScenes");
        setPermission("qxl.admin.cutscene");
    }

    @Override
    public void onExecute(String[] args, CommandSender sender) {
        Player player = (Player) sender;
        if (args.length < 2) {
            message(player, "&7/q cutscene create <id>, edit <id>, add <tick>, remove <index>, overlay on|off, subtitle <tick> <duration> <text>, removeSubtitle <index>, list [id], save, play <id>, stop, listScenes");
            return;
        }
        String sub = args[1].toLowerCase(java.util.Locale.ROOT);
        QCutscene draft = drafts.get(player.getUniqueId());
        switch (sub) {
            case "create", "c" -> {
                if (args.length < 3 || !args[2].matches("[A-Za-z0-9_-]+")) {
                    error(player, "Use /q cutscene create <id> (letters, numbers, _ or -).");
                } else if (manager.getCutscene(args[2]) != null) {
                    error(player, "A cutscene with that ID already exists. Use edit.");
                } else {
                    drafts.put(player.getUniqueId(), new QCutscene(args[2]));
                    message(player, "&aDraft created. Add the first keyframe with /q cutscene add 0.");
                }
            }
            case "edit" -> {
                QCutscene existing = args.length < 3 ? null : manager.getCutscene(args[2]);
                if (existing == null) {
                    error(player, "Cutscene not found.");
                } else {
                    QCutscene copy = new QCutscene(existing.getId());
                    existing.getKeyframes().forEach(frame -> copy.addKeyframe(frame.tick(), frame.location()));
                    copy.setCameraOverlay(existing.hasCameraOverlay());
                    existing.getSubtitles().forEach(cue -> copy.addSubtitle(cue.tick(), cue.duration(), cue.text()));
                    drafts.put(player.getUniqueId(), copy);
                    message(player, "&aEditing " + copy.getId() + ". Changes are saved with /q cutscene save.");
                }
            }
            case "add", "a" -> {
                if (draft == null) {
                    error(player, "Create or edit a cutscene first.");
                    return;
                }
                Integer tick = args.length < 3 ? null : parseInt(args[2]);
                if (tick == null) {
                    error(player, "Use /q cutscene add <tick>. The first tick must be 0.");
                    return;
                }
                try {
                    draft.addKeyframe(tick, player.getLocation());
                    message(player, "&aKeyframe " + (draft.getKeyframes().size() - 1) + " added at tick " + tick + ".");
                } catch (IllegalArgumentException failure) {
                    error(player, failure.getMessage());
                }
            }
            case "remove", "r" -> {
                if (draft == null) {
                    error(player, "Create or edit a cutscene first.");
                    return;
                }
                Integer index = args.length < 3 ? null : parseInt(args[2]);
                if (index == null || index < 0 || index >= draft.getKeyframes().size()) {
                    error(player, "Use /q cutscene remove <index> with an index from the list.");
                } else {
                    try {
                        draft.removeKeyframe(index);
                        message(player, "&aKeyframe removed.");
                    } catch (IllegalStateException failure) {
                        error(player, failure.getMessage());
                    }
                }
            }
            case "overlay" -> {
                if (draft == null || args.length < 3
                        || (!args[2].equalsIgnoreCase("on") && !args[2].equalsIgnoreCase("off"))) {
                    error(player, "Use /q cutscene overlay on|off while editing a cutscene.");
                } else {
                    draft.setCameraOverlay(args[2].equalsIgnoreCase("on"));
                    message(player, draft.hasCameraOverlay() ? "&aCinematic overlay enabled." : "&7Cinematic overlay disabled.");
                }
            }
            case "subtitle" -> {
                if (draft == null || args.length < 5) {
                    error(player, "Use /q cutscene subtitle <tick> <duration> <text>.");
                    return;
                }
                Integer tick = parseInt(args[2]);
                Integer duration = parseInt(args[3]);
                if (tick == null || duration == null) {
                    error(player, "Tick and duration must be numbers.");
                    return;
                }
                String text = String.join(" ", java.util.Arrays.copyOfRange(args, 4, args.length));
                try {
                    draft.addSubtitle(tick, duration, text);
                    message(player, "&aSubtitle added at tick " + tick + " for " + duration + " ticks.");
                } catch (IllegalArgumentException failure) {
                    error(player, failure.getMessage());
                }
            }
            case "removesubtitle" -> {
                Integer index = args.length < 3 ? null : parseInt(args[2]);
                if (draft == null || index == null || index < 0 || index >= draft.getSubtitles().size()) {
                    error(player, "Use /q cutscene removeSubtitle <index> with an index from the list.");
                } else {
                    draft.removeSubtitle(index);
                    message(player, "&aSubtitle removed.");
                }
            }
            case "list", "ls" -> {
                QCutscene scene = args.length < 3 ? draft : manager.getCutscene(args[2]);
                if (scene == null) {
                    error(player, "Cutscene not found.");
                    return;
                }
                message(player, "&7" + scene.getId() + " (" + scene.getKeyframes().size()
                        + " keyframes, " + scene.duration() + " ticks, overlay "
                        + (scene.hasCameraOverlay() ? "on" : "off") + "):");
                int index = 0;
                for (QCutscene.Keyframe frame : scene.getKeyframes()) {
                    Location location = frame.location();
                    message(player, "&7" + index++ + ": &e" + frame.tick() + "t &7at &f"
                            + location.getWorld().getName() + " "
                            + location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ());
                }
                index = 0;
                for (QCutscene.Subtitle cue : scene.getSubtitles()) {
                    message(player, "&7Subtitle " + index++ + ": &e" + cue.tick() + "t &7for &e"
                            + cue.duration() + "t &f" + cue.text());
                }
            }
            case "save", "s" -> {
                if (draft == null || draft.getKeyframes().size() < 2) {
                    error(player, "A cutscene needs at least two keyframes before saving.");
                    return;
                }
                manager.putCutscene(draft);
                drafts.remove(player.getUniqueId());
                message(player, "&aSaved " + draft.getId() + " (" + draft.duration() + " ticks).");
            }
            case "play", "p" -> {
                QCutscene scene = args.length < 3 ? draft : manager.getCutscene(args[2]);
                if (scene == null || !scene.play(player, null)) {
                    error(player, "Cutscene not found or it needs at least two keyframes.");
                } else {
                    message(player, "&7Playing " + scene.getId() + ". Use /q cutscene stop to exit.");
                }
            }
            case "stop" -> {
                manager.stop(player);
                message(player, "&7Cutscene stopped.");
            }
            case "listscenes" -> {
                if (manager.getCutscenes().isEmpty()) {
                    message(player, "&7No cutscenes are saved.");
                } else {
                    manager.getCutscenes().forEach(scene -> message(player, "&7" + scene.getId()
                            + " &8- &f" + scene.getKeyframes().size() + " keyframes, " + scene.duration() + " ticks"));
                }
            }
            default -> error(player, "Unknown cutscene command. Use /q cutscene for help.");
        }
    }

    private static Integer parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException failure) {
            return null;
        }
    }

    private static void message(Player player, String text) {
        MessageUtil.sendMessage(player, text);
    }

    private static void error(Player player, String text) {
        MessageUtil.sendMessage(player, QuestsXL.ERROR + text);
    }
}
