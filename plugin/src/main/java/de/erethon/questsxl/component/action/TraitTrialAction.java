package de.erethon.questsxl.component.action;

import de.erethon.hecate.Hecate;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QConfig;
import org.bukkit.Material;

@QLoadableDoc(value = "trait_trial", description = "Completes a trait trial. The player may then unlock one trait for their discipline.",
        shortExample = "trait_trial: trial=old_master",
        longExample = {"trait_trial:", "  trial: old_master"})
public class TraitTrialAction extends QBaseAction {
    @QParamDoc(name = "trial", description = "ID of a trial from Hecate > Trials. Never rename after publishing.", required = true)
    private String trial;

    public TraitTrialAction() {}

    public TraitTrialAction(String id) {
        this.id = id;
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        trial = cfg.getString("trial", "");
        if (!trial.matches("[a-z0-9_]{1,80}")) {
            throw new IllegalArgumentException("trait_trial needs a trial ID of 1–80 lowercase letters, digits or underscores");
        }
    }

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        execute(quester, player -> Hecate.getInstance().getTraitManager()
                .completeTrial(player.getPlayer(), trial));
        onFinish(quester);
    }

    @Override
    public Material getIcon() {
        return Material.ENCHANTED_BOOK;
    }
}
