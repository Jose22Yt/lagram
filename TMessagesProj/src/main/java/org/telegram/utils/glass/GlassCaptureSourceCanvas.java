package org.telegram.utils.glass;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.telegram.ui.Components.blur3.DownscaleScrollableNoiseSuppressor;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.messenger.LagramThermalController;
import org.telegram.ui.Components.blur3.capture.IBlur3Capture;
import org.telegram.utils.glass.positions.GlassPositionsArray;
import org.telegram.utils.glass.fade.GlassFadeBlurredDrawable;
import org.telegram.utils.glass.source.GlassSource;

import java.util.ArrayList;

@RequiresApi(api = Build.VERSION_CODES.S)
public class GlassCaptureSourceCanvas {

    public enum SourceIndex {
        BLURRED,
        GLASS,
        FROSTED_GLASS,
        /** The frosted blur without the saturation of the glass, through {@link #setFilteredColorFilter}; captured once requested. */
        FROSTED_FILTERED;

        private boolean isFrosted() {
            return this == FROSTED_GLASS || this == FROSTED_FILTERED;
        }
    }

    public interface Source extends GlassSource,
            GlassFadeBlurredDrawable.GlassFadeDownsampledSource {
        long getChildNodeLayoutVersion();

        void ensureChildNodesRecorded(float left, float top, float right, float bottom);
    }

    private static final int GLASS_DOWNSAMPLE = 4;
    private static final ColorFilter IDENTITY_FILTER = new ColorMatrixColorFilter(new ColorMatrix());
    private static final int FROSTED_GLASS_DOWNSAMPLE = 8;

    private final ArrayList<Position> positions = new ArrayList<>();

    private int positionsCount;
    private long childNodeLayoutVersion = 1L;
    private int lastCaptureRootW = -1;
    private int lastCaptureRootH = -1;

    private IBlur3Capture capture;

    private View rootView;

    private final RenderNode debugRenderNode = new RenderNode("debug");
    private boolean debugViewCreated;
    private final Source blurredSource = new SourceImpl(SourceIndex.BLURRED);
    private final Source glassSource = new SourceImpl(SourceIndex.GLASS);
    private final Source frostedGlassSource = new SourceImpl(SourceIndex.FROSTED_GLASS);
    private final Source frostedFilteredSource = new SourceImpl(SourceIndex.FROSTED_FILTERED);

    private boolean frostedGlassRequested;
    private boolean frostedFilteredRequested;
    private @Nullable ColorFilter frostedFilteredColorFilter;


    public void setRootView(View rootView) {
        this.rootView = rootView;
    }

    public void setCapture(IBlur3Capture capture) {
        this.capture = capture;
    }

    public void setPositions(GlassPositionsArray positionsArray) {
        final int newCount = positionsArray.size();
        boolean layoutChanged = newCount != positionsCount;
        positionsCount = newCount;

        while (positionsCount > positions.size()) {
            positions.add(new Position(positions.size()));
            layoutChanged = true;
        }

        for (int a = 0; a < positionsCount; a++) {
            final Position position = positions.get(a);
            final RectF target = positionsArray.get(a);
            if (!position.originalPosition.equals(target)) {
                layoutChanged = true;
            }
            position.set(target);
            position.setDownsamples(
                    glassDownsample, frostedGlassDownsample, normalizationDownsample,
                    rawGlassRequested && !LagramThermalController.isWarmOrHot());
            position.setFilteredColorFilter(frostedFilteredColorFilter);
            position.setOffsets(
                    glassDownsampleOffsetX,
                    glassDownsampleOffsetY,
                    frostedGlassDownsampleOffsetX,
                    frostedGlassDownsampleOffsetY);
        }
        for (int a = positionsCount, n = positions.size(); a < n; a++) {
            positions.get(a).discardDisplayLists();
        }
        if (layoutChanged) {
            childNodeLayoutVersion++;
        }
    }

    public void discardDisplayLists() {
        for (int a = 0, n = positions.size(); a < n; a++) {
            positions.get(a).discardDisplayLists();
        }
        debugRenderNode.discardDisplayList();
        childNodeLayoutVersion++;
    }

