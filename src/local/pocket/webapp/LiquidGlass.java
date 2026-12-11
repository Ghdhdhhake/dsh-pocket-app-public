package local.pocket.webapp;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.*;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import java.util.List;

/**
 * Native Liquid Glass helper: dark translucent glass controls with directional
 * specular bevels (API 26+), real-time window blur (API 31+), rim-only AGSL
 * optical refraction/sheen (API 33+), and spring interaction motion.
 */
final class LiquidGlass {
    private static final Interpolator EASE_OUT_QUINT = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static final Interpolator SPRING_OUT = new OvershootInterpolator(1.08f);

    // Optical rim shader: refracts & illuminates only the outer glass bevel, leaving labels/icons crisp.
    private static final String RIM_SHADER =
        "uniform shader content;" +
        "uniform float2 resolution;" +
        "uniform float2 touch;" +
        "uniform float radius;" +
        "uniform float highlight;" +
        "half4 main(float2 coord) {" +
        "    float2 center = resolution * 0.5;" +
        "    float2 p = coord - center;" +
        "    float2 halfSize = max(center - float2(0.75), float2(1.0));" +
        "    float r = min(radius, min(halfSize.x, halfSize.y));" +
        "    float2 q = abs(p) - (halfSize - float2(r));" +
        "    float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;" +
        "    float rimBand = smoothstep(-6.0, -0.5, dist) * (1.0 - smoothstep(-0.5, 1.0, dist));" +
        "    float2 dir = normalize(p + float2(0.0001));" +
        "    float2 refractCoord = coord - dir * (rimBand * 1.55);" +
        "    half4 base = content.eval(refractCoord);" +
        "    half4 rSample = content.eval(refractCoord + dir * (rimBand * 0.6));" +
        "    half4 bSample = content.eval(refractCoord - dir * (rimBand * 0.6));" +
        "    half4 color = half4(rSample.r, base.g, bSample.b, base.a);" +
        "    float keyRim = clamp(0.58 - 0.58 * dot(dir, normalize(float2(0.62, 0.86))), 0.0, 1.0);" +
        "    float bounceRim = clamp(-0.2 + 0.45 * dot(dir, normalize(float2(0.62, 0.86))), 0.0, 1.0);" +
        "    float touchDist = length(coord - touch) / max(length(resolution), 1.0);" +
        "    float touchSheen = exp(-touchDist * 4.5) * 0.18 * highlight;" +
        "    color.rgb += half3(rimBand * (keyRim * 0.16 + bounceRim * 0.05 + touchSheen)) * color.a;" +
        "    return color;" +
        "}";

    private LiquidGlass() {}

    static Drawable surface(Context context, int fillColor, int cornerDp, float strokeDp, boolean topHighlight) {
        return new GlassDrawable(fillColor, dpF(context, cornerDp), dpF(context, strokeDp), topHighlight, 0x52FFFFFF, 0x26FFFFFF);
    }

