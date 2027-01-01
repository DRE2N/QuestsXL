package de.erethon.questsxl.common;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.common.script.QConfigLoader;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.component.condition.QCondition;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.component.objective.QObjective;
import de.erethon.questsxl.component.objective.TimerObjective;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.QQuest;
import org.bukkit.configuration.ConfigurationSection;

import java.util.Collection;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

public class QStage implements QComponent {

    private final Completable owner;
    private final Set<QObjective> goals = new LinkedHashSet<>();
    private final Set<QCondition> conditions = new LinkedHashSet<>();
    private final Set<QAction> startActions = new LinkedHashSet<>();
    private final Set<QAction> completeActions = new LinkedHashSet<>();
    private final int id;
    private String startMessage = "";
    private String description = "";
    private String completeMessage = "";

    private QComponent parent;

    /**
     * A stage is a collection of objectives that are completed in order to progress to the next stage. Stages can
     * belong to both a {@link QEvent} and a {@link QQuest}.
     * @param completable the completable that owns this stage.
     * @param id the id of this stage, must be unique within the completable.
     */
    public QStage(Completable completable,  int id) {
        this.owner = completable;
        this.id = id;
    }

    public boolean start(ObjectiveHolder holder) {
        Collection<ActiveObjective> activated = new ArrayList<>();
        try {
            for (QObjective objective : goals) {
                ActiveObjective activeObjective = ActiveObjective.restoring(holder, owner, this, objective);
                holder.addObjective(activeObjective);
                activated.add(activeObjective);
                activeObjective.start();
                if (!isCurrent(holder)) return true;
                QuestsXL.get().getObjectiveEventManager().register(activeObjective);
            }
            sendMessage(holder, startMessage);
            playActions(holder, startActions, true);
            return true;
        } catch (RuntimeException exception) {
            for (ActiveObjective objective : activated) {
                if (objective.isRunning()) holder.removeObjective(objective);
            }
            reportError(holder, "Failed to start stage " + id, exception);
            return false;
        }
    }

    public boolean isCurrent(ObjectiveHolder holder) {
        if (holder instanceof QEvent event) return event.isCurrentStage(this);
        if (holder instanceof QPlayer player && owner instanceof QQuest quest) {
            var active = player.getActiveQuest(quest);
            return !player.isClosed() && active != null && active.getCurrentStage() == this;
        }
        return false;
    }

    public boolean canStart(ObjectiveHolder holder) {
        if (!(holder instanceof Quester quester)) return false;
        try (var frame = ExecutionContext.rebind(quester, this)) {
            for (QCondition condition : conditions) {
                if (!condition.checkWithoutActions(quester)) return false;
            }
            return true;
        } catch (RuntimeException exception) {
            reportError(holder, "Failed to check stage conditions", exception);
            return false;
        }
    }

    public void checkCompleted(ObjectiveHolder holder) {
        if (!isCurrent(holder) || (goals.isEmpty() && startActions.isEmpty()) || !isCompleted(holder)) return;
        for (ActiveObjective active : new ArrayList<>(holder.getCurrentObjectives())) {
            if (active.getStage() == this && active.getObjective() instanceof TimerObjective timer) {
                if (!isCurrent(holder)) return;
                timer.completeDeadline(active);
            }
        }
        if (holder instanceof QEvent event) event.completeStage(this);
        if (holder instanceof QPlayer player && owner instanceof QQuest quest) {
            var active = player.getActiveQuest(quest);
            if (active != null) active.completeStage(this);
        }
    }

    public boolean isCompleted(ObjectiveHolder holder) {
        for (QObjective goal : goals) {
            if (goal.isOptional() || goal instanceof TimerObjective) continue;
            ActiveObjective active = holder.findObjective(goal);
            if (active == null || active.getStage() != this || !active.isCompleted()) return false;
        }
        return true;
    }

    /** For a player who lost what the start of the stage had set up, such as its mobs. The objectives keep their progress. */
    public void repeatStartActions(ObjectiveHolder holder) {
        if (holder instanceof QPlayer player && owner instanceof QQuest quest && player.getActiveQuest(quest) != null) {
            player.getActiveQuest(quest).getHeld().dropStart(id);
        }
        playActions(holder, startActions, true);
    }

