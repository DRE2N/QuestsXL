package de.erethon.questsxl;

import com.sk89q.worldedit.bukkit.WorldEditPlugin;
import de.erethon.bedrock.compatibility.Internals;
import de.erethon.bedrock.database.BedrockDBConnection;
import de.erethon.bedrock.plugin.EPlugin;
import de.erethon.bedrock.plugin.EPluginSettings;
import de.erethon.hephaestus.Hephaestus;
import de.erethon.hephaestus.blocks.HBlockLibrary;
import de.erethon.hephaestus.items.HItemLibrary;
import de.erethon.hephaestus.jobs.JobDatabaseManager;
import de.erethon.questsxl.animation.AnimationManager;
import de.erethon.questsxl.animation.CutsceneRecovery;
import de.erethon.questsxl.animation.CutsceneOverlay;
import de.erethon.questsxl.command.QCommandCache;
import de.erethon.questsxl.common.CommonMessages;
import de.erethon.questsxl.common.script.MacroRegistry;
import de.erethon.questsxl.common.script.QMessageHandler;
import de.erethon.questsxl.common.QRegistries;
import de.erethon.questsxl.common.QRegistry;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.doc.AuthoringAssets;
import de.erethon.questsxl.common.doc.RuntimeDocGenerator;
import de.erethon.questsxl.common.data.QDatabaseManager;
import de.erethon.questsxl.content.ContentState;
import de.erethon.questsxl.content.PublishResult;
import de.erethon.questsxl.dialogue.QDialogueManager;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.global.GlobalObjectives;
import de.erethon.questsxl.integration.AergiaIntegration;
import de.erethon.questsxl.location.NamedLocationChangedEvent;
import de.erethon.questsxl.location.NamedLocationRegistry;
import de.erethon.questsxl.livingworld.instancing.BlockCollectionManager;
import de.erethon.questsxl.livingworld.instancing.InstanceManager;
import de.erethon.questsxl.livingworld.instancing.apartment.ApartmentService;
import de.erethon.questsxl.livingworld.instancing.apartment.ApartmentSignListener;
import de.erethon.questsxl.livingworld.instancing.apartment.TychePaymentHandler;
import de.erethon.questsxl.livingworld.interaction.InteractionManager;
import de.erethon.questsxl.listener.PlayerListener;
import de.erethon.questsxl.listener.PlayerPlacedBlockTracker;
import de.erethon.questsxl.listener.PluginListener;
import de.erethon.questsxl.livingworld.AutoTrackingManager;
import de.erethon.questsxl.livingworld.Exploration;
import de.erethon.questsxl.livingworld.ExplorationManager;
import de.erethon.questsxl.livingworld.LootChestManager;
import de.erethon.questsxl.livingworld.QEventManager;
import de.erethon.questsxl.component.objective.event.ObjectiveEventManager;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.MarkOffers;
import de.erethon.questsxl.quest.PendingRewards;
import de.erethon.questsxl.quest.PeriodicQuestManager;
import de.erethon.questsxl.quest.QuestManager;
import de.erethon.questsxl.quest.WardrobeOffers;
import de.erethon.questsxl.runtime.MainThreadExecutor;
import de.erethon.questsxl.scenery.SceneryLibrary;
import de.erethon.questsxl.livingworld.region.QRegionManager;
import de.erethon.questsxl.livingworld.region.RegionInstanceService;
import de.erethon.questsxl.livingworld.respawn.RespawnPointManager;
import de.erethon.questsxl.livingworld.respawn.TravelSettings;
import de.erethon.questsxl.livingworld.respawn.WaypointDisplays;
import de.erethon.questsxl.livingworld.respawn.WaypointTravel;
import de.erethon.questsxl.livingworld.worldpoints.WorldPointsManager;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

public final class QuestsXL extends EPlugin {

    private static QuestsXL plugin;
    public static String ERROR = "<dark_gray>[<red><bold>!<!bold><dark_gray>]<gray> ";
    public static String EXPLORATION = "<dark_gray>[<yellow>\uD83E\uDDED<dark_gray>]<gray> ";

    private static final Duration SHUTDOWN_SAVE_TIMEOUT = Duration.ofSeconds(15);
    private static final int MAX_ERRORS = 1000;

    public static File ANIMATIONS;
    public static File QUESTS;
    public static File EVENTS;
    public static File PLAYERS;
    public static File REGIONS;
    public static File RESPAWNS;
    public static File EXPLORABLES;
    public static File EXPLORATION_SETS;
    public static File LOCATIONS;
    public static File GLOBAL_OBJ;
    public static File IBCS;
    public static File SCENERY;
    public static File SCHEMATICS;
    public static File DIALOGUES;
    public static File INTERACTIONS;
    public static File PERIODIC_QUESTS;
    public static File WORLD_POINTS;
    public static File MACROS;