    static Drawable interactiveSurface(Context context, int fillColor, int rippleColor, int cornerDp, float strokeDp) {
        Drawable base = surface(context, fillColor, cornerDp, strokeDp, true);
        Drawable mask = new GlassMaskDrawable(dpF(context, cornerDp));
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), base, mask);
    }

    static Drawable interactiveTintedSurface(Context context, int fillColor, int rimAccent, int rippleColor, int cornerDp, float strokeDp) {
        Drawable base = new GlassDrawable(fillColor, dpF(context, cornerDp), dpF(context, strokeDp), true, rimAccent, 0x30FFFFFF);
        Drawable mask = new GlassMaskDrawable(dpF(context, cornerDp));
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), base, mask);
    }

    static Drawable verticalDotsIcon(Context context, int color) {
        return new VerticalDotsDrawable(dp(context, 20), dpF(context, 1.6f), dpF(context, 4.8f), color);
    }

    static void clipRounded(View view, int cornerDp) {
        if (view == null) return;
        final float radius = dpF(view.getContext(), cornerDp);
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Math.min(radius, Math.min(v.getWidth(), v.getHeight()) * 0.5f));
            }
        });
        view.setClipToOutline(true);
    }

    static void applyWindowBlur(Context context, Window window, int blurDp, float dimAmount) {
        if (window == null) return;
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams params = window.getAttributes();
        params.dimAmount = dimAmount;
        if (Build.VERSION.SDK_INT >= 31) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            int blurPx = dp(context, blurDp);
            params.setBlurBehindRadius(blurPx);
            window.setBackgroundBlurRadius(blurPx);
        }
        window.setAttributes(params);
    }

    static void applyShaderEffect(View view, int cornerDp, float touchX, float touchY, float highlight) {
        if (Build.VERSION.SDK_INT < 33 || view == null) return;
        int w = view.getWidth();
        int h = view.getHeight();
        if (w <= 0 || h <= 0) return;
        try {
            RuntimeShader shader = new RuntimeShader(RIM_SHADER);
            shader.setFloatUniform("resolution", (float) w, (float) h);
            shader.setFloatUniform("touch", touchX, touchY);
            shader.setFloatUniform("radius", dpF(view.getContext(), cornerDp));
            shader.setFloatUniform("highlight", highlight);
            view.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"));
        } catch (RuntimeException ignored) {
            // Fall back cleanly to GlassDrawable if device shader compilation fails.
        }
    }

    static void bindInteractiveGlass(View view, int cornerDp) {
        if (view == null) return;
        clipRounded(view, cornerDp);
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) {
                applyShaderEffect(v, cornerDp, (r - l) * 0.25f, (b - t) * 0.2f, 0f);
            }
        });
    }

    static void setPressedState(View visualView, View shaderTarget, int cornerDp, float localX, float localY, boolean pressed) {
        if (visualView != null) {
            float targetScale = pressed ? 0.91f : 1.0f;
            visualView.animate().scaleX(targetScale).scaleY(targetScale)
                .setDuration(pressed ? 85 : 210)
                .setInterpolator(pressed ? EASE_OUT_QUINT : SPRING_OUT)
                .start();
        }
        if (shaderTarget != null) {
            applyShaderEffect(shaderTarget, cornerDp, localX, localY, pressed ? 1.0f : 0.0f);
        }
    }

    static void attachPressSpring(View view) {
        attachPressSpring(view, -1);
    }

    static void attachPressSpring(View view, int shaderCornerDp) {
        if (view == null) return;
        if (shaderCornerDp >= 0) bindInteractiveGlass(view, shaderCornerDp);
        view.setOnTouchListener((v, e) -> {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.965f).scaleY(0.965f).setDuration(85).setInterpolator(EASE_OUT_QUINT).start();
                if (shaderCornerDp >= 0) applyShaderEffect(v, shaderCornerDp, e.getX(), e.getY(), 1.0f);
            } else if (action == MotionEvent.ACTION_MOVE && shaderCornerDp >= 0) {
                applyShaderEffect(v, shaderCornerDp, e.getX(), e.getY(), 1.0f);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(200).setInterpolator(SPRING_OUT).start();
                if (shaderCornerDp >= 0) applyShaderEffect(v, shaderCornerDp, e.getX(), e.getY(), 0.0f);
            }
            return false;
        });
    }

    static void animateEnterFadeScale(View view, int delayMs) {
        if (view == null) return;
        view.setAlpha(0f);
        view.setScaleX(0.86f);
        view.setScaleY(0.86f);
        view.animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setStartDelay(delayMs)
            .setDuration(260)
            .setInterpolator(EASE_OUT_QUINT)
            .start();
    }

    static void animateSheetEnter(View sheet, List<View> items) {
        if (sheet == null) return;
        Context context = sheet.getContext();
        sheet.setAlpha(0f);
        sheet.setTranslationY(dpF(context, 42));
        sheet.setScaleX(0.96f);
        sheet.setScaleY(0.96f);
        sheet.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
            .setDuration(280)
            .setInterpolator(EASE_OUT_QUINT)
            .start();
        if (items == null) return;
        for (int i = 0; i < items.size(); i++) {
            View item = items.get(i);
            item.setAlpha(0f);
            item.setTranslationY(dpF(context, 12));
            item.animate().alpha(1f).translationY(0f)
                .setStartDelay(32L + i * 20L)
                .setDuration(230)
                .setInterpolator(EASE_OUT_QUINT)
                .start();
        }
    }

    static void dismissSheet(Dialog dialog, View sheet, Runnable afterDismiss) {
        if (dialog == null) return;
        if (sheet == null || !dialog.isShowing()) {
            dialog.dismiss();
            if (afterDismiss != null) afterDismiss.run();
            return;
        }
        sheet.animate().alpha(0f).translationY(dpF(sheet.getContext(), 28)).scaleX(0.97f).scaleY(0.97f)
            .setDuration(155)
            .setInterpolator(EASE_OUT_QUINT)
            .withEndAction(() -> {
                if (dialog.isShowing()) dialog.dismiss();
                if (afterDismiss != null) afterDismiss.run();
            })
            .start();
    }

    static void showGlassAlert(
        Context context,
        String titleText,
        String bodyText,
        String negativeLabel,
        Runnable onNegative,
        String positiveLabel,
        Runnable onPositive,
        Runnable onCancel
    ) {
        final Dialog dialog = new Dialog(context);
        android.widget.LinearLayout sheet = new android.widget.LinearLayout(context);
        sheet.setOrientation(android.widget.LinearLayout.VERTICAL);
        sheet.setPadding(dp(context, 20), dp(context, 20), dp(context, 20), dp(context, 18));
        sheet.setBackground(surface(context, Color.argb(214, 24, 26, 33), 26, 0.95f, true));
        clipRounded(sheet, 26);

        android.widget.TextView title = new android.widget.TextView(context);
        title.setText(titleText);
        title.setTextColor(Color.rgb(236, 240, 248));
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setPadding(dp(context, 2), 0, 0, dp(context, 8));
        sheet.addView(title);

        android.widget.TextView msg = new android.widget.TextView(context);
        msg.setText(bodyText);
        msg.setTextColor(Color.rgb(172, 182, 202));
        msg.setTextSize(13.5f);
        msg.setLineSpacing(0, 1.25f);
        msg.setPadding(dp(context, 2), 0, 0, dp(context, 16));
        sheet.addView(msg);

        android.widget.LinearLayout actions = new android.widget.LinearLayout(context);
        actions.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        if (negativeLabel != null) {
            android.widget.TextView neg = alertButton(context, negativeLabel, false,
                v -> dismissSheet(dialog, sheet, onNegative));
            android.widget.LinearLayout.LayoutParams np = new android.widget.LinearLayout.LayoutParams(0, dp(context, 44), 1f);
            np.rightMargin = dp(context, 8);
            actions.addView(neg, np);
        }
        android.widget.TextView pos = alertButton(context, positiveLabel, true,
            v -> dismissSheet(dialog, sheet, onPositive));
        actions.addView(pos, new android.widget.LinearLayout.LayoutParams(0, dp(context, 44), 1f));
        sheet.addView(actions);

        dialog.setContentView(sheet);
        if (onCancel != null) dialog.setOnCancelListener(d -> onCancel.run());
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                dismissSheet(dialog, sheet, onCancel);
                return true;
            }
            return false;
        });

        Window window = dialog.getWindow();
        applyWindowBlur(context, window, 24, 0.36f);
        if (window != null) {
            window.setWindowAnimations(0);
            window.setGravity(Gravity.CENTER);
            int width = Math.min(context.getResources().getDisplayMetrics().widthPixels - dp(context, 36), dp(context, 420));
            window.setLayout(width, -2);
            dialog.show();
            window.setLayout(width, -2);
        } else {
            dialog.show();
        }
        animateSheetEnter(sheet, null);
    }

    private static android.widget.TextView alertButton(Context context, String label, boolean primary, View.OnClickListener listener) {
        android.widget.TextView v = new android.widget.TextView(context);
        v.setText(label);
        v.setGravity(Gravity.CENTER);
        v.setTextSize(14);
        v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        v.setTextColor(primary ? Color.WHITE : Color.rgb(228, 234, 246));
        v.setBackground(interactiveSurface(
            context,
            primary ? Color.argb(228, 76, 112, 248) : Color.argb(145, 42, 46, 58),
            primary ? 0x33FFFFFF : 0x26FFFFFF,
            22,
            0.85f
        ));
        attachPressSpring(v, 22);
        v.setOnClickListener(listener);
        return v;
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static float dpF(Context context, float value) {
        return value * context.getResources().getDisplayMetrics().density;
    }

    private static final class VerticalDotsDrawable extends Drawable {
        private final int sizePx;
        private final float dotRadius;
        private final float step;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        VerticalDotsDrawable(int sizePx, float dotRadius, float step, int color) {
            this.sizePx = sizePx;
            this.dotRadius = dotRadius;
            this.step = step;
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override public int getIntrinsicWidth() { return sizePx; }
        @Override public int getIntrinsicHeight() { return sizePx; }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            canvas.drawCircle(cx, cy - step, dotRadius, paint);
            canvas.drawCircle(cx, cy, dotRadius, paint);
            canvas.drawCircle(cx, cy + step, dotRadius, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class GlassDrawable extends Drawable {
        private final float radius;
        private final float strokeWidth;
        private final boolean topHighlight;
        private final int rimStartColor;
        private final int rimEndColor;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF boundsF = new RectF();
        private final RectF strokeBoundsF = new RectF();

        GlassDrawable(int fillColor, float radius, float strokeWidth, boolean topHighlight, int rimStartColor, int rimEndColor) {
            this.radius = radius;
            this.strokeWidth = strokeWidth;
            this.topHighlight = topHighlight;
            this.rimStartColor = rimStartColor;
            this.rimEndColor = rimEndColor;
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(fillColor);
            sheenPaint.setStyle(Paint.Style.FILL);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(strokeWidth);
        }

        @Override protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            boundsF.set(bounds);
            float inset = strokeWidth * 0.5f;
            strokeBoundsF.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset);
            if (topHighlight) {
                sheenPaint.setShader(new LinearGradient(
                    boundsF.left, boundsF.top, boundsF.left, boundsF.bottom,
                    new int[] {0x14FFFFFF, 0x05FFFFFF, 0x00000000, 0x06FFFFFF},
                    new float[] {0f, 0.18f, 0.54f, 1f},
                    Shader.TileMode.CLAMP
                ));
            } else {
                sheenPaint.setShader(null);
                sheenPaint.setColor(Color.TRANSPARENT);
            }
            rimPaint.setShader(new LinearGradient(
                boundsF.left, boundsF.top, boundsF.right, boundsF.bottom,
                new int[] {rimStartColor, 0x1CFFFFFF, 0x0DFFFFFF, rimEndColor},
                new float[] {0f, 0.30f, 0.72f, 1f},
                Shader.TileMode.CLAMP
            ));
        }

        @Override public void draw(Canvas canvas) {
            if (boundsF.isEmpty()) return;
            float r = Math.min(radius, Math.min(boundsF.width(), boundsF.height()) * 0.5f);
            canvas.drawRoundRect(boundsF, r, r, fillPaint);
            if (topHighlight) canvas.drawRoundRect(boundsF, r, r, sheenPaint);
            if (strokeWidth > 0f) {
                float sr = Math.max(0f, r - strokeWidth * 0.5f);
                canvas.drawRoundRect(strokeBoundsF, sr, sr, rimPaint);
            }
        }

        @Override public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            sheenPaint.setAlpha(alpha);
            rimPaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            sheenPaint.setColorFilter(colorFilter);
            rimPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static final class GlassMaskDrawable extends Drawable {
        private final float radius;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF boundsF = new RectF();

        GlassMaskDrawable(float radius) {
            this.radius = radius;
            paint.setColor(Color.WHITE);
        }

        @Override protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            boundsF.set(bounds);
        }

        @Override public void draw(Canvas canvas) {
            float r = Math.min(radius, Math.min(boundsF.width(), boundsF.height()) * 0.5f);
            canvas.drawRoundRect(boundsF, r, r, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
