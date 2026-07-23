package de.erethon.questsxl.component.condition;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.livingworld.EventState;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.player.QPlayer;

import java.util.Locale;
import java.util.Map;

@QLoadableDoc(
        value = "event_state",
        description = "Checks if the specified event is in the specified state.",
        shortExample = "event_state: event=example_event; state=active",
        longExample = {
                "event_state:",
                "  event: example_event",
                "  state: active",
        }
)
public class EventStateCondition extends QBaseCondition {

    QuestsXL plugin = QuestsXL.get();

    @QParamDoc(name = "event", description = "The ID of the event.")
    String eventId;
    @QParamDoc(name = "state", description = "The state the event should be in. One of `active`, `inactive`, `completed` or `disabled`", def = "active")
    EventState state;

    @Override
    public boolean checkInternal(Quester quester) {
        if (quester instanceof QEvent e) {
            QEvent configuredEvent = eventId == null ? null : plugin.getEventManager().getByID(eventId);
            QEvent conditionEvent = configuredEvent != null ? configuredEvent : e;
            publishEventVariables(conditionEvent);
            if (conditionEvent.getState() == state) {
                return success(e);
            }
        }
        if (quester instanceof QPlayer p) {
            QComponent top = findTopParent();
            QEvent configuredEvent = eventId == null ? null : plugin.getEventManager().getByID(eventId);
            QEvent resolvedEvent = configuredEvent != null ? configuredEvent : (top instanceof QEvent e2 ? e2 : null);
            if (resolvedEvent == null) return fail(quester);
            publishEventVariables(resolvedEvent);
            if (resolvedEvent.getState() == state) {
                return success(p);
            }
        }
        return fail(quester);
    }

    private void publishEventVariables(QEvent event) {
        publishVariables(Map.of(
                "event_state", new QVariable(event.getState().name().toLowerCase(Locale.ROOT)),
                "event_id", new QVariable(event.getId())));
    }


    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        if (cfg.contains("event")) {
            eventId = cfg.getString("event");
        }
        state = EventState.valueOf(cfg.getString("state", "active").toUpperCase(Locale.ROOT));
    }

}
