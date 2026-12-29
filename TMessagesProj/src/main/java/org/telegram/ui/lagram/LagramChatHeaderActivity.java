package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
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
    private static final int STYLE = 1, SUBTITLE = 2, COUNTER = 3, PICK_CHAT = 4, QUICK_CALL = 5, ONLINE_DOT = 6;
    private static final int VIDEO = 7, SEARCH = 8;
    public LagramChatHeaderActivity() {}
    public LagramChatHeaderActivity(long dialogId) { previewDialogId = dialogId; }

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
        preview = null;
        getNotificationCenter().removeObserver(this, NotificationCenter.dialogsUnreadCounterChanged);
        getNotificationCenter().removeObserver(this, NotificationCenter.updateInterfaces);
        super.onFragmentDestroy();
    }

    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (preview == null) return;
        if (id == NotificationCenter.updateInterfaces && args != null && args.length > 0 && args[0] instanceof Integer) {
            int mask = (Integer) args[0];
            if ((mask & (MessagesController.UPDATE_MASK_NAME
                    | MessagesController.UPDATE_MASK_AVATAR
                    | MessagesController.UPDATE_MASK_STATUS
                    | (MessagesController.UPDATE_MASK_READ_DIALOG_MESSAGE | MessagesController.UPDATE_MASK_NEW_MESSAGE))) == 0) {
                return;
            }
        }
        preview.bind();
    }

    @Override public void onResume() {
        super.onResume();
        if (preview != null) preview.bind();
    }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (preview == null) preview = new HeaderPreview(getContext());
        items.add(UItem.asHeader(getString(R.string.LagramChatHeaderPreview)));
        items.add(UItem.asCustom(preview, 152));
        items.add(UItem.asButton(PICK_CHAT, R.drawable.msg_discussion, getString(R.string.LagramChatHeaderSelectChat)));
        items.add(UItem.asShadow(null));

        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                STYLE,
                R.drawable.msg_theme,
                "Estilo",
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
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                SUBTITLE,
                R.drawable.msg_list,
                "Subtítulo del chat",
                new String[]{
                        "Completo",
                        "Solo en línea",
                        "Oculto"
                },
                Math.max(0, Math.min(2, LagramConfig.chatHeaderSubtitleMode)),
                which -> {
                    LagramConfig.setChatHeaderSubtitleMode(which);
                    if (preview != null) preview.bind();
                }
        ));
        items.add(UItem.asShadow(null));

        items.add(UItem.asCheck(COUNTER, "No leídos al retroceder").setChecked(LagramConfig.chatHeaderUnreadCounter));
        items.add(UItem.asCheck(QUICK_CALL, "Botón de llamada rápida").setChecked(LagramConfig.chatHeaderQuickCall));
        items.add(UItem.asCheck(VIDEO, "Videollamada").setChecked(LagramConfig.carbonVideo));
        items.add(UItem.asCheck(SEARCH, "Buscar mensajes").setChecked(LagramConfig.carbonSearch));
        items.add(UItem.asCheck(ONLINE_DOT, "Estado en línea en avatar").setChecked(LagramConfig.chatHeaderOnlineDot));
        items.add(UItem.asShadow(null));
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == COUNTER) {
            LagramConfig.toggleChatHeaderUnreadCounter();
        } else if (item.id == QUICK_CALL || item.id == VIDEO || item.id == SEARCH) {
            Bundle changes = new Bundle();
            boolean enabled = item.id == QUICK_CALL ? !LagramConfig.chatHeaderQuickCall :
                    item.id == VIDEO ? !LagramConfig.carbonVideo : !LagramConfig.carbonSearch;
            changes.putBoolean(item.id == QUICK_CALL ? "chatHeaderQuickCall" :
                    item.id == VIDEO ? "carbonVideo" : "carbonSearch", enabled);
            if (enabled) changes.putInt("carbonShortcutPriority", item.id == QUICK_CALL ? 1 : item.id == VIDEO ? 2 : 4);
            LagramConfig.saveCarbonSettings(changes);
        } else if (item.id == ONLINE_DOT) {
            LagramConfig.toggleChatHeaderOnlineDot();
        } else if (item.id == PICK_CHAT) {
            Bundle args = new Bundle();
            args.putBoolean("onlySelect", true);
            args.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_DEFAULT);
            DialogsActivity picker = new DialogsActivity(args);
            picker.setDelegate((fragment, dids, message, param, notify, scheduleDate, repeat, topics) -> {
                if (!dids.isEmpty()) previewDialogId = dids.get(0).dialogId;
                fragment.finishFragment();
                if (preview != null) preview.bind();
                return true;
            });
            presentFragment(picker);
            return;
        } else return;
        if (preview != null) preview.bind();
        if (listView != null && listView.adapter != null) listView.adapter.update(true);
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
        private final ActionBarMenuItem[] shortcuts = new ActionBarMenuItem[3];
        private final Paint bubbleInPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bubbleOutPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint msgInPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint msgOutPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint timeInPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint timeOutPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bubbleRect = new RectF();
        private final Rect savedWpBounds = new Rect();

        HeaderPreview(Context context) {
            super(context);
            setWillNotDraw(false);
            setMinimumHeight(dp(152));
            msgInPaint.setTextSize(dp(13));
            msgOutPaint.setTextSize(dp(13));
            timeInPaint.setTextSize(dp(10));
            timeOutPaint.setTextSize(dp(10));

            bar = new ActionBar(context, getResourceProvider());
            bar.setOccupyStatusBar(false);
            bar.setBackButtonDrawable(new BackDrawable(false));
            bar.setItemsColor(Theme.getColor(Theme.key_actionBarDefaultIcon, getResourceProvider()), false);
            bar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
                @Override public void onItemClick(int id) { openPreviewChat(); }
            });
            int[] icons = {R.drawable.msg_calls, R.drawable.msg_videocall, R.drawable.msg_search};
            for (int i=0; i<icons.length; i++) {
                shortcuts[i] = bar.createMenu().addItem(LagramChatHeaderLayout.FIRST_SHORTCUT_ID-i, icons[i]);
            }
            more = bar.createMenu().addItem(2, R.drawable.ic_ab_other);
            more.setContentDescription(getString(R.string.AccDescrMoreOptions));
            avatar = new ChatAvatarContainer(context, LagramChatHeaderActivity.this, false, getResourceProvider());
            avatar.setOccupyStatusBar(false);
            avatar.setGlassMode();
            avatar.setOnClickListener(v -> openPreviewChat());
            bar.addView(avatar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP | Gravity.LEFT, 52, 0, 52, 0));
            bar.createMenu().bringToFront();
            addView(bar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 8, 8, 8, 0));
            bar.setupGlass(LagramSettingsComponents.previewGlassFactory(this, getResourceProvider()), BlurredBackgroundProviderImpl.topPanelChatActivity(getResourceProvider()));
            bar.setChatAvatarContainer(avatar);
            avatar.setActionBar(bar);
            bind();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            final int w = getMeasuredWidth();
            final int h = getMeasuredHeight();
            if (w <= 0 || h <= 0) return;

            Drawable wp = Theme.getCachedWallpaper();
            if (wp != null) {
                wp.copyBounds(savedWpBounds);
                canvas.save();
                canvas.clipRect(0, 0, w, h);
                wp.setBounds(0, 0, w, h);
                wp.draw(canvas);
                canvas.restore();
                wp.setBounds(savedWpBounds);
            }

            final int topY = dp(68);
            final String inMsg = "¿Cómo va todo por allá?";
            final String inTime = "7:42";
            final float inW = Math.min(w - dp(48), msgInPaint.measureText(inMsg) + timeInPaint.measureText(inTime) + dp(34));
            bubbleRect.set(dp(14), topY, dp(14) + inW, topY + dp(32));
            canvas.drawRoundRect(bubbleRect, dp(15), dp(15), bubbleInPaint);
            canvas.drawText(inMsg, bubbleRect.left + dp(12), bubbleRect.top + dp(20.5f), msgInPaint);
            canvas.drawText(inTime, bubbleRect.right - dp(10) - timeInPaint.measureText(inTime), bubbleRect.bottom - dp(7), timeInPaint);

            final int outY = topY + dp(40);
            final String outMsg = "¡Súper bien! Probando la cabecera";
            final String outTime = "7:44";
            final float outW = Math.min(w - dp(48), msgOutPaint.measureText(outMsg) + timeOutPaint.measureText(outTime) + dp(34));
            bubbleRect.set(w - dp(14) - outW, outY, w - dp(14), outY + dp(32));
            canvas.drawRoundRect(bubbleRect, dp(15), dp(15), bubbleOutPaint);
            canvas.drawText(android.text.TextUtils.ellipsize(outMsg, msgOutPaint, Math.max(0, outW - timeOutPaint.measureText(outTime) - dp(30)), android.text.TextUtils.TruncateAt.END).toString(), bubbleRect.left + dp(12), bubbleRect.top + dp(20.5f), msgOutPaint);
            canvas.drawText(outTime, bubbleRect.right - dp(10) - timeOutPaint.measureText(outTime), bubbleRect.bottom - dp(7), timeOutPaint);
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w,h,oldW,oldH);
            if (w != oldW) post(this::bind);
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
            int requested = (LagramConfig.chatHeaderQuickCall ? 1 : 0) | (LagramConfig.carbonVideo ? 2 : 0)
                    | (LagramConfig.carbonSearch ? 4 : 0);
            TLRPC.User contact = getMessagesController().getUser(previewDialogId);
            if (DialogObject.isChatDialog(previewDialogId) || contact != null && (contact.bot || contact.self || contact.deleted)) requested &= 4;
            int mask = LagramChatHeaderLayout.shortcuts(Math.round(getWidth()/AndroidUtilities.density),
                    separated, requested, LagramConfig.carbonShortcutPriority);
            ActionBarMenuItem first = null;
            for (int i=0; i<shortcuts.length; i++) {
                boolean show = (mask & (1<<i)) != 0;
                shortcuts[i].setVisibility(show ? VISIBLE : GONE);
                if (show && first == null) first = shortcuts[i];
            }
            avatar.setSeparatedAvatar(separated, more, separated && first != null);
            more.getIconView().setVisibility(separated ? GONE : VISIBLE);
            bar.createMenu().setCompactChatHeaderItem(separated ? more : null, separated ? first : null);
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
                    avatar.setSubtitle(LocaleController.formatPluralString(ChatObject.isChannelAndNotMegaGroup(chat) ? "Subscribers" : "Members", Math.max(1, chat.participants_count)));
                }
            }
            avatar.applyLagramHeaderSettings();
            bar.setSeparatedChatHeader(separated, LagramConfig.chatHeaderUnreadCounter ? LagramChatHeaderCounter.get(currentAccount, 0, 0) : 0);
            updateColors();
        }

        @Override public void updateColors() {
            final boolean isDark = getResourceProvider() != null ? getResourceProvider().isDark() : Theme.isCurrentThemeDark();
            setBackgroundColor(isDark ? 0xFF0B0F14 : 0xFFE6EEE6);
            bubbleInPaint.setColor(Theme.getColor(Theme.key_chat_inBubble, getResourceProvider()));
            bubbleOutPaint.setColor(Theme.getColor(Theme.key_chat_outBubble, getResourceProvider()));
            msgInPaint.setColor(Theme.getColor(Theme.key_chat_messageTextIn, getResourceProvider()));
            msgOutPaint.setColor(Theme.getColor(Theme.key_chat_messageTextOut, getResourceProvider()));
            timeInPaint.setColor(Theme.getColor(Theme.key_chat_inTimeText, getResourceProvider()));
            timeOutPaint.setColor(Theme.getColor(Theme.key_chat_outTimeText, getResourceProvider()));
            bar.setItemsColor(Theme.getColor(Theme.key_actionBarDefaultIcon, getResourceProvider()), false);
            avatar.updateColors();
            bar.invalidate();
            invalidate();
        }
    }
}
