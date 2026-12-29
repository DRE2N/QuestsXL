package de.erethon.questsxl.animation;

import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Asks whether the client has processed everything it was sent before. It answers a ping in order and on its main
 * thread, so only after the chunks. The chunk batches of vanilla, which clients confirm on their own, are not used by Paper.
 */
public final class ClientSync {

    private static final AtomicInteger NEXT_ID = new AtomicInteger(0x51584C00);
    private static final Set<Integer> WAITING = ConcurrentHashMap.newKeySet();

    private int id;
    private boolean asked;

    /** Sends the question on the first call. */
    boolean isAnswered(Player player) {
        if (!asked) {
            asked = true;
            id = NEXT_ID.getAndIncrement();
            WAITING.add(id);
            ((CraftPlayer) player).getHandle().connection.send(new ClientboundPingPacket(id));
        }
        return !WAITING.contains(id);
    }

    void reset() {
        if (asked) WAITING.remove(id);
        asked = false;
    }

    /** Called from the network thread. */
    public static void handlePacket(Object packet) {
        if (packet instanceof ServerboundPongPacket pong) WAITING.remove(pong.getId());
    }
}
