package de.erethon.questsxl.player;

import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatBacklogTest {

    @Test
    void keepsTheLatestMessagesInOrder() {
        ChatBacklog backlog = new ChatBacklog();
        assertEquals(List.of(), backlog.messages());
        for (int i = 0; i < ChatBacklog.LIMIT + 5; i++) backlog.add(Component.text(i));
        List<Component> messages = backlog.messages();
        assertEquals(ChatBacklog.LIMIT, messages.size());
        assertEquals(Component.text(5), messages.getFirst());
        assertEquals(Component.text(ChatBacklog.LIMIT + 4), messages.getLast());
    }
}
