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
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import de.erethon.spellbook.spells.vfx.GuideLines;
import de.erethon.spellbook.spells.vfx.PlainParticles;

/** Scenery of an event or quest at a place. It is not saved and comes back when its chunk is loaded again. */
public final class PlacedScenery {

    private static final int CHECK_TICKS = 20;
    private static final int LINGER_TICKS = 200;
    private static final int BEAM_HEIGHT = 16;
    /** Closer than this, the label and the outline are enough. */
    private static final double BEAM_FROM = 7;
    private static final Color MARK = Color.fromRGB(0xF0C878);
    private static final Particle.DustOptions BEAM = new Particle.DustOptions(MARK, 2.2f);

    private final @Nullable QEvent event;
    private final Location point;
    private final List<Scenery.Part> parts;
    private final double width;
    private final double height;
    private final double scale;
    /** The model of Daedalus to show instead of the parts. */
    private final @Nullable String model;
    private @Nullable QPlayer viewer;
    private boolean animated;
    private Component label;
    private boolean marked;
    private boolean usable;
    private boolean lingering;

    private final List<Entity> entities = new ArrayList<>();
    private Interaction area;

    private PlacedScenery(QEvent event, Location point, List<Scenery.Part> parts, double width, double height, double scale, @Nullable String model) {
        this.event = event;
        this.point = point.toBlockLocation().add(0.5, 0, 0.5);
        this.point.setPitch(0);
        // Always the same way at the same place, also after its chunk was unloaded.
        this.point.setYaw(Math.floorMod(point.getBlockX() * 31 + point.getBlockZ() * 17, 8) * 45);
        this.parts = parts;
        this.width = width * scale;
        this.height = height * scale;
        this.scale = scale;
        this.model = model;
    }

    public static PlacedScenery of(@Nullable QEvent event, Location point, Scenery scenery, double scale) {
        return new PlacedScenery(event, point, scenery.parts(), scenery.width(), scenery.height(), scale, scenery.isModel() ? scenery.id() : null);
    }

    public static PlacedScenery of(@Nullable QEvent event, Location point, Material block, double scale) {
        return new PlacedScenery(event, point, Scenery.of(block), 1, 1, scale, null);
    }

    /** Shows it for a while without an event. */
    public static void preview(Location point, Scenery scenery, int ticks) {
        PlacedScenery preview = of(null, point, scenery, 1);
        preview.show();
        QuestsXL.get().getServer().getScheduler().runTaskLater(QuestsXL.get(), preview::remove, ticks);
    }

    /** @param rotation in degrees like the view of a player, or null to leave it to the place */
    public PlacedScenery turned(@Nullable Double rotation) {
        if (rotation != null) point.setYaw(rotation.floatValue());
        return this;
    }

    /** Models play their usual animation, if they have one. */
    public PlacedScenery animated(boolean animated) {
        this.animated = animated;
        return this;
    }

    /** Nobody else sees or uses it. */
    public PlacedScenery onlyFor(QPlayer viewer) {
        this.viewer = viewer;
        return this;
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
        if (!marked) return;
        if (viewer != null) showBeam(viewer.getPlayer());
        else if (event != null) event.getPlayersInRange().stream().map(QPlayer::getPlayer).forEach(this::showBeam);
    }

    private void showBeam(Player player) {
        if (!player.getWorld().equals(point.getWorld()) || player.getLocation().distanceSquared(point) < BEAM_FROM * BEAM_FROM) return;
        if (!PlainParticles.wantedBy(player)) {
            Vector foot = point.toVector().add(new Vector(0, height + 1.2, 0));
            GuideLines.show(player, "scenery:" + point.getBlockX() + ":" + point.getBlockY() + ":" + point.getBlockZ(),
                    List.of(new GuideLines.Line(foot, foot.clone().add(new Vector(0, BEAM_HEIGHT, 0)), Material.YELLOW_CONCRETE, 0.25f)), CHECK_TICKS + 10);
            return;
        }
        for (int step = 0; step < BEAM_HEIGHT; step++) {
            player.spawnParticle(Particle.DUST, point.getX(), point.getY() + height + 1.2 + step, point.getZ(), 1, 0.04, 0.3, 0.04, 0, BEAM, true);
        }
    }

    private void show() {
        if (model != null) {
            Display display = DaedalusLink.isThere() ? DaedalusLink.show(model, point, scale, animated, viewer == null ? null : viewer.getPlayer()) : null;
            if (display != null) {
                mark(display);
                entities.add(display);
            }
        }
        for (Scenery.Part part : parts) entities.add(point.getWorld().spawn(point, BlockDisplay.class, display -> {
            display.setPersistent(false);
            display.setBlock(part.data());
            display.setTransformation(transformation(part, scale));
            display.setViewRange(2);
            mark(display);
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
        if (viewer == null) return;
        for (Entity entity : entities) {
            entity.setVisibleByDefault(false);
            viewer.getPlayer().showEntity(QuestsXL.get(), entity);
        }
    }

    private void mark(Display display) {
        if (!marked) return;
        display.setGlowing(true);
        display.setGlowColorOverride(MARK);
        display.setBrightness(new Display.Brightness(10, 15));
    }

    static Transformation transformation(Scenery.Part part, double scale) {
        Quaternionf rotation = new Quaternionf().rotateY((float) Math.toRadians(part.turn())).rotateX((float) Math.toRadians(part.tilt()));
        Vector3f size = new Vector3f((float) (part.width() * scale), (float) (part.height() * scale), (float) (part.depth() * scale));
        Vector3f corner = rotation.transform(new Vector3f(-size.x / 2, 0, -size.z / 2))
                .add((float) (part.x() * scale), (float) (part.y() * scale), (float) (part.z() * scale));
        return new Transformation(corner, rotation, size, new Quaternionf());
    }

    private void end() {
        if (!lingering || !QuestsXL.get().isEnabled() || viewer != null && viewer.isClosed()) {
            remove();
            return;
        }
        QuestsXL.get().getServer().getScheduler().runTaskLater(QuestsXL.get(), this::remove, LINGER_TICKS);
    }

    void remove() {
        entities.forEach(Entity::remove);
        entities.clear();
        area = null;
    }
}
