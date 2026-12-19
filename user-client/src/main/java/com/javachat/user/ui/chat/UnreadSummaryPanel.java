package com.javachat.user.ui.chat;

import com.javachat.shared.dto.AiDtos;
import com.javachat.shared.dto.ChatDtos.ConversationSummary;
import com.javachat.user.mock.MockChatStore;
import com.javachat.user.net.LiveApiClient;
import com.javachat.user.ui.ActionButton;
import com.javachat.user.ui.EChatDialog;

import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public final class UnreadSummaryPanel extends JPanel {
    @FunctionalInterface
    public interface Generator {
        AiDtos.ChatResponse generate(AiDtos.ChatRequest request) throws IOException;
    }

    private final ChatPanel chat;
    private final JLabel title = new JLabel();
    private final JButton summarize = new ActionButton("Tóm tắt bằng AI", ActionButton.Style.PRIMARY);
    private final JPanel details = new JPanel(new BorderLayout());
    private UnreadSummary.Window window;
    private MockChatStore store;
    private GlobalMessageSearch.History history;
    private Generator generator;

    UnreadSummaryPanel(ChatPanel chat) {
        super(new BorderLayout(0, 6));
        this.chat = chat;
        setBackground(ChatTheme.TEAL_PALE);
        setBorder(BorderFactory.createEmptyBorder(6, 14, 6, 10));
        title.setForeground(ChatTheme.TEAL_DARK);
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.add(title);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        actions.setOpaque(false);
        actions.add(summarize);
        JButton close = new JButton("×");
        close.setToolTipText("Đóng phần tóm tắt");
        close.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 22));
        close.setForeground(ChatTheme.TEAL_DARK);
        close.setContentAreaFilled(false);
        close.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
        close.addActionListener(event -> dismiss());
        actions.add(close);
        row.add(actions, BorderLayout.EAST);
        add(row, BorderLayout.NORTH);
        details.setOpaque(false);
        add(details);
        summarize.addActionListener(event -> {
            if (window == null) return;
            summarize.setEnabled(false);
            title.setText("Đang tìm tin chưa đọc…");
            details.removeAll();
            load(window, 0);
        });
        setVisible(false);
    }

    void offer(ConversationSummary item, MockChatStore store, GlobalMessageSearch.History history, Generator generator) {
        if (item.unreadCount() <= 0 || window != null || item.lastMessage() == null) return;
        long id = item.conversation().id();
        var mine = store.conversationMembers(id).stream().filter(m -> m.userId() == store.currentUserId())
                .findFirst().orElse(null);
        if (mine == null) return;
        this.store = store;
        this.history = history;
        this.generator = generator;
        window = new UnreadSummary.Window(id, store.currentUserId(), mine.lastReadAt(),
                item.lastMessage().createdAt(), item.lastMessage().id(), item.unreadCount());
        ready();
        setVisible(true);
    }

    void dismiss() {
        window = null;
        store = null;
        history = null;
        generator = null;
        details.removeAll();
        setVisible(false);
    }

    private void ready() {
        title.setText(window.unread() + " tin chưa đọc khi mở chat");
        summarize.setEnabled(true);
        summarize.setVisible(true);
        revalidate();
        repaint();
    }

    private boolean active(UnreadSummary.Window target) {
        return window == target && chat.conversationId() == target.chat() && isShowing();
    }

    private void load(UnreadSummary.Window target, int pages) {
        long id = target.chat();
        var messages = store.messages(id);
        if (pages < 5 && store.hasOlderHistory(id) && target.needsEarlier(messages)) {
            Long cursor = store.oldestMessageId(id);
            var fetch = history;
            CompletableFuture.supplyAsync(() -> {
                try {
                    return fetch.load(id, cursor, 100);
                } catch (IOException error) {
                    throw new CompletionException(error);
                }
            }).whenCompleteAsync((page, error) -> {
                if (window != target) return;
                if (!active(target)) { ready(); return; }
                if (error != null) {
                    fail("Không tải được lịch sử. Hãy thử lại.");
                    return;
                }
                store.addHistoryPage(id, page.messages(), page.hasMore());
                chat.setHistoryPage(id, store.messages(id), store.hasOlderHistory(id));
                load(target, pages + 1);
            }, SwingUtilities::invokeLater);
            return;
        }
        var input = UnreadSummary.prepare(target, messages, user -> chat.senderName(user, "Thành viên"));
        int count = input.sources().size();
        if (count == 0) {
            title.setText("Không có văn bản để tóm tắt.");
            summarize.setVisible(false);
            return;
        }
        String notice = "Gửi " + count + " tin văn bản gần nhất trong " + target.unread()
                + " tin chưa đọc và tên người gửi đến server và nhà cung cấp AI?"
                + (input.shortened() ? "\nMột phần nội dung quá dài đã được rút gọn." : "")
                + "\nTin nhắn nhóm sẽ được gửi ở dạng đã giải mã. Chỉ bạn thấy kết quả trong ứng dụng.";
        boolean approved = EChatDialog.confirm(this, "Tóm tắt tin chưa đọc", notice, "Gửi cho AI", false);
        if (window != target) return;
        if (!approved || !active(target)) { ready(); return; }
        if (!valid(input)) { fail("Tin nhắn đã thay đổi. Hãy thử lại."); return; }
        title.setText("Đang tóm tắt " + count + " tin…");
        var ai = generator;
        CompletableFuture.supplyAsync(() -> {
            try {
                return ai.generate(new AiDtos.ChatRequest(id, input.prompt(), AiDtos.Action.SUMMARIZE));
            } catch (IOException error) {
                throw new CompletionException(error);
            }
        }).whenCompleteAsync((answer, error) -> {
            if (window != target) return;
            if (error != null) {
                fail(error.getCause() instanceof LiveApiClient.ApiException api && api.statusCode() != 400
                        ? api.getMessage() : "Chưa thể tóm tắt. Hãy thử lại sau.");
            } else if (!valid(input)) {
                fail("Tin nhắn đã thay đổi. Hãy thử lại.");
            } else {
                display(input, answer.response());
            }
        }, SwingUtilities::invokeLater);
    }

    private boolean valid(UnreadSummary.Input input) {
        var visible = new java.util.HashSet<>(store.messages(window.chat()));
        return input.sources().stream().allMatch(m -> visible.contains(m) && store.searchable(m));
    }

    private JTextArea text(String value) {
        JTextArea area = new JTextArea(value);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(false);
        area.setOpaque(false);
        area.setForeground(ChatTheme.INK);
        area.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        return area;
    }

    private void fail(String message) {
        ready();
        details.add(text(message));
        details.revalidate();
    }

    void display(UnreadSummary.Input input, String answer) {
        title.setText("AI đã tóm tắt " + input.sources().size() + "/" + window.unread() + " tin");
        summarize.setVisible(false);
        JPanel rows = new JPanel();
        rows.setBackground(getBackground());
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        for (var point : UnreadSummary.points(answer, input)) {
            JPanel row = new JPanel(new BorderLayout(8, 0));
            row.setOpaque(false);
            row.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
            row.add(text("•  " + point.text()));
            if (point.source() != null) {
                JButton source = new JButton("Tin gốc ↗");
                source.setForeground(ChatTheme.TEAL_DARK);
                source.setContentAreaFilled(false);
                source.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
                source.addActionListener(event -> chat.focusMessage(point.source()));
                row.add(source, BorderLayout.EAST);
            }
            rows.add(row);
        }
        JScrollPane scroll = new JScrollPane(rows, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.setPreferredSize(new Dimension(0, Math.min(154, rows.getComponentCount() * 34 + 20)));
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        details.add(scroll);
        revalidate();
        repaint();
    }
}
