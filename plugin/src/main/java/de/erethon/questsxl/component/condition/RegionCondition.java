package de.erethon.questsxl.component.condition;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.content.ComponentNode;
import de.erethon.questsxl.content.ComponentValidationContributor;
import de.erethon.questsxl.content.ComponentValidators;
import de.erethon.questsxl.content.ContentValidator;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.livingworld.region.QRegion;

import java.util.List;
import java.util.Map;

@QLoadableDoc(
        value = "region",
        description = "Checks if the player is in a certain region. QXL-Region, not Faction-Region!",
        shortExample = "region: region=region_id",
        longExample = {
                "region:",
                "  region: region_id",
        }
)
public class RegionCondition extends QBaseCondition implements ComponentValidationContributor {

    @QParamDoc(name = "region", description = "The ID of the region.", required = true)
    String regionId;

    @Override
    public boolean checkInternal(Quester quester) {
        if (!(quester instanceof QPlayer player)) {
            return fail(quester);
        }
        QRegion region = QuestsXL.get().getRegionManager().getByID(regionId);
        if (region == null) return fail(quester);
        publishVariables(Map.of("region_id", new QVariable(region.getId())));
        if (player.isInRegion(region)) {
            return success(player);
        }
        return fail(player);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        regionId = cfg.getString("region");
    }

    @Override
    public List<ContentValidator<ComponentNode>> contentValidators() {
        return List.of(ComponentValidators.regionReference("region"));
    }

}
