package de.erethon.questsxl.content;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static de.erethon.questsxl.language.ComponentSyntax.SLOTS;

/**
 * Finds scripts that load fine but can't do what they say, such as a counter that nothing reads or a stage that is over
 * as soon as it starts. All of these are warnings, and cases that depend on variables are left out.
 */
final class LogicChecks {

    private static final Set<String> DEFERRED = Set.of("delay", "repeat");
    /** Components that spawn mobs or give participation in ways that can't be counted here. */
    private static final Set<String> OPEN_SOURCES = Set.of("spawner", "timed_defense");
    private static final int UNLIMITED = 1_000_000;

    private final List<ContentDiagnostic> diagnostics;
    private final Map<ContentSource, List<Node>> nodes = new HashMap<>();
    private final Set<String> globalReads = new HashSet<>(), globalWrites = new HashSet<>();
    private final Set<String> playerWrites = new HashSet<>();

    /**
     * @param slot the list the component is in, such as onStart
     * @param stage the stage around it, null outside of stages
     */
    private record Node(String type, String slot, ConfigurationSection values, String path, String stage, Node parent) {
        String text(String key) {
            return values.isConfigurationSection(key) ? "" : values.getString(key, "").trim();
        }

        boolean isObjective() {
            return slot.equals("objectives");
        }

        boolean isRequired() {
            return isObjective() && !values.getBoolean("optional") && !type.equals("timer");
        }
    }

    private LogicChecks(List<ContentDiagnostic> diagnostics) {
        this.diagnostics = diagnostics;
    }

    static void validate(Collection<CompiledContent> documents, List<ContentDiagnostic> diagnostics) {
        new LogicChecks(diagnostics).run(documents);
    }

    private void run(Collection<CompiledContent> documents) {
        List<CompiledContent> scripts = documents.stream().filter(document -> document.source().kind() != ContentKind.MACRO).toList();
        for (CompiledContent content : scripts) {
            List<Node> found = new ArrayList<>();
            collect(content.document(), "", null, null, found);
            nodes.put(content.source(), found);
            for (Node node : found) {
                String score = scoreId(node);
                if (score == null) continue;
                if (node.type().equals("global_score")) globalReads.add(score);
                if (node.type().equals("score") && scope(node).equals("global")) globalWrites.add(score);
                if (node.type().equals("score") && scope(node).equals("player")) playerWrites.add(score);
            }
        }
        for (CompiledContent content : scripts) {
            List<Node> found = nodes.get(content.source());
            checkScores(content, found);
            checkSwallowedParameters(content, found);
            if (content.source().kind() == ContentKind.EVENT) {
                checkEventStages(content, found);
                checkDeferredActions(content, found);
                checkKillGoals(content, found);
                checkRewardTiers(content, found);
            }
        }
    }

    private static void collect(ConfigurationSection section, String path, String stage, Node parent, List<Node> result) {
        for (String key : section.getKeys(false)) {
            ConfigurationSection child = section.getConfigurationSection(key);
            if (child == null || (key.equals("templates") && path.isEmpty())) continue;
            String childPath = path.isEmpty() ? key : path + "." + key;
            if (SLOTS.contains(key) || path.equals("rewards")) {
                for (String id : child.getKeys(false)) {
                    ConfigurationSection values = child.getConfigurationSection(id);
                    if (values == null) continue;
                    Node node = new Node(values.getString("type", id).toLowerCase(Locale.ROOT), path.equals("rewards") ? "rewards" : key,
                            values, childPath + "." + id, stage, parent);
                    result.add(node);
                    collect(values, node.path(), stage, node, result);
                }
            } else {
                collect(child, childPath, path.equals("stages") ? key : stage, parent, result);
            }
        }
    }

