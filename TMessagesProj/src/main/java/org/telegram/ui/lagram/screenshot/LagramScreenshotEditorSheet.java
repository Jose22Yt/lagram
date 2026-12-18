package org.telegram.ui.lagram.screenshot;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.widget.EditText;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatThemeController;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ResultCallback;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.EmojiThemes;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.lagram.LagramGlassSurface;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.DialogsActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

/**
 * Native Lagram "Customize Screenshot" ("Share it beautifully") editor.
 * Replicates the Telegram-iOS Customize Screenshot workflow natively on Android:
 *  - Real ChatMessageCell bubbles rendered with an isolated Theme.ResourcesProvider
 *  - Swipe left on any message to remove it from the screenshot (crossed-out eye icon)
 *  - Tap any text message to censor / cut words or fragments under spoiler dust (local copy only)
 *  - Horizontal theme selector (current chat theme first + Telegram EmojiThemes) + Day/Night toggle
 *  - Automatic multi-page full-width bitmap rendering (up to 2560px) with static spoiler dust,
 *    date header, theme wallpaper, and Lagram footer
 *  - Share directly via Telegram's chat picker as photo/album, or save directly to Gallery
 */
public class LagramScreenshotEditorSheet extends BottomSheet {

    private static final int MAX_EXPORT_HEIGHT_PX = 2560;

    private static final class EditableItem {
        final MessageObject original;
        final ArrayList<int[]> redactedRanges = new ArrayList<>(); // [start, end)
        MessageObject workingCopy;

        EditableItem(int currentAccount, MessageObject original) {
            this.original = original;
            rebuildWorkingCopy(currentAccount);
        }

        void toggleRedactedRange(int currentAccount, int start, int end) {
            if (start < 0 || end <= start) return;
            for (int i = 0; i < redactedRanges.size(); i++) {
                int[] r = redactedRanges.get(i);
                if (r[0] == start && r[1] == end) {
                    redactedRanges.remove(i);
                    rebuildWorkingCopy(currentAccount);
                    return;
                }
            }
            redactedRanges.add(new int[]{start, end});
            rebuildWorkingCopy(currentAccount);
        }

        void clearRedactions(int currentAccount) {
            redactedRanges.clear();
            rebuildWorkingCopy(currentAccount);
        }

        void rebuildWorkingCopy(int currentAccount) {
            TLRPC.Message src = original.messageOwner;
            if (src == null) {
                workingCopy = original;
                return;
            }
            TLRPC.TL_message copy = new TLRPC.TL_message();
            copy.id = src.id;
            copy.from_id = src.from_id;
            copy.peer_id = src.peer_id;
            copy.date = src.date;
            copy.out = src.out;
            copy.unread = src.unread;
            copy.silent = src.silent;
            copy.post = src.post;
            copy.media = src.media;
            copy.reply_to = src.reply_to;
            copy.fwd_from = src.fwd_from;
            copy.via_bot_id = src.via_bot_id;
            copy.grouped_id = src.grouped_id;
            copy.reactions = src.reactions;
            copy.edit_date = src.edit_date;
            copy.edit_hide = src.edit_hide;
            copy.flags = src.flags;
            copy.flags2 = src.flags2;
            copy.message = src.message != null ? src.message : "";
            copy.entities = new ArrayList<>();
            if (src.entities != null) {
                copy.entities.addAll(src.entities);
            }
            int textLen = copy.message.length();
            for (int i = 0; i < redactedRanges.size(); i++) {
                int[] range = redactedRanges.get(i);
                int s = Math.max(0, Math.min(textLen, range[0]));
                int e = Math.max(s, Math.min(textLen, range[1]));
                if (e > s) {
                    TLRPC.TL_messageEntitySpoiler spoiler = new TLRPC.TL_messageEntitySpoiler();
                    spoiler.offset = s;
                    spoiler.length = e - s;
                    copy.entities.add(spoiler);
                }
            }
            workingCopy = new MessageObject(currentAccount, copy, original.replyMessageObject, true, false);
        }
    }

    private final ChatActivity parentChat;
    private final int currentAccount;
    private final ArrayList<EditableItem> items = new ArrayList<>();
    private final LagramScreenshotThemeProvider themeProvider;
    private final ArrayList<LagramScreenshotThemeProvider.ThemeOption> themeOptions = new ArrayList<>();

    private TextView subtitleView;
    private ImageView dayNightButton;
    private PreviewCanvasFrame previewContainer;
    private RecyclerListView messagesRecycler;
    private MessagesAdapter messagesAdapter;
    private View topFadeView;
    private View bottomFadeView;
    private RecyclerView themesRecycler;
    private ThemesAdapter themesAdapter;
    private TextView shareButton;
    private ImageView saveButton;
    private int selectedThemeIndex = 0;
    private boolean exporting = false;

    public static void show(ChatActivity chatActivity, List<MessageObject> sourceMessages) {
        if (chatActivity == null || chatActivity.getParentActivity() == null || sourceMessages == null || sourceMessages.isEmpty()) {
            return;
        }
        LagramScreenshotEditorSheet sheet = new LagramScreenshotEditorSheet(chatActivity, sourceMessages);
        chatActivity.showDialog(sheet);
    }

    private LagramScreenshotEditorSheet(ChatActivity chatActivity, List<MessageObject> sourceMessages) {
        super(chatActivity.getParentActivity(), false, chatActivity.getResourceProvider());
        this.parentChat = chatActivity;
        this.currentAccount = chatActivity.getCurrentAccount();

        boolean initialDark = Theme.isCurrentThemeDark();
        android.graphics.drawable.Drawable liveWallpaper = Theme.getCachedWallpaperNonBlocking();
        this.themeProvider = new LagramScreenshotThemeProvider(currentAccount, chatActivity.getResourceProvider(), initialDark, liveWallpaper);
        this.themeOptions.addAll(LagramScreenshotThemeProvider.buildDefaultPresets(chatActivity.getResourceProvider()));

        // Clone messages oldest-first, deduplicating grouped albums
        HashSet<Long> seenGroups = new HashSet<>();
        for (int i = 0; i < sourceMessages.size(); i++) {
            MessageObject msg = sourceMessages.get(i);
            if (msg == null || msg.messageOwner == null || msg.isDateObject) continue;
            long gid = msg.getGroupId();
            if (gid != 0) {
                if (seenGroups.contains(gid)) continue;
                seenGroups.add(gid);
            }
            items.add(new EditableItem(currentAccount, msg));
        }

        setApplyTopPadding(false);
        setApplyBottomPadding(false);
        setBackgroundColor(getSheetSurfaceColor());

        Context context = chatActivity.getParentActivity();
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, dp(10), 0, dp(14));

        // 1. Header: [X]   Share it beautifully / N screenshots   [Sun/Moon]
        FrameLayout header = new FrameLayout(context);
        header.setPadding(dp(14), dp(4), dp(14), dp(10));

        ImageView closeBtn = createCircleIconButton(context, R.drawable.msg_close);
        closeBtn.setContentDescription(LocaleController.getString(R.string.Close));
        closeBtn.setOnClickListener(v -> dismiss());
        header.addView(closeBtn, LayoutHelper.createFrame(38, 38, Gravity.LEFT | Gravity.CENTER_VERTICAL));

        LinearLayout titleBox = new LinearLayout(context);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setGravity(Gravity.CENTER);