    private boolean allowDownsample;
    private boolean rawGlassRequested;
    private int lastThermalGen = -1;
    private int glassDownsample = GLASS_DOWNSAMPLE;
    private int frostedGlassDownsample = FROSTED_GLASS_DOWNSAMPLE;
    private int normalizationDownsample = FROSTED_GLASS_DOWNSAMPLE;

    public void setAllowDownsample(boolean allowDownsample) {
        if (this.allowDownsample == allowDownsample) {
            return;
        }
        this.allowDownsample = allowDownsample;
        applyEffectiveDownsamples(true);
    }

    private void applyEffectiveDownsamples(boolean force) {
        final int gen = LagramThermalController.getThermalGeneration();
        if (!force && gen == lastThermalGen) {
            return;
        }
        lastThermalGen = gen;
        final int tier = LagramThermalController.getTier();
        final int newFrosted;
        if (tier >= LagramThermalController.TIER_HOT) {
            newFrosted = 12;
        } else if (tier >= LagramThermalController.TIER_WARM) {
            newFrosted = 10;
        } else {
            newFrosted = FROSTED_GLASS_DOWNSAMPLE;
        }
        final int newGlass;
        if (!allowDownsample) {
            // Use 4x (6x when hot) to cut Vulkan Scratch Surface VRAM and fill-rate by 75% without visual loss.
            if (tier >= LagramThermalController.TIER_HOT) {
                newGlass = 6;
            } else {
                newGlass = 4;
            }
        } else {
            if (tier >= LagramThermalController.TIER_HOT) {
                newGlass = 8;
            } else if (tier >= LagramThermalController.TIER_WARM) {
                newGlass = 6;
            } else {
                newGlass = GLASS_DOWNSAMPLE;
            }
        }
        final int newNorm = Math.max(newGlass, newFrosted);
        final boolean needPreBlur = rawGlassRequested && !LagramThermalController.isWarmOrHot();
        if (glassDownsample != newGlass || frostedGlassDownsample != newFrosted || normalizationDownsample != newNorm) {
            childNodeLayoutVersion++;
        }
        glassDownsample = newGlass;
        frostedGlassDownsample = newFrosted;
        normalizationDownsample = newNorm;
        for (int a = 0; a < positionsCount; a++) {
            positions.get(a).setDownsamples(
                    glassDownsample, frostedGlassDownsample, normalizationDownsample, needPreBlur);
        }
        updateOffsets();
    }

    @NonNull
    public Source getSource(@NonNull SourceIndex index) {
        switch (index) {
            case BLURRED:
                if (!rawGlassRequested) {
                    rawGlassRequested = true;
                    applyEffectiveDownsamples(true);
                }
                return blurredSource;
            case GLASS:
                if (!rawGlassRequested) {
                    rawGlassRequested = true;
                    applyEffectiveDownsamples(true);
                }
                return glassSource;
            case FROSTED_GLASS:
                frostedGlassRequested = true;
                return frostedGlassSource;
            case FROSTED_FILTERED:
                frostedFilteredRequested = true;
                return frostedFilteredSource;
            default:
                throw new IllegalArgumentException("Unknown source index: " + index);
        }
    }

    /** The color filter of {@link SourceIndex#FROSTED_FILTERED}, e.g. darkening what is under a button; null for none. */
    public void setFilteredColorFilter(@Nullable ColorFilter colorFilter) {
        if (frostedFilteredColorFilter == colorFilter) {
            return;
        }
        frostedFilteredColorFilter = colorFilter;
        for (int a = 0; a < positionsCount; a++) {
            positions.get(a).setFilteredColorFilter(colorFilter);
        }
    }

    private int glassDownsampleOffsetX;
    private int glassDownsampleOffsetY;
    private int frostedGlassDownsampleOffsetX;
    private int frostedGlassDownsampleOffsetY;
    private int scrollOffsetX;
    private int scrollOffsetY;

    public void setOffset(int dx, int dy) {
        if (scrollOffsetX == dx && scrollOffsetY == dy) {
            return;
        }
        scrollOffsetX = dx;
        scrollOffsetY = dy;
        updateOffsets();
    }

