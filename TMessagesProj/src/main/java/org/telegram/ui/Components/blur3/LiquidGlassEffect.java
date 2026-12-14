package org.telegram.ui.Components.blur3;

import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

@RequiresApi(api = 33)
/** iOS 27 Liquid Glass runtime shader controller (120Hz precomputed uniforms + FP16 color + FP32 optical meniscus). */
public class LiquidGlassEffect {

    private static volatile String plainShaderCode;
    private static volatile String arrowShaderCode;
    private static final AtomicBoolean warmedUp = new AtomicBoolean(false);

    /** Pre-loads AGSL shader sources and warms Skia's shader compiler off the UI thread during cold start. */
    public static void warmUp() {
        if (!warmedUp.compareAndSet(false, true)) {
            return;
        }
        try {
            String plain = plainShaderCode;
            if (plain == null) {
                plain = AndroidUtilities.readRes(R.raw.liquid_glass_shader);
                plainShaderCode = plain;
            }
            if (plain != null) {
                new RuntimeShader(plain);
            }
            if (arrowShaderCode == null) {
                arrowShaderCode = AndroidUtilities.readRes(R.raw.liquid_glass_arrow_shader);
            }
        } catch (Throwable t) {
            org.telegram.messenger.LagramCrashReporter.logNonFatal("LiquidGlass", "warmUp shader compile failed", t);
        }
    }

    private final RenderNode node;
    // the arrow costs the shader a lot: a shape without it keeps the plain one
    private final RuntimeShader plainShader;
    private RuntimeShader arrowShader;
    private RuntimeShader shader;
    private RenderEffect effect;
    private boolean shaderFailed;
    private boolean labSource, recordedLabSource, labNight, recordedLabNight;

    public boolean hasLabMaterial() {
        return labSource && shader == plainShader && effect != null && !shaderFailed;
    }

    public void setLabSource(boolean enabled, boolean night) {
        labNight = enabled && night;
        labSource = enabled;
    }

    /** The effects by the phase of the node on the grid of the downsample, they keep the uniforms they were made with. */
    private RenderEffect[] effectPool;
    private float[] effectPoolCenterX;
    private float[] effectPoolCenterY;

    public LiquidGlassEffect(RenderNode node) {
        this.node = node;
        RuntimeShader compiled = null;
        try {
            String code = plainShaderCode;
            if (code == null) {
                code = AndroidUtilities.readRes(R.raw.liquid_glass_shader);
                plainShaderCode = code;
            }
            if (code != null) {
                compiled = new RuntimeShader(code);
            } else {
                shaderFailed = true;
            }
        } catch (Throwable t) {
            shaderFailed = true;
            org.telegram.messenger.LagramCrashReporter.logNonFatal("LiquidGlass", "plainShader compile failed", t);
        }
        shader = plainShader = compiled;
    }

    private int downsample;
    private float width, height;
    private float radiusLeftTop;
    private float radiusRightTop;
    private float radiusRightBottom;
    private float radiusLeftBottom;
    private float thickness;
    private float intensity;
    private float index;
    private int foregroundColor;

    private float arrowHeight, arrowTipRadius, arrowFilletRadius, arrowStripe;
    private float arrowAxisX, arrowAxisY, arrowDirX, arrowDirY;
    private boolean arrowChanged;
    private int tuningVersion = -1;
    private boolean lastOnFrostedSource;

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /**
     * An arrow on a side of the shape (a hint), see {@link org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable#setArrow}.
     * In the pixels of the screen: the point of the edge on the arrow's axis from the shape's center, the direction out of
     * it, the half width of the stripe of the edge the arrow changes.
     */
    public void setArrow(float axisX, float axisY, float dirX, float dirY, float height, float tipRadius, float filletRadius, float stripe) {
        if (arrowAxisX != axisX || arrowAxisY != axisY || arrowDirX != dirX || arrowDirY != dirY
                || arrowHeight != height || arrowTipRadius != tipRadius || arrowFilletRadius != filletRadius || arrowStripe != stripe) {
            arrowAxisX = axisX;
            arrowAxisY = axisY;
            arrowDirX = dirX;
            arrowDirY = dirY;
            arrowHeight = height;
            arrowTipRadius = tipRadius;
            arrowFilletRadius = filletRadius;
            arrowStripe = stripe;
            arrowChanged = true;
        }
    }

    public void clearArrow() {
        setArrow(0, 0, 0, 0, 0, 0, 0, 0);
    }

