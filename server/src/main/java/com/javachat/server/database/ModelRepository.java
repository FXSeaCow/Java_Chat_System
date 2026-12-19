package com.javachat.server.database;

import com.javachat.shared.model.*;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Typed JDBC access to the tables in database/schema.sql. Authentication stays in AccountRepository. */
public final class ModelRepository {
    private final DatabaseConfig config;

    public ModelRepository(DatabaseConfig config) {
        this.config = java.util.Objects.requireNonNull(config);
    }

    public Optional<User> user(long id) throws SQLException {
        return one("SELECT id, username, email, display_name, avatar_url, address, date_of_birth, gender, "
                + "role, status, created_at, updated_at FROM public.users WHERE id = ?", ModelRepository::user, id);
    }

    public Optional<SessionInfo> session(long id) throws SQLException {
        return one("SELECT id, user_id, ip_address, device_info, logged_in_at, expires_at, logged_out_at "
                + "FROM public.auth_sessions WHERE id = ?", ModelRepository::session, id);
    }

    public Optional<Friendship> friendship(long id) throws SQLException {
        return one("SELECT id, requester_id, addressee_id, status, created_at, responded_at "
                + "FROM public.friendships WHERE id = ?", ModelRepository::friendship, id);
    }

    public List<Friendship> friendshipsFor(long userId) throws SQLException {
        return list("SELECT id, requester_id, addressee_id, status, created_at, responded_at "
                + "FROM public.friendships WHERE requester_id = ? OR addressee_id = ? ORDER BY id",
                ModelRepository::friendship, userId, userId);
    }

    public Optional<Conversation> conversation(long id) throws SQLException {
        return one("SELECT id, type, created_by, created_at, updated_at FROM public.conversations WHERE id = ?",
                ModelRepository::conversation, id);
    }

    public List<Conversation> conversationsFor(long userId, int limit) throws SQLException {
        return conversationsFor(userId, limit, 0);
    }

    public List<Conversation> conversationsFor(long userId, int limit, int offset) throws SQLException {
        if (limit < 1 || limit > 101) throw new IllegalArgumentException("limit must be 1..101");
        if (offset < 0) throw new IllegalArgumentException("offset must not be negative");
        return list("SELECT c.id, c.type, c.created_by, c.created_at, c.updated_at "
                        + "FROM public.conversations c JOIN public.conversation_members cm "
                        + "ON cm.conversation_id = c.id WHERE cm.user_id = ? AND cm.left_at IS NULL "
                        + "ORDER BY c.updated_at DESC, c.id DESC LIMIT ? OFFSET ?",
                ModelRepository::conversation, userId, limit, offset);
    }

    public int unreadCount(long conversationId, long userId) throws SQLException {
        try (Connection connection = config.openConnection();
             PreparedStatement statement = prepare(connection, "SELECT COUNT(*) FROM public.messages m "
                     + "JOIN public.conversation_members cm ON cm.conversation_id = m.conversation_id "
                     + "WHERE m.conversation_id = ? AND cm.user_id = ? AND cm.left_at IS NULL "
                     + "AND m.sender_id IS NOT NULL AND m.sender_id <> ? "
                     + "AND (cm.last_read_at IS NULL OR m.created_at > cm.last_read_at)",
                     conversationId, userId, userId);
             ResultSet result = statement.executeQuery()) {
            result.next();
            return result.getInt(1);
        }
    }

    public Optional<ConversationMember> member(long conversationId, long userId) throws SQLException {
        return one("SELECT conversation_id, user_id, member_role, joined_at, left_at, last_read_at, to_jsonb(cm)->>'nickname' AS nickname "
                + "FROM public.conversation_members cm WHERE conversation_id = ? AND user_id = ?",
                ModelRepository::member, conversationId, userId);
    }

    public List<ConversationMember> members(long conversationId) throws SQLException {
        return list("SELECT conversation_id, user_id, member_role, joined_at, left_at, last_read_at, to_jsonb(cm)->>'nickname' AS nickname "
                + "FROM public.conversation_members cm WHERE conversation_id = ? ORDER BY joined_at, user_id",
                ModelRepository::member, conversationId);
    }

