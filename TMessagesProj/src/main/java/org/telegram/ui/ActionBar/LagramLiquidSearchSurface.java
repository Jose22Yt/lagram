package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramThermalController;

/**
 * 100% procedural PearlV4 liquid metaball (smin) morph surface for Lagram headers & triple fusion.
 *
 * Mirrors LagramLiquidMenuSurface's GPU architecture ("Combo Maestro") for persistent
 * header bars and home 3-dot triple fusion over scrolling lists:
 * - Single-pass AGSL RuntimeShader on Android 13+ (API 33+): evaluates up to 3 SDF bodies
 *   (pill A, neighbor pill B, and optional pill or rounded dropdown card C with custom radius)
 *   joined via pure C2-smooth cubic polynomial smin(smin(dA, dB, kAB), dC, kAC) in neutral PearlV4
 *   Grafito Esculpido (dark) / Perla Esculpida (light) glass with zero color-tint artifacts.
 * - Zero PixelCopy, zero clipPath(), zero saveLayerAlpha(), zero per-frame allocations.
 * - Active ONLY during the ~285ms autonomous VSYNC spring morph (0.0ms GPU cost at rest).
 * - Clean anti-aliased Canvas fallback on Android < 13 or when LagramThermalController.isHot().
 */
public final class LagramLiquidSearchSurface {

    /** Default balanced smin bridge radius in dp (matches approved WebGL reference). */
    public static final float LIQUID_K_DP = 18f;

    @Nullable
    private static Object sharedGpuRenderer; // Shared SearchLiquidGpuRenderer on API 33+ (Main Thread)
    private static boolean sharedGpuFailed;

    private final RectF drawBounds = new RectF();
    private final RectF tmpRect = new RectF();
    private final Paint fallbackFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fallbackStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public LagramLiquidSearchSurface() {
        fallbackFillPaint.setStyle(Paint.Style.FILL);
        fallbackStrokePaint.setStyle(Paint.Style.STROKE);
    }

