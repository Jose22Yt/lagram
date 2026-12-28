package org.telegram.ui.ActionBar;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.NinePatchDrawable;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LagramBubbleMetrics;
import org.telegram.messenger.SharedConfig;
import org.telegram.utils.wallpaper.drawable.MotionBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import org.telegram.ui.Components.blur3.drawable.PearlAmbient;
import org.telegram.ui.Components.blur3.utils.NinePatchBuilder;
import org.telegram.ui.lagram.LagramGlassContrastPolicy;
import org.telegram.ui.lagram.LagramWallpaperBubbleBlur;

import java.nio.ByteBuffer;
import java.util.Arrays;

public class MessageDrawable extends Drawable {

    public static final int IOS_BUBBLE_RADIUS_DP = LagramBubbleMetrics.CORNER_RADIUS;
    public static final int IOS_MERGED_RADIUS_DP = LagramBubbleMetrics.MERGED_RADIUS;
    private final LagramBubbleGeometry bubbleGeometry = new LagramBubbleGeometry();

    private Shader gradientShader;
    private PearlBubble pearlBubble;

    // Keep the native tail, grouped corners and actual bubble bounds in a single fill.
    private final class PearlBubble {
        private final Paint fill = new Paint();
        private final Matrix matrix = new Matrix();
        private final RectF bounds = new RectF();
        private PearlAmbient palette;
        private int color, intensity, ink;
        private Shader shader;

        private int tint(int target, float amount) {
            double minimum = Math.min(4.5, ColorUtils.calculateContrast(ink, color));
            while (amount > .001f) {
                // Float interpolation can truncate 255 to 254. Contrast requires an opaque
                // background. The drawable's alpha is applied separately by the paint.
                int candidate = ColorUtils.blendARGB(color, target, amount) | Color.BLACK;
                if (ColorUtils.calculateContrast(ink, candidate) >= minimum) return candidate;
                amount *= .5f;
            }
            return color;
        }

        void draw(Canvas canvas, Path path, Paint source, PearlAmbient colors, int text) {
            path.computeBounds(bounds, true);
            if (bounds.isEmpty()) return;
            int base = source.getColor() | Color.BLACK;
            if (palette != colors || color != base || ink != text || intensity != LagramConfig.pearlIntensity) {
                palette = colors;
                color = base;
                ink = text;
                intensity = LagramConfig.pearlIntensity;
                int body = tint(colors.light, intensity * .0009f);
                shader = new LinearGradient(0, 0, 0, 1,
                        new int[]{tint(Color.WHITE, .055f), tint(Color.WHITE, .022f), body, tint(Color.BLACK, .04f)},
                        new float[]{0f, .18f, .52f, 1f}, Shader.TileMode.CLAMP);
            }
            matrix.setScale(1, Math.min(bounds.height(), dp(64)));
            matrix.postTranslate(0, bounds.top);
            shader.setLocalMatrix(matrix);
            fill.set(source);
            fill.setAntiAlias(true);
            fill.setShader(shader);
            canvas.drawPath(path, fill);
        }
    }
    private int currentBackgroundWidth;
    private int currentBackgroundHeight;
    private int rawTopY;
    public Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Paint selectedPaint;
    private Paint glassSheenPaint;
    private Paint glassBorderPaint;
    private Paint wallpaperBlurPaint;
    private Drawable wallpaperOverride;

    public void setWallpaperOverride(Drawable wallpaper) {
        this.wallpaperOverride = wallpaper;
    }
    private LinearGradient glassSheenShader;
    private LinearGradient glassBorderShader;
    private final Matrix glassMatrix = new Matrix();
    private final Matrix wallpaperBlurMatrix = new Matrix();
    private boolean glassShadersReady;
    private boolean lastGlassDark;
    private int lastGlassStyle = -1;
    private boolean hasCachedDarkSurface;
    private int lastDarkSurfaceColor;
    private boolean lastDarkSurfaceResult;
    private boolean hasCachedIos27TextContrast;
    private int lastIos27TextColor;
    private boolean lastIos27DarkFrosted;
    private int lastDirectPathLeft = Integer.MIN_VALUE;
    private int lastDirectPathTop = Integer.MIN_VALUE;
    private int lastDirectPathRight = Integer.MIN_VALUE;
    private int lastDirectPathBottom = Integer.MIN_VALUE;
    private int lastDirectPathRad = -1;
    private int lastDirectPathNearRad = -1;
    private boolean lastDirectPathTopNear;
    private boolean lastDirectPathBottomNear;
    private boolean lastDirectPathButtonsBottom;
    private float lastDirectPathDensity = Float.NaN;
    private float bitmapCacheDensity = Float.NaN;
    private boolean lastDirectTailsVisible;
    private boolean bitmapTailsVisible;
    private int currentColor;
    private int currentGradientColor1;
    private int currentGradientColor2;
    private int currentGradientColor3;
    private boolean currentAnimateGradient;

    private RectF rect = new RectF();
    private final RectF m3eRect = new RectF();
    private final RectF m3eStrokeRect = new RectF();
    private final Path m3ePath = new Path();
    private final Path m3eStrokePath = new Path();
    private final float[] m3eRadii = new float[8];
    private final float[] m3eStrokeRadii = new float[8];
    private Paint m3eStrokePaint;
    private Matrix matrix = new Matrix();
    private int currentType;
    public boolean isSelected;
    private Path path;

    public Path getPath() {
        return path;
    }

    private Rect backupRect = new Rect();

    private Theme.ResourcesProvider resourcesProvider;
    private final boolean isOut;

    private int topY;
    private boolean isTopNear;
    private boolean isBottomNear;
    private boolean botButtonsBottom;
    public boolean themePreview;

    public static MotionBackgroundDrawable[] motionBackground = new MotionBackgroundDrawable[3];

    public Integer overrideColor = null;
    public boolean shadow = true;
    private int[] currentShadowDrawableRadius = new int[]{-1, -1, -1, -1};
    private Bitmap[] shadowDrawableBitmap = new Bitmap[4];
    private Drawable[] shadowDrawable = new Drawable[4];
    private int[] shadowDrawableColor = new int[]{0xffffffff, 0xffffffff, 0xffffffff, 0xffffffff};

    private int[][] currentBackgroundDrawableRadius = new int[][]{
            {-1, -1, -1, -1},
            {-1, -1, -1, -1},
            {-1, -1, -1, -1},
            {-1, -1, -1, -1}
    };
    private Drawable[][] backgroundDrawable = new Drawable[4][4];
    private int[][] backgroundDrawableColor = new int[][]{
            {0xffffffff, 0xffffffff, 0xffffffff, 0xffffffff},
            {0xffffffff, 0xffffffff, 0xffffffff, 0xffffffff},
            {0xffffffff, 0xffffffff, 0xffffffff, 0xffffffff},
            {0xffffffff, 0xffffffff, 0xffffffff, 0xffffffff}
    };

