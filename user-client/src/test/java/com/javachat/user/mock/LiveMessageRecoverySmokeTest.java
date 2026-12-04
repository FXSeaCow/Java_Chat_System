package com.javachat.user.mock;

import com.javachat.shared.model.ChatMessage;
import com.javachat.shared.model.ChatMessageStatus;
import com.javachat.shared.model.ChatMessageType;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;

/** Offline messages from a new snapshot must coexist with newer socket events. */
public final class LiveMessageRecoverySmokeTest {
    private LiveMessageRecoverySmokeTest() { }

    public static void main(String[] args) {
        MockChatStore store = MockChatStore.fromSnapshot(snapshot(1L));
        ChatMessage liveEvent = message(3L);
        require(store.recordLiveMessage(liveEvent), "known conversation rejected event");

        store.mergeLiveSnapshot(MockChatStore.fromSnapshot(snapshot(1L, 2L)));
        require(store.messages(7L).stream().map(ChatMessage::id).toList().equals(List.of(1L, 2L, 3L)),
                "offline or live message was lost");
        require(store.conversationSummaries().getFirst().unreadCount() == 3,
                "recovered messages did not update unread count");

        store.mergeLiveSnapshot(MockChatStore.fromSnapshot(snapshot(1L, 2L, 3L)));
        require(store.messages(7L).size() == 3, "snapshot and event duplicated a message");
        require(!store.recordLiveMessage(new ChatMessage(4L, 99L, 2L, null, "unknown",
                        ChatMessageType.TEXT, ChatMessageStatus.SENT, Instant.parse("2026-11-30T00:00:04Z"),
                        null, List.of())), "unknown conversation should trigger a resync");

        Map<String, Object> pageSnapshot = new HashMap<>(snapshot(LongStream.rangeClosed(6, 35).toArray()));
        pageSnapshot.put("messageCounts", List.of(Map.of("conversation_id", 7L, "message_count", 35L)));
        pageSnapshot.put("unreadCounts", List.of(Map.of("conversation_id", 7L, "unread_count", 35L)));
        MockChatStore paged = MockChatStore.fromSnapshot(pageSnapshot);
        require(paged.messages(7L).size() == 30 && paged.hasOlderHistory(7L),
                "latest page did not expose older history");
        require(paged.conversationSummaries().getFirst().unreadCount() == 35,
                "unread count was limited to the loaded page");
        paged.addHistoryPage(7L, LongStream.rangeClosed(1, 5).mapToObj(LiveMessageRecoverySmokeTest::message)
                .toList(), false);
        require(paged.messages(7L).size() == 35 && !paged.hasOlderHistory(7L)
                && paged.oldestMessageId(7L) == 1L, "older page did not merge correctly");
        System.out.println("LiveMessageRecoverySmokeTest passed");
    }

    private static Map<String, Object> snapshot(long... messageIds) {
        List<Map<String, Object>> messages = new ArrayList<>();
        for (long id : messageIds) {
            messages.add(Map.of("id", id, "conversation_id", 7L, "sender_id", 2L,
                    "content", "message " + id, "message_type", "TEXT", "status", "SENT",
                    "created_at", Instant.parse("2026-11-30T00:00:00Z").plusSeconds(id).toString()));
        }
        return Map.of("currentUserId", 1L, "users", List.of(Map.of("id", 2L,
                        "username", "friend", "email", "friend@example.com",
                        "display_name", "Friend", "role", "USER", "status", "ACTIVE",
                        "created_at", "2026-11-30T00:00:00Z",
                        "updated_at", "2026-11-30T00:00:00Z")), "friendships", List.of(),
                "conversations", List.of(Map.of("id", 7L, "type", "DIRECT", "created_by", 1L,
                        "created_at", "2026-11-30T00:00:00Z", "updated_at", "2026-11-30T00:00:00Z")),
                "members", List.of(Map.of("conversation_id", 7L, "user_id", 1L,
                        "member_role", "MEMBER", "joined_at", "2026-11-30T00:00:00Z"),
                        Map.of("conversation_id", 7L, "user_id", 2L, "member_role", "MEMBER",
                                "joined_at", "2026-11-30T00:00:00Z")),
                "groups", List.of(), "messages", messages, "attachments", List.of());
    }

    private static ChatMessage message(long id) {
        return new ChatMessage(id, 7L, 2L, null, "message " + id,
                ChatMessageType.TEXT, ChatMessageStatus.SENT,
                Instant.parse("2026-11-30T00:00:00Z").plusSeconds(id), null, List.of());
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
}
