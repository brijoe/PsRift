// SPDX-License-Identifier: AGPL-3.0-only
// PsRift encrypted local console store. No credentials leave this application.
package io.github.brijoe.psrift.stream;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** One encrypted, app-private blob; unusable after a Keystore reset rather than plaintext fallback. */
public final class ConsoleStore {
    private static final String ALIAS = "PsRiftConsoleCredentialsV1";
    private static final byte[] AAD = "PsRiftConsoleStoreV1".getBytes(StandardCharsets.UTF_8);
    private final SharedPreferences preferences;
    public ConsoleStore(Context context) {
        preferences = context.getApplicationContext().getSharedPreferences("PsRiftEncryptedConsole", Context.MODE_PRIVATE);
    }
    private static synchronized SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey)store.getKey(ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }
    private synchronized JSONObject read() {
        byte[] plain = null;
        try {
            String blob = preferences.getString("credentials", null);
            if (blob == null) return new JSONObject();
            JSONObject envelope = new JSONObject(blob);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)));
            cipher.updateAAD(AAD);
            plain = cipher.doFinal(Base64.decode(envelope.getString("data"), Base64.NO_WRAP));
            return new JSONObject(new String(plain, StandardCharsets.UTF_8));
        } catch (Exception ignored) { return new JSONObject(); }
        finally { if (plain != null) Arrays.fill(plain, (byte)0); }
    }
    private void write(JSONObject object) {
        byte[] plain = object.toString().getBytes(StandardCharsets.UTF_8);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            cipher.updateAAD(AAD);
            byte[] encrypted = cipher.doFinal(plain);
            JSONObject envelope = new JSONObject().put("version", 1)
                    .put("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                    .put("data", Base64.encodeToString(encrypted, Base64.NO_WRAP));
            if (!preferences.edit().putString("credentials", envelope.toString()).commit()) throw new IllegalStateException("Storage unavailable");
        } catch (Exception ignored) { throw new IllegalStateException("Secure storage unavailable"); }
        finally { Arrays.fill(plain, (byte)0); }
    }
    private static byte[] bytes(JSONObject object, String field) {
        try { return Base64.decode(object.optString(field, ""), Base64.NO_WRAP); }
        catch (IllegalArgumentException ignored) { return new byte[0]; }
    }
    public synchronized boolean isPaired() {
        JSONObject object = read();
        return !object.optString("host").isEmpty() && bytes(object, "accountId").length == 8
                && bytes(object, "registKey").length == 16 && bytes(object, "rpKey").length == 16;
    }
    public synchronized String getHost() { return read().optString("host", ""); }
    public synchronized String getName() { return read().optString("nickname", "PS5"); }
    public synchronized byte[] getRegistKey() { return bytes(read(), "registKey"); }
    public synchronized byte[] getRpKey() { return bytes(read(), "rpKey"); }
    public synchronized byte[] getAccountId() { return bytes(read(), "accountId"); }
    /** Saves only AccountID before pairing; no access/refresh token is accepted by this API. */
    public synchronized void saveAccountId(byte[] accountId) {
        if (accountId == null || accountId.length != 8) throw new IllegalArgumentException("Account ID must contain 8 bytes");
        JSONObject object = read();
        byte[] previousAccount = bytes(object, "accountId");
        boolean changed = !java.security.MessageDigest.isEqual(previousAccount, accountId);
        Arrays.fill(previousAccount, (byte)0);
        if (changed) object = new JSONObject(); // Never combine a new PSN identity with old RP keys.
        try { object.put("accountId", Base64.encodeToString(accountId, Base64.NO_WRAP)); }
        catch (Exception ignored) { throw new IllegalStateException("Storage unavailable"); }
        write(object);
    }
    public synchronized void save(String host, byte[] accountId, byte[] registKey, byte[] rpKey, String nickname) {
        if (host == null || host.trim().isEmpty() || host.length() > 253 || accountId == null || accountId.length != 8
                || registKey == null || registKey.length != 16 || rpKey == null || rpKey.length != 16)
            throw new IllegalArgumentException("Invalid pairing result");
        try {
            JSONObject object = new JSONObject().put("host", host.trim()).put("nickname", nickname == null || nickname.trim().isEmpty() ? "PS5" : nickname.substring(0, Math.min(nickname.length(), 128)))
                    .put("accountId", Base64.encodeToString(accountId, Base64.NO_WRAP))
                    .put("registKey", Base64.encodeToString(registKey, Base64.NO_WRAP)).put("rpKey", Base64.encodeToString(rpKey, Base64.NO_WRAP));
            write(object);
        } catch (IllegalStateException error) { throw error; }
        catch (Exception ignored) { throw new IllegalStateException("Storage unavailable"); }
    }
    public synchronized void clear() {
        if (!preferences.edit().clear().commit()) throw new IllegalStateException("Storage unavailable");
    }
}
