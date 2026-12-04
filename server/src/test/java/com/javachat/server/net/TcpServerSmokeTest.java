package com.javachat.server.net;

import com.javachat.server.database.AccountRepository;
import com.javachat.shared.json.Json;
import com.javachat.shared.model.PresenceStatus;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Run directly to verify the TCP listener without a database. */
public final class TcpServerSmokeTest {
    private TcpServerSmokeTest() { }

    public static void main(String[] args) throws Exception {
        InetAddress loopback = InetAddress.getLoopbackAddress();
        Set<String> validTokens = ConcurrentHashMap.newKeySet();
        TcpServer.Authentication authentication = new TcpServer.Authentication() {
            @Override
            public AccountRepository.LoginResult login(String login, String password,
                                                       String ipAddress, String deviceInfo) {
                if (!"user".equals(login) || !"secret".equals(password))
                    throw new AccountRepository.AuthenticationException();
                String token = UUID.randomUUID().toString();
                validTokens.add(token);
                return new AccountRepository.LoginResult(token, 7);
            }

            @Override
            public long authenticatedUser(String token) {
                return validTokens.contains(token) ? 7 : -1;
            }

            @Override
            public void logout(String token, long userId) {
                validTokens.remove(token);
            }
        };
        try (TcpServer server = new TcpServer(loopback, 0, authentication);
             Socket anonymousHello = new Socket(loopback, server.port());
             Socket first = new Socket(loopback, server.port());
             Socket second = new Socket(loopback, server.port())) {
            server.setRequestHandler((type, payload, userId) -> {
                require(userId == 7L, "Router received the wrong user");
                if (type == com.javachat.shared.protocol.MessageType.FRIEND_LIST_REQUEST)
                    return new TcpServer.Result(com.javachat.shared.protocol.MessageType.FRIEND_LIST_RESPONSE,
                            Map.of("friends", java.util.List.of()));
                if (type == com.javachat.shared.protocol.MessageType.TYPING_STARTED_EVENT)
                    return new TcpServer.Result(null, null,
                            () -> server.publishEvent(type, Map.of("conversationId", 4L, "userId", 7L), Set.of(7L)));
                throw new UnsupportedOperationException(type.name());
            });
            anonymousHello.setSoTimeout(2_000);
            first.setSoTimeout(2_000);
            second.setSoTimeout(2_000);
            UUID helloId = UUID.randomUUID();
            Map<String, Object> hello = exchange(anonymousHello, Map.of("version", "1.0",
                    "type", "SYSTEM_HELLO_REQUEST", "requestId", helloId.toString(), "payload", Map.of()));
            require("SYSTEM_HELLO_RESPONSE".equals(hello.get("type")), "HELLO response missing");
            require(helloId.toString().equals(hello.get("requestId")), "Request ID changed");

            Map<String, Object> blocked = exchange(second, Map.of("version", "1.0",
                    "type", "SYSTEM_PING", "requestId", UUID.randomUUID().toString(), "payload", Map.of()));
            require("ERROR_RESPONSE".equals(blocked.get("type")), "Anonymous client was accepted");

            Map<String, Object> rejected = exchange(first, Map.of("version", "1.0",
                    "type", "AUTH_LOGIN_REQUEST", "requestId", UUID.randomUUID().toString(),
                    "payload", Map.of("login", "user", "password", "wrong")));
            require("ERROR_RESPONSE".equals(rejected.get("type")), "Wrong password was accepted");

            Map<String, Object> login = exchange(first, Map.of("version", "1.0",
                    "type", "AUTH_LOGIN_REQUEST", "requestId", UUID.randomUUID().toString(),
                    "payload", Map.of("login", "user", "password", "secret")));
            require("AUTH_LOGIN_RESPONSE".equals(login.get("type")), "Login failed");
            String token = (String) Json.object(login.get("payload")).get("token");

            Map<String, Object> resume = exchange(second, Map.of("version", "1.0",
                    "type", "SYSTEM_HELLO_REQUEST", "requestId", UUID.randomUUID().toString(),
                    "authToken", token, "payload", Map.of()));
            require(Boolean.TRUE.equals(Json.object(resume.get("payload")).get("authenticated")),
                    "Token did not authenticate second connection");

            Map<String, Object> pong = exchange(second, Map.of("version", "1.0",
                    "type", "SYSTEM_PING", "requestId", UUID.randomUUID().toString(), "payload", Map.of()));
            require("SYSTEM_PONG".equals(pong.get("type")), "Second client received no PONG");

            UUID routedId = UUID.randomUUID();
            Map<String, Object> routed = exchange(second, Map.of("version", "1.0",
                    "type", "FRIEND_LIST_REQUEST", "requestId", routedId.toString(), "payload", Map.of()));
            require("FRIEND_LIST_RESPONSE".equals(routed.get("type")), "Request was not routed");
            require(routedId.toString().equals(routed.get("requestId")), "Routed request ID changed");

            UUID unsupportedWhileOnline = UUID.randomUUID();
            Map<String, Object> unsupported = exchange(second, Map.of("version", "1.0",
                    "type", "MESSAGE_SEND_REQUEST", "requestId", unsupportedWhileOnline.toString(),
                    "payload", Map.of()));
            require("NOT_IMPLEMENTED".equals(Json.object(unsupported.get("payload")).get("code")),
                    "Unsupported request returned wrong code");
            require(unsupportedWhileOnline.toString().equals(unsupported.get("requestId")),
                    "Unsupported request ID changed");

            Map<String, Object> badVersion = exchange(second, Map.of("version", "2.0",
                    "type", "SYSTEM_PING", "requestId", UUID.randomUUID().toString(), "payload", Map.of()));
            require("PROTOCOL_UNSUPPORTED_VERSION".equals(Json.object(badVersion.get("payload")).get("code")),
                    "Wrong protocol version was accepted");

            send(second, Map.of("version", "1.0", "type", "TYPING_STARTED_EVENT",
                    "timestamp", java.time.Instant.now().toString(), "payload", Map.of("conversationId", 4L)));
            require("TYPING_STARTED_EVENT".equals(read(first).get("type")), "First client missed typing event");
            require("TYPING_STARTED_EVENT".equals(read(second).get("type")), "Second client missed typing event");

            server.publishPresence(9L, PresenceStatus.ONLINE, Set.of(7L));
            require("USER_PRESENCE_CHANGED_EVENT".equals(read(first).get("type")),
                    "First client missed presence event");
            Map<String, Object> event = read(second);
            require("USER_PRESENCE_CHANGED_EVENT".equals(event.get("type")),
                    "Second client missed presence event");
            require(((Number) Json.object(event.get("payload")).get("userId")).longValue() == 9L,
                    "Presence event had the wrong user");

            server.publishMessage(Map.of("id", 42L, "conversationId", 3L, "content", "hello"), Set.of(7L));
            require("MESSAGE_CREATED_EVENT".equals(read(first).get("type")),
                    "First client missed message event");
            require("MESSAGE_CREATED_EVENT".equals(read(second).get("type")),
                    "Second client missed message event");

            Map<String, Object> logout = exchange(first, Map.of("version", "1.0",
                    "type", "AUTH_LOGOUT_REQUEST", "requestId", UUID.randomUUID().toString(), "payload", Map.of()));
            require("AUTH_LOGOUT_RESPONSE".equals(logout.get("type")), "Logout failed");
            Map<String, Object> expired = exchange(second, Map.of("version", "1.0",
                    "type", "SYSTEM_PING", "requestId", UUID.randomUUID().toString(), "payload", Map.of()));
            require("ERROR_RESPONSE".equals(expired.get("type")), "Revoked token remained valid");

            UUID unsupportedId = UUID.randomUUID();
            Map<String, Object> error = exchange(first, Map.of("version", "1.0",
                    "type", "MESSAGE_SEND_REQUEST", "requestId", unsupportedId.toString(), "payload", Map.of()));
            require("ERROR_RESPONSE".equals(error.get("type")), "Unsupported request was accepted");
            require(unsupportedId.toString().equals(error.get("requestId")), "Error request ID changed");
            require("AUTH_REQUIRED".equals(Json.object(error.get("payload")).get("code")),
                    "Error payload has no code");
        }
    }

    private static Map<String, Object> exchange(Socket socket, Map<String, Object> request) throws Exception {
        send(socket, request);
        return read(socket);
    }

    private static void send(Socket socket, Map<String, Object> request) throws Exception {
        DataOutputStream output = new DataOutputStream(socket.getOutputStream());
        Map<String, Object> complete = new java.util.LinkedHashMap<>(request);
        complete.putIfAbsent("timestamp", java.time.Instant.now().toString());
        byte[] bytes = Json.stringify(complete).getBytes(StandardCharsets.UTF_8);
        output.writeInt(bytes.length);
        output.write(bytes);
        output.flush();
    }

    private static Map<String, Object> read(Socket socket) throws Exception {
        DataInputStream input = new DataInputStream(socket.getInputStream());
        int size = input.readInt();
        require(size > 0 && size <= 1_000_000, "Invalid response length");
        return Json.object(Json.parse(new String(input.readNBytes(size), StandardCharsets.UTF_8)));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
