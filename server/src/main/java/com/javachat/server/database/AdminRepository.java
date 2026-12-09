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
                    SELECT s.id, u.id AS user_id, u.display_name, u.username, u.email,
                           COALESCE(s.device_info, 'Không rõ') AS device_info,
                           COALESCE(s.ip_address, '—') AS ip_address, s.logged_in_at,
                           COALESCE((
                               SELECT string_agg(friend.display_name || ' (@' || friend.username || ')', ', '
                                                 ORDER BY lower(friend.display_name), friend.id)
                               FROM public.friendships f
                               JOIN public.users friend ON friend.id = CASE
                                   WHEN f.requester_id = u.id THEN f.addressee_id ELSE f.requester_id END
                               WHERE f.status = 'ACCEPTED'
                                 AND (f.requester_id = u.id OR f.addressee_id = u.id)
                                 AND friend.status <> 'DELETED'
                           ), 'Chưa có bạn bè') AS friends,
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
                           r.reason, r.details, target.id AS target_user_id,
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
                           u.created_at,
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
                    WITH periods(label, days, position) AS (
                        VALUES ('7 ngày', 7, 1), ('30 ngày', 30, 2), ('90 ngày', 90, 3),
                               ('365 ngày', 365, 4), ('Toàn bộ', NULL::integer, 5)
                    ), listed AS (
                        SELECT id, display_name, username, created_at
                        FROM public.users
                        WHERE role = 'USER' AND status <> 'DELETED'
                        ORDER BY created_at DESC LIMIT 500
                    )
                    SELECT u.id, u.display_name, u.username, u.created_at,
                           p.label AS period, p.position AS period_position,
                           (SELECT COUNT(*) FROM public.app_open_events ao
                            WHERE ao.user_id = u.id AND (p.days IS NULL OR
                                  ao.opened_at >= CURRENT_TIMESTAMP - p.days * INTERVAL '1 day')) AS app_open_count,
                           (SELECT COUNT(DISTINCT other.user_id)
                            FROM public.messages m
                            JOIN public.conversations c ON c.id = m.conversation_id AND c.type = 'DIRECT'
                            JOIN public.conversation_members other ON other.conversation_id = c.id
                                 AND other.user_id <> u.id
                            WHERE m.sender_id = u.id AND (p.days IS NULL OR
                                  m.created_at >= CURRENT_TIMESTAMP - p.days * INTERVAL '1 day')) AS chat_user_count,
                           (SELECT COUNT(DISTINCT m.conversation_id)
                            FROM public.messages m
                            JOIN public.conversations c ON c.id = m.conversation_id AND c.type = 'GROUP'
                            WHERE m.sender_id = u.id AND (p.days IS NULL OR
                                  m.created_at >= CURRENT_TIMESTAMP - p.days * INTERVAL '1 day')) AS group_chat_count,
                           (SELECT MAX(activity_at) FROM (
                               SELECT MAX(ao.opened_at) AS activity_at FROM public.app_open_events ao
                               WHERE ao.user_id = u.id
                               UNION ALL
                               SELECT MAX(m.created_at) FROM public.messages m WHERE m.sender_id = u.id
                           ) latest) AS last_activity
                    FROM listed u CROSS JOIN periods p
                    ORDER BY p.position, lower(u.display_name), u.id
                    """));
            data.put("activeUserTrend", rows(connection, """
                    WITH months AS (
                        SELECT generate_series(date_trunc('year', CURRENT_DATE) - INTERVAL '4 years',
                                               date_trunc('year', CURRENT_DATE) + INTERVAL '11 months',
                                               INTERVAL '1 month') AS month
                    ), activities AS (
                        SELECT user_id, opened_at AS activity_at FROM public.app_open_events
                        UNION ALL
                        SELECT sender_id AS user_id, created_at AS activity_at FROM public.messages
                    )
                    SELECT m.month::date AS month, COUNT(DISTINCT a.user_id) AS active_users
                    FROM months m
                    LEFT JOIN activities a ON a.activity_at >= m.month
                         AND a.activity_at < m.month + INTERVAL '1 month'
                    GROUP BY m.month ORDER BY m.month
                    """));
            data.put("registrationTrend", rows(connection, """
                    SELECT day::date AS day,
                           (SELECT COUNT(*) FROM public.users u WHERE u.role = 'USER'
                               AND u.created_at >= day AND u.created_at < day + INTERVAL '1 day') AS registrations,
                           (SELECT COUNT(s.id) FROM public.auth_sessions s
                               JOIN public.users u ON u.id = s.user_id AND u.role = 'USER'
                               WHERE s.logged_in_at >= day AND s.logged_in_at < day + INTERVAL '1 day') AS logins
                    FROM generate_series(CURRENT_DATE - INTERVAL '89 days', CURRENT_DATE,
                                         INTERVAL '1 day') AS day
                    ORDER BY day
                    """));
            return data;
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
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public long createUser(String displayName, String username, String email, String password) throws SQLException {
        return new AccountRepository(config).registerWithUsername(displayName, username, email, password);
    }

    public void updateUser(long userId, String displayName, String username, String email,
                           String password) throws SQLException {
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
                        UPDATE public.users SET display_name = ?, username = ?, email = ?
                        WHERE id = ? AND role = 'USER' AND status IN ('ACTIVE', 'BLOCKED')
                        """)) {
                    statement.setString(1, name);
                    statement.setString(2, login);
                    statement.setString(3, normalizedEmail);
                    statement.setLong(4, userId);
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

    private static List<Map<String, Object>> rows(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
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
