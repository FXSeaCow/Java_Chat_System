package com.javachat.user.ui.friends;

import com.javachat.user.ui.chat.ChatTheme;
import com.javachat.user.ui.ActionButton;

import com.javachat.shared.dto.FriendDtos.SendRequest;
import com.javachat.shared.model.User;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/** UI-only people finder. Network search and friend requests are supplied through callbacks. */
public final class PeopleSearchPanel extends JPanel {
    private static final Color INK = ChatTheme.INK;
    private static final Color MUTED = ChatTheme.MUTED;
    private static final Color BLUE = ChatTheme.TEAL;
    private static final Color BORDER = ChatTheme.BORDER;

    private final List<User> people = new ArrayList<>();
    private final Set<Long> friends = new HashSet<>();
    private final Set<Long> pending = new HashSet<>();
    private final DefaultListModel<User> model = new DefaultListModel<>();
    private final JList<User> results = new JList<>(model);
    private final JTextField search = new JTextField();
    private final JLabel status = new JLabel("Nhập tên hoặc tên đăng nhập để tìm kiếm", SwingConstants.CENTER);
    private Consumer<String> searchListener = ignored -> { };
    private Consumer<SendRequest> addFriendListener = ignored -> { };
    private Consumer<User> chatListener = ignored -> { };
    private Consumer<User> groupListener = ignored -> { };

