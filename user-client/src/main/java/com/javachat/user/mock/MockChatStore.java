package com.javachat.user.mock;

import com.javachat.shared.dto.AuthDtos;
import com.javachat.shared.dto.ChatDtos.ConversationSummary;
import com.javachat.shared.dto.ChatDtos.ConversationReadEvent;
import com.javachat.shared.dto.ChatDtos.MessageSendRequest;
import com.javachat.shared.dto.FriendDtos.FriendListResponse;
import com.javachat.shared.dto.GroupDtos.GroupCreateRequest;
import com.javachat.shared.dto.GroupDtos.GroupUpdateRequest;
import com.javachat.shared.json.Json;
import com.javachat.shared.model.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * In-memory snapshot of database/seed.sql for UI previews.
 * IDs, relationships, timestamps, and message content follow the seed data.
 * Changes made in the preview live only until the application closes.
 */
public final class MockChatStore {
    private long currentUserId = 1L;
    private static final ZoneId SEED_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final Map<Long, User> users = new LinkedHashMap<>();
    private final Map<Long, Conversation> conversations = new LinkedHashMap<>();
    private final Map<Long, GroupDetails> groups = new LinkedHashMap<>();
    private final Map<Long, List<ChatMessage>> messages = new HashMap<>();
    private final Map<Long, Long> messageTotals = new HashMap<>();
    private final Map<Long, Long> unreadCounts = new HashMap<>();
    private final Map<Long, Boolean> olderHistory = new HashMap<>();
    private final Map<Long, Long> clearedThrough = new HashMap<>();
    private final Set<Long> hiddenMessageIds = new java.util.HashSet<>();
    private final Map<Long, Long> hiddenMessageConversations = new HashMap<>();
    private final Set<Long> recalledMessageIds = new java.util.HashSet<>();
    private final List<ConversationMember> members = new ArrayList<>();
    private final List<Friendship> friendships = new ArrayList<>();
    private List<Long> onlineFriendIds = List.of(2L);
    private long nextConversationId = 6;
    private long nextMessageId = 13;
    private long nextFriendshipId = 7;

    public MockChatStore() {
        seedUsers();
        seedFriendships();
        seedConversations();
        seedMembers();
        seedGroups();
        seedMessages();
    }

    /** Builds the same view model from rows returned by the server API. */
    public static MockChatStore fromSnapshot(Map<String, Object> snapshot) {
        MockChatStore store = new MockChatStore(false);
        store.currentUserId = number(snapshot, "currentUserId");
        store.onlineFriendIds = List.of();
        if (snapshot.get("onlineFriendIds") != null) {
            store.onlineFriendIds = Json.array(snapshot.get("onlineFriendIds")).stream()
                    .map(value -> ((Number) value).longValue()).toList();
        }
        for (Object value : Json.array(snapshot.get("users"))) {
            Map<String, Object> row = Json.object(value);
            long id = number(row, "id");
            store.users.put(id, new User(id, text(row, "username"), text(row, "email"),
                    text(row, "display_name"), text(row, "avatar_url"), text(row, "address"),
                    date(row, "date_of_birth"), enumValue(Gender.class, row, "gender"),
                    enumValue(UserRole.class, row, "role"), enumValue(UserStatus.class, row, "status"),
                    instant(row, "created_at"), instant(row, "updated_at")));
        }
        for (Object value : Json.array(snapshot.get("friendships"))) {
            Map<String, Object> row = Json.object(value);
            long id = number(row, "id");
            store.friendships.add(new Friendship(id, number(row, "requester_id"),
                    number(row, "addressee_id"), enumValue(FriendshipStatus.class, row, "status"),
                    instant(row, "created_at"), instant(row, "responded_at")));
            store.nextFriendshipId = Math.max(store.nextFriendshipId, id + 1);
        }
        for (Object value : Json.array(snapshot.get("conversations"))) {
            Map<String, Object> row = Json.object(value);
            long id = number(row, "id");
            store.conversations.put(id, new Conversation(id, enumValue(ConversationType.class, row, "type"),
                    optionalNumber(row, "created_by"), instant(row, "created_at"),
                    instant(row, "updated_at")));
            store.nextConversationId = Math.max(store.nextConversationId, id + 1);
        }
        for (Object value : Json.array(snapshot.get("members"))) {
            Map<String, Object> row = Json.object(value);
            long conversationId = number(row, "conversation_id");
            long userId = number(row, "user_id");
            if (userId == store.currentUserId && row.get("cleared_through_message_id") instanceof Number cutoff)
                store.clearedThrough.put(conversationId, cutoff.longValue());
            store.members.add(new ConversationMember(conversationId,
                    userId, enumValue(MemberRole.class, row, "member_role"),
                    instant(row, "joined_at"), instant(row, "left_at"), instant(row, "last_read_at"), text(row, "nickname")));
        }
        for (Object value : Json.array(snapshot.getOrDefault("hiddenMessageIds", List.of()))) {
            Map<String, Object> row = Json.object(value);
            long messageId = number(row, "message_id");
            store.hiddenMessageIds.add(messageId);
            if (row.get("conversation_id") instanceof Number conversationId)
                store.hiddenMessageConversations.put(messageId, conversationId.longValue());
        }
        for (Object value : Json.array(snapshot.getOrDefault("recalledMessageIds", List.of()))) {
            store.recalledMessageIds.add(number(Json.object(value), "id"));
        }
        for (Object value : Json.array(snapshot.get("groups"))) {
            Map<String, Object> row = Json.object(value);
            long id = number(row, "conversation_id");
            store.groups.put(id, new GroupDetails(id, number(row, "owner_id"), text(row, "name"),
                    text(row, "avatar_url"), text(row, "description"), instant(row, "created_at")));
        }
        for (Object value : Json.array(snapshot.getOrDefault("messageCounts", List.of()))) {
            Map<String, Object> row = Json.object(value);
            store.messageTotals.put(number(row, "conversation_id"), number(row, "message_count"));
        }
        for (Object value : Json.array(snapshot.getOrDefault("unreadCounts", List.of()))) {
            Map<String, Object> row = Json.object(value);
            store.unreadCounts.put(number(row, "conversation_id"), number(row, "unread_count"));
        }
        for (ChatMessage message : parseMessageRows(snapshot)) {
            store.messages.computeIfAbsent(message.conversationId(), ignored -> new ArrayList<>()).add(message);
            store.nextMessageId = Math.max(store.nextMessageId, message.id() + 1);
        }
        return store;
    }

