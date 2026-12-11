package cn.nexview.mobile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.regex.Pattern;

final class PrivateServer {
    static final int DEFAULT_PORT = 9099;
    private static final String BLOCKED_HOST_SHA256 =
            "2b27a29a459011f867c914f37e2210c8a9bd3f96374ae7ef1612f3814c238fcf";
    private static final String HOST_LABEL = "[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?";
    private static final Pattern HOST = Pattern.compile(HOST_LABEL + "(?:\\." + HOST_LABEL + ")*");

    private PrivateServer() {}

    static String normalizeHost(String input) {
        if (input == null) return "";
        String host = input.trim().toLowerCase(Locale.ROOT);
        if (host.length() > 253 || !HOST.matcher(host).matches() || sha256Hex(host).equals(BLOCKED_HOST_SHA256)) {
            return "";
        }
        return host;
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >>> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    static boolean validPort(int port) {
        return port >= 1 && port <= 65535;
    }

}
