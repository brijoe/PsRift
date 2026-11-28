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

/** One encrypted app-private blob. Never falls back to plaintext or silently overwrites unreadable credentials. */
public final class ConsoleStore {
    private static final String ALIAS = "PsRiftConsoleCredentialsV1";
    private static final byte[] AAD = "PsRiftConsoleStoreV1".getBytes(StandardCharsets.UTF_8);
    // SharedPreferences and Keystore are shared across Activity-created ConsoleStore instances.
    private static final Object STORE_LOCK = new Object();
    private final SharedPreferences preferences;
    public ConsoleStore(Context context) {
        preferences = context.getApplicationContext().getSharedPreferences("PsRiftEncryptedConsole", Context.MODE_PRIVATE);
    }
    private SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey)store.getKey(ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }
    private JSONObject read(boolean strict) {
        byte[] plain = null, iv = null, encrypted = null;
        try {
            String blob = preferences.getString("credentials", null);
            if (blob == null) return new JSONObject();
            if (blob.length() > 32768) throw new IllegalStateException();
            JSONObject envelope = new JSONObject(blob);
            if (envelope.getInt("version") != 1) throw new IllegalStateException();
            iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP);
            encrypted = Base64.decode(envelope.getString("data"), Base64.NO_WRAP);
            if (iv.length != 12 || encrypted.length < 16 || encrypted.length > 16384) throw new IllegalStateException();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            cipher.updateAAD(AAD);
            plain = cipher.doFinal(encrypted);
            return new JSONObject(new String(plain, StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            if (strict) throw new IllegalStateException("Secure storage unavailable");
            return new JSONObject(); // Read-only UI can show unpaired rather than crash.
        } finally { wipe(plain); wipe(iv); wipe(encrypted); }
    }
    private void write(JSONObject object) {
        byte[] plain = object.toString().getBytes(StandardCharsets.UTF_8), encrypted = null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            cipher.updateAAD(AAD);
            encrypted = cipher.doFinal(plain);
            JSONObject envelope = new JSONObject().put("version", 1)
                    .put("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                    .put("data", Base64.encodeToString(encrypted, Base64.NO_WRAP));
            if (!preferences.edit().putString("credentials", envelope.toString()).commit()) throw new IllegalStateException();
        } catch (Exception ignored) { throw new IllegalStateException("Secure storage unavailable"); }
        finally { wipe(plain); wipe(encrypted); }
    }
    private static void wipe(byte[] value) { if (value != null) Arrays.fill(value, (byte)0); }
    private static byte[] bytes(JSONObject object, String field) {
        try {
            String text = object.optString(field, "");
            if (text.length() > 64) return new byte[0];
            return Base64.decode(text, Base64.NO_WRAP);
        } catch (IllegalArgumentException ignored) { return new byte[0]; }
    }
    private static boolean validHost(String host) {
        return host != null && !host.trim().isEmpty() && host.length() <= 253
                && host.chars().noneMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c));
    }
    public boolean isPaired() {
        synchronized (STORE_LOCK) {
            JSONObject object = read(false);
            byte[] account = bytes(object,"accountId"), registration = bytes(object,"registKey"), secret = bytes(object,"rpKey");
            try { return validHost(object.optString("host")) && account.length == 8 && registration.length == 16 && secret.length == 16; }
            finally { wipe(account); wipe(registration); wipe(secret); }
        }
    }
    public String getHost() { synchronized (STORE_LOCK) { String host = read(false).optString("host", ""); return validHost(host) ? host : ""; } }
    public String getName() { synchronized (STORE_LOCK) { String name = read(false).optString("nickname", "PS5"); return name.isEmpty() ? "PS5" : name.substring(0, Math.min(128, name.length())); } }
    public byte[] getRegistKey() { synchronized (STORE_LOCK) { return bytes(read(false), "registKey"); } }
    public byte[] getRpKey() { synchronized (STORE_LOCK) { return bytes(read(false), "rpKey"); } }
    public byte[] getAccountId() { synchronized (STORE_LOCK) { return bytes(read(false), "accountId"); } }
    /** No access/refresh token is accepted. Changing identity removes old RP credentials atomically. */
    public void saveAccountId(byte[] accountId) {
        if (accountId == null || accountId.length != 8) throw new IllegalArgumentException("Invalid account ID");
        synchronized (STORE_LOCK) {
            JSONObject object = read(true);
            byte[] previous = bytes(object, "accountId");
            boolean changed;
            try { changed = !java.security.MessageDigest.isEqual(previous, accountId); }
            finally { wipe(previous); }
            if (changed) object = new JSONObject();
            try { object.put("accountId", Base64.encodeToString(accountId, Base64.NO_WRAP)); }
            catch (Exception ignored) { throw new IllegalStateException("Storage unavailable"); }
            write(object);
        }
    }
    public void save(String host, byte[] accountId, byte[] registKey, byte[] rpKey, String nickname) {
        if (!validHost(host) || accountId == null || accountId.length != 8 || registKey == null || registKey.length != 16 || rpKey == null || rpKey.length != 16)
            throw new IllegalArgumentException("Invalid pairing result");
        synchronized (STORE_LOCK) {
            try {
                JSONObject object = new JSONObject().put("host", host).put("nickname", nickname == null || nickname.trim().isEmpty() ? "PS5" : nickname.substring(0, Math.min(nickname.length(), 128)))
                        .put("accountId", Base64.encodeToString(accountId, Base64.NO_WRAP))
                        .put("registKey", Base64.encodeToString(registKey, Base64.NO_WRAP)).put("rpKey", Base64.encodeToString(rpKey, Base64.NO_WRAP));
                // Explicit successful re-pairing can replace unreadable storage; account-ID-only updates cannot.
                write(object);
            } catch (IllegalStateException error) { throw error; }
            catch (Exception ignored) { throw new IllegalStateException("Storage unavailable"); }
        }
    }
    public void clear() {
        synchronized (STORE_LOCK) {
            if (!preferences.edit().clear().commit()) throw new IllegalStateException("Storage unavailable");
        }
    }
}
