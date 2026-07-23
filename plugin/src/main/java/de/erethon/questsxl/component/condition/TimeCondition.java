package de.erethon.questsxl.component.condition;

import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.content.ComponentNode;
import de.erethon.questsxl.content.ComponentValidationContributor;
import de.erethon.questsxl.content.ContentDiagnostic;
import de.erethon.questsxl.content.ContentValidator;
import de.erethon.questsxl.content.DiagnosticSeverity;

import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.List;

@QLoadableDoc(
        value = "time",
        description = "Checks if the current time is between min and max time.",
        shortExample = "time: minHour=18; minMinute=0; maxHour=20; maxMinute=0 #18:00 - 20:00",
        longExample = {
                "time:",
                "  minHour: 18",
                "  minMinute: 0",
                "  maxHour: 20",
                "  maxMinute: 0",
                "  timeZone: ECT"
        }
)
public class TimeCondition extends QBaseCondition implements ComponentValidationContributor {

    private static final Set<String> LEGACY_TIME_ZONE_IDS = Set.of(TimeZone.getAvailableIDs());

    private ZoneId zoneId = resolveZoneId("ECT");

    @QParamDoc(name = "minHour", description = "The minimum hour.")
    int minHour;
    @QParamDoc(name = "minMinute", description = "The minimum minute.")
    int minMinute;
    @QParamDoc(name = "maxHour", description = "The maximum hour.")
    int maxHour;
    @QParamDoc(name = "maxMinute", description = "The maximum minute.")
    int maxMinute;

    @Override
    public boolean checkInternal(Quester quester) {
        LocalTime now = LocalTime.now(zoneId);
        int hour = now.getHour();
        int minute = now.getMinute();
        publishVariables(Map.of("time_hour", new QVariable(hour), "time_minute", new QVariable(minute)));
        if (hour > maxHour || hour < minHour) {
            return fail(quester);
        }
        if (hour == minHour && minute < minMinute) {
            return fail(quester);
        }
        if (hour == maxHour && minute > maxMinute) {
            return fail(quester);
        }
        return success(quester);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        minHour = cfg.getInt("minHour");
        minMinute = cfg.getInt("minMinute");
        maxHour = cfg.getInt("maxHour");
        maxMinute = cfg.getInt("maxMinute");
        String timeZone = cfg.getString("timeZone", "ECT");
        zoneId = resolveZoneId(timeZone);
    }

    static ZoneId resolveZoneId(String configuredId) {
        String id = configuredId == null ? "" : configuredId.trim();
        if (id.isEmpty()) throw new IllegalArgumentException("timeZone must not be empty");
        try {
            return ZoneId.of(id, ZoneId.SHORT_IDS);
        } catch (DateTimeException modernIdFailure) {
            if (LEGACY_TIME_ZONE_IDS.contains(id)) {
                return TimeZone.getTimeZone(id).toZoneId();
            }
            throw new IllegalArgumentException("Unknown time-zone ID: " + id, modernIdFailure);
        }
    }

    @Override
    public List<ContentValidator<ComponentNode>> contentValidators() {
        return List.of((node, context, diagnostics) -> {
            String configured = node.parameter("timeZone");
            if (configured == null) return; // Runtime default ECT is supported.
            try {
                resolveZoneId(configured);
            } catch (IllegalArgumentException exception) {
                diagnostics.accept(new ContentDiagnostic("QXL-INVALID-TIME-ZONE", DiagnosticSeverity.ERROR,
                        exception.getMessage(), "Use an IANA zone such as Europe/Berlin or a supported legacy ID.",
                        node.source().kind(), node.source().id(), node.source().path(),
                        node.path() + ".timeZone", null, null, node.type(), configured));
            }
        });
    }
}
