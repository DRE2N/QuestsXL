package de.erethon.questsxl;

import com.google.gson.JsonObject;
import de.erethon.questsxl.common.script.MacroRegistry;
import de.erethon.questsxl.content.ContentChanges;
import de.erethon.questsxl.content.ContentKind;
import de.erethon.questsxl.content.ContentState;
import de.erethon.questsxl.content.PublishResult;
import de.erethon.questsxl.dialogue.QDialogue;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.global.GlobalObjectives;
import de.erethon.questsxl.livingworld.PlayerExplorer;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.livingworld.interaction.WorldInteraction;
import de.erethon.questsxl.livingworld.respawn.RespawnPointManager;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.QQuest;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Puts new content in the place of the running one and touches only what differs. Everything new is built first. If that
 * fails, nothing changes.
 */
final class ContentSwap {

    private static final String PERIODIC_QUESTS = "periodicQuests";
    private static final String CUTSCENE = ContentState.ANIMATIONS + "cutscene_";

    private final QuestsXL plugin;
    private final ContentState next;
    private final ContentChanges changes;
    private final Set<String> changedFiles;
    /** Takes back what the new content needs while it is built. */
    private final Deque<Runnable> undo = new ArrayDeque<>();
    private final List<String> waiting = new ArrayList<>();
    private final Set<String> needsFullReload = new LinkedHashSet<>();

    private final Map<ContentChanges.Change, QQuest> quests = new LinkedHashMap<>();
    private final Map<ContentChanges.Change, List<QEvent>> events = new LinkedHashMap<>();
    private final Map<ContentChanges.Change, QDialogue> dialogues = new LinkedHashMap<>();
    private final List<WorldInteraction> interactions = new ArrayList<>();
    private GlobalObjectives globalObjectives;

    /** Both must have a snapshot. */
    ContentSwap(QuestsXL plugin, ContentState running, ContentState next) {
        this.plugin = plugin;
        this.next = next;
        changes = ContentChanges.between(running.compilation().snapshot().orElseThrow(), next.compilation().snapshot().orElseThrow());
        changedFiles = next.changedFiles(running);
    }

    boolean isBlocked(ContentState running) {
        // The compiler knows nothing about the other files, so all of their errors count
        return !changes.blocking(running.errors(), next.errors()).isEmpty()
                || next.errors().stream().anyMatch(error -> changedFiles.contains(error.source()));
    }

    PublishResult run() {
        int errorsBefore = plugin.getReportedErrors();
        try {
            prepare();
            build();
        } catch (Exception exception) {
            plugin.addRuntimeError(new FriendlyError("Content", "Failed to build the new content", exception, ""));
        }
        if (plugin.getReportedErrors() != errorsBefore) {
            while (!undo.isEmpty()) undo.pop().run();
            return PublishResult.empty(false);
        }
        apply();
        return result();
    }

    /** What others ask for while they are built. */
    private void prepare() {
        if (changes.touches(ContentKind.MACRO)) {
            MacroRegistry before = plugin.macroRegistry;
            undo.push(() -> plugin.macroRegistry = before);
            MacroRegistry macros = new MacroRegistry();
            macros.loadFromDirectory(QuestsXL.MACROS);
            plugin.macroRegistry = macros;
        }
        if (changes.touches(ContentKind.PARTICIPATION_PROFILES)) undo.push(plugin.getEventManager().reloadProfiles());
        if (changes.touches(ContentKind.NAMED_LOCATION)) {
            undo.push(plugin.getNamedLocationRegistry().remember());
            plugin.getNamedLocationRegistry().reload();
        }
        if (changes.touches(ContentKind.REGION)) undo.push(plugin.getRegionManager().reload());
        // Objects that are the same keep their place, and nothing that was there is missed if this is not taken back
        if (changedFiles.stream().anyMatch(path -> path.startsWith(ContentState.SCENERY))) plugin.getSceneryLibrary().reload();
        prepareCutscenes();
    }

    private void prepareCutscenes() {
        Set<String> files = changedFiles.stream().filter(path -> path.startsWith(ContentState.ANIMATIONS)).collect(Collectors.toCollection(LinkedHashSet::new));
        if (changes.touches(ContentKind.NAMED_LOCATION)) {
            // They are measured from their location when they are read
            plugin.getAnimationManager().getCutscenes().stream().filter(scene -> scene.getAnchor() != null)
                    .map(scene -> CUTSCENE + scene.getId() + ".yml").filter(next.files()::containsKey).forEach(files::add);
        }
        if (files.isEmpty()) return;
        undo.push(plugin.getAnimationManager().reload(QuestsXL.ANIMATIONS,
                files.stream().map(path -> path.substring(ContentState.ANIMATIONS.length())).toList()));
        for (String path : files) {
            if (!path.startsWith(CUTSCENE) || !next.files().containsKey(path)) continue;
            String id = path.substring(CUTSCENE.length(), path.lastIndexOf('.'));
            if (plugin.getAnimationManager().getCutscenes().stream().noneMatch(scene -> scene.getId().equals(id))) {
                plugin.addRuntimeError(new FriendlyError(path, "Failed to load cutscene " + id, "", "The log has the reason."));
            }
        }
    }