    /** Parse message rows shared by snapshots and paged history responses. */
    public static List<ChatMessage> parseMessageRows(Map<String, Object> payload) {
        Map<Long, List<MessageAttachment>> attachments = new HashMap<>();
        for (Object value : Json.array(payload.get("attachments"))) {
            Map<String, Object> row = Json.object(value);
            long messageId = number(row, "message_id");
            attachments.computeIfAbsent(messageId, ignored -> new ArrayList<>())
                    .add(new MessageAttachment(number(row, "id"), messageId,
                            text(row, "file_name"), text(row, "file_url"),
                            text(row, "mime_type"), number(row, "file_size")));
        }
        List<ChatMessage> parsed = new ArrayList<>();
        for (Object value : Json.array(payload.get("messages"))) {
            Map<String, Object> row = Json.object(value);
            long id = number(row, "id");
            long conversationId = number(row, "conversation_id");
            parsed.add(new ChatMessage(id, conversationId, optionalNumber(row, "sender_id"),
                    optionalNumber(row, "reply_to_id"), text(row, "content"),
                    enumValue(ChatMessageType.class, row, "message_type"),
                    enumValue(ChatMessageStatus.class, row, "status"),
                    instant(row, "created_at"), instant(row, "edited_at"),
                    attachments.getOrDefault(id, List.of())));
        }
        parsed.sort(Comparator.comparing(ChatMessage::createdAt).thenComparingLong(ChatMessage::id));
        return parsed;
    }

    private MockChatStore(boolean seed) {
        if (seed) {
            seedUsers();
            seedFriendships();
            seedConversations();
            seedMembers();
            seedGroups();
            seedMessages();
        }
    }

    private static long number(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }

    private static Long optionalNumber(Map<String, Object> row, String key) {
        return row.get(key) == null ? null : number(row, key);
    }

    private static String text(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value == null ? null : value.toString();
    }

    private static Instant instant(Map<String, Object> row, String key) {
        String value = text(row, key);
        return value == null ? null : Instant.parse(value);
    }

    private static LocalDate date(Map<String, Object> row, String key) {
        String value = text(row, key);
        return value == null ? null : LocalDate.parse(value);
    }

    private static <T extends Enum<T>> T enumValue(Class<T> type, Map<String, Object> row, String key) {
        String value = text(row, key);
        return value == null ? null : Enum.valueOf(type, value);
    }

    public List<User> people() {
        var blocked = friendships.stream().filter(this::isMine)
                .filter(friendship -> friendship.status() == FriendshipStatus.BLOCKED)
                .map(this::otherUserId).collect(java.util.stream.Collectors.toSet());
        return users.values().stream()
                .filter(user -> user.id() != currentUserId && user.role() == UserRole.USER
                        && user.status() == UserStatus.ACTIVE && !blocked.contains(user.id()))
                .toList();
    }

    public List<User> strangers() {
        Set<Long> connected = friendships.stream().filter(this::isMine)
                .filter(friendship -> friendship.status() == FriendshipStatus.ACCEPTED
                        || friendship.status() == FriendshipStatus.PENDING)
                .map(this::otherUserId).collect(Collectors.toSet());
        return people().stream().filter(user -> !connected.contains(user.id())).toList();
    }

    public boolean isBlockedDirect(long conversationId) {
        Conversation conversation = conversations.get(conversationId);
        if (conversation == null || conversation.type() != ConversationType.DIRECT) return false;
        return members.stream().filter(member -> member.conversationId() == conversationId
                        && member.userId() != currentUserId && member.leftAt() == null)
                .anyMatch(member -> friendships.stream().anyMatch(friendship ->
                        friendship.status() == FriendshipStatus.BLOCKED && isMine(friendship)
                                && otherUserId(friendship) == member.userId()));
    }

    public ConversationSummary openDirect(long userId) {
        if (people().stream().noneMatch(user -> user.id() == userId))
            throw new IllegalArgumentException("User unavailable");
        createDirectConversation(userId);
        return directConversationWith(userId);
    }

    /** Make a server-created direct conversation usable before the next snapshot arrives. */
    public ConversationSummary rememberDirect(long conversationId, long otherUserId) {
        if (conversationId <= 0 || !users.containsKey(otherUserId))
            throw new IllegalArgumentException("Invalid direct conversation");
        Conversation conversation = conversations.get(conversationId);
        if (conversation == null) {
            Instant now = Instant.now();
            conversation = new Conversation(conversationId, ConversationType.DIRECT, currentUserId, now, now);
            conversations.put(conversationId, conversation);
        }
        if (conversation.type() != ConversationType.DIRECT)
            throw new IllegalArgumentException("Conversation is not direct");
        Instant joinedAt = conversation.createdAt();
        if (activeMember(conversationId, currentUserId) == null)
            members.add(new ConversationMember(conversationId, currentUserId, MemberRole.MEMBER,
                    joinedAt, null, joinedAt));
        if (activeMember(conversationId, otherUserId) == null)
            members.add(new ConversationMember(conversationId, otherUserId, MemberRole.MEMBER,
                    joinedAt, null, null));
        nextConversationId = Math.max(nextConversationId, conversationId + 1);
        return summary(conversation);
    }

    private final Map<Long, String> spamReports = new HashMap<>();

    public void reportSpam(long messageId, String details) {
        boolean eligible = messages.values().stream().flatMap(List::stream)
                .anyMatch(message -> message.id() == messageId && message.senderId() != null
                        && message.senderId() != currentUserId
                        && message.messageType() != ChatMessageType.SYSTEM
                        && message.status() != ChatMessageStatus.DELETED
                        && activeMember(message.conversationId(), currentUserId) != null);
        if (!eligible || details.length() > 1000) throw new IllegalArgumentException("Invalid report");
        spamReports.putIfAbsent(messageId, details);
    }

    public List<User> allUsers() {
        return List.copyOf(users.values());
    }

