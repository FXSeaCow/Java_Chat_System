package com.javachat.user.ui.chat;

import com.javachat.shared.dto.ChatDtos.ConversationSummary;
import com.javachat.shared.model.ChatMessage;
import com.javachat.shared.model.ChatMessageStatus;
import com.javachat.shared.model.ChatMessageType;
import com.javachat.shared.model.Conversation;
import com.javachat.shared.model.ConversationType;

import javax.swing.JButton;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Older history is requested on demand and hidden after the last page. */
public final class ChatHistoryPagingSmokeTest {
    private ChatHistoryPagingSmokeTest() { }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ChatPanel panel = new ChatPanel();
            AtomicInteger requests = new AtomicInteger();
            panel.setLoadOlderListener(id -> {
                if (id == 7L) requests.incrementAndGet();
            });
            Instant now = Instant.parse("2026-11-30T00:00:00Z");
            panel.setConversation(new ConversationSummary(new Conversation(7L, ConversationType.DIRECT,
                    1L, now, now), "Friend", null, null, 0));
            panel.setMessages(List.of(message(2L)));
            panel.setHistoryLoadState(7L, true, false, false);
            JButton older = findOlderButton(panel);
            require(older != null, "load older button missing");
            older.doClick();
            require(requests.get() == 1, "older page was not requested");

            panel.setHistoryPage(7L, List.of(message(1L), message(2L)), false);
            require(findOlderButton(panel) == null, "load older button remained after final page");
        });
        System.out.println("ChatHistoryPagingSmokeTest passed");
    }

    private static JButton findOlderButton(Component component) {
        if (component instanceof JButton button && button.getText() != null
                && button.getText().contains("tin nhắn cũ")) return button;
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                JButton found = findOlderButton(child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static ChatMessage message(long id) {
        return new ChatMessage(id, 7L, 2L, null, "Message " + id,
                ChatMessageType.TEXT, ChatMessageStatus.SENT,
                Instant.parse("2026-11-30T00:00:00Z").plusSeconds(id), null, List.of());
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
}
