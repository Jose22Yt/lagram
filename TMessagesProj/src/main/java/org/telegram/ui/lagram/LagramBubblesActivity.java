package org.telegram.ui.lagram;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramBubbleMetrics;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

/**
 * Clean Gemini-style Bubbles & Glass customizer:
 * - Compact real 2-bubble ChatMessageCell live preview (tap to toggle Sent / Read ticks)
 * - Full-width CompactDropdownCell selectors for Style preset & Read indicator (tick style)
 * - Inline Opacity & Radius sliders + clean grouped UItem.asCheck switches
 */
public class LagramBubblesActivity extends LagramUniversalSettingsFragment {
    private static final int PREVIEW = 1;
    private static final int PRESET_DROP = 2;
    private static final int TICK_DROP = 3;
    private static final int ALPHA = 4;
    private static final int RADIUS = 5;
    private static final int GLASS = 6;
    private static final int BORDER = 7;
    private static final int TAILS = 8;
    private static final int EDGE_BLUR = 9;
    private static final int GLASS_STYLE_DROP = 10;

    private static final String[] TICK_OPTIONS = new String[]{
            "Por defecto",
            "Fluido",
            "Cristalino"
    };

    private UItem alphaItem, radiusItem;
    private boolean pendingAlphaSave;
    private boolean pendingRadiusSave;
    private boolean bubbleVisualDirty;
    private final Runnable flushSliderPrefsRunnable = this::flushPendingSliderPrefs;

    private void scheduleSliderPrefsFlush() {
        AndroidUtilities.cancelRunOnUIThread(flushSliderPrefsRunnable);
        AndroidUtilities.runOnUIThread(flushSliderPrefsRunnable, 150);
    }