    public User currentUser() {
        return users.get(currentUserId);
    }

    public long currentUserId() {
        return currentUserId;
    }

    public List<ConversationMember> conversationMembers(long conversationId) {
        return members.stream().filter(member -> member.conversationId() == conversationId
                && member.leftAt() == null).toList();
    }

    public Long latestVisibleMessageId(long conversationId) {
        return messages.getOrDefault(conversationId, List.of()).stream()
                .max(Comparator.comparing(ChatMessage::createdAt).thenComparingLong(ChatMessage::id))
                .map(ChatMessage::id).orElse(null);
    }

    /** Apply a server read watermark to every device's local view. */
    public boolean applyConversationRead(ConversationReadEvent event) {
        if (event == null || event.lastReadAt() == null) return false;
        ConversationMember previous = activeMember(event.conversationId(), event.userId());
        if (previous == null || previous.lastReadAt() != null
                && event.lastReadAt().isBefore(previous.lastReadAt())) return false;
        boolean advanced = previous.lastReadAt() == null
                || event.lastReadAt().isAfter(previous.lastReadAt());
        if (advanced) {
            members.remove(previous);
            members.add(new ConversationMember(previous.conversationId(), previous.userId(), previous.role(),
                    previous.joinedAt(), previous.leftAt(), event.lastReadAt(), previous.nickname()));
        }
        if (event.userId() == currentUserId) {
            long unread = messages.getOrDefault(event.conversationId(), List.of()).stream()
                    .filter(message -> message.senderId() != null && message.senderId() != currentUserId
                            && message.createdAt().isAfter(event.lastReadAt())).count();
            long next = Math.max(unread, event.unreadCount());
            Long previousCount = unreadCounts.put(event.conversationId(), next);
            return advanced || previousCount == null || previousCount != next;
        }
        return advanced;
    }

    /** Apply a profile update to the signed-in user and return the updated record. */
    public User updateProfile(AuthDtos.ProfileUpdateRequest request) {
        User old = currentUser();
        if (old == null) throw new IllegalStateException("Không tìm thấy tài khoản hiện tại.");
        User updated = new User(old.id(), old.username(), old.email(), request.displayName(),
                request.avatarUrl(), request.address(), request.dateOfBirth(), request.gender(),
                old.role(), old.status(), old.createdAt(), Instant.now());
        users.put(old.id(), updated);
        return updated;
    }

    public FriendListResponse friendList() {
        List<User> friends = friendships.stream()
                .filter(item -> item.status() == FriendshipStatus.ACCEPTED && isMine(item))
                .map(item -> users.get(otherUserId(item))).toList();
        List<User> blockedUsers = friendships.stream()
                .filter(item -> item.status() == FriendshipStatus.BLOCKED
                        && item.requesterId() == currentUserId)
                .map(item -> users.get(item.addresseeId()))
                .filter(java.util.Objects::nonNull).toList();
        List<Friendship> incoming = friendships.stream()
                .filter(item -> item.status() == FriendshipStatus.PENDING
                        && item.addresseeId() == currentUserId).toList();
        List<Friendship> outgoing = friendships.stream()
                .filter(item -> item.status() == FriendshipStatus.PENDING
                        && item.requesterId() == currentUserId).toList();
        return new FriendListResponse(friends, incoming, outgoing, onlineFriendIds, blockedUsers);
    }

    public List<User> requestUsers() {
        return friendships.stream()
                .filter(item -> item.status() == FriendshipStatus.PENDING && isMine(item))
                .map(item -> users.get(otherUserId(item))).toList();
    }

    public Set<Long> friendIds() {
        return friendList().friends().stream().map(User::id).collect(Collectors.toSet());
    }

    public Set<Long> pendingFriendIds() {
        return friendList().outgoingRequests().stream()
                .map(Friendship::addresseeId).collect(Collectors.toSet());
    }

    public void sendFriendRequest(long addresseeId) {
        if (strangers().stream().noneMatch(user -> user.id() == addresseeId)) return;
        friendships.add(new Friendship(nextFriendshipId++, currentUserId, addresseeId,
                FriendshipStatus.PENDING, Instant.now(), null));
    }

    public void removeFriend(long otherUserId) {
        boolean removed = friendships.removeIf(item -> item.status() == FriendshipStatus.ACCEPTED
                && isMine(item) && otherUserId(item) == otherUserId);
        if (!removed) throw new IllegalArgumentException("Friend unavailable");
        onlineFriendIds = onlineFriendIds.stream().filter(id -> id != otherUserId).toList();
    }

    public void blockUser(long otherUserId) {
        User target = users.get(otherUserId);
        if (otherUserId == currentUserId || target == null || target.role() != UserRole.USER
                || target.status() != UserStatus.ACTIVE)
            throw new IllegalArgumentException("User unavailable");
        for (int index = 0; index < friendships.size(); index++) {
            Friendship item = friendships.get(index);
            if (isMine(item) && otherUserId(item) == otherUserId) {
                if (item.status() == FriendshipStatus.BLOCKED) {
                    if (item.requesterId() == currentUserId) return;
                    throw new IllegalArgumentException("User unavailable");
                }
                friendships.set(index, new Friendship(item.id(), currentUserId, otherUserId,
                        FriendshipStatus.BLOCKED, item.createdAt(), Instant.now()));
                onlineFriendIds = onlineFriendIds.stream().filter(id -> id != otherUserId).toList();
                return;
            }
        }
        friendships.add(new Friendship(nextFriendshipId++, currentUserId, otherUserId,
                FriendshipStatus.BLOCKED, Instant.now(), Instant.now()));
    }

    public void unblockUser(long otherUserId) {
        if (!friendships.removeIf(item -> item.status() == FriendshipStatus.BLOCKED
                && item.requesterId() == currentUserId && item.addresseeId() == otherUserId))
            throw new IllegalArgumentException("Blocked user unavailable");
    }

