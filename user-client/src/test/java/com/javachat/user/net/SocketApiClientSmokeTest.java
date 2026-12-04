package com.javachat.user.net;

import com.google.gson.JsonElement;
import com.javachat.shared.dto.ProtocolMessage;
import com.javachat.shared.json.ProtocolJson;
import com.javachat.shared.protocol.MessageType;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Run directly to test request matching, events and reconnect without a database. */
public final class SocketApiClientSmokeTest {
    private SocketApiClientSmokeTest() { }

    public static void main(String[] args) throws Exception {
        InetAddress loopback = InetAddress.getLoopbackAddress();
        try (ServerSocket listener = new ServerSocket(0, 5, loopback)) {
            CompletableFuture<Void> serverDone = new CompletableFuture<>();
            Thread.ofVirtual().start(() -> {
                try {
                    try (Socket first = listener.accept()) {
                        first.setSoTimeout(5_000);
                        ProtocolMessage<JsonElement> hello = read(first);
                        require("test-token".equals(hello.authToken()), "HELLO omitted authToken");
                        write(first, ProtocolMessage.response(MessageType.SYSTEM_HELLO_RESPONSE,
                                hello.requestId(), Map.of("authenticated", true)));
                        ProtocolMessage<JsonElement> friend = read(first);
                        ProtocolMessage<JsonElement> history = read(first);
                        require(friend.type() == MessageType.FRIEND_LIST_REQUEST, "First request was not sent");
                        require(history.type() == MessageType.MESSAGE_HISTORY_REQUEST, "Second request was not sent");
                        require("test-token".equals(friend.authToken())
                                && "test-token".equals(history.authToken()), "Request omitted authToken");
                        write(first, ProtocolMessage.event(MessageType.USER_PRESENCE_CHANGED_EVENT,
                                Map.of("userId", 9, "status", "ONLINE",
                                        "changedAt", java.time.Instant.now().toString())));
                        write(first, ProtocolMessage.response(MessageType.MESSAGE_HISTORY_RESPONSE,
                                history.requestId(), Map.of("marker", "history")));
                        write(first, ProtocolMessage.response(MessageType.FRIEND_LIST_RESPONSE,
                                friend.requestId(), Map.of("marker", "friends")));
                        ProtocolMessage<JsonElement> bad = read(first);
                        write(first, new ProtocolMessage<>(ProtocolMessage.CURRENT_VERSION,
                                MessageType.ERROR_RESPONSE, bad.requestId(), java.time.Instant.now(), null,
                                Map.of("code", "BUSINESS_RULE_VIOLATION", "message", "Rejected")));
                    }
                    try (Socket second = listener.accept()) {
                        second.setSoTimeout(5_000);
                        ProtocolMessage<JsonElement> hello = read(second);
                        write(second, ProtocolMessage.response(MessageType.SYSTEM_HELLO_RESPONSE,
                                hello.requestId(), Map.of("authenticated", true)));
                        write(second, ProtocolMessage.event(MessageType.AUTH_SESSION_EXPIRED_EVENT,
                                Map.of("reason", "revoked")));
                    }
                    serverDone.complete(null);
                } catch (Exception error) {
                    serverDone.completeExceptionally(error);
                }
            });
            CompletableFuture<SocketApiClient> connected = new CompletableFuture<>();
            CompletableFuture<Void> expired = new CompletableFuture<>();
            AtomicInteger events = new AtomicInteger();
            AtomicInteger reconnects = new AtomicInteger();
            AtomicInteger disconnects = new AtomicInteger();
            try (SocketApiClient client = new SocketApiClient(
                    new ClientNetworkConfig(loopback.getHostAddress(), 8080, listener.getLocalPort()),
                    "test-token", event -> events.incrementAndGet(),
                    ready -> {
                        reconnects.incrementAndGet();
                        connected.complete(ready);
                    }, disconnects::incrementAndGet, () -> expired.complete(null))) {
                SocketApiClient ready = connected.get(5, TimeUnit.SECONDS);
                CompletableFuture<Map> friend = ready.request(MessageType.FRIEND_LIST_REQUEST, Map.of(),
                        MessageType.FRIEND_LIST_RESPONSE, Map.class);
                CompletableFuture<Map> history = ready.request(MessageType.MESSAGE_HISTORY_REQUEST,
                        Map.of("conversationId", 1), MessageType.MESSAGE_HISTORY_RESPONSE, Map.class);
                require("friends".equals(friend.get(5, TimeUnit.SECONDS).get("marker")),
                        "Friend response matched the wrong request");
                require("history".equals(history.get(5, TimeUnit.SECONDS).get("marker")),
                        "History response matched the wrong request");
                try {
                    ready.request(MessageType.GROUP_CREATE_REQUEST, Map.of(),
                            MessageType.GROUP_CREATE_RESPONSE, Map.class).get(5, TimeUnit.SECONDS);
                    throw new AssertionError("ERROR_RESPONSE was accepted as success");
                } catch (java.util.concurrent.ExecutionException expected) {
                    require(expected.getCause() instanceof SocketApiClient.RequestException failure
                                    && "BUSINESS_RULE_VIOLATION".equals(failure.code()),
                            "ERROR_RESPONSE lost its code");
                }
                expired.get(8, TimeUnit.SECONDS);
                serverDone.get(5, TimeUnit.SECONDS);
                require(events.get() == 1, "Event was not delivered");
                require(reconnects.get() == 2, "Socket did not reconnect");
                require(disconnects.get() >= 1, "Disconnect was not reported");
            }
        }
    }

    private static ProtocolMessage<JsonElement> read(Socket socket) throws Exception {
        DataInputStream input = new DataInputStream(socket.getInputStream());
        int length = input.readInt();
        if (length < 1 || length > 1_000_000) throw new IllegalArgumentException("Invalid test frame");
        return ProtocolJson.decode(new String(input.readNBytes(length), StandardCharsets.UTF_8));
    }

    private static void write(Socket socket, ProtocolMessage<?> message) throws Exception {
        byte[] bytes = ProtocolJson.encode(message).getBytes(StandardCharsets.UTF_8);
        DataOutputStream output = new DataOutputStream(socket.getOutputStream());
        output.writeInt(bytes.length);
        output.write(bytes);
        output.flush();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
