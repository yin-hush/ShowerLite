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
            // 暗色：蓝黑底 + 雾蓝主色，保持低亮度、护眼
            background = 0xFF14181E;
            surface = 0xFF1E242C;
            text = 0xFFE9E6DF;
            textSecondary = 0xFF97A1B2;
            primary = 0xFF8FB3E0;
            onPrimary = 0xFF0F1419;
            primaryContainer = 0xFF263140;
            onPrimaryContainer = 0xFFC6D8EE;
            outline = 0xFF313B47;
            statusBar = 0xFF14181E;
        } else {
            // 亮色：米白底 + 云雾蓝点缀（取自用户参考图）
            background = 0xFFF7F3EA;
            surface = 0xFFFFFDF8;
            text = 0xFF2B3038;
            textSecondary = 0xFF7C8698;
            primary = 0xFF5B80B0;
            onPrimary = 0xFFFFFFFF;
            primaryContainer = 0xFFDEE8F4;
            onPrimaryContainer = 0xFF3B5A82;
            outline = 0xFFE6E0D4;
            statusBar = 0xFF5B80B0;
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