    /**
     * Sizes are of the shape on the screen, its rect {@code bodyX, bodyY} from the shape's origin (the arrow is out of it).
     * The node may be downsampled: {@code downsample} pixels of the screen in a pixel of it, its origin {@code nodeOffset}
     * away from the shape's. The shader works in the pixels of the node.
     */
    public void update(
        float width, float height,
        float bodyX, float bodyY,
        float radiusLeftTop, float radiusRightTop, float radiusRightBottom, float radiusLeftBottom,

        float thickness,
        float intensity,
        float index,
        int foregroundColor,

        float nodeOffsetX, float nodeOffsetY,
        int downsample
    ) {
        if (shaderFailed || plainShader == null || width <= 0f || height <= 0f || downsample <= 0) {
            return;
        }
        if (radiusLeftTop + radiusLeftBottom > height) {
            float a = radiusLeftTop / (radiusLeftTop + radiusLeftBottom);
            radiusLeftTop = height * a;
            radiusLeftBottom = height * (1.0f - a);
        }
        if (radiusRightTop + radiusRightBottom > height) {
            float a = radiusRightTop / (radiusRightTop + radiusRightBottom);
            radiusRightTop = height * a;
            radiusRightBottom = height * (1.0f - a);
        }
        if (radiusLeftTop + radiusRightTop > width) {
            float a = radiusLeftTop / (radiusLeftTop + radiusRightTop);
            radiusLeftTop = width * a;
            radiusRightTop = width * (1.0f - a);
        }
        if (radiusLeftBottom + radiusRightBottom > width) {
            float a = radiusLeftBottom / (radiusLeftBottom + radiusRightBottom);
            radiusLeftBottom = width * a;
            radiusRightBottom = width * (1.0f - a);
        }

        final boolean onFrostedSource = !org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings().isLiquidGlassEnabled;
        if (
            labSource != recordedLabSource || labNight != recordedLabNight || this.downsample != downsample ||
            Math.abs(this.width - width) > 0.1f ||
            Math.abs(this.height - height) > 0.1f ||
            Math.abs(this.radiusLeftTop - radiusLeftTop) > 0.1f ||
            Math.abs(this.radiusRightTop - radiusRightTop) > 0.1f ||
            Math.abs(this.radiusRightBottom - radiusRightBottom) > 0.1f ||
            Math.abs(this.radiusLeftBottom - radiusLeftBottom) > 0.1f ||
            Math.abs(this.thickness - thickness) > 0.1f ||
            Math.abs(this.intensity - intensity) > 0.1f ||
            Math.abs(this.index - index) > 0.1f ||
            this.foregroundColor != foregroundColor ||
            this.tuningVersion != org.telegram.messenger.LagramConfig.liquidGlassTuningVersion ||
            this.lastOnFrostedSource != onFrostedSource ||
            arrowChanged
        ) {
            arrowChanged = false;
            if (arrowHeight > 0) {
                if (arrowShader == null) {
                    try {
                        if (arrowShaderCode == null) {
                            arrowShaderCode = AndroidUtilities.readRes(R.raw.liquid_glass_arrow_shader);
                        }
                        if (arrowShaderCode != null) {
                            arrowShader = new RuntimeShader(arrowShaderCode);
                        }
                    } catch (Throwable t) {
                        org.telegram.messenger.LagramCrashReporter.logNonFatal("LiquidGlass", "arrowShader compile failed", t);
                    }
                }
                shader = arrowShader != null ? arrowShader : plainShader;
            } else {
                shader = plainShader;
            }
            this.foregroundColor = foregroundColor;

            final float a = Color.alpha(foregroundColor) / 255f;
            final float r = Color.red(foregroundColor) / 255f;
            final float g = Color.green(foregroundColor) / 255f;
            final float b = Color.blue(foregroundColor) / 255f;
            final float scale = 1f / downsample;

            recordedLabSource = labSource;
            recordedLabNight = labNight;
            this.downsample = downsample;
            this.width = width;
            this.height = height;
            this.radiusRightBottom = radiusRightBottom;
            this.radiusRightTop = radiusRightTop;
            this.radiusLeftBottom = radiusLeftBottom;
            this.radiusLeftTop = radiusLeftTop;
            this.thickness = thickness;
            this.intensity = intensity;
            this.index = index;

            final float halfW = width * 0.5f * scale;
            final float halfH = height * 0.5f * scale;
            final float scaledThickness = thickness * scale;

            // Precompute all shape-constant optical parameters once on CPU instead of per-fragment on GPU.
            org.telegram.messenger.LagramConfig.ensureLoaded();
            this.tuningVersion = org.telegram.messenger.LagramConfig.liquidGlassTuningVersion;

            final float minHalf = Math.max(Math.min(halfW, halfH), 1.0f);
            final float pxPerDp = Math.max(AndroidUtilities.density, 1.0f) * scale;
            final float invSizeX = 1.0f / Math.max(halfW, 1.0f);
            final float invSizeY = 1.0f / Math.max(halfH, 1.0f);

            // Transparent Liquid Glass (iOS 27 reference) + fallback surface calibration:
            // Default sliders (coreWarp=100, twist=100, fill=18, whiteRim=100, blackRim=100) map 1:1 to 1.0f in lab mode.
            final boolean isLab = labSource && shader == plainShader;
            final float bendScale = onFrostedSource ? 0.0f : clamp(org.telegram.messenger.LagramConfig.glassSpatialCoreWarp / 100f, 0.0f, isLab ? 2.0f : 1.8f);
            final float rimScale = isLab
                ? clamp(org.telegram.messenger.LagramConfig.glassSpatialTwist / 100f, 0.0f, 1.6f)
                : 0.65f * clamp(org.telegram.messenger.LagramConfig.glassTopBottomWhiteRim / 100f, 0.0f, 1.5f);
            final float sideContactScale = clamp(org.telegram.messenger.LagramConfig.glassSideBlackRim / 100f, 0.0f, 1.5f);
            final float whiteRimUniform = clamp(org.telegram.messenger.LagramConfig.glassTopBottomWhiteRim / 100f, 0.0f, 1.5f);
            final float fillUniform = isLab
                ? clamp(org.telegram.messenger.LagramConfig.glassInteriorFill / 18f, 0.0f, 3.0f)
                : clamp(org.telegram.messenger.LagramConfig.glassInteriorFill / 100f, 0.0f, 1.0f);
            this.lastOnFrostedSource = onFrostedSource;
            final float blurSpreadScale = onFrostedSource ? 0.45f : 1.0f;
            final float coreBlurPx = onFrostedSource ? 0.0f : (1.44f * pxPerDp);

            // Header pills (44dp) receive the V33 top-band luminance lift; bottom controls (40dp) stay anchored.
            final float heightDp = height / Math.max(AndroidUtilities.density, 1.0f);
            final float headFlag = (heightDp >= 42.5f && heightDp <= 54.0f) ? 1.0f : 0.0f;
            final float darkFlag;
            if (a > 0.005f) {
                final float fgLuma = r * 0.299f + g * 0.587f + b * 0.114f;
                darkFlag = fgLuma < 0.45f ? 1.0f : 0.0f;
            } else {
                darkFlag = -1.0f;
            }

            try {
                shader.setFloatUniform("size", halfW, halfH);
                shader.setFloatUniform("radius", radiusRightBottom * scale, radiusRightTop * scale, radiusLeftBottom * scale, radiusLeftTop * scale);
                shader.setFloatUniform("opt_extra", invSizeX, invSizeY, pxPerDp, minHalf);
                shader.setFloatUniform("fg_color", r, g, b, a);
                shader.setFloatUniform("opt_tone", isLab ? 2f : headFlag,
                    isLab ? (labNight ? 1f : 0f) : darkFlag);
                shader.setFloatUniform("opt_custom", sideContactScale, whiteRimUniform, fillUniform);
                shader.setFloatUniform("opt_spatial", bendScale, rimScale, blurSpreadScale, coreBlurPx);
                if (shader == arrowShader && arrowShader != null) {
                    final float scaledArrowH = arrowHeight * scale;
                    shader.setFloatUniform("arrow", scaledArrowH, arrowTipRadius * scale, arrowFilletRadius * scale, arrowStripe * scale);
                    shader.setFloatUniform("arrow_axis", arrowAxisX * scale, arrowAxisY * scale, arrowDirX, arrowDirY);
                    shader.setFloatUniform("arrow_e", (scaledArrowH + scaledThickness + 2.0f) * 0.5f);
                }
            } catch (Throwable t) {
                shaderFailed = true;
                node.setRenderEffect(null);
                effect = null;
                org.telegram.messenger.LagramCrashReporter.logNonFatal("LiquidGlass", "setFloatUniform failed", t);
                return;
            }

            // and the last one for a node off the grid of the screen, e.g. a view on its way
            final int poolSize = downsample * downsample + 1;
            if (effectPool == null || effectPool.length != poolSize) {
                effectPool = new RenderEffect[poolSize];
                effectPoolCenterX = new float[poolSize];
                effectPoolCenterY = new float[poolSize];
            } else {
                Arrays.fill(effectPool, null);
            }
        }

        final float centerX = (bodyX + width * 0.5f - nodeOffsetX) / downsample;
        final float centerY = (bodyY + height * 0.5f - nodeOffsetY) / downsample;
        final boolean onGrid = nodeOffsetX == (int) nodeOffsetX && nodeOffsetY == (int) nodeOffsetY;
        final int effectIndex = onGrid
            ? Math.floorMod((int) -nodeOffsetY, downsample) * downsample + Math.floorMod((int) -nodeOffsetX, downsample)
            : effectPool.length - 1;
        RenderEffect phaseEffect = effectPool[effectIndex];
        if (phaseEffect == null
                || Math.abs(effectPoolCenterX[effectIndex] - centerX) > 0.01f
                || Math.abs(effectPoolCenterY[effectIndex] - centerY) > 0.01f) {
            try {
                shader.setFloatUniform("center", centerX, centerY);
                phaseEffect = RenderEffect.createRuntimeShaderEffect(shader, "img");
                effectPool[effectIndex] = phaseEffect;
                effectPoolCenterX[effectIndex] = centerX;
                effectPoolCenterY[effectIndex] = centerY;
            } catch (Throwable t) {
                shaderFailed = true;
                node.setRenderEffect(null);
                effect = null;
                org.telegram.messenger.LagramCrashReporter.logNonFatal("LiquidGlass", "createRuntimeShaderEffect failed", t);
                return;
            }
        }
        if (effect != phaseEffect) {
            node.setRenderEffect(effect = phaseEffect);
        }
    }

}
