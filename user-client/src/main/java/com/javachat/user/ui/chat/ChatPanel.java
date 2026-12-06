package com.javachat.user.ui.chat;

import com.javachat.shared.dto.ChatDtos.ConversationSummary;
import com.javachat.shared.dto.ChatDtos.MessageSendRequest;
import com.javachat.shared.dto.AiDtos;
import com.javachat.shared.model.ChatMessage;
import com.javachat.shared.model.ChatMessageStatus;
import com.javachat.shared.model.ChatMessageType;
import com.javachat.shared.model.ConversationType;
import com.javachat.shared.model.MessageAttachment;
import com.javachat.user.ui.ActionButton;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.BasicStroke;
import java.awt.Dialog;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Container;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

/** Chat detail UI. Network and history loading are supplied by MainFrame's callbacks. */
public final class ChatPanel extends JPanel {
    private static final Color INK = ChatTheme.INK;
    private static final Color MUTED = ChatTheme.MUTED;
    private static final Color BLUE = ChatTheme.TEAL;
    private static final Color SKY = ChatTheme.TEAL;
    private static final Color CANVAS = ChatTheme.CREAM;
    private static final Color INPUT = ChatTheme.MILK;
    private static final Color BORDER = ChatTheme.BORDER;
    private static final Color SOFT = new Color(232, 243, 239);
    private static final Color SOFT_HOVER = new Color(214, 234, 227);
    private static final Color DANGER = new Color(200, 69, 69);
    private static final Color DANGER_SOFT = new Color(252, 234, 232);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JPanel messageList = new MessageStack();
    private final JScrollPane scroll;
    private final JPanel footer;
    private final JPanel south = new JPanel(new BorderLayout());
    private final LlmSuggestionPanel aiPanel = new LlmSuggestionPanel();
    private final JPanel body = new JPanel(new BorderLayout());
    private final HistorySearchPanel historySearch = new HistorySearchPanel();
    private final Map<Long, JPanel> messageRows = new HashMap<>();
    private final JTextArea composer = new JTextArea(2, 20) {
        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (!getText().isEmpty() || hasFocus()) return;
            Graphics2D g = aa(graphics);
            g.setColor(new Color(MUTED.getRed(), MUTED.getGreen(), MUTED.getBlue(), 190));
            g.setFont(getFont());
            g.drawString("Nhập tin nhắn...", getInsets().left, getInsets().top + g.getFontMetrics().getAscent());
            g.dispose();
        }
    };
    private final JLabel blockedNotice = new JLabel("Không thể nhắn tin 1-1 vì tài khoản này đã bị chặn.");
    private boolean conversationBlocked;
    private final JButton sendButton = new SendButton();
    private final JButton loadOlder = new JButton("Tải tin nhắn cũ");
    private final JLabel empty = new JLabel("Chưa có tin nhắn. Hãy bắt đầu cuộc trò chuyện!", SwingConstants.CENTER);
    private final List<ChatMessage> messages = new ArrayList<>();
    private final java.util.Set<Long> selectedMessageIds = new java.util.LinkedHashSet<>();
    private final JPanel selectionBar = new JPanel(new BorderLayout());
    private final JLabel selectionCount = new JLabel();
    private final JButton deleteSelected = new ActionButton("Xóa phía tôi", ActionButton.Style.DANGER);
    private final JButton recallSelected = new ActionButton("Thu hồi", ActionButton.Style.SECONDARY);
    private boolean selectingMessages;
    private java.util.function.BiConsumer<Long, List<Long>> hideMessagesListener = (id, ids) -> { };
    private java.util.function.BiConsumer<Long, List<Long>> recallMessagesListener = (id, ids) -> { };
    private java.util.function.BiConsumer<Long, String> reportSpam = (id, details) -> { };

    public void setReportSpamListener(java.util.function.BiConsumer<Long, String> listener) {
        reportSpam = listener;
    }

    public void setHideMessagesListener(java.util.function.BiConsumer<Long, List<Long>> listener) {
        hideMessagesListener = listener;
    }

    public void setRecallMessagesListener(java.util.function.BiConsumer<Long, List<Long>> listener) {
        recallMessagesListener = listener;
    }
    private ConversationSummary conversation;
    private long currentUserId;
    private long focusedMessageId = -1;
    private boolean searchOpen;
    private Consumer<MessageSendRequest> sendListener;
    private LongConsumer loadOlderListener = ignored -> { };
    private LongConsumer clearHistoryListener = ignored -> { };
    private boolean hasOlderHistory;
    private boolean historyLoading;
    private boolean historyLoadFailed;
    private final Map<UUID, MessageSendRequest> pendingMessages = new java.util.LinkedHashMap<>();
    private final java.util.Set<UUID> failedMessages = new java.util.HashSet<>();

    public void updatePendingMessage(MessageSendRequest request, boolean failed, boolean confirmed) {
        UUID id = request.clientMessageId();
        if (confirmed) pendingMessages.remove(id);
        else pendingMessages.put(id, request);
        if (failed) failedMessages.add(id);
        else failedMessages.remove(id);
        if (request.conversationId() == conversationId()) renderMessages();
    }
    private Consumer<AiDtos.ChatRequest> aiSuggestionListener;
    private boolean aiLoading;

    public ChatPanel() {
        super(new BorderLayout());
        setBackground(CANVAS);
        messageList.setLayout(new BoxLayout(messageList, BoxLayout.Y_AXIS));
        messageList.setBackground(CANVAS);
        messageList.setBorder(BorderFactory.createEmptyBorder(14, 33, 20, 33));
        scroll = new JScrollPane(messageList);
        scroll.getViewport().setBackground(CANVAS);
        thinScroll(scroll);
        body.setBackground(CANVAS);
        selectionBar.setBackground(ChatTheme.MILK);
        selectionBar.setBorder(BorderFactory.createEmptyBorder(8, 20, 8, 20));
        selectionBar.add(selectionCount, BorderLayout.WEST);
        JPanel selectionActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        selectionActions.setOpaque(false);
        JButton cancelSelection = new ActionButton("Hủy chọn", ActionButton.Style.SECONDARY);
        cancelSelection.addActionListener(event -> setSelectingMessages(false));
        deleteSelected.addActionListener(event -> submitMessageAction(false, List.copyOf(selectedMessageIds)));
        recallSelected.addActionListener(event -> submitMessageAction(true, List.copyOf(selectedMessageIds)));
        selectionActions.add(cancelSelection);
        selectionActions.add(deleteSelected);
        selectionActions.add(recallSelected);
        selectionBar.add(selectionActions, BorderLayout.EAST);
        body.add(selectionBar, BorderLayout.NORTH);
        updateSelectionBar();
        body.add(scroll, BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);
        footer = createComposer();
        south.add(aiPanel, BorderLayout.NORTH);
        south.add(footer, BorderLayout.SOUTH);
        south.setBackground(CANVAS);
        aiPanel.setVisible(false);
        aiPanel.setGenerateAction(this::requestAiSuggestion);
        aiPanel.setInsertAction(this::insertAiSuggestion);
        aiPanel.setCloseAction(() -> aiPanel.setVisible(false));
        add(south, BorderLayout.SOUTH);
        historySearch.setSelectMessageListener(this::focusMessage);
        historySearch.setCloseListener(() -> showSearch(false));
        loadOlder.setForeground(ChatTheme.TEAL_DARK);
        loadOlder.setContentAreaFilled(false);
        loadOlder.setFocusPainted(false);
        loadOlder.setBorder(BorderFactory.createEmptyBorder(7, 8, 12, 8));
        loadOlder.addActionListener(event -> {
            if (hasOlderHistory && !historyLoading && conversationId() > 0)
                loadOlderListener.accept(conversationId());
        });
        empty.setForeground(MUTED);
        empty.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        renderMessages();
    }

    public void setCurrentUserId(long userId) {
        currentUserId = userId;
        historySearch.setCurrentUserId(userId);
        renderMessages();
    }

    public void setSendListener(Consumer<MessageSendRequest> listener) {
        sendListener = listener;
        updateSendState();
    }

    public void setConversationBlocked(long conversationId, boolean blocked) {
        if (conversationId != conversationId()) return;
        conversationBlocked = blocked;
        composer.setEditable(!blocked);
        blockedNotice.setVisible(blocked);
        updateSendState();
        footer.revalidate();
        footer.repaint();
    }

    public void setLoadOlderListener(LongConsumer listener) {
        loadOlderListener = listener == null ? ignored -> { } : listener;
    }

    public void setClearHistoryListener(LongConsumer listener) {
        clearHistoryListener = listener == null ? ignored -> { } : listener;
    }

    public void setHistoryLoadState(long conversationId, boolean hasMore, boolean loading, boolean failed) {
        if (conversationId != conversationId()) return;
        hasOlderHistory = hasMore;
        historyLoading = loading;
        historyLoadFailed = failed;
        renderPreservingPosition();
    }

    public void setHistoryPage(long conversationId, List<ChatMessage> history, boolean hasMore) {
        if (conversationId != conversationId()) return;
        hasOlderHistory = hasMore;
        historyLoading = false;
        historyLoadFailed = false;
        replaceMessages(history);
        renderPreservingPosition();
    }

    public void setAiSuggestionListener(Consumer<AiDtos.ChatRequest> listener) {
        aiSuggestionListener = listener;
        if (!aiLoading) aiPanel.reset(listener != null);
    }

    public void setAiSuggestionResult(long conversationId, AiDtos.ChatResponse response) {
        if (conversationId != conversationId() || !aiLoading) return;
        aiLoading = false;
        if (response == null || response.response() == null || response.response().isBlank()) {
            aiPanel.setError("AI không trả về gợi ý. Hãy thử lại.");
        } else {
            aiPanel.setSuggestion(response.response(), response.model());
        }
    }

    public void setAiSuggestionError(long conversationId, String message) {
        if (conversationId != conversationId() || !aiLoading) return;
        aiLoading = false;
        aiPanel.setError(message);
    }

    public long conversationId() {
        return conversation == null ? -1 : conversation.conversation().id();
    }

    public void setConversation(ConversationSummary item) {
        if (item == null || item.conversation() == null) return;
        boolean changed = conversationId() != item.conversation().id();
        conversation = item;
        if (changed) {
            conversationBlocked = false;
            composer.setEditable(true);
            blockedNotice.setVisible(false);
            selectingMessages = false;
            selectedMessageIds.clear();
            updateSelectionBar();
            messages.clear();
            hasOlderHistory = false;
            historyLoading = false;
            historyLoadFailed = false;
            composer.setText("");
            focusedMessageId = -1;
            historySearch.setConversationTitle(ConversationListPanel.title(item));
            historySearch.setMessages(List.of());
            showSearch(false);
            aiLoading = false;
            aiPanel.reset(aiSuggestionListener != null);
            aiPanel.setVisible(false);
        }
        removeAll();
        add(createHeader(item), BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);
        renderMessages();
        updateSendState();
        revalidate();
        repaint();
    }

    /** Replace history for the visible conversation. Older pages can be included in the supplied list. */
    public void setMessages(List<ChatMessage> history) {
        boolean nearBottom = messages.isEmpty() || isNearBottom();
        replaceMessages(history);
        if (nearBottom) renderMessages();
        else renderPreservingPosition();
    }

    public void setOlderMessages(List<ChatMessage> history) {
        replaceMessages(history);
        renderPreservingPosition();
    }

    private void replaceMessages(List<ChatMessage> history) {
        messages.clear();
        if (history != null) {
            history.stream().filter(message -> message != null && message.conversationId() == conversationId())
                    .forEach(messages::add);
        }
        messages.sort(Comparator.comparing(ChatMessage::createdAt,
                Comparator.nullsLast(Comparator.naturalOrder())).thenComparingLong(ChatMessage::id));
        selectedMessageIds.removeIf(id -> messages.stream().noneMatch(message -> message.id() == id));
        updateSelectionBar();
        historySearch.setMessages(messages);
    }

    /** Add a server event or an acknowledged message without duplicating its ID. */
    public void appendMessage(ChatMessage message) {
        if (message == null || message.conversationId() != conversationId()) return;
        messages.removeIf(existing -> existing.id() == message.id());
        messages.add(message);
        messages.sort(Comparator.comparing(ChatMessage::createdAt,
                Comparator.nullsLast(Comparator.naturalOrder())).thenComparingLong(ChatMessage::id));
        historySearch.setMessages(messages);
        renderMessages();
    }

    // ------------------------------------------------------------------
    // Header
    // ------------------------------------------------------------------

    private JPanel createHeader(ConversationSummary item) {
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setBackground(ChatTheme.MILK);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER),
                BorderFactory.createEmptyBorder(11, 20, 11, 20)));
        String title = ConversationListPanel.title(item);
        header.add(new ConversationListPanel.Avatar(title,
                item.conversation().type() == ConversationType.GROUP, 38), BorderLayout.WEST);
        JPanel labels = new JPanel();
        labels.setOpaque(false);
        labels.setLayout(new BoxLayout(labels, BoxLayout.Y_AXIS));
        JLabel name = new JLabel(title);
        name.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        name.setForeground(INK);
        JLabel type = new JLabel(item.conversation().type() == ConversationType.GROUP
                ? "● Nhóm chat" : "● Đang hoạt động");
        type.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        type.setForeground(ChatTheme.TEAL_DARK);
        labels.add(Box.createVerticalGlue());
        labels.add(name);
        labels.add(Box.createVerticalStrut(2));
        labels.add(type);
        labels.add(Box.createVerticalGlue());
        header.add(labels, BorderLayout.CENTER);

        JButton find = new IconButton(Glyph.SEARCH, "Tìm trong lịch sử chat");
        find.addActionListener(event -> showSearch(!searchOpen));
        JButton call = new IconButton(Glyph.PHONE, "Chức năng gọi đang phát triển");
        call.setEnabled(false);
        JButton more = new IconButton(Glyph.MORE, "Tùy chọn");
        StyledPopup menu = new StyledPopup();
        menu.add(new PopupItem("Tìm trong hội thoại", () -> showSearch(true)));
        menu.add(new PopupItem("Gợi ý AI", () -> {
            aiPanel.setVisible(true);
            south.revalidate();
        }));
        menu.add(new PopupItem("Xóa toàn bộ lịch sử chat", () -> {
            if (JOptionPane.showConfirmDialog(this,
                    "Xóa toàn bộ lịch sử hội thoại này chỉ với tài khoản của bạn?\n"
                            + "Người khác vẫn xem được tin nhắn cũ. Bạn không thể khôi phục lịch sử đã xóa.",
                    "Xác nhận xóa lịch sử", JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION)
                clearHistoryListener.accept(item.conversation().id());
        }));
        menu.add(new PopupItem("Chọn nhiều tin nhắn", () -> setSelectingMessages(true)));
        more.addActionListener(event ->
                menu.show(more, more.getWidth() - menu.getPreferredSize().width, more.getHeight() + 6));
        header.add(centered(4, find, call, more), BorderLayout.EAST);
        return header;
    }

    private void setSelectingMessages(boolean enabled) {
        selectingMessages = enabled;
        selectedMessageIds.clear();
        updateSelectionBar();
        renderPreservingPosition();
    }

    private void updateSelectionBar() {
        selectionBar.setVisible(selectingMessages);
        selectionCount.setText("Đã chọn " + selectedMessageIds.size() + " tin nhắn (tối đa 100)");
        deleteSelected.setEnabled(!selectedMessageIds.isEmpty());
        recallSelected.setEnabled(!selectedMessageIds.isEmpty() && messages.stream()
                .filter(message -> selectedMessageIds.contains(message.id()))
                .allMatch(message -> message.senderId() != null && message.senderId() == currentUserId
                        && message.status() != ChatMessageStatus.DELETED));
    }

    private void submitMessageAction(boolean recall, List<Long> ids) {
        if (ids.isEmpty() || conversationId() <= 0) return;
        if (recall && !messages.stream().filter(message -> ids.contains(message.id()))
                .allMatch(message -> message.senderId() != null && message.senderId() == currentUserId
                        && message.status() != ChatMessageStatus.DELETED)) return;
        String verb = recall ? "Thu hồi" : "Xóa phía tôi";
        String scope = recall ? "mọi thành viên sẽ không còn thấy nội dung" : "chỉ tài khoản của bạn không còn thấy tin";
        if (JOptionPane.showConfirmDialog(this,
                verb + " " + ids.size() + " tin nhắn? Sau thao tác, " + scope + ".",
                "Xác nhận " + verb.toLowerCase(), JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) return;
        if (recall) recallMessagesListener.accept(conversationId(), ids);
        else hideMessagesListener.accept(conversationId(), ids);
        if (selectingMessages) setSelectingMessages(false);
    }

    private static JPanel centered(int gap, JComponent... components) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.insets = new Insets(0, gap, 0, 0);
        for (JComponent component : components) panel.add(component, constraints);
        return panel;
    }

    private void showSearch(boolean visible) {
        searchOpen = visible;
        body.removeAll();
        body.add(selectionBar, BorderLayout.NORTH);
        body.add(visible ? historySearch : scroll, BorderLayout.CENTER);
        south.setVisible(!visible);
        body.revalidate();
        body.repaint();
        if (visible) SwingUtilities.invokeLater(historySearch::focusSearch);
    }

    private void focusMessage(long messageId) {
        if (messages.stream().noneMatch(message -> message.id() == messageId)) return;
        focusedMessageId = messageId;
        showSearch(false);
        renderMessages(false);
        SwingUtilities.invokeLater(() -> {
            JPanel row = messageRows.get(messageId);
            if (row == null) return;
            scroll.validate();
            messageList.validate();
            int targetY = Math.max(0, row.getY() - Math.max(0,
                    (scroll.getViewport().getHeight() - row.getHeight()) / 2));
            scroll.getViewport().setViewPosition(new java.awt.Point(0, targetY));
        });
    }

    // ------------------------------------------------------------------
    // Composer
    // ------------------------------------------------------------------

    private JPanel createComposer() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(CANVAS);
        footer.setBorder(BorderFactory.createEmptyBorder(10, 18, 16, 18));
        blockedNotice.setForeground(DANGER);
        blockedNotice.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        blockedNotice.setBorder(BorderFactory.createEmptyBorder(0, 4, 8, 0));
        blockedNotice.setVisible(false);
        footer.add(blockedNotice, BorderLayout.NORTH);
        Bubble input = new Bubble(INPUT, 24);
        input.setLayout(new BorderLayout(6, 0));
        input.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        composer.setLineWrap(true);
        composer.setWrapStyleWord(true);
        composer.setOpaque(false);
        composer.setForeground(INK);
        composer.setCaretColor(INK);
        composer.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        composer.setRows(1);
        composer.setBorder(BorderFactory.createEmptyBorder(8, 6, 8, 0));
        composer.setToolTipText("Nhấn Enter để gửi, Shift+Enter để xuống dòng");
        composer.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("ENTER"), "send-message");
        composer.getActionMap().put("send-message", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) { sendMessage(); }
        });
        composer.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("shift ENTER"), "insert-break");
        composer.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { updateSendState(); }
            public void removeUpdate(DocumentEvent event) { updateSendState(); }
            public void changedUpdate(DocumentEvent event) { updateSendState(); }
        });
        composer.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { input.setOutline(BLUE); composer.repaint(); }
            @Override public void focusLost(FocusEvent event) { input.setOutline(null); composer.repaint(); }
        });

        JButton aiButton = new IconButton(Glyph.SPARKLE, "Gợi ý AI");
        aiButton.addActionListener(event -> {
            aiPanel.setVisible(!aiPanel.isVisible());
            south.revalidate();
        });
        input.add(centered(0, aiButton), BorderLayout.WEST);
        input.add(composer, BorderLayout.CENTER);

        sendButton.setPreferredSize(new Dimension(34, 34));
        sendButton.setToolTipText("Gửi tin nhắn");
        sendButton.addActionListener(event -> sendMessage());
        JButton emoji = new IconButton(Glyph.SMILE, "Chèn emoji");
        StyledPopup emojis = new StyledPopup();
        JPanel emojiRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 2, 0));
        emojiRow.setOpaque(false);
        for (String symbol : new String[] {"😊", "❤️", "👍", "😂", "🎉"}) {
            emojiRow.add(new EmojiChip(symbol, () -> {
                composer.insert(symbol, composer.getCaretPosition());
                composer.requestFocusInWindow();
            }));
        }
        emojis.add(emojiRow);
        emoji.addActionListener(event -> emojis.show(emoji,
                emoji.getWidth() - emojis.getPreferredSize().width, -emojis.getPreferredSize().height - 6));
        input.add(centered(4, emoji, sendButton), BorderLayout.EAST);
        footer.add(input, BorderLayout.CENTER);
        updateSendState();
        return footer;
    }

    private void updateSendState() {
        sendButton.setEnabled(conversation != null && sendListener != null
                && !conversationBlocked && !composer.getText().isBlank());
    }

    private void requestAiSuggestion() {
        if (conversation == null || aiLoading) return;
        if (aiSuggestionListener == null) {
            aiPanel.reset(false);
            return;
        }
        List<ChatMessage> context = messages.stream()
                .filter(message -> message.messageType() == ChatMessageType.TEXT
                        && message.status() != ChatMessageStatus.DELETED
                        && message.content() != null && !message.content().isBlank())
                .toList();
        if (context.isEmpty()) {
            aiPanel.setError("Chưa có tin nhắn để tạo gợi ý.");
            return;
        }
        StringBuilder prompt = new StringBuilder("Dựa trên hội thoại sau, gợi ý một câu trả lời ngắn gọn, tự nhiên bằng tiếng Việt. "
                + "Chỉ trả về nội dung tin nhắn, không giải thích.\n");
        for (ChatMessage message : context.subList(Math.max(0, context.size() - 6), context.size())) {
            prompt.append(message.senderId() != null && message.senderId() == currentUserId ? "Bạn: " : "Người kia: ")
                    .append(message.content().strip()).append('\n');
        }
        aiLoading = true;
        aiPanel.setLoading();
        try {
            aiSuggestionListener.accept(new AiDtos.ChatRequest(conversationId(), prompt.toString()));
        } catch (RuntimeException exception) {
            aiLoading = false;
            aiPanel.setError("Không thể gửi yêu cầu gợi ý. Hãy thử lại.");
        }
    }

    private void insertAiSuggestion() {
        String text = aiPanel.suggestion().strip();
        if (text.isEmpty()) return;
        String draft = composer.getText();
        composer.setText(draft.isBlank() ? text : draft.stripTrailing() + "\n" + text);
        composer.requestFocusInWindow();
        aiPanel.setVisible(false);
    }

    private void sendMessage() {
        if (conversation == null || sendListener == null || conversationBlocked) return;
        String content = composer.getText().strip();
        if (content.isEmpty()) return;
        MessageSendRequest request = new MessageSendRequest(conversationId(), UUID.randomUUID(), null,
                ChatMessageType.TEXT, content, List.of());
        sendListener.accept(request);
        composer.setText("");
        composer.requestFocusInWindow();
    }

    // ------------------------------------------------------------------
    // Message list
    // ------------------------------------------------------------------

    private boolean isNearBottom() {
        var bar = scroll.getVerticalScrollBar();
        return bar.getValue() + bar.getVisibleAmount() >= bar.getMaximum() - 30;
    }

    private void renderPreservingPosition() {
        var bar = scroll.getVerticalScrollBar();
        int previousMaximum = bar.getMaximum();
        int previousValue = bar.getValue();
        renderMessages(false);
        javax.swing.SwingUtilities.invokeLater(() ->
                bar.setValue(previousValue + bar.getMaximum() - previousMaximum));
    }

    private void renderMessages() {
        renderMessages(true);
    }

    private void renderMessages(boolean scrollToBottom) {
        messageList.removeAll();
        messageRows.clear();
        if (hasOlderHistory || historyLoading) {
            loadOlder.setText(historyLoading ? "Đang tải tin nhắn cũ..."
                    : historyLoadFailed ? "Tải thất bại – thử lại" : "Tải tin nhắn cũ");
            loadOlder.setEnabled(!historyLoading);
            JPanel olderRow = new JPanel(new FlowLayout(FlowLayout.CENTER));
            olderRow.setOpaque(false);
            olderRow.setAlignmentX(LEFT_ALIGNMENT);
            olderRow.add(loadOlder);
            messageList.add(olderRow);
        }
        if (messages.isEmpty() && pendingMessages.values().stream()
                .noneMatch(request -> request.conversationId() == conversationId())) {
            JPanel emptyRow = new JPanel(new GridBagLayout());
            emptyRow.setOpaque(false);
            emptyRow.setAlignmentX(LEFT_ALIGNMENT);
            emptyRow.setPreferredSize(new Dimension(0, 260));
            emptyRow.add(empty);
            messageList.add(emptyRow);
        } else {
            LocalDate lastDay = null;
            for (ChatMessage message : messages) {
                LocalDate day = message.createdAt() == null ? null
                        : message.createdAt().atZone(ZoneId.systemDefault()).toLocalDate();
                if (day != null && !day.equals(lastDay)) {
                    messageList.add(dayLabel(day));
                    lastDay = day;
                }
                JPanel row = messageRow(message);
                messageRows.put(message.id(), row);
                messageList.add(row);
                messageList.add(Box.createVerticalStrut(15));
            }
        }
        for (MessageSendRequest request : pendingMessages.values()) {
            if (request.conversationId() != conversationId()) continue;
            messageList.add(pendingRow(request));
            messageList.add(Box.createVerticalStrut(15));
        }
        messageList.revalidate();
        messageList.repaint();
        if (scrollToBottom) SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar()
                .setValue(scroll.getVerticalScrollBar().getMaximum()));
    }

    private JPanel dayLabel(LocalDate day) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 4));
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        JLabel label = new JLabel(day.equals(LocalDate.now()) ? "HÔM NAY" : DAY.format(day)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = aa(graphics);
                g.setColor(ChatTheme.TEAL_PALE);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        label.setForeground(MUTED);
        label.setOpaque(false);
        label.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));
        label.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        row.add(label);
        return row;
    }

    private JPanel messageRow(ChatMessage message) {
        boolean own = message.senderId() != null && message.senderId() == currentUserId;
        boolean system = message.messageType() == ChatMessageType.SYSTEM;
        JPanel row = new JPanel(new FlowLayout(system ? FlowLayout.CENTER
                : own ? FlowLayout.RIGHT : FlowLayout.LEFT, 0, 0));
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        if (selectingMessages) {
            javax.swing.JCheckBox select = new javax.swing.JCheckBox();
            select.setOpaque(false);
            select.setSelected(selectedMessageIds.contains(message.id()));
            select.setToolTipText("Chọn tin nhắn");
            select.addActionListener(event -> {
                if (select.isSelected() && selectedMessageIds.size() >= 100) {
                    select.setSelected(false);
                    return;
                }
                if (select.isSelected()) selectedMessageIds.add(message.id());
                else selectedMessageIds.remove(message.id());
                updateSelectionBar();
            });
            row.add(select);
        }
        if (system) {
            JLabel label = new JLabel(content(message));
            label.setForeground(MUTED);
            label.setFont(new Font(Font.SANS_SERIF, Font.ITALIC, 12));
            row.add(label);
            return row;
        }
        boolean hasFile = message.status() != ChatMessageStatus.DELETED
                && message.messageType() == ChatMessageType.FILE && !message.attachments().isEmpty();
        JPanel bubble = new Bubble(own && !hasFile ? BLUE : ChatTheme.MILK, 18,
                message.id() == focusedMessageId);
        bubble.setLayout(new BoxLayout(bubble, BoxLayout.Y_AXIS));
        bubble.setBorder(BorderFactory.createEmptyBorder(9, 13, 9, 13));
        if (hasFile) {
            bubble.add(attachmentCard(message.attachments().get(0)));
        } else {
            bubble.add(messageText(content(message), own ? Color.WHITE : INK));
        }
        JLabel time = new JLabel(message.createdAt() == null ? "" : TIME.format(
                message.createdAt().atZone(ZoneId.systemDefault())));
        time.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        time.setForeground(MUTED);
        time.setAlignmentX(own ? RIGHT_ALIGNMENT : LEFT_ALIGNMENT);
        JPanel stack = new JPanel();
        stack.setOpaque(false);
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        bubble.setAlignmentX(own ? RIGHT_ALIGNMENT : LEFT_ALIGNMENT);
        stack.add(bubble);
        stack.add(Box.createVerticalStrut(4));
        stack.add(time);
        if (message.senderId() != null && !selectingMessages) {
            row.add(withMessageActions(stack, message, own));
        } else {
            row.add(stack);
        }
        return row;
    }

    private JPanel withMessageActions(JPanel message, ChatMessage chatMessage, boolean own) {
        JPanel cluster = new JPanel(new BorderLayout(4, 0));
        cluster.setOpaque(false);
        cluster.add(message, BorderLayout.CENTER);

        JButton more = new IconButton(Glyph.MORE, "Tùy chọn tin nhắn");
        JPanel slot = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        slot.setOpaque(false);
        slot.add(more);
        slot.setPreferredSize(more.getPreferredSize());
        cluster.add(slot, BorderLayout.EAST);
        more.setVisible(false);

        StyledPopup menu = new StyledPopup();
        if (!own && chatMessage.status() != ChatMessageStatus.DELETED)
            menu.add(new PopupItem("Báo cáo spam", () -> promptSpamReport(chatMessage.id())));
        menu.add(new PopupItem("Xóa phía tôi", () -> submitMessageAction(false, List.of(chatMessage.id()))));
        if (own && chatMessage.status() != ChatMessageStatus.DELETED)
            menu.add(new PopupItem("Thu hồi", () -> submitMessageAction(true, List.of(chatMessage.id()))));
        more.addActionListener(event -> menu.show(more, 0, more.getHeight()));
        MouseAdapter hover = new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent event) {
                more.setVisible(true);
            }

            @Override public void mouseExited(MouseEvent event) {
                var point = SwingUtilities.convertPoint(event.getComponent(), event.getPoint(), cluster);
                if (!cluster.contains(point) && !menu.isVisible()) more.setVisible(false);
            }
        };
        trackMessageHover(cluster, hover);
        menu.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
            @Override public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent event) { }
            @Override public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent event) {
                more.setVisible(false);
            }
            @Override public void popupMenuCanceled(javax.swing.event.PopupMenuEvent event) {
                more.setVisible(false);
            }
        });
        return cluster;
    }

    private static void trackMessageHover(Component component, MouseAdapter hover) {
        component.addMouseListener(hover);
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) trackMessageHover(child, hover);
        }
    }

    private void promptSpamReport(long messageId) {
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this),
                "Báo cáo spam", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

        JPanel form = new JPanel(new BorderLayout(0, 16));
        form.setBackground(ChatTheme.MILK);
        form.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(22, 24, 20, 24)));
        JLabel title = new JLabel("Báo cáo spam");
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
        title.setForeground(INK);
        form.add(title, BorderLayout.NORTH);

        JTextArea details = new JTextArea(4, 30);
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        details.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        details.setForeground(INK);
        details.setCaretColor(ChatTheme.TEAL_DARK);
        details.setBackground(ChatTheme.CREAM);
        details.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        JScrollPane field = new JScrollPane(details);
        field.setBorder(BorderFactory.createLineBorder(BORDER, 1, true));
        JLabel label = new JLabel("Mô tả spam (không bắt buộc)");
        label.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        label.setForeground(INK);
        label.setLabelFor(details);
        JLabel validation = new JLabel(" ");
        validation.setForeground(DANGER);
        JPanel body = new JPanel(new BorderLayout(0, 8));
        body.setOpaque(false);
        body.add(label, BorderLayout.NORTH);
        body.add(field, BorderLayout.CENTER);
        body.add(validation, BorderLayout.SOUTH);
        form.add(body, BorderLayout.CENTER);

        JButton cancel = new ActionButton("Hủy", ActionButton.Style.SECONDARY);
        JButton send = new ActionButton("Gửi báo cáo", ActionButton.Style.PRIMARY);
        cancel.addActionListener(event -> dialog.dispose());
        send.addActionListener(event -> {
            String description = details.getText().strip();
            if (description.length() > 1000) {
                validation.setText("Mô tả tối đa 1000 ký tự.");
                details.requestFocusInWindow();
                return;
            }
            dialog.dispose();
            reportSpam.accept(messageId, description);
        });
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(cancel);
        actions.add(send);
        form.add(actions, BorderLayout.SOUTH);

        dialog.setContentPane(form);
        dialog.getRootPane().setDefaultButton(send);
        dialog.getRootPane().registerKeyboardAction(event -> dialog.dispose(),
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    /** A message that is still being sent, or failed and can be retried. */
    private JPanel pendingRow(MessageSendRequest request) {
        boolean failed = failedMessages.contains(request.clientMessageId());
        JPanel row = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        Bubble bubble = failed
                ? new Bubble(DANGER_SOFT, 18, false, DANGER)
                : new Bubble(new Color(BLUE.getRed(), BLUE.getGreen(), BLUE.getBlue(), 185), 18);
        bubble.setLayout(new BoxLayout(bubble, BoxLayout.Y_AXIS));
        bubble.setBorder(BorderFactory.createEmptyBorder(9, 13, 9, 13));
        bubble.add(messageText(request.content(), failed ? INK : Color.WHITE));
        bubble.setAlignmentX(RIGHT_ALIGNMENT);

        JPanel status = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        status.setOpaque(false);
        JLabel label = new JLabel(failed ? "Gửi thất bại" : "Đang gửi…");
        label.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        label.setForeground(failed ? DANGER : MUTED);
        status.add(label);
        if (failed) {
            ChipButton retry = new ChipButton("Thử gửi lại", true);
            retry.addActionListener(event -> {
                if (sendListener != null) sendListener.accept(request);
            });
            status.add(retry);
        }
        status.setAlignmentX(RIGHT_ALIGNMENT);

        JPanel stack = new JPanel();
        stack.setOpaque(false);
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        stack.add(bubble);
        stack.add(Box.createVerticalStrut(4));
        stack.add(status);
        row.add(stack);
        return row;
    }

    private static JTextArea messageText(String body, Color color) {
        JTextArea text = new JTextArea(body);
        text.setEditable(false);
        text.setFocusable(false);
        text.setOpaque(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        text.setForeground(color);
        int width = Math.min(340, Math.max(70, longestLineWidth(text, body) + 8));
        text.setSize(new Dimension(width, Short.MAX_VALUE));
        Dimension size = text.getPreferredSize();
        text.setPreferredSize(new Dimension(width, size.height));
        return text;
    }

    private static JPanel attachmentCard(MessageAttachment attachment) {
        JPanel card = new JPanel(new BorderLayout(10, 0));
        card.setOpaque(false);
        card.setPreferredSize(new Dimension(220, 46));
        card.add(new FileGlyph(), BorderLayout.WEST);
        JPanel details = new JPanel();
        details.setOpaque(false);
        details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
        String fileName = attachment.fileName() == null || attachment.fileName().isBlank()
                ? "Tệp đính kèm" : attachment.fileName();
        JLabel name = new JLabel(fileName.length() > 27 ? fileName.substring(0, 26) + "…" : fileName);
        name.setToolTipText(fileName);
        name.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        name.setForeground(INK);
        String fileSize = attachment.fileSize() >= 1024 * 1024
                ? String.format(java.util.Locale.ROOT, "%.1f MB", attachment.fileSize() / 1048576.0)
                : Math.max(1, attachment.fileSize() / 1024) + " KB";
        JLabel size = new JLabel("Tệp đính kèm · " + fileSize);
        size.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        size.setForeground(MUTED);
        details.add(Box.createVerticalGlue());
        details.add(name);
        details.add(Box.createVerticalStrut(3));
        details.add(size);
        details.add(Box.createVerticalGlue());
        card.add(details, BorderLayout.CENTER);
        return card;
    }

    private static int longestLineWidth(JTextArea area, String body) {
        int longest = 0;
        for (String line : body.split("\\R", -1)) {
            longest = Math.max(longest, area.getFontMetrics(area.getFont()).stringWidth(line));
        }
        return longest;
    }

    private static String content(ChatMessage message) {
        if (message.status() == ChatMessageStatus.DELETED) return "Tin nhắn đã thu hồi";
        if (message.content() != null && !message.content().isBlank()) return message.content();
        return switch (message.messageType()) {
            case IMAGE -> "Đã gửi hình ảnh";
            case FILE -> "Đã gửi tệp đính kèm";
            default -> "";
        };
    }

    // ------------------------------------------------------------------
    // Painting helpers and small components
    // ------------------------------------------------------------------

    private static Graphics2D aa(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    /** Slim, rounded, track-less vertical scrollbar. */
    private static void thinScroll(JScrollPane pane) {
        pane.setBorder(null);
        pane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        JScrollBar bar = pane.getVerticalScrollBar();
        bar.setUnitIncrement(20);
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

    private static final class Bubble extends JPanel {
        private final Color color;
        private final int radius;
        private final boolean highlighted;
        private Color outline;

        Bubble(Color color, int radius) {
            this(color, radius, false, null);
        }

        Bubble(Color color, int radius, boolean highlighted) {
            this(color, radius, highlighted, null);
        }

        Bubble(Color color, int radius, boolean highlighted, Color outline) {
            this.color = color;
            this.radius = radius;
            this.highlighted = highlighted;
            this.outline = outline;
            setOpaque(false);
        }

        void setOutline(Color outline) {
            this.outline = outline;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = aa(graphics);
            g.setColor(color);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), radius, radius);
            Color line = outline != null ? outline : ChatTheme.MILK.equals(color) ? BORDER : null;
            if (line != null) {
                g.setColor(line);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            }
            if (highlighted) {
                g.setColor(new Color(242, 174, 39));
                g.setStroke(new BasicStroke(2));
                g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, radius, radius);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private static final class MessageStack extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 20;
        }
        @Override public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return Math.max(20, visibleRect.height - 40);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    private static final class SendButton extends JButton {
        SendButton() {
            setBorder(null);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = aa(graphics);
            g.setColor(isEnabled() ? SKY : new Color(159, 216, 203));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int mid = getHeight() / 2;
            int tip = getWidth() / 2 + 6;
            g.drawLine(getWidth() / 2 - 6, mid, tip, mid);
            g.drawLine(tip - 5, mid - 5, tip, mid);
            g.drawLine(tip - 5, mid + 5, tip, mid);
            g.dispose();
        }
    }

    private enum Glyph { SEARCH, PHONE, MORE, SMILE, SPARKLE }

    /** Flat icon button with a painted glyph (no dependence on font symbols). */
    private static final class IconButton extends JButton {
        private final Glyph glyph;
        private boolean hover;

        IconButton(Glyph glyph, String tooltip) {
            this.glyph = glyph;
            setToolTipText(tooltip);
            setBorder(null);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setOpaque(false);
            setPreferredSize(new Dimension(34, 34));
            setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent event) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent event) { hover = false; repaint(); }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = aa(graphics);
            int side = Math.min(getWidth(), getHeight());
            if (hover && isEnabled()) {
                g.setColor(SOFT);
                g.fillRoundRect((getWidth() - side) / 2, (getHeight() - side) / 2, side, side, 12, 12);
            }
            Color color = !isEnabled() ? new Color(MUTED.getRed(), MUTED.getGreen(), MUTED.getBlue(), 120)
                    : glyph == Glyph.SPARKLE ? BLUE : INK;
            g.setColor(color);
            g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int cx = getWidth() / 2;
            int cy = getHeight() / 2;
            switch (glyph) {
                case SEARCH -> {
                    g.drawOval(cx - 7, cy - 7, 10, 10);
                    g.drawLine(cx + 2, cy + 2, cx + 7, cy + 7);
                }
                case MORE -> {
                    for (int dx = -6; dx <= 6; dx += 6) g.fillOval(cx + dx - 2, cy - 2, 4, 4);
                }
                case PHONE -> {
                    g.drawRoundRect(cx - 5, cy - 8, 10, 16, 4, 4);
                    g.drawLine(cx - 1, cy + 5, cx + 1, cy + 5);
                }
                case SMILE -> {
                    g.drawOval(cx - 8, cy - 8, 16, 16);
                    g.fillOval(cx - 4, cy - 3, 3, 3);
                    g.fillOval(cx + 2, cy - 3, 3, 3);
                    g.drawArc(cx - 4, cy - 3, 8, 8, 210, 120);
                }
                case SPARKLE -> {
                    Path2D.Double star = new Path2D.Double();
                    double r = 9.5;
                    double i = 2.8;
                    star.moveTo(cx, cy - r);
                    star.lineTo(cx + i, cy - i);
                    star.lineTo(cx + r, cy);
                    star.lineTo(cx + i, cy + i);
                    star.lineTo(cx, cy + r);
                    star.lineTo(cx - i, cy + i);
                    star.lineTo(cx - r, cy);
                    star.lineTo(cx - i, cy - i);
                    star.closePath();
                    g.fill(star);
                }
            }
            g.dispose();
        }
    }

    /** Small rounded text button used for "Thử gửi lại". */
    private static final class ChipButton extends JButton {
        private final boolean danger;
        private boolean hover;

        ChipButton(String text, boolean danger) {
            super(text);
            this.danger = danger;
            setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            setForeground(danger ? DANGER : INK);
            setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));
            setContentAreaFilled(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent event) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent event) { hover = false; repaint(); }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = aa(graphics);
            g.setColor(danger ? (hover ? new Color(248, 215, 212) : DANGER_SOFT) : (hover ? SOFT_HOVER : SOFT));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private static final class FileGlyph extends JPanel {
        FileGlyph() {
            setOpaque(false);
            setPreferredSize(new Dimension(40, 40));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = aa(graphics);
            g.setColor(ChatTheme.TEAL_PALE);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            g.setColor(BLUE);
            g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int cx = getWidth() / 2;
            int cy = getHeight() / 2;
            g.drawRoundRect(cx - 7, cy - 10, 14, 20, 4, 4);
            g.drawLine(cx - 3, cy - 3, cx + 3, cy - 3);
            g.drawLine(cx - 3, cy + 2, cx + 3, cy + 2);
            g.dispose();
        }
    }

    // ---------- rounded popup menus ----------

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
        private boolean hover;

        PopupItem(String text, Runnable action) {
            super(new BorderLayout());
            setOpaque(false);
            setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
            JLabel label = new JLabel(text);
            label.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
            label.setForeground(INK);
            label.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 30));
            add(label, BorderLayout.CENTER);
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent event) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent event) { hover = false; repaint(); }
                @Override public void mouseReleased(MouseEvent event) {
                    if (!contains(event.getPoint())) return;
                    Container popup = SwingUtilities.getAncestorOfClass(JPopupMenu.class, PopupItem.this);
                    if (popup instanceof JPopupMenu menu) menu.setVisible(false);
                    action.run();
                }
            });
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            return new Dimension(Math.max(size.width, 190), size.height);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            if (hover) {
                Graphics2D g = aa(graphics);
                g.setColor(SOFT);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g.dispose();
            }
            super.paintComponent(graphics);
        }
    }

    private static final class EmojiChip extends JPanel {
        private boolean hover;

        EmojiChip(String symbol, Runnable action) {
            super(new BorderLayout());
            setOpaque(false);
            setCursor(new java.awt.Cursor(java.awt.Cursor.HAND_CURSOR));
            JLabel label = new JLabel(symbol, SwingConstants.CENTER);
            label.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 20));
            label.setBorder(BorderFactory.createEmptyBorder(5, 7, 5, 7));
            add(label, BorderLayout.CENTER);
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent event) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent event) { hover = false; repaint(); }
                @Override public void mouseReleased(MouseEvent event) {
                    if (!contains(event.getPoint())) return;
                    Container popup = SwingUtilities.getAncestorOfClass(JPopupMenu.class, EmojiChip.this);
                    if (popup instanceof JPopupMenu menu) menu.setVisible(false);
                    action.run();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            if (hover) {
                Graphics2D g = aa(graphics);
                g.setColor(SOFT);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g.dispose();
            }
            super.paintComponent(graphics);
        }
    }
}
