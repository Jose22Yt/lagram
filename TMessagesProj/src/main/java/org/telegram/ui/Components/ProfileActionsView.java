package org.telegram.ui.Components;

import org.telegram.ui.lagram.LagramGraphite;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.LocaleController.getString;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Layout;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RawRes;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;
import androidx.core.math.MathUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@SuppressLint("ViewConstructor")
public class ProfileActionsView extends View {

    private final List<Action> actions = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint m3ConnectedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path m3ConnectedPath = new android.graphics.Path();
    private final float[] m3ConnectedRadii = new float[8];
    private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glassRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LinearGradient glassRimShader = new LinearGradient(
            0f, 0f, 0f, 1f,
            new int[]{0x7AFFFFFF, 0x16FFFFFF, 0x38FFFFFF},
            new float[]{0f, 0.55f, 1f},
            Shader.TileMode.CLAMP
    );
    private final LinearGradient glassRimBrightShader = new LinearGradient(
            0f, 0f, 0f, 1f,
            new int[]{0xCCFFFFFF, 0x36FFFFFF, 0x72FFFFFF},
            new float[]{0f, 0.50f, 1f},
            Shader.TileMode.CLAMP
    );
    private final Matrix glassRimMatrix = new Matrix();
    private final RectF circleRectTmp = new RectF();
    private final org.telegram.ui.lagram.LagramProfileLayout.RowMetrics rowMetrics = new org.telegram.ui.lagram.LagramProfileLayout.RowMetrics();
    private float parentExpanded;

    public boolean isAnimatingCallAction = false;
    public boolean isOpeningLayout = true;
    public float clipHeight = -1;

    /** The buttons' glass, one drawable per drawn button in order; without it they are filled with their color. */
    @Nullable
    private BlurredBackgroundDrawableViewFactory glassFactory;
    private final ArrayList<BlurredBackgroundDrawable> glass = new ArrayList<>();
    private final ArrayList<Float> glassRadii = new ArrayList<>();
    private int glassUsed;

    private int activeCount = 0;
    private final int targetHeight;
    private float currentHeight = 0;

    private OnActionClickListener onActionClickListener = null;

    private final Set<Integer> allAvailableActions = new HashSet<>();

    public int mode = MODE_MY_PROFILE;
    public static final int MODE_USER = 0;
    public static final int MODE_CHANNEL = 1;
    public static final int MODE_BOT = 2;
    public static final int MODE_GROUP = 3;
    public static final int MODE_FORUM = 4;
    public static final int MODE_TOPIC = 5;
    public static final int MODE_MY_PROFILE = 6;

    public static final int KEY_MESSAGE = 0;
    public static final int KEY_NOTIFICATION = 1;
    public static final int KEY_DISCUSS = 2;
    public static final int KEY_GIFT = 3;
    public static final int KEY_SHARE = 4;
    public static final int KEY_CALL = 5;
    public static final int KEY_VIDEO = 6;
    public static final int KEY_JOIN = 7;
    public static final int KEY_REPORT = 8;
    public static final int KEY_LEAVE = 9;
    public static final int KEY_VOICE_CHAT = 10;
    public static final int KEY_STREAM = 11;
    public static final int KEY_STORY = 12;
    public static final int KEY_STOP = 13;
    public static final int KEY_SET_PHOTO = 14;
    public static final int KEY_EDIT_USERNAME = 15;
    public static final int KEY_EDIT_INFO = 16;
    public static final int KEY_SETTINGS = 17;
    public static final int KEY_MORE = 18;

    private boolean isApplying;
    private boolean isNotificationsEnabled;

    private Action callAction = null;
    private Action firstAction, lastAction;
    final float xpadding;
    final float ypadding;
    final float top;
    final float textPadding;

    private int color = 0;
    private boolean hasColorById;
    private RadialGradient radialGradient;
    private final Matrix matrix = new Matrix();

    public boolean myProfile;

