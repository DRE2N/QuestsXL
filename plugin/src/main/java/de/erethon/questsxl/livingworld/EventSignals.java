package de.erethon.questsxl.livingworld;

import de.erethon.questsxl.common.ObjectiveHolder;
import de.erethon.questsxl.component.objective.ActiveObjective;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** One source can advance several matching objectives in its original stage, and earn credit once. */
final class EventSignals {
    private final Map<Source, Claim> claims = new HashMap<>();

    record Source(EventParticipationProfile.Signal type, UUID entity) {}
    private record Claim(int stage, Set<UUID> objectives) {}

    boolean award(QEvent event, EventParticipationProfile profile, ActiveObjective objective,
                  EventParticipationProfile.Signal kind, UUID entity, ObjectiveHolder instigator) {
        if (!event.isCurrentStage(objective.getStage()) || !objective.isRunning()) return false;
        Source source = entity == null ? null : new Source(kind, entity);
        boolean first = source == null || !seen(source);
        if (source != null && !accept(source, objective.getStage().getId(), objective.getActivationId())) {
            event.getTrace().add("rejected", "Duplicate " + kind + " for " + objective.getComponentPath());
            return false;
        }
        int points = profile.points(kind);
        if (first && points > 0) {
            event.withObjectiveInstigator(instigator, () -> event.getActionContributors().stream()
                    .filter(event::acceptsSignalFrom).forEach(player -> event.participate(player, points, kind)));
        }
        event.getTrace().add("signal", kind + " counted for " + objective.getComponentPath());
        return true;
    }

    boolean accept(Source source, int stage, UUID objective) {
        Claim claim = claims.computeIfAbsent(source, ignored -> new Claim(stage, new HashSet<>()));
        return claim.stage() == stage && claim.objectives().add(objective);
    }

    boolean seen(Source source) {
        return claims.containsKey(source);
    }

    void clear() {
        claims.clear();
    }
}
