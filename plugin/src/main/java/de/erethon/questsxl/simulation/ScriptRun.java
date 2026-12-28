package de.erethon.questsxl.simulation;

import de.erethon.questsxl.livingworld.EventParticipationProfile;
import de.erethon.questsxl.livingworld.defense.DefensePlan;
import de.erethon.questsxl.simulation.SimulatedRun.Kind;
import de.erethon.questsxl.simulation.SimulatedRun.Outcome;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * One run of a script under one scenario. It follows the order in which QEvent, ActiveQuest, QStage and QBaseObjective
 * run their steps, so changes to those need to be repeated here.
 */
final class ScriptRun {
    private static final int LONGEST_RUN = 60 * 60 * 20;
    private static final int UPDATE_INTERVAL = 100;
    private static final int PLAYER_INTERVAL = 60;
    private static final int VETERAN_INTERVAL = 15;
    private static final int AWAY = 20 * 20;
    private static final int LOSS_INTERVAL = 20;
    private static final int MOST_STEPS = 20_000;
    private static final int MOST_ENTRIES = 1500;
    private static final int DEEPEST_CHAIN = 150;
    private static final int MOST_MOBS = 2000;

    /** Tasks belong to a stage and end with it. */
    private static final class Scope {
        private boolean closed;
    }

    private record Task(long tick, long order, Scope scope, Runnable action) {}

    private static final class Player {
        private final String name;
        private final Map<String, Integer> scores = new HashMap<>();
        private final List<Integer> tiers = new ArrayList<>();
        private final Map<Prey, Integer> kills = new LinkedHashMap<>();
        private final Scenario.Guest guest;
        private long nextAction;
        private long comes;
        private long supported = -1000;
        private long leaves = Long.MAX_VALUE;
        private long returns = Long.MAX_VALUE;

        private Player(String name, Scenario.Guest guest, long nextAction) {
            this.name = name;
            this.guest = guest;
            this.nextAction = nextAction;
        }
    }

    private record Prey(String mob, int level, boolean certain) {}

    private record Mob(String id, String tag, Goal defense, int level, boolean certain) {
        boolean matches(Set<String> ids) {
            return ids.contains(id.toLowerCase(Locale.ROOT)) || !tag.isEmpty() && ids.contains(tag.toLowerCase(Locale.ROOT));
        }
    }

    /** An objective of the current stage. */
    private static final class Goal {
        private final ScriptNode node;
        private final Script.Stage stage;
        private int target;
        private int progress;
        private boolean done;
        private boolean closed;
        private DefensePlan plan;
        private int lost;

        private Goal(ScriptNode node, Script.Stage stage, int target) {
            this.node = node;
            this.stage = stage;
            this.target = target;
        }

        private boolean open() {
            return !closed && (!done || node.flag("persistent"));
        }
    }

    /** Ends a run that does the same thing over and over. */
    private static final class EndlessScript extends RuntimeException {
        private EndlessScript() {
            super(null, null, false, false);
        }
    }

    private final Script script;
    private final Scenario scenario;
    private final EventParticipationProfile profile;

    private final PriorityQueue<Task> tasks = new PriorityQueue<>(java.util.Comparator.comparingLong(Task::tick).thenComparingLong(Task::order));
    private final List<Player> players = new ArrayList<>();
    private final List<Mob> mobs = new ArrayList<>();
    private final Map<String, Integer> eventScores = new HashMap<>(), globalScores = new HashMap<>();
    private final Map<Player, Integer> participation = new LinkedHashMap<>();
    private final Set<String> guarded = new LinkedHashSet<>();
    private final Set<String> assumed = new LinkedHashSet<>(), ran = new LinkedHashSet<>();
    private final List<SimulatedRun.Entry> entries = new ArrayList<>();

    private List<Goal> goals = List.of();
    private Set<Player> contributors;
    private Scope scope = new Scope();
    private Script.Stage stage;
    private boolean stageCompleted;
    private Outcome outcome;
    private String endedBy = "";
    private long tick;
    private long order;
    private long changes;
    private long lastChange;
    private int steps;
    private int depth;
    private int guardedSpawned;
    private int guardedLost;
    private boolean everyoneCounts;

    /** Everyone who helps with an objective takes part, as in the incidents of living regions. */
    ScriptRun creditingEveryone(boolean everyone) {
        everyoneCounts = everyone;
        return this;
    }