    public ProfileActionsView(Context context, int targetHeight) {
        super(context);

        paint.setColor(Color.BLACK);
        paint.setAlpha(40);
        glassRimPaint.setStyle(Paint.Style.STROKE);
        glassRimPaint.setStrokeWidth(dpf2(1.1f));
        glassRimPaint.setShader(glassRimShader);

        xpadding = dpf2(14);
        ypadding = dpf2(10);
        top = dpf2(6);
        textPadding = dpf2(4);

        this.targetHeight = (int) (targetHeight - ypadding - top);

        setBackgroundColor(0);

        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    /** The buttons on glass, see {@link ProfileButtonsGlass#actionsFactory}. */
    public void setGlassFactory(@Nullable BlurredBackgroundDrawableViewFactory factory) {
        glassFactory = factory;
        glass.clear();
        glassRadii.clear();
        glassUsed = 0;
        invalidate();
    }

    private void drawGlass(Canvas canvas, RectF rect, float radius, float alpha) {
        final int idx = glassUsed++;
        if (idx == glass.size()) {
            BlurredBackgroundDrawable bg = glassFactory.create(this, ProfileButtonsGlass.NO_COLORS).setRadius(radius);
            bg.setGlassLabRole(org.telegram.ui.Components.blur3.drawable.PearlV4.CONTROL, null);
            glass.add(bg);
            glassRadii.add(radius);
        }
        final BlurredBackgroundDrawable drawable = glass.get(idx);
        if (Math.abs(glassRadii.get(idx) - radius) > 0.25f) {
            drawable.setRadius(radius);
            glassRadii.set(idx, radius);
        }
        final int l = (int) rect.left;
        final int t = (int) rect.top;
        final int r = (int) Math.ceil(rect.right);
        final int b = (int) Math.ceil(rect.bottom);
        final Rect curBounds = drawable.getBounds();
        if (curBounds.left != l || curBounds.top != t || curBounds.right != r || curBounds.bottom != b) {
            drawable.setBounds(l, t, r, b);
        }
        drawable.setAlpha((int) (0xFF * alpha));
        drawable.draw(canvas);
    }

    private boolean isCircularButtonsMode() {
        LagramConfig.ensureLoaded();
        return LagramConfig.profileV2Enabled && LagramConfig.profileCircularButtons;
    }

    private void computeActionShape(Action action, RectF out) {
        if (action == null || action.rect.isEmpty()) {
            out.setEmpty();
            return;
        }
        final float pillH = Math.min(action.rect.height(), dpf2(48f));
        final float cy = action.rect.centerY();
        out.set(action.rect.left, cy - pillH * 0.5f, action.rect.right, cy + pillH * 0.5f);
    }

    private void drawGlassRim(Canvas canvas, RectF circleRect, float radius, float alpha) {
        if (circleRect.width() <= 0f || circleRect.height() <= 0f || alpha <= 0.01f) {
            return;
        }
        final int rimStyle = LagramConfig.profileV2Enabled ? LagramConfig.profileRimStyle : LagramConfig.PROFILE_RIM_NORMAL;
        if (rimStyle == LagramConfig.PROFILE_RIM_OFF) {
            return;
        }
        final boolean bright = rimStyle == LagramConfig.PROFILE_RIM_BRIGHT;
        final LinearGradient activeShader = bright ? glassRimBrightShader : glassRimShader;
        glassRimMatrix.setScale(circleRect.width(), circleRect.height());
        glassRimMatrix.postTranslate(circleRect.left, circleRect.top);
        activeShader.setLocalMatrix(glassRimMatrix);
        glassRimPaint.setShader(activeShader);
        glassRimPaint.setStrokeWidth(dpf2(bright ? 1.35f : 1.1f));
        glassRimPaint.setAlpha(Math.round(255f * alpha));
        canvas.drawRoundRect(circleRect, radius, radius, glassRimPaint);
    }

    /** The glass of the buttons that are not drawn any more is out of the capture. */
    private void hideUnusedGlass() {
        for (int i = glassUsed; i < glass.size(); i++) {
            final BlurredBackgroundDrawable drawable = glass.get(i);
            if (!drawable.getBounds().isEmpty()) {
                drawable.setBounds(0, 0, 0, 0);
            }
        }
    }

    public void setOnActionClickListener(OnActionClickListener onActionClickListener) {
        this.onActionClickListener = onActionClickListener;
    }

    public void setParentExpanded(float expanded) {
        if (parentExpanded != expanded) {
            parentExpanded = expanded;
            checkPaints();
            invalidate();
        }
    }

    public void setActionsColor(int color, boolean hasColorById) {
        if (this.color != color || this.hasColorById != hasColorById || (hasColorById && radialGradient == null)) {
            this.color = color;
            this.hasColorById = hasColorById;
            createColorShader();
            checkPaints();
        }
    }

    private boolean isButtonColorLight() {
        if (glassFactory != null && !Theme.isCurrentThemeDark()) {
            return true;
        }
        return AndroidUtilities.computePerceivedBrightness(color) > 0.72f;
    }

    private void checkPaints() {

    }

    private void createColorShader() {
        if (!hasColorById || color == 0) {
            radialGradient = null;
            shaderPaint.setShader(null);
            paint.setColor(color);
//            paint.setAlpha(40);
            return;
        }
        int w = getMeasuredWidth();
        if (w <= 0) return;

        float betweenPadding = xpadding / 2f;
        float width = (w - betweenPadding * Math.max(0, activeCount - 1) - xpadding * 2f) / Math.max(1, activeCount);

        this.radialGradient = new RadialGradient(
                width / 2f,
                targetHeight / 2f,
                hasColorById ? width * 0.65f : 1f,
                Theme.multAlpha(color, 0.8f),
                color,
                Shader.TileMode.CLAMP
        );
        shaderPaint.setShader(radialGradient);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(
                MeasureSpec.getSize(widthMeasureSpec),
                (int) (targetHeight + top + ypadding)
        );
    }

    public void updatePosition(float y, float newHeight) {
        currentHeight = newHeight;
        setTranslationY(y);
        invalidate();
    }

    private float getItemWidth() {
        int w = getMeasuredWidth();
        float betweenPadding = xpadding / 2f;
        return (w - betweenPadding * (activeCount - 1) - xpadding * 2f) / Math.max(1, activeCount);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        glassUsed = 0;
        if (clipHeight >= 0f) {
            final float bottom = clipHeight - getY();
            if (bottom <= 0) {
                hideUnusedGlass();
                return;
            }
            canvas.clipRect(0f, 0f, getMeasuredWidth(), bottom);
        }

        float height = Math.max(0f, currentHeight - ypadding - top);

        if (height <= 0f) {
            hideUnusedGlass();
            return;
        }

        final float availWidth = Math.max(0f, getMeasuredWidth() - xpadding * 2f);
        final boolean pearlCircular = LagramConfig.isPearlV4DefaultStyle() && isCircularButtonsMode();
        final float connectedGap = LagramConfig.isMaterialExpressiveEnabled()
                ? dpf2(3f)
                : (pearlCircular ? dpf2(14f) : dpf2(8f));
        final float maxSlotDp = pearlCircular ? 48f : 96f;
        final float maxRowW = Math.min(availWidth, dpf2(Math.max(1, activeCount) * maxSlotDp) + connectedGap * Math.max(0, activeCount - 1));
        final float connectedSlotW = Math.max(0f, (maxRowW - connectedGap * Math.max(0, activeCount - 1)) / Math.max(1, activeCount));
        final float totalW = connectedSlotW * activeCount + connectedGap * Math.max(0, activeCount - 1);
        float left = xpadding + Math.max(0f, (availWidth - totalW) * 0.5f);

        Action newFirstAction = null, newLastAction = null;
        int c = actions.size();
        int slotIndex = 0;
        for (int i = 0; i < c; i++) {
            Action action = actions.get(i);
            if (action.isDeleted) continue;

            if (!action.isDeleting) {
                action.isPrimaryPill = false;
                action.rect.set(left, top, left + connectedSlotW, top + height);
                left += connectedSlotW + connectedGap;
                slotIndex++;

                if (newFirstAction == null) {
                    newFirstAction = action;
                }
                newLastAction = action;
            }

            action.updatePosition();
        }
        firstAction = newFirstAction;
        lastAction = newLastAction;

        float fraction = Utilities.clamp01(height / targetHeight);
        float alphaFraction1 = Utilities.clamp01((fraction - 0.2f) / 0.8f);
        if (alphaFraction1 <= 0f) {
            hideUnusedGlass();
            return;
        }

        final boolean isDarkM3 = org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
        final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
        final float overPhoto = MathUtils.clamp((parentExpanded - 0.75f) / 0.25f, 0f, 1f);
        int pressedIndex = -1;
        float pressedMorphMax = 0f;
        for (int i = 0; i < c; i++) {
            Action aCheck = actions.get(i);
            if (!aCheck.isDeleted) {
                float pm = MathUtils.clamp((1f - aCheck.getScale()) / 0.08f, 0f, 1f);
                if (pm > pressedMorphMax) {
                    pressedMorphMax = pm;
                    pressedIndex = i;
                }
            }
        }
        for (int i = 0; i < c; i++) {
            Action action = actions.get(i);
            if (action.isDeleted) {
                continue;
            }
            computeActionShape(action, AndroidUtilities.rectTmp);
            final float scale = action.getScale();
            final float pressMorph = MathUtils.clamp((1f - scale) / 0.08f, 0f, 1f);
            final boolean isFirst = action == firstAction;
            final boolean isLast = action == lastAction;
            if (pressMorph > 0.001f) {
                final float expandX = dp(4.5f) * pressMorph;
                AndroidUtilities.rectTmp.left -= isFirst ? 0f : expandX;
                AndroidUtilities.rectTmp.right += isLast ? 0f : expandX;
                AndroidUtilities.rectTmp.inset(0f, dp(1.2f) * pressMorph);
            } else if (pressedIndex >= 0 && pressedMorphMax > 0.001f) {
                final float pushX = dp(3.5f) * pressedMorphMax;
                if (i == pressedIndex - 1) {
                    AndroidUtilities.rectTmp.right -= pushX;
                } else if (i == pressedIndex + 1) {
                    AndroidUtilities.rectTmp.left += pushX;
                }
            }
            if (AndroidUtilities.rectTmp.isEmpty()) {
                continue;
            }
            final float drawAlpha = action.getAlpha() * alphaFraction1;
            if (!org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled() && !org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) {
                final float r = getRoundRadius();
                final int prevColor = paint.getColor();
                final int prevAlpha = paint.getAlpha();
                if (hasColorById && this.color != 0) {
                    final int tonalBase = ColorUtils.blendARGB(
                            this.color | 0xFF000000,
                            isDarkM3 ? 0xFF0B101A : 0xFF141D2E,
                            isDarkM3 ? 0.44f : 0.34f
                    );
                    final int fillAlpha = Math.round((isDarkM3 ? 168 : 148) * drawAlpha);
                    paint.setColor(tonalBase);
                    paint.setAlpha(fillAlpha);
                    canvas.drawRoundRect(AndroidUtilities.rectTmp, r, r, paint);
                    final float strokeW = Math.max(1f, dpf2(1f));
                    m3ConnectedPaint.setStyle(Paint.Style.STROKE);
                    m3ConnectedPaint.setStrokeWidth(strokeW);
                    m3ConnectedPaint.setColor(Color.WHITE);
                    m3ConnectedPaint.setAlpha(Math.round(38 * drawAlpha));
                    AndroidUtilities.rectTmp.inset(strokeW * 0.5f, strokeW * 0.5f);
                    canvas.drawRoundRect(AndroidUtilities.rectTmp, r, r, m3ConnectedPaint);
                    m3ConnectedPaint.setStyle(Paint.Style.FILL);
                } else {
                    paint.setColor(LagramGraphite.surface(isDarkM3));
                    paint.setAlpha(Math.round(255 * drawAlpha));
                    canvas.drawRoundRect(AndroidUtilities.rectTmp, r, r, paint);
                }
                paint.setColor(prevColor);
                paint.setAlpha(prevAlpha);
            } else if (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) {
                if (glassFactory != null) {
                    final float r = Math.min(AndroidUtilities.rectTmp.width(), AndroidUtilities.rectTmp.height()) * 0.5f;
                    drawGlass(canvas, AndroidUtilities.rectTmp, r, drawAlpha);
                } else {
                    org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawChip(
                            canvas, AndroidUtilities.rectTmp, isDarkM3 || overPhoto > 0.35f, drawAlpha);
                }
            } else {
                org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.fillConnectedGroupRadii(
                        m3ConnectedRadii,
                        AndroidUtilities.rectTmp.height(),
                        isFirst,
                        isLast,
                        pressMorph,
                        dp(8)
                );
                final int baseFill = isFirst ? m3.m3Accent(isDarkM3) : m3.secondaryContainer(isDarkM3);
                final int photoFill = isFirst ? ColorUtils.setAlphaComponent(m3.m3Accent(true), 230) : 0x5A000000;
                final int fillColor = overPhoto > 0.01f ? ColorUtils.blendARGB(baseFill, photoFill, overPhoto) : baseFill;
                m3ConnectedPaint.setStyle(Paint.Style.FILL);
                m3ConnectedPaint.setColor(fillColor);
                m3ConnectedPaint.setAlpha(Math.round(Color.alpha(fillColor) * drawAlpha));
                m3ConnectedPath.rewind();
                m3ConnectedPath.addRoundRect(AndroidUtilities.rectTmp, m3ConnectedRadii, android.graphics.Path.Direction.CW);
                canvas.drawPath(m3ConnectedPath, m3ConnectedPaint);
                if (!isFirst && overPhoto < 0.85f) {
                    final float strokeW = Math.max(1f, dpf2(1f));
                    final int strokeColor = m3.outlineVariant(isDarkM3);
                    m3ConnectedPaint.setStyle(Paint.Style.STROKE);
                    m3ConnectedPaint.setStrokeWidth(strokeW);
                    m3ConnectedPaint.setColor(strokeColor);
                    m3ConnectedPaint.setAlpha(Math.round(Color.alpha(strokeColor) * drawAlpha * (1f - overPhoto)));
                    AndroidUtilities.rectTmp.inset(strokeW * 0.5f, strokeW * 0.5f);
                    m3ConnectedPath.rewind();
                    m3ConnectedPath.addRoundRect(AndroidUtilities.rectTmp, m3ConnectedRadii, android.graphics.Path.Direction.CW);
                    canvas.drawPath(m3ConnectedPath, m3ConnectedPaint);
                    m3ConnectedPaint.setStyle(Paint.Style.FILL);
                }
            }
        }
        hideUnusedGlass();

        float alphaFraction2 = Utilities.clamp01((fraction - 0.4f) / 0.6f);
        if (alphaFraction2 > 0f) {
            for (int i = 0; i < c; i++) {
                drawAction(canvas, actions.get(i), fraction, alphaFraction2);
            }
        }
    }

    public void stopLoading(int key) {
        stopLoading(find(key));
    }

    private void stopLoading(Action a) {
        if (a != null && a.isLoading) {
            a.isLoading = false;
            invalidate();
        }
    }

    private void updateBounds(Action action) {
        computeActionShape(action, circleRectTmp);
        if (circleRectTmp.isEmpty()) {
            return;
        }
        final float cx = circleRectTmp.centerX();
        final float cy = circleRectTmp.centerY();

        if (action.isPrimaryPill && action.pillText != null && circleRectTmp.width() >= dp(76)) {
            final int iconSize = dp(22);
            final float iconGap = dp(7);
            final float horizontalPad = dp(14);
            final float maxTextW = Math.max(dp(16), circleRectTmp.width() - horizontalPad * 2f - iconSize - iconGap);
            final float rawTextW = action.pillText.getCurrentWidth();
            final float textScale = rawTextW > maxTextW ? Math.max(0.82f, maxTextW / Math.max(1f, rawTextW)) : 1f;
            final float drawnTextW = Math.min(maxTextW, rawTextW * textScale);
            final float totalW = iconSize + iconGap + drawnTextW;
            final float startX = cx - totalW * 0.5f;

            action.pillTextScale = textScale;
            action.pillTextMaxWidth = maxTextW / textScale;
            action.pillHasInlineText = true;

            final float iconLeft;
            if (LocaleController.isRTL) {
                action.pillTextX = startX;
                iconLeft = startX + drawnTextW + iconGap;
            } else {
                iconLeft = startX;
                action.pillTextX = startX + iconSize + iconGap;
            }

            final float iconR = iconSize * 0.5f;
            action.setBounds(
                Math.round(iconLeft),
                Math.round(cy - iconR),
                Math.round(iconLeft + iconSize),
                Math.round(cy + iconR)
            );
        } else {
            action.pillHasInlineText = false;
            final int drawableSize;
            if (isCircularButtonsMode()) {
                final int maxIcon = dp(27);
                final int minIcon = dp(18);
                drawableSize = Math.max(minIcon, Math.min(maxIcon, Math.round(circleRectTmp.width() * 0.54f)));
            } else {
                drawableSize = action.isPrimaryPill ? dp(24) : dp(26);
            }
            final float drawableR = drawableSize * 0.5f;

            action.setBounds(
                (int) (cx - drawableR),
                (int) (cy - drawableR),
                (int) (cx + drawableR),
                (int) (cy + drawableR)
            );
        }
    }

    private int lastColorFilterColor;
    private ColorFilter lastColorFilter;

    private void drawAction(Canvas canvas, Action action, float fraction, float alpha) {
        if (action == null || action.isDeleted) {
            return;
        }

        final boolean isDarkM3 = org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
        final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
        final float overPhoto = MathUtils.clamp((parentExpanded - 0.75f) / 0.25f, 0f, 1f);
        final boolean isFirst = action == firstAction;
        final int baseIconColor = isFirst ? m3.onM3Accent(isDarkM3) : m3.onSecondaryContainer(isDarkM3);
        final int photoIconColor = isFirst ? m3.onM3Accent(true) : Color.WHITE;
        final int textColor;
        if (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) {
            textColor = overPhoto > 0.01f ? ColorUtils.blendARGB(baseIconColor, photoIconColor, overPhoto) : baseIconColor;
        } else if (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) {
            final boolean chipDark = isDarkM3 || overPhoto > 0.35f;
            textColor = chipDark ? Color.WHITE : 0xFF1E293B;
        } else {
            textColor = (hasColorById && this.color != 0) ? Color.WHITE : LagramGraphite.ink(isDarkM3);
        }
        final float useFilledWhiteIcon = 1f;
        if (lastColorFilter == null || lastColorFilterColor != textColor) {
            lastColorFilterColor = textColor;
            lastColorFilter = new PorterDuffColorFilter(textColor, PorterDuff.Mode.SRC_IN);
        }

        canvas.save();
        alpha *= action.getAlpha();
        final float cx = action.rect.centerX();
        final float cy = action.rect.centerY();
        fraction *= action.getScale();
        canvas.scale(fraction, fraction, cx, cy);
        canvas.clipRect(action.rect);

        action.ensureLabelCase();
        updateBounds(action);
        if (circleRectTmp.isEmpty()) {
            canvas.restore();
            return;
        }

        if (!isCircularButtonsMode() && action.isPrimaryPill && action.pillHasInlineText && action.pillText != null) {
            action.pillText.ellipsize(action.pillTextMaxWidth);
            final float textCy = circleRectTmp.centerY();
            canvas.save();
            canvas.scale(action.pillTextScale, action.pillTextScale, action.pillTextX, textCy);
            action.pillText.draw(canvas, action.pillTextX, textCy, textColor, alpha);
            canvas.restore();
        }

        if (action.iconTranslationY != 0) {
            canvas.translate(0, action.iconTranslationY);
        }

        if (action.iconScale != 1f) {
            canvas.scale(action.iconScale, action.iconScale, action.bounds.centerX(), action.bounds.centerY());
        }
        if (!isAnimatingCallAction || action.key != KEY_CALL) {
            final float outlineAlpha = (1f - useFilledWhiteIcon) * alpha;
            final float filledAlpha = useFilledWhiteIcon * alpha;
            if (action.drawableAnimated != null) {
                if (action.key == KEY_NOTIFICATION) {
                    drawActionDrawable(canvas, action.drawableOutline, outlineAlpha);
                    drawActionDrawable(canvas, action.drawableAnimated, filledAlpha);
                } else {
                    drawActionDrawable(canvas, action.drawableAnimated, alpha);
                }
            } else {
                drawActionDrawable(canvas, action.drawableOutline, outlineAlpha);
                drawActionDrawable(canvas, action.drawableFilled, filledAlpha);
            }
        }

        canvas.restore();
        drawLoading(canvas, action, alpha);
    }

    private void drawActionDrawable(Canvas canvas, Drawable drawable, float alpha) {
        if (drawable == null) {
            return;
        }

        final int a = (int) (alpha * 255);

        drawable.setColorFilter(lastColorFilter);
        drawable.setAlpha(a);
        drawable.draw(canvas);
    }

    private void drawLoading(Canvas canvas, Action action, float alpha) {
        if (action.stopDelay > 0 && System.currentTimeMillis() > action.stopDelay + action.startTime) {
            action.isLoading = false;
        }

        if (action.isLoading) {
            final boolean isDarkM3 = org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
            final float overPhoto = MathUtils.clamp((parentExpanded - 0.75f) / 0.25f, 0f, 1f);
            final int loadInk;
            if (org.telegram.messenger.LagramConfig.isMaterialExpressiveEnabled()) {
                final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                        org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;
                final boolean isFirst = action == firstAction;
                final int baseInk = isFirst ? m3.onM3Accent(isDarkM3) : m3.onSecondaryContainer(isDarkM3);
                final int photoInk = isFirst ? m3.onM3Accent(true) : Color.WHITE;
                loadInk = overPhoto > 0.01f ? ColorUtils.blendARGB(baseInk, photoInk, overPhoto) : baseInk;
            } else if (org.telegram.messenger.LagramConfig.isPearlV4DefaultStyle()) {
                loadInk = (isDarkM3 || overPhoto > 0.35f) ? Color.WHITE : 0xFF1E293B;
            } else {
                loadInk = LagramGraphite.ink(isDarkM3);
            }
            if (action.loadingDrawable == null) {
                action.loadingDrawable = new LoadingDrawable();
                action.loadingDrawable.setCallback(this);
                action.loadingDrawable.setAppearByGradient(true);
                action.loadingDrawable.strokePaint.setStrokeWidth(dpf2(1.25f));
            } else if (action.loadingDrawable.isDisappeared() || action.loadingDrawable.isDisappearing()) {
                action.loadingDrawable.reset();
                action.loadingDrawable.resetDisappear();
            }
            action.loadingDrawable.setColors(
                    Theme.multAlpha(loadInk, .12f),
                    Theme.multAlpha(loadInk, .32f),
                    Theme.multAlpha(loadInk, .38f),
                    Theme.multAlpha(loadInk, .82f)
            );
        } else if (action.loadingDrawable != null && !action.loadingDrawable.isDisappearing() && !action.loadingDrawable.isDisappeared()) {
            action.loadingDrawable.disappear();
        }

        if (action.loadingDrawable != null) {
            action.loadingDrawable.setBounds(circleRectTmp);
            action.loadingDrawable.setRadii(Math.min(circleRectTmp.width(), circleRectTmp.height()) * .5f);
            action.loadingDrawable.setAlpha((int) (0xFF * alpha));
            action.loadingDrawable.draw(canvas);
        }
    }

    public float getRoundRadius() {
        return dp(16);
    }

    private Action hit = null;
    private float downX, downY;
    private long downTime;

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (currentHeight < dp(8)) {
            return false;
        }

        float x = event.getX();
        float y = event.getY();
        int eventAction = event.getAction();

        if (eventAction == MotionEvent.ACTION_DOWN) {
            hit = null;
            int c = actions.size();
            for (int i = 0; i < c; i++) {
                Action a = actions.get(i);
                if (!a.isDeleted && !a.isDeleting && a.rect.contains(x, y)) {
                    hit = a;
                    downX = x;
                    downY = y;
                    downTime = System.currentTimeMillis();
                    hit.bounce.setPressed(true);
//                    try {
//                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
//                    } catch (Exception ignore) {}
                    break;
                }
            }
        } else if (eventAction == MotionEvent.ACTION_MOVE) {
            if (hit != null) {
                if (Math.abs(x - downX) > 20 || Math.abs(y - downY) > 20) {
                    hit.bounce.setPressed(false);
                    hit = null;
                }
            }
        } else if (eventAction == MotionEvent.ACTION_UP || eventAction == MotionEvent.ACTION_CANCEL) {
            if (hit != null) {
                hit.bounce.setPressed(false);
                if (eventAction == MotionEvent.ACTION_UP && hit.rect.contains(x, y)) {
                    if (System.currentTimeMillis() - downTime > 250) {
                        try {
                            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
                        } catch (Exception ignore) {
                        }
                    }
                    if (hit.supportsLoading && !hit.isLoading) {
                        hit.isLoading = true;
                        invalidate();
                    }
                    if (hit.supportsAnimate != 0) {
                        hit.updateDrawable(true, hit.supportsAnimate);
                    }
                    hit.startTime = System.currentTimeMillis();
                    final Action finalHit = hit;
                    if (onActionClickListener != null) {
                        if (finalHit.callDelay == 0) {
                            onActionClickListener.onClick(hit.key, hit.rect.left, hit.rect.top);
                        } else {
                            postDelayed(() -> {
                                onActionClickListener.onClick(finalHit.key, finalHit.rect.left, finalHit.rect.top);
                            }, finalHit.callDelay);
                        }
                    }
                }
                hit = null;
                return true;
            }
        }
        return hit != null;
    }

