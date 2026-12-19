package com.javachat.server.database;

import com.javachat.shared.json.Json;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Database operations for one local development account. */
public final class ChatRepository {
    private static final int RECENT_MESSAGE_LIMIT = 30;
    private static final String VISIBLE_MESSAGE = """
            AND (m.group_key_version IS NULL AND (cm.left_at IS NULL OR m.created_at <= cm.left_at)
                 OR EXISTS (SELECT 1 FROM public.chat_group_key_envelopes e
                            WHERE e.conversation_id = m.conversation_id
                              AND e.key_version = m.group_key_version AND e.user_id = cm.user_id))
            """;
    private final DatabaseConfig config;
    private final long currentUserId;

    public void registerEncryptionIdentity(String encodedKey) throws SQLException {
        try {
            if (encodedKey.length() > 1024) throw new IllegalArgumentException("Invalid public key length");
            var factory = java.security.KeyFactory.getInstance("RSA");
            var key = factory.generatePublic(new java.security.spec.X509EncodedKeySpec(
                    java.util.Base64.getDecoder().decode(encodedKey)));
            if (!(key instanceof java.security.interfaces.RSAPublicKey rsa)
                    || rsa.getModulus().bitLength() != 3072
                    || !rsa.getPublicExponent().equals(java.math.BigInteger.valueOf(65537))) {
                throw new IllegalArgumentException("Invalid RSA public key");
            }
            encodedKey = java.util.Base64.getEncoder().encodeToString(key.getEncoded());
        } catch (java.security.GeneralSecurityException error) {
            throw new IllegalArgumentException("Invalid RSA public key", error);
        }
        try (Connection connection = config.openConnection()) {
            int accepted = execute(connection, """
                    INSERT INTO public.chat_user_public_keys AS registered (user_id, public_key)
                    VALUES (?, ?)
                    ON CONFLICT (user_id) DO UPDATE SET public_key = EXCLUDED.public_key
                    WHERE registered.public_key = EXCLUDED.public_key
                    """, currentUserId, encodedKey);
            if (accepted != 1) throw new IllegalArgumentException("Another encryption identity is registered");
        }
    }

    public ChatRepository(DatabaseConfig config, long currentUserId) {
        this.config = config;
        this.currentUserId = currentUserId;
    }