    /** @param half when half of an ordinary run is over */
    ScriptRun withHalf(double half) {
        long tick = Math.max(20, Math.round(half * 20));
        for (Player player : players) {
            if (player.guest == Scenario.Guest.LATE) {
                player.comes = tick;
                player.nextAction = tick + 20;
            }
            if (player.guest == Scenario.Guest.DISCONNECTED) {
                player.leaves = tick;
                player.returns = tick + AWAY;
            }
        }
        return this;
    }

    private boolean isPresent(Player player) {
        return tick >= player.comes && (tick < player.leaves || tick >= player.returns);
    }

    private List<Player> present() {
        return players.stream().filter(this::isPresent).toList();
    }

    ScriptRun(Script script, Scenario scenario, EventParticipationProfile profile) {
        this.script = script;
        this.scenario = scenario;
        this.profile = profile;
        for (int i = 0; i < scenario.players(); i++) players.add(new Player("Player " + (i + 1), null, 40 + i * 20L));
        if (scenario.guest() != null) players.add(new Player(switch (scenario.guest()) {
            case HEALER -> "Healer";
            case BYSTANDER -> "Bystander";
            case LATE -> "Late joiner";
            case DISCONNECTED -> "Player who disconnects";
            case VETERAN -> "Veteran";
        }, scenario.guest(), 30));
        for (Script.Stage each : script.stages()) {
            for (ScriptNode objective : each.objectives()) {
                if (script.protectsMobs(objective)) guarded.addAll(objective.ids("mobs", "mob"));
            }
        }
        for (Script.Stage each : script.stages()) {
            for (ScriptNode objective : each.objectives()) {
                if (objective.type().equals("kill_mob") && !objective.flag("optional")) guarded.removeAll(objective.ids("mobs", "mob"));
            }
        }
    }

    Set<String> assumed() {
        return assumed;
    }

    Set<String> ran() {
        return ran;
    }

    SimulatedRun simulate() {
        try {
            begin();
            while (outcome == null && tick <= LONGEST_RUN && advance()) {
                // Each round moves the clock.
            }
        } catch (EndlessScript | StackOverflowError endless) {
            outcome = Outcome.RUNNING;
            entries.add(new SimulatedRun.Entry(seconds(), Kind.ERROR, stage == null ? "" : stage.path(), "These steps start each other over and over."));
        }
        if (outcome == null) outcome = tick > LONGEST_RUN ? Outcome.RUNNING : Outcome.STUCK;
        boolean over = outcome == Outcome.COMPLETED || outcome == Outcome.FAILED || outcome == Outcome.NOT_STARTED;
        return new SimulatedRun(scenario, outcome, seconds(), stage == null ? null : String.valueOf(stage.id()), endedBy, List.copyOf(entries),
                over ? List.of() : waiting(), players.stream().map(player -> new SimulatedRun.Participant(player.name, player.guest,
                participation.getOrDefault(player, 0), List.copyOf(player.tiers), player.kills.entrySet().stream().map(kill -> new SimulatedRun.Kill(
                kill.getKey().mob, kill.getKey().level, kill.getValue(), kill.getKey().certain)).toList())).toList(), guardedSpawned, guardedLost);
    }

    // The run

    private void begin() {
        Player self = script.event() ? null : players.getFirst();
        Script.Stage first = script.stages().getFirst();
        ScriptNode refused = firstUnmet(script.startConditions(), self);
        if (refused == null) refused = firstUnmet(first.conditions(), self);
        if (refused != null) {
            outcome = Outcome.NOT_STARTED;
            endedBy = refused.path();
            return;
        }
        long timeout = script.event() ? script.document().getLong("timeoutSeconds", 0) : 0;
        if (timeout > 0) later(null, timeout * 20, () -> stop(true, "timeoutSeconds", () -> {}));
        stage = first;
        play(script.onStart(), self, scope);
        if (outcome == null && stage == first && !scope.closed) activate(first);
    }

