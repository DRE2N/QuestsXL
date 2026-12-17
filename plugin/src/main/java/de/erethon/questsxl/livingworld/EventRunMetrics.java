package de.erethon.questsxl.livingworld;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * A durable run history with no player identifiers.
 * Columns: time, content, site, run, outcome, reward tiers, duration in seconds, participants, last stage.
 * Rows written before the last three columns existed are padded with empty cells, which mean "not recorded".
 */
final class EventRunMetrics {
    private static final int COLUMNS = 9;

    private final Path file;
    private final Logger logger;

    EventRunMetrics(Path file, Logger logger) {
        this.file = file;
        this.logger = logger;
        padLegacyRows();
    }

    /** Brings rows from the older six-column format to the current layout, leaving the new cells empty. */
    private void padLegacyRows() {
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            List<String> padded = new ArrayList<>(lines.size());
            int changed = 0;
            for (String line : lines) {
                int cells = line.isEmpty() ? 0 : line.split("\t", -1).length;
                if (cells > 0 && cells < COLUMNS) {
                    line = line + "\t".repeat(COLUMNS - cells);
                    changed++;
                }
                padded.add(line);
            }
            if (changed > 0) {
                Files.write(file, padded, StandardCharsets.UTF_8);
                logger.info("Padded " + changed + " older event run rows to the current column layout.");
            }
        } catch (IOException exception) {
            logger.warning("Could not update older event run rows — " + exception.getMessage());
        }
    }

    void record(String content, String site, UUID run, String outcome, int rewardTiers,
                long durationSeconds, int participants, String stage) {
        String row = String.join("\t", Instant.now().toString(), cell(content), cell(site), run.toString(),
                cell(outcome), Integer.toString(rewardTiers), Long.toString(Math.max(0, durationSeconds)),
                Integer.toString(Math.max(0, participants)), cell(stage));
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
