package com.javachat.user.net;

import com.google.gson.JsonElement;
import com.javachat.shared.dto.CommonDtos.ErrorPayload;
import com.javachat.shared.dto.ProtocolMessage;
import com.javachat.shared.json.ProtocolJson;
import com.javachat.shared.protocol.MessageKind;
import com.javachat.shared.protocol.MessageType;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** One authenticated TCP connection for correlated requests and server events. */
public final class SocketApiClient implements AutoCloseable {
    private static final int MAX_FRAME_BYTES = 1_000_000;
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(20);

    private final ClientNetworkConfig config;
    private final String authToken;
    private final Consumer<ProtocolMessage<JsonElement>> onEvent;
    private final Consumer<SocketApiClient> onConnected;
    private final Runnable onDisconnected;
    private final Runnable onSessionExpired;
    private final ConcurrentHashMap<UUID, CompletableFuture<ProtocolMessage<JsonElement>>> pending =
            new ConcurrentHashMap<>();
    private final Object writeLock = new Object();
    private final Thread worker;
    private volatile Socket socket;
    private volatile DataOutputStream output;
    private volatile boolean connected;
    private volatile boolean running = true;
    private volatile boolean expired;

    public static final class RequestException extends IOException {
        private final String code;

        public RequestException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() { return code; }
    }

    public SocketApiClient(ClientNetworkConfig config, String authToken,
                           Consumer<ProtocolMessage<JsonElement>> onEvent,
                           Consumer<SocketApiClient> onConnected,
                           Runnable onDisconnected, Runnable onSessionExpired) {
        this.config = java.util.Objects.requireNonNull(config);
        if (authToken == null || authToken.isBlank()) throw new IllegalArgumentException("Login is required");
        this.authToken = authToken;
        this.onEvent = java.util.Objects.requireNonNull(onEvent);
        this.onConnected = java.util.Objects.requireNonNull(onConnected);
        this.onDisconnected = java.util.Objects.requireNonNull(onDisconnected);
        this.onSessionExpired = java.util.Objects.requireNonNull(onSessionExpired);
        worker = Thread.ofVirtual().name("chat-socket-client").start(this::run);
    }

    public boolean isConnected() { return connected; }