    private void updateOffsets() {
        final int newGlassX = -centeredRemainder(scrollOffsetX, glassDownsample);
        final int newGlassY = -centeredRemainder(scrollOffsetY, glassDownsample);
        final int newFrostedX = -centeredRemainder(scrollOffsetX, frostedGlassDownsample);
        final int newFrostedY = -centeredRemainder(scrollOffsetY, frostedGlassDownsample);
        if (newGlassX == glassDownsampleOffsetX && newGlassY == glassDownsampleOffsetY
                && newFrostedX == frostedGlassDownsampleOffsetX && newFrostedY == frostedGlassDownsampleOffsetY) {
            return;
        }
        glassDownsampleOffsetX = newGlassX;
        glassDownsampleOffsetY = newGlassY;
        frostedGlassDownsampleOffsetX = newFrostedX;
        frostedGlassDownsampleOffsetY = newFrostedY;
        childNodeLayoutVersion++;
        for (int a = 0; a < positionsCount; a++) {
            positions.get(a).setOffsets(
                    glassDownsampleOffsetX,
                    glassDownsampleOffsetY,
                    frostedGlassDownsampleOffsetX,
                    frostedGlassDownsampleOffsetY);
        }
    }

    public void invalidate() {
        if (capture == null || rootView == null) {
            return;
        }
        final int rootW = rootView.getWidth();
        final int rootH = rootView.getHeight();
        if (rootW <= 0 || rootH <= 0) {
            return;
        }
        if (rootW != lastCaptureRootW || rootH != lastCaptureRootH) {
            lastCaptureRootW = rootW;
            lastCaptureRootH = rootH;
            childNodeLayoutVersion++;
        }
        applyEffectiveDownsamples(false);
        for (int a = 0; a < positionsCount; a++) {
            final Position position = positions.get(a);
            position.capture(capture, frostedGlassRequested || frostedFilteredRequested, rootW, rootH);
        }

        if (debugViewCreated) {
            debugRenderNode.setPosition(0, 0, rootW, rootH);
            final RecordingCanvas recordingCanvas = debugRenderNode.beginRecording();
            for (int a = 0; a < positionsCount; a++) {
                final Position position = positions.get(a);
                recordingCanvas.save();
                recordingCanvas.clipRect(position.originalPosition);
                recordingCanvas.translate(
                        position.normalizedPositionGlassWithOffset.left,
                        position.normalizedPositionGlassWithOffset.top);
                recordingCanvas.scale(position.glassDownsample, position.glassDownsample);
                recordingCanvas.drawRenderNode(position.renderNode);
                recordingCanvas.restore();
                recordingCanvas.drawRect(position.originalPosition, Theme.DEBUG_GREEN_STROKE);
                recordingCanvas.drawRect(
                        position.normalizedPositionGlassWithOffset, Theme.DEBUG_RED_STROKE);
            }
            debugRenderNode.endRecording();
        }
    }




    private void drawInline(
            @NonNull Canvas canvas,
            @NonNull SourceIndex index,
            float left,
            float top,
            float right,
            float bottom
    ) {
        for (int a = 0; a < positionsCount; a++) {
            final Position position = positions.get(a);
            if (position.originalPosition.intersects(left, top, right, bottom)) {
                final RectF normalizedPositionWithOffset =
                        position.getNormalizedPositionWithOffset(index);
                final int downsample = position.getDownsample(index);
                position.ensureRecorded(index);
                final RenderNode renderNode = position.getRenderNode(index);

                canvas.save();
                canvas.clipRect(position.originalPosition);
                canvas.translate(
                        normalizedPositionWithOffset.left,
                        normalizedPositionWithOffset.top);
                canvas.scale(downsample, downsample);
                canvas.drawRenderNode(renderNode);
                canvas.restore();
            }
        }
    }