    private void build() throws Exception {
        for (var change : changes.of(ContentKind.QUEST)) {
            if (!isPeriodic(change)) quests.put(change, change.after() == null ? null : new QQuest(file(change)));
        }
        for (var change : changes.of(ContentKind.EVENT)) {
            List<QEvent> built = change.after() == null ? List.of() : plugin.getEventManager().read(file(change));
            if (built.stream().anyMatch(event -> !event.isValid())) throw new IllegalArgumentException(change.source().path() + " is no valid event");
            events.put(change, built);
        }
        for (var change : changes.of(ContentKind.DIALOGUE)) {
            QDialogue dialogue = change.after() == null ? null : new QDialogue(file(change));
            if (dialogue != null && !dialogue.isLoaded()) throw new IllegalArgumentException(change.source().path() + " is no valid dialogue");
            dialogues.put(change, dialogue);
        }
        for (var change : changes.of(ContentKind.INTERACTION)) {
            if (change.after() != null) interactions.addAll(plugin.getInteractionManager().read(file(change)));
        }
        if (isFileAffected(ContentState.GLOBAL_OBJECTIVES)) globalObjectives = new GlobalObjectives(QuestsXL.GLOBAL_OBJ);
    }

    private void apply() {
        dialogues.forEach((change, dialogue) -> step(change.source().path(), () -> plugin.getDialogueManager().replace(change.id(), dialogue)));
        quests.forEach((change, quest) -> step(change.source().path(), () ->
                plugin.getQuestManager().replace(plugin.getQuestManager().getByName(change.id()), quest)));
        events.forEach((change, built) -> step(change.source().path(), () -> waiting.addAll(plugin.getEventManager().replace(change.id(), built))));
        if (changes.touches(ContentKind.INTERACTION)) step("interactions", () -> {
            Set<String> old = new LinkedHashSet<>();
            changes.of(ContentKind.INTERACTION).stream().filter(change -> change.before() != null)
                    .forEach(change -> old.addAll(change.before().document().getKeys(false)));
            plugin.getInteractionManager().replace(old, interactions);
        });
        if (globalObjectives != null) step(ContentState.GLOBAL_OBJECTIVES, this::replaceGlobalObjectives);
        if (changes.touches(ContentKind.EVENT_CHAINS)) {
            step("eventChains.yml", () -> plugin.getEventManager().chains().load(plugin.getDataFolder()));
        }
        if (changes.touches(ContentKind.INCIDENTS, ContentKind.INCIDENT_PATTERNS)) {
            step("incidents.yml", () -> plugin.getEventManager().getIncidentManager().load(new File(plugin.getDataFolder(), "incidents.yml")));
        }
        if (changes.of(ContentKind.QUEST).stream().anyMatch(ContentSwap::isPeriodic)) {
            step("periodicQuests.yml", () -> plugin.getPeriodicQuestManager().reload());
        }
        if (changes.touches(ContentKind.EXPLORABLE, ContentKind.EXPLORATION_SET) || changedFiles.contains(ContentState.RESPAWN_POINTS)) {
            step("exploration", this::replaceExploration);
        }
        if (changedFiles.contains(ContentState.WORLD_POINTS)) step(ContentState.WORLD_POINTS, () -> plugin.getWorldPointsManager().reload());
        if (changes.touches(ContentKind.NAMED_LOCATION)) step("tutorial", () -> plugin.getTutorialListener().reload());
        // Instances hold blocks of these collections until they are closed
        changes.of(ContentKind.BLOCK_COLLECTION).forEach(change -> needsFullReload.add(change.source().path()));
    }

    /** One part that fails must not keep the others from changing. */
    private void step(String part, Runnable change) {
        try {
            change.run();
        } catch (RuntimeException exception) {
            needsFullReload.add(part);
            plugin.addRuntimeError(new FriendlyError(part, "Failed to replace the running content", exception, "Use /qxl reload."));
        }
    }

    private void replaceGlobalObjectives() {
        GlobalObjectives old = plugin.globalObjectives;
        plugin.globalObjectives = globalObjectives;
        for (QPlayer player : plugin.getDatabaseManager().getPlayers()) player.replaceGlobalObjectives(old);
    }

    private void replaceExploration() {
        Map<QPlayer, JsonObject> explored = new LinkedHashMap<>();
        for (QPlayer player : plugin.getDatabaseManager().getPlayers()) {
            if (player.isDataLoaded() && !player.isClosed()) explored.put(player, player.getExplorer().toJson());
        }
        if (changedFiles.contains(ContentState.RESPAWN_POINTS)) {
            plugin.respawnPointManager.getRespawnPoints().forEach(plugin.getWaypointDisplays()::remove);
            plugin.respawnPointManager = new RespawnPointManager(QuestsXL.RESPAWNS);
        }
        plugin.getExplorationManager().load();
        plugin.getLootChestManager().reloadLootChests();
        explored.forEach((player, json) -> player.setExplorer(PlayerExplorer.fromJson(player, json)));
    }

    private boolean isFileAffected(String path) {
        return changedFiles.contains(path) || next.files().containsKey(path) && changes.affects(next.files().get(path));
    }

    private static boolean isPeriodic(ContentChanges.Change change) {
        return change.id().equalsIgnoreCase(PERIODIC_QUESTS);
    }

    private File file(ContentChanges.Change change) {
        return new File(plugin.getDataFolder(), change.source().path());
    }

    private PublishResult result() {
        List<String> added = new ArrayList<>(), changed = new ArrayList<>(), removed = new ArrayList<>();
        for (ContentKind kind : ContentKind.values()) {
            for (var change : changes.of(kind)) {
                (change.before() == null ? added : change.after() == null ? removed : changed).add(change.source().path());
            }
        }
        for (String path : changedFiles) (next.files().containsKey(path) ? changed : removed).add(path);
        return new PublishResult(true, added, changed, removed, waiting, List.copyOf(needsFullReload));
    }
}