    @Override
    protected boolean verifyDrawable(@NonNull Drawable who) {
        return super.verifyDrawable(who) || who instanceof LoadingDrawable;
    }

    public void beginApplyingActions() {
        isApplying = true;
    }

    public void commitActions() {
        if (isApplying) {
            isApplying = false;
            applyVisibleActions();
        }
    }

    public void set(int key, boolean enabled) {
        boolean changed;
        if (enabled) {
            changed = allAvailableActions.add(key);
        } else {
            changed = allAvailableActions.remove(key);
        }
        if (changed) {
            applyVisibleActions();
        }
    }

    public void setNotifications(boolean enabled) {
        final boolean animated = isNotificationsEnabled != enabled;
        isNotificationsEnabled = enabled;
        Action notificationAction = find(KEY_NOTIFICATION);
        if (notificationAction != null) {
            updateNotification(notificationAction, animated);
            invalidate();
        } else {
            allAvailableActions.add(KEY_NOTIFICATION);
            applyVisibleActions();
        }
    }

    public void addCameraAction() {
        Action action = new Action(ActionButton.SET_PHOTO);
        action.key = KEY_SET_PHOTO;
        actions.add(action);
    }

    public void addEditInfo() {
        final Action action = new Action(ActionButton.EDIT_INFO);
        action.key = KEY_EDIT_INFO;
        actions.add(action);
    }