    /** In the block form every parameter needs its own line. Only ids are checked, as texts use the same syntax for languages. */
    private void checkSwallowedParameters(CompiledContent content, List<Node> found) {
        for (Node node : found) {
            for (String key : List.of("mobs", "mob", "id", "item", "score", "event")) {
                var match = java.util.regex.Pattern.compile(";\\s*(\\w+)\\s*=").matcher(node.text(key));
                if (match.find()) {
                    warn(content, node.path() + "." + key, "QXL-SWALLOWED-PARAMETER",
                            "'" + match.group(1) + "' is read as part of '" + key + "' here.", "Give '" + match.group(1) + "' its own line.");
                }
            }
        }
    }

    /* Scores */

    private static String scoreId(Node node) {
        String id = node.text("score").toLowerCase(Locale.ROOT);
        return id.isEmpty() || id.contains("%") ? null : id;
    }

    private static String scope(Node node) {
        String scope = node.text("scope").toLowerCase(Locale.ROOT);
        return scope.isEmpty() ? "player" : scope;
    }

    private void checkScores(CompiledContent content, List<Node> found) {
        boolean event = content.source().kind() == ContentKind.EVENT;
        Map<String, Set<String>> written = new HashMap<>();
        for (Node node : found) {
            if (node.type().equals("score") && scoreId(node) != null) {
                written.computeIfAbsent(scoreId(node), ignored -> new HashSet<>()).add(scope(node));
                if (!event && content.source().kind() != ContentKind.INCIDENTS && scope(node).equals("event")) {
                    warn(content, node.path() + ".scope", "QXL-SCORE-WITHOUT-EVENT",
                            "Only events have event scores, so this does nothing here.", "Use the scope player or global.");
                }
            }
        }
        Set<String> reported = new HashSet<>();
        for (Node node : found) {
            String scope = switch (node.type()) {
                case "global_score" -> "global";
                case "player_score" -> "player";
                case "event_score" -> "event";
                default -> null;
            };
            String score = scope == null ? null : scoreId(node);
            if (score == null || !reported.add(scope + ":" + score)) continue;
            Set<String> own = written.getOrDefault(score, Set.of());
            boolean known = switch (scope) {
                case "global" -> globalWrites.contains(score);
                case "player" -> playerWrites.contains(score);
                default -> own.contains("event");
            };
            if (known) continue;
            if (own.isEmpty()) {
                warn(content, node.path() + ".score", "QXL-SCORE-NEVER-WRITTEN",
                        "Nothing ever changes the " + scope + " score '" + node.text("score") + "', so it is always 0.",
                        "Check the spelling, or add a score action that changes it.");
            } else {
                warn(content, node.path() + ".score", "QXL-SCORE-SCOPE-MISMATCH",
                        "This reads the " + scope + " score '" + node.text("score") + "', but it is only written with the scope "
                                + String.join(" and ", own.stream().sorted().toList()) + ".",
                        "Use the same scope for both. Without a scope, a score action writes the player score.");
            }
        }
        if (event) checkGlobalCounters(content, found);
    }

    /** A counter for one run has to start at 0, also after a run that was interrupted before it could clean up. */
    private void checkGlobalCounters(CompiledContent content, List<Node> found) {
        String firstStage = stageIds(content).stream().findFirst().orElse(null);
        Set<String> read = new HashSet<>(), reset = new HashSet<>();
        for (Node node : found) {
            if (scoreId(node) == null) continue;
            if (node.type().equals("global_score")) read.add(scoreId(node));
            boolean atStart = node.parent() == null && node.slot().equals("onStart")
                    && (node.stage() == null || node.stage().equals(firstStage));
            if (node.type().equals("score") && scope(node).equals("global") && atStart
                    && Set.of("reset", "set").contains(node.text("operation").toLowerCase(Locale.ROOT))) {
                reset.add(scoreId(node));
            }
        }
        Set<String> reported = new HashSet<>();
        for (Node node : found) {
            String operation = node.text("operation").toLowerCase(Locale.ROOT);
            if (!node.type().equals("score") || !scope(node).equals("global") || scoreId(node) == null
                    || operation.equals("reset") || operation.equals("set")) continue;
            String score = scoreId(node);
            if (read.contains(score) && !reset.contains(score) && !isUsedElsewhere(content, score) && reported.add(score)) {
                warn(content, node.path() + ".scope", "QXL-SCORE-NOT-RESET",
                        "The global score '" + node.text("score") + "' is not set back when this event starts, so a run that was interrupted affects the next one.",
                        "Use the scope event, which starts at 0 in every run, together with the condition event_score.");
            }
        }
    }

