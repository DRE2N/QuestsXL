package de.erethon.questsxl.livingworld.instancing;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.player.QPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Central manager for the instancing system.
 * Handles template management, active instances, and player-instance associations.
 */
public class InstanceManager {

    private final QuestsXL plugin;

    /**
     * Registered templates by ID.
     */
    private final Map<String, InstanceTemplate> templates = new ConcurrentHashMap<>();
    private final CompletableFuture<Void> templatesLoaded = new CompletableFuture<>();

    /**
     * Active instances by their unique ID.
     */
    private final Map<String, InstancedArea> activeInstances = new ConcurrentHashMap<>();

    /**
     * Mapping of players to their active instance.
     */
    private final Map<QPlayer, InstancedArea> playerInstances = new ConcurrentHashMap<>();

    /**
     * Members of an instance who currently stand outside its area, for example on the street in front of their
     * apartment. They see the instance, but belong to the shared world.
     */
    private final Set<QPlayer> outsideArea = ConcurrentHashMap.newKeySet();

    private final Map<String, CompletableFuture<Void>> saveChains = new ConcurrentHashMap<>();
    private final Map<String, InstancedArea> persistentInstances = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<InstancedArea>> pendingLoads = new ConcurrentHashMap<>();
    private final Set<String> deletingTemplates = ConcurrentHashMap.newKeySet();

    /**
     * Counter for generating unique instance IDs.
     */
    private final AtomicLong instanceCounter = new AtomicLong(0);

    /**
     * DAO for database persistence.
     */
    private InstanceDao instanceDao;
    private InstanceDropService dropService;
    private InstanceInteractionService interactionService;

    /**
     * Player position selections for template creation.
     * Maps player UUID to their pos1 selection.
     */
    private final Map<UUID, Location> pos1Selections = new ConcurrentHashMap<>();

    /**
     * Player position selections for template creation.
     * Maps player UUID to their pos2 selection.
     */
    private final Map<UUID, Location> pos2Selections = new ConcurrentHashMap<>();

    private int autoSaveTaskId = -1;
    private volatile boolean closed;

    public InstanceManager(QuestsXL plugin) {
        this.plugin = plugin;
    }

    /**
     * Initializes the instance manager with database access.
     */
    public void initialize() {
        closed = false;
        this.instanceDao = plugin.getDatabaseManager().getInstanceDao();
        this.dropService = new InstanceDropService(plugin);
        this.interactionService = new InstanceInteractionService(plugin, this);
        if (MinecraftServer.getServer() instanceof DedicatedServer server) {
            server.setAllowFlight(true);
            QuestsXL.log("Disabled the vanilla server flight check for client-side instance blocks");
        }

        // Register inventory listener for syncing virtual container contents
        plugin.getServer().getPluginManager().registerEvents(new InstanceInventoryListener(plugin), plugin);
        plugin.getServer().getPluginManager().registerEvents(new InstanceWorldProtectionListener(plugin, this), plugin);

        // Load templates from database
        loadAllTemplatesFromDatabase();

        // Start auto-save task (runs every 30 seconds)
        startAutoSaveTask();

        QuestsXL.log("Instance manager initialized");
    }

    /**
     * Loads all templates from the database.
     */
    private void loadAllTemplatesFromDatabase() {
        if (instanceDao == null) {
            QuestsXL.log("[InstanceManager] No database connection, skipping template loading");
            finishTemplateLoading();
            return;
        }

        InstancePersistence.fetchAllTemplateIds(instanceDao).thenCompose(templateIds -> {
            if (templateIds == null || templateIds.isEmpty()) {
                return CompletableFuture.completedFuture(List.<TemplateLoad>of());
            }
            QuestsXL.log("[InstanceManager] Loading " + templateIds.size() + " templates from database...");
            List<CompletableFuture<TemplateLoad>> loads = templateIds.stream()
                    .map(templateId -> InstancePersistence.fetchTemplateData(instanceDao, templateId)
                            .thenApply(data -> new TemplateLoad(templateId, data)))
                    .toList();
            return CompletableFuture.allOf(loads.toArray(CompletableFuture[]::new))
                    .thenApply(ignored -> loads.stream().map(load -> load.getNow(null)).toList());
        }).thenCompose(loads -> onMainThread(() -> {
            if (closed) return null;
            for (TemplateLoad load : loads) {
                InstanceTemplate template = InstancePersistence.materializeTemplate(load.id(), load.data());
                if (template != null) templates.put(load.id(), template);
            }
            templates.values().forEach(InstancePhysicalWorld::clear);
            if (plugin.getApartmentService() != null) {
                plugin.getApartmentService().refreshTemplateIndex();
            }
            QuestsXL.log("[InstanceManager] Loaded " + templates.size() + " templates");
            finishTemplateLoading();
            return null;
        })).exceptionally(error -> {
            QuestsXL.log("[InstanceManager] Error loading templates from database: " + error.getMessage());
            finishTemplateLoading();
            return null;
        });
    }