    public void respondToFriendRequest(long friendshipId, boolean accept) {
        for (int i = 0; i < friendships.size(); i++) {
            Friendship item = friendships.get(i);
            if (item.id() == friendshipId && item.addresseeId() == currentUserId
                    && item.status() == FriendshipStatus.PENDING) {
                friendships.remove(i);
                if (accept) {
                    friendships.add(new Friendship(item.id(), item.requesterId(), item.addresseeId(),
                            FriendshipStatus.ACCEPTED, item.createdAt(), Instant.now()));
                    createDirectConversation(item.requesterId());
                }
                return;
            }
        }
    }

    public List<ConversationSummary> conversationSummaries() {
        return conversations.values().stream()
                .filter(conversation -> activeMember(conversation.id(), currentUserId) != null
                        || isArchivedGroup(conversation.id()))
                .map(this::summary)
                .sorted(Comparator.comparing((ConversationSummary item) ->
                        item.conversation().updatedAt()).reversed())
                .toList();
    }

    public boolean isArchivedGroup(long conversationId) {
        Conversation conversation = conversations.get(conversationId);
        return conversation != null && conversation.type() == ConversationType.GROUP
                && members.stream().anyMatch(member -> member.conversationId() == conversationId
                        && member.userId() == currentUserId && member.leftAt() != null);
    }

    public ConversationSummary directConversationWith(long userId) {
        return conversations.values().stream()
                .filter(item -> item.type() == ConversationType.DIRECT
                        && activeMember(item.id(), currentUserId) != null
                        && activeMember(item.id(), userId) != null)
                .findFirst().map(this::summary).orElse(null);
    }

    public List<ChatMessage> messages(long conversationId) {
        return List.copyOf(messages.getOrDefault(conversationId, List.of()));
    }

    public void clearHistory(long conversationId) {
        if (activeMember(conversationId, currentUserId) == null)
            throw new IllegalArgumentException("Conversation unavailable");
        long cutoff = messages.getOrDefault(conversationId, List.of()).stream()
                .mapToLong(ChatMessage::id).max().orElse(clearedThrough.getOrDefault(conversationId, 0L));
        clearedThrough.merge(conversationId, cutoff, Math::max);
        messages.remove(conversationId);
        messageTotals.remove(conversationId);
        unreadCounts.remove(conversationId);
        olderHistory.put(conversationId, false);
    }

    public void hideMessagesLocal(List<Long> ids) {
        hiddenMessageIds.addAll(ids);
        messages.values().forEach(items -> items.removeIf(message -> hiddenMessageIds.contains(message.id())));
    }

    public void recallMessagesLocal(List<Long> ids) {
        recalledMessageIds.addAll(ids);
        for (List<ChatMessage> items : messages.values()) {
            for (int index = 0; index < items.size(); index++) {
                ChatMessage old = items.get(index);
                if (ids.contains(old.id()) && old.status() != ChatMessageStatus.DELETED)
                    items.set(index, new ChatMessage(old.id(), old.conversationId(), old.senderId(),
                            old.replyToId(), "", old.messageType(), ChatMessageStatus.DELETED,
                            old.createdAt(), Instant.now(), List.of()));
            }
        }
    }

    public Long oldestMessageId(long conversationId) {
        List<ChatMessage> loaded = messages.getOrDefault(conversationId, List.of());
        return loaded.isEmpty() ? null : loaded.getFirst().id();
    }

    public boolean hasOlderHistory(long conversationId) {
        Boolean fromPage = olderHistory.get(conversationId);
        if (fromPage != null) return fromPage;
        long loaded = messages.getOrDefault(conversationId, List.of()).size();
        return messageTotals.getOrDefault(conversationId, loaded) > loaded;
    }

    public boolean searchable(ChatMessage message) {
        return message.status() != ChatMessageStatus.DELETED && message.messageType() != ChatMessageType.SYSTEM
                && message.content() != null && !hiddenMessageIds.contains(message.id())
                && !recalledMessageIds.contains(message.id())
                && message.id() > clearedThrough.getOrDefault(message.conversationId(), 0L);
    }

    public void addHistoryPage(long conversationId, List<ChatMessage> page, boolean hasMore) {
        List<ChatMessage> loaded = messages.computeIfAbsent(conversationId, ignored -> new ArrayList<>());
        Set<Long> known = new java.util.HashSet<>();
        for (ChatMessage message : loaded) known.add(message.id());
        for (ChatMessage message : page) {
            if (message.conversationId() != conversationId)
                throw new IllegalArgumentException("History page belongs to another conversation");
            if (!known.add(message.id())) continue;
            ChatMessage visible = visibleMessage(message);
            if (visible != null) {
                loaded.add(visible);
                nextMessageId = Math.max(nextMessageId, visible.id() + 1);
            }
        }
        loaded.sort(MESSAGE_ORDER);
        olderHistory.put(conversationId, hasMore);
    }

