package de.erethon.questsxl.component.action;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.error.FriendlyError;
import org.bukkit.scheduler.BukkitTask;
import de.erethon.questsxl.common.ObjectiveHolder;
import de.erethon.questsxl.runtime.ComponentStateStore;
import de.erethon.questsxl.runtime.RuntimeScope;
import de.erethon.questsxl.runtime.RuntimeStateContext;
import de.erethon.questsxl.runtime.RuntimeStateSpec;

import java.util.Set;

@QLoadableDoc(
        value = "repeat",
        description = "Repeats a set of actions a specified amount of times with a delay between each repetition.",
        shortExample = "<no short syntax>",
        longExample = {
                "repeat:",
                "  delay: 10",
                "  repetitions: 5",
                "  actions:",
                "    - 'message: message=Hello world'"
        }
)
public class RepeatAction extends QBaseAction {

    private transient final QuestsXL plugin = QuestsXL.get();

    @QParamDoc(name = "delay", unit = "ticks", description = "The delay between each repetition in ticks — supports %variables%", def="0")
    String rawDelay;
    @QParamDoc(name = "repetitions", description = "The amount of repetitions — supports %variables%", def = "1")
    String rawRepetitions;
    @QParamDoc(name = "actions", description = "The list of actions to repeat", required = true)
    Set<QAction> actions;

    private static final RuntimeStateSpec<RepeatState> STATE = RuntimeStateSpec.invocation(
            "repeat", ignored -> new RepeatState());

    @Override
    public java.util.Optional<RuntimeStateSpec<RepeatState>> runtimeStateSpec() {
        return java.util.Optional.of(STATE);
    }

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        // Resolve before scheduling — ExecutionContext won't be available on later ticks
        ExecutionContext ctx = ExecutionContext.current();
        final long delay = ctx != null ? ctx.resolveLong(rawDelay) : parseLong(rawDelay);
        final int repetitions = ctx != null ? ctx.resolveInt(rawRepetitions) : parseInt(rawRepetitions);
        var event = eventContext(quester);
        RuntimeScope scope = event == null ? new RuntimeScope() : event.getStageTasks();
        if (scope == null || scope.isClosed()) return;
        ComponentStateStore store = new ComponentStateStore();
        RepeatState state = store.state(this, STATE,
                new RuntimeStateContext((ObjectiveHolder) quester, scope));
        var variables = ExecutionContext.snapshotVariables();
        state.task = scope.repeating(() -> {
            try (var frame = ExecutionContext.rebind(quester, this)) {
                ExecutionContext.publishVariables(variables);
                if (state.current >= repetitions) {
                    state.task.cancel();
                    onFinish(quester);
                    return;
                }
                state.current++;
                for (QAction action : actions) {
                    if (scope.isClosed()) return;
                    try {
                        action.play(quester);
                    } catch (RuntimeException exception) {
                        plugin.addRuntimeError(new FriendlyError(id, "Failed to execute repeat action",
                                exception.getMessage(), quester.getName()).addStacktrace(exception.getStackTrace()));
                    }
                }
            }
        }, Math.max(0L, delay), Math.max(1L, delay));
    }

    private static long parseLong(String s) {
        try { return Long.parseLong(s); } catch (NumberFormatException e) { return 0; }
    }

    private static int parseInt(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 1; }
    }

    @Override
    public void cancel() {
        // Invocation scopes are independent and cancel themselves when complete.
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        actions = cfg.getActions(this, "actions");
        rawDelay = cfg.getString("delay", "0");
        rawRepetitions = cfg.getString("repetitions", "1");
    }

    private static final class RepeatState {
        private int current;
        private BukkitTask task;
    }
}