    public Optional<GroupDetails> group(long conversationId) throws SQLException {
        return one("SELECT conversation_id, owner_id, name, avatar_url, description, created_at "
                + "FROM public.group_details WHERE conversation_id = ?", ModelRepository::group, conversationId);
    }

    public Optional<ChatMessage> message(long id) throws SQLException {
        try (Connection connection = config.openConnection()) {
            List<ChatMessage> found = query(connection, "SELECT id, conversation_id, sender_id, reply_to_id, "
                    + "content, message_type, status, created_at, edited_at FROM public.messages WHERE id = ?",
                    ModelRepository::message, id);
            if (found.isEmpty()) return Optional.empty();
            ChatMessage value = found.getFirst();
            return Optional.of(withAttachments(value, query(connection,
                    "SELECT id, message_id, file_name, file_url, mime_type, file_size "
                            + "FROM public.message_attachments WHERE message_id = ? ORDER BY id",
                    ModelRepository::attachment, id)));
        }
    }

    public List<ChatMessage> messages(long conversationId, int limit) throws SQLException {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("limit must be 1..100");
        try (Connection connection = config.openConnection()) {
            List<ChatMessage> found = query(connection, "SELECT id, conversation_id, sender_id, reply_to_id, "
                    + "content, message_type, status, created_at, edited_at FROM public.messages "
                    + "WHERE conversation_id = ? ORDER BY created_at DESC, id DESC LIMIT ?",
                    ModelRepository::message, conversationId, limit);
            List<ChatMessage> result = new ArrayList<>(found.size());
            for (ChatMessage value : found) {
                result.add(withAttachments(value, query(connection,
                        "SELECT id, message_id, file_name, file_url, mime_type, file_size "
                                + "FROM public.message_attachments WHERE message_id = ? ORDER BY id",
                        ModelRepository::attachment, value.id())));
            }
            return result;
        }
    }

    public Optional<ReadReceipt> readReceipt(long messageId, long userId) throws SQLException {
        return one("SELECT message_id, user_id, read_at FROM public.message_reads "
                + "WHERE message_id = ? AND user_id = ?", ModelRepository::readReceipt, messageId, userId);
    }

    public Optional<Report> report(long id) throws SQLException {
        return one("SELECT id, reporter_id, message_id, reason, details, status, reviewed_by, "
                + "created_at, reviewed_at FROM public.reports WHERE id = ?", ModelRepository::report, id);
    }

    public Optional<AiRequest> aiRequest(long id) throws SQLException {
        return one("SELECT id, user_id, conversation_id, prompt, response, model, input_tokens, "
                + "output_tokens, status, created_at FROM public.ai_requests WHERE id = ?",
                ModelRepository::aiRequest, id);
    }

    public long addFriendship(long requesterId, long addresseeId) throws SQLException {
        return insertId("INSERT INTO public.friendships (requester_id, addressee_id) VALUES (?, ?) RETURNING id",
                requesterId, addresseeId);
    }

    public boolean respondToFriendship(long id, long addresseeId, FriendshipStatus status) throws SQLException {
        if (status == FriendshipStatus.PENDING) throw new IllegalArgumentException("Response must be final");
        return execute("UPDATE public.friendships SET status = ?, responded_at = CURRENT_TIMESTAMP(3) "
                + "WHERE id = ? AND addressee_id = ? AND status = 'PENDING'",
                status.name(), id, addresseeId) == 1;
    }

    public long addConversation(ConversationType type, Long createdBy) throws SQLException {
        return insertId("INSERT INTO public.conversations (type, created_by) VALUES (?, ?) RETURNING id",
                type.name(), createdBy);
    }

    public void addMember(long conversationId, long userId, MemberRole role) throws SQLException {
        execute("INSERT INTO public.conversation_members (conversation_id, user_id, member_role) VALUES (?, ?, ?)",
                conversationId, userId, role.name());
    }

    public boolean markConversationRead(long conversationId, long userId) throws SQLException {
        return execute("UPDATE public.conversation_members SET last_read_at = CURRENT_TIMESTAMP(3) "
                + "WHERE conversation_id = ? AND user_id = ? AND left_at IS NULL",
                conversationId, userId) == 1;
    }

    public void addGroup(long conversationId, long ownerId, String name, String avatarUrl,
                         String description) throws SQLException {
        execute("INSERT INTO public.group_details (conversation_id, owner_id, name, avatar_url, description) "
                + "VALUES (?, ?, ?, ?, ?)", conversationId, ownerId, name, avatarUrl, description);
    }