    /** Merge a fresh server snapshot without discarding events received while it was loading. */
    public void mergeLiveSnapshot(MockChatStore latest) {
        if (currentUserId != latest.currentUserId)
            throw new IllegalArgumentException("Snapshot belongs to another user");
        List<ConversationMember> previousMembers = List.copyOf(members);
        Map<Long, Long> previousUnread = new HashMap<>(unreadCounts);
        users.putAll(latest.users);
        friendships.clear();
        friendships.addAll(latest.friendships);
        onlineFriendIds = latest.onlineFriendIds;
        for (Conversation conversation : latest.conversations.values()) {
            conversations.merge(conversation.id(), conversation, (old, fresh) ->
                    old.updatedAt().isAfter(fresh.updatedAt()) ? old : fresh);
        }
        members.clear();
        for (ConversationMember fresh : latest.members) {
            ConversationMember previous = previousMembers.stream().filter(member ->
                    member.conversationId() == fresh.conversationId()
                            && member.userId() == fresh.userId()).findFirst().orElse(null);
            members.add(previous != null && previous.lastReadAt() != null
                    && (fresh.lastReadAt() == null || previous.lastReadAt().isAfter(fresh.lastReadAt()))
                    ? new ConversationMember(fresh.conversationId(), fresh.userId(), fresh.role(),
                            fresh.joinedAt(), fresh.leftAt(), previous.lastReadAt(), fresh.nickname()) : fresh);
        }
        groups.putAll(latest.groups);
        Set<Long> newlyHidden = new java.util.HashSet<>(latest.hiddenMessageIds);
        newlyHidden.removeAll(hiddenMessageIds);
        Set<Long> hiddenConversations = new java.util.HashSet<>();
        newlyHidden.forEach(id -> {
            Long conversationId = latest.hiddenMessageConversations.get(id);
            if (conversationId != null) hiddenConversations.add(conversationId);
        });
        messages.forEach((id, items) -> {
            if (items.stream().anyMatch(message -> newlyHidden.contains(message.id())))
                hiddenConversations.add(id);
        });
        hiddenMessageIds.addAll(latest.hiddenMessageIds);
        hiddenMessageConversations.putAll(latest.hiddenMessageConversations);
        messages.values().forEach(items -> items.removeIf(message -> hiddenMessageIds.contains(message.id())));
        recallMessagesLocal(List.copyOf(latest.recalledMessageIds));
        Set<Long> newlyCleared = new java.util.HashSet<>();
        latest.clearedThrough.forEach((id, cutoff) -> {
            if (cutoff > clearedThrough.getOrDefault(id, 0L)) {
                newlyCleared.add(id);
                messages.computeIfAbsent(id, ignored -> new ArrayList<>())
                        .removeIf(message -> message.id() <= cutoff);
                olderHistory.remove(id);
                messageTotals.put(id, latest.messageTotals.getOrDefault(id, 0L));
                unreadCounts.put(id, latest.unreadCounts.getOrDefault(id, 0L));
            }
            clearedThrough.merge(id, cutoff, Math::max);
        });
        latest.messages.values().forEach(items -> items.forEach(this::upsertMessage));
        latest.messageTotals.forEach((id, count) -> {
            if (!newlyCleared.contains(id) && !hiddenConversations.contains(id))
                messageTotals.merge(id, count, Math::max);
        });
        latest.unreadCounts.forEach((id, count) -> {
            if (!newlyCleared.contains(id) && !hiddenConversations.contains(id))
                unreadCounts.merge(id, count, Math::max);
        });
        hiddenConversations.forEach(id -> {
            messageTotals.put(id, latest.messageTotals.getOrDefault(id, 0L));
            unreadCounts.put(id, latest.unreadCounts.getOrDefault(id, 0L));
        });
        for (ConversationMember fresh : latest.members) {
            if (fresh.userId() != currentUserId) continue;
            ConversationMember previous = previousMembers.stream().filter(member ->
                    member.conversationId() == fresh.conversationId()
                            && member.userId() == currentUserId).findFirst().orElse(null);
            if (previous != null && previous.lastReadAt() != null
                    && (fresh.lastReadAt() == null || previous.lastReadAt().isAfter(fresh.lastReadAt()))) {
                unreadCounts.put(fresh.conversationId(), previousUnread.getOrDefault(fresh.conversationId(), 0L));
            } else if (fresh.lastReadAt() != null) {
                ChatMessage newestSnapshot = latest.messages.getOrDefault(fresh.conversationId(), List.of())
                        .stream().max(Comparator.comparing(ChatMessage::createdAt)
                                .thenComparingLong(ChatMessage::id)).orElse(null);
                long newerLive = messages.getOrDefault(fresh.conversationId(), List.of()).stream()
                        .filter(message -> (newestSnapshot == null
                                || message.createdAt().isAfter(newestSnapshot.createdAt())
                                || message.createdAt().equals(newestSnapshot.createdAt())
                                        && message.id() > newestSnapshot.id())
                                && message.senderId() != null && message.senderId() != currentUserId
                                && message.createdAt().isAfter(fresh.lastReadAt())).count();
                unreadCounts.put(fresh.conversationId(),
                        latest.unreadCounts.getOrDefault(fresh.conversationId(), 0L) + newerLive);
            }
        }
        nextConversationId = Math.max(nextConversationId, latest.nextConversationId);
        nextMessageId = Math.max(nextMessageId, latest.nextMessageId);
        nextFriendshipId = Math.max(nextFriendshipId, latest.nextFriendshipId);
    }

    /** Returns false when the event refers to a conversation not yet in the snapshot. */
    public boolean recordLiveMessage(ChatMessage message) {
        if (message == null || activeMember(message.conversationId(), currentUserId) == null
                || hiddenMessageIds.contains(message.id())
                || message.id() <= clearedThrough.getOrDefault(message.conversationId(), 0L))
            return false;
        boolean newlySeen = messages.getOrDefault(message.conversationId(), List.of()).stream()
                .noneMatch(existing -> existing.id() == message.id());
        upsertMessage(message);
        if (newlySeen) {
            if (messageTotals.containsKey(message.conversationId()))
                messageTotals.merge(message.conversationId(), 1L, Long::sum);
            ConversationMember mine = activeMember(message.conversationId(), currentUserId);
            if (message.senderId() != null && message.senderId() != currentUserId
                    && unreadCounts.containsKey(message.conversationId())
                    && (mine.lastReadAt() == null || message.createdAt().isAfter(mine.lastReadAt())))
                unreadCounts.merge(message.conversationId(), 1L, Long::sum);
        }
        Conversation conversation = conversations.get(message.conversationId());
        if (conversation != null && message.createdAt() != null
                && conversation.updatedAt().isBefore(message.createdAt())) {
            conversations.put(conversation.id(), new Conversation(conversation.id(), conversation.type(),
                    conversation.createdBy(), conversation.createdAt(), message.createdAt()));
        }
        return true;
    }

    private static final Comparator<ChatMessage> MESSAGE_ORDER = Comparator.comparing(ChatMessage::createdAt,
            Comparator.nullsLast(Comparator.naturalOrder())).thenComparingLong(ChatMessage::id);

    private ChatMessage visibleMessage(ChatMessage message) {
        if (hiddenMessageIds.contains(message.id())
                || message.id() <= clearedThrough.getOrDefault(message.conversationId(), 0L)) return null;
        ChatMessage visible = message;
        if (recalledMessageIds.contains(message.id()) && message.status() != ChatMessageStatus.DELETED)
            visible = new ChatMessage(message.id(), message.conversationId(), message.senderId(),
                    message.replyToId(), "", message.messageType(), ChatMessageStatus.DELETED,
                    message.createdAt(), Instant.now(), List.of());
        return visible;
    }