    private boolean isUsedElsewhere(CompiledContent content, String score) {
        return nodes.entrySet().stream().filter(entry -> entry.getKey() != content.source())
                .flatMap(entry -> entry.getValue().stream())
                .anyMatch(node -> score.equals(scoreId(node)) && (node.type().equals("global_score")
                        || (node.type().equals("score") && scope(node).equals("global"))));
    }

    /* Stages */

    private static List<String> stageIds(CompiledContent content) {
        ConfigurationSection stages = content.document().getConfigurationSection("stages");
        return stages == null ? List.of() : List.copyOf(stages.getKeys(false));
    }

    private void checkEventStages(CompiledContent content, List<Node> found) {
        for (String stage : stageIds(content)) {
            List<Node> own = found.stream().filter(node -> stage.equals(node.stage()) && node.parent() == null).toList();
            List<Node> objectives = own.stream().filter(Node::isObjective).toList();
            List<Node> start = own.stream().filter(node -> node.slot().equals("onStart")).toList();
            String path = "stages." + stage;
            if (objectives.isEmpty() && start.isEmpty()) {
                warn(content, path, "QXL-STAGE-NEVER-ENDS", "Stage " + stage + " has nothing to do, so the event stops here and never ends.",
                        "Add an objective or an action, or remove the stage.");
            } else if (!objectives.isEmpty() && objectives.stream().noneMatch(Node::isRequired)) {
                boolean timers = objectives.stream().allMatch(node -> node.type().equals("timer"));
                warn(content, path + ".objectives", "QXL-STAGE-ENDS-AT-ONCE",
                        "Stage " + stage + " is over as soon as it starts, because " + (timers ? "a timer does not keep it running."
                                : "none of its objectives is required."),
                        timers ? "Use the wait objective to let time pass." : "Make at least one objective required.");
            }
        }
    }

    /** Delays belong to the stage they started in and are dropped with it. */
    private void checkDeferredActions(CompiledContent content, List<Node> found) {
        for (Node node : found) {
            if (!DEFERRED.contains(node.type())) continue;
            Node top = node;
            boolean afterStop = false;
            while (top.parent() != null) {
                if (top.slot().equals("runAfter") && top.parent().type().equals("stop_event")
                        && top.parent().text("event").equalsIgnoreCase(content.source().id())) afterStop = true;
                top = top.parent();
            }
            boolean ended = afterStop || top.slot().equals("rewards")
                    || (top.stage() == null && Set.of("onFinish", "onFail").contains(top.slot()));
            boolean stageOver = top.stage() != null && top.slot().equals("onFinish");
            Node start = top;
            boolean noObjectives = top.stage() != null && top.slot().equals("onStart")
                    && found.stream().noneMatch(other -> start.stage().equals(other.stage()) && other.parent() == null && other.isRequired());
            if (ended || stageOver || noObjectives) {
                warn(content, node.path(), "QXL-DELAY-DROPPED",
                        "This " + node.type() + " never runs, because the " + (ended ? "event" : "stage") + " is already over by then.",
                        ended ? "Run the actions directly, or add a last stage with a wait objective."
                                : "Move it to the start of a stage that has a required objective.");
            }
        }
    }

    /* Mobs */

