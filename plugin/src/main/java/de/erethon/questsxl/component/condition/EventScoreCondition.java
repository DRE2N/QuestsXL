package de.erethon.questsxl.component.condition;

import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.livingworld.QEvent;

import java.util.Locale;
import java.util.Map;

@QLoadableDoc(
        value = "event_score",
        description = "Checks a score of the event this condition is in. Event scores are changed by the score action with the scope `event` and start at 0 in every run.",
        shortExample = "event_score: score=villagers_lost; value=8",
        longExample = {
                "event_score:",
                "  score: villagers_lost",
                "  value: 8",
                "  mode: at_least",
        }
)
public class EventScoreCondition extends QBaseCondition {

    @QParamDoc(name = "score", description = "The name of the event score.", required = true)
    private String score;
    @QParamDoc(name = "value", description = "The value to compare the score with.", def = "1")
    private int value;
    @QParamDoc(name = "mode", description = "The mode of the condition. Can be 'at_least' or 'at_most', 'exactly' or 'unset'.", def = "at_least")
    private ScoreConditionMode mode;

    @Override
    public boolean checkInternal(Quester quester) {
        QEvent event = quester instanceof QEvent own ? own : findTopParent() instanceof QEvent parent ? parent : null;
        int current = event == null ? 0 : event.getScore(score);
        publishVariables(Map.of("score_value", new QVariable(current)));
        boolean met = switch (mode) {
            case AT_LEAST -> current >= value;
            case AT_MOST -> current <= value;
            case EXACTLY -> current == value;
            case UNSET -> current == 0;
        };
        return met ? success(quester) : fail(quester);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        score = cfg.getString("score");
        value = cfg.getInt("value", 1);
        mode = ScoreConditionMode.valueOf(cfg.getString("mode", "at_least").toUpperCase(Locale.ROOT));
    }
}
