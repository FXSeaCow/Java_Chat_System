package com.javachat.user.mock;

import com.javachat.shared.dto.ChatDtos.ConversationReadEvent;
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
        ConversationReadEvent read = new ConversationReadEvent(7L, 1L, 3L, message(3L).createdAt(), 0);
        MockChatStore secondDevice = MockChatStore.fromSnapshot(snapshot(1L, 2L, 3L));
        require(store.applyConversationRead(read) && secondDevice.applyConversationRead(read),
                "read event did not reach both local views");
        require(store.conversationSummaries().getFirst().unreadCount() == 0
                        && secondDevice.conversationSummaries().getFirst().unreadCount() == 0,
                "read event did not clear unread badges");
        store.mergeLiveSnapshot(MockChatStore.fromSnapshot(snapshot(1L, 2L, 3L)));
        require(store.conversationSummaries().getFirst().unreadCount() == 0,
                "stale snapshot restored an unread badge");
        require(store.recordLiveMessage(message(4L))
                        && store.conversationSummaries().getFirst().unreadCount() == 1,
                "new message after read was not counted");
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
        paged.applyConversationRead(new ConversationReadEvent(7L, 1L, 1L, message(1L).createdAt(), 34));
        require(paged.conversationSummaries().getFirst().unreadCount() == 34,
                "server unread count was lost when history was paged");
        paged.addHistoryPage(7L, LongStream.rangeClosed(1, 5).mapToObj(LiveMessageRecoverySmokeTest::message)
                .toList(), false);
        require(paged.messages(7L).size() == 35 && !paged.hasOlderHistory(7L)
                && paged.oldestMessageId(7L) == 1L, "older page did not merge correctly");
        Map<String, Object> readSnapshot = new HashMap<>(snapshot(LongStream.rangeClosed(6, 35).toArray()));
        readSnapshot.put("unreadCounts", List.of(Map.of("conversation_id", 7L, "unread_count", 34L)));
        readSnapshot.put("members", List.of(Map.of("conversation_id", 7L, "user_id", 1L,
                "member_role", "MEMBER", "joined_at", "2026-11-30T00:00:00Z",
                "last_read_at", message(1L).createdAt().toString()),
                Map.of("conversation_id", 7L, "user_id", 2L,
                        "member_role", "MEMBER", "joined_at", "2026-11-30T00:00:00Z")));
        paged.mergeLiveSnapshot(MockChatStore.fromSnapshot(readSnapshot));
        require(paged.conversationSummaries().getFirst().unreadCount() == 34,
                "paged history was counted twice after snapshot merge");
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