    private void checkKillGoals(CompiledContent content, List<Node> found) {
        if (found.stream().anyMatch(node -> OPEN_SOURCES.contains(node.type()))) return;
        List<String> stages = stageIds(content);
        boolean jumps = found.stream().anyMatch(node -> node.type().equals("stage") && node.values().contains("stage")
                && !Set.of("conditions", "startConditions").contains(node.slot()));
        for (Node goal : found) {
            if (!goal.type().equals("kill_mob") || !goal.isRequired() || goal.parent() != null
                    || goal.values().getBoolean("ambient")) continue;
            Set<String> wanted = mobs(goal, "mobs", "mob");
            if (wanted.isEmpty() || wanted.stream().anyMatch(id -> id.contains("%"))) continue;
            int needed = number(goal.text("goal"), 1);
            int stage = stages.indexOf(goal.stage());
            int spawned = 0, spawnedAlone = 0;
            boolean countable = true;
            for (Node spawn : found) {
                if (!spawn.type().equals("spawn_mob")) continue;
                Set<String> spawning = mobs(spawn, "mob", "id");
                if (spawning.stream().anyMatch(id -> id.contains("%"))) countable = false;
                if (spawning.stream().noneMatch(wanted::contains)) continue;
                if (!jumps && spawn.stage() != null && stages.indexOf(spawn.stage()) > stage) continue;
                int times = repetitions(spawn);
                int amount = number(spawn.text("amount"), 1);
                if (times >= UNLIMITED || amount < 0 || jumps) countable = false;
                spawned += amount * Math.min(times, UNLIMITED / 1000);
                boolean scales = Set.of("amount", "both").contains(spawn.text("scale").toLowerCase(Locale.ROOT));
                spawnedAlone += (scales ? Math.max(1, Math.round(amount * 0.2f)) : amount) * Math.min(times, UNLIMITED / 1000);
            }
            String names = String.join(", ", mobNames(goal));
            if (spawned == 0 && countable) {
                warn(content, goal.path() + ".mobs", "QXL-KILL-TARGET-NOT-SPAWNED",
                        "This event does not spawn " + names + " before this objective ends, and only its own mobs count.",
                        "Spawn them in this or an earlier stage, or turn on ambient to count mobs that are already there.");
                continue;
            }
            if (!countable || needed <= 0) continue;
            for (Node earlier : found) {
                if (!earlier.type().equals("kill_mob") || !earlier.isRequired() || earlier.parent() != null || earlier == goal
                        || stages.indexOf(earlier.stage()) >= stage) continue;
                Set<String> accepted = mobs(earlier, "mobs", "mob");
                if (accepted.stream().anyMatch(wanted::contains)) {
                    // Other mobs of that objective may have died instead of these.
                    accepted.removeAll(wanted);
                    int others = found.stream().filter(node -> node.type().equals("spawn_mob")
                                    && (node.stage() == null || stages.indexOf(node.stage()) <= stages.indexOf(earlier.stage()))
                                    && mobs(node, "mob", "id").stream().anyMatch(accepted::contains))
                            .mapToInt(node -> Math.max(1, number(node.text("amount"), 1)) * Math.min(repetitions(node), UNLIMITED / 1000)).sum();
                    int dead = Math.max(0, number(earlier.text("goal"), 1) - others);
                    spawned -= dead;
                    spawnedAlone -= dead;
                }
            }
            if (spawned < needed) {
                warn(content, goal.path() + ".goal", "QXL-KILL-GOAL-TOO-HIGH",
                        "The goal is " + needed + ", but only " + Math.max(0, spawned) + " of these mobs (" + names + ") are left to kill at this point.",
                        "Lower the goal or spawn more mobs. Otherwise the event can't be finished.");
            } else if (spawnedAlone < needed) {
                warn(content, goal.path() + ".goal", "QXL-KILL-GOAL-NEEDS-PLAYERS",
                        "The number of spawned mobs grows with the players. With two players there are only " + Math.max(0, spawnedAlone)
                                + " of " + needed + " mobs, so a small group can't finish this.",
                        "Lower the goal, or scale the health instead of the amount.");
            }
        }
    }

