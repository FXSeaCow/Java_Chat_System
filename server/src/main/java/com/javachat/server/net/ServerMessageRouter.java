package com.javachat.server.net;

import com.google.gson.JsonElement;
import com.javachat.server.database.ChatRepository;
import com.javachat.server.database.DatabaseConfig;
import com.javachat.server.database.ModelRepository;
import com.javachat.server.AiService;
import com.javachat.shared.dto.AuthDtos;
import com.javachat.shared.dto.ChatDtos;
import com.javachat.shared.dto.FriendDtos;
import com.javachat.shared.dto.GroupDtos;
import com.javachat.shared.dto.AdminDtos;
import com.javachat.shared.dto.AiDtos;
import com.javachat.shared.dto.CommonDtos;
import com.javachat.shared.json.ProtocolJson;
import com.javachat.shared.model.ChatMessage;
import com.javachat.shared.model.ChatMessageType;
import com.javachat.shared.model.Conversation;
import com.javachat.shared.model.ConversationMember;
import com.javachat.shared.model.Friendship;
import com.javachat.shared.model.FriendshipStatus;
import com.javachat.shared.model.GroupDetails;
import com.javachat.shared.model.User;
import com.javachat.shared.protocol.MessageType;

import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/** Routes authenticated socket requests to the existing server repositories. */
public final class ServerMessageRouter implements TcpServer.RequestHandler {
    private final DatabaseConfig config;
    private final ModelRepository models;
    private final TcpServer server;
    private final Supplier<Set<Long>> onlineUsers;
    private final AiService aiService;

    public ServerMessageRouter(DatabaseConfig config, TcpServer server, Supplier<Set<Long>> onlineUsers,
                               AiService aiService) {
        this.config = config;
        this.models = new ModelRepository(config);
        this.server = server;
        this.onlineUsers = onlineUsers;
        this.aiService = aiService;
    }

    @Override
    public TcpServer.Result handle(MessageType type, JsonElement payload, long userId) throws SQLException {
        return switch (type) {
            case PROFILE_GET_REQUEST, PROFILE_UPDATE_REQUEST -> auth(type, payload, userId);
            case FRIEND_LIST_REQUEST, FRIEND_REQUEST_SEND_REQUEST, FRIEND_REQUEST_RESPOND_REQUEST,
                 FRIEND_REMOVE_REQUEST, FRIEND_BLOCK_REQUEST, FRIEND_UNBLOCK_REQUEST -> friend(type, payload, userId);
            case CONVERSATION_LIST_REQUEST, CONVERSATION_GET_REQUEST, DIRECT_CONVERSATION_CREATE_REQUEST,
                 MESSAGE_HISTORY_REQUEST, MESSAGE_SEND_REQUEST, MESSAGE_EDIT_REQUEST,
                 MESSAGE_DELETE_REQUEST, MESSAGE_READ_REQUEST, TYPING_STARTED_EVENT,
                 TYPING_STOPPED_EVENT -> chat(type, payload, userId);
            case GROUP_CREATE_REQUEST, GROUP_UPDATE_REQUEST, GROUP_DELETE_REQUEST,
                 GROUP_MEMBER_LIST_REQUEST, GROUP_MEMBER_ADD_REQUEST, GROUP_MEMBER_REMOVE_REQUEST,
                 GROUP_MEMBER_ROLE_UPDATE_REQUEST -> group(type, payload, userId);
            case REPORT_CREATE_REQUEST, ADMIN_REPORT_LIST_REQUEST, ADMIN_REPORT_REVIEW_REQUEST,
                 ADMIN_USER_STATUS_UPDATE_REQUEST, ADMIN_GROUP_LIST_REQUEST,
                 ADMIN_LOGIN_HISTORY_REQUEST, ADMIN_STATS_REQUEST -> report(type, payload, userId);
            case AI_CHAT_REQUEST -> ai(payload, userId);
            default -> throw new UnsupportedOperationException(type.name());
        };
    }

