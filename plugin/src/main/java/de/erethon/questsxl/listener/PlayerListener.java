package de.erethon.questsxl.listener;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.animation.ClientSync;
import de.erethon.hecate.events.MasteryOverflowEvent;
import de.erethon.hecate.events.PlayerSelectedCharacterEvent;
import de.erethon.questsxl.event.QCharacterLoginEvent;
import de.erethon.questsxl.event.QRegionEnterEvent;
import de.erethon.questsxl.event.QRegionLeaveEvent;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.livingworld.instancing.InstancePacketListener;
import de.erethon.questsxl.livingworld.instancing.InstancedArea;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.livingworld.region.QRegion;
import de.erethon.questsxl.livingworld.region.QRegionManager;
import de.erethon.questsxl.livingworld.region.RegionFlag;
import de.erethon.questsxl.livingworld.respawn.RespawnPoint;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.minecraft.server.level.ServerPlayer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class PlayerListener extends AbstractListener {

    QuestsXL plugin = QuestsXL.get();
    QRegionManager regionManager = plugin.getRegionManager();

    // Store death locations temporarily for respawn calculation
    private final Map<UUID, Location> deathLocations = new HashMap<>();
    private final Set<UUID> loggedInCharacters = new HashSet<>();

    @EventHandler
    public void onLogin(PlayerJoinEvent event) {
        injectPacketHandlers(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCharacterSelected(PlayerSelectedCharacterEvent event) {
        QPlayer player = databaseManager.getCurrentPlayer(event.getPlayer());
        if (player == null) return;
        player.runWhenReady(() -> {
            if (loggedInCharacters.add(event.getPlayer().getUniqueId())) {
                Bukkit.getPluginManager().callEvent(new QCharacterLoginEvent(event.getPlayer()));
            }
        });
    }

    /** Players who own every mastery get chronicle marks for further points. */
    @EventHandler
    public void onMasteryOverflow(MasteryOverflowEvent event) {
        QPlayer player = databaseManager.getCurrentPlayer(event.getPlayer());
        if (player == null) return;
        player.runWhenReady(() -> plugin.getPeriodicQuestManager().onMasteryOverflow(player, event.getPoints()));
    }

    /** Replaces stale handlers for players who remain online across an in-process QXL reload. */
    public void injectPacketHandlers(Player player) {
        CraftPlayer bukkitPlayer = (CraftPlayer) player;
        ServerPlayer serverPlayer = bukkitPlayer.getHandle();
        ChannelPipeline pipeline = serverPlayer.connection.connection.channel.pipeline();
        Runnable install = () -> {
            if (pipeline.get("qxl_handler") != null) {
                pipeline.remove("qxl_handler");
            }
            pipeline.addAfter("packet_handler", "qxl_handler", new QPacketListener(plugin, serverPlayer));

            if (pipeline.get("qxl_cutscene_editor") != null) {
                pipeline.remove("qxl_cutscene_editor");
            }
            pipeline.addBefore("packet_handler", "qxl_cutscene_editor", new ChannelInboundHandlerAdapter() {
                @Override
                public void channelRead(ChannelHandlerContext context, Object packet) throws Exception {
                    ClientSync.handlePacket(packet);
                    var manager = plugin.getAnimationManager();
                    if (manager == null || !manager.getEditor().handlePacket(serverPlayer, packet)) {
                        super.channelRead(context, packet);
                    }
                }
            });

            if (pipeline.get("qxl_instance_handler") != null) {
                pipeline.remove("qxl_instance_handler");
            }
            pipeline.addBefore("packet_handler", "qxl_instance_handler",
                    new InstancePacketListener(plugin, serverPlayer));
        };
        if (pipeline.channel().eventLoop().inEventLoop()) {
            install.run();
        } else {
            pipeline.channel().eventLoop().execute(install);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDisconnect(PlayerQuitEvent event) {
        Player session = event.getPlayer();
        loggedInCharacters.remove(session.getUniqueId());
        deathLocations.remove(session.getUniqueId());
        QPlayer player = databaseManager.getCachedCurrentPlayer(session);
        try {
            if (player == null) return;
            for (QEvent qEvent : plugin.getEventManager().getEvents()) {
                qEvent.removePlayerOnDisconnect(player);
            }
            if (regionManager.getInstanceService() != null) {
                regionManager.getInstanceService().forceLeaveInstance(player);
            }
        } finally {
            if (player != null) player.saveToDatabase();
            databaseManager.removePlayer(session);
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        QPlayer qp = databaseManager.getCurrentPlayer(player);
        if (qp == null) {
            return; // Player likely in char selection
        }
        if (qp.isFrozen()) {
            event.setCancelled(true);
            return;
        }
        InstancedArea activeInstance = plugin.getInstanceManager().getActiveInstance(qp);
        // A cutscene camera may fly outside the instance, the player returns to their spot afterwards
        if (activeInstance != null && !plugin.getAnimationManager().isPlaying(player)) {
            Location destination = event.getTo();
            var template = activeInstance.getTemplate();
            // Apartments and instanced regions load on approach, so their players stay members while nearby
            if (!template.isInArea(destination)
                    && !plugin.getApartmentService().isNearRentable(template, destination)
                    && (regionManager.getInstanceService() == null
                    || !regionManager.getInstanceService().isNearInstancedRegion(template, destination))) {
                plugin.getInstanceManager().leaveInstance(qp);
            } else {
                plugin.getInstanceManager().updateOccupancy(qp, destination);
            }
        }
        if (!event.hasChangedPosition()) {
            return; // Everything below depends on the position, looking around changes none
        }
        boolean changedChunk = event.getFrom().getBlockX() >> 4 != event.getTo().getBlockX() >> 4
                || event.getFrom().getBlockZ() >> 4 != event.getTo().getBlockZ() >> 4;
        if (changedChunk) {
            qp.getExplorer().updateClosestSet();

            // Trigger automatic tracking update when player moves to a new chunk
            if (plugin.getAutoTrackingManager() != null) {
                plugin.getAutoTrackingManager().triggerImmediateUpdate(qp);
            }
        }

        boolean changedBlock = event.getFrom().getBlockX() != event.getTo().getBlockX()
                || event.getFrom().getBlockY() != event.getTo().getBlockY()
                || event.getFrom().getBlockZ() != event.getTo().getBlockZ();
        if (changedBlock) {
            trackRegions(player, qp, event.getFrom(), event.getTo());
            qp.getExplorer().checkProximityDiscoveries();
        }
    }

    /** Teleports are no moves for Bukkit, so regions entered through a portal, a command or a respawn point count here. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        // The camera of a cutscene flies through regions the player never visits
        if (plugin.getAnimationManager().isPlaying(player)) return;
        QPlayer qp = databaseManager.getCachedCurrentPlayer(player);
        if (qp != null) trackRegions(player, qp, event.getFrom(), event.getTo());
    }

    private void trackRegions(Player player, QPlayer qp, Location from, Location to) {
        // By block, as for placing and breaking: a region reaches from corner block to corner block, and a step
        // inside a block changes nothing. Moves are only looked at when the block changes.
        QRegion regionFrom = regionManager.getByLocation(from.toBlockLocation());
        QRegion regionTo = regionManager.getByLocation(to.toBlockLocation());
        if (regionFrom == regionTo) return;
        // Also from one region straight into the next
        if (regionFrom != null) {
            Bukkit.getPluginManager().callEvent(new QRegionLeaveEvent(player, regionFrom));
            qp.getRegions().remove(regionFrom);
        }
        if (regionTo != null) {
            Bukkit.getPluginManager().callEvent(new QRegionEnterEvent(player, regionTo));
            qp.getRegions().add(regionTo);
        }
    }

    @EventHandler
    public void onChat(AsyncChatEvent event) {
        QPlayer player = databaseManager.getCurrentPlayer(event.getPlayer());
        if (player == null || !player.isDataLoaded()) {
            return; // Player likely in char selection
        }
        if (player.isInConversation()) {
            event.setCancelled(true); // TODO: Aergia seems to ignore this
            Bukkit.getScheduler().runTask(plugin, () -> player.getPlayer().sendActionBar(Component.translatable("qxl.chat.blocked")));
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        QRegion region = regionManager.getByLocation(event.getBlock().getLocation());
        if (region == null) {
            return;
        }
        event.setCancelled(hasFlag(event.getPlayer(), region, RegionFlag.PROTECTED));
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent event) {
        QRegion region = regionManager.getByLocation(event.getBlock().getLocation());
        if (region == null) {
            return;
        }
        event.setCancelled(hasFlag(event.getPlayer(), region, RegionFlag.PROTECTED));
    }

    private boolean hasFlag(Player player, QRegion region, RegionFlag flag) {
        if (region.getLinkedQuest() == null) {
            return region.hasPublicFlag(flag);
        }
        QPlayer qplayer = databaseManager.getCurrentPlayer(player);
        if (qplayer == null) {
            return region.hasPublicFlag(flag);
        }
        if (qplayer.hasQuest(region.getLinkedQuest())) {
            return region.hasQuestFlag(flag);
        }
        return region.hasPublicFlag(flag);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        QPlayer qPlayer = databaseManager.getCurrentPlayer(event.getPlayer());
        if (qPlayer == null) {
            return; // Player likely in char selection
        }

        deathLocations.put(event.getPlayer().getUniqueId(), event.getPlayer().getLocation().clone());

        for (QEvent qEvent : plugin.getEventManager().getEvents()) {
            qEvent.removePlayerOnDisconnect(qPlayer);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        QPlayer qPlayer = databaseManager.getCurrentPlayer(event.getPlayer());
        if (qPlayer == null) {
            return; // Player likely in char selection
        }

        Location deathLocation = deathLocations.remove(event.getPlayer().getUniqueId());
        if (deathLocation == null) {
            deathLocation = event.getPlayer().getLocation();
        }

        RespawnPoint bestRespawnPoint = plugin.getRespawnPointManager().getBestRespawnPoint(qPlayer, deathLocation);

        if (bestRespawnPoint != null) {
            event.setRespawnLocation(bestRespawnPoint.use(qPlayer));

            qPlayer.sendMessage(Component.translatable("qxl.respawn.location",
                bestRespawnPoint.displayName().get()));
        }
    }
}