    private static List<String> mobNames(Node node) {
        for (String key : List.of("mobs", "mob", "id")) {
            Object value = node.values().get(key);
            if (value instanceof List<?> list) return list.stream().map(String::valueOf).map(String::trim).toList();
            if (value instanceof String text && !text.isBlank()) return List.of(text.trim().split("\\s*,\\s*"));
        }
        return List.of();
    }

    private static Set<String> mobs(Node node, String... keys) {
        Set<String> result = new HashSet<>();
        for (String key : keys) {
            Object value = node.values().get(key);
            List<?> entries = value instanceof List<?> list ? list : value instanceof String text ? List.of(text.split(",")) : List.of();
            entries.forEach(entry -> result.add(String.valueOf(entry).trim().toLowerCase(Locale.ROOT)));
            result.remove("");
            if (!result.isEmpty()) return result;
        }
        return result;
    }

    /** How often a component runs in one pass through the event, at least {@link #UNLIMITED} if that is open. */
    private static int repetitions(Node node) {
        long times = 1;
        for (Node current = node; current != null; current = current.parent()) {
            if (current.slot().equals("onUpdate") || current.slot().equals("onConditionFail")) return UNLIMITED;
            Node parent = current.parent();
            if (parent == null) break;
            if (parent.type().equals("repeat") && current.slot().equals("actions")) {
                int repetitions = number(parent.text("repetitions"), 1);
                if (repetitions < 0) return UNLIMITED;
                times *= repetitions;
            }
            if (parent.isObjective()) {
                if (parent.values().getBoolean("persistent")) return UNLIMITED;
                if (current.slot().equals("onProgress")) {
                    int goal = number(parent.text("goal"), 1);
                    if (goal < 0) return UNLIMITED;
                    times *= goal;
                }
            }
            if (times >= UNLIMITED) return UNLIMITED;
        }
        return (int) times;
    }

    /** @return -1 for a variable or anything else that is no whole number */
    private static int number(String text, int unset) {
        if (text.isEmpty()) return unset;
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    /* Rewards */

    private void checkRewardTiers(CompiledContent content, List<Node> found) {
        ConfigurationSection rewards = content.document().getConfigurationSection("rewards");
        if (rewards == null || !content.document().getString("participationProfile", "").isBlank()) return;
        if (found.stream().anyMatch(node -> OPEN_SOURCES.contains(node.type())
                || (node.type().equals("stage") && !Set.of("conditions", "startConditions").contains(node.slot())))) return;
        long reachable = 0;
        for (Map.Entry<ContentSource, List<Node>> entry : nodes.entrySet()) {
            boolean own = entry.getKey() == content.source();
            for (Node node : entry.getValue()) {
                if (!node.type().equals("event_participation")) continue;
                String target = node.text("id");
                if (target.contains("%")) return;
                if (!target.equalsIgnoreCase(content.source().id()) && !(own && target.isEmpty())) continue;
                int amount = number(node.text("amount"), 1);
                int times = repetitions(node);
                if (!own || amount < 0 || times >= UNLIMITED) return;
                reachable += (long) amount * times;
            }
        }
        for (String tier : rewards.getKeys(false)) {
            int threshold = number(tier, 0);
            if (threshold > reachable) {
                warn(content, "rewards." + tier, "QXL-REWARD-OUT-OF-REACH",
                        "Nobody can earn this reward. It needs " + threshold + " participation, but a player who does everything gets " + reachable + ".",
                        "Lower the threshold or give more participation.");
            }
        }
    }

    private void warn(CompiledContent content, String path, String code, String message, String hint) {
        ContentSource source = content.source();
        diagnostics.add(new ContentDiagnostic(code, DiagnosticSeverity.WARNING, message, hint, source.kind(), source.id(),
                source.path(), path, null, null, null, null));
    }
}