    public <T> CompletableFuture<T> request(MessageType type, Object payload,
                                             MessageType expectedResponse, Class<T> responseType) {
        if (type.getKind() != MessageKind.REQUEST || expectedResponse.getKind() != MessageKind.RESPONSE)
            throw new IllegalArgumentException("Expected request and response types");
        UUID requestId = UUID.randomUUID();
        CompletableFuture<ProtocolMessage<JsonElement>> reply = new CompletableFuture<>();
        if (!connected || output == null) {
            reply.completeExceptionally(new IOException("Socket is disconnected"));
        } else {
            pending.put(requestId, reply);
            reply.orTimeout(REQUEST_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
                    .whenComplete((ignored, error) -> pending.remove(requestId, reply));
            try {
                send(ProtocolMessage.request(type, requestId, authToken,
                        payload == null ? Map.of() : payload));
            } catch (IOException error) {
                pending.remove(requestId, reply);
                reply.completeExceptionally(error);
                reconnect();
            }
        }
        return reply.thenApply(message -> {
            if (message.type() == MessageType.ERROR_RESPONSE) {
                ErrorPayload error = ProtocolJson.payload(message.payload(), ErrorPayload.class);
                throw new java.util.concurrent.CompletionException(
                        new RequestException(error.code(), error.message()));
            }
            if (message.type() != expectedResponse)
                throw new java.util.concurrent.CompletionException(new IOException(
                        "Unexpected response type: " + message.type()));
            return ProtocolJson.payload(message.payload(), responseType);
        });
    }

    /** Forces an immediate reconnect attempt; the worker also retries automatically. */
    public void reconnect() {
        Socket current = socket;
        if (current != null) {
            try { current.close(); } catch (IOException ignored) { }
        }
        worker.interrupt();
    }

    private void run() {
        boolean notifiedDown = false;
        while (running && !expired) {
            try (Socket connection = new Socket()) {
                socket = connection;
                connection.connect(new InetSocketAddress(config.host(), config.tcpPort()), 5_000);
                connection.setSoTimeout(15_000);
                DataInputStream input = new DataInputStream(connection.getInputStream());
                DataOutputStream stream = new DataOutputStream(connection.getOutputStream());
                UUID helloId = UUID.randomUUID();
                write(stream, ProtocolMessage.request(MessageType.SYSTEM_HELLO_REQUEST, helloId,
                        authToken, Map.of()));
                ProtocolMessage<JsonElement> hello = read(input);
                if (!helloId.equals(hello.requestId())) throw new IOException("Invalid HELLO response ID");
                if (hello.type() == MessageType.ERROR_RESPONSE) {
                    ErrorPayload error = ProtocolJson.payload(hello.payload(), ErrorPayload.class);
                    if ("AUTH_SESSION_EXPIRED".equals(error.code()) || "AUTH_REQUIRED".equals(error.code())) {
                        sessionExpired();
                        return;
                    }
                    throw new IOException("HELLO rejected: " + error.code());
                }
                if (hello.type() != MessageType.SYSTEM_HELLO_RESPONSE
                        || !ProtocolJson.payload(hello.payload(), Hello.class).authenticated())
                    throw new IOException("HELLO did not authenticate");
                output = stream;
                connected = true;
                notifiedDown = false;
                onConnected.accept(this);
                while (running && !expired) {
                    try {
                        accept(read(input));
                    } catch (SocketTimeoutException idle) {
                        request(MessageType.SYSTEM_PING, Map.of(), MessageType.SYSTEM_PONG, Pong.class)
                                .exceptionally(error -> null);
                    }
                }
            } catch (IOException | RuntimeException error) {
                if (running && !expired && !notifiedDown) {
                    notifiedDown = true;
                    onDisconnected.run();
                }
            } finally {
                connected = false;
                output = null;
                socket = null;
                failPending(new IOException("Socket disconnected"));
            }
            if (!running || expired) return;
            try {
                Thread.sleep(2_000);
            } catch (InterruptedException ignored) {
                // reconnect() wakes this loop early.
            }
        }
    }

    private void accept(ProtocolMessage<JsonElement> message) {
        if (message.type() == MessageType.AUTH_SESSION_EXPIRED_EVENT) {
            sessionExpired();
            return;
        }
        if (message.type().getKind() == MessageKind.EVENT) {
            onEvent.accept(message);
            return;
        }
        UUID requestId = message.requestId();
        CompletableFuture<ProtocolMessage<JsonElement>> waiting = pending.remove(requestId);
        if (waiting != null) waiting.complete(message);
        if (message.type() == MessageType.ERROR_RESPONSE) {
            ErrorPayload error = ProtocolJson.payload(message.payload(), ErrorPayload.class);
            if ("AUTH_REQUIRED".equals(error.code()) || "AUTH_SESSION_EXPIRED".equals(error.code()))
                sessionExpired();
        }
    }

    private void sessionExpired() {
        if (expired) return;
        expired = true;
        running = false;
        onSessionExpired.run();
        Socket current = socket;
        if (current != null) {
            try { current.close(); } catch (IOException ignored) { }
        }
    }

    private void send(ProtocolMessage<?> message) throws IOException {
        synchronized (writeLock) {
            DataOutputStream stream = output;
            if (!connected || stream == null) throw new IOException("Socket is disconnected");
            write(stream, message);
        }
    }

    private static void write(DataOutputStream output, ProtocolMessage<?> message) throws IOException {
        byte[] bytes = ProtocolJson.encode(message).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_FRAME_BYTES) throw new IOException("Request is too large");
        output.writeInt(bytes.length);
        output.write(bytes);
        output.flush();
    }

    private static ProtocolMessage<JsonElement> read(DataInputStream input) throws IOException {
        int length = input.readInt();
        if (length <= 0 || length > MAX_FRAME_BYTES) throw new IOException("Invalid response frame");
        byte[] bytes = input.readNBytes(length);
        if (bytes.length != length) throw new IOException("Truncated response frame");
        try {
            return ProtocolJson.decode(new String(bytes, StandardCharsets.UTF_8));
        } catch (RuntimeException error) {
            throw new IOException("Invalid response JSON", error);
        }
    }

    private void failPending(IOException error) {
        pending.forEach((id, future) -> {
            if (pending.remove(id, future)) future.completeExceptionally(error);
        });
    }

    @Override public void close() {
        running = false;
        reconnect();
        failPending(new IOException("Socket client closed"));
    }

    private record Hello(boolean authenticated) { }
    private record Pong(boolean ok) { }
}