    public static final int TYPE_TEXT = 0;
    public static final int TYPE_MEDIA = 1;
    public static final int TYPE_PREVIEW = 2;

    Drawable transitionDrawable;
    int transitionDrawableColor;
    private int alpha;
    private boolean drawFullBubble;

    public MessageDrawable crossfadeFromDrawable;
    public float crossfadeProgress;
    public boolean isCrossfadeBackground;
    public boolean lastDrawWithShadow;
    private Bitmap crosfadeFromBitmap;
    private Shader crosfadeFromBitmapShader;

    PathDrawParams pathDrawCacheParams;
    private int overrideRoundRadius;
    private float overrideRounding;
    public boolean forceInvalidatePath;

    public MessageDrawable(int type, boolean out, boolean selected) {
        this(type, out, selected, null);
    }

    /** TYPE_MEDIA bubbles have no tail inset: the body spans the bounds minus the padding on both sides */
    public boolean isMediaType() {
        return currentType == TYPE_MEDIA;
    }

    public MessageDrawable(int type, boolean out, boolean selected, Theme.ResourcesProvider resourcesProvider) {
        super();
        this.resourcesProvider = resourcesProvider;
        isOut = out;
        currentType = type;
        isSelected = selected;
        path = new Path();
        selectedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        alpha = 255;
    }

    // compact mode: incoming bubbles are not drawn, outgoing ones are a solid tint without gradient or shadow
    // the cached bubble bitmap is rendered through draw(), and must not be left empty by compact mode
    private boolean renderingBackgroundCache;

    private boolean isCompact() {
        return currentType != TYPE_PREVIEW && overrideColor == null && Theme.isCompactMode(resourcesProvider);
    }

    private boolean isM3eBubbleActive() {
        return currentType != TYPE_PREVIEW
                && overrideColor == null
                && LagramConfig.isMaterialExpressiveEnabled()
                && !LagramConfig.glassMessages
                && !isCompact();
    }

    private boolean isLocalDark() {
        return resourcesProvider != null
                ? resourcesProvider.isDark()
                : LagramMaterial3Expressive.isCurrentThemeDarkSafe();
    }

    private int resolveM3eBubbleColor(boolean dark) {
        int base = isOut
                ? LagramMaterial3Expressive.SHARED.m3OutBubble(dark)
                : LagramMaterial3Expressive.SHARED.m3InBubble(dark);
        if (isSelected) {
            base = ColorUtils.compositeColors(LagramMaterial3Expressive.SHARED.m3BubbleSelected(dark), base);
        }
        return base;
    }

    private float getM3eOuterRadiusPx() {
        if (overrideRoundRadius != 0) {
            return overrideRoundRadius;
        }
        final int baseDp = Math.max(0, Math.min(20, SharedConfig.bubbleRadius));
        if (baseDp <= 0) {
            return 0f;
        }
        // Scales proportionally with SharedConfig.bubbleRadius: default 16-17dp -> 20-21dp (M3E 18-22dp range).
        final float m3eDp = Math.min(22f, Math.max(4f, baseDp * 1.25f));
        return dp(m3eDp);
    }

    /**
     * Populates {@link #m3eRect} and {@link #m3eRadii} for Material 3 Expressive Connected Bubbles
     * without allocations. Returns {@code true} when all 4 corners share the same radius (fast-path).
     */
    private boolean populateM3eGeometry(Rect bounds) {
        final float density = geometryDensity();
        final int padding = dp(2);
        final float topInset = LagramBubbleMetrics.verticalDrawInsetPx(density);
        final boolean hasTail = currentType != TYPE_MEDIA;
        final float tailWidth = hasTail ? Math.min(6f * density, Math.max(0f, (bounds.width() - padding * 2f) / 4f)) : 0f;
        final float left = bounds.left + padding + (!isOut && hasTail ? tailWidth : 0f);
        final float right = bounds.right - padding - (isOut && hasTail ? tailWidth : 0f);
        final float top = bounds.top + topInset;
        final float bottom = bounds.bottom - topInset;
        m3eRect.set(left, top, right, bottom);
        if (right <= left || bottom <= top) {
            Arrays.fill(m3eRadii, 0f);
            return true;
        }
        final float half = Math.max(0f, Math.min(m3eRect.width(), m3eRect.height()) * 0.5f);
        float outerRad = getM3eOuterRadiusPx();
        float innerRad = overrideRoundRadius != 0 ? outerRad : Math.min(outerRad, dp(5f));
        if (overrideRounding > 0f) {
            outerRad = AndroidUtilities.lerp(outerRad, half, overrideRounding);
            innerRad = AndroidUtilities.lerp(innerRad, half, overrideRounding);
        }
        outerRad = Math.max(0f, Math.min(outerRad, half));
        innerRad = Math.max(0f, Math.min(innerRad, outerRad));

        final float tl = isOut ? outerRad : (isTopNear ? innerRad : outerRad);
        final float tr = isOut ? (isTopNear ? innerRad : outerRad) : outerRad;
        final float br = isOut ? ((isBottomNear || botButtonsBottom) ? innerRad : outerRad) : (botButtonsBottom ? innerRad : outerRad);
        final float bl = isOut ? (botButtonsBottom ? innerRad : outerRad) : ((isBottomNear || botButtonsBottom) ? innerRad : outerRad);

        m3eRadii[0] = m3eRadii[1] = tl;
        m3eRadii[2] = m3eRadii[3] = tr;
        m3eRadii[4] = m3eRadii[5] = br;
        m3eRadii[6] = m3eRadii[7] = bl;
        return tl == tr && tr == br && br == bl;
    }

    private int getCompactOutColor() {
        int color = getColor(Theme.key_chat_compact_outBackground);
        if (isSelected) {
            color = ColorUtils.setAlphaComponent(color, Math.min(0xFF, Color.alpha(color) * 2));
        }
        return ColorUtils.compositeColors(color, getColor(Theme.key_chat_compact_background));
    }

    public boolean hasGradient() {
        return gradientShader != null && Theme.shouldDrawGradientIcons;
    }

