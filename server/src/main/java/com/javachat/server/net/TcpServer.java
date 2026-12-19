package com.javachat.server.net;

import com.javachat.server.database.AccountRepository;
import com.javachat.shared.dto.ProtocolMessage;
import com.javachat.shared.dto.CommonDtos.ErrorPayload;
import com.javachat.shared.json.ProtocolJson;
import com.javachat.shared.protocol.MessageKind;
import com.javachat.shared.protocol.MessageType;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Map;
import com.javachat.server.database.ChatRepository;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.javachat.shared.model.PresenceStatus;

/** TCP listener with a small, project-owned length-prefixed JSON protocol. */
public final class TcpServer implements AutoCloseable {
    private static final int MAX_FRAME_BYTES = 1_000_000;
    private static final int READ_TIMEOUT_MS = 60_000;

    private final ServerSocket listener;
    private final Thread acceptThread;
    private final Authentication authentication;
    private final Set<ClientSession> clients = ConcurrentHashMap.newKeySet();
    private volatile RequestHandler requestHandler;

    public interface RequestHandler {
        Result handle(MessageType type, JsonElement payload, long userId) throws SQLException;
    }

    public record Result(MessageType type, Object payload, Runnable afterResponse) {
        public Result(MessageType type, Object payload) { this(type, payload, () -> { }); }
    }

    public void setRequestHandler(RequestHandler handler) {
        this.requestHandler = java.util.Objects.requireNonNull(handler);
    }

    public interface Authentication {
        AccountRepository.LoginResult login(String login, String password, String ipAddress,
                                            String deviceInfo) throws SQLException;
        long authenticatedUser(String token) throws SQLException;
        void logout(String token, long userId) throws SQLException;
        default void disconnected(String token) { }
    }

    public TcpServer(InetAddress address, int port, Authentication authentication) throws IOException {
        this.authentication = authentication;
        listener = new ServerSocket(port, 50, address);
        acceptThread = Thread.ofPlatform().name("chat-tcp-accept").start(this::acceptClients);
    }

    public int port() {
        return listener.getLocalPort();
    }

    public void publishPresence(long userId, PresenceStatus status, Set<Long> recipients) {
        ProtocolMessage<?> event = ProtocolMessage.event(MessageType.USER_PRESENCE_CHANGED_EVENT,
                Map.of("userId", userId, "status", status.name(), "changedAt", Instant.now().toString()));
        for (ClientSession session : clients) {
            if (session.ready && recipients.contains(session.userId)) {
                try {
                    session.send(event);
                } catch (IOException error) {
                    session.close();
                }
            }
        }
    }

    public void publishMessage(Map<String, Object> message, Set<Long> recipients) {
        publishEvent(MessageType.MESSAGE_CREATED_EVENT, message, recipients);
    }

    public void publishEvent(MessageType type, Object payload, Set<Long> recipients) {
        ProtocolMessage<?> event = ProtocolMessage.event(type, payload);
        for (ClientSession session : clients) {
            if (session.ready && recipients.contains(session.userId)) {
                try {
                    session.send(event);
                } catch (IOException error) {
                    session.close();
                }
            }
        }
    }

    public void publishMemberRemoval(long conversationId, long memberId, boolean voluntary, boolean silent,
                                     ChatRepository.MembershipChange change) {
        if (voluntary && silent) {
            // Refresh membership without sending a departure notification.
            publishEvent(MessageType.GROUP_UPDATED_EVENT, Map.of("conversationId", conversationId), change.recipients());
        } else {
            publishEvent(MessageType.GROUP_MEMBER_REMOVED_EVENT,
                    Map.of("conversationId", conversationId, "userId", memberId,
                            "groupName", change.groupName(), "voluntary", voluntary), change.recipients());
        }
    }

    public void publish(MessageType type, Object payload, Set<Long> recipients) {
        publishEvent(type, payload, recipients);
    }

    private void acceptClients() {
        while (!listener.isClosed()) {
            try {
                Socket client = listener.accept();
                Thread.ofVirtual().name("chat-tcp-client").start(() -> handleClient(client));
            } catch (IOException error) {
                if (!listener.isClosed()) System.err.println("TCP accept failed: " + error.getMessage());
            }
        }
    }

