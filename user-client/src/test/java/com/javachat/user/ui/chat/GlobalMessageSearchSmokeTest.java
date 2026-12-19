package com.javachat.user.ui.chat;

import com.javachat.shared.dto.ChatDtos.MessageHistoryResponse;
import com.javachat.shared.model.ChatMessage;
import com.javachat.shared.model.ChatMessageStatus;
import com.javachat.shared.model.ChatMessageType;
import com.javachat.user.mock.MockChatStore;

import javax.swing.*;
import java.awt.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public final class GlobalMessageSearchSmokeTest {
    private static ChatMessage message(long id, long chat, String text) {
        return new ChatMessage(id, chat, 2L, null, text, ChatMessageType.TEXT, ChatMessageStatus.SENT,
                Instant.ofEpochSecond(id), null, List.of());
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }

    private static <T> T find(Container root, Class<T> type) {
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) return type.cast(child);
            if (child instanceof Container c) {
                T result = find(c, type);
                if (result != null) return result;
            }
        }
        return null;
    }

    public static void main(String[] args) throws Exception {
        var store = new MockChatStore();
        store.addHistoryPage(1, List.of(message(60, 1, "Đồ án đã ẩn")), true);
        store.hideMessagesLocal(List.of(60L));
        store.addHistoryPage(4, List.of(message(61, 4, "Đồ án nhóm"), message(62, 4, "Đồ án thu hồi")), false);
        store.recallMessagesLocal(List.of(62L));
        List<GlobalMessageSearch.Hit> hits = new ArrayList<>();
        var done = new CountDownLatch(1);
        var complete = new AtomicReference<Boolean>();
        GlobalMessageSearch.History pages = (id, cursor, limit) -> {
            if (id != 1) throw new AssertionError("unexpected conversation");
            if (cursor == 50L) return new MessageHistoryResponse(List.of(message(40, 1, "Nộp đồ án")), null, false);
            return new MessageHistoryResponse(List.of(message(50, 1, "Tin cũ")), 50L, true);
        };
        SwingUtilities.invokeAndWait(() -> new GlobalMessageSearch("DO AN", store.conversationSummaries(),
                store, pages, hits::addAll, ok -> { complete.set(ok); done.countDown(); }).execute());
        check(done.await(6, TimeUnit.SECONDS) && complete.get(), "history search incomplete");
        check(hits.size() == 2, "wrong match count " + hits.size());
        check(store.messages(1).stream().noneMatch(m -> m.id() == 40), "search changed chat history");
        var failed = new CountDownLatch(1);
        List<GlobalMessageSearch.Hit> partial = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> new GlobalMessageSearch("đồ án", store.conversationSummaries(),
                store, (id, cursor, limit) -> { throw new java.io.IOException("offline"); },
                partial::addAll, ok -> { complete.set(ok); failed.countDown(); }).execute());
        check(failed.await(6, TimeUnit.SECONDS) && !complete.get() && partial.size() == 1,
                "failed page should keep local matches and flag incomplete search");
        var frame = new AtomicReference<MainFrame>();
        var input = new AtomicReference<JTextField>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                MainFrame window = new MainFrame();
                frame.set(window);
                window.setCurrentUserId(store.currentUserId());
                window.bindGlobalSearch(store, pages);
                window.setConversations(store.conversationSummaries());
                window.setOpenConversationListener(item -> {
                    long id = item.conversation().id();
                    window.setMessages(id, store.messages(id));
                });
                var panel = find(window, ConversationListPanel.class);
                input.set(find(panel, JTextField.class));
                input.get().setText("Java");
                input.get().setText("nop do an");
            });
            for (int i = 0; i < 100; i++) {
                Thread.sleep(50);
                var ready = new AtomicReference<Boolean>();
                SwingUtilities.invokeAndWait(() -> {
                    var result = find(frame.get(), GlobalSearchResults.class);
                    ready.set(result != null && find(result, JList.class).getModel().getSize() == 1);
                });
                if (ready.get()) break;
            }
            SwingUtilities.invokeAndWait(() -> {
                input.get().postActionEvent();
                check(frame.get().activeConversationId() == 1, "wrong chat");
                check(input.get().getText().isEmpty(), "search still open");
                check(!store.hasOlderHistory(1) && store.messages(1).getFirst().id() == 40, "missing old page");
                var chat = find(frame.get(), ChatPanel.class);
                try {
                    var focused = ChatPanel.class.getDeclaredField("focusedMessageId");
                    focused.setAccessible(true);
                    check(focused.getLong(chat) == 40, "wrong highlighted message");
                } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> { if (frame.get() != null) frame.get().dispose(); });
        }
        System.out.println("GlobalMessageSearchSmokeTest passed");
    }
}
