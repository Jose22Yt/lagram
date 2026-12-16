package org.telegram.ui.lagram;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

/**
 * Clean Gemini-style Chats & Message Focus settings:
 * - Compact real live Lagram message focus preview (real active chat wallpaper, real ChatMessageCell,
 *   real hardware-blurred reactions pill and real LagramMessageMenuBar)
 * - Full-width CompactDropdownCell selectors, InlineSliderCells and clean grouped UItem.asCheck switches
 */
public class LagramChatsActivity extends LagramUniversalSettingsFragment {

    public static final int SUB_HOME = 0;
    public static final int SUB_FOCUS_AND_SIZE = 1;
    public static final int SUB_GESTURES_AND_EFFECTS = 2;
    public static final int SUB_CONFIRM_AND_DETAILS = 3;

    private final int subPage;
    private boolean pendingStickerSizeSave;
    private boolean pendingGifSizeSave;
    private final Runnable flushSliderPrefsRunnable = this::flushPendingSliderPrefs;

    private void scheduleSliderPrefsFlush() {
        AndroidUtilities.cancelRunOnUIThread(flushSliderPrefsRunnable);
        AndroidUtilities.runOnUIThread(flushSliderPrefsRunnable, 150);
    }

    private void flushPendingSliderPrefs() {
        AndroidUtilities.cancelRunOnUIThread(flushSliderPrefsRunnable);
        if (pendingStickerSizeSave) {
            pendingStickerSizeSave = false;
            LagramConfig.setStickerSize(LagramConfig.stickerSize);
        }
        if (pendingGifSizeSave) {
            pendingGifSizeSave = false;
            LagramConfig.setGifSize(LagramConfig.gifSize);
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        flushPendingSliderPrefs();
    }

    @Override
    public void onFragmentDestroy() {
        flushPendingSliderPrefs();
        super.onFragmentDestroy();
    }

    private static final int ID_NAV_FOCUS_AND_SIZE = 100;
    private static final int ID_NAV_GESTURES = 101;
    private static final int ID_NAV_CONFIRM_DETAILS = 102;

    private static final int ID_PREVIEW_CHAT_FOCUS = 1;
    private static final int ID_FOCUS_ENABLED = 2;
    private static final int ID_FOCUS_BLUR = 3;
    private static final int ID_FOCUS_STYLE = 4;

    private static final int ID_STICKER_SIZE = 10;
    private static final int ID_GIF_SIZE = 11;
    private static final int ID_HIDE_SHARE_CHANNELS = 12;
    private static final int ID_UNLIMITED_SELECTION = 13;
    private static final int ID_FAST_SELECTION = 14;

    private static final int ID_DOUBLE_TAP_OUT = 20;
    private static final int ID_DOUBLE_TAP_IN = 21;
    private static final int ID_DELETE_EFFECT = 22;
    private static final int ID_TEXT_APPEAR_ANIM = 23;
    private static final int ID_HIDE_KEYBOARD_SCROLL = 24;
    private static final int ID_DISABLE_NEXT_CHANNEL = 25;
    private static final int ID_FORWARD_NO_QUOTE = 26;
    private static final int ID_SHOW_PAGE_UP = 27;

    private static final int ID_CONFIRM_CALL = 30;
    private static final int ID_CONFIRM_STICKER = 31;
    private static final int ID_DISABLE_VOICE_VIDEO_TOGGLE = 32;
    private static final int ID_DISABLE_PROXIMITY = 33;

    private static final int ID_SHOW_WEEKDAY = 40;
    private static final int ID_SHOW_FORWARD_TIME = 41;
    private static final int ID_SHOW_POLL_PREVIEW = 42;
    private static final int ID_SHOW_STICKER_OWNER = 43;
    private static final int ID_SHOW_FORWARDS_COUNTER = 44;

    public LagramChatsActivity() {
        this(SUB_HOME);
    }

    public LagramChatsActivity(int subPage) {
        super();
        this.subPage = subPage;
    }

    @Override
    protected CharSequence getTitle() {
        switch (subPage) {
            case SUB_FOCUS_AND_SIZE:
                return LocaleController.getString(R.string.LagramChatLayoutHeader);
            case SUB_GESTURES_AND_EFFECTS:
                return LocaleController.getString(R.string.LagramChatGesturesHeader);
            case SUB_CONFIRM_AND_DETAILS:
                return LocaleController.getString(R.string.LagramChatDetailsHeader);
            case SUB_HOME:
            default:
                return LocaleController.getString(R.string.LagramCategoryChats);
        }
    }

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();
        View view = super.createView(context);
        listView.setSegmentedSections();
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
        refreshLivePreviews();
    }

