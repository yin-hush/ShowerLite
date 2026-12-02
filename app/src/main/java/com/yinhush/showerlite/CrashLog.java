package com.yinhush.showerlite;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 把启动崩溃原因写到本机文件，下次打开时显示，便于远程排查。 */
public final class CrashLog {
    private static final String FILE = "crash.txt";

    private CrashLog() {}

    public static void install(final Context context) {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringBuilder sb = new StringBuilder();
                sb.append("=== ")
                        .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date()))
                        .append(" ===\n");
                sb.append("Thread: ").append(thread.getName()).append("\n");
                sb.append(error.toString()).append("\n");
                appendTrace(sb, error.getStackTrace());
                Throwable cause = error.getCause();
                while (cause != null) {
                    sb.append("Caused by: ").append(cause.toString()).append("\n");
                    appendTrace(sb, cause.getStackTrace());
                    cause = cause.getCause();
                }
                write(context, sb.toString());
            } catch (Throwable ignored) {}
            if (previous != null) previous.uncaughtException(thread, error);
            else System.exit(1);
        });
    }

    public static String read(Context context) {
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(context.openFileInput(FILE), "UTF-8"))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append("\n");
            return sb.toString();
        } catch (Exception ignored) {
            return "";
        }
    }

    public static void clear(Context context) {
        try {
            context.deleteFile(FILE);
        } catch (Exception ignored) {}
    }

    /** 已捕获但不希望导致崩溃的异常，也记下来供排查。 */
    public static void soft(Context context, String tag, Exception error) {
        StringBuilder sb = new StringBuilder(read(context));
        sb.append("[soft] ").append(tag).append(": ").append(error.toString()).append("\n");
        appendTrace(sb, error.getStackTrace());
        write(context, sb.toString());
    }

    private static void appendTrace(StringBuilder sb, StackTraceElement[] trace) {
        if (trace == null) return;
        for (StackTraceElement e : trace) sb.append("  at ").append(e.toString()).append("\n");
    }

    private static void write(Context context, String value) {
        try (Writer w = new OutputStreamWriter(
                context.openFileOutput(FILE, Context.MODE_PRIVATE), "UTF-8")) {
            w.write(value);
        } catch (Exception ignored) {}
    }
}
