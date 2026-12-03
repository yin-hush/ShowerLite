package com.yinhush.showerlite;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 胖乖生活（qiekj）饮水协议。
 * 全部为表单 POST，token 放 header，无签名。
 * 参考：github.com/3ryng1um/qiekj 与 github.com/wzs0512/qiekj-android
 */
final class PangGuaiApi {
    private static final String BASE = "https://userapi.qiekj.com/";
    private static final String VERSION = "1.59.3";
    private static final String UA = "okhttp/3.14.9";
    private static final String CONTENT_TYPE = "application/x-www-form-urlencoded;charset=UTF-8";
    // 促销组合：小票(-6)、小票(-7)、积分(8) 抵扣
    private static final String PROMO_HEAD =
            "[{\"assetId\":\"0\",\"oldPromotionId\":\"\",\"orgId\":\"0\",\"promotionId\":\"0\",\"promotionType\":\"-6\"},"
            + "{\"assetId\":\"0\",\"oldPromotionId\":\"\",\"orgId\":\"0\",\"promotionId\":\"0\",\"promotionType\":\"-7\"}";
    /** promotionType 8 = 积分抵扣（官方订单里显示为「积分抵扣」）。 */
    private static final String PROMO_POINTS =
            ",{\"assetId\":\"0\",\"oldPromotionId\":\"0\",\"orgId\":\"0\",\"promotionId\":\"0\",\"promotionType\":\"8\"}]";
    private static final String PROMOTIONS = PROMO_HEAD + PROMO_POINTS;

    /** 按设置拼装促销参数：关闭积分抵扣时不下发 promotionType 8。 */
    static String promotions(boolean usePoints) {
        return usePoints ? PROMOTIONS : PROMO_HEAD + "]";
    }

    /** 最近一次原始响应，供 App 内诊断展示。 */
    static String lastDevicesRaw = "";
    static String lastSkusRaw = "";
    static String lastSyncRaw = "";

    static final class Result {
        final int code;
        final String msg;
        final JSONObject json;
        final String raw;
        Result(JSONObject j, String rawText) {
            json = j;
            raw = rawText == null ? "" : rawText;
            code = j.optInt("code", j.optInt("status", -999));
            msg = j.optString("msg", j.optString("message", ""));
        }
        boolean ok() { return code == 0 || code == 200; }
        JSONObject data() { return json.optJSONObject("data"); }
        /** data 可能是 JSONObject，也可能是 JSONArray（设备列表就是数组）。 */
        Object rawData() { return json.opt("data"); }
    }

    static final class Device {
        final String goodsId;
        final String name;
        int dtype;   // 8=饮水 6=淋浴 10=洗烘 20=吹风 0=其它
        boolean pinned;
        String status = "";     // 设备状态，如「空闲」「使用中」
        String location = "";   // 设备位置，如「13、14号楼」
        Device(String id, String name) { this(id, name, 8); }
        Device(String id, String name, int dtype) {
            this.goodsId = id;
            this.name = name;
            this.dtype = dtype;
        }
    }

    static final class Unlock {
        final String msgId, orderNo;
        Unlock(String msgId, String orderNo) { this.msgId = msgId; this.orderNo = orderNo; }
    }

    static final class Sync {
        final int workStatus;
        final String identify;
        Sync(int workStatus, String identify) { this.workStatus = workStatus; this.identify = identify; }
    }

    PangGuaiApi() {}