    /** @return false if nothing can happen any more */
    private boolean advance() {
        long update = script.event() ? (tick / UPDATE_INTERVAL + 1) * UPDATE_INTERVAL : Long.MAX_VALUE;
        long act = scenario.active() ? players.stream().mapToLong(player -> player.nextAction).min().orElse(Long.MAX_VALUE) : Long.MAX_VALUE;
        long loss = scenario.losing() ? (tick / LOSS_INTERVAL + 1) * LOSS_INTERVAL : Long.MAX_VALUE;
        while (!tasks.isEmpty() && tasks.peek().scope != null && tasks.peek().scope.closed) tasks.poll();
        long planned = tasks.isEmpty() ? Long.MAX_VALUE : tasks.peek().tick;
        long next = Math.min(Math.min(update, act), Math.min(loss, planned));
        if (next == Long.MAX_VALUE) return false;
        tick = Math.max(tick, next);
        long before = changes;
        while (!tasks.isEmpty() && tasks.peek().tick <= tick && outcome == null) {
            Task task = tasks.poll();
            if (task.scope == null || !task.scope.closed) task.action.run();
        }
        if (outcome == null && loss <= tick) loseGuardedMob();
        if (outcome == null && scenario.active()) {
            for (Player player : players) {
                if (outcome == null && isPresent(player)) support(player);
                if (player.nextAction > tick) continue;
                player.nextAction = tick + (player.guest == Scenario.Guest.VETERAN ? VETERAN_INTERVAL : PLAYER_INTERVAL);
                if (outcome == null && isPresent(player) && player.guest != Scenario.Guest.BYSTANDER) act(player);
            }
        }
        if (outcome == null && update <= tick) {
            play(script.onUpdate(), null, scope);
            if (outcome == null && stageCompleted) progress();
        }
        if (changes != before) lastChange = tick;
        return !tasks.isEmpty() || tick - lastChange <= 2 * UPDATE_INTERVAL;
    }

    private void activate(Script.Stage target) {
        log(Kind.STAGE, target.path(), "");
        changes++;
        List<Goal> started = new ArrayList<>();
        goals = started;
        for (ScriptNode node : target.objectives()) {
            Goal goal = new Goal(node, target, Math.max(1, number(node, "goal", 1)));
            started.add(goal);
            start(goal);
            if (outcome != null || stage != target) return;
        }
        play(target.onStart(), script.event() ? null : players.getFirst(), scope);
        checkCompleted(target);
    }

    private void start(Goal goal) {
        ScriptNode node = goal.node;
        switch (node.type()) {
            case "timer" -> later(scope, number(node, "time", 60) * 20L, () -> {
                if (!goal.open()) return;
                goal.closed = true;
                changes++;
                log(Kind.STEP, node.path(), "Time is up");
                play(node.slot("onExpire"), holder(), null);
                if (outcome == null && stage == goal.stage && !node.flag("optional") && script.event()) stop(true, node.path(), () -> {});
            });
            case "wait" -> later(scope, number(node, "duration", 0) * 20L, () -> complete(goal, holder()));
            case "instant" -> later(scope, 0, () -> check(goal, holder()));
            case "timed_defense" -> startDefense(goal);
            default -> { }
        }
    }

    private void startDefense(Goal goal) {
        try {
            var definition = DefensePlan.read(goal.node.values());
            goal.plan = definition.plan(definition.seed() == null ? 0 : definition.seed());
        } catch (IllegalArgumentException exception) {
            log(Kind.ERROR, goal.node.path(), exception.getMessage());
            return;
        }
        goal.target = goal.plan.killGoal();
        later(scope, 0, () -> {
            goal.plan.defenders().forEach(spawn -> addMob(new Mob(spawn.mob(), "defender", goal, 0, true)));
            log(Kind.SPAWN, goal.node.path(), goal.plan.defenders().size() + " defenders");
        });
        for (DefensePlan.Wave wave : goal.plan.waves()) {
            later(scope, wave.atSeconds() * 20L, () -> {
                wave.attackers().forEach(spawn -> addMob(new Mob(spawn.mob(), "", goal, 0, true)));
                log(Kind.SPAWN, goal.node.path(), wave.attackers().size() + " attackers");
            });
        }
        later(scope, goal.plan.deadlineSeconds() * 20L, () -> stop(true, goal.node.path(), () -> {}));
    }

    private void checkCompleted(Script.Stage target) {
        if (outcome != null || stage != target || stageCompleted || target.objectives().isEmpty() && target.onStart().isEmpty()) return;
        List<Goal> current = goals;
        if (current.stream().anyMatch(goal -> required(goal) && !goal.done)) return;
        for (Goal goal : current) {
            if (stage != target || outcome != null) return;
            if (!goal.node.type().equals("timer") || goal.closed || goal.done) continue;
            goal.done = true;
            log(Kind.DONE, goal.node.path(), "In time");
            play(goal.node.slot("onComplete"), holder(), null);
        }
        if (stage != target || outcome != null) return;
        stageCompleted = true;
        changes++;
        if (!script.event()) {
            play(target.onFinish(), players.getFirst(), null);
            if (outcome == null && stage == target) progress();
        } else if (script.stages().getLast() == target) {
            stop(false, target.path(), () -> play(target.onFinish(), null, null));
        } else {
            scope.closed = true;
            scope = new Scope();
            play(target.onFinish(), null, null);
            if (outcome == null && stage == target) progress();
        }
    }