    public void runCompleteActions(ObjectiveHolder holder) {
        sendMessage(holder, completeMessage);
        playActions(holder, completeActions, false);
    }

    private void playActions(ObjectiveHolder holder, Set<QAction> actions, boolean requireCurrent) {
        if (!(holder instanceof Quester quester)) return;
        for (QAction action : actions) {
            if (requireCurrent && !isCurrent(holder)) break;
            try (var frame = ExecutionContext.rebind(quester, this)) {
                action.play(quester);
            } catch (RuntimeException exception) {
                reportError(holder, "Failed to execute stage action", exception);
            }
        }
    }

    private void sendMessage(ObjectiveHolder holder, String message) {
        if (message.isBlank()) return;
        Collection<QPlayer> players = holder instanceof QEvent event ? Set.copyOf(event.getPlayersInRange())
                : holder instanceof QPlayer player ? Set.of(player) : Set.of();
        for (QPlayer player : players) {
            try (var frame = ExecutionContext.rebind(player, this)) {
                ExecutionContext context = ExecutionContext.current();
                String resolved = context == null ? message : context.resolveString(message);
                MessageUtil.sendMessage(player.getPlayer(), QTranslatable.fromString(resolved).get());
            } catch (RuntimeException exception) {
                reportError(holder, "Failed to send stage message", exception);
            }
        }
    }

    private void reportError(ObjectiveHolder holder, String title, RuntimeException exception) {
        QuestsXL.get().addRuntimeError(new FriendlyError(holder.getName() + ".stages." + id,
                title, exception, ""));
    }

    public boolean hasObjective(QObjective obj) {
        return goals.contains(obj);
    }

    /**
     * @return a unique id for this stage.
     */
    public int getId() {
        return id;
    }

    public Completable getOwner() {
        return owner;
    }

    public Set<QObjective> getGoals() {
        return goals;
    }

    public Set<QAction> getStartActions() {
        return startActions;
    }

    public Set<QCondition> getConditions() {
        return conditions;
    }

    public String getStartMessage() {
        return startMessage;
    }

    public String getCompleteMessage() {
        return completeMessage;
    }

    public QQuest getQuest() {
        return owner instanceof QQuest ? (QQuest) owner : null;
    }

    public String getDescription() {
        return description;
    }

    @Override
    public QComponent getParent() {
        return parent;
    }

    @Override
    public void setParent(QComponent parent) {
        this.parent = parent;
    }

    public void load(QComponent component, ConfigurationSection section, String source) {
        setParent(component);
        startMessage = section.getString("startMessage", "");
        completeMessage = section.getString("completeMessage", "");
        description = section.getString("description", "");
        if (section.contains("conditions")) {
            Collection<? extends QCondition> loaded = (Collection<? extends QCondition>) QConfigLoader.load(this, "conditions", section, QRegistries.CONDITIONS, source);
            if (loaded != null) {
                conditions.addAll(loaded);
                for (QCondition condition : conditions) {
                    condition.setParent(this);
                }
            }
        }
        if (section.contains("objectives")) {
            Collection<? extends QObjective> loaded = (Collection<? extends QObjective>) QConfigLoader.load(this, "objectives", section, QRegistries.OBJECTIVES, source);
            if (loaded != null) {
                goals.addAll(loaded);
                for (QObjective objective : goals) {
                    objective.setParent(this);
                }
            }
        }
        if (section.contains("onStart")) {
            Collection<? extends QAction> loaded = (Collection<? extends QAction>) QConfigLoader.load(this, "onStart", section, QRegistries.ACTIONS, source);
            if (loaded != null) {
                startActions.addAll(loaded);
                for (QAction action : startActions) {
                    action.setParent(this);
                }
            }
        }
        if (section.contains("onFinish")) {
            Collection<? extends QAction> loaded = (Collection<? extends QAction>) QConfigLoader.load(this, "onFinish", section, QRegistries.ACTIONS, source);
            if (loaded != null) {
                completeActions.addAll(loaded);
                for (QAction action : completeActions) {
                    action.setParent(this);
                }
            }
        }
    }

    @Override
    public String id() {
        return String.valueOf(id);
    }
}