    private void drawDownsampled(
            @NonNull SourceIndex index,
            @NonNull Canvas canvas,
            @NonNull RectF boundsRelativeRoot,
            int targetDownsample,
            float targetOriginX,
            float targetOriginY
    ) {
        for (int a = 0; a < positionsCount; a++) {
            final Position position = positions.get(a);
            if (!RectF.intersects(position.originalPosition, boundsRelativeRoot)) {
                continue;
            }

            final RectF normalizedPositionWithOffset =
                    position.getNormalizedPositionWithOffset(index);
            final int sourceDownsample = position.getDownsample(index);

            canvas.save();
            // a node goes far beyond its position by the padding of the blur, not over the glass next to it;
            // what draws it is on the grid with a padding of its own, up to two pixels of the target
            final float outset = targetDownsample * 2;
            canvas.clipRect(
                    (position.originalPosition.left - outset - targetOriginX) / targetDownsample,
                    (position.originalPosition.top - outset - targetOriginY) / targetDownsample,
                    (position.originalPosition.right + outset - targetOriginX) / targetDownsample,
                    (position.originalPosition.bottom + outset - targetOriginY) / targetDownsample);
            canvas.translate(
                    (normalizedPositionWithOffset.left - targetOriginX) / targetDownsample,
                    (normalizedPositionWithOffset.top - targetOriginY) / targetDownsample
            );

            if (sourceDownsample != targetDownsample) {
                final float scale = sourceDownsample / (float) targetDownsample;
                canvas.scale(scale, scale);
            }

            position.ensureRecorded(index);
            canvas.drawRenderNode(position.getRenderNode(index));
            canvas.restore();
        }
    }

    private final class SourceImpl implements Source {
        @NonNull private final SourceIndex index;

        private SourceImpl(@NonNull SourceIndex index) {
            this.index = index;
        }

        @Override
        public void drawReference(Canvas canvas, float left, float top, float right, float bottom) {
            for (int i = 0; i < positionsCount; i++) {
                Position p = positions.get(i);
                if (!p.originalPosition.intersects(left, top, right, bottom) || !p.rawReference.hasDisplayList()) continue;
                int save = canvas.save();
                canvas.clipRect(p.originalPosition);
                canvas.translate(p.normalizedPositionGlassWithOffset.left, p.normalizedPositionGlassWithOffset.top);
                canvas.scale(p.glassDownsample, p.glassDownsample);
                canvas.drawRenderNode(p.rawReference);
                canvas.restoreToCount(save);
            }
        }

        @Override
        public void draw(
                @NonNull Canvas canvas,
                float left,
                float top,
                float right,
                float bottom
        ) {
            drawInline(canvas, index, left, top, right, bottom);
        }

        @Override
        public boolean isDownsampledSourceSupported() {
            return true;
        }

        @Override
        public int getDownsample() {
            return index.isFrosted()
                    ? frostedGlassDownsample : glassDownsample;
        }

        @Override
        public int getDownsampleOffsetX() {
            return index.isFrosted()
                    ? frostedGlassDownsampleOffsetX : glassDownsampleOffsetX;
        }

        @Override
        public int getDownsampleOffsetY() {
            return index.isFrosted()
                    ? frostedGlassDownsampleOffsetY : glassDownsampleOffsetY;
        }

        @Override
        public void drawDownsampled(
                @NonNull Canvas canvas,
                @NonNull RectF boundsRelativeRoot,
                int targetDownsample,
                float targetOriginX,
                float targetOriginY
        ) {
            GlassCaptureSourceCanvas.this.drawDownsampled(
                    index,
                    canvas,
                    boundsRelativeRoot,
                    targetDownsample,
                    targetOriginX,
                    targetOriginY);
        }

        @Override
        public long getChildNodeLayoutVersion() {
            return childNodeLayoutVersion;
        }

        @Override
        public void ensureChildNodesRecorded(float left, float top, float right, float bottom) {
            for (int a = 0; a < positionsCount; a++) {
                final Position position = positions.get(a);
                if (position.originalPosition.intersects(left, top, right, bottom)) {
                    position.ensureRecorded(index);
                }
            }
        }
    }



    public View createDebugView(Context context) {
        debugViewCreated = true;
        return new GlassCaptureDebugView(context, debugRenderNode);
    }

    private static class Position {
        public final RectF originalPosition = new RectF();

        public final Rect normalizedPosition = new Rect();

        public final RectF normalizedPositionGlassWithOffset = new RectF();
        /** Within the root: nothing is captured past it, and the heavy blur would pull that transparency in. */
        public final RectF normalizedPositionFrostedGlassWithOffset = new RectF();

