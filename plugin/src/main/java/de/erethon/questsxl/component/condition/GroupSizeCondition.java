package de.erethon.questsxl.component.condition;

import de.erethon.aergia.Aergia;
import de.erethon.aergia.group.Group;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.player.QPlayer;

import java.util.Map;

@QLoadableDoc(
        value = "group_size",
        description = "Checks if the player's current group is between min and max group size. Requires Aergia to be installed.",
        shortExample = "group_size: min=2; max=5",
        longExample = {
                "group_size:",
                "  min: 2",
                "  max: 5",
        }
)
public class GroupSizeCondition extends QBaseCondition {

    @QParamDoc(name = "min", description = "The minimum group size.", def = "1")
    int min;
    @QParamDoc(name = "max", description = "The maximum group size.", def = "5")
    int max;

    @Override
    protected boolean checkInternal(Quester quester) {
        if (!(quester instanceof QPlayer player)) {
            return fail(quester);
        }
        Group group = Aergia.inst().getGroupManager().getGroup(player.getPlayer());
        if (group != null) {
            int groupSize = group.getSize();
            publishVariables(Map.of("group_size", new QVariable(groupSize)));
            if (groupSize >= min && groupSize <= max) {
                return success(quester);
            }
        } else {
            publishVariables(Map.of("group_size", new QVariable(0)));
        }
        return fail(quester);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        min = cfg.getInt("min", 1);
        max = cfg.getInt("max", 5);
    }
}
