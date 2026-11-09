package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.script.VariableProvider;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.player.QPlayer;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import de.erethon.questsxl.runtime.RuntimeStateCodec;
import de.erethon.questsxl.runtime.RuntimeStateSpec;

import java.util.Map;
import java.util.Set;

@QLoadableDoc(
        value = "timer",
        description = "Special objective. Starts a countdown timer. When all other current objectives of this Quest/Event are completed before the timer runs out, the onComplete actions are executed and the objective is marked as complete. If the timer runs out before all other objectives are completed, the onExpire actions are executed.",
        shortExample = "<no short format>",
        longExample = {
                "timer:",
                "  time: 120 # Time in seconds",
                "  onExpire:",
                "    - message: message=You ran out of time!",
                "  onComplete:",
                "    - message: message=You completed the objectives in time!"
        }
)
public class TimerObjective extends QBaseObjective implements VariableProvider {

    @QParamDoc(name = "time", description = "The time in seconds for the countdown timer.", required = true)
    private int timerSeconds;
    @QParamDoc(name = "onExpire", description = "Actions to execute when the timer expires.")
    private Set<QAction> expireActions;
    @QParamDoc(name = "onComplete", description = "Actions to execute when all other objectives are completed before the timer expires.")
    private Set<QAction> completeActions;

    private static final RuntimeStateSpec<TimerState> STATE = RuntimeStateSpec.persisted(
            "timer",
            ignored -> new TimerState(),
            new RuntimeStateCodec<>() {
                @Override
                public JsonElement encode(TimerState state) {
                    return new JsonPrimitive(state.secondsLeft);
                }

                @Override
                public TimerState decode(JsonElement value) {
                    TimerState state = new TimerState();
                    state.secondsLeft = value.getAsInt();
                    return state;
                }
            }
    );

    @Override
    public java.util.Optional<RuntimeStateSpec<TimerState>> runtimeStateSpec() {
        return java.util.Optional.of(STATE);
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("<time>");
    }

    @Override
    public QTranslatable getDisplayText(Player player) {
        return QTranslatable.fromString("en=Time left: <arg:0>; de=Verbleibende Zeit: <arg:0>",
                () -> new Component[]{Component.text(formatTime(secondsFor(player)))});
    }

    @Override
    public Class getEventType() {
        return null;
    }

    @Override
    public void check(ActiveObjective active, Event event) {
    }

    public void completeDeadline(ActiveObjective active) {
        if (!active.isRunning() || active.isCompleted()) return;
        active.setCompleted(true);
        active.saveToDatabase();
        runActions(active, completeActions);
        plugin.getObjectiveEventManager().unregister(active);
    }

    /** Exposes %seconds_left% to child actions. */
    @Override
    public Map<String, QVariable> provideVariables(Quester quester) {
        return Map.of("seconds_left", new QVariable(secondsFor(quester)));
    }

    @Override
    public void onStart(ActiveObjective active) {
        active.state(STATE).secondsLeft = timerSeconds;
        schedule(active);
    }

    @Override
    public void onResume(ActiveObjective active) {
        schedule(active);
    }

    private void schedule(ActiveObjective active) {
        TimerState state = active.state(STATE);
        active.getRuntimeScope().repeating(() -> {
            if (--state.secondsLeft <= 0) {
                state.secondsLeft = 0;
                expire(active);
            } else {
                active.saveToDatabase();
            }
        }, 20L, 20L);
    }

    private void expire(ActiveObjective active) {
        var holder = active.getHolder();
        try {
            runActions(active, expireActions);
        } finally {
            if (active.isRunning()) {
                holder.removeObjective(active);
                if (!isOptional() && active.getStage() != null && active.getStage().isCurrent(holder)) {
                    if (holder instanceof QEvent event) event.stop(true);
                    if (holder instanceof QPlayer player && active.getStage().getQuest() != null) {
                        player.removeQuest(active.getStage().getQuest());
                    }
                }
            }
        }
    }

    private void runActions(ActiveObjective active, Set<QAction> actions) {
        if (!(active.getHolder() instanceof Quester quester)) return;
        for (QAction action : actions) {
            if (!active.isRunning()) break;
            try {
                action.play(quester);
            } catch (RuntimeException exception) {
                plugin.addRuntimeError(new FriendlyError(active.getComponentPath(),
                        "Failed to execute timer action", exception.getMessage(), "").addStacktrace(exception.getStackTrace()));
            }
        }
    }

    private int secondsFor(Object quester) {
        if (quester instanceof Player bukkitPlayer) {
            QPlayer player = plugin.getDatabaseManager().getCurrentPlayer(bukkitPlayer);
            if (player == null) {
                return timerSeconds;
            }
            ActiveObjective playerTimer = player.getCurrentObjectives().stream()
                    .filter(active -> active.getObjective() == this)
                    .findFirst().orElse(null);
            if (playerTimer != null) {
                return playerTimer.state(STATE).secondsLeft;
            }
            QEvent trackedEvent = player.getTrackedEvent();
            if (trackedEvent != null) {
                return trackedEvent.getCurrentObjectives().stream()
                        .filter(active -> active.getObjective() == this)
                        .findFirst().map(active -> active.state(STATE).secondsLeft).orElse(timerSeconds);
            }
            return timerSeconds;
        }
        if (quester instanceof QPlayer player) {
            return player.getCurrentObjectives().stream()
                    .filter(active -> active.getObjective() == this)
                    .findFirst().map(active -> active.state(STATE).secondsLeft).orElse(timerSeconds);
        }
        if (quester instanceof QEvent event) {
            return event.getCurrentObjectives().stream()
                    .filter(active -> active.getObjective() == this)
                    .findFirst().map(active -> active.state(STATE).secondsLeft).orElse(timerSeconds);
        }
        return timerSeconds;
    }

    private String formatTime(int secondsLeft) {
        int minutes = secondsLeft / 60;
        int seconds = secondsLeft % 60;
        return String.format("%02d:%02d", minutes, seconds);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        timerSeconds = cfg.getInt("time", 60);
        expireActions = cfg.getActions(this,  "onExpire");
        completeActions = cfg.getActions(this, "onComplete");
    }

    private static final class TimerState {
        private int secondsLeft;
    }
}
