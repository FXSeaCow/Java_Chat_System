package com.javachat.user.net;

import com.javachat.user.crypto.GroupMessageCrypto;
import com.javachat.user.crypto.LocalIdentityStore;
import com.javachat.user.net.LiveApiClient.PinMode;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;

public final class GroupPinSmokeTest {
    public static void main(String[] args) throws Exception {
        var root = Files.createTempDirectory("test-pin-");
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var registrations = new AtomicInteger();
        var full = new AtomicInteger();
        var leaked = new AtomicBoolean();
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (body.contains("012345")) leaked.set(true);
            String response = switch (exchange.getRequestURI().getPath()) {
                case "/api/auth/login", "/api/auth/google" -> "{\"token\":\"test\",\"userId\":7,\"onlineFriendIds\":[]}";
                case "/api/encryption/identity" -> {
                    registrations.incrementAndGet();
                    yield "{}";
                }
                case "/api/snapshot/direct" -> "{\"conversations\":[{\"id\":1,\"type\":\"DIRECT\"}],\"messages\":[]}";
                case "/api/snapshot" -> {
                    full.incrementAndGet();
                    yield "{\"messages\":[]}";
                }
                default -> "{}";
            };
            try (exchange) {
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            var config = new ClientNetworkConfig("127.0.0.1", server.getAddress().getPort(), 9090);
            var api = new LiveApiClient(config, root, null);
            api.login("demo", "password");
            var file = api.identityFile();
            char[] pin = "012345".toCharArray();
            api.logout();
            api.loginWithGoogle("test-id-token");
            assert !Files.exists(file) && api.pinMode() == PinMode.CREATE;
            api.snapshot();
            assert full.get() == 0 && registrations.get() == 0;
            api.unlockGroupPin(PinMode.CREATE, pin, false);
            var original = LocalIdentityStore.loadPin(file, pin).getPublic();
            api.logout();
            api.login("demo", "password");
            assert api.pinMode() == PinMode.UNLOCK && !api.isEncryptionUnlocked();
            try {
                api.unlockGroupPin(PinMode.UNLOCK, "999999".toCharArray(), false);
                throw new AssertionError("Accepted wrong PIN");
            } catch (IOException expected) {
                assert expected.getMessage().contains("PIN chưa đúng") : expected;
            }
            api.snapshot();
            assert full.get() == 0 && registrations.get() == 1 && !api.isEncryptionUnlocked();
            try {
                api.messageHistory(2, null, 20);
                throw new AssertionError("History available while locked");
            } catch (IOException expected) {
                assert expected.getMessage().contains("mở khóa");
            }
            api.unlockGroupPin(PinMode.UNLOCK, pin, false);
            api.snapshot();
            assert full.get() == 1 && api.isEncryptionUnlocked();
            assert original.equals(LocalIdentityStore.loadPin(file, pin).getPublic());
            api.logout();
            if (LocalIdentityStore.supportsTrust()) {
                api.login("demo", "reset password");
                assert !api.isEncryptionUnlocked();
                api.unlockGroupPin(PinMode.UNLOCK, pin, true);
                assert api.isTrusted();
                api.logout();
                api = new LiveApiClient(config, root, null);
                api.loginWithGoogle("test-id-token");
                assert api.isTrusted() && api.isEncryptionUnlocked();
                api.forgetDevice();
                api.logout();
                api.login("demo", "another reset");
                assert !api.isTrusted() && !api.isEncryptionUnlocked();
                api.unlockGroupPin(PinMode.UNLOCK, pin, true);
                api.logout();
                assert LocalIdentityStore.remembered(file, java.time.Instant.now().plusSeconds(31 * 86400L)) == null;
                api.login("demo", "another reset");
                assert !api.isEncryptionUnlocked();
                api.logout();
                System.out.println("Windows trust, reset, revoke and expiry passed");
            }
            for (boolean changed : new boolean[]{false, true}) {
                Files.delete(file);
                var pair = GroupMessageCrypto.generateIdentity();
                char[] old = "original".toCharArray();
                LocalIdentityStore.saveNew(file, old, pair);
                api.login("demo", changed ? "new password" : "original");
                assert !api.isEncryptionUnlocked();
                if (changed) {
                    assert api.pinMode() == PinMode.LEGACY_LOCKED;
                    api.logout();
                    api.loginWithGoogle("test-id-token");
                    assert api.pinMode() == PinMode.LEGACY_LOCKED && !api.isEncryptionUnlocked();
                    try {
                        api.unlockGroupPin(PinMode.CREATE, pin, true);
                        throw new AssertionError("Overwrote old identity");
                    } catch (IOException expected) {
                        assert !LocalIdentityStore.usesPin(file);
                        assert pair.getPublic().equals(LocalIdentityStore.load(file, old).getPublic());
                    }
                    api.logout();
                    continue;
                }
                assert api.pinMode() == PinMode.CREATE;
                api.unlockGroupPin(api.pinMode(), pin, false);
                assert pair.getPublic().equals(LocalIdentityStore.loadPin(file, pin).getPublic());
                api.logout();
            }
            assert !leaked.get();
            System.out.println("GroupPinSmokeTest passed");
        } finally {
            server.stop(0);
            try (var paths = Files.walk(root)) {
                for (var path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }
}
