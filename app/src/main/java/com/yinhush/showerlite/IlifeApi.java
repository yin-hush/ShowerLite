package com.yinhush.showerlite;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * 慧生活798 设备控制协议（2026-11 起的有效版本）。
 *
 * 关键协议点：
 * - 登录必须带 URL 查询参数 sign = md5("authCode=" + 短信码 + "&un=" + 手机号 + SALT)
 * - 设备控制头：ApplicationType: 1,1 / VersionCode: 3.1.9 / User-Agent: Android_ilife798_3.1.9
 * - 缺 sign 时服务端返回 "请升级最新版应用"，这是伪装文案，不是真的版本问题
 * - /dev/start 先试钱袋 ptype=91，失败再试支付宝免密 ptype=21；不需要签名
 */
final class IlifeApi {
    static final String BASE = "https://i.ilife798.com/api/v1";
    private static final String SALT = "AbCdEfGhIjKlMnOpQrStUvWxYz12345";
    private static final String APP_TYPE = "1,1";
    private static final String UA = "Android_ilife798_3.1.9";
    private static final String VERSION = "3.1.9";

    static final class Result {
        final int code;
        final String msg;
        final JSONObject json;

        Result(JSONObject json) {
            this.json = json;
            this.code = json.optInt("code", -999);
            this.msg = json.optString("msg", "");
        }

        boolean ok() { return code == 0; }
        boolean expired() { return code == -99; }
        JSONObject data() throws Exception {
            JSONObject d = json.optJSONObject("data");
            if (d == null) throw new Exception("服务器响应格式异常，请稍后重试");
            return d;
        }
        void require() throws Exception {
            if (!ok()) throw new ApiException(this);
        }
    }

    static final class ApiException extends Exception {
        final Result result;
        ApiException(Result r) { super(readable(r)); this.result = r; }
    }

