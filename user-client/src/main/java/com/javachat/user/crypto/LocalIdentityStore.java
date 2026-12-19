package com.javachat.user.crypto;

import com.sun.jna.platform.win32.Crypt32Util;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.security.SecureRandom;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Arrays;

/** Stores one password-protected RSA identity per account and server. */
public final class LocalIdentityStore {
    private static final int FORMAT = 1;
    private static final int PIN = 2;
    private static final int WINDOWS_PIN = 3;
    private static final int SALT_BYTES = 16;
    private static final int NONCE_BYTES = 12;
    private static final int HEADER_BYTES = Integer.BYTES + SALT_BYTES + NONCE_BYTES;
    private static final int ITERATIONS = 600_000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private LocalIdentityStore() {
    }

    public static KeyPair load(Path file, char[] password) throws IOException, GeneralSecurityException {
        return decrypt(read(file), password);
    }

    private static byte[] read(Path file) throws IOException {
        try (var input = Files.newInputStream(file)) {
            return input.readNBytes(8193);
        }
    }

    public static boolean usesPin(Path file) throws IOException {
        byte[] data = read(file);
        if (data.length <= HEADER_BYTES + 16 || data.length > 8192) throw new IOException("Invalid identity file");
        return switch (ByteBuffer.wrap(data).getInt()) {
            case FORMAT -> false;
            case PIN, WINDOWS_PIN -> true;
            default -> throw new IOException("Unknown identity format");
        };
    }

    public static KeyPair loadPin(Path file, char[] pin) throws IOException, GeneralSecurityException {
        checkPin(pin);
        byte[] data = read(file);
        if (data.length < 5 || data.length > 8192) throw new IOException("Invalid PIN file");
        byte[] sealed = Arrays.copyOfRange(data, Integer.BYTES, data.length);
        int format = ByteBuffer.wrap(data).getInt();
        if (format == WINDOWS_PIN) {
            try {
                sealed = Crypt32Util.cryptUnprotectData(sealed);
            } catch (RuntimeException | LinkageError error) {
                throw new IOException("Windows could not open this identity", error);
            }
        } else if (format != PIN) throw new IOException("Not a PIN identity");
        return decrypt(sealed, pin);
    }

    public static boolean supportsTrust() {
        return System.getProperty("os.name", "").startsWith("Windows");
    }

    private static Path trustedFile(Path file) {
        return file.resolveSibling(file.getFileName() + ".trusted");
    }

    public static void forget(Path file) throws IOException {
        Files.deleteIfExists(trustedFile(file));
    }

    // Bind the Windows grant to this exact PIN-protected identity. Never persist the PIN.
    public static void remember(Path file, KeyPair pair, Instant now) throws IOException {
        if (!supportsTrust() || !usesPin(file)) throw new IOException("Device trust unavailable");
        byte[] key = pair.getPrivate().getEncoded();
        byte[] data = new byte[Long.BYTES + 32 + key.length];
        try {
            ByteBuffer.wrap(data).putLong(now.plus(Duration.ofDays(30)).toEpochMilli())
                    .put(MessageDigest.getInstance("SHA-256").digest(read(file))).put(key);
            byte[] encrypted = Crypt32Util.cryptProtectData(data);
            Path temp = Files.createTempFile(file.getParent(), "trust-", ".tmp");
            try {
                Files.write(temp, encrypted);
                Files.move(temp, trustedFile(file), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (RuntimeException | LinkageError | GeneralSecurityException error) {
            throw new IOException("Cannot protect device grant", error);
        } finally {
            Arrays.fill(key, (byte) 0);
            Arrays.fill(data, (byte) 0);
        }
    }

    public static KeyPair remembered(Path file, Instant now) {
        if (!supportsTrust() || !Files.isRegularFile(trustedFile(file))) return null;
        byte[] data = null;
        try {
            byte[] protectedData = read(trustedFile(file));
            if (protectedData.length > 8192) return null;
            data = Crypt32Util.cryptUnprotectData(protectedData);
            ByteBuffer input = ByteBuffer.wrap(data);
            if (input.getLong() <= now.toEpochMilli()) {
                forget(file);
                return null;
            }
            byte[] digest = new byte[32];
            input.get(digest);
            if (!MessageDigest.isEqual(digest, MessageDigest.getInstance("SHA-256").digest(read(file)))) return null;
            return restore(Arrays.copyOfRange(data, input.position(), data.length));
        } catch (IOException | GeneralSecurityException | RuntimeException | LinkageError unavailable) {
            return null;
        } finally {
            if (data != null) Arrays.fill(data, (byte) 0);
        }
    }

    private static void checkPin(char[] pin) {
        if (pin == null || pin.length != 6) throw new IllegalArgumentException("PIN cần đúng 6 chữ số.");
        for (char ch : pin) if (ch < '0' || ch > '9') throw new IllegalArgumentException("PIN chỉ gồm các chữ số.");
    }

    private static KeyPair decrypt(byte[] encoded, char[] password) throws GeneralSecurityException {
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
        return restore(privateBytes);
    }

    private static KeyPair restore(byte[] privateBytes) throws GeneralSecurityException {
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

    /** Publishes a complete identity file without replacing an existing identity. */
    public static void saveNew(Path file, char[] password, KeyPair identity)
            throws IOException, GeneralSecurityException {
        write(file, seal(password, identity), null, null);
    }

    /** Replace a legacy file only after successfully reading back the same key from the staged file. */
    public static synchronized void savePin(Path file, char[] pin, KeyPair identity, boolean migrate)
            throws IOException, GeneralSecurityException {
        checkPin(pin);
        byte[] sealed = seal(pin, identity);
        int format = PIN;
        if (supportsTrust()) {
            try {
                sealed = Crypt32Util.cryptProtectData(sealed);
                format = WINDOWS_PIN;
            } catch (RuntimeException | LinkageError error) {
                throw new IOException("Windows could not protect this identity", error);
            }
        }
        byte[] payload = ByteBuffer.allocate(Integer.BYTES + sealed.length).putInt(format).put(sealed).array();
        write(file, payload, pin, migrate ? identity : null);
    }

    private static byte[] seal(char[] password, KeyPair identity) throws GeneralSecurityException {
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
        return ByteBuffer.allocate(HEADER_BYTES + ciphertext.length)
                .putInt(FORMAT).put(salt).put(nonce).put(ciphertext).array();
    }

    private static void write(Path file, byte[] encoded, char[] pin, KeyPair previous)
            throws IOException, GeneralSecurityException {
        Path target = file.toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), "identity-", ".tmp");
        try {
            Files.write(temporary, encoded, StandardOpenOption.WRITE);
            if (pin != null) {
                var verified = loadPin(temporary, pin);
                if (previous != null && !verified.getPublic().equals(previous.getPublic()))
                    throw new GeneralSecurityException("Identity changed");
            }
            if (previous == null) Files.move(temporary, target);
            else {
                if (usesPin(target)) throw new IOException("PIN already set");
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            }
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
