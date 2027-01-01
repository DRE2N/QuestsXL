package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.script.QLocation;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.script.VariableProvider;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.translation.GlobalTranslator;
import de.erethon.questsxl.livingworld.EventParticipationProfile.Signal;
import de.erethon.questsxl.livingworld.QEvent;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitTask;
import de.erethon.questsxl.runtime.RuntimeStateSpec;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import de.erethon.spellbook.spells.vfx.PlainParticles;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillVfx;

@QLoadableDoc(
        value = "block_interact",
        description = "This objective is completed when a player interacts with a block at the specified location. Can be cancelled. Optionally requires the player to look at the block for a set number of seconds; progress drains when they look away.",
        shortExample = "block_interact: x=64; y=64; z=64; world=world",
        longExample = {
                "block_interact:",
                "  x: 64",
                "  y: 64",
                "  z: 64",
                "  world: world",
                "  holdTime: 10",
                "  holdTitle: en=Defusing...; de=Entschärfe..."
        }
)
public class BlockInteractObjective extends QBaseObjective<PlayerInteractEvent> implements VariableProvider {

    @QParamDoc(name = "location", description = "The location of the block that the player must interact with. QLocation", required = true)
    private QLocation location;

    @QParamDoc(name = "guide", description = "Whether the content guide and the minimap lead players here. Turn this off if finding the block is part of the challenge", def = "true")
    private boolean guide;

    @QParamDoc(name = "holdTime", description = "Seconds the player must continuously look at the block. Progress drains when they look away. 0 = instant (default).")
    private int holdTime = 0;

    @QParamDoc(name = "highlight", description = "Show a particle above the target block while the event objective is active.")
    private boolean highlight;

    @QParamDoc(name = "holdTitle", description = "Title shown above the progress bar subtitle while holding. Supports QTranslatable format.")
    private QTranslatable holdTitle;

    private static final RuntimeStateSpec<BlockInteractState> STATE = RuntimeStateSpec.activation(
            "block-interact", ignored -> new BlockInteractState());

    private static final TextColor FILLED_COLOR = TextColor.fromCSSHexString("#00aa00");
    private static final TextColor EMPTY_COLOR  = TextColor.fromCSSHexString("#404040");
    private static final Title.Times TITLE_TIMES =
            Title.Times.times(Duration.ZERO, Duration.ofMillis(200), Duration.ofMillis(400));
    private static final int BAR_WIDTH = 20;

    private static final class HoldState {
        private BukkitTask task;
        private final Player player;
        private int ticks;

        private HoldState(Player player) {
            this.player = player;
        }

        void cancel() {
            player.resetTitle();
            if (task != null && !task.isCancelled()) task.cancel();
        }
    }

    private static final class BlockInteractState {
        private final Map<UUID, HoldState> holds = new HashMap<>();
        private int lastBlockX;
        private int lastBlockY;
        private int lastBlockZ;
    }

    @Override
    public void check(ActiveObjective active, PlayerInteractEvent e) {
        if (e.getClickedBlock() == null) return;
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (active.getHolder() instanceof QEvent event
                && (e.getAction() != Action.RIGHT_CLICK_BLOCK
                    || !event.acceptsSignalFrom(plugin.getDatabaseManager().getCurrentPlayer(e.getPlayer())))) return;
        Location blockLoc = location.get(e.getClickedBlock().getLocation());
        if (!sameBlock(blockLoc, e.getClickedBlock().getLocation())) return;
        // Last, as failing them can have actions that only belong to this block.
        if (!conditions(e.getPlayer())) return;

        if (shouldCancelEvent) e.setCancelled(true);

        BlockInteractState state = active.state(STATE);
        state.lastBlockX = blockLoc.getBlockX();
        state.lastBlockY = blockLoc.getBlockY();
        state.lastBlockZ = blockLoc.getBlockZ();

        if (holdTime <= 0) {
            checkCompletion(active, this, plugin.getDatabaseManager().getCurrentPlayer(e.getPlayer()), Signal.INTERACTION, null);
            return;
        }

        Player player = e.getPlayer();
        Map<UUID, HoldState> holds = state.holds;
        if (holds.containsKey(player.getUniqueId())) return;

        var qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        Component titleComponent = holdTitle != null
                ? GlobalTranslator.render(holdTitle.get(), player.locale())
                : Component.empty();
        titleComponent = titleComponent.shadowColor(ShadowColor.none());
        int totalTicks = holdTime * 20;
        Component finalTitleComponent = titleComponent;
        HoldState hold = new HoldState(player);
        hold.task = active.getRuntimeScope().repeating(() -> {
                if (!player.isOnline()
                        || player.getLocation().getWorld() != blockLoc.getWorld()
                        || player.getLocation().distanceSquared(blockLoc) > 16.0) {
                    holds.remove(player.getUniqueId());
                    player.resetTitle();
                    hold.cancel();
                    return;
                }

                Block target = player.getTargetBlockExact(5);
                boolean isLooking = target != null
                        && target.getX() == blockLoc.getBlockX()
                        && target.getY() == blockLoc.getBlockY()
                        && target.getZ() == blockLoc.getBlockZ();

                hold.ticks = isLooking ? Math.min(hold.ticks + 1, totalTicks) : Math.max(hold.ticks - 1, 0);

                int filled = (int) ((double) hold.ticks / totalTicks * BAR_WIDTH);
                Component filledSegment = Component.text(" ").color(FILLED_COLOR).decorate(TextDecoration.STRIKETHROUGH).shadowColor(ShadowColor.none());
                Component emptySegment  = Component.text(" ").color(EMPTY_COLOR).decorate(TextDecoration.STRIKETHROUGH).shadowColor(ShadowColor.none());
                Component bar = Component.empty();
                for (int i = 0; i < BAR_WIDTH; i++) {
                    bar = bar.append(i < filled ? filledSegment : emptySegment);
                }
                player.showTitle(Title.title(finalTitleComponent, bar, TITLE_TIMES));

                if (hold.ticks >= totalTicks) {
                    holds.remove(player.getUniqueId());
                    player.resetTitle();
                    hold.cancel();
                    checkCompletion(active, BlockInteractObjective.this, qPlayer, Signal.INTERACTION, null);
                }
        }, 1L, 1L);
        holds.put(player.getUniqueId(), hold);
    }