    public void updateProfile(String displayName, String avatarUrl, String address,
                              String dateOfBirth, String gender) throws SQLException {
        String name = displayName.strip();
        if (name.isEmpty() || name.length() > 100)
            throw new IllegalArgumentException("Họ và tên phải có từ 1 đến 100 ký tự.");
        if (address != null && address.length() > 255)
            throw new IllegalArgumentException("Địa chỉ không được vượt quá 255 ký tự.");
        if (avatarUrl != null && !(avatarUrl.length() <= 2048 && avatarUrl.matches("(?i)https?://[^\\s]+"))
                && com.javachat.shared.model.AvatarImage.decode(avatarUrl) == null)
            throw new IllegalArgumentException("Ảnh đại diện không hợp lệ.");
        if (gender != null && !Set.of("MALE", "FEMALE", "OTHER").contains(gender))
            throw new IllegalArgumentException("Giới tính không hợp lệ.");
        LocalDate birth = null;
        if (dateOfBirth != null) {
            try {
                birth = LocalDate.parse(dateOfBirth);
            } catch (java.time.format.DateTimeParseException error) {
                throw new IllegalArgumentException("Ngày sinh không hợp lệ.");
            }
            if (birth.isAfter(LocalDate.now()) || birth.getYear() < 1)
                throw new IllegalArgumentException("Ngày sinh không hợp lệ.");
        }
        try (Connection connection = config.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE public.users SET display_name = ?, avatar_url = ?, address = ?,
                         date_of_birth = ?, gender = ?
                     WHERE id = ? AND status = 'ACTIVE'
                     """)) {
            statement.setString(1, name);
            statement.setString(2, avatarUrl);
            statement.setString(3, address);
            statement.setObject(4, birth);
            statement.setString(5, gender);
            statement.setLong(6, currentUserId);
            if (statement.executeUpdate() != 1) throw new IllegalArgumentException("Tài khoản không khả dụng.");
        }
    }

    public Map<String, Object> snapshot() throws SQLException {
        return snapshot(false);
    }

    public Map<String, Object> snapshot(boolean directOnly) throws SQLException {
        try (Connection connection = config.openConnection()) {
            connection.setReadOnly(true);
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            connection.setAutoCommit(false);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("currentUserId", currentUserId);
            result.put("users", rows(connection, """
                    SELECT id, username, email, display_name, avatar_url, address,
                           date_of_birth, gender, role, status, created_at, updated_at
                    FROM public.users WHERE status <> 'DELETED' ORDER BY id
                    """));
            result.put("friendships", rows(connection, """
                    SELECT id, requester_id, addressee_id, status, created_at, responded_at
                    FROM public.friendships
                    WHERE requester_id = ? OR addressee_id = ? ORDER BY id
                    """, currentUserId, currentUserId));
            String mine = """
                    SELECT conversation_id FROM public.conversation_members
                    WHERE user_id = ? AND (left_at IS NULL OR conversation_id IN
                        (SELECT conversation_id FROM public.group_details))
                    """;
            String direct = directOnly
                    ? " AND conversation_id IN (SELECT id FROM public.conversations WHERE type = 'DIRECT')" : "";
            String directMessages = directOnly
                    ? " AND m.conversation_id IN (SELECT id FROM public.conversations WHERE type = 'DIRECT') " : "";
            mine += direct;
            result.put("conversations", rows(connection,
                    "SELECT id, type, created_by, created_at, updated_at FROM public.conversations "
                            + "WHERE id IN (" + mine + ") ORDER BY updated_at DESC", currentUserId));
            result.put("members", rows(connection,
                    "SELECT conversation_id, user_id, member_role, joined_at, left_at, last_read_at, cleared_through_message_id, "
                            + "to_jsonb(cm)->>'nickname' AS nickname "
                            + "FROM public.conversation_members cm WHERE conversation_id IN (" + mine + ") "
                            + "ORDER BY conversation_id, joined_at", currentUserId));
            result.put("hiddenMessageIds", rows(connection,
                    "SELECT h.message_id, m.conversation_id FROM public.message_hidden_for_users h "
                            + "JOIN public.messages m ON m.id = h.message_id WHERE h.user_id = ?" + directMessages, currentUserId));
            result.put("recalledMessageIds", rows(connection,
                    "SELECT id FROM public.messages WHERE status = 'DELETED' AND conversation_id IN ("
                            + mine + ")", currentUserId));
            result.put("groups", rows(connection,
                    "SELECT conversation_id, owner_id, name, avatar_url, description, created_at "
                            + "FROM public.group_details WHERE conversation_id IN (" + mine + ") "
                            + "ORDER BY conversation_id", currentUserId));
            List<Map<String, Object>> recentMessages = rows(connection, """
                    SELECT id, conversation_id, sender_id, reply_to_id, content, message_type,
                           status, created_at, edited_at, group_key_version, encryption_nonce
                    FROM (
                        SELECT m.*, ROW_NUMBER() OVER (
                            PARTITION BY m.conversation_id ORDER BY m.created_at DESC, m.id DESC
                        ) AS page_row
                        FROM public.messages m JOIN public.conversation_members cm
                            ON cm.conversation_id = m.conversation_id
                        WHERE cm.user_id = ? AND m.id > cm.cleared_through_message_id
                          AND NOT EXISTS (SELECT 1 FROM public.message_hidden_for_users h
                              WHERE h.message_id = m.id AND h.user_id = cm.user_id)
                    """ + directMessages + VISIBLE_MESSAGE + """
                    ) recent
                    WHERE page_row <= ? ORDER BY created_at, id
                    """, currentUserId, RECENT_MESSAGE_LIMIT);
            result.put("messages", recentMessages);
            result.put("attachments", attachmentsForMessages(connection, recentMessages));
            result.put("messageCounts", rows(connection, """
                    SELECT m.conversation_id, COUNT(*) AS message_count
                    FROM public.messages m JOIN public.conversation_members cm
                      ON cm.conversation_id = m.conversation_id
                    WHERE cm.user_id = ?
                      AND m.id > cm.cleared_through_message_id
                      AND NOT EXISTS (SELECT 1 FROM public.message_hidden_for_users h
                          WHERE h.message_id = m.id AND h.user_id = cm.user_id)
                    """ + directMessages + VISIBLE_MESSAGE + """
                    GROUP BY m.conversation_id
                    """, currentUserId));
            result.put("unreadCounts", rows(connection, """
                    SELECT m.conversation_id, COUNT(*) AS unread_count
                    FROM public.messages m
                    JOIN public.conversation_members cm ON cm.conversation_id = m.conversation_id
                    WHERE cm.user_id = ? AND cm.left_at IS NULL
                      AND m.id > cm.cleared_through_message_id
                      AND NOT EXISTS (SELECT 1 FROM public.message_hidden_for_users h
                          WHERE h.message_id = m.id AND h.user_id = cm.user_id)
                      AND m.sender_id IS NOT NULL AND m.sender_id <> ?
                      AND (cm.last_read_at IS NULL OR m.created_at > cm.last_read_at)
                    """ + directMessages + VISIBLE_MESSAGE + """
                    GROUP BY m.conversation_id
                    """, currentUserId, currentUserId));
            connection.commit();
            return result;
        }
    }

    public Map<String, Object> messageHistory(long conversationId, Long beforeId, int limit) throws SQLException {
        if (conversationId <= 0 || limit < 1 || limit > 100 || beforeId != null && beforeId <= 0)
            throw new IllegalArgumentException("Invalid history request");
        try (Connection connection = config.openConnection()) {
            connection.setReadOnly(true);
            if (rows(connection, """
                    SELECT 1 FROM public.conversation_members cm
                    JOIN public.conversations c ON c.id = cm.conversation_id
                    WHERE cm.conversation_id = ? AND cm.user_id = ?
                      AND (cm.left_at IS NULL OR c.type = 'GROUP')
                    """, conversationId, currentUserId).isEmpty())
                throw new IllegalArgumentException("Conversation unavailable");
            if (beforeId != null && rows(connection,
                    "SELECT id FROM public.messages WHERE id = ? AND conversation_id = ?",
                    beforeId, conversationId).isEmpty())
                throw new IllegalArgumentException("History cursor is outside this conversation");
            String cursor = beforeId == null ? "" : """
                    AND (created_at, id) < (
                        SELECT created_at, id FROM public.messages
                        WHERE id = ? AND conversation_id = ?
                    )
                    """;
            String sql = """
                    SELECT m.id, m.conversation_id, m.sender_id, m.reply_to_id, m.content, m.message_type,
                           m.status, m.created_at, m.edited_at, m.group_key_version, m.encryption_nonce
                    FROM public.messages m JOIN public.conversation_members cm
                        ON cm.conversation_id = m.conversation_id
                    WHERE m.conversation_id = ? AND cm.user_id = ? AND m.id > cm.cleared_through_message_id
                      AND NOT EXISTS (SELECT 1 FROM public.message_hidden_for_users h
                          WHERE h.message_id = m.id AND h.user_id = cm.user_id)
                    """ + VISIBLE_MESSAGE + cursor + " ORDER BY m.created_at DESC, m.id DESC LIMIT ?";
            List<Map<String, Object>> descending = beforeId == null
                    ? rows(connection, sql, conversationId, currentUserId, limit + 1)
                    : rows(connection, sql, conversationId, currentUserId,
                            beforeId, conversationId, limit + 1);
            boolean hasMore = descending.size() > limit;
            if (hasMore) descending.removeLast();
            java.util.Collections.reverse(descending);
            Map<String, Object> page = new LinkedHashMap<>();
            page.put("messages", descending);
            page.put("attachments", attachmentsForMessages(connection, descending));
            page.put("hasMore", hasMore);
            page.put("nextBeforeMessageId", hasMore ? descending.getFirst().get("id") : null);
            return page;
        }
    }

    public void clearHistory(long conversationId) throws SQLException {
        try (Connection connection = config.openConnection()) {
            if (execute(connection, """
                    UPDATE public.conversation_members cm
                    SET cleared_through_message_id = GREATEST(cm.cleared_through_message_id,
                        COALESCE((SELECT MAX(id) FROM public.messages WHERE conversation_id = ?), 0)),
                        last_read_at = CURRENT_TIMESTAMP(3)
                    WHERE cm.conversation_id = ? AND cm.user_id = ? AND cm.left_at IS NULL
                    """, conversationId, conversationId, currentUserId) != 1)
                throw new IllegalArgumentException("Conversation unavailable");
        }
    }

    /** Mark only messages through a message the client actually displayed. */
    public ReadUpdate markConversationRead(long conversationId, long messageId) throws SQLException {
        if (conversationId <= 0 || messageId <= 0)
            throw new IllegalArgumentException("Invalid conversation or message");
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                List<Map<String, Object>> visible = rows(connection, """
                        SELECT m.created_at FROM public.messages m
                        JOIN public.conversation_members cm ON cm.conversation_id = m.conversation_id
                        WHERE m.id = ? AND m.conversation_id = ? AND cm.user_id = ?
                          AND cm.left_at IS NULL AND m.id > cm.cleared_through_message_id
                          AND NOT EXISTS (SELECT 1 FROM public.message_hidden_for_users h
                              WHERE h.message_id = m.id AND h.user_id = cm.user_id)
                        """ + VISIBLE_MESSAGE, messageId, conversationId, currentUserId);
                if (visible.isEmpty()) throw new IllegalArgumentException("Message is unavailable");
                Instant watermark = Instant.parse((String) visible.getFirst().get("created_at"));
                java.sql.Timestamp timestamp = java.sql.Timestamp.from(watermark);
                boolean changed = execute(connection, """
                        UPDATE public.conversation_members SET last_read_at = ?
                        WHERE conversation_id = ? AND user_id = ? AND left_at IS NULL
                          AND (last_read_at IS NULL OR last_read_at < ?)
                        """, timestamp, conversationId, currentUserId, timestamp) == 1;
                if (changed) execute(connection, """
                        INSERT INTO public.message_reads (message_id, user_id, read_at)
                        SELECT m.id, ?, CURRENT_TIMESTAMP(3)
                        FROM public.messages m
                        JOIN public.conversation_members cm ON cm.conversation_id = m.conversation_id
                        WHERE m.conversation_id = ? AND cm.user_id = ?
                          AND (m.created_at, m.id) <= (?, ?)
                          AND m.id > cm.cleared_through_message_id
                          AND m.sender_id IS NOT NULL AND m.sender_id <> ?
                          AND NOT EXISTS (SELECT 1 FROM public.message_hidden_for_users h
                              WHERE h.message_id = m.id AND h.user_id = cm.user_id)
                        """ + VISIBLE_MESSAGE + " ON CONFLICT (message_id, user_id) DO NOTHING",
                        currentUserId, conversationId, currentUserId, timestamp, messageId, currentUserId);
                int unreadCount = ((Number) rows(connection, """
                        SELECT COUNT(*) AS unread_count FROM public.messages m
                        JOIN public.conversation_members cm ON cm.conversation_id = m.conversation_id
                        WHERE m.conversation_id = ? AND cm.user_id = ? AND cm.left_at IS NULL
                          AND m.id > cm.cleared_through_message_id
                          AND m.sender_id IS NOT NULL AND m.sender_id <> ?
                          AND (cm.last_read_at IS NULL OR m.created_at > cm.last_read_at)
                          AND NOT EXISTS (SELECT 1 FROM public.message_hidden_for_users h
                              WHERE h.message_id = m.id AND h.user_id = cm.user_id)
                        """ + VISIBLE_MESSAGE, conversationId, currentUserId, currentUserId)
                        .getFirst().get("unread_count")).intValue();
                if (changed) rows(connection, "SELECT pg_notify('chat_read_events', ?)",
                        Json.stringify(Map.of("conversationId", conversationId, "userId", currentUserId,
                                "messageId", messageId, "lastReadAt", watermark.toString(),
                                "unreadCount", unreadCount)));
                Set<Long> recipients = changed ? conversationMemberIds(connection, conversationId) : Set.of();
                connection.commit();
                return new ReadUpdate(conversationId, currentUserId, messageId, watermark,
                        unreadCount, changed, recipients);
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public record ReadUpdate(long conversationId, long userId, long messageId, Instant lastReadAt,
                             int unreadCount, boolean changed, Set<Long> recipients) { }

    public void hideMessages(long conversationId, List<Long> messageIds) throws SQLException {
        List<Long> ids = checkedMessageIds(messageIds);
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                requireMember(connection, conversationId);
                validateMessages(connection, conversationId, ids, false);
                for (long id : ids) execute(connection, """
                        INSERT INTO public.message_hidden_for_users (user_id, message_id)
                        VALUES (?, ?) ON CONFLICT (user_id, message_id) DO NOTHING
                        """, currentUserId, id);
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public Set<Long> recallMessages(long conversationId, List<Long> messageIds) throws SQLException {
        List<Long> ids = checkedMessageIds(messageIds);
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                requireMember(connection, conversationId);
                validateMessages(connection, conversationId, ids, true);
                for (long id : ids) {
                    execute(connection, """
                            UPDATE public.messages SET status = 'DELETED', content = '',
                                edited_at = CURRENT_TIMESTAMP(3) WHERE id = ?
                            """, id);
                    execute(connection, "DELETE FROM public.message_attachments WHERE message_id = ?", id);
                }
                Set<Long> recipients = conversationMemberIds(connection, conversationId);
                connection.commit();
                return recipients;
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    private static List<Long> checkedMessageIds(List<Long> messageIds) {
        if (messageIds == null || messageIds.isEmpty() || messageIds.size() > 100
                || messageIds.stream().anyMatch(id -> id == null || id <= 0)
                || messageIds.stream().distinct().count() != messageIds.size())
            throw new IllegalArgumentException("Select 1 to 100 distinct messages");
        return messageIds;
    }

    private void validateMessages(Connection connection, long conversationId,
                                  List<Long> ids, boolean ownOnly) throws SQLException {
        String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        Object[] parameters = new Object[ids.size() + 1];
        parameters[0] = conversationId;
        for (int index = 0; index < ids.size(); index++) parameters[index + 1] = ids.get(index);
        var found = rows(connection, "SELECT id, sender_id, status FROM public.messages "
                + "WHERE conversation_id = ? AND id IN (" + placeholders + ") FOR UPDATE", parameters);
        if (found.size() != ids.size() || ownOnly && found.stream().anyMatch(row ->
                row.get("sender_id") == null
                        || ((Number) row.get("sender_id")).longValue() != currentUserId
                        || "DELETED".equals(row.get("status"))))
            throw new IllegalArgumentException("Message unavailable");
    }

    private static List<Map<String, Object>> attachmentsForMessages(Connection connection,
                                                                     List<Map<String, Object>> messages)
            throws SQLException {
        Object[] ids = messages.stream().filter(message -> !"DELETED".equals(message.get("status")))
                .map(message -> message.get("id")).toArray();
        if (ids.length == 0) return List.of();
        String placeholders = String.join(",", java.util.Collections.nCopies(ids.length, "?"));
        return rows(connection, "SELECT id, message_id, file_name, file_url, mime_type, file_size "
                + "FROM public.message_attachments WHERE message_id IN (" + placeholders + ") ORDER BY id", ids);
    }

    public List<Long> onlineFriendIds(Set<Long> onlineUserIds) throws SQLException {
        if (onlineUserIds.isEmpty()) return List.of();
        try (Connection connection = config.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT CASE WHEN requester_id = ? THEN addressee_id ELSE requester_id END AS friend_id
                     FROM public.friendships
                     WHERE status = 'ACCEPTED' AND (requester_id = ? OR addressee_id = ?)
                     ORDER BY friend_id
                     """)) {
            statement.setLong(1, currentUserId);
            statement.setLong(2, currentUserId);
            statement.setLong(3, currentUserId);
            List<Long> result = new ArrayList<>();
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    long friendId = rows.getLong(1);
                    if (onlineUserIds.contains(friendId)) result.add(friendId);
                }
            }
            return result;
        }
    }

    public record SentMessage(Map<String, Object> message, Map<String, Object> event,
                              Set<Long> recipients) { }

    public SentMessage sendMessage(long conversationId, Long replyToId, String content, UUID requestId) throws SQLException {
        return sendMessage(conversationId, replyToId, content, requestId, null, null);
    }

    public SentMessage sendMessage(long conversationId, Long replyToId, String content, UUID requestId,
                                   Long keyVersion, String nonce) throws SQLException {
        if (content == null || content.isBlank() || content.length() > (keyVersion == null ? 10000 : 54000))
            throw new IllegalArgumentException("Message must contain 1 to 10000 characters");
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                var group = rows(connection, """
                        SELECT key_version FROM public.group_details WHERE conversation_id = ? FOR UPDATE
                        """, conversationId);
                requireMember(connection, conversationId);
                if (requestId != null) {
                    lockRequest(connection, requestId);
                    var existing = rows(connection, """
                            SELECT id, conversation_id, sender_id, reply_to_id, content, created_at,
                                   message_type, status, edited_at, group_key_version, encryption_nonce
                            FROM public.messages WHERE sender_id = ? AND client_request_id = ?
                            """, currentUserId, requestId);
                    if (!existing.isEmpty()) {
                        var message = existing.getFirst();
                        if (((Number) message.get("conversation_id")).longValue() != conversationId)
                            throw new IllegalArgumentException("Request ID belongs to another conversation");
                        connection.commit();
                        return new SentMessage(message, Map.of(), Set.of());
                    }
                }
                requireDirectNotBlocked(connection, conversationId);
                long activeVersion = group.isEmpty() ? 0 : ((Number) group.getFirst().get("key_version")).longValue();
                if (!group.isEmpty() ? activeVersion == 0 || keyVersion == null || keyVersion != activeVersion
                        : keyVersion != null || nonce != null)
                    throw new IllegalArgumentException("Message must use the current group key");
                if (activeVersion > 0 && needsRekey(connection, conversationId, activeVersion))
                    throw new IllegalArgumentException("Group membership changed. Refresh the group key and retry.");
                if (keyVersion != null && (nonce == null || nonce.length() != 16
                        || java.util.Base64.getDecoder().decode(nonce).length != 12
                        || java.util.Base64.getDecoder().decode(content).length <= 16))
                    throw new IllegalArgumentException("Invalid encrypted message");
                if (replyToId != null && rows(connection,
                        "SELECT id FROM public.messages WHERE id = ? AND conversation_id = ?",
                        replyToId, conversationId).isEmpty())
                    throw new IllegalArgumentException("Reply target is outside this conversation");
                Map<String, Object> message = rows(connection, """
                        INSERT INTO public.messages (conversation_id, sender_id, reply_to_id, content, client_request_id,
                                                     group_key_version, encryption_nonce)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                            RETURNING id, conversation_id, sender_id, reply_to_id, content,
                                      message_type, status, created_at, edited_at, group_key_version, encryption_nonce
                        """, conversationId, currentUserId, replyToId, content.strip(), requestId,
                        keyVersion, nonce).getFirst();
                execute(connection, "UPDATE public.conversations SET updated_at = CURRENT_TIMESTAMP(3) WHERE id = ?",
                        conversationId);
                Set<Long> recipients = conversationMemberIds(connection, conversationId);
                connection.commit();
                return new SentMessage(message, messagePayload(message), recipients);
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    private static Map<String, Object> messagePayload(Map<String, Object> row) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("id", row.get("id"));
        event.put("conversationId", row.get("conversation_id"));
        event.put("senderId", row.get("sender_id"));
        event.put("replyToId", row.get("reply_to_id"));
        event.put("messageType", row.get("message_type"));
        event.put("content", row.get("content"));
        event.put("groupKeyVersion", row.get("group_key_version"));
        event.put("encryptionNonce", row.get("encryption_nonce"));
        event.put("status", row.get("status"));
        event.put("createdAt", row.get("created_at"));
        event.put("editedAt", row.get("edited_at"));
        event.put("attachments", List.of());
        return event;
    }

    public void requestFriend(long addresseeId) throws SQLException {
        if (addresseeId == currentUserId) throw new IllegalArgumentException("Cannot add yourself");
        try (Connection connection = config.openConnection()) {
            requireAvailableUser(connection, addresseeId);
            var existing = rows(connection, """
                    SELECT status FROM public.friendships
                    WHERE user_a_id = ? AND user_b_id = ?
                    """, Math.min(currentUserId, addresseeId), Math.max(currentUserId, addresseeId));
            if (!existing.isEmpty()) {
                String status = String.valueOf(existing.getFirst().get("status"));
                throw new IllegalArgumentException("ACCEPTED".equals(status)
                        ? "Hai tài khoản đã là bạn bè." : "Đã có lời mời kết bạn đang chờ.");
            }
            execute(connection, """
                    INSERT INTO public.friendships (requester_id, addressee_id)
                    VALUES (?, ?)
                    """, currentUserId, addresseeId);
        }
    }

    public void removeFriend(long otherUserId) throws SQLException {
        if (otherUserId <= 0 || otherUserId == currentUserId)
            throw new IllegalArgumentException("Friend unavailable");
        try (Connection connection = config.openConnection()) {
            int removed = execute(connection, """
                    DELETE FROM public.friendships
                    WHERE status = 'ACCEPTED' AND
                        ((requester_id = ? AND addressee_id = ?)
                         OR (requester_id = ? AND addressee_id = ?))
                    """, currentUserId, otherUserId, otherUserId, currentUserId);
            if (removed != 1) throw new IllegalArgumentException("Friend unavailable");
        }
    }

    public void blockUser(long otherUserId) throws SQLException {
        if (otherUserId <= 0 || otherUserId == currentUserId)
            throw new IllegalArgumentException("User unavailable");
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                lockDirectPair(connection, otherUserId);
                if (rows(connection, """
                        SELECT id FROM public.users
                        WHERE id = ? AND role = 'USER' AND status = 'ACTIVE'
                        """, otherUserId).isEmpty())
                    throw new IllegalArgumentException("User unavailable");
                var existing = rows(connection, """
                        SELECT id, status, requester_id FROM public.friendships
                        WHERE user_a_id = ? AND user_b_id = ? FOR UPDATE
                        """, Math.min(currentUserId, otherUserId),
                        Math.max(currentUserId, otherUserId));
                if (existing.isEmpty()) {
                    execute(connection, """
                            INSERT INTO public.friendships
                                (requester_id, addressee_id, status, responded_at)
                            VALUES (?, ?, 'BLOCKED', CURRENT_TIMESTAMP(3))
                            """, currentUserId, otherUserId);
                } else {
                    var relation = existing.getFirst();
                    if ("BLOCKED".equals(relation.get("status"))) {
                        if (((Number) relation.get("requester_id")).longValue() != currentUserId)
                            throw new IllegalArgumentException("User unavailable");
                    } else {
                        execute(connection, """
                                UPDATE public.friendships
                                SET requester_id = ?, addressee_id = ?, status = 'BLOCKED',
                                    responded_at = CURRENT_TIMESTAMP(3)
                                WHERE id = ?
                                """, currentUserId, otherUserId, relation.get("id"));
                    }
                }
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public void unblockUser(long otherUserId) throws SQLException {
        if (otherUserId <= 0 || otherUserId == currentUserId)
            throw new IllegalArgumentException("Blocked user unavailable");
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                lockDirectPair(connection, otherUserId);
                int removed = execute(connection, """
                        DELETE FROM public.friendships
                        WHERE requester_id = ? AND addressee_id = ? AND status = 'BLOCKED'
                        """, currentUserId, otherUserId);
                if (removed != 1) throw new IllegalArgumentException("Blocked user unavailable");
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public long respondFriend(long friendshipId, boolean accept) throws SQLException {
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                List<Map<String, Object>> found = rows(connection, """
                        SELECT requester_id FROM public.friendships
                        WHERE id = ? AND addressee_id = ? AND status = 'PENDING' FOR UPDATE
                        """, friendshipId, currentUserId);
                if (found.isEmpty()) throw new IllegalArgumentException("Friend request unavailable");
                long requesterId = ((Number) found.get(0).get("requester_id")).longValue();
                if (accept) {
                    execute(connection, """
                            UPDATE public.friendships SET status = 'ACCEPTED',
                                responded_at = CURRENT_TIMESTAMP(3) WHERE id = ?
                            """, friendshipId);
                    ensureDirect(connection, requesterId);
                } else {
                    execute(connection, "DELETE FROM public.friendships WHERE id = ?", friendshipId);
                }
                connection.commit();
                return requesterId;
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public long openDirect(long otherUserId) throws SQLException {
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                requireAvailableUser(connection, otherUserId);
                long id = ensureDirect(connection, otherUserId);
                connection.commit();
                return id;
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    private long ensureDirect(Connection connection, long otherUserId) throws SQLException {
        lockDirectPair(connection, otherUserId);
        requireAvailableUser(connection, otherUserId);
        var existing = rows(connection, """
                SELECT c.id FROM public.conversations c
                JOIN public.conversation_members a ON a.conversation_id = c.id
                JOIN public.conversation_members b ON b.conversation_id = c.id
                WHERE c.type = 'DIRECT' AND a.user_id = ? AND b.user_id = ?
                  AND a.left_at IS NULL AND b.left_at IS NULL
                ORDER BY c.id LIMIT 1
                """, currentUserId, otherUserId);
        if (!existing.isEmpty()) return ((Number) existing.getFirst().get("id")).longValue();
        long id = insertId(connection, """
                INSERT INTO public.conversations (type, created_by) VALUES ('DIRECT', ?) RETURNING id
                """, currentUserId);
        execute(connection, """
                INSERT INTO public.conversation_members (conversation_id, user_id)
                VALUES (?, ?), (?, ?)
                """, id, currentUserId, id, otherUserId);
        return id;
    }

    private void lockDirectPair(Connection connection, long otherUserId) throws SQLException {
        rows(connection, "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                "direct:" + Math.min(currentUserId, otherUserId) + ":" + Math.max(currentUserId, otherUserId));
    }

    private void requireDirectNotBlocked(Connection connection, long conversationId) throws SQLException {
        var peers = rows(connection, """
                SELECT cm.user_id FROM public.conversations c
                JOIN public.conversation_members cm ON cm.conversation_id = c.id
                WHERE c.id = ? AND c.type = 'DIRECT' AND cm.user_id <> ?
                  AND cm.left_at IS NULL LIMIT 1
                """, conversationId, currentUserId);
        if (peers.isEmpty()) return;
        long otherUserId = ((Number) peers.getFirst().get("user_id")).longValue();
        lockDirectPair(connection, otherUserId);
        if (!rows(connection, """
                SELECT id FROM public.friendships
                WHERE user_a_id = ? AND user_b_id = ? AND status = 'BLOCKED'
                """, Math.min(currentUserId, otherUserId),
                Math.max(currentUserId, otherUserId)).isEmpty())
            throw new IllegalArgumentException("Conversation blocked");
    }

    private void requireAvailableUser(Connection connection, long userId) throws SQLException {
        if (userId == currentUserId || rows(connection, """
                SELECT id FROM public.users WHERE id = ? AND role = 'USER' AND status = 'ACTIVE'
                  AND NOT EXISTS (
                      SELECT 1 FROM public.friendships
                      WHERE user_a_id = ? AND user_b_id = ? AND status = 'BLOCKED'
                  )
                """, userId, Math.min(currentUserId, userId), Math.max(currentUserId, userId)).isEmpty())
            throw new IllegalArgumentException("User unavailable");
    }

    public void reportSpam(long messageId, String details) throws SQLException {
        if (details != null && details.length() > 1000)
            throw new IllegalArgumentException("Report details must be at most 1000 characters");
        try (Connection connection = config.openConnection()) {
            var eligible = rows(connection, """
                    SELECT m.id FROM public.messages m
                    JOIN public.conversation_members cm ON cm.conversation_id = m.conversation_id
                    WHERE m.id = ? AND cm.user_id = ? AND cm.left_at IS NULL
                      AND m.sender_id <> ? AND m.message_type <> 'SYSTEM' AND m.status <> 'DELETED'
                    """, messageId, currentUserId, currentUserId);
            if (eligible.isEmpty()) throw new IllegalArgumentException("Message unavailable for reporting");
            execute(connection, """
                    INSERT INTO public.reports (reporter_id, message_id, reason, details)
                    VALUES (?, ?, 'SPAM', ?) ON CONFLICT (reporter_id, message_id) DO NOTHING
                    """, currentUserId, messageId, details);
        }
    }

    public record CreatedGroup(long id, boolean created) { }

    public CreatedGroup createGroup(String name, String description, List<Long> memberIds, UUID requestId) throws SQLException {
        return createGroup(name, description, memberIds, requestId, null);
    }

    public CreatedGroup createGroup(String name, String description, List<Long> memberIds, UUID requestId,
                                    KeyRotation rotation) throws SQLException {
        if (name == null || name.isBlank() || name.length() > 100)
            throw new IllegalArgumentException("Group name must contain 1 to 100 characters");
        if (memberIds == null || memberIds.stream().distinct().noneMatch(id -> id != currentUserId))
            throw new IllegalArgumentException("Select at least one member");
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                if (requestId != null) {
                    lockRequest(connection, requestId);
                    var existing = rows(connection, """
                            SELECT id FROM public.conversations WHERE created_by = ? AND client_request_id = ?
                            """, currentUserId, requestId);
                    if (!existing.isEmpty()) {
                        connection.commit();
                        return new CreatedGroup(((Number) existing.getFirst().get("id")).longValue(), false);
                    }
                }
                long id = insertId(connection, """
                        INSERT INTO public.conversations (type, created_by, client_request_id)
                        VALUES ('GROUP', ?, ?) RETURNING id
                        """, currentUserId, requestId);
                execute(connection, """
                        INSERT INTO public.group_details (conversation_id, owner_id, name, description)
                        VALUES (?, ?, ?, ?)
                        """, id, currentUserId, name.strip(), description);
                execute(connection, """
                        INSERT INTO public.conversation_members (conversation_id, user_id, member_role)
                        VALUES (?, ?, 'OWNER')
                        """, id, currentUserId);
                for (long memberId : memberIds.stream().distinct().toList()) {
                    if (memberId == currentUserId) continue;
                    requireAvailableUser(connection, memberId);
                    requireFriend(connection, memberId);
                    execute(connection, """
                            INSERT INTO public.conversation_members (conversation_id, user_id)
                            VALUES (?, ?)
                            """, id, memberId);
                }
                rotateGroupKey(connection, id, 0, rotation);
                connection.commit();
                return new CreatedGroup(id, true);
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    private void lockRequest(Connection connection, UUID requestId) throws SQLException {
        rows(connection, "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                currentUserId + ":" + requestId);
    }

    @FunctionalInterface
    private interface GroupEdit {
        void apply(Connection connection) throws SQLException;
    }

    // Use the same group row lock as member removal, including during permission checks.
    private Set<Long> editGroup(long id, GroupEdit edit) throws SQLException {
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                groupVersion(connection, id, true);
                edit.apply(connection);
                var recipients = conversationMemberIds(connection, id);
                connection.commit();
                return recipients;
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public Set<Long> updateGroup(long id, String name, String description, String avatar) throws SQLException {
        if ((name == null && avatar == null) || (name != null && (name.isBlank() || name.length() > 100)))
            throw new IllegalArgumentException("Tên nhóm cần từ 1 đến 100 ký tự.");
        if (avatar != null && !avatar.isEmpty() && com.javachat.shared.model.AvatarImage.decode(avatar) == null)
            throw new IllegalArgumentException("Ảnh nhóm không hợp lệ.");
        return editGroup(id, connection -> {
            if (description == null) requireMember(connection, id);
            else requireGroupAdmin(connection, id);
            if (avatar != null)
                execute(connection, "UPDATE public.group_details SET avatar_url = NULLIF(?, '') WHERE conversation_id = ?",
                        avatar, id);
            if (name != null)
                execute(connection, "UPDATE public.group_details SET name = ?, description = COALESCE(?, description) WHERE conversation_id = ?",
                        name.strip(), description, id);
        });
    }

    public Set<Long> setNickname(long id, long userId, String nickname) throws SQLException {
        String value = nickname.strip();
        if (value.length() > 50 || value.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Biệt danh tối đa 50 ký tự, không xuống dòng.");
        return editGroup(id, connection -> {
            requireMember(connection, id);
            if (execute(connection, """
                    UPDATE public.conversation_members SET nickname = NULLIF(?, '')
                    WHERE conversation_id = ? AND user_id = ? AND left_at IS NULL
                    """, value, id, userId) != 1)
                throw new IllegalArgumentException("Thành viên không còn trong nhóm.");
        });
    }

    public record KeyRotation(long expectedVersion, Map<Long, String> envelopes) { }
    public record MembershipChange(Set<Long> recipients, String groupName) { }

    private void requireFriend(Connection connection, long userId) throws SQLException {
        if (rows(connection, """
                SELECT id FROM public.friendships
                WHERE user_a_id = LEAST(CAST(? AS BIGINT), CAST(? AS BIGINT))
                  AND user_b_id = GREATEST(CAST(? AS BIGINT), CAST(? AS BIGINT))
                  AND status = 'ACCEPTED' FOR SHARE
                """, currentUserId, userId, currentUserId, userId).isEmpty())
            throw new IllegalArgumentException("Chỉ có thể mời bạn bè vào nhóm.");
    }

    private static boolean needsRekey(Connection connection, long conversationId, long version) throws SQLException {
        return version > 0 && !rows(connection, """
                SELECT 1 FROM public.chat_group_key_envelopes e
                WHERE e.conversation_id = ? AND e.key_version = ?
                  AND NOT EXISTS (SELECT 1 FROM public.conversation_members cm
                      WHERE cm.conversation_id = e.conversation_id AND cm.user_id = e.user_id
                        AND cm.left_at IS NULL)
                LIMIT 1
                """, conversationId, version).isEmpty();
    }

    private MembershipChange membershipNotice(Connection connection, long conversationId, long target,
                                               String action) throws SQLException {
        var actorName = rows(connection, "SELECT display_name FROM public.users WHERE id = ?", currentUserId)
                .getFirst().get("display_name");
        var targetName = rows(connection, "SELECT display_name FROM public.users WHERE id = ?", target)
                .getFirst().get("display_name");
        String message = switch (action) {
            case "ADD" -> actorName + " đã thêm " + targetName + " vào nhóm.";
            case "REMOVE" -> actorName + " đã xóa " + targetName + " khỏi nhóm.";
            default -> actorName + " đã rời khỏi nhóm.";
        };
        execute(connection, """
                INSERT INTO public.messages (conversation_id, message_type, content)
                VALUES (?, 'SYSTEM', ?)
                """, conversationId, message);
        execute(connection, "UPDATE public.conversations SET updated_at = CURRENT_TIMESTAMP(3) WHERE id = ?",
                conversationId);
        return membershipChange(connection, conversationId, target);
    }

    private MembershipChange membershipChange(Connection connection, long conversationId, long target)
            throws SQLException {
        var recipients = new java.util.HashSet<>(conversationMemberIds(connection, conversationId));
        recipients.add(target);
        String groupName = (String) rows(connection,
                "SELECT name FROM public.group_details WHERE conversation_id = ?", conversationId)
                .getFirst().get("name");
        return new MembershipChange(Set.copyOf(recipients), groupName);
    }

    public List<Map<String, Object>> initialGroupKeyRecipients(List<Long> memberIds) throws SQLException {
        if (memberIds.size() > 500) throw new IllegalArgumentException("Too many group members");
        Set<Long> ids = new java.util.LinkedHashSet<>(memberIds);
        ids.add(currentUserId);
        try (Connection connection = config.openConnection()) {
            String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
            var result = rows(connection, """
                    SELECT u.id AS user_id, k.public_key FROM public.users u
                    LEFT JOIN public.chat_user_public_keys k ON k.user_id = u.id
                    WHERE u.role = 'USER' AND u.status = 'ACTIVE' AND u.id IN (
                    """ + placeholders + ") ORDER BY u.id", ids.toArray());
            if (result.size() != ids.size()) throw new IllegalArgumentException("Group member unavailable");
            return result;
        }
    }

    public Map<String, Object> groupKeyState(long conversationId) throws SQLException {
        try (Connection connection = config.openConnection()) {
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            connection.setAutoCommit(false);
            long version = groupVersion(connection, conversationId, false);
            var envelopes = rows(connection, """
                    SELECT key_version, wrapped_key FROM public.chat_group_key_envelopes
                    WHERE conversation_id = ? AND user_id = ? ORDER BY key_version
                    """, conversationId, currentUserId);
            if (envelopes.isEmpty()) requireMember(connection, conversationId);
            boolean rekeyRequired = needsRekey(connection, conversationId, version);
            connection.commit();
            return Map.of("keyVersion", version, "envelopes", envelopes,
                    "rekeyRequired", rekeyRequired);
        }
    }

    public Map<String, Object> groupKeyRecipients(long conversationId, Long addedUserId) throws SQLException {
        try (Connection connection = config.openConnection()) {
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            connection.setAutoCommit(false);
            long version = groupVersion(connection, conversationId, false);
            if (addedUserId == null && needsRekey(connection, conversationId, version)) {
                requireMember(connection, conversationId);
            } else {
                requireGroupAdmin(connection, conversationId);
            }
            if (addedUserId != null) requireFriend(connection, addedUserId);
            var recipients = rows(connection, """
                    SELECT u.id AS user_id, k.public_key FROM public.users u
                    LEFT JOIN public.chat_user_public_keys k ON k.user_id = u.id
                    WHERE u.id IN (
                        SELECT user_id FROM public.conversation_members
                        WHERE conversation_id = ? AND left_at IS NULL
                    ) OR u.id = CAST(? AS BIGINT)
                    ORDER BY u.id
                    """, conversationId, addedUserId);
            connection.commit();
            return Map.of("keyVersion", version, "recipients", recipients);
        }
    }

    public void initializeGroupKey(long conversationId, KeyRotation rotation) throws SQLException {
        if (rotation == null) throw new IllegalArgumentException("A group key is required");
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                long version = groupVersion(connection, conversationId, true);
                if (version == 0) requireGroupAdmin(connection, conversationId);
                else if (needsRekey(connection, conversationId, version)) requireMember(connection, conversationId);
                else throw new IllegalArgumentException("The current group key is already active");
                rotateGroupKey(connection, conversationId, version, rotation);
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    private static long groupVersion(Connection connection, long conversationId, boolean lock)
            throws SQLException {
        var found = rows(connection, "SELECT key_version FROM public.group_details WHERE conversation_id = ?"
                + (lock ? " FOR UPDATE" : ""), conversationId);
        if (found.isEmpty()) throw new IllegalArgumentException("Group unavailable");
        return ((Number) found.getFirst().get("key_version")).longValue();
    }

    private static void rotateGroupKey(Connection connection, long conversationId, long version,
                                       KeyRotation rotation) throws SQLException {
        if (rotation == null && version == 0) return;
        if (rotation == null || rotation.expectedVersion() != version)
            throw new IllegalArgumentException("Group key has changed. Reload the group and retry.");
        var envelopes = rotation.envelopes();
        if (envelopes == null || !envelopes.keySet().equals(conversationMemberIds(connection, conversationId)))
            throw new IllegalArgumentException("Group key recipients must match the active members");
        long next = Math.incrementExact(version);
        execute(connection, """
                INSERT INTO public.chat_group_key_versions (conversation_id, key_version) VALUES (?, ?)
                """, conversationId, next);
        for (var envelope : envelopes.entrySet()) {
            String wrapped = envelope.getValue();
            if (wrapped == null || wrapped.length() != 512
                    || java.util.Base64.getDecoder().decode(wrapped).length != 384)
                throw new IllegalArgumentException("Invalid wrapped group key");
            execute(connection, """
                    INSERT INTO public.chat_group_key_envelopes
                        (conversation_id, key_version, user_id, wrapped_key) VALUES (?, ?, ?, ?)
                    """, conversationId, next, envelope.getKey(), wrapped);
        }
        execute(connection, "UPDATE public.group_details SET key_version = ? WHERE conversation_id = ?",
                next, conversationId);
    }

    public void addGroupMember(long conversationId, long userId) throws SQLException {
        addGroupMember(conversationId, userId, null);
    }

    public MembershipChange addGroupMember(long conversationId, long userId, KeyRotation rotation) throws SQLException {
        if (userId == currentUserId) throw new IllegalArgumentException("You are already in this group");
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                long version = groupVersion(connection, conversationId, true);
                requireGroupAdmin(connection, conversationId);
                requireFriend(connection, userId);
                if (rows(connection, """
                        SELECT id FROM public.users WHERE id = ? AND role = 'USER' AND status = 'ACTIVE'
                        """, userId).isEmpty()) throw new IllegalArgumentException("Group member unavailable");
                int updated = execute(connection, """
                        UPDATE public.conversation_members
                        SET member_role = 'MEMBER', joined_at = CURRENT_TIMESTAMP(3), left_at = NULL,
                            last_read_at = NULL
                        WHERE conversation_id = ? AND user_id = ? AND left_at IS NOT NULL
                        """, conversationId, userId);
                if (updated == 1 && !rows(connection, """
                        SELECT 1 FROM information_schema.columns WHERE table_schema = 'public'
                        AND table_name = 'conversation_members' AND column_name = 'nickname'
                        """).isEmpty()) {
                    execute(connection, "UPDATE public.conversation_members SET nickname = NULL WHERE conversation_id = ? AND user_id = ?",
                            conversationId, userId);
                }
                if (updated == 0) {
                    if (!rows(connection, """
                            SELECT user_id FROM public.conversation_members
                            WHERE conversation_id = ? AND user_id = ? AND left_at IS NULL
                            """, conversationId, userId).isEmpty())
                        throw new IllegalArgumentException("User is already a group member");
                    execute(connection, """
                            INSERT INTO public.conversation_members (conversation_id, user_id)
                            VALUES (?, ?)
                            """, conversationId, userId);
                }
                rotateGroupKey(connection, conversationId, version, rotation);
                MembershipChange change = membershipNotice(connection, conversationId, userId, "ADD");
                connection.commit();
                return change;
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public void removeGroupMember(long conversationId, long userId) throws SQLException {
        removeGroupMember(conversationId, userId, null);
    }

    public MembershipChange removeGroupMember(long conversationId, long userId, KeyRotation rotation) throws SQLException {
        return removeGroupMember(conversationId, userId, rotation, false);
    }

    public MembershipChange removeGroupMember(long conversationId, long userId, KeyRotation rotation,
                                               boolean silent) throws SQLException {
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                long version = groupVersion(connection, conversationId, true);
                boolean leaving = userId == currentUserId;
                if (!leaving) requireGroupAdmin(connection, conversationId);
                int count = execute(connection, """
                        UPDATE public.conversation_members SET left_at = CURRENT_TIMESTAMP(3)
                        WHERE conversation_id = ? AND user_id = ? AND member_role <> 'OWNER'
                          AND left_at IS NULL
                        """, conversationId, userId);
                if (count == 0) throw new IllegalArgumentException(leaving
                        ? "Chủ nhóm không thể rời nhóm." : "Không thể xóa thành viên này.");
                if (!leaving) rotateGroupKey(connection, conversationId, version, rotation);
                MembershipChange change = leaving && silent
                        ? membershipChange(connection, conversationId, userId)
                        : membershipNotice(connection, conversationId, userId, leaving ? "LEAVE" : "REMOVE");
                connection.commit();
                return change;
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public Set<Long> changeGroupRole(long id, long userId, String role) throws SQLException {
        if (!"ADMIN".equals(role) && !"MEMBER".equals(role) && !"OWNER".equals(role))
            throw new IllegalArgumentException("Invalid group role");
        if (userId == currentUserId) throw new IllegalArgumentException("Không thể tự đổi vai trò.");
        return editGroup(id, connection -> {
            requireOwner(connection, id);
            if ("OWNER".equals(role)) {
                if (execute(connection, """
                        UPDATE public.conversation_members SET member_role = 'MEMBER'
                        WHERE conversation_id = ? AND user_id = ? AND member_role = 'OWNER' AND left_at IS NULL
                        """, id, currentUserId) != 1)
                    throw new IllegalArgumentException("Chỉ trưởng nhóm mới được chuyển quyền.");
                execute(connection, "UPDATE public.group_details SET owner_id = ? WHERE conversation_id = ?", userId, id);
            }
            if (execute(connection, """
                    UPDATE public.conversation_members SET member_role = ?
                    WHERE conversation_id = ? AND user_id = ? AND member_role <> 'OWNER' AND left_at IS NULL
                    """, role, id, userId) != 1)
                throw new IllegalArgumentException("Thành viên không còn trong nhóm.");
        });
    }

    private void requireMember(Connection connection, long conversationId) throws SQLException {
        if (rows(connection, """
                SELECT conversation_id FROM public.conversation_members
                WHERE conversation_id = ? AND user_id = ? AND left_at IS NULL
                """, conversationId, currentUserId).isEmpty())
            throw new IllegalArgumentException("Conversation unavailable");
    }

    private void requireOwner(Connection connection, long conversationId) throws SQLException {
        if (rows(connection, """
                SELECT conversation_id FROM public.group_details
                WHERE conversation_id = ? AND owner_id = ?
                """, conversationId, currentUserId).isEmpty())
            throw new IllegalArgumentException("Group unavailable or not owned by you");
    }

    private void requireGroupAdmin(Connection connection, long conversationId) throws SQLException {
        if (rows(connection, """
                SELECT conversation_id FROM public.conversation_members
                WHERE conversation_id = ? AND user_id = ? AND left_at IS NULL
                  AND member_role IN ('OWNER', 'ADMIN')
                """, conversationId, currentUserId).isEmpty())
            throw new IllegalArgumentException("Group admin permission required");
    }

    private static Set<Long> conversationMemberIds(Connection connection, long conversationId) throws SQLException {
            Set<Long> result = new java.util.LinkedHashSet<>();
            for (Map<String, Object> row : rows(connection, """
                    SELECT user_id FROM public.conversation_members
                    WHERE conversation_id = ? AND left_at IS NULL
                    """, conversationId)) result.add(((Number) row.get("user_id")).longValue());
            return Set.copyOf(result);
    }

    private static long insertId(Connection connection, String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = prepare(connection, sql, parameters);
             ResultSet result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("Insert returned no ID");
            return result.getLong(1);
        }
    }

    private static int execute(Connection connection, String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = prepare(connection, sql, parameters)) {
            return statement.executeUpdate();
        }
    }

    private static List<Map<String, Object>> rows(Connection connection, String sql,
                                                   Object... parameters) throws SQLException {
        try (PreparedStatement statement = prepare(connection, sql, parameters);
             ResultSet result = statement.executeQuery()) {
            List<Map<String, Object>> rows = new ArrayList<>();
            ResultSetMetaData meta = result.getMetaData();
            while (result.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    Object value = result.getObject(i);
                    if (value instanceof java.sql.Timestamp timestamp) value = timestamp.toInstant().toString();
                    else if (value instanceof OffsetDateTime dateTime) value = dateTime.toInstant().toString();
                    else if (value instanceof java.sql.Date date) value = date.toLocalDate().toString();
                    else if (value instanceof LocalDate date) value = date.toString();
                    else if (value instanceof Instant instant) value = instant.toString();
                    row.put(meta.getColumnLabel(i), value);
                }
                rows.add(row);
            }
            return rows;
        }
    }

    private static PreparedStatement prepare(Connection connection, String sql,
                                             Object... parameters) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < parameters.length; i++) statement.setObject(i + 1, parameters[i]);
            return statement;
        } catch (SQLException | RuntimeException error) {
            statement.close();
            throw error;
        }
    }
}
