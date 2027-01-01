package de.erethon.questsxl.livingworld.respawn;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.player.QPlayer;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import de.erethon.spellbook.spells.vfx.PlainParticles;

/**
 * The stones that stand at the waypoints. All players share one set of displays for each stone, and see its light only
 * once they have found it. The light is an animated texture and the client turns the ring, so a stone costs the server
 * nearly nothing, no matter how many players look at it.
 *
 * <p>The models come from plugin/tools/waystone_pack.py, which also has the centres and the scale.
 */
public final class WaypointDisplays {

    private static final int CHECK_TICKS = 20;
    private static final int TURN_CHECKS = 2;
    private static final float TURN = (float) Math.toRadians(24);
    /** A little longer than the time until the next turn, so that the ring never stands still. */
    private static final int TURN_TICKS = CHECK_TICKS * TURN_CHECKS + 2;
    private static final float SCALE = 2;
    private static final float STONE_CENTRE = 44 / 16f;
    private static final float RING_CENTRE = 79 / 16f;
    private static final float VIEW_RANGE = 1.5f;
    // What players click to travel. Wide enough to reach from the steps around the stone
    private static final float AREA_WIDTH = 2;
    private static final float AREA_HEIGHT = 4.5f;
    private static final Quaternionf TILT = new Quaternionf().rotationXYZ((float) Math.toRadians(-9), 0, (float) Math.toRadians(6));
    // When the parts light up after a player has found the stone
    private static final int ROSE_TICKS = 4;
    private static final int RUNES_TICKS = 16;
    private static final int RING_TICKS = 30;
    private static final Particle.DustOptions SPARK = new Particle.DustOptions(Color.fromRGB(0xFFC247), 0.9f);

    private record Stone(ItemDisplay stone, ItemDisplay ember, ItemDisplay rose, ItemDisplay runes, ItemDisplay ring, Interaction area) {

        List<Entity> parts() {
            return List.of(stone, ember, rose, runes, ring, area);
        }

        boolean isValid() {
            for (Entity part : parts()) {
                if (!part.isValid()) return false;
            }
            return true;
        }
    }

    private final QuestsXL plugin;
    private final BukkitTask task;
    private final Map<RespawnPoint, Stone> stones = new HashMap<>();
    /** Rings that rise for a single player. */
    private final Set<Entity> rising = new HashSet<>();
    private int checks;
    private float turn;

