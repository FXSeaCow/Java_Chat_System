package com.javachat.server.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Queries available only through role-checked admin API routes. */
public final class AdminRepository {
    private final DatabaseConfig config;

    public AdminRepository(DatabaseConfig config) { this.config = config; }

    public Map<String, Object> snapshot() throws SQLException {
        try (Connection connection = config.openConnection()) {
            connection.setReadOnly(true);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("loginHistory", rows(connection, """
                    SELECT s.id, u.id AS user_id, u.display_name, u.username, u.email, u.role AS role,
                           COALESCE(s.device_info, 'Không rõ') AS device_info,
                           COALESCE(s.ip_address, '—') AS ip_address, s.logged_in_at,
                           (
                               SELECT COUNT(DISTINCT friend.id)
                               FROM public.friendships f
                               JOIN public.users friend ON friend.id = CASE
                                   WHEN f.requester_id = u.id THEN f.addressee_id ELSE f.requester_id END
                               WHERE f.status = 'ACCEPTED'
                                 AND (f.requester_id = u.id OR f.addressee_id = u.id)
                                 AND friend.status <> 'DELETED'
                           ) AS friend_count,
                           CASE WHEN s.logged_out_at IS NOT NULL THEN 'Đã đăng xuất'
                                WHEN s.expires_at <= CURRENT_TIMESTAMP THEN 'Hết hạn'
                                ELSE 'Đang hoạt động' END AS session_status
                    FROM public.auth_sessions s JOIN public.users u ON u.id = s.user_id
                    ORDER BY s.logged_in_at DESC LIMIT 500
                    """));
            data.put("groups", rows(connection, """
                    SELECT g.conversation_id AS id, g.name, u.display_name AS owner_name,
                           COUNT(DISTINCT cm.user_id) FILTER (WHERE cm.left_at IS NULL) AS member_count,
                           COUNT(DISTINCT m.id) AS message_count, c.updated_at,
                           g.created_at, g.description,
                           COALESCE(string_agg(DISTINCT member.display_name || ' (@' || member.username || ') [' ||
                               CASE cm.member_role WHEN 'OWNER' THEN 'Chủ nhóm'
                                   WHEN 'ADMIN' THEN 'Quản trị viên' ELSE 'Thành viên' END || ']'
                               , E'\n'), 'Không có thành viên') AS member_details
                    FROM public.group_details g
                    JOIN public.conversations c ON c.id = g.conversation_id
                    JOIN public.users u ON u.id = g.owner_id
                    LEFT JOIN public.conversation_members cm ON cm.conversation_id = g.conversation_id
                    LEFT JOIN public.users member ON member.id = cm.user_id
                    LEFT JOIN public.messages m ON m.conversation_id = g.conversation_id
                    GROUP BY g.conversation_id, g.name, u.display_name, c.updated_at, g.created_at, g.description
                    ORDER BY c.updated_at DESC LIMIT 500
                    """));
            data.put("reports", rows(connection, """
                    SELECT r.id, reporter.display_name AS reporter_name, reporter.username AS reporter_username,
                           reporter.email AS reporter_email, target.email AS target_email,
                           r.reason, r.details, target.id AS target_user_id,
                           m.id AS evidence_message_id, m.created_at AS evidence_sent_at,
                           CASE WHEN m.status = 'DELETED' THEN 'Tin nhắn đã bị thu hồi hoặc xóa.'
                                WHEN m.encryption_nonce IS NOT NULL THEN 'Tin nhắn được mã hóa.'
                                ELSE m.content END AS evidence_content,
                           (SELECT string_agg(a.file_name || ' (' || a.mime_type || ')', E'\\n' ORDER BY a.id)
                            FROM public.message_attachments a
                            WHERE a.message_id = m.id AND m.status <> 'DELETED') AS evidence_attachments,
                           target.username AS target_username, target.status AS target_status,
                           COALESCE(target.display_name, 'Tin nhắn #' || r.message_id) AS target_name,
                           (SELECT MAX(s.logged_in_at) FROM public.auth_sessions s
                            WHERE s.user_id = target.id) AS target_last_login,
                           r.created_at, r.status
                    FROM public.reports r
                    JOIN public.users reporter ON reporter.id = r.reporter_id
                    JOIN public.messages m ON m.id = r.message_id
                    LEFT JOIN public.users target ON target.id = m.sender_id
                    ORDER BY r.created_at DESC LIMIT 500
                    """));
            data.put("newUsers", rows(connection, """
                    SELECT id, display_name, username, email, created_at, status
                    FROM public.users WHERE role = 'USER' AND status <> 'DELETED'
                    ORDER BY created_at DESC LIMIT 500
                    """));
            data.put("users", rows(connection, """
                    SELECT u.id, u.display_name, u.username, u.email, u.status,
                           u.created_at, u.address, u.date_of_birth, u.gender,
                           (SELECT string_agg(friend.display_name || ' (@' || friend.username || ')', E'\\n'
                                              ORDER BY lower(friend.display_name), friend.id)
                            FROM public.friendships f
                            JOIN public.users friend ON friend.id = CASE
                                WHEN f.requester_id = u.id THEN f.addressee_id ELSE f.requester_id END
                            WHERE f.status = 'ACCEPTED' AND friend.status <> 'DELETED'
                              AND (f.requester_id = u.id OR f.addressee_id = u.id)) AS friends,
                           (SELECT MAX(s.logged_in_at) FROM public.auth_sessions s
                            WHERE s.user_id = u.id) AS last_login
                    FROM public.users u
                    WHERE u.role = 'USER' AND u.status IN ('ACTIVE', 'BLOCKED')
                    ORDER BY u.created_at DESC
                    """));
            data.put("friendStats", rows(connection, """
                    WITH listed AS (
                        SELECT id, display_name, username, created_at
                        FROM public.users
                        WHERE role = 'USER' AND status <> 'DELETED'
                        ORDER BY created_at DESC LIMIT 500
                    ), accepted AS (
                        SELECT f.requester_id, f.addressee_id
                        FROM public.friendships f
                        JOIN public.users a ON a.id = f.requester_id
                        JOIN public.users b ON b.id = f.addressee_id
                        WHERE f.status = 'ACCEPTED'
                          AND a.role = 'USER' AND a.status <> 'DELETED'
                          AND b.role = 'USER' AND b.status <> 'DELETED'
                    ), edges AS (
                        SELECT requester_id AS user_id, addressee_id AS friend_id FROM accepted
                        UNION ALL
                        SELECT addressee_id AS user_id, requester_id AS friend_id FROM accepted
                    ), direct AS (
                        SELECT l.id AS user_id, e.friend_id
                        FROM listed l JOIN edges e ON e.user_id = l.id
                    ), reachable AS (
                        SELECT user_id, friend_id FROM direct
                        UNION
                        SELECT d.user_id, e.friend_id
                        FROM direct d JOIN edges e ON e.user_id = d.friend_id
                        WHERE e.friend_id <> d.user_id
                    ), direct_counts AS (
                        SELECT user_id, COUNT(*) AS direct_count FROM direct GROUP BY user_id
                    ), reach_counts AS (
                        SELECT user_id, COUNT(*) AS network_count FROM reachable GROUP BY user_id
                    )
                    SELECT l.id, l.display_name, l.username, l.created_at,
                           COALESCE(dc.direct_count, 0) AS direct_count,
                           COALESCE(rc.network_count, 0) AS network_count
                    FROM listed l
                    LEFT JOIN direct_counts dc ON dc.user_id = l.id
                    LEFT JOIN reach_counts rc ON rc.user_id = l.id
                    ORDER BY l.created_at DESC
                    """));
            data.put("activeUsers", rows(connection, """
                    WITH periods(label, position, starts_at, ends_at) AS (
                        SELECT label, position, CURRENT_TIMESTAMP - days * INTERVAL '1 day', NULL::timestamptz
                        FROM (VALUES ('7 ngày', 1, 7), ('30 ngày', 2, 30), ('90 ngày', 3, 90),
                                     ('365 ngày', 4, 365), ('Toàn bộ', 5, NULL)) AS presets(label, position, days)
                    )
                    """ + ACTIVITY_SQL));
            data.put("activeUserTrend", rows(connection, """
                    WITH months AS (
                        SELECT generate_series(date_trunc('year', CURRENT_DATE) - INTERVAL '4 years',
                                               date_trunc('year', CURRENT_DATE) + INTERVAL '11 months',
                                               INTERVAL '1 month') AS month
                    )
                    SELECT m.month::date AS month, COUNT(DISTINCT a.user_id) AS active_users
                    FROM months m
                    LEFT JOIN public.app_open_events a ON a.opened_at >= m.month
                         AND a.opened_at < m.month + INTERVAL '1 month'
                    GROUP BY m.month ORDER BY m.month
                    """));
            data.put("registrationTrend", rows(connection, """
                    SELECT month::date AS month,
                           (SELECT COUNT(*) FROM public.users u WHERE u.role = 'USER'
                            AND u.created_at >= month AND u.created_at < month + INTERVAL '1 month') AS registrations
                    FROM generate_series(date_trunc('year', CURRENT_DATE) - INTERVAL '4 years',
                                         date_trunc('year', CURRENT_DATE) + INTERVAL '11 months',
                                         INTERVAL '1 month') AS month
                    ORDER BY month
                    """));
            return data;
        }
    }

