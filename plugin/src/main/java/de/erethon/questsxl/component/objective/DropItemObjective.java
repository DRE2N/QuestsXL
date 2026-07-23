package de.erethon.questsxl.component.objective;

import de.erethon.hephaestus.items.HItem;
import de.erethon.hephaestus.items.HItemLibrary;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.error.FriendlyError;
import net.minecraft.resources.Identifier;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerDropItemEvent;

@QLoadableDoc(
        value = "drop_item",
        description = "Drop an item to complete this objective. Can be cancelled.",
        shortExample = "drop_item: item=erethon:fancy_sword",
        longExample = {
                "drop_item:",
                "  item: 'erethon:fancy_sword' # Needs to be quoted due to the colon.",
                "  remove: true"
        }
)
public class DropItemObjective extends QBaseObjective<PlayerDropItemEvent> implements de.erethon.questsxl.content.ComponentValidationContributor {
    private final HItemLibrary itemLibrary = QuestsXL.get().getItemLibrary();

    @QParamDoc(name = "item", description = "The key of the item that needs to be dropped. Same as in /give", required = true)
    private Identifier itemID;
    @QParamDoc(name = "remove", description = "If true, the item will be removed when dropped", def = "false")
    private boolean removeItem = false;

    @Override
    public void check(ActiveObjective active, PlayerDropItemEvent e) {
        HItem item = itemLibrary.get(e.getItemDrop().getItemStack()).getItem();
        if (item == null) return;
        if (item.getKey().equals(itemID)) {
            if (!conditions(e.getPlayer())) return;
            if (shouldCancelEvent) e.setCancelled(true);
            if (removeItem) e.getItemDrop().remove();
            complete(active.getHolder(), this, plugin.getDatabaseManager().getCurrentPlayer(e.getPlayer()));
        }
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        itemID = Identifier.parse(cfg.getString("item"));
        removeItem = cfg.getBoolean("remove", false);
        if (itemID == null || itemLibrary.get(itemID) == null) {
            QuestsXL.get().addRuntimeError(new FriendlyError(id(), "Invalid item ID in drop_item objective"));
        }
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("en=Drop Item; de=Droppe Item");
    }

    @Override
    public Class<PlayerDropItemEvent> getEventType() {
        return PlayerDropItemEvent.class;
    }

    @Override
    public java.util.List<de.erethon.questsxl.content.ContentValidator<de.erethon.questsxl.content.ComponentNode>> contentValidators() {
        return java.util.List.of(de.erethon.questsxl.content.ComponentValidators.itemReferences("item", false));
    }
}