    private static boolean required(Goal goal) {
        return !goal.node.flag("optional") && !goal.node.type().equals("timer");
    }

    private void progress() {
        int next = script.stages().indexOf(stage) + 1;
        if (next < script.stages().size()) transition(script.stages().get(next));
        else stop(false, stage.path(), () -> {});
    }

    private boolean transition(Script.Stage target) {
        if (outcome != null || target == stage || firstUnmet(target.conditions(), holder()) != null) return false;
        closeStage();
        stage = target;
        stageCompleted = false;
        scope = new Scope();
        activate(target);
        return true;
    }

    private void closeStage() {
        scope.closed = true;
        goals.forEach(goal -> goal.closed = true);
        goals = List.of();
    }

    private void stop(boolean failed, String cause, Runnable afterOutcome) {
        if (outcome != null) return;
        outcome = failed ? Outcome.FAILED : Outcome.COMPLETED;
        endedBy = cause;
        closeStage();
        log(Kind.END, "", failed ? "Failed" : "Completed");
        afterOutcome.run();
        play(failed ? script.onFail() : script.onFinish(), holder(), null);
        if (!failed && script.event()) reward();
    }

    private void reward() {
        boolean all = script.document().getBoolean("giveAllRewards", true);
        participation.forEach((player, points) -> {
            // Only who is online is paid.
            if (!isPresent(player)) return;
            List<Integer> reached = script.rewards().keySet().stream().filter(threshold -> threshold <= points).sorted().toList();
            for (int threshold : all || reached.isEmpty() ? reached : List.of(reached.getLast())) {
                player.tiers.add(threshold);
                log(Kind.REWARD, "rewards." + threshold, player.name);
                play(script.rewards().get(threshold), player, null);
            }
        });
    }

    // Actions

    /** @param owner the tasks these steps depend on, null if they always run to the end */
    private void play(List<ScriptNode> actions, Player self, Scope owner) {
        for (ScriptNode action : actions) {
            if (owner != null && owner.closed) return;
            play(action, self);
        }
    }

    private void play(ScriptNode node, Player self) {
        if (++steps > MOST_STEPS || depth > DEEPEST_CHAIN) throw new EndlessScript();
        depth++;
        try {
            for (ScriptNode condition : node.slot("conditions")) {
                if (check(condition, self)) continue;
                log(Kind.SKIPPED, node.path(), condition.path());
                return;
            }
            ran.add(node.path());
            run(node, self);
        } finally {
            depth--;
        }
    }

    private void run(ScriptNode node, Player self) {
        String target = node.text(node.type().equals("stage") ? "id" : "event");
        boolean here = target.isEmpty() || target.equals(script.id());
        switch (node.type()) {
            case "repeat" -> { repeat(node, self); return; }
            case "delay" -> { delay(node, self); return; }
            case "stop_event" -> {
                if (!here || !script.event()) break;
                log(Kind.STEP, node.path(), who(self));
                stop(node.flag("failed"), node.path(), () -> play(node.slot("runAfter"), self, null));
                return;
            }
            case "stage" -> {
                if (!here) break;
                int id = number(node, "stage", -1);
                Script.Stage next = script.stages().stream().filter(each -> each.id() == id).findFirst().orElse(null);
                log(Kind.STEP, node.path(), who(self));
                if (next == null) log(Kind.ERROR, node.path(), "There is no stage " + id + ".");
                else if (transition(next)) play(node.slot("runAfter"), self, null);
                return;
            }
            case "run_as" -> {
                log(Kind.STEP, node.path(), who(self));
                for (Player player : targets(node, self)) play(node.slot("actions"), player, null);
                play(node.slot("runAfter"), self, null);
                return;
            }
            case "event_participation" -> {
                log(Kind.STEP, node.path(), who(self));
                String event = node.text("id");
                if (script.event() && (event.isEmpty() || event.equals(script.id()))) {
                    int amount = number(node, "amount", 1);
                    if (outcome != null) log(Kind.ERROR, node.path(), "The event is already over here, so this participation is lost.");
                    else List.copyOf(self == null ? credited() : Set.of(self)).forEach(player -> participate(player, amount, node.path()));
                }
                play(node.slot("runAfter"), self, null);
                return;
            }
            case "spawn_mob" -> spawn(node);
            case "remove_mob" -> remove(node);
            case "score" -> { log(Kind.STEP, node.path(), who(self)); score(node, self); play(node.slot("runAfter"), self, null); return; }
            default -> { }
        }
        if (!node.type().equals("spawn_mob") && !node.type().equals("remove_mob")) log(Kind.STEP, node.path(), who(self));
        play(node.slot("runAfter"), self, null);
    }

