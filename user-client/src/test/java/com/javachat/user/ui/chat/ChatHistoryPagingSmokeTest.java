package com.javachat.user.ui.chat;

import com.javachat.shared.dto.ChatDtos.ConversationSummary;
import com.javachat.shared.model.ChatMessage;
import com.javachat.shared.model.ChatMessageStatus;
import com.javachat.shared.model.ChatMessageType;
import com.javachat.shared.model.Conversation;
import com.javachat.shared.model.ConversationMember;
import com.javachat.shared.model.ConversationType;
import com.javachat.shared.model.MemberRole;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Older history is requested on demand and hidden after the last page. */
public final class ChatHistoryPagingSmokeTest {
    private ChatHistoryPagingSmokeTest() { }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ChatPanel panel = new ChatPanel();
            AtomicInteger requests = new AtomicInteger();
            panel.setLoadOlderListener(id -> {
                if (id == 7L) requests.incrementAndGet();
            });
            Instant now = Instant.parse("2026-11-30T00:00:00Z");
            panel.setConversation(new ConversationSummary(new Conversation(7L, ConversationType.DIRECT,
                    1L, now, now), "Friend", null, null, 0));
            panel.setMessages(List.of(message(2L)));
            panel.setHistoryLoadState(7L, true, false, false);
            JButton older = findOlderButton(panel);
            require(older != null, "load older button missing");
            older.doClick();
            require(requests.get() == 1, "older page was not requested");

            panel.setHistoryPage(7L, List.of(message(1L), message(2L)), false);
            require(findOlderButton(panel) == null, "load older button remained after final page");

            panel.setCurrentUserId(1L);
            ChatMessage own = new ChatMessage(3L, 7L, 1L, null, "Reply",
                    ChatMessageType.TEXT, ChatMessageStatus.SENT, now.plusSeconds(3), null, List.of());
            panel.setMessages(List.of(message(1L), own));
            panel.setConversationMembers(List.of(
                    new ConversationMember(7L, 1L, MemberRole.MEMBER, now, null, now.plusSeconds(1)),
                    new ConversationMember(7L, 2L, MemberRole.MEMBER, now, null, now.plusSeconds(3))));
            JComponent ownAvatar = findReadAvatar(panel, 1L);
            JComponent friendAvatar = findReadAvatar(panel, 2L);
            require(ownAvatar != null && friendAvatar != null,
                    "read receipt avatars missing on reader or sender view");
            require(ownAvatar.getPreferredSize().width == 20
                            && friendAvatar.getToolTipText().contains("đã xem"),
                    "read receipt avatar size or tooltip is wrong");
            require(!findLabel(panel, "Đã xem bởi"), "text receipt remained under the message");
            panel.setSize(900, 650);
            layoutTree(panel);
            require(avatarX(ownAvatar, panel) > panel.getWidth() * 0.7
                            && avatarX(friendAvatar, panel) > panel.getWidth() * 0.7,
                    "read receipt avatars are not aligned with the chat's right edge");
        });
        System.out.println("ChatHistoryPagingSmokeTest passed");
    }

    private static JButton findOlderButton(Component component) {
        if (component instanceof JButton button && button.getText() != null
                && button.getText().contains("tin nhắn cũ")) return button;
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                JButton found = findOlderButton(child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean findLabel(Component component, String text) {
        if (component instanceof JLabel label && label.getText() != null
                && label.getText().startsWith(text)) return true;
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                if (findLabel(child, text)) return true;
            }
        }
        return false;
    }

    private static JComponent findReadAvatar(Component component, long userId) {
        if (component instanceof JComponent view
                && Long.valueOf(userId).equals(view.getClientProperty("readReceipt.userId"))) return view;
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                JComponent found = findReadAvatar(child, userId);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void layoutTree(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container nested) layoutTree(nested);
        }
    }

    private static int avatarX(JComponent avatar, ChatPanel panel) {
        Point position = SwingUtilities.convertPoint(avatar, 0, 0, panel);
        return position.x;
    }

    private static ChatMessage message(long id) {
        return new ChatMessage(id, 7L, 2L, null, "Message " + id,
                ChatMessageType.TEXT, ChatMessageStatus.SENT,
                Instant.parse("2026-11-30T00:00:00Z").plusSeconds(id), null, List.of());
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
}
