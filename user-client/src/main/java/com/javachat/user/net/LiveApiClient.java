package com.javachat.user.net;

import com.javachat.shared.json.Json;
import com.javachat.shared.dto.ChatDtos.MessageHistoryResponse;
import com.javachat.shared.dto.ProtocolMessage;
import com.javachat.shared.dto.AiDtos;
import com.google.gson.JsonElement;
import com.javachat.user.mock.MockChatStore;
import com.javachat.user.crypto.GroupMessageCrypto;
import com.javachat.user.crypto.LocalIdentityStore;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.util.Base64;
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
    private volatile long authenticatedUserId;
    private volatile KeyPair encryptionIdentity;
    private volatile List<Long> onlineFriendIdsAtLogin = List.of();

    public enum PinMode { CREATE, LEGACY_LOCKED, UNLOCK, UNAVAILABLE }
    private KeyPair legacyIdentity;
    private volatile boolean trusted;
    private int failures;
    private long retryAfter;
    private volatile java.util.Set<Long> directIds = java.util.Set.of();

    private final Path identities;

    public LiveApiClient() throws IOException {
        this(ClientNetworkConfig.load(), Path.of(System.getProperty("user.home"), ".java-chat", "identities"),
                System.getenv("JAVA_CHAT_API_URL"));
    }

    LiveApiClient(ClientNetworkConfig config, Path identities, String override) throws IOException {
        this.identities = identities;
        networkConfig = config;
        base = override == null ? config.httpBase() : URI.create(override);
        if (!"http".equals(base.getScheme()) || base.getHost() == null
                || !InetAddress.getByName(base.getHost()).isLoopbackAddress()) {
            throw new IllegalArgumentException("Development API URL must use HTTP on loopback");
        }
    }

    public Map<String, Object> snapshot() throws IOException {
        if (isEncryptionUnlocked()) return decodeMessages(request("GET", "/api/snapshot", null));
        var data = request("GET", "/api/snapshot/direct", null);
        var ids = new java.util.HashSet<Long>();
        for (Object item : Json.array(data.get("conversations"))) {
            var row = Json.object(item);
            if (!"DIRECT".equals(row.get("type"))) throw new IOException("Unexpected group data");
            ids.add(((Number) row.get("id")).longValue());
        }
        directIds = java.util.Set.copyOf(ids);
        return data;
    }

    public MessageHistoryResponse messageHistory(long conversationId, Long beforeId, int limit)
            throws IOException {
        if (!isEncryptionUnlocked() && !directIds.contains(conversationId))
            throw new IOException("Hãy mở khóa chat nhóm trước.");
        String path = "/api/messages/history?conversationId=" + conversationId + "&limit=" + limit
                + (beforeId == null ? "" : "&beforeId=" + beforeId);
        Map<String, Object> page = decodeMessages(request("GET", path, null));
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

    public AiDtos.ChatResponse aiChat(AiDtos.ChatRequest request) throws IOException {
        Map<String, Object> result = post("/api/ai/chat", Map.of(
                "conversationId", request.conversationId(), "prompt", request.prompt(),
                "action", request.action().name()));
        return new AiDtos.ChatResponse(((Number) result.get("requestId")).longValue(),
                (String) result.get("response"), (String) result.get("model"),
                ((Number) result.get("inputTokens")).intValue(),
                ((Number) result.get("outputTokens")).intValue());
    }

    public long login(String login, String password) throws IOException {
        Map<String, Object> result = post("/api/auth/login", Map.of(
                "login", login, "password", password));
        return startSession(result, password);
    }

    public long loginWithGoogle(String idToken) throws IOException {
        return startSession(post("/api/auth/google", Map.of("idToken", idToken)), null);
    }

    private long startSession(Map<String, Object> result, String password) {
        token = String.valueOf(result.get("token"));
        onlineFriendIdsAtLogin = Json.array(result.get("onlineFriendIds")).stream()
                .map(value -> ((Number) value).longValue()).toList();
        authenticatedUserId = ((Number) result.get("userId")).longValue();
        encryptionIdentity = null;
        legacyIdentity = null;
        directIds = java.util.Set.of();
        trusted = false;
        PinMode mode = pinMode();
        if (mode == PinMode.UNLOCK) {
            var remembered = LocalIdentityStore.remembered(identityFile(), java.time.Instant.now());
            if (remembered != null) {
                try {
                    registerIdentity(remembered);
                    trusted = true;
                } catch (IOException unavailable) {
                    // A failed registration must not prevent access to direct chats.
                }
            }
        } else if (mode == PinMode.LEGACY_LOCKED && password != null) {
            char[] previous = password.toCharArray();
            try {
                legacyIdentity = LocalIdentityStore.load(identityFile(), previous);
            } catch (IOException | GeneralSecurityException ignored) {
                // A password change can leave the old file protected by a previous password.
            } finally {
                java.util.Arrays.fill(previous, '\0');
            }
        }
        return authenticatedUserId;
    }

    Path identityFile() {
        String server = Base64.getUrlEncoder().withoutPadding().encodeToString(
                base.resolve("/").toString().getBytes(StandardCharsets.UTF_8));
        return identities.resolve(server).resolve(authenticatedUserId + ".key");
    }

    public PinMode pinMode() {
        if (token == null || authenticatedUserId <= 0) return PinMode.UNAVAILABLE;
        Path file = identityFile();
        if (Files.notExists(file)) return PinMode.CREATE;
        try {
            if (LocalIdentityStore.usesPin(file)) return PinMode.UNLOCK;
            return legacyIdentity == null ? PinMode.LEGACY_LOCKED : PinMode.CREATE;
        } catch (IOException error) {
            return PinMode.UNAVAILABLE;
        }
    }

    public boolean isTrusted() {
        return trusted && isEncryptionUnlocked();
    }

    public void forgetDevice() throws IOException {
        LocalIdentityStore.forget(identityFile());
        trusted = false;
    }

    public synchronized void unlockGroupPin(PinMode expected, char[] pin, boolean remember) throws IOException {
        encryptionIdentity = null;
        PinMode mode = pinMode();
        if (mode == PinMode.UNAVAILABLE || mode == PinMode.LEGACY_LOCKED || expected != mode)
            throw new IOException("Không thể mở dữ liệu nhóm. Hãy thử lại trên máy đã dùng.");
        long remaining = retryAfter - System.currentTimeMillis();
        if (remaining > 0) throw new IOException("Vui lòng thử lại sau " + ((remaining + 999) / 1000) + " giây.");
        Path file = identityFile();
        KeyPair identity;
        try {
            if (mode == PinMode.UNLOCK) {
                identity = LocalIdentityStore.loadPin(file, pin);
            } else {
                identity = legacyIdentity;
                boolean migrate = identity != null;
                if (!migrate) identity = GroupMessageCrypto.generateIdentity();
                LocalIdentityStore.savePin(file, pin, identity, migrate);
                legacyIdentity = null;
            }
        } catch (javax.crypto.AEADBadTagException wrong) {
            if (++failures >= 5) {
                failures = 0;
                retryAfter = System.currentTimeMillis() + 30_000;
                throw new IOException("Nhập sai 5 lần. Vui lòng chờ 30 giây rồi thử lại.");
            }
            throw new IOException("Mã PIN chưa đúng. Hãy nhập lại 6 chữ số.");
        } catch (GeneralSecurityException | IOException error) {
            throw new IOException("Không thể đọc hoặc lưu khóa nhóm trên máy này.", error);
        }
        failures = 0;
        registerIdentity(identity);
        trusted = false;
        try {
            if (remember) {
                LocalIdentityStore.remember(file, identity, java.time.Instant.now());
                trusted = true;
            } else LocalIdentityStore.forget(file);
        } catch (IOException error) {
            throw new IOException("Đã mở nhóm nhưng chưa lưu được tùy chọn ghi nhớ máy.", error);
        }
    }

    private void registerIdentity(KeyPair identity) throws IOException {
        try {
            post("/api/encryption/identity", Map.of("publicKey",
                    Base64.getEncoder().encodeToString(identity.getPublic().getEncoded())));
        } catch (IOException error) {
            if (error instanceof ApiException api && api.statusCode() == 400)
                throw new IOException("Hãy dùng máy đã thiết lập chat nhóm cho tài khoản này.", error);
            throw new IOException("Đã lưu PIN. Hãy kiểm tra kết nối rồi nhập lại mã.", error);
        }
        encryptionIdentity = identity;
    }

    public Map<String, Object> prepareRotation(long conversationId, Long added, Long removed)
            throws IOException {
        requireIdentity();
        var input = new java.util.LinkedHashMap<String, Object>();
        input.put("conversationId", conversationId);
        if (added != null) input.put("addedUserId", added);
        return wrapGroupKey(post("/api/encryption/group/recipients", input), removed);
    }

    public Map<String, Object> prepareInitialRotation(List<Long> memberIds) throws IOException {
        requireIdentity();
        return wrapGroupKey(post("/api/encryption/group/initial-recipients", Map.of("memberIds", memberIds)), null);
    }

    private Map<String, Object> wrapGroupKey(Map<String, Object> plan, Long removed) throws IOException {
        try {
            var aes = GroupMessageCrypto.generateConversationKey();
            var factory = java.security.KeyFactory.getInstance("RSA");
            var envelopes = new java.util.LinkedHashMap<String, String>();
            for (Object item : Json.array(plan.get("recipients"))) {
                var row = Json.object(item);
                long id = ((Number) row.get("user_id")).longValue();
                if (removed != null && id == removed) continue;
                if (!(row.get("public_key") instanceof String key))
                    throw new IOException("Thành viên " + id + " chưa thiết lập khóa mã hóa.");
                var publicKey = factory.generatePublic(new java.security.spec.X509EncodedKeySpec(
                        Base64.getDecoder().decode(key)));
                envelopes.put(Long.toString(id), GroupMessageCrypto.wrap(aes, publicKey));
            }
            return Map.of("expectedVersion", plan.get("keyVersion"), "envelopes", envelopes);
        } catch (GeneralSecurityException | IllegalArgumentException error) {
            throw new IOException("Không thể tạo khóa nhóm.", error);
        }
    }

    public void initializeGroupEncryption(long conversationId) throws IOException {
        var state = post("/api/encryption/group/state", Map.of("conversationId", conversationId));
        if (((Number) state.get("keyVersion")).longValue() == 0 || Boolean.TRUE.equals(state.get("rekeyRequired"))) {
            post("/api/encryption/group/initialize", Map.of("conversationId", conversationId,
                    "rotation", prepareRotation(conversationId, null, null)));
        }
    }

    public void encryptGroupMessage(long conversationId, Map<String, Object> body) throws IOException {
        initializeGroupEncryption(conversationId);
        var state = post("/api/encryption/group/state", Map.of("conversationId", conversationId));
        long version = ((Number) state.get("keyVersion")).longValue();
        try {
            var key = groupKey(state, version, requireIdentity());
            if (key == null) throw new IOException("Không tìm thấy khóa hiện tại của nhóm.");
            var encrypted = GroupMessageCrypto.encrypt(key, conversationId, authenticatedUserId, version,
                    (String) body.get("content"));
            body.put("content", encrypted.ciphertext());
            body.put("groupKeyVersion", encrypted.keyVersion());
            body.put("encryptionNonce", encrypted.nonce());
        } catch (GeneralSecurityException | IllegalArgumentException error) {
            throw new IOException("Không thể mã hóa tin nhắn.", error);
        }
    }

    public Map<String, Object> decodeMessage(Map<String, Object> row) throws IOException {
        return decodeMessage(row, new java.util.HashMap<>());
    }

    private Map<String, Object> decodeMessages(Map<String, Object> payload) throws IOException {
        var states = new java.util.HashMap<Long, Map<String, Object>>();
        var decoded = new java.util.ArrayList<Map<String, Object>>();
        for (Object message : Json.array(payload.get("messages"))) {
            decoded.add(decodeMessage(Json.object(message), states));
        }
        var result = new java.util.LinkedHashMap<>(payload);
        result.put("messages", decoded);
        return result;
    }

    private Map<String, Object> decodeMessage(Map<String, Object> row, Map<Long, Map<String, Object>> states)
            throws IOException {
        if (!(row.get("group_key_version") instanceof Number version) || "DELETED".equals(row.get("status")))
            return row;
        var result = new java.util.LinkedHashMap<>(row);
        result.put("content", "[Tin nhắn mã hóa]");
        KeyPair identity = encryptionIdentity;
        if (identity == null || !(row.get("sender_id") instanceof Number sender)) return result;
        long id = ((Number) row.get("conversation_id")).longValue();
        var state = states.get(id);
        if (state == null) {
            state = post("/api/encryption/group/state", Map.of("conversationId", id));
            states.put(id, state);
        }
        try {
            var key = groupKey(state, version.longValue(), identity);
            if (key != null) result.put("content", GroupMessageCrypto.decrypt(key, id, sender.longValue(),
                    new GroupMessageCrypto.EncryptedText(version.longValue(), (String) row.get("encryption_nonce"),
                            (String) row.get("content"))));
        } catch (GeneralSecurityException | IllegalArgumentException error) {
            result.put("content", "[Không thể giải mã tin nhắn]");
        }
        return result;
    }

    private static javax.crypto.SecretKey groupKey(Map<String, Object> state, long version, KeyPair identity)
            throws GeneralSecurityException {
        for (Object item : Json.array(state.get("envelopes"))) {
            var row = Json.object(item);
            if (((Number) row.get("key_version")).longValue() == version)
                return GroupMessageCrypto.unwrap((String) row.get("wrapped_key"), identity.getPrivate());
        }
        return null;
    }

    private KeyPair requireIdentity() throws IOException {
        KeyPair identity = encryptionIdentity;
        if (identity == null) throw new IOException("Chưa mở khóa mã hóa trên thiết bị này.");
        return identity;
    }

    public boolean isEncryptionUnlocked() {
        return encryptionIdentity != null;
    }

    public List<Long> onlineFriendIdsAtLogin() {
        return onlineFriendIdsAtLogin;
    }

    public void logout() throws IOException {
        try {
            post("/api/auth/logout", Map.of());
        } finally {
            token = null;
            encryptionIdentity = null;
            authenticatedUserId = 0;
            legacyIdentity = null;
            directIds = java.util.Set.of();
        }
    }

    public void changePassword(String currentPassword, String newPassword) throws IOException {
        post("/api/auth/change-password", Map.of(
                "currentPassword", currentPassword, "newPassword", newPassword));
        token = null;
        encryptionIdentity = null;
        authenticatedUserId = 0;
        legacyIdentity = null;
        directIds = java.util.Set.of();
    }

    private Map<String, Object> request(String method, String path, Object body) throws IOException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(base.resolve(path))
                .timeout(Duration.ofSeconds("/api/ai/chat".equals(path) ? 45 : 20))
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
