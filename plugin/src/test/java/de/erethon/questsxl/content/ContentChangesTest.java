package de.erethon.questsxl.content;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ContentChangesTest {

    private static final String QUEST = """
            stages:
              1:
                objectives:
                  - key: talk
                    type: stub
            """;

    @Test
    void onlyReportsWhatBehavesDifferently() {
        var changes = ContentChanges.between(
                snapshot(source(ContentKind.QUEST, "quests/same.yml", QUEST), source(ContentKind.QUEST, "quests/other.yml", QUEST),
                        source(ContentKind.QUEST, "quests/gone.yml", QUEST)),
                snapshot(source(ContentKind.QUEST, "quests/moved/same.yml", "# A comment\n" + QUEST), source(ContentKind.QUEST, "quests/other.yml", QUEST + "  2: {}\n"),
                        source(ContentKind.QUEST, "quests/added.yml", QUEST)));

        assertEquals(List.of("other", "added", "gone"), changes.of(ContentKind.QUEST).stream().map(ContentChanges.Change::id).toList());
        assertNull(changes.of(ContentKind.QUEST).get(1).before());
        assertNull(changes.of(ContentKind.QUEST).get(2).after());
        assertFalse(changes.touches(ContentKind.EVENT));
    }

    @Test
    void theOrderOfStagesCounts() {
        String first = "stages:\n  1: {}\n  2: {}\n", second = "stages:\n  2: {}\n  1: {}\n";
        assertFalse(ContentChanges.between(snapshot(source(ContentKind.QUEST, "quests/a.yml", first)),
                snapshot(source(ContentKind.QUEST, "quests/a.yml", second))).isEmpty());
    }

    @Test
    void aDisabledQuestIsGone() {
        var changes = ContentChanges.between(snapshot(source(ContentKind.QUEST, "quests/a.yml", QUEST)),
                snapshot(source(ContentKind.QUEST, "quests/disabled/a.yml", QUEST)));
        assertNull(changes.of(ContentKind.QUEST).getFirst().after());
    }

    @Test
    void followsMacrosAndProfiles() {
        String macros = """
                inner:
                  message: %s
                outer:
                  call_inner: ''
                unrelated:
                  message: Same
                """;
        ContentSource[] users = {
                source(ContentKind.QUEST, "quests/nested.yml", QUEST + "onStart:\n  call_outer_2: ''\n"),
                source(ContentKind.QUEST, "quests/unrelated.yml", QUEST + "onStart:\n  call_unrelated: ''\n"),
                source(ContentKind.EVENT, "events/scored.yml", QUEST + "participationProfile: fight\n")};
        var changes = ContentChanges.between(
                snapshot(source(ContentKind.MACRO, "macros/m.yml", macros.formatted("Old")), source(ContentKind.PARTICIPATION_PROFILES, "participationProfiles.yml", "fight:\n  kill: 1\n"), users[0], users[1], users[2]),
                snapshot(source(ContentKind.MACRO, "macros/m.yml", macros.formatted("New")), source(ContentKind.PARTICIPATION_PROFILES, "participationProfiles.yml", "fight:\n  kill: 2\n"), users[0], users[1], users[2]));

        assertEquals(List.of("nested"), changes.of(ContentKind.QUEST).stream().map(ContentChanges.Change::id).toList());
        assertEquals(List.of("scored"), changes.of(ContentKind.EVENT).stream().map(ContentChanges.Change::id).toList());
    }

    @Test
    void oldErrorsElsewhereDoNotBlock() {
        ContentSource changed = source(ContentKind.QUEST, "quests/a.yml", QUEST), other = source(ContentKind.QUEST, "quests/b.yml", QUEST);
        var changes = ContentChanges.between(snapshot(other), snapshot(changed, other));
        var known = ContentDiagnostic.error("OLD", "Known", other, "stages");
        var fresh = ContentDiagnostic.error("NEW", "Broken by the change", other, "stages");
        var own = ContentDiagnostic.error("OLD", "Known", changed, "stages");

        assertEquals(List.of(fresh, own), changes.blocking(List.of(known, own), List.of(known, fresh, own)));
    }

    private static ContentSource source(ContentKind kind, String path, String yaml) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        return new ContentSource(kind, name.substring(0, name.lastIndexOf('.')), path, yaml);
    }

    private static ContentSnapshot snapshot(ContentSource... sources) {
        return new ContentCompiler(new ContentValidatorRegistry()).compile(List.of(sources)).snapshot().orElseThrow();
    }
}
