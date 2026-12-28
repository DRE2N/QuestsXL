package de.erethon.questsxl.simulation;

import de.erethon.questsxl.livingworld.EventBudget;
import de.erethon.questsxl.livingworld.EventParticipationProfile;
import de.erethon.questsxl.simulation.Scenario.Guest;
import de.erethon.questsxl.simulation.SimulatedRun.Outcome;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** What an event is like for different kinds of players, and the first thing that it promises to one of them but does not keep. */
public record Journeys(List<Journey> journeys, List<String> assumed) {
    private static final int LONG_WAIT_SECONDS = 20 * 60;
    /** Only players in a town or an alliance get anything out of these. */
    private static final Set<String> TOWN_ACTIONS = Set.of("faction_resource", "population_happiness", "faction_war_effort", "faction_war_supply", "faction_war_council");
    /** Steps that tell players something. */
    private static final Set<String> TELLING = Set.of("message", "title", "play_dialogue", "play_cutscene", "objective_display");

    public enum State { KEPT, BROKEN, NOTE,
        /** Does not apply to this event. */
        SKIPPED }

    /**
     * @param run  null if it can be told without playing the event
     * @param path the component to change, empty if it is about the event as a whole
     */
    public record Journey(String id, State state, String message, String path, SimulatedRun run) {}

    /**
     * @param regional whether everyone who helps with an objective takes part, and the region pays them
     * @param group    whether it is meant for more than one player
     */
    public record Setting(boolean regional, boolean group) {
        public static final Setting EVENT = new Setting(false, false);
    }

    public Journey firstBroken() {
        return journeys.stream().filter(journey -> journey.state() == State.BROKEN).findFirst().orElse(null);
    }

    public Journey get(String id) {
        return journeys.stream().filter(journey -> journey.id().equals(id)).findFirst().orElse(null);
    }

    public static Journeys event(String id, ConfigurationSection document, EventParticipationProfile profile, int players, Setting setting) {
        return new Course(Script.read(id, document, true), profile, Math.max(2, players), setting).run();
    }

    private static final class Course {
        private final Script script;
        private final EventParticipationProfile profile;
        private final int players;
        private final Setting setting;
        private final List<Journey> journeys = new ArrayList<>();
        private final Set<String> assumed = new TreeSet<>();
        private final EventBudget budget;

        private Course(Script script, EventParticipationProfile profile, int players, Setting setting) {
            this.script = script;
            this.profile = profile;
            this.players = players;
            this.setting = setting;
            EventBudget read = null;
            try {
                var section = script.document().getConfigurationSection(EventBudget.KEY);
                if (section != null) read = EventBudget.read(section);
            } catch (IllegalArgumentException ignored) {
                // Reported by the world content checks.
            }
            budget = read;
        }

        private Journeys run() {
            SimulatedRun group = play(new Scenario("group", players, true, false), 0);
            double half = group.seconds() / 2;
            SimulatedRun solo = play(new Scenario("solo", 1, true, false), 0);
            solo(solo);
            journeys.add(group.outcome() == Outcome.COMPLETED ? kept("group", players + " players finish it after " + clock(group.seconds()) + " at the earliest.", group)
                    : broken("group", "A group cannot finish it. " + ending(group), cause(group), group));
            failure(group);
            idle();
            guest("bystander", Guest.BYSTANDER, half);
            guest("late", Guest.LATE, half);
            guest("healer", Guest.HEALER, half);
            guest("disconnect", Guest.DISCONNECTED, half);
            veteran(half);
            townless();
            cooldown();
            return new Journeys(List.copyOf(journeys), List.copyOf(assumed));
        }

        private SimulatedRun play(Scenario scenario, double half) {
            ScriptRun run = new ScriptRun(script, scenario, profile).creditingEveryone(setting.regional()).withHalf(half);
            SimulatedRun result = run.simulate();
            assumed.addAll(run.assumed());
            return result;
        }

        private void solo(SimulatedRun run) {
            if (run.outcome() == Outcome.COMPLETED) journeys.add(kept("solo", "One player can finish it alone.", run));
            else if (setting.group() || run.outcome() == Outcome.NOT_STARTED) journeys.add(new Journey("solo", State.NOTE, "One player cannot do it alone. " + ending(run), cause(run), run));
            else if (run.outcome() == Outcome.FAILED) journeys.add(new Journey("solo", State.NOTE, "One player may be too slow alone. " + ending(run), cause(run), run));
            else journeys.add(broken("solo", "One player gets stuck. " + ending(run), cause(run), run));
        }

