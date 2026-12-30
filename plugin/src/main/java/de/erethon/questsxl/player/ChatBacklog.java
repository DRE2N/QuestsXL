package de.erethon.questsxl.player;

import net.kyori.adventure.text.Component;

import java.util.ArrayDeque;
import java.util.List;

/** The latest chat messages of a player. Written by the network thread, read by the main thread. */
final class ChatBacklog {

    /** Minecraft does not show more messages either. */
    static final int LIMIT = 100;

    private final ArrayDeque<Component> messages = new ArrayDeque<>();

    synchronized void add(Component message) {
        if (messages.size() == LIMIT) messages.removeFirst();
        messages.addLast(message);
    }

    /** Oldest first. */
    synchronized List<Component> messages() {
        return List.copyOf(messages);
    }
}
