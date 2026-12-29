package de.erethon.questsxl.component.action;

import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.QStage;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.script.QLocation;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.QQuest;
import de.erethon.questsxl.scenery.PlacedScenery;
import de.erethon.questsxl.scenery.QuestScenery;
import de.erethon.questsxl.scenery.Scenery;
import org.bukkit.Location;

@QLoadableDoc(
        value = "place_scenery",
        contexts = {"events", "quests"},
        description = "Shows a camp, a supply post or something else that is not part of the world. It disappears shortly after the event. In a quest, only the player sees it, until the stage is over. Use it so that players see what an event is about, or in onComplete to show what they have repaired.",
        shortExample = "<YAML section required>",
        longExample = {
                "camp:",
                "  type: place_scenery",
                "  scenery: camp",
                "  location:",
                "    x: 64",
                "    y: 64",
                "    z: 64"
        }
)
public class PlaceSceneryAction extends QBaseAction {

    @QParamDoc(name = "scenery", description = "What to show. It can be a model or something the team has built in the game, see /q scenery", catalog = "qxl.scenery", required = true)
    private Scenery scenery;
    @QParamDoc(name = "location", description = "Where it stands. QLocation", required = true)
    private QLocation location;
    @QParamDoc(name = "label", description = "Floats above it. Supports QTranslatable format.", editor = "translatable")
    private QTranslatable label;
    @QParamDoc(name = "size", description = "How large it is, from 0.25 to 10", def = "1")
    private double size;
    @QParamDoc(name = "rotation", description = "Where the front looks, in degrees from -180 to 180 like the F3 screen. Without it, every place has its own")
    private Double rotation;
    @QParamDoc(name = "animated", description = "Whether a model plays its animation. One called idle goes first", def = "false")
    private boolean animated;

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        QEvent event = eventContext(quester);
        if (event != null && event.getRunTasks() != null) {
            scenery(event, event.getLocation()).start(event.getRunTasks());
        } else if (event != null || !(quester instanceof QPlayer player) || !(findTopParent() instanceof QQuest)) {
            throw new IllegalStateException("place_scenery belongs to a quest or a running event.");
        } else {
            show(player);
        }
        onFinish(quester);
    }

    /** For a player who comes back to a quest, without the steps after this one. */
    public void restore(QPlayer player) {
        try (var frame = ExecutionContext.rebind(player, this)) {
            if (conditions(player)) show(player);
        }
    }

    private void show(QPlayer player) {
        QComponent stage = getParent();
        while (stage != null && !(stage instanceof QStage)) stage = stage.getParent();
        QuestScenery.show(player, (QQuest) findTopParent(), (QStage) stage, this, scenery(null, player.getPlayer().getLocation()));
    }

    private PlacedScenery scenery(QEvent event, Location from) {
        return PlacedScenery.of(event, location.get(from), scenery, size).labelled(label == null ? null : label.get()).turned(rotation).animated(animated).lingering();
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        if (!cfg.contains("scenery")) throw new IllegalArgumentException("place_scenery needs a scenery.");
        scenery = Scenery.byName(cfg.getString("scenery"));
        location = cfg.getQLocation("location");
        if (location == null) throw new IllegalArgumentException("place_scenery needs a location.");
        label = cfg.contains("label") ? QTranslatable.fromString(cfg.getString("label")) : null;
        size = cfg.getDouble("size", 1);
        if (size < 0.25 || size > 10) throw new IllegalArgumentException("size must be between 0.25 and 10.");
        rotation = cfg.contains("rotation") ? cfg.getDouble("rotation", 0) : null;
        animated = cfg.getBoolean("animated", false);
    }
}