    public void applyMatrixScale() {
        if (gradientShader instanceof BitmapShader) {
            if (isCrossfadeBackground && crosfadeFromBitmap != null) {
                int num = currentType == TYPE_PREVIEW ? 1 : 0;
                float scaleW = (crosfadeFromBitmap.getWidth() / (float) motionBackground[num].getBounds().width());
                float scaleH = (crosfadeFromBitmap.getHeight() / (float) motionBackground[num].getBounds().height());
                float scale = 1.0f / Math.min(scaleW, scaleH);
                matrix.postScale(scale, scale);
            } else {
                int num;
                if (themePreview) {
                    num = 2;
                } else {
                    num = currentType == TYPE_PREVIEW ? 1 : 0;
                }
                Bitmap bitmap = motionBackground[num].getBitmap();
                float scaleW = (bitmap.getWidth() / (float) motionBackground[num].getBounds().width());
                float scaleH = (bitmap.getHeight() / (float) motionBackground[num].getBounds().height());
                float scale = 1.0f / Math.min(scaleW, scaleH);
                matrix.postScale(scale, scale);
            }
        }
    }

    public Shader getGradientShader() {
        return gradientShader;
    }

    public Matrix getMatrix() {
        return matrix;
    }

    protected int getColor(int key) {
        if (currentType == TYPE_PREVIEW) {
            return Theme.getColor(key);
        }
        if (resourcesProvider != null) {
            return resourcesProvider.getColor(key);
        }
        return Theme.getColor(key);
    }

    protected int getCurrentColor(int key) {
        if (currentType == TYPE_PREVIEW) {
            return Theme.getColor(key);
        }
        return resourcesProvider != null ? resourcesProvider.getCurrentColor(key) : Theme.getCurrentColor(key);
    }

    public void setBotButtonsBottom(boolean botButtonsBottom) {
        this.botButtonsBottom = botButtonsBottom;
    }

    public void setTop(int top, int backgroundWidth, int backgroundHeight, boolean topNear, boolean bottomNear) {
        setTop(top, backgroundWidth, backgroundHeight, backgroundHeight, 0, 0, topNear, bottomNear);
    }

