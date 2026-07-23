package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.event.QEventCompleteEvent;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

@QLoadableDoc(
        value = "complete_event",
        description = "Completed when a specific event is completed by the player.",
        shortExample = "complete_event: event=dragon_slaying",
        longExample = {
                "complete_event:",
                "  event: 'dragon_slaying'",
                "  minParticipation: 50"
        }
)
public class CompleteEventObjective extends QBaseObjective<QEventCompleteEvent> {

    @QParamDoc(name = "event", description = "The ID of the event that needs to be completed to fulfill this objective.", required = true)
    private final Set<String> eventIDs = new LinkedHashSet<>();
    @QParamDoc(name = "minParticipation", description = "The minimum participation percentage required to complete the objective.", def = "0")
    private int minParticipation = 0;

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        String events = String.join(", ", eventIDs);
        return QTranslatable.fromString("de=Schließe Event " + events + " ab; en=Complete event " + events);
    }

    @Override
    public Class<QEventCompleteEvent> getEventType() {
        return QEventCompleteEvent.class;
    }

    @Override
    public void check(ActiveObjective activeObjective, QEventCompleteEvent event) {
        if (!conditions(event.getPlayer())) {
            return;
        }
        if (!eventIDs.isEmpty() && !eventIDs.contains(event.getQEvent().getId())) {
            return;
        }
        if (event.getParticipation() < minParticipation) {
            return;
        }
        complete(event.getQPlayer(), this, event.getQEvent());
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        eventIDs.clear();
        String[] configuredEvents = cfg.getStringArray("event", new String[0]);
        Arrays.stream(configuredEvents).map(String::trim).filter(value -> !value.isEmpty()).forEach(eventIDs::add);
        if (eventIDs.isEmpty()) {
            plugin.addRuntimeError(new FriendlyError(findTopParent().id(), "Invalid event objective", "No event ID specified.", "Add at least one valid event ID."));
        }
        minParticipation = cfg.getInt("minParticipation", 0);
    }
}
