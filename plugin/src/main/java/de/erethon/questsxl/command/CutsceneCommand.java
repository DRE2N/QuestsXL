package de.erethon.questsxl.command;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.bedrock.command.ECommand;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.animation.AnimationManager;
import de.erethon.questsxl.animation.CutsceneEditor;
import de.erethon.questsxl.animation.QCutscene;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

/** In-game keyframe editor. Each staff member has an independent draft. */
public class CutsceneCommand extends ECommand {

    private static final List<String> ACTIONS = List.of("create", "edit", "resume", "tick", "add", "remove", "overlay",
            "subtitle", "removeSubtitle", "list", "save", "play", "stop", "listScenes");

    private final AnimationManager manager = QuestsXL.get().getAnimationManager();
    private final CutsceneEditor editor = manager.getEditor();
    private final Map<UUID, QCutscene> drafts = new HashMap<>();

    public CutsceneCommand() {
        setCommand("cutscene");
        setAliases("c");
        setMinArgs(0);
        setMaxArgs(Integer.MAX_VALUE);
        setPlayerCommand(true);
        setHelp("/q cutscene " + String.join("|", ACTIONS));
        setPermission("qxl.admin.cutscene");
    }

    @Override
    public void onExecute(String[] args, CommandSender sender) {
        Player player = (Player) sender;
        if (args.length < 2) {
            message(player, "&7/q cutscene create <id>, edit <id>, resume, tick <tick>, add <tick>, remove <index>, overlay on|off, subtitle <tick> <duration> <text>, removeSubtitle <index>, list [id], save, play [id], stop, listScenes");
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        QCutscene draft = drafts.get(player.getUniqueId());
        switch (sub) {
            case "create", "c" -> {
                if (args.length < 3 || !args[2].matches("[A-Za-z0-9_-]+")) {
                    error(player, "Use /q cutscene create <id> (letters, numbers, _ or -).");
                } else if (manager.getCutscene(args[2]) != null) {
                    error(player, "A cutscene with that ID already exists. Use edit.");
                } else {
                    QCutscene created = new QCutscene(args[2]);
                    if (openEditor(player, created)) {
                        drafts.put(player.getUniqueId(), created);
                        message(player, "&aDraft created. Left-click to capture the first keyframe at tick 0.");
                    }
                }
            }
            case "edit" -> {
                QCutscene existing = args.length < 3 ? null : manager.getCutscene(args[2]);
                if (existing == null) {
                    error(player, "Cutscene not found.");
                } else {
                    QCutscene copy = new QCutscene(existing.getId());
                    existing.getKeyframes().forEach(frame -> copy.addKeyframe(frame.tick(), frame.location()));
                    copy.anchorLike(existing);
                    copy.setCameraOverlay(existing.hasCameraOverlay());
                    existing.getSubtitles().forEach(cue -> copy.addSubtitle(cue.tick(), cue.duration(), cue.text()));
                    if (openEditor(player, copy)) {
                        drafts.put(player.getUniqueId(), copy);
                        message(player, "&aEditing " + copy.getId() + ". Changes are saved with /q cutscene save.");
                    }
                }
            }
            case "resume" -> {
                if (draft == null) {
                    error(player, "Create or edit a cutscene first.");
                } else if (openEditor(player, draft)) {
                    message(player, "&aEditing " + draft.getId() + ".");
                }
            }
            case "tick" -> {
                Integer tick = args.length < 3 ? null : parseInt(args[2]);
                if (tick == null || !editor.selectTick(player, tick)) {
                    error(player, "Use /q cutscene tick <tick> while editing. Start at 0 and choose increasing ticks.");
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
                    draft.addKeyframe(tick, player.getEyeLocation());
                    editor.framesChanged(player, draft);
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
                        editor.framesChanged(player, draft);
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
                editor.close(player);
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
                if (editor.close(player)) {
                    message(player, "&7Editing stopped. Use /q cutscene resume to return to the draft.");
                } else {
                    message(player, "&7Cutscene stopped.");
                }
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

    @Override
    public List<String> onTabComplete(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player) || !senderHasPermissions(sender) || args.length < 2 || args.length > 4) {
            return List.of();
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        QCutscene draft = drafts.get(player.getUniqueId());
        List<String> candidates = switch (args.length) {
            case 2 -> ACTIONS;
            case 3 -> switch (action) {
                case "edit", "list", "ls", "play", "p" -> manager.getCutscenes().stream()
                        .map(QCutscene::getId).sorted(String.CASE_INSENSITIVE_ORDER).toList();
                case "overlay" -> List.of("on", "off");
                default -> draft == null ? List.of() : draftArguments(action, draft, player);
            };
            case 4 -> draft != null && action.equals("subtitle") ? subtitleDurations(draft, args[2]) : List.of();
            default -> List.of();
        };
        String prefix = args[args.length - 1];
        return candidates.stream()
                .filter(candidate -> candidate.regionMatches(true, 0, prefix, 0, prefix.length()))
                .toList();
    }

    private static List<String> draftArguments(String action, QCutscene draft, Player player) {
        return switch (action) {
            case "add", "a", "tick" -> {
                List<QCutscene.Keyframe> frames = draft.getKeyframes();
                if (frames.isEmpty()) {
                    yield List.of("0");
                }
                if (frames.getLast().location().getWorld() != player.getWorld() || draft.duration() == Integer.MAX_VALUE) {
                    yield List.of();
                }
                yield List.of(Long.toString(Math.min(Integer.MAX_VALUE, draft.duration() + 20L)));
            }
            case "remove", "r" -> {
                int frameCount = draft.getKeyframes().size();
                boolean hasSubtitles = !draft.getSubtitles().isEmpty();
                yield IntStream.range(0, frameCount)
                        .filter(index -> !hasSubtitles || (index > 0 && index < frameCount - 1))
                        .mapToObj(Integer::toString).toList();
            }
            case "removesubtitle" -> IntStream.range(0, draft.getSubtitles().size())
                    .mapToObj(Integer::toString).toList();
            case "subtitle" -> subtitleStartTicks(draft);
            default -> List.of();
        };
    }

    private static List<String> subtitleStartTicks(QCutscene draft) {
        List<QCutscene.Subtitle> subtitles = draft.getSubtitles();
        List<String> starts = new ArrayList<>();
        int nextFreeTick = 0;
        for (QCutscene.Subtitle subtitle : subtitles) {
            if (nextFreeTick < subtitle.tick()) {
                starts.add(Integer.toString(nextFreeTick));
            }
            nextFreeTick = subtitle.tick() + subtitle.duration();
        }
        if (nextFreeTick < draft.duration()) {
            starts.add(Integer.toString(nextFreeTick));
        }
        return starts;
    }

    private static List<String> subtitleDurations(QCutscene draft, String tickArgument) {
        Integer tick = parseInt(tickArgument);
        if (tick == null || tick < 0 || tick >= draft.duration() || draft.subtitleAt(tick) != null) {
            return List.of();
        }
        int end = draft.getSubtitles().stream().mapToInt(QCutscene.Subtitle::tick)
                .filter(start -> start > tick).findFirst().orElse(draft.duration());
        int maxDuration = end - tick;
        return IntStream.of(20, 40, 60, maxDuration).filter(duration -> duration <= maxDuration)
                .distinct().sorted().mapToObj(Integer::toString).toList();
    }

    private static Integer parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException failure) {
            return null;
        }
    }

    private boolean openEditor(Player player, QCutscene draft) {
        if (editor.open(player, draft)) {
            return true;
        }
        error(player, "Could not enter spectator mode to edit the cutscene.");
        return false;
    }

    private static void message(Player player, String text) {
        MessageUtil.sendMessage(player, text);
    }

    private static void error(Player player, String text) {
        MessageUtil.sendMessage(player, QuestsXL.ERROR + text);
    }
}
