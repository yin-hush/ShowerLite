package com.yinhush.showerlite;

import android.app.DownloadManager;
import android.content.Context;
import android.net.Uri;
import android.os.Environment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** 检查 GitHub Release 更新并下载 APK（参考 QB囤安卓版的更新方式）。 */
final class UpdateManager {
    static final String API = "https://api.github.com/repos/yin-hush/ShowerLite/releases/latest";
    static final String PAGE = "https://github.com/yin-hush/ShowerLite/releases/latest";

    static final class Info {
        String tag = "";
        String url = "";
        String page = PAGE;
        String error = "";
        boolean ok() { return error.isEmpty(); }
    }

    private UpdateManager() {}

    static Info check() {
        Info info = new Info();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(API).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "ShowerLite-Android");
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONObject j = new JSONObject(sb.toString());
            info.tag = j.optString("tag_name", "");
            JSONArray assets = j.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.getJSONObject(i);
                    String name = a.optString("name", "");
                    String dl = a.optString("browser_download_url", "");
                    if (name.toLowerCase(Locale.ROOT).endsWith(".apk") && !dl.isEmpty()) {
                        info.url = dl;
                        break;
                    }
                }
            }
            if (info.url.isEmpty()) info.error = "Release 中没有找到 APK 附件";
        } catch (Exception e) {
            info.error = e.getMessage() == null ? e.toString() : e.getMessage();
        } finally {
            if (c != null) c.disconnect();
        }
        return info;
    }

    /** 版本比较：v1.0.1 > 1.0.0，按数字段比较。 */
    static boolean newer(String latest, String current) {
        int[] a = numbers(latest), b = numbers(current);
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static int[] numbers(String s) {
        if (s == null) return new int[0];
        String raw = s.trim().replaceFirst("(?i)^v", "");
        String[] parts = raw.split("[.\\-]");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                out[i] = Integer.parseInt(parts[i].trim());
            } catch (Exception ignored) {
                out[i] = 0;
            }
        }
        return out;
    }

    static long download(Context context, String url, String name) {
        DownloadManager dm = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) throw new IllegalStateException("下载服务不可用");
        DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
        req.setTitle("校园生活更新");
        req.setDescription(name);
        req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        // 文件名追加时间戳：DownloadManager 遇到同名文件不覆盖、会另存副本，
        // 导致用户从通知栏装到上一次下载的旧包（曾发生 1.3.8 装成 1.3.7）。
        String unique = name.replaceAll("(?i)\\.apk$", "") + "-" + System.currentTimeMillis() + ".apk";
        req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, unique);
        req.setMimeType("application/vnd.android.package-archive");
        return dm.enqueue(req);
    }
}
