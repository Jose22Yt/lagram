package org.telegram.ui;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.EditText;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.SettingsSearchCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.lagram.LagramUniversalSettingsFragment;
import org.telegram.ui.lagram.LagramAppearanceActivity;
import org.telegram.ui.lagram.LagramBottomBarActivity;
import org.telegram.ui.lagram.LagramBubblesActivity;
import org.telegram.ui.lagram.LagramChatHeaderActivity;
import org.telegram.ui.lagram.LagramChatsActivity;
import org.telegram.ui.lagram.LagramFolderBarActivity;
import org.telegram.ui.lagram.LagramGeneralActivity;
import org.telegram.ui.lagram.LagramMediaActivity;
import org.telegram.ui.lagram.LagramPrivacyActivity;
import org.telegram.ui.lagram.LagramSettingsComponents;
import org.telegram.ui.lagram.LagramSettingsHeaderView;
import org.telegram.ui.lagram.LagramSettingsTransfer;
import org.telegram.utils.glass.GlassEngine;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;

public class LagramSettingsActivity extends LagramUniversalSettingsFragment {

    private static final int ID_CAT_GENERAL = 1;
    private static final int ID_CAT_APPEARANCE = 2;
    private static final int ID_CAT_CHATS = 3;
    private static final int ID_CAT_MEDIA = 4;
    private static final int ID_CAT_PRIVACY = 5;
    private static final int ID_CAT_BOTTOM_BAR = 7;
    private static final int ID_CAT_FOLDER_BAR = 8;
    private static final int ID_CAT_CHAT_HEADER = 9;
    private static final int ID_CAT_BUBBLES = 11;

    private static final int ID_GHOST_MASTER = 10;
    private static final int ID_BACKUP_EXPORT = 20;
    private static final int ID_BACKUP_IMPORT = 21;
    private static final int ID_BACKUP_RESET = 22;

    private static final int ID_LINK_GITHUB = 30;
    private static final int ID_LINK_DEVELOPER = 31;

    private static final int REQUEST_CODE_EXPORT_SETTINGS = 2401;
    private static final int REQUEST_CODE_IMPORT_SETTINGS = 2402;
    private static final int MAX_IMPORT_BYTES = 2 * 1024 * 1024;

    private ActionBarMenuItem searchItem;
    private String searchQuery;
    private ArrayList<SearchEntry> cachedSearchCatalog;
    private final ArrayList<SearchEntry> searchResults = new ArrayList<>();

    private static final class SearchEntry {
        final int id;
        final String title;
        final String subtitle;
        final String[] breadcrumbs;
        final int iconResId;
        final int targetCategory;

        SearchEntry(int id, int titleRes, int subtitleRes, String categoryName, int iconResId, int targetCategory) {
            this(id, LocaleController.getString(titleRes), subtitleRes != 0 ? LocaleController.getString(subtitleRes) : null, categoryName, iconResId, targetCategory);
        }

