package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SeekBarView;
import org.telegram.ui.Components.Switch;
import org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive;
import org.telegram.ui.Components.blur3.drawable.PearlV4;

/**
 * Real-time Surface Style Settings screen for Lagram.
 * Lets the user toggle between PearlV4 sculpted glass and Material 3 Expressive (Monet)
 * with a live interactive preview rendered using the actual {@link PearlV4} and
 * {@link LagramMaterial3Expressive} engines, plus a draggable Before/After split comparator
 * and live interactive Switch & SeekBarView playground.
 */
public class LagramSurfaceStyleActivity extends BaseFragment {

    private RealSurfaceStylePreviewView previewView;
    private LagramSettingsComponents.IconSwitchCell masterSwitchCell;
    private LagramSettingsComponents.SegmentedPillCell viewModeCell;
    private TextView engineStatusTitle;
    private TextView engineStatusSubtitle;
    private TextView engineBadge;
    private Switch demoSwitch;
    private SeekBarView demoSeekBar;
    private LinearLayout rootLayout;
    private FrameLayout switchCard;
    private FrameLayout modeCard;
    private LinearLayout infoCard;
    private LinearLayout playgroundCard;

    @Override
    public boolean isLightStatusBar() {
        return ColorUtils.calculateLuminance(Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider)) > 0.7f;
    }

    @Override
    public int getNavigationBarColor() {
        return Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider);
    }

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();

        final int bgColor = Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider);
        final int textColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider);
        final int subTextColor = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourceProvider);

        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(LocaleController.getString(R.string.LagramSurfaceStyleTitle));
        actionBar.setBackgroundColor(bgColor);
        actionBar.setTitleColor(textColor);
        actionBar.setItemsColor(textColor, false);
        actionBar.setItemsBackgroundColor(Theme.getColor(Theme.key_actionBarWhiteSelector, resourceProvider), false);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        rootLayout = new LinearLayout(context);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(bgColor);

        // 1. Pinned real-time live preview stage
        previewView = new RealSurfaceStylePreviewView(context);
        rootLayout.addView(previewView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, dp(248)));

        View divider = new View(context);
        divider.setBackgroundColor(Theme.getColor(Theme.key_divider, resourceProvider));
        rootLayout.addView(divider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1));

        // 2. Scrollable controls below preview
        ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        scrollView.setVerticalScrollBarEnabled(false);
        rootLayout.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setPadding(dp(12), dp(12), dp(12), dp(28));
        scrollView.addView(controls, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // Master PearlV4 Switch Card
        switchCard = new FrameLayout(context);
        switchCard.setClipToOutline(true);

        masterSwitchCell = new LagramSettingsComponents.IconSwitchCell(context, resourceProvider);
        masterSwitchCell.bind(
                R.drawable.msg_theme,
                LocaleController.getString(R.string.LagramPearlV4Title),
                LocaleController.getString(R.string.LagramPearlV4Summary),
                LagramConfig.pearlV4Enabled
        );
        masterSwitchCell.setBackground(Theme.getSelectorDrawable(false));
        masterSwitchCell.setOnClickListener(v -> {
            final boolean next = LagramConfig.togglePearlV4Enabled();
            masterSwitchCell.setChecked(next);
            refreshAllLiveViews();
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.didSetNewTheme, false, false);
        });
        LagramMaterial3Expressive.attachPressBounce(switchCard);
        switchCard.addView(masterSwitchCell, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        controls.addView(switchCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Preview Mode Selector Card (Live vs Before/After Split)
        modeCard = new FrameLayout(context);
        modeCard.setClipToOutline(true);
        modeCard.setBackground(createRoundedCardDrawable(resolveCardBg(), dp(18)));
        viewModeCell = new LagramSettingsComponents.SegmentedPillCell(context, resourceProvider);
        viewModeCell.bind(
                LocaleController.getString(R.string.LagramSurfacePreviewMode),
                new String[]{
                        LocaleController.getString(R.string.LagramSurfaceModeLive),
                        LocaleController.getString(R.string.LagramSurfaceModeCompare)
                },
                0,
                which -> {
                    if (previewView != null) {
                        previewView.setCompareMode(which == 1);
                    }
                },
                false
        );
        modeCard.addView(viewModeCell, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        controls.addView(modeCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Active Engine Status Card
        infoCard = new LinearLayout(context);
        infoCard.setOrientation(LinearLayout.VERTICAL);
        infoCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        infoCard.setClipToOutline(true);

        LinearLayout headerRow = new LinearLayout(context);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        engineStatusTitle = new TextView(context);
        engineStatusTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        engineStatusTitle.setTypeface(AndroidUtilities.bold());
        engineStatusTitle.setTextColor(textColor);
        headerRow.addView(engineStatusTitle, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        engineBadge = new TextView(context);
        engineBadge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        engineBadge.setTypeface(AndroidUtilities.bold());
        engineBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        headerRow.addView(engineBadge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        infoCard.addView(headerRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        engineStatusSubtitle = new TextView(context);
        engineStatusSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        engineStatusSubtitle.setTextColor(subTextColor);
        engineStatusSubtitle.setLineSpacing(dp(2), 1f);
        infoCard.addView(engineStatusSubtitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));

        controls.addView(infoCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Interactive Controls Playground Card (real Switch + real SeekBarView)
        playgroundCard = new LinearLayout(context);
        playgroundCard.setOrientation(LinearLayout.VERTICAL);
        playgroundCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        playgroundCard.setClipToOutline(true);

        TextView playTitle = new TextView(context);
        playTitle.setText(LocaleController.getString(R.string.LagramSurfacePlaygroundTitle));
        playTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        playTitle.setTypeface(AndroidUtilities.bold());
        playTitle.setTextColor(textColor);
        playgroundCard.addView(playTitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        LinearLayout switchRow = new LinearLayout(context);
        switchRow.setOrientation(LinearLayout.HORIZONTAL);
        switchRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView switchLabel = new TextView(context);
        switchLabel.setText(LocaleController.getString(R.string.LagramSurfacePlaygroundSwitch));
        switchLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        switchLabel.setTextColor(subTextColor);
        switchRow.addView(switchLabel, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        demoSwitch = new Switch(context, resourceProvider);
        demoSwitch.setChecked(true, false);
        switchRow.setOnClickListener(v -> demoSwitch.setChecked(!demoSwitch.isChecked(), true));
        switchRow.addView(demoSwitch, LayoutHelper.createLinear(52, 36));
        playgroundCard.addView(switchRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        demoSeekBar = new SeekBarView(context, resourceProvider);
        demoSeekBar.setProgress(0.66f);
        demoSeekBar.setReportChanges(true);
        demoSeekBar.setDelegate(new SeekBarView.SeekBarViewDelegate() {
            @Override
            public void onSeekBarDrag(boolean stop, float progress) {
                if (previewView != null) {
                    previewView.setDemoSliderProgress(progress);
                }
            }

            @Override
            public void onSeekBarPressed(boolean pressed) {
            }
        });
        playgroundCard.addView(demoSeekBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 42));

        controls.addView(playgroundCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        refreshAllLiveViews();
        fragmentView = rootLayout;
        return fragmentView;
    }

    private int resolveCardBg() {
        return LagramHomeMosaicDecoration.resolveCardColor(resourceProvider);
    }

    private void refreshAllLiveViews() {
        final boolean pearl = LagramConfig.pearlV4Enabled;
        final boolean dark = Theme.isCurrentThemeDark();
        final int cardBg = resolveCardBg();

        if (switchCard != null) {
            switchCard.setBackground(createRoundedCardDrawable(cardBg, dp(18)));
        }
        if (modeCard != null) {
            modeCard.setBackground(createRoundedCardDrawable(cardBg, dp(18)));
        }
        if (viewModeCell != null) {
            invalidateTree(viewModeCell);
        }
        if (infoCard != null) {
            infoCard.setBackground(createRoundedCardDrawable(cardBg, dp(18)));
        }
        if (playgroundCard != null) {
            playgroundCard.setBackground(createRoundedCardDrawable(cardBg, dp(18)));
        }
        if (engineStatusTitle != null) {
            engineStatusTitle.setText(LocaleController.getString(
                    pearl ? R.string.LagramSurfaceEnginePearlTitle : R.string.LagramSurfaceEngineM3Title));
        }
        if (engineStatusSubtitle != null) {
            engineStatusSubtitle.setText(LocaleController.getString(
                    pearl ? R.string.LagramSurfaceEnginePearlDesc : R.string.LagramSurfaceEngineM3Desc));
        }
        if (engineBadge != null) {
            engineBadge.setText(pearl ? "PearlV4" : "M3 Expressive");
            final int badgeBg = pearl
                    ? Theme.getColor(Theme.key_featuredStickers_addButton, resourceProvider)
                    : LagramMaterial3Expressive.SHARED.primaryContainer(dark);
            final int badgeFg = pearl
                    ? Color.WHITE
                    : LagramMaterial3Expressive.SHARED.m3Accent(dark);
            engineBadge.setTextColor(badgeFg);
            engineBadge.setBackground(createRoundedCardDrawable(badgeBg, dp(99)));
        }
        if (demoSwitch != null) {
            demoSwitch.invalidate();
        }
        if (demoSeekBar != null) {
            demoSeekBar.invalidate();
        }
        if (previewView != null) {
            previewView.invalidate();
        }
    }

    @Override
    public void onFragmentDestroy() {
        previewView = null;
        masterSwitchCell = null;
        viewModeCell = null;
        demoSwitch = null;
        demoSeekBar = null;
        rootLayout = null;
        switchCard = null;
        modeCard = null;
        infoCard = null;
        playgroundCard = null;
        super.onFragmentDestroy();
    }

    private static void invalidateTree(View v) {
        v.invalidate();
        if (v instanceof android.view.ViewGroup) {
            final android.view.ViewGroup vg = (android.view.ViewGroup) v;
            for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                invalidateTree(vg.getChildAt(i));
            }
        }
    }

    private static GradientDrawable createRoundedCardDrawable(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    /**
     * Real-time interactive preview canvas rendering Lagram's actual PearlV4 and
     * Material 3 Expressive engines side-by-side (Before/After split) or live.
     */
    private static final class RealSurfaceStylePreviewView extends View {

        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint subTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        private boolean compareMode = false;
        private float splitRatio = 0.5f;
        private float demoSliderProgress = 0.66f;
        private boolean draggingSplit = false;
        private int lastW;
        private int lastH;
        private boolean lastDark;

        RealSurfaceStylePreviewView(Context context) {
            super(context);
            textPaint.setTypeface(AndroidUtilities.bold());
            textPaint.setTextSize(dpf2(12.5f));
            subTextPaint.setTextSize(dpf2(10.5f));
            dividerPaint.setStrokeWidth(dpf2(2f));
            dividerPaint.setColor(0xE6FFFFFF);
        }

        void setCompareMode(boolean compare) {
            if (compareMode != compare) {
                compareMode = compare;
                invalidate();
            }
        }

        void setDemoSliderProgress(float progress) {
            demoSliderProgress = Math.max(0.05f, Math.min(0.95f, progress));
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (!compareMode) {
                return super.onTouchEvent(event);
            }
            final float w = getWidth();
            if (w <= 0) {
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    draggingSplit = true;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    splitRatio = Math.max(0.12f, Math.min(0.88f, event.getX() / w));
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (draggingSplit) {
                        splitRatio = Math.max(0.12f, Math.min(0.88f, event.getX() / w));
                        invalidate();
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    draggingSplit = false;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    return true;
            }
            return super.onTouchEvent(event);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            final int w = getWidth();
            final int h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            final boolean dark = Theme.isCurrentThemeDark();
            if (w != lastW || h != lastH || dark != lastDark) {
                lastW = w;
                lastH = h;
                lastDark = dark;
                final int c0 = dark ? 0xFF0A0F14 : 0xFFE9EFF8;
                final int c1 = dark ? 0xFF14211A : 0xFFF4ECFA;
                final int c2 = dark ? 0xFF0B0D12 : 0xFFE4ECF4;
                bgPaint.setShader(new LinearGradient(0, 0, w, h, new int[]{c0, c1, c2}, null, Shader.TileMode.CLAMP));
            }

            // Ambient wallpaper backdrop so PearlV4 glass refraction and M3E surfaces both shine
            canvas.drawRect(0, 0, w, h, bgPaint);

            // Soft wallpaper orbs for realistic backdrop contrast
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(dark ? 0x3090D657 : 0x307C5CFF);
            canvas.drawCircle(w * 0.22f, h * 0.36f, dp(64), paint);
            paint.setColor(dark ? 0x2648B2FF : 0x282DD4BF);
            canvas.drawCircle(w * 0.80f, h * 0.62f, dp(72), paint);

            if (!compareMode) {
                drawScene(canvas, w, h, LagramConfig.pearlV4Enabled, dark);
                drawCornerBadge(canvas, dp(12), dp(10),
                        LagramConfig.pearlV4Enabled ? "PearlV4 activo" : "Material 3 Expressive",
                        LagramConfig.pearlV4Enabled, dark);
            } else {
                final float splitX = w * splitRatio;
                canvas.save();
                canvas.clipRect(0, 0, splitX, h);
                drawScene(canvas, w, h, true, dark);
                canvas.restore();

                canvas.save();
                canvas.clipRect(splitX, 0, w, h);
                drawScene(canvas, w, h, false, dark);
                canvas.restore();

                // Draggable vertical curtain line + handle
                canvas.drawLine(splitX, 0, splitX, h, dividerPaint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xF2FFFFFF);
                canvas.drawCircle(splitX, h * 0.5f, dp(13), paint);
                paint.setColor(0xFF1A1C1E);
                canvas.drawCircle(splitX - dp(3.5f), h * 0.5f, dp(1.8f), paint);
                canvas.drawCircle(splitX + dp(3.5f), h * 0.5f, dp(1.8f), paint);

                drawCornerBadge(canvas, dp(10), dp(10), "PearlV4", true, dark);
                drawCornerBadgeRight(canvas, w - dp(10), dp(10), "M3 Expressive", false, dark);
            }
        }

        private void drawScene(Canvas canvas, int w, int h, boolean usePearl, boolean dark) {
            final float pad = dp(14);
            final LagramMaterial3Expressive m3 = LagramMaterial3Expressive.SHARED;

            // 1. Top floating bar: back circle + title pill + menu circle
            final float topY = dp(38);
            final float topH = dp(38);
            final float circleW = topH;
            rect.set(pad, topY, pad + circleW, topY + topH);
            drawSurfaceAuto(canvas, rect, topH * 0.5f, PearlV4.CONTROL, usePearl, dark);

            final float pillL = pad + circleW + dp(8);
            final float pillR = w - pad - circleW - dp(8);
            rect.set(pillL, topY, pillR, topY + topH);
            drawSurfaceAuto(canvas, rect, topH * 0.5f, PearlV4.CONTROL, usePearl, dark);

            // Title text inside top pill
            textPaint.setColor(usePearl ? (dark ? 0xFFF4F6FA : 0xFF1A1D21) : m3.onSurface(dark));
            canvas.drawText("Lagram Chat", pillL + dp(14), topY + dp(23.5f), textPaint);

            rect.set(w - pad - circleW, topY, w - pad, topY + topH);
            drawSurfaceAuto(canvas, rect, topH * 0.5f, PearlV4.CONTROL, usePearl, dark);

            // 2. Chat bubbles + live M3E Switch & Slider showcase row
            final float midY = topY + topH + dp(14);
            final float inW = Math.min(dp(182), w * 0.52f);
            rect.set(pad, midY, pad + inW, midY + dp(40));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(usePearl ? (dark ? 0xCC1E2229 : 0xE6FFFFFF) : m3.m3InBubble(dark));
            canvas.drawRoundRect(rect, dp(18), dp(18), paint);
            subTextPaint.setColor(usePearl ? (dark ? 0xFFE6EAF0 : 0xFF22262C) : m3.onSurface(dark));
            canvas.drawText("Superficies en vivo ✨", pad + dp(12), midY + dp(24), subTextPaint);

            final float outW = Math.min(dp(168), w * 0.46f);
            final float outY = midY + dp(46);
            rect.set(w - pad - outW, outY, w - pad, outY + dp(38));
            paint.setColor(usePearl ? (dark ? 0xFF2B5278 : 0xFFD9F3C7) : m3.m3OutBubble(dark));
            canvas.drawRoundRect(rect, dp(18), dp(18), paint);
            subTextPaint.setColor(usePearl ? (dark ? 0xFFFFFFFF : 0xFF182414) : m3.onSurface(dark));
            canvas.drawText(usePearl ? "PearlV4 Glass" : "M3 Expressive", w - pad - outW + dp(12), outY + dp(23), subTextPaint);

            // 3. Mini slider + mini switch preview strip
            final float ctrlY = outY + dp(48);
            final float sliderL = pad + dp(2);
            final float sliderR = w - pad - dp(62);
            final float sliderCy = ctrlY + dp(12);
            if (!usePearl) {
                m3.drawM3Slider(canvas, sliderL, sliderR, sliderCy,
                        sliderL + (sliderR - sliderL) * demoSliderProgress, false, dark);
                canvas.save();
                canvas.translate(w - pad - dp(50), ctrlY - dp(2));
                m3.drawM3Switch(null, canvas, dp(50), dp(28), 1f, dark);
                canvas.restore();
            } else {
                // Classic Telegram slider & switch representation
                paint.setColor(dark ? 0x55FFFFFF : 0x33000000);
                rect.set(sliderL, sliderCy - dp(1.5f), sliderR, sliderCy + dp(1.5f));
                canvas.drawRoundRect(rect, dp(2), dp(2), paint);
                final float tx = sliderL + (sliderR - sliderL) * demoSliderProgress;
                paint.setColor(Theme.getColor(Theme.key_featuredStickers_addButton));
                rect.set(sliderL, sliderCy - dp(1.5f), tx, sliderCy + dp(1.5f));
                canvas.drawRoundRect(rect, dp(2), dp(2), paint);
                canvas.drawCircle(tx, sliderCy, dp(6), paint);

                final float swL = w - pad - dp(40);
                rect.set(swL, sliderCy - dp(7), swL + dp(32), sliderCy + dp(7));
                canvas.drawRoundRect(rect, dp(7), dp(7), paint);
                paint.setColor(Color.WHITE);
                canvas.drawCircle(swL + dp(24), sliderCy, dp(9), paint);
            }

            // 4. Bottom floating composer pill + send circle
            final float botY = h - dp(48);
            final float botH = dp(38);
            final float sendR = botH * 0.5f;
            final float sendCx = w - pad - sendR;
            final float sendCy = botY + sendR;
            rect.set(pad, botY, w - pad - botH - dp(8), botY + botH);
            drawSurfaceAuto(canvas, rect, botH * 0.5f, PearlV4.FIELD, usePearl, dark);

            subTextPaint.setColor(usePearl ? (dark ? 0x99FFFFFF : 0x88000000) : m3.onSurfaceVariant(dark));
            canvas.drawText("Mensaje...", pad + dp(14), botY + dp(23), subTextPaint);

            if (!usePearl) {
                paint.setColor(m3.primaryContainer(dark));
                canvas.drawCircle(sendCx, sendCy, sendR, paint);
                paint.setColor(m3.m3Accent(dark));
                canvas.drawCircle(sendCx, sendCy, dp(5), paint);
            } else {
                rect.set(sendCx - sendR, sendCy - sendR, sendCx + sendR, sendCy + sendR);
                PearlV4.SHARED.drawPearlDirect(canvas, rect, sendR, dark, 255);
                paint.setColor(dark ? 0xFFF4F6FA : 0xFF2B3136);
                canvas.drawCircle(sendCx, sendCy, dp(4.5f), paint);
            }
        }

        private void drawSurfaceAuto(Canvas canvas, RectF body, float radius, int role, boolean usePearl, boolean dark) {
            if (usePearl) {
                PearlV4.SHARED.drawPearlDirect(canvas, body, radius, dark, 255);
            } else {
                LagramMaterial3Expressive.SHARED.drawSurface(canvas, body, radius, role, dark, 255);
            }
        }

        private void drawCornerBadge(Canvas canvas, float x, float y, String label, boolean pearl, boolean dark) {
            subTextPaint.setTypeface(AndroidUtilities.bold());
            final float tw = subTextPaint.measureText(label);
            rect.set(x, y, x + tw + dp(16), y + dp(20));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(pearl ? 0xB814181F : LagramMaterial3Expressive.SHARED.primaryContainer(dark));
            canvas.drawRoundRect(rect, dp(10), dp(10), paint);
            subTextPaint.setColor(pearl ? Color.WHITE : LagramMaterial3Expressive.SHARED.m3Accent(dark));
            canvas.drawText(label, x + dp(8), y + dp(13.5f), subTextPaint);
            subTextPaint.setTypeface(null);
        }

        private void drawCornerBadgeRight(Canvas canvas, float rightX, float y, String label, boolean pearl, boolean dark) {
            subTextPaint.setTypeface(AndroidUtilities.bold());
            final float tw = subTextPaint.measureText(label);
            drawCornerBadge(canvas, rightX - tw - dp(16), y, label, pearl, dark);
            subTextPaint.setTypeface(null);
        }
    }
}
