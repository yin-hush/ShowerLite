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
}
