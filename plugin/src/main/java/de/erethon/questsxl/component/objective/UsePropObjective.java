package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.script.QLocation;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.livingworld.EventParticipationProfile.Signal;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.runtime.RuntimeStateSpec;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@QLoadableDoc(
        value = "use_prop",
        contexts = "events",
        description = "Shows a block that is not part of the world and is completed when someone right-clicks it, optionally for some seconds. The block disappears with the objective. Use it for things to repair, search or open at generated places.",
        shortExample = "<YAML section required>",
        longExample = {
                "chest:",
                "  type: use_prop",
                "  block: chest",
                "  holdTime: 4",
                "  holdTitle: en=Searching...; de=Durchsuche...",
                "  location:",
                "    x: 64",
                "    y: 64",
                "    z: 64"
        }
)
public class UsePropObjective extends QBaseObjective<PlayerInteractEntityEvent> {

    private static final int REACH = 5;
    private static final int BAR_WIDTH = 20;
    private static final int CHECK_TICKS = 20;
    private static final Title.Times TIMES = Title.Times.times(Duration.ZERO, Duration.ofMillis(300), Duration.ofMillis(300));
    private static final RuntimeStateSpec<State> STATE = RuntimeStateSpec.activation("use-prop", ignored -> new State());

    @QParamDoc(name = "location", description = "Where the block stands. QLocation", required = true)
    private QLocation location;
    @QParamDoc(name = "block", description = "The block to show", def = "barrel")
    private Material block;
    @QParamDoc(name = "size", description = "How large the block is, from 0.25 to 3", def = "1")
    private double size;
    @QParamDoc(name = "holdTime", description = "Seconds a player has to stay and look at it. 0 is at once", def = "0")
    private int holdTime;
    @QParamDoc(name = "holdTitle", description = "Shown above the progress bar. Supports QTranslatable format.")
    private QTranslatable holdTitle;
    @QParamDoc(name = "guide", description = "Whether the content guide and the minimap lead players here", def = "true")
    private boolean guide;

    private static final class State {
        private BlockDisplay display;
        private Interaction area;
        private final Map<UUID, Integer> holding = new HashMap<>();

        private void remove() {
            if (display != null) display.remove();
            if (area != null) area.remove();
            display = null;
            area = null;
        }
    }

    @Override
    public Optional<RuntimeStateSpec<State>> runtimeStateSpec() {
        return Optional.of(STATE);
    }

    @Override
    public void onStart(ActiveObjective active) {
        if (!(active.getHolder() instanceof QEvent event)) throw new IllegalArgumentException("use_prop belongs to an event.");
        State state = active.state(STATE);
        // The entities are not saved, so they are gone after their chunk was unloaded.
        active.getRuntimeScope().repeating(() -> {
            Location point = location.get(event.getLocation()).toBlockLocation().add(0.5, 0, 0.5);
            if (!point.isChunkLoaded()) return;
            if (state.display == null || !state.display.isValid() || !state.area.isValid()) {
                state.remove();
                show(state, point);
            }
            point.getWorld().spawnParticle(Particle.WAX_ON, point.add(0, size + 0.3, 0), 3, 0.25, 0.15, 0.25, 0);
        }, 1, CHECK_TICKS);
    }

    private void show(State state, Location point) {
        point.setYaw(0);
        point.setPitch(0);
        float scale = (float) size;
        state.display = point.getWorld().spawn(point, BlockDisplay.class, display -> {
            display.setPersistent(false);
            display.setBlock(block.createBlockData());
            display.setTransformation(new Transformation(new Vector3f(-scale / 2, 0, -scale / 2), new AxisAngle4f(), new Vector3f(scale), new AxisAngle4f()));
        });
        state.area = point.getWorld().spawn(point, Interaction.class, area -> {
            area.setPersistent(false);
            area.setInteractionWidth(scale + 0.1f);
            area.setInteractionHeight(scale + 0.1f);
            area.setResponsive(true);
        });
    }

    @Override
    public void onStop(ActiveObjective active) {
        active.state(STATE).remove();
    }

    @Override
    public void check(ActiveObjective active, PlayerInteractEntityEvent e) {
        State state = active.state(STATE);
        Player player = e.getPlayer();
        if (e.getHand() != EquipmentSlot.HAND || state.area == null || !state.area.equals(e.getRightClicked()) || !conditions(player)) return;
        if (!(active.getHolder() instanceof QEvent event)) return;
        QPlayer character = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (!event.acceptsSignalFrom(character)) return;
        e.setCancelled(true);
        if (holdTime <= 0) {
            checkCompletion(active, this, character, Signal.INTERACTION, null);
            return;
        }
        if (state.holding.putIfAbsent(player.getUniqueId(), 0) == null) hold(active, state, player, character);
    }

    private void hold(ActiveObjective active, State state, Player player, QPlayer character) {
        active.getRuntimeScope().later(() -> {
            Integer ticks = state.holding.get(player.getUniqueId());
            if (ticks == null) return;
            if (!player.isOnline() || player.isDead() || !looksAt(player, state.area)) {
                state.holding.remove(player.getUniqueId());
                player.clearTitle();
                return;
            }
            int now = ticks + 2;
            state.holding.put(player.getUniqueId(), now);
            int filled = Math.min(BAR_WIDTH, now * BAR_WIDTH / (holdTime * 20));
            Component bar = Component.text(" ".repeat(filled), NamedTextColor.GREEN, TextDecoration.STRIKETHROUGH)
                    .append(Component.text(" ".repeat(BAR_WIDTH - filled), NamedTextColor.DARK_GRAY, TextDecoration.STRIKETHROUGH));
            Component title = holdTitle == null ? Component.empty() : GlobalTranslator.render(holdTitle.get(), player.locale());
            player.showTitle(Title.title(title, bar, TIMES));
            if (now < holdTime * 20) {
                hold(active, state, player, character);
                return;
            }
            state.holding.remove(player.getUniqueId());
            player.clearTitle();
            checkCompletion(active, this, character, Signal.INTERACTION, null);
        }, 2);
    }

    private static boolean looksAt(Player player, Entity area) {
        if (area == null || !area.isValid() || !player.getWorld().equals(area.getWorld())) return false;
        Location eye = player.getEyeLocation();
        // A little larger, so that nobody has to hold perfectly still.
        return area.getBoundingBox().expand(0.4).rayTrace(eye.toVector(), eye.getDirection(), REACH) != null;
    }

    @Override
    public QLocation guideLocation() {
        return guide ? location : null;
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        location = cfg.getQLocation("location");
        if (location == null) throw new IllegalArgumentException("use_prop needs a location.");
        String name = cfg.getString("block", "barrel");
        block = Material.matchMaterial(name);
        if (block == null || !block.isBlock() || block.isAir()) throw new IllegalArgumentException(name + " is not a block.");
        size = cfg.getDouble("size", 1);
        if (size < 0.25 || size > 3) throw new IllegalArgumentException("size must be between 0.25 and 3.");
        holdTime = cfg.getInt("holdTime", 0);
        if (holdTime < 0 || holdTime > 60) throw new IllegalArgumentException("holdTime must be between 0 and 60 seconds.");
        holdTitle = cfg.contains("holdTitle") ? QTranslatable.fromString(cfg.getString("holdTitle")) : null;
        guide = cfg.getBoolean("guide", true);
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("en=Use the marked object; de=Benutze das markierte Objekt");
    }

    @Override
    public Class<PlayerInteractEntityEvent> getEventType() {
        return PlayerInteractEntityEvent.class;
    }
}