        final RenderNode rawReference = new RenderNode("Lagram raw content");
        public final RenderNode renderNode;
        public final RenderNode renderNodeGlassFrosted;
        /**
         * The capture through the color filter, and its frosted blur over it: as the frosted glass, the blur is of a node
         * with an effect of its own. A blur of the capture node itself was lost (the filter of the same node was not).
         */
        public final RenderNode renderNodeFiltered;
        public final RenderNode renderNodeFrostedFiltered;
        private @Nullable ColorFilter filteredColorFilter;

        public int glassWidth;
        public int glassHeight;
        public int frostedGlassWidth;
        public int frostedGlassHeight;
        private int lastNodeGlassW = -1, lastNodeGlassH = -1;
        private int lastNodeFrostedW = -1, lastNodeFrostedH = -1;
        private int lastNodeFilteredW = -1, lastNodeFilteredH = -1;
        private int lastNodeFrostedFilteredW = -1, lastNodeFrostedFilteredH = -1;
        private float lastFrostedTx = Float.NaN, lastFrostedTy = Float.NaN, lastFrostedScale = Float.NaN;
        private float lastFrostedFilteredTx = Float.NaN, lastFrostedFilteredTy = Float.NaN, lastFrostedFilteredScale = Float.NaN;
        private boolean frostedDirty = true;
        private boolean frostedFilteredDirty = true;

        public int glassDownsample;
        public int frostedGlassDownsample;
        private boolean frostNight;
        public int normalizationDownsample = 1;

        public Position(int index) {
            renderNode = new RenderNode("cap-" + index);
            renderNodeGlassFrosted = new RenderNode("glass-frosted-" + index);
            renderNodeFiltered = new RenderNode("filtered-" + index);
            renderNodeFrostedFiltered = new RenderNode("frosted-filtered-" + index);
        }

        @NonNull
        public RectF getNormalizedPositionWithOffset(@NonNull SourceIndex index) {
            return index.isFrosted()
                    ? normalizedPositionFrostedGlassWithOffset
                    : normalizedPositionGlassWithOffset;
        }

        public int getDownsample(@NonNull SourceIndex index) {
            return index.isFrosted()
                    ? frostedGlassDownsample : glassDownsample;
        }

        @NonNull
        public RenderNode getRenderNode(@NonNull SourceIndex index) {
            switch (index) {
                case BLURRED:
                case GLASS:
                    return renderNode;
                case FROSTED_GLASS:
                    return renderNodeGlassFrosted;
                case FROSTED_FILTERED:
                    return renderNodeFrostedFiltered;
                default:
                    throw new IllegalArgumentException("Unknown source index: " + index);
            }
        }

        private final RectF paddedPosition = new RectF();

        private float glassRadius;
        private float frostedGlassRadius;

        private int glassOffsetX, glassOffsetY;
        private int frostedGlassOffsetX, frostedGlassOffsetY;

        private boolean glassPreBlurEnabled = true;

        public void setDownsamples(
                int glassDownsample,
                int frostedGlassDownsample,
                int normalizationDownsample,
                boolean enableGlassPreBlur
        ) {
            if (this.glassDownsample != glassDownsample || this.glassPreBlurEnabled != enableGlassPreBlur) {
                this.glassDownsample = glassDownsample;
                this.glassPreBlurEnabled = enableGlassPreBlur;
                glassRadius = enableGlassPreBlur ? blurRadiusForDownsample(dpf2(1.6f), glassDownsample) : 0f;
                if (glassRadius > 0f) {
                    renderNode.setRenderEffect(RenderEffect.createBlurEffect(
                            glassRadius, glassRadius, Shader.TileMode.CLAMP));
                } else {
                    renderNode.setRenderEffect(null);
                }
            }
            boolean night = DownscaleScrollableNoiseSuppressor.isFrostNight();
            if (this.frostedGlassDownsample != frostedGlassDownsample || frostNight != night) {
                frostNight = night;
                this.frostedGlassDownsample = frostedGlassDownsample;
                frostedGlassRadius = blurRadiusForDownsample(
                        DownscaleScrollableNoiseSuppressor.concaveRadiusPx(), frostedGlassDownsample);
                if (frostedGlassRadius > 0f) {
                    final RenderEffect frostedBlur = RenderEffect.createBlurEffect(
                            frostedGlassRadius, frostedGlassRadius, Shader.TileMode.CLAMP);
                    renderNodeGlassFrosted.setRenderEffect(RenderEffect.createChainEffect(
                            DownscaleScrollableNoiseSuppressor.concaveSaturation(),
                            frostedBlur));
                    renderNodeFrostedFiltered.setRenderEffect(frostedBlur);
                } else {
                    renderNodeGlassFrosted.setRenderEffect(DownscaleScrollableNoiseSuppressor.concaveSaturation());
                    renderNodeFrostedFiltered.setRenderEffect(null);
                }
            }
            this.normalizationDownsample = normalizationDownsample;
        }

