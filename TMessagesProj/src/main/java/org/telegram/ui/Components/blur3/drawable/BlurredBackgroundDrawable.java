package org.telegram.ui.Components.blur3.drawable;

import org.telegram.ui.lagram.LagramGraphite;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.NinePatchDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;
import androidx.core.math.MathUtils;

import org.telegram.messenger.utils.RadiiUtils;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.QrShare.QrGlass;
import org.telegram.ui.Components.blur3.Blur3HashImpl;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.LiquidGlassEffect;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProviderThemed;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.utils.NinePatchBuilder;
import org.telegram.utils.glass.GlassDrawable;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.GlassSettings;
import org.telegram.utils.glass.fade.GlassFadeBlurredDrawable;
import org.telegram.utils.glass.source.GlassSource;
import org.telegram.utils.glass.GlassCaptureSourceCanvas;
import org.telegram.utils.glass.source.GlassSourceBitmap;
import org.telegram.utils.glass.source.GlassSourceColor;
import org.telegram.utils.glass.source.GlassSourceCrossfade;
import org.telegram.utils.glass.source.GlassSourceRenderNode;
import org.telegram.utils.glass.source.GlassSourceWrapped;

import java.lang.ref.WeakReference;
import java.util.Arrays;

/**
 * The glass: a rounded rect of a {@link GlassSource} under a tint, with a shadow and a {@link GlassRim}.
 * <p>
 * How it is drawn depends on the source and changes on the fly, as {@link org.telegram.utils.glass.fade.GlassFadeBlurredDrawable}
 * does it ({@link #resolveImpl}):
 * <ul>
 * <li>an opaque tint or a color source: a nine-patch of the fill and the shadow, baked once per color;</li>
 * <li>a bitmap source: its shader in the shape;</li>
 * <li>a source that keeps track of its drawables ({@link BlurredBackgroundDrawableViewFactory.DrawableOwner}), Android 10+:
 * a render node recorded again when the source tells so, with the liquid glass effect where it is allowed and enabled;</li>
 * <li>anything else, a software canvas, before Android 10: the source drawn into the shape on every draw.</li>
 * </ul>
 * The source is picked by the glass settings out of three: the glass under the liquid glass, the frosted one with the
 * blur only, the static one, without a capture, with no blur. A drawable of one source just has it in all three.
 * <p>
 * The rim is always a nine-patch over the result ({@link GlassRimRenderer}).
 */
public class BlurredBackgroundDrawable extends GlassDrawable implements Theme.Colorable {
    private final GlassSource glassSource;
    private final GlassSource frostedSource;
    private final GlassSource staticSource;
    private GlassSource source;

    public BlurredBackgroundDrawable(@NonNull GlassSource source) {
        this(source, source, source);
    }

    public BlurredBackgroundDrawable(@NonNull GlassSource glassSource, @NonNull GlassSource frostedSource, @NonNull GlassSource staticSource) {
        this.glassSource = glassSource;
        this.frostedSource = frostedSource;
        this.staticSource = staticSource;
        source = pickSource();

        boundProps.strokeWidthTop = dpf2(1);
        boundProps.strokeWidthBottom = dpf2(2 / 3f);

        shadowLayerRadius = dpf2(1);
        shadowLayerDx = 0;
        shadowLayerDy = dpf2(1 / 3f);
    }

    @Override
    public void getBoundsWithPaddingInset(@NonNull Rect rect) {
        rect.set(boundProps.boundsWithPadding);
    }

    private boolean clipToOutline = true;

    public BlurredBackgroundDrawable setClipToOutline(boolean clipToOutline) {
        this.clipToOutline = clipToOutline;
        if (renderNodeImpl != null) {
            renderNodeImpl.setClipToOutline(clipToOutline);
        }
        return this;
    }

    public BlurredBackgroundDrawable setPadding(int padding) {
        if (boundProps.padding != padding) {
            boundProps.padding = padding;
            boundProps.build();
            if (labEnabled()) {
                updateColors();
            }
            onBoundPropsChanged();
        }
        return this;
    }

    public BlurredBackgroundDrawable setHasPadding(boolean hasPadding) {
        boundProps.hasPadding = hasPadding;
        return this;
    }

    @Override
    public boolean getPadding(@NonNull Rect padding) {
        padding.set(boundProps.padding, boundProps.padding, boundProps.padding, boundProps.padding);
        return boundProps.hasPadding;
    }

    public BlurredBackgroundDrawable setRadius(float radius) {
        if (boundProps.radii[0] == radius && boundProps.radii[2] == radius
                && boundProps.radii[4] == radius && boundProps.radii[6] == radius
                && boundProps.shaderRadii[0] == radius && boundProps.shaderRadii[2] == radius
                && boundProps.shaderRadii[4] == radius && boundProps.shaderRadii[6] == radius) {
            return this;
        }
        final boolean wasLab = labEnabled();
        Arrays.fill(boundProps.radii, radius);
        Arrays.fill(boundProps.shaderRadii, radius);
        boundProps.build();

        if (wasLab != labEnabled()) {
            implInvalidated = true;
            updateColors();
        }
        onBoundPropsChanged();
        return this;
    }

    public BlurredBackgroundDrawable setRadius(float topLeft, float topRight, float bottomRight, float bottomLeft) {
        if (boundProps.radii[0] == topLeft && boundProps.radii[2] == topRight
                && boundProps.radii[4] == bottomRight && boundProps.radii[6] == bottomLeft
                && boundProps.shaderRadii[0] == topLeft && boundProps.shaderRadii[2] == topRight
                && boundProps.shaderRadii[4] == bottomRight && boundProps.shaderRadii[6] == bottomLeft) {
            return this;
        }
        final boolean wasLab = labEnabled();
        boundProps.radii[0] = boundProps.radii[1] = topLeft;
        boundProps.radii[2] = boundProps.radii[3] = topRight;
        boundProps.radii[4] = boundProps.radii[5] = bottomRight;
        boundProps.radii[6] = boundProps.radii[7] = bottomLeft;
        boundProps.shaderRadii[0] = boundProps.shaderRadii[1] = topLeft;
        boundProps.shaderRadii[2] = boundProps.shaderRadii[3] = topRight;
        boundProps.shaderRadii[4] = boundProps.shaderRadii[5] = bottomRight;
        boundProps.shaderRadii[6] = boundProps.shaderRadii[7] = bottomLeft;
        boundProps.build();

        if (wasLab != labEnabled()) {
            implInvalidated = true;
            updateColors();
        }
        onBoundPropsChanged();
        return this;
    }

    public void setRadius(float topLeft, float topRight, float bottomRight, float bottomLeft, boolean forceBottomZero) {
        final float rb = forceBottomZero ? 0 : bottomRight;
        final float lb = forceBottomZero ? 0 : bottomLeft;
        if (boundProps.radii[0] == topLeft && boundProps.radii[2] == topRight
                && boundProps.radii[4] == rb && boundProps.radii[6] == lb
                && boundProps.shaderRadii[4] == bottomRight && boundProps.shaderRadii[6] == bottomLeft) {
            return;
        }
        final boolean wasLab = labEnabled();
        boundProps.radii[0] = boundProps.radii[1] = topLeft;
        boundProps.radii[2] = boundProps.radii[3] = topRight;
        boundProps.radii[4] = boundProps.radii[5] = rb;
        boundProps.radii[6] = boundProps.radii[7] = lb;
        boundProps.shaderRadii[0] = boundProps.shaderRadii[1] = topLeft;
        boundProps.shaderRadii[2] = boundProps.shaderRadii[3] = topRight;
        boundProps.shaderRadii[4] = boundProps.shaderRadii[5] = bottomRight;
        boundProps.shaderRadii[6] = boundProps.shaderRadii[7] = bottomLeft;
        boundProps.build();

        if (wasLab != labEnabled()) {
            implInvalidated = true;
            updateColors();
        }
        onBoundPropsChanged();
    }

    public BlurredBackgroundDrawable setThickness(int thickness) {
        if (boundProps.liquidThickness == thickness) {
            return this;
        }
        boundProps.liquidThickness = thickness;
        onBoundPropsChanged();
        return this;
    }

    public void setIntensity(float intensity) {
        if (boundProps.liquidIntensity == intensity) {
            return;
        }
        boundProps.liquidIntensity = intensity;
        onBoundPropsChanged();
    }

    public static final int ARROW_NONE = -1;
    public static final int ARROW_LEFT = 0;
    public static final int ARROW_TOP = 1;
    public static final int ARROW_RIGHT = 2;
    public static final int ARROW_BOTTOM = 3;

    /**
     * An arrow out of a side (a hint): the bounds hold it, the rect is {@code height} smaller on that side. The arrow is a
     * rounded square turned by 45°: its tip is rounded by {@code tipRadius}, it meets the edge with fillets of
     * {@code filletRadius}. {@code position} is where its axis is along the side (x for the top and the bottom), in the
     * coordinates of the bounds; it stays clear of the corners. For the liquid glass, the thickness of the lens should
     * not be over the radius of the tip, nor over the corners', or the lens breaks at their axes.
     */
    public BlurredBackgroundDrawable setArrow(int side, float position, float height, float tipRadius, float filletRadius) {
        final Props p = boundProps;
        if (p.arrowSide != side || p.arrowPosition != position || p.arrowHeight != height || p.arrowTipRadius != tipRadius || p.arrowFilletRadius != filletRadius) {
            p.arrowSide = side;
            p.arrowPosition = position;
            p.arrowHeight = height;
            p.arrowTipRadius = tipRadius;
            p.arrowFilletRadius = filletRadius;
            final boolean wasLab = labEnabled();
            p.build();

            if (wasLab != labEnabled()) {
                implInvalidated = true;
                updateColors();
            }
            onBoundPropsChanged();
            invalidateSelf();
        }
        return this;
    }

    public BlurredBackgroundDrawable clearArrow() {
        return setArrow(ARROW_NONE, 0, 0, 0, 0);
    }

