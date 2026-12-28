package de.erethon.hermes;

import de.erethon.hecate.progression.ExperienceReward;
import de.erethon.questsxl.livingworld.EventBudget;
import de.erethon.questsxl.simulation.Journeys;
import de.erethon.questsxl.simulation.SimulatedRun;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What an event pays to players of one level, by what they do in it. The amounts come from the same functions that pay them.
 *
 * @param nextLevel experience that this level needs
 * @param assumed   steps that the simulation cannot know the result of
 */
record PayoutReceipt(int level, int players, long nextLevel, List<Share> roles, List<String> assumed) {

    enum Certainty { GUARANTEED,
        /** Only for some players, or only if something happens. */
        CONDITIONAL,
        /** The game decides, so there is no number. */
        UNKNOWN }

    /**
     * @param experience the least that it gives
     * @param usual      what it gives if everyone does the same
     * @param most       what it can give at most
     */
    record Line(Certainty certainty, String what, String path, long experience, long usual, long most, long herone) {}

    /** @param incomplete whether something is missing in the sums, because nobody knows it before the event */
    record Total(long experience, long herone, long usualExperience, long mostExperience, long mostHerone, boolean incomplete) {}

    record Share(String role, String name, int participation, boolean paid, Total total, List<Line> lines) {}

    /** What other plugins decide. */
    interface Prices {
        long nextLevel(int level);

        /** @return experience for a part of a kill, null if there is no such mob */
        Long kill(String mob, int mobLevel, int level, double part);

        /** What the living regions add for everyone who took part. */
        List<Line> region(int level, boolean group);
    }

    private static final Map<String, String> NAMES = new LinkedHashMap<>();
    static {
        NAMES.put("group", "In a group");
        NAMES.put("solo", "Alone");
        NAMES.put("healer", "Healer");
        NAMES.put("late", "Joins halfway");
        NAMES.put("bystander", "Only watches");
    }
    private static final Set<String> TELLING = Set.of("message", "title", "play_dialogue", "play_cutscene", "objective_display", "play_sound", "display_marker");
    /** Steps outside of the reward tiers that give something as well. */
    private static final Set<String> GIVING = Set.of("give_currency", "give_experience", "give_item", "give_starter_weapon", "mastery_point", "permission", "faction_resource",
            "faction_war_effort", "faction_war_supply", "population_happiness", "rescue_resident", "trait_trial");

    static PayoutReceipt of(EventDraft draft, int level, int players, Prices prices) {
        Journeys journeys = draft.journeys(players);
        EventBudget budget = null;
        try {
            var section = draft.document().getConfigurationSection(EventBudget.KEY);
            if (section != null) budget = EventBudget.read(section);
        } catch (IllegalArgumentException ignored) {
            // The editor shows it as an error of the budget.
        }
        List<Share> roles = new ArrayList<>();
        for (var name : NAMES.entrySet()) {
            Journeys.Journey journey = journeys.get(name.getKey());
            if (journey == null || journey.run() == null || journey.run().outcome() != SimulatedRun.Outcome.COMPLETED) continue;
            var people = journey.run().participants();
            boolean guest = !Set.of("solo", "group").contains(name.getKey());
            roles.add(share(draft, budget, level, name.getKey(), name.getValue(), journey.run(), guest ? people.getLast() : people.getFirst(),
                    name.getKey().equals("solo") ? 1 : players, prices));
        }
        return new PayoutReceipt(level, players, prices.nextLevel(level), roles, journeys.assumed());
    }

    private static Share share(EventDraft draft, EventBudget budget, int level, String role, String name, SimulatedRun run, SimulatedRun.Participant player, int players, Prices prices) {
        List<Line> lines = new ArrayList<>();
        int part = budget == null ? 0 : budget.share(player.participation());
        if (part > 0) lines.add(paid(Certainty.GUARANTEED, "Budget, " + part + "%", EventBudget.KEY, budget.experience(part, level), budget.money(part)));
        for (int tier : player.tiers()) {
            var actions = draft.document().getConfigurationSection("rewards." + tier);
            for (String key : actions == null ? Set.<String>of() : actions.getKeys(false)) add(actions.getConfigurationSection(key), "rewards." + tier + "." + key, level, false, lines);
        }
        for (SimulatedRun.Entry entry : run.entries()) {
            if (entry.kind() != SimulatedRun.Kind.STEP || entry.path().startsWith("rewards.") || !entry.detail().isEmpty() && !entry.detail().equals(player.name())) continue;
            ConfigurationSection step = draft.document().getConfigurationSection(entry.path());
            if (step != null && GIVING.contains(step.getString("type", ""))) line(step, entry.path(), level, entry.path().contains("conditions"), lines);
        }
        Map<String, List<SimulatedRun.Kill>> kills = new TreeMap<>();
        player.kills().forEach(kill -> kills.computeIfAbsent(kill.mob(), ignored -> new ArrayList<>()).add(kill));
        kills.forEach((mob, each) -> kills(mob, each, level, players, prices, lines));
        if (draft.regional() != null && player.participation() > 0) lines.addAll(prices.region(level, draft.setting().group()));
        boolean paid = part > 0 || !player.tiers().isEmpty() || draft.regional() != null && player.participation() > 0;
        return new Share(role, name, player.participation(), paid, total(lines), List.copyOf(lines));
    }