        public void setFilteredColorFilter(@Nullable ColorFilter colorFilter) {
            if (filteredColorFilter != colorFilter) {
                filteredColorFilter = colorFilter;
                renderNodeFiltered.setRenderEffect(
                        colorFilter != null ? RenderEffect.createColorFilterEffect(colorFilter) : null);
            }
        }

        public void setOffsets(
                int glassOffsetX,
                int glassOffsetY,
                int frostedGlassOffsetX,
                int frostedGlassOffsetY
        ) {
            this.glassOffsetX = glassOffsetX;
            this.glassOffsetY = glassOffsetY;
            this.frostedGlassOffsetX = frostedGlassOffsetX;
            this.frostedGlassOffsetY = frostedGlassOffsetY;
        }

        public void set(RectF position) {
            originalPosition.set(position);
        }

        public void capture(IBlur3Capture capture, boolean frostedRequested, int rootWidth, int rootHeight) {
            final int frostedPad = frostedRequested
                    ? Math.min(blurPadding(frostedGlassRadius, frostedGlassDownsample), org.telegram.messenger.AndroidUtilities.dp(24))
                    : 0;
            final int padding = blurPadding(glassRadius, glassDownsample)
                    + frostedPad
                    + normalizationDownsample / 2 + 1;
            paddedPosition.set(originalPosition);
            paddedPosition.inset(-padding, -padding);
            normalizePosition(
                    paddedPosition, normalizedPosition, normalizationDownsample);

            normalizedPositionGlassWithOffset.set(normalizedPosition);
            normalizedPositionGlassWithOffset.offset(glassOffsetX, glassOffsetY);
            normalizedPositionFrostedGlassWithOffset.set(normalizedPosition);
            normalizedPositionFrostedGlassWithOffset.offset(
                    frostedGlassOffsetX, frostedGlassOffsetY);
            clipToRoot(normalizedPositionFrostedGlassWithOffset, frostedGlassDownsample, rootWidth, rootHeight);

            glassWidth = Math.max(1, normalizedPosition.width() / glassDownsample);
            glassHeight = Math.max(1, normalizedPosition.height() / glassDownsample);
            frostedGlassWidth = Math.max(1, Math.round(normalizedPositionFrostedGlassWithOffset.width() / frostedGlassDownsample));
            frostedGlassHeight = Math.max(1, Math.round(normalizedPositionFrostedGlassWithOffset.height() / frostedGlassDownsample));

            final boolean glassGeomChanged = glassWidth != lastNodeGlassW || glassHeight != lastNodeGlassH;
            if (glassGeomChanged) {
                lastNodeGlassW = glassWidth;
                lastNodeGlassH = glassHeight;
                renderNode.setPosition(0, 0, glassWidth, glassHeight);
                rawReference.setPosition(0, 0, glassWidth, glassHeight);
            }
            RecordingCanvas raw = rawReference.beginRecording();
            try {
                raw.scale(1f / glassDownsample, 1f / glassDownsample);
                raw.translate(-normalizedPositionGlassWithOffset.left, -normalizedPositionGlassWithOffset.top);
                capture.capture(raw, normalizedPositionGlassWithOffset);
            } finally {
                rawReference.endRecording();
            }
            if (glassGeomChanged || !renderNode.hasDisplayList()) {
                RecordingCanvas filtered = renderNode.beginRecording();
                try {
                    filtered.drawRenderNode(rawReference);
                } finally {
                    renderNode.endRecording();
                }
            }

            // Frosted wrapper RenderNodes only reference renderNode via drawRenderNode(); HWUI automatically
            // re-renders them when renderNode's display list changes, so only re-record when geometry changes.
        }

