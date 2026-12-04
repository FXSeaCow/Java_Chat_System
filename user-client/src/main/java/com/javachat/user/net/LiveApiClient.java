package com.javachat.user.net;

import com.javachat.shared.json.Json;
import com.javachat.shared.dto.ChatDtos.MessageHistoryResponse;
import com.javachat.shared.dto.ProtocolMessage;
import com.google.gson.JsonElement;
import com.javachat.user.mock.MockChatStore;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.List;
import java.util.function.Consumer;
import com.javachat.shared.dto.AuthDtos.PresenceChangedEvent;
import com.javachat.shared.model.ChatMessage;

/** HTTP client for the loopback Java server. Database credentials never enter requests. */
public final class LiveApiClient {
    public static final class ApiException extends IOException {
        private final int statusCode;

        public ApiException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public int statusCode() { return statusCode; }
    }
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();
    private final URI base;
    private final ClientNetworkConfig networkConfig;
    private volatile String token;
    private volatile List<Long> onlineFriendIdsAtLogin = List.of();

    public LiveApiClient() throws IOException {
        networkConfig = ClientNetworkConfig.load();
        String value = System.getenv().getOrDefault("JAVA_CHAT_API_URL", networkConfig.httpBase().toString());
        base = URI.create(value);
        if (!"http".equals(base.getScheme()) || base.getHost() == null
                || !InetAddress.getByName(base.getHost()).isLoopbackAddress()) {
            throw new IllegalArgumentException("Development API URL must use HTTP on loopback");
        }
    }

    public Map<String, Object> snapshot() throws IOException {
        return request("GET", "/api/snapshot", null);
    }

    public MessageHistoryResponse messageHistory(long conversationId, Long beforeId, int limit)
            throws IOException {
        String path = "/api/messages/history?conversationId=" + conversationId + "&limit=" + limit
                + (beforeId == null ? "" : "&beforeId=" + beforeId);
        Map<String, Object> page = request("GET", path, null);
        Long next = page.get("nextBeforeMessageId") instanceof Number number ? number.longValue() : null;
        return new MessageHistoryResponse(MockChatStore.parseMessageRows(page), next,
                Boolean.TRUE.equals(page.get("hasMore")));
    }

    public List<Long> onlineFriendIds() throws IOException {
        return Json.array(request("GET", "/api/presence", null).get("onlineFriendIds"))
                .stream().map(value -> ((Number) value).longValue()).toList();
    }

    public PresenceSocketClient listenForPresence(Consumer<PresenceChangedEvent> onEvent) {
        return listenForEvents(onEvent, message -> { });
    }

    public PresenceSocketClient listenForEvents(Consumer<PresenceChangedEvent> onEvent,
                                               Consumer<ChatMessage> onMessage) {
        return listenForEvents(onEvent, onMessage, () -> { });
    }

    public PresenceSocketClient listenForEvents(Consumer<PresenceChangedEvent> onEvent,
                                               Consumer<ChatMessage> onMessage, Runnable onConnected) {
        if (token == null) throw new IllegalStateException("Login is required");
        return new PresenceSocketClient(base.getHost(), networkConfig.tcpPort(), token,
                onEvent, onMessage, onConnected);
    }

    public SocketApiClient openSocket(Consumer<ProtocolMessage<JsonElement>> onEvent,
                                      Consumer<SocketApiClient> onConnected,
                                      Runnable onDisconnected, Runnable onSessionExpired) {
        if (token == null) throw new IllegalStateException("Login is required");
        return new SocketApiClient(new ClientNetworkConfig(base.getHost(), networkConfig.httpPort(),
                networkConfig.tcpPort()), token, onEvent, onConnected, onDisconnected, onSessionExpired);
    }

    public Map<String, Object> post(String path, Map<String, Object> body) throws IOException {
        return request("POST", path, body);
    }

    public long login(String login, String password) throws IOException {
        Map<String, Object> result = post("/api/auth/login", Map.of(
                "login", login, "password", password));
        token = String.valueOf(result.get("token"));
        onlineFriendIdsAtLogin = Json.array(result.get("onlineFriendIds")).stream()
                .map(value -> ((Number) value).longValue()).toList();
        return ((Number) result.get("userId")).longValue();
    }

    public List<Long> onlineFriendIdsAtLogin() {
        return onlineFriendIdsAtLogin;
    }

    public void logout() throws IOException {
        try {
            post("/api/auth/logout", Map.of());
        } finally {
            token = null;
        }
    }

    public void changePassword(String currentPassword, String newPassword) throws IOException {
        post("/api/auth/change-password", Map.of(
                "currentPassword", currentPassword, "newPassword", newPassword));
        token = null;
    }

    private Map<String, Object> request(String method, String path, Object body) throws IOException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(base.resolve(path))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("User-Agent", "E-Chat User Desktop");
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if ("POST".equals(method)) {
            builder.header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(Json.stringify(body), StandardCharsets.UTF_8));
        } else builder.GET();
        try {
            HttpResponse<String> response = client.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            Map<String, Object> value = Json.object(Json.parse(response.body()));
            if (response.statusCode() < 200 || response.statusCode() >= 300)
                throw new ApiException(response.statusCode(),
                        String.valueOf(value.getOrDefault("error", "HTTP " + response.statusCode())));
            return value;
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException("API request interrupted", error);
        } catch (IllegalArgumentException error) {
            throw new IOException("Invalid API response", error);
        }
    }
}