        private void failure(SimulatedRun group) {
            boolean guarded = script.hasMobsToProtect();
            boolean timed = script.document().getLong("timeoutSeconds", 0) > 0 || script.steps().stream().anyMatch(step -> step.type().equals("timer") && !step.flag("optional"));
            if (!guarded && !timed) {
                journeys.add(new Journey("losing", State.SKIPPED, "It cannot be lost.", "", null));
                return;
            }
            SimulatedRun run = play(new Scenario("losing", players, guarded, guarded), 0);
            if (run.outcome() == Outcome.COMPLETED || run.outcome() == Outcome.NOT_STARTED) {
                journeys.add(kept("losing", "Even when it goes badly, the players win.", run));
            } else if (run.outcome() != Outcome.FAILED) {
                journeys.add(broken("losing", "Everything is lost, but the event goes on. " + ending(run), cause(run), run));
            } else if (!setting.regional() && !tells(script.onFail()) && run.entries().stream().noneMatch(entry -> entry.kind() == SimulatedRun.Kind.STEP && isTelling(entry.path()))) {
                journeys.add(broken("losing", "It ends without a word when the players lose. Tell them what happened.", "onFail", run));
            } else journeys.add(kept("losing", "The players lose after " + clock(run.seconds()) + " and are told.", run));
        }

        private boolean isTelling(String path) {
            return script.steps().stream().anyMatch(step -> step.path().equals(path) && TELLING.contains(step.type()));
        }

        private boolean tells(List<ScriptNode> nodes) {
            List<ScriptNode> all = new ArrayList<>();
            nodes.forEach(node -> node.collect(all));
            return all.stream().anyMatch(node -> TELLING.contains(node.type()));
        }

        private void idle() {
            SimulatedRun run = play(new Scenario("idle", players, false, false), 0);
            if (run.outcome() == Outcome.COMPLETED && pays() && run.participants().stream().anyMatch(this::isPaid)) {
                journeys.add(broken("idle", "Players who only stand there are paid.", cause(run), run));
            } else if (run.outcome() == Outcome.STUCK || run.outcome() == Outcome.RUNNING) {
                journeys.add(broken("idle", "If nobody helps, it never ends. Give it a time limit.", "timeoutSeconds", run));
            } else journeys.add(kept("idle", run.outcome() == Outcome.COMPLETED ? "It goes on without the players." : "If nobody helps, it ends after " + clock(run.seconds()) + ".", run));
        }

        private void guest(String id, Guest guest, double half) {
            SimulatedRun run = play(new Scenario(id, Math.max(2, players - 1), true, false, guest), half);
            SimulatedRun.Participant player = run.participants().getLast();
            boolean paid = isPaid(player);
            if (run.outcome() != Outcome.COMPLETED) {
                journeys.add(broken(id, name(guest) + " keeps the others from finishing it. " + ending(run), cause(run), run));
                return;
            }
            if (!pays()) {
                journeys.add(new Journey(id, State.SKIPPED, "Nobody is paid.", "", run));
                return;
            }
            String points = player.participation() + " participation";
            journeys.add(switch (guest) {
                case BYSTANDER -> paid ? broken(id, "Someone who only watches is paid for " + points + ".", creditPath(), run) : kept(id, "Someone who only watches is not paid.", run);
                case HEALER -> paid ? kept(id, "A healer who never hits anything is paid.", run)
                        : broken(id, "A healer who never hits anything gets " + (player.participation() == 0 ? "no participation" : "only " + points) + " and is not paid.", creditPath(), run);
                case LATE -> paid ? kept(id, "Someone who joins halfway is still paid.", run)
                        : player.participation() == 0 ? broken(id, "Someone who joins halfway and helps gets no participation.", creditPath(), run)
                        : new Journey(id, State.NOTE, "Someone who joins halfway gets " + points + ", which is too little to be paid.", rewardPath(), run);
                case DISCONNECTED -> paid ? kept(id, "Someone who comes back before the end keeps their participation.", run)
                        : broken(id, "Someone who comes back after a short break is not paid.", rewardPath(), run);
                case VETERAN -> throw new IllegalStateException();
            });
        }

        private static String name(Guest guest) {
            return switch (guest) {
                case HEALER -> "A healer";
                case BYSTANDER -> "A bystander";
                case LATE -> "A late joiner";
                case DISCONNECTED -> "Someone who disconnects";
                case VETERAN -> "A veteran";
            };
        }

