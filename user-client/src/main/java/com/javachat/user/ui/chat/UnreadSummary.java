package com.javachat.user.ui.chat;

import com.javachat.shared.json.Json;
import com.javachat.shared.model.ChatMessage;
import com.javachat.shared.model.ChatMessageStatus;
import com.javachat.shared.model.ChatMessageType;

import java.time.Instant;
import java.util.*;
import java.util.function.LongFunction;
import java.util.regex.Pattern;

final class UnreadSummary {
    static final int MAX_MESSAGES = 200;
    private static final Pattern SOURCE = Pattern.compile("^\\s*(?:[-*•]\\s*)?\\[(\\d{1,3})]\\s*(.+)$");

    // Freeze both ends before opening the chat advances last_read_at.
    record Window(long chat, long user, Instant readAt, Instant until, long lastId, int unread) {
        boolean includes(ChatMessage m) {
            return m.conversationId() == chat && m.senderId() != null && m.senderId() != user
                    && (readAt == null || m.createdAt().isAfter(readAt))
                    && (m.createdAt().isBefore(until) || m.createdAt().equals(until) && m.id() <= lastId);
        }

        boolean needsEarlier(List<ChatMessage> messages) {
            return !messages.isEmpty() && (readAt == null || messages.getFirst().createdAt().isAfter(readAt))
                    && messages.stream().filter(this::includes).limit(MAX_MESSAGES).count() < Math.min(unread, MAX_MESSAGES);
        }
    }

    record Input(String prompt, List<ChatMessage> sources, boolean shortened) {}
    record Point(String text, Long source) {}

    static Input prepare(Window window, List<ChatMessage> messages, LongFunction<String> name) {
        List<ChatMessage> selected = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        int remaining = 24_000;
        boolean shortened = false;
        int seen = 0;
        for (ChatMessage m : messages.reversed()) {
            if (!window.includes(m)) continue;
            if (++seen > Math.min(window.unread(), MAX_MESSAGES)) break;
            if (m.messageType() != ChatMessageType.TEXT || m.status() == ChatMessageStatus.DELETED
                    || m.content() == null || m.content().isBlank() || m.content().equals("[Tin nhắn mã hóa]")
                    || m.content().equals("[Không thể giải mã tin nhắn]")) continue;
            String text = m.content().strip();
            if (text.length() > 3000) {
                text = text.substring(0, Character.isHighSurrogate(text.charAt(2999)) ? 2999 : 3000) + "…";
                shortened = true;
            }
            String line = Json.stringify(Map.of("sender", name.apply(m.senderId()), "text", text));
            remaining -= line.length() + 7;
            if (remaining < 0) {
                shortened = true;
                break;
            }
            selected.add(m);
            lines.add(line);
        }
        Collections.reverse(selected);
        StringBuilder prompt = new StringBuilder();
        int index = 0;
        for (String line : lines.reversed()) prompt.append('[').append(++index).append("] ").append(line).append('\n');
        return new Input(prompt.toString(), List.copyOf(selected), shortened);
    }

    static List<Point> points(String answer, Input input) {
        List<Point> result = new ArrayList<>();
        for (String line : answer.lines().toList()) {
            if (line.isBlank()) continue;
            var match = SOURCE.matcher(line);
            boolean cited = match.matches();
            int n = cited ? Integer.parseInt(match.group(1)) : 0;
            Long source = n > 0 && n <= input.sources().size() ? input.sources().get(n - 1).id() : null;
            result.add(new Point(cited ? match.group(2) : line.strip(), source));
            if (result.size() == 5) break;
        }
        return result;
    }
}
