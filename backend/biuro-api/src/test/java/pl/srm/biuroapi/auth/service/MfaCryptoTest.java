package pl.srm.biuroapi.auth.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class MfaCryptoTest {
    private static final String ENCRYPTION_KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void matchesRfc6238Sha1SixDigitVector() {
        var crypto = new MfaCrypto(ENCRYPTION_KEY);
        String secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"; // RFC 6238 test secret: 12345678901234567890

        assertEquals(1, crypto.matchingTotpStep(secret, "287082", Instant.ofEpochSecond(59)));
        assertEquals(-1, crypto.matchingTotpStep(secret, "287083", Instant.ofEpochSecond(59)));
        assertEquals(-1, crypto.matchingTotpStep(secret, "12x082", Instant.ofEpochSecond(59)));
    }

    @Test
    void encryptsAndAuthenticatesTotpSecrets() {
        var crypto = new MfaCrypto(ENCRYPTION_KEY);
        String secret = crypto.newTotpSecret();
        String encrypted = crypto.encrypt(secret);

        assertNotEquals(secret, encrypted);
        assertEquals(secret, crypto.decrypt(encrypted));

        byte[] ciphertext = Base64.getDecoder().decode(encrypted);
        ciphertext[ciphertext.length - 1] ^= 1;
        assertThrows(IllegalStateException.class,
                () -> crypto.decrypt(Base64.getEncoder().encodeToString(ciphertext)));
    }

    @Test
    void rejectsMissingOrInvalidEncryptionKey() {
        var crypto = new MfaCrypto("not-base64-or-a-32-byte-key");

        assertFalse(crypto.configured());
        assertThrows(IllegalStateException.class, () -> crypto.encrypt("secret"));
        assertThrows(IllegalStateException.class, () -> crypto.decrypt("ciphertext"));
    }

    @Test
    void recoveryCodesAreHighEntropyAndHashedDeterministically() {
        var crypto = new MfaCrypto(ENCRYPTION_KEY);
        String first = crypto.newRecoveryCode();
        String second = crypto.newRecoveryCode();

        assertNotEquals(first, second);
        assertEquals(64, crypto.hash(first).length());
        assertEquals(crypto.hash(first), crypto.hash(first));
        assertNotEquals(crypto.hash(first), crypto.hash(second));
    }
}
