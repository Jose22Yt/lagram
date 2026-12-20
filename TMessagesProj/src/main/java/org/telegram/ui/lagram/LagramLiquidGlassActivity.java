package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SeekBarView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Lagram Liquid Glass Customizer with a REAL interactive live preview:
 * - Scrollable Lagram chat wallpaper + message bubbles rendered beneath real glass controls
 * - Real 1-pass MB Liquid Glass AGSL RuntimeShader (Android 13+, graceful fallback < 13)
 * - Interactive 3-dot circular button that opens/closes an option card with real Spring liquid fusion
 * - Touch press feedback (Luz al pulsar + Escala al pulsar) and optional auto-scroll
 * - All 16 global & optical controls update the live preview at 120 fps in real time
 */
public class LagramLiquidGlassActivity extends LagramUniversalSettingsFragment {

    private static final int ID_PREVIEW = 1;
    private static final int ID_ENABLED = 2;
    private static final int ID_BLUR_ENABLED = 3;
    private static final int ID_BLUR_GLOBAL = 4;
    private static final int ID_PRESETS = 5;

    private static final int ID_REFRACT = 10;
    private static final int ID_EDGE_POWER = 11;
    private static final int ID_CHROMA = 12;
    private static final int ID_RIM = 13;
    private static final int ID_THEME_TINT = 14;

    private static final int ID_BORDER_WIDTH = 20;
    private static final int ID_LIGHT_ALPHA = 21;
    private static final int ID_SHADOW_ALPHA = 22;
    private static final int ID_FADE_WIDTH = 23;
    private static final int ID_FADE_OPACITY = 24;
    private static final int ID_CORNER_PCT = 25;

    private static final int ID_PRESS_LIGHT = 30;
    private static final int ID_PRESS_SCALE = 31;

    private boolean pendingSave;
    private boolean dirtyOnExit;
    private final Runnable flushSaveRunnable = this::flushPendingSave;

    private void scheduleSave() {
        pendingSave = true;
        dirtyOnExit = true;
        AndroidUtilities.cancelRunOnUIThread(flushSaveRunnable);
        AndroidUtilities.runOnUIThread(flushSaveRunnable, 150);
    }

    private void flushPendingSave() {
        AndroidUtilities.cancelRunOnUIThread(flushSaveRunnable);
        if (pendingSave) {
            pendingSave = false;
            LagramConfig.saveMbGlassAll();
        }
    }

