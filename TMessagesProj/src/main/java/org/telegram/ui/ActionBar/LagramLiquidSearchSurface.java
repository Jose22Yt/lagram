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
 * 100% procedural PearlV4 liquid metaball (smin) search-bar morph surface.
 *
 * Mirrors LagramLiquidMenuSurface's GPU architecture ("Combo Maestro") for persistent
 * header bars over scrolling lists:
 * - Single-pass AGSL RuntimeShader on Android 13+ (API 33+): evaluates up to 3 SDF pills
 *   (expanding search pill A, absorbed/ejected neighbor pill B, optional static back ball C)
 *   joined via cubic polynomial smooth-minimum (smin) with a luminous PearlV4 metaball bridge.
 * - Zero PixelCopy, zero clipPath(), zero saveLayerAlpha(), zero per-frame allocations.
 * - Active ONLY during the ~290ms autonomous spring morph (0.0ms GPU cost at rest).
 * - Clean anti-aliased Canvas fallback on Android < 13 or when LagramThermalController.isHot().
 */
public final class LagramLiquidSearchSurface {

    /** Default balanced smin bridge radius in dp (matches approved WebGL reference). */
    public static final float LIQUID_K_DP = 18f;

    @Nullable
    private Object gpuRenderer; // SearchLiquidGpuRenderer on API 33+
    private boolean gpuFailed;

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
     * Draws up to 3 liquid-fusing PearlV4 pills in one GPU pass.
     *
     * @param canvas  Target canvas in host-view pixel coordinates.
     * @param viewW   Width of the host view in px (for specular horizontal bias).
     * @param aCx     Pill A center X (expanding search pill).
     * @param aCy     Pill A center Y.
     * @param aHx     Pill A half-width.
     * @param aHy     Pill A half-height (also corner radius).
     * @param bCx     Pill B center X (neighbor being absorbed/ejected; pass bHx<=0 to omit).
     * @param bCy     Pill B center Y.
     * @param bHx     Pill B half-width.
     * @param bHy     Pill B half-height.
     * @param cCx     Pill C center X (optional static left back ball; pass hasC=false to omit).
     * @param cCy     Pill C center Y.
     * @param cHx     Pill C half-width.
     * @param cHy     Pill C half-height.
     * @param kAB     Smooth-minimum radius in px between Pill A and Pill B.
     * @param kAC     Smooth-minimum radius in px between (A∪B) and Pill C.
     * @param hasC    Whether Pill C is active.
     * @param isNight True for Grafito Esculpido (dark), false for Perla Esculpida (light).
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
        if (aHx <= 0.5f || aHy <= 0.5f) {
            return;
        }

        // Tight union bounding box (+22dp shadow & bridge margin) to avoid full-screen overdraw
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

