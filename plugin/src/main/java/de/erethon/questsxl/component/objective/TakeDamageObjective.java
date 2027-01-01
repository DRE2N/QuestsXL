package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.script.QTranslatable;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;

import java.util.Locale;

@QLoadableDoc(
        value = "take_damage",
        description = "This objective is completed when the player takes damage. Damage that was prevented does not count.",
        shortExample = "take_damage: cause=fall",
        longExample = {
                "take_damage:",
                "  cause: fall",
                "  minDamage: 4"
        }
)
public class TakeDamageObjective extends QBaseObjective<EntityDamageEvent> {

    @QParamDoc(name = "cause", description = "Only damage of this kind counts, for example `fall`, `entity_attack` or `fire`. Leave it out to count every kind.")
    private EntityDamageEvent.DamageCause cause;
    @QParamDoc(name = "minDamage", description = "The least damage a hit has to deal, after armor and resistance.", def = "0")
    private double minDamage = 0;

    @Override
    public void check(ActiveObjective active, EntityDamageEvent e) {
        // The listener also gets damage that something else has already prevented
        if (e.isCancelled() || !(e.getEntity() instanceof Player player)) return;
        if (cause != null && e.getCause() != cause) return;
        double damage = e.getFinalDamage();
        if (damage <= 0 || damage < minDamage) return;
        if (getRelevantPlayer(active, player) != null && conditions(player)) {
            if (shouldCancelEvent) e.setCancelled(true);
            checkCompletion(active, this, plugin.getDatabaseManager().getCurrentPlayer(player));
        }
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        String kind = cfg.getString("cause");
        cause = kind == null || kind.isBlank() ? null
                : EntityDamageEvent.DamageCause.valueOf(kind.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        minDamage = cfg.getDouble("minDamage", 0);
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("en=Take damage; de=Schaden nehmen");
    }

    @Override
    public Class<EntityDamageEvent> getEventType() {
        return EntityDamageEvent.class;
    }
}