    @Override
    protected CharSequence getTitle() {
        return LocaleController.getString(R.string.LagramLiquidGlassTitle);
    }

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();
        View view = super.createView(context);
        listView.setSegmentedSections();
        int backdrop = LagramConfig.amoledSettingsBackdrop && Theme.isCurrentThemeDark()
                ? 0xFF000000 : Theme.getColor(Theme.key_windowBackgroundGray, resourceProvider);
        fragmentView.setBackgroundColor(backdrop);
        listView.setBackgroundColor(backdrop);
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshPreview(true);
    }

    @Override
    public void onPause() {
        super.onPause();
        flushPendingSave();
        if (dirtyOnExit) {
            dirtyOnExit = false;
            LagramConfig.liquidGlassTuningVersion++;
            getNotificationCenter().postNotificationName(NotificationCenter.didSetNewTheme);
        }
    }

    @Override
    public void onFragmentDestroy() {
        flushPendingSave();
        super.onFragmentDestroy();
    }

    private void refreshPreview(boolean blurChanged) {
        if (listView == null) return;
        for (int i = 0, n = listView.getChildCount(); i < n; i++) {
            View child = listView.getChildAt(i);
            if (child instanceof LiveLiquidGlassPreviewCell) {
                ((LiveLiquidGlassPreviewCell) child).refreshFromConfig(blurChanged);
            }
        }
    }

    private void onSliderUpdated(boolean blurChanged) {
        LagramConfig.liquidGlassTuningVersion++;
        scheduleSave();
        refreshPreview(blurChanged);
        if (simpleActionBar != null) {
            simpleActionBar.invalidate();
        }
        if (fragmentView != null) {
            fragmentView.invalidate();
        }
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        LagramConfig.ensureLoaded();

        items.add(UItem.asHeader(LocaleController.getString(R.string.LagramLiquidGlassPreviewHeader)));
        items.add(LiveLiquidGlassPreviewCell.Factory.of(ID_PREVIEW));
        items.add(UItem.asShadow(LocaleController.getString(R.string.LagramLiquidGlassPreviewHint)));

        // Global switches & blur
        items.add(UItem.asHeader(LocaleController.getString(R.string.LagramLiquidGlassGeneralHeader)));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_ENABLED,
                R.drawable.msg_theme,
                LocaleController.getString(R.string.LagramLiquidGlassTitle),
                LocaleController.getString(R.string.LagramLiquidGlassSubtitle),
                LagramConfig.mbGlassEnabled
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_BLUR_ENABLED,
                R.drawable.msg_photo_blur,
                LocaleController.getString(R.string.LagramLiquidGlassBlur),
                LagramConfig.mbGlassBlurEnabled
                        ? formatTenthsDp(LagramConfig.mbGlassBlurTenths)
                        : LocaleController.getString(R.string.LagramLiquidGlassBlurOff),
                LagramConfig.mbGlassBlurEnabled
        ));
        items.add(PrecisionSliderCell.Factory.of(
                ID_BLUR_GLOBAL,
                LocaleController.getString(R.string.LagramLiquidGlassBlurGlobal),
                0, 320, 5, LagramConfig.mbGlassBlurTenths, 155,
                LagramLiquidGlassActivity::formatTenthsDp,
                v -> {
                    if (v == LagramConfig.mbGlassBlurTenths) return;
                    LagramConfig.mbGlassBlurTenths = v;
                    onSliderUpdated(true);
                }
        ));

        int presetIdx = LagramConfig.getMbGlassPresetIndex();
        items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                ID_PRESETS,
                LocaleController.getString(R.string.LagramLiquidGlassPresets),
                new String[]{
                        LocaleController.getString(R.string.LagramLiquidGlassPresetCrystal),
                        LocaleController.getString(R.string.LagramLiquidGlassPresetClassic),
                        LocaleController.getString(R.string.LagramLiquidGlassPresetReset)
                },
                presetIdx >= 0 ? presetIdx : -1,
                which -> {
                    if (which == 0 || which == 2) {
                        LagramConfig.applyMbGlassCrystalPreset();
                    } else if (which == 1) {
                        LagramConfig.applyMbGlassClassicPreset();
                    }
                    dirtyOnExit = true;
                    if (listView != null && listView.adapter != null) {
                        listView.adapter.update(true);
                    }
                    refreshPreview(true);
                }
        ));
        items.add(UItem.asShadow(null));

        // Optical refraction controls
        items.add(UItem.asHeader(LocaleController.getString(R.string.LagramLiquidGlassOpticsHeader)));
        items.add(PrecisionSliderCell.Factory.of(
                ID_REFRACT,
                LocaleController.getString(R.string.LagramLiquidGlassRefraction),
                0, 400, 5, LagramConfig.mbGlassRefractTenths, 110,
                LagramLiquidGlassActivity::formatTenthsDp,
                v -> {
                    if (v == LagramConfig.mbGlassRefractTenths) return;
                    LagramConfig.mbGlassRefractTenths = v;
                    onSliderUpdated(false);
                }
        ));
        items.add(PrecisionSliderCell.Factory.of(
                ID_EDGE_POWER,
                LocaleController.getString(R.string.LagramLiquidGlassEdgeCurve),
                10, 200, 1, LagramConfig.mbGlassEdgePowerTenths, 101,
                v -> String.format(Locale.US, "%.1f", v / 10f),
                v -> {
                    if (v == LagramConfig.mbGlassEdgePowerTenths) return;
                    LagramConfig.mbGlassEdgePowerTenths = v;
                    onSliderUpdated(false);
                }
        ));
        items.add(PrecisionSliderCell.Factory.of(
                ID_CHROMA,
                LocaleController.getString(R.string.LagramLiquidGlassChroma),
                0, 1000, 5, LagramConfig.mbGlassChromaMilli, 445,
                v -> trimZeros(String.format(Locale.US, "%.3f", v / 1000f)),
                v -> {
                    if (v == LagramConfig.mbGlassChromaMilli) return;
                    LagramConfig.mbGlassChromaMilli = v;
                    onSliderUpdated(false);
                }
        ));
        items.add(PrecisionSliderCell.Factory.of(
                ID_RIM,
                LocaleController.getString(R.string.LagramLiquidGlassRefractedLight),
                0, 300, 5, LagramConfig.mbGlassRimMilli, 65,
                v -> trimZeros(String.format(Locale.US, "%.3f", v / 1000f)),
                v -> {
                    if (v == LagramConfig.mbGlassRimMilli) return;
                    LagramConfig.mbGlassRimMilli = v;
                    onSliderUpdated(false);
                }
        ));
        items.add(PrecisionSliderCell.Factory.of(
                ID_THEME_TINT,
                LocaleController.getString(R.string.LagramLiquidGlassThemeTint),
                0, 100, 1, LagramConfig.mbGlassThemeTint, 100,
                v -> v + "%",
                v -> {
                    if (v == LagramConfig.mbGlassThemeTint) return;
                    LagramConfig.mbGlassThemeTint = v;
                    onSliderUpdated(false);
                }
        ));
        items.add(UItem.asShadow(null));

        // Border & specular reflections
        items.add(UItem.asHeader(LocaleController.getString(R.string.LagramLiquidGlassBorderHeader)));
        items.add(PrecisionSliderCell.Factory.of(
                ID_BORDER_WIDTH,
                LocaleController.getString(R.string.LagramLiquidGlassBorderWidth),
                0, 400, 5, LagramConfig.mbGlassBorderWidthCenti, 40,
                v -> trimZeros(String.format(Locale.US, "%.2f", v / 100f)) + "dp",
                v -> {
                    if (v == LagramConfig.mbGlassBorderWidthCenti) return;
                    LagramConfig.mbGlassBorderWidthCenti = v;
                    onSliderUpdated(false);
                }
        ));
        items.add(PrecisionSliderCell.Factory.of(
                ID_LIGHT_ALPHA,
                LocaleController.getString(R.string.LagramLiquidGlassBorderLight),
                0, 255, 1, LagramConfig.mbGlassLightAlpha, 136,
                String::valueOf,
                v -> {
                    if (v == LagramConfig.mbGlassLightAlpha) return;
                    LagramConfig.mbGlassLightAlpha = v;
                    onSliderUpdated(false);
                }
        ));
        items.add(PrecisionSliderCell.Factory.of(
                ID_SHADOW_ALPHA,
                LocaleController.getString(R.string.LagramLiquidGlassSideShadow),
                0, 255, 1, LagramConfig.mbGlassShadowAlpha, 0,
                String::valueOf,
                v -> {
                    if (v == LagramConfig.mbGlassShadowAlpha) return;
                    LagramConfig.mbGlassShadowAlpha = v;
                    onSliderUpdated(false);
                }
        ));
        items.add(PrecisionSliderCell.Factory.of(
                ID_FADE_WIDTH,
                LocaleController.getString(R.string.LagramLiquidGlassDiffusion),
                0, 120, 1, LagramConfig.mbGlassFadeWidthTenths, 0,
                LagramLiquidGlassActivity::formatTenthsDp,
                v -> {
                    if (v == LagramConfig.mbGlassFadeWidthTenths) return;
                    LagramConfig.mbGlassFadeWidthTenths = v;
                    onSliderUpdated(false);
                }
        ));
        items.add(PrecisionSliderCell.Factory.of(
                ID_FADE_OPACITY,
                LocaleController.getString(R.string.LagramLiquidGlassDiffuseOpacity),
                0, 100, 1, LagramConfig.mbGlassFadeOpacityCenti, 0,
                v -> trimZeros(String.format(Locale.US, "%.2f", v / 100f)),
                v -> {
                    if (v == LagramConfig.mbGlassFadeOpacityCenti) return;
                    LagramConfig.mbGlassFadeOpacityCenti = v;
                    onSliderUpdated(false);
                }
        ));
        items.add(PrecisionSliderCell.Factory.of(
                ID_CORNER_PCT,
                LocaleController.getString(R.string.LagramLiquidGlassCurvature),
                200, 500, 5, LagramConfig.mbGlassCornerPercent, 500,
                v -> trimZeros(String.format(Locale.US, "%.1f", v / 10f)) + "%",
                v -> {
                    if (v == LagramConfig.mbGlassCornerPercent) return;
                    LagramConfig.mbGlassCornerPercent = v;
                    onSliderUpdated(false);
                }
        ));
        items.add(UItem.asShadow(null));

        // Press interaction
        items.add(UItem.asHeader(LocaleController.getString(R.string.LagramLiquidGlassTouchHeader)));
        items.add(PrecisionSliderCell.Factory.of(
                ID_PRESS_LIGHT,
                LocaleController.getString(R.string.LagramLiquidGlassPressLight),
                0, 30, 1, LagramConfig.mbGlassPressHighlightCenti, 12,
                v -> trimZeros(String.format(Locale.US, "%.2f", v / 100f)),
                v -> {
                    if (v == LagramConfig.mbGlassPressHighlightCenti) return;
                    LagramConfig.mbGlassPressHighlightCenti = v;
                    onSliderUpdated(false);
                }
        ));
        items.add(PrecisionSliderCell.Factory.of(
                ID_PRESS_SCALE,
                LocaleController.getString(R.string.LagramLiquidGlassPressScale),
                100, 115, 1, LagramConfig.mbGlassPressScaleCenti, 106,
                v -> String.format(Locale.US, "%.2f×", v / 100f),
                v -> {
                    if (v == LagramConfig.mbGlassPressScaleCenti) return;
                    LagramConfig.mbGlassPressScaleCenti = v;
                    onSliderUpdated(false);
                }
        ));
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_ENABLED) {
            LagramConfig.toggleMbGlassEnabled();
            dirtyOnExit = true;
            if (listView != null && listView.adapter != null) {
                listView.adapter.update(true);
            }
            refreshPreview(true);
        } else if (item.id == ID_BLUR_ENABLED) {
            LagramConfig.toggleMbGlassBlurEnabled();
            dirtyOnExit = true;
            if (listView != null && listView.adapter != null) {
                listView.adapter.update(true);
            }
            refreshPreview(true);
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }

    private static String formatTenthsDp(int tenths) {
        return trimZeros(String.format(Locale.US, "%.1f", tenths / 10f)) + "dp";
    }

    private static String trimZeros(String s) {
        if (!s.contains(".")) return s;
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '0') end--;
        if (end > 0 && s.charAt(end - 1) == '.') end--;
        return s.substring(0, end);
    }

    // =============================================================================================
    // PrecisionSliderCell: Material 3 / Lagram slider with exact step & formatted live badge
    // =============================================================================================
    public interface ValueFormatter {
        String format(int rawValue);
    }

    public static class PrecisionSliderCell extends FrameLayout {
        private final Theme.ResourcesProvider resourcesProvider;
        private final TextView titleView;
        private final TextView valueBadgeView;
        private final TextView resetBadgeView;
        private final SeekBarView seekBarView;
        private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private int minValue;
        private int maxValue = 100;
        private int stepValue = 1;
        private int currentValue;
        private int defaultValue;
        private boolean needDivider;
        private ValueFormatter formatter;
        private Utilities.Callback<Integer> onChangeCallback;
        private boolean colorsSet;
        private int lastAccent, lastFill, lastGray;

        public PrecisionSliderCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setWillNotDraw(false);

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setSingleLine(true);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            addView(titleView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                    (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP, 20, 12, 120, 0));

            LinearLayout rightRow = new LinearLayout(context);
            rightRow.setOrientation(LinearLayout.HORIZONTAL);
            rightRow.setGravity(Gravity.CENTER_VERTICAL);
            addView(rightRow, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 26,
                    (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.TOP, 20, 10, 20, 0));

            resetBadgeView = new TextView(context);
            resetBadgeView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
            resetBadgeView.setTypeface(AndroidUtilities.bold());
            resetBadgeView.setText("↺");
            resetBadgeView.setGravity(Gravity.CENTER);
            resetBadgeView.setPadding(dp(7), dp(2), dp(7), dp(2));
            resetBadgeView.setOnClickListener(v -> {
                if (currentValue != defaultValue) {
                    AndroidUtilities.vibrate(v);
                    applyValue(defaultValue, true);
                }
            });
            rightRow.addView(resetBadgeView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 22, 0, 0, 6, 0));

            valueBadgeView = new TextView(context);
            valueBadgeView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            valueBadgeView.setTypeface(AndroidUtilities.bold());
            valueBadgeView.setGravity(Gravity.CENTER);
            valueBadgeView.setPadding(dp(9), dp(2), dp(9), dp(2));
            rightRow.addView(valueBadgeView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 22));

            seekBarView = new SeekBarView(context, true, resourcesProvider);
            seekBarView.setReportChanges(true);
            seekBarView.setDelegate(new SeekBarView.SeekBarViewDelegate() {
                @Override
                public void onSeekBarDrag(boolean stop, float progress) {
                    int raw = minValue + Math.round((progress * (maxValue - minValue)) / stepValue) * stepValue;
                    raw = Utilities.clamp(raw, maxValue, minValue);
                    if (raw != currentValue) {
                        currentValue = raw;
                        updateBadges();
                        if (onChangeCallback != null) {
                            onChangeCallback.run(currentValue);
                        }
                    }
                }

                @Override
                public void onSeekBarPressed(boolean pressed) {}
            });
            addView(seekBarView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 38, Gravity.TOP, 6, 36, 6, 0));
        }

        private void applyValue(int newVal, boolean notify) {
            currentValue = Utilities.clamp(newVal, maxValue, minValue);
            float progress = maxValue > minValue ? (currentValue - minValue) / (float) (maxValue - minValue) : 0f;
            seekBarView.setProgress(progress, true);
            updateBadges();
            if (notify && onChangeCallback != null) {
                onChangeCallback.run(currentValue);
            }
        }

        private void updateBadges() {
            int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider);
            int fill = ColorUtils.setAlphaComponent(accent, Theme.isCurrentThemeDark() ? 45 : 30);
            int gray = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider);
            valueBadgeView.setText(formatter != null ? formatter.format(currentValue) : String.valueOf(currentValue));
            if (!colorsSet || accent != lastAccent || fill != lastFill || gray != lastGray) {
                colorsSet = true;
                lastAccent = accent;
                lastFill = fill;
                lastGray = gray;
                valueBadgeView.setTextColor(accent);
                valueBadgeView.setBackground(Theme.createRoundRectDrawable(dp(11), fill));
                resetBadgeView.setTextColor(gray);
                resetBadgeView.setBackground(Theme.createRoundRectDrawable(dp(11), ColorUtils.setAlphaComponent(gray, 28)));
            }
            resetBadgeView.setVisibility(currentValue != defaultValue ? VISIBLE : GONE);
        }

        public void bind(Spec spec, boolean divider) {
            this.minValue = spec.min;
            this.maxValue = spec.max;
            this.stepValue = Math.max(1, spec.step);
            this.defaultValue = spec.defVal;
            this.currentValue = Utilities.clamp(spec.current, maxValue, minValue);
            this.formatter = spec.formatter;
            this.onChangeCallback = spec.callback;
            this.needDivider = divider;

            titleView.setText(spec.title);
            titleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
            float progress = maxValue > minValue ? (currentValue - minValue) / (float) (maxValue - minValue) : 0f;
            seekBarView.setProgress(progress, false);
            updateBadges();
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(
                    MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(dp(78), MeasureSpec.EXACTLY)
            );
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            if (needDivider) {
                dividerPaint.setColor(Theme.getColor(Theme.key_divider, resourcesProvider));
                canvas.drawLine(dp(20), getHeight() - 1, getWidth() - dp(20), getHeight() - 1, dividerPaint);
            }
        }

        static final class Spec {
            final CharSequence title;
            final int min, max, step, current, defVal;
            final ValueFormatter formatter;
            final Utilities.Callback<Integer> callback;

            Spec(CharSequence title, int min, int max, int step, int current, int defVal,
                 ValueFormatter formatter, Utilities.Callback<Integer> callback) {
                this.title = title;
                this.min = min;
                this.max = max;
                this.step = step;
                this.current = current;
                this.defVal = defVal;
                this.formatter = formatter;
                this.callback = callback;
            }
        }

        public static class Factory extends UItem.UItemFactory<PrecisionSliderCell> {
            static { setup(new Factory()); }

            @Override
            public PrecisionSliderCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new PrecisionSliderCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                if (item.object instanceof Spec) {
                    ((PrecisionSliderCell) view).bind((Spec) item.object, divider);
                }
            }

            public static UItem of(int id, CharSequence title, int min, int max, int step, int current, int defVal,
                                   ValueFormatter formatter, Utilities.Callback<Integer> callback) {
                UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                item.object = new Spec(title, min, max, step, current, defVal, formatter, callback);
                return item;
            }
        }
    }

    // =============================================================================================
    // LiveLiquidGlassPreviewCell: Real-code interactive Lagram chat + 1-pass AGSL Liquid Glass preview
    // =============================================================================================
    @SuppressLint("ViewConstructor")
    public static class LiveLiquidGlassPreviewCell extends FrameLayout {

        private static final int BACKDROP_SCALE = 2;

        private final Theme.ResourcesProvider resourcesProvider;
        private final Path clipPath = new Path();
        private final RectF cardBounds = new RectF();
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint photoPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fallbackGlassPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fallbackRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint subPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint menuPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        private final RectF backBallRect = new RectF();
        private final RectF headerPillRect = new RectF();
        private final RectF dotsBallRect = new RectF();
        private final RectF composerPillRect = new RectF();
        private final RectF micBallRect = new RectF();
        private final RectF menuCardRect = new RectF();
        private final RectF autoScrollChipRect = new RectF();
        private final RectF tmpRect = new RectF();

        private float scrollY = 0f;
        private float lastTouchY;
        private boolean draggingScroll;
        private boolean autoScrolling = true;
        private int pressedControl = -1; // 0=back, 1=header, 2=dots, 3=composer, 4=mic
        private float menuProgress = 0f;
        private boolean menuOpen = false;
        private final FloatValueHolder menuSpringHolder = new FloatValueHolder(0f);
        private final SpringAnimation menuSpring;

        @Nullable private Bitmap rawBackdrop;
        @Nullable private Bitmap blurredBackdrop;
        @Nullable private Canvas rawCanvas;
        @Nullable private BitmapShader backdropShader;
        private final Matrix backdropMatrix = new Matrix();
        private int cachedW = -1, cachedH = -1;
        private float lastRenderedScroll = Float.NaN;
        private int lastRenderedBlurKey = Integer.MIN_VALUE;
        private boolean lastRenderedDark;
        private boolean backdropDirty = true;

        @Nullable private Object agslRenderer; // PreviewAgslRenderer on API 33+

        private final Runnable autoScrollTick = new Runnable() {
            @Override
            public void run() {
                if (!autoScrolling || !isAttachedToWindow()) {
                    return;
                }
                if (!draggingScroll) {
                    scrollY += dpf2(0.55f);
                    if (scrollY > dp(340)) {
                        scrollY -= dp(340);
                    }
                    backdropDirty = true;
                    invalidate();
                }
                postOnAnimation(this);
            }
        };

        public LiveLiquidGlassPreviewCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setWillNotDraw(false);
            setClipChildren(true);

            textPaint.setTextSize(dp(13));
            textPaint.setTypeface(AndroidUtilities.bold());
            subPaint.setTextSize(dp(10.5f));
            menuPaint.setTextSize(dp(13));
            fallbackRimPaint.setStyle(Paint.Style.STROKE);
            iconPaint.setStyle(Paint.Style.STROKE);
            iconPaint.setStrokeCap(Paint.Cap.ROUND);
            iconPaint.setStrokeJoin(Paint.Join.ROUND);

            SpringForce force = new SpringForce(0f)
                    .setStiffness(340f)
                    .setDampingRatio(0.76f);
            menuSpring = new SpringAnimation(menuSpringHolder).setSpring(force);
            menuSpring.addUpdateListener((anim, value, velocity) -> {
                menuProgress = Math.max(0f, Math.min(1.08f, value / 1000f));
                invalidate();
            });
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (autoScrolling) {
                removeCallbacks(autoScrollTick);
                postOnAnimation(autoScrollTick);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            removeCallbacks(autoScrollTick);
            menuSpring.cancel();
        }

        public void refreshFromConfig(boolean blurChanged) {
            if (blurChanged) {
                backdropDirty = true;
            }
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(
                    MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(dp(268), MeasureSpec.EXACTLY)
            );
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            final int padH = dp(14);
            final int padV = dp(8);
            cardBounds.set(padH, padV, w - padH, h - padV);
            clipPath.rewind();
            clipPath.addRoundRect(cardBounds, dp(22), dp(22), Path.Direction.CW);

            final float topY = cardBounds.top + dp(12);
            final float pillH = dp(40);
            backBallRect.set(cardBounds.left + dp(10), topY, cardBounds.left + dp(10) + pillH, topY + pillH);
            dotsBallRect.set(cardBounds.right - dp(10) - pillH, topY, cardBounds.right - dp(10), topY + pillH);
            headerPillRect.set(backBallRect.right + dp(8), topY, dotsBallRect.left - dp(8), topY + pillH);

            final float botY = cardBounds.bottom - dp(12) - pillH;
            micBallRect.set(cardBounds.right - dp(10) - pillH, botY, cardBounds.right - dp(10), botY + pillH);
            composerPillRect.set(cardBounds.left + dp(10), botY, micBallRect.left - dp(8), botY + pillH);

            final float menuW = dp(164);
            final float menuH = dp(144);
            menuCardRect.set(dotsBallRect.right - menuW, dotsBallRect.bottom + dp(8), dotsBallRect.right, dotsBallRect.bottom + dp(8) + menuH);

            autoScrollChipRect.set(cardBounds.left + dp(12), headerPillRect.bottom + dp(8), cardBounds.left + dp(106), headerPillRect.bottom + dp(32));
            backdropDirty = true;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            final float x = event.getX();
            final float y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    lastTouchY = y;
                    draggingScroll = false;
                    pressedControl = hitTestControl(x, y);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dy = y - lastTouchY;
                    if (Math.abs(dy) > dp(4) || draggingScroll) {
                        draggingScroll = true;
                        pressedControl = -1;
                        scrollY -= dy;
                        while (scrollY < 0f) scrollY += dp(340);
                        while (scrollY > dp(340)) scrollY -= dp(340);
                        lastTouchY = y;
                        backdropDirty = true;
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    getParent().requestDisallowInterceptTouchEvent(false);
                    if (!draggingScroll && event.getActionMasked() == MotionEvent.ACTION_UP) {
                        if (dotsBallRect.contains(x, y)) {
                            toggleMenu();
                        } else if (autoScrollChipRect.contains(x, y)) {
                            autoScrolling = !autoScrolling;
                            removeCallbacks(autoScrollTick);
                            if (autoScrolling) postOnAnimation(autoScrollTick);
                            invalidate();
                        } else if (menuOpen && !menuCardRect.contains(x, y)) {
                            toggleMenu();
                        }
                    }
                    pressedControl = -1;
                    draggingScroll = false;
                    invalidate();
                    return true;
            }
            return super.onTouchEvent(event);
        }

        private int hitTestControl(float x, float y) {
            if (backBallRect.contains(x, y)) return 0;
            if (headerPillRect.contains(x, y)) return 1;
            if (dotsBallRect.contains(x, y)) return 2;
            if (composerPillRect.contains(x, y)) return 3;
            if (micBallRect.contains(x, y)) return 4;
            return -1;
        }

        private void toggleMenu() {
            menuOpen = !menuOpen;
            menuSpring.animateToFinalPosition(menuOpen ? 1000f : 0f);
        }

        private void ensureBackdrop(boolean isDark) {
            final int cw = Math.max(1, Math.round(cardBounds.width()));
            final int ch = Math.max(1, Math.round(cardBounds.height()));
            final int bw = Math.max(32, cw / BACKDROP_SCALE);
            final int bh = Math.max(32, ch / BACKDROP_SCALE);
            final int blurKey = LagramConfig.mbGlassBlurEnabled ? LagramConfig.mbGlassBlurTenths : 0;

            if (!backdropDirty && cachedW == bw && cachedH == bh
                    && lastRenderedDark == isDark
                    && lastRenderedBlurKey == blurKey
                    && Math.abs(lastRenderedScroll - scrollY) < 0.25f
                    && backdropShader != null) {
                return;
            }

            if (rawBackdrop == null || rawBackdrop.getWidth() != bw || rawBackdrop.getHeight() != bh) {
                rawBackdrop = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                blurredBackdrop = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                rawCanvas = new Canvas(rawBackdrop);
                cachedW = bw;
                cachedH = bh;
            }

            // Draw real scrollable Lagram chat scene into rawBackdrop (scaled 1/BACKDROP_SCALE)
            final Canvas c = rawCanvas;
            c.save();
            c.scale(1f / BACKDROP_SCALE, 1f / BACKDROP_SCALE);
            drawChatScene(c, cw, ch, isDark);
            c.restore();

            // Copy & blur into blurredBackdrop for the glass shader
            Canvas bc = new Canvas(blurredBackdrop);
            bc.drawBitmap(rawBackdrop, 0f, 0f, null);
            if (LagramConfig.mbGlassBlurEnabled && LagramConfig.mbGlassBlurTenths > 0) {
                int blurR = Math.max(1, Math.min(24, Math.round((LagramConfig.mbGlassBlurTenths / 10f) * AndroidUtilities.density / (BACKDROP_SCALE * 1.4f))));
                try {
                    Utilities.stackBlurBitmap(blurredBackdrop, blurR);
                } catch (Throwable ignore) {}
            }

            BitmapShader bs = new BitmapShader(blurredBackdrop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                bs.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            backdropMatrix.reset();
            backdropMatrix.setScale(BACKDROP_SCALE, BACKDROP_SCALE);
            backdropMatrix.postTranslate(cardBounds.left, cardBounds.top);
            bs.setLocalMatrix(backdropMatrix);
            backdropShader = bs;

            lastRenderedScroll = scrollY;
            lastRenderedBlurKey = blurKey;
            lastRenderedDark = isDark;
            backdropDirty = false;
        }

        private void drawChatScene(Canvas c, float w, float h, boolean isDark) {
            // Vivid Telegram-style wallpaper gradient so refraction & RGB chromatic dispersion shine clearly
            int[] wpColors = isDark
                    ? new int[]{0xFF0E1B2A, 0xFF1A2F44, 0xFF2B2246, 0xFF14353C}
                    : new int[]{0xFFD6E9FF, 0xFFE9DCFF, 0xFFFFE5D9, 0xFFD2F4EA};
            bgPaint.setShader(new LinearGradient(0, 0, w, h, wpColors, null, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, bgPaint);
            bgPaint.setShader(null);

            // Decorative colorful wallpaper bokeh orbs (makes refraction & chroma unmistakably visible)
            bubblePaint.setColor(isDark ? 0x5538BDF8 : 0x6638BDF8);
            c.drawCircle(w * 0.22f, ((dp(65) - scrollY * 0.4f) % h + h) % h, dp(52), bubblePaint);
            bubblePaint.setColor(isDark ? 0x55A855F7 : 0x55C084FC);
            c.drawCircle(w * 0.78f, ((dp(150) - scrollY * 0.35f) % h + h) % h, dp(60), bubblePaint);
            bubblePaint.setColor(isDark ? 0x4410B981 : 0x5534D399);
            c.drawCircle(w * 0.50f, ((dp(230) - scrollY * 0.5f) % h + h) % h, dp(48), bubblePaint);

            // Repeating scrollable chat bubbles + vibrant media card
            final float loopH = dp(340);
            for (int rep = -1; rep <= 1; rep++) {
                float baseY = rep * loopH - scrollY + dp(20);
                drawChatRow(c, w, baseY, isDark, false, "Mira cómo refracta el borde de cristal", "17:18", 0.74f);
                drawChatRow(c, w, baseY + dp(52), isDark, true, "Se ve increíble en píldoras y bolitas ✨", "17:19", 0.72f);

                // Vibrant mini media card
                float mediaTop = baseY + dp(104);
                tmpRect.set(dp(14), mediaTop, dp(14) + w * 0.58f, mediaTop + dp(74));
                photoPaint.setShader(new LinearGradient(tmpRect.left, tmpRect.top, tmpRect.right, tmpRect.bottom,
                        new int[]{0xFFFF6B6B, 0xFFFECA57, 0xFF48DBFB, 0xFF5F27CD}, null, Shader.TileMode.CLAMP));
                c.drawRoundRect(tmpRect, dp(16), dp(16), photoPaint);
                photoPaint.setShader(null);

                drawChatRow(c, w, baseY + dp(190), isDark, true, "Toca los 3 puntos arriba para ver fusión", "17:20", 0.76f);
                drawChatRow(c, w, baseY + dp(242), isDark, false, "1 sola pasada AGSL a 120 fps 🚀", "17:21", 0.66f);
            }
        }

        private void drawChatRow(Canvas c, float w, float y, boolean isDark, boolean out, String msg, String time, float widthFrac) {
            float bw = w * widthFrac;
            float bh = dp(40);
            float left = out ? (w - dp(12) - bw) : dp(12);
            tmpRect.set(left, y, left + bw, y + bh);
            bubblePaint.setColor(out
                    ? (isDark ? 0xFF2B5278 : 0xFFDCF8C6)
                    : (isDark ? 0xFF1E2936 : 0xFFFFFFFF));
            c.drawRoundRect(tmpRect, dp(16), dp(16), bubblePaint);

            textPaint.setColor(isDark ? 0xFFF1F5F9 : 0xFF0F172A);
            textPaint.setTextSize(dp(11.5f));
            textPaint.setTypeface(null);
            c.drawText(msg, left + dp(12), y + dp(20), textPaint);
            subPaint.setColor(isDark ? 0x99CBD5E1 : 0x99475569);
            c.drawText(time, tmpRect.right - dp(34), y + dp(33), subPaint);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            if (cardBounds.isEmpty()) return;

            final boolean isDark = Theme.isCurrentThemeDark();
            ensureBackdrop(isDark);

            canvas.save();
            canvas.clipPath(clipPath);

            // 1. Crisp chat scene background
            if (rawBackdrop != null) {
                canvas.drawBitmap(rawBackdrop, null, cardBounds, null);
            }

            // 2. Draw all glass pills & balls with live MB Liquid Glass AGSL shader
            drawGlassShape(canvas, backBallRect, pressedControl == 0, isDark, 0f, null, 1f);
            drawGlassShape(canvas, headerPillRect, pressedControl == 1, isDark, 0f, null, 1f);
            if (menuProgress <= 0.01f) {
                drawGlassShape(canvas, dotsBallRect, pressedControl == 2, isDark, 0f, null, 1f);
            } else {
                // Fused liquid metaball between 3-dot ball and expanding option card!
                float p = Math.max(0f, Math.min(1f, menuProgress));
                float curW = AndroidUtilities.lerp(dotsBallRect.width(), menuCardRect.width(), p);
                float curH = AndroidUtilities.lerp(dotsBallRect.height(), menuCardRect.height(), p);
                float curR = dotsBallRect.right;
                float curT = AndroidUtilities.lerp(dotsBallRect.top, menuCardRect.top, p);
                tmpRect.set(curR - curW, curT, curR, curT + curH);
                float kMeta = (float) Math.sin(p * Math.PI) * dp(18);
                drawGlassShape(canvas, tmpRect, pressedControl == 2, isDark, kMeta, dotsBallRect, Math.min(1f, p * 2.5f + 0.35f));
            }
            drawGlassShape(canvas, composerPillRect, pressedControl == 3, isDark, 0f, null, 1f);
            drawGlassShape(canvas, micBallRect, pressedControl == 4, isDark, 0f, null, 1f);

            // 3. Draw crisp Lagram icons & labels on top of the glass
            final int fg = isDark ? 0xFFF8FAFC : 0xFF0F172A;
            final int fgSub = isDark ? 0xB3E2E8F0 : 0x99334155;

            // Back arrow in backBallRect
            iconPaint.setColor(fg);
            iconPaint.setStrokeWidth(dpf2(2f));
            float bcx = backBallRect.centerX(), bcy = backBallRect.centerY();
            canvas.drawLine(bcx + dp(4), bcy, bcx - dp(5), bcy, iconPaint);
            canvas.drawLine(bcx - dp(5), bcy, bcx - dp(1), bcy - dp(4), iconPaint);
            canvas.drawLine(bcx - dp(5), bcy, bcx - dp(1), bcy + dp(4), iconPaint);

            // Header avatar + title
            bubblePaint.setColor(0xFF38BDF8);
            canvas.drawCircle(headerPillRect.left + dp(20), headerPillRect.centerY(), dp(13), bubblePaint);
            textPaint.setTypeface(AndroidUtilities.bold());
            textPaint.setTextSize(dp(12.5f));
            textPaint.setColor(Color.WHITE);
            canvas.drawText("L", headerPillRect.left + dp(16.5f), headerPillRect.centerY() + dp(4.5f), textPaint);
            textPaint.setColor(fg);
            canvas.drawText("Lagram Chat", headerPillRect.left + dp(40), headerPillRect.centerY() - dp(1), textPaint);
            subPaint.setColor(fgSub);
            canvas.drawText("en línea", headerPillRect.left + dp(40), headerPillRect.centerY() + dp(11), subPaint);

            // 3-dots in dotsBallRect
            bubblePaint.setColor(fg);
            float dcx = dotsBallRect.centerX(), dcy = dotsBallRect.centerY();
            canvas.drawCircle(dcx, dcy - dp(5), dpf2(1.8f), bubblePaint);
            canvas.drawCircle(dcx, dcy, dpf2(1.8f), bubblePaint);
            canvas.drawCircle(dcx, dcy + dp(5), dpf2(1.8f), bubblePaint);

            // Composer placeholder + mic icon
            subPaint.setColor(fgSub);
            subPaint.setTextSize(dp(12));
            canvas.drawText("Mensaje", composerPillRect.left + dp(16), composerPillRect.centerY() + dp(4), subPaint);
            subPaint.setTextSize(dp(10.5f));

            float mcx = micBallRect.centerX(), mcy = micBallRect.centerY();
            iconPaint.setColor(fg);
            canvas.drawRoundRect(mcx - dp(3), mcy - dp(7), mcx + dp(3), mcy + dp(1), dp(3), dp(3), iconPaint);
            canvas.drawArc(mcx - dp(6), mcy - dp(4), mcx + dp(6), mcy + dp(5), 0, 180, false, iconPaint);
            canvas.drawLine(mcx, mcy + dp(5), mcx, mcy + dp(8), iconPaint);

            // Menu option items when open
            if (menuProgress > 0.35f) {
                int ma = Math.round(Math.min(1f, (menuProgress - 0.35f) / 0.55f) * 255);
                menuPaint.setColor(ColorUtils.setAlphaComponent(fg, ma));
                String[] opts = new String[]{"Buscar", "Silenciar", "Fondo", "Vaciar chat"};
                float itemH = menuCardRect.height() / opts.length;
                for (int i = 0; i < opts.length; i++) {
                    canvas.drawText(opts[i], menuCardRect.left + dp(16), menuCardRect.top + itemH * (i + 0.65f), menuPaint);
                }
            }

            // Auto-scroll chip toggle
            bubblePaint.setColor(isDark ? 0x99111827 : 0xCCFFFFFF);
            canvas.drawRoundRect(autoScrollChipRect, dp(12), dp(12), bubblePaint);
            subPaint.setColor(isDark ? 0xFFF8FAFC : 0xFF0F172A);
            canvas.drawText(autoScrolling ? "❚❚ Scroll" : "▶ Scroll", autoScrollChipRect.left + dp(12), autoScrollChipRect.centerY() + dp(3.5f), subPaint);

            canvas.restore();
        }

        private void drawGlassShape(Canvas canvas, RectF rect, boolean pressed, boolean isDark,
                                    float kMeta, @Nullable RectF fusedBall, float alpha) {
            float scale = pressed ? (LagramConfig.mbGlassPressScaleCenti / 100f) : 1f;
            float pressLight = pressed ? (LagramConfig.mbGlassPressHighlightCenti / 100f) : 0f;

            canvas.save();
            if (scale != 1f) {
                canvas.scale(scale, scale, rect.centerX(), rect.centerY());
            }

            float minDim = Math.min(rect.width(), rect.height());
            float cornerPct = LagramConfig.mbGlassCornerPercent / 1000f; // 0.20..0.50
            float radius = fusedBall != null ? Math.min(dp(20), minDim * cornerPct) : minDim * cornerPct;

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backdropShader != null) {
                drawAgslApi33(canvas, rect, radius, isDark, pressLight, kMeta, fusedBall, alpha);
            } else {
                fallbackGlassPaint.setColor(isDark ? 0x77161B22 : 0xAAFFFFFF);
                canvas.drawRoundRect(rect, radius, radius, fallbackGlassPaint);
                fallbackRimPaint.setStrokeWidth(Math.max(1f, dpf2(LagramConfig.mbGlassBorderWidthCenti / 100f)));
                fallbackRimPaint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, LagramConfig.mbGlassLightAlpha));
                canvas.drawRoundRect(rect, radius, radius, fallbackRimPaint);
            }
            canvas.restore();
        }

        @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
        private void drawAgslApi33(Canvas canvas, RectF rect, float radius, boolean isDark,
                                   float pressLight, float kMeta, @Nullable RectF fusedBall, float alpha) {
            if (agslRenderer == null) {
                try {
                    agslRenderer = new PreviewAgslRenderer();
                } catch (Throwable ignore) {
                    return;
                }
            }
            PreviewAgslRenderer r = (PreviewAgslRenderer) agslRenderer;
            float pad = dp(10);
            float bx = fusedBall != null ? fusedBall.centerX() : rect.centerX();
            float by = fusedBall != null ? fusedBall.centerY() : rect.centerY();
            float br = fusedBall != null ? (fusedBall.width() * 0.5f) : 1f;
            float drawL = Math.min(rect.left, fusedBall != null ? fusedBall.left : rect.left) - pad;
            float drawT = Math.min(rect.top, fusedBall != null ? fusedBall.top : rect.top) - pad;
            float drawR = Math.max(rect.right, fusedBall != null ? fusedBall.right : rect.right) + pad;
            float drawB = Math.max(rect.bottom, fusedBall != null ? fusedBall.bottom : rect.bottom) + pad;
            r.draw(canvas, drawL, drawT, drawR, drawB,
                    rect.centerX(), rect.centerY(), rect.width() * 0.5f, rect.height() * 0.5f,
                    bx, by, br, radius, kMeta, pressLight, alpha, isDark, backdropShader);
        }

        @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
        private static final class PreviewAgslRenderer {
            private static final String AGSL =
                    "uniform shader uBg;\n" +
                    "uniform float4 uCard;\n" +
                    "uniform float4 uBtn;\n" +
                    "uniform float4 uMeta;\n" +   // kMeta, press, alpha, isDark
                    "uniform float4 uMbA;\n" +    // strengthPx, edgePower, chroma, rimIntensity
                    "uniform float4 uMbB;\n" +    // lineWidthPx, lightAlpha, shadowAlpha, fadeWidthPx
                    "uniform float4 uMbC;\n" +    // fadeOpacity, themeTint, densityPx, liquidEnabled
                    "float sdBox(float2 p, float2 c, float2 b, float r) {\n" +
                    "    float2 q = abs(p - c) - b + float2(r);\n" +
                    "    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n" +
                    "}\n" +
                    "float smin(float a, float b, float k) {\n" +
                    "    if (k <= 0.001) return min(a, b);\n" +
                    "    float ke = k * 1.45;\n" +
                    "    float h = max(ke - abs(a - b), 0.0) / ke;\n" +
                    "    return min(a, b) - h * h * h * ke * (1.0 / 6.0);\n" +
                    "}\n" +
                    "float mapD(float2 p) {\n" +
                    "    float dC = sdBox(p, uCard.xy, uCard.zw, uBtn.w);\n" +
                    "    if (uMeta.x <= 0.001) return dC;\n" +
                    "    float dB = length(p - uBtn.xy) - uBtn.z;\n" +
                    "    return smin(dC, dB, uMeta.x);\n" +
                    "}\n" +
                    "half4 overP(half4 s, half4 d) { return s + d * (1.0 - s.a); }\n" +
                    "half4 main(float2 p) {\n" +
                    "    float d = mapD(p);\n" +
                    "    float cov = clamp(0.5 - d, 0.0, 1.0);\n" +
                    "    if (cov <= 0.001) {\n" +
                    "        if (d > 14.0) return half4(0.0);\n" +
                    "        float ds = max(0.0, mapD(p - float2(0.0, 3.0)));\n" +
                    "        float sa = exp(-(ds * ds) / 36.0) * (uMeta.w > 0.5 ? 0.30 : 0.12) * uMeta.z;\n" +
                    "        return half4(0.0, 0.0, 0.0, half(sa));\n" +
                    "    }\n" +
                    "    float depth = max(0.0, -d);\n" +
                    "    float r = max(2.0, min(uBtn.w, min(uCard.z, uCard.w)));\n" +
                    "    float edge = clamp(1.0 - depth / r, 0.0, 1.0);\n" +
                    "    float2 grad = float2(mapD(p + float2(1.0, 0.0)) - d, mapD(p + float2(0.0, 1.0)) - d);\n" +
                    "    float2 n = normalize(grad + float2(1e-5));\n" +
                    "    half3 rgb;\n" +
                    "    if (uMbC.w > 0.5) {\n" +
                    "        float bend = pow(edge, max(1.0, uMbA.y)) * uMbA.x;\n" +
                    "        float2 uv = p - n * bend;\n" +
                    "        float chroma = uMbA.z;\n" +
                    "        if (chroma > 0.0005 && bend > 0.05) {\n" +
                    "            float2 fringe = n * (bend * chroma);\n" +
                    "            rgb.r = uBg.eval(uv + fringe).r;\n" +
                    "            rgb.g = uBg.eval(uv).g;\n" +
                    "            rgb.b = uBg.eval(uv - fringe).b;\n" +
                    "        } else {\n" +
                    "            rgb = uBg.eval(uv).rgb;\n" +
                    "        }\n" +
                    "        float rim = pow(edge, 18.0) * uMbA.w;\n" +
                    "        rgb = clamp(rgb * half(1.0 - rim * n.x * n.x) + half3(rim * n.y * n.y), half3(0.0), half3(1.0));\n" +
                    "    } else {\n" +
                    "        rgb = uBg.eval(p).rgb;\n" +
                    "    }\n" +
                    "    float tintF = uMbC.y;\n" +
                    "    if (tintF > 0.001) {\n" +
                    "        float3 tC = (uMeta.w > 0.5) ? float3(0.17, 0.17, 0.18) : float3(0.95, 0.96, 0.92);\n" +
                    "        float tA = ((uMeta.w > 0.5) ? 0.24 : 0.34) * tintF;\n" +
                    "        rgb = half3(float3(rgb) * (1.0 - tA) + tC * tA);\n" +
                    "    }\n" +
                    "    float refrW = (uMbC.w > 0.5 && uMbB.y > 0.001) ? uMbB.x * 2.0 : 0.0;\n" +
                    "    if (refrW > 0.0 && depth < refrW) {\n" +
                    "        float refl = (1.0 - smoothstep(0.0, refrW, depth)) * pow(abs(n.y), 1.4);\n" +
                    "        float peak = float(max(rgb.r, max(rgb.g, rgb.b)));\n" +
                    "        float gain = peak > 0.0001 ? min(3.0, 1.0 / peak) : 1.0;\n" +
                    "        float3 raised = max(float3(rgb) * gain, float3(0.22 * (1.0 - smoothstep(0.0, 0.08, peak))));\n" +
                    "        rgb = half3(mix(float3(rgb), raised, refl));\n" +
                    "    }\n" +
                    "    float contactA = 0.05 * (1.0 - smoothstep(0.0, max(0.5, uMbC.z), depth));\n" +
                    "    half4 outCol = overP(half4(0.0, 0.0, 0.0, half(contactA)), half4(rgb, 1.0));\n" +
                    "    if (uMeta.y > 0.001) {\n" +
                    "        outCol = overP(half4(half3(uMeta.y), half(uMeta.y)), outCol);\n" +
                    "    }\n" +
                    "    float lineW = uMbB.x;\n" +
                    "    float fadeW = uMbB.w;\n" +
                    "    if (lineW > 0.001 || fadeW > 0.001) {\n" +
                    "        float vertical = pow(abs(n.y), 1.4);\n" +
                    "        float cW = lineW * mix(1.15, 0.8, vertical);\n" +
                    "        float line = cW > 0.0 ? (1.0 - smoothstep(cW * 0.25, cW + 0.5, depth)) : 0.0;\n" +
                    "        float fade = fadeW > 0.0 ? exp(-depth / max(max(fadeW, lineW * 1.8), 0.001)) * max(uMbC.x, lineW > 0.0 ? 0.12 : 0.0) : 0.0;\n" +
                    "        float off = max(0.2, lineW * 0.15);\n" +
                    "        float aa = max(1.2, abs(n.x) + abs(n.y));\n" +
                    "        float rEnd = off + lineW * 1.15;\n" +
                    "        float refl = lineW > 0.0 ? (clamp((-d - off) / aa + 0.5, 0.0, 1.0) - clamp((-d - rEnd) / aa + 0.5, 0.0, 1.0)) : 0.0;\n" +
                    "        float shA = clamp(uMbB.z * line * mix(0.12, 1.0, pow(abs(n.x), 1.4)), 0.0, 1.0);\n" +
                    "        float liA = clamp((uMbB.y * refl + fade * uMbB.y) * vertical, 0.0, 1.0);\n" +
                    "        if (shA > 0.001) outCol = overP(half4(0.0, 0.0, 0.0, half(shA)), outCol);\n" +
                    "        if (liA > 0.001) outCol = overP(half4(half3(liA), half(liA)), outCol);\n" +
                    "    }\n" +
                    "    float outA = cov * uMeta.z;\n" +
                    "    return half4(outCol.rgb * half(outA), half(outA));\n" +
                    "}\n";

            private final RuntimeShader shader = new RuntimeShader(AGSL);
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private BitmapShader lastBg;

            PreviewAgslRenderer() {
                paint.setShader(shader);
            }

            void draw(Canvas canvas, float l, float t, float r, float b,
                      float cx, float cy, float hx, float hy,
                      float bx, float by, float br, float radius,
                      float kMeta, float press, float alpha, boolean isDark,
                      BitmapShader bg) {
                if (bg != lastBg) {
                    shader.setInputShader("uBg", bg);
                    lastBg = bg;
                }
                shader.setFloatUniform("uCard", cx, cy, Math.max(1f, hx), Math.max(1f, hy));
                shader.setFloatUniform("uBtn", bx, by, Math.max(1f, br), Math.max(1f, radius));
                shader.setFloatUniform("uMeta", kMeta, press, alpha, isDark ? 1f : 0f);
                shader.setFloatUniform("uMbA",
                        dpf2(LagramConfig.mbGlassRefractTenths / 10f),
                        Math.max(1f, LagramConfig.mbGlassEdgePowerTenths / 10f),
                        LagramConfig.mbGlassChromaMilli / 1000f,
                        LagramConfig.mbGlassRimMilli / 1000f);
                shader.setFloatUniform("uMbB",
                        dpf2(LagramConfig.mbGlassBorderWidthCenti / 100f),
                        LagramConfig.mbGlassLightAlpha / 255f,
                        LagramConfig.mbGlassShadowAlpha / 255f,
                        dpf2(LagramConfig.mbGlassFadeWidthTenths / 10f));
                shader.setFloatUniform("uMbC",
                        LagramConfig.mbGlassFadeOpacityCenti / 100f,
                        LagramConfig.mbGlassThemeTint / 100f,
                        dpf2(1f),
                        LagramConfig.mbGlassEnabled ? 1f : 0f);
                canvas.drawRect(l, t, r, b, paint);
            }
        }

        public static class Factory extends UItem.UItemFactory<LiveLiquidGlassPreviewCell> {
            static { setup(new Factory()); }

            @Override
            public LiveLiquidGlassPreviewCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new LiveLiquidGlassPreviewCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                ((LiveLiquidGlassPreviewCell) view).refreshFromConfig(true);
            }

            public static UItem of(int id) {
                UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                return item;
            }
        }
    }
}