    public void addSettings() {
        final Action action = new Action(ActionButton.SETTINGS);
        action.key = KEY_SETTINGS;
        actions.add(action);
    }

    public void startAnimatedActions() {
        if (mode == MODE_MY_PROFILE) {
            int c = actions.size();
            for (int i = 0; i < c; i++) {
                Action a = actions.get(i);
                if (a.drawableAnimated != null) {
                    if (a.key == KEY_EDIT_USERNAME) {
                        a.drawableAnimated.setCurrentFrame(14);
                    } else {
                        a.drawableAnimated.setCurrentFrame(0);
                    }
                    a.drawableAnimated.start();
                }
            }
        }
    }

    public boolean supportsEditInfo() {
        return mode == MODE_MY_PROFILE;
    }

    public void startCameraAnimation() {
        Action camera = find(KEY_SET_PHOTO);
        if (camera != null && camera.drawableAnimated != null) {
            camera.drawableAnimated.start();
        }
    }

    public boolean canHaveJoinAction() {
        return mode == MODE_CHANNEL || mode == MODE_GROUP;
    }

    private void updateNotification(Action notificationAction, boolean animated) {
        if (animated) {
            if (isNotificationsEnabled) {
                notificationAction.setText(getString(ActionButton.NOTIFICATION_MUTE.title));
                notificationAction.updateDrawable(
                    R.raw.profile_unmuting,
                    ActionButton.NOTIFICATION_MUTE.filledIcon,
                    ActionButton.NOTIFICATION_MUTE.outlineIcon
                );
            } else {
                notificationAction.setText(getString(ActionButton.NOTIFICATION_UNMUTE.title));
                notificationAction.updateDrawable(
                    R.raw.profile_muting,
                    ActionButton.NOTIFICATION_UNMUTE.filledIcon,
                    ActionButton.NOTIFICATION_UNMUTE.outlineIcon
                );
            }
        } else {
            notificationAction.update(isNotificationsEnabled ? ActionButton.NOTIFICATION_MUTE : ActionButton.NOTIFICATION_UNMUTE);
        }
    }

