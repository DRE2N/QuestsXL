package de.erethon.questsxl.component.objective;

import de.erethon.hephaestus.items.HItemStack;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.CraftItemEvent;

import java.util.Map;

@QLoadableDoc(
        value = "craft",
        description = "An item needs to be crafted to complete this objective. Supports both vanilla crafting as well as JobsXL crafting. If both are set, both can be used to complete the objective.",
        shortExample = "craft: jxl_item=fancy_sword",
        longExample = {
                "craft:",
                "  item: 'erethon:fancy_sword' # Needs to be quoted due to the colon."
        }
)
public class ItemCraftObjective extends QBaseObjective<CraftItemEvent> {

    @QParamDoc(name = "item", description = "The key of the item that needs to be crafted. Hephaestus. Same as in /give")
    private NamespacedKey id;

    @Override
    public void check(ActiveObjective active, CraftItemEvent e) {
        Player player = (Player) e.getWhoClicked();
        var eventPlayer = getRelevantPlayer(active, player);
        if (eventPlayer == null) return;
        HItemStack item = plugin.getItemLibrary().get(e.getRecipe().getResult());
        if (item != null && item.getItem() != null && conditions(eventPlayer, eventPlayer) && item.getItem().getKey().equals(id)) {
            setRuntimeVariables(active, Map.of(
                    "progress", new QVariable(active.getProgress() + 1),
                    "goal", new QVariable(progressGoal)));
            checkCompletion(active, this, eventPlayer);
        }
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        id = NamespacedKey.fromString(cfg.getString("item"));
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("en=Craft item; de=Stelle Item her");
    }

    @Override
    public Class<CraftItemEvent> getEventType() {
        return CraftItemEvent.class;
    }
}