    private void handleClient(Socket client) {
        ClientSession session = new ClientSession();
        try (client;
             DataInputStream input = new DataInputStream(client.getInputStream());
             DataOutputStream output = new DataOutputStream(client.getOutputStream())) {
            session.socket = client;
            session.output = output;
            clients.add(session);
            client.setSoTimeout(READ_TIMEOUT_MS);
            while (true) {
                int length;
                try {
                    length = input.readInt();
                } catch (EOFException disconnected) {
                    return;
                }
                if (length <= 0 || length > MAX_FRAME_BYTES) return;
                byte[] bytes = new byte[length];
                input.readFully(bytes);
                ProtocolMessage<?> response;
                boolean failedHello = false;
                UUID requestId = null;
                Runnable afterResponse = () -> { };
                try {
                    String json = new String(bytes, StandardCharsets.UTF_8);
                    JsonObject raw = JsonParser.parseString(json).getAsJsonObject();
                    boolean helloRequest = raw.has("type") && "SYSTEM_HELLO_REQUEST".equals(raw.get("type").getAsString());
                    failedHello = helloRequest;
                    if (raw.has("requestId") && raw.get("requestId").isJsonPrimitive()) {
                        try {
                            requestId = UUID.fromString(raw.get("requestId").getAsString());
                        } catch (IllegalArgumentException ignored) {
                            // The request itself will be rejected below.
                        }
                    }
                    ProtocolMessage<JsonElement> request = ProtocolJson.decode(json);
                    Result result = dispatch(request, session, client.getInetAddress().getHostAddress());
                    response = result.type() == null ? null
                            : reply(result.type(), request.requestId(), result.payload());
                    afterResponse = result.afterResponse();
                    failedHello = helloRequest && session.token == null;
                } catch (IllegalArgumentException | com.google.gson.JsonParseException error) {
                    response = error(requestId, "INVALID_REQUEST", "Invalid request");
                } catch (IllegalStateException error) {
                    response = error(requestId, "INVALID_REQUEST", "Invalid request");
                } catch (SQLException error) {
                    System.err.println("TCP database error SQLSTATE " + error.getSQLState());
                    response = error(requestId, "23505".equals(error.getSQLState()) ? "CONFLICT" : "DATABASE_ERROR",
                            "23505".equals(error.getSQLState()) ? "Resource already exists" : "Database operation failed");
                } catch (UnsupportedOperationException error) {
                    response = error(requestId, "NOT_IMPLEMENTED", "Request type is not implemented");
                } catch (RuntimeException error) {
                    System.err.println("TCP request failed: " + error.getClass().getSimpleName());
                    response = error(requestId, "INTERNAL_ERROR", "Server operation failed");
                }
                if (response != null) session.send(response);
                try {
                    afterResponse.run();
                } catch (RuntimeException error) {
                    System.err.println("TCP event delivery failed: " + error.getClass().getSimpleName());
                }
                session.ready = session.userId >= 0;
                if (failedHello) return;
            }
        } catch (IOException error) {
            // Disconnects and idle timeouts affect only this client.
        } finally {
            clients.remove(session);
            if (session.token != null && clients.stream()
                    .noneMatch(other -> session.token.equals(other.token))) {
                authentication.disconnected(session.token);
            }
        }
    }

