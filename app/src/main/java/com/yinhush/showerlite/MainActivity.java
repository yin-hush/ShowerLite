package com.yinhush.showerlite;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.net.Uri;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.PopupMenu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** 淋浴助手：只保留淋浴控制与常用设备，去掉官方 App 的广告和积分任务。 */
public class MainActivity extends Activity {
    private AppPalette palette;
    private int BLUE, GRAY, INK, CARD, BG;

    private Store store;
    private final IlifeApi api = new IlifeApi();
    private String token = "", phone = "", message = "", wallet = "";
    private List<Device> devices = new ArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private int generation, captchaGeneration;
    private boolean busy, foreground, loginPage, syncing;
    // 页签：0 淋浴 / 1 洗烘 / 2 吹风 / 3 饮水 / 4 常用设备（全部）
    private static final int[] TAB_DTYPES = {6, 10, 20, 8, 0};
    private static final String[] TAB_LABELS = {"淋浴", "洗烘", "吹风", "饮水", "常用设备"};
    private int activeTab = 0;
    private long lastPoll;
    private String captchaKey = "";
    private boolean captchaReady;

    private FrameLayout root;
    private TextView notice, accountLabel, balanceLabel;
    private ImageView privacyEye;
    private EditText phoneInput, captchaInput, smsInput;
    private Button smsButton, loginButton;
    private ImageView captchaImage;
    private LinearLayout deviceList;
    private View emptyView;
    private final java.util.List<View> tabViews = new java.util.ArrayList<>();
    private Button refreshButton;
    private AlertDialog addDialog;
    private DownloadManager downloadManager;
    private BroadcastReceiver downloadReceiver;
    private String pendingCrash = "";

    private int dp(float n) { return (int) (getResources().getDisplayMetrics().density * n + .5f); }

    private TextView text(String s, int size, int color) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private int alpha(int color, int a) { return (color & 0x00FFFFFF) | (a << 24); }

    private void gap(LinearLayout l, int h) {
        Space s = new Space(this);
        l.addView(s, new LinearLayout.LayoutParams(1, dp(h)));
    }

    private Button button(String label, boolean primary, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setMinHeight(dp(46));
        b.setPadding(dp(14), 0, dp(14), 0);
        b.setTextColor(primary ? palette.onPrimary : BLUE);
        b.setStateListAnimator(null);
        b.setBackground(new RippleDrawable(
                ColorStateList.valueOf(alpha(primary ? palette.onPrimary : BLUE, 40)),
                shape(primary ? BLUE : palette.primaryContainer, 22), null));
        b.setOnClickListener(click);
        return b;
    }

    private void setText(TextView v, String s) {
        if (!TextUtils.equals(v.getText(), s)) v.setText(s);
    }

    @Override
    protected void onCreate(Bundle state) {
        CrashLog.install(getApplicationContext());
        palette = AppPalette.from(this);
        setTheme(palette.dark ? R.style.AppThemeDark : R.style.AppTheme);
        BLUE = palette.primary;
        GRAY = palette.textSecondary;
        INK = palette.text;
        CARD = palette.surface;
        BG = palette.background;
        super.onCreate(state);
        pendingCrash = CrashLog.read(this);
        if (!pendingCrash.isEmpty()) CrashLog.clear(this);
        store = new Store(this);
        phone = store.phone();
        try {
            token = store.token();
        } catch (Exception e) {
            message = "本机登录信息无法读取，请重新验证手机号";
        }
        devices = store.devices(phone);
        wallet = store.wallet(phone);
        downloadManager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        registerDownloadReceiver();
        mountShell();
        if (token.isEmpty() || store.reauth()) showLogin();
        else showHome();
        // 启动落在哪个模块：按「模块设置」里的顺序取第一个可见模块（顺序第一 = 默认页）
        String firstMod = store.moduleOrder().startsWith(MOD_PG) ? MOD_PG : MOD_HUI;
        if (!store.moduleShow(firstMod)) {
            String other = MOD_PG.equals(firstMod) ? MOD_HUI : MOD_PG;
            firstMod = store.moduleShow(other) ? other : "settings";
        }
        if ("settings".equals(firstMod)) switchModule(2);
        else if (MOD_PG.equals(firstMod)) switchModule(1);
        if (pangGuaiMode && pgPage == null) {
            pgPage = new PangGuaiPage(this, store, this::syncModuleView);
            pgPage.onCreate();
        }
        syncModuleView();
        prefetchNotes();   // 静默预取使用说明，改完说明下次打开即是最新
        if (!pendingCrash.isEmpty()) showCrashReport();
    }