        public void ensureRecorded(@NonNull SourceIndex index) {
            if (!index.isFrosted() || glassWidth <= 0 || glassHeight <= 0 || frostedGlassWidth <= 0 || frostedGlassHeight <= 0 || !renderNode.hasDisplayList()) {
                return;
            }
            final float tx = (normalizedPositionGlassWithOffset.left
                    - normalizedPositionFrostedGlassWithOffset.left)
                    / frostedGlassDownsample;
            final float ty = (normalizedPositionGlassWithOffset.top
                    - normalizedPositionFrostedGlassWithOffset.top)
                    / frostedGlassDownsample;
            final float scale = glassDownsample != frostedGlassDownsample
                    ? (glassDownsample / (float) frostedGlassDownsample)
                    : 1f;
            if (index == SourceIndex.FROSTED_GLASS) {
                final boolean geomChanged = frostedGlassWidth != lastNodeFrostedW
                        || frostedGlassHeight != lastNodeFrostedH
                        || tx != lastFrostedTx
                        || ty != lastFrostedTy
                        || scale != lastFrostedScale;
                if (!frostedDirty && !geomChanged && renderNodeGlassFrosted.hasDisplayList()) {
                    return;
                }
                frostedDirty = false;
                if (frostedGlassWidth != lastNodeFrostedW || frostedGlassHeight != lastNodeFrostedH) {
                    lastNodeFrostedW = frostedGlassWidth;
                    lastNodeFrostedH = frostedGlassHeight;
                    renderNodeGlassFrosted.setPosition(0, 0, frostedGlassWidth, frostedGlassHeight);
                }
                lastFrostedTx = tx;
                lastFrostedTy = ty;
                lastFrostedScale = scale;
                RecordingCanvas recordingCanvas = renderNodeGlassFrosted.beginRecording();
                try {
                    recordingCanvas.translate(tx, ty);
                    if (scale != 1f) {
                        recordingCanvas.scale(scale, scale);
                    }
                    recordingCanvas.drawRenderNode(renderNode);
                } finally {
                    renderNodeGlassFrosted.endRecording();
                }
            } else if (index == SourceIndex.FROSTED_FILTERED) {
                final boolean filteredGeomChanged = glassWidth != lastNodeFilteredW
                        || glassHeight != lastNodeFilteredH
                        || !renderNodeFiltered.hasDisplayList();
                final boolean frostedGeomChanged = frostedGlassWidth != lastNodeFrostedFilteredW
                        || frostedGlassHeight != lastNodeFrostedFilteredH
                        || tx != lastFrostedFilteredTx
                        || ty != lastFrostedFilteredTy
                        || scale != lastFrostedFilteredScale
                        || !renderNodeFrostedFiltered.hasDisplayList();
                final boolean needFiltered = frostedFilteredDirty || filteredGeomChanged;
                final boolean needFrosted = frostedFilteredDirty || frostedGeomChanged;
                if (!needFiltered && !needFrosted) {
                    return;
                }
                frostedFilteredDirty = false;
                if (needFiltered) {
                    if (glassWidth != lastNodeFilteredW || glassHeight != lastNodeFilteredH) {
                        lastNodeFilteredW = glassWidth;
                        lastNodeFilteredH = glassHeight;
                        renderNodeFiltered.setPosition(0, 0, glassWidth, glassHeight);
                    }
                    RecordingCanvas recordingCanvas = renderNodeFiltered.beginRecording();
                    try {
                        recordingCanvas.drawRenderNode(renderNode);
                    } finally {
                        renderNodeFiltered.endRecording();
                    }
                }
                if (needFrosted) {
                    if (frostedGlassWidth != lastNodeFrostedFilteredW || frostedGlassHeight != lastNodeFrostedFilteredH) {
                        lastNodeFrostedFilteredW = frostedGlassWidth;
                        lastNodeFrostedFilteredH = frostedGlassHeight;
                        renderNodeFrostedFiltered.setPosition(0, 0, frostedGlassWidth, frostedGlassHeight);
                    }
                    lastFrostedFilteredTx = tx;
                    lastFrostedFilteredTy = ty;
                    lastFrostedFilteredScale = scale;
                    RecordingCanvas recordingCanvas = renderNodeFrostedFiltered.beginRecording();
                    try {
                        recordingCanvas.translate(tx, ty);
                        if (scale != 1f) {
                            recordingCanvas.scale(scale, scale);
                        }
                        recordingCanvas.drawRenderNode(filteredColorFilter != null ? renderNodeFiltered : renderNode);
                    } finally {
                        renderNodeFrostedFiltered.endRecording();
                    }
                }
            }
        }

