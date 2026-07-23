package de.erethon.questsxl.component.action;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.livingworld.QEvent;

@QLoadableDoc(
        value = "start_event",
        description = "Starts an event.",
        shortExample = "start_event: event=example_event",
        longExample = {
                "start_event:",
                "  event: example_event",
                "  skipConditions: true"
        }
)
public class StartEventAction extends QBaseAction {

    QuestsXL plugin = QuestsXL.get();

    @QParamDoc(name = "event", description = "The ID of the event to start", required = true)
    String eventId;
    @QParamDoc(name = "skipConditions", description = "Whether to skip the event's conditions", def = "false")
    boolean skipConditions = false;

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        QEvent event = plugin.getEventManager().getByID(eventId);
        if (event == null) throw new IllegalStateException("Event " + eventId + " is not loaded");
        event.startFromAction(skipConditions);
        onFinish(quester);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        eventId = cfg.getString("event");
        skipConditions = cfg.getBoolean("skipConditions", false);
    }
}