    private void showCrashReport() {
        final String log = pendingCrash.length() > 3000
                ? pendingCrash.substring(0, 3000) + "\n…（已截断）" : pendingCrash;
        new AlertDialog.Builder(this)
                .setTitle("上次启动异常记录")
                .setMessage(log)
                .setNegativeButton("关闭", null)
                .setPositiveButton("复制日志", (a, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("crash", pendingCrash));
                    Toast.makeText(this, "已复制，可发给我排查", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        String scanCode = data.getStringExtra(ScanActivity.EXTRA_CODE);
        if (req == 40) {
            if (pgPage != null && scanCode != null) pgPage.onScanResult(scanCode);
            return;
        }
        if (req != 30 || loginPage) return;
        String code = data.getStringExtra(ScanActivity.EXTRA_CODE);
        if (code == null || code.trim().isEmpty()) return;
        final DeviceIdParser.Qr parsed = DeviceIdParser.parseOfficial(code);
        if (!parsed.deviceId.isEmpty()) {
            addDialog(parsed.deviceId);
        } else if (!parsed.qrId.isEmpty()) {
            final String t = token;
            setMessage("正在识别二维码…", false);
            job(() -> {
                IlifeApi.Result r = api.qrUse(t, parsed.qrId);
                r.require();
                return api.resolveQrDeviceId(r);
            }, did -> {
                if (did.isEmpty()) {
                    setMessage("二维码中未找到设备，请手动输入编号", true);
                } else {
                    addDialog(did);
                }
            }, e -> setMessage("识别失败：" + safeError(e), true));
        } else {
            setMessage("无法识别该二维码，请手动输入设备编号", true);
            addDialog(code);
        }
    }

    private void registerDownloadReceiver() {
        downloadReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                if (id < 0 || downloadManager == null) return;
                DownloadManager.Query q = new DownloadManager.Query();
                q.setFilterById(id);
                android.database.Cursor cursor = downloadManager.query(q);
                if (cursor == null) return;
                try {
                    if (!cursor.moveToFirst()) return;
                    int status = cursor.getInt(cursor.getColumnIndex(DownloadManager.COLUMN_STATUS));
                    if (status != DownloadManager.STATUS_SUCCESSFUL) return;
                    Uri uri = downloadManager.getUriForDownloadedFile(id);
                    if (uri == null) return;
                    Intent install = new Intent(Intent.ACTION_VIEW);
                    install.setDataAndType(uri, "application/vnd.android.package-archive");
                    install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        startActivity(install);
                    } catch (Exception ignored) {}
                } finally {
                    cursor.close();
                }
            }
        };
        try {
            // Android 14+（targetSdk 34+）动态注册广播必须声明导出策略，
            // 否则抛 SecurityException 导致启动闪退。
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                registerReceiver(downloadReceiver,
                        new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                        Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(downloadReceiver,
                        new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE));
            }
        } catch (Exception e) {
            CrashLog.soft(this, "registerReceiver", e);
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // 跟随系统模式：系统明暗切换时重建界面
        if (AppPalette.mode(this) == AppPalette.MODE_SYSTEM && !loginPage) {
            applyThemeAndRebuild();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        foreground = true;
        handler.removeCallbacks(ticker);
        handler.post(ticker);
        if (!pangGuaiMode && !settingsMode && !loginPage && !devices.isEmpty()) refresh(false);
        if (pangGuaiMode && pgPage != null) pgPage.onResume();
    }

    @Override
    protected void onPause() {
        foreground = false;
        handler.removeCallbacks(ticker);
        if (pgPage != null) pgPage.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        generation++;
        worker.shutdownNow();
        handler.removeCallbacksAndMessages(null);
        if (addDialog != null && addDialog.isShowing()) addDialog.dismiss();
        if (pgPage != null) pgPage.destroy();
        if (downloadReceiver != null) {
            try {
                unregisterReceiver(downloadReceiver);
            } catch (Exception ignored) {}
            downloadReceiver = null;
        }
        super.onDestroy();
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!foreground) return;
            updateCooldown();
            if (!pangGuaiMode && !settingsMode && !loginPage && !busy && !syncing && !devices.isEmpty()
                    && SystemClock.elapsedRealtime() - lastPoll >= 3000) {
                lastPoll = SystemClock.elapsedRealtime();
                pollDevices();
            }
            handler.postDelayed(this, 500);
        }
    };

    // ===== 双模块容器与底部导航 =====
    private FrameLayout pageHost;      // 承载当前模块的页面
    private View bottomBar;
    private View huiBtn, pgBtn, settingsBtn;
    private final java.util.Map<Integer, View> navButtons = new java.util.HashMap<>();
    private FrameLayout shellView;
    private boolean pangGuaiMode;      // false=慧生活, true=胖乖生活
    private boolean settingsMode;      // true=设置页
    private View settingsView;         // 设置页视图
    private PangGuaiPage pgPage;

    /** 建立一次性的外壳：模块区域 + 底部导航。 */
    private void mountShell() {
        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(BG);

        pageHost = new FrameLayout(this);
        pageHost.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                    in.getSystemWindowInsetRight(), dp(66));
            return in.consumeSystemWindowInsets();
        });
        shell.addView(pageHost, new FrameLayout.LayoutParams(-1, -1, Gravity.TOP));

        bottomBar = buildBottomBar();
        shell.addView(bottomBar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        setContentView(shell);
        shellView = shell;
        shell.requestApplyInsets();
    }

    /** 建立慧生活页面（登录页/主页共用），放进模块容器。 */
    private void mount() {
        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        huiPageView = root;
        if (pageHost != null) syncModuleView();
    }

    private View buildBottomBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(CARD);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));

        // 按「模块设置」里的顺序与可见性动态生成，设置永远在最后
        java.util.List<Integer> order = new java.util.ArrayList<>();
        boolean pgFirst = store.moduleOrder().startsWith("pg");
        boolean showHui = store.moduleShow("hui"), showPg = store.moduleShow("pg");
        if (pgFirst) {
            if (showPg) order.add(1);
            if (showHui) order.add(0);
        } else {
            if (showHui) order.add(0);
            if (showPg) order.add(1);
        }
        if (order.isEmpty()) order.add(0);   // 兜底：至少留一个模块
        order.add(2);

        navButtons.clear();
        for (int i = 0; i < order.size(); i++) {
            int which = order.get(i);
            String label = which == 0 ? "慧生活" : which == 1 ? "胖乖生活" : "设置";
            View b = moduleButton(label, which);
            navButtons.put(which, b);
            bar.addView(b, navParams(i > 0, true));
        }
        if (navButtons.containsKey(0)) huiBtn = navButtons.get(0);
        if (navButtons.containsKey(1)) pgBtn = navButtons.get(1);
        if (navButtons.containsKey(2)) settingsBtn = navButtons.get(2);
        return bar;
    }

    /** 模块顺序/可见性改动后重建底部导航。 */
    private void rebuildNav() {
        if (shellView == null || bottomBar == null) return;
        int idx = shellView.indexOfChild(bottomBar);
        LinearLayout bar = (LinearLayout) buildBottomBar();
        shellView.removeView(bottomBar);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        if (idx >= 0 && idx <= shellView.getChildCount()) shellView.addView(bar, idx, lp);
        else shellView.addView(bar, lp);
        bottomBar = bar;
        updateModuleButtons();
    }

    private LinearLayout.LayoutParams navParams(boolean leftGap, boolean rightGap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(50), 1f);
        if (leftGap) lp.leftMargin = dp(4);
        if (rightGap) lp.rightMargin = dp(4);
        return lp;
    }

    /** which: 0=慧生活 1=胖乖生活 2=设置 */
    private View moduleButton(String label, final int which) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        TextView t = text(label, 13, BLUE);
        t.setTypeface(null, Typeface.BOLD);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        t.setTag("label");
        b.addView(t, new LinearLayout.LayoutParams(-1, dp(50)));
        b.setBackground(shape(palette.primaryContainer, 12));
        b.setOnClickListener(v -> switchModule(which));
        return b;
    }

    private void updateModuleButtons() {
        int active = settingsMode ? 2 : (pangGuaiMode ? 1 : 0);
        for (java.util.Map.Entry<Integer, View> e : navButtons.entrySet()) {
            setModuleButton(e.getValue(), e.getKey() == active);
        }
    }

    private void setModuleButton(View v, boolean active) {
        TextView t = (TextView) v.findViewWithTag("label");
        t.setTextColor(active ? palette.onPrimary : BLUE);
        v.setBackground(shape(active ? BLUE : palette.primaryContainer, 12));
    }

    /** which: 0=慧生活 1=胖乖生活 2=设置 */
    private void switchModule(int which) {
        boolean toSettings = which == 2;
        boolean toPangGuai = which == 1;
        if (settingsMode == toSettings && pangGuaiMode == toPangGuai) return;
        settingsMode = toSettings;
        pangGuaiMode = toPangGuai;
        updateModuleButtons();
        if (pangGuaiMode) {
            if (pgPage == null) pgPage = new PangGuaiPage(this, store, this::syncModuleView);
            pgPage.onCreate();
        } else if (settingsMode) {
            settingsView = buildSettingsView();
        }
        syncModuleView();
    }

    /** 把当前模块的页面视图放进容器。 */
    private void syncModuleView() {
        if (pageHost == null) return;
        pageHost.removeAllViews();
        View v;
        if (settingsMode) v = settingsView;
        else if (pangGuaiMode) v = (pgPage != null ? pgPage.getView() : null);
        else v = (root != null ? findHuiPage() : null);
        if (v != null && v.getParent() == null) pageHost.addView(v, new FrameLayout.LayoutParams(-1, -1));
        updateModuleButtons();
        updatePrivacyEye();
        if (pgPage != null) pgPage.applyPrivacy();
    }

    /** 设置页：收纳两个模块共用的全局功能。 */
    private View buildSettingsView() {
        LinearLayout page = column();
        page.setBackgroundColor(BG);
        page.setPadding(dp(20), dp(28), dp(20), dp(24));

        TextView head = text("设置", 22, BLUE);
        head.setTypeface(null, Typeface.BOLD);
        page.addView(head);
        gap(page, 26);

        page.addView(settingsItem("外观主题", "亮色 / 暗色 / 跟随系统", v -> showThemeDialog()));
        gap(page, 12);
        page.addView(settingsItem("模块设置",
                "顺序：" + (store.moduleOrder().startsWith("pg") ? "胖乖生活 → 慧生活" : "慧生活 → 胖乖生活")
                        + "　显示：" + visibleSummary(), v -> showModuleSettings()));
        gap(page, 12);
        page.addView(settingsItem("检查更新", "当前版本 " + versionName(), v -> checkUpdate()));
        gap(page, 12);
        page.addView(settingsItem("关于", "版本说明与免责声明", v -> showAbout()));
        gap(page, 12);
        page.addView(settingsItem("软件日志", "可开关，最近 100 条，便于报错排查", v -> showLogMenu()));
        gap(page, 26);
        page.addView(usageNote());

        return page;
    }

    private String visibleSummary() {
        boolean h = store.moduleShow("hui"), p = store.moduleShow("pg");
        if (h && p) return "两个都显示";
        return h ? "仅慧生活" : p ? "仅胖乖生活" : "两个都显示";
    }

    /** 模块设置：调整顺序与是否展示。 */
    private static final String MOD_HUI = "hui", MOD_PG = "pg";

    private String moduleName(String key) { return MOD_PG.equals(key) ? "胖乖生活" : "慧生活"; }

    /** 顺序/显示状态变化后的统一处理：重建导航、必要时切换当前模块、刷新设置页。 */
    private void applyModuleChange() {
        rebuildNav();
        boolean curHidden = !settingsMode
                && (pangGuaiMode ? !store.moduleShow(MOD_PG) : !store.moduleShow(MOD_HUI));
        if (curHidden) {
            switchModule(store.moduleShow(MOD_HUI) ? 0 : store.moduleShow(MOD_PG) ? 1 : 2);
        }
        if (settingsMode) {
            settingsView = buildSettingsView();
            syncModuleView();
        }
    }

    /** 模块设置：拖动 ⠿ 调整顺序、勾选是否显示，点「确定」才写入并刷新。 */
    private void showModuleSettings() {
        LinearLayout box = column();
        box.setPadding(dp(20), dp(10), dp(20), dp(2));
        box.addView(text("按住 ⠿ 拖动调整顺序，改完点「确定」", 12, GRAY));
        gap(box, 8);

        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        box.addView(list);

        final java.util.LinkedHashMap<String, CheckBox> checks = new java.util.LinkedHashMap<>();
        final CheckBox[] quickRef = new CheckBox[1];   // 胖乖「快捷接水」勾选框（只有胖乖行有）
        if (store.moduleOrder().startsWith(MOD_PG)) {
            list.addView(moduleRow(MOD_PG, list, checks, quickRef));
            list.addView(moduleRow(MOD_HUI, list, checks, quickRef));
        } else {
            list.addView(moduleRow(MOD_HUI, list, checks, quickRef));
            list.addView(moduleRow(MOD_PG, list, checks, quickRef));
        }

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("模块设置").setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", null)
                .create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            boolean any = false;
            for (CheckBox cb : checks.values()) any |= cb.isChecked();
            if (!any) {
                Toast.makeText(this, "至少保留一个模块", Toast.LENGTH_SHORT).show();
                return;
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < list.getChildCount(); i++) {
                if (i > 0) sb.append(',');
                sb.append(list.getChildAt(i).getTag());
            }
            store.moduleOrder(sb.toString());
            for (java.util.Map.Entry<String, CheckBox> en : checks.entrySet()) {
                store.moduleShow(en.getKey(), en.getValue().isChecked());
            }
            if (quickRef[0] != null) store.pgQuick(quickRef[0].isChecked());
            applyModuleChange();
            dlg.dismiss();
        });
    }

    /** 一行：⠿ 拖动手柄 + 模块名勾选框（胖乖那行右侧多一个「快捷接水」）。改动点确定才落盘。 */
    private View moduleRow(final String key, final LinearLayout list,
                           final java.util.Map<String, CheckBox> checks,
                           final CheckBox[] quickRef) {
        final LinearLayout r = row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(8), 0, dp(8), 0);
        r.setBackground(shape(CARD, 12));
        r.setTag(key);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(6);
        r.setLayoutParams(lp);

        TextView handle = text("⠿", 20, GRAY);
        handle.setGravity(Gravity.CENTER);
        handle.setClickable(true);
        handle.setPadding(dp(10), dp(18), dp(14), dp(18));
        r.addView(handle);

        CheckBox cb = new CheckBox(this);
        cb.setText(moduleName(key));
        cb.setTextSize(15);
        cb.setTextColor(INK);
        cb.setChecked(store.moduleShow(key));
        checks.put(key, cb);
        cb.setOnCheckedChangeListener((b, on) -> {
            // 只在弹窗内做校验，不写存储（点确定才保存）
            if (on) return;
            for (java.util.Map.Entry<String, CheckBox> en : checks.entrySet()) {
                if (!en.getKey().equals(key) && en.getValue().isChecked()) return;
            }
            Toast.makeText(this, "至少保留一个模块", Toast.LENGTH_SHORT).show();
            b.setChecked(true);
        });
        r.addView(cb, new LinearLayout.LayoutParams(0, -2, 1));

        // 胖乖行右侧的「快捷接水」：勾上则设备卡直接列出出水口按钮，省一次点击
        if (MOD_PG.equals(key)) {
            CheckBox quick = new CheckBox(this);
            quick.setText("快捷接水");
            quick.setTextSize(12);
            quick.setTextColor(GRAY);
            quick.setChecked(store.pgQuick());
            quick.setPadding(0, 0, dp(4), 0);
            quickRef[0] = quick;
            r.addView(quick, new LinearLayout.LayoutParams(-2, -2));
        }

        handle.setOnTouchListener(new View.OnTouchListener() {
            float grabOffset;   // 按下点相对本行顶部的偏移，保证拖动时行跟手
            boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dragging = true;
                        grabOffset = e.getRawY() - screenTop(r);
                        // 让所有祖先（Dialog 面板等）不要截获后续 MOVE，否则拖动会断
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                        r.setElevation(dp(10));
                        r.setAlpha(0.96f);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        if (!dragging) return false;
                        // 按"本行应该落在哪个高度"来算，而不是累计位移差——
                        // 行距含 margin，用高度累加会越拖越偏（表现为越拖越灵敏）
                        float desiredTop = e.getRawY() - grabOffset - screenTop(list);
                        int target = list.getChildCount() - 1;
                        for (int i = 0; i < list.getChildCount(); i++) {
                            View c = list.getChildAt(i);
                            if (c == r) continue;
                            if (desiredTop + r.getHeight() / 2f < c.getTop() + c.getHeight() / 2f) {
                                target = i;
                                break;
                            }
                        }
                        if (list.indexOfChild(r) != target) {
                            list.removeView(r);
                            list.addView(r, target);
                        }
                        r.setTranslationY(desiredTop - r.getTop());
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (!dragging) return false;
                        dragging = false;
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                        r.setElevation(0);
                        r.setAlpha(1f);
                        r.animate().translationY(0).setDuration(120).start();
                        // 顺序只在弹窗内变化，点「确定」时才保存
                        return true;
                }
                return false;
            }
        });
        return r;
    }

    /** View 在屏幕上的顶部坐标（用于拖动换算）。 */
    private float screenTop(View v) {
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        return loc[1];
    }


    /** 软件日志：开关 / 查看复制 / 清除。 */    private void showLogMenu() {
        final boolean on = AppLog.enabled(this);
        new AlertDialog.Builder(this)
                .setTitle("软件日志")
                .setMessage(on
                        ? "已开启：只在本机记录最近 100 条关键动作与错误（约 20KB），不记录 Token 与手机号。"
                        : "已关闭：不记录任何日志。")
                .setPositiveButton("查看并复制", (a, w) -> showLogContent())
                .setNeutralButton(on ? "关闭日志" : "开启日志", (a, w) -> {
                    AppLog.setEnabled(this, !on);
                    Toast.makeText(this, !on ? "日志已开启" : "日志已关闭", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("清除", (a, w) -> {
                    AppLog.clear(this);
                    Toast.makeText(this, "日志已清除", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void showLogContent() {
        TextView box = new TextView(this);
        box.setText(AppLog.read(this));
        box.setTextSize(11);
        box.setTextColor(INK);
        box.setTypeface(Typeface.MONOSPACE);
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        ScrollView sc = new ScrollView(this);
        sc.addView(box);
        new AlertDialog.Builder(this).setTitle("运行日志")
                .setView(sc)
                .setPositiveButton("复制全部", (a, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("log", AppLog.read(this)));
                    Toast.makeText(this, "日志已复制", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("关闭", null).show();
    }

    /** 设置页底部使用说明（点击查看全文，内容可在仓库在线更新）。 */
    private View usageNote() {
        LinearLayout card = column();
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        card.setBackground(shape(CARD, 14));
        LinearLayout head = row();
        TextView title = text("使用说明", 15, INK);
        title.setTypeface(null, Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(text("查看全文 ›", 12, BLUE));
        card.addView(head);
        gap(card, 8);
        String[] notes = {
                "· 胖乖生活充值请在支付宝「胖乖生活」小程序或官方 App 内完成。",
                "· 复制的登录信息（Token）切勿发给他人；本工具只在手机本地保存信息，泄露后果自负。"
        };
        for (String n : notes) {
            TextView line = text(n, 12, GRAY);
            line.setLineSpacing(dp(3), 1f);
            card.addView(line);
            gap(card, 4);
        }
        card.setOnClickListener(v -> showUsageNotes());
        return card;
    }

    // 说明文档放在仓库 main 根目录，不经过 Pages 部署；改说明只改 md 即可
    // 三个源：raw 主源，gcore/jsDelivr 与 gh-proxy 兜底（国内网络常有某一路不通）
    private static final String[] NOTES_URLS = {
            "https://raw.githubusercontent.com/yin-hush/ShowerLite/main/notes.md",
            "https://gh-proxy.com/https://raw.githubusercontent.com/yin-hush/ShowerLite/main/notes.md",
            "https://gcore.jsdelivr.net/gh/yin-hush/ShowerLite@main/notes.md"
    };
    // 内置兜底说明由构建时从仓库根目录 notes.md 生成（见 app/build.gradle 的 genBuildNotes），
    // 这样 APK 里内置的文本就是发版时的最新说明
    private static final String NOTES_FALLBACK = BuildNotes.FALLBACK;

    /** 使用说明：先显示本地已保存的说明，同时后台拉取；失败会明确提示而不是静默显示旧版。 */
    private void showUsageNotes() {
        LinearLayout box = column();
        box.setPadding(dp(16), dp(8), dp(16), dp(4));

        final TextView body = new TextView(this);
        body.setTextSize(13);
        body.setTextColor(INK);
        body.setLineSpacing(dp(4), 1f);
        body.setPadding(dp(2), dp(4), dp(2), dp(4));
        ScrollView sc = new ScrollView(this);
        sc.addView(body);
        sc.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(380)));
        box.addView(sc);

        final TextView status = text("", 11, GRAY);
        status.setPadding(dp(2), dp(10), dp(2), 0);
        box.addView(status);

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("使用说明").setView(box)
                .setNegativeButton("关闭", null)
                .setNeutralButton("复制全部", null)
                .setPositiveButton("刷新", null)
                .create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("notes", body.getText().toString()));
            Toast.makeText(this, "说明已复制", Toast.LENGTH_SHORT).show();
        });
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> loadNotesInto(body, status));
        loadNotesInto(body, status);
    }

    /** 先把已保存内容铺上，再异步拉最新；结果写进 status 让人看得见成功/失败。 */
    private void loadNotesInto(final TextView body, final TextView status) {
        String cached = store.notesCache();
        body.setText(cached.isEmpty() ? NOTES_FALLBACK : cached);
        status.setText("正在获取最新说明…");
        worker.execute(() -> {
            final String[] best = fetchNotesBest();
            handler.post(() -> {
                if (isFinishing()) return;
                String cachedDate = store.notesDate();
                if (best != null && (cachedDate.isEmpty() || best[1].compareTo(cachedDate) >= 0)) {
                    store.notesCache(best[0]);
                    store.notesDate(best[1]);
                    store.notesTs(System.currentTimeMillis());
                    body.setText(best[0]);
                    status.setText("已获取最新说明" + (best[1].isEmpty() ? "" : "（更新于 " + best[1] + "）"));
                } else if (!cached.isEmpty()) {
                    status.setText("网络未获取到更新，以下为已保存的说明"
                            + (cachedDate.isEmpty() ? "" : "（更新于 " + cachedDate + "）"));
                } else {
                    status.setText("更新失败（网络不通），以下为内置说明");
                }
            });
        });
    }

    /** 启动时静默预取一次，避免"改了说明但要先打开弹窗才有新缓存"。 */
    private void prefetchNotes() {
        if (notesPrefetched) return;
        notesPrefetched = true;
        worker.execute(() -> {
            String[] best = fetchNotesBest();
            if (best == null) return;
            String cachedDate = store.notesDate();
            if (cachedDate.isEmpty() || best[1].compareTo(cachedDate) >= 0) {
                store.notesCache(best[0]);
                store.notesDate(best[1]);
                store.notesTs(System.currentTimeMillis());
            }
        });
    }
    private boolean notesPrefetched = false;

    /**
     * 依次尝试多个源，按正文里的「更新于 YYYY-MM-DD」取最新那份。
     * 镜像（jsDelivr 等）可能返回较旧的缓存，只看"请求成功"会误报"已是最新"。
     * @return {正文, 日期}，全失败返回 null
     */
    private String[] fetchNotesBest() {
        String[] best = null;
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
                .format(new java.util.Date());
        for (String url : NOTES_URLS) {
            String txt = fetchText(url);
            if (txt == null || txt.length() < 10) continue;
            String d = notesDate(txt);
            if (best == null || d.compareTo(best[1]) > 0) best = new String[]{txt, d};
            if (d.equals(today)) break;   // 已是今天的版本，不必再试其它源
        }
        return best;
    }

    private static String notesDate(String txt) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("更新于\\s*(\\d{4}-\\d{2}-\\d{2})")
                .matcher(txt == null ? "" : txt);
        return m.find() ? m.group(1) : "";
    }

    private String fetchText(String url) {
        java.net.HttpURLConnection c = null;
        try {
            // 加时间戳绕过 raw.githubusercontent 约 5 分钟的边缘缓存
            String u = url.indexOf('?') < 0 ? url + "?t=" + System.currentTimeMillis() : url;
            c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
            c.setConnectTimeout(3500);
            c.setReadTimeout(3500);
            c.setRequestProperty("User-Agent", "ShowerLite-Android");
            if (c.getResponseCode() != 200) return null;
            try (java.io.InputStream in = c.getInputStream();
                 java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                return out.toString("UTF-8").trim();
            }
        } catch (Exception e) {
            AppLog.add(this, "说明", "读取失败: " + hostOf(url));
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String hostOf(String url) {
        try {
            return new java.net.URL(url).getHost();
        } catch (Exception e) {
            return url;
        }
    }

    private View settingsItem(String title, String subtitle, View.OnClickListener click) {
        LinearLayout card = row();
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(shape(CARD, 14));
        LinearLayout col = column();
        TextView t = text(title, 16, INK);
        t.setTypeface(null, Typeface.BOLD);
        col.addView(t);
        gap(col, 4);
        col.addView(text(subtitle, 12, GRAY));
        card.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView arrow = text("›", 22, GRAY);
        card.addView(arrow);
        card.setOnClickListener(click);
        return card;
    }

    // 慧生活的页面视图保存在此字段中（showLogin/showHome 会设置）
    private View huiPageView;

    private View findHuiPage() { return huiPageView; }

    private EditText field(String hint, int type) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setTextColor(INK);
        e.setHintTextColor(GRAY);
        e.setHint(hint);
        e.setInputType(type);
        e.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable d = shape(CARD, 10);
        d.setStroke(dp(1), palette.outline);
        e.setBackground(d);
        e.setMinHeight(dp(52));
        return e;
    }

    private void label(LinearLayout l, String s) {
        TextView v = text(s, 13, GRAY);
        v.setPadding(dp(2), 0, 0, dp(6));
        l.addView(v);
    }

    // ---------- 登录页 ----------

    private void showLogin() {
        generation++;
        loginPage = true;
        captchaGeneration++;
        mount();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll);
        LinearLayout body = column();
        body.setPadding(dp(24), dp(28), dp(24), dp(24));
        scroll.addView(body);

        TextView brand = text("校园生活", 15, BLUE);
        brand.setTypeface(null, Typeface.BOLD);
        body.addView(brand);
        gap(body, 26);
        TextView title = text("无广告 · 只保留淋浴", 27, INK);
        title.setTypeface(null, Typeface.BOLD);
        body.addView(title);
        gap(body, 10);
        body.addView(text("使用慧生活798手机号登录，凭证仅保存在本机。", 14, GRAY));
        gap(body, 28);

        label(body, "手机号");
        phoneInput = field("请输入11位手机号", InputType.TYPE_CLASS_PHONE);
        phoneInput.setText(phone);
        body.addView(phoneInput);
        gap(body, 16);

        label(body, "图形验证码");
        LinearLayout captchaRow = row();
        captchaInput = field("输入图中字符", InputType.TYPE_CLASS_TEXT);
        captchaRow.addView(captchaInput, new LinearLayout.LayoutParams(0, dp(52), 1));
        captchaImage = new ImageView(this);
        captchaImage.setBackground(shape(palette.surface, 10));
        captchaImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        captchaImage.setContentDescription("图形验证码，点击更换");
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(110), dp(52));
        cp.leftMargin = dp(10);
        captchaRow.addView(captchaImage, cp);
        captchaImage.setOnClickListener(v -> { if (!busy) loadCaptcha(); });
        body.addView(captchaRow);
        TextView retry = text("点击图片更换验证码", 11, GRAY);
        retry.setPadding(0, dp(6), 0, 0);
        retry.setOnClickListener(v -> { if (!busy) loadCaptcha(); });
        body.addView(retry);
        gap(body, 16);

        label(body, "短信验证码");
        LinearLayout smsRow = row();
        smsInput = field("请输入短信验证码", InputType.TYPE_CLASS_NUMBER);
        smsRow.addView(smsInput, new LinearLayout.LayoutParams(0, dp(52), 1));
        smsButton = button("获取验证码", false, v -> sendSms());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, dp(46));
        sp.leftMargin = dp(10);
        smsRow.addView(smsButton, sp);
        body.addView(smsRow);
        gap(body, 22);

        loginButton = button("登录", true, v -> doLogin());
        body.addView(loginButton, new LinearLayout.LayoutParams(-1, dp(50)));
        gap(body, 12);
        notice = text(message, 13, GRAY);
        body.addView(notice);
        gap(body, 18);
        body.addView(text("删除设备只移除本应用快捷入口，不影响账号收藏。", 11, GRAY));
        gap(body, 10);
        body.addView(button("用凭证（Token）登录", false, v -> showTokenLogin()),
                new LinearLayout.LayoutParams(-1, dp(46)));

        updateCooldown();
        loadCaptcha();
    }

    private void loadCaptcha() {
        final int ticket = ++captchaGeneration;
        final int epoch = generation;
        final String key = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        captchaKey = key;
        captchaReady = false;
        updateCooldown();
        worker.execute(() -> {
            try {
                final android.graphics.Bitmap bmp = api.captcha(key);
                handler.post(() -> {
                    if (epoch != generation || ticket != captchaGeneration || !loginPage) return;
                    captchaImage.setImageBitmap(bmp);
                    captchaReady = true;
                    updateCooldown();
                });
            } catch (Exception e) {
                handler.post(() -> {
                    if (epoch == generation && ticket == captchaGeneration && loginPage) {
                        setMessage("图形验证码加载失败，点击图片重试", false);
                    }
                });
            }
        });
    }

    private void updateCooldown() {
        if (!loginPage || smsButton == null) return;
        long left = Math.max(0, (store.cooldown() - System.currentTimeMillis() + 999) / 1000);
        setText(smsButton, left > 0 ? left + "秒后重发" : "获取验证码");
        smsButton.setEnabled(!busy && left == 0 && captchaReady);
        if (loginButton != null) loginButton.setEnabled(!busy);
    }

    private void setMessage(String s, boolean toast) {
        message = s == null ? "" : s;
        if (notice != null) {
            setText(notice, message);
            notice.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (toast) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private <T> void job(Callable<T> task, Consumer<T> done, Consumer<Exception> failed) {
        job(task, done, failed, false);
    }

    /**
     * @param force true 表示忽略 busy（用户主动操作优先，不能被静默丢弃）。
     *              busy 必须先复位再判断 epoch：否则切换页面/重建视图时 busy 永久为 true，
     *              之后所有点击都静默失效（表现为「界面卡死」）。
     */
    private <T> void job(Callable<T> task, Consumer<T> done, Consumer<Exception> failed, boolean force) {
        if (busy && !force) return;
        busy = true;
        updateCooldown();
        updateRefreshButton();
        final int epoch = generation;
        worker.execute(() -> {
            try {
                T result = task.call();
                handler.post(() -> {
                    busy = false;
                    updateCooldown();
                    updateRefreshButton();
                    if (epoch != generation || isFinishing()) return;
                    try { done.accept(result); } catch (Exception e) { AppLog.add(this, "ERR", "回调异常：" + safeError(e)); }
                });
            } catch (Exception error) {
                AppLog.add(this, "ERR", safeError(error));
                handler.post(() -> {
                    busy = false;
                    updateCooldown();
                    updateRefreshButton();
                    if (epoch != generation || isFinishing()) return;
                    try {
                        if (!handleExpired(error)) failed.accept(error);
                    } catch (Exception ignored) {}
                });
            }
        });
    }

    private boolean handleExpired(Exception error) {
        if (!(error instanceof IlifeApi.ApiException)) return false;
        if (!((IlifeApi.ApiException) error).result.expired()) return false;
        store.expire();
        setMessage(error.getMessage(), true);
        showLogin();
        return true;
    }

    private String safeError(Exception e) {
        if (e instanceof IlifeApi.ApiException) return e.getMessage();
        if (e instanceof java.net.SocketTimeoutException) return "连接超时，请重试";
        if (e instanceof java.net.UnknownHostException) return "网络不可用，请检查连接";
        return e.getMessage() == null ? "操作失败，请稍后重试" : e.getMessage();
    }

    private void sendSms() {
        if (busy || !captchaReady || store.cooldown() > System.currentTimeMillis()) return;
        final String p = phoneInput.getText().toString().trim();
        final String c = captchaInput.getText().toString().trim();
        final String key = captchaKey;
        if (!p.matches("1[0-9]{10}")) { phoneInput.setError("请输入正确的手机号"); return; }
        if (c.isEmpty()) { captchaInput.setError("请填写图形验证码"); return; }
        job(() -> {
            IlifeApi.Result r = api.sms(p, c, key);
            r.require();
            return r;
        }, r -> {
            store.cooldown(System.currentTimeMillis() + 60000);
            setMessage("短信已发送，请查看验证码", false);
            updateCooldown();
        }, e -> {
            setMessage(safeError(e), false);
            loadCaptcha();
        });
    }

    /** 凭证登录：粘贴 Token（CK）直接登录，免短信验证码。 */
    private void showTokenLogin() {
        LinearLayout boxForInput = column();
        boxForInput.setPadding(dp(22), dp(10), dp(22), 0);
        EditText tokenIn = field("粘贴 Token", InputType.TYPE_CLASS_TEXT);
        boxForInput.addView(tokenIn);
        gap(boxForInput, 10);
        EditText phoneIn = field("手机号（可选，用于本机设备分组）", InputType.TYPE_CLASS_PHONE);
        boxForInput.addView(phoneIn);
        new AlertDialog.Builder(this).setTitle("用凭证登录慧生活")
                .setView(boxForInput)
                .setNegativeButton("取消", null)
                .setPositiveButton("登录", (a, w) -> {
                    final String t = tokenIn.getText().toString().trim();
                    final String p0 = phoneIn.getText().toString().trim();
                    if (t.isEmpty()) { setMessage("请先粘贴 Token", false); return; }
                    if (!p0.isEmpty() && !p0.matches("1[0-9]{10}")) { setMessage("手机号格式不正确", false); return; }
                    setMessage("正在验证凭证…", false);
                    job(() -> {
                        IlifeApi.Result r = api.account(t);
                        r.require();
                        String ph = p0;
                        if (ph.isEmpty()) {
                            JSONObject d = r.data();
                            JSONObject acc = d.optJSONObject("account");
                            ph = d.optString("un", acc == null ? "" : acc.optString("un", ""));
                        }
                        store.login(ph, t);
                        return new String[]{t, ph};
                    }, arr -> {
                        generation++;
                        token = arr[0];
                        phone = arr[1];
                        devices = store.devices(phone);
                        wallet = store.wallet(phone);
                        message = "";
                        showHome();
                        refresh(false);
                    }, e -> setMessage(safeError(e), false));
                }).show();
    }

    private void doLogin() {
        final String p = phoneInput.getText().toString().trim();
        final String code = smsInput.getText().toString().trim();
        if (!p.matches("1[0-9]{10}")) { phoneInput.setError("请输入正确的手机号"); return; }
        if (!code.matches("[0-9]{4,8}")) { smsInput.setError("请填写短信验证码"); return; }
        job(() -> {
            IlifeApi.Result r = api.login(p, code);
            r.require();
            JSONObject al = r.data().optJSONObject("al");
            String t = al == null ? "" : al.optString("token", "");
            if (t.isEmpty()) throw new Exception("登录返回异常，请重试");
            store.login(p, t);
            return t;
        }, t -> {
            generation++;
            token = t;
            phone = p;
            devices = store.devices(p);
            wallet = store.wallet(p);
            message = "";
            showHome();
            refresh(false);
        }, e -> setMessage(safeError(e), false));
    }

    // ---------- 主页 ----------

    private void showHome() {
        generation++;
        loginPage = false;
        mount();
        LinearLayout page = column();
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));

        android.widget.HorizontalScrollView barScroll = new android.widget.HorizontalScrollView(this);
        barScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout bar = row();
        bar.setPadding(dp(14), dp(8), dp(14), dp(8));
        bar.setMinimumHeight(dp(54));
        refreshButton = button("刷新", false, v -> refresh(false));
        bar.addView(refreshButton);
        Button add = button("添加", false, this::showAddMenu);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, dp(46));
        ap.leftMargin = dp(8);
        bar.addView(add, ap);
        Button more = button("更多", false, this::showMoreMenu);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-2, dp(46));
        mp.leftMargin = dp(8);
        bar.addView(more, mp);
        barScroll.addView(bar);
        page.addView(barScroll, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout accountRow = row();
        accountRow.setPadding(dp(20), 0, dp(14), 0);
        accountLabel = text("", 13, GRAY);
        accountRow.addView(accountLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        balanceLabel = text("", 13, GRAY);
        balanceLabel.setPadding(dp(8), 0, dp(8), 0);
        accountRow.addView(balanceLabel);
        privacyEye = new ImageView(this);
        privacyEye.setImageResource(R.drawable.ic_eye);
        int eyeTint = GRAY;
        privacyEye.setColorFilter(eyeTint);
        privacyEye.setPadding(dp(4), dp(4), dp(4), dp(4));
        privacyEye.setClickable(true);
        privacyEye.setFocusable(true);
        privacyEye.setOnClickListener(v -> togglePrivacy());
        accountRow.addView(privacyEye, new LinearLayout.LayoutParams(dp(28), dp(28)));
        page.addView(accountRow);
        updatePrivacyEye();
        notice = text("", 13, GRAY);
        notice.setPadding(dp(20), dp(6), dp(20), 0);
        page.addView(notice);
        gap(page, 10);

        android.widget.HorizontalScrollView tabScroll = new android.widget.HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = row();
        tabs.setPadding(dp(16), 0, dp(16), 0);
        tabViews.clear();
        for (int i = 0; i < TAB_LABELS.length; i++) tabViews.add(tab(tabs, TAB_LABELS[i], i == activeTab, i));
        tabScroll.addView(tabs);
        page.addView(tabScroll);
        gap(page, 8);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout body = column();
        body.setPadding(dp(16), dp(8), dp(16), dp(24));
        scroll.addView(body);

        emptyView = emptyCard();
        body.addView(emptyView);
        deviceList = column();
        body.addView(deviceList);

        renderDevices();
        updateRefreshButton();
    }

    private void showMoreMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add("支付方式");
        popup.getMenu().add("复制 Token（CK）");
        popup.getMenu().add("退出登录");
        popup.setOnMenuItemClickListener(item -> {
            String title = item.getTitle().toString();
            if (title.equals("支付方式")) showHuiPayDialog();
            else if (title.equals("复制 Token（CK）")) copyHuiToken();
            else logout();
            return true;
        });
        popup.show();
    }

    /** 复制慧生活登录凭证，供网页版「用 Token 登录」等场景使用。 */
    private void copyHuiToken() {
        try {
            String t = store.token();
            if (t == null || t.isEmpty()) {
                Toast.makeText(this, "尚未登录慧生活", Toast.LENGTH_SHORT).show();
                return;
            }
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("token", t));
            Toast.makeText(this, "Token 已复制，可粘贴到网页版「用 Token 登录」", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "复制失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void showHuiPayDialog() {
        final String[] labels = {"支付宝免密（推荐）", "校园钱包"};
        final int checked = store.huiPayMode() == 0 ? 0 : 1;
        new AlertDialog.Builder(this).setTitle("慧生活默认支付方式")
                .setSingleChoiceItems(labels, checked, (a, which) -> {
                    store.huiPayMode(which);
                    Toast.makeText(this, "已设为" + labels[which], Toast.LENGTH_SHORT).show();
                    a.dismiss();
                })
                .setNegativeButton("取消", null).show();
    }

    private void showThemeDialog() {
        final int current = AppPalette.mode(this);
        final String[] labels = {"亮色", "暗色", "跟随系统"};
        final int[] modes = {AppPalette.MODE_LIGHT, AppPalette.MODE_DARK, AppPalette.MODE_SYSTEM};
        int checked = 0;
        for (int i = 0; i < modes.length; i++) if (modes[i] == current) checked = i;
        new AlertDialog.Builder(this)
                .setTitle("外观主题")
                .setSingleChoiceItems(labels, checked, (a, which) -> {
                    if (modes[which] != AppPalette.mode(this)) {
                        AppPalette.setMode(this, modes[which]);
                        a.dismiss();
                        applyThemeAndRebuild();
                    } else {
                        a.dismiss();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 切换主题后重建当前页面，使配色立即生效。 */
    private void applyThemeAndRebuild() {
        generation++;
        palette = AppPalette.from(this);
        setTheme(palette.dark ? R.style.AppThemeDark : R.style.AppTheme);
        BLUE = palette.primary;
        GRAY = palette.textSecondary;
        INK = palette.text;
        CARD = palette.surface;
        BG = palette.background;
        // 保留当前登录页/主页状态，重建视图树
        boolean wasLogin = loginPage;
        message = "";
        if (wasLogin) showLogin();
        else showHome();
        if (pgPage != null) pgPage.applyTheme();
        if (settingsMode) settingsView = buildSettingsView();
        updateModuleButtons();
        syncModuleView();
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.0.0";
        }
    }

    private void showAbout() {
        new AlertDialog.Builder(this)
                .setTitle("校园生活 " + versionName())
                .setMessage("校园生活：慧生活798 + 胖乖生活 双模块精简无广告客户端。\n\n"
                        + "慧生活：淋浴/洗烘/吹风/饮水/常用设备；胖乖生活：饮水等设备与历史记录。支持扫码添加。\n\n"
                        + "非官方项目，凭证加密保存在本机。删除设备只影响本应用快捷入口。\n\n"
                        + "钱包充值等操作请在官方app完成，本APP只作为个人学习工具使用。如有侵权，请联系删除。\n\n"
                        + "本项目仅限个人学习使用，请勿大量分享、传播或用于贩卖等商业用途。\n\n"
                        + "协议参考 life-798 / WaterLite / ilife798 / qiekj 等开源项目。")
                .setPositiveButton("知道了", null)
                .show();
    }

    private void logout() {
        new AlertDialog.Builder(this).setTitle("退出登录？")
                .setMessage("已添加的设备会保留在本机。")
                .setNegativeButton("取消", null)
                .setPositiveButton("退出", (a, w) -> {
                    generation++;
                    // 只删除本机加密缓存，不调用任何服务端退出接口：
                    // 这样帮他人取到的 Token 不会因本机退出而被吊销。
                    store.logout();
                    token = "";
                    message = "";
                    showLogin();
                }).show();
    }

    private void checkUpdate() {
        if (busy) return;
        setMessage("正在检查更新…", false);
        job(() -> UpdateManager.check(), info -> {
            if (!info.ok()) {
                String detail = info.error;
                String hint = "无法连接 GitHub，请检查网络；国内网络可能需要开启代理（VPN）后重试。";
                if (detail != null && (detail.contains("APK") || detail.contains("Release"))) {
                    hint = "GitHub 可连接，但 Release 附件读取异常，请稍后重试。";
                }
                new AlertDialog.Builder(this).setTitle("检查更新失败")
                        .setMessage(detail + "\n\n" + hint)
                        .setPositiveButton("知道了", null).show();
                setMessage("", false);
                return;
            }
            String current = versionName();
            if (!UpdateManager.newer(info.tag, current)) {
                new AlertDialog.Builder(this).setTitle("已是最新版本")
                        .setMessage("当前版本 " + current + "，已是最新。")
                        .setPositiveButton("知道了", null).show();
                setMessage("", false);
                return;
            }
            new AlertDialog.Builder(this).setTitle("发现新版本")
                    .setMessage("当前版本：" + current + "\n最新版本：" + info.tag
                            + "\n\n下载后会自动提示安装，签名不变可直接覆盖。")
                    .setNegativeButton("浏览器下载", (a, w) -> {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(info.page)));
                        } catch (Exception ignored) {}
                    })
                    .setPositiveButton("直接下载安装", (a, w) -> {
                        try {
                            String name = "ShowerLite-" + info.tag + ".apk";
                            UpdateManager.download(this, info.url, name);
                            Toast.makeText(this, "已开始下载，完成后将提示安装", Toast.LENGTH_LONG).show();
                        } catch (Exception e) {
                            Toast.makeText(this, "启动下载失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    })
                    .show();
            setMessage("", false);
        }, e -> {
            setMessage("", false);
            new AlertDialog.Builder(this).setTitle("检查更新失败")
                    .setMessage(safeError(e) + "\n\n无法连接 GitHub，请检查网络；国内网络可能需要开启代理（VPN）后重试。")
                    .setPositiveButton("知道了", null).show();
        });
    }

    private View tab(LinearLayout parent, String label, boolean active, final int index) {
        TextView v = text(label, 14, active ? palette.onPrimary : BLUE);
        v.setGravity(Gravity.CENTER);
        v.setTypeface(null, Typeface.BOLD);
        v.setPadding(dp(14), dp(9), dp(14), dp(9));
        v.setBackground(shape(active ? BLUE : palette.primaryContainer, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(40));
        if (parent.getChildCount() > 0) lp.leftMargin = dp(8);
        parent.addView(v, lp);
        v.setOnClickListener(x -> selectTab(index));
        return v;
    }

    private void selectTab(int index) {
        activeTab = index;
        for (int i = 0; i < tabViews.size(); i++) {
            boolean on = i == index;
            tabViews.get(i).setBackground(shape(on ? BLUE : palette.primaryContainer, 18));
            ((TextView) tabViews.get(i)).setTextColor(on ? palette.onPrimary : BLUE);
        }
        renderDevices();
    }

    private View emptyCard() {
        LinearLayout box = column();
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(20), dp(40), dp(20), dp(40));
        box.setBackground(shape(CARD, 18));
        TextView t = text("还没有设备", 18, INK);
        t.setTypeface(null, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        gap(box, 8);
        TextView s = text("点击「添加」可扫码或输入编号\n也可先到慧生活798收藏设备后刷新", 13, GRAY);
        s.setGravity(Gravity.CENTER);
        box.addView(s);
        return box;
    }

    private void renderDevices() {
        if (loginPage || deviceList == null) return;
        boolean hide = store.privacy();
        setText(accountLabel, hide ? "手机号 ****" : maskPhone(phone));
        setText(balanceLabel, wallet.isEmpty() ? "" : (hide ? "钱包：****" : "钱包：" + wallet));
        setText(notice, message);
        notice.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
        List<Device> shown = new ArrayList<>();
        int filter = TAB_DTYPES[activeTab];
        for (Device d : devices) if (filter == 0 || d.dtype == filter) shown.add(d);
        Collections.sort(shown, (a, b) -> {
            if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
            return a.name.compareTo(b.name);
        });
        emptyView.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        deviceList.removeAllViews();
        for (Device d : shown) deviceList.addView(deviceCard(d));
        updateRefreshButton();
    }

    private View deviceCard(Device d) {
        LinearLayout card = column();
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(shape(CARD, 16));

        LinearLayout head = row();
        TextView name = text(d.name, 16, INK);
        name.setTypeface(null, Typeface.BOLD);
        name.setMaxLines(2);
        head.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        if (d.status >= 0) {
            boolean run = d.running;
            int col = run ? 0xFFB4703F : 0xFF4F7A5B;
            TextView badge = text("● " + (run ? "使用中" : "空闲"), 12, col);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.rightMargin = dp(8);
            head.addView(badge, bp);
        }
        TextView pin = text(d.pinned ? "已置顶" : "置顶", 12, BLUE);
        pin.setOnClickListener(v -> {
            d.pinned = !d.pinned;
            save();
            renderDevices();
        });
        head.addView(pin);
        card.addView(head);
        gap(card, 6);

        TextView sub = text(d.typeName() + "  ·  编号 " + d.id, 12, GRAY);
        sub.setMaxLines(1);
        card.addView(sub);
        gap(card, 12);

        LinearLayout actions = row();
        String verb = d.typeName();
        Button control = button(d.running ? "停止" + verb : "开始" + verb, true, v -> control(d, !d.running));
        control.setEnabled(!busy);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(44), 1);
        actions.addView(control, cp);
        Button more = button("更多", false, v -> deviceMenu(d));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(76), dp(44));
        mp.leftMargin = dp(8);
        actions.addView(more, mp);
        card.addView(actions);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        card.setLayoutParams(lp);
        return card;
    }

    private String state(Device d) {
        if (d.status < 0) return "状态检测中";
        return d.running ? "使用中" : "在线空闲";
    }

    private void deviceMenu(Device d) {
        new AlertDialog.Builder(this)
                .setTitle(d.name)
                .setItems(new String[]{"修改名称", d.pinned ? "取消置顶" : "置顶",
                                "设置设备类型", "删除设备", "复制编号"},
                        (a, n) -> {
                            if (n == 0) rename(d);
                            else if (n == 1) { d.pinned = !d.pinned; save(); renderDevices(); }
                            else if (n == 2) chooseType(d);
                            else if (n == 3) remove(d);
                            else {
                                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                                cm.setPrimaryClip(ClipData.newPlainText("设备编号", d.id));
                                Toast.makeText(this, "编号已复制", Toast.LENGTH_SHORT).show();
                            }
                        })
                .show();
    }

    private void chooseType(Device d) {
        final int[] dtypes = {6, 10, 20, 8, 5, 0};
        String[] labels = {"淋浴", "洗烘", "吹风", "直饮水", "水表", "其它"};
        new AlertDialog.Builder(this).setTitle("设置「" + d.name + "」的类型")
                .setItems(labels, (a, n) -> {
                    d.dtype = dtypes[n];
                    save();
                    renderDevices();
                    Toast.makeText(this, "已设为" + labels[n], Toast.LENGTH_SHORT).show();
                }).show();
    }

    private void rename(Device d) {
        EditText input = field("设备名称", InputType.TYPE_CLASS_TEXT);
        input.setText(d.name);
        new AlertDialog.Builder(this).setTitle("修改名称").setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (a, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) {
                        d.name = name;
                        save();
                        renderDevices();
                    }
                }).show();
    }

    private void remove(Device d) {
        if (d.running) {
            Toast.makeText(this, "请先停止使用", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("删除「" + d.name + "」？")
                .setMessage("仅移除本应用快捷入口，不影响慧生活798账号收藏。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (a, w) -> {
                    Set<String> hidden = store.hidden(phone);
                    hidden.add(d.id);
                    store.hidden(phone, hidden);
                    devices.remove(d);
                    save();
                    renderDevices();
                }).show();
    }

    /** 「添加」入口：手动输入 / 扫一扫。 */
    private void showAddMenu(View anchor) {
        if (busy) return;
        android.widget.PopupMenu popup = new android.widget.PopupMenu(this, anchor);
        popup.getMenu().add("手动输入编号");
        popup.getMenu().add("扫一扫添加");
        popup.setOnMenuItemClickListener(item -> {
            String t = item.getTitle().toString();
            if (t.equals("扫一扫添加")) {
                try {
                    startActivityForResult(new Intent(this, ScanActivity.class), 30);
                } catch (Exception e) {
                    Toast.makeText(this, "无法打开扫码：" + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            } else {
                addDialog("");
            }
            return true;
        });
        popup.show();
    }

    private void addDialog(String raw) {
        String parsed = DeviceIdParser.parse(raw);
        LinearLayout box = column();
        box.setPadding(dp(20), dp(10), dp(20), 0);
        EditText id = field("设备编号", InputType.TYPE_CLASS_TEXT);
        id.setText(parsed.isEmpty() ? raw : parsed);
        box.addView(id);
        gap(box, 12);
        EditText name = field("设备名称（可选）", InputType.TYPE_CLASS_TEXT);
        box.addView(name);
        addDialog = new AlertDialog.Builder(this).setTitle("添加设备")
                .setView(box).setNegativeButton("取消", null).setPositiveButton("添加", null).create();
        addDialog.setOnDismissListener(x -> addDialog = null);
        addDialog.setOnShowListener(x -> addDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String did = DeviceIdParser.parse(id.getText().toString());
            if (did.isEmpty()) { id.setError("未识别到设备编号"); return; }
            for (Device d : devices) if (d.id.equals(did)) {
                Toast.makeText(this, "设备已添加", Toast.LENGTH_SHORT).show();
                addDialog.dismiss();
                return;
            }
            final String t = token;
            final String label = name.getText().toString().trim();
            addDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            job(() -> {
                IlifeApi.Result status = api.status(t, did);
                int value = IlifeApi.statusValue(status);
                JSONObject dev = status.data().optJSONObject("device");
                int dtype = dev == null ? 0 : dev.optInt("dtype", 0);
                if (dtype == 0 && dev != null && dev.optJSONObject("bm") != null) {
                    dtype = dev.getJSONObject("bm").optInt("dtype", 0);
                }
                Device d = new Device(did, label.isEmpty() ? api.deviceName(status) : label);
                d.dtype = dtype;
                d.acceptStatus(value);
                return d;
            }, d -> {
                Set<String> hidden = store.hidden(phone);
                hidden.remove(d.id);
                store.hidden(phone, hidden);
                devices.add(d);
                save();
                message = "设备已添加";
                if (addDialog != null) addDialog.dismiss();
                renderDevices();
            }, e -> {
                if (addDialog != null) addDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                setMessage(safeError(e), true);
            });
        }));
        addDialog.show();
    }

    private String maskPhone(String p) {
        return p.length() == 11 ? p.substring(0, 3) + " ···· " + p.substring(7) : p;
    }

    private void updatePrivacyEye() {
        if (privacyEye == null) return;
        boolean hide = store.privacy();
        privacyEye.setImageResource(hide ? R.drawable.ic_eye_off : R.drawable.ic_eye);
        privacyEye.setColorFilter(GRAY);
        privacyEye.setContentDescription(hide ? "显示手机号和余额" : "隐藏手机号和余额");
    }

    private void togglePrivacy() {
        store.privacy(!store.privacy());
        updatePrivacyEye();
        renderDevices();
        if (pgPage != null) pgPage.applyPrivacy();
    }

    private void save() { store.devices(phone, devices); }

    private void updateRefreshButton() {
        if (refreshButton == null) return;
        refreshButton.setEnabled(!busy && !syncing);
        refreshButton.setAlpha(busy || syncing ? .4f : 1f);
    }

    // ---------- 数据同步与控制 ----------

    private static final class Snapshot {
        List<Device> devices;
        String wallet = "";
        boolean walletLoaded;
        String warning = "";
    }

    private void refresh(boolean silent) {
        if (busy || syncing || loginPage) return;
        final String t = token;
        final int epoch = generation;
        final List<Device> cached = new ArrayList<>();
        for (Device d : devices) cached.add(d);
        final Set<String> hidden = store.hidden(phone);
        syncing = true;
        lastPoll = SystemClock.elapsedRealtime();
        updateRefreshButton();
        if (!silent) setMessage("正在刷新…", false);

        worker.execute(() -> {
            Snapshot s = new Snapshot();
            s.devices = cached;
            try {
                IlifeApi.Result account = api.account(t);
                account.require();
                try {
                    IlifeApi.Result list = api.devices(t);
                    list.require();
                    JSONArray favos = list.data().optJSONArray("favos");
                    if (favos == null) throw new Exception("设备列表响应异常");
                    for (int i = 0; i < favos.length(); i++) {
                        JSONObject o = favos.getJSONObject(i);
                        String id = o.optString("id", "");
                        if (!DeviceIdParser.valid(id) || hidden.contains(id)) continue;
                        boolean exists = false;
                        for (Device d : cached) if (d.id.equals(id)) exists = true;
                        if (!exists) {
                            Device d = new Device(id, o.optString("name", ""));
                            JSONObject bm = o.optJSONObject("bm");
                            d.dtype = bm == null ? o.optInt("dtype", 0) : bm.optInt("dtype", o.optInt("dtype", 0));
                            cached.add(d);
                        }
                    }
                } catch (IlifeApi.ApiException e) {
                    if (e.result.expired()) throw e;
                    s.warning = "部分设备未更新，请稍后刷新";
                } catch (Exception ignored) {
                    s.warning = "部分设备未更新，请稍后刷新";
                }
                for (Device d : cached) {
                    try {
                        d.acceptStatus(IlifeApi.statusValue(api.status(t, d.id)));
                    } catch (IlifeApi.ApiException e) {
                        if (e.result.expired()) throw e;
                        d.status = -1;
                    } catch (Exception ignored) {
                        d.status = -1;
                    }
                }
                try {
                    IlifeApi.Result r = api.wallet(t);
                    r.require();
                    JSONObject data = r.data();
                    List<JSONObject> wallets = new ArrayList<>();
                    if (data.optJSONObject("aw") != null) wallets.add(data.getJSONObject("aw"));
                    JSONArray eps = data.optJSONArray("eps");
                    if (eps != null) for (int i = 0; i < eps.length(); i++) wallets.add(eps.getJSONObject(i));
                    StringBuilder out = new StringBuilder();
                    Set<String> seen = new HashSet<>();
                    for (JSONObject w : wallets) {
                        JSONObject ep = w.optJSONObject("ep");
                        if (ep == null || !seen.add(ep.optString("id"))) continue;
                        double amount = w.optDouble("total", w.optDouble("olCash", Double.NaN));
                        if (Double.isNaN(amount)) continue;
                        if (out.length() > 0) out.append(" / ");
                        out.append(ep.optString("name", "余额"))
                                .append(" ¥").append(String.format(Locale.CHINA, "%.2f", amount));
                    }
                    s.wallet = out.toString();
                    s.walletLoaded = true;
                } catch (IlifeApi.ApiException e) {
                    if (e.result.expired()) throw e;
                } catch (Exception ignored) {}
                handler.post(() -> finishRefresh(s, epoch));
            } catch (Exception e) {
                handler.post(() -> {
                    syncing = false;
                    if (epoch != generation || isFinishing()) return;
                    if (handleExpired(e)) return;
                    if (!silent) setMessage(safeError(e), true);
                    updateRefreshButton();
                });
            }
        });
    }

    private void finishRefresh(Snapshot s, int epoch) {
        syncing = false;
        if (epoch != generation || isFinishing() || loginPage) return;
        for (Device n : s.devices) {
            for (Device old : devices) {
                if (old.id.equals(n.id)) {
                    n.pinned = old.pinned;
                    if (!old.name.isEmpty()) n.name = old.name;
                    if (n.dtype == 0) n.dtype = old.dtype;
                    break;
                }
            }
        }
        devices = s.devices;
        if (s.walletLoaded) {
            wallet = s.wallet;
            store.wallet(phone, wallet);
        }
        save();
        // 刷新完成：清除「正在刷新…」状态文字；有警告时显示警告
        message = s.warning;
        lastPoll = SystemClock.elapsedRealtime();
        renderDevices();
    }

    private void pollDevices() {
        final String t = token;
        final int epoch = generation;
        final List<String> ids = new ArrayList<>();
        for (Device d : devices) ids.add(d.id);
        worker.execute(() -> {
            final java.util.Map<String, Integer> states = new java.util.HashMap<>();
            Exception expired = null;
            for (String id : ids) {
                try {
                    states.put(id, IlifeApi.statusValue(api.status(t, id)));
                } catch (IlifeApi.ApiException e) {
                    if (e.result.expired()) { expired = e; break; }
                } catch (Exception ignored) {}
            }
            final Exception error = expired;
            handler.post(() -> {
                if (epoch != generation || isFinishing() || loginPage || busy) return;
                if (error != null) { handleExpired(error); return; }
                boolean changed = false;
                for (Device d : devices) {
                    Integer v = states.get(d.id);
                    if (v != null) {
                        boolean was = d.running;
                        d.acceptStatus(v);
                        if (was != d.running) changed = true;
                    }
                }
                if (changed) {
                    save();
                    renderDevices();
                }
            });
        });
    }

    private void control(Device d, boolean start) {
        // 不再因 busy 直接返回：静默丢弃用户点击会表现为「界面卡死」
        if (start && !Device.simple(d.dtype)) {
            // 洗烘/吹风等有模式或通道，先拉选项让用户挑
            final String t = token;
            setMessage("正在读取设备选项…", false);
            job(() -> IlifeApi.parseOptions(api.statusOptions(t, d.id)),
                    options -> {
                        if (options.empty()) {
                            doControl(d, true, "");
                        } else {
                            showOptionDialog(d, options);
                        }
                    },
                    e -> doControl(d, true, ""), true);
            return;
        }
        doControl(d, start, "");
    }

    private void showOptionDialog(final Device d, final IlifeApi.Options options) {
        String[] labels;
        if (!options.parts.isEmpty()) {
            labels = new String[options.parts.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = options.parts.get(i).name;
        } else {
            labels = new String[options.subCount];
            for (int i = 0; i < labels.length; i++) labels[i] = "通道 " + (i + 1);
        }
        new AlertDialog.Builder(this).setTitle("选择" + d.typeName() + "模式")
                .setItems(labels, (a, n) -> doControl(d, true, IlifeApi.buildArgs(options, n)))
                .setNegativeButton("取消", null)
                .show();
    }

    private void doControl(Device d, boolean start, final String args) {
        final String t = token;
        final boolean was = d.running;
        final long previousStart = d.ownStart;
        d.running = start;
        d.ownStart = start ? System.currentTimeMillis() : 0;
        d.status = start ? 0 : 99;
        setMessage(start ? "正在开启" + d.typeName() + "…" : "正在结束…", false);
        renderDevices();
        final int huiMode = store.huiPayMode();
        final int firstPtype = huiMode == 0 ? 21 : 91;   // 默认支付宝(21)，可设为钱包(91)
        final int secondPtype = huiMode == 0 ? 91 : 21;
        job(() -> {
            if (start) {
                api.enableScorePayment(t);
                IlifeApi.Result first = api.start(t, d.id, firstPtype, args);
                if (first.ok()) return first;
                if (first.expired() || first.code == -88 || first.code == -87 || first.code == -52) return first;
                return api.start(t, d.id, secondPtype, args);
            }
            return api.end(t, d.id);
        }, r -> {
            d.checkedAt = System.currentTimeMillis();
            lastPoll = SystemClock.elapsedRealtime();
            AppLog.add(this, "CTRL", (start ? "开启" : "结束") + " " + d.id + " 成功");
            setMessage(start ? "已开启" + d.typeName() : "已结束", false);
            save();
            renderDevices();
        }, e -> {
            if (e instanceof IlifeApi.ApiException) {
                d.running = was;
                d.ownStart = previousStart;
                d.status = was ? 0 : 99;
            } else {
                d.running = start || was;
                d.ownStart = d.running ? System.currentTimeMillis() : 0;
                setMessage("操作结果未确认，正在自动检测；可用机身按钮停止", false);
            }
            save();
            renderDevices();
            setMessage(safeError(e), true);
        }, true);
    }
}
