package de.erethon.questsxl.component.action;

import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.script.QLocation;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.scenery.PlacedScenery;
import de.erethon.questsxl.scenery.Scenery;

@QLoadableDoc(
        value = "place_scenery",
        contexts = "events",
        description = "Shows a camp, a supply post or something else that is not part of the world. It disappears shortly after the event. Use it so that players see what an event is about, or in onComplete to show what they have repaired.",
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

    @QParamDoc(name = "scenery", description = "What to show. The team can build more in the game, see /q scenery", catalog = "qxl.scenery", required = true)
    private Scenery scenery;
    @QParamDoc(name = "location", description = "Where it stands. QLocation", required = true)
    private QLocation location;
    @QParamDoc(name = "label", description = "Floats above it. Supports QTranslatable format.", editor = "translatable")
    private QTranslatable label;
    @QParamDoc(name = "size", description = "How large it is, from 0.25 to 3", def = "1")
    private double size;

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        QEvent event = eventContext(quester);
        if (event == null || event.getRunTasks() == null) throw new IllegalStateException("place_scenery belongs to a running event.");
        PlacedScenery.of(event, location.get(event.getLocation()), scenery, size).labelled(label == null ? null : label.get()).lingering().start(event.getRunTasks());
        onFinish(quester);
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
        if (size < 0.25 || size > 3) throw new IllegalArgumentException("size must be between 0.25 and 3.");
    }
}
