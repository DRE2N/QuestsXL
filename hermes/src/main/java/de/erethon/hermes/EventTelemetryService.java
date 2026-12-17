package de.erethon.hermes;

import de.erethon.questsxl.QuestsXL;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Summarises the event run log per event and incident recipe for the Hermes telemetry dashboard. */
final class EventTelemetryService {

    static final double FLAG_SUCCESS_RATE = 0.4;
    static final long FLAG_MEDIAN_SECONDS = 15 * 60;
    static final int FLAG_MIN_RUNS = 5;

    private static final class Bucket {
        final String content;
        int runs;
        int completed;
        int failed;
        int otherEnds;
        long rewardTiers;
        long participantSum;
        int participantRuns;
        int detailedRuns;
        final List<Long> durations = new ArrayList<>();
        final Map<String, Integer> failStages = new HashMap<>();
        Instant lastRun;

        Bucket(String content) {
            this.content = content;
        }
    }

    Map<String, Object> summary(int days) throws IOException {
        Path file = QuestsXL.get().getDataFolder().toPath().resolve("event-runs.tsv");
        Instant since = days > 0 ? Instant.now().minus(Duration.ofDays(days)) : Instant.EPOCH;
        Map<String, Bucket> buckets = new LinkedHashMap<>();
        int rows = 0;
        if (Files.isRegularFile(file)) {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] cells = line.split("\t", -1);
                if (cells.length < 6) continue;
                Instant at;
                try {
                    at = Instant.parse(cells[0]);
                } catch (RuntimeException ignored) {
                    continue;
                }
                if (at.isBefore(since)) continue;
                rows++;
                Bucket bucket = buckets.computeIfAbsent(cells[1], Bucket::new);
                bucket.runs++;
                String outcome = cells[4];
                if (outcome.equals("completed")) bucket.completed++;
                else if (outcome.equals("failed")) bucket.failed++;
                else bucket.otherEnds++;
                bucket.rewardTiers += parse(cells[5]);
                // Older rows have empty cells here: they were logged before duration, players and stage were recorded.
                if (cells.length >= 9 && !cells[6].isBlank()) {
                    bucket.detailedRuns++;
                    bucket.durations.add(parse(cells[6]));
                    bucket.participantSum += parse(cells[7]);
                    bucket.participantRuns++;
                    if (!outcome.equals("completed") && !cells[8].isBlank()) bucket.failStages.merge(cells[8], 1, Integer::sum);
                }
                if (bucket.lastRun == null || at.isAfter(bucket.lastRun)) bucket.lastRun = at;
            }
        }
        List<Map<String, Object>> events = new ArrayList<>();
        for (Bucket bucket : buckets.values()) {
            Map<String, Object> row = new LinkedHashMap<>();
            int ended = bucket.completed + bucket.failed + bucket.otherEnds;
            double successRate = ended == 0 ? 0 : (double) bucket.completed / ended;
            Long median = median(bucket.durations);
            String failStage = bucket.failStages.entrySet().stream()
                    .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
            List<String> flags = new ArrayList<>();
            if (bucket.runs >= FLAG_MIN_RUNS && successRate < FLAG_SUCCESS_RATE) flags.add("lowSuccess");
            if (median != null && bucket.detailedRuns >= FLAG_MIN_RUNS && median > FLAG_MEDIAN_SECONDS) flags.add("slow");
            row.put("content", bucket.content);
            row.put("runs", bucket.runs);
            row.put("detailedRuns", bucket.detailedRuns);
            row.put("completed", bucket.completed);
            row.put("failed", bucket.failed);
            row.put("abandoned", bucket.otherEnds);
            row.put("successRate", successRate);
            row.put("averageParticipants", bucket.participantRuns == 0 ? null : (double) bucket.participantSum / bucket.participantRuns);
            row.put("medianDurationSeconds", median);
            row.put("commonFailStage", failStage);
            row.put("rewardTiersPaid", bucket.rewardTiers);
            row.put("lastRun", bucket.lastRun == null ? null : bucket.lastRun.toString());
            row.put("flags", flags);
            events.add(row);
        }
        events.sort(Comparator.comparing((Map<String, Object> row) -> -((List<?>) row.get("flags")).size())
                .thenComparing(row -> -(Integer) row.get("runs")));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("days", days);
        result.put("rows", rows);
        result.put("flagSuccessRate", FLAG_SUCCESS_RATE);
        result.put("flagMedianSeconds", FLAG_MEDIAN_SECONDS);
        result.put("flagMinRuns", FLAG_MIN_RUNS);
        result.put("events", events);
        return result;
    }

    private static long parse(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static Long median(List<Long> values) {
        if (values.isEmpty()) return null;
        List<Long> sorted = new ArrayList<>(values);
        sorted.sort(Long::compare);
        int mid = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? sorted.get(mid) : (sorted.get(mid - 1) + sorted.get(mid)) / 2;
    }
}
