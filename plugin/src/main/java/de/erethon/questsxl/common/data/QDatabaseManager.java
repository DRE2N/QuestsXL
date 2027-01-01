package de.erethon.questsxl.common.data;

import com.zaxxer.hikari.HikariDataSource;
import de.erethon.bedrock.database.BedrockDBConnection;
import de.erethon.bedrock.database.EDatabaseManager;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.DatabaseManager;
import de.erethon.hecate.data.HPlayer;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.Completable;
import de.erethon.questsxl.global.GlobalObjectives;
import de.erethon.questsxl.livingworld.instancing.InstanceDao;
import de.erethon.questsxl.livingworld.instancing.InstancePersistence;
import de.erethon.questsxl.livingworld.PlayerExplorer;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.livingworld.QEventDao;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.player.QPlayerDao;
import de.erethon.questsxl.player.QPlayerDao.ActiveQuestData;
import de.erethon.questsxl.player.QPlayerDao.CompletedQuestData;
import de.erethon.questsxl.player.QPlayerDao.ScoreData;
import de.erethon.questsxl.player.QPlayerDao.ObjectiveProgressData;
import de.erethon.questsxl.livingworld.QEventDao.EventObjectiveProgressData;
import de.erethon.questsxl.livingworld.QEventDao.EventStateData;
import de.erethon.questsxl.quest.ActiveQuest;
import de.erethon.questsxl.quest.PendingRewardDao;
import de.erethon.questsxl.quest.QQuest;
import de.erethon.questsxl.quest.QuestRestore;
import de.erethon.questsxl.runtime.KeyedOperationQueue;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jdbi.v3.core.Handle;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.function.Function;

public class QDatabaseManager extends EDatabaseManager {

    private final Hecate hecate;
    private final DatabaseManager hecateDatabaseManager;

    private final Map<UUID, QPlayer> uuidqPlayerMap = new ConcurrentHashMap<>();
    private final Map<UUID, QPlayer> minecraftUUIDtoQPlayerMap = new ConcurrentHashMap<>();
    private final KeyedOperationQueue<String> operations;

    private final QPlayerDao playerDao;
    private final QEventDao eventDao;
    private final WorldStateDao worldStateDao;
    private final PendingRewardDao pendingRewardDao;
    private final InstanceDao instanceDao;

    public QDatabaseManager(BedrockDBConnection connection) {
            super(connection, new ThreadPoolExecutor(2, 4, 60L, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.LinkedBlockingQueue<>()));
        hecate = Bukkit.getPluginManager().getPlugin("Hecate") instanceof Hecate ? (Hecate) Bukkit.getPluginManager().getPlugin("Hecate") : null;
        hecateDatabaseManager = hecate != null ? hecate.getDatabaseManager() : null;
        if (hecateDatabaseManager == null) {
            throw new IllegalStateException("Hecate database manager is not initialized.");
        }
        playerDao = getDao(QPlayerDao.class);
        eventDao = getDao(QEventDao.class);
        worldStateDao = getDao(WorldStateDao.class);
        pendingRewardDao = getDao(PendingRewardDao.class);
        instanceDao = getDao(InstanceDao.class);
        operations = new KeyedOperationQueue<>(asyncExecutor);
    }

    private CompletableFuture<Void> enqueueWrite(String key, Runnable write) {
        return operations.enqueue(key, write);
    }

    private <T> CompletableFuture<T> afterWrites(String key, java.util.function.Supplier<T> read) {
        return operations.afterPending(key, read);
    }

    private String eventKey(QEvent event) {
        return "event:" + event.getId();
    }

    private String characterKey(UUID characterId) {
        return "character:" + characterId;
    }

    public <T> CompletableFuture<T> submitCharacterOperation(UUID characterId, java.util.function.Supplier<T> operation) {
        return operations.enqueue(characterKey(characterId), operation);
    }

    public <T> CompletableFuture<T> submitGlobalOperation(String namespace, java.util.function.Supplier<T> operation) {
        return operations.enqueue("global:" + namespace, operation);
    }

    /**
     * Blocks until all queued writes are in the database and closes the connections. Called on the main thread when
     * the server stops, because the JVM exits right after and would drop them. If the time runs out, the connections
     * stay open so that the rest can still make it.
     */
    public void finishWrites(Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        boolean finished = operations.awaitPending(timeout);
        finished &= InstancePersistence.shutdown(Duration.ofNanos(Math.max(0, deadline - System.nanoTime())));
        if (!finished) {
            QuestsXL.get().getLogger().warning("Not all quest data was saved within " + timeout.toSeconds() + " seconds.");
            return;
        }
        ((ExecutorService) asyncExecutor).shutdown();
        // The inherited close() logs through the plugin instance that all plugins share. It is gone once one of them is disabled, like Tyche.
        if (dataSource instanceof HikariDataSource pool) pool.close();
    }