    private static Result request(String path, Map<String, String> fields, String token, boolean loginApi)
            throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestProperty("Version", VERSION);
            c.setRequestProperty("channel", loginApi ? "android_app" : "channel");
            c.setRequestProperty("phoneBrand", "Redmi");
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Content-Type", CONTENT_TYPE);
            c.setRequestProperty("timestamp", String.valueOf(System.currentTimeMillis()));
            c.setRequestProperty("Host", "userapi.qiekj.com");
            c.setRequestProperty("Connection", "Keep-Alive");
            if (token != null && !token.isEmpty()) {
                c.setRequestProperty("token", token);
                c.setRequestProperty("Authorization", token);
            }
            StringBuilder body = new StringBuilder();
            for (Map.Entry<String, String> e : fields.entrySet()) {
                if (body.length() > 0) body.append("&");
                body.append(URLEncoder.encode(e.getKey(), "UTF-8")).append("=")
                        .append(URLEncoder.encode(e.getValue() == null ? "" : e.getValue(), "UTF-8"));
            }
            c.setDoOutput(true);
            try (OutputStream out = c.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int http = c.getResponseCode();
            if (http < 200 || http >= 300) throw new Exception("服务暂不可用（HTTP " + http + "）");
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            String bodyText = sb.toString();
            return new Result(new JSONObject(bodyText), bodyText);
        } finally {
            c.disconnect();
        }
    }

    private static Map<String, String> f(Object... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], String.valueOf(kv[i + 1]));
        return m;
    }

    static Result sendCode(String phone) throws Exception {
        return request("common/sms/sendCode", f("phone", phone, "template", "reg"), "", true);
    }

    static Result login(String phone, String code) throws Exception {
        return request("user/reg", f("channel", "android_app", "phone", phone, "verify", code), "", true);
    }

    static String token(Result r) throws Exception {
        if (!r.ok()) throw new Exception(r.msg.isEmpty() ? "登录失败（" + r.code + "）" : r.msg);
        JSONObject d = r.data();
        String t = d == null ? "" : d.optString("token", "");
        if (t.isEmpty()) throw new Exception("登录成功但未返回 token");
        return t;
    }

    static Result balance(String token) throws Exception {
        return request("user/balance", f("token", token), token, false);
    }

    /** 最近使用设备（饮水）。 */
    static List<Device> latestUsed(String token) throws Exception {
        Result r = request("goods/latestUsed", f("categoryCode", "5", "token", token), token, false);
        lastDevicesRaw = r.raw;
        if (!r.ok()) throw new Exception(r.msg.isEmpty() ? "获取设备失败" : r.msg);
        List<Device> out = new ArrayList<>();
        Object data = r.rawData();   // 服务端返回的是数组，不能用 optJSONObject
        if (data == null) return out;
        collectDevices(data, out);
        return out;
    }

    private static void collectDevices(Object node, List<Device> out) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            String goodsId = o.optString("goodsId", "");
            if (goodsId.isEmpty()) goodsId = o.optString("id", "");
            if (goodsId.isEmpty()) goodsId = o.optString("deviceId", "");
            if (!goodsId.isEmpty() && !hasDevice(out, goodsId)) {
                String nm = o.optString("goodsName", "");
                if (nm.isEmpty()) nm = o.optString("deviceName", "");
                if (nm.isEmpty()) nm = o.optString("name", "");
                if (nm.isEmpty()) nm = "设备";
                Device dev = new Device(goodsId, nm, detectType(o));
                dev.status = detectStatus(o);
                dev.location = detectLocation(o);
                out.add(dev);
            }
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                try { collectDevices(o.opt(k), out); } catch (Exception ignored) {}
            }
        } else if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                try { collectDevices(a.get(i), out); } catch (Exception ignored) {}
            }
        }
    }

    /** 从设备节点猜测类型：优先服务端类型字段，其次名称关键字。默认饮水(8)。 */
    private static int detectType(JSONObject o) {
        String raw = "";
        String[] keys = {"categoryCode", "category", "typeCode", "deviceType", "type", "dtype", "skillType"};
        for (String k : keys) if (!o.optString(k, "").isEmpty()) { raw = o.optString(k); break; }
        String t = raw.toLowerCase();
        if (t.equals("5") || t.contains("water") || t.contains("drink")) return 8;
        if (t.equals("6") || t.contains("shower") || t.contains("bath")) return 6;
        if (t.equals("10") || t.contains("wash") || t.contains("dry")) return 10;
        if (t.equals("20") || t.contains("hair") || t.contains("blow")) return 20;
        String nm = o.optString("goodsName", "") + o.optString("name", "");
        if (nm.contains("淋浴") || nm.contains("热水")) return 6;
        if (nm.contains("洗") || nm.contains("烘")) return 10;
        if (nm.contains("吹风") || nm.contains("吹风机")) return 20;
        if (nm.contains("饮") || nm.contains("水")) return 8;
        return 8;
    }

    /** 解析设备状态：优先文字状态字段，其次数值 workStatus。 */
    private static String detectStatus(JSONObject o) {
        String[] textKeys = {"statusText", "stateText", "workStatusText", "deviceStatusName",
                "statusName", "machineStatus", "onlineStatus"};
        for (String k : textKeys) {
            String v = o.optString(k, "");
            if (!v.isEmpty()) return v;
        }
        // 数值型状态：实测 workStatus 10=空闲 20=使用中（兼容 0/1/2/3 常见约定）
        for (String k : new String[]{"workStatus", "status", "state", "deviceStatus"}) {
            String v = o.optString(k, "");
            if (v.isEmpty()) continue;
            if (v.equals("10") || v.equals("0") || v.equals("1") || v.equalsIgnoreCase("idle")
                    || v.equalsIgnoreCase("free") || v.equals("空闲")) return "空闲";
            if (v.equals("20") || v.equals("2") || v.equalsIgnoreCase("busy") || v.equalsIgnoreCase("using")
                    || v.equals("使用中") || v.equals("工作中")) return "使用中";
            if (v.equals("30") || v.equals("3") || v.equalsIgnoreCase("offline") || v.equals("离线")) return "离线";
            return v;   // 其它原样显示
        }
        return "";
    }

    /** 解析设备位置。 */
    private static String detectLocation(JSONObject o) {
        String[] keys = {"location", "address", "siteName", "placeName", "position",
                "deviceAddress", "areaName", "floorName", "orgName"};
        for (String k : keys) {
            String v = o.optString(k, "");
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    private static boolean hasDevice(List<Device> list, String id) {
        for (Device d : list) if (d.goodsId.equals(id)) return true;
        return false;
    }

    /** 出水口/SKU：一个设备可能有多个出水口。 */
    static final class Sku {
        final String skuId;
        final String name;
        Sku(String id, String name) { this.skuId = id; this.name = name; }
    }

    /** 获取设备全部 SKU（data 是数组：data[0].skuId）。 */
    static List<Sku> skus(String token, String goodsId) throws Exception {
        Result r = request("goods/normal/skus", f("goodsId", goodsId, "token", token), token, false);
        lastSkusRaw = r.raw;
        if (!r.ok()) throw new Exception(r.msg.isEmpty() ? "获取SKU失败" : r.msg);
        List<Sku> out = new ArrayList<>();
        Object raw = r.rawData();
        JSONArray a = null;
        if (raw instanceof JSONArray) {
            a = (JSONArray) raw;
        } else if (raw instanceof JSONObject) {
            JSONObject d = (JSONObject) raw;
            a = d.optJSONArray("data");
            if (a == null) a = d.optJSONArray("skus");
        }
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("skuId", "");
                if (id.isEmpty()) id = o.optString("id", "");
                if (id.isEmpty()) continue;
                String nm = o.optString("skuName", "");
                if (nm.isEmpty()) nm = o.optString("name", "");
                if (nm.isEmpty()) nm = o.optString("skuTitle", "");
                if (nm.isEmpty()) nm = "出水口" + (i + 1);
                out.add(new Sku(id, nm));
            }
        }
        return out;
    }

    static String skuId(String token, String goodsId) throws Exception {
        List<Sku> list = skus(token, goodsId);
        if (list.isEmpty()) throw new Exception("未获取到 skuId");
        return list.get(0).skuId;
    }

    static String imei(String token, String goodsId) throws Exception {
        Result r = request("goods/normal/details", f("goodsId", goodsId, "token", token), token, false);
        if (!r.ok()) return "";
        JSONObject d = r.data();
        return d == null ? "" : d.optString("imei", "");
    }

    static void useIntegral(String token) throws Exception {
        Result r = request("userIntegral/checkUserIsRisk", f("token", token), token, false);
        if (!r.ok()) throw new Exception(r.msg.isEmpty() ? "积分检查失败" : r.msg);
    }

    /** 开通后付通道。method 决定支付方式：15=支付宝免密（默认），其它值可切换。 */
    static void addPayChannel(String token, String method) throws Exception {
        Result r = request("payChannelRoute/addUserAfterPayChannel",
                f("method", method, "token", token), token, false);
        if (!r.ok()) throw new Exception(r.msg.isEmpty() ? "开通支付通道失败" : r.msg);
    }

    static void checkLocation(String token, String imei) throws Exception {
        Result r = request("orderRisk/isCheckLocation",
                f("categoryCode", "04", "imei", imei, "token", token), token, false);
        if (!r.ok()) throw new Exception(r.msg.isEmpty() ? "位置校验失败" : r.msg);
    }

    static Unlock unlock(String token, String skuId) throws Exception {
        return unlock(token, skuId, true);
    }

    /** @param usePoints 是否携带积分抵扣（promotionType 8）。 */
    static Unlock unlock(String token, String skuId, boolean usePoints) throws Exception {
        Result r = request("goods/water/unlock",
                f("skuId", skuId, "promotions", promotions(usePoints), "token", token), token, false);
        if (!r.ok()) throw new Exception(r.msg.isEmpty() ? "启动失败" : r.msg);
        JSONObject d = r.data();
        if (d == null) throw new Exception("启动响应异常");
        return new Unlock(d.optString("msgId", ""), d.optString("orderNo", ""));
    }

    static Sync sync(String token, String skuId) throws Exception {
        Result r = request("goods/water/sync", f("skuId", skuId, "token", token), token, false);
        lastSyncRaw = r.raw;
        if (!r.ok()) throw new Exception(r.msg.isEmpty() ? "状态查询失败" : r.msg);
        // 参考官方脚本：data 可能缺失或为 null，此时按空对象处理，workStatus 视为 -1（非工作中）
        JSONObject d = null;
        Object raw = r.rawData();
        if (raw instanceof JSONObject) d = (JSONObject) raw;
        if (d == null) return new Sync(-1, "");
        return new Sync(d.optInt("workStatus", -1), d.optString("identify", ""));
    }

    static String createAfterPay(String token, String orderNo) throws Exception {
        Result r = request("order/afterPay/creating", f("orderNo", orderNo, "token", token), token, false);
        if (!r.ok()) throw new Exception(r.msg.isEmpty() ? "创建订单失败" : r.msg);
        JSONObject d = r.data();
        return d == null ? "" : d.optString("orderId", "");
    }

    /** 扫码内容解析：从二维码文本中提取 goodsId / skuId。 */
    static String parseScan(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.matches("\\d{6,}")) return s;
        String[] keys = {"goodsId", "goods_id", "skuId", "sku_id", "id"};
        for (String k : keys) {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("[?&]" + k + "=([A-Za-z0-9_\\-]+)").matcher(s);
            if (m.find()) return m.group(1);
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("/([A-Za-z0-9_\\-]{10,})$").matcher(s);
        if (m.find()) return m.group(1);
        return "";
    }
}