    private final QMessageHandler messageHandler = new QMessageHandler();

    MacroRegistry macroRegistry;
    private QDatabaseManager databaseManager;
    private PendingRewards pendingRewards;
    private WardrobeOffers wardrobeOffers;
    RespawnPointManager respawnPointManager;
    private WaypointDisplays waypointDisplays;
    private QuestManager questManager;
    private QEventManager eventManager;
    private QRegionManager regionManager;
    private AnimationManager animationManager;
    private SceneryLibrary sceneryLibrary;
    private CutsceneRecovery cutsceneRecovery;
    private boolean cutsceneRecoveryRegistered;
    private BlockCollectionManager blockCollectionManager;
    private InstanceManager instanceManager;
    private ApartmentService apartmentService;
    private QDialogueManager dialogueManager;
    private QCommandCache commandCache;
    GlobalObjectives globalObjectives;
    private PlayerListener playerListener;
    private final PlayerPlacedBlockTracker playerPlacedBlockTracker = new PlayerPlacedBlockTracker();
    private Exploration exploration;
    private ExplorationManager explorationManager;
    private WorldPointsManager worldPointsManager;
    private ObjectiveEventManager objectiveEventManager;
    private AutoTrackingManager autoTrackingManager;
    private LootChestManager lootChestManager;
    private InteractionManager interactionManager;
    private de.erethon.questsxl.livingworld.NpcHighlights npcHighlights;
    private PeriodicQuestManager periodicQuestManager;
    private NamedLocationRegistry namedLocationRegistry;

    private Object aergiaScoreboardHandle;
    private de.erethon.questsxl.listener.TutorialListener tutorialListener;

    private final Map<String, Integer> scores = new HashMap<>();
    /** The first errors since the last load, the cause of the others is usually among them. */
    private final List<FriendlyError> errors = new ArrayList<>() {
        @Override
        public boolean add(FriendlyError error) {
            reportedErrors++;
            return size() < MAX_ERRORS && super.add(error);
        }
    };
    /** Counts on when the list is full or cleared. */
    private int reportedErrors;
    private final Set<String> reportedProblems = ConcurrentHashMap.newKeySet();
    private boolean showStacktraces = true;
    private static volatile boolean debug;
    private int documentedComponents = -1;

    private boolean internalReload = false;
    private volatile boolean coreLoaded = false;
    private volatile de.erethon.questsxl.content.ContentSnapshot activeContentSnapshot;
    /** What the running content was made of, null if it could not be read completely. */
    private ContentState activeContent;
    /** Grows with everything that changes the running content. */
    private int contentVersion;
    private final Set<String> waitingForFullReload = new LinkedHashSet<>();
    private PublishResult lastPublish = PublishResult.empty(true);

    private Plugin aergia;

    private WorldEditPlugin worldEditPlugin;
    private Hephaestus hephaestus;

    public QuestsXL() {
        settings = EPluginSettings.builder()
                .internals(Internals.v1_19_R1)
                .forcePaper(true)
                .build();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        CutsceneOverlay.installPackFragment(this);
    }

    @Override
    public void onEnable() {
        try {
            enableSafely();
        } catch (Throwable failure) {
            String message = failure.getMessage() == null ? failure.toString() : failure.getMessage();
            getLogger().log(java.util.logging.Level.SEVERE,
                    "QuestsXL initialization failed. The plugin will remain enabled in diagnostic mode.", failure);
            try {
                errors.add(new FriendlyError("QXL-ENABLE-FAILED", "Plugin initialization failed", message,
                        "QuestsXL remains enabled; correct the cause and restart or reload." )
                        .addStacktrace(failure.getStackTrace()));
            } catch (Throwable diagnosticFailure) {
                getLogger().log(java.util.logging.Level.SEVERE,
                        "Could not record the initialization failure as a friendly diagnostic.", diagnosticFailure);
            }
        }
    }

