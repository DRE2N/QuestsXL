package de.erethon.questsxl.dialogue;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Lets an NPC look at whoever talks to it. If several players do, it stays with the first. */
final class DialogueGaze {

    private static final Map<UUID, DialogueGaze> LOOKING = new HashMap<>();
    private static final float TURN = 12;

    private final ServerPlayer player;
    private final UUID npc;
    private float restingHead;

    DialogueGaze(@NotNull Player player, @NotNull UUID npc) {
        this.player = ((CraftPlayer) player).getHandle();
        this.npc = npc;
    }

    void tick() {
        Mob mob = mob();
        if (mob == null || mob.getTarget() != null) return;
        DialogueGaze current = LOOKING.putIfAbsent(npc, this);
        if (current == null) restingHead = mob.getYHeadRot();
        else if (current != this) return;
        if (!mob.isNoAi()) {
            mob.getLookControl().setLookAt(player, 30, 30);
            return;
        }
        // Without an AI nothing turns the head
        double x = player.getX() - mob.getX(), z = player.getZ() - mob.getZ();
        float wanted = (float) Math.toDegrees(Math.atan2(-x, z));
        float body = mob.yBodyRot;
        float aside = Math.clamp(Mth.wrapDegrees(wanted - body), -75f, 75f);
        mob.setYHeadRot(Mth.approachDegrees(mob.getYHeadRot(), body + aside, TURN));
    }

    void release() {
        if (!LOOKING.remove(npc, this)) return;
        Mob mob = mob();
        if (mob != null && mob.isNoAi()) mob.setYHeadRot(restingHead);
    }

    private Mob mob() {
        Entity entity = Bukkit.getEntity(npc);
        return entity != null && ((CraftEntity) entity).getHandle() instanceof Mob mob ? mob : null;
    }
}
