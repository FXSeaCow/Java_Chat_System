package com.javachat.user.ui.chat;

import com.javachat.shared.dto.ChatDtos.ConversationSummary;
import com.javachat.shared.model.Conversation;
import com.javachat.shared.model.ConversationType;
import com.javachat.shared.model.User;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.JTextField;
import java.awt.Component;
import java.awt.Container;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Incoming messages must not clear the current screen during list refresh. */
public final class ConversationListRefreshSmokeTest {
    private ConversationListRefreshSmokeTest() { }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ConversationListPanel panel = new ConversationListPanel();
            List<ConversationSummary> selections = new ArrayList<>();
            panel.setSelectionListener(selections::add);
            ConversationSummary first = summary("2026-11-30T00:00:00Z");
            panel.setConversations(List.of(first));
            require(selections.isEmpty(), "refresh selected a conversation unexpectedly");

            panel.selectConversation(7L);
            selections.clear();
            panel.setConversations(List.of(summary("2026-11-30T00:00:01Z")));
            require(selections.size() == 1 && selections.getFirst() != null
                    && selections.getFirst().conversation().id() == 7L,
                    "refresh cleared or lost the selected conversation");

            panel.clearSelection();
            selections.clear();
            panel.setConversations(List.of(summary("2026-11-30T00:00:02Z")));
            require(selections.isEmpty(), "refresh displaced another screen");

            JTextField search = find(panel, JTextField.class);
            search.setText("không khớp");
            selections.clear();
            panel.selectConversation(7L);
            require(search.getText().isEmpty() && !selections.isEmpty()
                    && selections.getLast() != null
                    && selections.getLast().conversation().id() == 7L,
                    "opening a friend's chat must reveal a conversation hidden by the list search");

            List<User> openedFriends = new ArrayList<>();
            panel.setOpenOnlineFriendListener(openedFriends::add);
            User onlineFriend = new User(2L, "alice", null, "Alice", null,
                    null, null, null, null, null, null, null);
            panel.setOnlineFriends(List.of(onlineFriend));
            JButton avatar = findOnlineFriend(panel, 2L);
            require(avatar != null && avatar.getToolTipText().contains("đang online"),
                    "online friend avatar missing from the recent section");
            panel.setSize(400, 700);
            layoutTree(panel);
            ChatPanel.SenderAvatar portrait = find(avatar, ChatPanel.SenderAvatar.class);
            JLabel name = find(avatar, JLabel.class);
            int portraitCenter = SwingUtilities.convertPoint(portrait,
                    portrait.getWidth() / 2, 0, avatar).x;
            int nameCenter = SwingUtilities.convertPoint(name,
                    name.getWidth() / 2, 0, avatar).x;
            require(Math.abs(portraitCenter - nameCenter) <= 1,
                    "online friend avatar and name are not centered together");
            avatar.doClick();
            require(openedFriends.equals(List.of(onlineFriend)),
                    "clicking an online avatar did not open that friend's chat");
            panel.setOnlineFriends(List.of());
            require(findOnlineFriend(panel, 2L) == null,
                    "offline friend avatar remained in the recent section");
        });
        System.out.println("ConversationListRefreshSmokeTest passed");
    }

    private static ConversationSummary summary(String updated) {
        Instant created = Instant.parse("2026-11-30T00:00:00Z");
        return new ConversationSummary(new Conversation(7L, ConversationType.DIRECT, 1L,
                created, Instant.parse(updated)), "Friend", null, null, 0);
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }

    private static <T extends Component> T find(Component root, Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        if (root instanceof Container container)
            for (Component child : container.getComponents()) {
                try { return find(child, type); }
                catch (IllegalStateException ignored) { }
            }
        throw new IllegalStateException("Component not found: " + type.getSimpleName());
    }

    private static JButton findOnlineFriend(Component root, long userId) {
        if (root instanceof JButton button
                && Long.valueOf(userId).equals(button.getClientProperty("onlineFriend.userId"))) return button;
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                JButton found = findOnlineFriend(child, userId);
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
}