    public static boolean isGpuSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !LagramThermalController.isHot();
    }

    /**
     * Draws up to 3 liquid-fusing PearlV4 capsule pills in one GPU pass.
     */
    public void draw(
            @NonNull Canvas canvas,
            float viewW,
            float aCx, float aCy, float aHx, float aHy,
            float bCx, float bCy, float bHx, float bHy,
            float cCx, float cCy, float cHx, float cHy,
            float kAB,
            float kAC,
            boolean hasC,
            boolean isNight
    ) {
        draw(
                canvas, viewW,
                aCx, aCy, aHx, aHy,
                bCx, bCy, bHx, bHy,
                cCx, cCy, cHx, cHy,
                kAB, kAC, -1f, hasC, isNight
        );
    }

    /**
     * Draws up to 3 liquid-fusing PearlV4 bodies (2 capsule pills + 1 pill or rounded card C) in one GPU pass.
     *
     * @param canvas   Target canvas in host-view pixel coordinates.
     * @param viewW    Width of the host view in px (for specular horizontal bias).
     * @param aCx      Body A center X (search pill).
     * @param aCy      Body A center Y.
     * @param aHx      Body A half-width.
     * @param aHy      Body A half-height (also corner radius).
     * @param bCx      Body B center X (3-dot ball / neighbor; pass bHx<=0 to omit).
     * @param bCy      Body B center Y.
     * @param bHx      Body B half-width.
     * @param bHy      Body B half-height.
     * @param cCx      Body C center X (dropdown card or left back ball; pass hasC=false to omit).
     * @param cCy      Body C center Y.
     * @param cHx      Body C half-width.
     * @param cHy      Body C half-height.
     * @param kAB      Smooth-minimum radius in px between Body A and Body B.
     * @param kAC      Smooth-minimum radius in px between (A∪B) and Body C.
     * @param cRadius  Corner radius in px for Body C (pass <= 0 to use capsule radius min(cHx, cHy)).
     * @param hasC     Whether Body C is active.
     * @param isNight  True for Grafito Esculpido (dark), false for Perla Esculpida (light).
     */
    public void draw(
            @NonNull Canvas canvas,
            float viewW,
            float aCx, float aCy, float aHx, float aHy,
            float bCx, float bCy, float bHx, float bHy,
            float cCx, float cCy, float cHx, float cHy,
            float kAB,
            float kAC,
            float cRadius,
            boolean hasC,
            boolean isNight
    ) {
        if (aHx <= 0.5f || aHy <= 0.5f) {
            return;
        }

        // Tight union bounding box (+24dp shadow & bridge margin) to avoid full-screen overdraw
        float minL = aCx - aHx;
        float minT = aCy - aHy;
        float maxR = aCx + aHx;
        float maxB = aCy + aHy;

        if (bHx > 0.5f && bHy > 0.5f) {
            minL = Math.min(minL, bCx - bHx);
            minT = Math.min(minT, bCy - bHy);
            maxR = Math.max(maxR, bCx + bHx);
            maxB = Math.max(maxB, bCy + bHy);
        }
        if (hasC && cHx > 0.5f && cHy > 0.5f) {
            minL = Math.min(minL, cCx - cHx);
            minT = Math.min(minT, cCy - cHy);
            maxR = Math.max(maxR, cCx + cHx);
            maxB = Math.max(maxB, cCy + cHy);
        }

        final float pad = dp(24);
        drawBounds.set(minL - pad, minT - pad, maxR + pad, maxB + pad);
        final float spanY = Math.max(1f, maxB - minT);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !sharedGpuFailed && !LagramThermalController.isHot()) {
            try {
                if (sharedGpuRenderer == null) {
                    sharedGpuRenderer = new SearchLiquidGpuRenderer();
                }
                ((SearchLiquidGpuRenderer) sharedGpuRenderer).draw(
                        canvas, drawBounds, viewW, Math.max(1f, AndroidUtilities.density),
                        minT, spanY,
                        aCx, aCy, aHx, aHy,
                        bCx, bCy, bHx, bHy,
                        cCx, cCy, cHx, cHy,
                        kAB, kAC, cRadius, hasC, isNight
                );
                return;
            } catch (Throwable ignore) {
                sharedGpuFailed = true;
                sharedGpuRenderer = null;
            }
        }

        drawFallback(canvas, aCx, aCy, aHx, aHy, bCx, bCy, bHx, bHy, cCx, cCy, cHx, cHy, cRadius, hasC, isNight);
    }

    private void drawFallback(
            @NonNull Canvas canvas,
            float aCx, float aCy, float aHx, float aHy,
            float bCx, float bCy, float bHx, float bHy,
            float cCx, float cCy, float cHx, float cHy,
            float cRadius,
            boolean hasC,
            boolean isNight
    ) {
        fallbackFillPaint.setColor(isNight ? Color.argb(242, 41, 43, 46) : Color.argb(245, 246, 247, 249));
        fallbackStrokePaint.setColor(isNight ? Color.argb(46, 255, 255, 255) : Color.argb(26, 15, 23, 42));
        fallbackStrokePaint.setStrokeWidth(Math.max(1f, dp(1)));

        if (hasC && cHx > 0.5f && cHy > 0.5f) {
            final float r = cRadius > 0f ? Math.min(cRadius, Math.min(cHx, cHy)) : Math.min(cHx, cHy);
            drawFallbackBox(canvas, cCx, cCy, cHx, cHy, r);
        }
        if (bHx > 0.5f && bHy > 0.5f) {
            drawFallbackBox(canvas, bCx, bCy, bHx, bHy, Math.min(bHx, bHy));
        }
        drawFallbackBox(canvas, aCx, aCy, aHx, aHy, Math.min(aHx, aHy));
    }

    private void drawFallbackBox(@NonNull Canvas canvas, float cx, float cy, float hx, float hy, float r) {
        tmpRect.set(cx - hx, cy - hy, cx + hx, cy + hy);
        canvas.drawRoundRect(tmpRect, r, r, fallbackFillPaint);
        canvas.drawRoundRect(tmpRect, r, r, fallbackStrokePaint);
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static final class SearchLiquidGpuRenderer {

        private static final String AGSL_SHADER =
                "uniform float uViewW;\n" +
                "uniform float uDensity;\n" +
                "uniform float4 uPillA;\n" +
                "uniform float4 uPillB;\n" +
                "uniform float4 uPillC;\n" +
                "uniform float4 uParams;\n" + // (kAB, kAC, isNight(1/-1), hasC(1/0))
                "uniform float4 uShade;\n" +  // (cRadius, minTop, spanY, 0)
                "\n" +
                "float sdRoundBox(float2 p, float4 box, float r) {\n" +
                "    if (box.z <= 0.5 || box.w <= 0.5) return 9999.0;\n" +
                "    float rr = min(r, min(box.z, box.w));\n" +
                "    float2 q = abs(p - box.xy) - box.zw + float2(rr);\n" +
                "    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - rr;\n" +
                "}\n" +
                "\n" +
                "// Pure C2-smooth cubic polynomial smin (zero creases, zero artifacts)\n" +
                "float smin(float a, float b, float k) {\n" +
                "    if (k <= 0.001) return min(a, b);\n" +
                "    float h = max(k - abs(a - b), 0.0) / k;\n" +
                "    return min(a, b) - h * h * h * k * (1.0 / 6.0);\n" +
                "}\n" +
                "\n" +
                "float mapAll(float2 p) {\n" +
                "    float dA = sdRoundBox(p, uPillA, min(uPillA.z, uPillA.w));\n" +
                "    float dB = sdRoundBox(p, uPillB, min(uPillB.z, uPillB.w));\n" +
                "    float dAB = smin(dA, dB, uParams.x);\n" +
                "    if (uParams.w > 0.5) {\n" +
                "        float cR = uShade.x > 0.0 ? uShade.x : min(uPillC.z, uPillC.w);\n" +
                "        float dC = sdRoundBox(p, uPillC, cR);\n" +
                "        return smin(dAB, dC, uParams.y);\n" +
                "    }\n" +
                "    return dAB;\n" +
                "}\n" +
                "\n" +
                "half4 main(float2 p) {\n" +
                "    float d = mapAll(p);\n" +
                "    bool isNight = uParams.z > 0.0;\n" +
                "    float invDen = 1.0 / max(1.0, uDensity);\n" +
                "    float cov = clamp(0.65 - d, 0.0, 1.0);\n" +
                "\n" +
                "    if (cov <= 0.0) {\n" +
                "        float dDp = d * invDen;\n" +
                "        if (dDp > 22.0) return half4(0.0);\n" +
                "        float ds = max(0.0, mapAll(p - float2(0.0, 4.5 * uDensity))) * invDen;\n" +
                "        float sig = isNight ? 8.5 : 7.0;\n" +
                "        float sh = exp(-(ds * ds) / (2.0 * sig * sig));\n" +
                "        float sa = sh * (isNight ? 0.42 : 0.14);\n" +
                "        float3 sRgb = isNight ? float3(0.0) : float3(0.08, 0.14, 0.24);\n" +
                "        return half4(half3(sRgb * sa), half(sa));\n" +
                "    }\n" +
                "\n" +
                "    float depth = max(0.0, -d) * invDen;\n" +
                "    float t = clamp((p.y - uShade.y) / max(1.0, uShade.z), 0.0, 1.0);\n" +
                "    if (depth > 24.0) {\n" +
                "        float level = isNight ? (41.0 - 7.0 * t) : (247.0 - 7.0 * t);\n" +
                "        float3 rgb = isNight ? clamp(float3(level, level + 2.0, level + 5.0) / 255.0, 0.0, 1.0)\n" +
                "                             : clamp(float3(level - 1.0, level, level + 2.0) / 255.0, 0.0, 1.0);\n" +
                "        return half4(half3(rgb * cov), half(cov));\n" +
                "    }\n" +
                "    float eps = uDensity;\n" +
                "    float2 grad = float2(mapAll(p + float2(eps, 0.0)) - d, mapAll(p + float2(0.0, eps)) - d);\n" +
                "    float2 n = normalize(grad + float2(1e-5));\n" +
                "    float top = clamp(-n.y, 0.0, 1.0);\n" +
                "    float side = abs(n.x);\n" +
                "    float xNorm = clamp((p.x - uViewW * 0.5) / max(1.0, uViewW * 0.5), -1.0, 1.0);\n" +
                "    float bias = 1.0 - 0.22 * xNorm;\n" +
                "\n" +
                "    float3 rgb;\n" +
                "    if (isNight) {\n" +
                "        // Pure PearlV4 Grafito Esculpido (100% neutral silver-graphite, zero green tint)\n" +
                "        float d1 = depth / 2.2;\n" +
                "        float d2 = depth / 8.5;\n" +
                "        float spec = pow(max(top, 1e-4), 1.8) * bias * (0.74 * exp(-d1 * d1) + 0.26 * exp(-d2 * d2));\n" +
                "        float rim = exp(-(depth * depth) / 1.9) * (0.58 + 0.42 * top + 0.15 * side);\n" +
                "        float level = 41.0 - 7.0 * t + 74.0 * spec + 44.0 * rim;\n" +
                "        rgb = clamp(float3(level, level + 2.0, level + 5.0) / 255.0, 0.0, 1.0);\n" +
                "    } else {\n" +
                "        // Pure PearlV4 Perla Esculpida\n" +
                "        float d1 = (depth - 1.8) / 2.6;\n" +
                "        float d2 = (depth - 4.5) / 9.5;\n" +
                "        float spec = pow(max(top, 1e-4), 1.7) * bias * (0.72 * exp(-d1 * d1) + 0.28 * exp(-d2 * d2));\n" +
                "        float rim = exp(-(depth * depth) / 2.0);\n" +
                "        float level = 247.0 - 7.0 * t + 16.0 * spec - 15.0 * rim * (1.0 - top);\n" +
                "        rgb = clamp(float3(level - 1.0, level, level + 2.0) / 255.0, 0.0, 1.0);\n" +
                "    }\n" +
                "\n" +
                "    return half4(half3(rgb * cov), half(cov));\n" +
                "}\n";

        private final RuntimeShader shader;
        private final Paint paint;

        SearchLiquidGpuRenderer() {
            shader = new RuntimeShader(AGSL_SHADER);
            paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setShader(shader);
        }

        void draw(
                @NonNull Canvas canvas,
                @NonNull RectF bounds,
                float viewW,
                float density,
                float minTop,
                float spanY,
                float aCx, float aCy, float aHx, float aHy,
                float bCx, float bCy, float bHx, float bHy,
                float cCx, float cCy, float cHx, float cHy,
                float kAB,
                float kAC,
                float cRadius,
                boolean hasC,
                boolean isNight
        ) {
            shader.setFloatUniform("uViewW", Math.max(1f, viewW));
            shader.setFloatUniform("uDensity", density);
            shader.setFloatUniform("uPillA", aCx, aCy, aHx, aHy);
            shader.setFloatUniform("uPillB", bCx, bCy, bHx, bHy);
            shader.setFloatUniform("uPillC", cCx, cCy, cHx, cHy);
            shader.setFloatUniform("uParams", kAB, kAC, isNight ? 1f : -1f, hasC ? 1f : 0f);
            shader.setFloatUniform("uShade", cRadius, minTop, spanY, 0f);
            canvas.drawRect(bounds, paint);
        }
    }
}
