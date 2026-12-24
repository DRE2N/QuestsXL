package de.erethon.questsxl.component.action;

import de.erethon.questsxl.common.Scorable;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.player.QPlayer;

enum Scope {
    GLOBAL,
    PLAYER,
    EVENT
}

enum Operation {
    ADD,
    REMOVE,
    SET,
    RESET
}

@QLoadableDoc(
        value = "score",
        description = """
                Modifies a score value. The score can be global, player-specific or event-specific.\s
                Scores are a powerful tool to track player progress and can be used in conditions and actions.\
                
                For example, you could add 1 to a score called enemy_threat every time a player kills a mob during an event, and if the score reaches a certain value, you could spawn a boss.""",
        shortExample = "score: score=enemy_threat; value=1; operation=add; scope=event",
        longExample = {
                "score:",
                "  score: enemy_threat",
                "  value: 1",
                "  operation: add",
                "  scope: event"
        }
)
public class ScoreAction extends QBaseAction {

    QuestsXL plugin = QuestsXL.get();

    @QParamDoc(name = "score", description = "The score to modify", required = true)
    private String score;
    @QParamDoc(name = "value", description = "The value to add, remove, set or reset — supports %variables%", def = "1")
    private String rawAmount;
    @QParamDoc(name = "scope", description = "The scope of the score. One of `global`, `player` or `event`", def = "`player`")
    private Scope scope;
    @QParamDoc(name = "operation", description = "The operation to perform. One of `add`, `remove`, `set` or `reset`", def = "`add`")
    private Operation operation;

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        ExecutionContext ctx = ExecutionContext.current();
        int amount = ctx != null ? ctx.resolveInt(rawAmount) : parseInt(rawAmount);
        switch (scope) {
            case GLOBAL -> {
                switch (operation) {
                    case ADD -> plugin.addScore(score, amount);
                    case REMOVE -> plugin.removeScore(score, amount);
                    case SET -> plugin.setScore(score, amount);
                    case RESET -> plugin.setScore(score, 0);
                }
            }
            case PLAYER -> {
                final int resolvedAmount = amount;
                execute(quester, player -> modifyScore(player, resolvedAmount));
            }
            case EVENT -> {
                QEvent event = eventContext(quester);
                if (event == null) throw new IllegalArgumentException("Only events have event scores (" + score + ").");
                modifyScore(event, amount);
            }
        }
        onFinish(quester);
    }

    private void modifyScore(Scorable holder, int amount) {
        switch (operation) {
            case ADD -> holder.addScore(score, amount);
            case REMOVE -> holder.removeScore(score, amount);
            case SET -> holder.setScore(score, amount);
            case RESET -> holder.setScore(score, 0);
        }
    }

    private static int parseInt(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        score = cfg.getString("score");
        rawAmount = cfg.getString("value", "1");
        scope = Scope.valueOf(cfg.getString("scope", "player").toUpperCase());
        operation = Operation.valueOf(cfg.getString("operation", "add").toUpperCase());
    }
}
