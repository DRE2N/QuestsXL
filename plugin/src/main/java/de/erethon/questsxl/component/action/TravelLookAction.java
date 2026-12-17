package de.erethon.questsxl.component.action;

import de.erethon.hecate.Hecate;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QConfig;
import org.bukkit.Material;

@QLoadableDoc(value = "travel_look", description = "Gives the player a horse look or trail from Hecate > Travel looks. Cosmetic only.",
        shortExample = "travel_look: look=white_road",
        longExample = {"travel_look:", "  look: white_road"})
public class TravelLookAction extends QBaseAction {
    @QParamDoc(name = "look", description = "ID of a look from Hecate > Travel looks. Never rename after publishing.", required = true)
    private String look;

    public TravelLookAction() {}

    public TravelLookAction(String id) {
        this.id = id;
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        look = cfg.getString("look", "");
        if (!look.matches("[a-z0-9_]{1,80}")) {
            throw new IllegalArgumentException("travel_look needs a look ID of 1–80 lowercase letters, digits or underscores");
        }
    }

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        execute(quester, player -> Hecate.getInstance().getTravelLooks()
                .unlock(player.getPlayer(), look));
        onFinish(quester);
    }

    @Override
    public Material getIcon() {
        return Material.SADDLE;
    }
}