    private static final String ACTIVITY_SQL = """
                    SELECT activity.* FROM (
                    SELECT u.id, u.display_name, u.username, u.created_at,
                           p.label AS period, p.position AS period_position,
                           (SELECT COUNT(*) FROM public.app_open_events ao
                            WHERE ao.user_id = u.id AND ao.opened_at >= COALESCE(p.starts_at, '-infinity')
                                  AND ao.opened_at < COALESCE(p.ends_at, 'infinity')) AS app_open_count,
                           (SELECT COUNT(DISTINCT other.user_id)
                            FROM public.messages m
                            JOIN public.conversations c ON c.id = m.conversation_id AND c.type = 'DIRECT'
                            JOIN public.conversation_members other ON other.conversation_id = c.id
                                 AND other.user_id <> u.id
                            WHERE m.sender_id = u.id AND m.created_at >= COALESCE(p.starts_at, '-infinity')
                                  AND m.created_at < COALESCE(p.ends_at, 'infinity')) AS chat_user_count,
                           (SELECT COUNT(DISTINCT m.conversation_id)
                            FROM public.messages m
                            JOIN public.conversations c ON c.id = m.conversation_id AND c.type = 'GROUP'
                            WHERE m.sender_id = u.id AND m.created_at >= COALESCE(p.starts_at, '-infinity')
                                  AND m.created_at < COALESCE(p.ends_at, 'infinity')) AS group_chat_count,
                           (SELECT MAX(activity_at) FROM (
                               SELECT MAX(ao.opened_at) AS activity_at FROM public.app_open_events ao
                               WHERE ao.user_id = u.id AND ao.opened_at >= COALESCE(p.starts_at, '-infinity')
                                 AND ao.opened_at < COALESCE(p.ends_at, 'infinity')
                               UNION ALL
                               SELECT MAX(m.created_at) FROM public.messages m WHERE m.sender_id = u.id
                                 AND m.created_at >= COALESCE(p.starts_at, '-infinity')
                                 AND m.created_at < COALESCE(p.ends_at, 'infinity')
                           ) latest) AS last_activity
                    FROM public.users u CROSS JOIN periods p
                    WHERE u.role = 'USER' AND u.status <> 'DELETED'
                    ) activity
                    WHERE app_open_count > 0 OR chat_user_count > 0 OR group_chat_count > 0
                    ORDER BY period_position, lower(display_name), id
                    """;

