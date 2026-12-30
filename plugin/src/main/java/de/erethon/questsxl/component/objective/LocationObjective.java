package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.script.QLocation;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.livingworld.ContentGuide;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.scenery.PlacedScenery;
import de.erethon.questsxl.scenery.Scenery;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.HashMap;
import java.util.Map;

@QLoadableDoc(
        value = "location",
        description = "This objective is completed when a player reaches a specific location. Can be cancelled, preventing the player from moving closer",
        shortExample = "location:\n  type: location\n  location:\n    x: 64\n    y: 64\n    z: 64\n  range: 5",
        longExample = {
                "location: # This is completed when the player moves five blocks up from their current location.",
                "  type: location",
                "  location:",
                "    x: ~0",
                "    y: ~5",
                "    z: ~0",
                "  range: 5"
        }
)
public class LocationObjective extends QBaseObjective<PlayerMoveEvent> {

    @QParamDoc(name = "location", description = "The location that the player must reach. QLocation", required = true)
    private QLocation loc;
    @QParamDoc(name = "range", description = "How close the player has to get to the location", def = "1")
    private int range;
    @QParamDoc(name = "guide", description = "Whether the content guide and the minimap lead players here. Turn this off if finding the place is part of the challenge", def = "true")
    private boolean guide;
    @QParamDoc(name = "scenery", description = "Shows this at the place, with the objective's text above it. In a quest, only the player sees it. It can be a model or something the team has built in the game, see /q scenery", catalog = "qxl.scenery")
    private Scenery scenery;

    public QLocation getLocation() {
        return loc;
    }

    @Override
    public void onStart(ActiveObjective active) {
        super.onStart(active);
        showScenery(active);
    }

    @Override
    public void onResume(ActiveObjective active) {
        super.onResume(active);
        showScenery(active);
    }

    private void showScenery(ActiveObjective active) {
        if (scenery == null) return;
        PlacedScenery placed;
        if (active.getHolder() instanceof QEvent event) placed = PlacedScenery.of(event, loc.get(event.getLocation()), scenery, 1);
        else if (active.getHolder() instanceof QPlayer player) placed = PlacedScenery.of(null, loc.get(player.getPlayer().getLocation()), scenery, 1).onlyFor(player);
        else return;
        placed.labelled(guideName() == null ? null : guideName().get()).marked(guide).start(active.getRuntimeScope());
    }

    @Override
    public QLocation guideLocation() {
        return guide ? loc : null;
    }

    @Override
    public void check(ActiveObjective active, PlayerMoveEvent e) {
        // Runs for every step of every player with this objective, so the distance comes before the conditions. Only
        // actions for failed conditions make a difference, they are meant to run anywhere.
        boolean reactsToConditions = !getConditionFailActions().isEmpty();
        if (reactsToConditions && !conditions(e.getPlayer())) return;
        if (loc == null || !loc.sameWorld(e.getTo())) {
            return;
        }
        Location targetLocation = loc.get(e.getTo());
        double distance = e.getTo().distance(targetLocation);
        if (!reactsToConditions && (distance > range || !conditions(e.getPlayer()))) return;
        setRuntimeVariables(active, Map.of(
                "distance", new QVariable(distance),
                "target_x", new QVariable(targetLocation.getBlockX()),
                "target_y", new QVariable(targetLocation.getBlockY()),
                "target_z", new QVariable(targetLocation.getBlockZ())));
        if (distance <= range) {
            if (shouldCancelEvent) e.setCancelled(true);
            checkCompletion(active, this, plugin.getDatabaseManager().getCurrentPlayer(e.getPlayer()));
        }
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        loc = cfg.getQLocation("location");
        range = cfg.getInt("range", 1);
        guide = cfg.getBoolean("guide", true);
        scenery = cfg.contains("scenery") ? Scenery.byName(cfg.getString("scenery")) : null;
        if (range <= 0) {
            throw new RuntimeException("The location objective in " + cfg.getName() + " contains a negative range.");
        }
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        if (loc != null) {
            String markerText = "[" + ContentGuide.getDirectionalMarker(player, loc.get(player.getLocation())) + "] ";
            String locationText = String.format("%d / %d / %d",
                    (int) loc.getX(), (int) loc.getY(), (int) loc.getZ());
            return QTranslatable.fromString("en=" + markerText + "Go to " + locationText + "; de=" + markerText + "Gehe zu " + locationText);
        }
        return QTranslatable.fromString("en=Go to location; de=Gehe zu einem Ort");
    }

    @Override
    public Class<PlayerMoveEvent> getEventType() {
        return PlayerMoveEvent.class;
    }
}
