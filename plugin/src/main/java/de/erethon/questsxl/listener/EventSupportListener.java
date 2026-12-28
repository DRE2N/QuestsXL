package de.erethon.questsxl.listener;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.spellbook.combat.CombatSourceContext;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityRegainHealthEvent;

/** Lets events know who heals whom, so that healers take part in them. */
public final class EventSupportListener implements Listener {

    private final QuestsXL plugin;

    public EventSupportListener(QuestsXL plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeal(EntityRegainHealthEvent event) {
        CombatSourceContext.Source source = CombatSourceContext.current();
        if (!(event.getEntity() instanceof Player target) || source == null || !(source.actor() instanceof Player actor) || actor.equals(target)
                || event.getAmount() <= 0 || target.getHealth() >= target.getMaxHealth() || plugin.getEventManager() == null) return;
        QPlayer healer = plugin.getDatabaseManager().getCurrentPlayer(actor), healed = plugin.getDatabaseManager().getCurrentPlayer(target);
        if (healer == null || healed == null) return;
        for (QEvent running : plugin.getEventManager().getActiveEvents()) running.creditSupport(healer, healed);
    }
}