        SearchEntry(int id, String title, String subtitle, String categoryName, int iconResId, int targetCategory) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.breadcrumbs = new String[]{LocaleController.getString(R.string.LagramSettings), categoryName};
            this.iconResId = iconResId;
            this.targetCategory = targetCategory;
        }
    }

    private ArrayList<SearchEntry> buildCatalog() {
        ArrayList<SearchEntry> list = new ArrayList<>(80);
        String catGeneral = LocaleController.getString(R.string.LagramCategoryGeneral);
        String catAppearance = LocaleController.getString(R.string.LagramCategoryAppearance);
        String catChats = LocaleController.getString(R.string.LagramCategoryChats);
        String catMedia = LocaleController.getString(R.string.LagramCategoryMedia);
        String catPrivacy = LocaleController.getString(R.string.LagramCategoryPrivacy);

        // General
        list.add(new SearchEntry(102, R.string.LagramForcePerfClass, 0, catGeneral, R.drawable.msg_speed, ID_CAT_GENERAL));
        list.add(new SearchEntry(103, R.string.LagramDisableSponsored, 0, catGeneral, R.drawable.msg_speed, ID_CAT_GENERAL));
        list.add(new SearchEntry(104, R.string.LagramHideSimilarChannels, 0, catGeneral, R.drawable.msg_speed, ID_CAT_GENERAL));
        list.add(new SearchEntry(105, R.string.LagramShowJoinDate, 0, catGeneral, R.drawable.msg_speed, ID_CAT_GENERAL));
        list.add(new SearchEntry(106, R.string.LagramOpenArchiveOnPull, 0, catGeneral, R.drawable.msg_speed, ID_CAT_GENERAL));
        list.add(new SearchEntry(107, R.string.LagramHapticsLevel, 0, catGeneral, R.drawable.msg_speed, ID_CAT_GENERAL));
        list.add(new SearchEntry(108, R.string.LagramDiagnosticsTitle, R.string.LagramDiagnosticsSubtitle, catGeneral, R.drawable.msg_log, ID_CAT_GENERAL));

        // Glass & Appearance
        list.add(new SearchEntry(201, "Barra inferior", "Pestañas visibles, píldora Glass y etiquetas", catAppearance, R.drawable.msg_list, ID_CAT_BOTTOM_BAR));
        list.add(new SearchEntry(202, R.string.LagramAmoledSettings, 0, catAppearance, R.drawable.msg_theme, ID_CAT_APPEARANCE));
        list.add(new SearchEntry(203, R.string.LagramAnimationSpeed, 0, catAppearance, R.drawable.msg_theme, ID_CAT_APPEARANCE));
        list.add(new SearchEntry(204, R.string.LagramUseSystemFonts, 0, catAppearance, R.drawable.msg_theme, ID_CAT_APPEARANCE));
        list.add(new SearchEntry(205, R.string.LagramShowBubbleTails, 0, catAppearance, R.drawable.msg_theme, ID_CAT_BUBBLES));
        list.add(new SearchEntry(206, R.string.LagramGlassMessages, 0, catAppearance, R.drawable.msg_theme, ID_CAT_BUBBLES));
        list.add(new SearchEntry(207, R.string.LagramChatEdgeBlur, 0, catAppearance, R.drawable.msg_theme, ID_CAT_BUBBLES));
        list.add(new SearchEntry(208, R.string.LagramFolderTabsStyle, 0, catAppearance, R.drawable.msg_folders, ID_CAT_FOLDER_BAR));
        list.add(new SearchEntry(209, R.string.LagramShowFolderCounters, 0, catAppearance, R.drawable.msg_folders, ID_CAT_FOLDER_BAR));
        list.add(new SearchEntry(210, R.string.LagramRememberLastFolder, 0, catAppearance, R.drawable.msg_folders, ID_CAT_FOLDER_BAR));
        list.add(new SearchEntry(211, R.string.LagramChatHeaderTitle, R.string.LagramChatHeaderSummary, catAppearance, R.drawable.msg_discussion, ID_CAT_CHAT_HEADER));
        list.add(new SearchEntry(212, R.string.LagramHideStories, 0, catAppearance, R.drawable.msg_theme, ID_CAT_APPEARANCE));
        list.add(new SearchEntry(213, R.string.LagramHideAllChats, 0, catAppearance, R.drawable.msg_folders, ID_CAT_FOLDER_BAR));
        list.add(new SearchEntry(214, R.string.LagramHidePhoneNumber, 0, catAppearance, R.drawable.msg_theme, ID_CAT_APPEARANCE));
        list.add(new SearchEntry(215, R.string.LagramShowSeconds, 0, catAppearance, R.drawable.msg_theme, ID_CAT_APPEARANCE));
        list.add(new SearchEntry(216, R.string.LagramShowIdAndDc, 0, catAppearance, R.drawable.msg_theme, ID_CAT_APPEARANCE));

        // Chats & Message Focus
        list.add(new SearchEntry(301, R.string.LagramMessageFocus, R.string.LagramMessageFocusInfo, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(302, R.string.LagramMessageFocusBlur, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(303, R.string.LagramMessageFocusStyle, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(305, R.string.LagramDoubleTapOutgoing, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(306, R.string.LagramDoubleTapIncoming, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(307, R.string.LagramStickerSize, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(308, R.string.LagramGifSize, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(309, R.string.LagramDeleteEffect, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(310, R.string.LagramHideKeyboardOnScroll, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(311, R.string.LagramForwardWithoutQuote, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(312, R.string.LagramConfirmBeforeCall, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(313, R.string.LagramConfirmBeforeSendSticker, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(314, R.string.LagramShowPageUpButton, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(315, R.string.LagramUnlimitedSelection, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));
        list.add(new SearchEntry(316, R.string.LagramTextAppearAnimation, 0, catChats, R.drawable.msg_discussion, ID_CAT_CHATS));

        // Media
        list.add(new SearchEntry(403, R.string.LagramSendPhotosHd, 0, catMedia, R.drawable.msg_photos, ID_CAT_MEDIA));
        list.add(new SearchEntry(404, R.string.LagramRearCameraRound, 0, catMedia, R.drawable.msg_photos, ID_CAT_MEDIA));
        list.add(new SearchEntry(405, R.string.LagramAutoplayVoice, 0, catMedia, R.drawable.msg_photos, ID_CAT_MEDIA));
        list.add(new SearchEntry(406, R.string.LagramAutoplayRound, 0, catMedia, R.drawable.msg_photos, ID_CAT_MEDIA));
        list.add(new SearchEntry(407, R.string.LagramAutoplayMusic, 0, catMedia, R.drawable.msg_photos, ID_CAT_MEDIA));
        list.add(new SearchEntry(408, R.string.LagramMediaGlow, 0, catMedia, R.drawable.msg_photos, ID_CAT_MEDIA));

        // Privacy & Ghost Mode
        list.add(new SearchEntry(501, R.string.LagramGhostModeMaster, 0, catPrivacy, R.drawable.msg_secret, ID_CAT_PRIVACY));
        list.add(new SearchEntry(502, R.string.LagramGhostDontReadMessages, 0, catPrivacy, R.drawable.msg_secret, ID_CAT_PRIVACY));
        list.add(new SearchEntry(503, R.string.LagramGhostDontReadStories, 0, catPrivacy, R.drawable.msg_secret, ID_CAT_PRIVACY));
        list.add(new SearchEntry(504, R.string.LagramGhostDontSendTyping, 0, catPrivacy, R.drawable.msg_secret, ID_CAT_PRIVACY));
        list.add(new SearchEntry(505, R.string.LagramGhostDontSendOnline, 0, catPrivacy, R.drawable.msg_secret, ID_CAT_PRIVACY));
        list.add(new SearchEntry(506, R.string.LagramSaveDeletedMessages, 0, catPrivacy, R.drawable.msg_secret, ID_CAT_PRIVACY));
        list.add(new SearchEntry(507, R.string.LagramSaveEditedMessages, 0, catPrivacy, R.drawable.msg_secret, ID_CAT_PRIVACY));
        list.add(new SearchEntry(508, R.string.LagramAllowScreenshots, 0, catPrivacy, R.drawable.msg_secret, ID_CAT_PRIVACY));
        list.add(new SearchEntry(509, R.string.LagramBypassNoForwards, 0, catPrivacy, R.drawable.msg_secret, ID_CAT_PRIVACY));

        return list;
    }

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();
        View view = super.createView(context);
        listView.setSegmentedSections();

        searchItem = simpleActionBar.createMenu()
                .addItem(1, R.drawable.outline_header_search)
                .setIsSearchField(true)
                .setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                    @Override
                    public void onSearchCollapse() {
                        updateSearchQuery(null);
                    }

                    @Override
                    public void onTextChanged(EditText editText) {
                        updateSearchQuery(editText.getText().toString());
                    }
                });
        searchItem.setSearchFieldHint(LocaleController.getString(R.string.Search));
        searchItem.setContentDescription(LocaleController.getString(R.string.Search));
        return view;
    }

    private void updateSearchQuery(String query) {
        String trimmed = (query == null || TextUtils.isEmpty(query.trim())) ? null : query.trim();
        if (TextUtils.equals(trimmed, searchQuery)) {
            return;
        }
        searchQuery = trimmed;
        searchResults.clear();
        if (searchQuery != null) {
            String[] tokens = searchQuery.toLowerCase(Locale.ROOT).split("\\s+");
            if (cachedSearchCatalog == null) {
                cachedSearchCatalog = buildCatalog();
            }
            ArrayList<SearchEntry> catalog = cachedSearchCatalog;
            for (int i = 0, n = catalog.size(); i < n; i++) {
                SearchEntry entry = catalog.get(i);
                String lowerTitle = entry.title.toLowerCase(Locale.ROOT);
                String lowerSub = entry.subtitle != null ? entry.subtitle.toLowerCase(Locale.ROOT) : null;
                boolean matchesAll = true;
                for (String token : tokens) {
                    if (!token.isEmpty() && !lowerTitle.contains(token) && (lowerSub == null || !lowerSub.contains(token))) {
                        matchesAll = false;
                        break;
                    }
                }
                if (matchesAll) {
                    searchResults.add(entry);
                }
            }
        }
        if (listView != null) {
            listView.adapter.update(true);
            listView.scrollToPosition(0);
        }
    }

    private static UItem createCategoryItem(int id, int iconResId, int titleResId) {
        return LagramSettingsComponents.SubCategoryCardCell.Factory.of(id, iconResId, LocaleController.getString(titleResId), null, null);
    }

    @Override
    protected CharSequence getTitle() {
        return "Lagram";
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        LagramConfig.ensureLoaded();
        if (searchQuery == null) {
            items.add(UItem.asHeader(LocaleController.getString(R.string.LagramCategoriesHeader)));
            items.add(createCategoryItem(ID_CAT_APPEARANCE, R.drawable.msg_theme, R.string.LagramCategoryAppearance));
            items.add(createCategoryItem(ID_CAT_CHATS, R.drawable.settings_chat, R.string.LagramCategoryChats));
            items.add(createCategoryItem(ID_CAT_MEDIA, R.drawable.filled_widget_music, R.string.LagramCategoryMedia));
            items.add(UItem.asHeader(LocaleController.getString(R.string.LagramPreferencesHeader)));
            items.add(createCategoryItem(ID_CAT_PRIVACY, R.drawable.msg_secret, R.string.LagramCategoryPrivacy));
            items.add(createCategoryItem(ID_CAT_GENERAL, R.drawable.filled_profile_settings, R.string.LagramCategoryGeneral));
            items.add(UItem.asShadow(null));

            items.add(UItem.asHeader(LocaleController.getString(R.string.LagramBackupHeader)));
            items.add(UItem.asButton(ID_BACKUP_EXPORT, R.drawable.msg_shareout, LocaleController.getString(R.string.LagramExportSettings)));
            items.add(UItem.asButton(ID_BACKUP_IMPORT, R.drawable.msg_download, LocaleController.getString(R.string.LagramImportSettings)));
            items.add(UItem.asShadow(null));

            items.add(UItem.asHeader(LocaleController.getString(R.string.LagramLinksHeader)));
            items.add(UItem.asSettingsCell(ID_LINK_GITHUB, R.drawable.msg_channel, LocaleController.getString(R.string.LagramRepoTitle), "GitHub"));
            items.add(UItem.asSettingsCell(ID_LINK_DEVELOPER, R.drawable.msg_openprofile, LocaleController.getString(R.string.LagramDeveloperTitle), "@larrat23"));
            items.add(UItem.asShadow(null));
            items.add(UItem.asButton(ID_BACKUP_RESET, R.drawable.msg_reset, LocaleController.getString(R.string.LagramResetSettings)).red());
            items.add(UItem.asCenterShadow(LagramSettingsHeaderView.getVersionString()));
            return;
        }

        if (searchResults.isEmpty()) {
            items.add(UItem.asCenterShadow(LocaleController.getString(R.string.NoResult)));
            return;
        }

        int highlightColor = getThemedColor(Theme.key_windowBackgroundWhiteBlueText4);
        String[] tokens = searchQuery.toLowerCase(Locale.ROOT).split("\\s+");
        for (int i = 0, n = searchResults.size(); i < n; i++) {
            SearchEntry entry = searchResults.get(i);
            SpannableStringBuilder ssb = new SpannableStringBuilder(entry.title);
            String lower = entry.title.toLowerCase(Locale.ROOT);
            for (String token : tokens) {
                if (!token.isEmpty()) {
                    int idx = lower.indexOf(token);
                    if (idx >= 0) {
                        ssb.setSpan(new ForegroundColorSpan(highlightColor), idx, Math.min(ssb.length(), idx + token.length()), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                }
            }
            UItem item = SettingsSearchCell.Factory.of(ssb, (CharSequence[]) entry.breadcrumbs);
            item.id = entry.targetCategory;
            item.iconResId = entry.iconResId;
            items.add(item);
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ID_GHOST_MASTER:
                LagramConfig.toggleGhostMode();
                if (listView != null) {
                    listView.adapter.update(true);
                }
                break;
            case ID_CAT_GENERAL:
                presentFragment(new LagramGeneralActivity());
                break;
            case ID_CAT_APPEARANCE:
                presentFragment(new LagramAppearanceActivity());
                break;
            case ID_CAT_CHATS:
                presentFragment(new LagramChatsActivity());
                break;
            case ID_CAT_MEDIA:
                presentFragment(new LagramMediaActivity());
                break;
            case ID_CAT_PRIVACY:
                presentFragment(new LagramPrivacyActivity());
                break;
            case ID_CAT_BOTTOM_BAR:
                presentFragment(new LagramBottomBarActivity());
                break;
            case ID_CAT_FOLDER_BAR:
                presentFragment(new LagramFolderBarActivity());
                break;
            case ID_CAT_CHAT_HEADER:
                presentFragment(new LagramChatHeaderActivity());
                break;
            case ID_CAT_BUBBLES:
                presentFragment(new LagramBubblesActivity());
                break;
            case ID_BACKUP_EXPORT: {
                showExportOptions();
                break;
            }
            case ID_BACKUP_IMPORT: {
                startImportFromFile();
                break;
            }
            case ID_BACKUP_RESET: {
                if (getParentActivity() == null) return;
                AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
                builder.setTitle(LocaleController.getString(R.string.LagramResetConfirmTitle));
                builder.setMessage(LocaleController.getString(R.string.LagramResetConfirmMessage));
                builder.setPositiveButton(LocaleController.getString(R.string.Reset), (dialog, which) -> {
                    LagramConfig.resetToDefaults();
                    notifyBulkSettingsChanged();
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_delete, LocaleController.getString(R.string.LagramResetToast)).show();
                });
                builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
                showDialog(builder.create());
                break;
            }
            case ID_LINK_GITHUB:
                Browser.openUrl(getContext(), "https://github.com/Jose22Yt/lagram");
                break;
            case ID_LINK_DEVELOPER:
                Browser.openUrl(getContext(), "https://t.me/larrat23");
                break;
        }
    }

    private void showExportOptions() {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(activity, getResourceProvider());
        builder.setTitle(LocaleController.getString(R.string.LagramExportSettings));
        builder.setItems(new CharSequence[]{
                LocaleController.getString(R.string.LagramExportSendToChat),
                LocaleController.getString(R.string.LagramExportSaveToDevice)
        }, new int[]{
                R.drawable.msg_shareout,
                R.drawable.msg_download
        }, (dialog, which) -> {
            if (which == 0) {
                startExportToChat();
            } else {
                startExportToFile();
            }
        });
        showDialog(builder.create());
    }

    private void startExportToChat() {
        if (getParentActivity() == null) {
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            final File exportFile = LagramSettingsTransfer.writeExportFileToCache();
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null) {
                    return;
                }
                if (exportFile == null || !exportFile.exists()) {
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.LagramExportFailedToast)).show();
                    return;
                }
                Bundle args = new Bundle();
                args.putBoolean("onlySelect", true);
                args.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_FORWARD);
                DialogsActivity picker = new DialogsActivity(args);
                picker.setDelegate((fragment, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topicsFragment) -> {
                    if (dids == null || dids.isEmpty()) {
                        return false;
                    }
                    String caption = message != null ? message.toString() : null;
                    for (int i = 0; i < dids.size(); i++) {
                        MessagesStorage.TopicKey key = dids.get(i);
                        SendMessagesHelper.prepareSendingDocument(
                                getAccountInstance(),
                                exportFile.getAbsolutePath(),
                                exportFile.getAbsolutePath(),
                                null,
                                caption,
                                "application/octet-stream",
                                key.dialogId,
                                null, null, null, null, null,
                                notify,
                                scheduleDate,
                                null,
                                null,
                                false
                        );
                    }
                    fragment.finishFragment();
                    if (getParentActivity() != null) {
                        BulletinFactory.of(LagramSettingsActivity.this).createSimpleBulletin(R.raw.contact_check, LocaleController.getString(R.string.LagramExportSentToast)).show();
                    }
                    return true;
                });
                presentFragment(picker);
            });
        });
    }

    private void startExportToFile() {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/octet-stream");
        intent.putExtra(Intent.EXTRA_TITLE, LagramSettingsTransfer.DEFAULT_FILENAME);
        try {
            startActivityForResult(intent, REQUEST_CODE_EXPORT_SETTINGS);
        } catch (Exception e) {
            FileLog.e(e);
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.LagramExportFailedToast)).show();
        }
    }

    private void startImportFromFile() {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
        try {
            startActivityForResult(intent, REQUEST_CODE_IMPORT_SETTINGS);
        } catch (Exception e) {
            FileLog.e(e);
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.LagramImportFailedToast)).show();
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        super.onActivityResultFragment(requestCode, resultCode, data);
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();
        final Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        final ContentResolver resolver = activity.getContentResolver();
        if (requestCode == REQUEST_CODE_EXPORT_SETTINGS) {
            final String json = LagramConfig.exportBackupFileJson();
            Utilities.globalQueue.postRunnable(() -> {
                boolean ok = false;
                try {
                    OutputStream os = null;
                    try {
                        os = resolver.openOutputStream(uri, "wt");
                    } catch (Exception ignored) {
                        os = resolver.openOutputStream(uri);
                    }
                    if (os != null) {
                        try (OutputStream out = os) {
                            out.write(json.getBytes(StandardCharsets.UTF_8));
                            out.flush();
                            ok = true;
                        }
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
                final boolean success = ok;
                AndroidUtilities.runOnUIThread(() -> {
                    if (getParentActivity() == null) {
                        return;
                    }
                    if (success) {
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, LocaleController.getString(R.string.LagramExportedToast)).show();
                    } else {
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.LagramExportFailedToast)).show();
                    }
                });
            });
        } else if (requestCode == REQUEST_CODE_IMPORT_SETTINGS) {
            Utilities.globalQueue.postRunnable(() -> {
                String content = null;
                try (InputStream is = resolver.openInputStream(uri)) {
                    if (is != null) {
                        ByteArrayOutputStream baos = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int total = 0;
                        int read;
                        boolean tooLarge = false;
                        while ((read = is.read(buf)) != -1) {
                            total += read;
                            if (total > MAX_IMPORT_BYTES) {
                                tooLarge = true;
                                break;
                            }
                            baos.write(buf, 0, read);
                        }
                        if (!tooLarge) {
                            content = new String(baos.toByteArray(), StandardCharsets.UTF_8);
                        }
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
                final String importedJson = content;
                final boolean valid = importedJson != null && LagramConfig.isValidSettingsJson(importedJson);
                AndroidUtilities.runOnUIThread(() -> {
                    Activity parent = getParentActivity();
                    if (parent == null) {
                        return;
                    }
                    if (valid) {
                        LagramSettingsTransfer.showApplyDialog(parent, getResourceProvider(), LagramSettingsTransfer.DEFAULT_FILENAME, importedJson);
                    } else {
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.LagramImportFailedToast)).show();
                    }
                });
            });
        }
    }

    private void notifyBulkSettingsChanged() {
        applyLagramBackdrop();
        GlassEngine.getGlassSettingsGenerationId();
        if (glassEngine != null) {
            glassEngine.invalidate();
        }
        if (simpleActionBar != null) {
            simpleActionBar.updateColors();
            simpleActionBar.invalidate();
        } else if (actionBar != null) {
            actionBar.updateColors();
            actionBar.invalidate();
        }
        NotificationCenter nc = getNotificationCenter();
        nc.postNotificationName(NotificationCenter.dialogFiltersUpdated);
        nc.postNotificationName(NotificationCenter.callTabsVisibleToggled);
        nc.postNotificationName(NotificationCenter.storiesEnabledUpdate);
        nc.postNotificationName(NotificationCenter.updateAllMessages);
        nc.postNotificationName(NotificationCenter.updateInterfaces, 0);
        nc.postNotificationName(NotificationCenter.mainUserInfoChanged);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.didSetNewTheme, false, false);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
        if (parentLayout != null) {
            parentLayout.rebuildFragments(0);
        }
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
        if (fragmentView != null) {
            fragmentView.invalidate();
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (simpleActionBar != null && simpleActionBar.isSearchFieldVisible()) {
            if (invoked) {
                simpleActionBar.closeSearchField();
            }
            return false;
        }
        return super.onBackPressed(invoked);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (searchQuery != null && listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
    }
}
