package de.erethon.questsxl.content;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds parts of a dialogue that players never get to see or can't use. */
final class DialogueChecks {
    private static final Pattern NEXT = Pattern.compile("(?:^|\\|)\\s*next=\\s*(\\d+)\\s*(?=\\||$)");
    private static final Pattern LANGUAGE = Pattern.compile("(?:^|;)\\s*(?:en|de)=");
    private static final Pattern DELAY = Pattern.compile("\\|\\s*\\d+\\s*$"), TAG = Pattern.compile("<[^<>]*>");
    /** About what fits into the three rows of the dialogue panel. */
    private static final int LONG_LINE = 190;
    /** Every answer that a number key can choose. */
    private static final int MOST_OPTIONS = 4;

    private DialogueChecks() {}

    static void validate(ContentSource source, ConfigurationSection stages, List<ContentDiagnostic> diagnostics) {
        if (stages.getConfigurationSection("0") == null) {
            warn(diagnostics, source, "QXL-DIALOGUE-NO-START", "stages", "The dialogue never starts, because it has no stage 0.", null);
            return;
        }
        Set<String> reached = reached(stages);
        for (String key : stages.getKeys(false)) {
            ConfigurationSection stage = stages.getConfigurationSection(key);
            if (stage == null) continue;
            String path = "stages." + key;
            if (!reached.contains(key)) {
                warn(diagnostics, source, "QXL-DIALOGUE-UNREACHABLE", path, "Nothing leads to stage " + key + ".", "Let an option of another stage continue here.");
            }
            if (continues(stage) && !stage.getStringList("options").isEmpty()) {
                warn(diagnostics, source, "QXL-DIALOGUE-OPTIONS-IGNORED", path + ".options", "Players can't use these options, because the dialogue continues by itself.",
                        "Turn off that it continues by itself, or remove the options.");
            }
            List<String> messages = stage.getStringList("messages");
            for (int i = 0; i < messages.size(); i++) {
                if (longest(messages.get(i)) <= LONG_LINE) continue;
                warn(diagnostics, source, "QXL-DIALOGUE-LONG-LINE", path + ".messages[" + i + "]", "This line does not fit on one page of the dialogue.", "Split it into two lines.");
            }
            if (!continues(stage) && stage.getStringList("options").size() > MOST_OPTIONS) {
                warn(diagnostics, source, "QXL-DIALOGUE-MANY-OPTIONS", path + ".options", "Only the first " + MOST_OPTIONS + " answers have a number key.", "Use fewer answers or another stage.");
            }
        }
    }

    private static Set<String> reached(ConfigurationSection stages) {
        Set<String> reached = new HashSet<>();
        Deque<String> open = new ArrayDeque<>(List.of("0"));
        while (!open.isEmpty()) {
            String key = open.pop();
            ConfigurationSection stage = stages.getConfigurationSection(key);
            if (stage == null || !reached.add(key)) continue;
            if (continues(stage) && key.matches("\\d{1,9}")) open.add(String.valueOf(Integer.parseInt(key) + 1));
            else open.addAll(next(stage));
        }
        return reached;
    }

    private static List<String> next(ConfigurationSection stage) {
        List<String> targets = new ArrayList<>();
        for (String option : stage.getStringList("options")) {
            Matcher matcher = NEXT.matcher(option);
            if (matcher.find()) targets.add(matcher.group(1));
        }
        return targets;
    }

    private static int longest(String message) {
        String text = TAG.matcher(DELAY.matcher(message).replaceFirst("")).replaceAll("");
        int longest = 0;
        for (String translation : LANGUAGE.split(text)) longest = Math.max(longest, translation.strip().length());
        return longest;
    }

    private static boolean continues(ConfigurationSection stage) {
        return stage.getBoolean("autoNext", true);
    }

    private static void warn(List<ContentDiagnostic> diagnostics, ContentSource source, String code, String path, String message, String hint) {
        diagnostics.add(new ContentDiagnostic(code, DiagnosticSeverity.WARNING, message, hint, source.kind(), source.id(), source.path(), path, null, null, null, null));
    }
}
