package de.erethon.questsxl.quest;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.component.action.ResumableAction;
import de.erethon.questsxl.common.Completable;
import de.erethon.questsxl.common.script.MacroProcessor;
import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.script.QConfigLoader;
import de.erethon.questsxl.common.QRegistries;
import de.erethon.questsxl.common.QStage;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.component.condition.QCondition;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.event.QQuestCompleteEvent;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class QQuest implements Completable, QComponent {

    public YamlConfiguration cfg;
    String name;
    private final String source;
    private QTranslatable displayName;
    String description;
    private final List<QStage> stages = new ArrayList<>();
    private final Set<QCondition> conditions = new LinkedHashSet<>();
    private final Set<QAction> startActions = new LinkedHashSet<>();
    private final Set<QAction> rewards = new LinkedHashSet<>();
    private final Map<String, ResumableAction> resumables = new HashMap<>();

    /** A quest is a collection of stages that are completed in order to progress. Quests can only belong to {@link QPlayer}s.
     * @param file the file that contains the quest data.
     */
    public QQuest(File file) {
        String fileName = file.getName();
        source = fileName;
        name = fileName.substring(0, fileName.lastIndexOf('.'));
        cfg = YamlConfiguration.loadConfiguration(file);
        if (cfg.getKeys(false).size() == 0) {
            QuestsXL.get().getErrors().add(new FriendlyError("Quest: " + this.getName(), "Datei ungültig.", "Datei " + file.getName() + " ist ungültig.", "Wahrscheinlich falsche Einrückung."));
            throw new IllegalArgumentException("Quest file is empty: " + fileName);
        }
        try {
            load();
        } catch (Exception e) {
            QuestsXL.get().getErrors().add(new FriendlyError(fileName, "Failed to load quest", e, "Format invalid?"));
            throw new IllegalArgumentException("Failed to load quest " + fileName, e);
        }
    }

    @Override
    public void reward(QPlayer player) {
        new QQuestCompleteEvent(player.getPlayer(), player,this).callEvent();
        for (QAction action : rewards) {
            try {
                action.play(player);
            } catch (Exception e) {
                FriendlyError error = new FriendlyError("Quest: " + this.getName(), "Failed to reward player", e.getMessage(), "Action: " + action.getClass().getSimpleName());
                error.addPlayer(player);
                error.addStacktrace(e.getStackTrace());
                QuestsXL.get().getErrors().add(error);
            }
        }
    }

    @Override
    public void reward(Set<QPlayer> players) {
        for (QPlayer player : players) {
            reward(player);
        }
    }

    /** Called by the actions themselves while the quest is loading. */
    public void addResumable(ResumableAction action) {
        resumables.put(pathOf(action), action);
    }

    public @Nullable ResumableAction getResumable(String path) {
        return resumables.get(path);
    }

    /** @return the place of a component in its quest, such as stages.1.onStart.intro */
    public static String pathOf(QComponent component) {
        Deque<String> path = new ArrayDeque<>();
        for (QComponent current = component; current != null && !(current instanceof QQuest); current = current.getParent()) {
            path.addFirst(current instanceof QStage stage ? "stages." + stage.getId() : current.componentPath());
        }
        return String.join(".", path);
    }

    public Set<QAction> getStartActions() {
        return startActions;
    }

    public void runStartActions(QPlayer player) {
        for (QAction action : startActions) {
            try (var frame = ExecutionContext.rebind(player, this)) {
                action.play(player);
            } catch (RuntimeException exception) {
                QuestsXL.get().addRuntimeError(new FriendlyError("Quest: " + name, "Failed to execute quest start action",
                        exception.getMessage(), action.getClass().getSimpleName()).addStacktrace(exception.getStackTrace()));
            }
        }
    }

    public boolean canStartQuest(QPlayer qPlayer) {
        try (var frame = ExecutionContext.frame(qPlayer, this)) {
            for (QCondition condition : conditions) {
                try {
                    if (!condition.check(qPlayer)) {
                        qPlayer.send(condition.getDisplayText());
                        return false;
                    }
                } catch (Exception e) {
                    FriendlyError error = new FriendlyError("Quest: " + this.getName(), "Failed to check condition", e.getMessage(), "Condition: " + condition.getClass().getSimpleName());
                    error.addPlayer(qPlayer);
                    error.addStacktrace(e.getStackTrace());
                    QuestsXL.get().getErrors().add(error);
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public List<QStage> getStages() {
        return stages;
    }

    @Override
    public String getName() {
        return name;
    }

    public void setName(String nn) {
        name = nn;
    }

    public QTranslatable displayName() {
        return displayName;
    }

    public String getDescription() {
        if (description == null) {
            return "No description set.";
        }
        return description;
    }
    @Override
    public QComponent getParent() {
        return null;
    }

    @Override
    public void setParent(QComponent parent) {
        // We are the top-level component, so we don't need to set a parent.
    }

    @Override
    public String id() {
        return name;
    }


    @Override
    public void load() {
        var macros = QuestsXL.get().getMacroRegistry();
        MacroProcessor.process(cfg, macros);
        de.erethon.questsxl.content.QxlDocuments.prepare(cfg, macros.getTemplates());
        // General
        if (cfg.contains("displayName")) {
            displayName = QTranslatable.fromString(cfg.getString("displayName"));
        }
        description = cfg.getString("description", "<no description>");
        // Conditions
        if (cfg.contains("conditions")) {
            conditions.addAll((Collection<? extends QCondition>) QConfigLoader.load(this, "conditions", cfg, QRegistries.CONDITIONS, source));
            for (QCondition condition : conditions) {
                condition.setParent(this);
            }
        }
        // Start actions
        if (cfg.contains("onStart")) {
            startActions.addAll((Collection<? extends QAction>) QConfigLoader.load(this, "onStart", cfg, QRegistries.ACTIONS, source));
            for (QAction action : startActions) {
                action.setParent(this);
            }
        }
        // Reward actions
        if (cfg.contains("onFinish")) {
            rewards.addAll((Collection<? extends QAction>) QConfigLoader.load(this, "onFinish", cfg, QRegistries.ACTIONS, source));
            for (QAction action : rewards) {
                action.setParent(this);
            }
        }
        // Stages
        ConfigurationSection stageSection = cfg.getConfigurationSection("stages");
        if (stageSection == null) {
            throw new IllegalArgumentException("Quest " + name + " does not contain any stages");
        }
        for (String key : stageSection.getKeys(false)) {
            ConfigurationSection stageS = stageSection.getConfigurationSection(key);
            if (stageS == null) {
                QuestsXL.get().getErrors().add(new FriendlyError("Quest: " + this.getName(), "Stage '" + key + "' konnte nicht geladen werden", "stage section is null", "Wahrscheinlich falsche Einrückung."));
                continue;
            }
            int id = Integer.parseInt(key);
            QStage stage = new QStage(this, id);
            try {
                stage.load(this, stageS, source);
            } catch (Exception e) {
                QuestsXL.get().getErrors().add(new FriendlyError("Quest: " + this.getName(), "Stage " + id + " konnte nicht geladen werden.", e.getMessage(), "...").addStacktrace(e.getStackTrace()));
                throw new IllegalArgumentException("Failed to load stage " + id + " in quest " + name, e);
            }
            stages.add(stage);
        }
        if (stages.isEmpty()) {
            throw new IllegalArgumentException("Quest " + name + " must contain at least one stage");
        }
        QuestsXL.debug(() -> "Loaded quest " + name + " with " + stages.size() + " stages.");
    }
}
