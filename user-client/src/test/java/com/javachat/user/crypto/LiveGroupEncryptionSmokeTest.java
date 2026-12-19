package com.javachat.user.crypto;

import com.javachat.shared.json.Json;
import com.javachat.shared.protocol.MessageType;
import com.javachat.user.net.LiveApiClient;

import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Run against a disposable API/database with three seeded users and a shared fixture password. */
public final class LiveGroupEncryptionSmokeTest {
    public static void main(String[] args) throws Exception {
        String password = System.getenv("JAVA_CHAT_TEST_PASSWORD");
        if (password == null) throw new IllegalArgumentException("Set JAVA_CHAT_TEST_PASSWORD");
        var owner = new LiveApiClient();
        var existing = new LiveApiClient();
        var added = new LiveApiClient();
        enroll(owner, "an.nguyen", password);
        long existingId = enroll(existing, "bao.tran", password);
        long addedId = enroll(added, "chi.le", password);
        try {
            ensureFriends(owner, existing, existingId);
            ensureFriends(owner, added, addedId);
            List<Long> members = List.of(existingId);
            long group = ((Number) owner.post("/api/groups", Map.of(
                    "name", "JC-112 smoke", "description", "", "memberIds", members,
                    "rotation", owner.prepareInitialRotation(members))).get("id")).longValue();
            var first = encrypted(owner, group, "Tin đầu");
            var connected = new CompletableFuture<Void>();
            var event = new CompletableFuture<Boolean>();
            try (var socket = existing.openSocket(message -> {
                if (message.type() == MessageType.MESSAGE_CREATED_EVENT) {
                    var data = message.payload().getAsJsonObject();
                    event.complete(data.has("groupKeyVersion") && !data.get("groupKeyVersion").isJsonNull()
                            && !data.get("content").getAsString().equals("Tin đầu"));
                }
            }, ignored -> connected.complete(null), () -> { }, () -> { })) {
                connected.get(8, TimeUnit.SECONDS);
                var receipt = owner.post("/api/messages", first);
                require(!"Tin đầu".equals(Json.object(receipt.get("message")).get("content")));
                require(event.get(8, TimeUnit.SECONDS));
            }
            require(messages(existing, group).equals(List.of("Tin đầu")));
            require(existing.snapshot().containsKey("messages"));

            var beforeAdd = owner.prepareRotation(group, addedId, null);
            owner.post("/api/groups/add-member", Map.of("conversationId", group, "userId", addedId,
                    "rotation", beforeAdd));
            require(messages(added, group).isEmpty());
            require(hasSystemNotice(added, group, "đã thêm"));
            var stale = encrypted(owner, group, "Phiên bản cũ");
            owner.post("/api/messages", encrypted(owner, group, "Sau khi thêm"));

            owner.post("/api/groups/remove-member", Map.of("conversationId", group, "userId", existingId,
                    "rotation", owner.prepareRotation(group, null, existingId)));
            reject(() -> owner.post("/api/messages", stale));
            reject(() -> existing.post("/api/messages", first));
            reject(() -> owner.post("/api/messages", Map.of("conversationId", group, "content", "plaintext")));
            owner.post("/api/messages", encrypted(owner, group, "Sau khi xóa"));
            require(messages(existing, group).equals(List.of("Tin đầu", "Sau khi thêm")));
            require(messages(added, group).equals(List.of("Sau khi thêm", "Sau khi xóa")));
            require(messages(owner, group).equals(List.of("Tin đầu", "Sau khi thêm", "Sau khi xóa")));
            require(hasSystemNotice(existing, group, "đã xóa"));
            require(existing.snapshot().containsKey("messages"));
            var latest = existing.messageHistory(group, null, 1);
            require(latest.hasMore() && latest.messages().getFirst().content().contains("đã xóa"));
            require("Sau khi thêm".equals(existing.messageHistory(group, latest.nextBeforeMessageId(), 1)
                    .messages().getFirst().content()));

            var beforeLeave = encrypted(owner, group, "Khóa trước khi rời");
            added.post("/api/groups/remove-member", Map.of("conversationId", group, "userId", addedId));
            require(hasSystemNotice(owner, group, "đã rời nhóm"));
            reject(() -> owner.post("/api/messages", beforeLeave));
            owner.post("/api/messages", encrypted(owner, group, "Sau khi rời"));
            require(messages(owner, group).contains("Sau khi rời"));
            require(!messages(added, group).contains("Sau khi rời"));
            System.out.println("LiveGroupEncryptionSmokeTest passed");
        } finally {
            owner.logout();
            existing.logout();
            added.logout();
        }
    }

    private static long enroll(LiveApiClient api, String user, String password) throws IOException {
        long id = api.login(user, password);
        char[] secret = java.util.Objects.requireNonNull(System.getenv("JAVA_CHAT_TEST_PIN"), "Set JAVA_CHAT_TEST_PIN").toCharArray();
        try {
            api.unlockGroupPin(api.pinMode(), secret, false);
            return id;
        } finally {
            Arrays.fill(secret, '\0');
        }
    }

    private static Map<String, Object> encrypted(LiveApiClient api, long group, String content) throws IOException {
        var body = new LinkedHashMap<String, Object>(Map.of("conversationId", group, "content", content,
                "clientRequestId", UUID.randomUUID().toString()));
        api.encryptGroupMessage(group, body);
        return body;
    }

    private static List<String> messages(LiveApiClient api, long group) throws IOException {
        return api.messageHistory(group, null, 30).messages().stream()
                .filter(message -> message.messageType() == com.javachat.shared.model.ChatMessageType.TEXT)
                .map(message -> message.content()).toList();
    }

    private static boolean hasSystemNotice(LiveApiClient api, long group, String text) throws IOException {
        return api.messageHistory(group, null, 30).messages().stream()
                .anyMatch(message -> message.messageType() == com.javachat.shared.model.ChatMessageType.SYSTEM
                        && message.content().contains(text));
    }

    private static void ensureFriends(LiveApiClient owner, LiveApiClient other, long otherId) throws IOException {
        var snapshot = owner.snapshot();
        long ownerId = ((Number) snapshot.get("currentUserId")).longValue();
        var existing = Json.array(snapshot.get("friendships")).stream().map(Json::object)
                .filter(row -> ((Number) row.get("requester_id")).longValue() == otherId
                        || ((Number) row.get("addressee_id")).longValue() == otherId).findFirst();
        if (existing.isPresent() && "ACCEPTED".equals(existing.get().get("status"))) return;
        if (existing.isEmpty()) {
            owner.post("/api/friend-requests", Map.of("addresseeId", otherId));
            existing = Json.array(other.snapshot().get("friendships")).stream().map(Json::object)
                    .filter(row -> ((Number) row.get("requester_id")).longValue() == ownerId).findFirst();
        }
        var request = existing.orElseThrow();
        long recipient = ((Number) request.get("addressee_id")).longValue();
        (recipient == ownerId ? owner : other).post("/api/friend-requests/respond",
                Map.of("friendshipId", request.get("id"), "accept", true));
    }

    private static void reject(RemoteAction action) throws IOException {
        try {
            action.run();
        } catch (LiveApiClient.ApiException expected) {
            if (expected.statusCode() == 400) return;
            throw expected;
        }
        throw new AssertionError("Expected an invalid request to be rejected");
    }

    private static void require(boolean condition) {
        if (!condition) throw new AssertionError("Live group encryption check failed");
    }

    @FunctionalInterface
    private interface RemoteAction {
        void run() throws IOException;
    }
}