        final float pad = dp(22);
        drawBounds.set(minL - pad, minT - pad, maxR + pad, maxB + pad);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !gpuFailed && !LagramThermalController.isHot()) {
            try {
                if (gpuRenderer == null) {
                    gpuRenderer = new SearchLiquidGpuRenderer();
                }
                ((SearchLiquidGpuRenderer) gpuRenderer).draw(
                        canvas, drawBounds, viewW, Math.max(1f, AndroidUtilities.density),
                        aCx, aCy, aHx, aHy,
                        bCx, bCy, bHx, bHy,
                        cCx, cCy, cHx, cHy,
                        kAB, kAC, hasC, isNight
                );
                return;
            } catch (Throwable ignore) {
                gpuFailed = true;
                gpuRenderer = null;
            }
        }

        drawFallback(canvas, aCx, aCy, aHx, aHy, bCx, bCy, bHx, bHy, cCx, cCy, cHx, cHy, hasC, isNight);
    }

    private void drawFallback(
            @NonNull Canvas canvas,
            float aCx, float aCy, float aHx, float aHy,
            float bCx, float bCy, float bHx, float bHy,
            float cCx, float cCy, float cHx, float cHy,
            boolean hasC,
            boolean isNight
    ) {
        fallbackFillPaint.setColor(isNight ? Color.argb(242, 42, 45, 50) : Color.argb(245, 246, 247, 249));
        fallbackStrokePaint.setColor(isNight ? Color.argb(46, 255, 255, 255) : Color.argb(26, 15, 23, 42));
        fallbackStrokePaint.setStrokeWidth(Math.max(1f, dp(1)));

        if (hasC && cHx > 0.5f && cHy > 0.5f) {
            drawFallbackPill(canvas, cCx, cCy, cHx, cHy);
        }
        if (bHx > 0.5f && bHy > 0.5f) {
            drawFallbackPill(canvas, bCx, bCy, bHx, bHy);
        }
        drawFallbackPill(canvas, aCx, aCy, aHx, aHy);
    }

    private void drawFallbackPill(@NonNull Canvas canvas, float cx, float cy, float hx, float hy) {
        tmpRect.set(cx - hx, cy - hy, cx + hx, cy + hy);
        final float r = Math.min(hx, hy);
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
                "\n" +
                "float sdPill(float2 p, float4 pill) {\n" +
                "    if (pill.z <= 0.5 || pill.w <= 0.5) return 9999.0;\n" +
                "    float r = min(pill.z, pill.w);\n" +
                "    float2 q = abs(p - pill.xy) - pill.zw + float2(r);\n" +
                "    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n" +
                "}\n" +
                "\n" +
                "float smin(float a, float b, float k) {\n" +
                "    if (k <= 0.001) return min(a, b);\n" +
                "    float ke = k * 1.45;\n" +
                "    float h = max(ke - abs(a - b), 0.0) / ke;\n" +
                "    return min(a, b) - h * h * h * ke * (1.0 / 6.0);\n" +
                "}\n" +
                "\n" +
                "float2 mapAll(float2 p) {\n" +
                "    float dA = sdPill(p, uPillA);\n" +
                "    float dB = sdPill(p, uPillB);\n" +
                "    float kAB = uParams.x;\n" +
                "    float dAB = smin(dA, dB, kAB);\n" +
                "    float neckAB = (kAB > 0.001 && dB < 500.0) ? clamp(1.0 - abs(dA - dB) / (kAB * 1.45), 0.0, 1.0) : 0.0;\n" +
                "    if (uParams.w > 0.5) {\n" +
                "        float dC = sdPill(p, uPillC);\n" +
                "        float kAC = uParams.y;\n" +
                "        float dFinal = smin(dAB, dC, kAC);\n" +
                "        float neckAC = (kAC > 0.001) ? clamp(1.0 - abs(dAB - dC) / (kAC * 1.45), 0.0, 1.0) : 0.0;\n" +
                "        return float2(dFinal, max(neckAB, neckAC * 0.8));\n" +
                "    }\n" +
                "    return float2(dAB, neckAB);\n" +
                "}\n" +
                "\n" +
                "half4 main(float2 p) {\n" +
                "    float2 m = mapAll(p);\n" +
                "    float d = m.x;\n" +
                "    float neck = m.y;\n" +
                "    bool isNight = uParams.z > 0.0;\n" +
                "    float invDen = 1.0 / max(1.0, uDensity);\n" +
                "    float cov = clamp(0.65 - d, 0.0, 1.0);\n" +
                "\n" +
                "    if (cov <= 0.0) {\n" +
                "        float dDp = d * invDen;\n" +
                "        if (dDp > 18.0) return half4(0.0);\n" +
                "        float ds = max(0.0, mapAll(p - float2(0.0, 4.0 * uDensity)).x) * invDen;\n" +
                "        float sig = isNight ? 7.5 : 6.5;\n" +
                "        float sh = exp(-(ds * ds) / (2.0 * sig * sig));\n" +
                "        float sa = sh * (isNight ? 0.42 : 0.14);\n" +
                "        float3 sRgb = isNight ? float3(0.0) : float3(0.08, 0.14, 0.24);\n" +
                "        return half4(half3(sRgb * sa), half(sa));\n" +
                "    }\n" +
                "\n" +
                "    float depth = max(0.0, -d) * invDen;\n" +
                "    float eps = uDensity;\n" +
                "    float2 grad = float2(mapAll(p + float2(eps, 0.0)).x - d, mapAll(p + float2(0.0, eps)).x - d);\n" +
                "    float2 n = normalize(grad + float2(1e-5));\n" +
                "    float top = clamp(-n.y, 0.0, 1.0);\n" +
                "    float t = clamp((p.y - (uPillA.y - uPillA.w)) / max(1.0, uPillA.w * 2.0), 0.0, 1.0);\n" +
                "    float xNorm = clamp((p.x - uViewW * 0.5) / max(1.0, uViewW * 0.5), -1.0, 1.0);\n" +
                "    float bias = 1.0 - 0.25 * xNorm;\n" +
                "    float neckGlint = neck * neck * exp(-(depth * depth) / 30.0);\n" +
                "\n" +
                "    float3 rgb;\n" +
                "    if (isNight) {\n" +
                "        float d1 = depth / 2.4;\n" +
                "        float d2 = depth / 9.5;\n" +
                "        float spec = pow(max(top, 1e-4), 1.8) * bias * (0.72 * exp(-d1 * d1) + 0.28 * exp(-d2 * d2));\n" +
                "        float rim = exp(-(depth * depth) / 2.0) * (0.55 + 0.45 * top);\n" +
                "        float level = 44.0 - 9.0 * t + 78.0 * spec + 38.0 * rim + 56.0 * neckGlint;\n" +
                "        rgb = clamp(float3(level, level + 3.0, level + 7.0) / 255.0, 0.0, 1.0);\n" +
                "        rgb += float3(0.16, 0.28, 0.18) * neckGlint * 0.55;\n" +
                "    } else {\n" +
                "        float d1 = (depth - 2.0) / 2.8;\n" +
                "        float d2 = (depth - 5.0) / 10.5;\n" +
                "        float spec = pow(max(top, 1e-4), 1.7) * bias * (0.72 * exp(-d1 * d1) + 0.28 * exp(-d2 * d2));\n" +
                "        float rim = exp(-(depth * depth) / 2.2);\n" +
                "        float level = 247.0 - 8.0 * t + 16.0 * spec + 20.0 * neckGlint - 14.0 * rim * (1.0 - top);\n" +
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
                float aCx, float aCy, float aHx, float aHy,
                float bCx, float bCy, float bHx, float bHy,
                float cCx, float cCy, float cHx, float cHy,
                float kAB,
                float kAC,
                boolean hasC,
                boolean isNight
        ) {
            shader.setFloatUniform("uViewW", Math.max(1f, viewW));
            shader.setFloatUniform("uDensity", density);
            shader.setFloatUniform("uPillA", aCx, aCy, aHx, aHy);
            shader.setFloatUniform("uPillB", bCx, bCy, bHx, bHy);
            shader.setFloatUniform("uPillC", cCx, cCy, cHx, cHy);
            shader.setFloatUniform("uParams", kAB, kAC, isNight ? 1f : -1f, hasC ? 1f : 0f);
            canvas.drawRect(bounds, paint);
        }
    }
}
