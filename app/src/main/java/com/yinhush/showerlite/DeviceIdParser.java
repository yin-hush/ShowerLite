package com.yinhush.showerlite;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 从扫码内容或用户粘贴文本中提取 798 设备编号。 */
final class DeviceIdParser {
    private static final Pattern URL_ID = Pattern.compile("[?&]id=([A-Za-z0-9_\\-]{4,})");
    private static final Pattern PATH_ID = Pattern.compile("/([A-Za-z0-9_\\-]{6,})$");

    private DeviceIdParser() {}

    static String parse(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        Matcher m = URL_ID.matcher(s);
        if (m.find()) return m.group(1);
        m = PATH_ID.matcher(s);
        if (m.find()) return m.group(1);
        if (s.matches("[A-Za-z0-9_\\-]{4,64}")) return s;
        return "";
    }

    static boolean valid(String id) {
        return id != null && id.matches("[A-Za-z0-9_\\-]{4,64}");
    }

    /** 解析官方二维码内容：返回 deviceId（可直接用）或 qrId（需 /qr/use 换取）。 */
    static final class Qr {
        public final String deviceId;
        public final String qrId;
        Qr(String deviceId, String qrId) { this.deviceId = deviceId; this.qrId = qrId; }
    }

    static Qr parseOfficial(String raw) {
        if (raw == null) return new Qr("", "");
        String s = raw.trim();
        if (s.isEmpty()) return new Qr("", "");
        if (s.matches("\\d+")) return new Qr(s, "");
        // https://i.ilife798.com/q/1/b?id=XXXX 或 /q/1/s?id=
        Matcher m = Pattern.compile("^https?://.+/q/\\d+/(?:b|s|billing|vip|wallet)\\?id=([A-Za-z0-9_\\-]+)")
                .matcher(s);
        if (m.find()) return new Qr("", m.group(1));
        // 路径形式：https://i.ilife798.com/q/1/bm/xxxx
        m = PATH_ID.matcher(s);
        if (m.find()) return new Qr(m.group(1), "");
        if (s.matches("[A-Za-z0-9_\\-]{4,64}")) return new Qr(s, "");
        return new Qr("", "");
    }
}