    private static void kills(String mob, List<SimulatedRun.Kill> kills, int level, int players, Prices prices, List<Line> lines) {
        long least = 0, usual = 0, most = 0;
        int count = 0;
        boolean known = true;
        for (SimulatedRun.Kill kill : kills) {
            count += kill.count();
            Long whole = kill.level() <= 0 || !kill.certain() ? null : prices.kill(mob, kill.level(), level, 1);
            if (whole == null) {
                known = false;
                continue;
            }
            // Whoever deals any damage gets a tenth.
            least += kill.count() * prices.kill(mob, kill.level(), level, .1);
            usual += kill.count() * prices.kill(mob, kill.level(), level, Math.max(.1, 1.0 / players));
            most += kill.count() * whole;
        }
        lines.add(new Line(known ? Certainty.CONDITIONAL : Certainty.UNKNOWN, known ? count + " × " + mob : mob, "", least, usual, most, 0));
    }

    private static void add(ConfigurationSection action, String path, int level, boolean conditional, List<Line> lines) {
        if (action == null) return;
        conditional |= action.contains("conditions") || action.getInt("chance", 100) < 100;
        if (!TELLING.contains(action.getString("type", ""))) line(action, path, level, conditional, lines);
        for (String slot : List.of("runAfter", "actions")) {
            var following = action.getConfigurationSection(slot);
            for (String key : following == null ? Set.<String>of() : following.getKeys(false)) add(following.getConfigurationSection(key), path + "." + slot + "." + key, level, conditional, lines);
        }
    }

    private static void line(ConfigurationSection action, String path, int level, boolean conditional, List<Line> lines) {
        Certainty certainty = conditional || action.contains("conditions") ? Certainty.CONDITIONAL : Certainty.GUARANTEED;
        String type = action.getString("type", "");
        switch (type) {
            case "give_currency" -> {
                String currency = action.getString("currency", EventBudget.CURRENCY);
                int amount = action.getInt("amount");
                if (currency.equals(EventBudget.CURRENCY)) lines.add(paid(certainty, "Reward", path, 0, amount));
                else lines.add(paid(certainty, amount + " × " + currency, path, 0, 0));
            }
            case "give_experience" -> {
                ExperienceReward size = ExperienceReward.byName(action.getString("size", "side_quest"));
                if (size != null) lines.add(paid(certainty, "Experience, " + size.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '), path, size.amount(action.getInt("level"), level), 0));
            }
            case "give_item" -> lines.add(paid(certainty, action.getString("amount", "1") + " × " + action.getString("item", "?"), path, 0, 0));
            case "delay", "repeat", "run_as", "dummy" -> { }
            default -> lines.add(paid(certainty, label(type), path, 0, 0));
        }
    }

    private static String label(String type) {
        return switch (type) {
            case "mastery_point" -> "Mastery point";
            case "rescue_resident" -> "Resident who can move in";
            case "trait_trial" -> "Trial for a trait";
            case "give_starter_weapon" -> "Starter weapon";
            case "faction_war_effort", "faction_war_supply", "faction_war_council" -> "War, only with an alliance";
            case "faction_resource", "population_happiness" -> "Town, only for its members";
            default -> type.replace('_', ' ');
        };
    }

    private static Line paid(Certainty certainty, String what, String path, long experience, long herone) {
        return new Line(certainty, what, path, experience, experience, experience, herone);
    }

    private static Total total(List<Line> lines) {
        long experience = 0, herone = 0, usual = 0, most = 0, mostHerone = 0;
        boolean incomplete = false;
        for (Line line : lines) {
            boolean guaranteed = line.certainty() == Certainty.GUARANTEED;
            if (guaranteed) {
                experience += line.experience();
                herone += line.herone();
            }
            // Kills are usual, everything else that is conditional is not.
            if (guaranteed || line.usual() != line.most()) usual += line.usual();
            most += line.most();
            mostHerone += line.herone();
            incomplete |= line.certainty() == Certainty.UNKNOWN;
        }
        return new Total(experience, herone, usual, most, mostHerone, incomplete);
    }
}