    private void repeat(ScriptNode node, Player self) {
        if (refusedAfterEnd(node)) return;
        int delay = number(node, "delay", 0), repetitions = number(node, "repetitions", 1);
        log(Kind.STEP, node.path(), who(self));
        Scope owner = script.event() ? scope : new Scope();
        repeat(node, self, owner, Math.max(0, delay), Math.max(1, delay), repetitions);
    }

    private void repeat(ScriptNode node, Player self, Scope owner, long wait, long period, int left) {
        later(owner, wait, () -> {
            if (left <= 0) {
                play(node.slot("runAfter"), self, null);
                return;
            }
            play(node.slot("actions"), self, owner);
            if (!owner.closed) repeat(node, self, owner, period, period, left - 1);
        });
    }

    private void delay(ScriptNode node, Player self) {
        if (refusedAfterEnd(node)) return;
        log(Kind.STEP, node.path(), who(self));
        Scope owner = script.event() ? scope : null;
        later(owner, Math.max(0, number(node, "duration", 0)) * 20L, () -> {
            play(node.slot("actions"), self, owner);
            if (owner == null || !owner.closed) play(node.slot("runAfter"), self, null);
        });
    }

    private boolean refusedAfterEnd(ScriptNode node) {
        if (!script.event() || !scope.closed) return false;
        log(Kind.ERROR, node.path(), "The event is already over here, so nothing inside of this runs.");
        return true;
    }

    private List<Player> targets(ScriptNode node, Player self) {
        if (self != null) return List.of(self);
        if (!node.text("mode").equalsIgnoreCase("event_participants")) return present();
        int least = number(node, "value", 0);
        return participation.entrySet().stream().filter(entry -> entry.getValue() >= least).map(Map.Entry::getKey).toList();
    }

    private void spawn(ScriptNode node) {
        int amount = number(node, "amount", 1);
        if (Set.of("amount", "both").contains(node.text("scale").toLowerCase(Locale.ROOT))) {
            amount = Math.max(1, Math.round(amount * Math.clamp(players.size(), 2, 40) / 10f));
        }
        String mob = node.text("mob").isEmpty() ? node.text("id") : node.text("mob");
        int level = Math.max(0, number(node, "level", 0));
        boolean certain = !node.values().contains("amount") || node.text("amount").matches("\\d+");
        if (outcome == null) {
            for (int i = 0; i < amount; i++) addMob(new Mob(mob, node.text("tag"), null, level, certain));
        }
        log(Kind.SPAWN, node.path(), amount + " × " + mob);
    }

    private void addMob(Mob mob) {
        if (mobs.size() >= MOST_MOBS) throw new EndlessScript();
        mobs.add(mob);
        changes++;
        if (guarded(mob)) guardedSpawned++;
    }

    private void remove(ScriptNode node) {
        Set<String> ids = node.ids("mobs", "mob");
        int before = mobs.size();
        if (mobs.removeIf(mob -> mob.matches(ids))) changes++;
        log(Kind.STEP, node.path(), (before - mobs.size()) + " removed");
    }

    private void score(ScriptNode node, Player self) {
        int amount = number(node, "value", 1);
        String name = node.text("score");
        switch (node.text("scope").toLowerCase(Locale.ROOT)) {
            case "event" -> score(node, eventScores, name, amount, "");
            case "global" -> score(node, globalScores, name, amount, "");
            default -> (self == null ? players : List.of(self)).forEach(player -> score(node, player.scores, name, amount, player.name + ": "));
        }
    }

    private void score(ScriptNode node, Map<String, Integer> scores, String name, int amount, String owner) {
        int before = scores.getOrDefault(name, 0);
        String operation = node.text("operation").isEmpty() ? node.text("mode") : node.text("operation");
        int after = switch (operation.toLowerCase(Locale.ROOT)) {
            case "remove" -> before - amount;
            case "set" -> amount;
            case "reset" -> 0;
            default -> before + amount;
        };
        scores.put(name, after);
        if (after != before) changes++;
        log(Kind.SCORE, node.path(), owner + name + " = " + after);
    }