    public WaypointDisplays(QuestsXL plugin) {
        this.plugin = plugin;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::check, 1, CHECK_TICKS);
    }

    public void shutdown() {
        task.cancel();
        stones.values().forEach(stone -> stone.parts().forEach(Entity::remove));
        stones.clear();
        rising.forEach(Entity::remove);
        rising.clear();
    }

    /** Displays are gone when their chunk unloads, so this puts them back once it is there again. */
    private void check() {
        boolean turns = checks++ % TURN_CHECKS == 0;
        if (turns) turn += TURN;
        for (RespawnPoint point : plugin.getRespawnPointManager().getRespawnPoints()) {
            Location location = point.location();
            if (location == null || location.getWorld() == null) continue;
            Stone stone = stones.get(point);
            if (stone != null && stone.isValid()) {
                if (turns) turnRing(stone.ring(), TURN_TICKS);
                continue;
            }
            remove(point);
            if (!location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) continue;
            Stone placed = place(point);
            stones.put(point, placed);
            for (Player player : Bukkit.getOnlinePlayers()) show(player, point, placed);
        }
    }

    public void remove(RespawnPoint point) {
        Stone stone = stones.remove(point);
        if (stone != null) stone.parts().forEach(Entity::remove);
    }

    /** The waypoint whose stone this is, null for any other entity. */
    public @Nullable RespawnPoint pointAt(Entity clicked) {
        if (!(clicked instanceof Interaction)) return null;
        for (Map.Entry<RespawnPoint, Stone> stone : stones.entrySet()) {
            if (stone.getValue().area().equals(clicked)) return stone.getKey();
        }
        return null;
    }

    /** Call it when a player has found or lost waypoints, or when their character has changed. */
    public void refresh(Player player) {
        stones.forEach((point, stone) -> show(player, point, stone));
    }

    /** Waypoints that belong to a quest come and go with it. */
    public void refreshQuestPoints(Player player) {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, () -> refreshQuestPoints(player));
            return;
        }
        stones.forEach((point, stone) -> {
            if (point.getUnlockMode() == RespawnPointUnlockMode.QUEST) show(player, point, stone);
        });
    }

    private void show(Player player, RespawnPoint point, Stone stone) {
        QPlayer character = plugin.getDatabaseManager().getCachedCurrentPlayer(player);
        boolean known = character != null && character.isDataLoaded();
        boolean visible = known && point.isVisibleTo(character);
        boolean lit = visible && point.isUnlockedFor(character);
        set(player, stone.stone(), visible || point.getUnlockMode() != RespawnPointUnlockMode.QUEST);
        set(player, stone.ember(), visible && !lit);
        set(player, stone.rose(), lit);
        set(player, stone.runes(), lit);
        set(player, stone.ring(), lit);
        // Nobody else, as it would only be in the way of their clicks
        set(player, stone.area(), lit);
    }

    private void set(Player player, Entity part, boolean shown) {
        if (player.canSee(part) == shown) return;
        if (shown) player.showEntity(plugin, part);
        else player.hideEntity(plugin, part);
    }

    /** The light runs from the rose up the stone, and only this player sees it. */
    public void light(Player player, RespawnPoint point) {
        Location location = point.location();
        if (location != null && location.getWorld() == player.getWorld()) {
            player.playSound(location, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, SoundCategory.PLAYERS, 0.7f, 1.3f);
        }
        Stone stone = stones.get(point);
        if (stone == null || !stone.isValid()) return;
        set(player, stone.ember(), false);
        World world = stone.stone().getWorld();
        Location base = base(point);
        ItemDisplay ring = spawn(base, "ring", 0.6f, 0.7f, 15);
        rising.add(ring);
        player.showEntity(plugin, ring);
        later(2, () -> pose(ring, RING_CENTRE, SCALE, 3, RING_TICKS - 2));
        for (int tick = ROSE_TICKS; tick < RING_TICKS; tick += 2) {
            Location height = base.clone().add(0, 0.6 + (RING_CENTRE - 0.6) * tick / RING_TICKS, 0);
            later(tick, () -> {
                if (PlainParticles.wantedBy(player)) player.spawnParticle(Particle.DUST, height, 3, 0.7, 0.1, 0.7, 0, SPARK);
            });
        }
        later(ROSE_TICKS, () -> lightPart(player, point, stone.rose()));
        later(RUNES_TICKS, () -> {
            lightPart(player, point, stone.runes());
            player.playSound(base, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.PLAYERS, 1, 1.2f);
        });
        later(RING_TICKS, () -> {
            rising.remove(ring);
            ring.remove();
            lightPart(player, point, stone.ring());
            lightPart(player, point, stone.area());
            if (player.getWorld() != world) return;
            player.playSound(base, Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 0.8f, 1.6f);
            if (PlainParticles.wantedBy(player)) player.spawnParticle(Particle.END_ROD, base.clone().add(0, RING_CENTRE, 0), 24, 0.5, 0.3, 0.5, 0.06);
        });
    }

    /** Things may have changed since the light began to run. */
    private void lightPart(Player player, RespawnPoint point, Entity part) {
        QPlayer character = plugin.getDatabaseManager().getCachedCurrentPlayer(player);
        if (part.isValid() && character != null && point.isUnlockedFor(character)) set(player, part, true);
    }

    private Stone place(RespawnPoint point) {
        Location base = base(point);
        ItemDisplay stone = spawn(base, "stone", STONE_CENTRE, SCALE, null);
        stone.setVisibleByDefault(point.getUnlockMode() != RespawnPointUnlockMode.QUEST);
        ItemDisplay ring = spawn(base, "ring", RING_CENTRE, SCALE, 15);
        turnRing(ring, 0);
        Interaction area = base.getWorld().spawn(base, Interaction.class, clicked -> {
            clicked.setPersistent(false);
            clicked.setVisibleByDefault(false);
            clicked.setInteractionWidth(AREA_WIDTH);
            clicked.setInteractionHeight(AREA_HEIGHT);
            clicked.setResponsive(true);
        });
        return new Stone(stone, spawn(base, "ember", STONE_CENTRE, SCALE, 15), spawn(base, "rose", STONE_CENTRE, SCALE, 15),
                spawn(base, "runes", STONE_CENTRE, SCALE, 15), ring, area);
    }

    /** Where the model stands, with the direction it looks to. */
    private static Location base(RespawnPoint point) {
        Location location = point.location();
        Location base = new Location(location.getWorld(), location.getBlockX() + 0.5, point.groundHeight(), location.getBlockZ() + 0.5);
        base.setYaw(location.getYaw());
        return base;
    }

    /** The display itself is in the free block above the steps, as it takes its light from there. */
    private static ItemDisplay spawn(Location base, String model, float centre, float scale, Integer light) {
        Location location = base.clone().add(0, RespawnPoint.MARKER_HEIGHT, 0);
        return location.getWorld().spawn(location, ItemDisplay.class, display -> {
            ItemStack item = new ItemStack(Material.PAPER);
            item.setData(DataComponentTypes.ITEM_MODEL, new NamespacedKey("questsxl", "waypoint/" + model));
            display.setItemStack(item);
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            display.setPersistent(false);
            display.setVisibleByDefault(false);
            display.setViewRange(VIEW_RANGE);
            if (light != null) display.setBrightness(new Display.Brightness(light, light));
            display.setTransformation(new Transformation(new Vector3f(0, centre - RespawnPoint.MARKER_HEIGHT, 0),
                    new Quaternionf(), new Vector3f(scale), new Quaternionf()));
        });
    }

    private void turnRing(ItemDisplay ring, int ticks) {
        pose(ring, RING_CENTRE, SCALE, turn, ticks);
    }

    /** The client moves the display there on its own. */
    private static void pose(ItemDisplay display, float centre, float scale, float turn, int ticks) {
        if (!display.isValid()) return;
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(ticks);
        display.setTransformation(new Transformation(new Vector3f(0, centre - RespawnPoint.MARKER_HEIGHT, 0),
                new Quaternionf(TILT).rotateY(turn), new Vector3f(scale), new Quaternionf()));
    }

    private void later(int ticks, Runnable action) {
        Bukkit.getScheduler().runTaskLater(plugin, action, ticks);
    }
}
