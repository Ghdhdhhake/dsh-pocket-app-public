package local.pocket.webapp;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.hardware.Camera;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Native camera screen. The WebView never receives camera permission. */
@SuppressWarnings("deprecation")
public class ScanActivity extends Activity implements SurfaceHolder.Callback {
    public static final String RESULT_ADDRESS = "scannedAddress";
    private static final int CAMERA_PERMISSION = 20;
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private final AtomicBoolean decoding = new AtomicBoolean(false);
    private Camera camera;
    private SurfaceView preview;
    private FrameLayout frame;
    private TextView status;
    private boolean active, surfaceReady, finished, showingError;
    private long lastFrame, lastInvalid;
    private boolean needsAutoFocus;
    private final android.os.Handler focusHandler = new android.os.Handler(android.os.Looper.getMainLooper());

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.rgb(21, 21, 23));
        getWindow().setNavigationBarColor(Color.rgb(21, 21, 23));
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(21, 21, 23));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });

        frame = new FrameLayout(this);
        root.addView(frame, new FrameLayout.LayoutParams(-1, -1));
        preview = new SurfaceView(this);
        frame.addView(preview, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        preview.getHolder().addCallback(this);

        // Subtle glass viewfinder reticle + animated scan beam
        View reticle = new View(this);
        reticle.setBackground(LiquidGlass.surface(this, Color.argb(18, 255, 255, 255), 24, 1.25f, true));
        FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(dp(236), dp(236), Gravity.CENTER);
        frame.addView(reticle, rp);

        View scanBeam = new View(this);
        scanBeam.setBackground(LiquidGlass.surface(this, Color.argb(170, 122, 170, 255), 2, 0f, false));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(196), dp(3), Gravity.CENTER);
        frame.addView(scanBeam, bp);
        android.animation.ObjectAnimator sweep = android.animation.ObjectAnimator.ofFloat(scanBeam, View.TRANSLATION_Y, -dp(92), dp(92));
        sweep.setDuration(1900);
        sweep.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        sweep.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        sweep.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        sweep.start();

        LinearLayout headerCard = new LinearLayout(this);
        headerCard.setOrientation(LinearLayout.VERTICAL);
        headerCard.setPadding(dp(18), dp(14), dp(18), dp(14));
        headerCard.setBackground(LiquidGlass.surface(this, Color.argb(182, 22, 24, 31), 22, 0.9f, true));
        LiquidGlass.bindInteractiveGlass(headerCard, 22);
        TextView heading = new TextView(this);
        heading.setText("扫描电脑上的连接二维码"); heading.setTextColor(Color.WHITE); heading.setTextSize(17.5f);
        heading.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        heading.setGravity(Gravity.CENTER);
        headerCard.addView(heading);
        status = new TextView(this);
        status.setText("打开电脑 DSH 设置 → 手机访问\n将完整二维码放入取景框内，识别后自动连接");
        status.setTextColor(Color.rgb(186, 196, 214)); status.setTextSize(12.5f); status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(6), 0, 0);
        headerCard.addView(status);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        hp.setMargins(dp(16), dp(14), dp(16), 0);
        root.addView(headerCard, hp);
        LiquidGlass.animateEnterFadeScale(headerCard, 40);

        TextView cancel = new TextView(this);
        cancel.setText("取消扫码");
        cancel.setTextColor(Color.rgb(236, 240, 248));
        cancel.setTextSize(15);
        cancel.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        cancel.setGravity(Gravity.CENTER);
        cancel.setBackground(LiquidGlass.interactiveSurface(this, Color.argb(182, 32, 35, 44), 0x28FFFFFF, 24, 0.95f));
        LiquidGlass.attachPressSpring(cancel, 24);
        cancel.setOnClickListener(v -> finish());
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(dp(180), dp(48), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        cp.setMargins(0, 0, 0, dp(26));
        root.addView(cancel, cp);
        LiquidGlass.animateEnterFadeScale(cancel, 80);

        setContentView(root);
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION);
    }
    @Override protected void onResume() { super.onResume(); active = true; openCamera(); }
    @Override protected void onPause() { active = false; releaseCamera(); super.onPause(); }
    @Override protected void onDestroy() { decoder.shutdownNow(); super.onDestroy(); }
    @Override public void surfaceCreated(SurfaceHolder holder) { surfaceReady = true; openCamera(); }
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) { openCamera(); }
    @Override public void surfaceDestroyed(SurfaceHolder holder) { surfaceReady = false; releaseCamera(); }
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != CAMERA_PERMISSION) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) openCamera();
        else if (!isFinishing()) LiquidGlass.showGlassAlert(
            this,
            "需要摄像头权限才能扫码",
            "可在系统设置中允许摄像头权限，也可以返回后手动填写连接地址。",
            "返回手动输入",
            this::finish,
            "权限设置",
            () -> { try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (RuntimeException ignored) { finish(); } },
            this::finish
        );
    }
    private void openCamera() {
        if (!active || !surfaceReady || finished || camera != null || showingError || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            int cameraId = -1;
            Camera.CameraInfo info = new Camera.CameraInfo();
            for (int i = 0; i < Camera.getNumberOfCameras(); i++) {
                Camera.getCameraInfo(i, info);
                if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) { cameraId = i; break; }
            }
            if (cameraId < 0) throw new IllegalStateException("No rear camera");
            camera = Camera.open(cameraId);
            Camera.Parameters params = camera.getParameters();
            Camera.Size chosen = null;
            for (Camera.Size size : params.getSupportedPreviewSizes()) {
                if (size.width <= 1280 && size.height <= 1280 && (chosen == null || (long) size.width * size.height > (long) chosen.width * chosen.height)) chosen = size;
            }
            if (chosen == null) chosen = params.getPreviewSize();
            params.setPreviewSize(chosen.width, chosen.height);
            params.setPreviewFormat(ImageFormat.NV21);
            List<String> modes = params.getSupportedFocusModes();
            if (modes != null && modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            else if (modes != null && modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO)) params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
            else if (modes != null && modes.contains(Camera.Parameters.FOCUS_MODE_AUTO)) {
                params.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
                needsAutoFocus = true;
            }
            camera.setParameters(params);
            int rotation = getWindowManager().getDefaultDisplay().getRotation();
            int degrees = rotation == Surface.ROTATION_90 ? 90 : rotation == Surface.ROTATION_180 ? 180 : rotation == Surface.ROTATION_270 ? 270 : 0;
            int orientation = (info.orientation - degrees + 360) % 360;
            camera.setDisplayOrientation(orientation);
            Camera.Size actual = camera.getParameters().getPreviewSize();
            final int width = actual.width, height = actual.height;
            final float ratio = orientation == 90 || orientation == 270 ? (float) height / width : (float) width / height;
            frame.post(() -> {
                int availableWidth = frame.getWidth(), availableHeight = frame.getHeight();
                if (availableWidth <= 0 || availableHeight <= 0) return;
                int w = Math.min(availableWidth, Math.round(availableHeight * ratio));
                preview.setLayoutParams(new FrameLayout.LayoutParams(w, Math.round(w / ratio), Gravity.CENTER));
            });
            camera.setErrorCallback((code, device) -> { releaseCamera(); showCameraError(); });
            camera.setPreviewDisplay(preview.getHolder());
            camera.setPreviewCallback((data, device) -> {
                long now = android.os.SystemClock.elapsedRealtime();
                if (!active || finished || now - lastFrame < 180 || !decoding.compareAndSet(false, true)) return;
                lastFrame = now;
                // Camera owns its callback buffer; copy the Y plane before leaving this callback.
                byte[] luminance = java.util.Arrays.copyOf(data, width * height);
                decoder.execute(() -> {
                    try {
                        String text = QrDecoder.decode(luminance, width, height);
                        if (text != null) runOnUiThread(() -> acceptQr(text));
                    } finally { decoding.set(false); }
                });
            });
            camera.startPreview();
            if (needsAutoFocus) focusHandler.post(this::focusOnce);
            status.setText("对准电脑“手机访问”里的二维码\n手机和电脑请连接同一 Wi-Fi");
        } catch (Exception error) { releaseCamera(); showCameraError(); }
    }
    private void acceptQr(String value) {
        if (!active || finished) return;
        try {
            ConnectionAddress.parse(value, true);
            finished = true;
            releaseCamera();
            setResult(RESULT_OK, new Intent().putExtra(RESULT_ADDRESS, value));
            finish();
        } catch (Exception invalid) {
            long now = android.os.SystemClock.elapsedRealtime();
            if (now - lastInvalid > 2500) {
                lastInvalid = now;
                Toast.makeText(this, "这不是可用的 DSH 连接地址，请扫描手机访问页的二维码", Toast.LENGTH_SHORT).show();
            }
        }
    }
    private void focusOnce() {
        if (!active || !needsAutoFocus || camera == null || finished) return;
        try {
            camera.autoFocus((success, device) -> {
                if (active && camera == device && needsAutoFocus) focusHandler.postDelayed(this::focusOnce, 1800);
            });
        } catch (RuntimeException ignored) {
            if (active && camera != null) focusHandler.postDelayed(this::focusOnce, 1800);
        }
    }
    private void releaseCamera() {
        focusHandler.removeCallbacksAndMessages(null);
        needsAutoFocus = false;
        if (camera == null) return;
        Camera device = camera; camera = null;
        try { device.setPreviewCallback(null); device.setErrorCallback(null); device.stopPreview(); } catch (RuntimeException ignored) {}
        try { device.release(); } catch (RuntimeException ignored) {}
    }
    private void showCameraError() {
        if (isFinishing() || showingError) return;
        showingError = true;
        LiquidGlass.showGlassAlert(
            this,
            "暂时无法打开摄像头",
            "请确认手机有后置摄像头、权限已允许，且摄像头未被其他应用占用。也可以返回后手动填写地址。",
            null,
            null,
            "返回",
            this::finish,
            this::finish
        );
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