    private Set<Player> credited() {
        return contributors == null ? new LinkedHashSet<>(present()) : contributors;
    }

    private void participate(Player player, int amount, String path) {
        int total = participation.merge(player, amount, Integer::sum);
        changes++;
        log(Kind.CREDIT, path, player.name + " +" + amount + " (" + total + ")");
    }

    // Objectives

    /** Heals someone who is already in the fight. */
    private void support(Player player) {
        int support = Math.max(profile.support(), everyoneCounts ? 1 : 0);
        if (player.guest == Scenario.Guest.HEALER && support > 0 && script.event() && participation.keySet().stream().anyMatch(other -> other != player && isPresent(other))
                && tick - player.supported >= EventParticipationProfile.SUPPORT_SECONDS * 20L) {
            player.supported = tick;
            participate(player, support, "participationProfile");
        }
    }

    private void act(Player player) {
        List<Goal> candidates = new ArrayList<>(goals.stream().filter(goal -> goal.open() && !goal.done).toList());
        // Where nothing else ends the stage, the optional objectives are the options of a decision.
        boolean decision = candidates.stream().anyMatch(goal -> goal.node.type().equals("impossible") && required(goal));
        // One of the scenarios takes the side goals along, so that their steps run as well.
        if (scenario.equals(Scenario.ALONE) && !decision) candidates.removeIf(goal -> !required(goal));
        else candidates.sort(java.util.Comparator.comparing(ScriptRun::required));
        for (Goal goal : candidates) {
            if (goal.open() && work(goal, player)) return;
        }
    }

    /** @return whether the player got something done */
    private boolean work(Goal goal, Player player) {
        ScriptNode node = goal.node;
        if (player.guest == Scenario.Guest.HEALER && Set.of("kill_mob", "timed_defense").contains(node.type())) return false;
        switch (node.type()) {
            case "timer", "wait", "instant", "impossible" -> {
                return false;
            }
            case "timed_defense" -> {
                Mob attacker = mobs.stream().filter(mob -> mob.defense == goal && mob.tag.isEmpty()).findFirst().orElse(null);
                if (attacker != null) kill(attacker, player);
                return attacker != null;
            }
            case "kill_mob" -> {
                if (script.avoided(node)) return false;
                Mob mob = findTarget(node);
                if (mob == null) return false;
                kill(mob, player);
                return true;
            }
            default -> {
                if (script.avoided(node) || !objectiveConditions(goal, player)) return false;
                assumed.add(node.path());
                player.nextAction = tick + PLAYER_INTERVAL + number(node, "holdTime", 0) * 20L;
                if (node.type().equals("block_interact") && profile.interaction() > 0 && script.event()) {
                    participate(player, profile.interaction(), node.path());
                }
                check(goal, player);
                return true;
            }
        }
    }

    private Mob findTarget(ScriptNode node) {
        Set<String> ids = node.ids("mobs", "mob");
        Mob mob = mobs.stream().filter(each -> ids.contains(each.id.toLowerCase(Locale.ROOT)) && !guarded(each)).findFirst().orElse(null);
        if (mob != null || ids.isEmpty() || !outsideMobs(node)) return mob;
        assumed.add(node.path());
        mob = new Mob(ids.iterator().next(), "", null, 0, false);
        addMob(mob);
        return mob;
    }

    private boolean outsideMobs(ScriptNode node) {
        return !script.event() || node.flag("ambient") || script.hasOtherMobSources();
    }

    private boolean guarded(Mob mob) {
        return mob.defense != null ? mob.tag.equals("defender") : guarded.contains(mob.id.toLowerCase(Locale.ROOT));
    }

    private void loseGuardedMob() {
        mobs.stream().filter(this::guarded).findFirst().ifPresent(mob -> kill(mob, null));
    }

