package org.telegram.ui.lagram;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LagramBubbleMetrics;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

/** Glass finishes over the real compact-bubble renderer, sharing Telegram's original radius preference. */
public class LagramBubblesActivity extends UniversalFragment {
    private static final int PREVIEW = 1, PRESETS = 2, GLASS = 3, ALPHA = 4,
            BORDER = 5, TAILS = 6, RADIUS = 7, EDGE_BLUR = 8;
    private UItem presetsItem, alphaItem, radiusItem;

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
        if (listView != null && listView.adapter != null) listView.adapter.update(true);
        refreshPreview(true);
    }

    private String text(int key) {
        // Client localization keys are not necessarily Android Resources table entries.
        return LocaleController.getString(key);
    }

    private void refreshPreview(boolean geometryChanged) {
        if (presetsItem != null) {
            presetsItem.intValue = LagramConfig.getBubbleGlassPreset();
            presetsItem.textValue = String.valueOf(presetsItem.intValue);
        }
        if (alphaItem != null) alphaItem.intValue = LagramConfig.glassMessagesAlpha;
        if (radiusItem != null) radiusItem.intValue = SharedConfig.bubbleRadius;
        if (listView == null) return;
        for (int i = 0; i < listView.getChildCount(); i++) {
            View child = listView.getChildAt(i);
            if (child instanceof LagramSettingsComponents.RealChatMessagesPreviewCell) {
                var preview = (LagramSettingsComponents.RealChatMessagesPreviewCell) child;
                if (geometryChanged) preview.refreshPreview();
                else preview.refreshBubbleEffect();
            } else if (child instanceof LagramSettingsComponents.PresetCarouselCell) {
                ((LagramSettingsComponents.PresetCarouselCell) child).setSelectedIndex(LagramConfig.getBubbleGlassPreset());
            }
        }
    }

    private void applyPreset(int index) {
        if (!LagramConfig.applyBubbleGlassPreset(index)) return;
        if (listView != null && listView.adapter != null) listView.adapter.update(true);
        refreshPreview(false);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        LagramConfig.ensureLoaded();
        items.add(UItem.asHeader(text(R.string.LagramBubbleGlassPreview)));
        items.add(LagramSettingsComponents.RealChatMessagesPreviewCell.Factory.of(
                PREVIEW, LagramSettingsComponents.RealChatMessagesPreviewCell.MODE_BUBBLES_AND_GLASS));
        items.add(UItem.asShadow(text(R.string.LagramBubbleGlassLiveInfo)));

        items.add(UItem.asHeader(text(R.string.LagramBubbleGlassStyles)));
        presetsItem = LagramSettingsComponents.PresetCarouselCell.Factory.of(PRESETS,
                new String[]{"Liquid Glass", text(R.string.LagramBubbleGlassClear),
                        text(R.string.LagramBubbleGlassSolid), text(R.string.LagramBubbleGlassCompact)},
                new String[]{text(R.string.LagramBubbleGlassLiquidDesc), text(R.string.LagramBubbleGlassClearDesc),
                        text(R.string.LagramBubbleGlassSolidDesc), text(R.string.LagramBubbleGlassCompactDesc)},
                LagramConfig.getBubbleGlassPreset(), this::applyPreset);
        items.add(presetsItem);
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(text(R.string.LagramBubbleGlassControls)));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(GLASS, R.drawable.msg_theme,
                text(R.string.LagramBubbleGlassGlassSwitch), text(R.string.LagramGlassMessages), LagramConfig.glassMessages));
        alphaItem = null;
        if (LagramConfig.glassMessages) {
            alphaItem = LagramSettingsComponents.InlineSliderCell.Factory.of(ALPHA,
                    text(R.string.LagramBubbleGlassOpacity), 20, 100, LagramConfig.glassMessagesAlpha, 75, "%", value -> {
                        if (value == LagramConfig.glassMessagesAlpha) return;
                        LagramConfig.setGlassMessagesAlpha(value);
                        refreshPreview(false);
                    });
            items.add(alphaItem);
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(BORDER, R.drawable.msg_photo_blur,
                    text(R.string.LagramBubbleGlassBorder), text(R.string.LagramGlassMessagesBorder), LagramConfig.glassMessagesBorder));
        }
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(text(R.string.LagramBubbleGlassGeometry)));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(TAILS, R.drawable.msg_discussion,
                text(R.string.LagramBubbleGlassTails), null, LagramConfig.showBubbleTails));
        radiusItem = LagramSettingsComponents.InlineSliderCell.Factory.of(RADIUS,
                text(R.string.LagramBubbleGlassRadius), 0, 17, SharedConfig.bubbleRadius, LagramBubbleMetrics.CORNER_RADIUS, "dp", value -> {
                    if (value == SharedConfig.bubbleRadius) return;
                    SharedConfig.bubbleRadius = value;
                    MessagesController.getGlobalMainSettings().edit().putInt("bubbleRadius", value).apply();
                    refreshPreview(true);
                });
        items.add(radiusItem);
        items.add(UItem.asShadow(text(R.string.LagramBubbleGlassRadiusInfo)));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(EDGE_BLUR, R.drawable.msg_photo_blur,
                text(R.string.LagramBubbleGlassBars), text(R.string.LagramChatEdgeBlur), LagramConfig.chatEdgeBlur));
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case GLASS: LagramConfig.toggleGlassMessages(); break;
            case BORDER: LagramConfig.toggleGlassMessagesBorder(); break;
            case TAILS: LagramConfig.toggleShowBubbleTails(); break;
            case EDGE_BLUR: LagramConfig.toggleChatEdgeBlur(); break;
            default: return;
        }
        if (listView != null && listView.adapter != null) listView.adapter.update(true);
        refreshPreview(false);
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
