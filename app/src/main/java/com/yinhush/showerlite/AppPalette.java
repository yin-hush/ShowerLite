package com.yinhush.showerlite;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/** 统一配色：亮色 / 暗色 / 跟随系统，主题模式保存在本机。 */
public final class AppPalette {
    public static final int MODE_LIGHT = 0, MODE_DARK = 1, MODE_SYSTEM = 2;
    private static final String PREFS = "showerlite";
    private static final String KEY_THEME = "theme_mode";

    public final boolean dark;
    public final int background, surface, text, textSecondary;
    public final int primary, onPrimary, primaryContainer, onPrimaryContainer;
    public final int outline, statusBar;

    private AppPalette(boolean dark) {
        this.dark = dark;
        if (dark) {
            background = 0xFF12151A;
            surface = 0xFF1E242C;
            text = 0xFFE8EAED;
            textSecondary = 0xFF9AA0A6;
            primary = 0xFF64B5F6;
            onPrimary = 0xFF0F1419;
            primaryContainer = 0xFF1B3B5C;
            onPrimaryContainer = 0xFFBBDEFB;
            outline = 0xFF3A424D;
            statusBar = 0xFF0F1419;
        } else {
            background = 0xFFE9EDF2;
            surface = 0xFFF8FAFC;
            text = 0xFF1A1C1E;
            textSecondary = 0xFF667085;
            primary = 0xFF1976D2;
            onPrimary = 0xFFFFFFFF;
            primaryContainer = 0xFFDCE9F9;
            onPrimaryContainer = 0xFF0D47A1;
            outline = 0xFFD3DBE4;
            statusBar = 0xFF1976D2;
        }
    }

    public static int mode(Context context) {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return p.getInt(KEY_THEME, MODE_SYSTEM);
    }

    public static void setMode(Context context, int mode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(KEY_THEME, mode).apply();
    }

    public static boolean systemDark(Context context) {
        int ui = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return ui == Configuration.UI_MODE_NIGHT_YES;
    }

    public static AppPalette from(Context context) {
        int m = mode(context);
        boolean dark = m == MODE_DARK || (m == MODE_SYSTEM && systemDark(context));
        return new AppPalette(dark);
    }
}
