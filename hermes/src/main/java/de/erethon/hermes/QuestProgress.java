package de.erethon.hermes;

import de.erethon.questsxl.content.QxlDocuments;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The progress that characters lose because their stage or objective is not in the new version of a quest. */
final class QuestProgress {

    /** A part that is gone.
     *  @param objective null if it is the whole stage
     *  @param type what kind of objective it was, or null for a stage */
    record Part(String stage, String objective, String type) {}

    record Loss(String path, String quest, String stage, String objective, String type, int characters) {}

    /** @param answered false if nobody could say in time how many characters are affected */
    record Answer(List<Loss> losses, boolean answered) {}

    private QuestProgress() {}

    /** @return what the live version has and the new one does not. Nothing if one of them cannot be read, as such a quest does not run or does not go live */
    static List<Part> removed(String before, String after, Map<String, Object> templates) {
        Map<String, Map<String, String>> old, next;
        try {
            old = stages(before, templates);
            next = stages(after, templates);
        } catch (InvalidConfigurationException | IllegalArgumentException unreadable) {
            return List.of();
        }
        List<Part> removed = new ArrayList<>();
        old.forEach((stage, objectives) -> {
            Map<String, String> remaining = next.get(stage);
            if (remaining == null) removed.add(new Part(stage, null, null));
            else objectives.forEach((objective, type) -> {
                if (!remaining.containsKey(objective)) removed.add(new Part(stage, objective, type));
            });
        });
        return removed;
    }

    /** @param saved the characters by {@code stage} and {@code stage/objective} */
    static List<Loss> losses(String path, String quest, List<Part> removed, Map<String, Integer> saved) {
        List<Loss> losses = new ArrayList<>();
        for (Part part : removed) {
            int characters = 0;
            for (var entry : saved.entrySet()) {
                String[] key = entry.getKey().split("/", 2);
                boolean same = key[0].equals(part.stage()) && (key.length == 1 ? part.objective() == null : plain(key[1]).equals(part.objective()));
                if (same) characters += entry.getValue();
            }
            if (characters > 0) losses.add(new Loss(path, quest, part.stage(), part.objective(), part.type(), characters));
        }
        return losses;
    }

    /** The ID as it is in the file. Progress is saved under the path of an objective, in which {@code @0} is {@code objectives[0]}. */
    private static String plain(String objective) {
        return objective.replaceFirst("^stages\\.[^.]+\\.", "").replaceFirst("^objectives\\[(\\d+)]", "@$1").replaceFirst("^objectives\\.", "");
    }

    /** The types of the objectives by their ID, by stage. */
    private static Map<String, Map<String, String>> stages(String yaml, Map<String, Object> templates) throws InvalidConfigurationException {
        YamlConfiguration document = new YamlConfiguration();
        document.loadFromString(yaml);
        QxlDocuments.prepare(document, templates);
        Map<String, Map<String, String>> result = new LinkedHashMap<>();
        ConfigurationSection stages = document.getConfigurationSection("stages");
        if (stages == null) return result;
        for (String stage : stages.getKeys(false)) {
            Map<String, String> objectives = new LinkedHashMap<>();
            ConfigurationSection section = stages.getConfigurationSection(stage + ".objectives");
            if (section != null) section.getKeys(false).forEach(objective -> objectives.put(objective, section.getString(objective + ".type", objective)));
            result.put(stage, objectives);
        }
        return result;
    }
}
