package cn.nexview.mobile;

import org.json.JSONArray;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;

final class DeviceKey {
    private static final Map<String,String> recent = new LinkedHashMap<>(32, .75f, true);
    private static String serverScope;

    // Mirror the 20-entry history. Never cache credentials or key material.
    static synchronized String forRemote(String server, String id) {
        if (!server.equals(serverScope)) {
            recent.clear();
            serverScope = server;
        }
        String found = recent.get(id);
        if (found != null) return found;
        try {
            byte[] bytes = new JSONArray().put(server).put(id).toString().getBytes(StandardCharsets.UTF_8);
            String key = hex(MessageDigest.getInstance("SHA-256").digest(bytes));
            if (recent.size() >= 20) recent.remove(recent.keySet().iterator().next());
            recent.put(id, key);
            return key;
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static final String DIGITS = "0123456789abcdef";

    static String hex(byte[] digest) {
        char[] result = new char[2 * digest.length];
        int offset = 0;
        for (byte value : digest) {
            result[offset++] = DIGITS.charAt((value & 255) >>> 4);
            result[offset++] = DIGITS.charAt(value & 15);
        }
        return new String(result);
    }
}
