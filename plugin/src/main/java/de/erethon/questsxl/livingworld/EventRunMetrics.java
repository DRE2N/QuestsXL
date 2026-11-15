package de.erethon.questsxl.livingworld;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.UUID;
import java.util.logging.Logger;

/** A durable run history with no player identifiers. */
final class EventRunMetrics {
    private final Path file;
    private final Logger logger;

    EventRunMetrics(Path file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    void record(String content, String site, UUID run, String outcome, int rewardTiers) {
        String row = String.join("\t", Instant.now().toString(), cell(content), cell(site), run.toString(),
                cell(outcome), Integer.toString(rewardTiers));
        try {
            Files.writeString(file, row + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException exception) {
            logger.warning("Could not record event run " + run + " — " + exception.getMessage());
        }
    }

    private static String cell(String value) {
        return value.replaceAll("[\\t\\r\\n]", "_");
    }
}
