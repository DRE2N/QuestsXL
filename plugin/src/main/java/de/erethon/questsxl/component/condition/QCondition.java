package de.erethon.questsxl.component.condition;

import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.player.QPlayer;

public interface QCondition extends QComponent {

    boolean check(Quester quester);

    /** Evaluates visibility/UI state without running success or failure actions. */
    default boolean checkWithoutActions(Quester quester) {
        return check(quester);
    }
    boolean fail(Quester quester);
    boolean success(Quester quester);

    String getDisplayText();
}
