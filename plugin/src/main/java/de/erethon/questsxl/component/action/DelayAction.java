package de.erethon.questsxl.component.action;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.quest.HeldActions;
import de.erethon.questsxl.quest.QQuest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@QLoadableDoc(
        value = "delay",
        description = "Delays the execution of a list of actions by a certain amount of time.",
        shortExample = "<no short syntax>",
        longExample = {
                "delay:",
                "  duration: 10",
                "  actions:",
                "    - 'message: message=Hello world'"
        }
)
public class DelayAction extends QBaseAction implements ResumableAction {

    private final QuestsXL plugin = QuestsXL.get();

    @QParamDoc(name = "duration", description = "The duration in seconds — supports %variables%", def="0", required = true)
    private String rawDelay;
    @QParamDoc(name = "actions", description = "The list of actions to execute after the delay", required = true)
    private Set<QAction> actions;

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        // Resolve before scheduling — ExecutionContext won't be available on later ticks
        ExecutionContext ctx = ExecutionContext.current();
        final long delay = ctx != null ? ctx.resolveLong(rawDelay) : parseLong(rawDelay);
        List<QAction> tmp = new ArrayList<>(actions);
        var event = eventContext(quester);
        var scope = event == null ? null : event.getStageTasks();
        if (event != null && (scope == null || scope.isClosed())) return;
        HeldActions held = event == null ? HeldActions.of(quester, this) : null;
        if (held != null) {
            held.holdFor(this, Math.max(0, delay));
            return;
        }
        var variables = ExecutionContext.snapshotVariables();
        Runnable delayed = () -> {
            try (var frame = ExecutionContext.rebind(quester, this)) {
                ExecutionContext.publishVariables(variables);
                for (QAction action : tmp) {
                    if (scope != null && scope.isClosed()) return;
                    action.play(quester);
                }
                if (scope == null || !scope.isClosed()) onFinish(quester);
            }
        };
        if (scope == null) plugin.getServer().getScheduler().runTaskLater(plugin, delayed, Math.max(0, delay) * 20);
        else scope.later(delayed, Math.max(0, delay) * 20);
    }

    @Override
    public void resume(Quester quester) {
        for (QAction action : actions) action.play(quester);
        onFinish(quester);
    }

    private static long parseLong(String s) {
        try { return Long.parseLong(s); } catch (NumberFormatException e) { return 0; }
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        actions = cfg.getActions(this, "actions");
        rawDelay = cfg.getString("duration", "0");
        if (actions.isEmpty()) {
            throw new RuntimeException("Action list is empty.");
        }
        if (findTopParent() instanceof QQuest quest) quest.addResumable(this);
    }
}
