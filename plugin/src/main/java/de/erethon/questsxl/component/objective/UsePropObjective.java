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
import de.erethon.questsxl.scenery.PlacedScenery;
import de.erethon.questsxl.scenery.Scenery;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@QLoadableDoc(
        value = "use_prop",
        contexts = {"events", "quests"},
        description = "Shows something that is not part of the world and is completed when someone right-clicks it, optionally for some seconds. In a quest, only the player sees it. It disappears with the objective; use place_scenery in onComplete to leave something behind. Use it for things to repair, search or open at generated places.",
        shortExample = "<YAML section required>",
        longExample = {
                "chest:",
                "  type: use_prop",
                "  scenery: treasure",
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
    private static final Title.Times TIMES = Title.Times.times(Duration.ZERO, Duration.ofMillis(300), Duration.ofMillis(300));
    private static final RuntimeStateSpec<State> STATE = RuntimeStateSpec.activation("use-prop", ignored -> new State());

    @QParamDoc(name = "location", description = "Where the block stands. QLocation", required = true)
    private QLocation location;
    @QParamDoc(name = "scenery", description = "What to show. Easier to find than a single block. It can be a model or something the team has built in the game, see /q scenery", catalog = "qxl.scenery")
    private Scenery scenery;
    @QParamDoc(name = "block", description = "The block to show if there is no scenery", def = "barrel")
    private Material block;
    @QParamDoc(name = "size", description = "How large it is, from 0.25 to 10", def = "1")
    private double size;
    @QParamDoc(name = "rotation", description = "Where the front looks, in degrees from -180 to 180 like the F3 screen. Without it, every place has its own")
    private Double rotation;
    @QParamDoc(name = "animated", description = "Whether a model plays its animation. One called idle goes first", def = "false")
    private boolean animated;
    @QParamDoc(name = "holdTime", description = "Seconds a player has to stay and look at it. 0 is at once", def = "0")
    private int holdTime;
    @QParamDoc(name = "holdTitle", description = "Shown above the progress bar. Supports QTranslatable format.")
    private QTranslatable holdTitle;
    @QParamDoc(name = "guide", description = "Whether the content guide, an outline and a beam of light lead players here. Turn this off if finding it is part of the challenge", def = "true")
    private boolean guide;

    private static final class State {
        private PlacedScenery placed;
        private final Map<UUID, Integer> holding = new HashMap<>();
    }

    @Override
    public Optional<RuntimeStateSpec<State>> runtimeStateSpec() {
        return Optional.of(STATE);
    }

    @Override
    public void onStart(ActiveObjective active) {
        QEvent event = active.getHolder() instanceof QEvent holder ? holder : null;
        QPlayer owner = active.getHolder() instanceof QPlayer holder ? holder : null;
        if (event == null && owner == null) throw new IllegalArgumentException("use_prop belongs to an event or a quest.");
        Location point = location.get(event != null ? event.getLocation() : owner.getPlayer().getLocation());
        PlacedScenery placed = scenery == null ? PlacedScenery.of(event, point, block, size) : PlacedScenery.of(event, point, scenery, size);
        if (owner != null) placed.onlyFor(owner);
        active.state(STATE).placed = placed.turned(rotation).animated(animated).labelled(getDisplayText(null).get()).marked(guide).usable().start(active.getRuntimeScope());
    }

    @Override
    public void onResume(ActiveObjective active) {
        onStart(active);
    }

    @Override
    public void check(ActiveObjective active, PlayerInteractEntityEvent e) {
        State state = active.state(STATE);
        Player player = e.getPlayer();
        if (e.getHand() != EquipmentSlot.HAND || state.placed == null || !state.placed.isUsedBy(e.getRightClicked()) || !conditions(player)) return;
        QPlayer character = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (active.getHolder() instanceof QEvent event ? !event.acceptsSignalFrom(character) : active.getHolder() != character) return;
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
            if (!player.isOnline() || player.isDead() || !looksAt(player, state.placed.area())) {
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
        scenery = cfg.contains("scenery") ? Scenery.byName(cfg.getString("scenery")) : null;
        String name = cfg.getString("block", "barrel");
        block = Material.matchMaterial(name);
        if (block == null || !block.isBlock() || block.isAir()) throw new IllegalArgumentException(name + " is not a block.");
        size = cfg.getDouble("size", 1);
        if (size < 0.25 || size > 10) throw new IllegalArgumentException("size must be between 0.25 and 10.");
        rotation = cfg.contains("rotation") ? cfg.getDouble("rotation", 0) : null;
        animated = cfg.getBoolean("animated", false);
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
