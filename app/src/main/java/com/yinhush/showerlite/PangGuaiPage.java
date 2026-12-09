package com.yinhush.showerlite;

import org.json.JSONObject;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** 胖乖生活模块：独立登录、最近设备、扫一扫、饮水启动。 */
final class PangGuaiPage {
    private final Activity activity;
    private final Store store;
    private final PangGuaiApi api = new PangGuaiApi();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService orderWorker = Executors.newSingleThreadExecutor();
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());

    private AppPalette palette;
    private int BLUE, GRAY, INK, CARD, BG;
    private String token = "", phone = "", message = "", balance = "";
    private List<PangGuaiApi.Device> devices = new ArrayList<>();
    private boolean loginPage, busy;
    private int generation;
    private String captchaKey = "", smsCode = "";
    private EditText phoneInput, smsInput;

    private static final String[] PG_TABS = {"洗烘", "饮水", "淋浴", "吹风", "常用设备"};
    private static final int[] PG_TAB_DTYPE = {10, 8, 6, 20, -1};   // -1=全部
    private int pgTab = 1;   // 默认饮水
    private final List<View> pgTabViews = new ArrayList<>();

    private FrameLayout root;
    private TextView notice, balanceLabel, phoneLabel;
    private ImageView privacyEye;
    private LinearLayout deviceList;
    private View emptyView;
    private Button smsButton, loginButton;
    private Runnable onRootChanged;   // root 重建后通知外部重新挂载
    private int dp(float n) { return (int) (activity.getResources().getDisplayMetrics().density * n + .5f); }

    PangGuaiPage(Activity activity, Store store, Runnable onRootChanged) {
        this.activity = activity;
        this.store = store;
        this.onRootChanged = onRootChanged;
    }

    private void notifyRootChanged() {
        if (onRootChanged != null) onRootChanged.run();
    }

    private AppPalette palette() { return AppPalette.from(activity); }

    private void refreshPalette() {
        palette = palette();
        BLUE = palette.primary;
        GRAY = palette.textSecondary;
        INK = palette.text;
        CARD = palette.surface;
        BG = palette.background;
    }

    private TextView text(String s, int size, int color) {
        TextView v = new TextView(activity);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(activity);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(activity);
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
        Space s = new Space(activity);
        l.addView(s, new LinearLayout.LayoutParams(1, dp(h)));
    }

    private Button button(String label, boolean primary, View.OnClickListener click) {
        Button b = new Button(activity);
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

    private EditText field(String hint, int type) {
        EditText e = new EditText(activity);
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

    private void setMessage(String s, boolean toast) {
        message = s == null ? "" : s;
        if (notice != null) {
            notice.setText(message);
            notice.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (toast) Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }

    // ===== 生命周期（由 MainActivity 转发） =====

    void onCreate() {
        refreshPalette();
        try {
            token = store.pgToken();
            phone = store.pgPhone();
            balance = store.pgBalance(phone);
            devices = store.pgDevices(phone);
        } catch (Exception e) {
            message = "本机登录信息读取失败，请重新验证手机号";
        }
        if (token.isEmpty() || store.pgReauth()) showLogin();
        else showHome();
    }

    void onResume() {
        generation++;
        if (!loginPage && !devices.isEmpty()) loadDevices(false);
    }

    void onPause() { generation++; }

    void destroy() {
        generation++;
        worker.shutdownNow();
        orderWorker.shutdownNow();
        handler.removeCallbacksAndMessages(null);
    }

    void applyTheme() {
        refreshPalette();
        boolean wasLogin = loginPage;
        message = "";
        if (wasLogin) showLogin();
        else showHome();
    }

    /** 返回要显示的根视图。 */
    View getView() { return root; }

    // ===== 登录页 =====

    private void showLogin() {
        generation++;
        loginPage = true;
        refreshPalette();
        root = new FrameLayout(activity);
        root.setBackgroundColor(BG);
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        root.addView(scroll);
        LinearLayout body = column();
        body.setPadding(dp(24), dp(28), dp(24), dp(24));
        scroll.addView(body);

        TextView brand = text("胖乖生活", 15, BLUE);
        brand.setTypeface(null, Typeface.BOLD);
        body.addView(brand);
        gap(body, 26);
        TextView title = text("饮水 · 无广告", 27, INK);
        title.setTypeface(null, Typeface.BOLD);
        body.addView(title);
        gap(body, 10);
        body.addView(text("使用胖乖生活手机号登录，凭证仅保存在本机。", 14, GRAY));
        gap(body, 28);

        TextView l1 = text("手机号", 13, GRAY);
        l1.setPadding(dp(2), 0, 0, dp(6));
        body.addView(l1);
        phoneInput = field("请输入11位手机号", InputType.TYPE_CLASS_PHONE);
        phoneInput.setText(phone);
        body.addView(phoneInput);
        gap(body, 16);

        TextView l2 = text("短信验证码", 13, GRAY);
        l2.setPadding(dp(2), 0, 0, dp(6));
        body.addView(l2);
        LinearLayout smsRow = row();
        smsInput = field("验证码", InputType.TYPE_CLASS_NUMBER);
        smsRow.addView(smsInput, new LinearLayout.LayoutParams(0, dp(52), 1));
        smsButton = button("获取验证码", false, v -> sendSms());
        smsRow.addView(smsButton, new LinearLayout.LayoutParams(-2, dp(46)));
        body.addView(smsRow);
        gap(body, 8);
        body.addView(text("验证码每日有次数限制，请勿频繁操作", 12, GRAY));
        gap(body, 22);

        loginButton = button("登录", true, v -> doLogin());
        body.addView(loginButton, new LinearLayout.LayoutParams(-1, dp(50)));
        gap(body, 10);
        body.addView(button("用凭证（Token）登录", false, v -> showTokenLogin()),
                new LinearLayout.LayoutParams(-1, dp(46)));
        gap(body, 12);
        notice = text(message, 13, GRAY);
        body.addView(notice);
        notice.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
        updateCooldown();
        notifyRootChanged();
    }

    private void updateCooldown() {
        if (smsButton == null) return;
        long left = Math.max(0, (store.pgCooldown() - System.currentTimeMillis() + 999) / 1000);
        smsButton.setText(left > 0 ? left + "秒后重发" : "获取验证码");
        smsButton.setEnabled(!busy && left == 0);
    }

    private <T> void job(Callable<T> task, Consumer<T> done, Consumer<Exception> failed) {
        job(task, done, failed, false);
    }

    /**
     * @param force true 表示忽略 busy（用户已做出选择，不能被静默丢弃）。
     *              注意：busy 必须在回调里**先复位**，否则页面切换(epoch 变化)或异常时
     *              会永久卡在 busy=true，之后所有操作静默失效（“点出水口没反应”）。
     */
    private <T> void job(Callable<T> task, Consumer<T> done, Consumer<Exception> failed, boolean force) {
        if (busy && !force) return;
        busy = true;
        updateCooldown();
        final int epoch = generation;
        worker.execute(() -> {
            try {
                T r = task.call();
                handler.post(() -> {
                    busy = false;
                    updateCooldown();
                    if (epoch != generation) return;
                    try { done.accept(r); } catch (Exception e) { AppLog.add(activity, "ERR", "回调异常：" + safeError(e)); }
                });
            } catch (Exception e) {
                AppLog.add(activity, "ERR", safeError(e));
                handler.post(() -> {
                    busy = false;
                    updateCooldown();
                    if (epoch != generation) return;
                    try { failed.accept(e); } catch (Exception ignored) {}
                });
            }
        });
    }

    private String safeError(Exception e) {
        return e.getMessage() == null ? "操作失败" : e.getMessage();
    }

    private void sendSms() {
        final String p = phoneInput.getText().toString().trim();
        if (!p.matches("1[0-9]{10}")) { phoneInput.setError("请输入正确的手机号"); return; }
        job(() -> {
            PangGuaiApi.Result r = api.sendCode(p);
            if (!r.ok()) throw new Exception(r.msg.isEmpty() ? "验证码发送失败" : r.msg);
            return r;
        }, r -> {
            store.pgCooldown(System.currentTimeMillis() + 60000);
            setMessage("短信已发送", false);
            updateCooldown();
        }, e -> setMessage(safeError(e), false));
    }

    /** 凭证登录：粘贴胖乖 Token 直接登录，免短信验证码。 */
    private void showTokenLogin() {
        LinearLayout boxForInput = column();
        boxForInput.setPadding(dp(22), dp(10), dp(22), 0);
        EditText tokenIn = field("粘贴 Token", InputType.TYPE_CLASS_TEXT);
        boxForInput.addView(tokenIn);
        gap(boxForInput, 10);
        EditText phoneIn = field("手机号（可选，用于本机设备分组）", InputType.TYPE_CLASS_PHONE);
        boxForInput.addView(phoneIn);
        new AlertDialog.Builder(activity).setTitle("用凭证登录胖乖生活")
                .setView(boxForInput)
                .setNegativeButton("取消", null)
                .setPositiveButton("登录", (a, w) -> {
                    final String t = tokenIn.getText().toString().trim();
                    final String p0 = phoneIn.getText().toString().trim();
                    if (t.isEmpty()) { setMessage("请先粘贴 Token", false); return; }
                    if (!p0.isEmpty() && !p0.matches("1[0-9]{10}")) { setMessage("手机号格式不正确", false); return; }
                    setMessage("正在验证凭证…", false);
                    job(() -> {
                        PangGuaiApi.Result r = PangGuaiApi.balance(t);
                        if (!r.ok()) throw new Exception(r.msg.isEmpty() ? "Token 无效或已失效" : r.msg);
                        store.pgLogin(p0, t);
                        return new String[]{t, p0};
                    }, arr -> {
                        generation++;
                        token = arr[0];
                        phone = arr[1];
                        devices = store.pgDevices(phone);
                        balance = store.pgBalance(phone);
                        message = "";
                        showHome();
                        handler.postDelayed(() -> { if (!loginPage) loadDevices(true); }, 300);
                    }, e -> setMessage(safeError(e), false));
                }).show();
    }

    private void doLogin() {
        final String p = phoneInput.getText().toString().trim();
        final String code = smsInput.getText().toString().trim();
        if (!p.matches("1[0-9]{10}")) { phoneInput.setError("请输入正确的手机号"); return; }
        if (!code.matches("[0-9]{4,8}")) { smsInput.setError("请填写短信验证码"); return; }
        setMessage("正在登录…", false);
        loginButton.setEnabled(false);
        loginButton.setText("登录中…");
        job(() -> {
            String t = PangGuaiApi.token(api.login(p, code));
            store.pgLogin(p, t);
            return t;
        }, t -> {
            generation++;
            token = t;
            phone = p;
            devices = store.pgDevices(p);
            balance = store.pgBalance(p);
            message = "";
            showHome();
            // 用缓存先渲染，稍后再静默拉取，避免登录瞬间界面卡住
            handler.postDelayed(() -> { if (!loginPage) loadDevices(true); }, 300);
        }, e -> {
            if (loginButton != null) {
                loginButton.setEnabled(true);
                loginButton.setText("登录");
            }
            setMessage(safeError(e), false);
        });
    }

    // ===== 主页 =====

    private void showHome() {
        generation++;
        loginPage = false;
        refreshPalette();
        root = new FrameLayout(activity);
        root.setBackgroundColor(BG);
        LinearLayout page = column();
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout bar = row();
        bar.setPadding(dp(14), dp(8), dp(14), dp(8));
        bar.setMinimumHeight(dp(54));

        android.widget.HorizontalScrollView btnScroll = new android.widget.HorizontalScrollView(activity);
        btnScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout btns = row();
        Button refresh = button("刷新", false, v -> loadDevices(false));
        btns.addView(refresh);
        Button scan = button("扫一扫", false, v -> {
            if (busy) return;
            try {
                activity.startActivityForResult(new Intent(activity, ScanActivity.class), 40);
            } catch (Exception e) {
                Toast.makeText(activity, "无法打开扫码", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, dp(46));
        sp.leftMargin = dp(8);
        btns.addView(scan, sp);
        Button more = button("更多", false, this::showMore);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-2, dp(46));
        mp.leftMargin = dp(8);
        btns.addView(more, mp);
        btnScroll.addView(btns);
        bar.addView(btnScroll, new LinearLayout.LayoutParams(0, dp(50), 1f));
        page.addView(bar);

        LinearLayout accountRow = row();
        accountRow.setPadding(dp(20), 0, dp(14), 0);
        phoneLabel = text("手机号 " + maskPhone(phone), 13, GRAY);
        accountRow.addView(phoneLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        balanceLabel = text(balance.isEmpty() ? "" : balance, 13, GRAY);
        balanceLabel.setPadding(dp(8), 0, dp(8), 0);
        accountRow.addView(balanceLabel);
        privacyEye = new ImageView(activity);
        privacyEye.setColorFilter(GRAY);
        privacyEye.setPadding(dp(4), dp(4), dp(4), dp(4));
        privacyEye.setClickable(true);
        privacyEye.setFocusable(true);
        privacyEye.setOnClickListener(v -> togglePrivacy());
        accountRow.addView(privacyEye, new LinearLayout.LayoutParams(dp(28), dp(28)));
        page.addView(accountRow);
        updatePrivacyEye();
        notice = text(message, 13, GRAY);
        notice.setPadding(dp(20), dp(6), dp(20), 0);
        page.addView(notice);
        notice.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
        gap(page, 10);

        android.widget.HorizontalScrollView tabScroll = new android.widget.HorizontalScrollView(activity);
        tabScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = row();
        tabs.setPadding(dp(16), 0, dp(16), 0);
        pgTabViews.clear();
        for (int i = 0; i < PG_TABS.length; i++) {
            pgTabViews.add(pgTab(tabs, PG_TABS[i], i == pgTab, i));
        }
        tabScroll.addView(tabs);
        page.addView(tabScroll);
        gap(page, 8);

        ScrollView scroll = new ScrollView(activity);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout body = column();
        body.setPadding(dp(16), dp(8), dp(16), dp(24));
        scroll.addView(body);
        emptyView = emptyCard();
        body.addView(emptyView);
        deviceList = column();
        body.addView(deviceList);
        renderDevices();
        notifyRootChanged();
    }

    private View pgTab(LinearLayout parent, String label, boolean active, final int index) {
        TextView v = text(label, 14, active ? palette.onPrimary : BLUE);
        v.setSingleLine(true);
        v.setGravity(Gravity.CENTER);
        v.setTypeface(null, Typeface.BOLD);
        v.setPadding(dp(14), dp(9), dp(14), dp(9));
        v.setBackground(shape(active ? BLUE : palette.primaryContainer, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(40));
        if (parent.getChildCount() > 0) lp.leftMargin = dp(8);
        parent.addView(v, lp);
        v.setOnClickListener(x -> {
            pgTab = index;
            for (int i = 0; i < pgTabViews.size(); i++) {
                boolean on = i == pgTab;
                pgTabViews.get(i).setBackground(shape(on ? BLUE : palette.primaryContainer, 18));
                ((TextView) pgTabViews.get(i)).setTextColor(on ? palette.onPrimary : BLUE);
            }
            renderDevices();
        });
        return v;
    }

    private View emptyCard() {
        LinearLayout box = column();
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(20), dp(40), dp(20), dp(40));
        box.setBackground(shape(CARD, 18));
        TextView t = text("还没有最近设备", 18, INK);
        t.setTypeface(null, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        gap(box, 8);
        TextView s = text("点击「扫一扫」添加设备，或点「刷新」读取历史设备\n长按设备卡片可改名称、类型、置顶或删除", 13, GRAY);
        s.setGravity(Gravity.CENTER);
        box.addView(s);
        return box;
    }

    private void renderDevices() {
        if (loginPage || deviceList == null) return;
        boolean hide = store.privacy();
        setText(phoneLabel, "手机号 " + (hide ? "****" : maskPhone(phone)));
        setText(balanceLabel, hide ? (balance.isEmpty() ? "" : "****") : balance);
        setText(notice, message);
        notice.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
        int filter = PG_TAB_DTYPE[pgTab];
        List<PangGuaiApi.Device> shown = new ArrayList<>();
        for (PangGuaiApi.Device d : devices) {
            if (filter < 0 || d.dtype == filter) shown.add(d);
        }
        // 置顶优先
        for (int i = 0; i < shown.size(); i++) {
            for (int j = i + 1; j < shown.size(); j++) {
                if (shown.get(j).pinned && !shown.get(i).pinned) {
                    PangGuaiApi.Device tmp = shown.get(i);
                    shown.set(i, shown.get(j));
                    shown.set(j, tmp);
                }
            }
        }
        emptyView.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        deviceList.removeAllViews();
        for (PangGuaiApi.Device d : shown) deviceList.addView(deviceCard(d));
    }

    private void setText(TextView v, String s) {
        if (!v.getText().toString().equals(s)) v.setText(s);
    }

    private String typeLabel(int dtype) {
        if (dtype == 6) return "淋浴";
        if (dtype == 10) return "洗烘";
        if (dtype == 20) return "吹风";
        return "饮水";
    }

    private int statusColor(String status) {
        if (status.contains("空闲") || status.toLowerCase().contains("idle")
                || status.toLowerCase().contains("free")) return 0xFF2E7D32;   // 绿
        if (status.contains("使用") || status.contains("工作") || status.contains("运行")) {
            return 0xFFE65100;   // 橙
        }
        if (status.contains("离线") || status.contains("故障")) return 0xFF9E9E9E;   // 灰
        return BLUE;
    }

    private String actionLabel(int dtype) {
        if (dtype == 6) return "开始淋浴";
        if (dtype == 10) return "开始洗烘";
        if (dtype == 20) return "开始吹风";
        return "开始接水";
    }

    /** 上次查询设备状态的时刻，用于节流（避免频繁请求被风控）。 */
    private long lastStatusFill = 0;

    /**
     * 补齐设备实时状态。
     *
     * 「最近使用设备」（goods/latestUsed）只返回 goodsName / goodsId，没有状态字段；
     * 真实状态要按 sku 查 goods/water/sync 的 data.workStatus：
     * 2（或新接口的 20）= 正在出水 → 使用中，0/1/10 = 空闲。
     * 每台设备 2 个请求（先取 skuId 再查 sync），顺序执行，设备少可忽略耗时。
     */
    private void fillStatuses(final String t, final List<PangGuaiApi.Device> list) {
        long now = System.currentTimeMillis();
        if (now - lastStatusFill < 20000) return;   // 20 秒内不重复查
        if (list.isEmpty()) return;
        lastStatusFill = now;
        final int epoch = generation;
        final List<PangGuaiApi.Device> targets = new ArrayList<>(list);
        worker.execute(() -> {
            boolean changed = false;
            for (PangGuaiApi.Device d : targets) {
                try {
                    List<PangGuaiApi.Sku> skus = skuCache.get(d.goodsId);
                    if (skus == null) {
                        skus = PangGuaiApi.skus(t, d.goodsId);
                        skuCache.put(d.goodsId, skus);
                    }
                    if (skus.isEmpty()) continue;
                    PangGuaiApi.Sync s = PangGuaiApi.sync(t, skus.get(0).skuId);
                    String st = statusText(s.workStatus);
                    if (!st.isEmpty() && !st.equals(d.status)) {
                        d.status = st;
                        changed = true;
                    }
                } catch (Exception ignored) {
                    // 单台查不到就跳过，不影响整页
                }
            }
            if (!changed) return;
            handler.post(() -> {
                if (epoch == generation && !loginPage) {
                    store.pgDevices(phone, devices);
                    renderDevices();
                }
            });
        });
    }

    /**
     * workStatus → 文案。
     * 2（旧口径）/ 20（新口径）= 正在出水 → 使用中；
     * 0 / 1 / 10 = 空闲；
     * -1 表示接口正常但 data 为空，即当前没有进行中的出水 → 也是空闲。
     */
    private static String statusText(int workStatus) {
        if (workStatus == 2 || workStatus == 20) return "使用中";
        if (workStatus == 0 || workStatus == 1 || workStatus == 10 || workStatus == -1) return "空闲";
        return "";
    }

    private View deviceCard(final PangGuaiApi.Device d) {
        LinearLayout card = column();
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(shape(CARD, 16));
        LinearLayout head = row();
        TextView name = text(d.name, 16, INK);
        name.setTypeface(null, Typeface.BOLD);
        head.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        if (!d.status.isEmpty()) {
            LinearLayout badge = row();
            badge.setGravity(Gravity.CENTER);
            TextView dot = text("●", 11, statusColor(d.status));
            badge.addView(dot);
            TextView st = text(" " + d.status, 12, statusColor(d.status));
            badge.addView(st);
            head.addView(badge, new LinearLayout.LayoutParams(-2, -2));
        }
        card.addView(head);
        gap(card, 6);
        StringBuilder subText = new StringBuilder();
        if (!d.location.isEmpty()) subText.append(d.location).append("  ·  ");
        subText.append(typeLabel(d.dtype)).append(" · 编号 ").append(d.goodsId);
        if (d.pinned) subText.append(" · 置顶");
        TextView sub = text(subText.toString(), 12, GRAY);
        card.addView(sub);
        gap(card, 12);
        if (store.pgQuick()) {
            // 快捷接水：卡上直接列出每个出水口，省掉「开始接水 → 选出水口」那一步
            addQuickSpouts(card, d);
        } else {
            Button start = button(actionLabel(d.dtype), true, v -> startWater(d));
            start.setEnabled(!busy);
            card.addView(start, new LinearLayout.LayoutParams(-1, dp(44)));
        }
        card.setOnLongClickListener(v -> { showDeviceMenu(d); return true; });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        card.setLayoutParams(lp);
        return card;
    }

    /** 出水口列表缓存：快捷模式渲染要用，查状态也要用，避免重复请求。 */
    private final java.util.concurrent.ConcurrentHashMap<String, List<PangGuaiApi.Sku>>
            skuCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Set<String> skuLoading =
            java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());

    /** 后台取一次出水口列表，取到后重绘（失败也写空列表，避免反复刷接口）。 */
    private void ensureSkus(final String t, final PangGuaiApi.Device d) {
        if (skuCache.containsKey(d.goodsId) || !skuLoading.add(d.goodsId)) return;
        final int epoch = generation;
        worker.execute(() -> {
            List<PangGuaiApi.Sku> got = null;
            try {
                got = PangGuaiApi.skus(t, d.goodsId);
            } catch (Exception ignored) {
            }
            final List<PangGuaiApi.Sku> put = (got == null ? new ArrayList<>() : got);
            skuCache.put(d.goodsId, put);
            skuLoading.remove(d.goodsId);
            handler.post(() -> {
                if (epoch == generation && !loginPage) renderDevices();
            });
        });
    }

    /** 快捷模式的出水口区：每个出水口一行小标题 + 「立即接水 / 延迟 mm:ss」。 */
    private void addQuickSpouts(LinearLayout card, final PangGuaiApi.Device d) {
        final String t = token;
        List<PangGuaiApi.Sku> skus = skuCache.get(d.goodsId);
        if (skus == null) {
            ensureSkus(t, d);
            card.addView(text("正在读取出水口…", 12, GRAY));
            return;
        }
        if (skus.isEmpty()) {
            TextView retry = text("未取到出水口，点此重试", 12, BLUE);
            retry.setPadding(0, dp(4), 0, dp(4));
            retry.setOnClickListener(v -> {
                skuCache.remove(d.goodsId);
                renderDevices();
            });
            card.addView(retry);
            return;
        }
        for (final PangGuaiApi.Sku s : skus) {
            TextView nm = text(s.name + "（" + s.skuId + "）", 12, GRAY);
            card.addView(nm);
            gap(card, 6);
            LinearLayout btns = row();
            Button now = button("立即接水", true, v -> {
                cancelPendingStart();
                doStart(t, d, store.pgPayMethod(), s.skuId, s.name);
            });
            btns.addView(now, new LinearLayout.LayoutParams(0, dp(42), 1));
            Button later = button("", false,
                    v -> scheduleStart(t, d, store.pgPayMethod(), s.skuId, s.name));
            later.setText(delayLabel(store.pgDelaySec()));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1);
            lp.leftMargin = dp(8);
            btns.addView(later, lp);
            card.addView(btns, new LinearLayout.LayoutParams(-1, -2));
            gap(card, 8);
        }
        TextView setTime = new TextView(activity);
        String timeText = fmtDelay(store.pgDelaySec());
        String full = "延迟时长 " + timeText + "　点击修改";
        android.text.SpannableStringBuilder ssb = new android.text.SpannableStringBuilder(full);
        int idx = full.indexOf(timeText);
        ssb.setSpan(new android.text.style.ForegroundColorSpan(BLUE), idx, idx + timeText.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        setTime.setText(ssb);
        setTime.setTextSize(12);
        setTime.setTextColor(GRAY);
        setTime.setPadding(0, dp(2), 0, 0);
        setTime.setOnClickListener(v -> showDelaySetter());
        card.addView(setTime);
    }

    private void showDeviceMenu(final PangGuaiApi.Device d) {
        String[] opts = {"修改名称", d.pinned ? "取消置顶" : "置顶", "设置设备类型", "删除设备"};
        new AlertDialog.Builder(activity).setTitle(d.name)
                .setItems(opts, (a, n) -> {
                    if (n == 0) renameDevice(d);
                    else if (n == 1) { d.pinned = !d.pinned; saveDevices(); renderDevices(); }
                    else if (n == 2) chooseType(d);
                    else removeDevice(d);
                }).setNegativeButton("取消", null).show();
    }

    private void saveDevices() { store.pgDevices(phone, devices); }

    private void renameDevice(final PangGuaiApi.Device d) {
        EditText input = new EditText(activity);
        input.setText(d.name);
        input.setSingleLine(true);
        new AlertDialog.Builder(activity).setTitle("设备名称").setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (a, w) -> {
                    String v = input.getText().toString().trim();
                    if (!v.isEmpty()) {
                        // Device.name 是 final，重建对象保留类型与置顶
                        replaceDevice(d, new PangGuaiApi.Device(d.goodsId, v, d.dtype));
                    }
                }).show();
    }

    private void chooseType(final PangGuaiApi.Device d) {
        final String[] labels = {"洗烘", "饮水", "淋浴", "吹风", "其它"};
        final int[] vals = {10, 8, 6, 20, 0};
        int cur = 1;
        for (int i = 0; i < vals.length; i++) if (vals[i] == d.dtype) cur = i;
        new AlertDialog.Builder(activity).setTitle("设备类型")
                .setSingleChoiceItems(labels, cur, (a, which) -> {
                    d.dtype = vals[which];
                    saveDevices();
                    renderDevices();
                    a.dismiss();
                }).setNegativeButton("取消", null).show();
    }

    private void removeDevice(final PangGuaiApi.Device d) {
        new AlertDialog.Builder(activity).setTitle("删除 " + d.name + "？")
                .setMessage("仅删除本机快捷入口，不影响账号设备。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (a, w) -> { devices.remove(d); saveDevices(); renderDevices(); }).show();
    }

    private void replaceDevice(PangGuaiApi.Device old, PangGuaiApi.Device next) {
        next.pinned = old.pinned;
        int i = devices.indexOf(old);
        if (i >= 0) devices.set(i, next);
        saveDevices();
        renderDevices();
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
        // MainActivity 会自行刷新其眼睛图标，这里无需回调
    }

    /** 由 MainActivity 的隐私开关调用，刷新本页显示。 */
    void applyPrivacy() {
        updatePrivacyEye();
        renderDevices();
    }

    private void showMore(View anchor) {
        android.widget.PopupMenu popup = new android.widget.PopupMenu(activity, anchor);
        popup.getMenu().add("支付方式");
        popup.getMenu().add("查看余额");
        popup.getMenu().add("设备诊断");
        popup.getMenu().add("复制 Token（CK）");
        popup.getMenu().add("退出登录");
        popup.setOnMenuItemClickListener(item -> {
            String t = item.getTitle().toString();
            if (t.equals("支付方式")) showPayMethod();
            else if (t.equals("查看余额")) loadBalance();
            else if (t.equals("设备诊断")) showDiagnostic();
            else if (t.equals("复制 Token（CK）")) copyPgToken();
            else logout();
            return true;
        });
        popup.show();
    }

    /** 复制胖乖登录 Token，供网页版等场景使用。 */
    private void copyPgToken() {
        if (token == null || token.isEmpty()) {
            Toast.makeText(activity, "尚未登录胖乖生活", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText("token", token));
        Toast.makeText(activity, "Token 已复制", Toast.LENGTH_SHORT).show();
    }

    /** 显示最近一次「最近设备」接口原始返回，便于排查拉不到设备的问题。 */
    private void showDiagnostic() {
        String dev = PangGuaiApi.lastDevicesRaw.isEmpty()
                ? "（尚未请求）" : PangGuaiApi.lastDevicesRaw;
        String sku = PangGuaiApi.lastSkusRaw.isEmpty()
                ? "（尚未请求）" : PangGuaiApi.lastSkusRaw;
        String sync = PangGuaiApi.lastSyncRaw.isEmpty()
                ? "（尚未请求）" : PangGuaiApi.lastSyncRaw;
        if (dev.length() > 1200) dev = dev.substring(0, 1200) + "\n…（已截断）";
        if (sku.length() > 1200) sku = sku.substring(0, 1200) + "\n…（已截断）";
        if (sync.length() > 1200) sync = sync.substring(0, 1200) + "\n…（已截断）";
        String raw = "【最近设备 latestUsed】\n" + dev
                + "\n\n【SKU skus】\n" + sku
                + "\n\n【状态 sync】\n" + sync;
        TextView box = new TextView(activity);
        box.setText(raw);
        box.setTextSize(11);
        box.setTextColor(INK);
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        android.widget.ScrollView sv = new android.widget.ScrollView(activity);
        sv.addView(box);
        new AlertDialog.Builder(activity).setTitle("设备接口诊断")
                .setView(sv)
                .setNeutralButton("复制", (a, w) -> {
                    ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("diagnostic", raw));
                    Toast.makeText(activity, "已复制", Toast.LENGTH_SHORT).show();
                })
                .setPositiveButton("关闭", null).show();
    }

    private void showPayMethod() {
        final String current = store.pgPayMethod();
        final boolean points = store.pgUsePoints();
        String[] labels = {
                (("15".equals(current) ? "✓ " : "  ") + "支付宝免密 · 小票"),
                (("15".equals(current) ? "  " : "✓ ") + "自定义通道"),
                (points ? "✓ " : "  ") + "积分抵扣"
        };
        new AlertDialog.Builder(activity).setTitle("胖乖默认支付方式")
                .setItems(labels, (a, which) -> {
                    if (which == 0) {
                        store.pgPayMethod("15");
                        Toast.makeText(activity, "已设为支付宝免密", Toast.LENGTH_SHORT).show();
                    } else if (which == 1) {
                        EditText input = new EditText(activity);
                        input.setInputType(InputType.TYPE_CLASS_NUMBER);
                        input.setText("15".equals(current) ? "15" : current);
                        new AlertDialog.Builder(activity).setTitle("支付通道 method")
                                .setMessage("method 数值：2 钱包余额 / 13 支付宝 / 15 支付宝免密小票 / 32 微信 / 53 云闪付。"
                                        + "除支付宝小票外都未验证，可能无法使用。")
                                .setView(input)
                                .setNegativeButton("取消", null)
                                .setPositiveButton("保存", (b, w) -> {
                                    String v = input.getText().toString().trim();
                                    if (!v.isEmpty()) store.pgPayMethod(v);
                                }).show();
                    } else {
                        store.pgUsePoints(!points);
                        Toast.makeText(activity, !points ? "已开启积分抵扣" : "已关闭积分抵扣",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("关闭", null).show();
    }

    private void logout() {
        new AlertDialog.Builder(activity).setTitle("退出胖乖登录？")
                .setMessage("已添加的设备会保留在本机。")
                .setNegativeButton("取消", null)
                .setPositiveButton("退出", (a, w) -> {
                    generation++;
                    cancelPendingStart();
                    // 仅清本机缓存，不调服务端退出接口（避免吊销帮他人取到的 Token）
                    store.pgLogout();
                    token = "";
                    phone = "";
                    message = "";
                    showLogin();
                }).show();
    }

    // ===== 数据 =====

    private void loadDevices(boolean silent) {
        if (busy || loginPage) return;
        final String t = token;
        final int epoch = generation;
        if (!silent) setMessage("正在刷新…", false);
        job(() -> {
            List<PangGuaiApi.Device> list = PangGuaiApi.latestUsed(t);
            String bal = "";
            try {
                PangGuaiApi.Result r = PangGuaiApi.balance(t);
                if (r.ok() && r.data() != null) {
                    JSONObject d = r.data();
                    long coin = d.optLong("tokenCoin", 0);
                    bal = String.format(java.util.Locale.CHINA, "小票 ¥%.2f", coin / 100.0);
                }
            } catch (Exception ignored) {}
            return new Object[]{list, bal};
        }, result -> {
            if (epoch != generation || loginPage) return;
            @SuppressWarnings("unchecked")
            List<PangGuaiApi.Device> list = (List<PangGuaiApi.Device>) result[0];
            // 合并本地元数据：名称/类型/置顶/扫码手动添加的设备
            for (PangGuaiApi.Device old : devices) {
                PangGuaiApi.Device match = null;
                for (PangGuaiApi.Device n : list) if (n.goodsId.equals(old.goodsId)) { match = n; break; }
                if (match != null) {
                    match.dtype = old.dtype;
                    match.pinned = old.pinned;
                    // latestUsed 不返回设备状态，先沿用上次查到的值（避免每次刷新闪成"无状态"），
                    // 真实状态随后由 fillStatuses() 逐台查 sync 补上
                    if (match.status.isEmpty()) match.status = old.status;
                    if (!old.name.isEmpty() && !old.name.equals("设备") && !old.name.equals(match.name)) {
                        int idx = list.indexOf(match);
                        PangGuaiApi.Device renamed = new PangGuaiApi.Device(match.goodsId, old.name, match.dtype);
                        renamed.pinned = match.pinned;
                        renamed.status = match.status;
                        if (idx >= 0) list.set(idx, renamed);
                    }
                } else {
                    list.add(old);   // 保留扫码添加、服务端未返回的设备
                }
            }
            devices = list;
            balance = (String) result[1];
            store.pgDevices(phone, list);
            if (!balance.isEmpty()) store.pgBalance(phone, balance);
            setMessage("", false);
            renderDevices();
            fillStatuses(t, devices);
        }, e -> {
            if (epoch != generation || loginPage) return;
            if (isExpired(e)) {
                store.pgExpire();
                setMessage("登录已失效，请重新验证", true);
                showLogin();
                return;
            }
            setMessage(safeError(e), true);
        });
    }

    private void loadBalance() {
        if (busy) return;
        job(() -> {
            PangGuaiApi.Result r = PangGuaiApi.balance(token);
            if (!r.ok()) throw new Exception(r.msg.isEmpty() ? "查询失败" : r.msg);
            JSONObject d = r.data();
            long coin = d == null ? 0 : d.optLong("tokenCoin", 0);
            long integral = d == null ? 0 : d.optLong("integral", 0);
            return String.format(java.util.Locale.CHINA, "小票 ¥%.2f · 积分 %d", coin / 100.0, integral);
        }, s -> {
            balance = s;
            store.pgBalance(phone, s);
            renderDevices();
            Toast.makeText(activity, s, Toast.LENGTH_LONG).show();
        }, e -> setMessage(safeError(e), true));
    }

    private boolean isExpired(Exception e) {
        String s = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
        return s.contains("token") && (s.contains("失效") || s.contains("过期") || s.contains("expire"));
    }

    /** 扫码结果回调（由 MainActivity 转发）。 */
    void onScanResult(String code) {
        if (loginPage || code == null || code.trim().isEmpty()) return;
        String goodsId = PangGuaiApi.parseScan(code);
        if (goodsId.isEmpty()) {
            Toast.makeText(activity, "未识别到设备编号", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean exists = false;
        for (PangGuaiApi.Device d : devices) if (d.goodsId.equals(goodsId)) exists = true;
        if (exists) {
            Toast.makeText(activity, "设备已在列表中", Toast.LENGTH_SHORT).show();
            return;
        }
        int dtype = PG_TAB_DTYPE[pgTab] < 0 ? 8 : PG_TAB_DTYPE[pgTab];
        PangGuaiApi.Device d = new PangGuaiApi.Device(goodsId, typeLabel(dtype) + "设备 " + goodsId, dtype);
        devices.add(d);
        store.pgDevices(phone, devices);
        renderDevices();
        Toast.makeText(activity, "已添加设备", Toast.LENGTH_SHORT).show();
    }

    private void startWater(final PangGuaiApi.Device device) {
        cancelPendingStart();
        fetchSkusAndStart(token, device, store.pgPayMethod());
    }

    /** 先取 SKU（出水口）列表，多个出水口让用户选，再启动。 */
    private void fetchSkusAndStart(final String t, final PangGuaiApi.Device device, final String method) {
        // 不再因 busy 静默返回（会表现为点了没反应）
        setMessage("正在读取出水口…", false);
        job(() -> PangGuaiApi.skus(t, device.goodsId), list -> {
            setMessage("", false);
            if (list.isEmpty()) {
                setMessage("未获取到 skuId，可在「更多 → 设备诊断」查看返回", true);
                return;
            }
            if (list.size() == 1) {
                doStart(t, device, method, list.get(0).skuId, list.get(0).name);
            } else {
                showSkuDialog(t, device, method, list);
            }
        }, e -> setMessage(safeError(e), true), true);
    }

    /** 出水口选择：每个出水口下给「立即接水 / 延迟接水（分:秒）」，分秒可点击设置。 */
    private void showSkuDialog(final String t, final PangGuaiApi.Device device, final String method,
                               final List<PangGuaiApi.Sku> list) {
        final LinearLayout box = column();
        box.setPadding(dp(18), dp(4), dp(18), 0);
        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("选择出水口")
                .setView(box)
                .setNegativeButton("取消", null)
                .create();
        for (final PangGuaiApi.Sku s : list) {
            LinearLayout item = column();
            item.setPadding(0, dp(10), 0, dp(12));
            TextView nm = text(s.name + "（" + s.skuId + "）", 15, INK);
            item.addView(nm);
            gap(item, 8);

            LinearLayout btnRow = row();
            Button now = button("立即接水", true, v -> {
                dialog.dismiss();
                doStart(t, device, method, s.skuId, s.name);
            });
            btnRow.addView(now, new LinearLayout.LayoutParams(0, dp(46), 1));
            Button later = button("", false, v -> {
                dialog.dismiss();
                scheduleStart(t, device, method, s.skuId, s.name);
            });
            later.setText(delayLabel(store.pgDelaySec()));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1);
            lp.leftMargin = dp(8);
            btnRow.addView(later, lp);
            item.addView(btnRow);

            // 分:秒 可点击修改（换色，提示可点）
            TextView setTime = new TextView(activity);
            String timeText = fmtDelay(store.pgDelaySec());
            String full = "延迟时长 " + timeText + "　点击修改";
            android.text.SpannableStringBuilder ssb = new android.text.SpannableStringBuilder(full);
            int startIdx = full.indexOf(timeText);
            ssb.setSpan(new android.text.style.ForegroundColorSpan(BLUE),
                    startIdx, startIdx + timeText.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            setTime.setText(ssb);
            setTime.setTextSize(12);
            setTime.setTextColor(GRAY);
            setTime.setPadding(0, dp(8), 0, 0);
            setTime.setOnClickListener(v -> {
                dialog.dismiss();
                showDelaySetter();
            });
            item.addView(setTime);

            box.addView(item);
        }
        dialog.show();
    }

    /** 延迟按钮文案：“延迟 00:30”，时间部分用主题色。 */
    private CharSequence delayLabel(int sec) {
        String time = fmtDelay(sec);
        String full = "延迟 " + time;
        android.text.SpannableStringBuilder ssb = new android.text.SpannableStringBuilder(full);
        ssb.setSpan(new android.text.style.ForegroundColorSpan(BLUE),
                full.length() - time.length(), full.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ssb;
    }

    private String fmtDelay(int sec) {
        return String.format(java.util.Locale.CHINA, "%02d:%02d", sec / 60, sec % 60);
    }

    /** 修改默认延迟秒数（默认 30 秒）。 */
    private void showDelaySetter() {
        final EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(store.pgDelaySec()));
        input.setHint("秒数，5~300");
        new AlertDialog.Builder(activity).setTitle("延迟接水时长（秒）")
                .setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (a, w) -> {
                    try {
                        int v = Integer.parseInt(input.getText().toString().trim());
                        if (v < 5 || v > 300) {
                            Toast.makeText(activity, "请输入 5~300 秒", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        store.pgDelaySec(v);
                        Toast.makeText(activity, "已设置：" + fmtDelay(v), Toast.LENGTH_SHORT).show();
                        if (store.pgQuick()) renderDevices();   // 快捷模式按钮文案跟着变
                    } catch (Exception e) {
                        Toast.makeText(activity, "请输入数字", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    private Runnable pendingStart;

    /** 到点后自动执行解锁接水。 */
    private void scheduleStart(final String t, final PangGuaiApi.Device device, final String method,
                               final String skuId, final String skuName) {
        cancelPendingStart();
        final int sec = store.pgDelaySec();
        setMessage("已预约 " + sec + " 秒后开始接水，请提前放好容器", false);
        Toast.makeText(activity, "将在 " + fmtDelay(sec) + " 后开始接水", Toast.LENGTH_SHORT).show();
        AppLog.add(activity, "DELAY", "预约 " + sec + "s 开始接水 sku=" + skuId);
        pendingStart = () -> {
            pendingStart = null;
            Toast.makeText(activity, "延迟时间到，正在开始接水", Toast.LENGTH_SHORT).show();
            doStart(t, device, method, skuId, skuName);
        };
        handler.postDelayed(pendingStart, sec * 1000L);
    }

    private void cancelPendingStart() {
        if (pendingStart != null) {
            handler.removeCallbacks(pendingStart);
            pendingStart = null;
        }
    }

    /** 解锁成功提示（参照官方：蓝色标题 + 操作指引，无结束按钮）。 */
    private void showUnlockSuccess(PangGuaiApi.Device device, String skuName) {
        if (loginPage) return;
        LinearLayout box = column();
        LinearLayout head = column();
        head.setGravity(Gravity.CENTER);
        head.setBackgroundColor(0xFF2196F3);
        head.setPadding(dp(20), dp(20), dp(20), dp(18));
        TextView check = text("✓", 30, Color.WHITE);
        check.setGravity(Gravity.CENTER);
        head.addView(check);
        TextView t1 = text("解锁成功", 20, Color.WHITE);
        t1.setTypeface(null, Typeface.BOLD);
        t1.setGravity(Gravity.CENTER);
        head.addView(t1);
        gap(head, 4);
        TextView t2 = text("结束后将自动为您计费", 13, Color.WHITE);
        t2.setGravity(Gravity.CENTER);
        head.addView(t2);
        box.addView(head, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout body = column();
        body.setPadding(dp(20), dp(18), dp(20), dp(8));
        TextView dev = text("设备：" + device.name + (skuName.isEmpty() ? "" : "（" + skuName + "）"), 14, INK);
        dev.setTypeface(null, Typeface.BOLD);
        body.addView(dev);
        gap(body, 12);
        String[] steps = {
                "1  按设备上的「出水」按钮开始接水",
                "2  接水完成后，按设备上的「结束」按钮",
                "3  结束后系统自动计费，无需其他操作"
        };
        for (String s : steps) {
            TextView st = text(s, 14, INK);
            st.setPadding(0, 0, 0, dp(8));
            body.addView(st);
        }
        box.addView(body, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(activity).setTitle(null).setView(box)
                .setPositiveButton("知道了", null).show();
    }

    private void doStart(final String t, final PangGuaiApi.Device device, final String method,
                         final String skuId, final String skuName) {
        // 只做解锁前置步骤，尽快完成并释放 busy，避免解锁后界面卡顿
        job(() -> {
            String imei = PangGuaiApi.imei(t, device.goodsId);
            try { PangGuaiApi.useIntegral(t); } catch (Exception ignored) {}
            PangGuaiApi.addPayChannel(t, method);
            if (!imei.isEmpty()) {
                try { PangGuaiApi.checkLocation(t, imei); } catch (Exception ignored) {}
            }
            return PangGuaiApi.unlock(t, skuId, store.pgUsePoints());
        }, u -> {
            // 解锁成功：立即提示 + 刷新状态，界面恢复可操作
            showUnlockSuccess(device, skuName);
            setMessage("已解锁，结束后将自动计费", false);
            AppLog.add(activity, "START", "解锁成功 设备=" + device.goodsId + " sku=" + skuId + " order=" + u.orderNo);
            loadDevices(true);
            // 订单轮询计费放到独立线程，不占用 busy，不阻塞界面
            final int epoch = generation;
            orderWorker.execute(() -> {
                try {
                    String finalOrder = u.orderNo;
                    for (int i = 0; i < 300; i++) {
                        Thread.sleep(1000);
                        PangGuaiApi.Sync s = PangGuaiApi.sync(t, skuId);
                        if (s.workStatus != 2 && s.workStatus != 20) {
                            if (!s.identify.isEmpty()) finalOrder = s.identify;
                            break;
                        }
                    }
                    PangGuaiApi.createAfterPay(t, finalOrder);
                    final String billedOrder = finalOrder;
                    if (epoch == generation) {
                        handler.post(() -> setMessage("本次用水已计费，订单 " + billedOrder, false));
                    }
                } catch (Exception ignored) {}
            });
        }, e -> setMessage(safeError(e), true), true);
    }
}
