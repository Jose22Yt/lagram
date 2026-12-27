package org.telegram.ui.Components;

import org.telegram.ui.lagram.LagramGraphite;

import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.GlassRim;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.utils.glass.BaseFragmentSimpleGlass;
import org.telegram.utils.glass.GlassCaptureSourceCanvas;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.GlassSettings;
import org.telegram.utils.glass.fade.GlassFadeBlurredDrawable;
import org.telegram.utils.glass.source.GlassSource;
import org.telegram.utils.glass.source.GlassSourceCrossfade;

import me.vkryl.core.reference.ReferenceList;

/**
 * The glass of the profile's buttons: the action buttons, the music pills and the header's buttons are made of the same thing.
 * Over the colored header it is the picture of the profile's cards (or the button color of the peer: a tint, or a radial gradient),
 * over the expanded photo it is the photo under the button, blurred, more saturated and darker. The header's buttons go over
 * to the glass of the simple screens when the header becomes one.
 * <p>
 * The capture is there with the blur off too: the buttons have no other look over the photo, so they ignore the power saving.
 * Without a capture (before Android 12) the photo under them is darkened as the capture has it, without the blur.
 */
public final class ProfileButtonsGlass {
    /** What the photo under the buttons goes through, as the blur of the photo under the action buttons had it. */
    private static final float PHOTO_SATURATION = .65f;
    private static final float PHOTO_BRIGHTNESS = .5f;

    private static final float[] IDENTITY = new ColorMatrix().getArray();
    private static final float[] PHOTO_MATRIX;

    static {
        final ColorMatrix matrix = new ColorMatrix();
        AndroidUtilities.adjustSaturationColorMatrix(matrix, PHOTO_SATURATION);
        AndroidUtilities.multiplyBrightnessColorMatrix(matrix, PHOTO_BRIGHTNESS);
        PHOTO_MATRIX = matrix.getArray();
    }

    /** Transparent: the color is the source's, the action buttons have no stroke and no shadow. */
    public static final BlurredBackgroundColorProvider NO_COLORS = new BlurredBackgroundColorProvider() {
        @Override
        public int getShadowColor() {
            final GlassSettings gs = GlassEngine.getCurrentGlassSettings();
            if (!gs.isBlurEnabled && !gs.isLiquidGlassEnabled) {
                return 0;
            }
            return 0x28000000;
        }

        @Override
        public int getBackgroundColor() {
            return 0;
        }

        @Override
        public int getStrokeColorTop() {
            if (org.telegram.messenger.LagramConfig.profileV2Enabled
                    && org.telegram.messenger.LagramConfig.profileRimStyle == org.telegram.messenger.LagramConfig.PROFILE_RIM_OFF) {
                return 0;
            }
            return Theme.isCurrentThemeDark() ? 0x8CFFFFFF : 0xFFFFFFFF;
        }

        @Override
        public int getStrokeColorBottom() {
            return 0;
        }
    };

    /** {@link GlassCaptureSourceCanvas} (Android 12+), null without a capture. */
    @Nullable
    private final Object captureCanvas;
    @Nullable
    private final GlassSource photoSource;

    private final Source actionsSource;
    private final Source headerSource;

    /** Native Lagram Glass shared by the round actions and the music pills. */
    public final BlurredBackgroundDrawableViewFactory actionsFactory;
    /** The header's buttons: the lens of the simple screens, their glass once the header is one. */
    public final BlurredBackgroundDrawableViewFactory headerFactory;
    /** The menus of the header's buttons: the glass of the button going over to the frosted glass of the open menu. */
    public final BlurredBackgroundDrawableViewFactory menuFactory;
    public final GlassSourceCrossfade menuSource;
    /** The tabs of the media: the cards' picture over the colours, the glass of the simple screens otherwise; no lens. */
    public final BlurredBackgroundDrawableViewFactory tabsFactory;

    private final ReferenceList<View> views = new ReferenceList<>();
    private final ReferenceList<BlurredBackgroundDrawable> drawables = new ReferenceList<>();

