package de.erethon.questsxl.quest;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.content.QxlDocuments;
import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.common.script.QConfigLoader;
import de.erethon.questsxl.common.QRegistries;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.player.QPlayerDao;
import de.erethon.questsxl.runtime.MainThreadExecutor;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages daily and weekly quests that rotate on a schedule.
 * All players share the same active daily/weekly quests during each period.
 */
public class PeriodicQuestManager {

    private static final String DAILY_REROLL = "DAILY_REROLL";
    private static final String WEEKLY_REROLL = "WEEKLY_REROLL";

    private final QuestsXL plugin;
    private final File configFile;
    private YamlConfiguration config;

    // Daily quest configuration
    private boolean dailyEnabled = true;
    private int dailyCount = 3;
    private LocalTime dailyResetTime = LocalTime.of(6, 0); // Default: 6:00
    private List<String> dailyQuestPool = new ArrayList<>();
    private final Set<QAction> dailyCompletionRewards = new LinkedHashSet<>();

    // Weekly quest configuration
    private boolean weeklyEnabled = true;
    private int weeklyCount = 3;
    private DayOfWeek weeklyResetDay = DayOfWeek.MONDAY;
    private LocalTime weeklyResetTime = LocalTime.of(6, 0); // Default: Monday 6:00
    private List<String> weeklyQuestPool = new ArrayList<>();
    private final Set<QAction> weeklyCompletionRewards = new LinkedHashSet<>();

    // Current active quests (same for all players)
    private final List<QQuest> activeDailyQuests = new ArrayList<>();
    private final List<QQuest> activeWeeklyQuests = new ArrayList<>();
    private long lastDailyReset = 0;
    private long lastWeeklyReset = 0;
    private final Map<UUID, PeriodicProgress> progressCache = new ConcurrentHashMap<>();
    private final Set<UUID> progressLoads = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;


    private BukkitRunnable resetTask;

    private final ChronicleSettings chronicle = new ChronicleSettings();

    public PeriodicQuestManager(QuestsXL plugin, File configFile) {
        this.plugin = plugin;
        this.configFile = configFile;
        if (load()) loadStateFromDatabase();
        startResetScheduler();
    }

    /** Takes a changed configuration. The quests that are on offer stay until the next reset. */
    public void reload() {
        if (!load()) return;
        selectQuests();
        syncOnlinePlayers();
    }

    void replaceQuest(QQuest old, QQuest replacement) {
        for (List<QQuest> active : List.of(activeDailyQuests, activeWeeklyQuests)) {
            if (replacement == null) active.remove(old);
            else active.replaceAll(quest -> quest == old ? replacement : quest);
        }
    }

    private boolean load() {
        if (!configFile.exists()) {
            createDefaultConfig();
        }
        config = YamlConfiguration.loadConfiguration(configFile);

        try {
            QxlDocuments.prepare(config, plugin.getMacroRegistry().getTemplates());
            dailyCompletionRewards.clear();
            weeklyCompletionRewards.clear();
            loadDailyConfig();
            loadWeeklyConfig();
            chronicle.load(config.getConfigurationSection("chronicle"), configFile.getName());
            return true;
        } catch (Exception e) {
            plugin.getErrors().add(new FriendlyError("PeriodicQuests", "Failed to load periodic quests", e.getMessage(), "Check your periodicQuests.yml configuration"));
            e.printStackTrace();
            return false;
        }
    }

    private void loadDailyConfig() {
        ConfigurationSection dailySection = config.getConfigurationSection("daily");
        if (dailySection == null) return;

        dailyEnabled = dailySection.getBoolean("enabled", true);
        dailyCount = dailySection.getInt("count", 3);

        String timeStr = dailySection.getString("resetTime", "06:00");
        dailyResetTime = LocalTime.parse(timeStr);

        dailyQuestPool = dailySection.getStringList("questPool");

        // Load completion rewards
        if (dailySection.contains("completionRewards")) {
            @SuppressWarnings("unchecked")
            Collection<? extends QAction> rewards = (Collection<? extends QAction>) QConfigLoader.load(
                null, "completionRewards", dailySection, QRegistries.ACTIONS, configFile.getName());
            if (rewards != null) {
                dailyCompletionRewards.addAll(rewards);
            }
        }
    }