    private void upsertMessage(ChatMessage message) {
        ChatMessage visible = visibleMessage(message);
        if (visible == null) return;
        List<ChatMessage> items = messages.computeIfAbsent(message.conversationId(), ignored -> new ArrayList<>());
        items.removeIf(existing -> existing.id() == message.id());
        items.add(visible);
        items.sort(MESSAGE_ORDER);
        nextMessageId = Math.max(nextMessageId, message.id() + 1);
    }

    public ChatMessage receiveMessage(Map<String, Object> row) {
        long conversationId = number(row, "conversation_id");
        Conversation conversation = conversations.get(conversationId);
        if (conversation == null) return null;
        ChatMessage message = new ChatMessage(number(row, "id"), conversationId,
                optionalNumber(row, "sender_id"), optionalNumber(row, "reply_to_id"), text(row, "content"),
                ChatMessageType.TEXT, ChatMessageStatus.SENT, instant(row, "created_at"), null, List.of());
        if (messages.getOrDefault(conversationId, List.of()).stream()
                .anyMatch(existing -> existing.id() == message.id())) return null;
        recordLiveMessage(message);
        return message;
    }

    public ChatMessage send(MessageSendRequest request) {
        if (activeMember(request.conversationId(), currentUserId) == null) {
            throw new IllegalArgumentException("Not a member of conversation " + request.conversationId());
        }
        if (isBlockedDirect(request.conversationId()))
            throw new IllegalArgumentException("Conversation blocked");
        Instant sentAt = Instant.now();
        ChatMessage message = new ChatMessage(nextMessageId++, request.conversationId(), currentUserId,
                request.replyToId(), request.content(), request.messageType(), ChatMessageStatus.SENT,
                sentAt, null, List.of());
        messages.computeIfAbsent(request.conversationId(), ignored -> new ArrayList<>()).add(message);
        Conversation old = conversations.get(request.conversationId());
        conversations.put(old.id(), new Conversation(old.id(), old.type(), old.createdBy(),
                old.createdAt(), sentAt));
        return message;
    }

    public List<GroupDetails> myGroups() {
        return groups.values().stream()
                .filter(group -> activeMember(group.conversationId(), currentUserId) != null)
                .toList();
    }

    public List<ConversationMember> groupMembers(long conversationId) {
        return members.stream().filter(item -> item.conversationId() == conversationId
                && item.leftAt() == null).toList();
    }

    public void updateGroup(GroupUpdateRequest request) {
        GroupDetails old = groups.get(request.conversationId());
        if (old == null || old.ownerId() != currentUserId) return;
        groups.put(old.conversationId(), new GroupDetails(old.conversationId(), old.ownerId(),
                request.name(), request.avatarUrl(), request.description(), old.createdAt()));
    }

    public ConversationSummary createGroup(GroupCreateRequest request) {
        long id = nextConversationId++;
        Instant now = Instant.now();
        Conversation conversation = new Conversation(id, ConversationType.GROUP, currentUserId, now, now);
        conversations.put(id, conversation);
        groups.put(id, new GroupDetails(id, currentUserId, request.name(), request.avatarUrl(),
                request.description(), now));
        members.add(new ConversationMember(id, currentUserId, MemberRole.OWNER, now, null, now));
        for (long userId : request.initialMemberIds()) {
            if (userId != currentUserId && users.containsKey(userId)) {
                members.add(new ConversationMember(id, userId, MemberRole.MEMBER, now, null, null));
            }
        }
        return summary(conversation);
    }

    public void removeGroupMember(long conversationId, long userId) {
        ConversationMember member = activeMember(conversationId, userId);
        if (member == null || member.role() == MemberRole.OWNER) return;
        members.remove(member);
        members.add(new ConversationMember(conversationId, userId, member.role(),
                member.joinedAt(), Instant.now(), member.lastReadAt()));
    }

    public void changeGroupRole(long conversationId, long userId, MemberRole role) {
        ConversationMember member = activeMember(conversationId, userId);
        if (member == null || member.role() == MemberRole.OWNER || role == MemberRole.OWNER) return;
        members.remove(member);
        members.add(new ConversationMember(conversationId, userId, role,
                member.joinedAt(), null, member.lastReadAt()));
    }

    public void addGroupMember(long conversationId, long userId) {
        if (activeMember(conversationId, userId) != null || !users.containsKey(userId)) return;
        ConversationMember previous = members.stream().filter(member -> member.conversationId() == conversationId
                && member.userId() == userId).findFirst().orElse(null);
        if (previous != null) members.remove(previous);
        members.add(new ConversationMember(conversationId, userId, MemberRole.MEMBER,
                Instant.now(), null, null));
    }

    private ConversationSummary summary(Conversation conversation) {
        String title;
        String avatarUrl = null;
        if (conversation.type() == ConversationType.GROUP) {
            GroupDetails details = groups.get(conversation.id());
            title = details.name();
            avatarUrl = details.avatarUrl();
        } else {
            User other = members.stream()
                    .filter(item -> item.conversationId() == conversation.id()
                            && item.userId() != currentUserId && item.leftAt() == null)
                    .map(item -> users.get(item.userId())).findFirst().orElse(null);
            title = other == null ? "Hội thoại" : other.displayName();
            if (other != null) avatarUrl = other.avatarUrl();
        }
        ChatMessage last = messages.getOrDefault(conversation.id(), List.of()).stream()
                .max(Comparator.comparing(ChatMessage::createdAt).thenComparingLong(ChatMessage::id)).orElse(null);
        ConversationMember mine = activeMember(conversation.id(), currentUserId);
        if (mine == null) return new ConversationSummary(conversation, title, avatarUrl, last, 0);
        int loadedUnread = (int) messages.getOrDefault(conversation.id(), List.of()).stream()
                .filter(message -> message.senderId() != null
                        && message.senderId() != currentUserId
                        && (mine.lastReadAt() == null || message.createdAt().isAfter(mine.lastReadAt())))
                .count();
        int unread = (int) Math.min(Integer.MAX_VALUE,
                unreadCounts.getOrDefault(conversation.id(), (long) loadedUnread));
        return new ConversationSummary(conversation, title, avatarUrl, last, unread);
    }

