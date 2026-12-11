package pl.srm.biuroapi.auth;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.Locale;

/** Small test helper for producing current six-digit TOTP values from generated test secrets. */
public final class MfaTestTotp {
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private MfaTestTotp() {}

    public static String code(String base32Secret, Instant now) throws Exception {
        byte[] key = decodeBase32(base32Secret);
        long step = now.getEpochSecond() / 30;
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(key, "HmacSHA1"));
        byte[] digest = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(step).array());
        int offset = digest[digest.length - 1] & 0x0f;
        int binary = ((digest[offset] & 0x7f) << 24) | ((digest[offset + 1] & 0xff) << 16)
                | ((digest[offset + 2] & 0xff) << 8) | (digest[offset + 3] & 0xff);
        return String.format(Locale.ROOT, "%06d", binary % 1_000_000);
    }

    private static byte[] decodeBase32(String encoded) {
        ByteBuffer output = ByteBuffer.allocate(encoded.length() * 5 / 8);
        int buffer = 0, bits = 0;
        for (char value : encoded.toCharArray()) {
            int digit = BASE32.indexOf(value);
            if (digit < 0) throw new IllegalArgumentException("Invalid test TOTP secret");
            buffer = (buffer << 5) | digit;
            bits += 5;
            if (bits >= 8) {
                output.put((byte) (buffer >> (bits - 8)));
                bits -= 8;
            }
        }
        byte[] result = new byte[output.position()];
        output.flip();
        output.get(result);
        return result;
    }
}
