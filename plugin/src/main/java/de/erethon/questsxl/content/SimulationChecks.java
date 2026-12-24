package de.erethon.questsxl.content;

import de.erethon.questsxl.livingworld.EventParticipationProfile;
import de.erethon.questsxl.simulation.ScriptSimulator;
import org.bukkit.configuration.ConfigurationSection;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Plays every event and quest through and reports where it gets stuck or ends the wrong way. */
final class SimulationChecks {
    private static final int PLAYERS = 3;

    private SimulationChecks() {}

    static void validate(List<CompiledContent> documents, List<ContentDiagnostic> diagnostics) {
        Map<String, EventParticipationProfile> profiles = profiles(documents);
        for (CompiledContent content : documents) {
            boolean event = content.source().kind() == ContentKind.EVENT;
            if (!event && content.source().kind() != ContentKind.QUEST || !content.document().isConfigurationSection("stages")) continue;
            List<ContentDiagnostic> known = diagnostics.stream().filter(diagnostic -> content.source().path().equals(diagnostic.source())).toList();
            try {
                var profile = profiles.getOrDefault(content.document().getString("participationProfile", ""), EventParticipationProfile.NONE);
                var report = event ? ScriptSimulator.event(content.source().id(), content.document(), profile, PLAYERS)
                        : ScriptSimulator.quest(content.source().id(), content.document());
                for (var finding : report.findings()) {
                    // Other checks explain the same problem with more detail.
                    if (known.stream().anyMatch(diagnostic -> explains(diagnostic.path(), finding.path()))) continue;
                    diagnostics.add(new ContentDiagnostic("QXL-SIMULATION", DiagnosticSeverity.WARNING, finding.message(),
                            finding.hint().isEmpty() ? null : finding.hint(), content.source().kind(), content.source().id(),
                            content.source().path(), finding.path(), null, null, null, null));
                }
            } catch (RuntimeException ignored) {
                // Broken scripts are reported by the checks for their components.
            }
        }
    }

    private static boolean explains(String reported, String found) {
        boolean stage = found.matches("stages\\.[^.]+");
        return reported.equals(found) || !stage && reported.startsWith(found + ".");
    }

    private static Map<String, EventParticipationProfile> profiles(List<CompiledContent> documents) {
        Map<String, EventParticipationProfile> profiles = new HashMap<>();
        for (CompiledContent content : documents) {
            if (content.source().kind() != ContentKind.PARTICIPATION_PROFILES) continue;
            for (String id : content.document().getKeys(false)) {
                ConfigurationSection section = content.document().getConfigurationSection(id);
                try {
                    if (section != null) profiles.put(id, EventParticipationProfile.read(section));
                } catch (IllegalArgumentException ignored) {
                    // Reported by the world content checks.
                }
            }
        }
        return profiles;
    }
}
