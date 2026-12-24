package socketforge.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;

/** Makes and compares keys and codes. */
public final class Secrets {
    private static final SecureRandom RANDOM = new SecureRandom();
    /** Digits and capitals without the look-alikes I, L, O and U: 32 of them, so 5 bits each. */
    private static final String CODE_LETTERS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";

    private Secrets() { }

    /** A key nobody can guess, for programs to keep: 256 bits, safe in an address. */
    public static String key() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** The server's join code for people to read out and type: 80 bits as `K7QM-2XHD-9TRW-4BNC`. */
    public static String joinCode() { return code(4); }

    /** A code of this many groups of four letters, with 20 bits in each. */
    public static String code(int groups) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < groups * 4; i++) {
            if (i > 0 && i % 4 == 0) s.append('-');
            s.append(CODE_LETTERS.charAt(RANDOM.nextInt(CODE_LETTERS.length())));
        }
        return s.toString();
    }

    /** A typed code as it is compared: capitals, spaces and dashes don't matter. */
    public static String plainCode(String typed) { return typed.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT); }

    /** Whether two secrets are the same, taking as long either way, so timing doesn't tell how much of a guess was right. */
    public static boolean same(String a, String b) {
        return a != null && b != null && MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
