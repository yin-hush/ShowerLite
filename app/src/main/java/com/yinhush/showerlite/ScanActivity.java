package com.yinhush.showerlite;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.hardware.Camera;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 扫一扫：扫描官方设备二维码，返回原始内容交 MainActivity 解析。 */
@SuppressWarnings("deprecation")
public class ScanActivity extends Activity implements SurfaceHolder.Callback, Camera.PreviewCallback {
    public static final String EXTRA_CODE = "code";
    private AppPalette palette;
    private int BLUE, INK, BG;
    private static final int REQ_CAMERA = 20;

    private Camera camera;
    private SurfaceView preview;
    private TextView tip;
    private boolean resumed, ready, found;
    private volatile boolean decoding;
    private long lastFrame;
    private int cameraId, epoch, previewWidth, previewHeight;
    private byte[] luminance;
    private final MultiFormatReader reader = new MultiFormatReader();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private int dp(float n) { return (int) (getResources().getDisplayMetrics().density * n + .5f); }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(palette.onPrimary);
        b.setPadding(dp(18), 0, dp(18), 0);
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(BLUE);
        fill.setCornerRadius(dp(22));
        b.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), fill, null));
        return b;
    }

    @Override
    protected void onCreate(Bundle state) {
        palette = AppPalette.from(this);
        setTheme(palette.dark ? R.style.AppThemeDark : R.style.AppTheme);
        BLUE = palette.primary;
        INK = palette.text;
        BG = palette.background;
        super.onCreate(state);
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.TRY_HARDER, true);
        reader.setHints(hints);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                    in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });
        preview = new SurfaceView(this);
        preview.getHolder().addCallback(this);
        root.addView(preview);
        root.addView(new FrameView(this));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(dp(20), dp(16), dp(20), dp(20));
        top.setBackgroundColor(palette.surface);
        Button back = button("返回");
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(88), dp(44)));
        tip = new TextView(this);
        tip.setText("扫描设备机身二维码\n识别后可确认设备信息");
        tip.setTextColor(INK);
        tip.setTextSize(19);
        tip.setPadding(0, dp(18), 0, 0);
        top.addView(tip);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        Button manual = button("手动输入设备编号");
        manual.setOnClickListener(v -> manual());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, dp(48),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = dp(24);
        root.addView(manual, lp);
        setContentView(root);
        root.requestApplyInsets();

        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        }
    }

    private void manual() {
        EditText e = new EditText(this);
        e.setHint("设备编号或二维码内容");
        e.setSingleLine(true);
        e.setTextSize(16);
        new AlertDialog.Builder(this).setTitle("手动添加")
                .setView(e).setNegativeButton("取消", null)
                .setPositiveButton("继续", (a, w) -> deliver(e.getText().toString())).show();
    }

    private void deliver(String code) {
        if (found) return;
        found = true;
        Intent i = new Intent();
        i.putExtra(EXTRA_CODE, code == null ? "" : code.trim());
        setResult(RESULT_OK, i);
        finish();
    }

    private void start() {
        if (camera != null || !resumed || !ready || found
                || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            cameraId = -1;
            Camera.CameraInfo info = new Camera.CameraInfo();
            for (int i = 0; i < Camera.getNumberOfCameras(); i++) {
                Camera.getCameraInfo(i, info);
                if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) { cameraId = i; break; }
            }
            if (cameraId < 0) throw new Exception("no back camera");
            camera = Camera.open(cameraId);
            Camera.Parameters p = camera.getParameters();
            Camera.Size chosen = null;
            for (Camera.Size size : p.getSupportedPreviewSizes()) {
                if (size.width <= 1280 && (chosen == null || size.width > chosen.width)) chosen = size;
            }
            if (chosen != null) p.setPreviewSize(chosen.width, chosen.height);
            p.setPreviewFormat(ImageFormat.NV21);
            List<String> focus = p.getSupportedFocusModes();
            if (focus != null && focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            }
            camera.setParameters(p);
            Camera.Size active = camera.getParameters().getPreviewSize();
            previewWidth = active.width;
            previewHeight = active.height;
            lastFrame = 0;
            Camera.getCameraInfo(cameraId, info);
            int rotation = getWindowManager().getDefaultDisplay().getRotation();
            int degrees = rotation == Surface.ROTATION_90 ? 90
                    : rotation == Surface.ROTATION_180 ? 180
                    : rotation == Surface.ROTATION_270 ? 270 : 0;
            camera.setDisplayOrientation((info.orientation - degrees + 360) % 360);
            camera.setPreviewDisplay(preview.getHolder());
            camera.setPreviewCallback(this);
            camera.startPreview();
        } catch (Exception e) {
            stop();
            tip.setText("相机暂时无法打开\n请检查权限，或手动输入设备编号。");
        }
    }

    private void stop() {
        epoch++;
        Camera c = camera;
        camera = null;
        if (c != null) {
            try { c.setPreviewCallback(null); c.stopPreview(); } catch (Exception ignored) {}
            c.release();
        }
    }

    @Override protected void onResume() { super.onResume(); resumed = true; start(); }
    @Override protected void onPause() { resumed = false; stop(); super.onPause(); }
    @Override protected void onDestroy() { worker.shutdownNow(); super.onDestroy(); }

    @Override
    public void onRequestPermissionsResult(int r, String[] p, int[] g) {
        super.onRequestPermissionsResult(r, p, g);
        if (r == REQ_CAMERA && g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) start();
        else tip.setText("未获得相机权限\n可以手动输入设备编号。");
    }

    @Override public void surfaceCreated(SurfaceHolder h) { ready = true; start(); }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int t) {}
    @Override public void surfaceDestroyed(SurfaceHolder h) { ready = false; stop(); }

    @Override
    public void onPreviewFrame(byte[] data, Camera c) {
        if (c != camera || found || decoding || !resumed || worker.isShutdown()
                || SystemClock.elapsedRealtime() - lastFrame < 300) return;
        final int width = previewWidth, height = previewHeight, length = width * height;
        if (data == null || length <= 0 || data.length < length) return;
        if (luminance == null || luminance.length != length) luminance = new byte[length];
        System.arraycopy(data, 0, luminance, 0, length);
        final byte[] frame = luminance;
        final int ticket = epoch;
        lastFrame = SystemClock.elapsedRealtime();
        decoding = true;
        worker.execute(() -> {
            String code = null;
            try {
                if (Thread.currentThread().isInterrupted()) return;
                PlanarYUVLuminanceSource source =
                        new PlanarYUVLuminanceSource(frame, width, height, 0, 0, width, height, false);
                try {
                    code = reader.decodeWithState(new BinaryBitmap(new HybridBinarizer(source))).getText();
                } catch (NotFoundException e) {
                    reader.reset();
                    code = reader.decodeWithState(
                            new BinaryBitmap(new HybridBinarizer(source.invert()))).getText();
                }
            } catch (Exception ignored) {
            } finally {
                reader.reset();
                decoding = false;
            }
            final String result = code;
            if (result != null) runOnUiThread(() -> {
                if (ticket == epoch && resumed && !isFinishing() && !isDestroyed()) deliver(result);
            });
        });
    }

    private final class FrameView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        FrameView(Context c) {
            super(c);
            paint.setColor(BLUE);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3));
        }
        @Override protected void onDraw(Canvas c) {
            float side = Math.min(getWidth(), getHeight()) * .68f;
            float left = (getWidth() - side) / 2, top = (getHeight() - side) / 2;
            c.drawRoundRect(left, top, left + side, top + side, dp(20), dp(20), paint);
        }
    }
}