    private void applyVisibleActions() {
        if (isApplying) return;
        if (mode == MODE_MY_PROFILE) {
            activeCount = actions.size();
            invalidate();
            return;
        }

        List<Action> out = new ArrayList<>();
        boolean join = hasJoin();

        switch (mode) {
            case MODE_USER:
                insertIfAvailable(out, KEY_MESSAGE);
                insertIfAvailable(out, KEY_NOTIFICATION);
                insertIfAvailable(out, KEY_CALL);
                insertIfAvailable(out, KEY_VIDEO);
                insertIfNotAvailable(out, KEY_GIFT, KEY_VIDEO);
                break;
            case MODE_TOPIC:
                insertIfAvailable(out, KEY_MESSAGE);
                insertIfAvailable(out, KEY_NOTIFICATION);
                break;
            case MODE_CHANNEL:
                if (join) {
                    insertIfAvailable(out, KEY_JOIN);
                } else {
                    insertIfAvailable(out, KEY_VOICE_CHAT);
                    insertIfNotAvailable(out, KEY_STREAM, KEY_VOICE_CHAT);
                }
                insertIfAvailable(out, KEY_NOTIFICATION);
                if (!join) {
                    insertIfAvailable(out, KEY_DISCUSS);
                    insertIfNotAvailable2(out, KEY_GIFT, KEY_DISCUSS, KEY_STORY);
                }
                insertIfNotAvailable(out, KEY_SHARE, KEY_STORY);
                if (join) {
                    out.add(getOrCreate(KEY_REPORT));
                } else {
                    insertIfAvailable(out, KEY_STORY);
                    insertIfNotAvailable(out, KEY_LEAVE, KEY_STORY);
                }
                break;
            case MODE_GROUP:
            case MODE_FORUM:
                if (join) {
                    insertIfAvailable(out, KEY_JOIN);
                } else {
                    insertIfAvailable(out, KEY_MESSAGE);
                }
                insertIfAvailable(out, KEY_NOTIFICATION);
                if (join) {
                    out.add(getOrCreate(KEY_REPORT));
                } else {
                    insertIfAvailable(out, KEY_VOICE_CHAT);
                    insertIfNotAvailable(out, KEY_STREAM, KEY_VOICE_CHAT);
                    insertIfAvailable(out, KEY_STORY);
                    insertIfAvailable(out, KEY_LEAVE);
                }
                break;
            case MODE_BOT:
                insertIfAvailable(out, KEY_MESSAGE);
                insertIfAvailable(out, KEY_NOTIFICATION);
                insertIfAvailable(out, KEY_SHARE);
                out.add(getOrCreate(KEY_STOP));
                break;
        }

        // Keep all real profile actions intact; top-right overflow menu remains anchored in the action bar

        AndroidUtilities.runOnUIThread(() -> {
            int oldCount = activeCount;
            activeCount = out.size();

            if (oldCount != activeCount && radialGradient != null) {
                createColorShader();
            }

            int c = actions.size();
            for (int i = 0; i < c; i++) {
                Action a = actions.get(i);
                if (a.isDeleting && !a.isDeleted) {
                    out.add(a);
                } else if (find(out, a.key) == null) {
                    a.delete();
                    out.add(a);
                }
            }

            actions.clear();
            actions.addAll(out);
            invalidate();
        });
    }

