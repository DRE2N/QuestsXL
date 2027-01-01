package de.erethon.questsxl.quest;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.player.QPlayer;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class QuestManager {

    QuestsXL plugin = QuestsXL.get();

    Set<QQuest> quests = new LinkedHashSet<>();
    /** Names in lower case. If two files share a name, the one loaded first counts. */
    private final Map<String, QQuest> questsByName = new HashMap<>();

    public QQuest getByName(String name) {
        return name == null ? null : questsByName.get(name.toLowerCase(Locale.ROOT));
    }

    public void load() {
        quests.clear();
        questsByName.clear();
        File[] files = QuestsXL.QUESTS.listFiles();
        QuestsXL.log("Loading quests (" + (files == null ? 0 : files.length) + ") files in quests folder)");
        if (files == null) return;
        for (File file : files){
            if (file.getName().contains("disabled")) {
                continue;
            }
            if (file.isDirectory()) {
                loadSub(file);
                continue;
            }
            if (file.isFile() && de.erethon.questsxl.content.QxlDocuments.isYaml(file.getName())) loadQuest(file);
        }
        QuestsXL.log("Loaded " + quests.size() + " quests.");
    }

        public void loadSub(File file) {
            File[] files = file.listFiles();
            if (files == null) return;
            for (File f : files){
                if (f.getName().contains("disabled")) {
                    continue;
                }
                if (f.isDirectory()) {
                    loadSub(f);
                    continue;
                }
                if (de.erethon.questsxl.content.QxlDocuments.isYaml(f.getName())) loadQuest(f);
            }
        }

    private void loadQuest(File file) {
        try {
            QQuest quest = new QQuest(file);
            quests.add(quest);
            questsByName.putIfAbsent(quest.getName().toLowerCase(Locale.ROOT), quest);
        } catch (Throwable exception) {
            if (exception instanceof Error fatal
                    && !(fatal instanceof LinkageError)
                    && !(fatal instanceof AssertionError)) throw fatal;
            QuestsXL.log("Rejected invalid quest " + file.getPath() + ": " + exception.getMessage());
            if (!(exception instanceof RuntimeException)) {
                QuestsXL.get().addRuntimeError(new FriendlyError(file.getPath(),
                        "Failed to load quest " + file.getName(), exception.getMessage(),
                        "The remaining quests will continue loading.").addStacktrace(exception.getStackTrace()));
            }
        }
    }

    /**
     * Puts the new version of a quest in the place of the old one, also for everybody who is doing it.
     *
     * @param old         null if it is new
     * @param replacement null if it is gone
     */
    public void replace(QQuest old, QQuest replacement) {
        if (old != null) {
            quests.remove(old);
            questsByName.remove(old.getName().toLowerCase(Locale.ROOT), old);
        }
        if (replacement != null) {
            quests.add(replacement);
            questsByName.put(replacement.getName().toLowerCase(Locale.ROOT), replacement);
        }
        if (old == null) return;
        plugin.getPeriodicQuestManager().replaceQuest(old, replacement);
        for (QPlayer player : plugin.getDatabaseManager().getPlayers()) {
            if (!player.isClosed()) player.replaceQuest(old, replacement);
        }
    }

    public Set<QQuest> getQuests() {
        return quests;
    }

    public List<String> getQuestNames() {
        List<String> names = new ArrayList<>();
        for (QQuest quest : quests) {
            names.add(quest.getName());
        }
        return names;
    }

}