    private void enableSafely() {
        super.onEnable();
        plugin = this;
        ensureCutsceneRecovery();
        ensureConfigDefaults();
        getServer().getPluginManager().registerEvents(new PluginListener(), this);
        // Check for dependencies
        Plugin installedAergia = getServer().getPluginManager().getPlugin("Aergia");
        if (installedAergia != null) {
            if (installedAergia.isEnabled()) {
                aergia = installedAergia;
            } else {
                getLogger().warning("Aergia is installed but unavailable. QuestsXL will continue without quest scoreboard integration.");
            }
        }
        if (getServer().getPluginManager().getPlugin("Hephaestus") != null) {
            hephaestus = (Hephaestus) getServer().getPluginManager().getPlugin("Hephaestus");
        }
        // Register the common messages. All other translations come from QComponents themselves
        new CommonMessages();
        // Initialize QRegistries
        QRegistries.init();

        // Now we can start loading content
        initFolder(getDataFolder());
        initFolder(QUESTS = new File(getDataFolder(), "quests"));
        initFolder(EVENTS = new File(getDataFolder(), "events"));
        initFolder(PLAYERS = new File(getDataFolder(), "players"));
        initFolder(ANIMATIONS = new File(getDataFolder(), "animations"));
        initFolder(IBCS = new File(getDataFolder(), "blocks"));
        initFolder(SCENERY = new File(getDataFolder(), "scenery"));
        initFolder(SCHEMATICS = new File(getDataFolder(), "schematics"));
        initFolder(DIALOGUES = new File(getDataFolder(), "dialogues"));
        initFolder(INTERACTIONS = new File(getDataFolder(), "interactions"));
        initFolder(MACROS = new File(getDataFolder(), "macros"));

        initFile(REGIONS = new File(getDataFolder(), "regions.yml"));
        initFile(RESPAWNS = new File(getDataFolder(), "respawnPoints.yml"));
        initFile(EXPLORABLES = new File(getDataFolder(), "explorables.yml"));
        initFile(EXPLORATION_SETS = new File(getDataFolder(), "explorationSets.yml"));
        initFile(LOCATIONS = new File(getDataFolder(), "locations.yml"));
        initFile(GLOBAL_OBJ = new File(getDataFolder(), "globalObjectives.yml"));
        initFile(PERIODIC_QUESTS = new File(getDataFolder(), "periodicQuests.yml"));
        initFile(WORLD_POINTS = new File(getDataFolder(), "worldPoints.yml"));
        YamlConfiguration environmentConfig = YamlConfiguration.loadConfiguration(new File(Bukkit.getWorldContainer(), "environment.yml"));
        try {
            BedrockDBConnection connection = new BedrockDBConnection(environmentConfig.getString("dbUrl"),
                    environmentConfig.getString("dbUser"),
                    environmentConfig.getString("dbPassword"),
                    "org.postgresql.ds.PGSimpleDataSource");
            databaseManager = new QDatabaseManager(connection);
            databaseManager.getInitializationFuture().join();
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to connect to the QuestsXL database", exception);
        }
        scores.putAll(databaseManager.getWorldStateDao().getGlobalScores());
        pendingRewards = new PendingRewards(this, databaseManager);
        if (isHephaestusEnabled()) MarkOffers.register(wardrobeOffers = new WardrobeOffers());
        sceneryLibrary = new SceneryLibrary(SCENERY);
        AuthoringAssets.register("qxl.scenery", () -> sceneryLibrary.all().stream()
                .map(scenery -> new AuthoringAssets.Option(scenery.id(), Character.toUpperCase(scenery.id().charAt(0)) + scenery.id().substring(1).replace('_', ' ') + (scenery.isModel() ? " (model)" : ""))).toList());
        namedLocationRegistry = new NamedLocationRegistry(LOCATIONS, getLogger()::warning,
                (locationId, deleted) -> getServer().getPluginManager().callEvent(
                        new NamedLocationChangedEvent(locationId, deleted, !Bukkit.isPrimaryThread())));
        exploration = new Exploration();
    }

    private void ensureConfigDefaults() {
        saveDefaultConfig();
        FileConfiguration config = getConfig();
        config.addDefault("apartments.rentCost", 1);
        config.addDefault("apartments.rentDurationMinutes", 1440L);
        config.addDefault("instances.shutdownSaveTimeoutMillis", 5000L);
        config.addDefault("dialogues.backgroundBlur", true);
        config.addDefault("eventRewards.leftShare", 50);
        config.addDefault("eventRewards.leftExpiryDays", 14);
        config.addDefault("waypointTravel.enabled", TravelSettings.DEFAULTS.enabled());
        config.addDefault("waypointTravel.baseFee", TravelSettings.DEFAULTS.baseFee());
        config.addDefault("waypointTravel.feePerHundredBlocks", TravelSettings.DEFAULTS.feePerHundredBlocks());
        config.addDefault("waypointTravel.maxFee", TravelSettings.DEFAULTS.maxFee());
        config.addDefault("waypointTravel.channelSeconds", TravelSettings.DEFAULTS.channelSeconds());
        config.addDefault("debug", false);
        config.options().copyDefaults(true);
        saveConfig();
        reloadConfig();
        debug = getConfig().getBoolean("debug", false);
    }

    public void initFolder(File folder) {
        if (!folder.exists()) {
            folder.mkdir();
        }
    }