    public PeopleSearchPanel() {
        super(new BorderLayout());
        setBackground(ChatTheme.CREAM);
        setBorder(BorderFactory.createEmptyBorder(30, 38, 30, 38));

        JPanel content = new JPanel(new BorderLayout(0, 20));
        content.setBackground(ChatTheme.MILK);
        content.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER), BorderFactory.createEmptyBorder(30, 34, 30, 34)));

        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Tìm người");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
        title.setForeground(INK);
        title.setAlignmentX(LEFT_ALIGNMENT);
        header.add(title);
        header.add(Box.createVerticalStrut(7));
        JLabel hint = new JLabel("Tìm bạn bè mới trên Java Chat");
        hint.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        hint.setForeground(MUTED);
        hint.setAlignmentX(LEFT_ALIGNMENT);
        header.add(hint);
        header.add(Box.createVerticalStrut(22));
        JPanel searchRow = new JPanel(new BorderLayout(10, 0));
        searchRow.setOpaque(false);
        search.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
        search.setToolTipText("Tìm theo tên hiển thị hoặc tên đăng nhập");
        search.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(11, 13, 11, 13)));
        JButton searchButton = button("Tìm kiếm");
        searchButton.addActionListener(event -> {
            filter();
            searchListener.accept(search.getText().strip());
            if (!model.isEmpty()) {
                results.setSelectedIndex(0);
                results.requestFocusInWindow();
            }
        });
        search.addActionListener(event -> searchButton.doClick());
        searchRow.add(search, BorderLayout.CENTER);
        searchRow.add(searchButton, BorderLayout.EAST);
        searchRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        searchRow.setAlignmentX(LEFT_ALIGNMENT);
        header.add(searchRow);
        content.add(header, BorderLayout.NORTH);

        results.setCellRenderer(new PersonRenderer());
        results.setFixedCellHeight(76);
        results.setBackground(ChatTheme.MILK);
        results.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JButton chat = new ActionButton("Nhắn tin", ActionButton.Style.PRIMARY);
        JButton group = new ActionButton("Tạo nhóm", ActionButton.Style.SECONDARY);
        JButton addFriend = new ActionButton("Kết bạn", ActionButton.Style.SECONDARY);
        chat.setEnabled(false);
        group.setEnabled(false);
        addFriend.setEnabled(false);
        results.addListSelectionListener(event -> {
            User user = results.getSelectedValue();
            chat.setEnabled(user != null);
            group.setEnabled(user != null);
            addFriend.setEnabled(user != null && !friends.contains(user.id()) && !pending.contains(user.id()));
        });
        chat.addActionListener(event -> chatListener.accept(results.getSelectedValue()));
        group.addActionListener(event -> groupListener.accept(results.getSelectedValue()));
        addFriend.addActionListener(event -> {
            User user = results.getSelectedValue();
            addFriendListener.accept(new SendRequest(user.id()));
        });
        JScrollPane scroll = new JScrollPane(results);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        content.add(scroll, BorderLayout.CENTER);
        status.setForeground(MUTED);
        status.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        JPanel footer = new JPanel(new BorderLayout(0, 8));
        footer.setOpaque(false);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.setOpaque(false);
        actions.add(addFriend);
        actions.add(group);
        actions.add(chat);
        footer.add(status, BorderLayout.NORTH);
        footer.add(actions, BorderLayout.SOUTH);
        content.add(footer, BorderLayout.SOUTH);
        add(content, BorderLayout.CENTER);

        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { filter(); }
            public void removeUpdate(DocumentEvent event) { filter(); }
            public void changedUpdate(DocumentEvent event) { filter(); }
        });
        filter();
    }

    public void setPeople(List<User> users) {
        people.clear();
        if (users != null) people.addAll(users.stream().filter(user -> user != null).toList());
        filter();
    }

    public void setFriendIds(Set<Long> ids) { replace(friends, ids); filter(); }
    public void setPendingIds(Set<Long> ids) { replace(pending, ids); filter(); }
    public void setSearchListener(Consumer<String> listener) {
        searchListener = listener == null ? ignored -> { } : listener;
    }
    public void setAddFriendListener(Consumer<SendRequest> listener) {
        addFriendListener = listener == null ? ignored -> { } : listener;
    }
    public void markRequestSent(long userId) { pending.add(userId); results.repaint(); }
    public void setChatListener(Consumer<User> listener) { chatListener = listener; }
    public void setGroupListener(Consumer<User> listener) { groupListener = listener; }
    public void focusSearch() { search.requestFocusInWindow(); }

    private static void replace(Set<Long> target, Set<Long> values) {
        target.clear();
        if (values != null) target.addAll(values);
    }

    private void filter() {
        String query = search.getText().strip().toLowerCase(Locale.ROOT);
        model.clear();
        if (!query.isEmpty()) {
            for (User user : people) {
                String displayName = user.displayName() == null ? "" : user.displayName();
                String username = user.username() == null ? "" : user.username();
                if (displayName.toLowerCase(Locale.ROOT).contains(query)
                        || username.toLowerCase(Locale.ROOT).contains(query)) model.addElement(user);
            }
        }
        status.setText(query.isEmpty() ? "Nhập tên hoặc tên đăng nhập để tìm kiếm"
                : model.isEmpty() ? "Không tìm thấy người dùng phù hợp"
                : "Tìm thấy " + model.size() + " người dùng");
    }

    private static JButton button(String text) {
        JButton button = new JButton(text);
        button.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        button.setForeground(Color.WHITE);
        button.setBackground(BLUE);
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createEmptyBorder(10, 18, 10, 18));
        button.setCursor(new Cursor(Cursor.HAND_CURSOR));
        return button;
    }

    private final class PersonRenderer extends JPanel implements ListCellRenderer<User> {
        private final Avatar avatar = new Avatar();
        private final JLabel name = new JLabel();
        private final JLabel username = new JLabel();
        private final JLabel relationship = new JLabel();

        PersonRenderer() {
            super(new BorderLayout(14, 0));
            setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER));
            setBackground(ChatTheme.MILK);
            add(avatar, BorderLayout.WEST);
            JPanel text = new JPanel();
            text.setOpaque(false);
            text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
            name.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
            name.setForeground(INK);
            username.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            username.setForeground(MUTED);
            text.add(Box.createVerticalGlue()); text.add(name); text.add(Box.createVerticalStrut(5));
            text.add(username); text.add(Box.createVerticalGlue());
            add(text, BorderLayout.CENTER);
            JPanel slot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 20));
            slot.setOpaque(false);
            relationship.setForeground(MUTED);
            relationship.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            slot.add(relationship);
            add(slot, BorderLayout.EAST);
        }

        public Component getListCellRendererComponent(JList<? extends User> list, User value, int index,
                boolean selected, boolean focused) {
            setBackground(selected ? ChatTheme.TEAL_PALE : ChatTheme.MILK);
            avatar.setUser(value);
            name.setText(value.displayName() == null || value.displayName().isBlank() ? value.username() : value.displayName());
            username.setText("@" + value.username());
            boolean isFriend = friends.contains(value.id());
            boolean isPending = pending.contains(value.id());
            relationship.setText(isFriend ? "Bạn bè" : isPending ? "Đã gửi lời mời" : "");
            return this;
        }
    }

    private static final class Avatar extends JPanel {
        private String initial = "?";
        Avatar() { setOpaque(false); setPreferredSize(new Dimension(48, 48)); }
        void setUser(User user) {
            String value = user.displayName() == null || user.displayName().isBlank() ? user.username() : user.displayName();
            initial = value == null || value.isBlank() ? "?" : value.substring(0, 1).toUpperCase(Locale.ROOT);
        }
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(ChatTheme.TEAL_PALE); g.fillOval(0, 14, 48, 48);
            g.setColor(BLUE); g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
            var metrics = g.getFontMetrics();
            g.drawString(initial, (48 - metrics.stringWidth(initial)) / 2,
                    14 + (48 - metrics.getHeight()) / 2 + metrics.getAscent());
            g.dispose();
        }
    }
}
