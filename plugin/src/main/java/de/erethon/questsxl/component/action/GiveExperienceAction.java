package de.erethon.questsxl.component.action;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.progression.ExperienceReward;
import de.erethon.hecate.progression.LevelUtil;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import org.bukkit.Material;

@QLoadableDoc(value = "give_experience", description = "Gives character experience that fits the size of the task and the level of the content.",
        shortExample = "give_experience: size=side_quest",
        longExample = {"give_experience:", "  size: story_quest", "  level: 12"})
public class GiveExperienceAction extends QBaseAction {
    @QParamDoc(name = "size", description = "How big the task was. small, side_quest, event, story_quest or dungeon.", def = "`side_quest`", required = true)
    private ExperienceReward size = ExperienceReward.SIDE_QUEST;
    @QParamDoc(name = "level", description = "Level of the content. Leave it out for the level of the player.", def = "`0`")
    private int level = 0;

    public GiveExperienceAction() {}

    public GiveExperienceAction(String id) {
        this.id = id;
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        size = ExperienceReward.byName(cfg.getString("size", size.name()));
        if (size == null) {
            throw new IllegalArgumentException("give_experience needs a size: small, side_quest, event, story_quest or dungeon");
        }
        level = cfg.getInt("level", level);
        if (level < 0 || level > LevelUtil.MAX_CHARACTER_LEVEL) {
            throw new IllegalArgumentException("give_experience needs a level from 1 to " + LevelUtil.MAX_CHARACTER_LEVEL + ", or none");
        }
    }

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        execute(quester, player -> {
            HCharacter character = Hecate.getInstance().getDatabaseManager().getCurrentCharacter(player.getPlayer());
            if (character != null) {
                LevelUtil.giveCharacterXp(character, size.amount(level, character.getLevel()));
            }
        });
        onFinish(quester);
    }

    @Override
    public Material getIcon() {
        return Material.EXPERIENCE_BOTTLE;
    }
}
