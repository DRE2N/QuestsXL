package de.erethon.questsxl.dialogue;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import io.papermc.paper.adventure.PaperAdventure;
import net.kyori.adventure.text.Component;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ClientboundDeleteChatPacket;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromBlockPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromEntityPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

/**
 * Takes the mouse and the number keys of a player for a dialogue, so that nothing in the world and no skill reacts to
 * them, and keeps the texts of others out of the action bar while the dialogue is there. The client draws the chat over
 * the action bar, so new chat messages wait until the dialogue is over.
 */
final class DialogueInput extends ChannelDuplexHandler {

    enum Kind { CLICK, SCROLL, KEY }

    /** @param value how far for scrolling, the index of the answer for a key */
    record Action(Kind kind, int value) {
    }

    static final int SLOTS = 9;
    /**
     * Scrolling and number keys look the same to the server: another slot is selected. From this slot one or two steps
     * are scrolling, and the keys 1 to 4 are further away.
     */
    static final int REST = 6;
    static final int KEYS = 4;

    private static final String NAME = "qxl_dialogue";
    /** Holding a button sends the same thing again and again. */
    private static final long CLICK_PAUSE_NANOS = 280_000_000;
    private static final long REST_AFTER_NANOS = 300_000_000;
    private static final long REST_TIMEOUT_NANOS = 1_000_000_000;
    /** The next dialogue can follow right away. Its handler takes over the messages that wait. */
    private static final long LINGER_MILLIS = 150;

    private record Held(Object message, ChannelPromise promise) {
    }

    private final Player player;
    private final ServerPlayer handle;
    private final Queue<Action> actions = new ConcurrentLinkedQueue<>();
    /** Chat in the order it was sent, which signed messages need. Only for the network thread. */
    private final Queue<Held> chat = new ArrayDeque<>();
    private volatile boolean capturing;
    private volatile boolean sneaking;
    private volatile boolean sneaked;
    private volatile boolean dropped;
    /** Others can use the action bar while the dialogue is hidden. */
    private volatile boolean exclusive = true;
    private volatile @Nullable ClientboundSetActionBarTextPacket own;
    /** What the client has selected, as far as it told. */
    private int slot;
    private long lastScroll;
    private long restAsked;
    private long lastClick;

    DialogueInput(@NotNull Player player) {
        this.player = player;
        handle = ((CraftPlayer) player).getHandle();
        slot = handle.getInventory().getSelectedSlot();
        sneaking = handle.getLastClientInput().shift();
    }

    void connect() {
        Channel channel = handle.connection.connection.channel;
        channel.eventLoop().execute(() -> {
            ChannelPipeline pipeline = channel.pipeline();
            if (pipeline.get("packet_handler") == null) return;
            if (pipeline.get(NAME) instanceof DialogueInput before) {
                chat.addAll(before.chat);
                before.chat.clear();
            }
            if (pipeline.get(NAME) != null) pipeline.remove(NAME);
            pipeline.addBefore("packet_handler", NAME, this);
        });
    }

    void disconnect() {
        setCapturing(false);
        Channel channel = handle.connection.connection.channel;
        channel.eventLoop().schedule(() -> {
            if (channel.pipeline().get(NAME) != this) return;
            releaseChat(channel.pipeline().context(this));
            channel.pipeline().remove(this);
        }, LINGER_MILLIS, TimeUnit.MILLISECONDS);
    }

    void setCapturing(boolean capture) {
        if (capturing == capture) return;
        actions.clear();
        sneaked = false;
        if (capture) {
            synchronized (this) {
                slot = handle.getInventory().getSelectedSlot();
                // The click that started this is still arriving
                lastClick = System.nanoTime();
                lastScroll = 0;
                restAsked = 0;
            }
            capturing = true;
            lendItems();
            return;
        }
        capturing = false;
        if (!player.isOnline()) return;
        handle.connection.send(new ClientboundSetHeldSlotPacket(handle.getInventory().getSelectedSlot()));
        player.updateInventory();
    }

    /** The client only reports a right click into the air with something in the hand. These items can't be seen. */
    void lendItems() {
        if (!capturing) return;
        ItemStack nothing = new ItemStack(Items.PAPER);
        nothing.set(DataComponents.ITEM_MODEL, Identifier.withDefaultNamespace("air"));
        nothing.set(DataComponents.ITEM_NAME, net.minecraft.network.chat.Component.empty());
        for (int index = 0; index < Inventory.getSelectionSize(); index++) {
            handle.connection.send(new ClientboundSetPlayerInventoryPacket(index, nothing));
        }
    }

    void tick() {
        if (!capturing) return;
        if (dropped) {
            dropped = false;
            lendItems();
        }
        boolean ask;
        synchronized (this) {
            long now = System.nanoTime();
            ask = slot != REST && now - lastScroll > REST_AFTER_NANOS && (restAsked == 0 || now - restAsked > REST_TIMEOUT_NANOS);
            if (ask) restAsked = now;
        }
        if (ask) handle.connection.send(new ClientboundSetHeldSlotPacket(REST));
    }