    private ConversationMember activeMember(long conversationId, long userId) {
        return members.stream().filter(item -> item.conversationId() == conversationId
                && item.userId() == userId && item.leftAt() == null).findFirst().orElse(null);
    }

    private void createDirectConversation(long otherUserId) {
        if (directConversationWith(otherUserId) != null) return;
        long id = nextConversationId++;
        Instant now = Instant.now();
        conversations.put(id, new Conversation(id, ConversationType.DIRECT, currentUserId, now, now));
        members.add(new ConversationMember(id, currentUserId, MemberRole.MEMBER, now, null, now));
        members.add(new ConversationMember(id, otherUserId, MemberRole.MEMBER, now, null, null));
    }

    private boolean isMine(Friendship friendship) {
        return friendship.requesterId() == currentUserId || friendship.addresseeId() == currentUserId;
    }

    private long otherUserId(Friendship friendship) {
        return friendship.requesterId() == currentUserId
                ? friendship.addresseeId() : friendship.requesterId();
    }

    private void seedUsers() {
        user(1, "an.nguyen", "Nguyễn Hoài An", 1, "227 Nguyễn Văn Cừ, Quận 5, TP.HCM",
                "2004-03-12", Gender.FEMALE, UserRole.USER, UserStatus.ACTIVE,
                "2026-10-01 08:00:00", "2026-11-05 08:00:00");
        user(2, "bao.tran", "Trần Gia Bảo", 3, "12 Lê Lợi, Quận 1, TP.HCM",
                "2004-07-25", Gender.MALE, UserRole.USER, UserStatus.ACTIVE,
                "2026-10-02 09:15:00", "2026-11-05 08:05:00");
        user(3, "chi.le", "Lê Minh Chi", 5, "45 Trần Hưng Đạo, Ninh Kiều, Cần Thơ",
                "2003-11-02", Gender.FEMALE, UserRole.USER, UserStatus.ACTIVE,
                "2026-10-03 10:30:00", "2026-11-05 08:10:00");
        user(4, "dung.pham", "Phạm Anh Dũng", 7, "8 Hùng Vương, Hải Châu, Đà Nẵng",
                "2004-01-30", Gender.MALE, UserRole.USER, UserStatus.ACTIVE,
                "2026-10-04 13:00:00", "2026-11-04 21:00:00");
        user(5, "ha.vo", "Võ Thanh Hà", 9, "102 Cách Mạng Tháng 8, Quận 3, TP.HCM",
                "2005-05-18", Gender.FEMALE, UserRole.USER, UserStatus.BLOCKED,
                "2026-10-05 14:20:00", "2026-11-04 22:00:00");
        user(6, "khanh.do", "Đỗ Minh Khánh", 0, "33 Kim Mã, Ba Đình, Hà Nội",
                "2004-09-09", Gender.OTHER, UserRole.USER, UserStatus.ACTIVE,
                "2026-10-06 15:45:00", "2026-11-05 07:55:00");
        user(7, "admin.linh", "Quản trị viên Linh", 0, "227 Nguyễn Văn Cừ, Quận 5, TP.HCM",
                "1995-04-20", Gender.FEMALE, UserRole.ADMIN, UserStatus.ACTIVE,
                "2026-09-01 08:00:00", "2026-11-05 07:30:00");
        user(8, "admin.nam", "Quản trị viên Nam", 0, "227 Nguyễn Văn Cừ, Quận 5, TP.HCM",
                "1993-12-01", Gender.MALE, UserRole.ADMIN, UserStatus.ACTIVE,
                "2026-09-01 08:05:00", "2026-11-05 07:35:00");
    }

    private void user(long id, String username, String name, int avatarNumber, String address,
                      String birthDate, Gender gender, UserRole role, UserStatus status,
                      String created, String updated) {
        String avatar = avatarNumber == 0 ? null : "https://i.pravatar.cc/300?img=" + avatarNumber;
        users.put(id, new User(id, username, username + "@example.com", name, avatar,
                address, LocalDate.parse(birthDate), gender, role, status,
                at(created), at(updated)));
    }

    private void seedFriendships() {
        friendship(1, 1, 2, FriendshipStatus.ACCEPTED, "2026-10-10 09:00:00", "2026-10-10 09:15:00");
        friendship(2, 1, 3, FriendshipStatus.ACCEPTED, "2026-10-11 10:00:00", "2026-10-11 10:20:00");
        friendship(3, 2, 4, FriendshipStatus.ACCEPTED, "2026-10-12 11:00:00", "2026-10-12 11:30:00");
        friendship(4, 3, 4, FriendshipStatus.PENDING, "2026-11-04 19:00:00", null);
        friendship(5, 1, 5, FriendshipStatus.BLOCKED, "2026-10-15 08:00:00", "2026-10-16 08:00:00");
        friendship(6, 2, 6, FriendshipStatus.PENDING, "2026-11-05 07:00:00", null);
    }

    private void friendship(long id, long requester, long addressee, FriendshipStatus status,
                            String created, String responded) {
        friendships.add(new Friendship(id, requester, addressee, status, at(created), at(responded)));
    }

    private void seedConversations() {
        conversation(1, ConversationType.DIRECT, 1, "2026-10-10 09:16:00", "2026-11-05 08:12:00");
        conversation(2, ConversationType.DIRECT, 1, "2026-10-11 10:21:00", "2026-11-04 20:05:00");
        conversation(3, ConversationType.DIRECT, 2, "2026-10-12 11:31:00", "2026-11-03 18:00:00");
        conversation(4, ConversationType.GROUP, 1, "2026-10-20 08:00:00", "2026-11-05 08:30:00");
        conversation(5, ConversationType.GROUP, 2, "2026-10-22 19:00:00", "2026-11-04 22:15:00");
    }

    private void conversation(long id, ConversationType type, long creator, String created, String updated) {
        conversations.put(id, new Conversation(id, type, creator, at(created), at(updated)));
    }