    private void refreshLivePreviews() {
        if (listView == null) {
            return;
        }
        for (int i = 0, count = listView.getChildCount(); i < count; i++) {
            View child = listView.getChildAt(i);
            if (child instanceof LagramSettingsComponents.RealChatMessagesPreviewCell) {
                ((LagramSettingsComponents.RealChatMessagesPreviewCell) child).refreshPreview();
            } else if (child instanceof LagramSettingsComponents.RealChatMessageFocusPreviewCell) {
                ((LagramSettingsComponents.RealChatMessageFocusPreviewCell) child).refreshPreview();
            }
        }
    }

    private String getDoubleTapLabel(int action) {
        switch (action) {
            case LagramConfig.DOUBLE_TAP_REPLY:
                return LocaleController.getString(R.string.LagramDoubleTapReply);
            case LagramConfig.DOUBLE_TAP_COPY:
                return LocaleController.getString(R.string.LagramDoubleTapCopy);
            case LagramConfig.DOUBLE_TAP_FORWARD:
                return LocaleController.getString(R.string.LagramDoubleTapForward);
            case LagramConfig.DOUBLE_TAP_EDIT:
                return LocaleController.getString(R.string.LagramDoubleTapEdit);
            case LagramConfig.DOUBLE_TAP_SAVE:
                return LocaleController.getString(R.string.LagramDoubleTapSave);
            case LagramConfig.DOUBLE_TAP_NONE:
                return LocaleController.getString(R.string.LagramDoubleTapNone);
            case LagramConfig.DOUBLE_TAP_REACTION:
            default:
                return LocaleController.getString(R.string.LagramDoubleTapReaction);
        }
    }

    private String[] getFocusStyleOptions() {
        return new String[]{
                LocaleController.getString(R.string.LagramFocusStyleList),
                LocaleController.getString(R.string.LagramFocusStyleTiles),
                LocaleController.getString(R.string.LagramFocusStyleCapsule)
        };
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        LagramConfig.ensureLoaded();

        if (subPage == SUB_HOME) {
            // 1. Compact live real Lagram message focus preview
            items.add(UItem.asHeader("Vista previa en vivo"));
            items.add(LagramSettingsComponents.RealChatMessageFocusPreviewCell.Factory.of(ID_PREVIEW_CHAT_FOCUS));
            items.add(UItem.asShadow(null));

            // 2. Enfoque de mensaje (master toggle first; style + blur only active when Focus is enabled)
            items.add(UItem.asHeader("Enfoque de mensaje"));
            items.add(UItem.asCheck(ID_FOCUS_ENABLED, LocaleController.getString(R.string.LagramMessageFocus))
                    .setChecked(LagramConfig.messageFocusEnabled));
            if (LagramConfig.messageFocusEnabled) {
                items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                        ID_FOCUS_STYLE,
                        R.drawable.msg_list,
                        LocaleController.getString(R.string.LagramMessageFocusStyle),
                        getFocusStyleOptions(),
                        Math.max(0, Math.min(2, LagramConfig.messageFocusStyle)),
                        which -> {
                            LagramConfig.setMessageFocusStyle(which);
                            refreshLivePreviews();
                            if (listView != null && listView.adapter != null) {
                                listView.adapter.update(false);
                            }
                        }
                ));
                items.add(UItem.asCheck(ID_FOCUS_BLUR, LocaleController.getString(R.string.LagramMessageFocusBlur))
                        .setChecked(LagramConfig.messageFocusBlur));
            }
            items.add(UItem.asShadow(null));

