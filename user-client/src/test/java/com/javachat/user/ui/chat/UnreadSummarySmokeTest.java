package com.javachat.user.ui.chat;

import com.javachat.shared.dto.ChatDtos.ConversationSummary;
import com.javachat.shared.model.*;
import com.javachat.user.mock.MockChatStore;

import javax.swing.*;
import java.time.Instant;
import java.util.*;

public final class UnreadSummarySmokeTest {
    private static ChatMessage message(int n, long user, String text, ChatMessageType type, ChatMessageStatus status) {
        return new ChatMessage(n, 8, user, null, text, type, status, Instant.ofEpochSecond(n), null, List.of());
    }

    private static ChatMessage text(int n, long user) {
        return message(n, user, "message-" + n, ChatMessageType.TEXT, ChatMessageStatus.SENT);
    }

    public static void main(String[] args) throws Exception {
        var window = new UnreadSummary.Window(8, 1, Instant.ofEpochSecond(2), Instant.ofEpochSecond(9), 9, 6);
        var messages = List.of(text(1, 2), text(2, 2), text(3, 2), text(4, 1),
                message(5, 2, "file", ChatMessageType.FILE, ChatMessageStatus.SENT),
                message(6, 2, "deleted", ChatMessageType.TEXT, ChatMessageStatus.DELETED),
                message(7, 2, "[Tin nhắn mã hóa]", ChatMessageType.TEXT, ChatMessageStatus.SENT),
                message(8, 2, "system", ChatMessageType.SYSTEM, ChatMessageStatus.SENT), text(9, 3), text(10, 2));
        var input = UnreadSummary.prepare(window, messages, id -> "user" + id);
        assert input.sources().equals(List.of(text(3, 2), text(9, 3)));
        assert input.prompt().contains("user3") && !input.prompt().contains("deleted");
        var points = UnreadSummary.points("[2] Hẹn họp\n[99] Không rõ nguồn\n[1] Báo cáo", input);
        assert points.getFirst().source() == 9 && points.getLast().source() == 3;
        assert points.get(1).source() == null;
        var many = new ArrayList<ChatMessage>();
        for (int i = 1; i <= 250; i++) many.add(text(i, 2));
        var large = new UnreadSummary.Window(8, 1, null, Instant.ofEpochSecond(250), 250, 250);
        assert large.needsEarlier(many.subList(220, 250));
        assert !large.needsEarlier(many);
        var recent = UnreadSummary.prepare(large, many, id -> "Lâm");
        assert recent.sources().size() == 200 && recent.sources().getFirst().id() == 51;
        var limited = UnreadSummary.prepare(large, many, id -> "x".repeat(500));
        assert limited.prompt().length() <= 24000 && limited.shortened();
        SwingUtilities.invokeAndWait(() -> {
            var store = new MockChatStore();
            var chats = store.conversationSummaries();
            var first = chats.getFirst();
            var item = new ConversationSummary(first.conversation(), first.title(), null, first.lastMessage(), 5);
            var chat = new ChatPanel();
            chat.setConversation(item);
            chat.unreadSummary.offer(item, store, null, request -> { throw new AssertionError("Auto send"); });
            assert chat.unreadSummary.isVisible();
            chat.unreadSummary.display(input, "[2] Hẹn họp");
            chat.setConversation(chats.getLast());
            assert !chat.unreadSummary.isVisible();
        });
        System.out.println("UnreadSummarySmokeTest passed");
    }
}