    public long addMessage(long conversationId, Long senderId, Long replyToId, String content,
                           ChatMessageType type) throws SQLException {
        return insertId("INSERT INTO public.messages (conversation_id, sender_id, reply_to_id, content, "
                + "message_type) VALUES (?, ?, ?, ?, ?) RETURNING id",
                conversationId, senderId, replyToId, content, type.name());
    }

    public long addAttachment(long messageId, String fileName, String fileUrl, String mimeType,
                              long fileSize) throws SQLException {
        return insertId("INSERT INTO public.message_attachments "
                + "(message_id, file_name, file_url, mime_type, file_size) VALUES (?, ?, ?, ?, ?) RETURNING id",
                messageId, fileName, fileUrl, mimeType, fileSize);
    }

    public void markRead(long messageId, long userId) throws SQLException {
        execute("INSERT INTO public.message_reads (message_id, user_id) VALUES (?, ?) "
                + "ON CONFLICT (message_id, user_id) DO UPDATE SET read_at = CURRENT_TIMESTAMP(3)",
                messageId, userId);
    }

    public long addReport(long reporterId, long messageId, String reason, String details) throws SQLException {
        return insertId("INSERT INTO public.reports (reporter_id, message_id, reason, details) "
                + "VALUES (?, ?, ?, ?) RETURNING id", reporterId, messageId, reason, details);
    }

    public long addAiRequest(long userId, Long conversationId, String prompt, String model) throws SQLException {
        return insertId("INSERT INTO public.ai_requests (user_id, conversation_id, prompt, model) "
                + "VALUES (?, ?, ?, ?) RETURNING id", userId, conversationId, prompt, model);
    }

    public boolean completeAiRequest(long id, String response, int inputTokens, int outputTokens)
            throws SQLException {
        if (response == null || inputTokens < 0 || outputTokens < 0)
            throw new IllegalArgumentException("Invalid AI response or token counts");
        return execute("UPDATE public.ai_requests SET response = ?, input_tokens = ?, output_tokens = ?, "
                + "status = 'COMPLETED' WHERE id = ? AND status = 'PENDING'",
                response, inputTokens, outputTokens, id) == 1;
    }

    public boolean failAiRequest(long id) throws SQLException {
        return execute("UPDATE public.ai_requests SET status = 'FAILED' "
                + "WHERE id = ? AND status = 'PENDING'", id) == 1;
    }

    private long insertId(String sql, Object... parameters) throws SQLException {
        try (Connection connection = config.openConnection();
             PreparedStatement statement = prepare(connection, sql, parameters);
             ResultSet result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("INSERT returned no id");
            return result.getLong(1);
        }
    }

    private int execute(String sql, Object... parameters) throws SQLException {
        try (Connection connection = config.openConnection();
             PreparedStatement statement = prepare(connection, sql, parameters)) {
            return statement.executeUpdate();
        }
    }

    private <T> Optional<T> one(String sql, Mapper<T> mapper, Object... parameters) throws SQLException {
        List<T> values = list(sql, mapper, parameters);
        return values.isEmpty() ? Optional.empty() : Optional.of(values.getFirst());
    }

    private <T> List<T> list(String sql, Mapper<T> mapper, Object... parameters) throws SQLException {
        try (Connection connection = config.openConnection()) {
            return query(connection, sql, mapper, parameters);
        }
    }

    private static <T> List<T> query(Connection connection, String sql, Mapper<T> mapper,
                                     Object... parameters) throws SQLException {
        try (PreparedStatement statement = prepare(connection, sql, parameters);
             ResultSet rows = statement.executeQuery()) {
            List<T> result = new ArrayList<>();
            while (rows.next()) result.add(mapper.map(rows));
            return result;
        }
    }

