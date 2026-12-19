package com.javachat.user.ui.friends;

import com.javachat.user.ui.ActionButton;
import com.javachat.user.ui.EChatDialog;

import com.javachat.user.ui.chat.ChatTheme;

import com.javachat.shared.dto.FriendDtos.FriendListResponse;
import com.javachat.shared.model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Set;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Friend list view; data and actions are supplied by the application layer. */
public final class FriendListPanel extends JPanel {
    private static final Color INK = ChatTheme.INK;
    private static final Color MUTED = ChatTheme.MUTED;
    private static final Color BLUE = ChatTheme.TEAL;
    private static final Color CANVAS = ChatTheme.CREAM;

    private Set<Long> onlineIds = Set.of();
    private final List<User> friends = new ArrayList<>();
    private final List<User> blockedUsers = new ArrayList<>();
    private final DefaultListModel<User> model = new DefaultListModel<>();
    private final JList<User> list = new JList<>(model);
    private final JScrollPane scroll = new JScrollPane(list);
    private final JTextField search = new JTextField() {
        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (!getText().isEmpty() || hasFocus()) return;
            Graphics2D g = (Graphics2D) graphics.create();
            g.setColor(MUTED);
            g.setFont(getFont());
            var metrics = g.getFontMetrics();
            g.drawString("Tìm theo tên hoặc username", 12,
                    (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
            g.dispose();
        }
    };
    private final JLabel count = new JLabel();
    private final JButton findPeopleButton = new ActionButton("Kết bạn", ActionButton.Style.PRIMARY);
    private final JButton blockedToggle = new ActionButton("Đã chặn", ActionButton.Style.SECONDARY);
    private final JLabel empty = new JLabel("Chưa có bạn bè", SwingConstants.CENTER);
    private final JPanel results = new JPanel(new BorderLayout());
    private final JButton message = new ActionButton("Nhắn tin", ActionButton.Style.PRIMARY);
    private final JButton remove = new ActionButton("Hủy kết bạn", ActionButton.Style.DANGER);
    private final JButton block = new ActionButton("Chặn", ActionButton.Style.DANGER);
    private final JButton unblock = new ActionButton("Bỏ chặn", ActionButton.Style.SECONDARY);
    private Consumer<User> openConversation = ignored -> { };
    private Consumer<User> removeFriend = ignored -> { };
    private Consumer<User> blockFriend = ignored -> { };
    private Consumer<User> unblockUser = ignored -> { };
    private Runnable findPeople = () -> { };
    private boolean canOpenConversation;
    private boolean canRemoveFriend;
    private boolean canBlockFriend;
    private boolean canUnblockUser;
    private boolean blockedMode;

    public FriendListPanel() {
        super(new BorderLayout(0, 20));
        setBackground(CANVAS);
        setBorder(BorderFactory.createEmptyBorder(30, 38, 30, 38));

        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        JLabel heading = new JLabel("Bạn bè");
        heading.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
        heading.setForeground(INK);
        heading.setAlignmentX(LEFT_ALIGNMENT);
        header.add(heading);
        header.add(Box.createVerticalStrut(5));
        count.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        count.setForeground(MUTED);
        JPanel listTools = new JPanel(new BorderLayout());
        listTools.setOpaque(false);
        listTools.setAlignmentX(LEFT_ALIGNMENT);
        listTools.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        listTools.add(count, BorderLayout.CENTER);
        JPanel headerActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        headerActions.setOpaque(false);
        findPeopleButton.addActionListener(event -> findPeople.run());
        headerActions.add(findPeopleButton);
        blockedToggle.addActionListener(event -> {
            blockedMode = !blockedMode;
            refresh();
        });
        headerActions.add(blockedToggle);
        listTools.add(headerActions, BorderLayout.EAST);
        header.add(listTools);
        header.add(Box.createVerticalStrut(20));
        search.setPreferredSize(new Dimension(400, 42));
        search.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        search.setAlignmentX(LEFT_ALIGNMENT);
        search.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        search.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ChatTheme.BORDER, 1, true),
                BorderFactory.createEmptyBorder(8, 12, 8, 12)));
        search.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent event) { search.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent event) { search.repaint(); }
        });
        search.setToolTipText("Tìm theo tên hoặc username");
        header.add(search);
        add(header, BorderLayout.NORTH);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new FriendRenderer());
        list.setFixedCellHeight(72);
        list.setBackground(ChatTheme.MILK);
        list.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        list.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) updateMessageButton();
        });
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent event) {
                if (event.getClickCount() == 2 && canOpenConversation && list.getSelectedValue() != null) {
                    openSelectedFriend();
                }
            }
        });
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        results.setBackground(ChatTheme.MILK);
        results.setBorder(BorderFactory.createLineBorder(ChatTheme.BORDER, 1, true));
        results.add(scroll, BorderLayout.CENTER);
        add(results, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        actions.setOpaque(false);
        message.setEnabled(false);
        remove.setEnabled(false);
        block.setEnabled(false);
        unblock.setEnabled(false);
        message.addActionListener(event -> openSelectedFriend());
        remove.addActionListener(event -> removeSelectedFriend());
        block.addActionListener(event -> blockSelectedFriend());
        unblock.addActionListener(event -> unblockSelectedUser());
        actions.add(remove);
        actions.add(Box.createHorizontalStrut(10));
        actions.add(block);
        actions.add(unblock);
        actions.add(Box.createHorizontalStrut(10));
        actions.add(message);
        add(actions, BorderLayout.SOUTH);

        empty.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        empty.setForeground(MUTED);
        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { refresh(); }
            public void removeUpdate(DocumentEvent event) { refresh(); }
            public void changedUpdate(DocumentEvent event) { refresh(); }
        });
        refresh();
    }

    /** Update on the Swing event dispatch thread after FRIEND_LIST_RESPONSE. */
    public void setFriendList(FriendListResponse response) {
        friends.clear();
        blockedUsers.clear();
        onlineIds = response == null ? Set.of() : Set.copyOf(response.onlineFriendIds());
        if (response != null) {
            friends.addAll(response.friends().stream().filter(java.util.Objects::nonNull).toList());
            blockedUsers.addAll(response.blockedUsers().stream().filter(java.util.Objects::nonNull).toList());
        }
        friends.sort(Comparator.comparing(user -> normalized(name(user))));
        blockedUsers.sort(Comparator.comparing(user -> normalized(name(user))));
        refresh();
    }

    /** Presence changes must not rebuild the list or reset the current selection. */
    public void setOnlineUserIds(Collection<Long> ids) {
        Set<Long> next = ids == null ? Set.of() : Set.copyOf(ids);
        if (onlineIds.equals(next)) return;
        onlineIds = next;
        updateCount();
        list.repaint();
    }

    private void updateCount() {
        if (blockedMode) {
            count.setText(blockedUsers.size() + " tài khoản đã chặn");
            return;
        }
        long online = friends.stream().filter(user -> onlineIds.contains(user.id())).count();
        count.setText(friends.size() + " người bạn  ·  " + online + " đang online");
    }

    public void setFriends(List<User> users) {
        friends.clear();
        if (users != null) friends.addAll(users.stream().filter(user -> user != null).toList());
        friends.sort(Comparator.comparing(user -> normalized(name(user))));
        refresh();
    }

    public void setOpenConversationListener(Consumer<User> listener) {
        openConversation = listener == null ? ignored -> { } : listener;
        canOpenConversation = listener != null;
        updateMessageButton();
    }

    public void setFindPeopleListener(Runnable listener) {
        findPeople = listener == null ? () -> { } : listener;
    }

    public void setRemoveFriendListener(Consumer<User> listener) {
        removeFriend = listener == null ? ignored -> { } : listener;
        canRemoveFriend = listener != null;
        updateMessageButton();
    }

    public void setBlockFriendListener(Consumer<User> listener) {
        blockFriend = listener == null ? ignored -> { } : listener;
        canBlockFriend = listener != null;
        updateMessageButton();
    }

    public void setUnblockUserListener(Consumer<User> listener) {
        unblockUser = listener == null ? ignored -> { } : listener;
        canUnblockUser = listener != null;
        updateMessageButton();
    }

    private void openSelectedFriend() {
        User selected = list.getSelectedValue();
        if (selected != null) openConversation.accept(selected);
    }

    private void removeSelectedFriend() {
        User selected = list.getSelectedValue();
        if (selected == null || !canRemoveFriend) return;
        if (EChatDialog.confirm(this, "Xác nhận hủy kết bạn",
                "Hủy kết bạn với " + name(selected) + "? Lịch sử chat vẫn được giữ lại.",
                "Hủy kết bạn", true))
            removeFriend.accept(selected);
    }

    private void blockSelectedFriend() {
        User selected = list.getSelectedValue();
        if (selected == null || blockedMode || !canBlockFriend) return;
        if (EChatDialog.confirm(this, "Xác nhận chặn",
                "Chặn " + name(selected) + " và hủy kết bạn? Hai người sẽ không thể nhắn tin 1-1."
                        + " Lịch sử chat vẫn được giữ lại.",
                "Chặn", true))
            blockFriend.accept(selected);
    }

    private void unblockSelectedUser() {
        User selected = list.getSelectedValue();
        if (selected == null || !blockedMode || !canUnblockUser) return;
        if (EChatDialog.confirm(this, "Xác nhận bỏ chặn",
                "Bỏ chặn " + name(selected) + "? Hai người có thể liên hệ và kết bạn lại.",
                "Bỏ chặn", false))
            unblockUser.accept(selected);
    }

    private void refresh() {
        long selectedId = list.getSelectedValue() == null ? -1 : list.getSelectedValue().id();
        String query = normalized(search.getText().strip());
        List<User> source = blockedMode ? blockedUsers : friends;
        model.clear();
        for (User user : source) {
            if (normalized(name(user)).contains(query) || normalized(user.username()).contains(query)) {
                model.addElement(user);
            }
        }
        for (int i = 0; i < model.size(); i++) {
            if (model.get(i).id() == selectedId) list.setSelectedIndex(i);
        }
        updateCount();
        blockedToggle.setText(blockedMode ? "Quay lại bạn bè" : "Đã chặn (" + blockedUsers.size() + ")");
        remove.setVisible(!blockedMode);
        block.setVisible(!blockedMode);
        message.setVisible(!blockedMode);
        unblock.setVisible(blockedMode);
        updateMessageButton();
        results.removeAll();
        if (model.isEmpty()) {
            empty.setText(source.isEmpty()
                    ? blockedMode ? "Chưa chặn tài khoản nào" : "Chưa có bạn bè"
                    : blockedMode ? "Không tìm thấy tài khoản đã chặn" : "Không tìm thấy bạn bè");
            results.add(empty, BorderLayout.CENTER);
        } else {
            results.add(scroll, BorderLayout.CENTER);
        }
        results.revalidate();
        results.repaint();
    }

    private void updateMessageButton() {
        boolean selected = list.getSelectedValue() != null;
        message.setEnabled(!blockedMode && canOpenConversation && selected);
        remove.setEnabled(!blockedMode && canRemoveFriend && selected);
        block.setEnabled(!blockedMode && canBlockFriend && selected);
        unblock.setEnabled(blockedMode && canUnblockUser && selected);
    }

    private static String name(User user) {
        if (user.displayName() != null && !user.displayName().isBlank()) return user.displayName();
        if (user.username() != null && !user.username().isBlank()) return user.username();
        return "Người dùng " + user.id();
    }

    private static String normalized(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('đ', 'd').replace('Đ', 'D')
                .toLowerCase(Locale.ROOT);
    }

    private static final class PresenceBadge extends JLabel {
        private boolean online;

        PresenceBadge() {
            setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            setHorizontalAlignment(SwingConstants.CENTER);
            setBorder(BorderFactory.createEmptyBorder(6, 24, 6, 10));
            setPreferredSize(new Dimension(90, 28));
        }

        void setOnline(boolean value) {
            online = value;
            setText(online ? "Online" : "Offline");
            setForeground(online ? new Color(16, 113, 79) : new Color(85, 102, 111));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(online ? new Color(222, 246, 234) : new Color(235, 239, 241));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
            g.setColor(online ? new Color(25, 164, 103) : new Color(132, 148, 158));
            g.fillOval(12, (getHeight() - 8) / 2, 8, 8);
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private final class FriendRenderer extends JPanel implements ListCellRenderer<User> {
        private final PresenceBadge presence = new PresenceBadge();
        private final JLabel avatar = new JLabel("", SwingConstants.CENTER);
        private final JLabel name = new JLabel();
        private final JLabel username = new JLabel();
        private boolean selected;

        FriendRenderer() {
            super(new BorderLayout(14, 0));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(10, 15, 10, 15));
            avatar.setPreferredSize(new Dimension(42, 42));
            avatar.setOpaque(true);
            avatar.setBackground(ChatTheme.TEAL_PALE);
            avatar.setForeground(BLUE);
            avatar.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
            add(avatar, BorderLayout.WEST);
            JPanel labels = new JPanel(new BorderLayout(0, 3));
            labels.setOpaque(false);
            name.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
            name.setForeground(INK);
            username.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            username.setForeground(MUTED);
            labels.add(name, BorderLayout.NORTH);
            labels.add(username, BorderLayout.CENTER);
            add(labels, BorderLayout.CENTER);
            JPanel badgeSlot = new JPanel(new java.awt.GridBagLayout());
            badgeSlot.setOpaque(false);
            badgeSlot.add(presence);
            add(badgeSlot, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends User> source, User user,
                int index, boolean isSelected, boolean focused) {
            selected = isSelected;
            presence.setVisible(!blockedMode);
            presence.setOnline(onlineIds.contains(user.id()));
            String displayName = name(user);
            avatar.setIcon(com.javachat.user.ui.groups.AvatarPhoto.icon(user.avatarUrl(), 42));
            avatar.setOpaque(avatar.getIcon() == null);
            avatar.setText(avatar.getIcon() != null ? "" : displayName.substring(0, 1).toUpperCase(Locale.ROOT));
            name.setText(displayName);
            username.setText(user.username() == null ? "" : "@" + user.username());
            return this;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(selected ? ChatTheme.TEAL_PALE : ChatTheme.MILK);
            g.fillRoundRect(0, 2, getWidth(), getHeight() - 4, 14, 14);
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}
