package de.erethon.questsxl.component.action;

import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.QLocation;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QConfig;
import org.bukkit.Material;

@QLoadableDoc(value = "track_location", description = "Points the way to a place at any distance until the player arrives, picks another one or logs out.",
        shortExample = "track_location: name=The old mill; x=10; y=64; z=20",
        longExample = {"track_location:", "  name: en=The old mill; de=Die alte Mühle", "  location:", "    world: Erethon", "    x: 10", "    y: 64", "    z: 20"})
public class TrackLocationAction extends QBaseAction {

    @QParamDoc(name = "name", description = "Name of the place, shown next to the direction", required = true)
    private QTranslatable name;
    @QParamDoc(name = "location", description = "The place to point to. QLocation", required = true)
    private QLocation location;

    public TrackLocationAction() {}

    public TrackLocationAction(String id) {
        this.id = id;
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        location = cfg.getQLocation("location");
        if (!cfg.contains("name") || location == null) {
            throw new IllegalArgumentException("track_location needs a name and a location");
        }
        name = QTranslatable.fromString(cfg.getString("name"));
    }

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        execute(quester, player -> player.getExplorer().getContentGuide()
                .track("action:" + id(), name.get(), location.get(player.getLocation())));
        onFinish(quester);
    }

    @Override
    public Material getIcon() {
        return Material.COMPASS;
    }
}
