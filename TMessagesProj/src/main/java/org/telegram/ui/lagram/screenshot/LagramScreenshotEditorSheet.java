package org.telegram.ui.lagram.screenshot;

import org.telegram.tlgen.*;

import org.telegram.ui.lagram.LagramGraphite;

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
            boolean removedOverlap = false;
            for (int i = redactedRanges.size() - 1; i >= 0; i--) {
                int[] r = redactedRanges.get(i);
                if (r[0] < end && start < r[1]) {
                    redactedRanges.remove(i);
                    removedOverlap = true;
                }
            }
            if (!removedOverlap) {
                redactedRanges.add(new int[]{start, end});
            }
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
        root.setPadding(0, dp(16), 0, dp(16));

        // 1. Header (44dp circular glass buttons, 16dp side inset, 22dp bottom gap — exact PostShareImageScreen layout)
        FrameLayout header = new FrameLayout(context);
        header.setPadding(dp(16), 0, dp(16), 0);

        ImageView closeBtn = createCircleIconButton(context, R.drawable.msg_close, 22f);
        closeBtn.setContentDescription(LocaleController.getString(R.string.Close));
        closeBtn.setOnClickListener(v -> dismiss());
        header.addView(closeBtn, LayoutHelper.createFrame(44, 44, Gravity.LEFT | Gravity.CENTER_VERTICAL));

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
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        subtitleView.setTextColor(getThemedColor(Theme.key_dialogTextGray3));
        subtitleView.setSingleLine(true);
        titleBox.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));
        header.addView(titleBox, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 52, 0, 52, 0));

        dayNightButton = createCircleIconButton(context, initialDark ? R.drawable.menu_lightbulb : R.drawable.menu_night_mode_24, 22f);
        dayNightButton.setContentDescription(LocaleController.getString(R.string.LagramScreenshotToggleDayNight));
        dayNightButton.setOnClickListener(v -> toggleDayNight());
        header.addView(dayNightButton, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | Gravity.CENTER_VERTICAL));

        root.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44, 0, 0, 0, 22));

        // 2. Preview Card: blockWidth = screenWidth - 32dp, blockHeight = blockWidth + 40dp (clamped to fit sheet cleanly)
        // NOTE: LayoutHelper.createLinear expects DP (not px) — passing px multiplies by density twice!
        previewContainer = new PreviewCanvasFrame(context);
        float density = Math.max(1f, AndroidUtilities.density);
        int displayWidthDp = Math.round(AndroidUtilities.displaySize.x / density);
        int displayHeightDp = Math.round(AndroidUtilities.displaySize.y / density);
        int blockWidthDp = Math.max(260, displayWidthDp - 32);
        int desiredHeightDp = blockWidthDp + 40;
        int maxAllowedHeightDp = Math.max(280, displayHeightDp - 290);
        int previewHeightDp = Math.min(desiredHeightDp, maxAllowedHeightDp);
        root.addView(previewContainer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, previewHeightDp, 16, 0, 16, 20));

        // 3. Theme Circles Strip (40dp swatches, 4dp spacing, 14dp side padding, 16dp bottom gap)
        themesRecycler = new RecyclerView(context);
        themesRecycler.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false));
        themesRecycler.setOverScrollMode(View.OVER_SCROLL_NEVER);
        themesRecycler.setClipToPadding(false);
        themesRecycler.setPadding(dp(12), 0, dp(12), 0);
        themesAdapter = new ThemesAdapter();
        themesRecycler.setAdapter(themesAdapter);
        root.addView(themesRecycler, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 0, 0, 16));

        // 4. Thin 1px horizontal separator (16dp side inset, 20dp bottom gap — exact PostShareImageScreen layout)
        View separatorView = new View(context);
        separatorView.setBackgroundColor(Theme.isCurrentThemeDark() ? 0x1FFFFFFF : 0x1A000000);
        LinearLayout.LayoutParams sepLp = LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 16, 0, 16, 20);
        sepLp.height = Math.max(1, (int) Math.ceil(density * 0.5f));
        root.addView(separatorView, sepLp);

        // 5. Primary full-width pill button: Share Screen / Share N Screens (52dp height, 26dp radius, 24dp side inset)
        shareButton = new TextView(context);
        shareButton.setGravity(Gravity.CENTER);
        shareButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
        shareButton.setTypeface(AndroidUtilities.bold());
        shareButton.setTextColor(0xFFFFFFFF);
        shareButton.setOnClickListener(v -> exportAndShare(false));
        root.addView(shareButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 52, 24, 0, 24, 4));

        setCustomView(root);
        updateButtonStyles();
        updateHeaderCounts();
        loadTelegramChatThemes();
    }

    private int getSheetSurfaceColor() {
        return Theme.isCurrentThemeDark() ? 0xFF121214 : 0xFFFFFFFF;
    }

    private int getSheetAccentColor() {
        int accent = getThemedColor(Theme.key_featuredStickers_addButton);
        if (Color.alpha(accent) == 0) {
            accent = 0xFF007AFF;
        }
        return accent;
    }

    private ImageView createCircleIconButton(Context context, int iconRes, float radiusDp) {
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
                radiusDp,
                true,
                resourcesProvider
        );
        return btn;
    }

    private void updateButtonStyles() {
        GradientDrawable primaryBg = new GradientDrawable();
        primaryBg.setCornerRadius(dp(26));
        primaryBg.setColor(getSheetAccentColor());
        shareButton.setBackground(primaryBg);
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
                messagesAdapter.notifyItemChanged(position + 1);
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
                messagesAdapter.notifyItemChanged(position + 1);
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
                messagesAdapter.notifyItemChanged(position + 1);
            });
        }
        builder.show();
    }

    private boolean isRangeRedacted(EditableItem item, int start, int end) {
        for (int i = 0; i < item.redactedRanges.size(); i++) {
            int[] r = item.redactedRanges.get(i);
            if (r[0] < end && start < r[1]) return true;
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
            bg.setColor(LagramGraphite.enabled() ? LagramGraphite.surface(Theme.isCurrentThemeDark()) : (Theme.isCurrentThemeDark() ? 0xFF232328 : 0xFFEFEFF4));
            chip.setTextColor(LagramGraphite.enabled() ? LagramGraphite.ink(Theme.isCurrentThemeDark()) : (Theme.isCurrentThemeDark() ? 0xFFFFFFFF : 0xFF1C1C1E));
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

        final Context context = getContext();
        final int targetWidth = Math.min(MAX_EXPORT_HEIGHT_PX, Math.max(dp(360), AndroidUtilities.displaySize.x));
        final int maxPageHeight = Math.min(MAX_EXPORT_HEIGHT_PX, Math.max(dp(640), AndroidUtilities.displaySize.y));
        final int topPad = dp(8);
        final int headerHeight = dp(34);
        final int footerHeight = dp(20);
        final int bottomPad = dp(24); // footerBottomInset 12dp + footerSpacing 12dp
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

                // Footer ("Lagram" + Telegram plane logo in incoming bubble tint, 12dp bottom inset, 20dp side inset)
                drawFooterOnCanvas(canvas, targetWidth, pageH - footerHeight - dp(12), footerHeight);
                renderedBitmaps.add(bmp);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        if (renderedBitmaps.isEmpty()) {
            exporting = false;
            shareButton.setAlpha(1f);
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

    private static Path buildTelegramPlanePath(float width, float height) {
        // Exact 19x15 Telegram paper-plane SVG geometry from PostShareIcons.telegramLogo
        float sx = width / 19.0f;
        float sy = height / 15.0f;
        Path p = new Path();
        p.moveTo(1.23535f * sx, 6.44629f * sy);
        p.cubicTo(3.66113f * sx, 5.39811f * sy, 5.68262f * sx, 4.52214f * sy, 7.2998f * sx, 3.81836f * sy);
        p.cubicTo(8.91699f * sx, 3.12956f * sy, 10.1299f * sx, 2.61296f * sy, 10.9385f * sx, 2.26855f * sy);
        p.cubicTo(12.4958f * sx, 1.62467f * sy, 13.6712f * sx, 1.14551f * sy, 14.4648f * sx, 0.831055f * sy);
        p.cubicTo(15.2734f * sx, 0.516602f * sy, 15.8799f * sx, 0.299479f * sy, 16.2842f * sx, 0.179688f * sy);
        p.cubicTo(16.6436f * sx, 0.0598958f * sy, 16.9281f * sx, 0f, 17.1377f * sx, 0f);
        p.lineTo(17.1602f * sx, 0f);
        p.cubicTo(17.25f * sx, 0f, 17.3473f * sx, 0.0149739f * sy, 17.4521f * sx, 0.0449219f * sy);
        p.cubicTo(17.5869f * sx, 0.0748699f * sy, 17.6992f * sx, 0.127279f * sy, 17.7891f * sx, 0.202148f * sy);
        p.cubicTo(17.8639f * sx, 0.262044f * sy, 17.9238f * sx, 0.336914f * sy, 17.9688f * sx, 0.426758f * sy);
        p.cubicTo(17.9837f * sx, 0.486654f * sy, 18.0062f * sx, 0.561523f * sy, 18.0361f * sx, 0.651367f * sy);
        p.cubicTo(18.0361f * sx, 0.711263f * sy, 18.0436f * sx, 0.778646f * sy, 18.0586f * sx, 0.853516f * sy);
        p.cubicTo(18.0586f * sx, 0.943359f * sy, 18.0586f * sx, 1.02572f * sy, 18.0586f * sx, 1.10059f * sy);
        p.cubicTo(18.0586f * sx, 1.14551f * sy, 18.0586f * sx, 1.18294f * sy, 18.0586f * sx, 1.21289f * sy);
        p.cubicTo(18.0586f * sx, 1.24284f * sy, 18.0586f * sx, 1.27279f * sy, 18.0586f * sx, 1.30273f * sy);
        p.cubicTo(17.9388f * sx, 2.48568f * sy, 17.6618f * sx, 4.43978f * sy, 17.2275f * sx, 7.16504f * sy);
        p.cubicTo(16.8532f * sx, 9.42611f * sy, 16.5013f * sx, 11.4626f * sy, 16.1719f * sx, 13.2744f * sy);
        p.cubicTo(16.0671f * sx, 13.8434f * sy, 15.9023f * sx, 14.2777f * sy, 15.6777f * sx, 14.5771f * sy);
        p.cubicTo(15.498f * sx, 14.8167f * sy, 15.2809f * sx, 14.9515f * sy, 15.0264f * sx, 14.9814f * sy);
        p.cubicTo(14.9964f * sx, 14.9814f * sy, 14.974f * sx, 14.9814f * sy, 14.959f * sx, 14.9814f * sy);
        p.cubicTo(14.929f * sx, 14.9814f * sy, 14.8991f * sx, 14.9814f * sy, 14.8691f * sx, 14.9814f * sy);
        p.cubicTo(14.6595f * sx, 14.9814f * sy, 14.4499f * sx, 14.944f * sy, 14.2402f * sx, 14.8691f * sy);
        p.cubicTo(14.0456f * sx, 14.7943f * sy, 13.8434f * sx, 14.6969f * sy, 13.6338f * sx, 14.5771f * sy);
        p.cubicTo(13.484f * sx, 14.4873f * sy, 13.2819f * sx, 14.3525f * sy, 13.0273f * sx, 14.1729f * sy);
        p.cubicTo(12.7279f * sx, 13.9482f * sy, 12.5182f * sx, 13.7985f * sy, 12.3984f * sx, 13.7236f * sy);
        p.cubicTo(11.8893f * sx, 13.3942f * sy, 11.2604f * sx, 12.9749f * sy, 10.5117f * sx, 12.4658f * sy);
        p.cubicTo(9.74805f * sx, 11.9417f * sy, 9.13411f * sx, 11.5299f * sy, 8.66992f * sx, 11.2305f * sy);
        p.cubicTo(8.3405f * sx, 11.0059f * sy, 8.1084f * sx, 10.7887f * sy, 7.97363f * sx, 10.5791f * sy);
        p.cubicTo(7.85384f * sx, 10.3994f * sy, 7.80892f * sx, 10.2197f * sy, 7.83887f * sx, 10.04f * sy);
        p.cubicTo(7.86882f * sx, 9.87533f * sy, 7.96615f * sx, 9.69564f * sy, 8.13086f * sx, 9.50098f * sy);
        p.cubicTo(8.2207f * sx, 9.38118f * sy, 8.3929f * sx, 9.2015f * sy, 8.64746f * sx, 8.96191f * sy);
        p.cubicTo(8.7373f * sx, 8.88704f * sy, 8.80469f * sx, 8.82715f * sy, 8.84961f * sx, 8.78223f * sy);
        p.cubicTo(8.92448f * sx, 8.70736f * sy, 8.98438f * sx, 8.63997f * sy, 9.0293f * sx, 8.58008f * sy);
        p.cubicTo(9.05925f * sx, 8.55013f * sy, 9.486f * sx, 8.15332f * sy, 10.3096f * sx, 7.38965f * sy);
        p.cubicTo(11.238f * sx, 6.53613f * sy, 11.9492f * sx, 5.8623f * sy, 12.4434f * sx, 5.36816f * sy);
        p.cubicTo(13.207f * sx, 4.61947f * sy, 13.6038f * sx, 4.19271f * sy, 13.6338f * sx, 4.08789f * sy);
        p.cubicTo(13.6338f * sx, 4.05794f * sy, 13.6338f * sx, 4.02051f * sy, 13.6338f * sx, 3.97559f * sy);
        p.cubicTo(13.6188f * sx, 3.90072f * sy, 13.5889f * sx, 3.84082f * sy, 13.5439f * sx, 3.7959f * sy);
        p.cubicTo(13.499f * sx, 3.76595f * sy, 13.4466f * sx, 3.75098f * sy, 13.3867f * sx, 3.75098f * sy);
        p.cubicTo(13.3418f * sx, 3.75098f * sy, 13.2819f * sx, 3.75846f * sy, 13.207f * sx, 3.77344f * sy);
        p.cubicTo(13.1322f * sx, 3.78841f * sy, 12.5107f * sx, 4.18522f * sy, 11.3428f * sx, 4.96387f * sy);
        p.cubicTo(10.1898f * sx, 5.71257f * sy, 8.46777f * sx, 6.85807f * sy, 6.17676f * sx, 8.40039f * sy);
        p.cubicTo(5.84733f * sx, 8.63997f * sy, 5.53288f * sx, 8.81217f * sy, 5.2334f * sx, 8.91699f * sy);
        p.cubicTo(4.93392f * sx, 9.02181f * sy, 4.64941f * sx, 9.07422f * sy, 4.37988f * sx, 9.07422f * sy);
        p.cubicTo(4.11035f * sx, 9.07422f * sy, 3.71354f * sx, 9.00684f * sy, 3.18945f * sx, 8.87207f * sy);
        p.cubicTo(2.77018f * sx, 8.76725f * sy, 2.30599f * sx, 8.63249f * sy, 1.79688f * sx, 8.46777f * sy);
        p.cubicTo(1.87174f * sx, 8.49772f * sy, 1.67708f * sx, 8.43783f * sy, 1.21289f * sx, 8.28809f * sy);
        p.cubicTo(1.00326f * sx, 8.21322f * sy, 0.838542f * sx, 8.15332f * sy, 0.71875f * sx, 8.1084f * sy);
        p.cubicTo(0.56901f * sx, 8.0485f * sy, 0.441732f * sx, 7.98861f * sy, 0.336914f * sx, 7.92871f * sy);
        p.cubicTo(0.217122f * sx, 7.86882f * sy, 0.134766f * sx, 7.79395f * sy, 0.0898438f * sx, 7.7041f * sy);
        p.cubicTo(0.029948f * sx, 7.62923f * sy, 0f, 7.53939f * sy, 0f, 7.43457f * sy);
        p.cubicTo(0f, 7.4196f * sy, 0f, 7.41211f * sy, 0f, 7.41211f * sy);
        p.cubicTo(0f, 7.39714f * sy, 0f, 7.38216f * sy, 0f, 7.36719f * sy);
        p.cubicTo(0.0149739f * sx, 7.21745f * sy, 0.127279f * sx, 7.06771f * sy, 0.336914f * sx, 6.91797f * sy);
        p.cubicTo(0.54655f * sx, 6.76823f * sy, 0.846029f * sx, 6.611f * sy, 1.23535f * sx, 6.44629f * sy);
        p.close();
        return p;
    }

    private void drawFooterOnCanvas(Canvas canvas, int width, int topY, int height) {
        int color = themeProvider.getFooterTintColor();
        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setTextSize(dp(13.5f));
        textPaint.setTypeface(AndroidUtilities.bold());
        textPaint.setLetterSpacing(-0.04f);
        textPaint.setColor(color);

        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float cy = topY + height * 0.5f;
        float textY = cy - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText("Lagram", dp(20), textY, textPaint);

        float logoH = dp(16);
        float logoW = logoH * (19.0f / 15.0f);
        float rx = width - dp(20) - logoW;
        float ry = cy - logoH * 0.5f;

        Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        iconPaint.setStyle(Paint.Style.FILL);
        iconPaint.setColor(color);
        canvas.save();
        canvas.translate(rx, ry);
        canvas.drawPath(buildTelegramPlanePath(logoW, logoH), iconPaint);
        canvas.restore();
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
        ArrayList<TLGen_Dialog> recent = parentChat.getMessagesController().getAllDialogs();
        if (recent != null) {
            for (int i = 0; i < recent.size() && allDialogIds.size() < 48; i++) {
                TLGen_Dialog d = recent.get(i);
                if (d != null && d.id != selfId && d.id != 0 && !(d instanceof TLGen_Dialog_dialogFolder)) {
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

        ImageView closeBtn = createCircleIconButton(ctx, R.drawable.msg_close, 18f);
        closeBtn.setOnClickListener(v -> shareSheet.dismiss());
        header.addView(closeBtn, LayoutHelper.createFrame(36, 36, Gravity.LEFT | Gravity.CENTER_VERTICAL));

        ImageView saveGalleryBtn = createCircleIconButton(ctx, R.drawable.msg_download, 18f);
        saveGalleryBtn.setContentDescription(LocaleController.getString(R.string.SaveToGallery));
        saveGalleryBtn.setOnClickListener(v -> {
            if (parentChat.getParentActivity() == null) return;
            for (int i = 0; i < paths.size(); i++) {
                MediaController.saveFile(paths.get(i), parentChat.getParentActivity(), 0, null, "image/png");
            }
            shareSheet.dismiss();
            LagramScreenshotEditorSheet.this.dismiss();
            parentChat.showLagramScreenshotSentBanner(LocaleController.getString(R.string.LagramScreenshotSaved));
        });
        header.addView(saveGalleryBtn, LayoutHelper.createFrame(36, 36, Gravity.RIGHT | Gravity.CENTER_VERTICAL));

        LinearLayout shareTitleBox = new LinearLayout(ctx);
        shareTitleBox.setOrientation(LinearLayout.VERTICAL);
        shareTitleBox.setGravity(Gravity.CENTER);

        TextView titleView = new TextView(ctx);
        titleView.setText(LocaleController.getString(R.string.LagramScreenshotShareWith));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(LagramGraphite.enabled() ? LagramGraphite.ink(isDark) : (isDark ? 0xFFFFFFFF : 0xFF111114));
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
        searchBg.setColor(LagramGraphite.enabled() ? LagramGraphite.surface(isDark) : (isDark ? 0xFF202126 : 0xFFF2F2F7));
        searchWrap.setBackground(searchBg);

        ImageView searchIcon = new ImageView(ctx);
        searchIcon.setImageResource(R.drawable.msg_search);
        searchIcon.setColorFilter(new PorterDuffColorFilter(LagramGraphite.enabled() ? LagramGraphite.ink(isDark) : 0xFF8E8E93, PorterDuff.Mode.SRC_IN));
        searchWrap.addView(searchIcon, LayoutHelper.createLinear(18, 18, 0, 0, 8, 0));

        EditText searchInput = new EditText(ctx);
        searchInput.setHint(LocaleController.getString(R.string.Search));
        searchInput.setHintTextColor(LagramGraphite.enabled() ? LagramGraphite.secondary(isDark) : 0xFF8E8E93);
        searchInput.setTextColor(LagramGraphite.enabled() ? LagramGraphite.ink(isDark) : (isDark ? 0xFFFFFFFF : 0xFF111114));
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setPadding(0, dp(8), 0, dp(8));
        searchWrap.addView(searchInput, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f));
        container.addView(searchWrap, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 16, 0, 16, 12));

        // Caption & Send button with circular counter badge (matching reference 00:24)
        EditText captionInput = new EditText(ctx);
        captionInput.setHint(LocaleController.getString(R.string.AddCaption));
        captionInput.setHintTextColor(LagramGraphite.enabled() ? LagramGraphite.secondary(isDark) : 0xFF8E8E93);
        captionInput.setTextColor(LagramGraphite.enabled() ? LagramGraphite.ink(isDark) : (isDark ? 0xFFFFFFFF : 0xFF111114));
        captionInput.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        captionInput.setMaxLines(2);
        captionInput.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable capBg = new GradientDrawable();
        capBg.setCornerRadius(dp(20));
        capBg.setColor(LagramGraphite.enabled() ? LagramGraphite.surface(isDark) : (isDark ? 0xFF202126 : 0xFFF2F2F7));
        captionInput.setBackground(capBg);

        LinearLayout sendBtn = new LinearLayout(ctx);
        sendBtn.setOrientation(LinearLayout.HORIZONTAL);
        sendBtn.setGravity(Gravity.CENTER);
        GradientDrawable sendBg = new GradientDrawable();
        sendBg.setCornerRadius(dp(25));
        sendBg.setColor(getSheetAccentColor());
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
        sendCountBadge.setTextColor(getSheetAccentColor());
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
                checkBadgeBg.setColor(getSheetAccentColor());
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
                ring.setStroke(dp(2.5f), getSheetAccentColor());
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
                    TLGen_User u = parentChat.getMessagesController().getUser(did);
                    ad.setInfo(u);
                    ava.setForUserOrChat(u, ad);
                    nameTv.setText(u != null ? UserObject.getFirstName(u) : "");
                } else {
                    TLGen_Chat ch = parentChat.getMessagesController().getChat(-did);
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
            TLGen_User user = parentChat.getMessagesController().getUser(did);
            if (user != null) return UserObject.getFirstName(user);
        } else {
            TLGen_Chat chat = parentChat.getMessagesController().getChat(-did);
            if (chat != null && !TextUtils.isEmpty(chat.title)) return chat.title;
        }
        return LocaleController.getString(R.string.SavedMessages);
    }

    /**
     * Rounded preview container (32dp corners) matching PostShareMessagesView:
     * wallpaper -> bottom-aligned scrollable messages with inline date header -> 50dp outgoing-bubble fades -> overlay footer.
     */
    private class PreviewCanvasFrame extends FrameLayout {
        private final TextView footerBrandView;
        private final TelegramLogoView footerLogoView;

        PreviewCanvasFrame(Context context) {
            super(context);
            setWillNotDraw(false);
            setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(32));
                }
            });
            setClipToOutline(true);

            // Messages RecyclerListView (short content sits at bottom right above footer, matching PostShareMessagesView)
            messagesRecycler = new RecyclerListView(context);
            LinearLayoutManager lm = new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false);
            lm.setStackFromEnd(true);
            messagesRecycler.setLayoutManager(lm);
            messagesRecycler.setOverScrollMode(View.OVER_SCROLL_NEVER);
            messagesRecycler.setClipToPadding(false);
            // topPadding = 8dp; bottomPadding = footerBottomInset(12) + footerHeight(20) + footerSpacing(12) = 44dp
            messagesRecycler.setPadding(0, dp(8), 0, dp(44));
            messagesAdapter = new MessagesAdapter();
            messagesRecycler.setAdapter(messagesAdapter);
            messagesRecycler.setOnItemClickListener((view, position) -> {
                if (position > 0) {
                    showCutTextDialog(position - 1);
                }
            });

            // Swipe left to remove a message with crossed-out eye indicator (date header at pos 0 is not swipeable)
            ItemTouchHelper swipeHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
                private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                private final Paint eyePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                private final RectF eyeRect = new RectF();

                @Override
                public int getSwipeDirs(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                    if (viewHolder.getItemViewType() == MessagesAdapter.VIEW_TYPE_DATE_HEADER) {
                        return 0;
                    }
                    return super.getSwipeDirs(recyclerView, viewHolder);
                }

                @Override
                public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh, @NonNull RecyclerView.ViewHolder target) {
                    return false;
                }

                @Override
                public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                    int adapterPos = viewHolder.getAdapterPosition();
                    int itemIdx = adapterPos - 1;
                    if (itemIdx >= 0 && itemIdx < items.size()) {
                        items.remove(itemIdx);
                        messagesAdapter.notifyItemRemoved(adapterPos);
                        if (itemIdx > 0) messagesAdapter.notifyItemChanged(adapterPos - 1);
                        if (itemIdx < items.size()) messagesAdapter.notifyItemChanged(adapterPos);
                        if (items.isEmpty()) {
                            messagesAdapter.notifyItemRemoved(0);
                        } else {
                            messagesAdapter.notifyItemChanged(0); // refresh date pill if oldest message changed
                        }
                        updateHeaderCounts();
                        post(() -> updateScrollFades());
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
            addView(messagesRecycler, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            // 50dp top & bottom scroll fades (outgoing bubble tint at 60% -> 0%, matching PostShareMessagesView)
            topFadeView = new View(context);
            topFadeView.setAlpha(0f);
            topFadeView.setClickable(false);
            topFadeView.setFocusable(false);
            addView(topFadeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 50, Gravity.TOP));

            bottomFadeView = new View(context);
            bottomFadeView.setAlpha(0f);
            bottomFadeView.setClickable(false);
            bottomFadeView.setFocusable(false);
            addView(bottomFadeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 50, Gravity.BOTTOM));

            messagesRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    updateScrollFades();
                }
            });

            // Overlay footer ("Lagram" on left + exact Telegram plane logo on right, 12dp bottom inset, 20dp side inset)
            FrameLayout footer = new FrameLayout(context);
            footer.setClickable(false);
            footer.setFocusable(false);

            footerBrandView = new TextView(context);
            footerBrandView.setText("Lagram");
            footerBrandView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            footerBrandView.setTypeface(AndroidUtilities.bold());
            footerBrandView.setLetterSpacing(-0.04f);
            footer.addView(footerBrandView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL));

            footerLogoView = new TelegramLogoView(context);
            footer.addView(footerLogoView, LayoutHelper.createFrame(20, 16, Gravity.RIGHT | Gravity.CENTER_VERTICAL));

            addView(footer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 20, Gravity.BOTTOM, 20, 0, 20, 12));

            refreshTheme();
            post(this::updateScrollFades);
        }

        void refreshTheme() {
            int footerColor = themeProvider.getFooterTintColor();
            footerBrandView.setTextColor(footerColor);
            footerLogoView.setColor(footerColor);

            int fadeBase = themeProvider.getFadeTintColor();
            topFadeView.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{ColorUtils.setAlphaComponent(fadeBase, 153), ColorUtils.setAlphaComponent(fadeBase, 0)}
            ));
            bottomFadeView.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.BOTTOM_TOP,
                    new int[]{ColorUtils.setAlphaComponent(fadeBase, 153), ColorUtils.setAlphaComponent(fadeBase, 0)}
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

    private static final class TelegramLogoView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Path cachedPath;
        private int cachedW;
        private int cachedH;

        TelegramLogoView(Context context) {
            super(context);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFFFFFFF);
        }

        void setColor(int color) {
            if (paint.getColor() != color) {
                paint.setColor(color);
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (cachedPath == null || cachedW != w || cachedH != h) {
                cachedPath = buildTelegramPlanePath(w, h);
                cachedW = w;
                cachedH = h;
            }
            canvas.drawPath(cachedPath, paint);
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
        static final int VIEW_TYPE_DATE_HEADER = 0;
        static final int VIEW_TYPE_MESSAGE = 1;

        @Override
        public int getItemViewType(int position) {
            return position == 0 ? VIEW_TYPE_DATE_HEADER : VIEW_TYPE_MESSAGE;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return holder.getItemViewType() == VIEW_TYPE_MESSAGE;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == VIEW_TYPE_DATE_HEADER) {
                FrameLayout wrap = new FrameLayout(parent.getContext());
                wrap.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                wrap.setPadding(0, dp(6), 0, dp(6));

                TextView pill = new TextView(parent.getContext());
                pill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
                pill.setTypeface(AndroidUtilities.bold());
                pill.setTextColor(0xFFFFFFFF);
                pill.setPadding(dp(11), dp(4), dp(11), dp(4));
                wrap.addView(pill, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));
                wrap.setTag(pill);
                return new RecyclerListView.Holder(wrap);
            }
            ChatMessageCell cell = new PreviewChatMessageCell(parent.getContext(), currentAccount, themeProvider);
            cell.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(cell);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (getItemViewType(position) == VIEW_TYPE_DATE_HEADER) {
                TextView pill = (TextView) holder.itemView.getTag();
                if (items.isEmpty()) {
                    pill.setVisibility(View.GONE);
                } else {
                    pill.setVisibility(View.VISIBLE);
                    pill.setText(formatDateHeader(items));
                    GradientDrawable pillBg = new GradientDrawable();
                    pillBg.setCornerRadius(dp(12));
                    pillBg.setColor(themeProvider.getDatePillBgColor());
                    pill.setBackground(pillBg);
                }
                return;
            }
            int itemIdx = position - 1;
            ChatMessageCell cell = (ChatMessageCell) holder.itemView;
            EditableItem item = items.get(itemIdx);
            cell.setMessageObject(item.workingCopy, null, isBottomNear(itemIdx), isTopNear(itemIdx), itemIdx == 0);
        }

        @Override
        public int getItemCount() {
            return items.isEmpty() ? 0 : items.size() + 1;
        }
    }

    private class ThemesAdapter extends RecyclerView.Adapter<ThemesAdapter.ThemeVH> {
        @NonNull
        @Override
        public ThemeVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ThemeSwatchView swatch = new ThemeSwatchView(parent.getContext());
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(dp(40), dp(40));
            lp.leftMargin = dp(2);
            lp.rightMargin = dp(2);
            swatch.setLayoutParams(lp);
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
            holder.swatch.bind(opt, themeProvider.isDarkMode(), position == selectedThemeIndex, getSheetAccentColor());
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
        private int accentColor = 0xFF007AFF;
        private LinearGradient cachedShader;
        private int cachedW;
        private int cachedH;

        ThemeSwatchView(Context context) {
            super(context);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(dp(2.0f));
        }

        void bind(LagramScreenshotThemeProvider.ThemeOption opt, boolean dark, boolean selected, int ringAccentColor) {
            this.colors = opt.getBgColors(dark);
            this.selected = selected;
            this.accentColor = ringAccentColor;
            this.cachedShader = null;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float half = Math.min(cx, cy);
            // Exact PostShareColorButton geometry: 2dp ring at 1dp inset; inner circle at 4dp inset when selected vs 2dp unselected
            float ringR = half - dp(1.0f);
            float innerR = half - dp(selected ? 4.0f : 2.0f);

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
                canvas.drawCircle(cx, cy, ringR, ringPaint);
            }
        }
    }
}