    public void setTop(int top, int backgroundWidth, int backgroundHeight, int heightOffset, int blurredViewTopOffset, int blurredViewBottomOffset, boolean topNear, boolean bottomNear) {
        if (crossfadeFromDrawable != null) {
            crossfadeFromDrawable.setTop(top, backgroundWidth, backgroundHeight, heightOffset, blurredViewTopOffset, blurredViewBottomOffset, topNear, bottomNear);
        }
        int color;
        int gradientColor1;
        int gradientColor2;
        int gradientColor3;
        boolean animatedGradient;
        if (overrideColor != null) {
            color = overrideColor;
            gradientColor1 = 0;
            gradientColor2 = 0;
            gradientColor3 = 0;
            animatedGradient = false;
        } else if (isOut && isCompact()) {
            color = getCompactOutColor();
            gradientColor1 = 0;
            gradientColor2 = 0;
            gradientColor3 = 0;
            animatedGradient = false;
        } else if (isM3eBubbleActive()) {
            color = resolveM3eBubbleColor(isLocalDark());
            gradientColor1 = 0;
            gradientColor2 = 0;
            gradientColor3 = 0;
            animatedGradient = false;
        } else if (isOut) {
            color = getColor(isSelected ? Theme.key_chat_outBubbleSelected : Theme.key_chat_outBubble);
            gradientColor1 = getCurrentColor(Theme.key_chat_outBubbleGradient1);
            gradientColor2 = getCurrentColor(Theme.key_chat_outBubbleGradient2);
            gradientColor3 = getCurrentColor(Theme.key_chat_outBubbleGradient3);
            animatedGradient = getCurrentColor(Theme.key_chat_outBubbleGradientAnimated) != 0;
        } else {
            color = getColor(isSelected ? Theme.key_chat_inBubbleSelected : Theme.key_chat_inBubble);
            gradientColor1 = 0;
            gradientColor2 = 0;
            gradientColor3 = 0;
            animatedGradient = false;
        }
        if (gradientColor1 != 0) {
            color = getColor(Theme.key_chat_outBubble);
        }
        int num = 0;
        if (themePreview) {
            num = 2;
        } else {
            num = currentType == TYPE_PREVIEW ? 1 : 0;
        }
        if (!isCrossfadeBackground && gradientColor2 != 0 && animatedGradient && motionBackground[num] != null) {
            int[] colors = motionBackground[num].getColors();
            currentColor = colors[0];
            currentGradientColor1 = colors[1];
            currentGradientColor2 = colors[2];
            currentGradientColor3 = colors[3];
        }
        if (isCrossfadeBackground && gradientColor2 != 0 && animatedGradient) {
            if (backgroundHeight != currentBackgroundHeight || crosfadeFromBitmapShader == null || currentColor != color || currentGradientColor1 != gradientColor1 || currentGradientColor2 != gradientColor2 || currentGradientColor3 != gradientColor3 || currentAnimateGradient != animatedGradient) {
                if (crosfadeFromBitmap == null) {
                    crosfadeFromBitmap = Bitmap.createBitmap(60, 80, Bitmap.Config.ARGB_8888);
                    crosfadeFromBitmap.setHasAlpha(false);
                    crosfadeFromBitmapShader = new BitmapShader(crosfadeFromBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                }
                if (motionBackground[num] == null) {
                    motionBackground[num] = new MotionBackgroundDrawable();
                    if (currentType != TYPE_PREVIEW) {
                        motionBackground[num].setPostInvalidateParent(true);
                    }
                }
                motionBackground[num].setColors(color, gradientColor1, gradientColor2, gradientColor3, crosfadeFromBitmap);
                crosfadeFromBitmapShader.setLocalMatrix(matrix);
            }
            gradientShader = crosfadeFromBitmapShader;
            paint.setShader(gradientShader);
            paint.setColor(0xffffffff);
            currentColor = color;
            currentAnimateGradient = animatedGradient;
            currentGradientColor1 = gradientColor1;
            currentGradientColor2 = gradientColor2;
            currentGradientColor3 = gradientColor3;
        } else if (gradientColor1 != 0 && (gradientShader == null || backgroundHeight != currentBackgroundHeight || currentColor != color || currentGradientColor1 != gradientColor1 || currentGradientColor2 != gradientColor2 || currentGradientColor3 != gradientColor3 || currentAnimateGradient != animatedGradient)) {
            if (gradientColor2 != 0 && animatedGradient) {
                if (motionBackground[num] == null) {
                    motionBackground[num] = new MotionBackgroundDrawable();
                    if (currentType != TYPE_PREVIEW) {
                        motionBackground[num].setPostInvalidateParent(true);
                    }
                }
                motionBackground[num].setColors(color, gradientColor1, gradientColor2, gradientColor3);
                gradientShader = motionBackground[num].getBitmapShader();
            } else {
                if (gradientColor2 != 0) {
                    if (gradientColor3 != 0) {
                        int[] colors = new int[]{gradientColor3, gradientColor2, gradientColor1, color};
                        gradientShader = new LinearGradient(0, blurredViewTopOffset, 0, backgroundHeight, colors, null, Shader.TileMode.CLAMP);
                    } else {
                        int[] colors = new int[]{gradientColor2, gradientColor1, color};
                        gradientShader = new LinearGradient(0, blurredViewTopOffset, 0, backgroundHeight, colors, null, Shader.TileMode.CLAMP);
                    }
                } else {
                    int[] colors = new int[]{gradientColor1, color};
                    gradientShader = new LinearGradient(0, blurredViewTopOffset, 0, backgroundHeight, colors, null, Shader.TileMode.CLAMP);
                }
            }
            paint.setShader(gradientShader);
            currentColor = color;
            currentAnimateGradient = animatedGradient;
            currentGradientColor1 = gradientColor1;
            currentGradientColor2 = gradientColor2;
            currentGradientColor3 = gradientColor3;
            paint.setColor(0xffffffff);
        } else if (gradientColor1 == 0) {
            if (gradientShader != null) {
                gradientShader = null;
                paint.setShader(null);
            }
            paint.setColor(color);
        }
        if (gradientShader instanceof BitmapShader) {
            motionBackground[num].setBounds(0, blurredViewTopOffset, backgroundWidth, backgroundHeight - heightOffset);
        }
        currentBackgroundWidth = backgroundWidth;
        currentBackgroundHeight = backgroundHeight;
        rawTopY = top;

        topY = top - (gradientShader instanceof BitmapShader ? heightOffset : 0);
        isTopNear = topNear;
        isBottomNear = bottomNear;
    }

    public void setTopBottomNear(boolean topNear, boolean bottomNear) {
        isTopNear = topNear;
        isBottomNear = bottomNear;
    }

    public int getTopY() {
        return topY;
    }

    private int dp(float value) {
        if (currentType == TYPE_PREVIEW) {
            return (int) Math.ceil(3 * value);
        } else {
            return AndroidUtilities.dp(value);
        }
    }

    public Paint getPaint() {
        return paint;
    }

    public Drawable[] getShadowDrawables() {
        return shadowDrawable;
    }

    private int getEffectiveBubbleRadiusPx() {
        return dp(Math.max(0, Math.min(20, SharedConfig.bubbleRadius)));
    }

    public Drawable getBackgroundDrawable() {
        checkBitmapCacheDensity();
        int newRad;
        if (overrideRoundRadius != 0) {
            newRad = overrideRoundRadius;
        } else if (overrideRounding > 0) {
            newRad = 0;
        } else {
            newRad = getEffectiveBubbleRadiusPx();
        }
        int idx;
        if (isTopNear && isBottomNear) {
            idx = 3;
        } else if (isTopNear) {
            idx = 2;
        } else if (isBottomNear) {
            idx = 1;
        } else {
            idx = 0;
        }
        int idx2;
        if (isSelected && botButtonsBottom) {
            idx2 = 3;
        } else if (isSelected) {
            idx2 = 1;
        } else if (botButtonsBottom) {
            idx2 = 2;
        } else {
            idx2 = 0;
        }
        int color;
        if (overrideColor != null) {
            color = overrideColor;
        } else if (isOut && isCompact()) {
            color = getCompactOutColor();
        } else if (isM3eBubbleActive()) {
            color = resolveM3eBubbleColor(isLocalDark());
        } else if (isSelected) {
            color = getColor(isOut ? Theme.key_chat_outBubbleSelected : Theme.key_chat_inBubbleSelected);
        } else {
            color = getColor(isOut ? Theme.key_chat_outBubble : Theme.key_chat_inBubble);
        }

        boolean drawWithShadow = shadow && gradientShader == null && !isSelected && !isCrossfadeBackground && !isCompact() && !isM3eBubbleActive();
        int shadowColor = getColor(isOut ? Theme.key_chat_outBubbleShadow : Theme.key_chat_inBubbleShadow);
        if (lastDrawWithShadow != drawWithShadow || currentBackgroundDrawableRadius[idx2][idx] != newRad || (drawWithShadow && shadowDrawableColor[idx] != shadowColor) || backgroundDrawableColor[idx2][idx] != color) {
            currentBackgroundDrawableRadius[idx2][idx] = newRad;
            renderingBackgroundCache = true;
            try {
                Bitmap bitmap = Bitmap.createBitmap(dp(50), dp(40), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);

                backupRect.set(getBounds());

                if (drawWithShadow) {
                    shadowDrawableColor[idx] = shadowColor;

                    Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

                    LinearGradient gradientShader = new LinearGradient(0, 0, 0, dp(40), new int[]{0x155F6569, 0x295F6569}, null, Shader.TileMode.CLAMP);
                    shadowPaint.setShader(gradientShader);
                    shadowPaint.setColorFilter(new PorterDuffColorFilter(shadowColor, PorterDuff.Mode.MULTIPLY));

                    shadowPaint.setShadowLayer(2, 0, 1, 0xffffffff);
                    if (AndroidUtilities.density > 1) {
                        setBounds(-1, -1, bitmap.getWidth() + 1, bitmap.getHeight() + 1);
                    } else {
                        setBounds(0, 0, bitmap.getWidth(), bitmap.getHeight());
                    }
                    draw(canvas, shadowPaint);

                    if (AndroidUtilities.density > 1) {
                        shadowPaint.setColor(0);
                        shadowPaint.setShadowLayer(0, 0, 0, 0);
                        shadowPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
                        setBounds(0, 0, bitmap.getWidth(), bitmap.getHeight());
                        draw(canvas, shadowPaint);
                    }
                }

                Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                shadowPaint.setColor(color);
                setBounds(0, 0, bitmap.getWidth(), bitmap.getHeight());
                draw(canvas, shadowPaint);

                backgroundDrawable[idx2][idx] = new NinePatchDrawable(bitmap, getByteBuffer(bitmap.getWidth() / 2 - 1, bitmap.getWidth() / 2 + 1, bitmap.getHeight() / 2 - 1, bitmap.getHeight() / 2 + 1, color).array(), new Rect(), null);
                setBounds(backupRect);
            } catch (Throwable ignore) {

            }
            renderingBackgroundCache = false;
        }
        lastDrawWithShadow = drawWithShadow;
        backgroundDrawableColor[idx2][idx] = color;
        Drawable background = backgroundDrawable[idx2][idx];
        if (background != null && background.getAlpha() != alpha) {
            background.setAlpha(alpha);
        }
        return background;
    }

    public Drawable getTransitionDrawable(int color) {
        if (transitionDrawable == null) {
            Bitmap bitmap = Bitmap.createBitmap(dp(50), dp(40), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);

            backupRect.set(getBounds());

            Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            shadowPaint.setColor(0xffffffff);
            setBounds(0, 0, bitmap.getWidth(), bitmap.getHeight());
            draw(canvas, shadowPaint);

            transitionDrawable = new NinePatchDrawable(bitmap, getByteBuffer(bitmap.getWidth() / 2 - 1, bitmap.getWidth() / 2 + 1, bitmap.getHeight() / 2 - 1, bitmap.getHeight() / 2 + 1, Color.WHITE).array(), new Rect(), null);
            setBounds(backupRect);
        }
        if (transitionDrawableColor != color) {
            transitionDrawableColor = color;
            transitionDrawable.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.MULTIPLY));
        }

