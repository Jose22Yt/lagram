package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.BackDrawable;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.Components.ChatAvatarContainer;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import java.util.ArrayList;

/** Uses the same ActionBar, avatar receiver, Glass factory and badge as actual conversations. */
public class LagramChatHeaderActivity extends LagramUniversalSettingsFragment implements NotificationCenter.NotificationCenterDelegate {
    private static final int CLASSIC = 1, SEPARATED = 2, COUNTER = 3, PICK_CHAT = 4;
    private HeaderPreview preview;
    private long previewDialogId;

    @Override protected CharSequence getTitle() { return getString(R.string.LagramChatHeaderTitle); }

    @Override public View createView(Context context) {
        LagramConfig.ensureLoaded();
        View result = super.createView(context);
        listView.setSegmentedSections();
        return result;
    }

    @Override public boolean onFragmentCreate() {
        if (!super.onFragmentCreate()) return false;
        getNotificationCenter().addObserver(this, NotificationCenter.dialogsUnreadCounterChanged);
        getNotificationCenter().addObserver(this, NotificationCenter.updateInterfaces);
        return true;
    }

    @Override public void onFragmentDestroy() {
        getNotificationCenter().removeObserver(this, NotificationCenter.dialogsUnreadCounterChanged);
        getNotificationCenter().removeObserver(this, NotificationCenter.updateInterfaces);
        super.onFragmentDestroy();
    }

    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (preview != null) preview.bind();
    }

    @Override public void onResume() {
        super.onResume();
        if (preview != null) preview.bind();
    }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (preview == null) preview = new HeaderPreview(getContext());
        items.add(UItem.asHeader(getString(R.string.LagramChatHeaderPreview)));
        items.add(UItem.asCustom(preview, 96));
        items.add(UItem.asButton(PICK_CHAT, R.drawable.msg_discussion, getString(R.string.LagramChatHeaderSelectChat)));
        items.add(UItem.asShadow(getString(R.string.LagramChatHeaderPreviewInfo)));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                CLASSIC,
                R.drawable.msg_theme,
                "Estilo de encabezado",
                new String[]{
                        getString(R.string.LagramChatHeaderClassic),
                        getString(R.string.LagramChatHeaderSeparated)
                },
                LagramConfig.chatHeaderStyle == 1 ? 1 : 0,
                which -> {
                    LagramConfig.setChatHeaderStyle(which == 1 ? 1 : 0);
                    if (preview != null) preview.bind();
                }
        ));
        items.add(UItem.asShadow(getString(R.string.LagramChatHeaderInfo)));
        items.add(UItem.asCheck(COUNTER, getString(R.string.LagramChatHeaderCounter)).setChecked(LagramConfig.chatHeaderUnreadCounter));
        items.add(UItem.asShadow(getString(R.string.LagramChatHeaderCounterInfo)));
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == CLASSIC || item.id == SEPARATED) {
            LagramConfig.setChatHeaderStyle(item.id == SEPARATED ? 1 : 0);
        } else if (item.id == COUNTER) {
            LagramConfig.toggleChatHeaderUnreadCounter();
        } else if (item.id == PICK_CHAT) {
            Bundle args = new Bundle();
            args.putBoolean("onlySelect", true);
            args.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_DEFAULT);
            DialogsActivity picker = new DialogsActivity(args);
            picker.setDelegate((fragment, dids, message, param, notify, scheduleDate, repeat, topics) -> {
                if (!dids.isEmpty()) previewDialogId = dids.get(0).dialogId;
                fragment.finishFragment();
                preview.bind();
                return true;
            });
            presentFragment(picker);
            return;
        } else return;
        preview.bind();
        listView.adapter.update(true);
    }

    @Override protected boolean onLongClick(UItem item, View view, int position, float x, float y) { return false; }

    private void openPreviewChat() {
        if (previewDialogId == 0) return;
        Bundle args = new Bundle();
        if (DialogObject.isUserDialog(previewDialogId)) args.putLong("user_id", previewDialogId);
        else if (DialogObject.isChatDialog(previewDialogId)) args.putLong("chat_id", -previewDialogId);
        else if (DialogObject.isEncryptedDialog(previewDialogId)) args.putInt("enc_id", DialogObject.getEncryptedChatId(previewDialogId));
        else return;
        presentFragment(new ChatActivity(args));
    }

    private final class HeaderPreview extends FrameLayout implements Theme.Colorable {
        private final ActionBar bar;
        private final ChatAvatarContainer avatar;
        private final ActionBarMenuItem more;
        private final ActionBarMenuItem call;

        HeaderPreview(Context context) {
            super(context);
            setMinimumHeight(dp(96));
            bar = new ActionBar(context, getResourceProvider());
            bar.setOccupyStatusBar(false);
            bar.setBackButtonDrawable(new BackDrawable(false));
            bar.setItemsColor(Theme.getColor(Theme.key_actionBarDefaultIcon, getResourceProvider()), false);
            bar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
                @Override public void onItemClick(int id) { openPreviewChat(); }
            });
            call = bar.createMenu().addItem(1, R.drawable.msg_calls);
            more = bar.createMenu().addItem(2, R.drawable.ic_ab_other);
            more.setContentDescription(getString(R.string.AccDescrMoreOptions));
            avatar = new ChatAvatarContainer(context, LagramChatHeaderActivity.this, false, getResourceProvider());
            avatar.setOccupyStatusBar(false);
            avatar.setGlassMode();
            avatar.setOnClickListener(v -> openPreviewChat());
            bar.addView(avatar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP | Gravity.LEFT, 52, 0, 52, 0));
            bar.createMenu().bringToFront();
            addView(bar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 8, 0, 8, 0));
            bar.setupGlass(LagramSettingsComponents.previewGlassFactory(this, getResourceProvider()), BlurredBackgroundProviderImpl.topPanelChatActivity(getResourceProvider()));
            bar.setChatAvatarContainer(avatar);
            avatar.setActionBar(bar);
            bind();
        }

        void bind() {
            if (previewDialogId == 0) {
                for (TLRPC.Dialog dialog : getMessagesController().getDialogs(0)) {
                    if (DialogObject.isUserDialog(dialog.id) || DialogObject.isChatDialog(dialog.id)) {
                        previewDialogId = dialog.id;
                        break;
                    }
                }
                if (previewDialogId == 0) previewDialogId = getUserConfig().getClientUserId();
            }
            boolean separated = LagramConfig.chatHeaderStyle == 1;
            avatar.setSeparatedAvatar(separated, more);
            more.getIconView().setVisibility(separated ? GONE : VISIBLE);
            bar.createMenu().setCompactChatHeaderItem(separated ? more : null);
            if (DialogObject.isUserDialog(previewDialogId) || DialogObject.isEncryptedDialog(previewDialogId)) {
                long userId = previewDialogId;
                if (DialogObject.isEncryptedDialog(previewDialogId)) {
                    TLRPC.EncryptedChat encryptedChat = getMessagesController().getEncryptedChat(DialogObject.getEncryptedChatId(previewDialogId));
                    userId = encryptedChat != null ? encryptedChat.user_id : 0;
                }
                TLRPC.User user = getMessagesController().getUser(userId);
                if (user != null) {
                    avatar.setUserAvatar(user);
                    avatar.setTitle(UserObject.getUserName(user));
                    avatar.setSubtitle(LocaleController.formatUserStatus(currentAccount, user));
                }
            } else if (DialogObject.isChatDialog(previewDialogId)) {
                TLRPC.Chat chat = getMessagesController().getChat(-previewDialogId);
                if (chat != null) {
                    avatar.setChatAvatar(chat);
                    avatar.setTitle(chat.title);
                    avatar.setSubtitle(LocaleController.formatPluralString(ChatObject.isChannelAndNotMegaGroup(chat) ? "Subscribers" : "Members", chat.participants_count));
                }
            }
            bar.setSeparatedChatHeader(separated, LagramConfig.chatHeaderUnreadCounter ? LagramChatHeaderCounter.get(currentAccount, 0, 0) : 0);
            updateColors();
        }

        @Override public void updateColors() {
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite, getResourceProvider()));
            bar.setItemsColor(Theme.getColor(Theme.key_actionBarDefaultIcon, getResourceProvider()), false);
            avatar.updateColors();
            bar.invalidate();
        }
    }
}
