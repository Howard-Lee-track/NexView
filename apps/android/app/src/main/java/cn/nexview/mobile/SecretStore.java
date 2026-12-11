package cn.nexview.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Server-scoped credentials encrypted with a non-exportable Android Keystore key. */
final class SecretStore {
    private static final String ALIAS = "nexview.signaling.v1";
    private final SharedPreferences preferences, settings;

    SecretStore(Context context) {
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        preferences = app.getSharedPreferences("identities", Context.MODE_PRIVATE);
        settings = app.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    private SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(ALIAS)) {
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            generator.generateKey();
        }
        return (SecretKey) store.getKey(ALIAS, null);
    }

    private void resetLegacyCredentials() {
        preferences.edit().clear().commit();
        settings.edit().remove("deviceTrustInitialized").commit();
    }

    String get(String scope) throws Exception {
        synchronized (SecretStore.class) {
            String stored = preferences.getString(scope, "");
            if (stored.isEmpty()) return "";
            String[] parts = stored.split(":", 2);
            if (parts.length != 2) {
                resetLegacyCredentials();
                return "";
            }
            SecretKey secretKey = key();
            try {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, secretKey,
                        new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
                cipher.updateAAD(scope.getBytes(StandardCharsets.UTF_8));
                return new String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
            } catch (GeneralSecurityException | IllegalArgumentException error) {
                // One-time recovery when overwriting an older build with a different keystore alias.
                resetLegacyCredentials();
                return "";
            }
        }
    }

    void remove(String scope) {
        synchronized (SecretStore.class) {
            preferences.edit().remove(scope).apply();
        }
    }

    void put(String scope, String credential) throws Exception {
        synchronized (SecretStore.class) {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            cipher.updateAAD(scope.getBytes(StandardCharsets.UTF_8));
            String value = Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":" +
                    Base64.encodeToString(cipher.doFinal(credential.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
            if (!preferences.edit().putString(scope, value).commit()) {
                throw new IllegalStateException("Credential save failed");
            }
        }
    }
}
