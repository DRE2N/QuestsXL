package de.erethon.questsxl.component.condition;

import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.Quester;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

@QLoadableDoc(
        value = "inverted",
        description = "Inverts nested conditions and combines their inverted results using AND or OR.",
        shortExample = "<no short syntax>",
        longExample = {
                "inverted:",
                "  mode: and",
                "  conditions:",
                "  - event_state: id=example; state=disabled",
        }
)
public class InvertedCondition extends QBaseCondition {

    public enum Mode {
        AND,
        OR
    }

    @QParamDoc(name = "mode", description = "How to combine the inverted condition results. AND requires every nested condition to fail; OR requires at least one nested condition to fail.", def = "OR")
    private Mode mode = Mode.OR;

    @QParamDoc(name = "conditions", description = "The conditions whose results are inverted before they are combined.", required = true)
    Set<QCondition> conditions = new LinkedHashSet<>();

    @Override
    public boolean checkInternal(Quester quester) {
        for (QCondition condition : conditions) {
            boolean invertedResult = !condition.check(quester);
            if (mode == Mode.OR && invertedResult) {
                return success(quester);
            }
            if (mode == Mode.AND && !invertedResult) {
                return fail(quester);
            }
        }
        return mode == Mode.AND ? success(quester) : fail(quester);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        mode = Mode.valueOf(cfg.getString("mode", "OR").trim().toUpperCase(Locale.ROOT));
        conditions = cfg.getConditions(this, "conditions");
    }

}