    void setExclusive(boolean exclusive) {
        if (this.exclusive == exclusive) return;
        this.exclusive = exclusive;
        if (exclusive) return;
        Channel channel = handle.connection.connection.channel;
        channel.eventLoop().execute(() -> {
            ChannelHandlerContext context = channel.pipeline().context(this);
            if (context != null) releaseChat(context);
        });
    }

    private void releaseChat(ChannelHandlerContext context) {
        if (chat.isEmpty()) return;
        for (Held held = chat.poll(); held != null; held = chat.poll()) context.write(held.message(), held.promise());
        context.flush();
    }

    private static boolean isChat(Object message) {
        return message instanceof ClientboundSystemChatPacket system && !system.overlay()
                || message instanceof ClientboundPlayerChatPacket
                || message instanceof ClientboundDisguisedChatPacket
                || message instanceof ClientboundDeleteChatPacket;
    }

    @Nullable Action poll() {
        return actions.poll();
    }

    /** Whether the player pressed the sneak key since the last call, however short. Who already sneaked has to press it again. */
    boolean pollSneak() {
        boolean pressed = sneaked;
        sneaked = false;
        return pressed;
    }

    void sendActionBar(@NotNull Component text) {
        ClientboundSetActionBarTextPacket packet = new ClientboundSetActionBarTextPacket(PaperAdventure.asVanilla(text));
        own = packet;
        handle.connection.send(packet);
    }

    @Override
    public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
        boolean foreign = message instanceof ClientboundSetActionBarTextPacket && message != own
                || message instanceof ClientboundSystemChatPacket system && system.overlay();
        if (foreign && exclusive) {
            promise.trySuccess();
            return;
        }
        if (isChat(message)) {
            if (exclusive) {
                chat.add(new Held(message, promise));
                return;
            }
            releaseChat(context);
        }
        super.write(context, message, promise);
    }

    @Override
    public void channelRead(@NotNull ChannelHandlerContext context, @NotNull Object message) throws Exception {
        if (message instanceof ServerboundPlayerInputPacket packet) {
            boolean shift = packet.input().shift();
            if (shift && !sneaking && capturing) sneaked = true;
            sneaking = shift;
        }
        if (!capturing) {
            super.channelRead(context, message);
            return;
        }
        switch (message) {
            case ServerboundSetCarriedItemPacket packet -> select(packet.getSlot());
            case ServerboundPunchPacket ignored -> click();
            case ServerboundAttackPacket ignored -> click();
            case ServerboundInteractPacket ignored -> click();
            case ServerboundUseItemPacket packet -> {
                click();
                acknowledge(packet.sequence());
            }
            case ServerboundUseItemOnPacket packet -> {
                click();
                acknowledge(packet.sequence());
            }
            case ServerboundPlayerActionPacket packet -> {
                switch (packet.getAction()) {
                    case RELEASE_USE_ITEM -> super.channelRead(context, message);
                    case DROP_ITEM, DROP_ALL_ITEMS -> dropped = true;
                    case START_DESTROY_BLOCK -> {
                        click();
                        acknowledge(packet.getSequence());
                    }
                    default -> acknowledge(packet.getSequence());
                }
            }
            case ServerboundPickItemFromBlockPacket ignored -> {
            }
            case ServerboundPickItemFromEntityPacket ignored -> {
            }
            // Would turn the lent items into real ones
            case ServerboundSetCreativeModeSlotPacket ignored -> {
            }
            default -> super.channelRead(context, message);
        }
    }

    private synchronized void select(int selected) {
        long now = System.nanoTime();
        if (restAsked != 0 && selected == REST) {
            restAsked = 0;
            slot = REST;
            return;
        }
        Action action = read(slot, selected, restAsked != 0);
        slot = selected;
        lastScroll = now;
        if (action != null) actions.add(action);
    }

    /** @param moving the client is about to jump to the resting slot, so the distance says little */
    static @Nullable Action read(int from, int to, boolean moving) {
        int steps = Math.floorMod(to - from + SLOTS / 2, SLOTS) - SLOTS / 2;
        if (steps == 0) return null;
        if (Math.abs(steps) <= 2) return new Action(Kind.SCROLL, steps);
        if (moving) return new Action(Kind.SCROLL, Integer.signum(steps));
        return to < SLOTS ? new Action(Kind.KEY, to) : null;
    }

    /** One press can send several packets. */
    private synchronized void click() {
        long now = System.nanoTime();
        if (now - lastClick > CLICK_PAUSE_NANOS) actions.add(new Action(Kind.CLICK, 1));
        lastClick = now;
    }

    /** The client takes back what it did to blocks on its own. */
    private void acknowledge(int sequence) {
        if (sequence > 0) handle.connection.send(new ClientboundBlockChangedAckPacket(sequence));
    }
}