    public List<Map<String, Object>> activityInRange(OffsetDateTime start, OffsetDateTime end) throws SQLException {
        if (!start.isBefore(end)) throw new IllegalArgumentException("Khoảng thời gian không hợp lệ.");
        try (Connection connection = config.openConnection()) {
            connection.setReadOnly(true);
            return rows(connection, """
                    WITH periods(label, position, starts_at, ends_at) AS (
                        VALUES ('Tùy chọn', 1, CAST(? AS timestamptz), CAST(? AS timestamptz))
                    )
                    """ + ACTIVITY_SQL, start, end);
        }
    }

    public List<Map<String, Object>> userLoginHistory(long userId) throws SQLException {
        try (Connection connection = config.openConnection()) {
            connection.setReadOnly(true);
            return rows(connection, """
                    SELECT u.display_name, u.username, u.role, s.device_info, s.ip_address, s.logged_in_at,
                           CASE WHEN s.logged_out_at IS NOT NULL THEN 'Đã đăng xuất'
                                WHEN s.expires_at <= CURRENT_TIMESTAMP THEN 'Hết hạn'
                                ELSE 'Đang hoạt động' END AS session_status
                    FROM public.auth_sessions s JOIN public.users u ON u.id = s.user_id
                    WHERE u.id = ? AND u.role = 'USER'
                    ORDER BY s.logged_in_at DESC, s.id DESC
                    """, userId);
        }
    }

