package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Native Lagram Profile Redesign settings screen with a live interactive preview.
 */
public class LagramProfileSettingsActivity extends LagramUniversalSettingsFragment {

    private static final int ID_ENABLE = 1;
    private static final int ID_ADAPTIVE_AVATAR = 2;
    private static final int ID_PALETTE = 3;

    private static final int ID_CIRCULAR_BUTTONS = 10;
    private static final int ID_GLASS_CARDS = 11;
    private static final int ID_LOWERCASE_LABELS = 12;
    private static final int ID_PRESS_SWELL = 13;
    private static final int ID_RIM_STYLE = 14;

    private static final int ID_GIFT_BUBBLES = 20;
    private static final int ID_GIFT_DRAG = 21;
    private static final int ID_GIFT_SIZE = 22;
    private static final int ID_GIFT_ORBIT_RADIUS = 23;
    private static final int ID_GIFT_ORBIT_SPEED = 24;
    private static final int ID_MUSIC_SYNC = 25;

    private ProfilePreviewView previewView;

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.LagramProfileDesignTitle);
    }

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();
        View view = super.createView(context);
        listView.setSegmentedSections();
        updateBackdropColor();
        return view;
    }

    private void updateBackdropColor() {
        if (fragmentView == null || listView == null) {
            return;
        }
        if (LagramConfig.amoledSettingsBackdrop && Theme.isCurrentThemeDark()) {
            fragmentView.setBackgroundColor(0xFF000000);
            listView.setBackgroundColor(0xFF000000);
        } else {
            int bg = Theme.getColor(Theme.key_windowBackgroundGray);
            fragmentView.setBackgroundColor(bg);
            listView.setBackgroundColor(bg);
        }
        glassEngine.invalidateThemedColors();
    }

    private void refreshPreview() {
        if (previewView != null) {
            previewView.invalidatePalette();
            previewView.invalidate();
        }
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        LagramConfig.ensureLoaded();
        if (previewView == null && getContext() != null) {
            previewView = new ProfilePreviewView(getContext());
        }
        if (previewView != null) {
            items.add(UItem.asCustom(previewView, 250));
            items.add(UItem.asShadow(null));
        }

        // Section 1: General
        items.add(UItem.asHeader(getString(R.string.LagramProfileSecGeneral)));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_ENABLE,
                R.drawable.msg_openprofile,
                getString(R.string.LagramProfileEnable),
                getString(R.string.LagramProfileEnableSub),
                LagramConfig.profileV2Enabled
        ));
        if (LagramConfig.profileV2Enabled) {
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_ADAPTIVE_AVATAR,
                    R.drawable.msg_palette,
                    getString(R.string.LagramProfileAdaptiveAvatar),
                    getString(R.string.LagramProfileAdaptiveAvatarSub),
                    LagramConfig.profileAdaptiveAvatarColor
            ));
            if (LagramConfig.profileAdaptiveAvatarColor) {
                items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                        ID_PALETTE,
                        getString(R.string.LagramProfilePalette),
                        new String[]{
                                getString(R.string.LagramProfilePaletteAuto),
                                getString(R.string.LagramProfilePaletteVivid),
                                getString(R.string.LagramProfilePaletteDark),
                                getString(R.string.LagramProfilePaletteMuted)
                        },
                        LagramConfig.profilePaletteStyle,
                        which -> {
                            LagramConfig.setProfilePaletteStyle(which);
                            LagramProfileBackdropHelper.clearCache();
                            refreshPreview();
                        }
                ));
            }
        }
        items.add(UItem.asShadow(null));

        if (!LagramConfig.profileV2Enabled) {
            return;
        }

        // Section 2: Appearance & Controls
        items.add(UItem.asHeader(getString(R.string.LagramProfileSecAppearance)));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_CIRCULAR_BUTTONS,
                R.drawable.msg_customize,
                getString(R.string.LagramProfileCircularButtons),
                getString(R.string.LagramProfileCircularButtonsSub),
                LagramConfig.profileCircularButtons
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_GLASS_CARDS,
                R.drawable.msg_theme,
                getString(R.string.LagramProfileGlassCards),
                getString(R.string.LagramProfileGlassCardsSub),
                LagramConfig.profileGlassCards
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_LOWERCASE_LABELS,
                R.drawable.msg_list,
                getString(R.string.LagramProfileLowercaseLabels),
                getString(R.string.LagramProfileLowercaseLabelsSub),
                LagramConfig.profileLowercaseLabels
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_PRESS_SWELL,
                R.drawable.msg_reactions2,
                getString(R.string.LagramProfilePressSwell),
                getString(R.string.LagramProfilePressSwellSub),
                LagramConfig.profilePressSwell
        ));
        items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                ID_RIM_STYLE,
                getString(R.string.LagramProfileRimStyle),
                new String[]{
                        getString(R.string.LagramProfileRimNormal),
                        getString(R.string.LagramProfileRimBright),
                        getString(R.string.LagramProfileRimOff)
                },
                LagramConfig.profileRimStyle,
                which -> {
                    LagramConfig.setProfileRimStyle(which);
                    refreshPreview();
                }
        ));
        items.add(UItem.asShadow(null));

        // Section 3: Gift Bubbles & Music
        items.add(UItem.asHeader(getString(R.string.LagramProfileSecGiftsMusic)));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_GIFT_BUBBLES,
                R.drawable.msg_gift_premium,
                getString(R.string.LagramProfileGiftBubbles),
                getString(R.string.LagramProfileGiftBubblesSub),
                LagramConfig.profileFloatingGiftBubbles
        ));
        if (LagramConfig.profileFloatingGiftBubbles) {
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GIFT_DRAG,
                    R.drawable.msg_speed,
                    getString(R.string.LagramProfileGiftDrag),
                    getString(R.string.LagramProfileGiftDragSub),
                    LagramConfig.profileGiftInteractiveDrag
            ));
            items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                    ID_GIFT_SIZE,
                    getString(R.string.LagramProfileGiftSize),
                    new String[]{"85%", "100%", "115%", "130%"},
                    LagramConfig.profileGiftBubbleSize,
                    which -> {
                        LagramConfig.setProfileGiftBubbleSize(which);
                        refreshPreview();
                    }
            ));
            items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                    ID_GIFT_ORBIT_RADIUS,
                    getString(R.string.LagramProfileGiftOrbitRadius),
                    new String[]{"85%", "100%", "115%"},
                    LagramConfig.profileGiftOrbitRadius,
                    which -> {
                        LagramConfig.setProfileGiftOrbitRadius(which);
                        refreshPreview();
                    }
            ));
            items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                    ID_GIFT_ORBIT_SPEED,
                    getString(R.string.LagramProfileGiftOrbitSpeed),
                    new String[]{"50%", "100%", "160%", "220%"},
                    LagramConfig.profileGiftOrbitSpeed,
                    which -> {
                        LagramConfig.setProfileGiftOrbitSpeed(which);
                        refreshPreview();
                    }
            ));
        }
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_MUSIC_SYNC,
                R.drawable.msg_tone_on,
                getString(R.string.LagramProfileMusicSync),
                getString(R.string.LagramProfileMusicSyncSub),
                LagramConfig.profileMusicSync
        ));
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        boolean needsFullRebuild = false;
        boolean checkChanged = false;
        boolean newVal = false;
        switch (item.id) {
            case ID_ENABLE:
                newVal = LagramConfig.toggleProfileV2Enabled();
                checkChanged = true;
                needsFullRebuild = true;
                break;
            case ID_ADAPTIVE_AVATAR:
                newVal = LagramConfig.toggleProfileAdaptiveAvatarColor();
                checkChanged = true;
                needsFullRebuild = true;
                break;
            case ID_CIRCULAR_BUTTONS:
                newVal = LagramConfig.toggleProfileCircularButtons();
                checkChanged = true;
                break;
            case ID_GLASS_CARDS:
                newVal = LagramConfig.toggleProfileGlassCards();
                checkChanged = true;
                break;
            case ID_LOWERCASE_LABELS:
                newVal = LagramConfig.toggleProfileLowercaseLabels();
                checkChanged = true;
                break;
            case ID_PRESS_SWELL:
                newVal = LagramConfig.toggleProfilePressSwell();
                checkChanged = true;
                break;
            case ID_GIFT_BUBBLES:
                newVal = LagramConfig.toggleProfileFloatingGiftBubbles();
                checkChanged = true;
                needsFullRebuild = true;
                break;
            case ID_GIFT_DRAG:
                newVal = LagramConfig.toggleProfileGiftInteractiveDrag();
                checkChanged = true;
                break;
            case ID_MUSIC_SYNC:
                newVal = LagramConfig.toggleProfileMusicSync();
                checkChanged = true;
                break;
            default:
                return;
        }
        if (checkChanged) {
            item.checked = newVal;
            if (view instanceof LagramSettingsComponents.IconSwitchCell) {
                ((LagramSettingsComponents.IconSwitchCell) view).setChecked(newVal);
            }
            refreshPreview();
            if (needsFullRebuild && listView != null && listView.adapter != null) {
                listView.adapter.update(true);
            }
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }

    /**
     * Live interactive preview of the redesigned Lagram profile header, orbiting 3D gift bubbles,
     * circular glass action buttons, and translucent info card.
     */
    private static final class ProfilePreviewView extends View {
        private static final int SEED_COLOR = 0xFF3E7BF6;
        private static final int[] GIFT_COLORS = {0xFF56B8FF, 0xFFFF7A9E, 0xFFFFC14D, 0xFF6CE5B1};
        private static final String[] GIFT_GLYPHS = {"\u2728", "\uD83C\uDF81", "\u2B50", "\uD83D\uDC8E"};
        private static final float[][] BASE_OFFSETS = {{-76f, -14f}, {-56f, 22f}, {76f, -14f}, {56f, 22f}};
        private final String[] rawLabels;
        private final String onlineLabel;

        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint avatarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint buttonFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bubbleTintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bubbleGlassPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bubbleSpecPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint subPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint glyphPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        private final RectF cardRect = new RectF();
        private final RectF shapeRect = new RectF();
        private final RectF specRect = new RectF();
        private final RectF[] buttonRects = {new RectF(), new RectF(), new RectF(), new RectF()};
        private final float[] giftX = new float[4];
        private final float[] giftY = new float[4];
        private final float[] dragX = new float[4];
        private final float[] dragY = new float[4];
        private final float[] velX = new float[4];
        private final float[] velY = new float[4];

        private final LinearGradient rimNormal = new LinearGradient(
                0f, 0f, 0f, 1f,
                new int[]{0x7AFFFFFF, 0x16FFFFFF, 0x38FFFFFF},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        private final LinearGradient rimBright = new LinearGradient(
                0f, 0f, 0f, 1f,
                new int[]{0xCCFFFFFF, 0x36FFFFFF, 0x72FFFFFF},
                new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP);
        private final Matrix rimMatrix = new Matrix();

        private int cachedWidth = -1;
        private int cachedColor1, cachedColor2, cachedBtnColor;
        private int pressedButton = -1;
        private int draggedGift = -1;
        private float lastTouchX, lastTouchY;
        private boolean paletteDirty = true;

        ProfilePreviewView(Context context) {
            super(context);
            setMinimumHeight(dp(250));
            rimPaint.setStyle(Paint.Style.STROKE);
            bubbleGlassPaint.setColor(0x26FFFFFF);
            bubbleSpecPaint.setColor(0x66FFFFFF);

            titlePaint.setTypeface(AndroidUtilities.bold());
            titlePaint.setTextSize(dp(16));
            titlePaint.setTextAlign(Paint.Align.CENTER);

            subPaint.setTextSize(dp(12));
            subPaint.setTextAlign(Paint.Align.CENTER);

            labelPaint.setTypeface(AndroidUtilities.bold());
            labelPaint.setTextSize(dp(10.5f));
            labelPaint.setTextAlign(Paint.Align.CENTER);

            glyphPaint.setTextSize(dp(14));
            glyphPaint.setTextAlign(Paint.Align.CENTER);
            rawLabels = new String[]{
                    getString(R.string.ProfileActionsMessage),
                    getString(R.string.ProfileButtonMute),
                    getString(R.string.ProfileActionsCall),
                    getString(R.string.ProfileActionsShare)
            };
            onlineLabel = getString(R.string.Online);
        }

        void invalidatePalette() {
            paletteDirty = true;
        }

        private void ensureShaders(int w, int h) {
            final boolean isDark = Theme.isCurrentThemeDark();
            final boolean useAdaptive = LagramConfig.profileV2Enabled && LagramConfig.profileAdaptiveAvatarColor;
            int c1, c2, btn;
            if (useAdaptive) {
                int[] grad = LagramProfileBackdropHelper.buildProfileGradient(SEED_COLOR, isDark, LagramConfig.profilePaletteStyle);
                c1 = grad[0];
                c2 = grad[1];
                btn = grad[2];
            } else {
                c1 = Theme.getColor(Theme.key_windowBackgroundWhite);
                c2 = Theme.getColor(Theme.key_actionBarDefault);
                btn = isDark ? 0x38FFFFFF : 0x22000000;
            }
            if (paletteDirty || cachedWidth != w || cachedColor1 != c1 || cachedColor2 != c2 || cachedBtnColor != btn) {
                paletteDirty = false;
                cachedWidth = w;
                cachedColor1 = c1;
                cachedColor2 = c2;
                cachedBtnColor = btn;
                bgPaint.setShader(new RadialGradient(
                        w * 0.5f, dp(64), Math.max(dp(120), w * 0.65f),
                        new int[]{c2, c1}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                avatarPaint.setShader(new LinearGradient(
                        0f, dp(22), 0f, dp(90),
                        new int[]{0xFF6EA8FF, 0xFF3A5BFF}, null, Shader.TileMode.CLAMP));
                buttonFillPaint.setColor(btn);
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(250));
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            final int w = getWidth();
            final int h = getHeight();
            if (w <= 0 || h <= 0) return;

            ensureShaders(w, h);
            final boolean v2 = LagramConfig.profileV2Enabled;
            final boolean adaptive = v2 && LagramConfig.profileAdaptiveAvatarColor;
            final boolean isDark = Theme.isCurrentThemeDark();
            final int fg = (adaptive || isDark) ? Color.WHITE : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);

            final float pad = dp(12);
            cardRect.set(pad, dp(6), w - pad, h - dp(6));
            canvas.save();
            canvas.drawRoundRect(cardRect, dp(20), dp(20), bgPaint);

            final double sec = (SystemClock.uptimeMillis() % 600000L) / 1000.0;
            final float beat = (v2 && LagramConfig.profileMusicSync)
                    ? (float) Math.pow(0.5 + 0.5 * Math.sin(sec * Math.PI * 4.133), 4.0)
                    : 0f;

            final float acx = w * 0.5f;
            final float acy = dp(58);
            final float avatarR = dp(31) * (1f + 0.04f * beat);

            // Orbiting 3D Gift Bubbles
            final boolean showBubbles = v2 && LagramConfig.profileFloatingGiftBubbles;
            final float bubbleScale = showBubbles ? LagramConfig.getProfileGiftBubbleScale() : 0.85f;
            final float orbitScale = showBubbles ? LagramConfig.getProfileGiftOrbitRadiusScale() : 1.0f;
            final float speedScale = showBubbles ? LagramConfig.getProfileGiftOrbitSpeedScale() : 1.0f;

            for (int i = 0; i < 4; i++) {
                if (draggedGift != i && (Math.abs(dragX[i]) > 0.15f || Math.abs(dragY[i]) > 0.15f
                        || Math.abs(velX[i]) > 0.15f || Math.abs(velY[i]) > 0.15f)) {
                    velX[i] = (velX[i] - dragX[i] * 0.16f) * 0.78f;
                    velY[i] = (velY[i] - dragY[i] * 0.16f) * 0.78f;
                    dragX[i] += velX[i];
                    dragY[i] += velY[i];
                } else if (draggedGift != i) {
                    dragX[i] = dragY[i] = velX[i] = velY[i] = 0f;
                }
                final double t = sec * speedScale;
                final double phase = i * 1.45;
                final float gx = acx + dp(BASE_OFFSETS[i][0]) * orbitScale + (float) Math.cos(t * 1.2 + phase) * dp(3) + dragX[i];
                final float gy = acy + dp(BASE_OFFSETS[i][1]) * orbitScale + (float) Math.sin(t * 1.6 + phase) * dp(3.5f) - dp(3f) * beat + dragY[i];
                giftX[i] = gx;
                giftY[i] = gy;
                final float r = dp(15) * bubbleScale * (1f + 0.08f * beat);
                if (showBubbles) {
                    bubbleTintPaint.setColor((GIFT_COLORS[i] & 0x00FFFFFF) | 0x44000000);
                    canvas.drawCircle(gx, gy, r, bubbleTintPaint);
                    canvas.drawCircle(gx, gy, r, bubbleGlassPaint);
                    specRect.set(gx - r * 0.6f, gy - r * 0.75f, gx + r * 0.25f, gy - r * 0.25f);
                    canvas.drawOval(specRect, bubbleSpecPaint);
                    drawRimCircle(canvas, gx, gy, r - dpf2(0.5f));
                }
                glyphPaint.setTextSize(dp(12.5f) * bubbleScale);
                canvas.drawText(GIFT_GLYPHS[i], gx, gy + dp(4.5f) * bubbleScale, glyphPaint);
            }

            // Avatar + Title
            canvas.drawCircle(acx, acy, avatarR, avatarPaint);
            drawRimCircle(canvas, acx, acy, avatarR - dpf2(0.6f));
            titlePaint.setColor(fg);
            canvas.drawText("Lagram Profile", acx, dp(109), titlePaint);
            subPaint.setColor(ColorUtils.setAlphaComponent(fg, 0xB8));
            canvas.drawText(onlineLabel, acx, dp(125), subPaint);

            // Action Buttons
            final boolean circular = v2 && LagramConfig.profileCircularButtons;
            final boolean lower = v2 && LagramConfig.profileLowercaseLabels;
            final float rowTop = dp(136);
            final float availW = cardRect.width() - dp(28);
            final float startX = cardRect.left + dp(14);
            final float gap = dp(8);

            labelPaint.setColor(ColorUtils.setAlphaComponent(fg, 0xE6));
            for (int i = 0; i < 4; i++) {
                final String lbl = lower ? rawLabels[i].toLowerCase(Locale.getDefault()) : rawLabels[i];
                final float scale = (pressedButton == i)
                        ? (v2 && LagramConfig.profilePressSwell ? 1.09f : 0.94f)
                        : 1.0f;
                if (circular) {
                    final float slotW = (availW - gap * 3f) / 4f;
                    final float d = Math.min(dp(38), slotW - dp(4));
                    final float bx = startX + i * (slotW + gap) + (slotW - d) * 0.5f;
                    buttonRects[i].set(bx, rowTop, bx + d, rowTop + d);
                    shapeRect.set(buttonRects[i]);
                    shapeRect.inset(shapeRect.width() * 0.5f * (1f - scale), shapeRect.height() * 0.5f * (1f - scale));
                    final float rad = shapeRect.height() * 0.5f;
                    canvas.drawRoundRect(shapeRect, rad, rad, buttonFillPaint);
                    drawRimRoundRect(canvas, shapeRect, rad);
                    canvas.drawCircle(shapeRect.centerX(), shapeRect.centerY(), dp(4.5f), labelPaint);
                    canvas.drawText(lbl, buttonRects[i].centerX(), rowTop + d + dp(13), labelPaint);
                } else {
                    final float d = dp(38);
                    final float pillW = availW - d * 3f - gap * 3f;
                    if (i == 0) {
                        buttonRects[i].set(startX, rowTop, startX + pillW, rowTop + d);
                    } else {
                        final float bx = startX + pillW + gap + (i - 1) * (d + gap);
                        buttonRects[i].set(bx, rowTop, bx + d, rowTop + d);
                    }
                    shapeRect.set(buttonRects[i]);
                    shapeRect.inset(shapeRect.width() * 0.5f * (1f - scale), shapeRect.height() * 0.5f * (1f - scale));
                    final float rad = shapeRect.height() * 0.5f;
                    canvas.drawRoundRect(shapeRect, rad, rad, buttonFillPaint);
                    drawRimRoundRect(canvas, shapeRect, rad);
                    if (i == 0) {
                        canvas.drawText(lbl, shapeRect.centerX(), shapeRect.centerY() + dp(4), labelPaint);
                    } else {
                        canvas.drawCircle(shapeRect.centerX(), shapeRect.centerY(), dp(4.5f), labelPaint);
                    }
                }
            }

            // Translucent Info Card preview
            final float infoTop = circular ? dp(196) : dp(186);
            shapeRect.set(cardRect.left + dp(14), infoTop, cardRect.right - dp(14), cardRect.bottom - dp(12));
            final boolean glassCards = v2 && LagramConfig.profileGlassCards && adaptive;
            if (glassCards) {
                cardPaint.setColor(ColorUtils.setAlphaComponent(isDark ? Color.WHITE : cachedColor1, isDark ? 0x1E : 0x26));
            } else {
                cardPaint.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            }
            canvas.drawRoundRect(shapeRect, dp(14), dp(14), cardPaint);
            if (glassCards) {
                drawRimRoundRect(canvas, shapeRect, dp(14));
            }
            subPaint.setColor(ColorUtils.setAlphaComponent(glassCards ? Color.WHITE : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), 0xCC));
            canvas.drawText("@lagram  •  +1 000 000 0000", shapeRect.centerX(), shapeRect.centerY() + dp(4), subPaint);

            canvas.restore();
            if (isAttachedToWindow() && hasWindowFocus() && v2 && (showBubbles || LagramConfig.profileMusicSync)) {
                postInvalidateOnAnimation();
            }
        }

        private void drawRimRoundRect(Canvas canvas, RectF r, float radius) {
            final int rimStyle = LagramConfig.profileV2Enabled ? LagramConfig.profileRimStyle : LagramConfig.PROFILE_RIM_NORMAL;
            if (rimStyle == LagramConfig.PROFILE_RIM_OFF) return;
            final boolean bright = rimStyle == LagramConfig.PROFILE_RIM_BRIGHT;
            final LinearGradient shader = bright ? rimBright : rimNormal;
            rimMatrix.setScale(r.width(), r.height());
            rimMatrix.postTranslate(r.left, r.top);
            shader.setLocalMatrix(rimMatrix);
            rimPaint.setShader(shader);
            rimPaint.setStrokeWidth(dpf2(bright ? 1.35f : 1.0f));
            canvas.drawRoundRect(r, radius, radius, rimPaint);
        }

        private void drawRimCircle(Canvas canvas, float cx, float cy, float radius) {
            final int rimStyle = LagramConfig.profileV2Enabled ? LagramConfig.profileRimStyle : LagramConfig.PROFILE_RIM_NORMAL;
            if (rimStyle == LagramConfig.PROFILE_RIM_OFF) return;
            final boolean bright = rimStyle == LagramConfig.PROFILE_RIM_BRIGHT;
            final LinearGradient shader = bright ? rimBright : rimNormal;
            rimMatrix.setScale(radius * 2f, radius * 2f);
            rimMatrix.postTranslate(cx - radius, cy - radius);
            shader.setLocalMatrix(rimMatrix);
            rimPaint.setShader(shader);
            rimPaint.setStrokeWidth(dpf2(bright ? 1.35f : 1.0f));
            canvas.drawCircle(cx, cy, radius, rimPaint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            final float x = event.getX();
            final float y = event.getY();
            final int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (LagramConfig.profileV2Enabled && LagramConfig.profileFloatingGiftBubbles && LagramConfig.profileGiftInteractiveDrag) {
                    for (int i = 0; i < 4; i++) {
                        final float dx = x - giftX[i];
                        final float dy = y - giftY[i];
                        if (dx * dx + dy * dy <= dp(24) * dp(24)) {
                            draggedGift = i;
                            lastTouchX = x;
                            lastTouchY = y;
                            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                            return true;
                        }
                    }
                }
                for (int i = 0; i < 4; i++) {
                    if (buttonRects[i].contains(x, y)) {
                        pressedButton = i;
                        invalidate();
                        return true;
                    }
                }
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (draggedGift >= 0) {
                    final float dx = x - lastTouchX;
                    final float dy = y - lastTouchY;
                    final float maxD = dp(64);
                    dragX[draggedGift] = Utilities.clamp(dragX[draggedGift] + dx, maxD, -maxD);
                    dragY[draggedGift] = Utilities.clamp(dragY[draggedGift] + dy, maxD, -maxD);
                    velX[draggedGift] = dx * 0.85f;
                    velY[draggedGift] = dy * 0.85f;
                    lastTouchX = x;
                    lastTouchY = y;
                    invalidate();
                    return true;
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (draggedGift >= 0) {
                    draggedGift = -1;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    invalidate();
                    return true;
                }
                if (pressedButton >= 0) {
                    pressedButton = -1;
                    invalidate();
                    return true;
                }
            }
            return super.onTouchEvent(event);
        }
    }
}
