package com.javachat.user.mock;

import com.javachat.shared.dto.ChatDtos.MessageSendRequest;
import com.javachat.shared.dto.GroupDtos.GroupCreateRequest;
import com.javachat.shared.model.ChatMessageType;
import com.javachat.shared.model.MemberRole;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MockChatStoreSmokeTest {
    private MockChatStoreSmokeTest() { }

    public static void main(String[] args) {
        MockChatStore store = new MockChatStore();
        check(store.allUsers().size() == 8, "seed users");
        check(store.friendList().friends().stream().map(user -> user.id()).toList().equals(List.of(2L, 3L)),
                "seed friendships");
        check(store.strangers().stream().map(user -> user.id()).toList().equals(List.of(4L, 6L)),
                "stranger search excludes friends, blocked accounts, inactive users and admins");
        MockChatStore invitedStranger = new MockChatStore();
        invitedStranger.sendFriendRequest(6L);
        check(invitedStranger.strangers().stream().map(user -> user.id()).toList().equals(List.of(4L)),
                "sent requests disappear from stranger search");
        MockChatStore incomingRequest = MockChatStore.fromSnapshot(Map.of(
                "currentUserId", 1L,
                "users", List.of(
                        Map.of("id", 2L, "username", "inviter", "role", "USER", "status", "ACTIVE"),
                        Map.of("id", 3L, "username", "stranger", "role", "USER", "status", "ACTIVE")),
                "friendships", List.of(Map.of("id", 1L, "requester_id", 2L,
                        "addressee_id", 1L, "status", "PENDING")),
                "conversations", List.of(), "members", List.of(), "groups", List.of(),
                "messages", List.of(), "attachments", List.of()));
        check(incomingRequest.strangers().stream().map(user -> user.id()).toList().equals(List.of(3L)),
                "incoming requests are handled in the requests page");
        incomingRequest.sendFriendRequest(2L);
        check(incomingRequest.friendList().outgoingRequests().isEmpty(),
                "incoming requests cannot create a duplicate invitation");
        MockChatStore acceptedFromOtherSide = MockChatStore.fromSnapshot(Map.of(
                "currentUserId", 11L,
                "users", List.of(
                        Map.of("id", 9L, "username", "kha.loc", "role", "USER", "status", "ACTIVE"),
                        Map.of("id", 11L, "username", "viewer", "role", "USER", "status", "ACTIVE")),
                "friendships", List.of(Map.of("id", 2L, "requester_id", 9L,
                        "addressee_id", 11L, "status", "ACCEPTED")),
                "conversations", List.of(), "members", List.of(), "groups", List.of(),
                "messages", List.of(), "attachments", List.of()));
        check(acceptedFromOtherSide.friendIds().equals(java.util.Set.of(9L)),
                "an accepted request is a friendship for the recipient too");
        check(acceptedFromOtherSide.rememberDirect(42L, 9L).conversation().id() == 42L
                        && acceptedFromOtherSide.directConversationWith(9L).conversation().id() == 42L
                        && acceptedFromOtherSide.conversationSummaries().size() == 1,
                "server-created direct chat opens before the refreshed snapshot");
        MockChatStore live = MockChatStore.fromSnapshot(Map.of(
                "currentUserId", 1L, "onlineFriendIds", List.of(2L, 3L),
                "users", List.of(), "friendships", List.of(), "conversations", List.of(),
                "members", List.of(), "groups", List.of(), "messages", List.of(),
                "attachments", List.of()));
        check(live.friendList().onlineFriendIds().equals(List.of(2L, 3L)),
                "online friend IDs from server snapshot");
        check(store.conversationSummaries().stream().map(item -> item.conversation().id()).toList()
                .equals(List.of(4L, 1L, 2L)), "current user's conversations");
        check(store.directConversationWith(3L).conversation().id() == 2L, "direct conversation mapping");
        MockChatStore removedFriend = new MockChatStore();
        long existingConversationId = removedFriend.directConversationWith(2L).conversation().id();
        int existingMessageCount = removedFriend.messages(existingConversationId).size();
        removedFriend.removeFriend(2L);
        check(!removedFriend.friendIds().contains(2L), "removed friend leaves the friend list");
        check(removedFriend.strangers().stream().anyMatch(user -> user.id() == 2L),
                "removed friend becomes searchable again");
        check(removedFriend.directConversationWith(2L).conversation().id() == existingConversationId
                        && removedFriend.messages(existingConversationId).size() == existingMessageCount,
                "removing a friend keeps the direct conversation and messages");
        removedFriend.sendFriendRequest(2L);
        check(removedFriend.pendingFriendIds().contains(2L), "removed friend can be invited again");
        MockChatStore blockedFriend = new MockChatStore();
        long blockedConversationId = blockedFriend.directConversationWith(2L).conversation().id();
        int blockedMessageCount = blockedFriend.messages(blockedConversationId).size();
        blockedFriend.blockUser(2L);
        check(!blockedFriend.friendIds().contains(2L)
                        && blockedFriend.friendList().blockedUsers().stream().anyMatch(user -> user.id() == 2L),
                "blocking removes the friendship and lists the account as blocked");
        check(blockedFriend.isBlockedDirect(blockedConversationId)
                        && blockedFriend.messages(blockedConversationId).size() == blockedMessageCount,
                "blocking stops direct chat while retaining history");
        try {
            blockedFriend.send(new MessageSendRequest(blockedConversationId, UUID.randomUUID(), null,
                    ChatMessageType.TEXT, "Blocked message", List.of()));
            throw new AssertionError("blocked direct chat must reject new messages");
        } catch (IllegalArgumentException expected) {
            // The blocked direct conversation cannot send new messages.
        }
        blockedFriend.unblockUser(2L);
        check(!blockedFriend.isBlockedDirect(blockedConversationId)
                        && blockedFriend.friendList().blockedUsers().stream().noneMatch(user -> user.id() == 2L),
                "unblocking restores contact without restoring the friendship");
        blockedFriend.sendFriendRequest(2L);
        check(blockedFriend.pendingFriendIds().contains(2L), "unblocked account can be invited again");
        MockChatStore blockedStranger = new MockChatStore();
        blockedStranger.blockUser(6L);
        check(blockedStranger.people().stream().noneMatch(user -> user.id() == 6L)
                        && blockedStranger.strangers().stream().noneMatch(user -> user.id() == 6L)
                        && blockedStranger.friendList().blockedUsers().stream()
                        .anyMatch(user -> user.id() == 6L),
                "a non-friend can be blocked and found in the blocked list");
        blockedStranger.unblockUser(6L);
        check(blockedStranger.people().stream().anyMatch(user -> user.id() == 6L),
                "unblocking a non-friend makes them searchable again");
        check(store.myGroups().size() == 1 && store.myGroups().get(0).conversationId() == 4L,
                "group mapping");
        check(store.groupMembers(4L).size() == 5, "active group members");
        check(store.groupMembers(4L).get(0).role() == MemberRole.OWNER, "group owner");
        check(store.messages(4L).stream().map(message -> message.id()).toList()
                .equals(List.of(9L, 10L, 6L, 7L, 8L)), "chronological message order");
        check(store.messages(4L).stream().filter(message -> message.id() == 7L)
                .findFirst().orElseThrow().attachments().size() == 1, "seed attachment");

        var sent = store.send(new MessageSendRequest(1L, UUID.randomUUID(), null,
                ChatMessageType.TEXT, "Tin nhắn thử", List.of()));
        check(sent.id() == 13L && store.messages(1L).size() == 3, "in-memory message send");
        check(store.conversationSummaries().get(0).conversation().id() == 1L,
                "conversation reordered after send");
        var newGroup = store.createGroup(new GroupCreateRequest("Nhóm mới", "Mô tả", null, List.of(2L)));
        check(newGroup.conversation().id() == 6L && store.groupMembers(6L).size() == 2,
                "in-memory group creation");
        var searchStore = MockChatStore.fromSnapshot(Map.of(
                "currentUserId", 1L,
                "users", List.of(
                        Map.of("id", 2L, "username", "blocked", "role", "USER", "status", "ACTIVE"),
                        Map.of("id", 3L, "username", "available", "role", "USER", "status", "ACTIVE")),
                "friendships", List.of(Map.of("id", 1L, "requester_id", 2L,
                        "addressee_id", 1L, "status", "BLOCKED")),
                "conversations", List.of(), "members", List.of(), "groups", List.of(),
                "messages", List.of(), "attachments", List.of()));
        check(searchStore.people().stream().map(user -> user.id()).toList().equals(List.of(3L)),
                "active user who blocked the viewer is hidden");
        long directId = searchStore.openDirect(3L).conversation().id();
        check(searchStore.openDirect(3L).conversation().id() == directId,
                "opening a direct chat twice reuses the conversation");
        var received = store.messages(4L).stream()
                .filter(message -> message.senderId() != null && message.senderId() != store.currentUserId()
                        && message.messageType() != ChatMessageType.SYSTEM)
                .findFirst().orElseThrow();
        store.reportSpam(received.id(), "Spam");
        store.reportSpam(received.id(), "Repeat report");
        try {
            store.reportSpam(sent.id(), "Own message");
            throw new AssertionError("reporting your own message must fail");
        } catch (IllegalArgumentException expected) {
            // Own messages cannot be reported.
        }
        MockChatStore cleared = new MockChatStore();
        List<com.javachat.shared.model.ChatMessage> oldHistory = cleared.messages(1L);
        int otherHistoryCount = cleared.messages(4L).size();
        cleared.clearHistory(1L);
        check(cleared.messages(1L).isEmpty() && !cleared.hasOlderHistory(1L),
                "cleared conversation has no visible history");
        cleared.addHistoryPage(1L, oldHistory, false);
        check(cleared.messages(1L).isEmpty(), "old history cannot return through paging");
        check(cleared.messages(4L).size() == otherHistoryCount,
                "clearing one conversation keeps other conversations");
        cleared.send(new MessageSendRequest(1L, UUID.randomUUID(), null,
                ChatMessageType.TEXT, "New message", List.of()));
        check(cleared.messages(1L).size() == 1, "new messages remain visible after clearing");
        MockChatStore actions = new MockChatStore();
        long hiddenId = actions.messages(1L).getFirst().id();
        var hiddenMessage = actions.messages(1L).getFirst();
        int remaining = actions.messages(1L).size() - 1;
        actions.hideMessagesLocal(List.of(hiddenId));
        actions.addHistoryPage(1L, List.of(hiddenMessage), false);
        check(actions.messages(1L).size() == remaining, "hidden message does not return through paging");
        long recalledId = actions.messages(1L).getFirst().id();
        var originalMessage = actions.messages(1L).getFirst();
        actions.recallMessagesLocal(List.of(recalledId));
        actions.addHistoryPage(1L, List.of(originalMessage), false);
        check(actions.messages(1L).getFirst().status() == com.javachat.shared.model.ChatMessageStatus.DELETED
                        && actions.messages(1L).getFirst().content().isEmpty(),
                "recalled message content cannot return through stale paging");
        MockChatStore missedEvent = new MockChatStore();
        long missedId = missedEvent.messages(1L).getFirst().id();
        missedEvent.mergeLiveSnapshot(MockChatStore.fromSnapshot(Map.of(
                "currentUserId", 1L, "users", List.of(), "friendships", List.of(),
                "conversations", List.of(), "members", List.of(), "groups", List.of(),
                "messages", List.of(), "attachments", List.of(),
                "recalledMessageIds", List.of(Map.of("id", missedId)))));
        check(missedEvent.messages(1L).getFirst().status()
                        == com.javachat.shared.model.ChatMessageStatus.DELETED
                        && missedEvent.messages(1L).getFirst().content().isEmpty(),
                "snapshot removes content when a recall event was missed");
        System.out.println("MockChatStoreSmokeTest passed");
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
