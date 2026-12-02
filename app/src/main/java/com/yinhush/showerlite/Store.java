package com.yinhush.showerlite;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** 本机保存登录凭证（Android Keystore AES-GCM 加密）与设备列表。 */
final class Store {
    private static final String ALIAS = "showerlite.session.v1";
    private final SharedPreferences prefs;

    Store(Context context) {
        prefs = context.getSharedPreferences("showerlite", Context.MODE_PRIVATE);
    }

    private SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (!ks.containsAlias(ALIAS)) {
            KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build());
            gen.generateKey();
        }
        return (SecretKey) ks.getKey(ALIAS, null);
    }

    String phone() { return prefs.getString("phone", ""); }

    String token() throws Exception {
        String payload = prefs.getString("session", "");
        if (payload.isEmpty()) return "";
        String[] parts = payload.split(":");
        if (parts.length != 2) return "";
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), "UTF-8");
    }

    void login(String phone, String token) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        String payload = Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":"
                + Base64.encodeToString(cipher.doFinal(token.getBytes("UTF-8")), Base64.NO_WRAP);
        if (!prefs.edit().putString("phone", phone).putString("session", payload)
                .putBoolean("reauth", false).commit()) throw new Exception("登录信息保存失败");
    }

    boolean reauth() { return prefs.getBoolean("reauth", false); }
    void expire() { prefs.edit().putBoolean("reauth", true).apply(); }
    void logout() { prefs.edit().remove("session").putBoolean("reauth", false).apply(); }

    List<Device> devices(String phone) {
        List<Device> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString("devices." + phone, "[]"));
            for (int i = 0; i < a.length(); i++) {
                Device d = Device.from(a.getJSONObject(i));
                if (DeviceIdParser.valid(d.id)) out.add(d);
            }
        } catch (Exception ignored) {}
        return out;
    }

    void devices(String phone, List<Device> devices) {
        JSONArray a = new JSONArray();
        try {
            for (Device d : devices) a.put(d.json());
        } catch (Exception ignored) {}
        String value = a.toString();
        if (!value.equals(prefs.getString("devices." + phone, "[]"))) {
            prefs.edit().putString("devices." + phone, value).apply();
        }
    }

    String wallet(String phone) { return prefs.getString("wallet." + phone, ""); }
    void wallet(String phone, String value) {
        if (!value.equals(prefs.getString("wallet." + phone, ""))) {
            prefs.edit().putString("wallet." + phone, value).apply();
        }
    }

    Set<String> hidden(String phone) {
        return new HashSet<>(prefs.getStringSet("hidden." + phone, Collections.<String>emptySet()));
    }

    void hidden(String phone, Set<String> ids) {
        if (!ids.equals(hidden(phone))) prefs.edit().putStringSet("hidden." + phone, new HashSet<>(ids)).apply();
    }

    long cooldown() { return prefs.getLong("smsDeadline", 0); }
    void cooldown(long deadline) { prefs.edit().putLong("smsDeadline", deadline).apply(); }
}