    public void updateReport(long id, long adminId, String status) throws SQLException {
        if (!"REVIEWED".equals(status) && !"DISMISSED".equals(status))
            throw new IllegalArgumentException("Trạng thái báo cáo không hợp lệ.");
        try (Connection connection = config.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE public.reports SET status = ?, reviewed_by = ?,
                         reviewed_at = CURRENT_TIMESTAMP(3)
                     WHERE id = ? AND status = 'PENDING'
                     """)) {
            statement.setString(1, status);
            statement.setLong(2, adminId);
            statement.setLong(3, id);
            if (statement.executeUpdate() == 0)
                throw new IllegalArgumentException("Báo cáo đã được xử lý hoặc không tồn tại.");
        }
    }

    public void updateUserStatus(long userId, String status) throws SQLException {
        if (!"ACTIVE".equals(status) && !"BLOCKED".equals(status))
            throw new IllegalArgumentException("Trạng thái tài khoản không hợp lệ.");
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                updateUserStatus(connection, userId, status);
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public long confirmReportAndBlock(long reportId, long adminId) throws SQLException {
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                long userId;
                try (PreparedStatement statement = connection.prepareStatement("""
                        UPDATE public.reports r SET status = 'REVIEWED', reviewed_by = ?,
                            reviewed_at = CURRENT_TIMESTAMP(3)
                        FROM public.messages m
                        WHERE r.id = ? AND r.status = 'PENDING' AND m.id = r.message_id
                          AND m.sender_id IS NOT NULL
                        RETURNING m.sender_id
                        """)) {
                    statement.setLong(1, adminId);
                    statement.setLong(2, reportId);
                    try (ResultSet result = statement.executeQuery()) {
                        if (!result.next())
                            throw new IllegalArgumentException("Báo cáo đã được xử lý hoặc người gửi không còn khả dụng.");
                        userId = result.getLong(1);
                    }
                }
                updateUserStatus(connection, userId, "BLOCKED");
                connection.commit();
                return userId;
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    private static void updateUserStatus(Connection connection, long userId, String status) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE public.users SET status = ?
                WHERE id = ? AND role = 'USER' AND status IN ('ACTIVE', 'BLOCKED')
                  AND status <> ?
                """)) {
            statement.setString(1, status);
            statement.setLong(2, userId);
            statement.setString(3, status);
            if (statement.executeUpdate() != 1)
                throw new IllegalArgumentException("Tài khoản không tồn tại hoặc trạng thái đã thay đổi.");
        }
        if ("BLOCKED".equals(status)) {
            try (PreparedStatement sessions = connection.prepareStatement("""
                    UPDATE public.auth_sessions SET logged_out_at = CURRENT_TIMESTAMP(3)
                    WHERE user_id = ? AND logged_out_at IS NULL
                    """)) {
                sessions.setLong(1, userId);
                sessions.executeUpdate();
            }
        }
    }

    public long createUser(String displayName, String username, String email, String password,
                           String address, String birthDate, String gender) throws SQLException {
        return new AccountRepository(config).registerWithUsername(displayName, username, email, password,
                profileAddress(address), profileBirthDate(birthDate), profileGender(gender));
    }

    public void updateUser(long userId, String displayName, String username, String email,
                           String password, String address, String birthDate, String gender) throws SQLException {
        String name = displayName.strip();
        String login = username.strip();
        String normalizedEmail = email.strip().toLowerCase(java.util.Locale.ROOT);
        if (name.length() < 2 || name.length() > 100)
            throw new IllegalArgumentException("Họ tên phải có từ 2 đến 100 ký tự.");
        if (!login.matches("[A-Za-z0-9._-]{3,50}"))
            throw new IllegalArgumentException("Tên đăng nhập cần 3–50 ký tự chữ, số, dấu chấm, gạch dưới hoặc gạch ngang.");
        if (normalizedEmail.length() > 255 ||
                !normalizedEmail.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))
            throw new IllegalArgumentException("Email không hợp lệ.");
        if (password != null && (password.length() < 8 || password.length() > 72))
            throw new IllegalArgumentException("Mật khẩu mới phải có từ 8 đến 72 ký tự.");
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement("""
                        UPDATE public.users SET display_name = ?, username = ?, email = ?,
                            address = CASE WHEN ? THEN ? ELSE address END,
                            date_of_birth = CASE WHEN ? THEN CAST(? AS date) ELSE date_of_birth END,
                            gender = CASE WHEN ? THEN ? ELSE gender END
                        WHERE id = ? AND role = 'USER' AND status IN ('ACTIVE', 'BLOCKED')
                        """)) {
                    statement.setString(1, name);
                    statement.setString(2, login);
                    statement.setString(3, normalizedEmail);
                    statement.setBoolean(4, address != null);
                    statement.setString(5, profileAddress(address));
                    statement.setBoolean(6, birthDate != null);
                    statement.setObject(7, profileBirthDate(birthDate));
                    statement.setBoolean(8, gender != null);
                    statement.setString(9, profileGender(gender));
                    statement.setLong(10, userId);
                    if (statement.executeUpdate() != 1)
                        throw new IllegalArgumentException("Tài khoản người dùng không còn khả dụng.");
                }
                if (password != null) AccountRepository.replacePassword(connection, userId, password);
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    @FunctionalInterface
    public interface ResetDelivery {
        void send(String email, String password) throws java.io.IOException, InterruptedException;
    }

    /** Sets a random password and emails it; the change is rolled back if the email cannot be sent. */
    public void resetPassword(long userId, ResetDelivery delivery)
            throws SQLException, java.io.IOException, InterruptedException {
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                String email;
                try (PreparedStatement statement = connection.prepareStatement("""
                        SELECT email FROM public.users
                        WHERE id = ? AND role = 'USER' AND status IN ('ACTIVE', 'BLOCKED') FOR UPDATE
                        """)) {
                    statement.setLong(1, userId);
                    try (ResultSet result = statement.executeQuery()) {
                        if (!result.next()) throw new IllegalArgumentException("Tài khoản người dùng không còn khả dụng.");
                        email = result.getString(1);
                    }
                }
                if (email == null || email.isBlank())
                    throw new IllegalArgumentException("Tài khoản chưa có email để nhận mật khẩu mới.");
                String password = randomPassword();
                AccountRepository.replacePassword(connection, userId, password);
                delivery.send(email, password);
                connection.commit();
            } catch (SQLException | RuntimeException | java.io.IOException | InterruptedException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    private static String randomPassword() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
        java.security.SecureRandom random = new java.security.SecureRandom();
        StringBuilder password = new StringBuilder(12);
        for (int index = 0; index < 12; index++) password.append(alphabet.charAt(random.nextInt(alphabet.length())));
        return password.toString();
    }

    private static String profileAddress(String value) {
        if (value == null || value.isBlank()) return null;
        if (value.strip().length() > 255) throw new IllegalArgumentException("Địa chỉ tối đa 255 ký tự.");
        return value.strip();
    }

    private static java.time.LocalDate profileBirthDate(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return java.time.LocalDate.parse(value.strip());
        } catch (java.time.format.DateTimeParseException error) {
            throw new IllegalArgumentException("Ngày sinh phải hợp lệ và theo định dạng YYYY-MM-DD.");
        }
    }

    private static String profileGender(String value) {
        if (value == null || value.isBlank()) return null;
        if (!java.util.Set.of("MALE", "FEMALE", "OTHER").contains(value))
            throw new IllegalArgumentException("Giới tính không hợp lệ.");
        return value;
    }

    public void deleteUser(long userId) throws SQLException {
        try (Connection connection = config.openConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement("""
                        UPDATE public.users SET status = 'DELETED', updated_at = CURRENT_TIMESTAMP(3)
                        WHERE id = ? AND role = 'USER' AND status IN ('ACTIVE', 'BLOCKED')
                        """)) {
                    statement.setLong(1, userId);
                    if (statement.executeUpdate() != 1)
                        throw new IllegalArgumentException("Tài khoản người dùng không tồn tại hoặc đã bị xóa.");
                }
                try (PreparedStatement sessions = connection.prepareStatement("""
                        UPDATE public.auth_sessions SET logged_out_at = CURRENT_TIMESTAMP(3)
                        WHERE user_id = ? AND logged_out_at IS NULL
                        """)) {
                    sessions.setLong(1, userId);
                    sessions.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    private static List<Map<String, Object>> rows(Connection connection, String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < parameters.length; index++) {
                statement.setObject(index + 1, parameters[index]);
            }
            try (ResultSet result = statement.executeQuery()) {
            List<Map<String, Object>> rows = new ArrayList<>();
            ResultSetMetaData meta = result.getMetaData();
            while (result.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int index = 1; index <= meta.getColumnCount(); index++) {
                    Object value = result.getObject(index);
                    if (value instanceof Timestamp timestamp) value = timestamp.toInstant().toString();
                    else if (value instanceof OffsetDateTime dateTime) value = dateTime.toInstant().toString();
                    else if (value instanceof java.sql.Date date) value = date.toLocalDate().toString();
                    row.put(meta.getColumnLabel(index), value);
                }
                rows.add(row);
            }
            return rows;
            }
        }
    }
}
