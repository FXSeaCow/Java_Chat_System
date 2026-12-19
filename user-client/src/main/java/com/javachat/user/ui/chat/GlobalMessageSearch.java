package com.javachat.user.ui.chat;

import com.javachat.shared.dto.ChatDtos.ConversationSummary;
import com.javachat.shared.dto.ChatDtos.MessageHistoryResponse;
import com.javachat.shared.model.ChatMessage;
import com.javachat.shared.model.ChatMessageStatus;
import com.javachat.shared.model.ChatMessageType;
import com.javachat.user.mock.MockChatStore;

import javax.swing.SwingWorker;
import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;

/** Search decrypted history without changing the active conversation or its read state. */
public final class GlobalMessageSearch extends SwingWorker<Boolean, GlobalMessageSearch.Hit> {
    @FunctionalInterface
    public interface History {
        MessageHistoryResponse load(long id, Long before, int limit) throws IOException;
    }

    private record Source(ConversationSummary chat, List<ChatMessage> recent, boolean more) {}
    private record Page(Page newer, MessageHistoryResponse response) {}
    record Hit(ConversationSummary chat, ChatMessage message, String snippet, Page page) {
        static final Comparator<Hit> ORDER = Comparator.comparing((Hit hit) -> hit.message != null)
                .thenComparing(hit -> hit.message == null ? hit.chat.conversation().updatedAt() : hit.message.createdAt(),
                        Comparator.nullsLast(Comparator.<Instant>reverseOrder()))
                .thenComparingLong(hit -> hit.message == null ? 0 : -hit.message.id());

        // Import only the contiguous pages needed by the selected result.
        boolean prepare(MockChatStore store) {
            if (message == null) return true;
            if (!store.searchable(message)) return false;
            long id = chat.conversation().id();
            if (page != null && store.hasOlderHistory(id)) {
                List<ChatMessage> history = new ArrayList<>();
                for (Page p = page; p != null; p = p.newer) history.addAll(p.response.messages());
                store.addHistoryPage(id, history, page.response.hasMore());
            }
            return store.messages(id).stream().anyMatch(m -> m.id() == message.id() && store.searchable(m));
        }
    }

    private boolean unavailable;
    private final List<Source> sources;
    private final History history;
    private final String needle;
    private final Consumer<List<Hit>> append;
    private final Consumer<Boolean> finish;

    GlobalMessageSearch(String query, List<ConversationSummary> chats, MockChatStore store, History history,
                        Consumer<List<Hit>> append, Consumer<Boolean> finish) {
        this.history = history;
        this.needle = HistorySearchPanel.fold(query.strip().replaceAll("\\s+", " "));
        this.append = append;
        this.finish = finish;
        // The store is owned by the Swing event thread. Only immutable snapshots cross to the worker.
        sources = chats.stream().map(chat -> {
            long id = chat.conversation().id();
            return new Source(chat, store.messages(id), store.hasOlderHistory(id));
        }).toList();
    }

    @Override protected Boolean doInBackground() {
        if (needle.isEmpty()) return true;
        boolean complete = true;
        for (Source source : sources) {
            if (isCancelled()) return false;
            if (HistorySearchPanel.fold(ConversationListPanel.title(source.chat)).contains(needle))
                publish(new Hit(source.chat, null, "Mở cuộc trò chuyện", null));
            scan(source.chat, source.recent, null);
        }
        for (Source source : sources) {
            if (isCancelled()) return false;
            if (!source.more) continue;
            if (history == null) { complete = false; continue; }
            Long before = source.recent.isEmpty() ? null : source.recent.getFirst().id();
            Set<Long> cursors = new HashSet<>();
            Page page = null;
            try {
                while (!isCancelled()) {
                    if (!cursors.add(before)) { complete = false; break; }
                    var response = history.load(source.chat.conversation().id(), before, 100);
                    if (isCancelled()) return false;
                    page = new Page(page, response);
                    scan(source.chat, response.messages(), page);
                    if (!response.hasMore()) break;
                    before = response.nextBeforeMessageId();
                    if (before == null) { complete = false; break; }
                }
            } catch (IOException | RuntimeException error) {
                complete = false; // Keep results from other conversations available.
            }
        }
        return complete && !unavailable;
    }

    private void scan(ConversationSummary chat, List<ChatMessage> messages, Page page) {
        for (ChatMessage message : messages) {
            if (isCancelled()) return;
            if (message.conversationId() != chat.conversation().id() || message.status() == ChatMessageStatus.DELETED
                    || message.messageType() == ChatMessageType.SYSTEM || message.content() == null) continue;
            String text = message.content().replaceAll("\\s+", " ").strip();
            if (text.equals("[Tin nhắn mã hóa]") || text.equals("[Không thể giải mã tin nhắn]")) {
                unavailable = true;
                continue;
            }
            int index = HistorySearchPanel.fold(text).indexOf(needle);
            if (index < 0) continue;
            int start = Math.max(0, Math.min(index, text.length()) - 8);
            if (start > 0 && start < text.length() && Character.isLowSurrogate(text.charAt(start))) start--;
            String snippet = text.substring(start, Math.min(text.length(), start + 120));
            publish(new Hit(chat, message, (start > 0 ? "…" : "") + snippet, page));
        }
    }

    @Override protected void process(List<Hit> hits) {
        if (!isCancelled()) append.accept(hits);
    }

    @Override protected void done() {
        if (isCancelled()) return;
        boolean complete;
        try { complete = get(); }
        catch (java.util.concurrent.ExecutionException error) { complete = false; }
        catch (InterruptedException error) { Thread.currentThread().interrupt(); complete = false; }
        finish.accept(complete);
    }
}
