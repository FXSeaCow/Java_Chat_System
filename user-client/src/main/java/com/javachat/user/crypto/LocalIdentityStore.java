package com.javachat.user.crypto;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Arrays;

/** Stores one password-protected RSA identity per account and server. */
public final class LocalIdentityStore {
    private static final int FORMAT = 1;
    private static final int SALT_BYTES = 16;
    private static final int NONCE_BYTES = 12;
    private static final int HEADER_BYTES = Integer.BYTES + SALT_BYTES + NONCE_BYTES;
    private static final int ITERATIONS = 600_000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private LocalIdentityStore() {
    }

    public static KeyPair load(Path file, char[] password) throws IOException, GeneralSecurityException {
        try (var input = Files.newInputStream(file)) {
            byte[] encoded = input.readNBytes(8193);
            if (encoded.length <= HEADER_BYTES + 16 || encoded.length > 8192) {
                throw new GeneralSecurityException("Invalid local identity length");
            }
            ByteBuffer header = ByteBuffer.wrap(encoded);
            if (header.getInt() != FORMAT) throw new GeneralSecurityException("Unsupported local identity format");
            byte[] salt = new byte[SALT_BYTES];
            byte[] nonce = new byte[NONCE_BYTES];
            header.get(salt).get(nonce);
            byte[] privateBytes = cipher(Cipher.DECRYPT_MODE, password, salt, nonce)
                    .doFinal(encoded, HEADER_BYTES, encoded.length - HEADER_BYTES);
            try {
                KeyFactory factory = KeyFactory.getInstance("RSA");
                var privateKey = (RSAPrivateCrtKey) factory.generatePrivate(new PKCS8EncodedKeySpec(privateBytes));
                var publicKey = factory.generatePublic(
                        new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent()));
                return new KeyPair(publicKey, privateKey);
            } finally {
                Arrays.fill(privateBytes, (byte) 0);
            }
        }
    }

    /** Publishes a complete identity file without replacing an existing identity. */
    public static void saveNew(Path file, char[] password, KeyPair identity)
            throws IOException, GeneralSecurityException {
        byte[] salt = new byte[SALT_BYTES];
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(salt);
        RANDOM.nextBytes(nonce);
        byte[] privateBytes = identity.getPrivate().getEncoded();
        byte[] ciphertext;
        try {
            ciphertext = cipher(Cipher.ENCRYPT_MODE, password, salt, nonce).doFinal(privateBytes);
        } finally {
            Arrays.fill(privateBytes, (byte) 0);
        }
        byte[] encoded = ByteBuffer.allocate(HEADER_BYTES + ciphertext.length)
                .putInt(FORMAT).put(salt).put(nonce).put(ciphertext).array();
        Path target = file.toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), "identity-", ".tmp");
        try {
            Files.write(temporary, encoded, StandardOpenOption.WRITE);
            Files.move(temporary, target);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static Cipher cipher(int mode, char[] password, byte[] salt, byte[] nonce)
            throws GeneralSecurityException {
        if (password == null || password.length == 0) {
            throw new GeneralSecurityException("A password is required for the local identity");
        }
        PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, 256);
        byte[] derived = null;
        try {
            derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, new SecretKeySpec(derived, "AES"), new GCMParameterSpec(128, nonce));
            return cipher;
        } finally {
            spec.clearPassword();
            if (derived != null) Arrays.fill(derived, (byte) 0);
        }
    }
}
