package com.javachat.user.crypto;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.MGF1ParameterSpec;
import java.util.Base64;

/** Client-side operations for versioned conversation keys and text messages. */
public final class GroupMessageCrypto {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final OAEPParameterSpec OAEP = new OAEPParameterSpec(
            "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private GroupMessageCrypto() {
    }

    public record EncryptedText(long keyVersion, String nonce, String ciphertext) {
    }

    public static KeyPair generateIdentity() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(3072, RANDOM);
        return generator.generateKeyPair();
    }

    public static SecretKey generateConversationKey() throws GeneralSecurityException {
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        generator.init(256, RANDOM);
        return generator.generateKey();
    }

    public static String wrap(SecretKey key, PublicKey recipient) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPPadding");
        cipher.init(Cipher.WRAP_MODE, recipient, OAEP, RANDOM);
        return Base64.getEncoder().encodeToString(cipher.wrap(key));
    }

    public static SecretKey unwrap(String wrapped, PrivateKey recipient) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPPadding");
        cipher.init(Cipher.UNWRAP_MODE, recipient, OAEP);
        return (SecretKey) cipher.unwrap(Base64.getDecoder().decode(wrapped), "AES", Cipher.SECRET_KEY);
    }

    public static EncryptedText encrypt(SecretKey key, long conversationId, long senderId, long keyVersion,
                                        String plaintext) throws GeneralSecurityException {
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(nonce);
        Cipher cipher = messageCipher(Cipher.ENCRYPT_MODE, key, nonce, conversationId, senderId, keyVersion);
        return new EncryptedText(keyVersion, Base64.getEncoder().encodeToString(nonce),
                Base64.getEncoder().encodeToString(cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8))));
    }

    public static String decrypt(SecretKey key, long conversationId, long senderId, EncryptedText message)
            throws GeneralSecurityException {
        byte[] nonce = Base64.getDecoder().decode(message.nonce());
        Cipher cipher = messageCipher(Cipher.DECRYPT_MODE, key, nonce, conversationId, senderId,
                message.keyVersion());
        return new String(cipher.doFinal(Base64.getDecoder().decode(message.ciphertext())), StandardCharsets.UTF_8);
    }

    private static Cipher messageCipher(int mode, SecretKey key, byte[] nonce, long conversationId,
                                        long senderId, long keyVersion) throws GeneralSecurityException {
        if (nonce.length != NONCE_BYTES || conversationId <= 0 || senderId <= 0 || keyVersion <= 0) {
            throw new GeneralSecurityException("Invalid encrypted message metadata");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD(ByteBuffer.allocate(3 * Long.BYTES)
                .putLong(conversationId).putLong(senderId).putLong(keyVersion).array());
        return cipher;
    }
}
