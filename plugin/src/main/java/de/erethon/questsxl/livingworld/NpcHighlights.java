package de.erethon.questsxl.livingworld;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.component.condition.QCondition;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.livingworld.interaction.WorldInteraction;
import de.erethon.questsxl.player.QPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.TeamColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Outlines the NPCs that the open objectives of a player want them to talk to: faint nearby, bright when looked at.
 *
 * <p>Only the client of that player hears of it. The colour comes from a team that the server does not know. The
 * resource pack draws the outline of {@link #FAINT} almost transparent.
 */
public final class NpcHighlights {

    private static final int LOOK_TICKS = 2;
    /** In looks. Also repeats the outline, because the client loses it when the entity changes. */
    private static final int SEARCH_LOOKS = 5;
    private static final double RANGE = 16;
    /** Nobody has to aim exactly. */
    private static final double AIM = 0.35;
    private static final TeamColor FAINT = TeamColor.DARK_GRAY, BRIGHT = TeamColor.WHITE;
    private static final int FLAGS = 0;
    private static final int GLOWING = 0x40;

    private final QuestsXL plugin;
    private final Map<UUID, Map<Integer, Highlight>> shown = new HashMap<>();
    private final BukkitTask task;
    private int looks;

    private static final class Highlight {
        private final Entity entity;
        private boolean bright;

        private Highlight(Entity entity) {
            this.entity = entity;
        }
    }

    public NpcHighlights(QuestsXL plugin) {
        this.plugin = plugin;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20, LOOK_TICKS);
    }

    public void shutdown() {
        task.cancel();
        for (Player player : Bukkit.getOnlinePlayers()) {
            Map<Integer, Highlight> highlights = shown.get(player.getUniqueId());
            if (highlights != null) highlights.values().forEach(highlight -> hide(player, highlight));
        }
        shown.clear();
    }

    private void tick() {
        int look = looks++ % SEARCH_LOOKS;
        if (look == 0) shown.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
        for (Player player : Bukkit.getOnlinePlayers()) {
            // Not everyone in the same tick: a search goes through the entities around the player
            if (Math.floorMod(player.getUniqueId().hashCode(), SEARCH_LOOKS) == look) search(player);
            Map<Integer, Highlight> highlights = shown.get(player.getUniqueId());
            if (highlights != null) look(player, highlights);
        }
    }

    private void search(Player player) {
        Set<Entity> wanted = wanted(player);
        Map<Integer, Highlight> highlights = shown.get(player.getUniqueId());
        if (highlights == null) {
            if (wanted.isEmpty()) return;
            highlights = new HashMap<>();
            shown.put(player.getUniqueId(), highlights);
        }
        highlights.values().removeIf(highlight -> {
            if (wanted.contains(highlight.entity)) return false;
            hide(player, highlight);
            return true;
        });
        for (Entity entity : wanted) {
            if (!highlights.containsKey(entity.getEntityId())) {
                Highlight highlight = new Highlight(entity);
                highlights.put(entity.getEntityId(), highlight);
                send(player, ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team(highlight), true));
            }
            sendOutline(player, entity, true);
        }
        if (highlights.isEmpty()) shown.remove(player.getUniqueId());
    }

    private void look(Player player, Map<Integer, Highlight> highlights) {
        Location eye = player.getEyeLocation();
        Highlight target = null;
        double closest = Double.MAX_VALUE;
        for (Highlight highlight : highlights.values()) {
            if (highlight.entity.getWorld() != eye.getWorld()) continue;
            RayTraceResult hit = highlight.entity.getBoundingBox().expand(AIM).rayTrace(eye.toVector(), eye.getDirection(), RANGE + 2);
            if (hit == null) continue;
            double distance = hit.getHitPosition().distanceSquared(eye.toVector());
            if (distance < closest) {
                closest = distance;
                target = highlight;
            }
        }
        for (Highlight highlight : highlights.values()) {
            boolean bright = highlight == target;
            if (highlight.bright == bright) continue;
            highlight.bright = bright;
            send(player, ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team(highlight), false));
        }
    }

    private Set<Entity> wanted(Player player) {
        QPlayer character = plugin.getDatabaseManager().getCachedCurrentPlayer(player);
        if (character == null || character.isClosed() || !character.isDataLoaded() || player.isDead()
                || character.getActiveDialogue() != null || plugin.getAnimationManager().isPlaying(player)) {
            return Set.of();
        }
        List<ActiveObjective> objectives = objectives(character);
        if (objectives.isEmpty()) return Set.of();
        Set<Entity> wanted = new HashSet<>();
        Map<ActiveObjective, Boolean> ready = new HashMap<>();
        for (Entity entity : player.getNearbyEntities(RANGE, RANGE, RANGE)) {
            if (!(entity instanceof LivingEntity) || entity instanceof Player || entity.isDead()) continue;
            for (ActiveObjective active : objectives) {
                // The conditions are only worth a check if they decide something
                boolean before = active.getObjective().highlights(entity, false), after = active.getObjective().highlights(entity, true);
                if (!before && !after) continue;
                boolean highlighted = before && after || (ready.computeIfAbsent(active, objective -> meetsConditions(objective, character)) ? after : before);
                if (highlighted && player.canSee(entity)) {
                    wanted.add(entity);
                    break;
                }
            }
        }
        return wanted;
    }

    private List<ActiveObjective> objectives(QPlayer character) {
        List<ActiveObjective> objectives = new ArrayList<>(character.getCurrentObjectives());
        for (QEvent event : plugin.getEventManager().getActiveEvents()) {
            if (event.acceptsSignalFrom(character)) objectives.addAll(event.getCurrentObjectives());
        }
        for (WorldInteraction interaction : plugin.getInteractionManager().getAllInteractions()) {
            if (!interaction.getPlayersInRange().contains(character)) continue;
            for (ActiveObjective active : interaction.getCurrentObjectives()) {
                if (!interaction.isCompleted(character, active)) objectives.add(active);
            }
        }
        // Most objectives never outline an NPC. Without one that does, the entities are not looked through.
        objectives.removeIf(active -> !active.isRunning() || active.isCompleted() || active.getObjective().isHidden()
                || !active.getObjective().canHighlight());
        return objectives;
    }

    /** Asks only. Nothing happens if they are not met. */
    private static boolean meetsConditions(ActiveObjective active, QPlayer character) {
        if (!(active.getHolder() instanceof Quester quester)) return true;
        try (var frame = ExecutionContext.frame(character, active.getObjective())) {
            for (QCondition condition : active.getObjective().getConditions()) {
                if (!condition.checkWithoutActions(quester)) return false;
            }
            return true;
        } catch (RuntimeException broken) {
            return false; // Reported when the objective itself checks them
        }
    }

    private static void hide(Player player, Highlight highlight) {
        send(player, ClientboundSetPlayerTeamPacket.createRemovePacket(team(highlight)));
        if (highlight.entity.isValid()) sendOutline(player, highlight.entity, false);
    }

    private static void sendOutline(Player player, Entity entity, boolean outlined) {
        byte flags = 0;
        List<SynchedEntityData.DataValue<?>> values = ((CraftEntity) entity).getHandle().getEntityData().getNonDefaultValues();
        for (SynchedEntityData.DataValue<?> value : Objects.requireNonNullElse(values, List.<SynchedEntityData.DataValue<?>>of())) {
            if (value.id() == FLAGS) flags = (Byte) value.value();
        }
        if (outlined) flags |= GLOWING;
        send(player, new ClientboundSetEntityDataPacket(entity.getEntityId(),
                List.of(new SynchedEntityData.DataValue<>(FLAGS, EntityDataSerializers.BYTE, flags))));
    }

    private static PlayerTeam team(Highlight highlight) {
        PlayerTeam team = new PlayerTeam(new Scoreboard(), "qxl_npc_" + highlight.entity.getEntityId());
        team.setColor(Optional.of(highlight.bright ? BRIGHT : FAINT));
        team.getPlayers().add(highlight.entity.getUniqueId().toString());
        return team;
    }

    private static void send(Player player, Packet<?> packet) {
        ((CraftPlayer) player).getHandle().connection.send(packet);
    }
}