        private void veteran(double half) {
            SimulatedRun run = play(new Scenario("veteran", 1, true, false, Guest.VETERAN), half);
            if (run.outcome() != Outcome.COMPLETED) journeys.add(broken("veteran", "A veteran and their friend cannot finish it. " + ending(run), cause(run), run));
            else if (!pays()) journeys.add(new Journey("veteran", State.SKIPPED, "Nobody is paid.", "", run));
            else if (!isPaid(run.participants().getFirst())) {
                journeys.add(broken("veteran", "When a veteran kills everything at once, the friend they came to help is not paid.", creditPath(), run));
            } else journeys.add(kept("veteran", "A new player is paid, even with a veteran at their side.", run));
        }

        private void townless() {
            boolean rewarded = false, anything = budget != null || setting.regional();
            String only = "";
            for (var tier : script.rewards().entrySet()) {
                List<ScriptNode> all = new ArrayList<>();
                tier.getValue().forEach(node -> node.collect(all));
                List<ScriptNode> paying = all.stream().filter(node -> !TELLING.contains(node.type()) && !node.path().contains(".conditions.")).toList();
                if (paying.isEmpty()) continue;
                rewarded = true;
                if (paying.stream().allMatch(node -> TOWN_ACTIONS.contains(node.type()))) only = "rewards." + tier.getKey();
                else anything = true;
            }
            boolean resident = script.steps().stream().anyMatch(node -> node.type().equals("rescue_resident"));
            if (!only.isEmpty() && !anything) journeys.add(broken("townless", "Players without a town get nothing from this reward.", only, null));
            else if (!only.isEmpty()) journeys.add(new Journey("townless", State.NOTE, "Players without a town get nothing from this part of the reward.", only, null));
            else if (resident) journeys.add(new Journey("townless", State.NOTE, "The resident remembers players without a town, but can only move in once they have one.",
                    script.steps().stream().filter(node -> node.type().equals("rescue_resident")).findFirst().orElseThrow().path(), null));
            else journeys.add(rewarded || anything ? kept("townless", "Players without a town get the same.", null) : new Journey("townless", State.SKIPPED, "Nobody is paid.", "", null));
        }

        private void cooldown() {
            long seconds = script.document().getLong("cooldown", 0);
            if (setting.regional()) journeys.add(new Journey("cooldown", State.SKIPPED, "The region decides when it happens again.", "", null));
            else if (seconds >= LONG_WAIT_SECONDS) journeys.add(new Journey("cooldown", State.NOTE, "Someone who arrives just after it ended waits " + clock(seconds) + ".", "cooldown", null));
            else journeys.add(kept("cooldown", seconds == 0 ? "It can start again at once." : "It can start again after " + clock(seconds) + ".", null));
        }

        // What pays

        private boolean pays() {
            return budget != null || setting.regional() || script.rewards().values().stream().anyMatch(tier -> !tier.isEmpty());
        }

        private boolean isPaid(SimulatedRun.Participant player) {
            return !player.tiers().isEmpty() || budget != null && budget.share(player.participation()) > 0 || setting.regional() && player.participation() > 0;
        }

        private String creditPath() {
            return script.steps().stream().filter(step -> step.type().equals("event_participation")).map(ScriptNode::path).findFirst()
                    .orElse(script.document().contains("participationProfile") ? "participationProfile" : "");
        }

        private String rewardPath() {
            return budget != null ? EventBudget.KEY : script.rewards().isEmpty() ? "" : "rewards." + script.rewards().keySet().iterator().next();
        }

        private static Journey kept(String id, String message, SimulatedRun run) {
            return new Journey(id, State.KEPT, message, "", run);
        }

        private static Journey broken(String id, String message, String path, SimulatedRun run) {
            return new Journey(id, State.BROKEN, message, path, run);
        }

        private static String cause(SimulatedRun run) {
            if (run.outcome() == Outcome.STUCK || run.outcome() == Outcome.RUNNING) {
                return run.waiting().stream().filter(open -> !open.reason().isEmpty()).findFirst().or(() -> run.waiting().stream().findFirst()).map(SimulatedRun.Waiting::path).orElse("");
            }
            return run.endedBy();
        }

        private static String ending(SimulatedRun run) {
            return switch (run.outcome()) {
                case FAILED -> "It fails after " + clock(run.seconds()) + ".";
                case NOT_STARTED -> "It does not start.";
                case COMPLETED -> "";
                case STUCK, RUNNING -> run.waiting().stream().map(SimulatedRun.Waiting::reason).filter(reason -> !reason.isEmpty()).findFirst()
                        .orElse(run.stage() == null ? "" : "It stops in stage " + run.stage() + ".");
            };
        }

        private static String clock(double seconds) {
            long whole = Math.round(seconds);
            return whole < 90 ? whole + " seconds" : Math.round(whole / 60.0) + " minutes";
        }
    }
}