        return transitionDrawable;
    }

    public MotionBackgroundDrawable getMotionBackgroundDrawable() {
        if (themePreview) {
            return motionBackground[2];
        }
        return motionBackground[currentType == TYPE_PREVIEW ? 1 : 0];
    }

    public Drawable getShadowDrawable() {
        checkBitmapCacheDensity();
        if (isCrossfadeBackground || isCompact() || LagramConfig.glassMessages || isM3eBubbleActive()) {
            return null;
        }
        if (gradientShader == null && !isSelected && crossfadeFromDrawable == null) {
            return null;
        }
        int newRad = getEffectiveBubbleRadiusPx();
        int idx;
        if (isTopNear && isBottomNear) {
            idx = 3;
        } else if (isTopNear) {
            idx = 2;
        } else if (isBottomNear) {
            idx = 1;
        } else {
            idx = 0;
        }
        boolean forceSetColor = false;
        if (currentShadowDrawableRadius[idx] != newRad) {
            currentShadowDrawableRadius[idx] = newRad;
            if (shadowDrawableBitmap[idx] != null) {
                shadowDrawableBitmap[idx].recycle();
            }
            try {
                Bitmap bitmap = Bitmap.createBitmap(dp(50), dp(40), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);

                Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

                LinearGradient gradientShader = new LinearGradient(0, 0, 0, dp(40), new int[]{0x155F6569, 0x295F6569}, null, Shader.TileMode.CLAMP);
                shadowPaint.setShader(gradientShader);

                shadowPaint.setShadowLayer(2, 0, 1, 0xffffffff);
                if (AndroidUtilities.density > 1) {
                    setBounds(-1, -1, bitmap.getWidth() + 1, bitmap.getHeight() + 1);
                } else {
                    setBounds(0, 0, bitmap.getWidth(), bitmap.getHeight());
                }
                draw(canvas, shadowPaint);

                int centralColorHint = NinePatchBuilder.NO_COLOR;
                if (AndroidUtilities.density > 1) {
                    centralColorHint = NinePatchBuilder.TRANSPARENT_COLOR;
                    shadowPaint.setColor(0);
                    shadowPaint.setShadowLayer(0, 0, 0, 0);
                    shadowPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
                    setBounds(0, 0, bitmap.getWidth(), bitmap.getHeight());
                    draw(canvas, shadowPaint);
                }

                shadowDrawableBitmap[idx] = bitmap;
                shadowDrawable[idx] = new NinePatchDrawable(bitmap, getByteBuffer(bitmap.getWidth() / 2 - 1, bitmap.getWidth() / 2 + 1, bitmap.getHeight() / 2 - 1, bitmap.getHeight() / 2 + 1, centralColorHint).array(), new Rect(), null);
                forceSetColor = true;
            } catch (Throwable ignore) {

            }
        }
        int color = getColor(isOut ? Theme.key_chat_outBubbleShadow : Theme.key_chat_inBubbleShadow);
        if (shadowDrawable[idx] != null && (shadowDrawableColor[idx] != color || forceSetColor)) {
            shadowDrawable[idx].setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.MULTIPLY));
            shadowDrawableColor[idx] = color;
        }
        return shadowDrawable[idx];
    }

    @Override
    protected void finalize() throws Throwable {
        super.finalize();

        for (Bitmap bitmap : shadowDrawableBitmap) {
            if (bitmap != null) {
                bitmap.recycle();
            }
        }
        Arrays.fill(shadowDrawableBitmap, null);
        Arrays.fill(shadowDrawable, null);
        Arrays.fill(currentShadowDrawableRadius, -1);
    }

    private static ByteBuffer getByteBuffer(int x1, int x2, int y1, int y2, int centralColorHint) {
        return NinePatchBuilder.createNinePatchChunk(x1, x2, y1, y2, 0, 0, 0, 0, centralColorHint);
    }

    public void drawCached(Canvas canvas, PathDrawParams patchDrawCacheParams, Paint paintToUse) {
        this.pathDrawCacheParams = patchDrawCacheParams;
        final MessageDrawable crossfade = crossfadeFromDrawable;
        if (crossfade != null) {
            crossfade.pathDrawCacheParams = patchDrawCacheParams;
        }
        try {
            draw(canvas, paintToUse);
        } finally {
            this.pathDrawCacheParams = null;
            if (crossfade != null) {
                crossfade.pathDrawCacheParams = null;
            }
        }
    }

    public void drawCached(Canvas canvas, PathDrawParams patchDrawCacheParams) {
        drawCached(canvas, patchDrawCacheParams, null);
    }

    @Override
    public void draw(Canvas canvas) {
        if (crossfadeFromDrawable != null) {
            crossfadeFromDrawable.draw(canvas);
            setAlpha((int) (255 * crossfadeProgress));
            draw(canvas, null);
            setAlpha(255);
        } else {
            draw(canvas, null);
        }
    }

    public void draw(Canvas canvas, Paint paintToUse) {
        if (!isOut && isCompact() && !renderingBackgroundCache) {
            return;
        }
        Rect bounds = getBounds();
        if (isM3eBubbleActive() && !renderingBackgroundCache) {
            if (bounds.isEmpty()) {
                return;
            }
            final boolean dark = isLocalDark();
            final Paint p = paintToUse == null ? paint : paintToUse;
            if (paintToUse == null) {
                if (gradientShader != null) {
                    gradientShader = null;
                    paint.setShader(null);
                }
                final int m3Color = resolveM3eBubbleColor(dark);
                currentColor = m3Color;
                paint.setColor(m3Color);
                paint.setAlpha(this.alpha);
            }
            final boolean uniform = populateM3eGeometry(bounds);
            if (m3eRect.width() <= 0f || m3eRect.height() <= 0f) {
                return;
            }
            if (uniform) {
                final float r = m3eRadii[0];
                canvas.drawRoundRect(m3eRect, r, r, p);
            } else {
                m3ePath.rewind();
                m3ePath.addRoundRect(m3eRect, m3eRadii, Path.Direction.CW);
                canvas.drawPath(m3ePath, p);
            }
            return;
        }
        boolean useGlass = LagramConfig.glassMessages && !renderingBackgroundCache;
        // The 40dp nine-patch seed compresses its fixed corners and outer padding
        // below this height. Short bubbles instead reuse their actual cached outline.
        boolean usePearl = !useGlass && !renderingBackgroundCache
                && overrideColor == null && paintToUse == null && gradientShader == null && !isCompact()
                && paint.getStyle() == Paint.Style.FILL && LagramConfig.isPearlV4DefaultStyle();
        if (!usePearl && !useGlass && bounds.height() >= dp(40) && paintToUse == null && paint.getStyle() == Paint.Style.FILL && gradientShader == null && overrideRoundRadius == 0 && overrideRounding <= 0) {
            Drawable background = getBackgroundDrawable();
            if (background != null) {
                background.setBounds(bounds);
                background.draw(canvas);
                return;
            }
        }

        Paint p = paintToUse == null ? paint : paintToUse;

        if (paintToUse == null && gradientShader != null) {
            matrix.reset();
            applyMatrixScale();
            matrix.postTranslate(0, -topY);
            gradientShader.setLocalMatrix(matrix);
        }

        Path path = obtainPath(pathDrawCacheParams);

        final Drawable overrideWp = wallpaperOverride;
        wallpaperOverride = null;
        if (usePearl) {
            if (pearlBubble == null) pearlBubble = new PearlBubble();
            pearlBubble.draw(canvas, path, p, PearlAmbient.resolve(resourcesProvider, isLocalDark()),
                    getColor(isOut ? Theme.key_chat_messageTextOut : Theme.key_chat_messageTextIn));
            return;
        }
        boolean ios27Drawn = false;
        if (useGlass && paintToUse == null && overrideColor == null
                && LagramConfig.glassMessagesStyle == LagramConfig.BUBBLE_GLASS_STYLE_IOS27_WALLPAPER) {
            Drawable wallpaper = overrideWp;
            if (wallpaper == null && resourcesProvider != null) {
                wallpaper = resourcesProvider.getWallpaperDrawable();
            }
            if (wallpaper == null) {
                wallpaper = Theme.getCachedWallpaperNonBlocking();
            }
            int bgW = currentBackgroundWidth > 0 ? currentBackgroundWidth : AndroidUtilities.displaySize.x;
            int bgH = currentBackgroundHeight > 0 ? currentBackgroundHeight : AndroidUtilities.displaySize.y;
            if (wallpaper != null && bgW > 0 && bgH > 0) {
                if (wallpaperBlurPaint == null) {
                    wallpaperBlurPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                }
                boolean useDarkFrosted = isIos27DarkFrosted();
                float tintBase = Math.max(20, Math.min(100, LagramConfig.glassMessagesAlpha)) / 100f;
                int tintColor;
                float tintFraction;
                if (useDarkFrosted) {
                    tintColor = isOut ? 0xFF1C2836 : 0xFF12161C;
                    tintFraction = isOut
                            ? Math.min(0.80f, tintBase * 0.85f + 0.08f)
                            : Math.min(0.84f, tintBase * 0.92f + 0.12f);
                } else {
                    tintColor = 0xFFFFFFFF;
                    tintFraction = isOut
                            ? Math.max(0.18f, Math.min(0.76f, tintBase * 0.72f))
                            : Math.max(0.24f, Math.min(0.84f, tintBase * 0.88f));
                }
                if (LagramWallpaperBubbleBlur.prepareTintedPaint(
                        wallpaperBlurPaint, wallpaperBlurMatrix, wallpaper, bgW, bgH, rawTopY,
                        this.alpha, tintColor, tintFraction, isOut)) {
                    canvas.drawPath(path, wallpaperBlurPaint);
                    ios27Drawn = true;
                }
            }
        }

        if (!ios27Drawn) {
            int savedPaintAlpha = p.getAlpha();
            if (useGlass && paintToUse == null) {
                // Note: when gradientShader != null, paint.setColor(0xffffffff) resets paint alpha to 255,
                // so we multiply this.alpha (the drawable alpha) by glassMessagesAlpha%
                int baseAlpha = gradientShader != null ? this.alpha : savedPaintAlpha;
                int glassAlpha = Math.round(baseAlpha * (Math.max(20, Math.min(100, LagramConfig.glassMessagesAlpha)) / 100f));
                p.setAlpha(glassAlpha);
            }
            canvas.drawPath(path, p);
            if (useGlass && paintToUse == null) {
                p.setAlpha(savedPaintAlpha);
            }
        }
        if (useGlass && paintToUse == null) {
            drawLiquidGlassOverlay(canvas, path, bounds);
        }
        if ((gradientShader != null || ios27Drawn) && isSelected && paintToUse == null) {
            int color = getColor(Theme.key_chat_outBubbleGradientSelectedOverlay);
            selectedPaint.setColor(ColorUtils.setAlphaComponent(color, (int) (Color.alpha(color) * alpha / 255f)));
            canvas.drawPath(path, selectedPaint);
        }
    }

    private boolean isIos27DarkFrosted() {
        int msgTextColor = getColor(isOut ? Theme.key_chat_messageTextOut : Theme.key_chat_messageTextIn);
        if (!hasCachedIos27TextContrast || lastIos27TextColor != msgTextColor) {
            lastIos27TextColor = msgTextColor;
            // Light/white text requires a dark frosted veil; dark text gets the luminous iOS 27 white frosted veil.
            lastIos27DarkFrosted = !LagramGlassContrastPolicy.isDarkSurface(msgTextColor);
            hasCachedIos27TextContrast = true;
        }
        return lastIos27DarkFrosted;
    }

    private void drawLiquidGlassOverlay(Canvas canvas, Path bubblePath, Rect bounds) {
        final int width = bounds.width();
        final int height = bounds.height();
        if (width <= 0 || height <= 0) {
            return;
        }
        final int glassStyle = LagramConfig.glassMessagesStyle;
        final boolean isDark;
        if (glassStyle == LagramConfig.BUBBLE_GLASS_STYLE_IOS27_WALLPAPER) {
            isDark = isIos27DarkFrosted();
        } else if (currentColor != 0) {
            if (!hasCachedDarkSurface || lastDarkSurfaceColor != currentColor) {
                lastDarkSurfaceColor = currentColor;
                lastDarkSurfaceResult = LagramGlassContrastPolicy.isDarkSurface(currentColor);
                hasCachedDarkSurface = true;
            }
            isDark = lastDarkSurfaceResult;
        } else {
            isDark = Theme.isCurrentThemeDark();
        }
        if (glassSheenPaint == null) {
            glassSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            glassSheenPaint.setStyle(Paint.Style.FILL);
        }
        if (glassBorderPaint == null) {
            glassBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            glassBorderPaint.setStyle(Paint.Style.STROKE);
            // Clip the outer half, retaining a 1.25dp visible rim entirely inside the bubble.
            glassBorderPaint.setStrokeWidth(AndroidUtilities.dpf2(2.5f));
        }
        if (!glassShadersReady || isDark != lastGlassDark || glassStyle != lastGlassStyle) {
            lastGlassDark = isDark;
            lastGlassStyle = glassStyle;
            glassShadersReady = true;

            if (glassStyle == LagramConfig.BUBBLE_GLASS_STYLE_HALO_TOP) {
                // Halo Superior: 0.70dp visible top-arc hairline (1.40dp stroke clipped in half)
                // fading cleanly to 0% at mid-height + ultra-subtle 5% top sheen.
                glassBorderPaint.setStrokeWidth(AndroidUtilities.dpf2(1.40f));

                int sheenTopColor = isDark ? 0x0DFFFFFF : 0x18FFFFFF;
                int sheenMidColor = isDark ? 0x03FFFFFF : 0x06FFFFFF;
                glassSheenShader = new LinearGradient(
                        0f, 0f, 0f, 1f,
                        new int[]{sheenTopColor, sheenMidColor, 0x00FFFFFF},
                        new float[]{0f, 0.40f, 1f},
                        Shader.TileMode.CLAMP
                );
                glassSheenPaint.setShader(glassSheenShader);

                int haloTop = isDark ? 0x4DFFFFFF : 0x70FFFFFF;
                int haloMid = isDark ? 0x12FFFFFF : 0x1EFFFFFF;
                glassBorderShader = new LinearGradient(
                        0f, 0f, 0f, 1f,
                        new int[]{haloTop, haloMid, 0x00FFFFFF},
                        new float[]{0f, 0.24f, 0.48f},
                        Shader.TileMode.CLAMP
                );
                glassBorderPaint.setShader(glassBorderShader);
            } else if (glassStyle == LagramConfig.BUBBLE_GLASS_STYLE_IOS27_WALLPAPER) {
                // iOS 27 Frosted: crisp 1.0dp visible specular inner rim (2.0dp stroke clipped in half)
                // with soft top-lit frosted sheen.
                glassBorderPaint.setStrokeWidth(AndroidUtilities.dpf2(2.0f));

                int sheenTopColor = isDark ? 0x24FFFFFF : 0x57FFFFFF;
                int sheenMidColor = isDark ? 0x08FFFFFF : 0x16FFFFFF;
                glassSheenShader = new LinearGradient(
                        0f, 0f, 0f, 1f,
                        new int[]{sheenTopColor, sheenMidColor, 0x00FFFFFF},
                        new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP
                );
                glassSheenPaint.setShader(glassSheenShader);

                int borderTop = isDark ? 0x5EFFFFFF : 0xB8FFFFFF;
                int borderMid = isDark ? 0x1EFFFFFF : 0x45FFFFFF;
                int borderBottom = isDark ? 0x14FFFFFF : 0x33FFFFFF;
                glassBorderShader = new LinearGradient(
                        0f, 0f, 0.35f, 1f,
                        new int[]{borderTop, borderMid, borderBottom},
                        new float[]{0f, 0.42f, 1f},
                        Shader.TileMode.CLAMP
                );
                glassBorderPaint.setShader(glassBorderShader);
            } else {
                glassBorderPaint.setStrokeWidth(AndroidUtilities.dpf2(2.5f));

                int sheenTopColor = isDark ? 0x2AFFFFFF : 0x48FFFFFF;
                int sheenMidColor = isDark ? 0x08FFFFFF : 0x12FFFFFF;
                glassSheenShader = new LinearGradient(
                        0f, 0f, 0f, 1f,
                        new int[]{sheenTopColor, sheenMidColor, 0x00FFFFFF},
                        new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP
                );
                glassSheenPaint.setShader(glassSheenShader);

                int borderTopLeft = isDark ? 0x7AFFFFFF : 0xAAFFFFFF;
                int borderBottomRight = isDark ? 0x22FFFFFF : 0x38FFFFFF;
                glassBorderShader = new LinearGradient(
                        0f, 0f, 1f, 1f,
                        new int[]{borderTopLeft, borderBottomRight}, null, Shader.TileMode.CLAMP
                );
                glassBorderPaint.setShader(glassBorderShader);
            }
        }
        glassMatrix.setScale(width, height);
        glassMatrix.postTranslate(bounds.left, bounds.top);
        glassSheenShader.setLocalMatrix(glassMatrix);

        int alphaScale = Math.round(alpha);
        glassSheenPaint.setAlpha(alphaScale);
        canvas.drawPath(bubblePath, glassSheenPaint);
        if (LagramConfig.glassMessagesBorder) {
            glassBorderShader.setLocalMatrix(glassMatrix);
            glassBorderPaint.setAlpha(alphaScale);
            LagramBubbleGeometry.drawInnerStroke(canvas, bubblePath, glassBorderPaint);
        }
    }

    public Path makePath() {
        return makePath(pathDrawCacheParams);
    }

    public Path makePath(PathDrawParams pathDrawCacheParams) {
        return obtainPath(pathDrawCacheParams);
    }

    private Path obtainPath(PathDrawParams cache) {
        Rect bounds = getBounds();
        if (isM3eBubbleActive()) {
            final Path result = cache == null ? path : cache.path;
            populateM3eGeometry(bounds);
            result.rewind();
            if (m3eRect.width() > 0f && m3eRect.height() > 0f) {
                result.addRoundRect(m3eRect, m3eRadii, Path.Direction.CW);
            }
            return result;
        }
        int radius;
        int nearRadius;
        if (overrideRoundRadius != 0) {
            radius = nearRadius = overrideRoundRadius;
        } else if (overrideRounding > 0) {
            int half = Math.min(bounds.width(), bounds.height()) / 2;
            radius = AndroidUtilities.lerp(getEffectiveBubbleRadiusPx(), half, overrideRounding);
            nearRadius = AndroidUtilities.lerp(dp(IOS_MERGED_RADIUS_DP), half, overrideRounding);
        } else if (currentType == TYPE_PREVIEW) {
            radius = nearRadius = dp(6);
        } else {
            radius = getEffectiveBubbleRadiusPx();
            nearRadius = dp(IOS_MERGED_RADIUS_DP);
        }
        final float density = geometryDensity();
        final boolean tailsVisible = currentType != TYPE_MEDIA && LagramConfig.showBubbleTails;
        final Path result = cache == null ? path : cache.path;
        boolean changed;
        if (cache != null) {
            changed = cache.invalidatePath(bounds, true, true, radius, nearRadius,
                    currentType, isOut, isTopNear, isBottomNear, botButtonsBottom);
            changed |= Float.compare(cache.lastDensity, density) != 0 || cache.lastTailsVisible != tailsVisible;
        } else {
            changed = lastDirectPathLeft != bounds.left || lastDirectPathTop != bounds.top
                    || lastDirectPathRight != bounds.right || lastDirectPathBottom != bounds.bottom
                    || lastDirectPathRad != radius || lastDirectPathNearRad != nearRadius
                    || lastDirectPathTopNear != isTopNear || lastDirectPathBottomNear != isBottomNear
                    || lastDirectPathButtonsBottom != botButtonsBottom
                    || Float.compare(lastDirectPathDensity, density) != 0 || lastDirectTailsVisible != tailsVisible;
        }
        if (changed || forceInvalidatePath) {
            final int padding = dp(2);
            // Joined cells may overlap their drawable bounds by 1dp on each side.
            // Insets of 2dp keep a visible gap even at that shared edge.
            final float topInset = org.telegram.messenger.LagramBubbleMetrics.verticalDrawInsetPx(density);
            final float bottomInset = topInset;
            bubbleGeometry.build(result, bounds.left + padding, bounds.top + topInset,
                    bounds.right - padding, bounds.bottom - bottomInset,
                    radius, nearRadius, density, isOut, isTopNear, isBottomNear,
                    currentType != TYPE_MEDIA, botButtonsBottom, tailsVisible);
            forceInvalidatePath = false;
            if (cache != null) {
                cache.lastDensity = density;
                cache.lastTailsVisible = tailsVisible;
            } else {
                lastDirectPathLeft = bounds.left;
                lastDirectPathTop = bounds.top;
                lastDirectPathRight = bounds.right;
                lastDirectPathBottom = bounds.bottom;
                lastDirectPathRad = radius;
                lastDirectPathNearRad = nearRadius;
                lastDirectPathTopNear = isTopNear;
                lastDirectPathBottomNear = isBottomNear;
                lastDirectPathButtonsBottom = botButtonsBottom;
                lastDirectPathDensity = density;
                lastDirectTailsVisible = tailsVisible;
            }
        }
        return result;
    }

    private float geometryDensity() {
        // Theme preview assets use a fixed 3x canvas, independently of device density.
        return currentType == TYPE_PREVIEW ? 3f : AndroidUtilities.density;
    }

    private void checkBitmapCacheDensity() {
        float density = geometryDensity();
        boolean tailsVisible = currentType != TYPE_MEDIA && LagramConfig.showBubbleTails;
        if (Float.compare(bitmapCacheDensity, density) != 0 || bitmapTailsVisible != tailsVisible) {
            bitmapCacheDensity = density;
            bitmapTailsVisible = tailsVisible;
            for (int[] radii : currentBackgroundDrawableRadius) {
                Arrays.fill(radii, -1);
            }
            Arrays.fill(currentShadowDrawableRadius, -1);
        }
    }

    public void setDrawFullBubble(boolean drawFullBuble) {
        this.drawFullBubble = drawFullBuble;
    }

    @Override
    public void setAlpha(int alpha) {
        if (this.alpha != alpha || this.paint.getAlpha() != alpha) {
            this.alpha = alpha;
            paint.setAlpha(alpha);
            if (isOut) {
                selectedPaint.setAlpha((int) (Color.alpha(getColor(Theme.key_chat_outBubbleGradientSelectedOverlay)) * (alpha / 255.0f)));
            }
        }
        // Cached textures acquire this alpha when actually requested. Glass and
        // short vector bubbles must not allocate an unused bitmap during fades.
    }

    @Override
    public void setColorFilter(int color, PorterDuff.Mode mode) {

    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {

    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSPARENT;
    }

    @Override
    public void setBounds(int left, int top, int right, int bottom) {
        super.setBounds(left, top, right, bottom);
        if (crossfadeFromDrawable != null) {
            crossfadeFromDrawable.setBounds(left, top, right, bottom);
        }
    }

    public void setRoundRadius(int radius) {
        this.overrideRoundRadius = radius;
    }

    public void setRoundingRadius(float rounding) {
        this.overrideRounding = rounding;
    }

    public void setResourceProvider(Theme.ResourcesProvider resourcesProvider) {
        this.resourcesProvider = resourcesProvider;
    }

    public static class PathDrawParams {
        Path path = new Path();
        Rect lastRect = new Rect();
        boolean lastDrawFullTop;
        boolean lastDrawFullBottom;
        int lastRadius = -1, lastNearRadius = -1, lastType = -1;
        float lastDensity = Float.NaN;
        boolean lastTailsVisible;
        boolean lastOut, lastTopNear, lastBottomNear, lastButtonsBottom;

        boolean invalidatePath(Rect bounds, boolean bottom, boolean top, int radius, int nearRadius,
                               int type, boolean out, boolean topNear, boolean bottomNear, boolean buttonsBottom) {
            boolean changed = invalidatePath(bounds, bottom, top)
                    || lastRadius != radius || lastNearRadius != nearRadius || lastType != type
                    || lastOut != out || lastTopNear != topNear || lastBottomNear != bottomNear
                    || lastButtonsBottom != buttonsBottom;
            lastRadius = radius;
            lastNearRadius = nearRadius;
            lastType = type;
            lastOut = out;
            lastTopNear = topNear;
            lastBottomNear = bottomNear;
            lastButtonsBottom = buttonsBottom;
            return changed;
        }

        public boolean invalidatePath(Rect bounds, boolean drawFullBottom, boolean drawFullTop) {
            boolean invalidate = lastRect.isEmpty() || lastRect.top != bounds.top || lastRect.bottom != bounds.bottom || lastRect.right != bounds.right || lastRect.left != bounds.left || lastDrawFullTop != drawFullTop || lastDrawFullBottom != drawFullBottom || !drawFullTop || !drawFullBottom;
            lastDrawFullTop = drawFullTop;
            lastDrawFullBottom = drawFullBottom;
            lastRect.set(bounds);
            return invalidate;
        }

        public Path getPath() {
            return path;
        }
    }
}
