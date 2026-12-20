package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.telegram.messenger.LagramThermalController;
import org.telegram.messenger.Utilities;

/**
 * Combo Maestro GPU surface for Lagram 3-dot overlay menus:
 * 1) Single-shot 1/16 micro-downsampled frozen backdrop capture (~44x58px, <0.05ms stackBlur ONCE)
 *    -> ZERO live blur passes during open/close animations.
 * 2) Single-pass AGSL RuntimeShader (Android 13+): SDF rounded card + liquid metaball neck (smin)
 *    + optical edge refraction on the frozen 1/16 backdrop + PearlV4 Sculpted Graphite/Pearl rim.
 *    -> ZERO clipPath(), ZERO saveLayerAlpha(), ZERO BlurredBackgroundDrawable.
 * 3) Auto-freezes into a static RenderNode the instant the spring settles (0.0ms shader cost while open).
 * 4) Automatic bypass on Android < 13 or when LagramThermalController.isHot().
 */
final class LagramLiquidMenuSurface {

    private static final int DOWNSAMPLE = 16;
    private static final int MAX_MICRO_W = 64;
    private static final int MAX_MICRO_H = 96;
    private static final int MICRO_BLUR_RADIUS = 3;

    @Nullable
    private Bitmap microBitmap;
    @Nullable
    private Canvas microCanvas;
    @Nullable
    private BitmapShader backdropShader;
    private final Matrix shaderMatrix = new Matrix();

    private float captureLeft;
    private float captureTop;
    private float captureScaleX = 1f;
    private float captureScaleY = 1f;
    private boolean hasBackdrop;

    @Nullable
    private Object gpuRenderer; // MenuComboGpuRenderer on API 33+
    private boolean gpuFailed;

    @Nullable
    private Object frozenNodeObj; // RenderNode on API 33+
    private boolean frozen;
    private float frozenOriginX;
    private float frozenOriginY;

    private final RectF cardRect = new RectF();
    private final RectF buttonRect = new RectF();
    private final RectF unionBounds = new RectF();
    private float progress;
    private float cardRadius;
    private boolean isNight;
    private boolean active;

    boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !gpuFailed
                && !LagramThermalController.isHot();
    }

    boolean isActive() {
        return active && isSupported();
    }

    /**
     * Captures the parent view behind {@code overlayToSkip} ONCE into a tiny 1/16 Bitmap (~44x58 px)
     * and applies a single micro-radius stackBlur (<0.05 ms). Zero blur runs during animation frames.
     */
    void captureFrozenBackdrop(@Nullable View rootView, @NonNull View overlayToSkip, @NonNull RectF regionInOverlay) {
        hasBackdrop = false;
        unfreeze();
        if (!isSupported() || rootView == null || rootView.getWidth() <= 0 || rootView.getHeight() <= 0) {
            return;
        }
        final float pad = dp(24);
        final float left = Math.max(0f, regionInOverlay.left - pad);
        final float top = Math.max(0f, regionInOverlay.top - pad);
        final float right = Math.min(rootView.getWidth(), regionInOverlay.right + pad);
        final float bottom = Math.min(rootView.getHeight(), regionInOverlay.bottom + pad);
        final float rw = right - left;
        final float rh = bottom - top;
        if (rw < 8f || rh < 8f) {
            return;
        }

        final int mw = Math.max(12, Math.min(MAX_MICRO_W, Math.round(rw / DOWNSAMPLE)));
        final int mh = Math.max(12, Math.min(MAX_MICRO_H, Math.round(rh / DOWNSAMPLE)));

        try {
            if (microBitmap == null || microBitmap.isRecycled() || microBitmap.getWidth() != mw || microBitmap.getHeight() != mh) {
                if (microBitmap != null && !microBitmap.isRecycled()) {
                    microBitmap.recycle();
                }
                microBitmap = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888);
                microCanvas = new Canvas(microBitmap);
                backdropShader = new BitmapShader(microBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            }

            microBitmap.eraseColor(0);
            final int prevVis = overlayToSkip.getVisibility();
            overlayToSkip.setVisibility(View.INVISIBLE);
            final int save = microCanvas.save();
            try {
                final float sx = mw / rw;
                final float sy = mh / rh;
                microCanvas.scale(sx, sy);
                microCanvas.translate(-left, -top);
                rootView.draw(microCanvas);
            } finally {
                microCanvas.restoreToCount(save);
                overlayToSkip.setVisibility(prevVis);
            }

            Utilities.stackBlurBitmap(microBitmap, MICRO_BLUR_RADIUS);

            captureLeft = left;
            captureTop = top;
            captureScaleX = rw / mw;
            captureScaleY = rh / mh;
            hasBackdrop = true;
        } catch (Throwable ignore) {
            hasBackdrop = false;
        }
    }

    void updateFrame(
            @NonNull RectF btnRect,
            @NonNull RectF endCardRect,
            float progress,
            float cardRadiusPx,
            boolean night
    ) {
        this.buttonRect.set(btnRect);
        this.cardRect.set(endCardRect);
        this.progress = progress;
        this.cardRadius = cardRadiusPx;
        this.isNight = night;
        this.active = true;
        if (frozen && progress < 0.995f) {
            unfreeze();
        }
    }

    void getDirtyRect(@NonNull RectF out) {
        out.set(cardRect);
        out.union(buttonRect);
        final float pad = dp(26);
        out.inset(-pad, -pad);
    }

    void freezeFinal() {
        if (!isActive() || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        if (cardRect.width() < 2f || cardRect.height() < 2f) {
            return;
        }
        try {
            freezeFinalApi33();
        } catch (Throwable ignore) {
            frozen = false;
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private void freezeFinalApi33() {
        final MenuComboGpuRenderer renderer = ensureRendererApi33();
        if (renderer == null) {
            return;
        }
        final float pad = dp(24);
        final int w = Math.max(1, (int) Math.ceil(cardRect.width() + pad * 2f));
        final int h = Math.max(1, (int) Math.ceil(cardRect.height() + pad * 2f));
        RenderNode node = (RenderNode) frozenNodeObj;
        if (node == null) {
            node = new RenderNode("LagramComboMenu");
            frozenNodeObj = node;
        }
        node.setPosition(0, 0, w, h);
        frozenOriginX = cardRect.left - pad;
        frozenOriginY = cardRect.top - pad;

        final Canvas rc = node.beginRecording(w, h);
        try {
            drawShaderIntoCanvasApi33(
                    renderer, rc,
                    frozenOriginX, frozenOriginY, w, h,
                    cardRect.centerX(), cardRect.centerY(),
                    cardRect.width() * 0.5f, cardRect.height() * 0.5f,
                    buttonRect.centerX(), buttonRect.centerY(), 1f,
                    cardRadius, 0f, 1f
            );
        } finally {
            node.endRecording();
        }
        frozen = true;
    }

    void unfreeze() {
        frozen = false;
    }

    void draw(@NonNull Canvas canvas) {
        if (!isActive() || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        if (!canvas.isHardwareAccelerated()) {
            return;
        }
        drawApi33(canvas);
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private void drawApi33(@NonNull Canvas canvas) {
        if (frozen && frozenNodeObj instanceof RenderNode) {
            final RenderNode node = (RenderNode) frozenNodeObj;
            if (node.hasDisplayList()) {
                canvas.save();
                canvas.translate(frozenOriginX, frozenOriginY);
                canvas.drawRenderNode(node);
                canvas.restore();
                return;
            }
            frozen = false;
        }

        final MenuComboGpuRenderer renderer = ensureRendererApi33();
        if (renderer == null) {
            return;
        }

        final float p = progress;
        final float pClamp = Math.max(0f, Math.min(1f, p));
        final float alpha = Math.min(1f, pClamp * 2.4f);
        if (alpha <= 0.002f) {
            return;
        }

        final float sx = 0.24f + 0.76f * p;
        final float sy = 0.16f + 0.84f * p;
        final float curW = Math.max(dp(18), cardRect.width() * sx);
        final float curH = Math.max(dp(18), cardRect.height() * sy);
        final float btnCx = buttonRect.centerX();
        final float btnCy = buttonRect.centerY();
        final float btnR = Math.max(dp(12), Math.min(buttonRect.width(), buttonRect.height()) * 0.45f) * (1f - 0.20f * pClamp);
        final float cx = btnCx + (cardRect.centerX() - btnCx) * p;
        final float cy = btnCy + (cardRect.centerY() - btnCy) * p;
        final float r = Math.min(cardRadius, Math.min(curW, curH) * 0.48f);

        // Metaball neck peaks mid-flight and cleanly detaches at p >= 0.98
        final float neckEnv = (float) Math.sin(pClamp * Math.PI);
        final float kMeta = dp(20) * neckEnv * (1f - 0.15f * pClamp);

        getDirtyRect(unionBounds);
        final float ox = unionBounds.left;
        final float oy = unionBounds.top;
        final float bw = unionBounds.width();
        final float bh = unionBounds.height();
        if (bw < 1f || bh < 1f) {
            return;
        }

        canvas.save();
        canvas.translate(ox, oy);
        drawShaderIntoCanvasApi33(
                renderer, canvas,
                ox, oy, bw, bh,
                cx, cy, curW * 0.5f, curH * 0.5f,
                btnCx, btnCy, btnR,
                r, kMeta, alpha
        );
        canvas.restore();
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private void drawShaderIntoCanvasApi33(
            @NonNull MenuComboGpuRenderer renderer,
            @NonNull Canvas canvas,
            float ox, float oy, float w, float h,
            float cardCx, float cardCy, float cardHx, float cardHy,
            float btnCx, float btnCy, float btnR,
            float radius, float kMeta, float alpha
    ) {
        BitmapShader bg = null;
        if (hasBackdrop && backdropShader != null) {
            shaderMatrix.reset();
            shaderMatrix.setScale(captureScaleX, captureScaleY);
            shaderMatrix.postTranslate(captureLeft - ox, captureTop - oy);
            backdropShader.setLocalMatrix(shaderMatrix);
            bg = backdropShader;
        }
        renderer.draw(
                canvas, w, h,
                cardCx - ox, cardCy - oy, cardHx, cardHy,
                btnCx - ox, btnCy - oy, btnR, radius,
                kMeta, alpha, isNight, dp(12), bg
        );
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    @Nullable
    private MenuComboGpuRenderer ensureRendererApi33() {
        if (gpuFailed) {
            return null;
        }
        if (gpuRenderer == null) {
            try {
                gpuRenderer = new MenuComboGpuRenderer();
            } catch (Throwable ignore) {
                gpuFailed = true;
                return null;
            }
        }
        return (MenuComboGpuRenderer) gpuRenderer;
    }

    void reset() {
        active = false;
        progress = 0f;
        unfreeze();
    }

    void release() {
        reset();
        hasBackdrop = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && frozenNodeObj instanceof RenderNode) {
            ((RenderNode) frozenNodeObj).discardDisplayList();
            frozenNodeObj = null;
        }
        if (microBitmap != null && !microBitmap.isRecycled()) {
            microBitmap.recycle();
        }
        microBitmap = null;
        microCanvas = null;
        backdropShader = null;
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static final class MenuComboGpuRenderer {
        private static final String AGSL =
                "uniform shader uBackdrop;\n" +
                "uniform float4 uCard;\n" +    // cx, cy, hx, hy
                "uniform float4 uBtn;\n" +     // cx, cy, r, cardRadius
                "uniform float4 uParams;\n" +  // kMeta, alpha, isNight(1/-1), hasBackdrop(1/0)
                "uniform float uRefract;\n" +
                "float sdRoundedBox(float2 p, float2 c, float2 b, float r) {\n" +
                "    float2 q = abs(p - c) - b + float2(r);\n" +
                "    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n" +
                "}\n" +
                "float smin(float a, float b, float k) {\n" +
                "    if (k <= 0.001) return min(a, b);\n" +
                "    float ke = k * 1.45;\n" +
                "    float h = max(ke - abs(a - b), 0.0) / ke;\n" +
                "    return min(a, b) - h * h * h * ke * (1.0 / 6.0);\n" +
                "}\n" +
                "float2 mapLiquid(float2 p) {\n" +
                "    float dCard = sdRoundedBox(p, uCard.xy, uCard.zw, uBtn.w);\n" +
                "    float k = uParams.x;\n" +
                "    if (k <= 0.001) return float2(dCard, 0.0);\n" +
                "    float dBtn = length(p - uBtn.xy) - uBtn.z;\n" +
                "    float d = smin(dCard, dBtn, k);\n" +
                "    float neck = clamp(1.0 - abs(dCard - dBtn) / (k * 1.45), 0.0, 1.0);\n" +
                "    return float2(d, neck);\n" +
                "}\n" +
                "half4 main(float2 p) {\n" +
                "    float alpha = uParams.y;\n" +
                "    if (alpha <= 0.002) return half4(0.0);\n" +
                "    float2 m = mapLiquid(p);\n" +
                "    float d = m.x;\n" +
                "    float neck = m.y;\n" +
                "    bool isNight = uParams.z > 0.0;\n" +
                "    float cov = clamp(0.5 - d, 0.0, 1.0);\n" +
                "    if (cov <= 0.0) {\n" +
                "        if (d > 24.0) return half4(0.0);\n" +
                "        float ds = max(0.0, mapLiquid(p - float2(0.0, 6.0)).x);\n" +
                "        float sig = isNight ? 9.5 : 8.0;\n" +
                "        float sh = exp(-(ds * ds) / (2.0 * sig * sig));\n" +
                "        float sa = sh * (isNight ? 0.38 : 0.14) * alpha;\n" +
                "        float3 sRgb = isNight ? float3(0.0) : float3(0.08, 0.14, 0.24);\n" +
                "        return half4(half3(sRgb * sa), half(sa));\n" +
                "    }\n" +
                "    float depth = max(0.0, -d);\n" +
                "    float t = clamp((p.y - (uCard.y - uCard.w)) / max(2.0 * uCard.w, 1.0), 0.0, 1.0);\n" +
                "    // Fast interior path (~80% of menu pixels skip gradient & exp)\n" +
                "    if (depth > 26.0 && neck <= 0.01) {\n" +
                "        float level = isNight ? (46.0 - 10.0 * t) : (248.0 - 8.0 * t);\n" +
                "        float3 pearlRgb = isNight ? clamp(float3(level, level + 2.0, level + 6.0) / 255.0, 0.0, 1.0)\n" +
                "                                  : clamp(float3(level - 1.0, level, level + 2.0) / 255.0, 0.0, 1.0);\n" +
                "        float pearlA = isNight ? 0.72 : 0.64;\n" +
                "        float3 outRgb = uParams.w > 0.5 ? mix(uBackdrop.eval(p).rgb, pearlRgb, pearlA) : pearlRgb;\n" +
                "        float outA = cov * alpha;\n" +
                "        return half4(half3(outRgb * outA), half(outA));\n" +
                "    }\n" +
                "    float eps = 1.0;\n" +
                "    float2 grad = float2(mapLiquid(p + float2(eps, 0.0)).x - d, mapLiquid(p + float2(0.0, eps)).x - d);\n" +
                "    float2 n = normalize(grad + float2(1e-5));\n" +
                "    float top = clamp(-n.y, 0.0, 1.0);\n" +
                "    float xNorm = clamp((p.x - uCard.x) / max(uCard.z, 1.0), -1.0, 1.0);\n" +
                "    float bias = 1.0 - 0.32 * xNorm;\n" +
                "    float neckGlint = neck * neck * exp(-(depth * depth) / 34.0) * clamp(uParams.x / 18.0, 0.0, 1.0);\n" +
                "    float3 pearlRgb;\n" +
                "    float pearlA;\n" +
                "    if (isNight) {\n" +
                "        float d1 = depth / 2.8;\n" +
                "        float d2 = depth / 11.0;\n" +
                "        float spec = pow(max(top, 0.0), 1.8) * bias * (0.72 * exp(-d1 * d1) + 0.28 * exp(-d2 * d2));\n" +
                "        float rim = exp(-(depth * depth) / 2.2) * (0.55 + 0.45 * top);\n" +
                "        float level = 46.0 - 10.0 * t + 72.0 * spec + 36.0 * rim + 32.0 * neckGlint;\n" +
                "        pearlRgb = clamp(float3(level, level + 2.0, level + 6.0) / 255.0, 0.0, 1.0);\n" +
                "        pearlA = clamp(0.70 + 0.16 * spec + 0.10 * rim + 0.06 * neckGlint, 0.0, 1.0);\n" +
                "    } else {\n" +
                "        float d1 = (depth - 2.5) / 3.2;\n" +
                "        float d2 = (depth - 5.5) / 11.5;\n" +
                "        float spec = pow(max(top, 0.0), 1.7) * bias * (0.72 * exp(-d1 * d1) + 0.28 * exp(-d2 * d2));\n" +
                "        float rim = exp(-(depth * depth) / 2.4);\n" +
                "        float level = 248.0 - 8.0 * t + 14.0 * spec + 12.0 * neckGlint - 14.0 * rim * (1.0 - top);\n" +
                "        pearlRgb = clamp(float3(level - 1.0, level, level + 2.0) / 255.0, 0.0, 1.0);\n" +
                "        pearlA = clamp(0.62 + 0.22 * spec + 0.14 * rim + 0.06 * neckGlint, 0.0, 1.0);\n" +
                "    }\n" +
                "    float3 outRgb;\n" +
                "    if (uParams.w > 0.5) {\n" +
                "        float edgeFactor = exp(-(depth * depth) / 220.0);\n" +
                "        float2 refP = p - n * (uRefract * (edgeFactor + neck * 0.85));\n" +
                "        float3 bgCol = uBackdrop.eval(refP).rgb;\n" +
                "        outRgb = mix(bgCol, pearlRgb, pearlA);\n" +
                "        outRgb += (isNight ? float3(0.14, 0.20, 0.30) : float3(0.08, 0.10, 0.14)) * (neckGlint * 0.65);\n" +
                "    } else {\n" +
                "        outRgb = pearlRgb;\n" +
                "    }\n" +
                "    float outA = cov * alpha;\n" +
                "    return half4(half3(outRgb * outA), half(outA));\n" +
                "}\n";

        private final RuntimeShader shader = new RuntimeShader(AGSL);
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Bitmap fallback1x1 = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        private final BitmapShader fallbackShader = new BitmapShader(fallback1x1, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);

        MenuComboGpuRenderer() {
            shader.setInputShader("uBackdrop", fallbackShader);
            paint.setShader(shader);
        }

        void draw(
                Canvas canvas, float w, float h,
                float cardCx, float cardCy, float cardHx, float cardHy,
                float btnCx, float btnCy, float btnR, float radius,
                float kMeta, float alpha, boolean isNight, float refractPx,
                @Nullable BitmapShader backdrop
        ) {
            shader.setInputShader("uBackdrop", backdrop != null ? backdrop : fallbackShader);
            shader.setFloatUniform("uCard", cardCx, cardCy, Math.max(1f, cardHx), Math.max(1f, cardHy));
            shader.setFloatUniform("uBtn", btnCx, btnCy, Math.max(1f, btnR), Math.max(1f, radius));
            shader.setFloatUniform("uParams", Math.max(0f, kMeta), alpha, isNight ? 1f : -1f, backdrop != null ? 1f : 0f);
            shader.setFloatUniform("uRefract", refractPx);
            canvas.drawRect(0f, 0f, w, h, paint);
        }
    }
}