    /** @param killer null if another mob did it */
    private void kill(Mob mob, Player killer) {
        mobs.remove(mob);
        changes++;
        if (guarded(mob)) guardedLost++;
        log(Kind.DEATH, "", mob.id + (killer == null ? "" : ", killed by " + killer.name));
        Set<Player> credited = new LinkedHashSet<>();
        if (killer != null) {
            credited.add(killer);
            if (killer.guest != Scenario.Guest.VETERAN) helper(killer, credited);
            credited.forEach(player -> player.kills.merge(new Prey(mob.id, mob.level, mob.certain), 1, Integer::sum));
        }
        Set<Player> previous = contributors;
        contributors = credited;
        try {
            boolean first = true;
            for (Goal goal : List.copyOf(goals)) {
                if (outcome != null || !goal.open()) continue;
                if (mob.defense != null && mob.defense == goal) {
                    if (guarded(mob)) {
                        if (++goal.lost >= goal.plan.lossLimit()) stop(true, goal.node.path(), () -> {});
                    } else {
                        credited.forEach(player -> participate(player, 1, goal.node.path()));
                        check(goal, killer);
                    }
                } else if (goal.node.type().equals("kill_mob") && goal.node.ids("mobs", "mob").contains(mob.id.toLowerCase(Locale.ROOT))
                        && objectiveConditions(goal, killer)) {
                    if (first && profile.mobKill() > 0 && script.event()) {
                        credited.forEach(player -> participate(player, profile.mobKill(), goal.node.path()));
                    }
                    first = false;
                    check(goal, killer);
                }
            }
        } finally {
            contributors = previous;
        }
    }

    /** Whoever fights next to the killer helped. */
    private void helper(Player killer, Set<Player> credited) {
        for (int step = 1; step < players.size(); step++) {
            Player next = players.get((players.indexOf(killer) + step) % players.size());
            if (!isPresent(next) || next.guest == Scenario.Guest.HEALER || next.guest == Scenario.Guest.BYSTANDER || next.guest == Scenario.Guest.VETERAN) continue;
            credited.add(next);
            return;
        }
    }

    private boolean objectiveConditions(Goal goal, Player instigator) {
        for (ScriptNode condition : goal.node.slot("conditions")) {
            if (check(condition, instigator)) continue;
            play(goal.node.slot("onConditionFail"), actor(goal.node, "scopeConditionFail", instigator), null);
            return false;
        }
        return true;
    }

    private void check(Goal goal, Player instigator) {
        if (!goal.open() || outcome != null) return;
        goal.progress++;
        changes++;
        if (everyoneCounts) (contributors != null ? List.copyOf(contributors) : instigator == null ? List.<Player>of() : List.of(instigator))
                .forEach(player -> participate(player, 1, goal.node.path()));
        ran.add(goal.node.path());
        log(Kind.PROGRESS, goal.node.path(), goal.progress + " of " + goal.target);
        withInstigator(instigator, () -> play(goal.node.slot("onProgress"), actor(goal.node, "scopeProgress", instigator), null));
        if (!goal.closed && goal.progress >= goal.target) complete(goal, instigator);
    }

    private void complete(Goal goal, Player instigator) {
        if (!goal.open() || outcome != null) return;
        if (!goal.done) log(Kind.DONE, goal.node.path(), "");
        ran.add(goal.node.path());
        goal.done = true;
        changes++;
        withInstigator(instigator, () -> play(goal.node.slot("onComplete"), actor(goal.node, "scopeComplete", instigator), null));
        checkCompleted(goal.stage);
    }

    private void withInstigator(Player instigator, Runnable action) {
        if (contributors != null || !script.event()) {
            action.run();
            return;
        }
        contributors = instigator == null ? Set.of() : Set.of(instigator);
        try {
            action.run();
        } finally {
            contributors = null;
        }
    }

    /** @return who runs the steps of an objective, null for the event */
    private Player actor(ScriptNode objective, String scopeKey, Player instigator) {
        return !script.event() || objective.text(scopeKey).equalsIgnoreCase("player") ? instigator : null;
    }

    private Player holder() {
        return script.event() ? null : players.getFirst();
    }

    // Conditions

    private ScriptNode firstUnmet(List<ScriptNode> conditions, Player self) {
        return conditions.stream().filter(condition -> !met(condition, self)).findFirst().orElse(null);
    }

    private boolean met(ScriptNode condition, Player self) {
        Boolean known = evaluate(condition, self);
        if (known == null) assumed.add(condition.path());
        return known == null || known;
    }

    private boolean check(ScriptNode condition, Player self) {
        boolean met = met(condition, self);
        ran.add(condition.path());
        play(condition.slot(met ? "onSuccess" : "onFail"), self, null);
        return met;
    }

