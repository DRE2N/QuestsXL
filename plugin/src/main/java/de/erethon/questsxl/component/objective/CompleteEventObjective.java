package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.content.ComponentValidationContributor;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.event.QEventCompleteEvent;
import de.erethon.questsxl.livingworld.EventSelector;
import de.erethon.questsxl.livingworld.QEvent;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@QLoadableDoc(
        value = "complete_event",
        description = "Completed when a specific event is completed by the player.",
        shortExample = "complete_event: event=dragon_slaying",
        longExample = {
                "complete_event:",
                "  event: 'dragon_slaying'",
                "  minParticipation: 50",
                "",
                "complete_event:",
                "  select: world_events",
                "  exclude: 'dragon_slaying'"
        }
)
public class CompleteEventObjective extends QBaseObjective<QEventCompleteEvent> implements ComponentValidationContributor {

    @QParamDoc(name = "event", description = "The IDs of the events that count. Leave it out to use select.")
    private final Set<String> eventIDs = new LinkedHashSet<>();
    @QParamDoc(name = "select", description = "Counts events by what they are, also ones that are added later. world_events for all public events and incidents, fixed_events or incidents for one kind. Events for training and testing never count.")
    private EventSelector selector;
    @QParamDoc(name = "exclude", description = "The IDs of events and incidents that select leaves out.")
    private final Set<String> excluded = new LinkedHashSet<>();
    @QParamDoc(name = "minParticipation", description = "The minimum participation percentage required to complete the objective.", def = "0")
    private int minParticipation = 0;

    @Override
    public List<List<String>> requiredParameterGroups() {
        return List.of(List.of("event", "select"));
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        if (selector != null && eventIDs.isEmpty()) return QTranslatable.fromString(switch (selector.kind()) {
            case INCIDENTS -> "de=Hilf bei einem Zwischenfall; en=Help with an incident";
            default -> "de=Schließe ein Ereignis ab; en=Complete an event";
        });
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
        QEvent completed = event.getQEvent();
        boolean named = eventIDs.contains(completed.getId());
        boolean selected = selector != null && selector.matches(plugin.getEventManager().contentId(completed), completed.getPurpose(), completed.isIncident());
        if (!named && !selected) {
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
        excluded.clear();
        Arrays.stream(cfg.getStringArray("exclude", new String[0])).map(value -> value.trim().toLowerCase(Locale.ROOT)).filter(value -> !value.isEmpty()).forEach(excluded::add);
        String select = cfg.getString("select", "");
        selector = select.isBlank() ? null : new EventSelector(EventSelector.Kind.byName(select), excluded);
        if (eventIDs.isEmpty() && selector == null) {
            plugin.addRuntimeError(new FriendlyError(findTopParent().id(), "Invalid event objective", "No event ID specified.", "Add at least one valid event ID."));
        }
        minParticipation = cfg.getInt("minParticipation", 0);
    }
}
