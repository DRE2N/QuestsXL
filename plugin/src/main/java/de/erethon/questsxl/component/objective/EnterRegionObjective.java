package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.content.ComponentNode;
import de.erethon.questsxl.content.ComponentValidationContributor;
import de.erethon.questsxl.content.ComponentValidators;
import de.erethon.questsxl.content.ContentValidator;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.event.QRegionEnterEvent;
import de.erethon.questsxl.livingworld.region.QRegion;
import org.bukkit.entity.Player;

import java.util.List;

@QLoadableDoc(
        value = "enter_region",
        description = "This objective is completed when a player enters a specific region. QuestsXL regions are used, not Factions. `/q region`",
        shortExample = "enter_region: region=region_id",
        longExample = {
                "enter_region:",
                "  region: region_id"
        }
)
public class EnterRegionObjective extends QBaseObjective<QRegionEnterEvent> implements ComponentValidationContributor {

    @QParamDoc(name = "region", description = "The ID of the region that the player must enter.", required = true)
    private QRegion region;

    @Override
    public void check(ActiveObjective active, QRegionEnterEvent e) {
        if (!conditions(e.getPlayer())) {
            return;
        }
        if (e.getRegion() == region) {
            checkCompletion(active, this, plugin.getDatabaseManager().getCurrentPlayer(e.getPlayer()));
        }
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        region = QuestsXL.get().getRegionManager().getByID(cfg.getString("region"));
        if (region == null) {
            // Not thrown: a stage that loses its only objective can complete by itself.
            plugin.addRuntimeError(new FriendlyError(findTopParent().id(), "Unknown region",
                    "Region " + cfg.getString("region") + " does not exist, so nobody can enter it.", "Create it with /q region or correct the id."));
        }
    }

    @Override
    public List<ContentValidator<ComponentNode>> contentValidators() {
        return List.of(ComponentValidators.regionReference("region"));
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("en=Enter " + (region != null ? region.getId() : "a region") + "; de=Betrete " + (region != null ? region.getId() : "eine Region"));
    }

    @Override
    public Class<QRegionEnterEvent> getEventType() {
        return QRegionEnterEvent.class;
    }
}
