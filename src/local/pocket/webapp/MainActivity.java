package local.pocket.webapp;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.app.*;
import android.os.Bundle;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private String server;
    private TextView connectionMessage;
    private TextView reconnectButton;
    private boolean clearHistoryAfterLoad;
    private WebView web;
    private ProgressBar progress;
    private LinearLayout error;
    private ValueCallback<Uri[]> upload;
    private boolean pageTools, pageStatus;
    private FrameLayout body;
    private FrameLayout pageLoading;
    private long pageLoadId;
    private long pageRevealId = -1;
    private String mobileCss;
    private String mobileJs;
    private boolean pageAllowsTools;
    private FrameLayout fullscreenFab;
    private ImageView fabOrb;
    private boolean fullscreen;
    private LinearLayout root;

    private static final int INK = Color.rgb(236, 240, 248);
    private static final int MUTED = Color.rgb(160, 170, 188);
    private static final int BLUE = Color.rgb(88, 124, 248);
    private static final int PAGE = Color.rgb(21, 21, 23);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(PAGE);
        getWindow().setNavigationBarColor(PAGE);
        getWindow().getDecorView().setSystemUiVisibility(0);
        server = getPreferences(MODE_PRIVATE).getString("server", "");

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(PAGE);
        if (android.os.Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int left, top, right, bottom;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                left = safe.left; top = safe.top; right = safe.right; bottom = Math.max(safe.bottom, ime.bottom);
            } else {
                left = insets.getSystemWindowInsetLeft(); top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight(); bottom = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(left, top, right, bottom);
            return insets.consumeSystemWindowInsets();
        });

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(BLUE));
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(2)));

        body = new FrameLayout(this);
        body.setBackgroundColor(PAGE);
        body.setClipToOutline(false);
        body.setElevation(0);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(-1, 0, 1);
        bodyParams.topMargin = 0;
        root.addView(body, bodyParams);

        web = new WebView(this);
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface public void setToolsVisible(boolean visible) {
                runOnUiThread(() -> {
                    String current = web.getUrl();
                    if (server.isEmpty() || current == null || !sameOrigin(Uri.parse(server), Uri.parse(current))) return;
                    pageAllowsTools = visible;
                    updateToolsVisibility();
                });
            }
        }, "PocketUi");
        web.setBackgroundColor(PAGE);
        body.addView(web, new FrameLayout.LayoutParams(-1, -1));

        pageLoading = new FrameLayout(this);
        pageLoading.setBackgroundColor(PAGE);
        pageLoading.setClickable(true);
        pageLoading.setVisibility(View.GONE);
        ProgressBar loadingSpinner = new ProgressBar(this);
        loadingSpinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(BLUE));
        loadingSpinner.setContentDescription("正在加载");
        pageLoading.addView(loadingSpinner, new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER));
        body.addView(pageLoading, new FrameLayout.LayoutParams(-1, -1));

        error = buildErrorView();
        body.addView(error, new FrameLayout.LayoutParams(-1, -1));
        error.setVisibility(View.GONE);

        // Fixed 44dp touch box containing a 32dp glass orb aligned symmetrically with the top-left 32px sidebar button.
        fullscreenFab = new FrameLayout(this);
        fullscreenFab.setContentDescription("工具菜单");
        fullscreenFab.setClipChildren(false);
        fullscreenFab.setClipToPadding(false);
        fullscreenFab.setVisibility(View.GONE);

        fabOrb = new ImageView(this);
        fabOrb.setImageDrawable(LiquidGlass.verticalDotsIcon(this, Color.argb(242, 240, 244, 252)));
        fabOrb.setScaleType(ImageView.ScaleType.CENTER);
        fabOrb.setBackground(LiquidGlass.surface(this, Color.argb(166, 38, 40, 48), 16, 0.95f, true));
        fabOrb.setElevation(dp(6));
        LiquidGlass.bindInteractiveGlass(fabOrb, 16);
        fullscreenFab.addView(fabOrb, new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER));

        FrameLayout.LayoutParams fabParams = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP | Gravity.END);
        fabParams.setMargins(0, dp(3), dp(6), 0);
        body.addView(fullscreenFab, fabParams);

        fullscreenFab.setOnClickListener(v -> showTools());
        fullscreenFab.setOnTouchListener((v, e) -> {
            int action = e.getActionMasked();
            float localX = e.getX() - fabOrb.getLeft();
            float localY = e.getY() - fabOrb.getTop();
            if (action == MotionEvent.ACTION_DOWN) {
                LiquidGlass.setPressedState(fabOrb, fabOrb, 16, localX, localY, true);
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                LiquidGlass.applyShaderEffect(fabOrb, 16, localX, localY, 1.0f);
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                LiquidGlass.setPressedState(fabOrb, fabOrb, 16, localX, localY, false);
                if (action == MotionEvent.ACTION_UP && e.getX() >= 0 && e.getX() <= v.getWidth() && e.getY() >= 0 && e.getY() <= v.getHeight()) {
                    v.performClick();
                }
                return true;
            }
            return true;
        });
        body.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            fullscreenFab.setTranslationX(0);
            fullscreenFab.setTranslationY(0);
        });

        setContentView(root);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true); settings.setDomStorageEnabled(true); settings.setAllowFileAccess(false); settings.setAllowContentAccess(true);
        settings.setBuiltInZoomControls(true); settings.setDisplayZoomControls(false); settings.setLoadWithOverviewMode(true); settings.setUseWideViewPort(true);
        CookieManager.getInstance().setAcceptCookie(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl(); String scheme = uri.getScheme();
                if ("http".equals(scheme) || "https".equals(scheme)) { if (sameOrigin(Uri.parse(server), uri)) return false; openExternal(uri); return true; }
                if ("mailto".equals(scheme) || "tel".equals(scheme)) openExternal(uri);
                return true;
            }
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                pageLoadId++;
                pageAllowsTools = false;
                pageLoading.setVisibility(View.VISIBLE);
                updateToolsVisibility();
            }
            @Override public void onPageCommitVisible(WebView view, String url) {
                revealPageWhenDrawn(view, url);
            }
            @Override public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
                revealPageWhenDrawn(view, url);
                if (clearHistoryAfterLoad) { web.clearHistory(); clearHistoryAfterLoad = false; }
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError failure) {
                if (request.isForMainFrame()) { showErrorState(); }
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int value) { progress.setProgress(value); progress.setVisibility(View.GONE); }
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (upload != null) upload.onReceiveValue(null); upload = callback;
                try { startActivityForResult(params.createIntent(), 100); } catch (ActivityNotFoundException ex) { upload.onReceiveValue(null); upload = null; Toast.makeText(MainActivity.this, "未找到文件选择器", Toast.LENGTH_SHORT).show(); }
                return true;
            }
        });
        setFullscreen(getPreferences(MODE_PRIVATE).getBoolean("fullscreen", true));
        if (server.isEmpty()) showErrorState();
        else if (state == null || web.restoreState(state) == null) web.loadUrl(server);
    }

    private LinearLayout buildErrorView() {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setGravity(Gravity.CENTER);
        container.setPadding(dp(20), dp(24), dp(20), dp(24));
        container.setBackgroundColor(PAGE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(22), dp(30), dp(22), dp(24));
        card.setBackground(LiquidGlass.surface(this, Color.argb(206, 25, 28, 36), 26, 0.95f, true));
        LiquidGlass.clipRounded(card, 26);

        TextView errorMark = new TextView(this);
        errorMark.setText("◌");
        errorMark.setTextColor(BLUE);
        errorMark.setTextSize(46);
        errorMark.setGravity(Gravity.CENTER);
        ObjectAnimator pulse = ObjectAnimator.ofPropertyValuesHolder(
            errorMark,
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.55f, 1.0f),
            PropertyValuesHolder.ofFloat(View.SCALE_X, 0.94f, 1.04f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.94f, 1.04f)
        );
        pulse.setDuration(1800);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.start();
        card.addView(errorMark, new LinearLayout.LayoutParams(-1, dp(64)));

        connectionMessage = new TextView(this);
        connectionMessage.setGravity(Gravity.CENTER);
        connectionMessage.setTextSize(14.5f);
        connectionMessage.setTextColor(MUTED);
        connectionMessage.setLineSpacing(0, 1.25f);
        LinearLayout.LayoutParams msgParams = new LinearLayout.LayoutParams(-1, -2);
        msgParams.bottomMargin = dp(10);
        card.addView(connectionMessage, msgParams);

        reconnectButton = secondaryButton("重新连接", v -> connect());
        card.addView(reconnectButton, new LinearLayout.LayoutParams(-1, dp(48)));
        card.addView(primaryButton("扫描手机访问二维码", v -> startScan()), new LinearLayout.LayoutParams(-1, dp(48)));
        LinearLayout.LayoutParams manualParams = new LinearLayout.LayoutParams(-1, dp(48));
        manualParams.topMargin = dp(10);
        card.addView(secondaryButton("手动填写服务器地址", v -> showConnectionSettings()), manualParams);
        updateConnectionMessage();

        container.addView(card, new LinearLayout.LayoutParams(-1, -2));
        return container;
    }

    private void showErrorState() {
        pageLoadId++;
        pageAllowsTools = false;
        pageLoading.setVisibility(View.GONE);
        error.setVisibility(View.VISIBLE);
        LiquidGlass.animateEnterFadeScale(error, 0);
        web.setVisibility(View.GONE);
        updateToolsVisibility();
        progress.setVisibility(View.GONE);
    }

    private void updateToolsVisibility() {
        boolean show = pageAllowsTools && pageLoading.getVisibility() != View.VISIBLE
            && web.getVisibility() == View.VISIBLE;
        fullscreenFab.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void revealPageWhenDrawn(WebView view, String url) {
        long loadId = pageLoadId;
        if (!url.equals(view.getUrl()) || pageRevealId == loadId || web.getVisibility() != View.VISIBLE) return;
        pageRevealId = loadId;
        applyMobileLayout(() -> {
            if (loadId != pageLoadId) return;
            view.postVisualStateCallback(loadId, new WebView.VisualStateCallback() {
                @Override public void onComplete(long completedId) {
                    if (completedId != pageLoadId) return;
                    pageLoading.setVisibility(View.GONE);
                    updateToolsVisibility();
                }
            });
        });
    }

    private TextView primaryButton(String text, View.OnClickListener listener) {
        TextView v = button(text, listener);
        v.setTextColor(Color.WHITE);
        v.setBackground(LiquidGlass.interactiveTintedSurface(this, Color.argb(228, 76, 112, 248), 0x80B4CEFF, 0x33FFFFFF, 23, 0.95f));
        return v;
    }

    private TextView secondaryButton(String text, View.OnClickListener listener) {
        TextView v = button(text, listener);
        v.setTextColor(INK);
        v.setBackground(LiquidGlass.interactiveSurface(this, Color.argb(145, 42, 46, 58), 0x26FFFFFF, 23, 0.85f));
        return v;
    }

    private TextView button(String text, View.OnClickListener listener) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setGravity(Gravity.CENTER);
        v.setTextSize(14);
        v.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        v.setOnClickListener(listener);
        v.setPadding(dp(12), 0, dp(12), 0);
        LiquidGlass.attachPressSpring(v, 23);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(46));
        p.topMargin = dp(8);
        v.setLayoutParams(p);
        return v;
    }

    private void showTools() {
        final Dialog dialog = new Dialog(this);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(18), dp(14), dp(18), dp(20));
        sheet.setBackground(LiquidGlass.surface(this, Color.argb(206, 20, 22, 29), 28, 0.95f, true));
        LiquidGlass.clipRounded(sheet, 28);

        View handle = new View(this);
        handle.setBackground(LiquidGlass.surface(this, Color.argb(96, 225, 232, 246), 3, 0f, false));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(38), dp(4));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.bottomMargin = dp(8);
        sheet.addView(handle, hp);

        TextView heading = new TextView(this);
        heading.setText("DSH Pocket"); heading.setTextColor(INK); heading.setTextSize(21);
        heading.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        heading.setPadding(dp(6), dp(4), dp(6), dp(3)); sheet.addView(heading);

        TextView subtitle = new TextView(this);
        subtitle.setText("服务器：" + server); subtitle.setTextColor(MUTED); subtitle.setTextSize(12);
        subtitle.setSingleLine(true); subtitle.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        subtitle.setPadding(dp(6), 0, dp(6), dp(14)); sheet.addView(subtitle);

        List<View> rows = new ArrayList<>();

        // Row 1: 3-pill quick display toggles (uniform height, >= 8dp gap per Liquid Glass layout rules)
        LinearLayout toggleRow = new LinearLayout(this);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] toggleTitles = { "沉浸全屏", "页面工具", "状态信息" };
        boolean[] toggleStates = { fullscreen, pageTools, pageStatus };
        for (int i = 0; i < toggleTitles.length; i++) {
            final int idx = i;
            boolean active = toggleStates[i];
            LinearLayout pill = new LinearLayout(this);
            pill.setOrientation(LinearLayout.VERTICAL);
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(dp(8), dp(10), dp(8), dp(10));
            pill.setBackground(active
                ? LiquidGlass.interactiveTintedSurface(this, Color.argb(176, 56, 90, 212), 0x80A8C6FF, 0x33FFFFFF, 18, 0.95f)
                : LiquidGlass.interactiveSurface(this, Color.argb(122, 38, 42, 52), 0x26FFFFFF, 18, 0.85f));
            LiquidGlass.attachPressSpring(pill, 18);

            TextView tLabel = new TextView(this);
            tLabel.setText(toggleTitles[i]);
            tLabel.setTextColor(active ? Color.WHITE : INK);
            tLabel.setTextSize(13.5f);
            tLabel.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
            tLabel.setGravity(Gravity.CENTER);
            tLabel.setSingleLine(true);
            pill.addView(tLabel);

            TextView tState = new TextView(this);
            tState.setText(active ? "已开启" : "已关闭");
            tState.setTextColor(active ? Color.rgb(198, 218, 255) : MUTED);
            tState.setTextSize(11);
            tState.setGravity(Gravity.CENTER);
            tState.setPadding(0, dp(2), 0, 0);
            pill.addView(tState);

            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, dp(58), 1f);
            if (i < toggleTitles.length - 1) tp.rightMargin = dp(8);
            toggleRow.addView(pill, tp);

            pill.setOnClickListener(v -> LiquidGlass.dismissSheet(dialog, sheet, () -> {
                if (idx == 0) setFullscreen(!fullscreen);
                if (idx == 1) { pageTools = !pageTools; applyMobileLayout(); }
                if (idx == 2) { pageStatus = !pageStatus; applyMobileLayout(); }
            }));
        }
        LinearLayout.LayoutParams trp = new LinearLayout.LayoutParams(-1, -2);
        trp.bottomMargin = dp(12);
        sheet.addView(toggleRow, trp);
        rows.add(toggleRow);

        String[] labels = { "扫描二维码", "连接地址", "刷新网页" };
        String[] notes = {
            "同步电脑的最新连接信息",
            "手动输入或修改服务器",
            "重新加载当前页面"
        };

        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(18), dp(13), dp(18), dp(13));
            row.setBackground(LiquidGlass.interactiveSurface(this, Color.argb(122, 38, 42, 52), 0x28FFFFFF, 18, 0.85f));
            LiquidGlass.attachPressSpring(row, 18);

            TextView label = new TextView(this);
            label.setText(labels[i]); label.setTextColor(INK); label.setTextSize(15);
            label.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
            row.addView(label);

            TextView note = new TextView(this);
            note.setText(notes[i]); note.setTextColor(MUTED); note.setTextSize(12);
            note.setPadding(0, dp(3), 0, 0);
            row.addView(note);

            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            if (i < labels.length - 1) rp.bottomMargin = dp(8);
            sheet.addView(row, rp);
            rows.add(row);

            row.setOnClickListener(v -> LiquidGlass.dismissSheet(dialog, sheet, () -> {
                if (index == 0) startScan();
                if (index == 1) showConnectionSettings();
                if (index == 2) { error.setVisibility(View.GONE); web.setVisibility(View.VISIBLE); web.reload(); }
            }));
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        scroll.addView(sheet);
        dialog.setContentView(scroll);
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                LiquidGlass.dismissSheet(dialog, sheet, null);
                return true;
            }
            return false;
        });
        fullscreenFab.animate().alpha(0.25f).scaleX(0.92f).scaleY(0.92f).setDuration(180).start();
        dialog.setOnDismissListener(d -> fullscreenFab.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start());

        Window window = dialog.getWindow();
        LiquidGlass.applyWindowBlur(this, window, 28, 0.28f);
        if (window != null) {
            window.setWindowAnimations(0);
            window.setGravity(Gravity.BOTTOM);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.y = dp(10);
            window.setAttributes(lp);
            int width = Math.min(getResources().getDisplayMetrics().widthPixels - dp(20), dp(480));
            window.setLayout(width, -2);
            dialog.show();
            window.setLayout(width, -2);
        } else {
            dialog.show();
        }
        LiquidGlass.animateSheetEnter(sheet, rows);
    }

    private void setFullscreen(boolean enabled) {
        fullscreen = enabled;
        getPreferences(MODE_PRIVATE).edit().putBoolean("fullscreen", enabled).apply();

        progress.setVisibility(View.GONE);
        applySystemBars();
        root.requestApplyInsets();
    }

    private void applySystemBars() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                if (fullscreen) controller.hide(WindowInsets.Type.systemBars()); else controller.show(WindowInsets.Type.systemBars());
            }
        } else getWindow().getDecorView().setSystemUiVisibility(fullscreen ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION : 0);
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) {
            applySystemBars();
            if (fullscreenFab != null) { fullscreenFab.setTranslationX(0); fullscreenFab.setTranslationY(0); }
            if (fabOrb != null) { fabOrb.setScaleX(1f); fabOrb.setScaleY(1f); }
        }
    }

    private String readAsset(String name) throws java.io.IOException {
        try (java.io.InputStream input = getAssets().open(name)) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
            return new String(bytes.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    private void applyMobileLayout() {
        applyMobileLayout(null);
    }

    private void applyMobileLayout(Runnable afterLayout) {
        String current = web.getUrl();
        try {
            if (current != null && sameOrigin(Uri.parse(server), Uri.parse(current))) {
                if (mobileCss == null) {
                    mobileCss = org.json.JSONObject.quote(readAsset("pocket-plugin-glass.css") + "\n" + readAsset("pocket-mobile.css"));
                    mobileJs = readAsset("pocket-mobile.js");
                }
                String script = "(function(){let s=document.getElementById('dsh-pocket-layout');if(!s){s=document.createElement('style');s.id='dsh-pocket-layout';s.textContent=" + mobileCss
                    + ";(document.head||document.documentElement).appendChild(s);}document.documentElement.classList.add('dsh-pocket');document.documentElement.classList.toggle('pocket-tools'," + pageTools + ");document.documentElement.classList.toggle('pocket-status'," + pageStatus + ");})();\n" + mobileJs;
                web.evaluateJavascript(script, afterLayout == null ? null : result -> afterLayout.run());
                return;
            }
        } catch (Exception ignored) { /* Unknown pages keep their original layout. */ }
        if (afterLayout != null) afterLayout.run();
    }

    private void updateConnectionMessage() {
        reconnectButton.setVisibility(server.isEmpty() ? View.GONE : View.VISIBLE);
        if (server.isEmpty()) {
            connectionMessage.setGravity(Gravity.START);
            connectionMessage.setText("首次连接电脑\n\n"
                + "1. 打开电脑上的 DeepSeek Harness 桌面版，安装 dsh-pocket 插件。\n"
                + "2. 打开「设置 → 手机访问」，开启局域网访问和局域网访问密码。\n"
                + "3. 手机连同一 Wi-Fi，扫描该页面的二维码。\n"
                + "4. 在电脑上点密码旁的「显示」，在手机输入访问密码，再点「进入」。");
            return;
        }
        connectionMessage.setGravity(Gravity.CENTER);
        connectionMessage.setText("暂时无法连接 DSH Pocket\n\n手机和电脑换 Wi-Fi 后，电脑 IP 可能变化。\n请在 DeepSeek Harness 桌面版打开「设置 → 手机访问」，确认已开启局域网访问，再扫描最新二维码。\n\n当前地址：" + server);
    }

    private void connect() {
        if (server.isEmpty()) {
            showConnectionSettings();
            return;
        }
        updateConnectionMessage();
        error.setVisibility(View.GONE);
        web.setVisibility(View.VISIBLE);
        web.loadUrl(server);
    }

    private static int effectivePort(Uri uri) { return uri.getPort() >= 0 ? uri.getPort() : ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80); }

    private static boolean sameOrigin(Uri left, Uri right) {
        return left.getScheme() != null && left.getHost() != null
            && left.getScheme().equalsIgnoreCase(right.getScheme())
            && left.getHost().equalsIgnoreCase(right.getHost())
            && effectivePort(left) == effectivePort(right);
    }

    private void startScan() { startActivityForResult(new Intent(this, ScanActivity.class), 200); }

    private void applyAddress(ConnectionAddress address) {
        web.stopLoading();
        server = address.origin;
        getPreferences(MODE_PRIVATE).edit().putString("server", server).apply();
        clearHistoryAfterLoad = true;
        updateConnectionMessage();
        error.setVisibility(View.GONE);
        web.setVisibility(View.VISIBLE);
        web.loadUrl(address.launchUrl);
    }

    private void showConnectionSettings() {
        final Dialog dialog = new Dialog(this);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(20), dp(20), dp(20), dp(20));
        sheet.setBackground(LiquidGlass.surface(this, Color.argb(202, 24, 26, 33), 26, 0.95f, true));
        LiquidGlass.clipRounded(sheet, 26);

        TextView title = new TextView(this);
        title.setText("服务器地址"); title.setTextColor(INK); title.setTextSize(19);
        title.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        title.setPadding(dp(2), 0, 0, dp(8));
        sheet.addView(title);

        TextView hint = new TextView(this);
        hint.setText("推荐扫描电脑设置 → 手机访问中的二维码。\n也可以手动填写网址，手机和电脑需连接同一 Wi-Fi。\n例如：http://192.0.2.25:3081/");
        hint.setTextColor(MUTED); hint.setTextSize(13); hint.setLineSpacing(0, 1.2f);
        hint.setPadding(dp(2), 0, 0, dp(14));
        sheet.addView(hint);

        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        field.setText(server);
        field.setTextColor(INK);
        field.setHintTextColor(MUTED);
        field.setTextSize(14.5f);
        field.setSelectAllOnFocus(true);
        field.setPadding(dp(14), dp(12), dp(14), dp(12));
        field.setBackground(LiquidGlass.surface(this, Color.argb(130, 42, 46, 58), 14, 0.85f, false));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, -2);
        fp.bottomMargin = dp(14);
        sheet.addView(field, fp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);

        TextView cancel = secondaryButton("取消", v -> LiquidGlass.dismissSheet(dialog, sheet, null));
        TextView scan = secondaryButton("扫码", v -> LiquidGlass.dismissSheet(dialog, sheet, this::startScan));
        TextView save = primaryButton("保存并连接", v -> {
            try {
                ConnectionAddress address = ConnectionAddress.parse(field.getText().toString(), false);
                LiquidGlass.dismissSheet(dialog, sheet, () -> applyAddress(address));
            } catch (Exception ex) {
                field.setError("请输入有效地址，例如 http://192.0.2.25:3081/");
            }
        });

        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, dp(44), 1f);
        lp1.rightMargin = dp(8);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, dp(44), 1f);
        lp2.rightMargin = dp(8);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, dp(44), 1.4f);
        actions.addView(cancel, lp1);
        actions.addView(scan, lp2);
        actions.addView(save, lp3);
        sheet.addView(actions);

        dialog.setContentView(sheet);
        Window window = dialog.getWindow();
        LiquidGlass.applyWindowBlur(this, window, 24, 0.34f);
        if (window != null) {
            window.setWindowAnimations(0);
            window.setGravity(Gravity.CENTER);
            int width = Math.min(getResources().getDisplayMetrics().widthPixels - dp(28), dp(440));
            window.setLayout(width, -2);
            dialog.show();
            window.setLayout(width, -2);
        } else {
            dialog.show();
        }
        LiquidGlass.animateSheetEnter(sheet, null);
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    private void openExternal(Uri uri) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
        catch (ActivityNotFoundException ex) { Toast.makeText(this, "未找到可打开此链接的应用", Toast.LENGTH_SHORT).show(); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == 100 && upload != null) { upload.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data)); upload = null; }
        if (request == 200 && result == RESULT_OK && data != null) {
            try {
                String value = data.getStringExtra(ScanActivity.RESULT_ADDRESS);
                applyAddress(ConnectionAddress.parse(value, true));
                Toast.makeText(this, "若出现密码页，请输入电脑「手机访问」中显示的访问密码", Toast.LENGTH_LONG).show();
            } catch (Exception invalid) {
                Toast.makeText(this, "二维码地址无效，请重试或手动填写", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) { super.onSaveInstanceState(state); web.saveState(state); }
    @Override protected void onPause() { CookieManager.getInstance().flush(); web.onPause(); super.onPause(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }
    @Override public void onBackPressed() {
        if (web.getVisibility() != View.VISIBLE) {
            if (fullscreen) { setFullscreen(false); return; }
            super.onBackPressed();
            return;
        }
        web.evaluateJavascript(
            "(function(){return ((window.__dshPocketCloseSort&&window.__dshPocketCloseSort())||(window.__dshPocketCloseSidebar&&window.__dshPocketCloseSidebar()))?'1':'0';})()",
            val -> {
                if ("\"1\"".equals(val)) return;
                if (fullscreen) { setFullscreen(false); return; }
                if (web.canGoBack()) web.goBack();
                else if (!isTaskRoot() || !moveTaskToBack(false)) MainActivity.super.onBackPressed();
            }
        );
    }
}