    private void insertIfAvailable(List<Action> list, int key) {
        if (allAvailableActions.contains(key)) {
            list.add(getOrCreate(key));
        }
    }

    private void insertIfNotAvailable(List<Action> list, int key, int notAvailable) {
        if (allAvailableActions.contains(key) &&
                !allAvailableActions.contains(notAvailable)) {
            list.add(getOrCreate(key));
        }
    }

    private void insertIfNotAvailable2(List<Action> list, int key, int notAvailable1, int notAvailable2) {
        if (allAvailableActions.contains(key) &&
                !allAvailableActions.contains(notAvailable1) &&
                !allAvailableActions.contains(notAvailable2)) {
            list.add(getOrCreate(key));
        }
    }

    private boolean hasJoin() {
        return allAvailableActions.contains(KEY_JOIN) &&
                !allAvailableActions.contains(KEY_LEAVE);
    }

    private Action getOrCreate(int key) {
        Action newAction = find(key);
        if (newAction != null) {
            if (key == KEY_NOTIFICATION) {
                updateNotification(newAction, false);
            }
            return newAction;
        }

        switch (key) {
            case KEY_MESSAGE:
                newAction = new Action(ActionButton.MESSAGE);
                break;
            case KEY_DISCUSS:
                newAction = new Action(ActionButton.DISCUSS);
                break;
            case KEY_GIFT:
                newAction = new Action(ActionButton.GIFT);
                newAction.supportsLoading = true;
                newAction.stopDelay = 200;
                break;
            case KEY_SHARE:
                newAction = new Action(ActionButton.SHARE);
                break;
            case KEY_CALL:
                newAction = new Action(ActionButton.CALL);
                callAction = newAction;
                newAction.supportsLoading = true;
                newAction.stopDelay = 500;
                break;
            case KEY_VIDEO:
                newAction = new Action(ActionButton.VIDEO);
                newAction.supportsLoading = true;
                newAction.stopDelay = 500;
                break;
            case KEY_JOIN:
                newAction = new Action(ActionButton.JOIN);
                newAction.supportsLoading = true;
                newAction.callDelay = 300;
                break;
            case KEY_REPORT:
                newAction = new Action(ActionButton.REPORT);
                newAction.supportsLoading = true;
                newAction.stopDelay = 500;
                break;
            case KEY_LEAVE:
                newAction = new Action(ActionButton.LEAVE);
                newAction.supportsLoading = true;
                newAction.supportsAnimate = R.raw.profile_leave;
                newAction.stopDelay = 300;
                break;
            case KEY_VOICE_CHAT:
                newAction = new Action(ActionButton.VOICE_CHAT);
                newAction.supportsLoading = true;
                newAction.supportsAnimate = R.raw.profile_voicechat;
                newAction.stopDelay = 500;
                break;
            case KEY_STREAM:
                newAction = new Action(ActionButton.STREAM);
                newAction.supportsLoading = true;
                newAction.supportsAnimate = R.raw.profile_voicechat;
                newAction.stopDelay = 500;
                break;
            case KEY_STORY:
                newAction = new Action(ActionButton.STORY);
                break;
            case KEY_STOP:
                newAction = new Action(ActionButton.STOP);
                newAction.supportsLoading = true;
                newAction.stopDelay = 300;
                break;
            case KEY_NOTIFICATION:
                newAction = new Action();
                updateNotification(newAction, false);
                break;
            case KEY_MORE:
                newAction = new Action(ActionButton.MORE);
                break;
        }

        if (newAction != null) {
            newAction.key = key;
        }
        return newAction;
    }

    private Action find(int key) {
        return find(actions, key);
    }

    private Action find(List<Action> actions, int key) {
        int c = actions.size();
        for (int i = 0; i < c; i++) {
            Action a = actions.get(i);
            if (!a.isDeleting && a.key == key) {
                return a;
            }
        }
        return null;
    }

    public boolean hasAction(int key) {
        return find(key) != null;
    }

    public boolean showsMoreAction() {
        return false;
    }

    public boolean hasCall() {
        return allAvailableActions.contains(KEY_CALL) && callAction != null;
    }

    private boolean callAnimationStateLoaded = false;
    private float callBackwardAnimateFromX = -1;
    private float callBackwardAnimateFromY = -1;

    public void applyCallTransition(
            View callView,
            boolean isOpen,
            float maxBottom,
            float fraction
    ) {
        if (callView == null || callAction == null || getMeasuredWidth() <= 0f) {
            return;
        }

        float callAnimateFromX = callView.getLeft();
        float callAnimateFromY = callView.getTop();
        if (isOpen) {
            int c = actions.size();
            final float availWidth = Math.max(0f, getMeasuredWidth() - xpadding * 2f);
            final boolean circularMode = isCircularButtonsMode();
            float left;
            final float circularSlotW;
            final float circularGap;
            if (circularMode) {
                circularGap = dpf2(activeCount >= 5 ? 4f : 6f);
                final float maxSlotW = dpf2(78f);
                final float rawSlotW = (availWidth - circularGap * Math.max(0, activeCount - 1)) / Math.max(1, activeCount);
                circularSlotW = Math.min(maxSlotW, Math.max(0f, rawSlotW));
                final float totalW = circularSlotW * activeCount + circularGap * Math.max(0, activeCount - 1);
                left = xpadding + Math.max(0f, (availWidth - totalW) * 0.5f);
            } else {
                org.telegram.ui.lagram.LagramProfileLayout.computeRowMetrics(
                        availWidth, targetHeight, activeCount, AndroidUtilities.density, rowMetrics
                );
                left = xpadding + rowMetrics.startOffset;
                circularSlotW = 0f;
                circularGap = 0f;
            }
            int slotIndex = 0;

            for (int i = 0; i < c; i++) {
                Action action = actions.get(i);
                if (action.isDeleted || action.isDeleting) continue;
                final boolean isPrimary = !circularMode && slotIndex == 0;
                final float slotW = circularMode ? circularSlotW : (isPrimary ? rowMetrics.pillWidth : rowMetrics.circleDiameter);
                if (action.key == KEY_CALL) {
                    callAction.isPrimaryPill = isPrimary;
                    callAction.rect.set(left, top, left + slotW, top + targetHeight);
                    break;
                }
                left += slotW + (circularMode ? circularGap : rowMetrics.gap);
                slotIndex++;
            }

            updateBounds(callAction);

            float callAnimateEndY = maxBottom - targetHeight - ypadding - top
                    + callAction.bounds.centerY()
                    - callView.getMeasuredHeight() / 2f
                    - callAnimateFromY;
            float callAnimateEndX = callAction.bounds.centerX()
                    - callView.getMeasuredWidth() / 2f
                    - callAnimateFromX;

            callView.setTranslationX(AndroidUtilities.lerp(0f, callAnimateEndX, fraction));
            callView.setTranslationY(AndroidUtilities.lerp(0f, callAnimateEndY, fraction));
        } else {
            if (!callAnimationStateLoaded) {
                callAnimationStateLoaded = true;
                callBackwardAnimateFromY = getTranslationY()
                        + callAction.bounds.centerY()
                        - callView.getMeasuredHeight() / 2f
                        - callAnimateFromY;

                callBackwardAnimateFromX = callAction.bounds.centerX()
                        - callView.getMeasuredWidth() / 2f
                        - callAnimateFromX;
            }

            callView.setTranslationX(AndroidUtilities.lerp(0f, callBackwardAnimateFromX, fraction));
            callView.setTranslationY(AndroidUtilities.lerp(0f, callBackwardAnimateFromY, fraction));
        }

        if (callView.getVisibility() != View.VISIBLE) {
            callView.setVisibility(View.VISIBLE);
        }
    }

