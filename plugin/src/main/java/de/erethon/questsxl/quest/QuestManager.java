package de.erethon.questsxl.quest;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.error.FriendlyError;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class QuestManager {

    QuestsXL plugin = QuestsXL.get();

    Set<QQuest> quests = new LinkedHashSet<>();

    public QQuest getByName(String name) {
        QuestsXL.log("Searching for quest " + name + " Quests: " + quests.size());
        for (QQuest quest : quests) {
            if (quest.getName().equalsIgnoreCase(name)) {
                QuestsXL.log("Found " + quest.getName());
                return quest;
            }
        }
        return null;
    }

    public void load() {
        quests.clear();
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
            quests.add(new QQuest(file));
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
