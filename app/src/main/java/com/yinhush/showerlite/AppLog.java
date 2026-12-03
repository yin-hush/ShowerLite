package com.yinhush.showerlite;

import android.content.Context;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 轻量运行日志：环形保留最近 100 条，写入 filesDir/app.log（约 20KB 以内）。
 * 只记录关键动作与错误，不记录 Token、手机号等敏感内容。
 */
public final class AppLog {
    private static final int MAX_LINES = 100;
    private static final String FILE = "app.log";
    private static final String PREFS = "showerlite";
    private static final String KEY_ON = "log_on";

    private AppLog() {}

    public static boolean enabled(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, true);
    }

    public static void setEnabled(Context c, boolean on) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply();
    }

    public static synchronized void add(Context c, String tag, String msg) {
        if (c == null || !enabled(c)) return;
        String text = msg == null ? "" : msg.replace('\n', ' ');
        String line = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(new Date())
                + " [" + tag + "] " + text;
        try {
            File f = new File(c.getFilesDir(), FILE);
            List<String> lines = new ArrayList<>();
            if (f.exists()) {
                try (BufferedReader br = new BufferedReader(new FileReader(f))) {
                    String s;
                    while ((s = br.readLine()) != null) lines.add(s);
                }
            }
            lines.add(line);
            while (lines.size() > MAX_LINES) lines.remove(0);
            try (BufferedWriter bw = new BufferedWriter(new FileWriter(f, false))) {
                for (String s : lines) {
                    bw.write(s);
                    bw.newLine();
                }
            }
        } catch (Exception ignored) {}
    }

    public static synchronized String read(Context c) {
        File f = new File(c.getFilesDir(), FILE);
        if (!f.exists()) return "（暂无日志）";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String s;
            while ((s = br.readLine()) != null) sb.append(s).append('\n');
        } catch (Exception e) {
            return "（读取失败：" + e.getMessage() + "）";
        }
        return sb.length() == 0 ? "（暂无日志）" : sb.toString();
    }

    public static synchronized void clear(Context c) {
        try {
            new File(c.getFilesDir(), FILE).delete();
        } catch (Exception ignored) {}
    }
}