    public interface OnActionClickListener {
        void onClick(int key, float x, float y);
    }

    private class Action {
        int key;

        private final ButtonBounce bounce = new ButtonBounce(ProfileActionsView.this);
        final RectF prevRect = new RectF();
        final RectF rect = new RectF();

        private final AnimatedFloat positionFraction = new AnimatedFloat(ProfileActionsView.this, 0, 250, CubicBezierInterpolator.DEFAULT);
        private final RectF to = new RectF();
        private final RectF from = new RectF();

        private final Rect bounds = new Rect();
        private Drawable drawableFilled;
        private Drawable drawableOutline;
        private RLottieDrawable drawableAnimated;
        private Text text;
        private Text pillText;
        private float textScale = 1.0f;
        private float labelWidth = Float.NaN;
        private boolean isPrimaryPill;
        private boolean pillHasInlineText;
        private float pillTextX;
        private float pillTextScale = 1.0f;
        private float pillTextMaxWidth;

        public void setBounds(int l, int t, int r, int b) {
            bounds.set(l, t, r, b);
            checkBounds();
        }

        private void checkBounds() {
            if (drawableAnimated != null) {
                drawableAnimated.setBounds(bounds);
            }
            if (drawableFilled != null) {
                drawableFilled.setBounds(bounds);
            }
            if (drawableOutline != null) {
                drawableOutline.setBounds(bounds);
            }
        }

        private CharSequence rawLabel;
        private boolean appliedLowercase;

        public void setText(CharSequence cs) {
            rawLabel = cs;
            appliedLowercase = LagramConfig.profileV2Enabled && LagramConfig.profileLowercaseLabels;
            rebuildTextObjects(cs, appliedLowercase);
        }

        public void ensureLabelCase() {
            if (rawLabel == null) {
                return;
            }
            final boolean wantLower = LagramConfig.profileV2Enabled && LagramConfig.profileLowercaseLabels;
            if (wantLower != appliedLowercase) {
                appliedLowercase = wantLower;
                rebuildTextObjects(rawLabel, wantLower);
            }
        }

        private void rebuildTextObjects(CharSequence cs, boolean lower) {
            labelWidth = Float.NaN;
            final CharSequence display = (lower && cs != null) ? cs.toString().toLowerCase(java.util.Locale.getDefault()) : cs;
            this.text = new Text(display, 11, AndroidUtilities.bold())
                .multiline(1)
                .align(Layout.Alignment.ALIGN_CENTER);
            this.pillText = new Text(display, 15, AndroidUtilities.bold());
        }

        boolean isOpening = false;
        boolean isDeleting = false;
        boolean isDeleted = false;

        int iconTranslationY = 0;
        float iconScale = 1f;

        LoadingDrawable loadingDrawable;
        boolean isLoading;
        boolean supportsLoading;
        int supportsAnimate;
        int callDelay = 0;
        long startTime;
        int stopDelay;

        @Deprecated
        public Action() {
        }

        public Action(ActionButton button) {
            update(button);
        }

        public float getAlpha() {
            if (isDeleting) {
                return 1f - positionFraction.set(1f);
            } else if (isOpening) {
                return positionFraction.set(1f);
            } else {
                return 1f;
            }
        }

        public void delete() {
            if (loadingDrawable != null) {
                loadingDrawable.disappear();
                supportsLoading = false;
                isLoading = false;
            }
            isDeleting = true;

            boolean isFirstItem = prevRect.left - 1 <= xpadding;
            boolean isLastItem = prevRect.right + 1 >= getMeasuredWidth() - xpadding;

            if (isFirstItem && isLastItem) {
                isFirstItem = isLastItem = false;
            }
            from.set(prevRect);
            to.set(prevRect);

            if (isFirstItem) {
                to.right = to.left;
            } else if (isLastItem) {
                to.left = to.right;
            } else if ((key == KEY_GIFT || key == KEY_DISCUSS) && mode == MODE_CHANNEL) {
                to.left = to.right;
            } else {
                to.left = to.right = to.centerX();
            }
            positionFraction.set(0f, true);
        }

        @Deprecated
        public void updateDrawable(boolean animated, int drawableRes) {
            if (animated) {
                updateDrawable(drawableRes, 0, 0);
            } else {
                updateDrawable(0, drawableRes, drawableRes);
            }
        }

        @Deprecated
        public void update(boolean animated, int drawableRes, int textRes) {
            updateDrawable(animated, drawableRes);
            setText(getString(textRes));
        }

        public void updatePosition() {
            if (isDeleting) {
                animatePosition();
                return;
            }

            if (isOpeningLayout) {
                isOpening = false;
                prevRect.set(rect);
                from.set(rect);
                to.set(rect);
                positionFraction.set(1f, true);
                return;
            }

            if (to.isEmpty()) {
                isOpening = true;
                to.set(rect);
                from.set(rect);

                boolean fromRight = rect.left - 1 <= xpadding;
                boolean fromLeft = rect.right + 1 >= getMeasuredWidth() - xpadding;

                if ((fromRight && fromLeft) ||
                        (firstAction != null && firstAction.key == key) ||
                        (lastAction != null && lastAction.key == key)) {
                    fromRight = fromLeft = false;
                }

                if ((key == KEY_CALL || key == KEY_VIDEO) && mode == MODE_USER) {
                    fromLeft = false;
                    fromRight = true;
                } else if ((key == KEY_GIFT || key == KEY_DISCUSS) && mode == MODE_CHANNEL) {
                    fromLeft = false;
                    fromRight = true;
                } else if (fromRight && firstAction != null && !firstAction.isDeleting) {
                    fromLeft = true;
                    fromRight = false;
                } else if (fromLeft && lastAction != null && !lastAction.isDeleting) {
                    fromLeft = false;
                    fromRight = true;
                }

                if (fromRight) {
                    from.left = from.right;
                } else if (fromLeft) {
                    from.right = from.left;
                } else {
                    from.left = from.right = to.centerX();
                }

                positionFraction.set(0f, true);
            }

            if (!rect.equals(to)) {
                from.set(prevRect);
                to.set(rect);
                positionFraction.set(0f, true);
            }

            animatePosition();
            prevRect.set(rect);
        }

        private void animatePosition() {
            float fraction = positionFraction.set(1f);
            if (fraction != 1f) {
                rect.left = AndroidUtilities.lerp(from.left, to.left, fraction);
                rect.right = AndroidUtilities.lerp(from.right, to.right, fraction);
            } else {
                isOpening = false;
                if (isDeleting) {
                    isDeleted = true;
                }
            }
        }

        public float getScale() {
            if (LagramConfig.profileV2Enabled && LagramConfig.profilePressSwell) {
                return 2.0f - bounce.getScale(0.075f);
            }
            return bounce.getScale(0.04f);
        }

        public void update(ActionButton button) {
            updateDrawable(0, button.filledIcon, button.outlineIcon);
            setText(getString(button.title));
        }

