package com.javachat.server.net;

import com.javachat.server.database.DatabaseConfig;
import com.javachat.shared.dto.ChatDtos.ConversationReadEvent;
import com.javachat.shared.json.Json;
import com.javachat.shared.protocol.MessageType;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Relays committed read events between desktop servers sharing one PostgreSQL database. */
public final class ReadEventBridge implements AutoCloseable {
    private final DatabaseConfig config;
    private final TcpServer server;
    private final Thread worker;
    private volatile Connection listeningConnection;
    private volatile boolean closed;

    public ReadEventBridge(DatabaseConfig config, TcpServer server) {
        this.config = config;
        this.server = server;
        worker = Thread.ofVirtual().name("chat-read-events").start(this::listen);
    }

    private Connection openListener() throws SQLException {
        Connection connection = config.openConnection();
        try (Statement statement = connection.createStatement()) {
            statement.execute("LISTEN chat_read_events");
            System.out.println("Read event relay connected to PostgreSQL");
            return connection;
        } catch (SQLException error) {
            connection.close();
            throw error;
        }
    }

    private void listen() {
        while (!closed) {
            try {
                Connection connection = listeningConnection;
                if (connection == null) {
                    connection = openListener();
                    listeningConnection = connection;
                }
                PGNotification[] notifications = connection.unwrap(PGConnection.class).getNotifications(1000);
                if (notifications == null) continue;
                for (PGNotification notification : notifications) {
                    try {
                        publishLocally(connection, notification.getParameter());
                    } catch (RuntimeException error) {
                        System.err.println("Invalid chat read event: " + error.getMessage());
                    }
                }
            } catch (SQLException error) {
                if (closed) break;
                System.err.println("Read event listener disconnected: SQLSTATE " + error.getSQLState());
                closeConnection(listeningConnection);
                listeningConnection = null;
                try {
                    Thread.sleep(2_000);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    private void publishLocally(Connection connection, String json) throws SQLException {
        Map<String, Object> payload = Json.object(Json.parse(json));
        long conversationId = ((Number) payload.get("conversationId")).longValue();
        ConversationReadEvent event = new ConversationReadEvent(conversationId,
                ((Number) payload.get("userId")).longValue(),
                ((Number) payload.get("messageId")).longValue(),
                Instant.parse((String) payload.get("lastReadAt")),
                ((Number) payload.get("unreadCount")).intValue());
        Set<Long> recipients = new HashSet<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT user_id FROM public.conversation_members
                WHERE conversation_id = ? AND left_at IS NULL
                """)) {
            statement.setLong(1, conversationId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) recipients.add(result.getLong(1));
            }
        }
        if (!recipients.isEmpty()) server.publishEvent(MessageType.MESSAGE_READ_EVENT, event, recipients);
    }

    private static void closeConnection(Connection connection) {
        if (connection == null) return;
        try {
            connection.close();
        } catch (SQLException ignored) { }
    }

    @Override public void close() {
        closed = true;
        closeConnection(listeningConnection);
        worker.interrupt();
    }
}
