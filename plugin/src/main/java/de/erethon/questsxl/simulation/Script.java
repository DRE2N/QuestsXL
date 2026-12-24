package de.erethon.questsxl.simulation;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** An event or a quest as the simulator reads it. */
record Script(String id, boolean event, ConfigurationSection document, List<ScriptNode> startConditions, List<ScriptNode> onStart,
              List<ScriptNode> onUpdate, List<ScriptNode> onFinish, List<ScriptNode> onFail, List<Stage> stages,
              Map<Integer, List<ScriptNode>> rewards) {

    record Stage(int id, List<ScriptNode> conditions, List<ScriptNode> onStart, List<ScriptNode> objectives, List<ScriptNode> onFinish) {
        String path() {
            return "stages." + id;
        }
    }

    static Script read(String id, ConfigurationSection document, boolean event) {
        List<Stage> stages = new ArrayList<>();
        ConfigurationSection stageSection = document.getConfigurationSection("stages");
        if (stageSection != null) {
            for (String key : stageSection.getKeys(false)) {
                ConfigurationSection stage = stageSection.getConfigurationSection(key);
                if (stage == null || !key.matches("-?\\d+")) continue;
                String path = "stages." + key;
                stages.add(new Stage(Integer.parseInt(key), ScriptNode.list(stage, "conditions", path), ScriptNode.list(stage, "onStart", path),
                        ScriptNode.list(stage, "objectives", path), ScriptNode.list(stage, "onFinish", path)));
            }
        }
        if (stages.isEmpty()) throw new IllegalArgumentException("There is nothing to simulate without a stage.");
        Map<Integer, List<ScriptNode>> rewards = new LinkedHashMap<>();
        ConfigurationSection tiers = event ? document.getConfigurationSection("rewards") : null;
        if (tiers != null) {
            for (String key : tiers.getKeys(false)) {
                if (key.matches("\\d+")) rewards.put(Integer.parseInt(key), ScriptNode.list(tiers, key, "rewards"));
            }
        }
        return new Script(id, event, document, ScriptNode.list(document, event ? "startConditions" : "conditions", ""),
                ScriptNode.list(document, "onStart", ""), event ? ScriptNode.list(document, "onUpdate", "") : List.of(),
                ScriptNode.list(document, "onFinish", ""), event ? ScriptNode.list(document, "onFail", "") : List.of(), stages, rewards);
    }

    /** Every action, condition and objective. */
    List<ScriptNode> steps() {
        List<ScriptNode> result = new ArrayList<>();
        List<List<ScriptNode>> lists = new ArrayList<>(List.of(startConditions, onStart, onUpdate));
        stages.forEach(stage -> lists.addAll(List.of(stage.conditions(), stage.onStart(), stage.objectives(), stage.onFinish())));
        lists.add(onFinish);
        lists.add(onFail);
        lists.addAll(rewards.values());
        lists.forEach(list -> list.forEach(node -> node.collect(result)));
        return result;
    }

    boolean hasMobsToProtect() {
        return stages.stream().flatMap(stage -> stage.objectives().stream()).anyMatch(this::protectsMobs)
                || steps().stream().anyMatch(node -> node.type().equals("timed_defense") && !node.ids("defenders").isEmpty());
    }

    /** An optional kill objective that can make the event fail is there to watch over mobs that must not die. */
    boolean protectsMobs(ScriptNode objective) {
        return objective.type().equals("kill_mob") && avoided(objective);
    }

    /** Players stay away from optional objectives that work towards the failure of the event. */
    boolean avoided(ScriptNode objective) {
        if (!event || !objective.flag("optional")) return false;
        Set<String> losingScores = new HashSet<>();
        steps().stream().filter(this::failsEvent).forEach(stop -> inside(stop).stream()
                .filter(node -> node.type().endsWith("_score")).forEach(node -> losingScores.add(node.text("score"))));
        return inside(objective).stream().anyMatch(node -> failsEvent(node)
                || node.type().equals("score") && losingScores.contains(node.text("score")));
    }

    private static List<ScriptNode> inside(ScriptNode node) {
        List<ScriptNode> result = new ArrayList<>();
        node.collect(result);
        return result;
    }

    private boolean failsEvent(ScriptNode node) {
        return node.type().equals("stop_event") && node.flag("failed") && id.equals(node.text("event"));
    }

    boolean hasOtherMobSources() {
        return steps().stream().anyMatch(node -> node.type().equals("spawner"));
    }

    boolean changesScore(String name, String scope) {
        return steps().stream().anyMatch(node -> node.type().equals("score") && node.text("score").equals(name)
                && (node.text("scope").isEmpty() ? "player" : node.text("scope")).equalsIgnoreCase(scope));
    }
}