        public void discardDisplayLists() {
            if (renderNode.hasDisplayList()) {
                rawReference.discardDisplayList();
                renderNode.discardDisplayList();
            }
            if (renderNodeGlassFrosted.hasDisplayList()) {
                renderNodeGlassFrosted.discardDisplayList();
            }
            if (renderNodeFiltered.hasDisplayList()) {
                renderNodeFiltered.discardDisplayList();
            }
            if (renderNodeFrostedFiltered.hasDisplayList()) {
                renderNodeFrostedFiltered.discardDisplayList();
            }
            lastNodeGlassW = lastNodeGlassH = -1;
            lastNodeFrostedW = lastNodeFrostedH = -1;
            lastNodeFilteredW = lastNodeFilteredH = -1;
            lastNodeFrostedFilteredW = lastNodeFrostedFilteredH = -1;
            lastFrostedTx = lastFrostedTy = lastFrostedScale = Float.NaN;
            lastFrostedFilteredTx = lastFrostedFilteredTy = lastFrostedFilteredScale = Float.NaN;
            frostedDirty = true;
            frostedFilteredDirty = true;
        }

        /** Shrinks the rect into the root by whole downsampled pixels, so it stays on the downsample grid. */
        private static void clipToRoot(RectF rect, int downsample, int rootWidth, int rootHeight) {
            if (rect.left < 0) {
                rect.left += (float) Math.ceil(-rect.left / downsample) * downsample;
            }
            if (rect.top < 0) {
                rect.top += (float) Math.ceil(-rect.top / downsample) * downsample;
            }
            if (rootWidth > 0 && rect.right > rootWidth) {
                rect.right -= (float) Math.ceil((rect.right - rootWidth) / downsample) * downsample;
            }
            if (rootHeight > 0 && rect.bottom > rootHeight) {
                rect.bottom -= (float) Math.ceil((rect.bottom - rootHeight) / downsample) * downsample;
            }
        }
    }

    private static int blurPadding(float effectRadius, int downsample) {
        if (effectRadius <= 0f) {
            return 0;
        }

        float sigma = 0.57735f * effectRadius + 0.5f;
        int kernelRadius = (int) Math.ceil(3f * sigma);
        return kernelRadius * downsample;
    }

    private static void normalizePosition(RectF pos, Rect out, int n) {
        if (n <= 0) {
            throw new IllegalArgumentException("n must be positive");
        }

        out.left   = (int) Math.floor(pos.left   / n) * n;
        out.top    = (int) Math.floor(pos.top    / n) * n;
        out.right  = (int) Math.ceil(pos.right  / n) * n;
        out.bottom = (int) Math.ceil(pos.bottom / n) * n;
    }

    private static int centeredRemainder(int value, int downsample) {
        int remainder = value % downsample;
        if (remainder > downsample / 2) {
            remainder -= downsample;
        } else if (remainder < -downsample / 2) {
            remainder += downsample;
        }
        return remainder;
    }

    private static float blurRadiusForDownsample(float radius, int downsample) {
        if (radius <= 0f) {
            return 0f;
        }

        float sigma = (0.57735f * radius + 0.5f) / downsample;
        return Math.max(0f, (sigma - 0.5f) / 0.57735f);
    }

    private final static class GlassCaptureDebugView extends View {
        private final RenderNode renderNode;

        public GlassCaptureDebugView(Context context, RenderNode renderNode) {
            super(context);
            this.renderNode = renderNode;
        }

        @Override
        protected void onDraw(@NonNull Canvas recordingCanvas) {
            super.onDraw(recordingCanvas);
            if (recordingCanvas.isHardwareAccelerated()) {
                recordingCanvas.drawRenderNode(renderNode);
            }
        }
    }
}