    private Result dispatch(ProtocolMessage<JsonElement> request, ClientSession session,
                                         String ipAddress) throws SQLException {
        UUID requestId = request.requestId();
        String version = request.version();
        MessageType type = request.type();
        if (type.getKind() != MessageKind.REQUEST
                && type != MessageType.TYPING_STARTED_EVENT && type != MessageType.TYPING_STOPPED_EVENT) {
            return failure("INVALID_MESSAGE_KIND", "Expected a request type");
        }
        if (!ProtocolMessage.CURRENT_VERSION.equals(version)) {
            return failure("PROTOCOL_UNSUPPORTED_VERSION", "Unsupported protocol version");
        }
        if (type == MessageType.SYSTEM_HELLO_REQUEST) {
            String token = request.authToken();
            if (token != null) {
                long userId = authentication.authenticatedUser(token);
                if (userId < 0) {
                    session.token = null;
                    session.userId = -1;
                    return failure("AUTH_SESSION_EXPIRED", "Invalid or expired session");
                }
                session.token = token;
                session.userId = userId;
            }
            return new Result(MessageType.SYSTEM_HELLO_RESPONSE,
                    Map.of("version", ProtocolMessage.CURRENT_VERSION, "authenticated", session.token != null));
        }
        if (type == MessageType.AUTH_LOGIN_REQUEST) {
            session.token = null;
            session.userId = -1;
            var payload = ProtocolJson.payload(request.payload(), com.javachat.shared.dto.AuthDtos.LoginRequest.class);
            try {
                AccountRepository.LoginResult result = authentication.login(
                        required(payload.login(), "login"), required(payload.password(), "password"),
                        ipAddress, payload.deviceInfo());
                session.token = result.token();
                session.userId = result.userId();
                return new Result(MessageType.AUTH_LOGIN_RESPONSE,
                        Map.of("token", result.token(), "userId", result.userId()));
            } catch (AccountRepository.AuthenticationException error) {
                return failure("AUTH_INVALID_CREDENTIALS", "Invalid credentials");
            }
        }
        if (type == MessageType.AUTH_REGISTER_REQUEST)
            return failure("NOT_IMPLEMENTED", "Registration requires email verification through the desktop API");
        if (request.authToken() != null && !request.authToken().equals(session.token))
            return failure("AUTH_INVALID_TOKEN", "Token does not match this connection");
        long authenticatedId = session.token == null ? -1 : authentication.authenticatedUser(session.token);
        if (authenticatedId < 0) {
            session.token = null;
            session.userId = -1;
            return failure("AUTH_REQUIRED", "Authentication required or session expired");
        }
        if (type == MessageType.AUTH_LOGOUT_REQUEST) {
            authentication.logout(session.token, authenticatedId);
            session.token = null;
            session.userId = -1;
            return new Result(MessageType.AUTH_LOGOUT_RESPONSE, Map.of("ok", true));
        }
        if (type == MessageType.SYSTEM_PING) {
            return new Result(MessageType.SYSTEM_PONG, Map.of("ok", true));
        }
        RequestHandler handler = requestHandler;
        if (handler == null) return failure("NOT_IMPLEMENTED", "Request type is not implemented on TCP");
        try {
            return handler.handle(type, request.payload(), authenticatedId);
        } catch (IllegalArgumentException error) {
            return failure("BUSINESS_RULE_VIOLATION", error.getMessage() == null ? "Invalid request" : error.getMessage());
        }
    }

    private static Result failure(String code, String detail) {
        return new Result(MessageType.ERROR_RESPONSE, new ErrorPayload(code, detail, null));
    }

    private static ProtocolMessage<?> error(UUID requestId, String code, String detail) {
        return reply(MessageType.ERROR_RESPONSE, requestId, new ErrorPayload(code, detail, null));
    }

    private static ProtocolMessage<?> reply(MessageType type, UUID requestId, Object payload) {
        if (type == MessageType.ERROR_RESPONSE) {
            return new ProtocolMessage<>(ProtocolMessage.CURRENT_VERSION, type,
                    requestId == null ? UUID.randomUUID() : requestId, Instant.now(), null, payload);
        }
        return ProtocolMessage.response(type, requestId, payload);
    }

    private static final class ClientSession {
        private volatile String token;
        private volatile long userId = -1;
        private volatile boolean ready;
        private Socket socket;
        private DataOutputStream output;

        private synchronized void send(ProtocolMessage<?> message) throws IOException {
            byte[] bytes = ProtocolJson.encode(message).getBytes(StandardCharsets.UTF_8);
            output.writeInt(bytes.length);
            output.write(bytes);
            output.flush();
        }

        private void close() {
            try { socket.close(); } catch (IOException ignored) { }
        }
    }

    private static String required(String value, String key) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing text: " + key);
        }
        return value;
    }

    @Override
    public void close() throws IOException {
        listener.close();
        acceptThread.interrupt();
    }
}