    @Override
    protected CompletableFuture<Void> initializeSchema() {
        return CompletableFuture.runAsync(() -> {
            try (var handle = jdbi.open()) {
                // First, create a schema version table if it doesn't exist
                handle.execute("""
                    CREATE TABLE IF NOT EXISTS q_schema_version (
                        version INTEGER NOT NULL,
                        applied_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                        PRIMARY KEY (version)
                    )
                """);
                int currentVersion = handle.createQuery("SELECT COALESCE(MAX(version), 0) FROM q_schema_version")
                    .mapTo(Integer.class)
                    .findOne()
                    .orElse(0);

                QuestsXL.log("Current database schema version: " + currentVersion);
                applyMigrations(handle, currentVersion);
                ensureInstanceColumns(handle);
                handle.execute("CREATE TABLE IF NOT EXISTS q_character_looted_chests (character_id UUID, chest_id VARCHAR(255), looted_at BIGINT, PRIMARY KEY (character_id, chest_id))");

            } catch (Exception e) {
                QuestsXL.log("Failed to initialize schema: " + e.getMessage());
                throw new IllegalStateException("Failed to initialize QuestsXL schema", e);
            }
        }, asyncExecutor);
    }

    private void ensureInstanceColumns(org.jdbi.v3.core.Handle handle) {
        boolean missingRentable = handle.createQuery("""
                SELECT NOT EXISTS (
                    SELECT 1 FROM information_schema.columns
                    WHERE table_schema = current_schema()
                      AND table_name = 'q_instance_templates'
                      AND column_name = 'rentable'
                )
                """).mapTo(Boolean.class).one();
        if (missingRentable) {
            QuestsXL.log("Repairing missing rentable column in q_instance_templates");
            handle.execute("ALTER TABLE q_instance_templates ADD COLUMN IF NOT EXISTS rentable BOOLEAN NOT NULL DEFAULT FALSE");
            handle.execute("""
                    UPDATE q_instance_templates SET rentable = TRUE
                    WHERE template_id IN (SELECT DISTINCT template_id FROM q_apartment_rentals)
                    """);
        }
        handle.execute("ALTER TABLE q_character_instances ADD COLUMN IF NOT EXISTS dropped_items BYTEA");
        handle.execute("ALTER TABLE q_instance_templates ADD COLUMN IF NOT EXISTS entities_only BOOLEAN NOT NULL DEFAULT FALSE");
    }

