package com.javachat.user.ui.friends;

import com.javachat.user.ui.chat.ChatTheme;
import com.javachat.user.ui.ActionButton;

import com.javachat.shared.dto.FriendDtos.SendRequest;
import com.javachat.shared.model.User;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import com.javachat.user.ui.EChatDialog;

/** UI-only people finder. Network search and friend requests are supplied through callbacks. */
public final class PeopleSearchPanel extends JPanel {
    private static final int PAGE_SIZE = 15;
    private static final Color INK = ChatTheme.INK;
    private static final Color MUTED = ChatTheme.MUTED;
    private static final Color BLUE = ChatTheme.TEAL;
    private static final Color BORDER = ChatTheme.BORDER;

    private final List<User> people = new ArrayList<>();
    private final Set<Long> friends = new HashSet<>();
    private final Set<Long> pending = new HashSet<>();
    private final Set<Long> incoming = new HashSet<>();
    private final DefaultListModel<User> model = new DefaultListModel<>();
    private final JList<User> results = new JList<>(model);
    private final JTextField search = new JTextField();
    private final JLabel status = new JLabel("", SwingConstants.CENTER);
    private final JLabel pageStatus = new JLabel("Trang 1/1");
    private final JButton previousPage = new ActionButton("Trước", ActionButton.Style.SECONDARY);
    private final JButton nextPage = new ActionButton("Sau", ActionButton.Style.SECONDARY);
    private final JPanel pageControls = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
    private final JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
    private int pageIndex;
    private Consumer<String> searchListener = ignored -> { };
    private Consumer<SendRequest> addFriendListener = ignored -> { };
    private Consumer<User> blockUserListener = ignored -> { };
    private Consumer<User> chatListener = ignored -> { };
    private Consumer<User> groupListener = ignored -> { };
    private Runnable backListener = () -> { };
    private Runnable updateActions = () -> { };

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
        JLabel title = new JLabel("Tìm người lạ");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
        title.setForeground(INK);
        JPanel titleRow = new JPanel(new BorderLayout());
        titleRow.setOpaque(false);
        titleRow.setAlignmentX(LEFT_ALIGNMENT);
        titleRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        titleRow.add(title, BorderLayout.WEST);
        JButton back = new ActionButton("← Bạn bè", ActionButton.Style.SECONDARY);
        back.addActionListener(event -> backListener.run());
        titleRow.add(back, BorderLayout.EAST);
        header.add(titleRow);
        header.add(Box.createVerticalStrut(7));
        JLabel hint = new JLabel("Tìm tài khoản chưa kết bạn để gửi lời mời");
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
            pageIndex = 0;
            filter();
            searchListener.accept(search.getText().strip());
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
        JMenuItem chat = new JMenuItem("Nhắn tin");
        JMenuItem group = new JMenuItem("Tạo nhóm");
        JButton addFriend = new ActionButton("Kết bạn", ActionButton.Style.PRIMARY);
        JMenuItem blockUser = new JMenuItem("Chặn");
        JPopupMenu moreMenu = new JPopupMenu();
        moreMenu.add(chat);
        moreMenu.add(group);
        moreMenu.addSeparator();
        moreMenu.add(blockUser);
        JButton more = new JButton("⋯");
        more.setToolTipText("Thao tác khác");
        more.getAccessibleContext().setAccessibleName("Thao tác khác");
        more.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
        more.setPreferredSize(new Dimension(44, 44));
        more.setFocusPainted(false);
        more.setBackground(ChatTheme.MILK);
        more.setBorder(BorderFactory.createLineBorder(BORDER, 1, true));
        more.addActionListener(event -> moreMenu.show(more, 0, more.getHeight()));
        chat.setEnabled(false);
        group.setEnabled(false);
        addFriend.setEnabled(false);
        blockUser.setEnabled(false);
        more.setEnabled(false);
        updateActions = () -> {
            User user = results.getSelectedValue();
            boolean canInvite = user != null && !friends.contains(user.id())
                    && !pending.contains(user.id()) && !incoming.contains(user.id());
            actions.setVisible(canInvite);
            addFriend.setVisible(canInvite);
            more.setVisible(canInvite);
            addFriend.setEnabled(canInvite);
            more.setEnabled(canInvite);
            chat.setEnabled(canInvite);
            group.setEnabled(canInvite);
            blockUser.setEnabled(canInvite);
        };
        results.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) updateActions.run();
        });
        chat.addActionListener(event -> chatListener.accept(results.getSelectedValue()));
        group.addActionListener(event -> groupListener.accept(results.getSelectedValue()));
        addFriend.addActionListener(event -> {
            User user = results.getSelectedValue();
            if (user == null || friends.contains(user.id()) || pending.contains(user.id())
                    || incoming.contains(user.id())) return;
            addFriendListener.accept(new SendRequest(user.id()));
        });
        blockUser.addActionListener(event -> {
            User user = results.getSelectedValue();
            if (user == null) return;
            String name = user.displayName() == null || user.displayName().isBlank()
                    ? user.username() : user.displayName();
            if (EChatDialog.confirm(this, "Xác nhận chặn",
                    "Chặn " + name + "? Nếu đã kết bạn, quan hệ bạn bè sẽ bị hủy."
                            + " Hai người không thể nhắn tin 1-1.",
                    "Chặn", true))
                blockUserListener.accept(user);
        });
        JScrollPane scroll = new JScrollPane(results);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        content.add(scroll, BorderLayout.CENTER);
        status.setForeground(MUTED);
        status.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        JPanel footer = new JPanel(new BorderLayout(0, 8));
        footer.setOpaque(false);
        pageControls.setOpaque(false);
        pageStatus.setForeground(MUTED);
        pageStatus.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        previousPage.addActionListener(event -> {
            pageIndex--;
            filter();
        });
        nextPage.addActionListener(event -> {
            pageIndex++;
            filter();
        });
        pageControls.add(previousPage);
        pageControls.add(pageStatus);
        pageControls.add(nextPage);
        actions.setOpaque(false);
        actions.add(addFriend);
        actions.add(more);
        footer.add(status, BorderLayout.NORTH);
        footer.add(pageControls, BorderLayout.CENTER);
        footer.add(actions, BorderLayout.SOUTH);
        content.add(footer, BorderLayout.SOUTH);
        add(content, BorderLayout.CENTER);

        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { resetSearchPage(); }
            public void removeUpdate(DocumentEvent event) { resetSearchPage(); }
            public void changedUpdate(DocumentEvent event) { resetSearchPage(); }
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
    public void setIncomingIds(Set<Long> ids) { replace(incoming, ids); filter(); }
    public void setSearchListener(Consumer<String> listener) {
        searchListener = listener == null ? ignored -> { } : listener;
    }
    public void setAddFriendListener(Consumer<SendRequest> listener) {
        addFriendListener = listener == null ? ignored -> { } : listener;
    }
    public void setBlockUserListener(Consumer<User> listener) {
        blockUserListener = listener == null ? ignored -> { } : listener;
    }
    public void markRequestSent(long userId) { pending.add(userId); filter(); }
    public void setChatListener(Consumer<User> listener) { chatListener = listener; }
    public void setGroupListener(Consumer<User> listener) { groupListener = listener; }
    public void setBackListener(Runnable listener) {
        backListener = listener == null ? () -> { } : listener;
    }
    public void focusSearch() { search.requestFocusInWindow(); }

    private static void replace(Set<Long> target, Set<Long> values) {
        target.clear();
        if (values != null) target.addAll(values);
    }

    private void resetSearchPage() {
        pageIndex = 0;
        filter();
    }

    private void filter() {
        String query = normalized(search.getText());
        List<User> matches = new ArrayList<>();
        for (User user : people) {
            String displayName = user.displayName() == null ? "" : user.displayName();
            String username = user.username() == null ? "" : user.username();
            if (query.isEmpty() && (friends.contains(user.id()) || pending.contains(user.id())
                    || incoming.contains(user.id()))) continue;
            if (query.isEmpty() || normalized(displayName).contains(query)
                    || normalized(username).contains(query)) matches.add(user);
        }
        int pageCount = Math.max(1, (matches.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        pageIndex = Math.max(0, Math.min(pageIndex, pageCount - 1));
        int start = pageIndex * PAGE_SIZE;
        model.clear();
        for (int index = start; index < Math.min(start + PAGE_SIZE, matches.size()); index++)
            model.addElement(matches.get(index));
        pageStatus.setText("Trang " + (pageIndex + 1) + "/" + pageCount);
        previousPage.setEnabled(pageIndex > 0);
        nextPage.setEnabled(pageIndex + 1 < pageCount);
        pageControls.setVisible(pageCount > 1);
        status.setText(matches.isEmpty()
                ? query.isEmpty() ? "Chưa có người lạ để kết bạn"
                    : "Không tìm thấy tài khoản phù hợp"
                : "Tìm thấy " + matches.size() + " tài khoản");
        updateActions.run();
    }

    private static String normalized(String value) {
        return Normalizer.normalize(value.strip(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('đ', 'd').replace('Đ', 'D')
                .replaceAll("[\\s\\u00A0]+", " ").toLowerCase(Locale.ROOT);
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
            relationship.setForeground(ChatTheme.TEAL_DARK);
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
            boolean isIncoming = incoming.contains(value.id());
            relationship.setText(isFriend ? "Đã là bạn bè" : isPending ? "Đã gửi lời mời"
                    : isIncoming ? "Đã nhận lời mời" : "");
            return this;
        }
    }

    private static final class Avatar extends JPanel {
        private String initial = "?";
        private javax.swing.Icon photo;
        Avatar() { setOpaque(false); setPreferredSize(new Dimension(48, 48)); }
        void setUser(User user) {
            String value = user.displayName() == null || user.displayName().isBlank() ? user.username() : user.displayName();
            photo = com.javachat.user.ui.groups.AvatarPhoto.icon(user.avatarUrl(), 48);
            initial = value == null || value.isBlank() ? "?" : value.substring(0, 1).toUpperCase(Locale.ROOT);
        }
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (photo != null) {
                photo.paintIcon(this, g, 0, 14);
                g.dispose();
                return;
            }
            g.setColor(ChatTheme.TEAL_PALE); g.fillOval(0, 14, 48, 48);
            g.setColor(BLUE); g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
            var metrics = g.getFontMetrics();
            g.drawString(initial, (48 - metrics.stringWidth(initial)) / 2,
                    14 + (48 - metrics.getHeight()) / 2 + metrics.getAscent());
            g.dispose();
        }
    }
}
