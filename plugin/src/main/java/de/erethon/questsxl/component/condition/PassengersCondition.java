package de.erethon.questsxl.component.condition;

import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;

import java.util.Map;

@QLoadableDoc(
        value = "passengers",
        description = "This condition is successful if the player has any passengers.",
        shortExample = "passengers:",
        longExample = {
                "passengers:",
        }
)
public class PassengersCondition extends QBaseCondition {

    @Override
    public boolean checkInternal(Quester quester) {
        if (quester instanceof QPlayer player) {
            int i = 0;
            for (Entity passenger : player.getPlayer().getPassengers()) {
                if (passenger.getType() != EntityType.BLOCK_DISPLAY && passenger.getType() != EntityType.ITEM_DISPLAY && passenger.getType() != EntityType.TEXT_DISPLAY) {
                    i++;
                }
            }
            publishVariables(Map.of("passenger_count", new QVariable(i)));
            if (i > 0) {
                return success(quester);
            }
        }
        return fail(quester);
    }

}
