package com.javachat.user.ui.chat;

import com.javachat.shared.dto.ChatDtos.ConversationSummary;
import com.javachat.user.mock.MockChatStore;
import com.javachat.user.ui.chat.GlobalMessageSearch.Hit;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;

final class GlobalSearchResults extends JPanel {
    private final DefaultListModel<Hit> model = new DefaultListModel<>();
    private final JList<Hit> results = new JList<>(model) {
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
    };
    private final JLabel status = new JLabel();
    private final JButton retry = new JButton("Thử lại");
    private final Timer debounce = new Timer(300, e -> start());
    private GlobalMessageSearch worker;
    private MockChatStore store;
    private GlobalMessageSearch.History history;
    private final Consumer<Hit> open;
    private String query = "";
    private List<ConversationSummary> chats = List.of();
    private int generation;

    GlobalSearchResults(Consumer<Hit> open) {
        super(new BorderLayout());
        this.open = open;
        debounce.setRepeats(false);
        setOpaque(false);
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(2, 20, 10, 16));
        status.setForeground(ChatTheme.MUTED);
        status.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        header.add(status);
        retry.setForeground(ChatTheme.TEAL_DARK);
        retry.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 0));
        retry.setContentAreaFilled(false);
        retry.addActionListener(e -> restart());
        header.add(retry, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);
        results.setBackground(ChatTheme.MILK);
        results.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        results.setFixedCellHeight(68);
        results.setFixedCellWidth(280);
        results.setCellRenderer(new ResultRow());
        results.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        results.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int i = results.locationToIndex(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && i >= 0 && results.getCellBounds(i, i).contains(e.getPoint()))
                    activate(model.get(i));
            }
        });
        results.registerKeyboardAction(e -> openSelected(), KeyStroke.getKeyStroke("ENTER"), WHEN_FOCUSED);
        JScrollPane scroll = new JScrollPane(results);
        scroll.getViewport().setBackground(ChatTheme.MILK);
        ConversationListPanel.thinScroll(scroll);
        add(scroll);
    }

    void bind(MockChatStore store, GlobalMessageSearch.History history) {
        this.store = store;
        this.history = history;
    }

    void search(String text, List<ConversationSummary> items) {
        if (!query.isEmpty() && text.strip().equals(query) && items.equals(chats)
                && java.util.Collections.list(model.elements()).stream()
                .allMatch(hit -> hit.message() == null || store.searchable(hit.message()))) return;
        query = text.strip();
        chats = items;
        restart();
    }

    private void restart() {
        generation++;
        debounce.stop();
        if (worker != null) worker.cancel(true);
        worker = null;
        model.clear();
        retry.setVisible(false);
        if (query.isEmpty()) return;
        status.setText("Đang tìm tin nhắn…");
        debounce.restart();
    }

    private void start() {
        final int token = generation;
        worker = new GlobalMessageSearch(query, chats, store, history, batch -> {
            if (token != generation) return;
            Hit selected = results.getSelectedValue();
            var hits = java.util.Collections.list(model.elements());
            for (Hit hit : batch)
                if (hit.message() == null || store.searchable(hit.message())) hits.add(hit);
            hits.sort(Hit.ORDER);
            model.clear();
            model.addAll(hits);
            if (selected != null) results.setSelectedValue(selected, false);
            status.setText(model.size() + " kết quả · đang tìm tiếp…");
        }, complete -> {
            if (token != generation) return;
            worker = null;
            status.setText(!complete ? model.size() + " kết quả · chưa tải hết"
                    : model.isEmpty() ? "Không tìm thấy kết quả" : model.size() + " kết quả");
            retry.setVisible(!complete);
        });
        worker.execute();
    }

    void openSelected() {
        if (!model.isEmpty()) activate(model.get(Math.max(0, results.getSelectedIndex())));
    }

    private void activate(Hit hit) {
        if (hit.prepare(store)) open.accept(hit);
        else restart();
    }

    void focusFirst() {
        if (model.isEmpty()) return;
        results.setSelectedIndex(0);
        results.requestFocusInWindow();
    }

    @Override public void removeNotify() {
        search("", List.of());
        super.removeNotify();
    }

    private static final class ResultRow extends JPanel implements ListCellRenderer<Hit> {
        private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd/MM/yy HH:mm")
                .withZone(ZoneId.systemDefault());
        private final JLabel title = new JLabel();
        private final JLabel date = new JLabel();
        private final JLabel snippet = new JLabel();
        private final JPanel avatar = new JPanel(new GridBagLayout());

        ResultRow() {
            super(new BorderLayout(10, 0));
            setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
            avatar.setOpaque(false);
            add(avatar, BorderLayout.WEST);
            JPanel lines = new JPanel(new GridLayout(2, 1));
            lines.setOpaque(false);
            JPanel heading = new JPanel(new BorderLayout(5, 0));
            heading.setOpaque(false);
            title.putClientProperty("html.disable", true);
            title.setForeground(ChatTheme.INK);
            title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            date.setForeground(ChatTheme.MUTED);
            date.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
            snippet.putClientProperty("html.disable", true);
            snippet.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            heading.add(title);
            heading.add(date, BorderLayout.EAST);
            lines.add(heading);
            lines.add(snippet);
            add(lines);
        }

        @Override public Component getListCellRendererComponent(JList<? extends Hit> list, Hit hit, int index,
                                                                 boolean selected, boolean focus) {
            setBackground(selected ? ChatTheme.TEAL_PALE : ChatTheme.MILK);
            avatar.removeAll();
            avatar.add(ConversationListPanel.avatar(hit.chat(), 36));
            title.setText(ConversationListPanel.title(hit.chat()));
            var message = hit.message();
            date.setText(message == null ? "Hội thoại" : message.createdAt() == null ? "" : WHEN.format(message.createdAt()));
            snippet.setText(hit.snippet());
            snippet.setForeground(message == null ? ChatTheme.TEAL_DARK : ChatTheme.INK);
            return this;
        }
    }
}
