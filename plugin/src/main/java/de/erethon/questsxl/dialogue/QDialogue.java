package de.erethon.questsxl.dialogue;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.common.script.QConfigLoader;
import de.erethon.questsxl.common.QRegistries;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.component.condition.QCondition;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;

import java.io.File;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * @author Fyreum
 */
public class QDialogue implements QComponent {

    File file;
    YamlConfiguration cfg;

    private final String name;
    private QTranslatable senderName;
    private String npcId;
    private HashMap<Integer, QDialogueStage> stages;
    private Set<QCondition> startConditions;
    private boolean canStartFromNPC = true;

    public QDialogue(File file) {
        this.name = file.getName().replaceFirst("\\.ya?ml$", "");
        this.file = file;
        this.cfg = YamlConfiguration.loadConfiguration(file);
        de.erethon.questsxl.content.QxlDocuments.prepare(cfg, QuestsXL.get().getMacroRegistry().getTemplates());
        if (cfg.getKeys(false).size() == 0) {
            QuestsXL.get().getErrors().add(new FriendlyError("Dialog: " + name, "Datei ungültig.", "Datei " + file.getName() + " ist ungültig.", "Wahrscheinlich falsche Einrückung."));
            return;
        }
        this.stages = new HashMap<>();
        load();
    }

    public void load() {
        String source = file.getName();
        if (cfg.isString("sender")) {
            String senderString = cfg.getString("sender", "Unbekannter");
            senderName = QTranslatable.fromString(senderString);
        } else if (cfg.isConfigurationSection("sender")) {
            ConfigurationSection senderSection = cfg.getConfigurationSection("sender");
            Map<Locale, String> translations = new HashMap<>();
            for (String key : senderSection.getKeys(false)) {
                if (key.matches("[a-zA-Z]{2,3}(-[a-zA-Z]{2,3})?")) {
                    Locale locale = Locale.forLanguageTag(key);
                    translations.put(locale, senderSection.getString(key));
                }
            }
            if (!translations.isEmpty()) {
                String syntheticKey = "qxl.dialogue.sender." + name;
                senderName = new QTranslatable(syntheticKey, translations);
            } else {
                senderName = QTranslatable.fromString("Unbekannter");
            }
        } else {
            senderName = QTranslatable.fromString("Unbekannter");
        }

        npcId = cfg.getString("npcId");
        canStartFromNPC = cfg.getBoolean("canStartFromNPC", true);
        startConditions = new LinkedHashSet<>();
        if (cfg.contains("conditions")) {
            startConditions.addAll((Collection<? extends QCondition>) QConfigLoader.load(this, "conditions", cfg, QRegistries.CONDITIONS, source));
            for (QCondition condition : startConditions) {
                condition.setParent(this);
            }
        }
        ConfigurationSection stagesSection = cfg.getConfigurationSection("stages");
        String id = "Dialog: " + getName();
        if (stagesSection == null) {
            QuestsXL.get().getErrors().add(new FriendlyError(id, "Stages konnten nicht geladen werden.", "stages section is null", "Wahrscheinlich falsche Einrückung."));
            return;
        }
        for (String key : stagesSection.getKeys(false)) {
            ConfigurationSection stageSection = stagesSection.getConfigurationSection(key);
            if (stageSection == null) {
                QuestsXL.get().getErrors().add(new FriendlyError(id, "Stage '" + key + "' konnte nicht geladen werden", "stage section is null", "Wahrscheinlich falsche Einrückung."));
                continue;
            }
            try {
                int index = Integer.parseInt(key);
                QDialogueStage stage = new QDialogueStage(this, stageSection, index);
                stage.setParent(this);
                stages.put(index, stage);
            } catch (Exception e) {
                QuestsXL.get().getErrors().add(new FriendlyError(id, "Stage '" + key + "' konnte nicht geladen werden", e.getMessage(), "Wahrscheinlich falsche Einrückung."));
            }
        }

        // After all stages are loaded, validate and link dialogue option stage references
        for (QDialogueStage stage : stages.values()) {
            try {
                stage.validateAndLinkOptions();
            } catch (Exception e) {
                QuestsXL.get().getErrors().add(new FriendlyError(id, "Failed to validate dialogue options", e.getMessage(), "Invalid stage reference in dialogue options"));
            }
        }
    }

    /** False for a file that could not be read. Its error is reported by then. */
    public boolean isLoaded() {
        return stages != null;
    }

    public boolean canStart(QPlayer player) {
        return stages.get(0) != null && stages.get(0).canStart(player) && conditions(player);
    }

    public boolean conditions(QPlayer player) {
        try (var frame = ExecutionContext.frame(player, this)) {
            for (QCondition condition : startConditions) {
                if (!condition.check(player)) {
                    return false;
                }
            }
        }
        return true;
    }

    public ActiveDialogue start(Quester quester) {
        return start(quester, null);
    }

    public ActiveDialogue start(Quester quester, Runnable onFinish) {
        if (quester instanceof QPlayer player && canStart(player)) {
            // A quest can let an NPC next to the player talk
            Entity speaker = npcId == null || npcId.isBlank() ? null : QDialogueManager.findNearestNpc(npcId, player.getPlayer());
            ActiveDialogue activeDialogue = new ActiveDialogue(player, this, onFinish, null, speaker == null ? null : speaker.getUniqueId());
            activeDialogue.start();
            return activeDialogue;
        }
        return null;
    }

    ActiveDialogue startAfterConditionCheck(QPlayer player, Runnable onFinish, UUID npcEntityId) {
        ActiveDialogue activeDialogue = new ActiveDialogue(player, this, onFinish, npcEntityId);
        activeDialogue.start();
        return activeDialogue;
    }

    public String getName() {
        return name;
    }

    public QTranslatable getSenderName() {
        return senderName;
    }

    public String getNPCId() {
        return npcId;
    }

    public boolean canStartFromNPC() {
        return canStartFromNPC;
    }

    public HashMap<Integer, QDialogueStage> getStages() {
        return stages;
    }

    public QDialogueStage getStageAtIndex(int index) {
        return stages.get(index);
    }

    public Set<QCondition> getStartConditions() {
        return startConditions;
    }

    @Override
    public QComponent getParent() {
        return null;
    }

    @Override
    public String id() {
        return name;
    }

    @Override
    public void setParent(QComponent parent) {
        // We are the top-level component, so we don't need to set a parent.
    }

    public String getSource() {
        return file != null ? file.getName() : "unknown";
    }
}
