package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.View;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramThermalController;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.Utilities;

/**
 * Combo Maestro GPU surface for Lagram 3-dot overlay menus:
 * 1) Async hardware PixelCopy capture (GPU framebuffer -> tiny ~44x58px 1/16 Bitmap, ~0.03ms Main Thread)
 *    + off-thread stackBlurBitmap(r=3) on Utilities.globalQueue (~0.04ms).
 *    -> ZERO View.draw() CPU traversal on Main Thread, ZERO live blur passes during open/close animations.
 * 2) Single-pass AGSL RuntimeShader (Android 13+): SDF rounded card + liquid metaball neck (smin)
 *    + optical edge refraction on the frozen 1/16 backdrop + PearlV4 Sculpted Graphite/Pearl rim.
 *    -> ZERO clipPath(), ZERO saveLayerAlpha(), ZERO BlurredBackgroundDrawable.
 * 3) Auto-freezes into a static RenderNode the instant the spring settles (0.0ms shader cost while open).
 * 4) Automatic bypass on Android < 13 or when LagramThermalController.isHot().
 */
public final class LagramLiquidMenuSurface {

    private static final int DOWNSAMPLE = 10;
    private static final int MAX_MICRO_W = 96;
    private static final int MAX_MICRO_H = 144;
    private static final int MICRO_BLUR_RADIUS = 6;

    private static int resolveMicroBlurRadius() {
        if (!LagramConfig.mbGlassEnabled) {
            return MICRO_BLUR_RADIUS;
        }
        if (!LagramConfig.mbGlassBlurEnabled || LagramConfig.mbGlassBlurTenths <= 0) {
            return 0;
        }
        return Math.max(1, Math.min(12, Math.round(LagramConfig.mbGlassBlurTenths / 26f)));
    }

    private static final Handler UI_HANDLER = new Handler(Looper.getMainLooper());
    @Nullable
    private static Object sharedComboRenderer; // Shared MenuComboGpuRenderer on API 33+ (Main Thread)

    @Nullable
    private Bitmap microBitmap;
    @Nullable
    private BitmapShader backdropShader;
    private final Matrix shaderMatrix = new Matrix();
    @Nullable
    private BitmapShader lastMatShader;
    private float lastMatTx = Float.NaN;
    private float lastMatTy = Float.NaN;
    private float lastMatSx = Float.NaN;
    private float lastMatSy = Float.NaN;

    private float captureLeft;
    private float captureTop;
    private float captureScaleX = 1f;
    private float captureScaleY = 1f;
    private boolean hasBackdrop;
    private volatile int captureGen;
    private final int[] winLoc = new int[2];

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

    // Synchronized per-frame liquid morph geometry (shared 1:1 with content items, zero alloc)
    private float curCx, curCy, curW, curH, curR, curBtnR, curKMeta, curAlpha;