        TextView titleView = new TextView(context);
        titleView.setText(LocaleController.getString(R.string.LagramScreenshotShareTitle));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleBox.addView(titleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        subtitleView = new TextView(context);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        subtitleView.setTextColor(getThemedColor(Theme.key_dialogTextGray3));
        subtitleView.setSingleLine(true);
        titleBox.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));
        header.addView(titleBox, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 48, 0, 48, 0));

        dayNightButton = createCircleIconButton(context, initialDark ? R.drawable.menu_lightbulb : R.drawable.menu_night_mode_24);
        dayNightButton.setContentDescription(LocaleController.getString(R.string.LagramScreenshotToggleDayNight));
        dayNightButton.setOnClickListener(v -> toggleDayNight());
        header.addView(dayNightButton, LayoutHelper.createFrame(38, 38, Gravity.RIGHT | Gravity.CENTER_VERTICAL));

        root.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // 2. Preview Card (real theme wallpaper + date header + real ChatMessageCells + footer)
        // NOTE: LayoutHelper.createLinear expects DP (not px) — passing px multiplies by density twice!
        previewContainer = new PreviewCanvasFrame(context);
        previewContainer.setElevation(dp(4));
        int displayHeightDp = Math.round(AndroidUtilities.displaySize.y / Math.max(1f, AndroidUtilities.density));
        int previewHeightDp = Math.max(290, Math.min(460, Math.round(displayHeightDp * 0.54f)));
        root.addView(previewContainer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, previewHeightDp, 16, 4, 16, 14));

        // 3. Theme Circles Strip (directly below preview card, matching reference)
        themesRecycler = new RecyclerView(context);
        themesRecycler.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false));
        themesRecycler.setOverScrollMode(View.OVER_SCROLL_NEVER);
        themesRecycler.setClipToPadding(false);
        themesRecycler.setPadding(dp(14), dp(2), dp(14), dp(2));
        themesAdapter = new ThemesAdapter();
        themesRecycler.setAdapter(themesAdapter);
        root.addView(themesRecycler, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 52, 0, 0, 0, 14));

        // 4. Bottom Action Row: [Share Screen / Share N Screens] + [Save to Gallery]
        LinearLayout actionRow = new LinearLayout(context);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        actionRow.setPadding(dp(16), 0, dp(16), dp(6));

        shareButton = new TextView(context);
        shareButton.setGravity(Gravity.CENTER);
        shareButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
        shareButton.setTypeface(AndroidUtilities.bold());
        shareButton.setTextColor(0xFFFFFFFF);
        shareButton.setOnClickListener(v -> exportAndShare(false));
        actionRow.addView(shareButton, LayoutHelper.createLinear(0, 50, 1f, 0, 0, 10, 0));

        saveButton = new ImageView(context);
        saveButton.setScaleType(ImageView.ScaleType.CENTER);
        saveButton.setImageResource(R.drawable.msg_download);
        saveButton.setContentDescription(LocaleController.getString(R.string.SaveToGallery));
        saveButton.setOnClickListener(v -> exportAndShare(true));
        actionRow.addView(saveButton, LayoutHelper.createLinear(50, 50));

        root.addView(actionRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        setCustomView(root);
        updateButtonStyles();
        updateHeaderCounts();
        loadTelegramChatThemes();
    }

    private int getSheetSurfaceColor() {
        return Theme.isCurrentThemeDark() ? 0xFF121214 : 0xFFFFFFFF;
    }

    private ImageView createCircleIconButton(Context context, int iconRes) {
        ImageView btn = new ImageView(context);
        btn.setScaleType(ImageView.ScaleType.CENTER);
        btn.setImageResource(iconRes);
        boolean isDark = Theme.isCurrentThemeDark();
        int iconColor = isDark ? 0xFFFFFFFF : 0xFF1C1C1E;
        btn.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN));
        LagramGlassSurface.apply(
                btn,
                isDark ? 0xFF1F2024 : 0xFFF2F3F7,
                isDark ? 0xD925272C : 0xE6F4F5F8,
                19f,
                true,
                resourcesProvider
        );
        return btn;
    }

    private void updateButtonStyles() {
        int accent = themeProvider.getAccentColor();
        GradientDrawable primaryBg = new GradientDrawable();
        primaryBg.setCornerRadius(dp(25));
        primaryBg.setColor(accent);
        shareButton.setBackground(primaryBg);

        boolean isDark = Theme.isCurrentThemeDark();
        LagramGlassSurface.apply(
                saveButton,
                isDark ? 0xFF1F2024 : 0xFFF2F3F7,
                isDark ? 0xD925272C : 0xE6F4F5F8,
                24f,
                true,
                resourcesProvider
        );
        saveButton.setColorFilter(new PorterDuffColorFilter(
                Theme.isCurrentThemeDark() ? 0xFFFFFFFF : 0xFF1C1C1E,
                PorterDuff.Mode.SRC_IN
        ));
    }

    private void toggleDayNight() {
        boolean nextDark = !themeProvider.isDarkMode();
        themeProvider.setDarkMode(nextDark);
        dayNightButton.setImageResource(nextDark ? R.drawable.menu_lightbulb : R.drawable.menu_night_mode_24);
        previewContainer.refreshTheme();
        themesAdapter.notifyDataSetChanged();
        updateButtonStyles();
    }

    private void loadTelegramChatThemes() {
        ChatThemeController.getInstance(currentAccount).requestAllChatThemes(new ResultCallback<List<EmojiThemes>>() {
            @Override
            public void onComplete(List<EmojiThemes> result) {
                if (result == null || result.isEmpty() || !isShowing()) return;
                ArrayList<LagramScreenshotThemeProvider.ThemeOption> merged = new ArrayList<>();
                merged.add(themeOptions.get(0)); // Keep user's current chat first
                int added = 0;
                for (int i = 0; i < result.size() && added < 14; i++) {
                    LagramScreenshotThemeProvider.ThemeOption opt = LagramScreenshotThemeProvider.fromEmojiTheme(currentAccount, result.get(i));
                    if (opt != null) {
                        merged.add(opt);
                        added++;
                    }
                }
                if (added > 0) {
                    LagramScreenshotThemeProvider.ThemeOption activeBefore = themeProvider.getActiveOption();
                    int newSelected = 0;
                    if (activeBefore != null && !activeBefore.isCurrentChat) {
                        int found = -1;
                        for (int i = 0; i < merged.size(); i++) {
                            if (activeBefore.id.equals(merged.get(i).id)) {
                                found = i;
                                break;
                            }
                        }
                        if (found >= 0) {
                            newSelected = found;
                        } else {
                            merged.add(1, activeBefore);
                            newSelected = 1;
                        }
                    }
                    themeOptions.clear();
                    themeOptions.addAll(merged);
                    selectedThemeIndex = newSelected;
                    themesAdapter.notifyDataSetChanged();
                }
            }

            @Override
            public void onError(TLRPC.TL_error error) {
                // Keep built-in curated fallback presets silently
            }
        }, false);
    }

    private int estimateScreenshotCount() {
        if (items.isEmpty()) return 0;
        int screenH = Math.max(dp(560), AndroidUtilities.displaySize.y);
        int usableH = Math.max(dp(360), screenH - dp(120));
        int estimatedTotal = 0;
        for (int i = 0; i < items.size(); i++) {
            MessageObject m = items.get(i).workingCopy;
            int lines = 1;
            if (m != null && m.messageText != null) {
                lines = Math.max(1, (m.messageText.length() / 32) + 1);
            }
            int h = dp(36 + lines * 20);
            if (m != null && (m.isPhoto() || m.isVideo() || m.isSticker())) {
                h += dp(160);
            }
            estimatedTotal += h;
        }
        return Math.max(1, (int) Math.ceil(estimatedTotal / (float) usableH));
    }

    private void updateHeaderCounts() {
        int msgCount = items.size();
        int screenCount = estimateScreenshotCount();
        String sub;
        if (screenCount <= 1) {
            sub = LocaleController.formatString(R.string.LagramScreenshotSubtitleSingle, msgCount);
            shareButton.setText(LocaleController.getString(R.string.LagramScreenshotShareSingle));
        } else {
            sub = LocaleController.formatString(R.string.LagramScreenshotSubtitleMulti, screenCount, msgCount);
            shareButton.setText(LocaleController.formatString(R.string.LagramScreenshotShareMulti, screenCount));
        }
        subtitleView.setText(sub);
        boolean hasItems = msgCount > 0;
        shareButton.setEnabled(hasItems);
        shareButton.setAlpha(hasItems ? 1f : 0.45f);
        saveButton.setEnabled(hasItems);
        saveButton.setAlpha(hasItems ? 1f : 0.45f);
    }

    private boolean isTopNear(int position) {
        if (position <= 0 || position >= items.size()) return false;
        MessageObject cur = items.get(position).workingCopy;
        MessageObject prev = items.get(position - 1).workingCopy;
        return areBubblesMerged(prev, cur);
    }

    private boolean isBottomNear(int position) {
        if (position < 0 || position >= items.size() - 1) return false;
        MessageObject cur = items.get(position).workingCopy;
        MessageObject next = items.get(position + 1).workingCopy;
        return areBubblesMerged(cur, next);
    }

    private static boolean areBubblesMerged(MessageObject earlier, MessageObject later) {
        if (earlier == null || later == null || earlier.messageOwner == null || later.messageOwner == null) {
            return false;
        }
        if (earlier.isOutOwner() != later.isOutOwner()) {
            return false;
        }
        return Math.abs(later.messageOwner.date - earlier.messageOwner.date) <= 300;
    }

    private String formatDateHeader(List<EditableItem> pageItems) {
        if (pageItems == null || pageItems.isEmpty()) {
            return LocaleController.formatDateChat(System.currentTimeMillis() / 1000L);
        }
        MessageObject first = pageItems.get(0).workingCopy;
        if (first == null || first.messageOwner == null || first.messageOwner.date <= 0) {
            return LocaleController.formatDateChat(System.currentTimeMillis() / 1000L);
        }
        return LocaleController.formatDateChat(first.messageOwner.date);
    }

    private void showCutTextDialog(int position) {
        if (position < 0 || position >= items.size()) return;
        EditableItem item = items.get(position);
        String rawText = item.original.messageOwner != null ? item.original.messageOwner.message : null;
        if (TextUtils.isEmpty(rawText)) {
            BulletinFactory.of(getContainer(), resourcesProvider)
                    .createSimpleBulletin(R.drawable.msg_spoiler, LocaleController.getString(R.string.LagramScreenshotNoTextToCut))
                    .show();
            return;
        }

        Context context = getContext();
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(8));

        TextView desc = new TextView(context);
        desc.setText(LocaleController.getString(R.string.LagramScreenshotCutTextDesc));
        desc.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        desc.setTextColor(getThemedColor(Theme.key_dialogTextGray3));
        box.addView(desc, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Exact selectable text area (drag to select any substring, then tap "Hide Text", like video 00:13-00:18)
        EditText selectableArea = new EditText(context);
        selectableArea.setText(rawText);
        selectableArea.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        selectableArea.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        selectableArea.setKeyListener(null);
        selectableArea.setTextIsSelectable(true);
        selectableArea.setShowSoftInputOnFocus(false);
        selectableArea.setPadding(dp(12), dp(10), dp(12), dp(10));
        selectableArea.setMaxLines(4);
        GradientDrawable areaBg = new GradientDrawable();
        areaBg.setCornerRadius(dp(14));
        areaBg.setColor(Theme.isCurrentThemeDark() ? 0xFF1C1C20 : 0xFFF3F4F8);
        selectableArea.setBackground(areaBg);
        box.addView(selectableArea, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        TextView hideSelectionBtn = new TextView(context);
        hideSelectionBtn.setText(LocaleController.getString(R.string.LagramScreenshotHideSelectedText));
        hideSelectionBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        hideSelectionBtn.setTypeface(AndroidUtilities.bold());
        hideSelectionBtn.setTextColor(0xFFFFFFFF);
        hideSelectionBtn.setGravity(Gravity.CENTER);
        hideSelectionBtn.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable hideBtnBg = new GradientDrawable();
        hideBtnBg.setCornerRadius(dp(18));
        hideBtnBg.setColor(themeProvider.getAccentColor());
        hideSelectionBtn.setBackground(hideBtnBg);
        hideSelectionBtn.setOnClickListener(v -> {
            int st = Math.min(selectableArea.getSelectionStart(), selectableArea.getSelectionEnd());
            int en = Math.max(selectableArea.getSelectionStart(), selectableArea.getSelectionEnd());
            if (en > st) {
                item.toggleRedactedRange(currentAccount, st, en);
                messagesAdapter.notifyItemChanged(position);
                selectableArea.clearFocus();
            }
        });
        box.addView(hideSelectionBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 12));

        // Tokenize text into selectable word/number pills so tapping any name or phone number redacts it cleanly
        ArrayList<int[]> wordSpans = new ArrayList<>();
        int len = rawText.length();
        int idx = 0;
        while (idx < len) {
            while (idx < len && Character.isWhitespace(rawText.charAt(idx))) idx++;
            if (idx >= len) break;
            int start = idx;
            while (idx < len && !Character.isWhitespace(rawText.charAt(idx))) idx++;
            wordSpans.add(new int[]{start, idx});
        }

        // Flow layout rows for tappable word chips
        android.widget.ScrollView scroll = new android.widget.ScrollView(context);
        LinearLayout flowContainer = new LinearLayout(context);
        flowContainer.setOrientation(LinearLayout.VERTICAL);

        int maxRowWidth = Math.max(dp(240), AndroidUtilities.displaySize.x - dp(96));
        LinearLayout currentRow = new LinearLayout(context);
        currentRow.setOrientation(LinearLayout.HORIZONTAL);
        flowContainer.addView(currentRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));
        int usedWidth = 0;

        for (int i = 0; i < wordSpans.size(); i++) {
            final int[] span = wordSpans.get(i);
            final String word = rawText.substring(span[0], span[1]);
            TextView chip = new TextView(context);
            chip.setText(word);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            chip.setPadding(dp(10), dp(6), dp(10), dp(6));
            styleWordChip(chip, isRangeRedacted(item, span[0], span[1]));
            chip.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            int chipW = chip.getMeasuredWidth() + dp(6);
            if (usedWidth > 0 && usedWidth + chipW > maxRowWidth) {
                currentRow = new LinearLayout(context);
                currentRow.setOrientation(LinearLayout.HORIZONTAL);
                flowContainer.addView(currentRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));
                usedWidth = 0;
            }
            chip.setOnClickListener(v -> {
                item.toggleRedactedRange(currentAccount, span[0], span[1]);
                styleWordChip(chip, isRangeRedacted(item, span[0], span[1]));
                messagesAdapter.notifyItemChanged(position);
            });
            currentRow.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 6, 0));
            usedWidth += chipW;
        }

        scroll.addView(flowContainer);
        box.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, wordSpans.size() > 14 ? 220 : LayoutHelper.WRAP_CONTENT));

        AlertDialog.Builder builder = new AlertDialog.Builder(context, resourcesProvider);
        builder.setTitle(LocaleController.getString(R.string.LagramScreenshotCutText));
        builder.setView(box);
        builder.setPositiveButton(LocaleController.getString(R.string.Done), null);
        if (!item.redactedRanges.isEmpty()) {
            builder.setNeutralButton(LocaleController.getString(R.string.LagramScreenshotRestoreText), (d, w) -> {
                item.clearRedactions(currentAccount);
                messagesAdapter.notifyItemChanged(position);
            });
        }
        builder.show();
    }

    private boolean isRangeRedacted(EditableItem item, int start, int end) {
        for (int i = 0; i < item.redactedRanges.size(); i++) {
            int[] r = item.redactedRanges.get(i);
            if (r[0] == start && r[1] == end) return true;
        }
        return false;
    }

    private void styleWordChip(TextView chip, boolean redacted) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        if (redacted) {
            bg.setColor(themeProvider.getAccentColor());
            chip.setTextColor(0xFFFFFFFF);
        } else {
            bg.setColor(Theme.isCurrentThemeDark() ? 0xFF232328 : 0xFFEFEFF4);
            chip.setTextColor(Theme.isCurrentThemeDark() ? 0xFFFFFFFF : 0xFF1C1C1E);
        }
        chip.setBackground(bg);
    }

    /**
     * Renders full-resolution, cleanly paginated screenshot image(s) (screen width, capped at 2560px)
     * with theme wallpaper, date header, real ChatMessageCell bubbles, static spoiler dust over
     * redacted text, and the Lagram footer — with zero rounded corners or scroll fades.
     */
    private void exportAndShare(boolean saveOnlyToGallery) {
        if (exporting || items.isEmpty()) return;
        exporting = true;
        shareButton.setAlpha(0.65f);
        saveButton.setAlpha(0.65f);

        final Context context = getContext();
        final int targetWidth = Math.min(MAX_EXPORT_HEIGHT_PX, Math.max(dp(360), AndroidUtilities.displaySize.x));
        final int maxPageHeight = Math.min(MAX_EXPORT_HEIGHT_PX, Math.max(dp(640), AndroidUtilities.displaySize.y));
        final int topPad = dp(18);
        final int headerHeight = dp(34);
        final int footerHeight = dp(38);
        final int bottomPad = dp(12);
        final int availableBubblesHeight = Math.max(dp(240), maxPageHeight - topPad - headerHeight - footerHeight - bottomPad);

        // 1. Measure all bubbles at full screen width on UI thread
        final ArrayList<ChatMessageCell> measuredCells = new ArrayList<>(items.size());
        final ArrayList<Integer> cellHeights = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            EditableItem it = items.get(i);
            ChatMessageCell cell = new ChatMessageCell(context, currentAccount, false, null, themeProvider);
            cell.setDelegate(PREVIEW_CELL_DELEGATE);
            cell.setMessageObject(it.workingCopy, null, isBottomNear(i), isTopNear(i), i == 0);
            cell.measure(
                    View.MeasureSpec.makeMeasureSpec(targetWidth, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            );
            int h = Math.max(dp(44), cell.getMeasuredHeight());
            cell.layout(0, 0, targetWidth, h);
            measuredCells.add(cell);
            cellHeights.add(h);
        }

        // 2. Paginate into 1..N screens
        final ArrayList<ArrayList<Integer>> pages = new ArrayList<>();
        ArrayList<Integer> currentPage = new ArrayList<>();
        int currentHeight = 0;
        for (int i = 0; i < measuredCells.size(); i++) {
            int h = cellHeights.get(i);
            if (!currentPage.isEmpty() && currentHeight + h > availableBubblesHeight) {
                pages.add(currentPage);
                currentPage = new ArrayList<>();
                currentHeight = 0;
            }
            currentPage.add(i);
            currentHeight += h;
        }
        if (!currentPage.isEmpty()) {
            pages.add(currentPage);
        }

        // 3. Render each page bitmap on UI thread (fast Canvas draw), then offload PNG compression + recycle to background thread
        final ArrayList<Bitmap> renderedBitmaps = new ArrayList<>(pages.size());
        for (int p = 0; p < pages.size(); p++) {
            ArrayList<Integer> pageIndices = pages.get(p);
            ArrayList<EditableItem> pageItems = new ArrayList<>(pageIndices.size());
            int bubblesSum = 0;
            for (int idx : pageIndices) {
                bubblesSum += cellHeights.get(idx);
                pageItems.add(items.get(idx));
            }
            int pageH = Math.min(MAX_EXPORT_HEIGHT_PX, topPad + headerHeight + bubblesSum + footerHeight + bottomPad);
            try {
                Bitmap bmp = Bitmap.createBitmap(targetWidth, pageH, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bmp);

                // Theme wallpaper background
                themeProvider.drawWallpaper(canvas, targetWidth, pageH);

                // Date header pill ("Today" / chat date)
                drawDateHeaderOnCanvas(canvas, formatDateHeader(pageItems), targetWidth, topPad);

                // Bubbles
                int y = topPad + headerHeight;
                for (int idx : pageIndices) {
                    ChatMessageCell cell = measuredCells.get(idx);
                    EditableItem it = items.get(idx);
                    canvas.save();
                    canvas.translate(0, y);
                    cell.draw(canvas);
                    if (!it.redactedRanges.isEmpty()) {
                        drawStaticSpoilerDust(canvas, cell, it);
                    }
                    canvas.restore();
                    y += cellHeights.get(idx);
                }

                // Footer ("Lagram" + plane icon in incoming bubble tint)
                drawFooterOnCanvas(canvas, targetWidth, pageH - footerHeight - dp(2), footerHeight);
                renderedBitmaps.add(bmp);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        if (renderedBitmaps.isEmpty()) {
            exporting = false;
            shareButton.setAlpha(1f);
            saveButton.setAlpha(1f);
            return;
        }

        final File cacheDir = context.getCacheDir();
        final long stamp = System.currentTimeMillis();
        Utilities.globalQueue.postRunnable(() -> {
            final File outDir = new File(cacheDir, "lagram_screenshots");
            if (!outDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outDir.mkdirs();
            } else {
                // Prune temporary screenshots older than 24 hours to prevent cache bloat
                File[] existing = outDir.listFiles();
                if (existing != null) {
                    long cutoff = stamp - 86_400_000L;
                    for (File oldFile : existing) {
                        if (oldFile.isFile() && oldFile.lastModified() < cutoff) {
                            //noinspection ResultOfMethodCallIgnored
                            oldFile.delete();
                        }
                    }
                }
            }

            final ArrayList<String> renderedPaths = new ArrayList<>(renderedBitmaps.size());
            for (int p = 0; p < renderedBitmaps.size(); p++) {
                Bitmap bmp = renderedBitmaps.get(p);
                try {
                    File file = new File(outDir, "lagram_shot_" + stamp + "_" + p + ".png");
                    try (FileOutputStream fos = new FileOutputStream(file)) {
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
                        fos.flush();
                    }
                    renderedPaths.add(file.getAbsolutePath());
                } catch (Throwable e) {
                    FileLog.e(e);
                } finally {
                    if (bmp != null && !bmp.isRecycled()) {
                        bmp.recycle();
                    }
                }
            }

            AndroidUtilities.runOnUIThread(() -> {
                exporting = false;
                if (shareButton != null) shareButton.setAlpha(1f);
                if (saveButton != null) saveButton.setAlpha(1f);
                if (!isShowing() || renderedPaths.isEmpty() || parentChat.getParentActivity() == null) {
                    return;
                }
                if (saveOnlyToGallery) {
                    for (int i = 0; i < renderedPaths.size(); i++) {
                        MediaController.saveFile(renderedPaths.get(i), parentChat.getParentActivity(), 0, null, "image/png");
                    }
                    dismiss();
                    parentChat.showLagramScreenshotSentBanner(LocaleController.getString(R.string.LagramScreenshotSaved));
                    return;
                }
                openNativeChatSharePicker(renderedPaths);
            });
        });
    }

    private void drawDateHeaderOnCanvas(Canvas canvas, String dateText, int width, int topY) {
        if (TextUtils.isEmpty(dateText)) return;
        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setTextSize(dp(12.5f));
        textPaint.setTypeface(AndroidUtilities.bold());
        textPaint.setColor(0xFFFFFFFF);
        float tw = textPaint.measureText(dateText);
        float pillW = tw + dp(20);
        float pillH = dp(24);
        float left = (width - pillW) * 0.5f;

        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setColor(themeProvider.getDatePillBgColor());
        RectF rect = new RectF(left, topY, left + pillW, topY + pillH);
        canvas.drawRoundRect(rect, pillH * 0.5f, pillH * 0.5f, bgPaint);

        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float textY = rect.centerY() - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText(dateText, left + dp(10), textY, textPaint);
    }

    private void drawFooterOnCanvas(Canvas canvas, int width, int topY, int height) {
        int color = themeProvider.getFooterTintColor();
        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setTextSize(dp(14));
        textPaint.setTypeface(AndroidUtilities.bold());
        textPaint.setColor(color);
        textPaint.setAlpha(215);

        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float cy = topY + height * 0.5f;
        float textY = cy - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText("Lagram", dp(16), textY, textPaint);

        // Paper-plane vector mark on right
        float iconSize = dp(18);
        float rx = width - dp(16) - iconSize;
        float ry = cy - iconSize * 0.5f;
        Path plane = new Path();
        plane.moveTo(rx, ry + iconSize * 0.45f);
        plane.lineTo(rx + iconSize, ry);
        plane.lineTo(rx + iconSize * 0.72f, ry + iconSize);
        plane.lineTo(rx + iconSize * 0.42f, ry + iconSize * 0.62f);
        plane.close();

        Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        iconPaint.setColor(color);
        iconPaint.setAlpha(215);
        canvas.drawPath(plane, iconPaint);
    }

    /**
     * Draws still spoiler dust dots over redacted fragments so exported bitmaps never rely on
     * animated particle layers and keep censored text cleanly concealed.
     */
    private void drawStaticSpoilerDust(Canvas canvas, ChatMessageCell cell, EditableItem item) {
        int bgColor = item.workingCopy.isOutOwner()
                ? themeProvider.getColor(Theme.key_chat_outBubble)
                : themeProvider.getColor(Theme.key_chat_inBubble);
        int dotColor = item.workingCopy.isOutOwner()
                ? themeProvider.getColor(Theme.key_chat_messageTextOut)
                : themeProvider.getColor(Theme.key_chat_messageTextIn);

        Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dotPaint.setColor(dotColor);

        int bx = cell.getBackgroundDrawableLeft() + dp(12);
        int br = cell.getBackgroundDrawableRight() - dp(12);
        int bt = cell.getBackgroundDrawableTop() + dp(8);
        int bb = cell.getBackgroundDrawableBottom() - dp(20);
        if (br <= bx || bb <= bt) return;

        Random rnd = new Random(item.original.getId() * 31L + item.redactedRanges.size());
        int totalLen = Math.max(1, item.original.messageOwner != null && item.original.messageOwner.message != null
                ? item.original.messageOwner.message.length() : 1);

        Paint coverPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        coverPaint.setColor(bgColor);
        RectF patchRect = new RectF();

        ArrayList<MessageObject.TextLayoutBlock> blocks = cell.getMessageObject() != null
                ? cell.getMessageObject().textLayoutBlocks
                : null;
        boolean drewExact = false;
        if (blocks != null && !blocks.isEmpty()) {
            for (int i = 0; i < item.redactedRanges.size(); i++) {
                int[] range = item.redactedRanges.get(i);
                int rStart = range[0];
                int rEnd = range[1];
                for (int b = 0; b < blocks.size(); b++) {
                    MessageObject.TextLayoutBlock block = blocks.get(b);
                    if (block == null || block.textLayout == null) continue;
                    int bStart = block.charactersOffset;
                    int bEnd = block.charactersEnd;
                    if (rEnd <= bStart || rStart >= bEnd) continue;
                    int localStart = Math.max(0, rStart - bStart);
                    int localEnd = Math.min(block.textLayout.getText().length(), rEnd - bStart);
                    if (localEnd <= localStart) continue;

                    float blockTop = cell.textY + block.textYOffset(blocks);
                    int lineStart = block.textLayout.getLineForOffset(localStart);
                    int lineEnd = block.textLayout.getLineForOffset(Math.max(localStart, localEnd - 1));
                    for (int line = lineStart; line <= lineEnd; line++) {
                        int segStart = (line == lineStart) ? localStart : block.textLayout.getLineStart(line);
                        int segEnd = (line == lineEnd) ? localEnd : block.textLayout.getLineVisibleEnd(line);
                        float x1 = cell.textX + block.textLayout.getPrimaryHorizontal(segStart);
                        float x2 = (line == lineEnd)
                                ? cell.textX + block.textLayout.getPrimaryHorizontal(segEnd)
                                : cell.textX + block.textLayout.getLineRight(line);
                        float rx1 = Math.max(bx, Math.min(x1, x2) - dp(2));
                        float rx2 = Math.min(br, Math.max(x1, x2) + dp(2));
                        float ry1 = blockTop + block.textLayout.getLineTop(line) - dp(1);
                        float ry2 = blockTop + block.textLayout.getLineBottom(line) + dp(1);
                        if (rx2 - rx1 < dp(8)) {
                            rx2 = Math.min(br, rx1 + dp(12));
                        }
                        if (rx2 <= rx1 || ry2 <= ry1) continue;
                        patchRect.set(rx1, ry1, rx2, ry2);
                        drawDustPatch(canvas, patchRect, coverPaint, dotPaint, rnd);
                        drewExact = true;
                    }
                }
            }
        }

        if (!drewExact) {
            for (int i = 0; i < item.redactedRanges.size(); i++) {
                int[] range = item.redactedRanges.get(i);
                float startFrac = Math.max(0f, Math.min(1f, range[0] / (float) totalLen));
                float endFrac = Math.max(startFrac + 0.06f, Math.min(1f, range[1] / (float) totalLen));
                float ry1 = bt + (bb - bt) * startFrac * 0.65f;
                float ry2 = Math.min(bb, Math.max(ry1 + dp(18), bt + (bb - bt) * endFrac));
                float rx1 = bx + (br - bx) * (startFrac * 0.35f);
                float rx2 = Math.min(br, Math.max(rx1 + dp(48), bx + (br - bx) * Math.min(1f, endFrac + 0.25f)));
                patchRect.set(rx1, ry1, rx2, ry2);
                drawDustPatch(canvas, patchRect, coverPaint, dotPaint, rnd);
            }
        }
    }

    private void drawDustPatch(Canvas canvas, RectF rect, Paint coverPaint, Paint dotPaint, Random rnd) {
        canvas.drawRoundRect(rect, dp(5), dp(5), coverPaint);
        float w = rect.width();
        float h = rect.height();
        int dotCount = (int) Math.max(20, (w * h) / dp(11));
        dotCount = Math.min(dotCount, 240);
        for (int d = 0; d < dotCount; d++) {
            float px = rect.left + rnd.nextFloat() * w;
            float py = rect.top + rnd.nextFloat() * h;
            dotPaint.setAlpha(75 + rnd.nextInt(145));
            canvas.drawCircle(px, py, dp(0.75f + rnd.nextFloat() * 0.85f), dotPaint);
        }
    }

    private void openNativeChatSharePicker(ArrayList<String> paths) {
        if (parentChat.getParentActivity() == null) return;
        final Context ctx = parentChat.getParentActivity();
        final boolean isDark = Theme.isCurrentThemeDark();
        final BottomSheet shareSheet = new BottomSheet(ctx, true, parentChat.getResourceProvider());
        shareSheet.setApplyTopPadding(false);
        shareSheet.setApplyBottomPadding(false);
        shareSheet.setBackgroundColor(isDark ? 0xFF141417 : 0xFFFFFFFF);

        // Collect Saved Messages first, then recent dialogs
        final long selfId = parentChat.getUserConfig().getClientUserId();
        final ArrayList<Long> allDialogIds = new ArrayList<>();
        allDialogIds.add(selfId);
        ArrayList<TLRPC.Dialog> recent = parentChat.getMessagesController().getAllDialogs();
        if (recent != null) {
            for (int i = 0; i < recent.size() && allDialogIds.size() < 48; i++) {
                TLRPC.Dialog d = recent.get(i);
                if (d != null && d.id != selfId && d.id != 0 && !(d instanceof TLRPC.TL_dialogFolder)) {
                    allDialogIds.add(d.id);
                }
            }
        }
        final ArrayList<Long> filteredIds = new ArrayList<>(allDialogIds);
        final java.util.LinkedHashSet<Long> selectedIds = new java.util.LinkedHashSet<>();

        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(0, dp(10), 0, dp(14));

        // Header: [X]  Share with / dynamic recipient subtitle
        FrameLayout header = new FrameLayout(ctx);
        header.setPadding(dp(14), dp(4), dp(14), dp(10));

        ImageView closeBtn = createCircleIconButton(ctx, R.drawable.msg_close);
        closeBtn.setOnClickListener(v -> shareSheet.dismiss());
        header.addView(closeBtn, LayoutHelper.createFrame(36, 36, Gravity.LEFT | Gravity.CENTER_VERTICAL));

        LinearLayout shareTitleBox = new LinearLayout(ctx);
        shareTitleBox.setOrientation(LinearLayout.VERTICAL);
        shareTitleBox.setGravity(Gravity.CENTER);

        TextView titleView = new TextView(ctx);
        titleView.setText(LocaleController.getString(R.string.LagramScreenshotShareWith));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(isDark ? 0xFFFFFFFF : 0xFF111114);
        shareTitleBox.addView(titleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        TextView shareSubtitleView = new TextView(ctx);
        shareSubtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        shareSubtitleView.setTextColor(0xFF8E8E93);
        shareSubtitleView.setSingleLine(true);
        shareSubtitleView.setEllipsize(TextUtils.TruncateAt.END);
        shareTitleBox.addView(shareSubtitleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));

        header.addView(shareTitleBox, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 44, 0, 44, 0));
        container.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // Search pill with icon (matching reference 00:23-00:24)
        LinearLayout searchWrap = new LinearLayout(ctx);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setPadding(dp(12), 0, dp(12), 0);
        GradientDrawable searchBg = new GradientDrawable();
        searchBg.setCornerRadius(dp(20));
        searchBg.setColor(isDark ? 0xFF202126 : 0xFFF2F2F7);
        searchWrap.setBackground(searchBg);

        ImageView searchIcon = new ImageView(ctx);
        searchIcon.setImageResource(R.drawable.msg_search);
        searchIcon.setColorFilter(new PorterDuffColorFilter(0xFF8E8E93, PorterDuff.Mode.SRC_IN));
        searchWrap.addView(searchIcon, LayoutHelper.createLinear(18, 18, 0, 0, 8, 0));

        EditText searchInput = new EditText(ctx);
        searchInput.setHint(LocaleController.getString(R.string.Search));
        searchInput.setHintTextColor(0xFF8E8E93);
        searchInput.setTextColor(isDark ? 0xFFFFFFFF : 0xFF111114);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setPadding(0, dp(8), 0, dp(8));
        searchWrap.addView(searchInput, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f));
        container.addView(searchWrap, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 16, 0, 16, 12));

        // Caption & Send button with circular counter badge (matching reference 00:24)
        EditText captionInput = new EditText(ctx);
        captionInput.setHint(LocaleController.getString(R.string.AddCaption));
        captionInput.setHintTextColor(0xFF8E8E93);
        captionInput.setTextColor(isDark ? 0xFFFFFFFF : 0xFF111114);
        captionInput.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        captionInput.setMaxLines(2);
        captionInput.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable capBg = new GradientDrawable();
        capBg.setCornerRadius(dp(20));
        capBg.setColor(isDark ? 0xFF202126 : 0xFFF2F2F7);
        captionInput.setBackground(capBg);

        LinearLayout sendBtn = new LinearLayout(ctx);
        sendBtn.setOrientation(LinearLayout.HORIZONTAL);
        sendBtn.setGravity(Gravity.CENTER);
        GradientDrawable sendBg = new GradientDrawable();
        sendBg.setCornerRadius(dp(25));
        sendBg.setColor(themeProvider.getAccentColor());
        sendBtn.setBackground(sendBg);

        TextView sendLabel = new TextView(ctx);
        sendLabel.setText(LocaleController.getString(R.string.Send));
        sendLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
        sendLabel.setTypeface(AndroidUtilities.bold());
        sendLabel.setTextColor(0xFFFFFFFF);
        sendBtn.addView(sendLabel, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        TextView sendCountBadge = new TextView(ctx);
        sendCountBadge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        sendCountBadge.setTypeface(AndroidUtilities.bold());
        sendCountBadge.setTextColor(themeProvider.getAccentColor());
        sendCountBadge.setGravity(Gravity.CENTER);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setShape(GradientDrawable.OVAL);
        badgeBg.setColor(0xFFFFFFFF);
        sendCountBadge.setBackground(badgeBg);
        sendBtn.addView(sendCountBadge, LayoutHelper.createLinear(21, 21, 7, 0, 0, 0));

        Runnable updateSendBtn = () -> {
            int n = selectedIds.size();
            sendBtn.setEnabled(n > 0);
            sendBtn.setAlpha(n > 0 ? 1f : 0.45f);
            if (n > 0) {
                sendCountBadge.setVisibility(View.VISIBLE);
                sendCountBadge.setText(String.valueOf(n));
                long firstId = selectedIds.iterator().next();
                String firstName = resolveDialogDisplayName(firstId);
                shareSubtitleView.setText(n == 1 ? firstName : firstName + " +" + (n - 1));
            } else {
                sendCountBadge.setVisibility(View.GONE);
                shareSubtitleView.setText(LocaleController.getString(R.string.SelectChats));
            }
        };
        updateSendBtn.run();

        // 4-column avatar grid matching video 00:23-00:24
        RecyclerView grid = new RecyclerView(ctx);
        grid.setLayoutManager(new GridLayoutManager(ctx, 4));
        grid.setPadding(dp(10), 0, dp(10), dp(6));
        grid.setClipToPadding(false);

        RecyclerView.Adapter<RecyclerView.ViewHolder> gridAdapter = new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                LinearLayout cell = new LinearLayout(parent.getContext());
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(dp(4), dp(6), dp(4), dp(8));

                FrameLayout avaWrap = new FrameLayout(parent.getContext());
                BackupImageView ava = new BackupImageView(parent.getContext());
                ava.setRoundRadius(dp(27));
                avaWrap.addView(ava, LayoutHelper.createFrame(54, 54, Gravity.CENTER));

                View checkRing = new View(parent.getContext());
                avaWrap.addView(checkRing, LayoutHelper.createFrame(58, 58, Gravity.CENTER));

                ImageView checkBadge = new ImageView(parent.getContext());
                checkBadge.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                checkBadge.setImageResource(R.drawable.msg_select);
                checkBadge.setColorFilter(new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN));
                checkBadge.setPadding(dp(3), dp(3), dp(3), dp(3));
                GradientDrawable checkBadgeBg = new GradientDrawable();
                checkBadgeBg.setShape(GradientDrawable.OVAL);
                checkBadgeBg.setColor(themeProvider.getAccentColor());
                checkBadgeBg.setStroke(dp(2), isDark ? 0xFF141417 : 0xFFFFFFFF);
                checkBadge.setBackground(checkBadgeBg);
                checkBadge.setVisibility(View.GONE);
                avaWrap.addView(checkBadge, LayoutHelper.createFrame(20, 20, Gravity.RIGHT | Gravity.BOTTOM, 0, 0, 1, 1));

                cell.addView(avaWrap, LayoutHelper.createLinear(60, 60));

                TextView nameTv = new TextView(parent.getContext());
                nameTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
                nameTv.setTextColor(isDark ? 0xFFE5E5EA : 0xFF1C1C1E);
                nameTv.setGravity(Gravity.CENTER);
                nameTv.setMaxLines(2);
                nameTv.setEllipsize(TextUtils.TruncateAt.END);
                cell.addView(nameTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 5, 0, 0));

                AvatarDrawable ad = new AvatarDrawable();
                GradientDrawable ring = new GradientDrawable();
                ring.setShape(GradientDrawable.OVAL);
                ring.setStroke(dp(2.5f), themeProvider.getAccentColor());
                ring.setColor(0x00000000);
                cell.setTag(new Object[]{ava, checkRing, nameTv, ad, ring, checkBadge});
                return new RecyclerListView.Holder(cell);
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                long did = filteredIds.get(position);
                Object[] refs = (Object[]) holder.itemView.getTag();
                BackupImageView ava = (BackupImageView) refs[0];
                View checkRing = (View) refs[1];
                TextView nameTv = (TextView) refs[2];
                AvatarDrawable ad = (AvatarDrawable) refs[3];
                GradientDrawable ring = (GradientDrawable) refs[4];
                ImageView checkBadge = (ImageView) refs[5];
                if (did == selfId) {
                    ad.setAvatarType(AvatarDrawable.AVATAR_TYPE_SAVED);
                    ava.setImageDrawable(ad);
                    nameTv.setText(LocaleController.getString(R.string.SavedMessages));
                } else if (did > 0) {
                    TLRPC.User u = parentChat.getMessagesController().getUser(did);
                    ad.setInfo(u);
                    ava.setForUserOrChat(u, ad);
                    nameTv.setText(u != null ? UserObject.getFirstName(u) : "");
                } else {
                    TLRPC.Chat ch = parentChat.getMessagesController().getChat(-did);
                    ad.setInfo(ch);
                    ava.setForUserOrChat(ch, ad);
                    nameTv.setText(ch != null ? ch.title : "");
                }

                boolean isSel = selectedIds.contains(did);
                if (isSel) {
                    checkRing.setBackground(ring);
                    checkBadge.setVisibility(View.VISIBLE);
                    ava.setScaleX(0.92f);
                    ava.setScaleY(0.92f);
                } else {
                    checkRing.setBackground(null);
                    checkBadge.setVisibility(View.GONE);
                    ava.setScaleX(1f);
                    ava.setScaleY(1f);
                }

                holder.itemView.setOnClickListener(v -> {
                    if (selectedIds.contains(did)) {
                        selectedIds.remove(did);
                    } else {
                        selectedIds.add(did);
                    }
                    notifyItemChanged(holder.getAdapterPosition());
                    updateSendBtn.run();
                });
            }

            @Override
            public int getItemCount() {
                return filteredIds.size();
            }
        };
        grid.setAdapter(gridAdapter);
        container.addView(grid, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 220));

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s1, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s1, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable e1) {
                String q = e1 != null ? e1.toString().trim().toLowerCase() : "";
                filteredIds.clear();
                for (int i = 0; i < allDialogIds.size(); i++) {
                    long did = allDialogIds.get(i);
                    if (q.isEmpty() || resolveDialogDisplayName(did).toLowerCase().contains(q)) {
                        filteredIds.add(did);
                    }
                }
                gridAdapter.notifyDataSetChanged();
            }
        });

        container.addView(captionInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 4, 16, 10));
        container.addView(sendBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50, 16, 0, 16, 4));

        sendBtn.setOnClickListener(v -> {
            if (selectedIds.isEmpty()) return;
            AccountInstance accountInstance = AccountInstance.getInstance(currentAccount);
            String cap = captionInput.getText() != null ? captionInput.getText().toString().trim() : "";
            ArrayList<Long> targetList = new ArrayList<>(selectedIds);
            String firstRecipient = resolveDialogDisplayName(targetList.get(0));
            for (int t = 0; t < targetList.size(); t++) {
                ArrayList<SendMessagesHelper.SendingMediaInfo> mediaList = new ArrayList<>(paths.size());
                for (int i = 0; i < paths.size(); i++) {
                    SendMessagesHelper.SendingMediaInfo info = new SendMessagesHelper.SendingMediaInfo();
                    info.path = paths.get(i);
                    info.uri = Uri.fromFile(new File(paths.get(i)));
                    if (i == 0 && !TextUtils.isEmpty(cap)) {
                        info.caption = cap;
                    }
                    mediaList.add(info);
                }
                SendMessagesHelper.prepareSendingMedia(
                        accountInstance,
                        mediaList,
                        targetList.get(t),
                        null, null, null, null,
                        false,
                        paths.size() > 1,
                        null,
                        true,
                        0, 0, 0, true,
                        null, null, 0, false, 0, 0, null
                );
            }
            shareSheet.dismiss();
            LagramScreenshotEditorSheet.this.dismiss();

            final String sentText;
            if (targetList.size() == 1) {
                sentText = paths.size() > 1
                        ? LocaleController.formatString(R.string.LagramScreenshotsSentTo, firstRecipient)
                        : LocaleController.formatString(R.string.LagramScreenshotSentTo, firstRecipient);
            } else {
                sentText = paths.size() > 1
                        ? LocaleController.formatString(R.string.LagramScreenshotsSentToMany, firstRecipient, targetList.size() - 1)
                        : LocaleController.formatString(R.string.LagramScreenshotSentToMany, firstRecipient, targetList.size() - 1);
            }
            AndroidUtilities.runOnUIThread(() -> parentChat.showLagramScreenshotSentBanner(sentText), 180);
        });

        shareSheet.setCustomView(container);
        parentChat.showDialog(shareSheet);
    }

    private String resolveDialogDisplayName(long did) {
        if (did == parentChat.getUserConfig().getClientUserId()) {
            return LocaleController.getString(R.string.SavedMessages);
        }
        if (did > 0) {
            TLRPC.User user = parentChat.getMessagesController().getUser(did);
            if (user != null) return UserObject.getFirstName(user);
        } else {
            TLRPC.Chat chat = parentChat.getMessagesController().getChat(-did);
            if (chat != null && !TextUtils.isEmpty(chat.title)) return chat.title;
        }
        return LocaleController.getString(R.string.SavedMessages);
    }

    /**
     * Rounded preview container drawing the active theme wallpaper, date pill, scrollable real
     * ChatMessageCells, conditional top/bottom scroll fades, and Lagram footer.
     */
    private class PreviewCanvasFrame extends FrameLayout {
        private final TextView dateHeaderView;
        private final TextView footerBrandView;
        private final ImageView footerIconView;
        PreviewCanvasFrame(Context context) {
            super(context);
            setWillNotDraw(false);
            setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(22));
                }
            });
            setClipToOutline(true);

            LinearLayout contentCol = new LinearLayout(context);
            contentCol.setOrientation(LinearLayout.VERTICAL);

            // Date header pill
            dateHeaderView = new TextView(context);
            dateHeaderView.setText(formatDateHeader(items));
            dateHeaderView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            dateHeaderView.setTypeface(AndroidUtilities.bold());
            dateHeaderView.setTextColor(0xFFFFFFFF);
            dateHeaderView.setPadding(dp(11), dp(4), dp(11), dp(4));
            contentCol.addView(dateHeaderView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 10, 0, 4));

            // Messages RecyclerListView + conditional scroll fades
            FrameLayout listWrap = new FrameLayout(context);
            messagesRecycler = new RecyclerListView(context);
            messagesRecycler.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
            messagesRecycler.setOverScrollMode(View.OVER_SCROLL_NEVER);
            messagesRecycler.setClipToPadding(false);
            messagesRecycler.setPadding(0, dp(4), 0, dp(4));
            messagesAdapter = new MessagesAdapter();
            messagesRecycler.setAdapter(messagesAdapter);
            messagesRecycler.setOnItemClickListener((view, position) -> showCutTextDialog(position));

            // Swipe left to remove a message with crossed-out eye indicator
            ItemTouchHelper swipeHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
                private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                private final Paint eyePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                private final RectF eyeRect = new RectF();

                @Override
                public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh, @NonNull RecyclerView.ViewHolder target) {
                    return false;
                }

                @Override
                public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                    int pos = viewHolder.getAdapterPosition();
                    if (pos >= 0 && pos < items.size()) {
                        items.remove(pos);
                        messagesAdapter.notifyItemRemoved(pos);
                        if (pos > 0) messagesAdapter.notifyItemChanged(pos - 1);
                        if (pos < items.size()) messagesAdapter.notifyItemChanged(pos);
                        dateHeaderView.setText(formatDateHeader(items));
                        updateHeaderCounts();
                        updateScrollFades();
                    }
                }

                @Override
                public void onChildDraw(@NonNull Canvas c, @NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh,
                                        float dX, float dY, int actionState, boolean isCurrentlyActive) {
                    super.onChildDraw(c, rv, vh, dX, dY, actionState, isCurrentlyActive);
                    if (dX < -dp(8)) {
                        View itemView = vh.itemView;
                        float progress = Math.min(1f, Math.abs(dX) / dp(72));
                        float cx = itemView.getRight() - dp(28);
                        float cy = itemView.getTop() + itemView.getHeight() * 0.5f;
                        float r = dp(17) * (0.75f + 0.25f * progress);
                        bgPaint.setColor(0xB8181A20);
                        bgPaint.setAlpha((int) (195 * progress));
                        c.drawCircle(cx, cy, r, bgPaint);
                        eyePaint.setColor(0x66FFFFFF);
                        eyePaint.setAlpha((int) (130 * progress));
                        eyePaint.setStyle(Paint.Style.STROKE);
                        eyePaint.setStrokeWidth(dp(1.1f));
                        c.drawCircle(cx, cy, r, eyePaint);

                        // Crossed-out eye vector
                        eyePaint.setColor(0xFFFFFFFF);
                        eyePaint.setAlpha((int) (255 * progress));
                        eyePaint.setStyle(Paint.Style.STROKE);
                        eyePaint.setStrokeWidth(dp(1.8f));
                        eyePaint.setStrokeCap(Paint.Cap.ROUND);
                        eyeRect.set(cx - dp(8), cy - dp(4.5f), cx + dp(8), cy + dp(4.5f));
                        c.drawOval(eyeRect, eyePaint);
                        c.drawCircle(cx, cy, dp(2), eyePaint);
                        c.drawLine(cx - dp(7), cy + dp(7), cx + dp(7), cy - dp(7), eyePaint);
                    }
                }
            });
            swipeHelper.attachToRecyclerView(messagesRecycler);

            listWrap.addView(messagesRecycler, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            topFadeView = new View(context);
            topFadeView.setAlpha(0f);
            listWrap.addView(topFadeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 22, Gravity.TOP));

            bottomFadeView = new View(context);
            bottomFadeView.setAlpha(0f);
            listWrap.addView(bottomFadeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 22, Gravity.BOTTOM));

            messagesRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    updateScrollFades();
                }
            });

            contentCol.addView(listWrap, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

            // Footer ("Lagram" + icon)
            FrameLayout footer = new FrameLayout(context);
            footer.setPadding(dp(14), dp(4), dp(14), dp(8));

            footerBrandView = new TextView(context);
            footerBrandView.setText("Lagram");
            footerBrandView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            footerBrandView.setTypeface(AndroidUtilities.bold());
            footer.addView(footerBrandView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL));

            footerIconView = new ImageView(context);
            footerIconView.setImageResource(R.drawable.msg_share);
            footerIconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            footer.addView(footerIconView, LayoutHelper.createFrame(18, 18, Gravity.RIGHT | Gravity.CENTER_VERTICAL));

            contentCol.addView(footer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 30));

            addView(contentCol, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            refreshTheme();
            post(this::updateScrollFades);
        }

        void refreshTheme() {
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setCornerRadius(dp(12));
            pillBg.setColor(themeProvider.getDatePillBgColor());
            dateHeaderView.setBackground(pillBg);

            int footerColor = themeProvider.getFooterTintColor();
            footerBrandView.setTextColor(footerColor);
            footerIconView.setColorFilter(new PorterDuffColorFilter(footerColor, PorterDuff.Mode.SRC_IN));

            int fadeBase = themeProvider.getActiveOption().getBgColors(themeProvider.isDarkMode())[0];
            topFadeView.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{ColorUtils.setAlphaComponent(fadeBase, 210), ColorUtils.setAlphaComponent(fadeBase, 0)}
            ));
            bottomFadeView.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.BOTTOM_TOP,
                    new int[]{ColorUtils.setAlphaComponent(fadeBase, 210), ColorUtils.setAlphaComponent(fadeBase, 0)}
            ));

            if (messagesAdapter != null) {
                messagesAdapter.notifyDataSetChanged();
            }
            invalidate();
        }

        void updateScrollFades() {
            if (messagesRecycler == null) return;
            boolean canUp = messagesRecycler.canScrollVertically(-1);
            boolean canDown = messagesRecycler.canScrollVertically(1);
            topFadeView.setAlpha(canUp ? 1f : 0f);
            bottomFadeView.setAlpha(canDown ? 1f : 0f);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            themeProvider.drawWallpaper(canvas, getWidth(), getHeight());
            super.dispatchDraw(canvas);
        }
    }

    private static final ChatMessageCell.ChatMessageCellDelegate PREVIEW_CELL_DELEGATE = new ChatMessageCell.ChatMessageCellDelegate() {
        @Override
        public boolean canPerformActions() {
            return false;
        }
    };

    private static final class PreviewChatMessageCell extends ChatMessageCell {
        PreviewChatMessageCell(Context context, int currentAccount, Theme.ResourcesProvider resourcesProvider) {
            super(context, currentAccount, false, null, resourcesProvider);
            setDelegate(PREVIEW_CELL_DELEGATE);
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent event) {
            // Let RecyclerListView handle tap-to-redact and ItemTouchHelper handle swipe-to-hide
            // without triggering ChatMessageCell's media/file/link click handlers.
            return false;
        }
    }

    private class MessagesAdapter extends RecyclerListView.SelectionAdapter {
        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ChatMessageCell cell = new PreviewChatMessageCell(parent.getContext(), currentAccount, themeProvider);
            cell.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(cell);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            ChatMessageCell cell = (ChatMessageCell) holder.itemView;
            EditableItem item = items.get(position);
            cell.setMessageObject(item.workingCopy, null, isBottomNear(position), isTopNear(position), position == 0);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private class ThemesAdapter extends RecyclerView.Adapter<ThemesAdapter.ThemeVH> {
        @NonNull
        @Override
        public ThemeVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ThemeSwatchView swatch = new ThemeSwatchView(parent.getContext());
            swatch.setLayoutParams(new RecyclerView.LayoutParams(dp(44), dp(44)));
            ThemeVH vh = new ThemeVH(swatch);
            swatch.setOnClickListener(v -> {
                int pos = vh.getAdapterPosition();
                if (pos < 0 || pos >= themeOptions.size() || pos == selectedThemeIndex) return;
                int old = selectedThemeIndex;
                selectedThemeIndex = pos;
                themeProvider.setThemeOption(themeOptions.get(selectedThemeIndex));
                previewContainer.refreshTheme();
                updateButtonStyles();
                notifyItemChanged(old);
                notifyItemChanged(selectedThemeIndex);
            });
            return vh;
        }

        @Override
        public void onBindViewHolder(@NonNull ThemeVH holder, int position) {
            LagramScreenshotThemeProvider.ThemeOption opt = themeOptions.get(position);
            holder.swatch.bind(opt, themeProvider.isDarkMode(), position == selectedThemeIndex);
        }

        @Override
        public int getItemCount() {
            return themeOptions.size();
        }

        class ThemeVH extends RecyclerView.ViewHolder {
            final ThemeSwatchView swatch;
            ThemeVH(ThemeSwatchView v) {
                super(v);
                this.swatch = v;
            }
        }
    }

    private static class ThemeSwatchView extends View {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int[] colors = new int[]{0xFF333333, 0xFF555555};
        private boolean selected;
        private int accentColor = 0xFF8ED462;
        private LinearGradient cachedShader;
        private int cachedW;
        private int cachedH;

        ThemeSwatchView(Context context) {
            super(context);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(dp(2.4f));
        }

        void bind(LagramScreenshotThemeProvider.ThemeOption opt, boolean dark, boolean selected) {
            this.colors = opt.getBgColors(dark);
            this.selected = selected;
            this.accentColor = opt.getAccent(dark);
            this.cachedShader = null;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float outerR = Math.min(cx, cy) - dp(2.5f);
            float innerR = selected ? outerR - dp(3.4f) : outerR - dp(1.2f);

            if (cachedShader == null || cachedW != getWidth() || cachedH != getHeight()) {
                cachedShader = new LinearGradient(
                        cx - innerR, cy - innerR, cx + innerR, cy + innerR,
                        colors, null, Shader.TileMode.CLAMP
                );
                cachedW = getWidth();
                cachedH = getHeight();
            }
            fillPaint.setShader(cachedShader);
            canvas.drawCircle(cx, cy, innerR, fillPaint);

            if (selected) {
                ringPaint.setColor(accentColor);
                canvas.drawCircle(cx, cy, outerR, ringPaint);
            } else {
                ringPaint.setColor(Theme.isCurrentThemeDark() ? 0x33FFFFFF : 0x22000000);
                ringPaint.setStrokeWidth(dp(1f));
                canvas.drawCircle(cx, cy, innerR, ringPaint);
                ringPaint.setStrokeWidth(dp(2.4f));
            }
        }
    }
}