    private void flushPendingSliderPrefs() {
        AndroidUtilities.cancelRunOnUIThread(flushSliderPrefsRunnable);
        if (pendingAlphaSave) {
            pendingAlphaSave = false;
            LagramConfig.setGlassMessagesAlpha(LagramConfig.glassMessagesAlpha);
        }
        if (pendingRadiusSave) {
            pendingRadiusSave = false;
            MessagesController.getGlobalMainSettings().edit().putInt("bubbleRadius", SharedConfig.bubbleRadius).apply();
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        flushPendingSliderPrefs();
        if (bubbleVisualDirty) {
            bubbleVisualDirty = false;
            LagramConfig.liquidGlassTuningVersion++;
        }
    }

    @Override
    public void onFragmentDestroy() {
        flushPendingSliderPrefs();
        super.onFragmentDestroy();
    }

    @Override
    protected CharSequence getTitle() {
        return text(R.string.LagramBubbleGlassTitle);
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
        org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.clearCache();
        if (listView != null && listView.adapter != null) listView.adapter.update(true);
        refreshPreview(true);
    }

    private String text(int key) {
        // Client localization keys are not necessarily Android Resources table entries.
        return LocaleController.getString(key);
    }

    private void refreshPreview(boolean geometryChanged) {
        if (alphaItem != null) alphaItem.intValue = LagramConfig.glassMessagesAlpha;
        if (radiusItem != null) radiusItem.intValue = SharedConfig.bubbleRadius;
        if (listView == null) return;
        for (int i = 0; i < listView.getChildCount(); i++) {
            View child = listView.getChildAt(i);
            if (child instanceof LagramSettingsComponents.RealChatMessagesPreviewCell) {
                var preview = (LagramSettingsComponents.RealChatMessagesPreviewCell) child;
                if (geometryChanged) preview.refreshPreview();
                else preview.refreshBubbleEffect();
            }
        }
    }

    private void notifyBubbleVisualChanged(boolean geometryChanged, boolean updateAdapter) {
        bubbleVisualDirty = true;
        if (updateAdapter && listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
        refreshPreview(geometryChanged);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        LagramConfig.ensureLoaded();

        // 1. Compact live 2-bubble real preview
        items.add(UItem.asHeader("Vista previa en vivo"));
        items.add(LagramSettingsComponents.RealChatMessagesPreviewCell.Factory.of(
                PREVIEW, LagramSettingsComponents.RealChatMessagesPreviewCell.MODE_BUBBLES_AND_GLASS));
        items.add(UItem.asShadow(null));

        // 2. Estilo y acabado (Gemini CompactDropdownCells + Inline Sliders)
        items.add(UItem.asHeader("Estilo y acabado"));
        int activePreset = LagramConfig.getBubbleGlassPreset();
        String[] presetOptions = activePreset >= 0
                ? new String[]{
                        "Liquid Glass",
                        text(R.string.LagramBubbleGlassClear),
                        text(R.string.LagramBubbleGlassSolid),
                        text(R.string.LagramBubbleGlassCompact),
                        text(R.string.LagramBubbleGlassHaloTop),
                        text(R.string.LagramBubbleGlassIos27)
                }
                : new String[]{
                        "Liquid Glass",
                        text(R.string.LagramBubbleGlassClear),
                        text(R.string.LagramBubbleGlassSolid),
                        text(R.string.LagramBubbleGlassCompact),
                        text(R.string.LagramBubbleGlassHaloTop),
                        text(R.string.LagramBubbleGlassIos27),
                        "Personalizado"
                };
        int selectedPresetIdx = activePreset >= 0 ? activePreset : presetOptions.length - 1;

        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                PRESET_DROP,
                R.drawable.msg_theme,
                "Estilo",
                presetOptions,
                selectedPresetIdx,
                which -> {
                    if (which >= 0 && which <= 5 && LagramConfig.applyBubbleGlassPreset(which)) {
                        notifyBubbleVisualChanged(true, true);
                    }
                }
        ));

        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                TICK_DROP,
                R.drawable.msg_check_s,
                "Indicador de lectura",
                TICK_OPTIONS,
                Math.max(0, Math.min(TICK_OPTIONS.length - 1, LagramConfig.messageTickStyle)),
                which -> {
                    LagramConfig.setMessageTickStyle(which);
                    notifyBubbleVisualChanged(false, false);
                    getNotificationCenter().postNotificationName(org.telegram.messenger.NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_READ_DIALOG_MESSAGE);
                }
        ));

        alphaItem = null;
        if (LagramConfig.glassMessages) {
            alphaItem = LagramSettingsComponents.InlineSliderCell.Factory.of(
                    ALPHA,
                    text(R.string.LagramBubbleGlassOpacity),
                    20, 100, LagramConfig.glassMessagesAlpha, 75, "%",
                    value -> {
                        if (value == LagramConfig.glassMessagesAlpha) return;
                        int prevPreset = LagramConfig.getBubbleGlassPreset();
                        LagramConfig.glassMessagesAlpha = Math.max(20, Math.min(100, value));
                        pendingAlphaSave = true;
                        bubbleVisualDirty = true;
                        scheduleSliderPrefsFlush();
                        refreshPreview(false);
                        if (LagramConfig.getBubbleGlassPreset() != prevPreset
                                && listView != null && listView.adapter != null) {
                            listView.adapter.update(false);
                        }
                    }
            );
            items.add(alphaItem);
        }

        radiusItem = LagramSettingsComponents.InlineSliderCell.Factory.of(
                RADIUS,
                text(R.string.LagramBubbleGlassRadius),
                0, 17, SharedConfig.bubbleRadius, LagramBubbleMetrics.CORNER_RADIUS, "dp",
                value -> {
                    if (value == SharedConfig.bubbleRadius) return;
                    SharedConfig.bubbleRadius = value;
                    pendingRadiusSave = true;
                    bubbleVisualDirty = true;
                    scheduleSliderPrefsFlush();
                    refreshPreview(true);
                }
        );
        items.add(radiusItem);
        items.add(UItem.asShadow(null));

        // 3. Opciones de burbuja (clean Gemini UItem.asCheck switches)
        items.add(UItem.asHeader("Opciones de burbuja"));
        items.add(UItem.asCheck(GLASS, "Efecto Glass en burbujas").setChecked(LagramConfig.glassMessages));
        if (LagramConfig.glassMessages) {
            items.add(UItem.asCheck(BORDER, "Borde brillante especular").setChecked(LagramConfig.glassMessagesBorder));
            int styleIdx = LagramConfig.glassMessagesStyle == LagramConfig.BUBBLE_GLASS_STYLE_IOS27_WALLPAPER ? 2
                    : LagramConfig.glassMessagesStyle == LagramConfig.BUBBLE_GLASS_STYLE_HALO_TOP ? 1 : 0;
            items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                    GLASS_STYLE_DROP,
                    R.drawable.msg_theme,
                    text(R.string.LagramBubbleGlassControls),
                    new String[]{
                            text(R.string.LagramBubbleGlassBorderClassic),
                            text(R.string.LagramBubbleGlassHaloTop),
                            text(R.string.LagramBubbleGlassIos27)
                    },
                    styleIdx,
                    which -> {
                        int target = which == 2 ? LagramConfig.BUBBLE_GLASS_STYLE_IOS27_WALLPAPER
                                : which == 1 ? LagramConfig.BUBBLE_GLASS_STYLE_HALO_TOP
                                : LagramConfig.BUBBLE_GLASS_STYLE_CLASSIC;
                        if (target == LagramConfig.glassMessagesStyle) return;
                        LagramConfig.setGlassMessagesStyle(target);
                        notifyBubbleVisualChanged(false, true);
                    }
            ));
        }
        items.add(UItem.asCheck(TAILS, "Colas de burbuja").setChecked(LagramConfig.showBubbleTails));
        items.add(UItem.asCheck(EDGE_BLUR, "Glass en barras del chat").setChecked(LagramConfig.chatEdgeBlur));
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case GLASS:
                LagramConfig.toggleGlassMessages();
                break;
            case BORDER:
                LagramConfig.toggleGlassMessagesBorder();
                break;
            case TAILS:
                LagramConfig.toggleShowBubbleTails();
                break;
            case EDGE_BLUR:
                LagramConfig.toggleChatEdgeBlur();
                break;
            default:
                return;
        }
        notifyBubbleVisualChanged(item.id == TAILS, true);
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