    private void initFile(File file) {
        if (!file.exists()) {
            try {
                file.createNewFile();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    /**
     * Registers a component to a registry
     * @param registry
     * @param id
     * @param supplier
     */
    public void registerComponent(QRegistry<?> registry, String id, Supplier supplier) {
        registry.register(id, supplier);
        if (registry.isValid(id)) getLogger().fine("Registered component " + id);
    }

    // Notably, this is only called on reload and in the ServerLoadEvent (the "Done" message on startup). This is to allow other
    // plugins to load their components before QuestsXL loads the content that uses them.
    public void loadCore() {
        try {
            ContentState content = ContentState.read(getDataFolder().toPath());
            var compilation = content.compilation();
            if (!compilation.valid()) {
                int errorCount = 0;
                for (var diagnostic : compilation.diagnostics()) {
                    if (diagnostic.severity() != de.erethon.questsxl.content.DiagnosticSeverity.ERROR) continue;
                    errors.add(validationError(diagnostic));
                    errorCount++;
                }
                getLogger().warning("Content validation found " + errorCount + " errors. Continuing with tolerant per-content loading.");
            }
            activateCore(compilation.snapshot().orElse(null));
            rememberActive(content);
        } catch (Throwable failure) {
            String message = failure.getMessage() == null ? failure.toString() : failure.getMessage();
            errors.add(new FriendlyError("QXL-ACTIVATION-FAILED", "Content activation failed", message,
                    getDataFolder().getAbsolutePath()).addStacktrace(failure.getStackTrace()));
            getLogger().log(java.util.logging.Level.SEVERE,
                    "QuestsXL core loading failed. The plugin remains enabled so diagnostics and Hermes stay available.",
                    failure);
        }
    }

    private void activateCore(de.erethon.questsxl.content.ContentSnapshot snapshot) {
        ensureCutsceneRecovery();
        sceneryLibrary.reload();
        namedLocationRegistry.reload();
        namedLocationRegistry.clearReferences();
        // Load global macros first — quests and events will use them during load
        macroRegistry = new MacroRegistry();
        macroRegistry.loadFromDirectory(MACROS);

        respawnPointManager = new RespawnPointManager(RESPAWNS);
        regionManager = new QRegionManager(REGIONS);
        blockCollectionManager = new BlockCollectionManager(IBCS);
        animationManager = new AnimationManager(ANIMATIONS);

        // Initialize instance manager
        instanceManager = new InstanceManager(this);
        instanceManager.initialize();
        QuestsXL.log("Instance manager initialized");

        apartmentService = new ApartmentService(this, instanceManager);
        apartmentService.setPaymentHandler(new TychePaymentHandler()); // let's hope this works for dependency reasons
        getServer().getPluginManager().registerEvents(new ApartmentSignListener(this, apartmentService, instanceManager), this);
        QuestsXL.log("Apartment service initialized");

        // Initialize region instance service
        RegionInstanceService regionInstanceService = new RegionInstanceService(this, instanceManager, regionManager);
        regionManager.setInstanceService(regionInstanceService);
        QuestsXL.log("Region instance service initialized");

        questManager = new QuestManager(); // Load after sync
        if (eventManager != null) {
            eventManager.shutdown();
        }
        eventManager = new QEventManager();
        dialogueManager = new QDialogueManager(DIALOGUES);
        objectiveEventManager = new ObjectiveEventManager(this);
        getServer().getPluginManager().registerEvents(playerPlacedBlockTracker, this);
        try {
            QuestsXL.log("Loading global objectives...");
            globalObjectives = new GlobalObjectives(GLOBAL_OBJ);
        } catch (Exception e) {
            errors.add(new FriendlyError("Global", "Failed to load global objectives", e.getMessage(), "Schaue im Stacktrace nach dem Fehler.").addStacktrace(e.getStackTrace()));
        }
        commandCache = new QCommandCache(this);
        commandCache.register(this);
        setCommandCache(commandCache);

        playerListener = new PlayerListener();

        getServer().getPluginManager().registerEvents(playerListener, this);
        getServer().getPluginManager().registerEvents(tutorialListener = new de.erethon.questsxl.listener.TutorialListener(this), this);
        getServer().getPluginManager().registerEvents(new de.erethon.questsxl.listener.EventSupportListener(this), this);
        for (Player onlinePlayer : Bukkit.getOnlinePlayers()) {
            playerListener.injectPacketHandlers(onlinePlayer);
        }

        if (isAergiaEnabled()) {
            try {
                aergiaScoreboardHandle = AergiaIntegration.replaceScoreboard(aergia, aergiaScoreboardHandle);
            } catch (LinkageError | RuntimeException failure) {
                aergiaScoreboardHandle = null;
                getLogger().log(java.util.logging.Level.WARNING,
                        "Aergia quest scoreboard integration is unavailable. QuestsXL core will continue without it.",
                        failure);
            }
        }
        QuestsXL.log("Loading QComponents...");
        dialogueManager.load();
        questManager.load();
        eventManager.load(EVENTS);

        // Initialize automatic tracking manager
        autoTrackingManager = new AutoTrackingManager(this);
        QuestsXL.log("Automatic tracking manager initialized");

        // Initialize exploration manager
        QuestsXL.log("Loading exploration data...");
        explorationManager = new ExplorationManager(EXPLORABLES, EXPLORATION_SETS);
        QuestsXL.log("Exploration manager initialized");

        QuestsXL.log("Loading watchtowers and courses...");
        worldPointsManager = new WorldPointsManager(this, WORLD_POINTS);

        // Initialize loot chest manager
        QuestsXL.log("Loading loot chest system...");
        lootChestManager = new LootChestManager(this);
        QuestsXL.log("Loot chest manager initialized");

        // Register loot chest listener
        getServer().getPluginManager().registerEvents(new de.erethon.questsxl.listener.LootChestListener(this), this);

        // Initialize interaction manager
        QuestsXL.log("Loading world interactions...");
        interactionManager = new InteractionManager(this);
        interactionManager.loadInteractions(INTERACTIONS);
        QuestsXL.log("Interaction manager initialized");
        npcHighlights = new de.erethon.questsxl.livingworld.NpcHighlights(this);

        // Initialize periodic quest manager
        QuestsXL.log("Loading periodic quests...");
        periodicQuestManager = new PeriodicQuestManager(this, PERIODIC_QUESTS);
        QuestsXL.log("Periodic quest manager initialized");

        waypointDisplays = new WaypointDisplays(this);
        getServer().getPluginManager().registerEvents(new WaypointTravel(this), this);

        generateDocs();
        activeContentSnapshot = snapshot;
        activeContent = null;
        contentVersion++;
        waitingForFullReload.clear();
        lastPublish = PublishResult.empty(true);
        coreLoaded = true;
    }

    private void rememberActive(ContentState content) {
        activeContent = content.compilation().snapshot().isPresent() ? content : null;
    }

    /** The docs describe the registered components, so a reload of the content only writes them again if a plugin has added some. */
    private void generateDocs() {
        int components = QRegistries.ACTIONS.getEntries().size() + QRegistries.OBJECTIVES.getEntries().size() + QRegistries.CONDITIONS.getEntries().size();
        if (components == documentedComponents) return;
        documentedComponents = components;
        QuestsXL.log("Generating documentation...");
        Path docPath = getDataFolder().toPath().resolve("docs");
        if (!docPath.toFile().exists()) {
            docPath.toFile().mkdirs();
        }
        RuntimeDocGenerator docGen = new RuntimeDocGenerator(this, docPath);
        try {
            docGen.generate();
        } catch (Exception e) {
            errors.add(new FriendlyError("Docs", "Failed to generate runtime documentation", e.getMessage(), "Schaue im Stacktrace nach dem Fehler.").addStacktrace(e.getStackTrace()));
        }
    }

    @Override
    public void onDisable() {
        try {
            stopCore();
        } finally {
            // Later than everything that saves something, even if one part failed to stop
            if (!internalReload && databaseManager != null) {
                try {
                    if (wardrobeOffers != null) wardrobeOffers.finish();
                } finally {
                    databaseManager.finishWrites(SHUTDOWN_SAVE_TIMEOUT);
                }
            }
        }
    }

    private void stopCore() {
        coreLoaded = false;
        if (dialogueManager != null && databaseManager != null) {
            dialogueManager.shutdown();
        }
        if (animationManager != null) {
            animationManager.shutdown();
        }
        if (waypointDisplays != null) {
            waypointDisplays.shutdown();
            waypointDisplays = null;
        }
        // Shutdown instance manager
        if (instanceManager != null) {
            instanceManager.shutdown();
        }
        if (npcHighlights != null) {
            npcHighlights.shutdown();
        }
        // Shutdown interaction manager
        if (interactionManager != null) {
            interactionManager.shutdown();
        }
        // Shutdown periodic quest manager
        if (periodicQuestManager != null) {
            periodicQuestManager.shutdown();
        }
        if (worldPointsManager != null) {
            worldPointsManager.shutdown();
        }
        if (autoTrackingManager != null) {
            autoTrackingManager.shutdown();
        }
        if (regionManager != null) {
            regionManager.shutdown();
        }
        if (eventManager != null) {
            eventManager.shutdown();
        }
        if (objectiveEventManager != null) {
            objectiveEventManager.unregisterAll();
        }
        // A reload activates files that have just been validated and published.
        // Never write the previous in-memory representation over those files.
        if (!internalReload) {
            // Published files that are not in use yet must stay as they are, too
            boolean upToDate = lastPublish.applied() && waitingForFullReload.isEmpty();
            if (upToDate) {
                if (regionManager != null) regionManager.save();
                if (blockCollectionManager != null) blockCollectionManager.save();
                if (animationManager != null) animationManager.save();
            }
            if (databaseManager != null) {
                for (QPlayer qPlayer : databaseManager.getPlayers()) {
                    qPlayer.saveToDatabase();
                }
            }
            if (upToDate && explorationManager != null) explorationManager.save();
        }
        // Bukkit normally performs this after a real plugin disable. QXL's
        // in-process reload calls this lifecycle method directly, so cancel all
        // remaining delayed actions/cutscenes as part of the same boundary.
        getServer().getScheduler().cancelTasks(this);
        HandlerList.unregisterAll(this);
        cutsceneRecoveryRegistered = false;
    }

    private void ensureCutsceneRecovery() {
        if (cutsceneRecoveryRegistered) return;
        if (cutsceneRecovery == null) cutsceneRecovery = new CutsceneRecovery(this);
        getServer().getPluginManager().registerEvents(cutsceneRecovery, this);
        cutsceneRecoveryRegistered = true;
        for (Player player : Bukkit.getOnlinePlayers()) {
            cutsceneRecovery.recover(player);
        }
    }

    public void addScore(String score, int amount) {
        setScore(score, scores.getOrDefault(score, 0) + amount);
    }

    public void removeScore(String score, int amount) {
        setScore(score, scores.getOrDefault(score, 0) - amount);
    }

    public void setScore(String score, int amount) {
        Integer before = scores.put(score, amount);
        if (databaseManager == null || before != null && before == amount) return;
        databaseManager.submitGlobalOperation("scores", () -> {
            databaseManager.getWorldStateDao().setGlobalScore(score, amount);
            return null;
        }).exceptionally(error -> {
            getLogger().log(java.util.logging.Level.WARNING, "Could not save the global score " + score, error);
            return null;
        });
    }

    public int getScore(String id) {
        return scores.getOrDefault(id, 0);
    }

    public QuestManager getQuestManager() {
        return questManager;
    }

    public QEventManager getEventManager() {
        return eventManager;
    }

    public static QuestsXL get() {
        return plugin;
    }

    public HItemLibrary getItemLibrary() {
        return hephaestus.getLibrary();
    }

    public HBlockLibrary getBlockLibrary() {
        return hephaestus.getBlockLibrary();
    }

    public JobDatabaseManager getJobDatabaseManager() {
        return hephaestus.getJobDatabaseManager();
    }

    public QRegionManager getRegionManager() {
        return regionManager;
    }

    public RespawnPointManager getRespawnPointManager() {
        return respawnPointManager;
    }

    /** Null until the content is loaded. */
    public WaypointDisplays getWaypointDisplays() {
        return waypointDisplays;
    }

    public BlockCollectionManager getBlockCollectionManager() {
        return blockCollectionManager;
    }

    public ApartmentService getApartmentService() {
        return apartmentService;
    }

    public InstanceManager getInstanceManager() {
        return instanceManager;
    }

    public AnimationManager getAnimationManager() {
        return animationManager;
    }

    public CutsceneRecovery getCutsceneRecovery() {
        return cutsceneRecovery;
    }

    public QDialogueManager getDialogueManager() {
        return dialogueManager;
    }

    public GlobalObjectives getGlobalObjectives() {
        return globalObjectives;
    }

    public Exploration getExploration() {
        return exploration;
    }

    public ObjectiveEventManager getObjectiveEventManager() {
        return objectiveEventManager;
    }

    public PlayerPlacedBlockTracker getPlayerPlacedBlockTracker() {
        return playerPlacedBlockTracker;
    }

    public PendingRewards getPendingRewards() {
        return pendingRewards;
    }

    public QDatabaseManager getDatabaseManager() {
       return databaseManager;
    }

    public NamedLocationRegistry getNamedLocationRegistry() {
        return namedLocationRegistry;
    }

    public MacroRegistry getMacroRegistry() {
        return macroRegistry;
    }
    public AutoTrackingManager getAutoTrackingManager() {
        return autoTrackingManager;
    }

    public WorldPointsManager getWorldPointsManager() {
        return worldPointsManager;
    }

    public ExplorationManager getExplorationManager() {
        return explorationManager;
    }

    public LootChestManager getLootChestManager() {
        return lootChestManager;
    }

    public InteractionManager getInteractionManager() {
        return interactionManager;
    }

    public SceneryLibrary getSceneryLibrary() {
        return sceneryLibrary;
    }

    public PeriodicQuestManager getPeriodicQuestManager() {
        return periodicQuestManager;
    }

    /**
     * Takes the content from the files and replaces only what has changed. Nothing changes if it has errors, see {@link
     * #getLastPublish} and {@link #getErrors}. Reads everything on the main thread, {@link #publish} does not.
     */
    public void reload() {
        if (!coreLoaded || activeContent == null) {
            reloadEverything();
            return;
        }
        try {
            apply(ContentState.read(getDataFolder().toPath()));
        } catch (IOException | RuntimeException exception) {
            failToRead(exception);
        }
    }

    /**
     * Like {@link #reload}, but reads and checks the files on another thread.
     *
     * @return completes on the main thread, so that one must not wait for it
     */
    public CompletableFuture<PublishResult> publish() {
        int version = contentVersion;
        Path root = getDataFolder().toPath();
        CompletableFuture<PublishResult> result = new CompletableFuture<>();
        CompletableFuture.supplyAsync(() -> {
            try {
                return ContentState.read(root);
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }).whenComplete((content, error) -> {
            MainThreadExecutor.submit(() -> {
                // Somebody else was faster, and maybe with newer files
                if (version != contentVersion) {
                    publish().whenComplete((later, failure) -> {
                        if (failure == null) result.complete(later);
                        else result.completeExceptionally(failure);
                    });
                    return;
                }
                if (error != null) failToRead(error);
                else if (!coreLoaded || activeContent == null) reloadEverything();
                else apply(content);
                result.complete(lastPublish);
            }).exceptionally(failure -> {
                result.completeExceptionally(failure);
                return null;
            });
        });
        return result;
    }

    public PublishResult getLastPublish() {
        return lastPublish;
    }

    private void failToRead(Throwable error) {
        addRuntimeError(new FriendlyError("QXL-VALIDATION-IO", "Could not read the content", error, getDataFolder().getAbsolutePath()));
        lastPublish = PublishResult.empty(false);
    }

    private void apply(ContentState content) {
        contentVersion++;
        errors.clear();
        reportedProblems.clear();
        for (var diagnostic : content.errors()) errors.add(validationError(diagnostic));
        ContentSwap swap = content.compilation().snapshot().isEmpty() ? null : new ContentSwap(this, activeContent, content);
        lastPublish = swap == null || swap.isBlocked(activeContent) ? PublishResult.empty(false) : swap.run();
        if (!lastPublish.applied()) {
            addRuntimeError(new FriendlyError("Content", "QXL-NOT-APPLIED", "Nothing was changed because of errors in the new content.", "The server goes on with the old content."));
            return;
        }
        rememberActive(content);
        activeContentSnapshot = content.compilation().snapshot().orElse(null);
        waitingForFullReload.addAll(lastPublish.needsFullReload());
        lastPublish = new PublishResult(true, lastPublish.added(), lastPublish.changed(), lastPublish.removed(), lastPublish.waiting(), List.copyOf(waitingForFullReload));
        if (!waitingForFullReload.isEmpty()) {
            addRuntimeError(new FriendlyError("Content", "QXL-FULL-RELOAD-NEEDED", String.join(", ", waitingForFullReload), "Everything else is in use. Run /qxl reload or restart."));
        }
        getLogger().info("New content: " + lastPublish.summary());
    }

    /** Starts all content anew. This ends running events, dialogues and cutscenes and loads the players again. */
    public void reloadEverything() {
        if (!coreLoaded) {
            loadCore();
            return;
        }
        ContentState content = null;
        de.erethon.questsxl.content.ContentSnapshot previousSnapshot = activeContentSnapshot;
        de.erethon.questsxl.content.ContentSnapshot nextSnapshot;
        errors.clear();
        reportedProblems.clear();
        try {
            content = ContentState.read(getDataFolder().toPath());
            var compilation = content.compilation();
            if (!compilation.valid()) {
                for (var diagnostic : compilation.diagnostics()) {
                    if (diagnostic.severity() != de.erethon.questsxl.content.DiagnosticSeverity.ERROR) continue;
                    errors.add(validationError(diagnostic));
                }
                getLogger().warning("QuestsXL content validation found errors; continuing reload with tolerant per-content loading.");
            }
            nextSnapshot = compilation.snapshot().orElse(null);
        } catch (java.io.IOException exception) {
            errors.add(new FriendlyError("QXL-VALIDATION-IO", "Content validation failed", exception.getMessage(),
                    getDataFolder().getAbsolutePath()));
            nextSnapshot = null;
        }
        if (objectiveEventManager != null) {
            objectiveEventManager.unregisterAll();
        }
        for (QPlayer qPlayer : databaseManager.getPlayers()) {
            qPlayer.saveToDatabase();
        }
        databaseManager.clearPlayers();
        internalReload = true;
        try {
            onDisable();
        } finally {
            internalReload = false;
        }
        try {
            activateCore(nextSnapshot);
            if (content != null) rememberActive(content);
        } catch (RuntimeException activationFailure) {
            errors.add(new FriendlyError("QXL-ACTIVATION-FAILED", "Content activation failed",
                    activationFailure.getMessage(), "The previous compiled content was restored.")
                    .addStacktrace(activationFailure.getStackTrace()));
            getLogger().log(java.util.logging.Level.SEVERE,
                    "Content activation failed; restoring the previous compiled snapshot.", activationFailure);
            restorePreviousSnapshot(previousSnapshot, nextSnapshot);
        }
        if (databaseManager != null) {
            for (org.bukkit.entity.Player player : Bukkit.getOnlinePlayers()) {
                databaseManager.getCurrentPlayer(player);
            }
        }
    }

    /**
     * With the line, so that an author does not have to search the file. Hermes reads the file from the part of the
     * location before the dash, so the line is in the text.
     */
    private static FriendlyError validationError(de.erethon.questsxl.content.ContentDiagnostic diagnostic) {
        String text = diagnostic.message() + (diagnostic.line() == null ? "" : " (line " + diagnostic.line() + ")");
        return new FriendlyError(diagnostic.source() + " - " + diagnostic.path(), diagnostic.code(), text,
                diagnostic.hint() == null ? "" : diagnostic.hint());
    }

    private void restorePreviousSnapshot(de.erethon.questsxl.content.ContentSnapshot previousSnapshot,
                                         de.erethon.questsxl.content.ContentSnapshot authoredSnapshot) {
        coreLoaded = false;
        internalReload = true;
        try {
            onDisable();
        } catch (RuntimeException cleanupFailure) {
            getLogger().log(java.util.logging.Level.SEVERE,
                    "Failed to completely clean up the rejected content runtime.", cleanupFailure);
        } finally {
            internalReload = false;
        }
        if (previousSnapshot == null) {
            getLogger().severe("No previous content snapshot is available; QuestsXL remains enabled without active content.");
            return;
        }

        Path root = getDataFolder().toPath();
        boolean restored = false;
        try {
            if (authoredSnapshot != null) {
                de.erethon.questsxl.content.ContentSnapshotFiles.replace(root, authoredSnapshot, previousSnapshot);
            } else {
                de.erethon.questsxl.content.ContentSnapshotFiles.replace(root, previousSnapshot, previousSnapshot);
            }
            activateCore(previousSnapshot);
            restored = true;
        } catch (IOException | RuntimeException restoreFailure) {
            errors.add(new FriendlyError("QXL-ACTIVATION-ROLLBACK-FAILED", "Content rollback failed",
                    restoreFailure.getMessage(), "A clean plugin restart is required.")
                    .addStacktrace(restoreFailure.getStackTrace()));
            getLogger().log(java.util.logging.Level.SEVERE,
                    "Could not restore the previous content runtime.", restoreFailure);
        } finally {
            if (authoredSnapshot != null) {
                try {
                    de.erethon.questsxl.content.ContentSnapshotFiles.replace(root, previousSnapshot, authoredSnapshot);
                } catch (IOException sourceRestoreFailure) {
                    errors.add(new FriendlyError("QXL-SOURCE-RESTORE-FAILED", "Published sources could not be restored",
                            sourceRestoreFailure.getMessage(), "Restore the content files from Hermes before restarting.")
                            .addStacktrace(sourceRestoreFailure.getStackTrace()));
                    getLogger().log(java.util.logging.Level.SEVERE,
                            "Could not put the newly authored content files back after rollback.", sourceRestoreFailure);
                }
            }
        }
        if (!restored) {
            activeContentSnapshot = null;
            coreLoaded = false;
            getLogger().severe("Content rollback failed; QuestsXL remains enabled without an active content snapshot.");
        }
    }

    public de.erethon.questsxl.content.ContentSnapshot getActiveContentSnapshot() {
        return activeContentSnapshot;
    }

    public boolean isWEEnabled() {
        return worldEditPlugin != null && worldEditPlugin.isEnabled();
    }

    public de.erethon.questsxl.listener.TutorialListener getTutorialListener() {
        return tutorialListener;
    }

    public boolean isAergiaEnabled() {
        return aergia != null && aergia.isEnabled();
    }

    public boolean isHephaestusEnabled() {
        return hephaestus != null;
    }

    public boolean isRunningPapyrus() {
        return Bukkit.getName().equalsIgnoreCase("Papyrus");
    }

    public List<FriendlyError> getErrors() {
        return errors;
    }

    int getReportedErrors() {
        return reportedErrors;
    }

    public void addRuntimeError(FriendlyError error) {
        errors.add(error);
    }

    /** For problems that come up again and again. An error writes to the log as soon as it is created, so ask before. */
    public boolean isFirstReport(String problem) {
        return reportedProblems.add(problem);
    }

    public void setShowStacktraces(boolean showStacktraces) {
        this.showStacktraces = showStacktraces;
    }

    public boolean isShowStacktraces() {
        return showStacktraces;
    }

    public void debug(String msg) {
        debug(() -> msg);
    }

    /** For what happens all the time while people play. Only written with "debug: true" in the config, and only then built. */
    public static void debug(Supplier<String> msg) {
        if (debug) log(msg.get());
    }

    public static void log(String msg) {
        plugin.getLogger().info(msg);
    }

    public void registerTranslation(QTranslatable translatable) {
        messageHandler.registerTranslation(translatable);
    }

    @Contract("_ -> new")
    public static @NotNull File getPlayerFile(@NotNull UUID uuid) {
        return new File(PLAYERS, uuid + ".yml");
    }

}