    private void applyMigrations(org.jdbi.v3.core.Handle handle, int currentVersion) {
        if (currentVersion == 0) {
            boolean hasExistingTables = false;
            try {
                var result = handle.createQuery("""
                    SELECT COUNT(*) FROM information_schema.tables 
                    WHERE table_name IN ('q_character_active_quests', 'q_character_completed_quests', 'q_character_scores', 'q_character_objectives')
                    AND table_schema = current_schema()
                """).mapTo(Integer.class).findOne().orElse(0);

                hasExistingTables = result > 0;

                if (hasExistingTables) {
                    QuestsXL.log("Detected existing QuestsXL tables. Marking as migrated to avoid conflicts.");
                    // Mark migration 1 as complete since tables already exist
                    handle.execute("INSERT INTO q_schema_version (version) VALUES (1)");
                    currentVersion = 1;
                }
            } catch (Exception e) {
                QuestsXL.log("Could not check for existing tables, proceeding with normal migration: " + e.getMessage());
            }
        }

        if (currentVersion < 1) {
            QuestsXL.log("Applying migration 1: Initial schema");
            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_character_active_quests (
                    character_id UUID NOT NULL,
                    quest_id VARCHAR(255) NOT NULL,
                    current_stage INTEGER NOT NULL DEFAULT 0,
                    started_at BIGINT NOT NULL,
                    PRIMARY KEY (character_id, quest_id),
                    FOREIGN KEY (character_id) REFERENCES Characters(character_id) ON DELETE CASCADE
                )
            """);

            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_character_completed_quests (
                    character_id UUID NOT NULL,
                    quest_id VARCHAR(255) NOT NULL,
                    completed_at BIGINT NOT NULL,
                    PRIMARY KEY (character_id, quest_id),
                    FOREIGN KEY (character_id) REFERENCES Characters(character_id) ON DELETE CASCADE
                )
            """);

            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_character_scores (
                    character_id UUID NOT NULL,
                    score_name VARCHAR(255) NOT NULL,
                    score_value INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (character_id, score_name),
                    FOREIGN KEY (character_id) REFERENCES Characters(character_id) ON DELETE CASCADE
                )
            """);

            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_character_exploration (
                    character_id UUID NOT NULL,
                    exploration_data TEXT NOT NULL,
                    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (character_id),
                    FOREIGN KEY (character_id) REFERENCES Characters(character_id) ON DELETE CASCADE
                )
            """);

            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_character_objectives (
                    character_id UUID NOT NULL,
                    completable_type VARCHAR(50) NOT NULL,
                    completable_id VARCHAR(255) NOT NULL,
                    stage_id INTEGER NOT NULL,
                    objective_id VARCHAR(255) NOT NULL,
                    objective_type VARCHAR(255) NOT NULL,
                    progress INTEGER NOT NULL DEFAULT 0,
                    completed BOOLEAN NOT NULL DEFAULT FALSE,
                    objective_data TEXT,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (character_id, completable_type, completable_id, stage_id, objective_id),
                    FOREIGN KEY (character_id) REFERENCES Characters(character_id) ON DELETE CASCADE
                )
            """);

            handle.execute("INSERT INTO q_schema_version (version) VALUES (1)");
            QuestsXL.log("Applied migration 1: Initial schema");
        }

        if (currentVersion < 2) {
            QuestsXL.log("Applying migration 2: Event tables");
            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_event_objectives (
                    event_id VARCHAR(255) NOT NULL,
                    stage_id INTEGER NOT NULL,
                    objective_id VARCHAR(255) NOT NULL,
                    objective_type VARCHAR(255) NOT NULL,
                    progress INTEGER NOT NULL DEFAULT 0,
                    completed BOOLEAN NOT NULL DEFAULT FALSE,
                    objective_data TEXT,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (event_id, stage_id, objective_id)
                )
            """);

            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_event_states (
                    event_id VARCHAR(255) NOT NULL,
                    state VARCHAR(50) NOT NULL DEFAULT 'NOT_STARTED',
                    current_stage_id INTEGER NOT NULL DEFAULT 0,
                    time_last_completed BIGINT NOT NULL DEFAULT 0,
                    scores TEXT,
                    event_participation TEXT,
                    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (event_id)
                )
            """);

            handle.execute("INSERT INTO q_schema_version (version) VALUES (2)");
            QuestsXL.log("Applied migration 2: Event tables");
        }

        if (currentVersion < 3) {
            QuestsXL.log("Applying migration 3: Periodic quest tables");
            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_periodic_quest_state (
                    id INTEGER PRIMARY KEY DEFAULT 1,
                    last_daily_reset BIGINT NOT NULL DEFAULT 0,
                    last_weekly_reset BIGINT NOT NULL DEFAULT 0,
                    active_daily_quests TEXT,
                    active_weekly_quests TEXT,
                    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    CHECK (id = 1)
                )
            """);

            handle.execute("""
                INSERT INTO q_periodic_quest_state (id, last_daily_reset, last_weekly_reset) 
                VALUES (1, 0, 0) 
                ON CONFLICT (id) DO NOTHING
            """);

            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_character_periodic_progress (
                    character_id UUID NOT NULL,
                    quest_type VARCHAR(10) NOT NULL,
                    quest_id VARCHAR(255) NOT NULL,
                    completed_at BIGINT NOT NULL,
                    bonus_claimed BOOLEAN NOT NULL DEFAULT FALSE,
                    PRIMARY KEY (character_id, quest_type, quest_id),
                    FOREIGN KEY (character_id) REFERENCES Characters(character_id) ON DELETE CASCADE,
                    CHECK (quest_type IN ('DAILY', 'WEEKLY'))
                )
            """);

            handle.execute("INSERT INTO q_schema_version (version) VALUES (3)");
            QuestsXL.log("Applied migration 3: Periodic quest tables");
        }

        if (currentVersion < 4) {
            QuestsXL.log("Applying migration 4: World interaction completion tracking");
            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_character_completed_interactions (
                    character_id UUID NOT NULL,
                    interaction_id VARCHAR(255) NOT NULL,
                    completed_at BIGINT NOT NULL,
                    PRIMARY KEY (character_id, interaction_id),
                    FOREIGN KEY (character_id) REFERENCES Characters(character_id) ON DELETE CASCADE
                )
            """);

            handle.execute("INSERT INTO q_schema_version (version) VALUES (4)");
            QuestsXL.log("Applied migration 4: World interaction completion tracking");
        }

        if (currentVersion < 5) {
            QuestsXL.log("Applying migration 5: Instance system tables");

            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_instance_templates (
                    template_id VARCHAR(255) PRIMARY KEY,
                    world_name VARCHAR(255) NOT NULL,
                    min_x INT NOT NULL,
                    min_y INT NOT NULL,
                    min_z INT NOT NULL,
                    max_x INT NOT NULL,
                    max_y INT NOT NULL,
                    max_z INT NOT NULL,
                    block_data BYTEA NOT NULL,
                    block_entities BYTEA,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
            """);

            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_character_instances (
                    character_id UUID NOT NULL,
                    template_id VARCHAR(255) NOT NULL,
                    modified_blocks BYTEA,
                    block_entities BYTEA,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (character_id, template_id),
                    FOREIGN KEY (character_id) REFERENCES Characters(character_id) ON DELETE CASCADE
                )
            """);

            handle.execute("INSERT INTO q_schema_version (version) VALUES (5)");
            QuestsXL.log("Applied migration 5: Instance system tables");
        }

        if (currentVersion < 6) {
            QuestsXL.log("Applying migration 6: Apartment rentals");

            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_apartment_rentals (
                    character_id UUID NOT NULL,
                    template_id VARCHAR(255) NOT NULL,
                    expires_at TIMESTAMP NOT NULL,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (character_id, template_id),
                    FOREIGN KEY (character_id) REFERENCES Characters(character_id) ON DELETE CASCADE
                )
            """);

            handle.execute("INSERT INTO q_schema_version (version) VALUES (6)");
            QuestsXL.log("Applied migration 6: Apartment rentals");
        }

        if (currentVersion < 7) {
            QuestsXL.log("Applying migration 7: Apartment template chunks");

            handle.execute("""
                CREATE TABLE IF NOT EXISTS q_apartment_template_chunks (
                    template_id VARCHAR(255) NOT NULL,
                    world_name VARCHAR(255) NOT NULL,
                    chunk_x INT NOT NULL,
                    chunk_z INT NOT NULL,
                    PRIMARY KEY (template_id, world_name, chunk_x, chunk_z),
                    FOREIGN KEY (template_id) REFERENCES q_instance_templates(template_id) ON DELETE CASCADE
                )
            """);

            handle.execute("INSERT INTO q_schema_version (version) VALUES (7)");
            QuestsXL.log("Applied migration 7: Apartment template chunks");
        }

        if (currentVersion < 8) {
            QuestsXL.log("Applying migration 8: Reliable instance metadata and virtual drops");

            handle.execute("ALTER TABLE q_instance_templates ADD COLUMN IF NOT EXISTS rentable BOOLEAN NOT NULL DEFAULT FALSE");
            handle.execute("ALTER TABLE q_character_instances ADD COLUMN IF NOT EXISTS dropped_items BYTEA");
            handle.execute("""
                UPDATE q_instance_templates
                SET rentable = TRUE
                WHERE template_id IN (SELECT DISTINCT template_id FROM q_apartment_rentals)
            """);

            handle.execute("INSERT INTO q_schema_version (version) VALUES (8)");
            QuestsXL.log("Applied migration 8: Reliable instance metadata and virtual drops");
        }

        // Some databases already recorded version 9 before this column was added.
        if (currentVersion < 10) {
            handle.execute("ALTER TABLE q_character_active_quests ADD COLUMN IF NOT EXISTS stage_completed BOOLEAN NOT NULL DEFAULT FALSE");
            handle.execute("INSERT INTO q_schema_version (version) VALUES (10)");
        }

        if (currentVersion < 11) {
            QuestsXL.log("Applying migration 11: Room for the rerolls of periodic quests");
            handle.useTransaction(transaction -> {
                transaction.execute("ALTER TABLE q_character_periodic_progress ALTER COLUMN quest_type TYPE VARCHAR(32)");
                transaction.execute("ALTER TABLE q_character_periodic_progress DROP CONSTRAINT IF EXISTS q_character_periodic_progress_quest_type_check");
                transaction.execute("""
                    ALTER TABLE q_character_periodic_progress ADD CONSTRAINT q_character_periodic_progress_quest_type_check
                    CHECK (quest_type IN ('DAILY', 'WEEKLY', 'DAILY_REROLL', 'WEEKLY_REROLL'))
                """);
                transaction.execute("INSERT INTO q_schema_version (version) VALUES (11)");
            });
            QuestsXL.log("Applied migration 11: Room for the rerolls of periodic quests");
        }

        if (currentVersion < 12) {
            QuestsXL.log("Applying migration 12: World state, pending rewards and waiting actions");
            handle.useTransaction(transaction -> {
                transaction.execute("CREATE TABLE IF NOT EXISTS q_global_scores (score_name VARCHAR(255) PRIMARY KEY, score_value INTEGER NOT NULL)");
                transaction.execute("""
                    CREATE TABLE IF NOT EXISTS q_event_chain_state (
                        chain_id VARCHAR(255) PRIMARY KEY,
                        event_id VARCHAR(255) NOT NULL,
                        available_at BIGINT NOT NULL,
                        expires_at BIGINT NOT NULL
                    )
                """);
                PendingRewardDao rewards = transaction.attach(PendingRewardDao.class);
                rewards.createTable();
                rewards.createIndex();
                transaction.execute("ALTER TABLE q_character_active_quests ADD COLUMN IF NOT EXISTS held_actions TEXT");
                transaction.execute("INSERT INTO q_schema_version (version) VALUES (12)");
            });
            QuestsXL.log("Applied migration 12: World state, pending rewards and waiting actions");
        }

        QuestsXL.log("Database schema is up to date");
    }

    @Override
    protected void registerCustomMappers() {
        jdbi.registerRowMapper(ActiveQuestData.class, (rs, ctx) -> {
            return new ActiveQuestData(
                rs.getString("quest_id"),
                rs.getInt("current_stage"),
                rs.getLong("started_at"),
                rs.getBoolean("stage_completed"),
                rs.getString("held_actions")
            );
        });

        jdbi.registerRowMapper(CompletedQuestData.class, (rs, ctx) -> {
            return new CompletedQuestData(
                rs.getString("quest_id"),
                rs.getLong("completed_at")
            );
        });

        jdbi.registerRowMapper(ScoreData.class, (rs, ctx) -> {
            return new ScoreData(
                rs.getString("score_name"),
                rs.getInt("score_value")
            );
        });

        jdbi.registerRowMapper(ObjectiveProgressData.class, (rs, ctx) -> {
            return new ObjectiveProgressData(
                rs.getString("completable_type"),
                rs.getString("completable_id"),
                rs.getInt("stage_id"),
                rs.getString("objective_id"),
                rs.getString("objective_type"),
                rs.getInt("progress"),
                rs.getBoolean("completed"),
                rs.getString("objective_data")
            );
        });

        jdbi.registerRowMapper(QPlayerDao.PeriodicQuestProgressData.class, (rs, ctx) -> {
            return new QPlayerDao.PeriodicQuestProgressData(
                rs.getString("quest_id"),
                rs.getLong("completed_at"),
                rs.getBoolean("bonus_claimed")
            );
        });

        jdbi.registerRowMapper(EventObjectiveProgressData.class, (rs, ctx) -> {
            return new EventObjectiveProgressData(
                rs.getInt("stage_id"),
                rs.getString("objective_id"),
                rs.getString("objective_type"),
                rs.getInt("progress"),
                rs.getBoolean("completed"),
                rs.getString("objective_data")
            );
        });

        jdbi.registerRowMapper(EventStateData.class, (rs, ctx) -> {
            return new EventStateData(
                rs.getString("state"),
                rs.getInt("current_stage_id"),
                rs.getLong("time_last_completed"),
                rs.getString("scores"),
                rs.getString("event_participation")
            );
        });

        jdbi.registerRowMapper(QPlayerDao.SavedPart.class, (rs, ctx) -> new QPlayerDao.SavedPart(rs.getInt("stage_id"),
                rs.getString("objective_id"), rs.getInt("characters")));

        jdbi.registerRowMapper(WorldStateDao.ChainState.class, (rs, ctx) -> new WorldStateDao.ChainState(rs.getString("chain_id"),
                rs.getString("event_id"), rs.getLong("available_at"), rs.getLong("expires_at")));

        // Instance system row mappers
        jdbi.registerRowMapper(InstanceDao.TemplateData.class, (rs, ctx) -> {
            var data = new InstanceDao.TemplateData();
            data.worldName = rs.getString("world_name");
            data.minX = rs.getInt("min_x");
            data.minY = rs.getInt("min_y");
            data.minZ = rs.getInt("min_z");
            data.maxX = rs.getInt("max_x");
            data.maxY = rs.getInt("max_y");
            data.maxZ = rs.getInt("max_z");
            data.blockData = rs.getBytes("block_data");
            data.blockEntities = rs.getBytes("block_entities");
            data.rentable = rs.getBoolean("rentable");
            data.entitiesOnly = rs.getBoolean("entities_only");
            return data;
        });

        jdbi.registerRowMapper(InstanceDao.InstanceStateData.class, (rs, ctx) -> {
            var data = new InstanceDao.InstanceStateData();
            data.modifiedBlocks = rs.getBytes("modified_blocks");
            data.blockEntities = rs.getBytes("block_entities");
            return data;
        });

        jdbi.registerRowMapper(InstanceDao.TemplateChunk.class, (rs, ctx) -> {
            var data = new InstanceDao.TemplateChunk();
            data.templateId = rs.getString("template_id");
            data.worldName = rs.getString("world_name");
            data.chunkX = rs.getInt("chunk_x");
            data.chunkZ = rs.getInt("chunk_z");
            return data;
        });

        jdbi.registerRowMapper(InstanceDao.RentalRow.class, (rs, ctx) -> {
            var data = new InstanceDao.RentalRow();
            data.templateId = rs.getString("template_id");
            return data;
        });
    }

    /** Only for the objectives of players. Those of events begin anew with every run. */
    public CompletableFuture<Void> saveObjectiveProgress(ActiveObjective activeObjective) {
        if (!(activeObjective.getHolder() instanceof QPlayer player)) return CompletableFuture.completedFuture(null);
        UUID characterId = player.getCharacterId();
        String type = getCompletableType(activeObjective.getCompletable());
        String id = getCompletableId(activeObjective.getCompletable());
        QuestRestore.Progress saved = QuestRestore.capture(activeObjective);
        return enqueueWrite(characterKey(characterId), () -> playerDao.saveCharacterObjective(characterId, type, id, saved.stage(), saved.id(),
                saved.type(), saved.progress(), saved.completed(), saved.data()))
                .whenComplete((ignored, error) -> logCharacterWriteError(characterId, "objective " + saved.id() + " of " + id, error));
    }

    public CompletableFuture<Void> removeObjectiveProgress(ActiveObjective activeObjective) {
        if (!(activeObjective.getHolder() instanceof QPlayer player)) return CompletableFuture.completedFuture(null);
        UUID characterId = player.getCharacterId();
        String type = getCompletableType(activeObjective.getCompletable());
        String id = getCompletableId(activeObjective.getCompletable());
        int stage = activeObjective.getStage().getId();
        String objectiveId = QuestRestore.objectiveId(activeObjective.getObjective(), activeObjective.getStage());
        return enqueueWrite(characterKey(characterId), () -> playerDao.removeCharacterObjective(characterId, type, id, stage, objectiveId))
                .whenComplete((ignored, error) -> logCharacterWriteError(characterId, "objective " + objectiveId + " of " + id, error));
    }

    public CompletableFuture<Void> saveQuestStage(ActiveQuest quest) {
        QPlayer player = quest.getPlayer();
        UUID characterId = player.getCharacterId();
        String questId = quest.getQuest().getName();
        String type = getCompletableType(quest.getQuest());
        int stageId = quest.getCurrentStage().getId();
        boolean stageCompleted = quest.hasCompletedStage();
        long startedAt = player.getActiveQuests().get(quest);
        String held = quest.getHeld().toJson();
        List<QuestRestore.Progress> objectives = QuestRestore.capture(quest);
        return enqueueWrite(characterKey(characterId), () -> jdbi.useTransaction(handle -> {
            QPlayerDao dao = handle.attach(QPlayerDao.class);
            dao.saveActiveQuest(characterId, questId, stageId, startedAt, stageCompleted, held);
            dao.removeAllCharacterObjectivesForCompletable(characterId, type, questId);
            for (QuestRestore.Progress objective : objectives) {
                dao.saveCharacterObjective(characterId, type, questId, stageId, objective.id(),
                        objective.type(), objective.progress(), objective.completed(), objective.data());
            }
        })).whenComplete((ignored, error) -> logQuestWriteError(questId, error));
    }

    public void saveHeldActions(ActiveQuest quest) {
        UUID characterId = quest.getPlayer().getCharacterId();
        String questId = quest.getQuest().getName();
        String held = quest.getHeld().toJson();
        enqueueWrite(characterKey(characterId), () -> playerDao.saveHeldActions(held, characterId, questId))
                .whenComplete((ignored, error) -> logQuestWriteError(questId, error));
    }

    public CompletableFuture<Void> endQuest(UUID characterId, QQuest quest, Long completedAt) {
        String questId = quest.getName();
        String type = getCompletableType(quest);
        return enqueueWrite(characterKey(characterId), () -> jdbi.useTransaction(handle -> {
            QPlayerDao dao = handle.attach(QPlayerDao.class);
            dao.removeActiveQuest(characterId, questId);
            dao.removeAllCharacterObjectivesForCompletable(characterId, type, questId);
            if (completedAt != null) dao.addCompletedQuest(characterId, questId, completedAt);
        })).whenComplete((ignored, error) -> logQuestWriteError(questId, error));
    }

    /**
     * Completes a quest together with something else, all or nothing.
     *
     * @param together runs in the same transaction
     */
    public <T> CompletableFuture<T> completeQuest(UUID characterId, QQuest quest, long completedAt, Function<Handle, T> together) {
        String questId = quest.getName();
        String type = getCompletableType(quest);
        return submitCharacterOperation(characterId, () -> jdbi.inTransaction(handle -> {
            QPlayerDao dao = handle.attach(QPlayerDao.class);
            dao.removeActiveQuest(characterId, questId);
            dao.removeAllCharacterObjectivesForCompletable(characterId, type, questId);
            dao.addCompletedQuest(characterId, questId, completedAt);
            return together.apply(handle);
        })).whenComplete((ignored, error) -> logQuestWriteError(questId, error));
    }

    /** Removes every stored trace of the quest for this character, so it can be started fresh. */
    public CompletableFuture<Void> resetQuest(UUID characterId, QQuest quest) {
        String questId = quest.getName();
        String type = getCompletableType(quest);
        return enqueueWrite(characterKey(characterId), () -> jdbi.useTransaction(handle -> {
            QPlayerDao dao = handle.attach(QPlayerDao.class);
            dao.removeActiveQuest(characterId, questId);
            dao.removeAllCharacterObjectivesForCompletable(characterId, type, questId);
            dao.removeCompletedQuest(characterId, questId);
        })).whenComplete((ignored, error) -> logQuestWriteError(questId, error));
    }

    private void logQuestWriteError(String questId, Throwable error) {
        if (error != null) QuestsXL.log("Failed to save quest " + questId + ": " + error.getMessage());
    }

    public CompletableFuture<Void> savePlayerData(QPlayer qPlayer) {
        if (!qPlayer.isDataLoaded()) return CompletableFuture.completedFuture(null);
        UUID characterId = qPlayer.getCharacterId();
        Map<String, Integer> scores = Map.copyOf(qPlayer.getScores());
        String exploration = qPlayer.getExplorer() == null ? null : qPlayer.getExplorer().toJson().toString();
        SavedPlayerData saved = qPlayer.getSavedData();
        return enqueueWrite(characterKey(characterId), () -> {
            SavedPlayerData.Changes changes = saved.changes(scores, exploration);
            if (changes.isEmpty()) return;
            jdbi.useTransaction(handle -> {
                QPlayerDao dao = handle.attach(QPlayerDao.class);
                changes.scores().forEach((score, value) -> dao.setScore(characterId, score, value));
                if (changes.exploration() != null) dao.saveExplorationData(characterId, changes.exploration());
            });
            saved.set(scores, exploration);
        }).whenComplete((ignored, error) -> logCharacterWriteError(characterId, "scores and discoveries", error));
    }

    public CompletableFuture<Void> loadPlayerData(QPlayer qPlayer) {
        UUID characterId = qPlayer.getCharacterId();
        return afterWrites(characterKey(characterId), () -> {

            // Load basic data synchronously
            var activeQuests = playerDao.getActiveQuests(characterId);
            var completedQuests = playerDao.getCompletedQuests(characterId);
            var scores = playerDao.getScores(characterId);
            var explorationData = playerDao.getExplorationData(characterId);
            qPlayer.getSavedData().set(scores.stream().collect(java.util.stream.Collectors.toMap(
                    score -> score.scoreName, score -> score.scoreValue)), explorationData.orElse(null));
            var lootedChests = playerDao.getLootedChests(characterId);
            var completedInteractions = playerDao.getCompletedInteractions(characterId);
            var objectives = playerDao.getCharacterObjectives(characterId);

            return new Object[] { characterId, activeQuests, completedQuests, scores, explorationData, lootedChests, completedInteractions, objectives };
        }).thenCompose(data -> {
            if (data == null) {
                return CompletableFuture.completedFuture(null);
            }

            UUID loadedCharacterId = (UUID) data[0];
            var activeQuests = (java.util.List<ActiveQuestData>) data[1];
            var completedQuests = (java.util.List<CompletedQuestData>) data[2];
            var scores = (java.util.List<ScoreData>) data[3];
            var explorationData = (java.util.Optional<String>) data[4];
            var lootedChests = (java.util.List<String>) data[5];
            var completedInteractions = (java.util.List<String>) data[6];
            var objectives = (java.util.List<ObjectiveProgressData>) data[7];

            return de.erethon.questsxl.runtime.MainThreadExecutor.submit(() -> {
                if (qPlayer.isClosed()) return;
                qPlayer.getLootedChests().addAll(lootedChests);
                qPlayer.getCompletedInteractions().addAll(completedInteractions);
                for (var questData : completedQuests) {
                    var quest = QuestsXL.get().getQuestManager().getByName(questData.questId);
                    if (quest != null) {
                        qPlayer.getCompletedQuests().put(quest, questData.completedAt);
                    }
                }

                for (var scoreData : scores) {
                    qPlayer.getScores().put(scoreData.scoreName, scoreData.scoreValue);
                }

                PlayerExplorer restoredExplorer = new PlayerExplorer(qPlayer);
                if (explorationData.isPresent() && !explorationData.get().isEmpty()) {
                    try {
                        String jsonString = explorationData.get();
                        if (!jsonString.equals("JsonObject") && jsonString.startsWith("{") && jsonString.endsWith("}")) {
                            restoredExplorer = PlayerExplorer.fromJson(qPlayer,
                                    com.google.gson.JsonParser.parseString(jsonString).getAsJsonObject());
                        } else {
                            QuestsXL.log("Invalid exploration data format for character " + loadedCharacterId + ": " + jsonString);
                        }
                    } catch (Exception e) {
                        QuestsXL.log("Failed to load exploration data for character " + loadedCharacterId + ": " + e.getMessage());
                    }
                }
                qPlayer.setExplorer(restoredExplorer);

                for (var questData : activeQuests) {
                    var quest = QuestsXL.get().getQuestManager().getByName(questData.questId);
                    if (quest != null) {
                        Long completedAt = qPlayer.getCompletedQuests().get(quest);
                        if (completedAt != null && completedAt >= questData.startedAt) {
                            endQuest(loadedCharacterId, quest, null);
                            continue;
                        }
                        var activeQuest = new ActiveQuest(qPlayer, quest, questData.currentStage, questData.stageCompleted);
                        activeQuest.getHeld().load(questData.heldActions);
                        qPlayer.getActiveQuests().put(activeQuest, questData.startedAt);
                        QuestRestore.apply(activeQuest, objectives.stream()
                                .filter(saved -> saved.completableType.equals("QUEST") && saved.completableId.equalsIgnoreCase(quest.getName()))
                                .map(saved -> new QuestRestore.Progress(saved.stageId, saved.objectiveId, saved.objectiveType, saved.progress, saved.completed, saved.objectiveData))
                                .toList());
                    }
                }
            });
        });
    }

    public UUID getCurrentCharacterId(Player player) {
        if (hecateDatabaseManager == null) {
            return null;
        }
        var character = hecateDatabaseManager.getCurrentCharacter(player);
        return character != null ? character.getCharacterID() : null;
    }

    /** Looks up an existing character session without initializing it. Safe for packet threads. */
    public QPlayer getCachedCurrentPlayer(Player player) {
        UUID characterId = getCurrentCharacterId(player);
        QPlayer cached = characterId == null ? null : uuidqPlayerMap.get(characterId);
        return cached != null && cached.getPlayer() == player && !cached.isClosed() ? cached : null;
    }

    public QPlayer getCurrentPlayer(Player player) {
        QPlayer cached = getCachedCurrentPlayer(player);
        if (cached != null || !org.bukkit.Bukkit.isPrimaryThread() || !player.isOnline()) return cached;
        UUID characterId = getCurrentCharacterId(player);
        if (characterId == null) return null;

        for (QPlayer stale : uuidqPlayerMap.values()) {
            if (stale.getPlayer().getUniqueId().equals(player.getUniqueId())
                    && uuidqPlayerMap.remove(stale.getCharacterId(), stale)) {
                if (QuestsXL.get().getInteractionManager() != null) {
                    QuestsXL.get().getInteractionManager().onPlayerLeave(stale);
                }
                QuestsXL plugin = QuestsXL.get();
                try {
                    plugin.getEventManager().getEvents().forEach(event -> event.removePlayerOnDisconnect(stale));
                    if (plugin.getRegionManager().getInstanceService() != null) {
                        plugin.getRegionManager().getInstanceService().forceLeaveInstance(stale);
                    }
                    if (plugin.getInstanceManager() != null) plugin.getInstanceManager().leaveInstance(stale);
                    stale.saveToDatabase();
                } finally {
                    stale.close();
                }
            }
        }
        QPlayer newPlayer = new QPlayer(player, characterId);
        uuidqPlayerMap.put(characterId, newPlayer);
        return newPlayer;
    }

    public QPlayer getCurrentPlayerByUUID(UUID playerUUID) {
        HPlayer hPlayer = hecateDatabaseManager == null ? null : hecateDatabaseManager.getHPlayer(playerUUID);
        Player player = hPlayer == null ? null : hPlayer.getPlayer();
        return player == null ? null : getCachedCurrentPlayer(player);
    }

    /**
     * Removes the QPlayer from the cache when the player disconnects.
     * This ensures stale player references are not kept around.
     */
    public void removePlayer(Player player) {
        List<UUID> ownedCharacters = uuidqPlayerMap.entrySet().stream()
                .filter(entry -> entry.getValue().getPlayer() == player)
                .map(Map.Entry::getKey)
                .toList();
        for (UUID characterId : ownedCharacters) {
            QPlayer removed = uuidqPlayerMap.remove(characterId);
            if (removed != null) de.erethon.questsxl.runtime.MainThreadExecutor.execute(() -> {
                // Otherwise the interactions next to the player stay active with nobody there.
                if (QuestsXL.get().getInteractionManager() != null) QuestsXL.get().getInteractionManager().onPlayerLeave(removed);
                removed.close();
            });
        }
    }

    /**
     * Clears all QPlayers from the cache.
     * This should be called during plugin reload to ensure fresh player instances are created.
     */
    public void clearPlayers() {
        for (QPlayer player : uuidqPlayerMap.values()) {
            de.erethon.questsxl.runtime.MainThreadExecutor.execute(player::close);
        }
        uuidqPlayerMap.clear();
    }

    private String getCompletableType(Completable completable) {
        if (completable instanceof QQuest) {
            return "QUEST";
        } else if (completable instanceof QEvent) {
            return "EVENT";
        } else if (completable instanceof GlobalObjectives) {
            return "GLOBAL";
        }
        return "UNKNOWN";
    }

    private String getCompletableId(Completable completable) {
        if (completable instanceof QQuest quest) {
            return quest.getName();
        } else if (completable instanceof QEvent event) {
            return event.getId();
        } else if (completable instanceof GlobalObjectives) {
            return "global";
        }
        return "unknown";
    }

    public Set<QPlayer> getPlayers() {
        return new HashSet<>(uuidqPlayerMap.values());
    }

    public CompletableFuture<Void> saveEventState(QEvent event) {
        String eventId = event.getId();
        String state = event.getState().name();
        long completedAt = event.getTimeLastCompleted();
        return enqueueWrite(eventKey(event), () ->
                eventDao.saveEventState(eventId, state, 0, completedAt, "{}", "{}"))
                .whenComplete((ignored, error) -> {
                    if (error != null) QuestsXL.log("Failed to save event state for " + eventId + ": " + error.getMessage());
                });
    }

    public void loadEventState(QEvent event) {
        afterWrites(eventKey(event), () -> eventDao.getEventState(event.getId()))
                .whenComplete((saved, error) -> de.erethon.questsxl.runtime.MainThreadExecutor.execute(() -> {
                    var state = de.erethon.questsxl.livingworld.EventState.NOT_STARTED;
                    long completedAt = 0;
                    if (error != null) {
                        QuestsXL.log("Failed to load event state for " + event.getId() + ": " + error.getMessage());
                    } else if (saved.isPresent()) {
                        try {
                            state = de.erethon.questsxl.livingworld.EventState.valueOf(saved.get().state);
                            completedAt = saved.get().timeLastCompleted;
                        } catch (IllegalArgumentException exception) {
                            QuestsXL.log("Invalid saved state for event " + event.getId() + ": " + exception.getMessage());
                        }
                    }
                    event.restoreState(state, completedAt);
                }));
    }

    public QPlayer getLoadedCharacter(UUID characterId) {
        QPlayer player = uuidqPlayerMap.get(characterId);
        return player != null && !player.isClosed() && player.isDataLoaded() && player.getPlayer().isOnline()
                ? player : null;
    }

    public QPlayerDao getPlayerDao() {
        return playerDao;
    }

    /** For questions that belong to nobody in particular, so they do not wait for other operations. */
    public <T> CompletableFuture<T> read(java.util.function.Supplier<T> question) {
        return CompletableFuture.supplyAsync(question, asyncExecutor);
    }

    public WorldStateDao getWorldStateDao() {
        return worldStateDao;
    }

    public PendingRewardDao getPendingRewardDao() {
        return pendingRewardDao;
    }

    public InstanceDao getInstanceDao() {
        return instanceDao;
    }

    // World Interaction Completion Methods

    /**
     * Marks a world interaction as completed for a character
     * @param characterId The character UUID
     * @param interactionId The interaction ID
     */
    public void markInteractionCompleted(UUID characterId, String interactionId) {
        long completedAt = System.currentTimeMillis();
        enqueueWrite(characterKey(characterId), () -> playerDao.markInteractionCompleted(characterId, interactionId, completedAt))
                .whenComplete((ignored, error) -> logCharacterWriteError(characterId, "interaction " + interactionId, error));
    }

    public void markChestLooted(UUID characterId, String chestId) {
        long lootedAt = System.currentTimeMillis();
        enqueueWrite(characterKey(characterId), () -> playerDao.markChestLooted(characterId, chestId, lootedAt))
                .whenComplete((ignored, error) -> logCharacterWriteError(characterId, "loot chest " + chestId, error));
    }

    private void logCharacterWriteError(UUID characterId, String what, Throwable error) {
        if (error == null) return;
        QuestsXL.get().getLogger().log(java.util.logging.Level.WARNING, "Failed to save " + what + " for character " + characterId, error);
    }
}