    private record TemplateLoad(String id, InstanceDao.TemplateData data) { }

    /**
     * Completes on the main thread once the stored templates are registered, or failed to load.
     * Code that creates a built-in template has to wait for this, or it would duplicate a stored one.
     */
    public CompletableFuture<Void> whenTemplatesLoaded() {
        return templatesLoaded;
    }

    private void finishTemplateLoading() {
        if (Bukkit.isPrimaryThread()) {
            templatesLoaded.complete(null);
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> templatesLoaded.complete(null));
        }
    }

    // ==================== Template Management ====================

    /**
     * Sets pos1 selection for a player.
     */
    public void setPos1(Player player, Location location) {
        pos1Selections.put(player.getUniqueId(), location.clone());
    }

    /**
     * Sets pos2 selection for a player.
     */
    public void setPos2(Player player, Location location) {
        pos2Selections.put(player.getUniqueId(), location.clone());
    }

    /**
     * Gets pos1 selection for a player.
     */
    public Location getPos1(Player player) {
        return pos1Selections.get(player.getUniqueId());
    }

    /**
     * Gets pos2 selection for a player.
     */
    public Location getPos2(Player player) {
        return pos2Selections.get(player.getUniqueId());
    }

    /**
     * Clears position selections for a player.
     */
    public void clearSelections(Player player) {
        pos1Selections.remove(player.getUniqueId());
        pos2Selections.remove(player.getUniqueId());
    }

    /**
     * Creates a new template from a world region.
     *
     * @param id The template ID
     * @param world The world containing the region
     * @param bounds The bounding box defining the region
     * @return The created template
     */
    public InstanceTemplate createTemplate(String id, World world, BoundingBox bounds) {
        return createTemplate(id, world, bounds, false);
    }

    /**
     * @param entitiesOnly instance only players and their mobs and leave the blocks in the shared world
     */
    public InstanceTemplate createTemplate(String id, World world, BoundingBox bounds, boolean entitiesOnly) {
        if (templates.containsKey(id)) {
            throw new IllegalArgumentException("Template with ID '" + id + "' already exists");
        }

        InstanceTemplate template = new InstanceTemplate(id, world, bounds);
        if (entitiesOnly) {
            template.setEntitiesOnly(true);
            templates.put(id, template);
            QuestsXL.log("Created entities-only instance template '" + id + "'");
        } else {
            template.captureFromWorld();
            InstancePhysicalWorld.overlaySnapshot(template, templates.values());
            templates.put(id, template);
            InstancePhysicalWorld.clear(template);
            QuestsXL.log("Created instance template '" + id + "' with " +
                         template.getBaseBlocks().size() + " blocks");
        }

        // Auto-save template to database
        if (instanceDao != null) {
            saveTemplate(template).thenRun(() ->
                QuestsXL.log("Auto-saved template '" + id + "' to database")
            );
        }

        return template;
    }

    /**
     * Gets a template by ID.
     */
    public InstanceTemplate getTemplate(String id) {
        return templates.get(id);
    }

    /**
     * Gets all registered templates.
     */
    public Collection<InstanceTemplate> getTemplates() {
        return Collections.unmodifiableCollection(templates.values());
    }

    /**
     * Registers an externally created template.
     */
    public void registerTemplate(InstanceTemplate template) {
        if (closed) return;
        templates.put(template.getId(), template);
        InstancePhysicalWorld.clear(template);
    }

    /**
     * Deletes a template, all of its persisted instance/rental data, and restores its
     * physical snapshot where no other template still owns the same positions.
     */
    public CompletableFuture<Boolean> deleteTemplate(String id) {
        if (!Bukkit.isPrimaryThread()) {
            return onMainThread(() -> deleteTemplate(id)).thenCompose(future -> future);
        }
        if (closed || !deletingTemplates.add(id)) {
            return CompletableFuture.completedFuture(false);
        }
        InstanceTemplate template = templates.get(id);
        if (template == null) {
            deletingTemplates.remove(id);
            return CompletableFuture.completedFuture(false);
        }

        detachTemplateInstances(id);
        CompletableFuture<?>[] pendingSaves = saveChains.entrySet().stream()
                .filter(entry -> entry.getKey().endsWith(":" + id))
                .map(Map.Entry::getValue)
                .toArray(CompletableFuture[]::new);
        CompletableFuture<Void> waitForSaves = CompletableFuture.allOf(pendingSaves)
                .handle((ignored, error) -> null);
        CompletableFuture<Void> delete = instanceDao == null
                ? waitForSaves
                : waitForSaves.thenCompose(ignored -> InstancePersistence.deleteTemplate(instanceDao, id));

        return delete.thenCompose(ignored -> onMainThread(() -> {
            templates.remove(id, template);
            pendingLoads.entrySet().removeIf(entry -> entry.getKey().endsWith(":" + id));
            saveChains.entrySet().removeIf(entry -> entry.getKey().endsWith(":" + id));
            if (!template.isEntitiesOnly()) InstancePhysicalWorld.restore(template, templates.values());
            if (plugin.getApartmentService() != null) {
                plugin.getApartmentService().refreshTemplateIndex();
            }
            QuestsXL.log("Deleted instance template '" + id + "' and restored its physical blocks");
            return true;
        })).whenComplete((ignored, error) -> deletingTemplates.remove(id));
    }

    /**
     * Saves a template to the database.
     */
    public CompletableFuture<Void> saveTemplate(InstanceTemplate template) {
        if (instanceDao == null) {
            return CompletableFuture.completedFuture(null);
        }
        return InstancePersistence.saveTemplate(instanceDao, template);
    }

    /**
     * Loads a template from the database.
     */
    public CompletableFuture<InstanceTemplate> loadTemplate(String id) {
        if (instanceDao == null || closed) {
            return CompletableFuture.completedFuture(null);
        }
        return InstancePersistence.fetchTemplateData(instanceDao, id)
                .thenCompose(data -> onMainThread(() -> {
                    if (closed) return null;
                    InstanceTemplate template = InstancePersistence.materializeTemplate(id, data);
                    if (template != null) {
                        templates.put(id, template);
                        InstancePhysicalWorld.clear(template);
                    }
                    return template;
                }));
    }

    // ==================== Instance Management ====================

    /**
     * Enters a player into an instance for a template.
     * If the player's character already has a saved instance, it will be loaded.
     * Otherwise, a new instance is created.
     *
     * @param player The player to enter
     * @param templateId The template ID
     * @return The instance the player entered
     */
    public CompletableFuture<InstancedArea> enterInstance(QPlayer player, String templateId) {
        return enterInstance(Set.of(player), templateId);
    }

    /**
     * Enters multiple players into a shared instance.
     * Uses the first player's character ID as the owner for persistence.
     * If the player has a saved instance for this template, it will be loaded.
     *
     * @param players The players to enter
     * @param templateId The template ID
     * @return The instance the players entered
     */
    public CompletableFuture<InstancedArea> enterInstance(Set<QPlayer> players, String templateId) {
        if (closed) return CompletableFuture.failedFuture(new IllegalStateException("Instance manager is shut down"));
        if (!Bukkit.isPrimaryThread()) {
            Set<QPlayer> playerCopy = Set.copyOf(players);
            return onMainThread(() -> enterInstance(playerCopy, templateId)).thenCompose(future -> future);
        }
        if (players.isEmpty()) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Must have at least one player"));
        }

        InstanceTemplate template = templates.get(templateId);
        if (template == null || deletingTemplates.contains(templateId)) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Template '" + templateId + "' not found"));
        }

        QPlayer owner = players.iterator().next();
        UUID characterId = getCharacterId(owner);
        String persistenceKey = persistenceKey(characterId, templateId);
        InstancedArea retained = persistenceKey == null ? null : persistentInstances.get(persistenceKey);
        CompletableFuture<InstancedArea> loadFuture;
        if (retained != null) {
            loadFuture = CompletableFuture.completedFuture(retained);
        } else if (instanceDao != null && characterId != null) {
            loadFuture = pendingLoads.computeIfAbsent(persistenceKey, key ->
                    InstancePersistence.fetchInstanceData(instanceDao, characterId, templateId)
                            .thenCompose(data -> onMainThread(() -> {
                                if (closed) throw new IllegalStateException("Instance manager was reloaded while loading instance");
                                InstancedArea loaded = InstancePersistence.materializeInstance(
                                        characterId, templateId, template, data);
                                if (loaded != null) return loaded;
                                return new InstancedArea(templateId + "_" + instanceCounter.incrementAndGet(),
                                        template, characterId);
                            })));
            CompletableFuture<InstancedArea> queuedLoad = loadFuture;
            loadFuture.whenComplete((ignored, error) -> pendingLoads.remove(persistenceKey, queuedLoad));
        } else {
            loadFuture = CompletableFuture.completedFuture(new InstancedArea(
                    templateId + "_" + instanceCounter.incrementAndGet(), template, characterId));
        }

        Set<QPlayer> playerCopy = new HashSet<>(players);
        return loadFuture.thenCompose(instance -> onMainThread(() -> {
            if (closed) throw new IllegalStateException("Instance manager was reloaded while entering instance");
            return attachPlayers(instance, playerCopy, persistenceKey);
        }));
    }

    private InstancedArea attachPlayers(InstancedArea instance, Set<QPlayer> players, String persistenceKey) {
        if (deletingTemplates.contains(instance.getTemplate().getId())) {
            throw new IllegalStateException("Template '" + instance.getTemplate().getId() + "' is being deleted");
        }
        for (QPlayer player : players) {
            leaveInstance(player);
        }

        // Add all players as participants
        for (QPlayer player : players) {
            instance.addParticipant(player);
            playerInstances.put(player, instance);
            if (!instance.getTemplate().isInArea(player.getPlayer().getLocation())) outsideArea.add(player);
            QuestsXL.debug(() -> "[InstanceManager] Added player " + player.getPlayer().getName() +
                        " to playerInstances map. Total tracked: " + playerInstances.size());
        }

        activeInstances.put(instance.getId(), instance);
        if (persistenceKey != null) persistentInstances.put(persistenceKey, instance);
        dropService.restoreAndShowDrops(instance);

        QuestsXL.debug(() -> "[InstanceManager] Instance bounds: " + instance.getTemplate().getBounds());
        QuestsXL.debug(() -> "[InstanceManager] Instance has " + instance.getModifiedBlocks().size() + " modified blocks");

        // Update player visibility for all players entering this instance
        for (QPlayer player : players) {
            refreshPlayerVisibility(player);
        }

        // Apply the virtual view without unloading any client chunks.
        for (QPlayer player : players) {
            sendInstanceView(player, instance);
        }

        QuestsXL.debug(() -> "Players entered instance '" + instance.getId() + "' (template: "
                + instance.getTemplate().getId() + ")");

        return instance;
    }

    /**
     * Removes a player from their current instance.
     *
     * @param player The player to remove
     */
    public void leaveInstance(QPlayer player) {
        InstancedArea instance = playerInstances.remove(player);
        outsideArea.remove(player);
        if (instance == null) {
            return;
        }

        instance.removeParticipant(player);
        dropService.hideDrops(instance, player.getPlayer());
        if (plugin.getApartmentService() != null) {
            plugin.getApartmentService().onInstanceLeft(player.getPlayer(), instance.getTemplate().getId());
        }

        refreshPlayerVisibility(player);

        sendRealWorldView(player, instance);

        if (instance.isEmpty()) {
            handleEmptyInstance(instance);
        }
    }

    /**
     * Gets a player's active instance.
     */
    public InstancedArea getActiveInstance(QPlayer player) {
        return playerInstances.get(player);
    }

    /**
     * Gets the instance whose area a player stands in. Unlike {@link #getActiveInstance}, this is null for players
     * who only have an instance loaded because they are close to it.
     */
    public InstancedArea getOccupiedInstance(QPlayer player) {
        return outsideArea.contains(player) ? null : playerInstances.get(player);
    }

    /**
     * Tracks whether a member of an instance stands inside its area.
     */
    public void updateOccupancy(QPlayer player, Location location) {
        InstancedArea instance = playerInstances.get(player);
        if (instance == null) {
            return;
        }
        boolean changed = instance.getTemplate().isInArea(location) ? outsideArea.remove(player) : outsideArea.add(player);
        if (changed) {
            refreshPlayerVisibility(player);
        }
    }

    /**
     * Gets an active instance by ID.
     */
    public InstancedArea getInstance(String instanceId) {
        return activeInstances.get(instanceId);
    }

    /**
     * Gets all active instances.
     */
    public Collection<InstancedArea> getActiveInstances() {
        return Collections.unmodifiableCollection(activeInstances.values());
    }

    /**
     * Checks if a player is in any instance.
     */
    public boolean isInInstance(QPlayer player) {
        return playerInstances.containsKey(player);
    }

    /**
     * Gets the instance DAO.
     */
    public InstanceDao getInstanceDao() {
        return instanceDao;
    }

    public InstanceDropService getDropService() {
        return dropService;
    }

    public InstanceInteractionService getInteractionService() {
        return interactionService;
    }

    /**
     * Sets a block within an instance.
     *
     * @param instance The instance to modify
     * @param pos The block position
     * @param state The new block state
     */
    public void setBlock(InstancedArea instance, BlockPos pos, BlockState state) {
        instance.setBlock(pos, state);

        // Send block update to all participants
        for (QPlayer player : instance.getParticipants()) {
            sendBlockUpdate(player, pos, state);
        }
    }

    /**
     * Gets the effective block state at a position in an instance.
     */
    public BlockState getBlock(InstancedArea instance, BlockPos pos) {
        return instance.getEffectiveBlockState(pos);
    }

    /**
     * Resets an instance to its template state.
     */
    public void resetInstance(InstancedArea instance) {
        dropService.removePhysicalDrops(instance);
        instance.reset();

        // Resynchronize only blocks whose virtual state differs from the world.
        for (QPlayer player : instance.getParticipants()) {
            sendInstanceView(player, instance);
        }

        QuestsXL.log("Reset instance '" + instance.getId() + "'");
    }

    // ==================== Persistence ====================

    /**
     * Saves an instance's state to the database.
     */
    public CompletableFuture<Void> saveInstance(InstancedArea instance) {
        if (instanceDao == null || instance.getOwnerCharacterId() == null) {
            return CompletableFuture.completedFuture(null);
        }
        if (!Bukkit.isPrimaryThread()) {
            return onMainThread(() -> saveInstance(instance)).thenCompose(future -> future);
        }

        String persistenceKey = persistenceKey(instance.getOwnerCharacterId(), instance.getTemplate().getId());
        InstancePersistence.InstanceSaveSnapshot snapshot = InstancePersistence.captureInstanceState(instance);
        CompletableFuture<Void> save;
        synchronized (saveChains) {
            CompletableFuture<Void> previous = saveChains.getOrDefault(
                    persistenceKey, CompletableFuture.completedFuture(null));
            save = previous.handle((ignored, previousError) -> null)
                    .thenCompose(ignored -> InstancePersistence.saveInstanceState(instanceDao, snapshot))
                .thenAccept(instance::markPersisted);
            saveChains.put(persistenceKey, save);
        }
        save.whenComplete((ignored, error) -> {
            boolean wasLastSave = saveChains.remove(persistenceKey, save);
            if (!closed && error == null && wasLastSave && instance.isEmpty()) {
                Bukkit.getScheduler().runTask(plugin, () -> unloadIfStillEmpty(instance));
            }
        });
        return save;
    }

    /**
     * Loads an instance's state from the database.
     */
    public CompletableFuture<InstancedArea> loadInstance(UUID characterId, String templateId) {
        if (instanceDao == null || closed) {
            return CompletableFuture.completedFuture(null);
        }

        InstanceTemplate template = templates.get(templateId);
        if (template == null) {
            return CompletableFuture.completedFuture(null);
        }

        return InstancePersistence.fetchInstanceData(instanceDao, characterId, templateId)
                .thenCompose(data -> onMainThread(() ->
                        closed ? null : InstancePersistence.materializeInstance(characterId, templateId, template, data)));
    }

    /**
     * Saves all dirty instances.
     */
    public CompletableFuture<Void> saveAllDirtyInstances() {
        return CompletableFuture.allOf(
                activeInstances.values().stream()
                        .filter(instance -> instance.isDirty() || !instance.getDrops().isEmpty())
                        .map(this::saveInstance)
                        .toArray(CompletableFuture[]::new)
        );
    }

    // ==================== Internal Methods ====================

    /**
     * Handles cleanup when an instance becomes empty.
     */
    private void handleEmptyInstance(InstancedArea instance) {
        // Always sync and save block entities when unloading
        // (player may have modified chest contents)
        if (instance.getOwnerCharacterId() != null) {
            QuestsXL.debug(() -> "[InstanceManager] Saving instance '" + instance.getId() + "' before unload");
            saveInstance(instance).whenComplete((ignored, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (error != null) {
                    QuestsXL.log("[InstanceManager] Save failed; retaining empty instance '"
                            + instance.getId() + "' for retry: " + error.getMessage());
                }
            }));
            return;
        }

        unloadIfStillEmpty(instance);
    }

    private void unloadIfStillEmpty(InstancedArea instance) {
        if (!instance.isEmpty()) return;
        String key = persistenceKey(instance.getOwnerCharacterId(), instance.getTemplate().getId());
        if (instance.isDirty() || (key != null && saveChains.containsKey(key))) return;
        activeInstances.remove(instance.getId());
        instance.deactivateTerrain();
        if (key != null) persistentInstances.remove(key, instance);
        dropService.removePhysicalDrops(instance);

        QuestsXL.debug(() -> "Unloaded empty instance '" + instance.getId() + "'");
    }

    private void detachTemplateInstances(String templateId) {
        Set<InstancedArea> instances = new HashSet<>();
        var memberships = new java.util.ArrayList<>(playerInstances.entrySet());
        for (Map.Entry<QPlayer, InstancedArea> entry : memberships) {
            InstancedArea instance = entry.getValue();
            if (!instance.getTemplate().getId().equals(templateId)) {
                continue;
            }
            QPlayer qPlayer = entry.getKey();
            if (!playerInstances.remove(qPlayer, instance)) {
                continue;
            }
            outsideArea.remove(qPlayer);
            instances.add(instance);
            instance.removeParticipant(qPlayer);
            dropService.hideDrops(instance, qPlayer.getPlayer());
            if (plugin.getApartmentService() != null) {
                plugin.getApartmentService().onInstanceLeft(qPlayer.getPlayer(), templateId);
            }
            refreshPlayerVisibility(qPlayer);
            sendRealWorldView(qPlayer, instance);
        }
        activeInstances.values().stream()
                .filter(instance -> instance.getTemplate().getId().equals(templateId))
                .forEach(instances::add);
        instances.forEach(instance -> {
            activeInstances.remove(instance.getId(), instance);
            instance.deactivateTerrain();
            dropService.removePhysicalDrops(instance);
        });
        persistentInstances.entrySet().removeIf(
                entry -> entry.getValue().getTemplate().getId().equals(templateId));
    }

    private String persistenceKey(UUID characterId, String templateId) {
        return characterId == null ? null : characterId + ":" + templateId;
    }

    private <T> CompletableFuture<T> onMainThread(Supplier<T> supplier) {
        if (Bukkit.isPrimaryThread()) {
            try {
                return CompletableFuture.completedFuture(supplier.get());
            } catch (Throwable error) {
                return CompletableFuture.failedFuture(error);
            }
        }
        CompletableFuture<T> result = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                result.complete(supplier.get());
            } catch (Throwable error) {
                result.completeExceptionally(error);
            }
        });
        return result;
    }

    private void sendInstanceView(QPlayer player, InstancedArea instance) {
        sendViewDifferences(player, instance, true);
    }

    private void sendRealWorldView(QPlayer player, InstancedArea instance) {
        sendViewDifferences(player, instance, false);
    }

    /**
     * Switches a player's view using section block-change packets. No chunks are
     * forgotten or resent, so entering and leaving remains visually seamless. Unloaded chunks are left alone, the client
     * does not have them either. Main thread only.
     */
    private void sendViewDifferences(QPlayer qPlayer, InstancedArea instance, boolean showInstance) {
        Player player = qPlayer.getPlayer();
        World world = instance.getTemplate().getWorld();
        if (world == null || !world.equals(player.getWorld())) {
            return;
        }

        InstanceTemplate template = instance.getTemplate();
        if (template.isEntitiesOnly()) {
            return; // Its blocks are the ones of the shared world
        }
        var level = ((CraftWorld) world).getHandle();
        Map<BlockPos, BlockState> updates = new LinkedHashMap<>();
        // A position without a stored block is air in the instance. It can only differ where the shared world is not air.
        for (int chunkX = template.getMinBlockX() >> 4; chunkX <= template.getMaxBlockX() >> 4; chunkX++) {
            for (int chunkZ = template.getMinBlockZ() >> 4; chunkZ <= template.getMaxBlockZ() >> 4; chunkZ++) {
                LevelChunk chunk = level.getChunkIfLoaded(chunkX, chunkZ);
                if (chunk == null) {
                    continue;
                }
                for (BlockPos pos : template.getBaseBlocksInChunk(chunkX, chunkZ).keySet()) {
                    addViewDifference(updates, instance, pos, chunk.getBlockState(pos), showInstance);
                }
                addPhysicalBlocks(updates, instance, chunk, showInstance);
            }
        }
        for (BlockPos pos : instance.getModifiedBlocks().keySet()) {
            LevelChunk chunk = level.getChunkIfLoaded(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk != null) {
                addViewDifference(updates, instance, pos, chunk.getBlockState(pos), showInstance);
            }
        }
        if (!updates.isEmpty()) {
            InstancePacketHelper.sendMultiBlockUpdate(player, updates);
        }
    }

    /** Compares the blocks of the shared world that stand in the template area. Usually there are none. */
    private void addPhysicalBlocks(Map<BlockPos, BlockState> updates, InstancedArea instance, LevelChunk chunk, boolean showInstance) {
        InstanceTemplate template = instance.getTemplate();
        int minX = Math.max(template.getMinBlockX(), chunk.getPos().getMinBlockX());
        int maxX = Math.min(template.getMaxBlockX(), chunk.getPos().getMaxBlockX());
        int minZ = Math.max(template.getMinBlockZ(), chunk.getPos().getMinBlockZ());
        int maxZ = Math.min(template.getMaxBlockZ(), chunk.getPos().getMaxBlockZ());
        int minY = Math.max(template.getMinBlockY(), chunk.getMinY());
        int maxY = Math.min(template.getMaxBlockY(), chunk.getMaxY());
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int sectionY = minY >> 4; sectionY <= maxY >> 4; sectionY++) {
            if (chunk.getSection(chunk.getSectionIndexFromSectionY(sectionY)).hasOnlyAir()) {
                continue;
            }
            for (int y = Math.max(minY, sectionY << 4); y <= Math.min(maxY, (sectionY << 4) + 15); y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    for (int x = minX; x <= maxX; x++) {
                        BlockState physical = chunk.getBlockState(cursor.set(x, y, z));
                        if (!physical.isAir()) {
                            addViewDifference(updates, instance, cursor.immutable(), physical, showInstance);
                        }
                    }
                }
            }
        }
    }

    private void addViewDifference(Map<BlockPos, BlockState> updates, InstancedArea instance, BlockPos pos, BlockState physical, boolean showInstance) {
        BlockState virtual = instance.getEffectiveBlockState(pos);
        if (virtual != null && !virtual.equals(physical)) {
            updates.put(pos, showInstance ? virtual : physical);
        }
    }

    /**
     * Sends a block update to a player.
     */
    private void sendBlockUpdate(QPlayer player, BlockPos pos, BlockState state) {
        InstancePacketHelper.sendBlockUpdate(player.getPlayer(), pos, state);
    }

    /**
     * Gets the character ID for a player.
     */
    private UUID getCharacterId(QPlayer player) {
        return plugin.getDatabaseManager().getCurrentCharacterId(player.getPlayer());
    }

    /**
     * Shows or hides a player and everyone else in their world to each other. Players see each other if they share an
     * instance or stand in the same place, be that an instance or the shared world.
     */
    void refreshPlayerVisibility(QPlayer qPlayer) {
        Player player = qPlayer.getPlayer();
        InstancedArea instance = playerInstances.get(qPlayer);
        InstancedArea occupied = getOccupiedInstance(qPlayer);
        for (Player otherPlayer : player.getWorld().getPlayers()) {
            if (otherPlayer.equals(player)) {
                continue;
            }
            QPlayer other = plugin.getDatabaseManager().getCurrentPlayer(otherPlayer);
            boolean visible = other == null
                    ? occupied == null
                    : occupied == getOccupiedInstance(other) || instance != null && instance == playerInstances.get(other);
            if (visible) {
                player.showEntity(plugin, otherPlayer);
                otherPlayer.showEntity(plugin, player);
            } else {
                player.hideEntity(plugin, otherPlayer);
                otherPlayer.hideEntity(plugin, player);
            }
        }
    }

    /**
     * Shutdown cleanup - save all instances.
     */
    public void shutdown() {
        if (closed) return;
        closed = true;
        // Cancel auto-save task
        if (autoSaveTaskId != -1) {
            plugin.getServer().getScheduler().cancelTask(autoSaveTaskId);
            autoSaveTaskId = -1;
        }

        QuestsXL.log("Saving all instances...");
        CompletableFuture<?>[] saves = activeInstances.values().stream()
                .map(this::saveInstance)
                .toArray(CompletableFuture[]::new);
        CompletableFuture<Void> allSaves = CompletableFuture.allOf(saves);
        long timeoutMillis = Math.max(0L, plugin.getConfig().getLong("instances.shutdownSaveTimeoutMillis", 5000L));
        try {
            allSaves.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException exception) {
            long unfinished = java.util.Arrays.stream(saves).filter(save -> !save.isDone()).count();
            QuestsXL.log("Instance shutdown save timed out after " + timeoutMillis + " ms; continuing with "
                    + unfinished + " unfinished save(s).");
        } catch (ExecutionException exception) {
            QuestsXL.log("One or more instance shutdown saves failed: " + exception.getCause().getMessage());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            QuestsXL.log("Interrupted while waiting for instance shutdown saves; continuing shutdown.");
        }
        var previousMemberships = new java.util.ArrayList<>(playerInstances.entrySet());
        outsideArea.clear();
        previousMemberships.forEach(entry -> {
            playerInstances.remove(entry.getKey(), entry.getValue());
            sendRealWorldView(entry.getKey(), entry.getValue());
        });
        previousMemberships.forEach(entry -> refreshPlayerVisibility(entry.getKey()));
        activeInstances.values().forEach(dropService::removePhysicalDrops);
        activeInstances.clear();
        persistentInstances.clear();
    }

    /**
     * Starts the auto-save task that periodically saves dirty instances.
     */
    private void startAutoSaveTask() {
        autoSaveTaskId = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            int savedCount = 0;

            for (InstancedArea instance : activeInstances.values()) {
                if (instance.isDirty() || !instance.getDrops().isEmpty() || instance.isEmpty()) {
                    saveInstance(instance).exceptionally(e -> {
                        QuestsXL.log("[InstanceManager] Auto-save failed for instance '" + instance.getId() + "': " + e.getMessage());
                        return null;
                    });
                    savedCount++;
                }
            }

            if (savedCount > 0) {
                int saved = savedCount;
                QuestsXL.debug(() -> "[InstanceManager] Auto-save: saving " + saved + " dirty instance(s)");
            }
        }, 600L, 600L).getTaskId();

        QuestsXL.log("[InstanceManager] Auto-save task started (every 30 seconds)");
    }
}

