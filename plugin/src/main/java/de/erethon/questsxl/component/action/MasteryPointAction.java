package de.erethon.questsxl.component.action;

import de.erethon.hecate.Hecate;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QConfig;
import org.bukkit.Material;

@QLoadableDoc(value = "mastery_point", description = "Awards one mastery point per account and source.",
        shortExample = "mastery_point: source=first_flight",
        longExample = {"mastery_point:", "  source: first_flight"})
public class MasteryPointAction extends QBaseAction {
    @QParamDoc(name = "source", description = "Stable reward ID shared across characters. Never rename after publishing.", required = true)
    private String source;

    public MasteryPointAction() {}

    public MasteryPointAction(String id) {
        this.id = id;
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        source = cfg.getString("source", "");
        if (!source.matches("[a-z0-9_]{1,80}")) {
            throw new IllegalArgumentException("mastery_point needs a source of 1–80 lowercase letters, digits or underscores");
        }
    }

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        execute(quester, player -> Hecate.getInstance().getMasteryManager()
                .awardPoint(player.getPlayer(), "quest:" + source));
        onFinish(quester);
    }

    @Override
    public Material getIcon() {
        return Material.NETHER_STAR;
    }
}