    private TcpServer.Result auth(MessageType type, JsonElement payload, long userId) throws SQLException {
        if (type == MessageType.PROFILE_GET_REQUEST) {
            AuthDtos.ProfileGetRequest request = ProtocolJson.payload(payload, AuthDtos.ProfileGetRequest.class);
            if (request.userId() != 0 && request.userId() != userId)
                throw new IllegalArgumentException("Cannot read another user's profile");
            return result(MessageType.PROFILE_GET_RESPONSE, models.user(userId)
                    .orElseThrow(() -> new IllegalArgumentException("User not found")));
        }
        AuthDtos.ProfileUpdateRequest request = ProtocolJson.payload(payload, AuthDtos.ProfileUpdateRequest.class);
        required(request.displayName(), "displayName");
        new ChatRepository(config, userId).updateProfile(request.displayName(), request.avatarUrl(),
                request.address(), request.dateOfBirth() == null ? null : request.dateOfBirth().toString(),
                request.gender() == null ? null : request.gender().name());
        return result(MessageType.PROFILE_UPDATE_RESPONSE, models.user(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found")));
    }

    private TcpServer.Result friend(MessageType type, JsonElement payload, long userId) throws SQLException {
        ChatRepository chat = new ChatRepository(config, userId);
        if (type == MessageType.FRIEND_LIST_REQUEST) {
            List<User> friends = new ArrayList<>();
            List<User> blockedUsers = new ArrayList<>();
            List<Friendship> incoming = new ArrayList<>();
            List<Friendship> outgoing = new ArrayList<>();
            for (Friendship item : models.friendshipsFor(userId)) {
                if (item.status() == FriendshipStatus.ACCEPTED) {
                    long other = item.requesterId() == userId ? item.addresseeId() : item.requesterId();
                    models.user(other).ifPresent(friends::add);
                } else if (item.status() == FriendshipStatus.PENDING) {
                    (item.addresseeId() == userId ? incoming : outgoing).add(item);
                } else if (item.status() == FriendshipStatus.BLOCKED
                        && item.requesterId() == userId) {
                    models.user(item.addresseeId()).ifPresent(blockedUsers::add);
                }
            }
            return result(MessageType.FRIEND_LIST_RESPONSE,
                    new FriendDtos.FriendListResponse(friends, incoming, outgoing,
                            chat.onlineFriendIds(onlineUsers.get()), blockedUsers));
        }
        if (type == MessageType.FRIEND_REQUEST_SEND_REQUEST) {
            long addresseeId = ProtocolJson.payload(payload, FriendDtos.SendRequest.class).addresseeId();
            chat.requestFriend(addresseeId);
            Friendship friendship = models.friendshipsFor(userId).stream()
                    .filter(item -> item.requesterId() == userId && item.addresseeId() == addresseeId)
                    .findFirst().orElseThrow(() -> new SQLException("Friendship insert was not visible"));
            User actor = models.user(userId).orElseThrow();
            return new TcpServer.Result(MessageType.FRIEND_REQUEST_SEND_RESPONSE,
                    new FriendDtos.FriendshipResponse(friendship),
                    () -> server.publishEvent(MessageType.FRIEND_REQUEST_RECEIVED_EVENT,
                            new FriendDtos.FriendshipEvent(friendship, actor), Set.of(addresseeId)));
        }
        if (type == MessageType.FRIEND_REQUEST_RESPOND_REQUEST) {
            FriendDtos.RespondRequest request = ProtocolJson.payload(payload, FriendDtos.RespondRequest.class);
            Friendship before = models.friendship(request.friendshipId())
                    .orElseThrow(() -> new IllegalArgumentException("Friend request not found"));
            if (before.addresseeId() != userId || request.decision() == null)
                throw new IllegalArgumentException("Friend request is unavailable");
            chat.respondFriend(request.friendshipId(), request.decision() == FriendDtos.FriendRequestDecision.ACCEPT);
            Friendship after = models.friendship(request.friendshipId()).orElse(null);
            User actor = models.user(userId).orElseThrow();
            return new TcpServer.Result(MessageType.FRIEND_REQUEST_RESPOND_RESPONSE,
                    new FriendDtos.FriendshipResponse(after),
                    () -> server.publishEvent(MessageType.FRIEND_REQUEST_UPDATED_EVENT,
                            after == null
                                    ? Map.of("friendshipId", before.id(), "status", "REJECTED", "actor", actor)
                                    : new FriendDtos.FriendshipEvent(after, actor),
                            Set.of(before.requesterId())));
        }
        if (type == MessageType.FRIEND_REMOVE_REQUEST) {
            long otherUserId = ProtocolJson.payload(payload, FriendDtos.UserRelationRequest.class).userId();
            chat.removeFriend(otherUserId);
            return new TcpServer.Result(MessageType.FRIEND_REMOVE_RESPONSE, Map.of("ok", true),
                    () -> server.publishEvent(MessageType.FRIEND_REQUEST_UPDATED_EVENT,
                            Map.of("userId", userId, "status", "REMOVED"),
                            Set.of(userId, otherUserId)));
        }
        if (type == MessageType.FRIEND_BLOCK_REQUEST || type == MessageType.FRIEND_UNBLOCK_REQUEST) {
            long otherUserId = ProtocolJson.payload(payload, FriendDtos.UserRelationRequest.class).userId();
            boolean block = type == MessageType.FRIEND_BLOCK_REQUEST;
            if (block) chat.blockUser(otherUserId);
            else chat.unblockUser(otherUserId);
            return new TcpServer.Result(block ? MessageType.FRIEND_BLOCK_RESPONSE
                    : MessageType.FRIEND_UNBLOCK_RESPONSE, Map.of("ok", true),
                    () -> server.publishEvent(MessageType.FRIEND_REQUEST_UPDATED_EVENT,
                            Map.of("userId", userId, "status", block ? "BLOCKED" : "UNBLOCKED"),
                            Set.of(userId, otherUserId)));
        }
        throw new UnsupportedOperationException(type.name());
    }

    private TcpServer.Result chat(MessageType type, JsonElement payload, long userId) throws SQLException {
        ChatRepository chat = new ChatRepository(config, userId);
        if (type == MessageType.TYPING_STARTED_EVENT || type == MessageType.TYPING_STOPPED_EVENT) {
            ChatDtos.TypingEvent event = ProtocolJson.payload(payload, ChatDtos.TypingEvent.class);
            requireMember(event.conversationId(), userId);
            Set<Long> recipients = models.members(event.conversationId()).stream()
                    .filter(member -> member.leftAt() == null && member.userId() != userId)
                    .map(ConversationMember::userId).collect(java.util.stream.Collectors.toSet());
            return new TcpServer.Result(null, null,
                    () -> server.publishEvent(type,
                            new ChatDtos.TypingEvent(event.conversationId(), userId), recipients));
        }
        if (type == MessageType.CONVERSATION_LIST_REQUEST) {
            ChatDtos.ConversationListRequest request = ProtocolJson.payload(payload, ChatDtos.ConversationListRequest.class);
            if (request.limit() < 0 || request.limit() > 100)
                throw new IllegalArgumentException("Invalid conversation limit");
            int limit = request.limit() == 0 ? 30 : request.limit();
            int offset;
            try {
                offset = request.cursor() == null ? 0 : Integer.parseInt(request.cursor());
            } catch (NumberFormatException error) {
                throw new IllegalArgumentException("Invalid conversation cursor");
            }
            List<Conversation> page = models.conversationsFor(userId, limit + 1, offset);
            boolean hasMore = page.size() > limit;
            List<ChatDtos.ConversationSummary> items = new ArrayList<>();
            for (Conversation conversation : page.subList(0, Math.min(limit, page.size()))) {
                GroupDetails details = conversation.type() == com.javachat.shared.model.ConversationType.GROUP
                        ? models.group(conversation.id()).orElse(null) : null;
                String title = details == null ? directTitle(conversation.id(), userId) : details.name();
                String avatar = details == null ? directAvatar(conversation.id(), userId) : details.avatarUrl();
                ChatMessage latest = models.messages(conversation.id(), 1).stream().findFirst().orElse(null);
                items.add(new ChatDtos.ConversationSummary(conversation, title, avatar, latest,
                        models.unreadCount(conversation.id(), userId)));
            }
            return result(MessageType.CONVERSATION_LIST_RESPONSE,
                    new ChatDtos.ConversationListResponse(items,
                            hasMore ? String.valueOf(offset + limit) : null, hasMore));
        }
        if (type == MessageType.CONVERSATION_GET_REQUEST) {
            long id = ProtocolJson.payload(payload, ChatDtos.ConversationGetRequest.class).conversationId();
            requireMember(id, userId);
            return result(MessageType.CONVERSATION_GET_RESPONSE, models.conversation(id)
                    .orElseThrow(() -> new IllegalArgumentException("Conversation not found")));
        }
        if (type == MessageType.MESSAGE_HISTORY_REQUEST) {
            ChatDtos.MessageHistoryRequest request = ProtocolJson.payload(payload, ChatDtos.MessageHistoryRequest.class);
            Map<String, Object> page = chat.messageHistory(request.conversationId(), request.beforeMessageId(),
                    request.limit() == 0 ? 30 : request.limit());
            List<ChatMessage> messages = new ArrayList<>();
            for (Object item : (List<?>) page.get("messages")) {
                long id = ((Number) ((Map<?, ?>) item).get("id")).longValue();
                messages.add(models.message(id).orElseThrow(() -> new SQLException("Message disappeared")));
            }
            return result(MessageType.MESSAGE_HISTORY_RESPONSE,
                    new ChatDtos.MessageHistoryResponse(messages, (Long) page.get("nextBeforeMessageId"),
                            (Boolean) page.get("hasMore")));
        }
        if (type == MessageType.MESSAGE_SEND_REQUEST) {
            ChatDtos.MessageSendRequest request = ProtocolJson.payload(payload, ChatDtos.MessageSendRequest.class);
            if (request.clientMessageId() == null) throw new IllegalArgumentException("Missing clientMessageId");
            if (request.messageType() == null) throw new IllegalArgumentException("Missing messageType");
            if (request.messageType() != ChatMessageType.TEXT || !request.attachments().isEmpty())
                throw new UnsupportedOperationException("Only text messages are supported");
            ChatRepository.SentMessage sent = chat.sendMessage(request.conversationId(),
                    request.replyToId(), request.content(), request.clientMessageId());
            long id = ((Number) sent.message().get("id")).longValue();
            Instant createdAt = Instant.parse((String) sent.message().get("created_at"));
            return new TcpServer.Result(MessageType.MESSAGE_SEND_RESPONSE,
                    new ChatDtos.MessageSendResponse(id, request.clientMessageId(), createdAt),
                    () -> server.publishMessage(sent.event(), sent.recipients().stream()
                            .filter(recipient -> recipient != userId)
                            .collect(java.util.stream.Collectors.toSet())));
        }
        if (type == MessageType.MESSAGE_READ_REQUEST) {
            long messageId = ProtocolJson.payload(payload, ChatDtos.MessageReadRequest.class).messageId();
            ChatMessage message = models.message(messageId)
                    .orElseThrow(() -> new IllegalArgumentException("Message not found"));
            var read = chat.markConversationRead(message.conversationId(), messageId);
            var event = new ChatDtos.ConversationReadEvent(read.conversationId(), read.userId(),
                    read.messageId(), read.lastReadAt(), read.unreadCount());
            return new TcpServer.Result(MessageType.MESSAGE_READ_RESPONSE, event,
                    () -> {
                        if (read.changed())
                            server.publishEvent(MessageType.MESSAGE_READ_EVENT, event, read.recipients());
                    });
        }
        throw new UnsupportedOperationException(type.name());
    }

    private TcpServer.Result group(MessageType type, JsonElement payload, long userId) throws SQLException {
        ChatRepository chat = new ChatRepository(config, userId);
        if (type == MessageType.GROUP_CREATE_REQUEST) {
            GroupDtos.GroupCreateRequest request = ProtocolJson.payload(payload, GroupDtos.GroupCreateRequest.class);
            long id = chat.createGroup(request.name(), request.description(), request.initialMemberIds(), null).id();
            return result(MessageType.GROUP_CREATE_RESPONSE, groupResponse(id));
        }
        if (type == MessageType.GROUP_UPDATE_REQUEST) {
            GroupDtos.GroupUpdateRequest request = ProtocolJson.payload(payload, GroupDtos.GroupUpdateRequest.class);
            chat.updateGroup(request.conversationId(), request.name(), request.description(), request.avatarUrl());
            return result(MessageType.GROUP_UPDATE_RESPONSE, groupResponse(request.conversationId()));
        }
        if (type == MessageType.GROUP_MEMBER_LIST_REQUEST) {
            long id = ProtocolJson.payload(payload, GroupDtos.GroupIdRequest.class).conversationId();
            requireMember(id, userId);
            return result(MessageType.GROUP_MEMBER_LIST_RESPONSE,
                    new GroupDtos.MemberListResponse(models.members(id)));
        }
        if (type == MessageType.GROUP_MEMBER_REMOVE_REQUEST) {
            GroupDtos.MemberRemoveRequest request = ProtocolJson.payload(payload, GroupDtos.MemberRemoveRequest.class);
            var change = chat.removeGroupMember(request.conversationId(), request.userId(), null, request.silent());
            return new TcpServer.Result(MessageType.GROUP_MEMBER_REMOVE_RESPONSE, Map.of("ok", true),
                    () -> server.publishMemberRemoval(request.conversationId(), request.userId(),
                            request.userId() == userId, request.silent(), change));
        }
        if (type == MessageType.GROUP_MEMBER_ROLE_UPDATE_REQUEST) {
            GroupDtos.MemberRoleUpdateRequest request = ProtocolJson.payload(payload, GroupDtos.MemberRoleUpdateRequest.class);
            if (request.role() == null) throw new IllegalArgumentException("Missing role");
            chat.changeGroupRole(request.conversationId(), request.userId(), request.role().name());
            return result(MessageType.GROUP_MEMBER_ROLE_UPDATE_RESPONSE, Map.of("ok", true));
        }
        throw new UnsupportedOperationException(type.name());
    }

    private TcpServer.Result report(MessageType type, JsonElement payload, long userId) throws SQLException {
        if (type == MessageType.REPORT_CREATE_REQUEST) {
            AdminDtos.ReportCreateRequest request = ProtocolJson.payload(payload, AdminDtos.ReportCreateRequest.class);
            required(request.reason(), "reason");
            ChatMessage message = models.message(request.messageId())
                    .orElseThrow(() -> new IllegalArgumentException("Message not found"));
            requireMember(message.conversationId(), userId);
            long id = models.addReport(userId, request.messageId(), request.reason(), request.details());
            return result(MessageType.REPORT_CREATE_RESPONSE, models.report(id).orElseThrow());
        }
        throw new UnsupportedOperationException(type.name());
    }

    private TcpServer.Result ai(JsonElement payload, long userId) throws SQLException {
        AiDtos.ChatRequest request = ProtocolJson.payload(payload, AiDtos.ChatRequest.class);
        try {
            return result(MessageType.AI_CHAT_RESPONSE, aiService.generate(userId, request));
        } catch (AiService.AiUnavailable error) {
            return result(MessageType.ERROR_RESPONSE,
                    new CommonDtos.ErrorPayload("AI_UNAVAILABLE", error.getMessage(), null));
        }
    }

    private GroupDtos.GroupResponse groupResponse(long id) throws SQLException {
        return new GroupDtos.GroupResponse(models.conversation(id).orElseThrow(), models.group(id).orElseThrow());
    }

    private void requireMember(long conversationId, long userId) throws SQLException {
        ConversationMember member = models.member(conversationId, userId)
                .orElseThrow(() -> new IllegalArgumentException("Conversation unavailable"));
        if (member.leftAt() != null) throw new IllegalArgumentException("Conversation unavailable");
    }

    private String directTitle(long conversationId, long userId) throws SQLException {
        for (ConversationMember member : models.members(conversationId)) {
            if (member.userId() != userId) {
                return models.user(member.userId()).map(User::displayName).orElse("User");
            }
        }
        return "Conversation";
    }

    private String directAvatar(long conversationId, long userId) throws SQLException {
        for (ConversationMember member : models.members(conversationId)) {
            if (member.userId() != userId) {
                return models.user(member.userId()).map(User::avatarUrl).orElse(null);
            }
        }
        return null;
    }

    private static TcpServer.Result result(MessageType type, Object payload) {
        return new TcpServer.Result(type, payload);
    }

    private static String required(String value, String field) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing " + field);
        return value;
    }
}