    private int buttonColor;
    private boolean hasColorById;
    @Nullable
    private GlassSource coloredSource;
    private float photoProgress;
    private float simpleProgress;
    private final float[] photoMatrixScratch = new float[IDENTITY.length];
    private float coloredProgress;

    public ProfileButtonsGlass(@NonNull GlassEngine engine, @NonNull BaseFragmentSimpleGlass simpleGlass) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            simpleGlass.setCaptureIgnoresBlurSetting(false);
            captureCanvas = simpleGlass.getCaptureSourceCanvas();
            photoSource = captureCanvas != null ? getFilteredSource(captureCanvas) : null;
        } else {
            captureCanvas = null;
            photoSource = null;
        }

        actionsSource = new Source(null);
        headerSource = new Source(new SettingsSource(simpleGlass.factory));

        actionsFactory = createFactory(engine, actionsSource);
        actionsFactory.setLiquidGlassEffectAllowed(true);
        headerFactory = createFactory(engine, headerSource);
        headerFactory.setLiquidGlassEffectAllowed(true);

        menuSource = new GlassSourceCrossfade(headerSource, new SettingsSource(simpleGlass.frostedFactory));
        menuFactory = createFactory(engine, menuSource);
        menuFactory.setLiquidGlassEffectAllowed(true);

        tabsFactory = createFactory(engine, new TabsSource(new SettingsSource(simpleGlass.factory)));
    }

    private BlurredBackgroundDrawableViewFactory createFactory(GlassEngine engine, GlassSource source) {
        final BlurredBackgroundDrawableViewFactory factory = new BlurredBackgroundDrawableViewFactory(source);
        factory.setGlassEngine(engine);
        factory.setLinkedViewsRef(views);
        factory.setLinkedDrawablesRef(drawables);
        return factory;
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private static GlassSource getFilteredSource(Object captureCanvas) {
        return ((GlassCaptureSourceCanvas) captureCanvas).getSource(GlassCaptureSourceCanvas.SourceIndex.FROSTED_FILTERED);
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private static void setFilter(Object captureCanvas, @Nullable ColorMatrixColorFilter filter) {
        ((GlassCaptureSourceCanvas) captureCanvas).setFilteredColorFilter(filter);
    }

    /** The color of the buttons over the colored header, see {@code ProfileActivity.TopView}. */
    public void setButtonColor(int color, boolean hasColorById) {
        if (buttonColor != color || this.hasColorById != hasColorById) {
            buttonColor = color;
            this.hasColorById = hasColorById;
            invalidate();
        }
    }

    /**
     * The profile's colours under the buttons over the colored header, in the coordinates of the screen: the picture of
     * the cards of the list, so the buttons are of their colour. Without it, the button color.
     */
    public void setColoredSource(@Nullable GlassSource source) {
        if (coloredSource != source) {
            coloredSource = source;
            invalidate();
        }
    }

    /** How much the profile's colours are on the screen: the tabs go over from the simple glass to the colored source. */
    public void setColoredProgress(float progress) {
        if (coloredProgress != progress) {
            final boolean wasColored = coloredProgress >= 0.5f;
            coloredProgress = progress;
            if (wasColored != (progress >= 0.5f)) {
                updateLinkedColors();
            }
            invalidate();
        }
    }

    /** The colored source has a new picture. */
    public void invalidateColoredSource() {
        if (coloredSource != null && hasColorById) {
            invalidate();
        }
    }

    public int getButtonColor() {
        return buttonColor;
    }

    private float lastFilterProgress = -1f;
    private boolean lastFilterBlurOn;

    /** 0 over the colored header, 1 over the expanded photo. */
    public void setPhotoProgress(float progress) {
        if (photoProgress != progress && (progress <= 0f || progress >= 1f || Math.abs(photoProgress - progress) >= 0.001f)) {
            final boolean wasPhoto = photoProgress >= 0.5f;
            photoProgress = progress;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && captureCanvas != null) {
                final boolean blurOn = GlassEngine.getCurrentGlassSettings().isBlurEnabled;
                final boolean boundary = (progress <= 0f && lastFilterProgress > 0f) || (progress >= 1f && lastFilterProgress < 1f);
                if (lastFilterProgress < 0f || lastFilterBlurOn != blurOn || boundary || Math.abs(progress - lastFilterProgress) >= 0.02f) {
                    lastFilterProgress = progress;
                    lastFilterBlurOn = blurOn;
                    setFilter(captureCanvas, blurOn && progress > 0 ? new ColorMatrixColorFilter(lerp(IDENTITY, PHOTO_MATRIX, progress, photoMatrixScratch)) : null);
                }
            }
            if (wasPhoto != (progress >= 0.5f)) {
                updateLinkedColors();
            }
            invalidate();
        }
    }

    /** 0 for the profile's own header, 1 where the header is the glass of the simple screens; the header's buttons only. */
    public void setSimpleProgress(float progress) {
        if (simpleProgress != progress) {
            final boolean wasSimple = simpleProgress >= 0.5f;
            simpleProgress = progress;
            if (wasSimple != (progress >= 0.5f)) {
                updateLinkedColors();
            }
            invalidate();
        }
    }

    private void updateLinkedColors() {
        for (BlurredBackgroundDrawable drawable : drawables) {
            drawable.updateColors();
        }
    }

    /** Refreshes photo capture filter and all linked drawables after a live Glass/Blur/Theme mode change. */
    public void onGlassSettingsChanged() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && captureCanvas != null) {
            final boolean blurOn = GlassEngine.getCurrentGlassSettings().isBlurEnabled;
            lastFilterProgress = photoProgress;
            lastFilterBlurOn = blurOn;
            setFilter(captureCanvas, blurOn && photoProgress > 0f
                    ? new ColorMatrixColorFilter(lerp(IDENTITY, PHOTO_MATRIX, photoProgress, photoMatrixScratch))
                    : null);
        }
        for (BlurredBackgroundDrawable drawable : drawables) {
            drawable.updateColors();
            drawable.invalidateDisplayList();
        }
        for (View view : views) {
            view.invalidate();
        }
    }

    /** The drawables record the source into their display lists: they are recorded again for its new state without wiping rim caches per scroll frame. */
    private void invalidate() {
        for (BlurredBackgroundDrawable drawable : drawables) {
            drawable.invalidateDisplayList();
        }
        for (View view : views) {
            view.invalidate();
        }
    }

    private static float[] lerp(float[] from, float[] to, float t, float[] out) {
        for (int i = 0; i < out.length; i++) {
            out[i] = AndroidUtilities.lerp(from[i], to[i], t);
        }
        return out;
    }

    private final Theme.ResourcesProvider pearlProfileTheme = new Theme.ResourcesProvider() {
        @Override
        public int getColor(int key) {
            return Theme.getColor(key);
        }

        @Override
        public boolean isDark() {
            return Theme.isCurrentThemeDark() || photoProgress >= 0.5f;
        }
    };

    private final Theme.ResourcesProvider pearlTabsTheme = new Theme.ResourcesProvider() {
        @Override
        public int getColor(int key) {
            return Theme.getColor(key);
        }

        @Override
        public boolean isDark() {
            return Theme.isCurrentThemeDark();
        }
    };

    private final class TabsSource implements GlassSource, BlurredBackgroundDrawableViewFactory.DrawableOwner {
        private final GlassSource simpleSource;

        private TabsSource(GlassSource simpleSource) {
            this.simpleSource = simpleSource;
        }

        @Override
        public BlurredBackgroundDrawable createDrawable() {
            final BlurredBackgroundDrawable d = new BlurredBackgroundDrawable(this);
            d.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, pearlTabsTheme);
            return d;
        }

        @Override
        public void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom) {
            final float colored = coloredSource != null ? coloredProgress : 0f;
            if (colored < 1f) {
                simpleSource.draw(canvas, left, top, right, bottom);
            }
            if (colored > 0f) {
                if (colored < 1f) {
                    canvas.saveLayerAlpha(left, top, right, bottom, (int) (0xFF * colored));
                }
                coloredSource.draw(canvas, left, top, right, bottom);
                if (colored < 1f) {
                    canvas.restore();
                }
            }
        }
    }

    /** The source of a factory for the glass settings as they are now. */
    private static final class SettingsSource implements GlassSource, GlassFadeBlurredDrawable.GlassFadeDownsampledSource {
        private final BlurredBackgroundDrawableViewFactory factory;

        private SettingsSource(BlurredBackgroundDrawableViewFactory factory) {
            this.factory = factory;
        }

        private GlassSource current() {
            final GlassSettings settings = GlassEngine.getCurrentGlassSettings();
            if (!settings.isBlurEnabled) {
                return factory.getStaticSource();
            }
            return settings.isLiquidGlassEnabled && Build.VERSION.SDK_INT >= 33 ? factory.getSource() : factory.getFrostedSource();
        }

        @Override
        public void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom) {
            current().draw(canvas, left, top, right, bottom);
        }

        @Override
        public boolean isDownsampledSourceSupported() {
            final GlassSource current = current();
            return current instanceof GlassFadeBlurredDrawable.GlassFadeDownsampledSource
                && ((GlassFadeBlurredDrawable.GlassFadeDownsampledSource) current).isDownsampledSourceSupported();
        }

        @Override
        public int getDownsample() {
            return ((GlassFadeBlurredDrawable.GlassFadeDownsampledSource) current()).getDownsample();
        }

        @Override
        public int getDownsampleOffsetX() {
            return ((GlassFadeBlurredDrawable.GlassFadeDownsampledSource) current()).getDownsampleOffsetX();
        }

        @Override
        public int getDownsampleOffsetY() {
            return ((GlassFadeBlurredDrawable.GlassFadeDownsampledSource) current()).getDownsampleOffsetY();
        }

        @Override
        public void drawDownsampled(@NonNull Canvas canvas, @NonNull RectF boundsRelativeRoot, int targetDownsample, float targetOriginX, float targetOriginY) {
            ((GlassFadeBlurredDrawable.GlassFadeDownsampledSource) current()).drawDownsampled(canvas, boundsRelativeRoot, targetDownsample, targetOriginX, targetOriginY);
        }
    }

    private final class Source implements GlassSource, BlurredBackgroundDrawableViewFactory.DrawableOwner, GlassFadeBlurredDrawable.GlassFadeDownsampledSource {
        @Nullable
        private final GlassSource simpleSource;

        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dimPaint = new Paint();
        private final Matrix gradientMatrix = new Matrix();
        private RadialGradient gradient;
        private int gradientColor;

        private Source(@Nullable GlassSource simpleSource) {
            this.simpleSource = simpleSource;
        }

        @Override
        public BlurredBackgroundDrawable createDrawable() {
            final BlurredBackgroundDrawable d = new BlurredBackgroundDrawable(this);
            d.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, pearlProfileTheme);
            return d;
        }

        @Override
        public void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom) {
            final float simple = simpleSource != null ? simpleProgress : 0f;
            if (simple < 1f) {
                final boolean blurEnabled = GlassEngine.getCurrentGlassSettings().isBlurEnabled;
                if (LagramGraphite.enabled()) {
                    boolean dark = Theme.isCurrentThemeDark();
                    dimPaint.setColor(androidx.core.graphics.ColorUtils.blendARGB(
                            LagramGraphite.surface(dark), LagramGraphite.surface(true), photoProgress));
                    canvas.drawRect(left, top, right, bottom, dimPaint);
                } else if (!blurEnabled) {
                    // Solid opaque graphite charcoal in Dark/expanded-photo headers, cool-grey in Light headers
                    final boolean lightButton = !Theme.isCurrentThemeDark();
                    final int baseColor = lightButton
                            ? org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl.IOS27_OFF_GREY_CONTROL
                            : org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl.IOS27_OFF_CHARCOAL_CONTROL;
                    final int fillColor = (lightButton && photoProgress > 0f)
                            ? androidx.core.graphics.ColorUtils.blendARGB(
                                    baseColor,
                                    org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl.IOS27_OFF_CHARCOAL_CONTROL,
                                    photoProgress)
                            : baseColor;
                    dimPaint.setColor(fillColor);
                    canvas.drawRect(left, top, right, bottom, dimPaint);
                } else {
                    final boolean photo = photoSource != null && canvas.isHardwareAccelerated();
                    if (photo) {
                        photoSource.draw(canvas, left, top, right, bottom);
                    } else if (photoProgress > 0) {
                        dimPaint.setColor(Theme.multAlpha(0xFF000000, (1f - PHOTO_BRIGHTNESS) * photoProgress));
                        canvas.drawRect(left, top, right, bottom, dimPaint);
                    }
                    final float fill = (1f - photoProgress) * (photo ? 0.68f : 1f);
                    if (fill > 0) {
                        if (Theme.isCurrentThemeDark()) {
                            drawFill(canvas, left, top, right, bottom, fill, 0);
                        } else if (!photo) {
                            fillPaint.setShader(null);
                            fillPaint.setColor(Theme.multAlpha(0xFFF4F6FA, fill * 0.72f));
                            canvas.drawRect(left, top, right, bottom, fillPaint);
                        }
                    }
                }
            }
            if (simple > 0f) {
                if (simple < 1f) {
                    canvas.saveLayerAlpha(left, top, right, bottom, (int) (0xFF * simple));
                }
                simpleSource.draw(canvas, left, top, right, bottom);
                if (simple < 1f) {
                    canvas.restore();
                }
            }
        }

        /* Downsampled, for the lens: the finer of the photo and the simple glass, the other one is on its grid */

        @Nullable
        private GlassFadeBlurredDrawable.GlassFadeDownsampledSource photoDownsampled() {
            return photoSource instanceof GlassFadeBlurredDrawable.GlassFadeDownsampledSource
                ? (GlassFadeBlurredDrawable.GlassFadeDownsampledSource) photoSource : null;
        }

        @Nullable
        private GlassFadeBlurredDrawable.GlassFadeDownsampledSource simpleDownsampled() {
            return simpleSource instanceof GlassFadeBlurredDrawable.GlassFadeDownsampledSource
                ? (GlassFadeBlurredDrawable.GlassFadeDownsampledSource) simpleSource : null;
        }

        @Override
        public boolean isDownsampledSourceSupported() {
            if (!GlassEngine.getCurrentGlassSettings().isBlurEnabled) {
                return false;
            }
            final GlassFadeBlurredDrawable.GlassFadeDownsampledSource photo = photoDownsampled(), simple = simpleDownsampled();
            return photo != null && photo.isDownsampledSourceSupported() && photo.getDownsample() > 1
                && (simpleSource == null || simple != null && simple.isDownsampledSourceSupported());
        }

        @Nullable
        private GlassFadeBlurredDrawable.GlassFadeDownsampledSource finer() {
            final GlassFadeBlurredDrawable.GlassFadeDownsampledSource photo = photoDownsampled(), simple = simpleDownsampled();
            if (photo == null) return simple;
            if (simple == null) return photo;
            return photo.getDownsample() < simple.getDownsample() ? photo : simple;
        }

        @Override
        public int getDownsample() {
            final GlassFadeBlurredDrawable.GlassFadeDownsampledSource src = finer();
            return src != null ? src.getDownsample() : 1;
        }

        @Override
        public int getDownsampleOffsetX() {
            final GlassFadeBlurredDrawable.GlassFadeDownsampledSource src = finer();
            return src != null ? src.getDownsampleOffsetX() : 0;
        }

        @Override
        public int getDownsampleOffsetY() {
            final GlassFadeBlurredDrawable.GlassFadeDownsampledSource src = finer();
            return src != null ? src.getDownsampleOffsetY() : 0;
        }

        @Override
        public void drawDownsampled(@NonNull Canvas canvas, @NonNull RectF boundsRelativeRoot, int targetDownsample, float targetOriginX, float targetOriginY) {
            final float simple = simpleSource != null ? simpleProgress : 0f;
            if (simple < 1f) {
                final GlassFadeBlurredDrawable.GlassFadeDownsampledSource photo = photoDownsampled();
                if (photo != null) {
                    photo.drawDownsampled(canvas, boundsRelativeRoot, targetDownsample, targetOriginX, targetOriginY);
                }
                final float fill = (1f - photoProgress) * (GlassEngine.getCurrentGlassSettings().isBlurEnabled ? 0.68f : 1f);
                if (fill > 0 && (Theme.isCurrentThemeDark() || photo == null)) {
                    canvas.save();
                    canvas.scale(1f / targetDownsample, 1f / targetDownsample);
                    canvas.translate(-targetOriginX, -targetOriginY);
                    // the node goes beyond the bounds by its padding
                    drawFill(canvas, boundsRelativeRoot.left, boundsRelativeRoot.top, boundsRelativeRoot.right, boundsRelativeRoot.bottom, fill, targetDownsample * 2);
                    canvas.restore();
                }
            }
            if (simple > 0f) {
                if (simple < 1f) {
                    canvas.saveLayerAlpha(null, (int) (0xFF * simple));
                }
                final GlassFadeBlurredDrawable.GlassFadeDownsampledSource simpleDs = simpleDownsampled();
                if (simpleDs != null) {
                    simpleDs.drawDownsampled(canvas, boundsRelativeRoot, targetDownsample, targetOriginX, targetOriginY);
                }
                if (simple < 1f) {
                    canvas.restore();
                }
            }
        }

        /**
         * The button over the colored header: the colored source, else as {@link ProfileActionsView} had it; the rect goes
         * beyond its bounds by outset.
         */
        private void drawFill(Canvas canvas, float left, float top, float right, float bottom, float alpha, float outset) {
            if (hasColorById && coloredSource != null) {
                final float l = left - outset, t = top - outset, r = right + outset, b = bottom + outset;
                if (alpha < 1f) {
                    canvas.saveLayerAlpha(l, t, r, b, (int) (0xFF * alpha));
                }
                coloredSource.draw(canvas, l, t, r, b);
                if (alpha < 1f) {
                    canvas.restore();
                }
            } else if (hasColorById) {
                if (gradient == null || gradientColor != buttonColor) {
                    gradientColor = buttonColor;
                    gradient = new RadialGradient(0, 0, 1f, Theme.multAlpha(buttonColor, 0.8f), buttonColor, Shader.TileMode.CLAMP);
                }
                final float rx = Math.max(1f, (right - left) * 0.65f);
                final float ry = Math.max(1f, (bottom - top) * 0.65f);
                gradientMatrix.setScale(rx, ry);
                gradient.setLocalMatrix(gradientMatrix);
                canvas.save();
                canvas.translate((left + right) / 2f, (top + bottom) / 2f);
                fillPaint.setShader(gradient);
                fillPaint.setColor(0xFF000000);
                fillPaint.setAlpha((int) (0xFF * alpha));
                canvas.drawRect((left - right) / 2f - outset, (top - bottom) / 2f - outset, (right - left) / 2f + outset, (bottom - top) / 2f + outset, fillPaint);
                canvas.restore();
            } else {
                fillPaint.setShader(null);
                fillPaint.setColor(Theme.multAlpha(buttonColor, alpha));
                canvas.drawRect(left - outset, top - outset, right + outset, bottom + outset, fillPaint);
            }
        }
    }
}
