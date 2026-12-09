package com.javachat.user.ui.chat;

import com.javachat.user.mock.MockChatStore;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.lang.reflect.Field;
import java.util.List;

public final class MainFrameNavigationSmokeTest {
    private MainFrameNavigationSmokeTest() { }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            MainFrame frame = new MainFrame();
            try {
                MockChatStore store = new MockChatStore();
                JPanel pages = pages(frame);
                var conversation = store.conversationSummaries().getFirst();
                frame.showFriends();
                require(!pages.getComponent(0).isVisible(), "friends page was not selected");
                frame.showOpeningConversation(store.allUsers().get(1));
                require(pages.getComponent(0).isVisible(),
                        "clicking Message did not switch to the chat page immediately");
                frame.showFriends();
                frame.setConversations(List.of());
                frame.openConversation(conversation);
                require(pages.getComponent(0).isVisible()
                                && frame.activeConversationId() == conversation.conversation().id(),
                        "chat did not open when the conversation list lacked the target");
            } finally {
                frame.dispose();
            }
        });
        System.out.println("MainFrameNavigationSmokeTest passed");
    }

    private static JPanel pages(MainFrame frame) {
        try {
            Field field = MainFrame.class.getDeclaredField("pageContainer");
            field.setAccessible(true);
            return (JPanel) field.get(frame);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