    private void loadWeeklyConfig() {
        ConfigurationSection weeklySection = config.getConfigurationSection("weekly");
        if (weeklySection == null) return;

        weeklyEnabled = weeklySection.getBoolean("enabled", true);
        weeklyCount = weeklySection.getInt("count", 3);

        String timeStr = weeklySection.getString("resetTime", "06:00");
        weeklyResetTime = LocalTime.parse(timeStr);

        String dayStr = weeklySection.getString("resetDay", "MONDAY");
        weeklyResetDay = DayOfWeek.valueOf(dayStr.toUpperCase());

        weeklyQuestPool = weeklySection.getStringList("questPool");

        // Load completion rewards
        if (weeklySection.contains("completionRewards")) {
            @SuppressWarnings("unchecked")
            Collection<? extends QAction> rewards = (Collection<? extends QAction>) QConfigLoader.load(
                null, "completionRewards", weeklySection, QRegistries.ACTIONS, configFile.getName());
            if (rewards != null) {
                weeklyCompletionRewards.addAll(rewards);
            }
        }
    }

    private void loadStateFromDatabase() {
        var dbManager = plugin.getDatabaseManager();
        if (dbManager == null) {
            selectQuests();
            return;
        }
        dbManager.submitGlobalOperation("periodic-state", () -> {
            var playerDao = dbManager.getPlayerDao();
            return new PeriodicState(playerDao.getLastDailyReset().orElse(0L),
                    playerDao.getLastWeeklyReset().orElse(0L),
                    playerDao.getActiveDailyQuests().orElse(""),
                    playerDao.getActiveWeeklyQuests().orElse(""));
        }).thenAccept(state -> MainThreadExecutor.execute(() -> applyState(state)))
                .exceptionally(error -> {
                    QuestsXL.log("Failed to load periodic quest state: " + error.getMessage());
                    MainThreadExecutor.execute(() -> {
                        if (!closed) selectQuests();
                    });
                    return null;
                });
    }

    private void applyState(PeriodicState state) {
        if (closed) return;
        lastDailyReset = state.lastDailyReset();
        lastWeeklyReset = state.lastWeeklyReset();
        activeDailyQuests.clear();
        if (!state.dailyQuests().isEmpty()) {
            for (String name : state.dailyQuests().split(",")) {
                QQuest quest = plugin.getQuestManager().getByName(name.trim());
                if (quest != null) {
                    activeDailyQuests.add(quest);
                }
            }
        }

        activeWeeklyQuests.clear();
        if (!state.weeklyQuests().isEmpty()) {
            for (String name : state.weeklyQuests().split(",")) {
                QQuest quest = plugin.getQuestManager().getByName(name.trim());
                if (quest != null) {
                    activeWeeklyQuests.add(quest);
                }
            }
        }
        // A reset that was due while the server was down has to drop the old rerolls as well
        if (dailyEnabled && shouldResetDaily()) clearRerolls(true);
        if (weeklyEnabled && shouldResetWeekly()) clearRerolls(false);
        selectQuests();
        syncOnlinePlayers();
    }

    private void clearRerolls(boolean daily) {
        progressCache.replaceAll((ignored, progress) -> daily ? progress.withDailySwaps(Map.of()) : progress.withWeeklySwaps(Map.of()));
        clearProgressAsync(daily ? DAILY_REROLL : WEEKLY_REROLL);
    }

    public void save() {
        saveStateToDatabase();
    }

    private void saveStateToDatabase() {
        var dbManager = plugin.getDatabaseManager();
        if (dbManager == null) return;

        long dailyReset = lastDailyReset;
        long weeklyReset = lastWeeklyReset;
        String dailyNames = activeDailyQuests.stream().map(QQuest::getName).collect(java.util.stream.Collectors.joining(","));
        String weeklyNames = activeWeeklyQuests.stream().map(QQuest::getName).collect(java.util.stream.Collectors.joining(","));
        dbManager.submitGlobalOperation("periodic-state", () -> {
            var playerDao = dbManager.getPlayerDao();
            playerDao.updateDailyQuestState(dailyReset, dailyNames);
            playerDao.updateWeeklyQuestState(weeklyReset, weeklyNames);
            return null;
        }).exceptionally(error -> {
            QuestsXL.log("Failed to save periodic quest state: " + error.getMessage());
            return null;
        });
    }

