package de.erethon.questsxl.component.condition;

import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;

@QLoadableDoc(
        value = "velocity",
        description = "This condition is successful if the player's velocity is greater than the specified values.",
        shortExample = "velocity: x=0.3",
        longExample = {
                "velocity:",
                "  x: 0.5",
                "  y: 0.5",
                "  z: 0.5"
        }
)
public class VelocityCondition extends QBaseCondition {

    @QParamDoc(name = "x", description = "The minimum velocity in the x direction.", def = "0")
    private double x;
    @QParamDoc(name = "y", description = "The minimum velocity in the y direction.", def = "0")
    private double y;
    @QParamDoc(name = "z", description = "The minimum velocity in the z direction.", def = "0")
    private double z;

    @Override
    public boolean checkInternal(Quester quester) {
        if (quester instanceof QPlayer player) {
            Player p = player.getPlayer();
            double velocityX = p.getVelocity().getX();
            double velocityY = p.getVelocity().getY();
            double velocityZ = p.getVelocity().getZ();
            publishVariables(Map.of(
                    "velocity_x", new QVariable(velocityX),
                    "velocity_y", new QVariable(velocityY),
                    "velocity_z", new QVariable(velocityZ)));
            if (Math.abs(velocityX) >= x && Math.abs(velocityY) >= y && Math.abs(velocityZ) >= z) {
                return success(quester);
            }
        }
        return fail(quester);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        x = cfg.getDouble("x", 0);
        y = cfg.getDouble("y", 0);
        z = cfg.getDouble("z", 0);
    }
}