    /** @return null if it depends on something outside the script */
    private Boolean evaluate(ScriptNode condition, Player self) {
        return switch (condition.type()) {
            case "event_score" -> script.event() ? compare(condition, eventScores, 1) : Boolean.FALSE;
            case "player_score" -> {
                if (self == null) yield false;
                yield script.changesScore(condition.text("score"), "player") ? compare(condition, self.scores, 0) : null;
            }
            case "global_score" -> script.changesScore(condition.text("score"), "global") ? compare(condition, globalScores, 0) : null;
            case "event_state" -> {
                String event = condition.text("event");
                if (!script.event() || !event.isEmpty() && !event.equals(script.id())) yield null;
                String now = outcome == Outcome.COMPLETED ? "completed" : outcome == Outcome.FAILED ? "failed" : stage == null ? "not_started" : "active";
                yield now.equalsIgnoreCase(condition.text("state").isEmpty() ? "active" : condition.text("state"));
            }
            case "players_in_range" -> {
                String event = condition.text("event"), mode = condition.text("mode").toLowerCase(Locale.ROOT);
                if (!script.event() || mode.equals("in_range_player") || !event.isEmpty() && !event.equals(script.id())) yield null;
                int count = mode.equals("participating") ? participation.size() : present().size();
                yield count >= number(condition, "min_players", 0) && count <= number(condition, "max_players", 0);
            }
            case "stage" -> !script.event() && self != null && stage != null && condition.text("quest").equals(script.id())
                    ? (Boolean) (stage.id() == number(condition, "stage", -1)) : null;
            case "inverted" -> {
                boolean all = condition.text("mode").equalsIgnoreCase("and");
                boolean unknown = false;
                for (ScriptNode inner : condition.slot("conditions")) {
                    Boolean met = evaluate(inner, self);
                    if (met == null) unknown = true;
                    else if (met == all) yield !all;
                }
                yield unknown ? null : all;
            }
            default -> null;
        };
    }

    private Boolean compare(ScriptNode condition, Map<String, Integer> scores, int fallback) {
        int current = scores.getOrDefault(condition.text("score"), 0), value = number(condition, "value", fallback);
        return switch (condition.text("mode").toLowerCase(Locale.ROOT)) {
            case "at_most" -> current <= value;
            case "exactly" -> current == value;
            case "unset" -> current == 0;
            default -> current >= value;
        };
    }

    // Output

    private List<SimulatedRun.Waiting> waiting() {
        if (stageCompleted || goals.isEmpty()) {
            int next = script.stages().indexOf(stage) + 1;
            String reason = stageCompleted && next < script.stages().size()
                    ? "The conditions of stage " + script.stages().get(next).id() + " are not met." : "The stage is empty, so it never ends.";
            return List.of(new SimulatedRun.Waiting(stage.path(), 0, 0, reason));
        }
        return goals.stream().filter(goal -> required(goal) && !goal.done)
                .map(goal -> new SimulatedRun.Waiting(goal.node.path(), goal.progress, goal.target, reason(goal))).toList();
    }

    private String reason(Goal goal) {
        ScriptNode node = goal.node;
        if (node.type().equals("impossible")) return "Only another step can end this stage, and none did.";
        if (node.type().equals("kill_mob") && findTarget(node) == null) {
            return "No " + String.join(" or ", node.ids("mobs", "mob").stream().map(this::spelled).toList()) + " is left to kill.";
        }
        if (node.slot("conditions").stream().anyMatch(condition -> Boolean.FALSE.equals(evaluate(condition, script.event() ? players.getFirst() : holder())))) {
            return "The conditions are not met.";
        }
        return "";
    }

    private String spelled(String id) {
        return script.steps().stream().filter(node -> node.type().equals("spawn_mob")).map(node -> node.text("mob"))
                .filter(id::equalsIgnoreCase).findFirst().orElse(id);
    }

    private String who(Player self) {
        return self == null || !script.event() ? "" : self.name;
    }

    private void log(Kind kind, String path, String detail) {
        if (entries.size() < MOST_ENTRIES || kind == Kind.END || kind == Kind.ERROR) entries.add(new SimulatedRun.Entry(seconds(), kind, path, detail));
    }

    private double seconds() {
        return tick / 20.0;
    }

    private void later(Scope owner, long delay, Runnable action) {
        tasks.add(new Task(tick + delay, order++, owner, action));
    }

    private int number(ScriptNode node, String key, int fallback) {
        Object value = node.values().get(key);
        if (value == null) return fallback;
        if (value instanceof Number number) return number.intValue();
        try {
            return (int) Double.parseDouble(String.valueOf(value).trim());
        } catch (NumberFormatException variable) {
            assumed.add(node.path());
            return fallback;
        }
    }
}
