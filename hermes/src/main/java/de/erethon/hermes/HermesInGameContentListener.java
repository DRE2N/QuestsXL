package de.erethon.hermes;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.location.NamedLocationChangedEvent;
import de.erethon.questsxl.scenery.SceneryChangedEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

/** Passes on to the content repository what the team changes in the game. */
final class HermesInGameContentListener implements Listener {

    private final Hermes plugin;

    HermesInGameContentListener(Hermes plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onNamedLocationChanged(NamedLocationChangedEvent event) {
        if (QuestsXL.LOCATIONS == null) {
            return;
        }
        var errors = plugin.getGitExportService().markDirty(
                HermesContentType.LOCATIONS, "", QuestsXL.LOCATIONS.toPath(), false);
        if (!errors.isEmpty()) {
            plugin.getLogger().warning("Could not queue locations.yml for Git export after changing "
                    + event.getLocationId() + ".");
        }
    }

    @EventHandler
    public void onSceneryChanged(SceneryChangedEvent event) {
        var errors = plugin.getGitExportService().markDirty(HermesContentType.SCENERY, event.getId() + ".yml", event.getFile(), event.isDeleted());
        if (!errors.isEmpty()) {
            plugin.getLogger().warning("Could not queue the scenery " + event.getId() + " for Git export.");
        }
    }
}
