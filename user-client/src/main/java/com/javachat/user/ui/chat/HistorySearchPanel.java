package com.javachat.user.ui.chat;

import com.javachat.shared.model.ChatMessage;
import com.javachat.shared.model.ChatMessageStatus;
import com.javachat.shared.model.ChatMessageType;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.Normalizer;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

/** Filters the active conversation's decrypted messages as history pages arrive. */
final class HistorySearchPanel extends JPanel {
    private static final Color INK = ChatTheme.INK;
    private static final Color MUTED = ChatTheme.MUTED;
    private static final Color BLUE = ChatTheme.TEAL;
    private static final Color BORDER = ChatTheme.BORDER;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd/MM/yyyy · HH:mm");

    private final JTextField query = new JTextField();
    private final JLabel scope = new JLabel();
    private final JLabel count = new JLabel();
    private final JPanel results = new ResultStack();
    private final List<ChatMessage> messages = new ArrayList<>();
    private LongConsumer selectMessage = ignored -> { };
    private Runnable close = () -> { };
    private Consumer<String> queryListener = ignored -> { };
    private long currentUserId;
    private boolean loading;
    private boolean failed;

    HistorySearchPanel() {
        super(new BorderLayout());
        setBackground(ChatTheme.MILK);
        setPreferredSize(new Dimension(310, 600));
        setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, BORDER));

        JPanel top = new JPanel();
        top.setBackground(ChatTheme.MILK);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setBorder(BorderFactory.createEmptyBorder(20, 18, 14, 18));
        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        heading.setAlignmentX(LEFT_ALIGNMENT);
        JLabel title = new JLabel("Tìm trong hội thoại");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
        title.setForeground(INK);
        heading.add(title, BorderLayout.CENTER);
        JButton closeButton = new JButton("×");
        closeButton.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 22));
        closeButton.setForeground(MUTED);
        closeButton.setBorder(null);
        closeButton.setContentAreaFilled(false);
        closeButton.setFocusPainted(false);
        closeButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        closeButton.setToolTipText("Đóng tìm kiếm");
        closeButton.addActionListener(event -> close.run());
        heading.add(closeButton, BorderLayout.EAST);
        top.add(heading);
        top.add(Box.createVerticalStrut(7));
        scope.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        scope.setForeground(MUTED);
        scope.setAlignmentX(LEFT_ALIGNMENT);
        top.add(scope);
        top.add(Box.createVerticalStrut(15));
        query.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        query.setForeground(INK);
        query.setToolTipText("Tìm theo chuỗi nội dung trong toàn bộ hội thoại; bấm kết quả để đến tin nhắn");
        query.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(10, 11, 10, 11)));
        query.setMaximumSize(new Dimension(Integer.MAX_VALUE, 39));
        query.setAlignmentX(LEFT_ALIGNMENT);
        top.add(query);
        top.add(Box.createVerticalStrut(11));
        count.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        count.setForeground(MUTED);
        count.setAlignmentX(LEFT_ALIGNMENT);
        top.add(count);
        add(top, BorderLayout.NORTH);

        results.setLayout(new BoxLayout(results, BoxLayout.Y_AXIS));
        results.setBackground(ChatTheme.MILK);
        results.setBorder(BorderFactory.createEmptyBorder(0, 10, 14, 10));
        JScrollPane scroll = new JScrollPane(results);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(ChatTheme.MILK);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);

        query.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { queryChanged(); }
            public void removeUpdate(DocumentEvent event) { queryChanged(); }
            public void changedUpdate(DocumentEvent event) { queryChanged(); }
        });
        refresh();
    }

    void setConversationTitle(String title) {
        scope.setText("Trong: " + title);
        query.setText("");
        refresh();
    }

    void setCurrentUserId(long userId) {
        currentUserId = userId;
        refresh();
    }

    void setMessages(List<ChatMessage> history) {
        messages.clear();
        if (history != null) messages.addAll(history);
        refresh();
    }

    void setSelectMessageListener(LongConsumer listener) {
        selectMessage = listener == null ? ignored -> { } : listener;
    }

    void setCloseListener(Runnable listener) {
        close = listener == null ? () -> { } : listener;
    }

    void setQueryListener(Consumer<String> listener) {
        queryListener = listener == null ? ignored -> { } : listener;
    }

    String searchQuery() {
        return query.getText().strip();
    }

    void setSearchState(boolean loading, boolean failed) {
        this.loading = loading;
        this.failed = failed;
        refresh();
    }

    void focusSearch() {
        query.requestFocusInWindow();
    }

    private void queryChanged() {
        refresh();
        queryListener.accept(searchQuery());
    }

    private void refresh() {
        results.removeAll();
        String needle = fold(searchQuery());
        if (needle.isEmpty()) {
            count.setText("Tìm trong toàn bộ hội thoại");
            showHint("Nhập chuỗi nội dung để bắt đầu tìm kiếm");
        } else {
            int matches = 0;
            for (ChatMessage message : messages) {
                if (message == null || message.status() == ChatMessageStatus.DELETED
                        || message.messageType() == ChatMessageType.SYSTEM) continue;
                String content = message.content();
                if (content == null || !fold(content).contains(needle)) continue;
                results.add(resultButton(message));
                results.add(Box.createVerticalStrut(5));
                matches++;
            }
            count.setText(matches + " kết quả" + (loading ? " · đang tìm tiếp..."
                    : failed ? " · chưa tải hết lịch sử" : ""));
            if (matches == 0) showHint(failed ? "Không tải được tin nhắn cũ. Hãy sửa chuỗi tìm kiếm để thử lại."
                    : loading ? "Đang tìm trong tin nhắn cũ..." : "Không tìm thấy tin nhắn phù hợp");
        }
        results.revalidate();
        results.repaint();
    }

    private void showHint(String text) {
        JLabel hint = new JLabel(text, SwingConstants.CENTER);
        hint.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        hint.setForeground(MUTED);
        hint.setAlignmentX(LEFT_ALIGNMENT);
        hint.setBorder(BorderFactory.createEmptyBorder(26, 7, 0, 7));
        results.add(hint);
    }

    private JButton resultButton(ChatMessage message) {
        JButton button = new JButton();
        button.setLayout(new BorderLayout(0, 6));
        button.setBackground(ChatTheme.TEAL_PALE);
        button.setOpaque(true);
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(10, 11, 10, 11)));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setAlignmentX(LEFT_ALIGNMENT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 78));
        JLabel sender = new JLabel(message.senderId() != null && message.senderId() == currentUserId
                ? "Bạn" : "Tin nhắn nhận được");
        sender.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        sender.setForeground(BLUE);
        JLabel snippet = new JLabel(clip(message.content().replaceAll("\\s+", " "), 56));
        snippet.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        snippet.setForeground(INK);
        JLabel when = new JLabel(message.createdAt() == null ? "" : WHEN.format(
                message.createdAt().atZone(ZoneId.systemDefault())));
        when.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        when.setForeground(MUTED);
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(sender, BorderLayout.WEST);
        top.add(when, BorderLayout.EAST);
        button.add(top, BorderLayout.NORTH);
        button.add(snippet, BorderLayout.CENTER);
        button.addActionListener(event -> selectMessage.accept(message.id()));
        forwardClicksToButton(button, top);
        forwardClicksToButton(button, snippet);
        return button;
    }

    private static void forwardClicksToButton(JButton button, Component child) {
        child.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        child.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (event.getButton() == MouseEvent.BUTTON1) button.doClick();
            }
        });
        if (child instanceof Container container)
            for (Component nested : container.getComponents()) forwardClicksToButton(button, nested);
    }

    private static String clip(String text, int limit) {
        return text.length() > limit ? text.substring(0, limit - 1) + "…" : text;
    }

    private static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd').replace('Đ', 'D')
                .toLowerCase(Locale.ROOT);
    }

    private static final class ResultStack extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 18;
        }
        @Override public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return Math.max(18, visibleRect.height - 30);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
