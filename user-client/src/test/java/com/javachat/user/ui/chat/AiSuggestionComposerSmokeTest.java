package com.javachat.user.ui.chat;

import com.javachat.shared.dto.AiDtos;
import com.javachat.user.mock.MockChatStore;

import javax.swing.JButton;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Verifies AI responses become editable chat drafts without sending a message. */
public final class AiSuggestionComposerSmokeTest {
    private AiSuggestionComposerSmokeTest() { }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ChatPanel chat = new ChatPanel();
            var conversation = new MockChatStore().conversationSummaries().getFirst();
            chat.setConversation(conversation);
            long conversationId = conversation.conversation().id();
            JTextArea composer = field(chat, "composer", JTextArea.class);
            LlmSuggestionPanel assistant = field(chat, "aiPanel", LlmSuggestionPanel.class);
            JTextArea prompt = field(assistant, "suggestion", JTextArea.class);
            JButton generate = field(assistant, "generate", JButton.class);
            List<AiDtos.ChatRequest> requests = new ArrayList<>();
            AtomicInteger sent = new AtomicInteger();
            chat.setAiSuggestionListener(requests::add);
            chat.setSendListener(ignored -> sent.incrementAndGet());

            assistant.setVisible(true);
            prompt.setText("Hỏi thăm người bạn này");
            generate.doClick();
            require(requests.size() == 1 && requests.getFirst().action() == AiDtos.Action.SUGGEST,
                    "the suggestion request was not sent");
            chat.setAiSuggestionResult(conversationId,
                    new AiDtos.ChatResponse(1, "Chào bạn, hôm nay bạn thế nào?", "test", 0, 0));
            require(composer.getText().equals("Chào bạn, hôm nay bạn thế nào?"),
                    "AI response did not appear in the chat composer");
            require(!assistant.isVisible(), "assistant stayed open after a successful response");
            require(sent.get() == 0, "AI response was sent without user action");

            assistant.setVisible(true);
            assistant.prepareDraft(composer.getText());
            generate.doClick();
            chat.setAiSuggestionResult(conversationId,
                    new AiDtos.ChatResponse(2, "Hôm nay bạn có khỏe không?", "test", 0, 0));
            require(composer.getText().equals("Hôm nay bạn có khỏe không?"),
                    "the suggestion did not replace the existing composer draft");

            assistant.setVisible(true);
            prompt.setText("Viết câu khác");
            generate.doClick();
            composer.setText("Tôi đang viết dở");
            chat.setAiSuggestionResult(conversationId,
                    new AiDtos.ChatResponse(3, "Gợi ý mới", "test", 0, 0));
            require(composer.getText().equals("Tôi đang viết dở\n\nGợi ý mới"),
                    "typing during the AI request was overwritten");
            require(sent.get() == 0, "an AI response was sent without user action");
        });
        System.out.println("AiSuggestionComposerSmokeTest passed");
    }

    private static <T> T field(Object target, String name, Class<T> type) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return type.cast(field.get(target));
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