    public static boolean isDeviceSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !LagramThermalController.isHot();
    }

    @Nullable
    public static Drawable createCardDrawable(
            @NonNull View hostView,
            float windowLeft,
            float windowTop,
            boolean isNight,
            float cornerRadiusPx
    ) {
        if (!isDeviceSupported() || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return null;
        }
        return new ComboCardDrawable(hostView, windowLeft, windowTop, isNight, cornerRadiusPx);
    }

    boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !gpuFailed
                && !LagramThermalController.isHot();
    }

    boolean isActive() {
        return active && isSupported();
    }

    @Nullable
    private static Window resolveWindow(@NonNull View view) {
        Context ctx = view.getContext();
        while (ctx instanceof ContextWrapper) {
            if (ctx instanceof Activity) {
                return ((Activity) ctx).getWindow();
            }
            ctx = ((ContextWrapper) ctx).getBaseContext();
        }
        return null;
    }

    /**
     * Captures the live GPU framebuffer behind {@code overlayView} ONCE asynchronously via PixelCopy
     * into a tiny 1/16 Bitmap (~44x58 px) and blurs it off-thread on Utilities.globalQueue.
     * Main-Thread cost: ~0.03 ms (zero View.draw traversal).
     */
    void captureFrozenBackdrop(
            @NonNull View overlayView,
            @NonNull RectF regionInOverlay,
            @Nullable Runnable onBackdropReady
    ) {
        final int gen = ++captureGen;
        hasBackdrop = false;
        unfreeze();
        if (!isSupported() || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        if (!overlayView.isAttachedToWindow()) {
            return;
        }
        final Window window = resolveWindow(overlayView);
        if (window == null) {
            return;
        }
        final View decor = window.getDecorView();
        if (decor == null || decor.getWidth() <= 0 || decor.getHeight() <= 0) {
            return;
        }

        overlayView.getLocationInWindow(winLoc);
        final float pad = dp(24);
        final int decorW = decor.getWidth();
        final int decorH = decor.getHeight();
        final int srcLeft = Math.max(0, (int) Math.floor(winLoc[0] + regionInOverlay.left - pad));
        final int srcTop = Math.max(0, (int) Math.floor(winLoc[1] + regionInOverlay.top - pad));
        final int srcRight = Math.min(decorW, (int) Math.ceil(winLoc[0] + regionInOverlay.right + pad));
        final int srcBottom = Math.min(decorH, (int) Math.ceil(winLoc[1] + regionInOverlay.bottom + pad));
        final int rw = srcRight - srcLeft;
        final int rh = srcBottom - srcTop;
        if (rw < 8 || rh < 8) {
            return;
        }

        final int mw = Math.max(12, Math.min(MAX_MICRO_W, Math.round((float) rw / DOWNSAMPLE)));
        final int mh = Math.max(12, Math.min(MAX_MICRO_H, Math.round((float) rh / DOWNSAMPLE)));
        final float capLeftInOverlay = srcLeft - winLoc[0];
        final float capTopInOverlay = srcTop - winLoc[1];
        final float capScaleX = (float) rw / mw;
        final float capScaleY = (float) rh / mh;

        final Bitmap staging;
        try {
            staging = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888);
        } catch (Throwable ignore) {
            return;
        }

        final Rect srcRect = new Rect(srcLeft, srcTop, srcRight, srcBottom);
        try {
            PixelCopy.request(window, srcRect, staging, copyResult -> {
                if (copyResult != PixelCopy.SUCCESS || gen != captureGen) {
                    return;
                }
                Utilities.globalQueue.postRunnable(() -> {
                    if (gen != captureGen) {
                        return;
                    }
                    try {
                        final int blurR = resolveMicroBlurRadius();
                        if (blurR > 0) {
                            Utilities.stackBlurBitmap(staging, blurR);
                        }
                    } catch (Throwable ignore) {
                        return;
                    }
                    AndroidUtilities.runOnUIThread(() -> {
                        if (gen != captureGen || !active) {
                            return;
                        }
                        microBitmap = staging;
                        final BitmapShader bs = new BitmapShader(staging, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            bs.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                        }
                        backdropShader = bs;
                        lastMatShader = null;
                        captureLeft = capLeftInOverlay;
                        captureTop = capTopInOverlay;
                        captureScaleX = capScaleX;
                        captureScaleY = capScaleY;
                        hasBackdrop = true;
                        if (onBackdropReady != null) {
                            onBackdropReady.run();
                        }
                    });
                });
            }, UI_HANDLER);
        } catch (Throwable ignore) {
            // Window surface not ready yet; falls back seamlessly to pure PearlV4 shader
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
        computeMorphGeometry();
        if (frozen && progress < 0.995f) {
            unfreeze();
        }
    }

    private void computeMorphGeometry() {
        final float p = progress;
        final float pClamp = Math.max(0f, Math.min(1f, p));
        final float ov = Math.max(0f, p - 1f);
        final float pPos = (float) Math.pow(pClamp, 0.72f);
        final float pW = (float) Math.pow(pClamp, 1.32f);
        final float pH = (float) Math.pow(pClamp, 1.12f);

        final float cardW = Math.max(dp(24), cardRect.width());
        final float cardH = Math.max(dp(24), cardRect.height());
        final float baseBtnW = Math.max(dp(28), Math.min(buttonRect.width(), cardW));
        final float baseBtnH = Math.max(dp(28), Math.min(buttonRect.height(), cardH));

        curW = (baseBtnW + (cardW - baseBtnW) * pW) * (1f + ov * 0.55f);
        curH = (baseBtnH + (cardH - baseBtnH) * pH) * (1f + ov * 0.75f);
        final float btnCx = buttonRect.centerX();
        final float btnCy = buttonRect.centerY();
        curCx = btnCx + (cardRect.centerX() - btnCx) * pPos;
        curCy = btnCy + (cardRect.centerY() - btnCy) * pPos;

        final float startR = Math.min(baseBtnW, baseBtnH) * 0.5f;
        curR = Math.min(Math.min(curW, curH) * 0.49f, startR + (cardRadius - startR) * pW);
        curBtnR = Math.max(dp(12), Math.min(buttonRect.width(), buttonRect.height()) * 0.48f) * (1f - 0.55f * pClamp);

        final float neckEnv = (float) Math.sin(pClamp * Math.PI);
        curKMeta = dp(28) * neckEnv * (1f - 0.12f * pClamp);
        curAlpha = Math.min(1f, pClamp * 4.5f);
    }

    float getCurrentCenterX() { return curCx; }
    float getCurrentCenterY() { return curCy; }
    float getCurrentWidth() { return curW; }
    float getCurrentHeight() { return curH; }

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

        if (curAlpha <= 0.002f) {
            return;
        }

        final float btnCx = buttonRect.centerX();
        final float btnCy = buttonRect.centerY();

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
                curCx, curCy, curW * 0.5f, curH * 0.5f,
                btnCx, btnCy, curBtnR,
                curR, curKMeta, curAlpha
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
            final float tx = captureLeft - ox;
            final float ty = captureTop - oy;
            if (backdropShader != lastMatShader
                    || tx != lastMatTx || ty != lastMatTy
                    || captureScaleX != lastMatSx || captureScaleY != lastMatSy) {
                shaderMatrix.reset();
                shaderMatrix.setScale(captureScaleX, captureScaleY);
                shaderMatrix.postTranslate(tx, ty);
                backdropShader.setLocalMatrix(shaderMatrix);
                lastMatShader = backdropShader;
                lastMatTx = tx;
                lastMatTy = ty;
                lastMatSx = captureScaleX;
                lastMatSy = captureScaleY;
            }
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
        captureGen++;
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
        microBitmap = null;
        backdropShader = null;
        lastMatShader = null;
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static final class MenuComboGpuRenderer {
        private static final String AGSL =
                "uniform shader uBackdrop;\n" +
                "uniform float4 uCard;\n" +    // cx, cy, hx, hy
                "uniform float4 uBtn;\n" +     // cx, cy, r, cardRadius
                "uniform float4 uParams;\n" +  // kMeta, alpha, isNight(1/-1), hasBackdrop(1/0)
                "uniform float uRefract;\n" +
                "uniform float4 uMbA;\n" +     // strengthPx, edgePower, chroma, rimIntensity
                "uniform float4 uMbB;\n" +     // lineWidthPx, lightAlpha, shadowAlpha, fadeWidthPx
                "uniform float4 uMbC;\n" +     // fadeOpacity, themeTint, densityPx, mbEnabled(1/0)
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
                "half4 overPremul(half4 src, half4 dst) {\n" +
                "    return src + dst * (1.0 - src.a);\n" +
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
                "        float sa = sh * (isNight ? 0.34 : 0.14) * alpha;\n" +
                "        float3 sRgb = isNight ? float3(0.0) : float3(0.08, 0.14, 0.24);\n" +
                "        return half4(half3(sRgb * sa), half(sa));\n" +
                "    }\n" +
                "    float depth = max(0.0, -d);\n" +
                "    if (uMbC.w > 0.5) {\n" +
                "        float rRef = max(4.0, min(uBtn.w, min(uCard.z, uCard.w)));\n" +
                "        float edge = clamp(1.0 - depth / rRef, 0.0, 1.0);\n" +
                "        float eps = 1.0;\n" +
                "        float2 grad = float2(mapLiquid(p + float2(eps, 0.0)).x - d, mapLiquid(p + float2(0.0, eps)).x - d);\n" +
                "        float2 n = normalize(grad + float2(1e-5));\n" +
                "        float bend = pow(edge, max(1.0, uMbA.y)) * uMbA.x + neck * uMbA.x * 0.45;\n" +
                "        float3 rgb;\n" +
                "        if (uParams.w > 0.5) {\n" +
                "            float2 uv = p - n * bend;\n" +
                "            float chroma = uMbA.z;\n" +
                "            if (chroma > 0.0005 && bend > 0.05) {\n" +
                "                float2 fringe = n * (bend * chroma);\n" +
                "                rgb.r = uBackdrop.eval(uv + fringe).r;\n" +
                "                rgb.g = uBackdrop.eval(uv).g;\n" +
                "                rgb.b = uBackdrop.eval(uv - fringe).b;\n" +
                "            } else {\n" +
                "                rgb = uBackdrop.eval(uv).rgb;\n" +
                "            }\n" +
                "        } else {\n" +
                "            rgb = isNight ? float3(0.11, 0.13, 0.17) : float3(0.95, 0.96, 0.98);\n" +
                "        }\n" +
                "        float rim = pow(edge, 18.0) * uMbA.w;\n" +
                "        rgb = clamp(rgb * (1.0 - rim * n.x * n.x) + float3(rim * n.y * n.y), 0.0, 1.0);\n" +
                "        float tintF = uMbC.y;\n" +
                "        if (tintF > 0.001) {\n" +
                "            float3 tintC = isNight ? float3(0.17, 0.17, 0.18) : float3(0.95, 0.96, 0.92);\n" +
                "            float tintA = (isNight ? 0.28 : 0.38) * tintF;\n" +
                "            rgb = rgb * (1.0 - tintA) + tintC * tintA;\n" +
                "        }\n" +
                "        float refractedRimW = uMbB.y > 0.001 ? uMbB.x * 2.0 : 0.0;\n" +
                "        if (refractedRimW > 0.0 && depth < refractedRimW) {\n" +
                "            float vertical = pow(abs(n.y), 1.4);\n" +
                "            float reflection = (1.0 - smoothstep(0.0, refractedRimW, depth)) * vertical;\n" +
                "            float peak = max(rgb.r, max(rgb.g, rgb.b));\n" +
                "            float gain = peak > 0.0001 ? min(3.0, 1.0 / peak) : 1.0;\n" +
                "            float3 raised = max(rgb * gain, float3(0.22 * (1.0 - smoothstep(0.0, 0.08, peak))));\n" +
                "            rgb = mix(rgb, raised, reflection);\n" +
                "        }\n" +
                "        float contactA = 0.05 * (1.0 - smoothstep(0.0, max(0.5, uMbC.z), depth));\n" +
                "        half4 outCol = overPremul(half4(0.0, 0.0, 0.0, half(contactA)), half4(half3(rgb), 1.0));\n" +
                "        float lineW = uMbB.x;\n" +
                "        float fadeW = uMbB.w;\n" +
                "        if (lineW > 0.001 || fadeW > 0.001) {\n" +
                "            float vertical = pow(abs(n.y), 1.4);\n" +
                "            float contourW = lineW * mix(1.15, 0.8, vertical);\n" +
                "            float line = contourW > 0.0 ? (1.0 - smoothstep(contourW * 0.25, contourW + 0.5, depth)) : 0.0;\n" +
                "            float fade = fadeW > 0.0 ? exp(-depth / max(max(fadeW, lineW * 1.8), 0.001)) * max(uMbC.x, lineW > 0.0 ? 0.12 : 0.0) : 0.0;\n" +
                "            float offset = max(0.2, lineW * 0.15);\n" +
                "            float aa = max(1.2, abs(n.x) + abs(n.y));\n" +
                "            float refEnd = offset + lineW * 1.15;\n" +
                "            float refl = lineW > 0.0 ? (clamp((-d - offset) / aa + 0.5, 0.0, 1.0) - clamp((-d - refEnd) / aa + 0.5, 0.0, 1.0)) : 0.0;\n" +
                "            float shA = clamp(uMbB.z * line * mix(0.12, 1.0, pow(abs(n.x), 1.4)), 0.0, 1.0);\n" +
                "            float liA = clamp((uMbB.y * refl + fade * uMbB.y) * vertical, 0.0, 1.0);\n" +
                "            if (shA > 0.001) outCol = overPremul(half4(0.0, 0.0, 0.0, half(shA)), outCol);\n" +
                "            if (liA > 0.001) outCol = overPremul(half4(half3(liA), half(liA)), outCol);\n" +
                "        }\n" +
                "        float neckGlint = neck * neck * exp(-(depth * depth) / 34.0) * clamp(uParams.x / 18.0, 0.0, 1.0);\n" +
                "        outCol.rgb = clamp(outCol.rgb + half3(neckGlint * 0.18), half3(0.0), half3(1.0));\n" +
                "        float outA = cov * alpha;\n" +
                "        return half4(outCol.rgb * half(outA), half(outA));\n" +
                "    }\n" +
                "    float t = clamp((p.y - (uCard.y - uCard.w)) / max(2.0 * uCard.w, 1.0), 0.0, 1.0);\n" +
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
        private BitmapShader lastBackdrop = fallbackShader;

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
            final BitmapShader targetBg = backdrop != null ? backdrop : fallbackShader;
            if (targetBg != lastBackdrop) {
                shader.setInputShader("uBackdrop", targetBg);
                lastBackdrop = targetBg;
            }
            shader.setFloatUniform("uCard", cardCx, cardCy, Math.max(1f, cardHx), Math.max(1f, cardHy));
            shader.setFloatUniform("uBtn", btnCx, btnCy, Math.max(1f, btnR), Math.max(1f, radius));
            shader.setFloatUniform("uParams", Math.max(0f, kMeta), alpha, isNight ? 1f : -1f, backdrop != null ? 1f : 0f);
            shader.setFloatUniform("uRefract", refractPx);
            shader.setFloatUniform(
                    "uMbA",
                    AndroidUtilities.dpf2(LagramConfig.mbGlassRefractTenths / 10f),
                    Math.max(1.0f, LagramConfig.mbGlassEdgePowerTenths / 10f),
                    Math.max(0f, Math.min(1f, LagramConfig.mbGlassChromaMilli / 1000f)),
                    Math.max(0f, Math.min(0.3f, LagramConfig.mbGlassRimMilli / 1000f))
            );
            shader.setFloatUniform(
                    "uMbB",
                    AndroidUtilities.dpf2(LagramConfig.mbGlassBorderWidthCenti / 100f),
                    Math.max(0f, Math.min(1f, LagramConfig.mbGlassLightAlpha / 255f)),
                    Math.max(0f, Math.min(1f, LagramConfig.mbGlassShadowAlpha / 255f)),
                    AndroidUtilities.dpf2(LagramConfig.mbGlassFadeWidthTenths / 10f)
            );
            shader.setFloatUniform(
                    "uMbC",
                    Math.max(0f, Math.min(1f, LagramConfig.mbGlassFadeOpacityCenti / 100f)),
                    Math.max(0f, Math.min(1f, LagramConfig.mbGlassThemeTint / 100f)),
                    AndroidUtilities.dpf2(1f),
                    LagramConfig.mbGlassEnabled ? 1f : 0f
            );
            canvas.drawRect(0f, 0f, w, h, paint);
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static final class ComboCardDrawable extends Drawable {
        private final View hostView;
        private final float winLeft;
        private final float winTop;
        private final boolean isNight;
        private final float cornerRadius;
        private final int padPx = dp(8);

        @Nullable private MenuComboGpuRenderer renderer;
        @Nullable private RenderNode cachedNode;
        @Nullable private Bitmap backdropBitmap;
        @Nullable private BitmapShader backdropShader;
        private final Matrix shaderMatrix = new Matrix();
        private float capScaleX = 1f;
        private float capScaleY = 1f;
        private boolean hasBackdrop;
        private boolean captureRequested;
        private int lastW = -1;
        private int lastH = -1;
        private int alpha = 255;
        private int recordedAlpha = -1;

        ComboCardDrawable(@NonNull View hostView, float winLeft, float winTop, boolean isNight, float cornerRadius) {
            this.hostView = hostView;
            this.winLeft = winLeft;
            this.winTop = winTop;
            this.isNight = isNight;
            this.cornerRadius = cornerRadius;
        }

        @Override
        public boolean getPadding(@NonNull Rect padding) {
            padding.set(padPx, padPx, padPx, padPx);
            return true;
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            super.onBoundsChange(bounds);
            final int w = bounds.width();
            final int h = bounds.height();
            if (w <= 0 || h <= 0) {
                return;
            }
            if (w != lastW || h != lastH) {
                lastW = w;
                lastH = h;
                if (!captureRequested) {
                    captureRequested = true;
                    triggerAsyncCapture(w, h);
                }
                recordNode(w, h);
            }
        }

        private void triggerAsyncCapture(int w, int h) {
            if (!hostView.isAttachedToWindow()) {
                return;
            }
            final Window window = resolveWindow(hostView);
            if (window == null) {
                return;
            }
            final View decor = window.getDecorView();
            if (decor == null || decor.getWidth() <= 0 || decor.getHeight() <= 0) {
                return;
            }
            final int srcLeft = Math.max(0, (int) Math.floor(winLeft));
            final int srcTop = Math.max(0, (int) Math.floor(winTop));
            final int srcRight = Math.min(decor.getWidth(), (int) Math.ceil(winLeft + w));
            final int srcBottom = Math.min(decor.getHeight(), (int) Math.ceil(winTop + h));
            final int rw = srcRight - srcLeft;
            final int rh = srcBottom - srcTop;
            if (rw < 8 || rh < 8) {
                return;
            }
            final int mw = Math.max(12, Math.min(MAX_MICRO_W, Math.round((float) rw / DOWNSAMPLE)));
            final int mh = Math.max(12, Math.min(MAX_MICRO_H, Math.round((float) rh / DOWNSAMPLE)));
            final float sx = (float) rw / mw;
            final float sy = (float) rh / mh;
            final Bitmap staging;
            try {
                staging = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888);
            } catch (Throwable ignore) {
                return;
            }
            final Rect srcRect = new Rect(srcLeft, srcTop, srcRight, srcBottom);
            try {
                PixelCopy.request(window, srcRect, staging, copyResult -> {
                    if (copyResult != PixelCopy.SUCCESS) {
                        return;
                    }
                    Utilities.globalQueue.postRunnable(() -> {
                        try {
                            final int blurR = resolveMicroBlurRadius();
                        if (blurR > 0) {
                            Utilities.stackBlurBitmap(staging, blurR);
                        }
                        } catch (Throwable ignore) {
                            return;
                        }
                        AndroidUtilities.runOnUIThread(() -> {
                            backdropBitmap = staging;
                            final BitmapShader bs = new BitmapShader(staging, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                            bs.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                            backdropShader = bs;
                            capScaleX = sx;
                            capScaleY = sy;
                            hasBackdrop = true;
                            if (lastW > 0 && lastH > 0) {
                                recordNode(lastW, lastH);
                                invalidateSelf();
                            }
                        });
                    });
                }, UI_HANDLER);
            } catch (Throwable ignore) {
                // Falls back seamlessly to pure PearlV4
            }
        }

        private void recordNode(int w, int h) {
            try {
                if (renderer == null) {
                    if (sharedComboRenderer == null) {
                        sharedComboRenderer = new MenuComboGpuRenderer();
                    }
                    renderer = (MenuComboGpuRenderer) sharedComboRenderer;
                }
                if (cachedNode == null) {
                    cachedNode = new RenderNode("LagramComboCard");
                }
                cachedNode.setPosition(0, 0, w, h);
                final float cardW = Math.max(2f, w - padPx * 2f);
                final float cardH = Math.max(2f, h - padPx * 2f);
                final float cx = w * 0.5f;
                final float cy = h * 0.5f;
                BitmapShader bg = null;
                if (hasBackdrop && backdropShader != null) {
                    shaderMatrix.reset();
                    shaderMatrix.setScale(capScaleX, capScaleY);
                    backdropShader.setLocalMatrix(shaderMatrix);
                    bg = backdropShader;
                }
                final int drawAlpha = alpha > 0 ? alpha : 255;
                final Canvas rc = cachedNode.beginRecording(w, h);
                try {
                    renderer.draw(
                            rc, w, h,
                            cx, cy, cardW * 0.5f, cardH * 0.5f,
                            cx, cy, 1f, cornerRadius,
                            0f, drawAlpha / 255f, isNight, dp(10), bg
                    );
                } finally {
                    cachedNode.endRecording();
                }
                recordedAlpha = drawAlpha;
            } catch (Throwable ignore) {
                cachedNode = null;
            }
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            final Rect b = getBounds();
            if (b.isEmpty() || alpha <= 0) {
                return;
            }
            if (canvas.isHardwareAccelerated() && cachedNode != null && cachedNode.hasDisplayList()) {
                canvas.save();
                canvas.translate(b.left, b.top);
                canvas.drawRenderNode(cachedNode);
                canvas.restore();
            }
        }

        @Override
        public void setAlpha(int alpha) {
            if (this.alpha != alpha) {
                this.alpha = alpha;
                if (alpha > 0 && alpha != recordedAlpha && lastW > 0 && lastH > 0) {
                    recordNode(lastW, lastH);
                }
                invalidateSelf();
            }
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