    static boolean sameBlock(Location expected, Location actual) {
        return Objects.equals(expected.getWorld(), actual.getWorld())
                && expected.getBlockX() == actual.getBlockX()
                && expected.getBlockY() == actual.getBlockY()
                && expected.getBlockZ() == actual.getBlockZ();
    }

    @Override
    public void onStart(ActiveObjective active) {
        if (!highlight || !(active.getHolder() instanceof QEvent event)) return;
        active.getRuntimeScope().repeating(() -> {
            Location marker = location.get(event.getLocation()).toBlockLocation().add(0.5, 1.15, 0.5);
            for (var participant : event.getPlayersInRange()) {
                if (event.acceptsSignalFrom(participant)) {
                    highlight(participant.getPlayer(), marker);
                }
            }
        }, 1L, 20L);
    }

    private static void highlight(Player viewer, Location marker) {
        if (PlainParticles.wantedBy(viewer)) {
            viewer.spawnParticle(Particle.END_ROD, marker, 3, 0.2, 0.27, 0.2, 0.01);
            return;
        }
        ItemDisplay star = SkillModel.spawn(SkillLook.painted(null), marker, "hierophant", "star", 0.45f);
        SkillVfx.showOnlyTo(star, viewer);
        SkillVfx.removeAfter(star, 20);
    }

    @Override
    public void onStop(ActiveObjective active) {
        active.state(STATE).holds.values().forEach(HoldState::cancel);
    }

    @Override
    public Map<String, QVariable> provideVariables(Quester quester) {
        ActiveObjective active = quester instanceof de.erethon.questsxl.common.ObjectiveHolder holder
                ? holder.findObjective(this) : null;
        BlockInteractState state = active == null ? new BlockInteractState() : active.state(STATE);
        Map<String, QVariable> vars = new HashMap<>();
        vars.put("block_x", new QVariable(state.lastBlockX));
        vars.put("block_y", new QVariable(state.lastBlockY));
        vars.put("block_z", new QVariable(state.lastBlockZ));
        return vars;
    }

    @Override
    public QLocation guideLocation() {
        return guide ? location : null;
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        location = cfg.getQLocation("location");
        guide = cfg.getBoolean("guide", true);
        holdTime = cfg.getInt("holdTime", 0);
        highlight = cfg.getBoolean("highlight");
        if (cfg.contains("holdTitle")) {
            holdTitle = QTranslatable.fromString(cfg.getString("holdTitle"));
        }
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        String place = location != null && location.isFixed()
                ? " (" + Math.round(location.getX()) + ", " + Math.round(location.getY()) + ", " + Math.round(location.getZ()) + ")" : "";
        if (holdTime > 0) {
            return QTranslatable.fromString("en=Hold the block for " + holdTime + "s" + place
                    + "; de=Halte den Block " + holdTime + "s lang" + place);
        }
        return QTranslatable.fromString("en=Interact with the block" + place + "; de=Interagiere mit dem Block" + place);
    }

    @Override
    public Class<PlayerInteractEvent> getEventType() {
        return PlayerInteractEvent.class;
    }
}
