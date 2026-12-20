package org.telegram.ui.Components.blur3;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.telegram.messenger.LiteMode;
import org.telegram.messenger.MediaDataController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.capture.IBlur3Capture;
import org.telegram.utils.glass.positions.GlassPositionsArray;

import java.util.ArrayList;
import java.util.List;

@RequiresApi(api = Build.VERSION_CODES.S)
public class DownscaleScrollableNoiseSuppressor {
    public boolean isLiquidGlassEnabled;
    public final boolean allowNoiseSuppress;
    private final boolean simpleMode;
    private int k;
    private int lastBlurTuningVersion = -1;
    private int lastAppliedLiquidWarp = -1;
    private int lastAppliedBlurWarp = -1;
    private int lastAppliedBlurTwist = -1;
    private int lastThermalBlurScale = -1;
    private int cachedBlurSatPercent = 100;
    private RenderEffect cachedBlurSatEffect;

    private RenderEffect getBlurSaturationEffect() {
        final int satPercent = org.telegram.messenger.LagramConfig.glassSpatialTwist;
        if (satPercent == 100) {
            cachedBlurSatPercent = 100;
            cachedBlurSatEffect = null;
            return null;
        }
        if (cachedBlurSatEffect == null || cachedBlurSatPercent != satPercent) {
            cachedBlurSatPercent = satPercent;
            final ColorMatrix cm = new ColorMatrix();
            cm.setSaturation(Math.max(0f, Math.min(2f, satPercent / 100f)));
            cachedBlurSatEffect = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(cm));
        }
        return cachedBlurSatEffect;
    }

    private int lastAppliedMbBlurKey = Integer.MIN_VALUE;

    private float getBlurRadiusPx() {
        if (org.telegram.messenger.LagramConfig.mbGlassEnabled) {
            if (!org.telegram.messenger.LagramConfig.mbGlassBlurEnabled || org.telegram.messenger.LagramConfig.mbGlassBlurTenths <= 0) {
                return 0f;
            }
            return dpf2(org.telegram.messenger.LagramConfig.mbGlassBlurTenths / 10f);
        }
        final float pct = Math.max(0f, Math.min(200f, org.telegram.messenger.LagramConfig.glassSpatialCoreWarp));
        return pct <= 0.5f ? 0f : dpf2(18f * (pct / 100f));
    }

    private float getLiquidGlassBlurRadiusPx() {
        final float pct = Math.max(0f, Math.min(200f, org.telegram.messenger.LagramConfig.glassSpatialCoreWarp));
        // Zero pre-blur up to 100% (1:1 crisp input for AGSL 13-tap Gaussian); extra frosted pre-blur above 100%
        return pct <= 100.5f ? 0f : dpf2(2.8f * ((pct - 100f) / 100f));
    }

    private void syncBlurTuningIfNeeded() {
        final int ver = org.telegram.messenger.LagramConfig.liquidGlassTuningVersion;
        final int thermalScale = isLiquidGlassEnabled ? 8 : org.telegram.messenger.LagramThermalController.getBlurScale();
        final boolean scaleChanged = !isLiquidGlassEnabled && lastThermalBlurScale != thermalScale;
        if (lastBlurTuningVersion == ver && !scaleChanged) {
            return;
        }
        lastBlurTuningVersion = ver;
        if (isLiquidGlassEnabled) {
            final int warp = org.telegram.messenger.LagramConfig.glassSpatialCoreWarp;
            if (lastAppliedLiquidWarp == warp) {
                return;
            }
            lastAppliedLiquidWarp = warp;
        } else {
            final int warp = org.telegram.messenger.LagramConfig.glassSpatialCoreWarp;
            final int twist = org.telegram.messenger.LagramConfig.glassSpatialTwist;
            final int mbBlurKey = org.telegram.messenger.LagramConfig.mbGlassEnabled
                    ? (org.telegram.messenger.LagramConfig.mbGlassBlurEnabled ? org.telegram.messenger.LagramConfig.mbGlassBlurTenths : 0)
                    : -1;
            if (!scaleChanged && lastAppliedBlurWarp == warp && lastAppliedBlurTwist == twist && lastAppliedMbBlurKey == mbBlurKey) {
                return;
            }
            lastAppliedBlurWarp = warp;
            lastAppliedBlurTwist = twist;
            lastAppliedMbBlurKey = mbBlurKey;
            lastThermalBlurScale = thermalScale;
        }
        for (int a = 0; a < rectRenderNodes.size(); a++) {
            final SourcePart part = rectRenderNodes.get(a);
            if (scaleChanged && part.renderNodesForBlur != null) {
                part.renderNodesForBlur.setScale(thermalScale, thermalScale);
                part.lastHash = 0;
            }
            part.applyBlurTuning();
            if (scaleChanged && part.renderNode.hasDisplayList()) {
                part.invalidate();
            }
        }
        lastHash = 0;
        hasLostDisplayLists = true;
        layoutVersion++;
    }

    public DownscaleScrollableNoiseSuppressor() {
        this(true, false);
    }

    public DownscaleScrollableNoiseSuppressor(boolean simple, boolean allowNoiseSuppress) {
        simpleMode = simple;
        this.allowNoiseSuppress = allowNoiseSuppress;
        updateGlassSettings(false);
    }

    /** Rebuilds only when the Telegram surface mode changes, never for ordinary frames. */
    public void updateGlassSettings(boolean liquidEnabled) {
        if (resultRenderNodes != null && isLiquidGlassEnabled == liquidEnabled) return;
        if (resultRenderNodes != null) {
            for (RenderNode node : resultRenderNodes) node.discardDisplayList();
            for (SourcePart part : rectRenderNodes) part.discard();
        }
        isLiquidGlassEnabled = liquidEnabled;
        k = isLiquidGlassEnabled || allowNoiseSuppress ? 1 : 4;
        resultRenderNodes = new RenderNode[isLiquidGlassEnabled || !simpleMode ? 2 : 1];
        for (int i = 0; i < resultRenderNodes.length; i++) resultRenderNodes[i] = new RenderNode("DSNS_result_" + i);
        rectRenderNodes.clear();
        rectRenderNodesCount = 0;
        lastBlurTuningVersion = -1;
        lastAppliedLiquidWarp = -1;
        lastAppliedBlurWarp = -1;
        lastAppliedBlurTwist = -1;
        lastThermalBlurScale = -1;
        lastHash = 0;
        hasLostDisplayLists = true;
        layoutVersion++;
    }

    public void discardDisplayLists() {
        if (resultRenderNodes != null) {
            for (RenderNode node : resultRenderNodes) {
                if (node != null && node.hasDisplayList()) {
                    node.discardDisplayList();
                }
            }
        }
        for (int a = 0, n = rectRenderNodes.size(); a < n; a++) {
            final SourcePart part = rectRenderNodes.get(a);
            part.discard();
            part.lastHash = 0;
        }
        lastHash = 0;
        hasLostDisplayLists = true;
        layoutVersion++;
    }

    public static final int DRAW_GLASS = -2;
    public static final int DRAW_FROSTED_GLASS = -3;
    public static final int DRAW_FROSTED_GLASS_NO_SATURATION = -4;

    public void draw(Canvas canvas, int index) {
        if (!canvas.isHardwareAccelerated()) {
            throw new IllegalStateException();
        }
        syncBlurTuningIfNeeded();

        if (!isLiquidGlassEnabled && simpleMode) {
            canvas.drawRenderNode(resultRenderNodes[0]);
            return;
        }

        if (index == DRAW_GLASS) {
            canvas.drawRenderNode(resultRenderNodes[isLiquidGlassEnabled ? 0 : 1]);
        } else if (index == DRAW_FROSTED_GLASS_NO_SATURATION) {
            canvas.drawRenderNode(resultRenderNodes[0]);
        } else if (index == DRAW_FROSTED_GLASS) {
            canvas.drawRenderNode(resultRenderNodes[1]);
        }
    }

    private long layoutVersion = 1L;

    public long getLayoutVersion() {
        return layoutVersion;
    }

    public boolean checkDisplayLists(int index) {
        final int a;
        if (!isLiquidGlassEnabled && simpleMode) {
            a = 0;
        } else if (index == DRAW_GLASS) {
            a = isLiquidGlassEnabled ? 0 : 1;
        } else if (index == DRAW_FROSTED_GLASS_NO_SATURATION) {
            a = 3;
        } else if (index == DRAW_FROSTED_GLASS) {
            a = 1;
        } else {
            return true;
        }
        for (int b = 0; b < rectRenderNodesCount; b++) {
            if (!getRenderNode(a, b).hasDisplayList()) {
                hasLostDisplayLists = true;
                layoutVersion++;
                return false;
            }
        }
        return true;
    }

    public boolean hasLostDisplayLists;
    public void drawInline(Canvas canvas, int index) {
        final int a;
        if (!isLiquidGlassEnabled && simpleMode) {
            a = 0;
        } else if (index == DRAW_GLASS) {
            a = isLiquidGlassEnabled ? 0 : 1;
        } else if (index == DRAW_FROSTED_GLASS_NO_SATURATION) {
            a = 3;
        } else if (index == DRAW_FROSTED_GLASS) {
            a = 1;
        } else {
            return;
        }

        for (int b = 0; b < rectRenderNodesCount; b++) {
            final SourcePart sourcePart = rectRenderNodes.get(b);
            if (canvas.quickReject(sourcePart.position.left, sourcePart.position.top, sourcePart.position.right, sourcePart.position.bottom)) {
                continue;
            }

            canvas.save();
            canvas.translate(sourcePart.position.left, sourcePart.position.top);
            final RenderNode rn = getRenderNode(a, b);

            if (!rn.hasDisplayList()) {
                hasLostDisplayLists = true;
            }

            canvas.drawRenderNode(rn);
            canvas.restore();
        }
    }

    /** How many pixels of the screen are in a pixel of what {@link #drawInline} draws; on the grid of the screen, positions are on a 16 px one. */
    public int getDownsample(int index) {
        if (!isLiquidGlassEnabled || rectRenderNodesCount == 0) {
            return 1;
        }
        final SourcePart sourcePart = rectRenderNodes.get(0);
        final boolean glass = (index == DRAW_GLASS || index == DRAW_FROSTED_GLASS_NO_SATURATION) && sourcePart.renderNodesForGlass != null;
        return glass ? sourcePart.renderNodesForGlass.scaleX : sourcePart.renderNodesForBlur.scaleX;
    }

    public class DownscaledRenderNode {
        private final RenderNode renderNodeOriginalWithOffset = new RenderNode("DSNS_orig_offset");
        private final RenderNode[] renderNodeDownsampled;
        private final RenderNode[] renderNodeRestored;
        private final boolean simpleMode;

        private int scaleX, scaleY;
        private float scrollX, scrollY;

        public DownscaledRenderNode(String name, int subeffects) {
            this(name, subeffects, false);
        }

        public DownscaledRenderNode(String name, int subeffects, boolean simpleModeNotAllowed) {
            renderNodeDownsampled = new RenderNode[1 + subeffects];
            for (int a = 0; a < (subeffects + 1); a++) {
                renderNodeDownsampled[a] = new RenderNode(name + "_down_" + subeffects);
            }
            if (subeffects > 0 || simpleModeNotAllowed) {
                renderNodeRestored = new RenderNode[1 + subeffects];
                for (int a = 0; a < (subeffects + 1); a++) {
                    renderNodeRestored[a] = new RenderNode("DSNS_restored_" + a);
                }
            } else {
                renderNodeRestored = renderNodeDownsampled;
            }
            simpleMode = renderNodeRestored == renderNodeDownsampled;
            scaleX = scaleY = 1;
        }

        public void setPrimaryEffect(RenderEffect renderEffect) {
            renderNodeDownsampled[0].setRenderEffect(renderEffect);
        }

        public void setPrimaryEffectBlur(float radius) {
            if (radius <= 0f) {
                setPrimaryEffect(null);
                return;
            }
            final float downsampledRadiusX = downscaleRadius(radius, scaleX);
            final float downsampledRadiusY = downscaleRadius(radius, scaleY);
            if (downsampledRadiusX > 0f && downsampledRadiusY > 0f) {
                setPrimaryEffect(RenderEffect.createBlurEffect(
                    downsampledRadiusX,
                    downsampledRadiusY,
                    Shader.TileMode.CLAMP
                ));
            } else {
                setPrimaryEffect(null);
            }
        }

        public void setPrimaryEffectBlur(float radius, RenderEffect secondEffect) {
            if (radius <= 0f) {
                setPrimaryEffect(secondEffect);
                return;
            }
            final float downsampledRadiusX = downscaleRadius(radius, scaleX);
            final float downsampledRadiusY = downscaleRadius(radius, scaleY);
            if (downsampledRadiusX > 0f && downsampledRadiusY > 0f) {
                final RenderEffect blur = RenderEffect.createBlurEffect(
                    downsampledRadiusX,
                    downsampledRadiusY,
                    Shader.TileMode.CLAMP
                );
                setPrimaryEffect(secondEffect != null ? RenderEffect.createChainEffect(secondEffect, blur) : blur);
            } else {
                setPrimaryEffect(secondEffect);
            }
        }

        public void setSecondaryEffect(int index, RenderEffect renderEffect) {
            renderNodeDownsampled[1 + index].setRenderEffect(renderEffect);
        }

        long lastHash;

        public void invalidateRenderNodes(RenderNode renderNode) {
            final int originalWidth = renderNode.getWidth();
            final int originalHeight = renderNode.getHeight();
            if (originalWidth <= 0 || originalHeight <= 0) {
                return;
            }
            final int downsampledWidth = Math.max(1, Math.round((float) originalWidth * k / scaleX));
            final int downsampledHeight = Math.max(1, Math.round((float) originalHeight * k / scaleY));

            final float scaleX = (float) downsampledWidth / originalWidth;
            final float scaleY = (float) downsampledHeight / originalHeight;

            final float scaleRevX = (float) originalWidth * k / downsampledWidth;
            final float scaleRevY = (float) originalHeight * k / downsampledHeight;

            Canvas canvas;

            long hash = 0;
            hash = MediaDataController.calcHash(hash, renderNode.getUniqueId());
            hash = MediaDataController.calcHash(hash, downsampledWidth);
            hash = MediaDataController.calcHash(hash, downsampledHeight);
            hash = MediaDataController.calcHash(hash, originalWidth);
            hash = MediaDataController.calcHash(hash, originalHeight);

            boolean ignoreHashCheck = !renderNodeOriginalWithOffset.hasDisplayList()
                || !renderNodeDownsampled[0].hasDisplayList();

            for (int a = 0; a < renderNodeDownsampled.length; a++) {
                ignoreHashCheck |= !renderNodeDownsampled[a].hasDisplayList();
                if (!simpleMode) {
                    ignoreHashCheck |= !renderNodeRestored[a].hasDisplayList();
                }
            }

            if (lastHash == hash && !ignoreHashCheck) {
                return;
            }
            lastHash = hash;

            renderNodeOriginalWithOffset.setPosition(0, 0, originalWidth, originalHeight);
            canvas = renderNodeOriginalWithOffset.beginRecording(originalWidth, originalHeight);
            canvas.drawRenderNode(renderNode);
            renderNodeOriginalWithOffset.endRecording();

            for (int a = 0; a < renderNodeDownsampled.length; a++) {
                renderNodeDownsampled[a].setPosition(0, 0, downsampledWidth, downsampledHeight);
                canvas = renderNodeDownsampled[a].beginRecording(downsampledWidth, downsampledHeight);
                if (a > 0) {
                    canvas.drawRenderNode(renderNodeDownsampled[0]);
                } else {
                    canvas.scale(scaleX, scaleY);
                    canvas.drawRenderNode(renderNodeOriginalWithOffset);
                }
                renderNodeDownsampled[a].endRecording();

                if (simpleMode) {
                    renderNodeDownsampled[a].setScaleX(scaleRevX);
                    renderNodeDownsampled[a].setScaleY(scaleRevY);
                    renderNodeDownsampled[a].setPivotX(0);
                    renderNodeDownsampled[a].setPivotY(0);
                } else {
                    renderNodeRestored[a].setPosition(0, 0, originalWidth, originalHeight);
                    canvas = renderNodeRestored[a].beginRecording(originalWidth, originalHeight);
                    canvas.scale(scaleRevX, scaleRevY);
                    canvas.drawRenderNode(renderNodeDownsampled[a]);
                    renderNodeRestored[a].endRecording();
                }
            }
        }

        public void setScale(int scaleX, int scaleY) {
            this.scaleX = scaleX;
            this.scaleY = scaleY;
        }

        private void discard() {
            renderNodeOriginalWithOffset.discardDisplayList();
            for (RenderNode node : renderNodeDownsampled) node.discardDisplayList();
            if (renderNodeRestored != renderNodeDownsampled) {
                for (RenderNode node : renderNodeRestored) node.discardDisplayList();
            }
        }

        public void onScrolled(float dx, float dy) {
            final float newScrollX = scaleX >= 2 ? ((scrollX + dx) % scaleX) : 0;
            final float newScrollY = scaleY >= 2 ? ((scrollY + dy) % scaleY) : 0;
            if (newScrollX == scrollX && newScrollY == scrollY) {
                return;
            }
            scrollX = newScrollX;
            scrollY = newScrollY;

            if (allowNoiseSuppress) {
                renderNodeOriginalWithOffset.setTranslationX(scrollX);
                renderNodeOriginalWithOffset.setTranslationY(scrollY);

                for (RenderNode renderNode : renderNodeRestored) {
                    renderNode.setTranslationX(-scrollX);
                    renderNode.setTranslationY(-scrollY);
                }
            }
        }
    }


    // https://cs.android.com/android/platform/superproject/main/+/main:frameworks/base/libs/hwui/jni/RenderEffect.cpp;drc=61197364367c9e404c7da6900658f1b16c42d0da;l=39
    // https://cs.android.com/android/platform/superproject/main/+/main:frameworks/base/libs/hwui/utils/Blur.cpp;drc=61197364367c9e404c7da6900658f1b16c42d0da;l=29

    // This constant approximates the scaling done in the software path's
    // "high quality" mode, in SkBlurMask::Blur() (1 / sqrt(3)).
    public static final float BLUR_SIGMA_SCALE = 0.57735f;

    public static float convertRadiusToSigma(float radius) {
        return radius > 0 ? BLUR_SIGMA_SCALE * radius + 0.5f : 0.0f;
    }

    public static float convertSigmaToRadius(float sigma) {
        return sigma > .5f ? (sigma - 0.5f) / BLUR_SIGMA_SCALE : 0.0f;
    }

    public static float downscaleRadius(float radius, float scale) {
        return Math.max(1, convertSigmaToRadius(convertRadiusToSigma(radius) / scale));
    }


    public static final float MAX_RADIUS_FOR_FAST_BLUR = 2.595f; // convertSigmaToRadius(2) - 0.031f;


    public void onScrolled(float dx, float dy) {
        for (int a = 0; a < rectRenderNodesCount; a++) {
            final SourcePart sourcePart = rectRenderNodes.get(a);
            sourcePart.renderNodesForBlur.onScrolled(dx, dy);
            if (sourcePart.renderNodesForGlass != null) {
                sourcePart.renderNodesForGlass.onScrolled(dx, dy);
            }
        }
    }



    /**
     * Glass Mode: [0] - weak blur, saturation up.      [1] - strong blur, saturation up
     * Blur Mode:  [0] - strong blur, no color matrix.  [1] - strong blur, saturation up
     * */
    private RenderNode[] resultRenderNodes;

    long lastHash;

    private boolean invalidateResultRenderNodes(int width, int height) {
        boolean ignoreHashCheck = false;
        long hash = 0;

        hash = MediaDataController.calcHash(hash, width);
        hash = MediaDataController.calcHash(hash, height);

        for (int a = 0; a < resultRenderNodes.length; a++) {
            RenderNode renderNode = resultRenderNodes[a];
            hash = MediaDataController.calcHash(hash, renderNode.getUniqueId());
            for (int b = 0; b < rectRenderNodesCount; b++) {
                final SourcePart sourcePart = rectRenderNodes.get(b);
                final RenderNode rn = getRenderNode(a, b);

                hash = MediaDataController.calcHash(hash, sourcePart.position.left);
                hash = MediaDataController.calcHash(hash, sourcePart.position.top);
                hash = MediaDataController.calcHash(hash, sourcePart.position.right);
                hash = MediaDataController.calcHash(hash, sourcePart.position.bottom);
                hash = MediaDataController.calcHash(hash, rn.getUniqueId());
            }
            if (!renderNode.hasDisplayList()) {
                ignoreHashCheck = true;
            }
        }

        if (hash == lastHash && !ignoreHashCheck) {
            return false;
        }

        lastHash = hash;

        for (int a = 0; a < resultRenderNodes.length; a++) {
            RenderNode renderNode = resultRenderNodes[a];
            renderNode.setPosition(0, 0, width, height);
            Canvas canvas = renderNode.beginRecording(width, height);

            for (int b = 0; b < rectRenderNodesCount; b++) {
                final SourcePart sourcePart = rectRenderNodes.get(b);
                canvas.save();
                canvas.translate(sourcePart.position.left, sourcePart.position.top);

                final RenderNode rn = getRenderNode(a, b);
                canvas.drawRenderNode(rn);
                canvas.restore();
            }

            renderNode.endRecording();
        }

        return true;
    }

    private RenderNode getRenderNode(int a, int b) {
        final SourcePart sourcePart = rectRenderNodes.get(b);
        if (isLiquidGlassEnabled && sourcePart.renderNodesForGlass != null) {
            if (a == 3) {
                return (sourcePart.renderNodesForGlass.renderNodeRestored[0]);
            } else if (a == 0) {
                return (sourcePart.renderNodesForGlass.renderNodeRestored[sourcePart.renderNodesForGlass.renderNodeRestored.length - 1]);
            } else {
                return (sourcePart.renderNodesForBlur.renderNodeRestored[0]);
            }
        } else {
            return (sourcePart.renderNodesForBlur.renderNodeRestored[Math.min(a, sourcePart.renderNodesForBlur.renderNodeRestored.length - 1)]);
        }
    }

    private final RectF tmpRectF = new RectF();
    private final Blur3HashImpl builder = new Blur3HashImpl();

    public boolean invalidateResultRenderNodes(IBlur3Capture capture, int width, int height) {
        syncBlurTuningIfNeeded();
        if (!org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings().isBlurEnabled) {
            return false;
        }
        int updatedCount = 0;
        for (int a = 0; a < rectRenderNodesCount; a++) {
            final SourcePart sourcePart = rectRenderNodes.get(a);
            final Rect position = sourcePart.position;
            tmpRectF.set(position);

            builder.start();
            capture.captureCalculateHash(builder, tmpRectF);
            final long hash = builder.get();

            if (!builder.isUnsupported() && sourcePart.lastHash == hash && sourcePart.renderNode.hasDisplayList()) {
                continue;
            }

            sourcePart.lastHash = hash;

            Canvas c = beginRecordingRect(a);
            c.save();
            c.translate(-position.left, -position.top);

            capture.capture(c, tmpRectF);
            c.restore();
            endRecordingRect();

            updatedCount++;
        }

        if (updatedCount > 0) {
            return invalidateResultRenderNodes(width, height);
        }
        return false;
    }

    private class SourcePart {
        final RenderNode renderNode = new RenderNode("DSNS_temp");
        final DownscaledRenderNode renderNodesForBlur;
        final @Nullable DownscaledRenderNode renderNodesForGlass;
        final Rect position = new Rect();
        long lastHash;

        private SourcePart() {
            if (isLiquidGlassEnabled) {
                // Lagram iOS 27 optical Liquid Glass capture pipeline: crisp 2x scale + subtle tunable pre-blur
                // (optical softening, saturation & anti-noise run inside liquid_glass_shader.agsl)
                if (simpleMode) {
                    renderNodesForGlass = new DownscaledRenderNode("glass", 0, true);
                    renderNodesForGlass.setScale(2, 2);
                } else {
                    renderNodesForGlass = new DownscaledRenderNode("glass", 1, true);
                    renderNodesForGlass.setScale(2, 2);
                }
                renderNodesForBlur = new DownscaledRenderNode("blur", 0);
                renderNodesForBlur.setScale(8, 8);
                renderNodesForBlur.setPrimaryEffectBlur(dpf2(40 - 1.66f));
                applyBlurTuning();
            } else if (simpleMode) {
                final int blurScale = org.telegram.messenger.LagramThermalController.getBlurScale();
                lastThermalBlurScale = blurScale;
                renderNodesForBlur = new DownscaledRenderNode("blur", 0);
                renderNodesForBlur.setScale(blurScale, blurScale);
                renderNodesForGlass = null;
                applyBlurTuning();
            } else {
                final int blurScale = org.telegram.messenger.LagramThermalController.getBlurScale();
                lastThermalBlurScale = blurScale;
                renderNodesForBlur = new DownscaledRenderNode("blur", 1);
                renderNodesForBlur.setScale(blurScale, blurScale);
                renderNodesForGlass = null;
                applyBlurTuning();
            }
        }

        private void applyBlurTuning() {
            if (isLiquidGlassEnabled) {
                if (renderNodesForGlass == null) {
                    return;
                }
                final float radiusPx = getLiquidGlassBlurRadiusPx();
                if (simpleMode) {
                    renderNodesForGlass.setPrimaryEffectBlur(radiusPx, null);
                } else {
                    renderNodesForGlass.setPrimaryEffectBlur(radiusPx);
                    renderNodesForGlass.setSecondaryEffect(0, null);
                }
                return;
            }
            if (renderNodesForBlur == null) {
                return;
            }
            final float radiusPx = getBlurRadiusPx();
            final RenderEffect satEffect = getBlurSaturationEffect();
            if (simpleMode) {
                renderNodesForBlur.setPrimaryEffectBlur(radiusPx, satEffect);
            } else {
                renderNodesForBlur.setPrimaryEffectBlur(radiusPx);
                renderNodesForBlur.setSecondaryEffect(0, satEffect);
            }
        }


        private void discard() {
            renderNode.discardDisplayList();
            renderNodesForBlur.discard();
            if (renderNodesForGlass != null) renderNodesForGlass.discard();
        }

        private void setPosition(RectF position) {
            this.position.left = roundDown(position.left, 16);
            this.position.top = roundDown(position.top, 16);
            this.position.right = roundUp(position.right, 16);
            this.position.bottom = roundUp(position.bottom, 16);
        }

        public void invalidate() {
            if (renderNodesForGlass != null) {
                renderNodesForGlass.invalidateRenderNodes(renderNode);
                renderNodesForBlur.invalidateRenderNodes(renderNodesForGlass.renderNodeRestored[0]);
            } else {
                renderNodesForBlur.invalidateRenderNodes(renderNode);
            }
        }
    }

    private static int roundDown(float value, int N) {
        return Math.round(value - value % N);
    }

    public static int roundUp(float value, int N) {
        return Math.round(value + (N - value % N));
    }


    private final ArrayList<SourcePart> rectRenderNodes = new ArrayList<>();
    private int rectRenderNodesCount;

    public int getRenderNodesCount() {
        return rectRenderNodesCount;
    }

    public void setupRenderNodes(GlassPositionsArray positions) {
        final int nextCount = positions.size();
        boolean changed = nextCount != rectRenderNodesCount;
        rectRenderNodesCount = nextCount;

        while (rectRenderNodesCount > rectRenderNodes.size()) {
            rectRenderNodes.add(new SourcePart());
            changed = true;
        }

        for (int a = 0; a < rectRenderNodesCount; a++) {
            final SourcePart part = rectRenderNodes.get(a);
            final int ol = part.position.left, ot = part.position.top, or = part.position.right, ob = part.position.bottom;
            part.setPosition(positions.get(a));
            if (part.position.left != ol || part.position.top != ot || part.position.right != or || part.position.bottom != ob) {
                changed = true;
            }
        }
        if (changed) {
            layoutVersion++;
        }
    }

    public void setupRenderNodes(List<RectF> positions, int count) {
        boolean changed = count != rectRenderNodesCount;
        rectRenderNodesCount = count;

        while (rectRenderNodesCount > rectRenderNodes.size()) {
            rectRenderNodes.add(new SourcePart());
            changed = true;
        }

        for (int a = 0; a < rectRenderNodesCount; a++) {
            final SourcePart part = rectRenderNodes.get(a);
            final int ol = part.position.left, ot = part.position.top, or = part.position.right, ob = part.position.bottom;
            part.setPosition(positions.get(a));
            if (part.position.left != ol || part.position.top != ot || part.position.right != or || part.position.bottom != ob) {
                changed = true;
            }
        }
        if (changed) {
            layoutVersion++;
        }
    }

    private int recordingIndex;
    private Rect recordingPos;

    private RecordingCanvas beginRecordingRect(int index) {
        if (recordingPos != null) {
            throw new IllegalStateException();
        }


        final SourcePart sourcePart = rectRenderNodes.get(index);
        Rect rectF = sourcePart.position;

        recordingPos = rectF;
        recordingIndex = index;

        final int width = Math.max(1, rectF.width() / k);
        final int height = Math.max(1, rectF.height() / k);

        sourcePart.renderNode.setPosition(0, 0, width, height);
        RecordingCanvas c = sourcePart.renderNode.beginRecording(width, height);
        c.scale(1f / k, 1f / k);
        return c;
    }

    private void endRecordingRect() {
        if (recordingPos == null) {
            throw new IllegalStateException();
        }

        final SourcePart sourcePart = rectRenderNodes.get(recordingIndex);
        sourcePart.renderNode.endRecording();
        sourcePart.invalidate();

        recordingPos = null;
    }

    public void drawDebugPositions(Canvas canvas) {
        for (int b = 0; b < rectRenderNodesCount; b++) {
            final SourcePart sourcePart = rectRenderNodes.get(b);
            canvas.drawRect(sourcePart.position, Theme.DEBUG_GREEN_STROKE);
        }
    }
}
