package com.javachat.user.ui.chat;

import com.javachat.shared.dto.ChatDtos.ConversationSummary;
import com.javachat.shared.model.ConversationType;
import com.javachat.shared.model.User;

import com.javachat.user.ui.ActionButton;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Searchable conversation navigation backed by the shared protocol DTO. */
public final class ConversationListPanel extends JPanel {
    private static final Color INK = ChatTheme.INK;
    private static final Color MUTED = ChatTheme.MUTED;
    private static final Color BLUE = ChatTheme.TEAL;
    private static final Color PALE_BLUE = ChatTheme.TEAL_PALE;
    private static final Color BORDER = ChatTheme.BORDER;
    private static final Color SOFT = new Color(232, 243, 239);
    private static final Color HOVER = new Color(243, 249, 246);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM");

    private final List<ConversationSummary> all = new ArrayList<>();
    private final DefaultListModel<ConversationSummary> model = new DefaultListModel<>();
    private final JList<ConversationSummary> list = new JList<>(model);
    private final ConversationRenderer renderer = new ConversationRenderer();
    private final JScrollPane scroll = new JScrollPane(list);
    private final JTextField search = new JTextField() {
        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (!getText().isEmpty() || hasFocus()) return;
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(MUTED);
            g.setFont(getFont());
            var metrics = g.getFontMetrics();
            g.drawString("Tìm hội thoại, tin nhắn", getInsets().left,
                    (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
            g.dispose();
        }
    };
    private final PillButton allButton = new PillButton("Tất cả");
    private final PillButton unreadButton = new PillButton("Chưa đọc");
    private final JButton actionsButton = new RoundedActionButton();
    private final JLabel empty = new JLabel("Chưa có hội thoại", SwingConstants.CENTER);
    private final JLabel recent = new JLabel("GẦN ĐÂY");
    private final JButton clearSearch = new JButton("×");
    private GlobalSearchResults global;
    private final JPanel center = new JPanel(new BorderLayout());
    private final JLabel pendingGroup = new JLabel();
    private final JPanel onlineStrip = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    private final JScrollPane onlineScroll = new JScrollPane(onlineStrip,
            ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
    private PopupItem unreadItem;
    private boolean unreadOnly;
    private Consumer<ConversationSummary> selectionListener = ignored -> { };
    private boolean updatingConversations;
    private Runnable findPeopleListener = () -> { };
    private final ActionButton unlock = new ActionButton("Mở khóa chat nhóm", ActionButton.Style.SECONDARY);
    private Runnable createGroupListener = () -> { };
    private Consumer<User> openOnlineFriend = ignored -> { };

    public ConversationListPanel() {
        super(new BorderLayout());
        setBackground(ChatTheme.MILK);
        setPreferredSize(new Dimension(300, 600));
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, BORDER));

        JPanel top = new JPanel();
        top.setBackground(ChatTheme.MILK);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setBorder(BorderFactory.createEmptyBorder(24, 20, 10, 20));

        JLabel heading = new JLabel("Tin nhắn");
        heading.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
        heading.setForeground(INK);
        JPanel headingRow = new JPanel(new BorderLayout());
        headingRow.setOpaque(false);
        headingRow.setAlignmentX(LEFT_ALIGNMENT);
        headingRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        headingRow.add(heading, BorderLayout.WEST);
        actionsButton.setToolTipText("Mở các chức năng khác");
        actionsButton.getAccessibleContext().setAccessibleName("Mở các chức năng khác");
        actionsButton.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        actionsButton.setPreferredSize(new Dimension(42, 42));
        actionsButton.setBorder(BorderFactory.createEmptyBorder());

        // Rounded popup menu (replaces the default Swing JPopupMenu look).
        StyledPopup actions = new StyledPopup();
        actions.add(new PopupItem("Tìm người", () -> findPeopleListener.run()));
        actions.add(new PopupItem("Tạo nhóm chat", () -> createGroupListener.run()));
        actions.add(new PopupSeparator());
        unreadItem = new PopupItem("Chỉ hiện chưa đọc", () -> { unreadOnly = !unreadOnly; refresh(); });
        actions.add(unreadItem);
        actionsButton.addActionListener(event -> {
            int x = actionsButton.getWidth() - actions.getPreferredSize().width;
            actions.show(actionsButton, x, actionsButton.getHeight() + 6);
        });
        headingRow.add(actionsButton, BorderLayout.EAST);
        top.add(headingRow);
        top.add(Box.createVerticalStrut(18));

        RoundedPanel searchBox = new RoundedPanel(new Color(235, 245, 236), 18);
        searchBox.setLayout(new BorderLayout(10, 0));
        searchBox.setBorder(BorderFactory.createEmptyBorder(0, 13, 0, 13));
        searchBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        searchBox.setPreferredSize(new Dimension(260, 42));
        searchBox.setAlignmentX(LEFT_ALIGNMENT);
        searchBox.add(new SearchGlyph(), BorderLayout.WEST);
        search.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 0));
        search.setOpaque(false);
        search.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        search.setForeground(INK);
        search.setCaretColor(INK);
        search.setToolTipText("Tìm theo tên hoặc nội dung tin nhắn");
        search.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent event) {
                searchBox.setOutline(BLUE);
                search.repaint();
            }

            @Override
            public void focusLost(FocusEvent event) {
                searchBox.setOutline(null);
                search.repaint();
            }
        });
        searchBox.add(search, BorderLayout.CENTER);
        clearSearch.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 0));
        clearSearch.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 18));
        clearSearch.setForeground(MUTED);
        clearSearch.setToolTipText("Xóa tìm kiếm");
        clearSearch.setContentAreaFilled(false);
        clearSearch.setVisible(false);
        clearSearch.addActionListener(e -> search.setText(""));
        searchBox.add(clearSearch, BorderLayout.EAST);
        search.addActionListener(e -> { if (searching()) global.openSelected(); });
        search.registerKeyboardAction(e -> { if (searching()) global.focusFirst(); },
                javax.swing.KeyStroke.getKeyStroke("DOWN"), WHEN_FOCUSED);
        registerKeyboardAction(e -> search.setText(""), javax.swing.KeyStroke.getKeyStroke("ESCAPE"),
                WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        top.add(searchBox);
        top.add(Box.createVerticalStrut(15));
        recent.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        recent.setForeground(MUTED);
        recent.setAlignmentX(LEFT_ALIGNMENT);
        unlock.setVisible(false);
        unlock.setAlignmentX(LEFT_ALIGNMENT);
        unlock.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        top.add(unlock);
        top.add(recent);
        onlineStrip.setBackground(ChatTheme.MILK);
        onlineStrip.setBorder(BorderFactory.createEmptyBorder(9, 0, 0, 0));
        onlineScroll.setBorder(null);
        onlineScroll.getViewport().setBackground(ChatTheme.MILK);
        onlineScroll.setAlignmentX(LEFT_ALIGNMENT);
        onlineScroll.setPreferredSize(new Dimension(260, 86));
        onlineScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 86));
        onlineScroll.getHorizontalScrollBar().setUnitIncrement(44);
        onlineScroll.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 7));
        onlineScroll.setVisible(false);
        top.add(onlineScroll);
        pendingGroup.setVisible(false);
        pendingGroup.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        pendingGroup.setForeground(BLUE);
        top.add(pendingGroup);
        top.add(Box.createVerticalStrut(5));
        add(top, BorderLayout.NORTH);

        list.setBackground(ChatTheme.MILK);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(renderer);
        list.setFixedCellHeight(68);
        list.setBorder(BorderFactory.createEmptyBorder(2, 8, 8, 8));
        list.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !updatingConversations)
                selectionListener.accept(list.getSelectedValue());
        });
        MouseAdapter hoverTracker = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent event) {
                int index = list.locationToIndex(event.getPoint());
                Rectangle bounds = index < 0 ? null : list.getCellBounds(index, index);
                setHover(bounds != null && bounds.contains(event.getPoint()) ? index : -1);
            }

            @Override
            public void mouseExited(MouseEvent event) {
                setHover(-1);
            }
        };
        list.addMouseMotionListener(hoverTracker);
        list.addMouseListener(hoverTracker);
        list.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        scroll.getViewport().setBackground(ChatTheme.MILK);
        thinScroll(scroll);
        center.setBackground(ChatTheme.MILK);
        center.add(scroll, BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);

        empty.setForeground(MUTED);
        empty.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { refresh(); }
            public void removeUpdate(DocumentEvent event) { refresh(); }
            public void changedUpdate(DocumentEvent event) { refresh(); }
        });
        allButton.addActionListener(event -> { unreadOnly = false; refresh(); });
        unreadButton.addActionListener(event -> { unreadOnly = true; refresh(); });
        refresh();
    }

    public void setSelectionListener(Consumer<ConversationSummary> listener) {
        selectionListener = listener == null ? ignored -> { } : listener;
    }

    public void setOpenOnlineFriendListener(Consumer<User> listener) {
        openOnlineFriend = listener == null ? ignored -> { } : listener;
    }

    /** Show only friends currently online, below the recent conversations label. */
    public void setOnlineFriends(List<User> users) {
        onlineStrip.removeAll();
        if (users != null) {
            for (User user : users) {
                if (user != null) onlineStrip.add(onlineFriendButton(user));
            }
        }
        onlineScroll.setVisible(!searching() && onlineStrip.getComponentCount() > 0);
        onlineScroll.getHorizontalScrollBar().setValue(0);
        onlineStrip.revalidate();
        onlineScroll.getParent().revalidate();
        onlineScroll.getParent().repaint();
    }

    private JButton onlineFriendButton(User user) {
        String name = user.displayName() != null && !user.displayName().isBlank()
                ? user.displayName() : user.username() != null && !user.username().isBlank()
                ? user.username() : "Người dùng " + user.id();
        JButton button = new JButton();
        button.setLayout(new BorderLayout(0, 3));
        button.setPreferredSize(new Dimension(60, 66));
        button.setBorder(BorderFactory.createEmptyBorder());
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        button.setToolTipText(name + " · đang online");
        button.getAccessibleContext().setAccessibleName("Nhắn tin cho " + name + ", đang online");
        button.putClientProperty("onlineFriend.userId", user.id());
        button.addActionListener(event -> openOnlineFriend.accept(user));
        OnlinePortrait portrait = new OnlinePortrait();
        portrait.add(new ChatPanel.SenderAvatar(name, user.avatarUrl(), 42));
        button.add(portrait, BorderLayout.NORTH);
        JLabel label = new JLabel(name.length() > 9 ? name.substring(0, 8) + "…" : name,
                SwingConstants.CENTER);
        label.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        label.setForeground(INK);
        button.add(label, BorderLayout.SOUTH);
        return button;
    }

    private static final class OnlinePortrait extends JPanel {
        OnlinePortrait() {
            super(new GridBagLayout());
            setOpaque(false);
            setPreferredSize(new Dimension(42, 42));
        }

        @Override
        protected void paintChildren(Graphics graphics) {
            super.paintChildren(graphics);
            Graphics2D g = aa(graphics);
            int x = (getWidth() - 42) / 2 + 31;
            int y = (getHeight() - 42) / 2 + 31;
            g.setColor(ChatTheme.MILK);
            g.fillOval(x - 2, y - 2, 15, 15);
            g.setColor(new Color(46, 175, 98));
            g.fillOval(x, y, 11, 11);
            g.dispose();
        }
    }

    void bindSearch(com.javachat.user.mock.MockChatStore store, GlobalMessageSearch.History history,
                    Consumer<GlobalMessageSearch.Hit> open) {
        global = new GlobalSearchResults(hit -> {
            search.setText("");
            open.accept(hit);
        });
        global.bind(store, history);
        if (searching()) refresh();
    }

    private boolean searching() {
        return global != null && !search.getText().isBlank();
    }

    public boolean selectConversation(long conversationId) {
        if (searching()) search.setText("");
        boolean visible = false;
        for (int i = 0; i < model.size(); i++) {
            if (model.get(i).conversation().id() == conversationId) {
                visible = true;
                break;
            }
        }
        if (!visible && all.stream().anyMatch(item -> item.conversation().id() == conversationId)) {
            unreadOnly = false;
            if (search.getText().isEmpty()) refresh();
            else search.setText("");
        }
        for (int i = 0; i < model.size(); i++) {
            if (model.get(i).conversation().id() == conversationId) {
                if (list.getSelectedIndex() == i) selectionListener.accept(model.get(i));
                else list.setSelectedIndex(i);
                list.ensureIndexIsVisible(i);
                return true;
            }
        }
        return false;
    }

    public void setFindPeopleListener(Runnable listener) {
        findPeopleListener = listener == null ? () -> { } : listener;
    }

    public void setUnlockGroupsListener(Runnable listener) {
        for (var action : unlock.getActionListeners()) unlock.removeActionListener(action);
        if (listener != null) unlock.addActionListener(event -> listener.run());
        unlock.setVisible(listener != null);
    }

    public void setCreateGroupListener(Runnable listener) {
        createGroupListener = listener == null ? () -> { } : listener;
    }

    public void clearSelection() {
        list.clearSelection();
    }

    /** Call on the Swing event dispatch thread after receiving a list response. */
    public void setPendingGroup(String name) {
        pendingGroup.setText(name == null ? "" : "Đang tạo nhóm… " + name);
        pendingGroup.setVisible(name != null);
    }

    public void setConversations(List<ConversationSummary> conversations) {
        long selectedId = list.getSelectedValue() == null ? -1 : list.getSelectedValue().conversation().id();
        all.clear();
        if (conversations != null) {
            all.addAll(conversations.stream().filter(item -> item != null && item.conversation() != null).toList());
        }
        all.sort(Comparator.comparing(ConversationListPanel::activity, Comparator.nullsLast(Comparator.reverseOrder())));
        refresh();
        if (list.getSelectedValue() != null) selectionListener.accept(list.getSelectedValue());
        else if (selectedId >= 0 && all.stream().noneMatch(item -> item.conversation().id() == selectedId))
            selectionListener.accept(null);
    }

    private void setHover(int index) {
        if (renderer.hoverIndex == index) return;
        renderer.hoverIndex = index;
        list.repaint();
    }

    private void refresh() {
        boolean searching = searching();
        clearSearch.setVisible(!search.getText().isEmpty());
        onlineScroll.setVisible(!searching && onlineStrip.getComponentCount() > 0);
        recent.setVisible(!searching);
        String query = global == null ? search.getText().strip().toLowerCase(Locale.ROOT) : "";
        long selected = list.getSelectedValue() == null ? -1 : list.getSelectedValue().conversation().id();
        updatingConversations = true;
        try {
            model.clear();
            renderer.hoverIndex = -1;
            for (ConversationSummary item : all) {
                if (unreadOnly && item.unreadCount() <= 0) continue;
                if (query.isEmpty() || title(item).toLowerCase(Locale.ROOT).contains(query)
                        || preview(item).toLowerCase(Locale.ROOT).contains(query)) {
                    model.addElement(item);
                    if (item.conversation().id() == selected) list.setSelectedIndex(model.size() - 1);
                }
            }
        } finally {
            updatingConversations = false;
        }
        allButton.setActive(!unreadOnly);
        unreadButton.setActive(unreadOnly);
        if (unreadItem != null) unreadItem.setChecked(unreadOnly);
        if (searching) {
            if (global.getParent() != center) {
                center.removeAll();
                center.add(global, BorderLayout.CENTER);
            }
            global.search(search.getText(), java.util.Collections.list(model.elements()));
            center.revalidate();
            center.repaint();
            return;
        }
        if (global != null) global.search("", List.of());
        center.removeAll();
        if (model.isEmpty()) {
            empty.setText(all.isEmpty() ? "Chưa có hội thoại"
                    : unreadOnly && query.isEmpty() ? "Không có hội thoại chưa đọc"
                    : "Không tìm thấy hội thoại");
            center.add(empty, BorderLayout.CENTER);
        } else {
            center.add(scroll, BorderLayout.CENTER);
        }
        center.revalidate();
        center.repaint();
    }

    static String title(ConversationSummary item) {
        return item.title() == null || item.title().isBlank() ? "Hội thoại " + item.conversation().id() : item.title();
    }

    static String preview(ConversationSummary item) {
        if (item.lastMessage() == null) return "Chưa có tin nhắn";
        if (item.lastMessage().status() == com.javachat.shared.model.ChatMessageStatus.DELETED)
            return "Tin nhắn đã thu hồi";
        String content = item.lastMessage().content();
        if (content != null && !content.isBlank()) return content.replace('\n', ' ');
        return "Đã gửi tệp đính kèm";
    }

    private static Instant activity(ConversationSummary item) {
        if (item.lastMessage() != null && item.lastMessage().createdAt() != null) return item.lastMessage().createdAt();
        return item.conversation().updatedAt();
    }

    private static String time(ConversationSummary item) {
        Instant instant = activity(item);
        if (instant == null) return "";
        var local = instant.atZone(ZoneId.systemDefault());
        return local.toLocalDate().equals(LocalDate.now()) ? TIME.format(local) : DATE.format(local);
    }

    private static Color avatarColor(String title, boolean group) {
        if (group) return new Color(193, 166, 122);
        char first = Character.toUpperCase(title.strip().charAt(0));
        return switch (first) {
            case 'A', 'N' -> new Color(60, 171, 161);
            case 'M' -> new Color(204, 169, 121);
            case 'T' -> new Color(92, 176, 164);
            case 'H' -> new Color(116, 172, 165);
            default -> new Color(75, 162, 153);
        };
    }

    private static Graphics2D aa(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    /** Slim, rounded, track-less vertical scrollbar. */
    static void thinScroll(JScrollPane pane) {
        pane.setBorder(null);
        pane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        JScrollBar bar = pane.getVerticalScrollBar();
        bar.setUnitIncrement(16);
        bar.setOpaque(false);
        bar.setPreferredSize(new Dimension(9, 0));
        bar.setUI(new BasicScrollBarUI() {
            @Override
            protected void configureScrollBarColors() {
                super.configureScrollBarColors();
                thumbColor = new Color(186, 208, 201);
                trackColor = new Color(0, 0, 0, 0);
            }

            @Override protected JButton createDecreaseButton(int orientation) { return zero(); }
            @Override protected JButton createIncreaseButton(int orientation) { return zero(); }
            @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { }

            @Override
            protected void paintThumb(Graphics graphics, JComponent c, Rectangle r) {
                if (r.isEmpty() || !scrollbar.isEnabled()) return;
                Graphics2D g = aa(graphics);
                g.setColor(thumbColor);
                g.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 8, 8);
                g.dispose();
            }

            private JButton zero() {
                JButton button = new JButton();
                Dimension none = new Dimension(0, 0);
                button.setPreferredSize(none);
                button.setMinimumSize(none);
                button.setMaximumSize(none);
                return button;
            }
        });
    }

    // ------------------------------------------------------------------
    // Popup menu behind the "+" button
    // ------------------------------------------------------------------

    private static final class StyledPopup extends JPopupMenu {
        StyledPopup() {
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = aa(graphics);
            g.setColor(Color.WHITE);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
            g.setColor(BORDER);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
            g.dispose();
        }
    }

    private static final class PopupItem extends JPanel {
        private final JLabel label = new JLabel();
        private boolean hover;
        private boolean checked;

        PopupItem(String text, Runnable action) {
            super(new BorderLayout());
            setOpaque(false);
            setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
            label.setText(text);
            label.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
            label.setForeground(INK);
            label.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 34));
            add(label, BorderLayout.CENTER);
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent event) { hover = true; repaint(); }

                @Override
                public void mouseExited(MouseEvent event) { hover = false; repaint(); }

                @Override
                public void mouseReleased(MouseEvent event) {
                    if (!contains(event.getPoint())) return;
                    Container popup = SwingUtilities.getAncestorOfClass(JPopupMenu.class, PopupItem.this);
                    if (popup instanceof JPopupMenu menu) menu.setVisible(false);
                    action.run();
                }
            });
        }

        void setChecked(boolean checked) {
            this.checked = checked;
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            return new Dimension(Math.max(size.width, 200), size.height);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = aa(graphics);
            if (hover) {
                g.setColor(SOFT);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            }
            if (checked) {
                g.setColor(BLUE);
                g.fillOval(getWidth() - 24, (getHeight() - 8) / 2, 8, 8);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private static final class PopupSeparator extends JPanel {
        PopupSeparator() {
            setOpaque(false);
            setPreferredSize(new Dimension(1, 11));
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, 11);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = aa(graphics);
            g.setColor(BORDER);
            g.drawLine(10, getHeight() / 2, getWidth() - 10, getHeight() / 2);
            g.dispose();
        }
    }

    // ------------------------------------------------------------------
    // Shared bits (Avatar is also used by the chat header)
    // ------------------------------------------------------------------

    /** Compact initials avatar shared with the chat header. */
    static JPanel avatar(ConversationSummary item, int size) {
        boolean group = item.conversation().type() == ConversationType.GROUP;
        if (item.avatarUrl() != null && !item.avatarUrl().isBlank())
            return new ChatPanel.SenderAvatar(title(item), item.avatarUrl(), size);
        return new Avatar(title(item), group, size);
    }

    static final class Avatar extends JPanel {
        private final String initials;
        private final boolean group;
        private final Color color;

        Avatar(String title, boolean group, int size) {
            this.group = group;
            this.color = avatarColor(title, group);
            String[] words = title.strip().split("\\s+");
            initials = group ? "#" : words.length > 1
                    ? (words[0].substring(0, 1) + words[words.length - 1].substring(0, 1)).toUpperCase(Locale.ROOT)
                    : title.substring(0, 1).toUpperCase(Locale.ROOT);
            setOpaque(false);
            setPreferredSize(new Dimension(size, size));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(color);
            int size = Math.min(getWidth(), getHeight());
            g.fillOval(0, 0, size, size);
            g.setColor(Color.WHITE);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(11, size / 3)));
            var metrics = g.getFontMetrics();
            g.drawString(initials, (size - metrics.stringWidth(initials)) / 2,
                    (size - metrics.getHeight()) / 2 + metrics.getAscent());
            g.dispose();
        }
    }

    private static final class ConversationRenderer extends JPanel implements ListCellRenderer<ConversationSummary> {
        private final JPanel avatarSlot = new JPanel(new BorderLayout());
        private final JLabel name = new JLabel();
        private final JLabel snippet = new JLabel();
        private final JLabel timestamp = new JLabel();
        private final JLabel badge = new JLabel("", SwingConstants.CENTER) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(BLUE);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        private boolean selected;
        private boolean hovered;
        int hoverIndex = -1;

        ConversationRenderer() {
            super(new BorderLayout(12, 0));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
            avatarSlot.setOpaque(false);
            avatarSlot.setPreferredSize(new Dimension(40, 40));
            add(avatarSlot, BorderLayout.WEST);
            JPanel texts = new JPanel(new BorderLayout(0, 5));
            texts.setOpaque(false);
            name.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            name.setForeground(INK);
            snippet.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            snippet.setForeground(MUTED);
            texts.add(name, BorderLayout.NORTH);
            texts.add(snippet, BorderLayout.CENTER);
            add(texts, BorderLayout.CENTER);
            JPanel meta = new JPanel();
            meta.setOpaque(false);
            meta.setLayout(new BoxLayout(meta, BoxLayout.Y_AXIS));
            timestamp.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
            timestamp.setForeground(MUTED);
            timestamp.setAlignmentX(RIGHT_ALIGNMENT);
            badge.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            badge.setForeground(Color.WHITE);
            badge.setOpaque(false);
            badge.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
            badge.setAlignmentX(RIGHT_ALIGNMENT);
            meta.add(timestamp);
            meta.add(Box.createVerticalStrut(7));
            meta.add(badge);
            add(meta, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends ConversationSummary> source,
                ConversationSummary item, int index, boolean selected, boolean focused) {
            this.selected = selected;
            this.hovered = index == hoverIndex;
            String title = title(item);
            name.setText(clip(title, 23));
            snippet.setText(clip(preview(item), 29));
            timestamp.setText(time(item));
            avatarSlot.removeAll();
            avatarSlot.add(avatar(item, 40),
                    BorderLayout.CENTER);
            int unread = Math.max(0, item.unreadCount());
            badge.setText(unread > 99 ? "99+" : Integer.toString(unread));
            badge.setVisible(unread > 0);
            repaint();
            return this;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(selected ? PALE_BLUE : hovered ? HOVER : ChatTheme.MILK);
            g.fillRoundRect(0, 2, getWidth(), getHeight() - 4, 18, 18);
            g.dispose();
            super.paintComponent(graphics);
        }

        private static String clip(String value, int limit) {
            return value.length() > limit ? value.substring(0, limit - 1) + "…" : value;
        }
    }

    private static final class RoundedPanel extends JPanel {
        private final Color fill;
        private final int radius;
        private Color outline;

        RoundedPanel(Color fill, int radius) {
            this.fill = fill;
            this.radius = radius;
            setOpaque(false);
        }

        void setOutline(Color outline) {
            this.outline = outline;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), radius, radius);
            if (outline != null) {
                g.setColor(outline);
                g.setStroke(new BasicStroke(1.5f));
                g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, radius, radius);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private static final class RoundedActionButton extends JButton {
        RoundedActionButton() {
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setContentAreaFilled(false);
            setOpaque(false);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean pressed = getModel().isPressed();
            boolean hover = getModel().isRollover();
            int size = Math.min(getWidth(), getHeight()) - 4;
            int x = (getWidth() - size) / 2;
            int y = (getHeight() - size) / 2;
            g.setColor(new Color(20, 90, 82, hover ? 45 : 28));
            g.fillRoundRect(x, y + 3, size, size - 1, 15, 15);
            g.setPaint(new java.awt.GradientPaint(x, y,
                    hover ? new Color(48, 186, 169) : new Color(62, 194, 176),
                    x + size, y + size, pressed ? new Color(20, 105, 101) : ChatTheme.TEAL_DARK));
            g.fillRoundRect(x, y, size, size, 15, 15);
            g.setColor(new Color(255, 255, 255, 70));
            g.drawRoundRect(x + 1, y + 1, size - 3, size - 3, 13, 13);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int cx = getWidth() / 2;
            int cy = getHeight() / 2 - (pressed ? -1 : 0);
            g.drawLine(cx - 6, cy, cx + 6, cy);
            g.drawLine(cx, cy - 6, cx, cy + 6);
            if (hasFocus()) {
                g.setColor(ChatTheme.INK);
                g.setStroke(new BasicStroke(2f));
                g.drawRoundRect(x - 2, y - 2, size + 4, size + 4, 18, 18);
            }
            g.dispose();
        }
    }

    private static final class SearchGlyph extends JPanel {
        SearchGlyph() {
            setOpaque(false);
            setPreferredSize(new Dimension(19, 19));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(MUTED);
            g.setStroke(new BasicStroke(2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int y = (getHeight() - 19) / 2;
            g.drawOval(2, y + 1, 10, 10);
            g.drawLine(11, y + 10, 17, y + 16);
            g.dispose();
        }
    }

    private static final class PillButton extends JButton {
        private boolean active;

        PillButton(String label) {
            super(label);
            setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            setBorder(BorderFactory.createEmptyBorder(7, 13, 7, 13));
            setContentAreaFilled(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        }

        void setActive(boolean active) {
            this.active = active;
            setForeground(active ? Color.WHITE : MUTED);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(active ? BLUE : Color.WHITE);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}