    static String readable(Result r) {
        switch (r.code) {
            case -99: return "登录凭证已失效，请重新验证手机号";
            case -88: return "请先到慧生活798签约代扣协议";
            case -87: return "代扣签约已过期，请在慧生活798重新签约";
            case -52: return "钱包余额不足，请在慧生活798充值";
            case -21: return "设备控制登录未被接受，请重新验证手机号";
            case -20: return "请先到慧生活798绑定账户";
            case -19: return "设备准备中，请稍后再试";
            case -82: return "需要支付，请在慧生活798处理";
            default: return r.msg.isEmpty() ? "服务暂不可用（" + r.code + "）" : r.msg;
        }
    }

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8");
    }

    private static HttpURLConnection connection(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("VersionCode", VERSION);
        c.setRequestProperty("Accept-Language", "zh-Hans-CN;q=1");
        c.setRequestProperty("ApplicationType", APP_TYPE);
        return c;
    }

    private static Result request(String method, String path, JSONObject body, String token) throws Exception {
        HttpURLConnection c = connection(BASE + path);
        try {
            c.setRequestMethod(method);
            if (token != null && !token.isEmpty()) c.setRequestProperty("Authorization", token);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream out = c.getOutputStream()) {
                    out.write(body.toString().getBytes("UTF-8"));
                }
            }
            int http = c.getResponseCode();
            if (http < 200 || http >= 300) throw new Exception("服务器暂不可用（HTTP " + http + "）");
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                return new Result(new JSONObject(out.toString("UTF-8")));
            }
        } finally {
            c.disconnect();
        }
    }

    static Bitmap captcha(String key) throws Exception {
        HttpURLConnection c = connection(BASE + "/captcha/?s=" + enc(key) + "&r=" + System.currentTimeMillis());
        try {
            if (c.getResponseCode() != 200) throw new Exception("图形验证码加载失败");
            try (InputStream in = c.getInputStream()) {
                Bitmap b = BitmapFactory.decodeStream(in);
                if (b == null) throw new Exception("图形验证码解析失败");
                return b;
            }
        } finally {
            c.disconnect();
        }
    }

    static Result sms(String phone, String graphCode, String key) throws Exception {
        return request("POST", "/acc/login/code",
                new JSONObject().put("un", phone).put("authCode", graphCode).put("s", key), "");
    }

    /** sign 放在 URL 查询串；body 只发 {un, authCode}。 */
    static Result login(String phone, String smsCode) throws Exception {
        String raw = "authCode=" + smsCode + "&un=" + phone + SALT;
        String sign = md5(raw);
        return request("POST", "/acc/login?sign=" + sign,
                new JSONObject().put("un", phone).put("authCode", smsCode), "");
    }

    static Result account(String token) throws Exception {
        return request("GET", "/acc/view-info", null, token);
    }

    /** /ui/app/master 的 favos 即「常用设备」。 */
    static Result devices(String token) throws Exception {
        return request("GET", "/ui/app/master", null, token);
    }

    static Result wallet(String token) throws Exception {
        return request("GET", "/acc/wallet/owner?all=true", null, token);
    }

    static Result status(String token, String did) throws Exception {
        return request("GET", "/ui/app/dev/status?did=" + enc(did) + "&more=false&promo=false", null, token);
    }

    /** 扫码后把二维码 id 换成设备编号。 */
    static Result qrUse(String token, String id) throws Exception {
        return request("GET", "/qr/use?id=" + enc(id), null, token);
    }

    /** 启动前获取设备可选项（模式/通道/货道）。 */
    static Result statusOptions(String token, String did) throws Exception {
        return request("GET", "/ui/app/dev/status?did=" + enc(did) + "&more=true&promo=false", null, token);
    }

    /** 启动前允许积分支付；失败不影响出水。 */
    static Result enableScorePayment(String token) {
        try {
            return request("POST", "/acc/upt", new JSONObject().put("useScore", 1), token);
        } catch (Exception ignored) {
            return new Result(new JSONObject());
        }
    }

    static Result start(String token, String did, int ptype) throws Exception {
        return start(token, did, ptype, "");
    }

    static Result start(String token, String did, int ptype, String args) throws Exception {
        String path = "/dev/start?did=" + enc(did) + "&upgrade=true&ptype=" + ptype
                + "&rcp=false&cnt=1&args=" + URLEncoder.encode(args == null ? "" : args, "UTF-8");
        return request("GET", path, null, token);
    }

    static Result end(String token, String did) throws Exception {
        return request("GET", "/dev/end?did=" + enc(did) + "&rcp=false", null, token);
    }

    static Result favorite(String token, String did, boolean remove) throws Exception {
        return request("GET", "/dev/favo?did=" + enc(did) + "&remove=" + (remove ? "1" : "0"), null, token);
    }

    /** 从 /qr/use 响应里取设备编号；type=3/8 为设备/门锁。 */
    static String resolveQrDeviceId(Result r) {
        try {
            JSONObject data = r.data();
            int type = data.optJSONObject("qr") == null ? -1 : data.getJSONObject("qr").optInt("type", -1);
            if (type != 3 && type != 8) return "";
            JSONObject dev = data.optJSONObject("dev");
            return dev == null ? "" : dev.optString("id", "");
        } catch (Exception ignored) {
            return "";
        }
    }

    static final class Option {
        final int mode;
        final String name;
        Option(int mode, String name) { this.mode = mode; this.name = name; }
    }

    static final class Options {
        final java.util.List<Option> parts = new java.util.ArrayList<>();
        int subCount = 0;
        final java.util.List<String> goods = new java.util.ArrayList<>();
        boolean empty() { return parts.isEmpty() && subCount <= 1; }
    }

    /** 解析 bm.parts / subs / gs.items 为启动选项。 */
    static Options parseOptions(Result r) {
        Options o = new Options();
        try {
            JSONObject device = r.data().optJSONObject("device");
            if (device == null) return o;
            org.json.JSONArray parts = device.optJSONObject("bm") == null ? null
                    : device.getJSONObject("bm").optJSONArray("parts");
            if (parts != null) {
                for (int i = 0; i < parts.length(); i++) {
                    JSONObject p = parts.getJSONObject(i);
                    o.parts.add(new Option(p.optInt("mode", 0),
                            p.optString("name", "模式" + (i + 1))));
                }
            }
            org.json.JSONArray subs = device.optJSONArray("subs");
            o.subCount = subs == null ? 0 : subs.length();
            org.json.JSONArray items = device.optJSONObject("gs") == null ? null
                    : device.getJSONObject("gs").optJSONArray("items");
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject g = items.getJSONObject(i);
                    o.goods.add("{\"pos\":" + g.optInt("pos", 0) + ",\"out\":" + g.optInt("out", 0) + "}");
                }
            }
        } catch (Exception ignored) {}
        return o;
    }

    /** 按 ilife798 的规则组装 /dev/start 的 args。 */
    static String buildArgs(Options o, int index) {
        if (!o.parts.isEmpty()) {
            if (index < 0 || index >= o.parts.size()) return "";
            StringBuilder sb = new StringBuilder("{\"mode\":").append(o.parts.get(index).mode).append(",\"ext\":[");
            for (int i = 0; i < o.goods.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append(o.goods.get(i));
            }
            return sb.append("]}").toString();
        }
        if (o.subCount > 1) return "{\"pos\":" + index + ",\"mode\":null}";
        return "";
    }

    static int statusValue(Result r) throws Exception {
        r.require();
        JSONObject device = r.data().optJSONObject("device");
        JSONObject gene = device == null ? null : device.optJSONObject("gene");
        if (gene == null || !gene.has("status")) throw new Exception("没有取得设备状态，请稍后重试");
        return gene.getInt("status");
    }

    static String deviceName(Result r) {
        try {
            JSONObject device = r.data().optJSONObject("device");
            return device == null ? "" : device.optString("name", "");
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String md5(String s) throws Exception {
        byte[] d = MessageDigest.getInstance("MD5").digest(s.getBytes("UTF-8"));
        StringBuilder sb = new StringBuilder(32);
        for (byte b : d) sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return sb.toString();
    }
}
