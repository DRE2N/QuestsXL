package de.erethon.questsxl.component.objective;

import de.erethon.hephaestus.blocks.HBlockLibrary;
import de.erethon.hephaestus.items.HItem;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.player.QPlayer;
import net.minecraft.resources.Identifier;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@QLoadableDoc(
        value = "break_block",
        description = "Completed when a specific block is broken.",
        shortExample = "break_block: block=erethon:fancy_block,minecraft:stone,minecraft:dirt",
        longExample = {
                "break_block:",
                "  block: 'erethon:fancy_block,minecraft:stone'",
                "  allowPlayerPlaced: false"
        }
)
public class BreakBlockObjective extends QBaseObjective<BlockBreakEvent> {

    private final HBlockLibrary blockLibrary = plugin.getBlockLibrary();

    @QParamDoc(name = "block", description = "The Hephaestus ID(s) of the block(s) that need to be broken (comma-separated for multiple types).", required = true)
    private final Set<Identifier> blockIds = new HashSet<>();

    @QParamDoc(name = "allowPlayerPlaced", description = "Whether blocks placed by players may count toward this objective. Fully grown crops always count, even if a player planted them.", def = "false")
    private boolean allowPlayerPlaced;

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        String blockText = blockIds.isEmpty() ? "blocks" : String.join(", ", blockIds.stream().map(Identifier::toString).toArray(String[]::new));
        return QTranslatable.fromString("de=Baue " + blockText + " ab; en=Break " + blockText);
    }

    @Override
    public Class<BlockBreakEvent> getEventType() {
        return BlockBreakEvent.class;
    }

    @Override
    public void check(ActiveObjective activeObjective, BlockBreakEvent event) {
        QPlayer eventPlayer = getRelevantPlayer(activeObjective, event.getPlayer());
        if (eventPlayer == null || !conditions(eventPlayer, eventPlayer)) {
            return;
        }
        if (blockIds.isEmpty()) {
            return;
        }
        if (!allowPlayerPlaced && plugin.getPlayerPlacedBlockTracker().isPlayerPlaced(event.getBlock())
                && !isRipeCrop(event.getBlock().getBlockData())) {
            return;
        }

        // Try to resolve the block as a custom Hephaestus block first,
        // fall back to the vanilla material's namespaced key for plain vanilla blocks.
        Identifier blockKey;
        HItem item = blockLibrary.getItem(event.getBlock().getBlockData());
        if (item != null) {
            blockKey = item.getKey();
        } else {
            NamespacedKey nk = event.getBlock().getType().getKey();
            blockKey = Identifier.parse(nk.getNamespace() + ":" + nk.getKey());
        }

        if (blockIds.contains(blockKey)) {
            setRuntimeVariables(activeObjective, Map.of(
                    "progress", new QVariable(activeObjective.getProgress() + 1),
                    "goal", new QVariable(progressGoal)));
            checkCompletion(activeObjective, this, eventPlayer);
        }
    }

    /** Growing a crop takes the player's time, so a harvest is not a recycled block. */
    private static boolean isRipeCrop(BlockData data) {
        return data instanceof Ageable crop && isRipeCrop(data.getMaterial(), crop.getAge(), crop.getMaximumAge());
    }

    // For cacti, sugar cane or bamboo the age says nothing about ripeness, so those are not listed.
    static boolean isRipeCrop(Material material, int age, int maximumAge) {
        return switch (material) {
            case WHEAT, CARROTS, POTATOES, BEETROOTS, NETHER_WART, COCOA, SWEET_BERRY_BUSH -> age >= maximumAge;
            default -> false;
        };
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        String[] configuredBlocks = cfg.getStringArray("block", new String[0]);
        allowPlayerPlaced = cfg.getBoolean("allowPlayerPlaced", false);
        if (configuredBlocks.length == 0) {
            return;
        }

        for (String block : configuredBlocks) {
            String trimmed = block.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                blockIds.add(Identifier.parse(trimmed));
            } catch (Exception e) {
                // Handle invalid resource location format
            }
        }
    }
}
