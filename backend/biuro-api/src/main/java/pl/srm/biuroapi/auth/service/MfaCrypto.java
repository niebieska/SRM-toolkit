package pl.srm.biuroapi.auth.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;

@Component
public class MfaCrypto {
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final byte[] encryptionKey;

    public MfaCrypto(@Value("${biuro.mfa.encryption-key:}") String encodedKey) {
        byte[] decoded = new byte[0];
        try { if (encodedKey != null && !encodedKey.isBlank()) decoded = Base64.getDecoder().decode(encodedKey); }
        catch (IllegalArgumentException ignored) { }
        this.encryptionKey = decoded.length == 32 ? decoded : null;
    }

    public String newTotpSecret() {
        byte[] bytes = new byte[20]; RANDOM.nextBytes(bytes); return base32(bytes);
    }

    public boolean configured() { return encryptionKey != null; }

    public String encrypt(String secret) {
        if (encryptionKey == null) throw new IllegalStateException("BIURO_MFA_ENCRYPTION_KEY must be a base64-encoded 32-byte key");
        try {
            byte[] iv = new byte[12]; RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(encryptionKey, "AES"), new GCMParameterSpec(128, iv));
            byte[] encrypted = cipher.doFinal(secret.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array());
        } catch (Exception ex) { throw new IllegalStateException("Unable to encrypt MFA secret", ex); }
    }

    public String decrypt(String encrypted) {
        if (encryptionKey == null) throw new IllegalStateException("BIURO_MFA_ENCRYPTION_KEY must be a base64-encoded 32-byte key");
        try {
            byte[] data = Base64.getDecoder().decode(encrypted);
            byte[] iv = Arrays.copyOfRange(data, 0, 12), ciphertext = Arrays.copyOfRange(data, 12, data.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(encryptionKey, "AES"), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (Exception ex) { throw new IllegalStateException("Unable to decrypt MFA secret", ex); }
    }

    public long matchingTotpStep(String secret, String value, Instant now) {
        if (value == null || !value.matches("\\d{6}")) return -1;
        long current = now.getEpochSecond() / 30;
        for (long step = current + 1; step >= current - 1; step--) {
            if (MessageDigest.isEqual(totp(secret, step).getBytes(StandardCharsets.US_ASCII), value.getBytes(StandardCharsets.US_ASCII))) return step;
        }
        return -1;
    }

    public String newRecoveryCode() {
        byte[] bytes = new byte[24]; RANDOM.nextBytes(bytes); return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String hash(String value) {
        try { return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception ex) { throw new IllegalStateException(ex); }
    }

    public String otpauthUri(String username, String secret) {
        String label = java.net.URLEncoder.encode("SRM Biuro:" + username, StandardCharsets.UTF_8).replace("+", "%20");
        return "otpauth://totp/" + label + "?secret=" + secret + "&issuer=SRM%20Biuro&algorithm=SHA1&digits=6&period=30";
    }

    private String totp(String encodedSecret, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(unbase32(encodedSecret), "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ((hash[offset] & 0x7f) << 24) | ((hash[offset + 1] & 0xff) << 16)
                    | ((hash[offset + 2] & 0xff) << 8) | (hash[offset + 3] & 0xff);
            return String.format(Locale.ROOT, "%06d", binary % 1_000_000);
        } catch (Exception ex) { throw new IllegalStateException("Unable to verify authenticator code", ex); }
    }

    private static String base32(byte[] bytes) {
        StringBuilder out = new StringBuilder(); int buffer = 0, bits = 0;
        for (byte value : bytes) {
            buffer = (buffer << 8) | (value & 0xff); bits += 8;
            while (bits >= 5) { out.append(BASE32.charAt((buffer >> (bits - 5)) & 31)); bits -= 5; }
        }
        if (bits > 0) out.append(BASE32.charAt((buffer << (5 - bits)) & 31));
        return out.toString();
    }

    private static byte[] unbase32(String value) {
        ByteBuffer out = ByteBuffer.allocate(value.length() * 5 / 8); int buffer = 0, bits = 0;
        for (char c : value.toUpperCase().toCharArray()) {
            int index = BASE32.indexOf(c); if (index < 0) throw new IllegalArgumentException("Invalid TOTP secret");
            buffer = (buffer << 5) | index; bits += 5;
            if (bits >= 8) { out.put((byte) (buffer >> (bits - 8))); bits -= 8; }
        }
        return Arrays.copyOf(out.array(), out.position());
    }
}
