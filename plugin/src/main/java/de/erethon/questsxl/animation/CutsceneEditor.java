package de.erethon.questsxl.animation;

import de.erethon.questsxl.QuestsXL;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSpectatorActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import org.bukkit.GameMode;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.IllegalPluginAccessException;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CutsceneEditor {

    private static final int TICK_STEP = 20;
    private static final int SNEAK_CLICK_GRACE_TICKS = 5;
    private final AnimationManager manager;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();

    CutsceneEditor(AnimationManager manager) {
        this.manager = manager;
    }

    public boolean open(Player player, QCutscene draft) {
        manager.stop(player);
        Session current = sessions.get(player.getUniqueId());
        if (current != null && player.getGameMode() == GameMode.SPECTATOR) {
            current.draft = draft;
            current.resetTick();
            show(current);
            return true;
        }
        if (current != null) {
            close(player, false);
        }

        Session session = new Session(player, draft);
        manager.markPlayer(player, session.originalMode, session.origin, null, false);
        player.setGameMode(GameMode.SPECTATOR);
        if (player.getGameMode() != GameMode.SPECTATOR) {
            manager.clearPlayer(player);
            return false;
        }
        player.setSpectatorTarget(null);
        sessions.put(player.getUniqueId(), session);
        show(session);
        return true;
    }

    public boolean close(Player player) {
        return close(player, true);
    }

    boolean close(Player player, boolean returnToOrigin) {
        Session session = sessions.remove(player.getUniqueId());
        if (session == null) {
            return false;
        }
        player.sendActionBar(Component.empty());
        try {
            if (player.getGameMode() == GameMode.SPECTATOR) {
                player.setSpectatorTarget(null);
                player.setGameMode(session.originalMode);
                if (player.getGameMode() != session.originalMode) {
                    throw new IllegalStateException("Could not restore the original game mode");
                }
                player.setAllowFlight(session.allowedFlight);
                player.setFlying(session.wasFlying);
                if (returnToOrigin && !player.teleport(session.origin)) {
                    throw new IllegalStateException("Could not return to the original location");
                }
                Entity target = session.originalTarget;
                if (returnToOrigin && target != null && target.isValid() && target.getWorld() == player.getWorld()) {
                    player.setSpectatorTarget(target);
                }
            }
            manager.clearPlayer(player);
        } catch (RuntimeException failure) {
            QuestsXL.get().getLogger().warning("Could not restore the cutscene editor for " + player.getName()
                    + ": " + failure.getMessage());
        }
        return true;
    }

    void shutdown() {
        for (Session session : List.copyOf(sessions.values())) {
            close(session.player);
        }
    }

    void refresh() {
        for (Session session : sessions.values()) {
            if (session.player.getGameMode() != GameMode.SPECTATOR || !session.player.hasPermission("qxl.admin.cutscene")) {
                close(session.player);
            } else {
                show(session);
            }
        }
    }

    public boolean selectTick(Player player, int tick) {
        Session session = sessions.get(player.getUniqueId());
        if (session == null || tick < session.minimumTick() || (session.draft.getKeyframes().isEmpty() && tick != 0)) {
            return false;
        }
        session.nextTick = tick;
        show(session);
        return true;
    }

    public void framesChanged(Player player, QCutscene draft) {
        Session session = sessions.get(player.getUniqueId());
        if (session != null && session.draft == draft) {
            session.resetTick();
            show(session);
        }
    }

    void onInput(Player player, Input input) {
        Session session = sessions.get(player.getUniqueId());
        if (session == null || player.getGameMode() != GameMode.SPECTATOR) {
            return;
        }
        Input previous = player.getCurrentInput();
        if (input.isSneak() && !previous.isSneak()) {
            session.sneakStartY = player.getLocation().getY();
            session.sneakStartTick = player.getTicksLived();
        }

        boolean timing = input.isSprint() && (input.isForward() || input.isBackward());
        if ((!timing && session.timingAnchor != null) || (!input.isSneak() && session.undoY != null)) {
            // Correct any movement below Paper's move-event threshold on release.
            correctPosition(session);
            if (!timing) session.timingAnchor = null;
            if (!input.isSneak()) session.undoY = null;
        }
        if (timing && session.timingAnchor == null) {
            session.timingAnchor = player.getLocation();
        }
        if (!timing || session.draft.getKeyframes().isEmpty()) {
            return;
        }

        boolean forward = input.isForward() && !(previous.isSprint() && previous.isForward());
        boolean backward = input.isBackward() && !(previous.isSprint() && previous.isBackward());
        if (forward != backward) {
            long tick = session.nextTick + (forward ? TICK_STEP : -TICK_STEP);
            session.nextTick = (int) Math.clamp(tick, Math.min(session.minimumTick(), Integer.MAX_VALUE), Integer.MAX_VALUE);
            show(session);
        }
    }

    void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Session session = sessions.get(player.getUniqueId());
        if (session == null || player.getGameMode() != GameMode.SPECTATOR || event instanceof PlayerTeleportEvent
                || (session.timingAnchor == null && session.undoY == null)) {
            return;
        }
        Location destination = event.getTo();
        Location corrected = anchoredPosition(session, destination);
        if (!corrected.equals(destination)) {
            event.setTo(corrected);
        }
    }

    private static Location anchoredPosition(Session session, Location position) {
        Location corrected = position.clone();
        if (session.timingAnchor != null && session.timingAnchor.getWorld() == position.getWorld()) {
            corrected.setX(session.timingAnchor.getX());
            corrected.setZ(session.timingAnchor.getZ());
        }
        if (session.undoY != null) {
            corrected.setY(session.undoY);
        }
        return corrected;
    }

    private static void correctPosition(Session session) {
        if (session.timingAnchor == null && session.undoY == null) {
            return;
        }
        Location current = session.player.getLocation();
        Location corrected = anchoredPosition(session, current);
        if (!corrected.equals(current)) {
            session.player.teleport(corrected);
        }
    }

    public boolean handlePacket(ServerPlayer player, Object packet) {
        boolean left = packet instanceof ServerboundSpectatorActionPacket;
        boolean rightBlock = packet instanceof ServerboundUseItemOnPacket;
        if (!left && !rightBlock && !(packet instanceof ServerboundInteractPacket)
                && !(packet instanceof ServerboundPlayerInputPacket)) {
            return false;
        }
        Session session = sessions.get(player.getUUID());
        QuestsXL plugin = QuestsXL.get();
        if (session == null || !plugin.isEnabled()) {
            return false;
        }
        if (packet instanceof ServerboundPlayerInputPacket input) {
            session.sneaking = input.input().shift();
            return false;
        }
        boolean undo = session.sneaking;
        try {
            plugin.getServer().getScheduler().runTask(plugin, () -> handleClick(player, packet, session, left, undo));
        } catch (IllegalPluginAccessException ignored) {
            return false; // A click can arrive as the plugin is disabling.
        }
        return true;
    }

    private void handleClick(ServerPlayer player, Object packet, Session session, boolean left, boolean undo) {
        if (packet instanceof ServerboundUseItemOnPacket block && block.sequence() >= 0) {
            player.connection.ackBlockChangesUpTo(block.sequence());
        }
        if (sessions.get(player.getUUID()) != session || session.player.getGameMode() != GameMode.SPECTATOR
                || !session.player.hasPermission("qxl.admin.cutscene")) {
            return;
        }
        if (left) {
            if (undo) {
                if (session.undoY == null) {
                    // Shift can start moving the camera before the click arrives.
                    int sinceSneak = session.player.getTicksLived() - session.sneakStartTick;
                    session.undoY = sinceSneak <= SNEAK_CLICK_GRACE_TICKS
                            ? session.sneakStartY : session.player.getLocation().getY();
                }
                correctPosition(session);
                if (!session.player.getCurrentInput().isSneak()) session.undoY = null;
                removeLast(session);
            } else {
                correctPosition(session);
                addFrame(session);
            }
            return;
        }
        boolean mainHand = (packet instanceof ServerboundUseItemOnPacket block && block.hand() == InteractionHand.MAIN_HAND)
                || (packet instanceof ServerboundInteractPacket interact && interact.hand() == InteractionHand.MAIN_HAND);
        if (mainHand) {
            // The client repeats use packets every four ticks while right-click is held.
            int now = session.player.getTicksLived();
            boolean repeated = now - session.lastUseTick <= 6;
            session.lastUseTick = now;
            if (!repeated) removeLast(session);
        }
    }

    private void addFrame(Session session) {
        try {
            session.draft.addKeyframe(session.nextTick, session.player.getEyeLocation());
            int tick = session.nextTick;
            session.resetTick();
            show(session, "Added at " + tick + "t", NamedTextColor.GREEN);
        } catch (IllegalArgumentException failure) {
            show(session, failure.getMessage(), NamedTextColor.RED);
        }
    }

    private void removeLast(Session session) {
        List<QCutscene.Keyframe> frames = session.draft.getKeyframes();
        if (frames.isEmpty()) {
            show(session, "No keyframes to remove", NamedTextColor.RED);
            return;
        }
        try {
            session.draft.removeKeyframe(frames.size() - 1);
            int removedTick = frames.getLast().tick();
            session.nextTick = removedTick;
            show(session, "Removed " + removedTick + "t", NamedTextColor.YELLOW);
        } catch (IllegalStateException failure) {
            show(session, failure.getMessage(), NamedTextColor.RED);
        }
    }

    private static void show(Session session) {
        show(session, null, NamedTextColor.GRAY);
    }

    private static void show(Session session, String feedback, NamedTextColor color) {
        Component status = Component.text(session.draft.getId() + "  |  Next: " + session.nextTick + "t", NamedTextColor.GOLD);
        if (feedback != null) {
            status = status.append(Component.text("  |  " + feedback, color));
        }
        session.player.sendActionBar(status.append(Component.text(
                "  |  L-click: add  •  R-click / Sneak+L: undo  •  Sprint+W/S: ±20t",
                NamedTextColor.GRAY)));
    }

    private static final class Session {
        private final Player player;
        private final GameMode originalMode;
        private final boolean allowedFlight;
        private final boolean wasFlying;
        private final Location origin;
        private final Entity originalTarget;
        private QCutscene draft;
        private int nextTick;
        private int lastUseTick = -10;
        private volatile boolean sneaking;
        private Location timingAnchor;
        private double sneakStartY;
        private int sneakStartTick;
        private Double undoY;

        private Session(Player player, QCutscene draft) {
            this.player = player;
            this.originalMode = player.getGameMode();
            this.allowedFlight = player.getAllowFlight();
            this.wasFlying = player.isFlying() && allowedFlight;
            this.origin = player.getLocation();
            this.originalTarget = originalMode == GameMode.SPECTATOR ? player.getSpectatorTarget() : null;
            this.draft = draft;
            this.sneaking = player.getCurrentInput().isSneak();
            this.sneakStartY = origin.getY();
            this.sneakStartTick = player.getTicksLived();
            resetTick();
        }

        private long minimumTick() {
            return draft.getKeyframes().isEmpty() ? 0 : draft.duration() + 1L;
        }

        private void resetTick() {
            nextTick = draft.getKeyframes().isEmpty() ? 0
                    : (int) Math.min(Integer.MAX_VALUE, draft.duration() + (long) TICK_STEP);
        }
    }
}
