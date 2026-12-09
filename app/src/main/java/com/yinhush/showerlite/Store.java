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

    // ===== 支付方式偏好（两个模块共用设置入口，分别保存） =====
    /** 慧生活默认支付方式：0=支付宝免密(ptype=21)，1=钱包(ptype=91)。默认支付宝。 */
    int huiPayMode() { return prefs.getInt("hui_pay_mode", 0); }
    void huiPayMode(int mode) { prefs.edit().putInt("hui_pay_mode", mode).apply(); }

    /** 胖乖默认支付方式（后付通道 method）：15=支付宝免密，其它值自定义。默认支付宝。 */
    String pgPayMethod() { return prefs.getString("pg_pay_method", "15"); }
    void pgPayMethod(String method) { prefs.edit().putString("pg_pay_method", method).apply(); }

    /** 延迟接水秒数，默认 30，范围 5~300。 */
    int pgDelaySec() {
        int v = prefs.getInt("pg_delay_sec", 30);
        return Math.max(5, Math.min(300, v));
    }
    void pgDelaySec(int sec) { prefs.edit().putInt("pg_delay_sec", Math.max(5, Math.min(300, sec))).apply(); }

    /** 快捷接水：设备卡直接列出出水口按钮，省掉「开始接水 → 选出水口」这一步。默认关。 */
    boolean pgQuick() { return prefs.getBoolean("pg_quick", false); }
    void pgQuick(boolean on) { prefs.edit().putBoolean("pg_quick", on).apply(); }

    /** 使用说明本地缓存（在线拉取成功后覆盖，失败时显示它）。 */
    String notesCache() { return prefs.getString("notes_cache", ""); }
    void notesCache(String text) {
        if (text == null || text.isEmpty()) return;
        // 限制体积，避免异常内容把偏好撑大
        if (text.length() > 20000) text = text.substring(0, 20000);
        prefs.edit().putString("notes_cache", text).apply();
    }
    /** 说明最近一次成功获取的时间，0 表示从未成功（只有内置摘要）。 */
    long notesTs() { return prefs.getLong("notes_ts", 0L); }
    void notesTs(long ts) { prefs.edit().putLong("notes_ts", ts).apply(); }
    /** 说明正文里的「更新于 YYYY-MM-DD」，用于判断镜像给的是不是旧版本。 */
    String notesDate() { return prefs.getString("notes_date", ""); }
    void notesDate(String d) { prefs.edit().putString("notes_date", d == null ? "" : d).apply(); }

    // ===== 模块设置：顺序与是否展示 =====
    /** 顺序，取值 "hui,pg" 或 "pg,hui"。 */
    String moduleOrder() {
        String v = prefs.getString("module_order", "hui,pg");
        return "pg,hui".equals(v) ? "pg,hui" : "hui,pg";
    }
    void moduleOrder(String v) { prefs.edit().putString("module_order", v).apply(); }

    boolean moduleShow(String key) { return prefs.getBoolean("module_show_" + key, true); }
    void moduleShow(String key, boolean on) { prefs.edit().putBoolean("module_show_" + key, on).apply(); }

    /** 解锁时是否携带积分抵扣（promotionType 8），默认开启。 */
    boolean pgUsePoints() { return prefs.getBoolean("pg_use_points", true); }
    void pgUsePoints(boolean on) { prefs.edit().putBoolean("pg_use_points", on).apply(); }

    // ===== 胖乖生活模块独立登录态 =====
    String pgPhone() { return prefs.getString("pg_phone", ""); }

    String pgToken() throws Exception {
        String payload = prefs.getString("pg_session", "");
        if (payload.isEmpty()) return "";
        String[] parts = payload.split(":");
        if (parts.length != 2) return "";
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), "UTF-8");
    }

    void pgLogin(String phone, String token) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        String payload = Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":"
                + Base64.encodeToString(cipher.doFinal(token.getBytes("UTF-8")), Base64.NO_WRAP);
        if (!prefs.edit().putString("pg_phone", phone).putString("pg_session", payload).commit()) {
            throw new Exception("登录信息保存失败");
        }
    }

    void pgLogout() { prefs.edit().remove("pg_session").remove("pg_phone").apply(); }

    boolean pgReauth() { return prefs.getBoolean("pg_reauth", false); }
    void pgExpire() { prefs.edit().putBoolean("pg_reauth", true).apply(); }
    void pgClearExpire() { prefs.edit().putBoolean("pg_reauth", false).apply(); }

    long pgCooldown() { return prefs.getLong("pg_sms_deadline", 0); }
    void pgCooldown(long deadline) { prefs.edit().putLong("pg_sms_deadline", deadline).apply(); }

    /** 胖乖最近设备列表，按手机号分别保存。 */
    List<PangGuaiApi.Device> pgDevices(String phone) {
        List<PangGuaiApi.Device> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString("pg_devices." + phone, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                PangGuaiApi.Device d = new PangGuaiApi.Device(
                        o.optString("goodsId"), o.optString("name"), o.optInt("dtype", 8));
                d.pinned = o.optBoolean("pinned", false);
                d.status = o.optString("status", "");
                d.location = o.optString("location", "");
                out.add(d);
            }
        } catch (Exception ignored) {}
        return out;
    }

    void pgDevices(String phone, List<PangGuaiApi.Device> list) {
        JSONArray a = new JSONArray();
        for (PangGuaiApi.Device d : list) {
            try {
                a.put(new JSONObject().put("goodsId", d.goodsId).put("name", d.name)
                        .put("dtype", d.dtype).put("pinned", d.pinned)
                        .put("status", d.status).put("location", d.location));
            }
            catch (Exception ignored) {}
        }
        prefs.edit().putString("pg_devices." + phone, a.toString()).apply();
    }

    String pgBalance(String phone) { return prefs.getString("pg_balance." + phone, ""); }
    void pgBalance(String phone, String value) {
        if (!value.equals(pgBalance(phone))) prefs.edit().putString("pg_balance." + phone, value).apply();
    }

    /** 隐私模式：隐藏手机号与钱包余额，两个模块共用。默认关闭（显示）。 */
    boolean privacy() { return prefs.getBoolean("privacy_mode", false); }
    void privacy(boolean hide) { prefs.edit().putBoolean("privacy_mode", hide).apply(); }
}