        @SuppressLint("UseCompatLoadingForDrawables")
        public void updateDrawable(@RawRes int animatedRes, @DrawableRes int filledRes, @DrawableRes int outlineRes) {
            if (animatedRes != 0) {
                RLottieDrawable drawable = new RLottieDrawable(animatedRes, dp(56), dp(56), false, null);
                drawable.setMasterParent(ProfileActionsView.this);
                drawable.start();
                drawableAnimated = drawable;
            } else {
                drawableAnimated = null;
            }
            drawableFilled = filledRes != 0 ? getResources().getDrawable(filledRes).mutate() : null;
            drawableOutline = outlineRes != 0 ? getResources().getDrawable(outlineRes).mutate() : null;

            checkBounds();
        }
    }

    public enum ActionButton {
        MESSAGE(R.string.ProfileActionsMessage, R.drawable.filled_profile_message_24, R.drawable.outline_profile_message_24),
        NOTIFICATION_MUTE(R.string.ProfileButtonMute, R.drawable.filled_profile_mute_24, R.drawable.outline_profile_mute_24),
        NOTIFICATION_UNMUTE(R.string.ProfileButtonUnmute, R.drawable.filled_profile_unmute_24, R.drawable.outline_profile_unmute_24),
        DISCUSS(R.string.ProfileActionsDiscuss, R.drawable.filled_profile_message_24, R.drawable.outline_profile_message_24),
        GIFT(R.string.ProfileActionsGift, R.drawable.gift, R.drawable.input_gift_s),
        SHARE(R.string.ProfileActionsShare, R.drawable.action_share, R.drawable.msg_share),
        CALL(R.string.ProfileActionsCall, R.drawable.filled_profile_call_24, R.drawable.outline_profile_call_24),
        VIDEO(R.string.ProfileActionsVideo, R.drawable.filled_profile_video_24, R.drawable.outline_profile_video_24),
        JOIN(R.string.ProfileActionsJoin, R.drawable.filled_profile_member_24, R.drawable.outline_profile_member_24),
        REPORT(R.string.ProfileActionsReport, R.drawable.report, R.drawable.msg_report),
        LEAVE(R.string.ProfileActionsLeave, R.drawable.leave, R.drawable.leave),
        VOICE_CHAT(R.string.ProfileActionsVoiceChat, R.drawable.live_stream, R.drawable.live_stream),
        STREAM(R.string.ProfileActionsLiveStream, R.drawable.live_stream, R.drawable.live_stream),
        STORY(R.string.ProfileActionsAddStory, R.drawable.filled_profile_story, R.drawable.outline_profile_story),
        STOP(R.string.ProfileActionsStop, R.drawable.filled_profile_stop_24, R.drawable.outline_profile_stop_24),
        SET_PHOTO(R.string.ProfileActionsEditPhoto2, R.drawable.filled_profile_photo, R.drawable.outline_profile_photo),
        EDIT_USERNAME(R.string.ProfileActionsEditUsername, R.drawable.filled_profile_edit_24, R.drawable.outline_profile_edit_24),
        EDIT_INFO(R.string.ProfileActionsEditInfo, R.drawable.filled_profile_edit_24, R.drawable.outline_profile_edit_24),
        SETTINGS(R.string.Settings, R.drawable.filled_profile_settings, R.drawable.outline_profile_settings),
        MORE(R.string.PremiumMore, R.drawable.ic_ab_other, R.drawable.ic_ab_other),;

        final @StringRes int title;
        final @DrawableRes int filledIcon;
        final @DrawableRes int outlineIcon;

        ActionButton(@StringRes int title, @DrawableRes int filledIcon, @DrawableRes int outlineIcon) {
            this.title = title;
            this.filledIcon = filledIcon;
            this.outlineIcon = outlineIcon;
        }
    }

    private AccessibilityNodeProvider accessibilityNodeProvider;
    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        if (accessibilityNodeProvider == null) {
            accessibilityNodeProvider = new AccessibilityNodeProvider() {
                @Override
                public AccessibilityNodeInfo createAccessibilityNodeInfo(int virtualViewId) {
                    int[] pos = {0, 0};
                    getLocationOnScreen(pos);
                    if (virtualViewId == HOST_VIEW_ID) {
                        AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(ProfileActionsView.this);
                        onInitializeAccessibilityNodeInfo(info);
                        info.setEnabled(true);

                        for (int i = 0; i < actions.size(); ++i) {
                            info.addChild(ProfileActionsView.this, actions.get(i).key);
                        }

                        return info;
                    } else {
                        Action action = null;
                        for (int i = 0; i < actions.size(); ++i) {
                            if (actions.get(i).key == virtualViewId) {
                                action = actions.get(i);
                                break;
                            }
                        }
                        if (action == null) return null;
                        if (action.rect.isEmpty()) return null;

                        AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain();
                        info.setSource(ProfileActionsView.this, virtualViewId);
                        info.setParent(ProfileActionsView.this);
                        info.setPackageName(getContext().getPackageName());

                        info.addAction(AccessibilityNodeInfo.ACTION_CLICK);
                        info.addAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
                        info.setClickable(true);
                        info.setFocusable(true);
                        info.setEnabled(true);
                        info.setVisibleToUser(true);
                        info.setClassName(android.widget.Button.class.getName());

                        if (action.text != null) info.setText(action.text.getText());

                        Rect parentBounds = new Rect(
                                (int) action.rect.left,
                                (int) action.rect.top,
                                (int) action.rect.right,
                                (int) action.rect.bottom
                        );
                        info.setBoundsInParent(parentBounds);
                        parentBounds.offset(pos[0], pos[1]);
                        info.setBoundsInScreen(parentBounds);

                        return info;
                    }
                }

                @Override
                public boolean performAction(int virtualViewId, int action, @Nullable Bundle arguments) {
                    if (virtualViewId == HOST_VIEW_ID) {
                        return performAccessibilityAction(action, arguments);
                    }

                    Action button = null;
                    for (int i = 0; i < actions.size(); ++i) {
                        if (actions.get(i).key == virtualViewId) {
                            button = actions.get(i);
                            break;
                        }
                    }
                    if (button == null) return false;

                    if (action == AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS) {
                        sendAccessibilityEventForVirtualView(virtualViewId, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED);
                        return true;
                    } else if (action == AccessibilityNodeInfo.ACTION_CLICK) {
                        if (onActionClickListener != null) {
                            onActionClickListener.onClick(virtualViewId, 0, 0);
                        }
                        return true;
                    }

                    return false;
                }

                private void sendAccessibilityEventForVirtualView(int viewId, int eventType) {
                    sendAccessibilityEventForVirtualView(viewId, eventType, null);
                }

                private void sendAccessibilityEventForVirtualView(int viewId, int eventType, String text) {
                    AccessibilityManager am = (AccessibilityManager) getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
                    if (am.isTouchExplorationEnabled()) {
                        AccessibilityEvent event = AccessibilityEvent.obtain(eventType);
                        event.setPackageName(getContext().getPackageName());
                        event.setSource(ProfileActionsView.this, viewId);
                        if (text != null) {
                            event.getText().add(text);
                        }
                        if (getParent() != null) {
                            getParent().requestSendAccessibilityEvent(ProfileActionsView.this, event);
                        }
                    }
                }
            };
        }
        return accessibilityNodeProvider;
    }
}
