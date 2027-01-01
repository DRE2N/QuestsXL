package de.erethon.questsxl.livingworld.region;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import javax.annotation.Nullable;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class QRegionManager {

    File regionData;
    private final List<QRegion> regions = new ArrayList<>();
    /** By id in lower case. Conditions ask for a region with every check. */
    private final Map<String, QRegion> byId = new HashMap<>();
    private final Set<QRegion> cache = new HashSet<>();
    private RegionInstanceService instanceService;
    private final BukkitTask cacheCleanTask;

    private final Map<UUID, Location> pos1Map = new HashMap<>();
    private final Map<UUID, Location> pos2Map = new HashMap<>();

    public QRegionManager(File regionDataFile) {
        regionData = regionDataFile;
        cacheCleanTask = new CacheCleanTask().runTaskTimer(QuestsXL.get(), 6000, 18000); // 15 min
        load();
    }

    public void shutdown() {
        cacheCleanTask.cancel();
        cache.clear();
    }

    @Nullable
    public QRegion getByLocation(Location location) {
        for (QRegion region : cache) {
            if (region.isInRegion(location)) {
                region.lastAccessed = System.currentTimeMillis();
                return region;
            }
        }
        for (QRegion region : regions) {
            if (region.isInRegion(location)) {
                cache.add(region);
                region.lastAccessed = System.currentTimeMillis();
                return region;
            }
        }
        return null;
    }
    @Nullable
    public QRegion getByID(String id) {
        return id == null ? null : byId.get(id.toLowerCase(Locale.ROOT));
    }

    /** Read only: a new region comes in through {@link #add}, so that it is found by its id. */
    public List<QRegion> getRegions() {
        return java.util.Collections.unmodifiableList(regions);
    }

    public void add(QRegion region) {
        regions.add(region);
        byId.putIfAbsent(region.getId().toLowerCase(Locale.ROOT), region);
    }

    /**
     * Deletes a region. An instance template that belongs to it has to be deleted separately.
     */
    public void delete(QRegion region) {
        regions.removeIf(other -> other == region);
        byId.values().removeIf(other -> other == region);
        cache.removeIf(other -> other == region);
        for (Player player : Bukkit.getOnlinePlayers()) {
            QPlayer qPlayer = QuestsXL.get().getDatabaseManager().getCurrentPlayer(player);
            if (qPlayer != null) {
                qPlayer.getRegions().removeIf(other -> other == region);
            }
        }
        save();
    }

    /**
     * Turns instancing off for the region that owns a deleted template. Otherwise the next player to approach the
     * region would create the template again.
     * @return the region, or null if the template belonged to none
     */
    @Nullable
    public QRegion disableInstancing(String templateId) {
        for (QRegion region : regions) {
            if (region.isInstanced() && templateId.equals(region.getInstanceTemplateId())) {
                region.setInstanced(false);
                save();
                return region;
            }
        }
        return null;
    }

    public void removeFromCache(Set<QRegion> regions) {
        cache.removeAll(regions);
    }

    public Set<QRegion> getCache() {
        return cache;
    }

    public void setInstanceService(RegionInstanceService instanceService) {
        this.instanceService = instanceService;
    }

    public RegionInstanceService getInstanceService() {
        return instanceService;
    }

    public void load() {
        read().forEach(this::add);
        QuestsXL.log("Loaded " + regions.size() + " regions.");
    }

    private List<QRegion> read() {
        List<QRegion> result = new ArrayList<>();
        YamlConfiguration configuration = YamlConfiguration.loadConfiguration(regionData);
        for (String string : configuration.getKeys(false)) {
            QRegion region = new QRegion(string);
            region.load(configuration.getConfigurationSection(string));
            result.add(region);
        }
        return result;
    }

    /**
     * Takes the regions from the file. Regions that are the same there stay.
     *
     * @return brings back the regions as they were
     */
    public Runnable reload() {
        List<QRegion> before = List.copyOf(regions);
        List<QRegion> next = new ArrayList<>();
        for (QRegion region : read()) {
            QRegion known = getByID(region.getId());
            boolean same = known != null && known.save().getValues(true).equals(region.save().getValues(true));
            next.add(same ? known : region);
        }
        use(next);
        return () -> use(before);
    }

    private void use(List<QRegion> next) {
        regions.clear();
        byId.clear();
        cache.clear();
        next.forEach(this::add);
        for (QPlayer player : QuestsXL.get().getDatabaseManager().getPlayers()) {
            List<QRegion> entered = List.copyOf(player.getRegions());
            player.getRegions().clear();
            for (QRegion region : entered) {
                QRegion current = getByID(region.getId());
                if (current != null) player.getRegions().add(current);
            }
        }
    }

    // Selection management methods
    public void setPos1(Player player, Location location) {
        pos1Map.put(player.getUniqueId(), location);
    }

    public void setPos2(Player player, Location location) {
        pos2Map.put(player.getUniqueId(), location);
    }

    @Nullable
    public Location getPos1(Player player) {
        return pos1Map.get(player.getUniqueId());
    }

    @Nullable
    public Location getPos2(Player player) {
        return pos2Map.get(player.getUniqueId());
    }

    public void clearSelection(Player player) {
        pos1Map.remove(player.getUniqueId());
        pos2Map.remove(player.getUniqueId());
    }

    public void save() {
        YamlConfiguration regionDataFile = new YamlConfiguration();
        for (QRegion region : regions) {
            ConfigurationSection section = region.save();
            regionDataFile.set(region.getId(), section);
        }
        try {
            regionDataFile.save(regionData);
        } catch (IOException e) {
            QuestsXL.log("There was an error saving the regions.yml file!");
            e.printStackTrace();
        }
        QuestsXL.log("Saved " + regions.size() + " regions.");
    }
}

class CacheCleanTask extends BukkitRunnable {
    @Override
    public void run() {
        Set<QRegion> toRemove = new HashSet<>();
        long time = System.currentTimeMillis();
        QRegionManager manager = QuestsXL.get().getRegionManager();
        for (QRegion region : manager.getCache()) {
            if (region.lastAccessed + 300000 < time) {
                toRemove.add(region);
            }
        }
        manager.removeFromCache(toRemove);
    }
}