    public Rect getPaddedBounds() {
        return boundProps.boundsWithPadding;
    }

    public Path getPath() {
        return boundProps.path;
    }

    @Override
    protected final void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        boundProps.bounds.set(bounds);
        boundProps.build();

        onBoundPropsChanged();
    }

    private void onBoundPropsChanged() {
        if (renderNodeImpl != null) {
            renderNodeImpl.onBoundPropsChanged();
        }
    }

    @Override
    protected void onSourceOffsetChange(float sourceOffsetX, float sourceOffsetY) {
        if (renderNodeImpl != null) {
            renderNodeImpl.invalidate();
        }
    }

    public GlassSource getSource() {
        return source;
    }

    /** Creates a sibling drawable sharing all three glass/frosted/static sources and owner registrations. */
    public BlurredBackgroundDrawable createLinkedCopy() {
        final BlurredBackgroundDrawable copy;
        if (glassSource == frostedSource && frostedSource == staticSource) {
            copy = BlurredBackgroundDrawableViewFactory.createDrawable(glassSource);
        } else {
            copy = new BlurredBackgroundDrawable(glassSource, frostedSource, staticSource);
            if (glassSource instanceof BlurredBackgroundDrawableViewFactory.DrawableOwner) {
                ((BlurredBackgroundDrawableViewFactory.DrawableOwner) glassSource).attachDrawable(copy);
            }
            if (frostedSource != glassSource && frostedSource instanceof BlurredBackgroundDrawableViewFactory.DrawableOwner) {
                ((BlurredBackgroundDrawableViewFactory.DrawableOwner) frostedSource).attachDrawable(copy);
            }
            if (staticSource != glassSource && staticSource != frostedSource && staticSource instanceof BlurredBackgroundDrawableViewFactory.DrawableOwner) {
                ((BlurredBackgroundDrawableViewFactory.DrawableOwner) staticSource).attachDrawable(copy);
            }
        }
        copy.setGlassSettings(getGlassSettings());
        return copy;
    }

    private @Nullable BlurredBackgroundDrawable[] linkedDrawables;

    /** Links dependent drawables (e.g. side circular pills) so scroll display-list rebuilds and settings propagate without extra GlassEngine entries. */
    public void setLinkedDrawables(@Nullable BlurredBackgroundDrawable... drawables) {
        this.linkedDrawables = drawables;
    }

    public GlassSource getUnwrappedSource() {
        return unwrap(source);
    }

    private static GlassSource unwrap(GlassSource source) {
        while (source instanceof GlassSourceWrapped) {
            source = ((GlassSourceWrapped) source).getSource();
        }
        return source;
    }



    /* Colors */

    private BlurredBackgroundColorProvider colorProvider;
    private int shadowColor, backgroundColor, strokeColorTop, strokeColorBottom, outlineShadowColor, outlineColor;
    private float outlineWidth;
    // the drawable's own shadow, back when a theme no longer overrides it
    private float defaultShadowRadius = -1, defaultShadowDx, defaultShadowDy;

    public BlurredBackgroundColorProvider getColorProvider() {
        return colorProvider;
    }

    public BlurredBackgroundDrawable setColorProvider(BlurredBackgroundColorProvider colorProvider) {
        this.colorProvider = colorProvider;
        if (defaultShadowRadius < 0) {
            defaultShadowRadius = shadowLayerRadius;
            defaultShadowDx = shadowLayerDx;
            defaultShadowDy = shadowLayerDy;
        }
        updateColors();

        if (colorProvider instanceof BlurredBackgroundProvider) {
            BlurredBackgroundProvider provider = (BlurredBackgroundProvider) colorProvider;
            setStrokeWidth(provider.getStrokeWidthTop(), provider.getStrokeWidthBottom());
            if (!labEnabled()) {
                setShadowParams(provider.getShadowRadius(), provider.getShadowDx(), provider.getShadowDy());
            }
        }
        return this;
    }

    private int outsetX, outsetY;

    public BlurredBackgroundDrawable setOutset(int dx, int dy) {
        this.outsetX = dx;
        this.outsetY = dy;

        return this;
    }

    public int getOutsetX() {
        return outsetX;
    }

    public int getOutsetY() {
        return outsetY;
    }

    private int themeGeneration = org.telegram.ui.ActionBar.ThemeBind.generation();

    /**
     * Called at the start of draw: drawables held in fields and drawn manually (not a view background) are not reached by
     * the theme dispatcher, so they refresh their colors themselves once per theme update.
     */
    private boolean lastPearlV4Style = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();
    private boolean lastM3EStyle = org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled();
    private Paint officialSolidPaint;
    private Path officialSolidPath;

    private void checkThemeColors() {
        final int generation = org.telegram.ui.ActionBar.ThemeBind.generation();
        final boolean curPearlV4 = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();
        final boolean curM3E = org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled();
        final boolean styleChanged = curPearlV4 != lastPearlV4Style || curM3E != lastM3EStyle;
        if (themeGeneration != generation || styleChanged) {
            themeGeneration = generation;
            lastPearlV4Style = curPearlV4;
            lastM3EStyle = curM3E;
            if (styleChanged) {
                if (!curPearlV4 && referenceGlass != null) {
                    referenceGlass.discard();
                    referenceGlass = null;
                }
                implInvalidated = true;
                invalidateDisplayList();
            }
            try {
                updateColors();
            } catch (Exception e) {
                org.telegram.messenger.FileLog.e(e);
            }
        }
    }

    @Override
    public void updateColors() {
        themeGeneration = org.telegram.ui.ActionBar.ThemeBind.generation();
        final int generation = GlassEngine.getGlassSettingsGenerationId();
        if (glassSettingsGeneration != generation) {
            glassSettingsGeneration = generation;
            final GlassSettings current = GlassEngine.getCurrentGlassSettings();
            if (!java.util.Objects.equals(getGlassSettings(), current)) {
                setGlassSettings(current);
                return;
            }
        }
        if (colorProvider == null) return;
        if (colorProvider instanceof BlurredBackgroundColorProviderThemed) {
            ((BlurredBackgroundColorProviderThemed) colorProvider).updateColors();
        }

        backgroundColor = colorProvider.getBackgroundColor();
        shadowColor = colorProvider.getShadowColor();
        strokeColorTop = colorProvider.getStrokeColorTop();
        strokeColorBottom = colorProvider.getStrokeColorBottom();
        // the outline and the shadow may follow the theme too (e.g. compact mode's glass)
        outlineShadowColor = colorProvider.getOutlineShadowColor();
        outlineColor = colorProvider.getOutlineColor();
        outlineWidth = colorProvider.getOutlineWidth();
        if (colorProvider instanceof BlurredBackgroundProvider) {
            final BlurredBackgroundProvider provider = (BlurredBackgroundProvider) colorProvider;
            setShadowParams(provider.getShadowRadius(), provider.getShadowDx(), provider.getShadowDy());
        } else if (colorProvider.getShadowRadiusOverride() >= 0) {
            setShadowParams(colorProvider.getShadowRadiusOverride(), 0, colorProvider.getShadowDyOverride());
        } else if (defaultShadowRadius >= 0) {
            setShadowParams(defaultShadowRadius, defaultShadowDx, defaultShadowDy);
        }
        if (labEnabled()) {
            // Respect explicit theme when provided, otherwise infer from dark surfaces (e.g. PhotoViewer/Stories) or current theme.
            labDark = labTheme != null
                    ? labTheme.isDark()
                    : (Color.alpha(backgroundColor) > 0 ? isDarkGlassSurface() : LagramMaterial3Expressive.isCurrentThemeDarkSafe());
            labFallbackBackgroundColor = backgroundColor;
            // Keep Lagram's default frosted backdrop. Pearl supplies the borderless surface.
            // When blur is off and staticSource has no color backing, supply a solid no-effects surface.
            backgroundColor = (!getGlassSettings().isBlurEnabled && !(unwrap(staticSource) instanceof GlassSourceColor))
                    ? org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl.getNoEffectsSurfaceColor(labDark, false)
                    : Color.TRANSPARENT;
            strokeColorTop = strokeColorBottom = outlineColor = outlineShadowColor = Color.TRANSPARENT;
            outlineWidth = 0;
            final int pad = boundProps.padding;
            if (pad < dpf2(2f)) {
                shadowColor = Color.TRANSPARENT;
                setShadowParams(0f, 0f, 0f);
            } else {
                shadowColor = labDark ? 0x80000000 : 0x1a0f172a;
                final float maxR = Math.min(dpf2(labDark ? 6f : 5.4f), pad * 0.65f);
                final float maxDy = Math.min(dpf2(labDark ? 3.2f : 1.8f), pad * 0.30f);
                setShadowParams(maxR, 0f, maxDy);
            }
        } else {
            labFallbackBackgroundColor = 0;
        }
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
            labFallbackBackgroundColor = 0;
            if (Color.alpha(backgroundColor) > 0) {
                final boolean isDarkSolid = labTheme != null ? labTheme.isDark() : isDarkGlassSurface();
                backgroundColor = LagramGraphite.surface(isDarkSolid);
            }
            strokeColorTop = strokeColorBottom = outlineColor = outlineShadowColor = Color.TRANSPARENT;
            outlineWidth = 0;
            shadowColor = Color.TRANSPARENT;
            setShadowParams(0f, 0f, 0f);
        }
        rimFromColors = null;
        if (renderNodeImpl != null) {
            renderNodeImpl.onColorsChanged();
        }
        if (linkedDrawables != null) {
            for (BlurredBackgroundDrawable linked : linkedDrawables) {
                if (linked != null) {
                    linked.updateColors();
                }
            }
        }
    }



    /* Rim */

    private GlassRimRenderer rimRenderer;
    @Nullable private GlassRim rim;
    @Nullable private GlassRim rimFromColors;
    private float lightAngle = GlassRim.LIGHT_TOP;

    /** A rim of its own (e.g. {@link GlassRim#qrBig()}); null for the crescents and the outline of the color provider. */
    public BlurredBackgroundDrawable setRim(@Nullable GlassRim rim) {
        final boolean wasLab = labEnabled();
        this.rim = rim;
        if (wasLab != labEnabled()) {
            implInvalidated = true;
            updateColors();
        }
        invalidateSelf();
        return this;
    }

    /** Where the light of the color provider's rim comes from, see {@link GlassRim#lightAngle}. */
    public BlurredBackgroundDrawable setLightAngle(float lightAngle) {
        if (this.lightAngle != lightAngle) {
            this.lightAngle = lightAngle;
            rimFromColors = null;
            invalidateSelf();
        }
        return this;
    }

    private boolean evenRim;

    /** The stroke colors as an even stroke along the whole edge, not the crescents (a hint: its arrow has no top). */
    public BlurredBackgroundDrawable setEvenRim(boolean evenRim) {
        if (this.evenRim != evenRim) {
            this.evenRim = evenRim;
            rimFromColors = null;
            invalidateSelf();
        }
        return this;
    }

    private boolean lastQrSheetRim;

    private boolean usesLagramQrGlassRim() {
        return rim == null && !evenRim && (outlineColor == 0 || outlineWidth <= 0f)
                && (strokeColorTop != 0 || strokeColorBottom != 0);
    }

    private boolean isLagramQrGlassActive() {
        return usesLagramQrGlassRim() || (rim != null && rim.hasRing());
    }

    private GlassRim getRim() {
        if (rim != null) {
            return rim;
        }
        if (rimFromColors == null) {
            rimFromColors = evenRim
                ? GlassRim.evenOf(
                    boundProps.strokeWidthTop, strokeColorTop,
                    boundProps.strokeWidthBottom, strokeColorBottom,
                    outlineWidth, outlineColor)
                : GlassRim.of(lightAngle,
                    boundProps.strokeWidthTop, strokeColorTop,
                    boundProps.strokeWidthBottom, strokeColorBottom,
                    outlineWidth, outlineColor);
        }
        return rimFromColors;
    }

    private boolean isBlurOnlyMode() {
        return getGlassSettings().isBlurEnabled
                && !isLiquidGlassEffectEnabled()
                && Color.alpha(backgroundColor) < 255
                && !(unwrap(source) instanceof GlassSourceColor);
    }

    private boolean isDarkGlassSurface() {
        final boolean hasBg = Color.alpha(backgroundColor) > 0;
        return hasBg
                ? (Color.red(backgroundColor) * 299 + Color.green(backgroundColor) * 587 + Color.blue(backgroundColor) * 114) < 128000
                : (Theme.getCurrentTheme() != null && Theme.isCurrentThemeDark());
    }

    private static final float[] SCULPTED_STOPS = new float[] { 0f, 0.45f, 1f };
    private int[] sculptedColors;
    private Paint sculptedTintPaint;
    private int sculptedGradH = -1;
    private int sculptedGradBaseColor;
    private boolean sculptedGradDark;
    private boolean sculptedGradOpaque;

    private Paint getSculptedTintPaint(int baseColor, int heightPx, boolean isDark, boolean opaque) {
        final int h = Math.max(1, heightPx);
        if (sculptedGradH != h || sculptedGradBaseColor != baseColor || sculptedGradDark != isDark || sculptedGradOpaque != opaque) {
            sculptedGradH = h;
            sculptedGradBaseColor = baseColor;
            sculptedGradDark = isDark;
            sculptedGradOpaque = opaque;
            final int r = Color.red(baseColor);
            final int g = Color.green(baseColor);
            final int b = Color.blue(baseColor);
            final boolean neutral = (Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b))) <= 28;
            final int cTop, cMid, cBot;
            if (neutral) {
                if (opaque) {
                    if (isDark) {
                        cTop = 0xFF424240;
                        cMid = 0xFF363634;
                        cBot = 0xFF2E2E2C;
                    } else {
                        cTop = 0xFFFFFFFF;
                        cMid = 0xFFF4F6F9;
                        cBot = 0xFFE6E9EE;
                    }
                } else {
                    final float baseAlpha = Color.alpha(baseColor) / 255f;
                    if (isDark) {
                        // Alpha-compensated charcoal gray (#60605E -> #50504E -> #444442 @ ~0.66) => composites to true #3F3F3D/#353533/#30302E carboncillo over #000
                        cTop = Theme.multAlpha(0xFF60605E, Math.min(1f, baseAlpha * 1.04f));
                        cMid = Theme.multAlpha(0xFF50504E, Math.min(1f, baseAlpha * 1.04f));
                        cBot = Theme.multAlpha(0xFF444442, Math.min(1f, baseAlpha * 1.10f));
                    } else {
                        cTop = Theme.multAlpha(0xFFFFFFFF, Math.min(1f, baseAlpha * 1.04f));
                        cMid = Theme.multAlpha(0xFFF1F4F3, baseAlpha);
                        cBot = Theme.multAlpha(0xFFEAEFEE, Math.max(0f, baseAlpha * 0.96f));
                    }
                }
            } else {
                final int a = Color.alpha(baseColor);
                final int topRgb = ColorUtils.blendARGB(baseColor | 0xFF000000, Color.WHITE, isDark ? 0.12f : 0.18f);
                final int botRgb = ColorUtils.blendARGB(baseColor | 0xFF000000, Color.BLACK, isDark ? 0.14f : 0.06f);
                cTop = (topRgb & 0x00FFFFFF) | (a << 24);
                cMid = baseColor;
                cBot = (botRgb & 0x00FFFFFF) | (a << 24);
            }
            if (sculptedColors == null) {
                sculptedColors = new int[3];
            }
            if (sculptedTintPaint == null) {
                sculptedTintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            }
            sculptedColors[0] = cTop;
            sculptedColors[1] = cMid;
            sculptedColors[2] = cBot;
            sculptedTintPaint.setShader(new LinearGradient(
                    0f, 0f, 0f, h,
                    sculptedColors,
                    SCULPTED_STOPS,
                    Shader.TileMode.CLAMP));
        }
        return sculptedTintPaint;
    }

    private void drawRim(Canvas canvas, float alpha) {
        if (alpha <= 0.004f || org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
            return;
        }
        if (rim == null && strokeColorTop == 0 && strokeColorBottom == 0 && (outlineColor == 0 || outlineWidth <= 0f)) {
            return;
        }
        final Rect r = boundProps.boundsWithPadding;
        if (rimRenderer == null) {
            rimRenderer = new GlassRimRenderer();
        }
        if (boundProps.hasArrow()) {
            rimRenderer.drawPath(canvas, boundProps.path, boundProps.shapeKey, r.left, r.top, r.right, r.bottom, getRim(), alpha);
        } else {
            rimRenderer.draw(canvas, r.left, r.top, r.right, r.bottom, boundProps.radii, getRim(), alpha);
        }
    }

    /* Bound Props */

    private final Props boundProps = new Props();

    private static class Props {
        final Rect bounds = new Rect();
        final float[] radii = new float[8];
        final float[] shaderRadii = new float[8];
        int padding;
        boolean hasPadding;

        int liquidThickness;
        float liquidIntensity = 0.90f;
        float liquidIndex = 1.48f;

        float strokeWidthTop;
        float strokeWidthBottom;

        final Path path = new Path();
        boolean radiiAreSame = true;
        final Rect boundsWithPadding = new Rect();

        int arrowSide = ARROW_NONE;
        float arrowPosition, arrowHeight, arrowTipRadius, arrowFilletRadius;
        /** The rect without the arrow. */
        final RectF body = new RectF();
        /** The arrow along its side, from the side's start (see {@link #buildArrowPath}); half its width at the edge. */
        float arrowAxis, arrowHalfBase;
        /** The space along the side from the arrow to the corners. */
        float arrowFreeStart, arrowFreeEnd;
        /** What the shape with the arrow depends on, for the baked rim. */
        long shapeKey;
        private final Matrix arrowMatrix = new Matrix();
        private final RectF arrowOval = new RectF();
        private final float[] arrowRadii = new float[4];

        boolean hasArrow() {
            return arrowSide != ARROW_NONE && arrowHeight > 0;
        }

        void build() {
            radiiAreSame = RadiiUtils.radiiAreSame(radii);

            boundsWithPadding.set(bounds);
            boundsWithPadding.inset(padding, padding);
            body.set(boundsWithPadding);

            path.rewind();
            if (hasArrow()) {
                buildArrowPath();
            } else {
                path.addRoundRect(
                    boundsWithPadding.left,
                    boundsWithPadding.top,
                    boundsWithPadding.right,
                    boundsWithPadding.bottom,
                    radii, Path.Direction.CW);
            }
            path.close();
        }

        /**
         * The rect with the arrow, built with its side on top (the side along x, the arrow up) and turned into place.
         * The geometry is the shader's one (liquid_glass_shader.agsl, sdArrowEdge).
         */
        private void buildArrowPath() {
            final boolean vertical = arrowSide == ARROW_LEFT || arrowSide == ARROW_RIGHT;
            switch (arrowSide) {
                case ARROW_LEFT: body.left += arrowHeight; break;
                case ARROW_TOP: body.top += arrowHeight; break;
                case ARROW_RIGHT: body.right -= arrowHeight; break;
                default: body.bottom -= arrowHeight; break;
            }
            final float w = vertical ? body.height() : body.width();
            final float h = vertical ? body.width() : body.height();
            // the corners as they are with the side on top: top-left, top-right, bottom-right, bottom-left
            final int first;
            switch (arrowSide) {
                case ARROW_LEFT: first = 3; break;
                case ARROW_TOP: first = 0; break;
                case ARROW_RIGHT: first = 1; break;
                default: first = 2; break;
            }
            final float maxRadius = Math.max(0, Math.min(w, h) / 2f);
            for (int i = 0; i < 4; i++) {
                arrowRadii[i] = Math.min(radii[((first + i) % 4) * 2], maxRadius);
            }
            final float rTL = arrowRadii[0], rTR = arrowRadii[1], rBR = arrowRadii[2], rBL = arrowRadii[3];
            final float ah = arrowHeight;
            final float rt = Math.min(arrowTipRadius, ah);
            final float rf = arrowFilletRadius;
            final float S = (float) Math.sqrt(0.5);
            final float SQ2m1 = (float) Math.sqrt(2) - 1;
            arrowHalfBase = ah + (rt + rf) * SQ2m1;

            float ax;
            switch (arrowSide) {
                case ARROW_LEFT: ax = body.bottom - arrowPosition; break;
                case ARROW_TOP: ax = arrowPosition - body.left; break;
                case ARROW_RIGHT: ax = arrowPosition - body.top; break;
                default: ax = body.right - arrowPosition; break;
            }
            final float minAx = rTL + arrowHalfBase, maxAx = w - rTR - arrowHalfBase;
            ax = minAx <= maxAx ? MathUtils.clamp(ax, minAx, maxAx) : w / 2f;
            arrowAxis = ax;
            arrowFreeStart = ax - rTL;
            arrowFreeEnd = w - rTR - ax;

            path.moveTo(rTL, 0);
            // the fillet, the side up to the tip, the tip, the side down, the fillet
            final float cf = arrowHalfBase;
            arrowOval.set(ax - cf - rf, -2 * rf, ax - cf + rf, 0);
            path.arcTo(arrowOval, 90, -45, false);
            arrowOval.set(ax - rt, -ah, ax + rt, -ah + 2 * rt);
            path.arcTo(arrowOval, 225, 90, false);
            arrowOval.set(ax + cf - rf, -2 * rf, ax + cf + rf, 0);
            path.arcTo(arrowOval, 135, -45, false);
            corner(w - rTR * 2, 0, rTR, 270);
            corner(w - rBR * 2, h - rBR * 2, rBR, 0);
            corner(0, h - rBL * 2, rBL, 90);
            corner(0, 0, rTL, 180);

            switch (arrowSide) {
                case ARROW_LEFT: arrowMatrix.setRotate(-90); arrowMatrix.postTranslate(body.left, body.bottom); break;
                case ARROW_TOP: arrowMatrix.setTranslate(body.left, body.top); break;
                case ARROW_RIGHT: arrowMatrix.setRotate(90); arrowMatrix.postTranslate(body.right, body.top); break;
                default: arrowMatrix.setRotate(180); arrowMatrix.postTranslate(body.right, body.bottom); break;
            }
            path.transform(arrowMatrix);

            long k = 0xcbf29ce484222325L;
            k = mix(k, arrowSide);
            k = mix(k, Math.round(w * 4));
            k = mix(k, Math.round(h * 4));
            k = mix(k, Math.round(ax * 4));
            k = mix(k, Math.round(ah * 4));
            k = mix(k, Math.round(rt * 4));
            k = mix(k, Math.round(rf * 4));
            for (float r : arrowRadii) {
                k = mix(k, Math.round(r * 4));
            }
            // the subpixel position of the body in the bounds
            k = mix(k, Math.round((body.left - boundsWithPadding.left) * 4));
            k = mix(k, Math.round((body.top - boundsWithPadding.top) * 4));
            shapeKey = k;
        }

        private void corner(float left, float top, float r, float startAngle) {
            if (r <= 0) {
                // a sharp corner is the corner of its oval
                path.lineTo(left, top);
                return;
            }
            arrowOval.set(left, top, left + r * 2, top + r * 2);
            path.arcTo(arrowOval, startAngle, 90, false);
        }

        private static long mix(long k, int v) {
            k ^= v;
            return k * 0x100000001b3L;
        }

        /** The direction out of the body on the arrow's side, x and y. */
        float arrowDirX() {
            return arrowSide == ARROW_LEFT ? -1 : arrowSide == ARROW_RIGHT ? 1 : 0;
        }

        float arrowDirY() {
            return arrowSide == ARROW_TOP ? -1 : arrowSide == ARROW_BOTTOM ? 1 : 0;
        }

        /** The point of the edge on the arrow's axis, in the coordinates of the bounds. */
        float arrowAxisX() {
            switch (arrowSide) {
                case ARROW_LEFT: return body.left;
                case ARROW_RIGHT: return body.right;
                case ARROW_TOP: return body.left + arrowAxis;
                default: return body.right - arrowAxis;
            }
        }

        float arrowAxisY() {
            switch (arrowSide) {
                case ARROW_TOP: return body.top;
                case ARROW_BOTTOM: return body.bottom;
                case ARROW_RIGHT: return body.top + arrowAxis;
                default: return body.bottom - arrowAxis;
            }
        }

        void drawShadows(Canvas canvas, Paint paint, boolean useInAppKeyboardOptimization) {
            if (useInAppKeyboardOptimization && !hasArrow()) {
                final float bottom = MathUtils.clamp(boundsWithPadding.top + radii[0] * 2,
                        boundsWithPadding.top, boundsWithPadding.bottom);

                canvas.save();
                canvas.clipRect(bounds.left, bounds.top, bounds.right, bottom);
                canvas.drawRoundRect(boundsWithPadding.left, boundsWithPadding.top,
                        boundsWithPadding.right, bottom, radii[0], radii[0], paint);
                canvas.restore();
            } else {
                draw(canvas, paint);
            }
        }

        void draw(Canvas canvas, Paint paint) {
            if (radiiAreSame && !hasArrow()) {
                canvas.drawRoundRect(
                    boundsWithPadding.left,
                    boundsWithPadding.top,
                    boundsWithPadding.right,
                    boundsWithPadding.bottom,
                    radii[0], radii[0], paint);
            } else {
                canvas.drawPath(path, paint);
            }
        }
    }



    /* Outline */

    private ViewOutlineProvider viewOutlineProvider;

    public ViewOutlineProvider getViewOutlineProvider() {
        if (viewOutlineProvider == null) {
            viewOutlineProvider = new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    BlurredBackgroundDrawable.this.getOutline(outline);
                }
            };
        }
        return viewOutlineProvider;
    }

    @Override
    public void getOutline(@NonNull Outline outline) {
        if (boundProps.hasArrow()) {
            // a path with the fillets is not convex: before Android 11 the outline is the rect alone
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                outline.setPath(boundProps.path);
            } else {
                final RectF body = boundProps.body;
                outline.setRoundRect((int) body.left, (int) body.top, (int) body.right, (int) body.bottom, boundProps.radii[0]);
            }
            return;
        }
        BlurredBackgroundDrawable.getOutline(outline, boundProps.boundsWithPadding, boundProps.radii);
    }

    private static Path tmpPath = new Path();
    private static void getOutline(Outline outline, Rect rect, float[] radii) {
        final boolean radiiAreSame = RadiiUtils.radiiAreSame(radii);
        if (radiiAreSame) {
            outline.setRoundRect(rect, Math.min(radii[0], Math.min(rect.width(), rect.height()) / 2f));
        } else {
            if (tmpPath == null) {
                tmpPath = new Path();
            } else {
                tmpPath.rewind();
            }
            tmpPath.addRoundRect(
                rect.left, rect.top,
                rect.right, rect.bottom,
                radii, Path.Direction.CW
            );
            outline.setConvexPath(tmpPath);
        }
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {

    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }



    /* Shadow and stroke params */

    private boolean inAppKeyboardOptimization;

    public void enableInAppKeyboardOptimization() {
        inAppKeyboardOptimization = true;
    }

    private float shadowLayerRadius;
    private float shadowLayerDx;
    private float shadowLayerDy;
    private float shadowAlpha = 1.0f;

    public void setShadowParams(float radius, float dx, float dy) {
        shadowLayerRadius = radius;
        shadowLayerDx = dx;
        shadowLayerDy = dy;
    }

    public void setShadowAlpha(float alpha) {
        shadowAlpha = alpha;
    }

    public void setStrokeWidth(float strokeWidthTop, float strokeWidthBottom) {
        boundProps.strokeWidthTop = strokeWidthTop;
        boundProps.strokeWidthBottom = strokeWidthBottom;
        rimFromColors = null;
    }



    /* Liquid glass and the glass settings */

    private java.lang.ref.WeakReference<android.view.View> pearlHost;
    private LagramReferenceGlass referenceGlass;

    public void setPearlHost(android.view.View view) {
        pearlHost = view == null ? null : new java.lang.ref.WeakReference<>(view);
    }
    private boolean referenceGlassRecordedByEngine;
    private boolean referencePanel;
    private boolean referenceCard;

    public void setReferenceCard() {
        if (!referenceCard) {
            referenceCard = true;
            implInvalidated = true;
            updateColors();
            invalidateDisplayList();
            invalidateSelf();
        }
    }

    /** The pin and compact player may occupy two rows in one registered capture. */
    public void setReferencePanel() {
        if (!referencePanel) {
            referencePanel = true;
            invalidateSelf();
        }
    }

    private float referenceRadius() {
        if (referenceCard || referencePanel || labRole == PearlV4.FIELD) {
            return boundProps.radii[0] > 0 ? boundProps.radii[0] : dpf2(26);
        }
        return 0f;
    }

    private boolean usesReferenceGlass() {
        if (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled() || !labEnabled() || boundProps.body.isEmpty()) {
            return false;
        }
        return referencePanel || referenceCard || labRole == PearlV4.FIELD
                || (Math.abs(boundProps.body.width() - boundProps.body.height()) <= dp(2)
                    && boundProps.body.height() <= dp(96) && boundProps.radii[0] >= boundProps.body.height() * .45f)
                || (boundProps.body.height() <= dp(68)
                    && boundProps.radii[0] >= Math.min(boundProps.body.height(), boundProps.body.width()) * .35f);
    }
    private boolean headerGlass;

    public void setHeaderGlass(boolean header) {
        if (headerGlass != header) {
            headerGlass = header;
            invalidateSelf();
        }
    }

    private int labRole;
    private boolean labDark;
    private int labFallbackBackgroundColor;
    private Theme.ResourcesProvider labTheme;

    public void setDefaultGlassLabRole(int role) {
        if (labRole == 0 && role != 0) {
            setGlassLabRole(role, null);
        }
    }

    public void setGlassLabRole(int role, Theme.ResourcesProvider provider) {
        if (labRole == role && labTheme == provider) return;
        labTheme = provider;
        labRole = role;
        implInvalidated = true;
        updateColors();
        invalidateDisplayList();
        invalidateSelf();
    }

    private boolean labEnabled() {
        return org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()
                && labRole != 0
                && colorProvider != null
                && !boundProps.hasArrow()
                && boundProps.radiiAreSame
                && boundProps.radii[0] > 0f
                && (rim == null || !rim.hasRing());
    }

    private boolean liquidGlassEffectAllowed;
    private int glassSettingsGeneration = GlassEngine.getGlassSettingsGenerationId();
    private int glassTuningVersion = org.telegram.messenger.LagramConfig.liquidGlassTuningVersion;

    /** The screen wants the liquid glass here: it is drawn while the glass settings have it on (Android 13+). */
    public void setLiquidGlassEffectAllowed() {
        if (!liquidGlassEffectAllowed) {
            liquidGlassEffectAllowed = true;
            implInvalidated = true;
        }
    }

    private boolean isLiquidGlassEffectEnabled() {
        return getGlassSettings().isLiquidGlassEnabled;
    }

    private boolean isShaderEffectEnabled() {
        return false;
    }

    private GlassSource pickSource() {
        final GlassSettings gs = getGlassSettings();
        if (!gs.isBlurEnabled || gs.isLiquidGlassEnabled) {
            return staticSource;
        }
        return frostedSource;
    }

    @Override
    protected void onGlassSettingsChanged(GlassSettings glassSettings) {
        glassSettingsGeneration = GlassEngine.getGlassSettingsGenerationId();
        implInvalidated = true;
        // the tint depends on them too
        updateColors();
        invalidateSelf();
        if (linkedDrawables != null) {
            for (BlurredBackgroundDrawable linked : linkedDrawables) {
                if (linked != null) {
                    linked.setGlassSettings(glassSettings);
                }
            }
        }
    }

    /** Drawables drawn by hand are not reached by the engine: they see a change of the settings when drawn. */
    private void checkGlassSettings() {
        final int generation = GlassEngine.getGlassSettingsGenerationId();
        if (glassSettingsGeneration != generation) {
            glassSettingsGeneration = generation;
            setGlassSettings(GlassEngine.getCurrentGlassSettings());
        }
        final int tuning = org.telegram.messenger.LagramConfig.liquidGlassTuningVersion;
        if (glassTuningVersion != tuning) {
            glassTuningVersion = tuning;
            updateColors();
            if (renderNodeImpl != null) {
                renderNodeImpl.invalidate();
            }
            invalidateSelf();
        }
    }



    /* Display list (the render node implementation records, the others draw directly) */

    @Override
    public boolean shouldHaveDisplayList() {
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
            return false;
        }
        if (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled() && !boundProps.hasArrow()) {
            return false;
        }
        if (usesReferenceGlass()) {
            return Build.VERSION.SDK_INT >= 31 && getGlassSettings().isBlurEnabled && glassSource != null;
        }
        return resolveImpl() == renderNodeImpl && renderNodeImpl != null;
    }

    @Override
    public void buildDisplayList() {
        updateDisplayList();
    }

    @Override
    public boolean hasDisplayList() {
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
            return true;
        }
        if (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled() && !boundProps.hasArrow()) {
            return true;
        }
        if (usesReferenceGlass()) {
            if (Build.VERSION.SDK_INT < 31 || !getGlassSettings().isBlurEnabled || glassSource == null) {
                return true;
            }
            return referenceGlass != null && referenceGlass.ready();
        }
        return resolveImpl() != renderNodeImpl || renderNodeImpl == null || renderNodeImpl.hasDisplayList();
    }

    public void updateDisplayList() {
        checkGlassSettings();
        if (org.telegram.messenger.LagramConfig.isTelegramDefaultStyle()) {
            if (linkedDrawables != null) {
                for (BlurredBackgroundDrawable linked : linkedDrawables) {
                    if (linked != null && linked.getAlpha() > 0 && !linked.boundProps.boundsWithPadding.isEmpty()) {
                        linked.updateDisplayList();
                    }
                }
            }
            return;
        }
        if (!org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled() && usesReferenceGlass()) {
            if (Build.VERSION.SDK_INT >= 31 && getGlassSettings().isBlurEnabled && glassSource != null
                    && !boundProps.boundsWithPadding.isEmpty()
                    && !org.telegram.messenger.LagramBootOptimizer.isDeferringFirstFrameBlur()) {
                if (referenceGlass == null) referenceGlass = new LagramReferenceGlass();
                referenceGlass.setTheme(labTheme, 0);
                referenceGlass.setShape(referenceRadius(), boundProps.radii);
                boolean night = labTheme != null ? labTheme.isDark() : labDark;
                try {
                    referenceGlass.record(boundProps.boundsWithPadding, dpf2(1), night, headerGlass, glassSource,
                            getSourceOffsetX(), getSourceOffsetY());
                    referenceGlassRecordedByEngine = true;
                } catch (RuntimeException failedCapture) {
                    referenceGlass.discard();
                    referenceGlassRecordedByEngine = false;
                }
                invalidateSelf();
            }
        } else {
            final boolean needsRecord = boundProps.hasArrow() || !org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled();
            if (needsRecord && resolveImpl() == renderNodeImpl && renderNodeImpl != null) {
                final boolean restoreLabBg = labEnabled() && backgroundColor == Color.TRANSPARENT && Color.alpha(labFallbackBackgroundColor) > 0;
                if (restoreLabBg) {
                    backgroundColor = labFallbackBackgroundColor;
                }
                renderNodeImpl.record();
                if (restoreLabBg) {
                    backgroundColor = Color.TRANSPARENT;
                }
            }
        }
        if (linkedDrawables != null) {
            for (BlurredBackgroundDrawable linked : linkedDrawables) {
                if (linked != null && linked.getAlpha() > 0 && !linked.boundProps.boundsWithPadding.isEmpty()) {
                    linked.updateDisplayList();
                }
            }
        }
    }

    /** Records the glass again on its next draw, e.g. when what is behind it changed without a scroll. */
    public void invalidateDisplayList() {
        referenceGlassRecordedByEngine = false;
        if (renderNodeImpl != null) {
            renderNodeImpl.invalidate();
        }
        if (linkedDrawables != null) {
            for (BlurredBackgroundDrawable linked : linkedDrawables) {
                if (linked != null) {
                    linked.invalidateDisplayList();
                }
            }
        }
    }

    /** Releases GPU display lists when this drawable is temporarily unused (e.g. hidden side pills in channels/bots). */
    public void discardDisplayList() {
        if (renderNodeImpl != null) {
            renderNodeImpl.discard();
        }
        referenceGlassRecordedByEngine = false;
        if (referenceGlass != null) {
            referenceGlass.discard();
        }
    }

    @Override
    public boolean setVisible(boolean visible, boolean restart) {
        final boolean changed = super.setVisible(visible, restart);
        if (!visible && changed) {
            discardDisplayList();
        }
        return changed;
    }

    @Override
    protected void onAlphaChanged(int oldAlpha, int alpha) {
        if (renderNodeImpl != null) {
            renderNodeImpl.setAlpha(alpha / 255f);
        }
    }



    /* Drawing */

    @Override
    public void draw(@NonNull Canvas canvas) {
        checkThemeColors();
        checkGlassSettings();
        if (boundProps.boundsWithPadding.isEmpty()) {
            return;
        }

        final boolean isM3EStyle = org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled();
        if (isM3EStyle && !boundProps.hasArrow() && !boundProps.body.isEmpty()) {
            final boolean isDarkM3 = labTheme != null
                    ? labTheme.isDark()
                    : (Color.alpha(backgroundColor) > 0 ? isDarkGlassSurface() : LagramMaterial3Expressive.isCurrentThemeDarkSafe());
            LagramMaterial3Expressive.SHARED.drawSurfaceRadii(
                    canvas, boundProps.body, boundProps.radii, labRole, isDarkM3, getAlpha());
            return;
        }
        final boolean isPearlV4Style = org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle();
        if (!isM3EStyle && !isPearlV4Style && !boundProps.body.isEmpty()) {
            if (Color.alpha(backgroundColor) == 0) {
                return;
            }
            final boolean isDarkSolid = labTheme != null
                    ? labTheme.isDark()
                    : isDarkGlassSurface();
            final int solidColor = LagramGraphite.surface(isDarkSolid);
            final int a = getAlpha();
            if (a > 0) {
                if (officialSolidPaint == null) {
                    officialSolidPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    officialSolidPaint.setStyle(Paint.Style.FILL);
                }
                officialSolidPaint.setColor(solidColor);
                if (a < 255) {
                    officialSolidPaint.setAlpha(a);
                }
                final float r0 = boundProps.radii[0];
                if (boundProps.hasArrow()) {
                    canvas.drawPath(boundProps.path, officialSolidPaint);
                } else if (r0 == boundProps.radii[1] && r0 == boundProps.radii[2] && r0 == boundProps.radii[3]
                        && r0 == boundProps.radii[4] && r0 == boundProps.radii[5]
                        && r0 == boundProps.radii[6] && r0 == boundProps.radii[7]) {
                    canvas.drawRoundRect(boundProps.body, r0, r0, officialSolidPaint);
                } else {
                    if (officialSolidPath == null) {
                        officialSolidPath = new Path();
                    }
                    officialSolidPath.rewind();
                    officialSolidPath.addRoundRect(boundProps.body, boundProps.radii, Path.Direction.CW);
                    canvas.drawPath(officialSolidPath, officialSolidPaint);
                }
            }
            return;
        }

        Impl impl = resolveImpl();
        GlassSource drawn = source;
        if (impl == renderNodeImpl && !canvas.isHardwareAccelerated()) {
            // a capture into a bitmap: the source's own fallback, drawn as such a source is drawn
            drawn = softwareSource(getUnwrappedSource());
            impl = directImpl(drawn);
        }
        // M3E returns above. PearlV4 Ambient applies across pills, orbs, panels, and option cards.
        if (!isM3EStyle && usesReferenceGlass()) {
            if (referenceGlass == null) referenceGlass = new LagramReferenceGlass();
            referenceGlass.setTheme(labTheme, 0);
            referenceGlass.setShape(referenceRadius(), boundProps.radii);
            boolean night = labTheme != null ? labTheme.isDark() : labDark;
            Rect box = boundProps.boundsWithPadding;
            boolean live = Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated()
                    && getGlassSettings().isBlurEnabled && glassSource != null
                    && !org.telegram.messenger.LagramBootOptimizer.isDeferringFirstFrameBlur();
            if (live) {
                if (!referenceGlassRecordedByEngine || !referenceGlass.ready()) {
                    try {
                        referenceGlass.record(box, dpf2(1), night, headerGlass, glassSource,
                                getSourceOffsetX(), getSourceOffsetY());
                    } catch (RuntimeException failedCapture) {
                        referenceGlass.discard();
                        live = false;
                    }
                }
            } else {
                referenceGlass.discard();
            }
            referenceGlassRecordedByEngine = false;
            android.view.View host = pearlHost == null ? null : pearlHost.get();
            if (host == null && getCallback() instanceof android.view.View) host = (android.view.View) getCallback();
            PearlAmbient.observe(host);
            referenceGlass.draw(canvas, box, dpf2(1), night, headerGlass, live ? null : drawn,
                    getSourceOffsetX(), getSourceOffsetY(), getAlpha());
            return;
        }
        final boolean restoreLabBg = labEnabled() && backgroundColor == Color.TRANSPARENT && Color.alpha(labFallbackBackgroundColor) > 0;
        if (restoreLabBg) {
            backgroundColor = labFallbackBackgroundColor;
        }
        impl.draw(canvas, drawn);
        if (restoreLabBg) {
            backgroundColor = Color.TRANSPARENT;
        }
        if (!isM3EStyle && !isPearlV4Style && !boundProps.hasArrow() && !boundProps.body.isEmpty()) {
            final boolean isDarkBorder = labTheme != null
                    ? labTheme.isDark()
                    : (Color.alpha(backgroundColor) > 0 ? isDarkGlassSurface() : LagramMaterial3Expressive.isCurrentThemeDarkSafe());
            LagramMaterial3Expressive.SHARED.drawHairlineBorderRadii(
                    canvas, boundProps.body, boundProps.radii, isDarkBorder, getAlpha());
        } else if (boundProps.hasArrow() && !isPearlV4Style) {
            drawRim(canvas, getAlpha() / 255f);
        }
    }

    private static GlassSource softwareSource(GlassSource source) {
        source = unwrap(source);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && source instanceof GlassSourceRenderNode) {
            final GlassSource fallback = ((GlassSourceRenderNode) source).getFallbackSource();
            return fallback != null ? unwrap(fallback) : source;
        }
        return source;
    }

    private Impl impl;
    private boolean implInvalidated = true;
    private GlassSource resolvedFor;
    private boolean resolvedOpaque;

    private ImplColor colorImpl;

    private ImplColor getColorImpl() {
        if (colorImpl == null) {
            colorImpl = new ImplColor();
        }
        return colorImpl;
    }
    private ImplBitmap bitmapImpl;
    private ImplCanvas canvasImpl;
    // typed as Impl: the render node one is only loaded on Android 10+
    private Impl renderNodeImpl;

    /**
     * The implementation for the source as it is now: a wrapped source may change, a tint may become opaque (the glass
     * without blur), the liquid glass may be switched on or off.
     */
    private Impl resolveImpl() {
        if (implInvalidated) {
            final GlassSource picked = pickSource();
            if (source != picked) {
                source = picked;
                invalidateDisplayList();
            }
        }
        final GlassSource unwrapped = getUnwrappedSource();
        final boolean opaque = Color.alpha(backgroundColor) == 255;
        if (impl == null || implInvalidated || resolvedFor != unwrapped || resolvedOpaque != opaque) {
            implInvalidated = false;
            resolvedFor = unwrapped;
            resolvedOpaque = opaque;

            final Impl newImpl;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && source instanceof BlurredBackgroundDrawableViewFactory.DrawableOwner
                    && !(unwrapped instanceof GlassSourceColor) && !(unwrapped instanceof GlassSourceBitmap)) {
                // the source records into its drawables and tells them when to record again
                if (renderNodeImpl == null) {
                    renderNodeImpl = createRenderNodeImpl();
                }
                newImpl = renderNodeImpl;
            } else {
                newImpl = directImpl(unwrapped);
            }
            if (renderNodeImpl != null) {
                renderNodeImpl.setLiquidGlassEnabled(newImpl == renderNodeImpl && isShaderEffectEnabled());
            }
            if (impl != newImpl && impl != null) {
                impl.discard();
            }
            impl = newImpl;
        }
        return impl;
    }

    /** The implementation drawing the source directly. */
    private Impl directImpl(GlassSource source) {
        source = unwrap(source);
        if (Color.alpha(backgroundColor) == 255 || source instanceof GlassSourceColor) {
            return getColorImpl();
        }
        if (source instanceof GlassSourceBitmap) {
            if (bitmapImpl == null) {
                bitmapImpl = new ImplBitmap();
            }
            return bitmapImpl;
        }
        if (canvasImpl == null) {
            canvasImpl = new ImplCanvas();
        }
        return canvasImpl;
    }

    @RequiresApi(api = Build.VERSION_CODES.Q)
    private Impl createRenderNodeImpl() {
        final Impl impl = new ImplRenderNode();
        impl.setClipToOutline(clipToOutline);
        impl.setAlpha(getAlpha() / 255f);
        impl.onBoundPropsChanged();
        return impl;
    }

    private abstract static class Impl {
        abstract void draw(Canvas canvas, GlassSource source);

        void discard() {

        }

        /* The render node implementation's own */

        void setClipToOutline(boolean clipToOutline) {

        }

        void setAlpha(float alpha) {

        }

        void invalidate() {

        }

        boolean hasDisplayList() {
            return true;
        }

        void record() {

        }

        void setLiquidGlassEnabled(boolean enabled) {

        }

        void onBoundPropsChanged() {

        }

        void onColorsChanged() {

        }
    }

    /** An opaque tint or a color source: the fill and the shadow as a nine-patch, baked once per color. */
    private final class ImplColor extends Impl {
        private final Blur3HashImpl hashBuilder = new Blur3HashImpl();
        private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect ninePatchPadding = new Rect();
        private NinePatchDrawable ninePatch;
        private long ninePatchHash;
        private final Bitmap[] ninePatchRef = new Bitmap[1];

        @Override
        void draw(Canvas canvas, GlassSource source) {
            final GlassSource unwrapped = unwrap(source);
            final int sourceColor = Color.alpha(backgroundColor) != 255 && unwrapped instanceof GlassSourceColor
                ? ((GlassSourceColor) unwrapped).getColor() : 0;
            drawFill(canvas, ColorUtils.compositeColors(backgroundColor, sourceColor));
        }

        /** The fill (may be transparent: the shadow alone) in the shape. */
        void drawFill(Canvas canvas, int fillColor) {
            if (Color.alpha(fillColor) == 0 && Color.alpha(shadowColor) == 0) {
                return;
            }
            if (boundProps.hasArrow()) {
                // not sliceable: the path with its shadow
                final float alpha = getAlpha() / 255f;
                arrowPaint.setColor(Theme.multAlpha(fillColor, alpha));
                final int shadow = Theme.multAlpha(shadowColor, alpha * shadowAlpha);
                if (Color.alpha(shadow) != 0) {
                    arrowPaint.setShadowLayer(shadowLayerRadius, shadowLayerDx, shadowLayerDy, shadow);
                } else {
                    arrowPaint.clearShadowLayer();
                }
                canvas.drawPath(boundProps.path, arrowPaint);
                return;
            }
            final NinePatchDrawable ninePatch = check(fillColor);
            final Rect b = boundProps.boundsWithPadding;
            ninePatch.setBounds(
                b.left - ninePatchPadding.left,
                b.top - ninePatchPadding.top,
                b.right + ninePatchPadding.right,
                b.bottom + ninePatchPadding.bottom
            );
            ninePatch.setAlpha(getAlpha());
            ninePatch.draw(canvas);
        }

        /** The fill (may be transparent) with the shadow, for the current radii and shadow. */
        NinePatchDrawable check(int fillColor) {
            hashBuilder.start();
            hashBuilder.add(fillColor);
            hashBuilder.add(shadowColor);
            hashBuilder.add(boundProps.radii);
            hashBuilder.addF(shadowLayerRadius);
            hashBuilder.addF(shadowLayerDx);
            hashBuilder.addF(shadowLayerDy);
            final long hash = hashBuilder.get();

            if (ninePatch == null || ninePatchHash != hash) {
                ninePatchHash = hash;
                final int colorHint = Color.alpha(fillColor) == 255 ? fillColor : NinePatchBuilder.NO_COLOR;
                ninePatch = NinePatchBuilder.createNinePatch(
                    ninePatchRef,
                    fillColor,
                    boundProps.radii,
                    shadowLayerRadius,
                    shadowColor,
                    shadowLayerDx,
                    shadowLayerDy,
                    colorHint
                );
                ninePatch.getPadding(ninePatchPadding);
            }
            return ninePatch;
        }
    }

    /** A bitmap source: its shader in the shape, over the shadow of a transparent nine-patch. */
    private final class ImplBitmap extends Impl {
        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix shaderMatrix = new Matrix();
        private WeakReference<Bitmap> bitmapInShader = new WeakReference<>(null);
        private @Nullable BitmapShader bitmapShader;

        {
            bitmapPaint.setFilterBitmap(true);
        }

        @Override
        void draw(Canvas canvas, GlassSource s) {
            final GlassSourceBitmap source = (GlassSourceBitmap) unwrap(s);
            final int alpha = getAlpha();
            final Bitmap newBitmap = source.getBitmap();
            if (newBitmap != bitmapInShader.get()) {
                bitmapInShader = new WeakReference<>(newBitmap);
                if (newBitmap != null && !newBitmap.isRecycled()) {
                    bitmapShader = new BitmapShader(newBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    bitmapPaint.setShader(bitmapShader);
                } else {
                    bitmapShader = null;
                    bitmapPaint.setShader(null);
                }
            }

            if (Color.alpha(shadowColor) > 0) {
                getColorImpl().drawFill(canvas, 0);
            }

            if (bitmapShader != null && newBitmap != null && !newBitmap.isRecycled() && alpha > 0) {
                shaderMatrix.set(source.getMatrix());
                shaderMatrix.postTranslate(-getSourceOffsetX(), -getSourceOffsetY());
                bitmapShader.setLocalMatrix(shaderMatrix);
                bitmapPaint.setAlpha(alpha);
                boundProps.draw(canvas, bitmapPaint);
            }

            final int backgroundColor = Theme.multAlpha(BlurredBackgroundDrawable.this.backgroundColor, alpha / 255f);
            if (Color.alpha(backgroundColor) > 0) {
                fillPaint.setColor(backgroundColor);
                boundProps.draw(canvas, fillPaint);
            }
        }
    }

    /** Any source: drawn into the shape on every draw, under the tint. */
    private final class ImplCanvas extends Impl {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        {
            shadowPaint.setColor(0);
        }

        @Override
        void draw(Canvas canvas, GlassSource source) {
            final int alpha = getAlpha();
            if (alpha == 0) {
                return;
            }

            final int backgroundColor = Theme.multAlpha(BlurredBackgroundDrawable.this.backgroundColor, alpha / 255f);
            if (Color.alpha(shadowColor) > 0 && alpha == 255 && shadowAlpha > 0) {
                shadowPaint.setShadowLayer(shadowLayerRadius, shadowLayerDx, shadowLayerDy, Theme.multAlpha(shadowColor, shadowAlpha));
                boundProps.drawShadows(canvas, shadowPaint, inAppKeyboardOptimization);
            }

            final Rect b = boundProps.boundsWithPadding;
            final float sL = b.left + getSourceOffsetX();
            final float sT = b.top + getSourceOffsetY();
            final float sR = b.right + getSourceOffsetX();
            final float sB = b.bottom + getSourceOffsetY();

            final boolean needSaveLayer = alpha != 255;
            if (needSaveLayer) {
                canvas.saveLayerAlpha(b.left, b.top, b.right, b.bottom, alpha);
            }

            canvas.save();
            canvas.clipPath(boundProps.path);
            canvas.translate(b.left, b.top);
            canvas.translate(-sL, -sT);
            source.draw(canvas, sL, sT, sR, sB);
            canvas.restore();

            if (Color.alpha(backgroundColor) > 0) {
                fillPaint.setColor(backgroundColor);
                boundProps.draw(canvas, fillPaint);
            }

            if (needSaveLayer) {
                canvas.restore();
            }
        }
    }

    /**
     * A source that keeps track of its drawables (Android 10+): recorded into a render node, recorded again when the
     * source, the bounds, the position or the colors change. The liquid glass effect works on the recorded source.
     */
    @RequiresApi(api = Build.VERSION_CODES.Q)
    private final class ImplRenderNode extends Impl {
        // a 1dp blur in the design
        private final float OUTLINE_SHADOW_RADIUS = dpf2(0.55f);

        private final Outline outline = new Outline();
        private final Rect outlineRect = new Rect();
        private final RenderNode renderNode = new RenderNode("BlurredNode");
        private final RenderNode renderNodeFill = new RenderNode("BlurredFill");
        private final Paint paintShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint paintOutlineShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float lastShadowRadius = -1f, lastShadowDx, lastShadowDy;
        private int lastShadowColor;
        private int lastOutlineShadowColor;
        private int lastOuterW = -1, lastOuterH = -1;
        private int lastFillW = -1, lastFillH = -1, lastFillDownsample = -1;
        private float lastFillTx = Float.NaN, lastFillTy = Float.NaN;
        private float lastFillSL = Float.NaN, lastFillST = Float.NaN, lastFillSR = Float.NaN, lastFillSB = Float.NaN;
        private float lastFillOriginX = Float.NaN, lastFillOriginY = Float.NaN;
        private GlassSource lastFillSource;
        private long lastFillSourceLayoutVersion = -1L;
        private boolean outerRecordedValid;
        private boolean outerRecordedOpaque;
        private boolean outerRecordedHasLiquid;
        private int outerRecordedBgColor;
        private int outerRecordedW;
        private int outerRecordedH;
        private boolean outerRecordedDark;
        private LiquidGlassEffect liquidGlassEffect;
        private int lastRecordedTuningVersion = -1;
        private boolean invalidated = true;
        private boolean clipToOutline = true;
        private final RectF sourceBounds = new RectF();

        /** How much the lens is downsampled: 2x crisp downsample for floating pills/circles (<= 76dp) to save 75% VRAM/fill-rate, full source downsample for larger bars/sheets. */
        private int getLensDownsample() {
            if (liquidGlassEffect == null || Build.VERSION.SDK_INT < 33 || !(source instanceof GlassFadeBlurredDrawable.GlassFadeDownsampledSource)) {
                return 1;
            }
            final GlassFadeBlurredDrawable.GlassFadeDownsampledSource downsampled = (GlassFadeBlurredDrawable.GlassFadeDownsampledSource) source;
            if (!downsampled.isDownsampledSourceSupported()) {
                return 1;
            }
            final int sourceDownsample = Math.max(downsampled.getDownsample(), 1);
            final RectF body = boundProps.body;
            if (body.width() > 0f && body.height() > 0f) {
                if (Math.max(body.width(), body.height()) <= dp(76f)) {
                    return Math.min(4, sourceDownsample);
                }
            }
            return sourceDownsample;
        }

        ImplRenderNode() {
            renderNode.setClipToOutline(true);
            renderNode.setClipToBounds(true);
            renderNodeFill.setPivotX(0f);
            renderNodeFill.setPivotY(0f);
            paintShadow.setColor(0);
            paintOutlineShadow.setColor(0);
        }

        @Override
        void setClipToOutline(boolean clipToOutline) {
            this.clipToOutline = clipToOutline;
            // the arrow's path is not an outline every Android clips by: the canvas clips it
            renderNode.setClipToOutline(clipToOutline && !boundProps.hasArrow());
        }

        @Override
        void setAlpha(float alpha) {
            renderNode.setAlpha(alpha);
        }

        @Override
        void invalidate() {
            invalidated = true;
        }

        @Override
        boolean hasDisplayList() {
            return renderNode.hasDisplayList() && (outerRecordedOpaque || renderNodeFill.hasDisplayList());
        }

        @Override
        void setLiquidGlassEnabled(boolean enabled) {
            if (enabled == (liquidGlassEffect != null) || Build.VERSION.SDK_INT < 33) {
                return;
            }
            if (enabled) {
                liquidGlassEffect = new LiquidGlassEffect(renderNodeFill);
            } else {
                liquidGlassEffect = null;
                renderNodeFill.setRenderEffect(null);
            }
            invalidated = true;
        }

        @Override
        void onBoundPropsChanged() {
            final Rect b = boundProps.boundsWithPadding;
            outlineRect.set(0, 0, b.width(), b.height());
            getOutline(outline, outlineRect, boundProps.radii);
            outline.setAlpha(1);

            if (!b.isEmpty()) {
                final int nw = b.width();
                final int nh = b.height();
                if (nw != lastOuterW || nh != lastOuterH) {
                    lastOuterW = nw;
                    lastOuterH = nh;
                    renderNode.setPosition(0, 0, nw, nh);
                }
                renderNode.setOutline(outline);
                renderNode.setClipToOutline(clipToOutline && !boundProps.hasArrow());
                invalidated = true;
            }
        }

        @Override
        void onColorsChanged() {
            invalidated = true;
        }

        @Override
        void record() {
            invalidated = false;
            lastRecordedTuningVersion = org.telegram.messenger.LagramConfig.liquidGlassTuningVersion;
            final Rect b = boundProps.boundsWithPadding;
            if (b.isEmpty()) {
                renderNode.discardDisplayList();
                renderNodeFill.discardDisplayList();
                outerRecordedValid = false;
                return;
            }
            final boolean isOpaque = Color.alpha(backgroundColor) == 255;
            final boolean hasLiquid = liquidGlassEffect != null && Build.VERSION.SDK_INT >= 33;

            if (!isOpaque) {
                final float sL = b.left + getSourceOffsetX();
                final float sT = b.top + getSourceOffsetY();
                final float sR = b.right + getSourceOffsetX();
                final float sB = b.bottom + getSourceOffsetY();

                // the lens works in the pixels of the source, on their grid, as a progressive blur does
                final int downsample = getLensDownsample();
                final float originX, originY;
                final int fillW, fillH;
                if (downsample > 1) {
                    final GlassFadeBlurredDrawable.GlassFadeDownsampledSource downsampled = (GlassFadeBlurredDrawable.GlassFadeDownsampledSource) source;
                    originX = GlassFadeBlurredDrawable.alignDownsampleOrigin(sL, downsampled.getDownsampleOffsetX(), downsample) - downsample;
                    originY = GlassFadeBlurredDrawable.alignDownsampleOrigin(sT, downsampled.getDownsampleOffsetY(), downsample) - downsample;
                    fillW = (int) Math.ceil((sR - originX) / downsample) + 1;
                    fillH = (int) Math.ceil((sB - originY) / downsample) + 1;
                } else {
                    originX = sL;
                    originY = sT;
                    fillW = b.width();
                    fillH = b.height();
                }
                final boolean fillGeomChanged = fillW != lastFillW || fillH != lastFillH || downsample != lastFillDownsample;
                if (fillW != lastFillW || fillH != lastFillH) {
                    lastFillW = fillW;
                    lastFillH = fillH;
                    renderNodeFill.setPosition(0, 0, fillW, fillH);
                }
                if (downsample != lastFillDownsample) {
                    lastFillDownsample = downsample;
                    renderNodeFill.setScaleX(downsample);
                    renderNodeFill.setScaleY(downsample);
                }
                final float tx = originX - sL;
                final float ty = originY - sT;
                if (tx != lastFillTx || ty != lastFillTy) {
                    lastFillTx = tx;
                    lastFillTy = ty;
                    renderNodeFill.setTranslationX(tx);
                    renderNodeFill.setTranslationY(ty);
                }

                if (hasLiquid) {
                    final RectF body = boundProps.body;
                    final int thickness = Math.max(Math.min(
                        boundProps.liquidThickness <= 0 ? dp(12.5f) : boundProps.liquidThickness,
                        (int) (Math.min(body.width(), body.height()) * 0.52f)), 1);

                    if (boundProps.hasArrow()) {
                        // the stripe the arrow changes, with the lens' band past its fillets, but clear of the corners
                        final float stripe = Math.max(boundProps.arrowHalfBase, Math.min(boundProps.arrowHalfBase + thickness + 1,
                            Math.min(boundProps.arrowFreeStart, boundProps.arrowFreeEnd)));
                        liquidGlassEffect.setArrow(
                            boundProps.arrowAxisX() - body.centerX(), boundProps.arrowAxisY() - body.centerY(),
                            boundProps.arrowDirX(), boundProps.arrowDirY(),
                            boundProps.arrowHeight, Math.min(boundProps.arrowTipRadius, boundProps.arrowHeight), boundProps.arrowFilletRadius,
                            stripe);
                    } else {
                        liquidGlassEffect.clearArrow();
                    }
                    liquidGlassEffect.update(
                        body.width(), body.height(),
                        body.left - b.left, body.top - b.top,
                        boundProps.shaderRadii[0], boundProps.shaderRadii[2], boundProps.shaderRadii[4], boundProps.shaderRadii[6],
                        thickness,
                        boundProps.liquidIntensity,
                        boundProps.liquidIndex,
                        backgroundColor,
                        tx, ty,
                        downsample,
                        isDarkGlassSurface()
                    );
                }

                boolean canReuseFillDisplayList = false;
                long sourceLayoutVersion = -1L;
                GlassCaptureSourceCanvas.Source canvasSource = null;
                GlassSourceRenderNode noiseSuppressorSource = null;
                boolean pureRenderNodeSource = false;
                GlassSource effectiveSource = unwrap(source);
                if (effectiveSource instanceof GlassSourceCrossfade) {
                    final GlassSource steady = ((GlassSourceCrossfade) effectiveSource).getActiveSteadySource();
                    if (steady != null) {
                        effectiveSource = unwrap(steady);
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && effectiveSource instanceof GlassCaptureSourceCanvas.Source) {
                    canvasSource = (GlassCaptureSourceCanvas.Source) effectiveSource;
                    sourceLayoutVersion = canvasSource.getChildNodeLayoutVersion();
                } else if (effectiveSource instanceof GlassSourceRenderNode) {
                    final GlassSourceRenderNode rnSource = (GlassSourceRenderNode) effectiveSource;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        canvasSource = rnSource.getReusableCanvasSource();
                        if (canvasSource == null && rnSource.isReusableNoiseSuppressorSource()) {
                            noiseSuppressorSource = rnSource;
                            sourceLayoutVersion = rnSource.getNoiseSuppressorReuseVersion();
                        }
                    }
                    if (canvasSource != null) {
                        sourceLayoutVersion = canvasSource.getChildNodeLayoutVersion() ^ (rnSource.getReusableStructureVersion() << 40);
                    } else if (noiseSuppressorSource == null && rnSource.isPureRenderNodeSource()) {
                        pureRenderNodeSource = true;
                        sourceLayoutVersion = rnSource.getReusableStructureVersion();
                    }
                }
                if ((canvasSource != null || noiseSuppressorSource != null || pureRenderNodeSource)
                        && !fillGeomChanged
                        && renderNodeFill.hasDisplayList()
                        && lastFillSource == effectiveSource
                        && lastFillSourceLayoutVersion == sourceLayoutVersion
                        && lastFillSL == sL && lastFillST == sT && lastFillSR == sR && lastFillSB == sB
                        && lastFillOriginX == originX && lastFillOriginY == originY) {
                    if (canvasSource != null) {
                        canvasSource.ensureChildNodesRecorded(sL, sT, sR, sB);
                        canReuseFillDisplayList = true;
                    } else if (noiseSuppressorSource != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        canReuseFillDisplayList = noiseSuppressorSource.checkNoiseSuppressorDisplayLists();
                    } else {
                        canReuseFillDisplayList = true;
                    }
                }
                if (!canReuseFillDisplayList) {
                    Canvas c = renderNodeFill.beginRecording();
                    if (downsample > 1) {
                        sourceBounds.set(sL, sT, sR, sB);
                        ((GlassFadeBlurredDrawable.GlassFadeDownsampledSource) source).drawDownsampled(c, sourceBounds, downsample, originX, originY);
                    } else {
                        c.save();
                        c.translate(-sL, -sT);
                        source.draw(c, sL, sT, sR, sB);
                        c.restore();
                    }
                    renderNodeFill.endRecording();
                    lastFillSource = effectiveSource;
                    lastFillSourceLayoutVersion = sourceLayoutVersion;
                    lastFillSL = sL;
                    lastFillST = sT;
                    lastFillSR = sR;
                    lastFillSB = sB;
                    lastFillOriginX = originX;
                    lastFillOriginY = originY;
                }
            }

            // Outer renderNode wraps renderNodeFill + sculpted 3D vertical gradient: cached across 120Hz scroll ticks.
            final int effectiveOverlayColor = (isOpaque || !hasLiquid) ? backgroundColor : 0;
            final int bw = b.width();
            final int bh = b.height();
            final boolean isDarkSurf = isDarkGlassSurface();
            if (!outerRecordedValid
                    || !renderNode.hasDisplayList()
                    || outerRecordedOpaque != isOpaque
                    || outerRecordedHasLiquid != hasLiquid
                    || outerRecordedBgColor != effectiveOverlayColor
                    || outerRecordedW != bw
                    || outerRecordedH != bh
                    || outerRecordedDark != isDarkSurf) {
                outerRecordedValid = true;
                outerRecordedOpaque = isOpaque;
                outerRecordedHasLiquid = hasLiquid;
                outerRecordedBgColor = effectiveOverlayColor;
                outerRecordedW = bw;
                outerRecordedH = bh;
                outerRecordedDark = isDarkSurf;

                Canvas c = renderNode.beginRecording();
                if (isOpaque) {
                    c.drawColor(backgroundColor);
                } else {
                    c.drawRenderNode(renderNodeFill);
                    if (!hasLiquid && Color.alpha(backgroundColor) != 0) {
                        c.drawColor(backgroundColor);
                    }
                }
                renderNode.endRecording();
            }
        }

        @Override
        void draw(Canvas canvas, GlassSource source) {
            if (!hasDisplayList() || invalidated) {
                record();
            }

            final float effectiveShadowAlpha = renderNode.getAlpha() * shadowAlpha;
            final int color = Theme.multAlpha(shadowColor, effectiveShadowAlpha);
            if (Color.alpha(color) != 0) {
                if (color != lastShadowColor || shadowLayerRadius != lastShadowRadius
                        || shadowLayerDx != lastShadowDx || shadowLayerDy != lastShadowDy) {
                    lastShadowColor = color;
                    lastShadowRadius = shadowLayerRadius;
                    lastShadowDx = shadowLayerDx;
                    lastShadowDy = shadowLayerDy;
                    paintShadow.setShadowLayer(shadowLayerRadius, shadowLayerDx, shadowLayerDy, color);
                }
                boundProps.drawShadows(canvas, paintShadow, inAppKeyboardOptimization);
            }
            final int outlineShadow = liquidGlassEffect != null ? 0 : Theme.multAlpha(outlineShadowColor, effectiveShadowAlpha);
            if (Color.alpha(outlineShadow) != 0) {
                if (outlineShadow != lastOutlineShadowColor) {
                    lastOutlineShadowColor = outlineShadow;
                    paintOutlineShadow.setShadowLayer(OUTLINE_SHADOW_RADIUS, 0, 0, outlineShadow);
                }
                boundProps.drawShadows(canvas, paintOutlineShadow, inAppKeyboardOptimization);
            }

            final Rect b = boundProps.boundsWithPadding;
            canvas.save();
            if (boundProps.hasArrow()) {
                canvas.clipPath(boundProps.path);
            }
            canvas.translate(b.left, b.top);
            canvas.drawRenderNode(renderNode);
            canvas.restore();
        }

        @Override
        void discard() {
            renderNode.discardDisplayList();
            renderNodeFill.discardDisplayList();
            outerRecordedValid = false;
            lastOuterW = -1;
            lastOuterH = -1;
            lastFillW = -1;
            lastFillH = -1;
            lastFillDownsample = -1;
            lastFillTx = Float.NaN;
            lastFillTy = Float.NaN;
            lastFillSL = Float.NaN;
            lastFillST = Float.NaN;
            lastFillSR = Float.NaN;
            lastFillSB = Float.NaN;
            lastFillOriginX = Float.NaN;
            lastFillOriginY = Float.NaN;
            lastFillSource = null;
            lastFillSourceLayoutVersion = -1L;
            invalidated = true;
        }
    }
}