    private void createDefaultConfig() {
        config = new YamlConfiguration();

        // Daily defaults
        config.set("daily.enabled", true);
        config.set("daily.count", 3);
        config.set("daily.resetTime", "06:00");
        config.set("daily.questPool", Arrays.asList("example_daily_1", "example_daily_2", "example_daily_3"));
        config.set("daily.completionRewards", Collections.singletonList("message: &aYou completed all daily quests!"));

        // Weekly defaults
        config.set("weekly.enabled", true);
        config.set("weekly.count", 3);
        config.set("weekly.resetDay", "MONDAY");
        config.set("weekly.resetTime", "06:00");
        config.set("weekly.questPool", Arrays.asList("example_weekly_1", "example_weekly_2", "example_weekly_3"));
        config.set("weekly.completionRewards", Collections.singletonList("message: &aYou completed all weekly quests!"));

        try {
            config.save(configFile);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void selectQuests() {
        if (dailyEnabled && (activeDailyQuests.isEmpty() || shouldResetDaily())) {
            selectDailyQuests();
        }

        if (weeklyEnabled && (activeWeeklyQuests.isEmpty() || shouldResetWeekly())) {
            selectWeeklyQuests();
        }
    }

    private void selectDailyQuests() {
        activeDailyQuests.clear();
        List<String> pool = new ArrayList<>(dailyQuestPool);
        Collections.shuffle(pool);

        int selected = 0;
        for (String questName : pool) {
            if (selected >= dailyCount) break;

            QQuest quest = plugin.getQuestManager().getByName(questName);
            if (quest != null) {
                activeDailyQuests.add(quest);
                selected++;
            }
        }

        lastDailyReset = System.currentTimeMillis();
        QuestsXL.log("Selected " + activeDailyQuests.size() + " daily quests");
        save();
    }

    private void selectWeeklyQuests() {
        activeWeeklyQuests.clear();
        List<String> pool = new ArrayList<>(weeklyQuestPool);
        Collections.shuffle(pool);

        int selected = 0;
        for (String questName : pool) {
            if (selected >= weeklyCount) break;

            QQuest quest = plugin.getQuestManager().getByName(questName);
            if (quest != null) {
                activeWeeklyQuests.add(quest);
                selected++;
            }
        }

        lastWeeklyReset = System.currentTimeMillis();
        QuestsXL.log("Selected " + activeWeeklyQuests.size() + " weekly quests");
        save();
    }

    private boolean shouldResetDaily() {
        LocalDateTime lastReset = LocalDateTime.ofInstant(
            new Date(lastDailyReset).toInstant(),
            ZoneId.systemDefault()
        );
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime todayReset = now.with(dailyResetTime);

        if (now.isBefore(todayReset)) {
            todayReset = todayReset.minusDays(1);
        }

        return lastReset.isBefore(todayReset);
    }

    private boolean shouldResetWeekly() {
        LocalDateTime lastReset = LocalDateTime.ofInstant(
            new Date(lastWeeklyReset).toInstant(),
            ZoneId.systemDefault()
        );
        LocalDateTime now = LocalDateTime.now();

        LocalDateTime thisWeekReset = now.with(weeklyResetDay).with(weeklyResetTime);
        if (now.isBefore(thisWeekReset)) {
            thisWeekReset = thisWeekReset.minusWeeks(1);
        }

        return lastReset.isBefore(thisWeekReset);
    }

    private void startResetScheduler() {
        resetTask = new BukkitRunnable() {
            @Override
            public void run() {
                boolean resetOccurred = false;

                if (dailyEnabled && shouldResetDaily()) {
                    resetDaily();
                    resetOccurred = true;
                }

                if (weeklyEnabled && shouldResetWeekly()) {
                    resetWeekly();
                    resetOccurred = true;
                }

                if (resetOccurred) {
                    save();
                }
            }
        };
        resetTask.runTaskTimer(plugin, 20L * 60 * 5, 20L * 60 * 5);
    }

    private void resetDaily() {
        QuestsXL.log("Resetting daily quests...");
        progressCache.replaceAll((ignored, progress) -> progress.withDaily(Set.of(), false).withDailySwaps(Map.of()));
        clearProgressAsync("DAILY");
        clearProgressAsync(DAILY_REROLL);

        selectDailyQuests();
        syncOnlinePlayers();

        Bukkit.getServer().broadcast(Component.translatable("qxl.daily.reset.broadcast"));
    }

    private void resetWeekly() {
        QuestsXL.log("Resetting weekly quests...");
        progressCache.replaceAll((ignored, progress) -> progress.withWeekly(Set.of(), false).withWeeklySwaps(Map.of()));
        clearProgressAsync("WEEKLY");
        clearProgressAsync(WEEKLY_REROLL);

        selectWeeklyQuests();
        syncOnlinePlayers();

        Bukkit.getServer().broadcast(Component.translatable("qxl.weekly.reset.broadcast"));
    }

    private void syncOnlinePlayers() {
        for (QPlayer player : plugin.getDatabaseManager().getPlayers()) {
            syncActiveQuests(player);
        }
    }

    public void syncActiveQuests(QPlayer player) {
        var dbManager = plugin.getDatabaseManager();
        if (dbManager == null) return;
        UUID characterId = player.getCharacterId();
        PeriodicProgress progress = progressCache.get(characterId);
        if (progress == null) {
            loadProgress(player);
            return;
        }
        removeInactivePeriodicQuests(player, progress);
        applyActivePeriodicQuests(player, progress);
    }

    private void applyActivePeriodicQuests(QPlayer player, PeriodicProgress progress) {
        if (dailyEnabled) {
            for (QQuest quest : effectiveQuests(activeDailyQuests, progress.dailySwaps())) {
                ensureActivePeriodicQuest(player, progress.daily(), quest);
            }
        }
        if (weeklyEnabled) {
            for (QQuest quest : effectiveQuests(activeWeeklyQuests, progress.weeklySwaps())) {
                ensureActivePeriodicQuest(player, progress.weekly(), quest);
            }
        }
    }

    private void loadProgress(QPlayer player) {
        UUID characterId = player.getCharacterId();
        if (!progressLoads.add(characterId)) return;
        var dbManager = plugin.getDatabaseManager();
        dbManager.submitGlobalOperation("periodic-progress", () -> readProgress(dbManager.getPlayerDao(), characterId))
                .whenComplete((loaded, error) -> MainThreadExecutor.execute(() -> {
                    progressLoads.remove(characterId);
                    if (closed || error != null || player.isClosed()
                            || plugin.getDatabaseManager().getCurrentPlayerByUUID(player.getUUID()) != player) return;
                    // What was completed since is newer
                    PeriodicProgress progress = progressCache.computeIfAbsent(characterId, ignored -> loaded);
                    removeInactivePeriodicQuests(player, progress);
                    applyActivePeriodicQuests(player, progress);
                }));
    }

    private void removeInactivePeriodicQuests(QPlayer player, PeriodicProgress progress) {
        List<QQuest> daily = effectiveQuests(activeDailyQuests, progress.dailySwaps());
        List<QQuest> weekly = effectiveQuests(activeWeeklyQuests, progress.weeklySwaps());
        List<ActiveQuest> toRemove = new ArrayList<>();
        for (ActiveQuest activeQuest : player.getActiveQuests().keySet()) {
            QQuest quest = activeQuest.getQuest();
            if (isPeriodicPoolQuest(quest) && !daily.contains(quest) && !weekly.contains(quest)) {
                toRemove.add(activeQuest);
            }
        }
        for (ActiveQuest activeQuest : toRemove) {
            player.removeActive(activeQuest);
        }
    }

    private boolean isPeriodicPoolQuest(QQuest quest) {
        return dailyQuestPool.contains(quest.getName()) || weeklyQuestPool.contains(quest.getName());
    }

    private void ensureActivePeriodicQuest(QPlayer player, Set<String> completed, QQuest quest) {
        if (player.hasQuest(quest) || completed.contains(quest.getName())) {
            return;
        }
        if (quest.canStartQuest(player)) {
            player.addActive(quest);
            player.saveToDatabase();
        }
    }

    /** A finished quest of this period that has to be stored. */
    public record Completion(UUID characterId, String quest, boolean daily, boolean weekly, Set<String> dailyIds, Set<String> weeklyIds) {

        /** For the transaction that ends the quest. */
        Update store(QPlayerDao dao) {
            long completedAt = System.currentTimeMillis();
            if (daily) dao.savePeriodicQuestProgress(characterId, "DAILY", quest, completedAt, false);
            if (weekly) dao.savePeriodicQuestProgress(characterId, "WEEKLY", quest, completedAt, false);
            PeriodicProgress progress = readProgress(dao, characterId);
            List<PendingReward.Kind> earned = new ArrayList<>();
            if (daily) earned.add(PendingReward.Kind.DAILY);
            if (weekly) earned.add(PendingReward.Kind.WEEKLY);
            if (daily && !progress.dailyBonusClaimed() && progress.daily().containsAll(dailyIds)) {
                dao.setPeriodicBonusClaimed(true, characterId, "DAILY");
                progress = progress.withDaily(progress.daily(), true);
                earned.add(PendingReward.Kind.DAILY_BONUS);
            }
            if (weekly && !progress.weeklyBonusClaimed() && progress.weekly().containsAll(weeklyIds)) {
                dao.setPeriodicBonusClaimed(true, characterId, "WEEKLY");
                progress = progress.withWeekly(progress.weekly(), true);
                earned.add(PendingReward.Kind.WEEKLY_BONUS);
            }
            return new Update(progress, earned);
        }
    }

    record Update(PeriodicProgress progress, List<PendingReward.Kind> earned) { }

    /** @return null if the quest is none of this period */
    public Completion complete(QPlayer player, QQuest quest) {
        List<QQuest> daily = getActiveDailyQuests(player);
        List<QQuest> weekly = getActiveWeeklyQuests(player);
        boolean isDaily = daily.contains(quest);
        boolean isWeekly = weekly.contains(quest);
        if (!isDaily && !isWeekly) return null;
        // At once, so that nothing hands out the quest again until it is stored
        progressCache.computeIfPresent(player.getCharacterId(), (ignored, progress) -> {
            if (isDaily) progress = progress.withDaily(with(progress.daily(), quest.getName()), progress.dailyBonusClaimed());
            return isWeekly ? progress.withWeekly(with(progress.weekly(), quest.getName()), progress.weeklyBonusClaimed()) : progress;
        });
        return new Completion(player.getCharacterId(), quest.getName(), isDaily, isWeekly, questIds(daily), questIds(weekly));
    }

    private static Set<String> with(Set<String> quests, String added) {
        Set<String> result = new HashSet<>(quests);
        result.add(added);
        return result;
    }

    void stored(UUID characterId, Update update) {
        if (!closed) progressCache.put(characterId, update.progress());
    }

    void pay(QPlayer player, PendingReward.Kind kind) {
        switch (kind) {
            case DAILY -> grantMarks(player, chronicle.marksPerDaily());
            case WEEKLY -> grantMarks(player, chronicle.marksPerWeekly());
            case DAILY_BONUS -> grantDailyBonus(player);
            case WEEKLY_BONUS -> grantWeeklyBonus(player);
            default -> throw new IllegalArgumentException(kind + " is no reward of a daily or weekly quest");
        }
    }

    private void grantDailyBonus(QPlayer player) {
        for (QAction action : dailyCompletionRewards) {
            try {
                action.play(player);
            } catch (Exception e) {
                plugin.getErrors().add(new FriendlyError("PeriodicQuests", "Failed to grant daily bonus", e.getMessage(), "Player: " + player.getName()));
            }
        }

        player.getPlayer().sendMessage(Component.translatable("qxl.daily.bonus.received"));
        grantMarks(player, chronicle.marksDailyBonus());
    }

    private void grantWeeklyBonus(QPlayer player) {
        for (QAction action : weeklyCompletionRewards) {
            try {
                action.play(player);
            } catch (Exception e) {
                plugin.getErrors().add(new FriendlyError("PeriodicQuests", "Failed to grant weekly bonus", e.getMessage(), "Player: " + player.getName()));
            }
        }

        player.getPlayer().sendMessage(Component.translatable("qxl.weekly.bonus.received"));
        grantMarks(player, chronicle.marksWeeklyBonus());
    }

    public boolean hasCompletedAllDaily(QPlayer player) {
        if (!dailyEnabled || activeDailyQuests.isEmpty()) return false;

        PeriodicProgress progress = progressCache.get(player.getCharacterId());
        return progress != null && progress.daily().containsAll(questIds(effectiveQuests(activeDailyQuests, progress.dailySwaps())));
    }

    public boolean hasCompletedAllWeekly(QPlayer player) {
        if (!weeklyEnabled || activeWeeklyQuests.isEmpty()) return false;

        PeriodicProgress progress = progressCache.get(player.getCharacterId());
        return progress != null && progress.weekly().containsAll(questIds(effectiveQuests(activeWeeklyQuests, progress.weeklySwaps())));
    }

    public boolean isDailyQuest(QQuest quest) {
        return activeDailyQuests.contains(quest);
    }

    public boolean isWeeklyQuest(QQuest quest) {
        return activeWeeklyQuests.contains(quest);
    }

    public ActiveQuest getFallbackTrackedQuest(QPlayer player) {
        if (dailyEnabled) {
            ActiveQuest dailyQuest = findActiveQuest(player, getActiveDailyQuests(player));
            if (dailyQuest != null) {
                return dailyQuest;
            }
        }
        if (weeklyEnabled) {
            return findActiveQuest(player, getActiveWeeklyQuests(player));
        }
        return null;
    }

    private ActiveQuest findActiveQuest(QPlayer player, List<QQuest> quests) {
        for (QQuest quest : quests) {
            ActiveQuest activeQuest = player.getActiveQuest(quest);
            if (activeQuest != null) {
                return activeQuest;
            }
        }
        return null;
    }

    public boolean hasCompletedDailyQuest(QPlayer player, QQuest quest) {
        PeriodicProgress progress = progressCache.get(player.getCharacterId());
        return progress != null && progress.daily().contains(quest.getName());
    }

    public boolean hasCompletedWeeklyQuest(QPlayer player, QQuest quest) {
        PeriodicProgress progress = progressCache.get(player.getCharacterId());
        return progress != null && progress.weekly().contains(quest.getName());
    }

    public List<QQuest> getActiveDailyQuests() {
        return new ArrayList<>(activeDailyQuests);
    }

    public List<QQuest> getActiveWeeklyQuests() {
        return new ArrayList<>(activeWeeklyQuests);
    }

    /** The daily quests of this character, with its rerolls applied. */
    public List<QQuest> getActiveDailyQuests(QPlayer player) {
        PeriodicProgress progress = progressCache.get(player.getCharacterId());
        return progress == null ? getActiveDailyQuests() : effectiveQuests(activeDailyQuests, progress.dailySwaps());
    }

    /** The weekly quests of this character, with its rerolls applied. */
    public List<QQuest> getActiveWeeklyQuests(QPlayer player) {
        PeriodicProgress progress = progressCache.get(player.getCharacterId());
        return progress == null ? getActiveWeeklyQuests() : effectiveQuests(activeWeeklyQuests, progress.weeklySwaps());
    }

    private List<QQuest> effectiveQuests(List<QQuest> active, Map<String, String> swaps) {
        if (swaps.isEmpty()) return new ArrayList<>(active);
        List<QQuest> result = new ArrayList<>(active.size());
        for (QQuest quest : active) {
            String replacement = swaps.get(quest.getName());
            QQuest swapped = replacement == null ? null : plugin.getQuestManager().getByName(replacement);
            result.add(swapped != null && !active.contains(swapped) ? swapped : quest);
        }
        return result;
    }

    public ChronicleSettings getChronicle() {
        return chronicle;
    }

    public int getMarks(QPlayer player) {
        return player.getScore(chronicle.markScore());
    }

    /** Pays marks for mastery points a player can no longer spend. */
    public void onMasteryOverflow(QPlayer player, int points) {
        grantMarks(player, chronicle.marksPerMasteryPoint() * points);
    }

    private void grantMarks(QPlayer player, int amount) {
        if (!chronicle.enabled() || amount <= 0) return;
        player.addScore(chronicle.markScore(), amount);
        player.getPlayer().sendMessage(Component.translatable("qxl.chronicle.marks.gained",
                Component.text(amount), Component.text(getMarks(player))));
    }

    public int getRerollsLeft(QPlayer player, boolean daily) {
        PeriodicProgress progress = progressCache.get(player.getCharacterId());
        int used = progress == null ? 0 : (daily ? progress.dailySwaps() : progress.weeklySwaps()).size();
        return Math.max(0, (daily ? chronicle.dailyRerolls() : chronicle.weeklyRerolls()) - used);
    }

    /** Quests this character could reroll right now: active, part of the period and not finished yet. */
    public List<QQuest> getRerollable(QPlayer player, boolean daily) {
        PeriodicProgress progress = progressCache.get(player.getCharacterId());
        if (progress == null || !chronicle.enabled() || getRerollsLeft(player, daily) <= 0) return List.of();
        Set<String> completed = daily ? progress.daily() : progress.weekly();
        Map<String, String> swaps = daily ? progress.dailySwaps() : progress.weeklySwaps();
        List<QQuest> result = new ArrayList<>();
        for (QQuest quest : daily ? getActiveDailyQuests(player) : getActiveWeeklyQuests(player)) {
            if (!completed.contains(quest.getName()) && !swaps.containsValue(quest.getName())) result.add(quest);
        }
        return result;
    }

    /**
     * Swaps one unfinished periodic quest of this character for another quest from the same pool.
     * The swap lasts until the next reset of that period.
     */
    public RerollResult reroll(QPlayer player, QQuest quest, boolean daily) {
        PeriodicProgress progress = progressCache.get(player.getCharacterId());
        if (progress == null) return RerollResult.NOT_LOADED;
        if (!getRerollable(player, daily).contains(quest)) return RerollResult.NOT_ALLOWED;
        if (getMarks(player) < chronicle.rerollCost()) return RerollResult.NOT_ENOUGH_MARKS;
        List<QQuest> current = daily ? getActiveDailyQuests(player) : getActiveWeeklyQuests(player);
        Set<String> completed = daily ? progress.daily() : progress.weekly();
        List<QQuest> candidates = new ArrayList<>();
        for (String id : daily ? dailyQuestPool : weeklyQuestPool) {
            QQuest candidate = plugin.getQuestManager().getByName(id);
            if (candidate != null && !current.contains(candidate) && !completed.contains(id)
                    && !(daily ? activeWeeklyQuests : activeDailyQuests).contains(candidate)) {
                candidates.add(candidate);
            }
        }
        if (candidates.isEmpty()) return RerollResult.NO_CANDIDATES;
        QQuest replacement = candidates.get(new Random().nextInt(candidates.size()));
        // Swaps are keyed by the shared quest, so rerolling an already swapped quest is not possible.
        String original = null;
        for (QQuest shared : daily ? activeDailyQuests : activeWeeklyQuests) {
            if (shared.equals(quest)) original = shared.getName();
        }
        if (original == null) return RerollResult.NOT_ALLOWED;
        if (chronicle.rerollCost() > 0) player.removeScore(chronicle.markScore(), chronicle.rerollCost());
        Map<String, String> swaps = new HashMap<>(daily ? progress.dailySwaps() : progress.weeklySwaps());
        swaps.put(original, replacement.getName());
        PeriodicProgress updated = daily ? progress.withDailySwaps(swaps) : progress.withWeeklySwaps(swaps);
        progressCache.put(player.getCharacterId(), updated);
        UUID characterId = player.getCharacterId();
        String row = original + ">" + replacement.getName();
        String type = daily ? DAILY_REROLL : WEEKLY_REROLL;
        var dbManager = plugin.getDatabaseManager();
        dbManager.submitGlobalOperation("periodic-progress", () -> {
            dbManager.getPlayerDao().savePeriodicQuestProgress(characterId, type, row, System.currentTimeMillis(), false);
            return null;
        }).exceptionally(error -> {
            QuestsXL.log("Failed to save periodic reroll: " + error.getMessage());
            return null;
        });
        removeInactivePeriodicQuests(player, updated);
        applyActivePeriodicQuests(player, updated);
        return RerollResult.SUCCESS;
    }

    public enum RerollResult { SUCCESS, NOT_LOADED, NOT_ALLOWED, NOT_ENOUGH_MARKS, NO_CANDIDATES }

    public int getDailyProgress(QPlayer player) {
        PeriodicProgress progress = progressCache.get(player.getCharacterId());
        return progress == null ? 0 : progress.daily().size();
    }

    public int getWeeklyProgress(QPlayer player) {
        PeriodicProgress progress = progressCache.get(player.getCharacterId());
        return progress == null ? 0 : progress.weekly().size();
    }

    private void clearProgressAsync(String questType) {
        var dbManager = plugin.getDatabaseManager();
        if (dbManager == null) return;
        dbManager.submitGlobalOperation("periodic-progress", () -> {
            dbManager.getPlayerDao().clearAllPlayersPeriodicProgress(questType);
            return null;
        }).exceptionally(error -> {
            QuestsXL.log("Failed to clear " + questType + " periodic progress: " + error.getMessage());
            return null;
        });
    }

    private static PeriodicProgress readProgress(QPlayerDao playerDao, UUID characterId) {
        Set<String> daily = playerDao.getPeriodicQuestProgress(characterId, "DAILY").stream()
                .map(data -> data.questId).collect(java.util.stream.Collectors.toSet());
        Set<String> weekly = playerDao.getPeriodicQuestProgress(characterId, "WEEKLY").stream()
                .map(data -> data.questId).collect(java.util.stream.Collectors.toSet());
        boolean dailyBonus = playerDao.getPeriodicBonusClaimed(characterId, "DAILY").orElse(false);
        boolean weeklyBonus = playerDao.getPeriodicBonusClaimed(characterId, "WEEKLY").orElse(false);
        return new PeriodicProgress(daily, weekly, dailyBonus, weeklyBonus,
                readSwaps(playerDao, characterId, DAILY_REROLL), readSwaps(playerDao, characterId, WEEKLY_REROLL));
    }

    private static Map<String, String> readSwaps(QPlayerDao playerDao, UUID characterId, String type) {
        Map<String, String> swaps = new HashMap<>();
        for (var data : playerDao.getPeriodicQuestProgress(characterId, type)) {
            int split = data.questId.indexOf('>');
            if (split > 0) swaps.put(data.questId.substring(0, split), data.questId.substring(split + 1));
        }
        return swaps;
    }

    private Set<String> questIds(Collection<QQuest> quests) {
        return quests.stream().map(QQuest::getName).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public void shutdown() {
        closed = true;
        if (resetTask != null) {
            resetTask.cancel();
        }
        save();
    }

    public boolean isDailyEnabled() {
        return dailyEnabled;
    }

    public boolean isWeeklyEnabled() {
        return weeklyEnabled;
    }

    public LocalDateTime getNextDailyReset() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime nextReset = now.with(dailyResetTime);

        if (now.isAfter(nextReset) || now.equals(nextReset)) {
            nextReset = nextReset.plusDays(1);
        }

        return nextReset;
    }

    public LocalDateTime getNextWeeklyReset() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime nextReset = now.with(weeklyResetDay).with(weeklyResetTime);

        if (now.isAfter(nextReset) || now.equals(nextReset)) {
            nextReset = nextReset.plusWeeks(1);
        }

        return nextReset;
    }

    private record PeriodicState(long lastDailyReset, long lastWeeklyReset,
                                 String dailyQuests, String weeklyQuests) { }

    private record PeriodicProgress(Set<String> daily, Set<String> weekly,
                                    boolean dailyBonusClaimed, boolean weeklyBonusClaimed,
                                    Map<String, String> dailySwaps, Map<String, String> weeklySwaps) {
        private PeriodicProgress {
            daily = Set.copyOf(daily);
            weekly = Set.copyOf(weekly);
            dailySwaps = Map.copyOf(dailySwaps);
            weeklySwaps = Map.copyOf(weeklySwaps);
        }

        private PeriodicProgress withDaily(Set<String> quests, boolean claimed) {
            return new PeriodicProgress(quests, weekly, claimed, weeklyBonusClaimed, dailySwaps, weeklySwaps);
        }

        private PeriodicProgress withWeekly(Set<String> quests, boolean claimed) {
            return new PeriodicProgress(daily, quests, dailyBonusClaimed, claimed, dailySwaps, weeklySwaps);
        }

        private PeriodicProgress withDailySwaps(Map<String, String> swaps) {
            return new PeriodicProgress(daily, weekly, dailyBonusClaimed, weeklyBonusClaimed, swaps, weeklySwaps);
        }

        private PeriodicProgress withWeeklySwaps(Map<String, String> swaps) {
            return new PeriodicProgress(daily, weekly, dailyBonusClaimed, weeklyBonusClaimed, dailySwaps, swaps);
        }
    }
}

