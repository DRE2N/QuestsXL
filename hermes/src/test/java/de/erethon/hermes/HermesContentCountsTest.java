package de.erethon.hermes;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HermesContentCountsTest {

    private final List<Runnable> queued = new ArrayList<>();
    private int runs;

    private final HermesContentCounts counts = new HermesContentCounts(
            List.of(HermesContentType.QUESTS, HermesContentType.EVENTS), type -> {
                runs++;
                if (type == HermesContentType.EVENTS) throw new IOException("missing plugin");
                return 22;
            }, queued::add);

    @Test
    void readersNeverWaitAndRecountsDoNotPileUp() {
        counts.refreshIfOutdated();
        counts.refreshIfOutdated();
        assertEquals(1, queued.size());
        assertEquals(OptionalInt.empty(), counts.get(HermesContentType.QUESTS));

        queued.removeFirst().run();
        assertEquals(OptionalInt.of(22), counts.get(HermesContentType.QUESTS));
        assertEquals(OptionalInt.of(0), counts.get(HermesContentType.EVENTS));

        counts.refreshIfOutdated();
        assertEquals(0, queued.size());
        assertEquals(2, runs);
    }

    @Test
    void listedNumberReplacesTheCachedOne() {
        counts.refreshIfOutdated();
        queued.removeFirst().run();
        counts.set(HermesContentType.QUESTS, 23);
        counts.set(HermesContentType.TRANSLATIONS, 5);
        assertEquals(OptionalInt.of(23), counts.get(HermesContentType.QUESTS));
        assertEquals(OptionalInt.empty(), counts.get(HermesContentType.TRANSLATIONS));
    }
}
