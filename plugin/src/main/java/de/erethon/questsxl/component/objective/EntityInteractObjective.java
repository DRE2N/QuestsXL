package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractEntityEvent;

import java.util.HashMap;
import java.util.Map;

public class EntityInteractObjective extends QBaseObjective<PlayerInteractEntityEvent> {

    String mob;

    @Override
    public void check(ActiveObjective active, PlayerInteractEntityEvent e) {
        Player player = e.getPlayer();
        if (!conditions(player)) {
            return;
        }
        Entity entity = e.getRightClicked();
        if (!entity.getType().name().equalsIgnoreCase(mob)) {
            /* Needs rework for new Aether
            ActiveNPC activeNPC = plugin.getAether().getActiveCreatureManager().get(entity.getUniqueId());
            if (activeNPC == null || !activeNPC.getNpc().getID().equalsIgnoreCase(mob)) {
                return;
            }*/
            return;
        }
        setRuntimeVariables(active, Map.of(
                "entity_type", new QVariable(entity.getType().name()),
                "entity_name", new QVariable(entity.getName())));
        checkCompletion(active, this, plugin.getDatabaseManager().getCurrentPlayer(player));
    }

    /** Villagers and traders, but not every cow. */
    @Override
    protected boolean wantsClickOn(Entity entity) {
        return entity instanceof org.bukkit.entity.NPC && entity.getType().name().equalsIgnoreCase(mob);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        mob = cfg.getString("id");
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("en=Interact with " + mob + "; de=Interagiere mit " + mob);
    }

    @Override
    public Class<PlayerInteractEntityEvent> getEventType() {
        return PlayerInteractEntityEvent.class;
    }
}
