package de.erethon.questsxl.component.objective;

import de.erethon.hecate.events.PlayerCastSkillEvent;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.script.QTranslatable;
import org.bukkit.entity.Player;

@QLoadableDoc(
        value = "cast_skill",
        description = "Fulfilled when the player casts a skill from their combat hotbar. Can be limited to one skill or to the ultimate.",
        shortExample = "cast_skill: goal=2",
        longExample = {
                "cast_skill:",
                "  goal: 1",
                "  ultimate: true",
        }
)
public class CastSkillObjective extends QBaseObjective<PlayerCastSkillEvent> {

    @QParamDoc(name = "spell", description = "Only this skill counts, by its spell ID. Empty means every skill.")
    private String spell;

    @QParamDoc(name = "ultimate", description = "Only the discipline's ultimate counts.", def = "false")
    private boolean ultimate;

    @Override
    public void check(ActiveObjective active, PlayerCastSkillEvent event) {
        if (ultimate && !event.isUltimate()) return;
        if (spell != null && !spell.isBlank() && !spell.equalsIgnoreCase(event.getSpell().getId())) return;
        var player = getRelevantPlayer(active, event.getPlayer());
        if (player != null && conditions(active.getHolder(), player)) checkCompletion(active, this, player);
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        if (ultimate) {
            return QTranslatable.fromString("en=Unleash your ultimate; de=Entfessle deine ultimative Fähigkeit");
        }
        return QTranslatable.fromString("en=Cast a skill with your number keys; de=Wirke eine Fähigkeit mit den Zahlentasten");
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        spell = cfg.getString("spell");
        ultimate = cfg.getBoolean("ultimate", false);
    }

    @Override
    public Class<PlayerCastSkillEvent> getEventType() {
        return PlayerCastSkillEvent.class;
    }
}
