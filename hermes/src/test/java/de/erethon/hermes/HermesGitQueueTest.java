package de.erethon.hermes;

import de.erethon.hermes.HermesGitExportService.DirtyEntry;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HermesGitQueueTest {

    @Test
    void keepsWhatWasPublishedDuringAPush() {
        DirtyEntry pushed = new DirtyEntry("quests/a.yml", "/live/a.yml", false, "10:00");
        DirtyEntry old = new DirtyEntry("quests/b.yml", "/live/b.yml", false, "10:01");
        DirtyEntry again = new DirtyEntry("quests/b.yml", "/live/b.yml", false, "10:05");
        DirtyEntry added = new DirtyEntry("quests/c.yml", "/live/c.yml", true, "10:06");
        Map<String, DirtyEntry> entries = new LinkedHashMap<>();
        for (DirtyEntry entry : List.of(pushed, again, added)) entries.put(entry.gitPath(), entry);

        HermesGitExportService.removeDone(entries, List.of(pushed, old));

        assertEquals(Set.of("quests/b.yml", "quests/c.yml"), entries.keySet());
        assertEquals(again, entries.get("quests/b.yml"));
    }
}
