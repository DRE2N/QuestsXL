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
import de.erethon.questsxl.event.QRegionLeaveEvent;
import de.erethon.questsxl.livingworld.region.QRegion;
import org.bukkit.entity.Player;

import java.util.List;

@QLoadableDoc(
        value = "leave_region",
        description = "This objective is completed when a player leaves a specific region. QuestsXL regions are used. `/q region`",
        shortExample = "leave_region: region=region_id",
        longExample = {
                "leave_region:",
                "  region: 'region_id'"
        }
)
public class LeaveRegionObjective extends QBaseObjective<QRegionLeaveEvent> implements ComponentValidationContributor {

    @QParamDoc(name = "region", description = "The ID of the region that the player must leave.", required = true)
    private QRegion region;

    @Override
    public void check(ActiveObjective active, QRegionLeaveEvent e) {
        if (!conditions(e.getPlayer())) return;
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
                    "Region " + cfg.getString("region") + " does not exist, so nobody can leave it.", "Create it with /q region or correct the id."));
        }
    }

    @Override
    public List<ContentValidator<ComponentNode>> contentValidators() {
        return List.of(ComponentValidators.regionReference("region"));
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("en=Leave region " + (region != null ? region.getId() : "a region") + "; de=Verlasse Region " + (region != null ? region.getId() : "eine Region"));
    }

    @Override
    public Class<QRegionLeaveEvent> getEventType() {
        return QRegionLeaveEvent.class;
    }
}