    private void seedMembers() {
        member(1, 1, MemberRole.MEMBER, "2026-10-10 09:16:00", null, "2026-11-05 08:12:30");
        member(1, 2, MemberRole.MEMBER, "2026-10-10 09:16:00", null, "2026-11-05 08:13:00");
        member(2, 1, MemberRole.MEMBER, "2026-10-11 10:21:00", null, "2026-11-04 20:06:00");
        member(2, 3, MemberRole.MEMBER, "2026-10-11 10:21:00", null, "2026-11-04 20:06:00");
        member(3, 2, MemberRole.MEMBER, "2026-10-12 11:31:00", null, "2026-11-03 18:01:00");
        member(3, 4, MemberRole.MEMBER, "2026-10-12 11:31:00", null, "2026-11-03 18:01:00");
        member(4, 1, MemberRole.OWNER, "2026-10-20 08:00:00", null, "2026-11-05 08:31:00");
        member(4, 2, MemberRole.ADMIN, "2026-10-20 08:05:00", null, "2026-11-05 08:31:00");
        member(4, 3, MemberRole.MEMBER, "2026-10-20 08:10:00", null, "2026-11-05 08:29:00");
        member(4, 4, MemberRole.MEMBER, "2026-10-21 09:00:00", null, "2026-11-04 22:00:00");
        member(4, 5, MemberRole.MEMBER, "2026-10-22 09:00:00", "2026-11-04 22:10:00",
                "2026-11-04 22:05:00");
        member(4, 6, MemberRole.MEMBER, "2026-10-23 14:00:00", null, null);
        member(5, 2, MemberRole.OWNER, "2026-10-22 19:00:00", null, "2026-11-04 22:16:00");
        member(5, 3, MemberRole.ADMIN, "2026-10-22 19:05:00", null, "2026-11-04 22:16:00");
        member(5, 5, MemberRole.MEMBER, "2026-10-22 19:10:00", "2026-11-04 22:20:00",
                "2026-11-04 22:15:30");
    }

    private void member(long conversationId, long userId, MemberRole role,
                        String joined, String left, String lastRead) {
        members.add(new ConversationMember(conversationId, userId, role,
                at(joined), at(left), at(lastRead)));
    }

    private void seedGroups() {
        groups.put(4L, new GroupDetails(4, 1, "Java Study Group",
                "https://example.com/groups/java-study.png",
                "Cùng học Java, Maven, JDBC và JavaFX.", at("2026-10-20 08:00:00")));
        groups.put(5L, new GroupDetails(5, 2, "Chuyện cuối ngày", null,
                "Nhóm trò chuyện và chia sẻ sau giờ học.", at("2026-10-22 19:00:00")));
    }

    private void seedMessages() {
        message(1, 1, 1, null, "Chào Bảo, hôm nay bạn học Java đến đâu rồi?",
                ChatMessageType.TEXT, ChatMessageStatus.SENT, "2026-11-05 08:10:00", null);
        message(2, 1, 2, 1L, "Mình đang làm phần JDBC, lát nữa gửi bạn xem nhé.",
                ChatMessageType.TEXT, ChatMessageStatus.SENT, "2026-11-05 08:12:00", null);
        message(3, 2, 3, null, "An ơi, tối nay họp nhóm lúc 20 giờ nhé.",
                ChatMessageType.TEXT, ChatMessageStatus.SENT, "2026-11-04 20:00:00", null);
        message(4, 2, 1, 3L, "Ok Chi, mình sẽ tham gia đúng giờ.",
                ChatMessageType.TEXT, ChatMessageStatus.EDITED, "2026-11-04 20:03:00",
                "2026-11-04 20:05:00");
        message(5, 3, 2, null, "Dũng kiểm tra giúp mình phần giao diện đăng nhập nhé.",
                ChatMessageType.TEXT, ChatMessageStatus.SENT, "2026-11-03 17:58:00", null);
        message(6, 4, 1, null, "Mình gửi sơ đồ ERD phiên bản đầu tiên.",
                ChatMessageType.TEXT, ChatMessageStatus.SENT, "2026-11-05 08:20:00", null);
        message(7, 4, 1, 6L, null,
                ChatMessageType.IMAGE, ChatMessageStatus.SENT, "2026-11-05 08:20:10", null);
        message(8, 4, 2, 6L, "Quan hệ conversation và member nhìn ổn rồi.",
                ChatMessageType.TEXT, ChatMessageStatus.SENT, "2026-11-05 08:24:00", null);
        message(9, 4, 5, null, "Bấm vào link này để nhận quà miễn phí!!!",
                ChatMessageType.TEXT, ChatMessageStatus.SENT, "2026-11-04 21:55:00", null);
        message(10, 4, 7, 9L, "Tin nhắn đã được quản trị viên ghi nhận để kiểm tra.",
                ChatMessageType.SYSTEM, ChatMessageStatus.SENT, "2026-11-04 22:05:00", null);
        message(11, 5, 2, null, "Mọi người hoàn thành task hôm nay chưa?",
                ChatMessageType.TEXT, ChatMessageStatus.SENT, "2026-11-04 22:10:00", null);
        message(12, 5, 3, 11L, "Mình hoàn thành phần giao diện chat rồi.",
                ChatMessageType.TEXT, ChatMessageStatus.SENT, "2026-11-04 22:15:00", null);
        messages.values().forEach(items ->
                items.sort(Comparator.comparing(ChatMessage::createdAt)));
    }

    private void message(long id, long conversationId, long senderId, Long replyToId,
                         String content, ChatMessageType type, ChatMessageStatus status,
                         String created, String edited) {
        List<MessageAttachment> attachments = switch ((int) id) {
            case 7 -> List.of(new MessageAttachment(1, 7, "java-chat-erd.png",
                    "https://example.com/uploads/java-chat-erd.png", "image/png", 248321));
            case 8 -> List.of(new MessageAttachment(2, 8, "review-notes.pdf",
                    "https://example.com/uploads/review-notes.pdf", "application/pdf", 512044));
            default -> List.of();
        };
        messages.computeIfAbsent(conversationId, ignored -> new ArrayList<>())
                .add(new ChatMessage(id, conversationId, senderId, replyToId, content,
                        type, status, at(created), at(edited), attachments));
    }

    private static Instant at(String localDateTime) {
        return localDateTime == null ? null
                : LocalDateTime.parse(localDateTime.replace(' ', 'T')).atZone(SEED_ZONE).toInstant();
    }
}
