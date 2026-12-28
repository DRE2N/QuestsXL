package de.erethon.questsxl.component.condition;

import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.script.QLocation;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;

import java.util.Map;

@QLoadableDoc(
        value = "location",
        description = "Checks if the player is within a certain range of a location.",
        shortExample = "location:\n  type: location\n  location:\n    x: 192\n    y: 64\n    z: 20\n  range: 10",
        longExample = {
                "location:",
                "  type: location",
                "  location:",
                "    x: 192",
                "    y: 64",
                "    z: 20",
                "  range: 10"
        }
)
public class LocationCondition extends QBaseCondition {

    @QParamDoc(name = "location", description = "The location the player has to be in range of. QLocation", required = true)
    private QLocation location;
    @QParamDoc(name = "range", description = "The radius the player has to be in.", def = "1")
    private double radius;

    @Override
    public boolean checkInternal(Quester quester) {
        double distance = quester.getLocation().distance(location.get(quester.getLocation()));
        publishVariables(Map.of("distance", new QVariable(distance)));
        if (distance <= radius) {
            return success(quester);
        }
        return fail(quester);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        location = cfg.getQLocation("location");
        radius = cfg.getDouble("range", cfg.getDouble("radius", 1)); // Older content says radius
        if (radius <= 0) {
            throw new RuntimeException("The location condition in " + cfg.getName() + " needs a range above 0.");
        }
    }

}
