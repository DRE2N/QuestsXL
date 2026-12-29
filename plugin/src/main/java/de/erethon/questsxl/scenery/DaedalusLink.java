package de.erethon.questsxl.scenery;

import com.magmaguy.freeminecraftmodels.props.PropBlocks;
import com.magmaguy.freeminecraftmodels.props.PropModel;
import com.magmaguy.freeminecraftmodels.props.Props;
import de.erethon.questsxl.QuestsXL;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * Makes the models of Daedalus scenery, and what the team has built props. Daedalus does not have to be there, so ask
 * {@link #isThere()} before anything else.
 */
final class DaedalusLink {

    private static Map<String, Scenery.Shape> known = Map.of();

    private DaedalusLink() {
    }

    static boolean isThere() {
        return Bukkit.getPluginManager().isPluginEnabled("Daedalus");
    }

    static Collection<String> models() {
        return PropModel.ids();
    }

    /** The size of a model, or null if there is none with this name. */
    static @Nullable Scenery.Shape shape(String id) {
        PropModel model = PropModel.get(id);
        if (model == null) return null;
        Vector3fc min = model.min(), max = model.max();
        double side = Math.max(Math.max(Math.abs(min.x()), Math.abs(max.x())), Math.max(Math.abs(min.z()), Math.abs(max.z())));
        return new Scenery.Shape(side * 2, Math.max(max.y(), 0.1), List.of());
    }

    static @Nullable Display show(String id, Location point, double scale, boolean animated, @Nullable Player viewer) {
        PropModel model = PropModel.get(id);
        return model == null ? null : Props.show(model, point, (float) scale, animated, viewer);
    }

    /** Placed props are built up again if any of these has changed. */
    static void share(Map<String, Scenery.Shape> built) {
        if (built.equals(known)) return;
        known = built;
        Map<String, PropBlocks.Shape> shapes = new HashMap<>();
        built.forEach((id, shape) -> {
            try {
                shapes.put(id, new PropBlocks.Shape(shape.width(), shape.height(), shape.parts().stream()
                        .map(part -> new PropBlocks.Part(part.data(), PlacedScenery.transformation(part, 1))).toList()));
            } catch (IllegalArgumentException exception) {
                QuestsXL.get().getLogger().log(Level.WARNING, "The scenery " + id + " has a block that does not exist.", exception);
            }
        });
        Props.setBlocks(new PropBlocks() {
            @Override
            public Collection<String> ids() {
                return shapes.keySet();
            }

            @Override
            public @Nullable Shape get(String id) {
                return shapes.get(id);
            }
        });
    }
}
