package de.erethon.questsxl.component.objective;

import de.erethon.hephaestus.items.HItemLibrary;
import de.erethon.hephaestus.items.HItemStack;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.content.ComponentNode;
import de.erethon.questsxl.content.ComponentValidationContributor;
import de.erethon.questsxl.content.ComponentValidators;
import de.erethon.questsxl.content.ContentValidator;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.player.QPlayer;
import net.minecraft.resources.Identifier;
import org.bukkit.Tag;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@QLoadableDoc(
        value = "catch_fish",
        description = "The player has to catch something with a fishing rod. Only the catch itself counts, so dropping and picking up a fish again does not.",
        shortExample = "catch_fish: goal=10",
        longExample = {
                "catch_fish:",
                "  item: 'minecraft:cod,minecraft:salmon' # Needs to be quoted due to the colon.",
                "  goal: 10"
        }
)
public class CatchFishObjective extends QBaseObjective<PlayerFishEvent> implements ComponentValidationContributor {

    private final HItemLibrary itemLibrary = plugin.getItemLibrary();

    @QParamDoc(name = "item", description = "What has to be caught. Any of them counts. Leave it empty for every kind of fish. Junk and treasure only count if they are chosen here.", catalog = "hephaestus.items", multiple = true)
    private final Set<Identifier> itemIDs = new HashSet<>();

    @Override
    public void check(ActiveObjective active, PlayerFishEvent event) {
        if (event.isCancelled() || event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!(event.getCaught() instanceof Item caught) || !counts(caught.getItemStack())) return;
        QPlayer player = getRelevantPlayer(active, event.getPlayer());
        if (player == null || !conditions(player, player)) return;
        setRuntimeVariables(active, Map.of(
                "progress", new QVariable(active.getProgress() + 1),
                "goal", new QVariable(progressGoal)));
        checkCompletion(active, this, player);
    }

    private boolean counts(ItemStack stack) {
        if (itemIDs.isEmpty()) return Tag.ITEMS_FISHES.isTagged(stack.getType());
        HItemStack item = itemLibrary.get(stack);
        return item != null && item.getItem() != null && itemIDs.contains(item.getItem().getKey());
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        for (String item : cfg.getStringArray("item", new String[0])) {
            if (item.isBlank()) continue;
            Identifier itemID = Identifier.tryParse(item.trim());
            if (itemID == null || itemLibrary.get(itemID) == null) {
                plugin.addRuntimeError(new FriendlyError(id(), "Invalid item ID in catch_fish objective: " + item));
            }
            // An unknown item stays in the list, as an empty one would accept every fish.
            itemIDs.add(itemID != null ? itemID : Identifier.fromNamespaceAndPath("questsxl", "invalid"));
        }
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("en=Catch fish; de=Angle Fische");
    }

    @Override
    public Class<PlayerFishEvent> getEventType() {
        return PlayerFishEvent.class;
    }

    @Override
    public List<ContentValidator<ComponentNode>> contentValidators() {
        return List.of(ComponentValidators.itemReferences("item", true));
    }
}
