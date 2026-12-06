package com.javachat.user.crypto;

import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.util.Arrays;

public final class GroupEncryptionSmokeTest {
    public static void main(String[] args) throws Exception {
        var owner = GroupMessageCrypto.generateIdentity();
        var removed = GroupMessageCrypto.generateIdentity();
        var added = GroupMessageCrypto.generateIdentity();
        var oldKey = GroupMessageCrypto.generateConversationKey();
        var newKey = GroupMessageCrypto.generateConversationKey();
        String oldEnvelope = GroupMessageCrypto.wrap(oldKey, removed.getPublic());
        String newEnvelope = GroupMessageCrypto.wrap(newKey, added.getPublic());
        var oldMessage = GroupMessageCrypto.encrypt(oldKey, 1, 2, 1, "Tin nhắn cũ");
        var newMessage = GroupMessageCrypto.encrypt(newKey, 1, 2, 2, "Tin nhắn mới");
        var oldRecipientKey = GroupMessageCrypto.unwrap(oldEnvelope, removed.getPrivate());
        var newRecipientKey = GroupMessageCrypto.unwrap(newEnvelope, added.getPrivate());
        require("Tin nhắn cũ".equals(GroupMessageCrypto.decrypt(oldRecipientKey, 1, 2, oldMessage)));
        require("Tin nhắn mới".equals(GroupMessageCrypto.decrypt(newRecipientKey, 1, 2, newMessage)));
        rejects(() -> GroupMessageCrypto.unwrap(newEnvelope, removed.getPrivate()));
        rejects(() -> GroupMessageCrypto.unwrap(oldEnvelope, added.getPrivate()));
        rejects(() -> GroupMessageCrypto.decrypt(oldRecipientKey, 1, 2, newMessage));
        rejects(() -> GroupMessageCrypto.decrypt(newRecipientKey, 1, 3, newMessage));
        require(!newMessage.nonce().equals(GroupMessageCrypto.encrypt(newKey, 1, 2, 2, "Tin nhắn mới").nonce()));

        var directory = Files.createTempDirectory("java-chat-identity-test-");
        var file = directory.resolve("identity.key");
        char[] password = "test-only password".toCharArray();
        try {
            LocalIdentityStore.saveNew(file, password, owner);
            var restored = LocalIdentityStore.load(file, password);
            require(Arrays.equals(owner.getPublic().getEncoded(), restored.getPublic().getEncoded()));
            require(Arrays.equals(owner.getPrivate().getEncoded(), restored.getPrivate().getEncoded()));
            rejects(() -> LocalIdentityStore.load(file, "wrong password".toCharArray()));
        } finally {
            Arrays.fill(password, '\0');
            Files.deleteIfExists(file);
            Files.deleteIfExists(directory);
        }
        System.out.println("GroupEncryptionSmokeTest passed");
    }

    private static void rejects(CryptoAction action) throws Exception {
        try {
            action.run();
        } catch (GeneralSecurityException expected) {
            return;
        }
        throw new AssertionError("Expected cryptographic authentication failure");
    }

    private static void require(boolean condition) {
        if (!condition) throw new AssertionError("Group encryption check failed");
    }

    @FunctionalInterface
    private interface CryptoAction {
        void run() throws Exception;
    }
}
