package de.erethon.questsxl.component.condition;

import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.script.VariableProvider;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import de.erethon.questsxl.common.script.QVariable;

public abstract class QBaseCondition implements QCondition {

    private static final ThreadLocal<Integer> SUPPRESSED_ACTION_DEPTH = new ThreadLocal<>();

    String display = "";
    private final Set<QAction> failActions = new LinkedHashSet<>();
    private final Set<QAction> successActions = new LinkedHashSet<>();

    private QComponent parent;
    private String componentPath;

    /**
     * Wraps subclass check logic with ExecutionContext lifecycle and VariableProvider publishing.
     * Subclasses implement {@link #checkInternal(Quester)} instead of overriding this method.
     */
    @Override
    public final boolean check(Quester quester) {
        ExecutionContext.push(quester, this);
        try {
            return checkInternal(quester);
        } finally {
            ExecutionContext.pop();
        }
    }

    @Override
    public final boolean checkWithoutActions(Quester quester) {
        Integer currentDepth = SUPPRESSED_ACTION_DEPTH.get();
        SUPPRESSED_ACTION_DEPTH.set(currentDepth == null ? 1 : currentDepth + 1);
        try {
            return check(quester);
        } finally {
            int depth = SUPPRESSED_ACTION_DEPTH.get() - 1;
            if (depth == 0) SUPPRESSED_ACTION_DEPTH.remove();
            else SUPPRESSED_ACTION_DEPTH.set(depth);
        }
    }

    /**
     * Implement condition logic here. Call {@link #success(Quester)} or {@link #fail(Quester)} to return.
     * Variables must be published before calling fail()/success() so they are available to those actions.
     */
    protected abstract boolean checkInternal(Quester quester);

    /**
     * Publishes values into the current invocation only. Components must use this
     * instead of retaining the result of a check on the shared content definition.
     */
    protected final void publishVariables(Map<String, QVariable> variables) {
        ExecutionContext.publishVariables(variables);
    }

    @Override
    public boolean fail(Quester quester) {
        if (this instanceof VariableProvider provider) {
            ExecutionContext.publishVariables(provider.provideVariables(quester));
        }
        if (SUPPRESSED_ACTION_DEPTH.get() == null) {
            for (QAction action : failActions) {
                action.play(quester);
            }
        }
        return false;
    }

    @Override
    public boolean success(Quester quester) {
        if (this instanceof VariableProvider provider) {
            ExecutionContext.publishVariables(provider.provideVariables(quester));
        }
        if (SUPPRESSED_ACTION_DEPTH.get() == null) {
            for (QAction action : successActions) {
                action.play(quester);
            }
        }
        return true;
    }

    @Override
    public String getDisplayText() {
        return display;
    }

    @Override
    public QComponent getParent() {
        return parent;
    }

    @Override
    public void setParent(QComponent parent) {
        this.parent = parent;
    }

    @Override
    public String componentPath() {
        return componentPath == null ? id() : componentPath;
    }

    @Override
    public void setComponentPath(String path) {
        this.componentPath = path;
    }

    @Override
    public String id() {
        return this.getClass().getSimpleName();
    }

    @Override
    public void load(QConfig cfg) {
        String displayText = cfg.getString("displayText");
        if (displayText == null || displayText.equals("none")) {
            display = null;
        } else {
            display = displayText;
        }
        if (cfg.contains("onFail")) {
            failActions.addAll(cfg.getActions(this, "onFail"));
        }
        if (cfg.contains("onSuccess")) {
            successActions.addAll(cfg.getActions(this, "onSuccess"));
        }
    }

}
