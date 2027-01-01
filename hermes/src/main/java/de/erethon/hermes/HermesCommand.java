package de.erethon.hermes;

import org.bukkit.Bukkit;
import de.erethon.papyrus.telemetry.Telemetry;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.QEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Lets content files be edited on the server without going around Hermes: check a file out, edit the copy, publish it.
 */
final class HermesCommand implements TabExecutor {

    private static final List<HermesContentType> EDITABLE = List.of(HermesContentType.EVENTS, HermesContentType.QUESTS,
            HermesContentType.DIALOGUES, HermesContentType.INTERACTIONS, HermesContentType.AETHER_MOBS, HermesContentType.HEPHAESTUS_ITEMS, HermesContentType.ARIADNE_DUNGEONS);

    private final Hermes plugin;
    private final HermesCheckout checkout;
    private HermesContentService content;

    HermesCommand(Hermes plugin) {
        this.plugin = plugin;
        Path data = plugin.getDataFolder().toPath().toAbsolutePath().normalize();
        this.checkout = new HermesCheckout(data.getParent(), data.resolve("checkout"));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) return false;
        String path = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).replace('\\', '/');
        if (content == null) content = new HermesContentService(plugin);
        try {
            switch (args[0].toLowerCase()) {
                case "checkout" -> {
                    if (path.isBlank()) return false;
                    checkout(sender, path);
                }
                case "edit" -> edit(sender, path);
                case "publish" -> publish(sender, path);
                case "status" -> status(sender);
                case "discard" -> {
                    if (path.isBlank()) return false;
                    checkout.discard(path);
                    sender.sendMessage("Discarded the copy of " + path);
                }
                default -> {
                    return false;
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            sender.sendMessage("Error: " + e.getMessage());
        }
        return true;
    }

    /** Links to the content with this id, or to the event the player stands in. */
    private void edit(CommandSender sender, String id) {
        String wanted = id.isBlank() && sender instanceof Player player ? nearestEvent(player.getLocation()) : id;
        if (wanted == null || wanted.isBlank()) throw new IllegalArgumentException("There is no event here. Name what you want to edit.");
        // This reads every content file, which takes far too long for the main thread.
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                links(wanted).forEach(sender::sendMessage);
            } catch (IOException | RuntimeException e) {
                sender.sendMessage("Error: " + e.getMessage());
            }
        });
    }

    private List<Component> links(String wanted) throws IOException {
        List<Component> links = new ArrayList<>();
        for (HermesContentType type : EDITABLE) {
            for (Map<String, Object> item : content.listItems(type)) {
                if (!wanted.equalsIgnoreCase(String.valueOf(item.get("id")))) continue;
                String url = plugin.webUrl() + "/?type=" + type.id() + "&path=" + URLEncoder.encode(String.valueOf(item.get("path")), StandardCharsets.UTF_8);
                links.add(Component.text(type.label() + ": ", NamedTextColor.GRAY).append(Component.text(String.valueOf(item.get("id")), NamedTextColor.GOLD, TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.openUrl(url)).hoverEvent(Component.text(url))));
            }
        }
        if (links.isEmpty()) throw new IllegalArgumentException("Nothing with the id " + wanted + " was found.");
        return links;
    }

    private static String nearestEvent(Location location) {
        return QuestsXL.get().getEventManager().getEvents().stream()
                .filter(event -> !event.isIncident() && location.getWorld().equals(event.getLocation().getWorld())
                        && event.getLocation().distanceSquared(location) <= (double) event.getRange() * event.getRange())
                .min(Comparator.comparingDouble(event -> event.getLocation().distanceSquared(location)))
                .map(QEvent::getId).orElse(null);
    }

    private void checkout(CommandSender sender, String path) throws IOException {
        Path live = checkout.live(path);
        List<String> paths = List.of(path);
        if (Files.isDirectory(live)) {
            Path plugins = plugin.getDataFolder().toPath().toAbsolutePath().normalize().getParent();
            try (Stream<Path> files = Files.walk(live)) {
                paths = files.filter(Files::isRegularFile).filter(file -> content.contentFile(file) != null)
                        .map(file -> plugins.relativize(file).toString().replace('\\', '/')).sorted().toList();
            }
        }
        int copied = 0;
        for (String file : paths) {
            HermesContentService.ContentFile contentFile = content.contentFile(checkout.live(file));
            if (contentFile == null) {
                sender.sendMessage("Skipped " + file + ": not a content file that Hermes manages");
            } else if (checkout.isEdited(file)) {
                sender.sendMessage("Skipped " + file + ": its copy has unpublished changes, publish or discard them first");
            } else {
                if (content.hasDraft(contentFile)) {
                    sender.sendMessage("Warning: " + file + " has an unpublished draft in the web editor");
                }
                checkout.checkout(file);
                copied++;
            }
        }
        sender.sendMessage("Checked out " + copied + " file(s) to " + (copied == 1 && paths.size() == 1 ? checkout.copy(path)
                : plugin.getDataFolder().toPath().resolve("checkout").resolve("files")));
    }

    private void publish(CommandSender sender, String only) throws IOException {
        Map<HermesContentService.ContentFile, String> files = new LinkedHashMap<>();
        Map<HermesContentService.ContentFile, String> paths = new LinkedHashMap<>();
        for (String path : checkout.list()) {
            if (!only.isBlank() && !path.equals(only) && !path.startsWith(only + "/")) continue;
            HermesCheckout.State state = checkout.state(path);
            if (state == HermesCheckout.State.UNCHANGED) {
                checkout.discard(path);
                continue;
            }
            HermesContentService.ContentFile file = content.contentFile(checkout.live(path));
            if (file == null) {
                sender.sendMessage("Refused " + path + ": not a content file that Hermes manages");
            } else if (state == HermesCheckout.State.CONFLICT) {
                sender.sendMessage("Refused " + path + ": the live file was changed after the checkout");
            } else if (content.hasDraft(file)) {
                sender.sendMessage("Refused " + path + ": somebody has an unpublished draft of it in the web editor");
            } else {
                files.put(file, Files.readString(checkout.copy(path), StandardCharsets.UTF_8));
                paths.put(file, path);
            }
        }
        if (files.isEmpty()) {
            sender.sendMessage("Nothing to publish");
            return;
        }
        warnAboutProgress(sender, files);
        sender.sendMessage("Publishing " + files.size() + " file(s), results follow in the server log");
        content.publishFiles(files).thenAccept(outcomes -> {
            Telemetry.contentPublished(sender.getName(), List.copyOf(paths.values()));
            outcomes.forEach((file, outcome) -> {
                String path = paths.get(file);
                report(sender, (outcome.published() ? "Published " : "Failed ") + path);
                outcome.errors().forEach(error -> report(sender, "  " + error.get("title") + ": " + error.get("message")));
                if (!outcome.published()) return;
                try {
                    checkout.discard(path);
                } catch (IOException e) {
                    report(sender, "  Could not remove the copy: " + e.getMessage());
                }
            });
        });
    }

    /** Has to answer right away, as a remote console does not wait for it. So it only waits shortly. */
    private void warnAboutProgress(CommandSender sender, Map<HermesContentService.ContentFile, String> files) throws IOException {
        List<Map<String, String>> quests = files.entrySet().stream().filter(entry -> entry.getKey().type() == HermesContentType.QUESTS)
                .map(entry -> Map.of("type", HermesContentType.QUESTS.id(), "path", entry.getKey().itemPath(), "yaml", entry.getValue())).toList();
        if (quests.isEmpty()) return;
        QuestProgress.Answer progress = content.runningProgress(quests, 1);
        if (!progress.answered()) sender.sendMessage("Warning: could not check whether characters lose progress in these quests");
        for (QuestProgress.Loss loss : progress.losses()) {
            sender.sendMessage("Warning: " + loss.characters() + " character(s) lose their progress in " + loss.path() + ", stage " + loss.stage()
                    + (loss.objective() == null ? "" : ", objective " + loss.objective() + " (" + loss.type() + ")") + ", which is gone or has a new ID");
        }
    }

    /** A remote console is gone by the time the files are published, so the log gets everything as well. */
    private void report(CommandSender sender, String message) {
        plugin.getLogger().info(message);
        if (sender instanceof Player) sender.sendMessage(message);
    }

    private void status(CommandSender sender) throws IOException {
        List<String> paths = checkout.list();
        sender.sendMessage(paths.size() + " file(s) checked out");
        for (String path : paths) {
            sender.sendMessage("- " + path + ": " + checkout.state(path).name().toLowerCase());
        }
        Object dirty = plugin.getGitExportService().status().get("dirtyFiles");
        if (dirty instanceof List<?> files) {
            sender.sendMessage(files.size() + " file(s) waiting for a git push");
            for (Object file : files) {
                if (file instanceof Map<?, ?> row) sender.sendMessage("- " + row.get("path"));
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) return List.of();
        return Stream.of("edit", "checkout", "publish", "status", "discard").filter(name -> name.startsWith(args[0].toLowerCase())).toList();
    }
}
