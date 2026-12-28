package de.erethon.questsxl.scenery;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.runtime.RuntimeScope;
import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Scenery of an event at a place. It is not saved and comes back when its chunk is loaded again. */
public final class PlacedScenery {

    private static final int CHECK_TICKS = 20;
    private static final int LINGER_TICKS = 200;
    private static final int BEAM_HEIGHT = 16;
    /** Closer than this, the label and the outline are enough. */
    private static final double BEAM_FROM = 7;
    private static final Color MARK = Color.fromRGB(0xF0C878);
    private static final Particle.DustOptions BEAM = new Particle.DustOptions(MARK, 2.2f);

    private final QEvent event;
    private final Location point;
    private final List<Scenery.Part> parts;
    private final double width;
    private final double height;
    private final double scale;
    private Component label;
    private boolean marked;
    private boolean usable;
    private boolean lingering;

    private final List<Entity> entities = new ArrayList<>();
    private Interaction area;

    private PlacedScenery(QEvent event, Location point, List<Scenery.Part> parts, double width, double height, double scale) {
        this.event = event;
        this.point = point.toBlockLocation().add(0.5, 0, 0.5);
        this.point.setPitch(0);
        // Always the same way at the same place, also after its chunk was unloaded.
        this.point.setYaw(Math.floorMod(point.getBlockX() * 31 + point.getBlockZ() * 17, 8) * 45);
        this.parts = parts;
        this.width = width * scale;
        this.height = height * scale;
        this.scale = scale;
    }

    public static PlacedScenery of(@Nullable QEvent event, Location point, Scenery scenery, double scale) {
        return new PlacedScenery(event, point, scenery.parts(), scenery.width(), scenery.height(), scale);
    }

    public static PlacedScenery of(QEvent event, Location point, Material block, double scale) {
        return new PlacedScenery(event, point, Scenery.of(block), 1, 1, scale);
    }

    /** Shows it for a while without an event. */
    public static void preview(Location point, Scenery scenery, int ticks) {
        PlacedScenery preview = of(null, point, scenery, 1);
        preview.show();
        QuestsXL.get().getServer().getScheduler().runTaskLater(QuestsXL.get(), preview::remove, ticks);
    }

    /** Floats above it. */
    public PlacedScenery labelled(Component label) {
        this.label = label;
        return this;
    }

    /** Can be seen from far away, for things players have to find. */
    public PlacedScenery marked(boolean marked) {
        this.marked = marked;
        return this;
    }

    /** Players can click it, see {@link #isUsedBy(Entity)}. */
    public PlacedScenery usable() {
        usable = true;
        return this;
    }

    /** Stays for a moment after the end, so that players see what they have done. */
    public PlacedScenery lingering() {
        lingering = true;
        return this;
    }

    /** Shows it until the scope ends. */
    public PlacedScenery start(RuntimeScope scope) {
        scope.onClose(this::end);
        update();
        scope.repeating(this::update, CHECK_TICKS, CHECK_TICKS);
        return this;
    }

    public boolean isUsedBy(Entity clicked) {
        return area != null && area.equals(clicked);
    }

    public Interaction area() {
        return area;
    }

    private void update() {
        if (!point.isChunkLoaded()) return;
        if (entities.isEmpty() || !entities.stream().allMatch(Entity::isValid)) {
            remove();
            show();
        }
        if (marked) event.getPlayersInRange().stream().map(QPlayer::getPlayer).forEach(this::showBeam);
    }

    private void showBeam(Player player) {
        if (!player.getWorld().equals(point.getWorld()) || player.getLocation().distanceSquared(point) < BEAM_FROM * BEAM_FROM) return;
        for (int step = 0; step < BEAM_HEIGHT; step++) {
            player.spawnParticle(Particle.DUST, point.getX(), point.getY() + height + 1.2 + step, point.getZ(), 1, 0.04, 0.3, 0.04, 0, BEAM, true);
        }
    }

    private void show() {
        for (Scenery.Part part : parts) entities.add(point.getWorld().spawn(point, BlockDisplay.class, display -> {
            display.setPersistent(false);
            display.setBlock(part.data());
            display.setTransformation(transformation(part));
            display.setViewRange(2);
            if (!marked) return;
            display.setGlowing(true);
            display.setGlowColorOverride(MARK);
            display.setBrightness(new Display.Brightness(10, 15));
        }));
        if (label != null) {
            Location above = point.clone().add(0, height + 0.5, 0);
            above.setYaw(0);
            entities.add(point.getWorld().spawn(above, TextDisplay.class, text -> {
                text.setPersistent(false);
                text.setBillboard(Display.Billboard.CENTER);
                text.setSeeThrough(marked);
                text.setShadowed(true);
                text.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                text.setBrightness(new Display.Brightness(15, 15));
                text.setViewRange(2);
                float size = marked ? 1.6f : 1.2f;
                text.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(size), new Quaternionf()));
                text.text(label);
            }));
        }
        if (usable) {
            area = point.getWorld().spawn(point, Interaction.class, clicked -> {
                clicked.setPersistent(false);
                clicked.setInteractionWidth((float) width + 0.1f);
                clicked.setInteractionHeight((float) height + 0.1f);
                clicked.setResponsive(true);
            });
            entities.add(area);
        }
    }

    private Transformation transformation(Scenery.Part part) {
        Quaternionf rotation = new Quaternionf().rotateY((float) Math.toRadians(part.turn())).rotateX((float) Math.toRadians(part.tilt()));
        Vector3f size = new Vector3f((float) (part.width() * scale), (float) (part.height() * scale), (float) (part.depth() * scale));
        Vector3f corner = rotation.transform(new Vector3f(-size.x / 2, 0, -size.z / 2))
                .add((float) (part.x() * scale), (float) (part.y() * scale), (float) (part.z() * scale));
        return new Transformation(corner, rotation, size, new Quaternionf());
    }

    private void end() {
        if (!lingering || !QuestsXL.get().isEnabled()) {
            remove();
            return;
        }
        QuestsXL.get().getServer().getScheduler().runTaskLater(QuestsXL.get(), this::remove, LINGER_TICKS);
    }

    private void remove() {
        entities.forEach(Entity::remove);
        entities.clear();
        area = null;
    }
}
