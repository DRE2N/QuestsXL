package de.erethon.hermes;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.location.NamedLocationChangedEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

final class HermesNamedLocationListener implements Listener {

    private final Hermes plugin;

    HermesNamedLocationListener(Hermes plugin) {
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
}
