package com.javachat.user.ui.chat;

import com.javachat.shared.dto.ChatDtos.ConversationSummary;
import com.javachat.shared.model.Conversation;
import com.javachat.shared.model.ConversationType;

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
}