            // 3. Subcategories
            items.add(UItem.asHeader("Multimedia y selección"));
            items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                    ID_NAV_FOCUS_AND_SIZE,
                    R.drawable.msg_sticker,
                    "Stickers, GIFs y selección",
                    "Tamaño de stickers/GIFs y selección rápida",
                    LagramConfig.stickerSize + " • " + LagramConfig.gifSize
            ));
            items.add(UItem.asShadow(null));

            items.add(UItem.asHeader("Gestos y confirmaciones"));
            items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                    ID_NAV_GESTURES,
                    R.drawable.msg_reactions,
                    "Gestos, Doble Toque y Efectos",
                    "Doble toque, efecto al eliminar y reenvío sin cita",
                    getDoubleTapLabel(LagramConfig.doubleTapActionOutgoing)
            ));
            items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                    ID_NAV_CONFIRM_DETAILS,
                    R.drawable.msg_calls,
                    "Confirmaciones, Fechas y Reenvíos",
                    "Confirmaciones, hora de reenvío y detalles del chat",
                    null
            ));
            items.add(UItem.asShadow(null));
            return;
        }

        if (subPage == SUB_FOCUS_AND_SIZE) {
            items.add(UItem.asHeader("Tamaño de multimedia"));
            items.add(LagramSettingsComponents.InlineSliderCell.Factory.of(
                    ID_STICKER_SIZE,
                    LocaleController.getString(R.string.LagramStickerSize),
                    6, 20, LagramConfig.stickerSize, 14, "",
                    val -> {
                        if (val == LagramConfig.stickerSize) return;
                        LagramConfig.stickerSize = Math.max(4, Math.min(20, val));
                        pendingStickerSizeSave = true;
                        scheduleSliderPrefsFlush();
                    }
            ));
            items.add(LagramSettingsComponents.InlineSliderCell.Factory.of(
                    ID_GIF_SIZE,
                    LocaleController.getString(R.string.LagramGifSize),
                    6, 20, LagramConfig.gifSize, 14, "",
                    val -> {
                        if (val == LagramConfig.gifSize) return;
                        LagramConfig.gifSize = Math.max(4, Math.min(20, val));
                        pendingGifSizeSave = true;
                        scheduleSliderPrefsFlush();
                    }
            ));
            items.add(UItem.asShadow(null));

            items.add(UItem.asHeader("Selección y canales"));
            items.add(UItem.asCheck(ID_HIDE_SHARE_CHANNELS, LocaleController.getString(R.string.LagramHideShareInChannels))
                    .setChecked(LagramConfig.hideShareButtonInChannels));
            items.add(UItem.asCheck(ID_UNLIMITED_SELECTION, LocaleController.getString(R.string.LagramUnlimitedSelection))
                    .setChecked(LagramConfig.unlimitedSelection));
            items.add(UItem.asCheck(ID_FAST_SELECTION, LocaleController.getString(R.string.LagramFastSelection))
                    .setChecked(LagramConfig.fastSelection));
            items.add(UItem.asShadow(null));
            return;
        }

        if (subPage == SUB_GESTURES_AND_EFFECTS) {
            items.add(UItem.asHeader("Acciones y efectos"));
            final String[] doubleTapOptions = new String[]{
                    LocaleController.getString(R.string.LagramDoubleTapReaction),
                    LocaleController.getString(R.string.LagramDoubleTapReply),
                    LocaleController.getString(R.string.LagramDoubleTapCopy),
                    LocaleController.getString(R.string.LagramDoubleTapForward),
                    LocaleController.getString(R.string.LagramDoubleTapEdit),
                    LocaleController.getString(R.string.LagramDoubleTapSave),
                    LocaleController.getString(R.string.LagramDoubleTapNone)
            };
            items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                    ID_DOUBLE_TAP_OUT,
                    R.drawable.msg_reactions,
                    LocaleController.getString(R.string.LagramDoubleTapOutgoing),
                    doubleTapOptions,
                    LagramConfig.doubleTapActionOutgoing,
                    LagramConfig::setDoubleTapActionOutgoing
            ));
            items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                    ID_DOUBLE_TAP_IN,
                    R.drawable.msg_reactions,
                    LocaleController.getString(R.string.LagramDoubleTapIncoming),
                    doubleTapOptions,
                    LagramConfig.doubleTapActionIncoming,
                    LagramConfig::setDoubleTapActionIncoming
            ));
            items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                    ID_DELETE_EFFECT,
                    R.drawable.msg_delete,
                    LocaleController.getString(R.string.LagramDeleteEffect),
                    new String[]{
                            LocaleController.getString(R.string.LagramDeleteEffectDefault),
                            LocaleController.getString(R.string.LagramDeleteEffectThanos),
                            LocaleController.getString(R.string.LagramDeleteEffectShards),
                            LocaleController.getString(R.string.LagramDeleteEffectPortal)
                    },
                    LagramConfig.deleteEffect,
                    LagramConfig::setDeleteEffect
            ));
            items.add(UItem.asShadow(null));

            items.add(UItem.asHeader("Comportamiento del chat"));
            items.add(UItem.asCheck(ID_TEXT_APPEAR_ANIM, LocaleController.getString(R.string.LagramTextAppearAnimation))
                    .setChecked(LagramConfig.textAppearAnimation));
            items.add(UItem.asCheck(ID_HIDE_KEYBOARD_SCROLL, LocaleController.getString(R.string.LagramHideKeyboardOnScroll))
                    .setChecked(LagramConfig.hideKeyboardOnScroll));
            items.add(UItem.asCheck(ID_DISABLE_NEXT_CHANNEL, LocaleController.getString(R.string.LagramDisableNextChannelJump))
                    .setChecked(LagramConfig.disableNextChannelJump));
            items.add(UItem.asCheck(ID_FORWARD_NO_QUOTE, LocaleController.getString(R.string.LagramForwardWithoutQuote))
                    .setChecked(LagramConfig.forwardWithoutQuote));
            items.add(UItem.asCheck(ID_SHOW_PAGE_UP, LocaleController.getString(R.string.LagramShowPageUpButton))
                    .setChecked(LagramConfig.showPageUpButton));
            items.add(UItem.asShadow(null));
            return;
        }

        if (subPage == SUB_CONFIRM_AND_DETAILS) {
            items.add(UItem.asHeader("Confirmaciones"));
            items.add(UItem.asCheck(ID_CONFIRM_CALL, LocaleController.getString(R.string.LagramConfirmBeforeCall))
                    .setChecked(LagramConfig.confirmBeforeCall));
            items.add(UItem.asCheck(ID_CONFIRM_STICKER, LocaleController.getString(R.string.LagramConfirmBeforeSendSticker))
                    .setChecked(LagramConfig.confirmBeforeSendSticker));
            items.add(UItem.asCheck(ID_DISABLE_VOICE_VIDEO_TOGGLE, LocaleController.getString(R.string.LagramDisableVoiceVideoToggle))
                    .setChecked(LagramConfig.disableVoiceVideoToggle));
            items.add(UItem.asCheck(ID_DISABLE_PROXIMITY, LocaleController.getString(R.string.LagramDisableProximitySensor))
                    .setChecked(LagramConfig.disableProximitySensor));
            items.add(UItem.asShadow(null));

            items.add(UItem.asHeader("Detalles y fechas"));
            items.add(UItem.asCheck(ID_SHOW_WEEKDAY, LocaleController.getString(R.string.LagramShowWeekdayInDate))
                    .setChecked(LagramConfig.showWeekdayInDate));
            items.add(UItem.asCheck(ID_SHOW_FORWARD_TIME, LocaleController.getString(R.string.LagramShowForwardTime))
                    .setChecked(LagramConfig.showForwardTime));
            items.add(UItem.asCheck(ID_SHOW_FORWARDS_COUNTER, LocaleController.getString(R.string.LagramShowForwardsCounter))
                    .setChecked(LagramConfig.showForwardsCounter));
            items.add(UItem.asCheck(ID_SHOW_POLL_PREVIEW, LocaleController.getString(R.string.LagramShowPollPreview))
                    .setChecked(LagramConfig.showPollPreview));
            items.add(UItem.asCheck(ID_SHOW_STICKER_OWNER, LocaleController.getString(R.string.LagramShowStickerPackOwner))
                    .setChecked(LagramConfig.showStickerPackOwner));
            items.add(UItem.asShadow(null));
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ID_NAV_FOCUS_AND_SIZE:
                presentFragment(new LagramChatsActivity(SUB_FOCUS_AND_SIZE));
                return;
            case ID_NAV_GESTURES:
                presentFragment(new LagramChatsActivity(SUB_GESTURES_AND_EFFECTS));
                return;
            case ID_NAV_CONFIRM_DETAILS:
                presentFragment(new LagramChatsActivity(SUB_CONFIRM_AND_DETAILS));
                return;
            case ID_FOCUS_ENABLED:
                LagramConfig.toggleMessageFocusEnabled();
                if (listView != null && listView.adapter != null) {
                    listView.adapter.update(true);
                }
                refreshLivePreviews();
                return;
            case ID_FOCUS_BLUR:
                LagramConfig.toggleMessageFocusBlur();
                if (listView != null && listView.adapter != null) {
                    listView.adapter.update(true);
                }
                refreshLivePreviews();
                return;
            case ID_HIDE_SHARE_CHANNELS:
                LagramConfig.toggleHideShareButtonInChannels();
                break;
            case ID_UNLIMITED_SELECTION:
                LagramConfig.toggleUnlimitedSelection();
                break;
            case ID_FAST_SELECTION:
                LagramConfig.toggleFastSelection();
                break;
            case ID_TEXT_APPEAR_ANIM:
                LagramConfig.toggleTextAppearAnimation();
                break;
            case ID_HIDE_KEYBOARD_SCROLL:
                LagramConfig.toggleHideKeyboardOnScroll();
                break;
            case ID_DISABLE_NEXT_CHANNEL:
                LagramConfig.toggleDisableNextChannelJump();
                break;
            case ID_FORWARD_NO_QUOTE:
                LagramConfig.toggleForwardWithoutQuote();
                break;
            case ID_SHOW_PAGE_UP:
                LagramConfig.toggleShowPageUpButton();
                break;
            case ID_CONFIRM_CALL:
                LagramConfig.toggleConfirmBeforeCall();
                break;
            case ID_CONFIRM_STICKER:
                LagramConfig.toggleConfirmBeforeSendSticker();
                break;
            case ID_DISABLE_VOICE_VIDEO_TOGGLE:
                LagramConfig.toggleDisableVoiceVideoToggle();
                break;
            case ID_DISABLE_PROXIMITY:
                LagramConfig.toggleDisableProximitySensor();
                break;
            case ID_SHOW_WEEKDAY:
                LagramConfig.toggleShowWeekdayInDate();
                break;
            case ID_SHOW_FORWARD_TIME:
                LagramConfig.toggleShowForwardTime();
                break;
            case ID_SHOW_POLL_PREVIEW:
                LagramConfig.toggleShowPollPreview();
                break;
            case ID_SHOW_STICKER_OWNER:
                LagramConfig.toggleShowStickerPackOwner();
                break;
            case ID_SHOW_FORWARDS_COUNTER:
                LagramConfig.toggleShowForwardsCounter();
                break;
            default:
                return;
        }
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
