package com.javachat.user.net;

import com.javachat.shared.json.Json;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** A reconnect must trigger reconciliation before queued message events are read. */
public final class PresenceSocketClientRecoverySmokeTest {
    private PresenceSocketClientRecoverySmokeTest() { }

    public static void main(String[] args) throws Exception {
        try (ServerSocket server = new ServerSocket(0, 2, InetAddress.getLoopbackAddress())) {
            CountDownLatch connected = new CountDownLatch(2);
            CountDownLatch received = new CountDownLatch(1);
            AtomicInteger reconciliations = new AtomicInteger();
            AtomicReference<Throwable> serverFailure = new AtomicReference<>();
            Thread responder = Thread.ofVirtual().start(() -> {
                try {
                    for (int attempt = 0; attempt < 2; attempt++) {
                        try (Socket socket = server.accept()) {
                            socket.setSoTimeout(5_000);
                            Map<String, Object> hello = read(socket);
                            write(socket, Map.of("version", "1.0", "type", "SYSTEM_HELLO_RESPONSE",
                                    "requestId", hello.get("requestId"),
                                    "payload", Map.of("authenticated", true)));
                            if (attempt == 1) {
                                write(socket, Map.of("type", "MESSAGE_CREATED_EVENT",
                                        "payload", Map.of("id", 99L, "conversationId", 7L,
                                                "senderId", 2L, "content", "offline message",
                                                "messageType", "TEXT", "status", "SENT",
                                                "createdAt", "2026-11-30T00:00:00Z")));
                                received.await(5, TimeUnit.SECONDS);
                            }
                        }
                    }
                } catch (Throwable error) {
                    serverFailure.set(error);
                }
            });
            try (PresenceSocketClient client = new PresenceSocketClient("127.0.0.1",
                    server.getLocalPort(), "test-token", ignored -> { }, message -> {
                        if (message.id() == 99L && reconciliations.get() == 2) received.countDown();
                    }, () -> {
                        reconciliations.incrementAndGet();
                        connected.countDown();
                    })) {
                require(connected.await(8, TimeUnit.SECONDS), "socket did not reconnect twice");
                require(received.await(5, TimeUnit.SECONDS), "message arrived before reconciliation or was lost");
            }
            responder.join(5_000);
            if (serverFailure.get() != null) throw new AssertionError("fake server failed", serverFailure.get());
        }
        System.out.println("PresenceSocketClientRecoverySmokeTest passed");
    }

    private static Map<String, Object> read(Socket socket) throws Exception {
        DataInputStream input = new DataInputStream(socket.getInputStream());
        int size = input.readInt();
        return Json.object(Json.parse(new String(input.readNBytes(size), StandardCharsets.UTF_8)));
    }

    private static void write(Socket socket, Map<String, Object> message) throws Exception {
        byte[] bytes = Json.stringify(message).getBytes(StandardCharsets.UTF_8);
        DataOutputStream output = new DataOutputStream(socket.getOutputStream());
        output.writeInt(bytes.length);
        output.write(bytes);
        output.flush();
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
}