    private static PreparedStatement prepare(Connection connection, String sql, Object... parameters)
            throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < parameters.length; i++) statement.setObject(i + 1, parameters[i]);
            return statement;
        } catch (SQLException | RuntimeException error) {
            statement.close();
            throw error;
        }
    }

    private static User user(ResultSet r) throws SQLException {
        Date birth = r.getDate("date_of_birth");
        String gender = r.getString("gender");
        return new User(r.getLong("id"), r.getString("username"), r.getString("email"),
                r.getString("display_name"), r.getString("avatar_url"), r.getString("address"),
                birth == null ? null : birth.toLocalDate(), gender == null ? null : Gender.valueOf(gender),
                UserRole.valueOf(r.getString("role")), UserStatus.valueOf(r.getString("status")),
                time(r, "created_at"), time(r, "updated_at"));
    }

    private static SessionInfo session(ResultSet r) throws SQLException {
        return new SessionInfo(r.getLong("id"), r.getLong("user_id"), r.getString("ip_address"),
                r.getString("device_info"), time(r, "logged_in_at"), time(r, "expires_at"),
                time(r, "logged_out_at"));
    }

    private static Friendship friendship(ResultSet r) throws SQLException {
        return new Friendship(r.getLong("id"), r.getLong("requester_id"), r.getLong("addressee_id"),
                FriendshipStatus.valueOf(r.getString("status")), time(r, "created_at"), time(r, "responded_at"));
    }

    private static Conversation conversation(ResultSet r) throws SQLException {
        return new Conversation(r.getLong("id"), ConversationType.valueOf(r.getString("type")),
                nullableLong(r, "created_by"), time(r, "created_at"), time(r, "updated_at"));
    }

    private static ConversationMember member(ResultSet r) throws SQLException {
        return new ConversationMember(r.getLong("conversation_id"), r.getLong("user_id"),
                MemberRole.valueOf(r.getString("member_role")), time(r, "joined_at"),
                time(r, "left_at"), time(r, "last_read_at"), r.getString("nickname"));
    }

    private static GroupDetails group(ResultSet r) throws SQLException {
        return new GroupDetails(r.getLong("conversation_id"), r.getLong("owner_id"), r.getString("name"),
                r.getString("avatar_url"), r.getString("description"), time(r, "created_at"));
    }

    private static ChatMessage message(ResultSet r) throws SQLException {
        return new ChatMessage(r.getLong("id"), r.getLong("conversation_id"),
                nullableLong(r, "sender_id"), nullableLong(r, "reply_to_id"), r.getString("content"),
                ChatMessageType.valueOf(r.getString("message_type")),
                ChatMessageStatus.valueOf(r.getString("status")), time(r, "created_at"),
                time(r, "edited_at"), List.of());
    }

    private static ChatMessage withAttachments(ChatMessage value, List<MessageAttachment> attachments) {
        return new ChatMessage(value.id(), value.conversationId(), value.senderId(), value.replyToId(),
                value.content(), value.messageType(), value.status(), value.createdAt(), value.editedAt(), attachments);
    }

    private static MessageAttachment attachment(ResultSet r) throws SQLException {
        return new MessageAttachment(r.getLong("id"), r.getLong("message_id"), r.getString("file_name"),
                r.getString("file_url"), r.getString("mime_type"), r.getLong("file_size"));
    }

    private static ReadReceipt readReceipt(ResultSet r) throws SQLException {
        return new ReadReceipt(r.getLong("message_id"), r.getLong("user_id"), time(r, "read_at"));
    }

    private static Report report(ResultSet r) throws SQLException {
        return new Report(r.getLong("id"), r.getLong("reporter_id"), r.getLong("message_id"),
                r.getString("reason"), r.getString("details"), ReportStatus.valueOf(r.getString("status")),
                nullableLong(r, "reviewed_by"), time(r, "created_at"), time(r, "reviewed_at"));
    }

    private static AiRequest aiRequest(ResultSet r) throws SQLException {
        return new AiRequest(r.getLong("id"), r.getLong("user_id"), nullableLong(r, "conversation_id"),
                r.getString("prompt"), r.getString("response"), r.getString("model"),
                r.getInt("input_tokens"), r.getInt("output_tokens"),
                AiRequestStatus.valueOf(r.getString("status")), time(r, "created_at"));
    }

    private static Long nullableLong(ResultSet r, String column) throws SQLException {
        long value = r.getLong(column);
        return r.wasNull() ? null : value;
    }

    private static Instant time(ResultSet r, String column) throws SQLException {
        Timestamp value = r.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    @FunctionalInterface
    private interface Mapper<T> {
        T map(ResultSet rows) throws SQLException;
    }
}
