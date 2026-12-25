package org.telegram.ui.lagram;

import android.content.Context;
import android.graphics.*;
import android.os.Build;
import android.view.*;
import android.widget.*;
import androidx.annotation.RequiresApi;
import org.telegram.SQLite.SQLiteCursor;
import org.telegram.messenger.*;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.BackDrawable;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.ChatAvatarContainer;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.LagramReferenceGlass;
import org.telegram.ui.Components.blur3.drawable.PearlV4;
import org.telegram.ui.Components.blur3.drawable.Studio06;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.ui.lagram.screenshot.LagramScreenshotThemeProvider;
import org.telegram.utils.glass.source.GlassSource;

import java.util.ArrayList;
import static org.telegram.messenger.AndroidUtilities.dp;

/** Read-only native cells. No ChatActivity is opened, so previewing never advances the read cursor. */
final class StudioChatPreview extends FrameLayout {
    private final class Palette extends LagramScreenshotThemeProvider implements Studio06.Preview {
        Palette(BaseFragment host) {
            super(host.getCurrentAccount(),host.getResourceProvider(),Theme.isCurrentThemeDark(),Theme.getCachedWallpaperNonBlocking());
        }
        @Override public boolean original() { return before; }
    }

    private final Palette palette;
    private final ActionBar bar;
    private final ScrollView history;
    private final LinearLayout messages;
    private final View composer;
    private final int account;
    private final LagramReferenceGlass[] skins={new LagramReferenceGlass(),new LagramReferenceGlass(),new LagramReferenceGlass()};
    private final Rect bounds=new Rect();
    private final Paint hint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final GlassSource source=this::sample;
    private boolean before,dirty=true,disposed;
    private Capture capture;
    private int version;
    private long dialog;
    private final ChatAvatarContainer avatar;

    StudioChatPreview(Context context,BaseFragment host,long selected,boolean dark,Runnable choose) {
        super(context);
        account=host.getCurrentAccount();
        palette=new Palette(host);
        palette.setDarkMode(dark);
        history=new ScrollView(context) {
            @Override protected void onDraw(Canvas c) {
                c.save();
                c.translate(0,getScrollY());
                palette.drawWallpaper(c,getWidth(),getHeight());
                c.restore();
                super.onDraw(c);
            }
            @Override protected void onScrollChanged(int x,int y,int oldX,int oldY) {
                super.onScrollChanged(x,y,oldX,oldY);
                dirty=true;
                if(composer!=null)refresh(before);
            }
        };
        history.setWillNotDraw(false);
        history.setFillViewport(true);
        history.setVerticalScrollBarEnabled(false);
        history.setOverScrollMode(OVER_SCROLL_NEVER);
        messages=new LinearLayout(context) {
            @Override protected void dispatchDraw(Canvas canvas) {
                for(int i=0;i<getChildCount();i++){
                    View v=getChildAt(i);
                    if(!(v instanceof ChatMessageCell)) continue;
                    ChatMessageCell cell=(ChatMessageCell)v;
                    if(cell.drawBackgroundInParent() && cell.currentBackgroundDrawable!=null) {
                        canvas.save();
                        canvas.translate(0,cell.getY());
                        cell.setBackgroundTopY(true);
                        cell.currentBackgroundDrawable.draw(canvas);
                        canvas.restore();
                    }
                }
                super.dispatchDraw(canvas);
            }
        };
        messages.setOrientation(LinearLayout.VERTICAL);
        messages.setGravity(Gravity.CENTER_VERTICAL);
        messages.setPadding(0,dp(61),0,dp(64));
        history.addView(messages,new ScrollView.LayoutParams(-1,-2));
        addView(history,new FrameLayout.LayoutParams(-1,-1));

        bar=new ActionBar(context,palette);
        bar.setOccupyStatusBar(false);
        bar.setBackButtonDrawable(new BackDrawable(false));
        bar.setItemsColor(Theme.getColor(Theme.key_actionBarDefaultIcon,palette),false);
        bar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){
            @Override public void onItemClick(int id){choose.run();}
        });
        ActionBarMenuItem more=bar.createMenu().addItem(2,R.drawable.ic_ab_other);
        avatar=new ChatAvatarContainer(context,host,false,palette);
        avatar.setOccupyStatusBar(false);
        avatar.setGlassMode();
        avatar.setOnClickListener(v->choose.run());
        bar.addView(avatar,LayoutHelper.createFrame(-1,-1,Gravity.TOP|Gravity.LEFT,52,0,52,0));
        bar.createMenu().bringToFront();
        addView(bar,LayoutHelper.createFrame(-1,-2,Gravity.TOP,8,1,8,0));
        BlurredBackgroundDrawableViewFactory factory=new BlurredBackgroundDrawableViewFactory(new ViewPositionWatcher(this),this,source);
        bar.setupGlass(factory,BlurredBackgroundProviderImpl.topPanelChatActivity(palette));
        bar.setChatAvatarContainer(avatar);
        avatar.setActionBar(bar);
        avatar.setSeparatedAvatar(true,more,false);
        more.getIconView().setVisibility(GONE);
        bar.createMenu().setCompactChatHeaderItem(more,null);
        bar.setSeparatedChatHeader(true,LagramChatHeaderCounter.get(account,0,0));
        composer=new View(context) {
            @Override protected void onDraw(Canvas canvas) { drawComposer(canvas); }
        };
        addView(composer,new FrameLayout.LayoutParams(-1,-1));
        select(selected);
    }

    void refresh(boolean original) {
        before=original;
        composer.invalidate();
        bar.invalidate();
        avatar.invalidate();
    }
    void dispose() {
        disposed=true;
        version++;
        if(Build.VERSION.SDK_INT>=31 && capture!=null)capture.node.discardDisplayList();
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        super.onSizeChanged(w,h,oldW,oldH);
        dirty=true;
    }

    void select(long did) {
        dialog=did;
        int ticket=++version;
        MessagesController controller=MessagesController.getInstance(account);
        TLRPC.User user=DialogObject.isUserDialog(did)?controller.getUser(did):null;
        TLRPC.Chat chat=DialogObject.isChatDialog(did)?controller.getChat(-did):null;
        if(user!=null) {
            avatar.setUserAvatar(user);
            avatar.setTitle(UserObject.getUserName(user));
            avatar.setSubtitle(LocaleController.formatUserStatus(account,user));
        } else if(chat!=null) {
            avatar.setChatAvatar(chat);
            avatar.setTitle(chat.title);
            avatar.setSubtitle(LocaleController.formatPluralString(ChatObject.isChannelAndNotMegaGroup(chat)?"Subscribers":"Members",Math.max(1,chat.participants_count)));
        } else {
            avatar.setTitle("Lagram");
            avatar.setSubtitle(LocaleController.getString(R.string.Studio06Preview));
        }
        avatar.applyLagramHeaderSettings();
        messages.removeAllViews();
        dirty=true;
        refresh(before);
        if(did==0 || DialogObject.isEncryptedDialog(did) || (chat!=null && chat.noforwards)) {
            bind(new ArrayList<>());
            return;
        }
        MessagesStorage storage=MessagesStorage.getInstance(account);
        storage.getStorageQueue().postRunnable(()->{
            ArrayList<TLRPC.Message> rows=new ArrayList<>();
            SQLiteCursor cursor=null;
            try {
                cursor=storage.getDatabase().queryFinalized("SELECT data, mid FROM messages_v2 WHERE uid = ? AND mid > 0 ORDER BY mid DESC LIMIT 36",did);
                while(rows.size()<12 && cursor.next()) {
                    NativeByteBuffer data=cursor.byteBufferValue(0);
                    if(data==null)continue;
                    try {
                        TLRPC.Message m=TLRPC.Message.TLdeserialize(data,data.readInt32(false),false);
                        if(!(m instanceof TLRPC.TL_message) || m.noforwards || m.ttl>0 || m.message==null || m.message.isEmpty()
                                || m.message.length()>600 || (m.media!=null && !(m.media instanceof TLRPC.TL_messageMediaEmpty)))continue;
                        m.dialog_id=did;
                        m.id=cursor.intValue(1);
                        rows.add(0,m);
                    } finally { data.reuse(); }
                }
            } catch(Exception e){ FileLog.e(e); }
            finally {if(cursor!=null)cursor.dispose();}
            AndroidUtilities.runOnUIThread(()->{if(!disposed && ticket==version)bind(rows);});
        });
    }

    private void bind(ArrayList<TLRPC.Message> rows) {
        boolean example=rows.isEmpty();
        if(example) {
            TextView label=new TextView(getContext());
            label.setText(LocaleController.getString(R.string.Studio06Preview));
            label.setGravity(Gravity.CENTER);
            label.setTextColor(palette.isDark()?Color.WHITE:Color.BLACK);
            messages.addView(label,new LinearLayout.LayoutParams(-1,dp(24)));
        }
        long self=UserConfig.getInstance(account).getClientUserId();
        for(int i=0;i<(example?2:rows.size());i++){
            ChatMessageCell cell=new ChatMessageCell(getContext(),account,false,null,palette) {
                @Override public boolean onTouchEvent(MotionEvent event) {return false;}
            };
            cell.setDelegate(new ChatMessageCell.ChatMessageCellDelegate(){
                @Override public boolean canPerformActions(){return false;}
            });
            cell.isChat=!example && DialogObject.isChatDialog(dialog);
            cell.setFullyDraw(true);
            MessageObject object=example?LagramSettingsComponents.RealChatMessagesPreviewCell.createMessage(
                    account,self,i+1,(int)(System.currentTimeMillis()/1000)-60+i*40,
                    LocaleController.getString(i==0?R.string.LagramPreviewIncoming:R.string.LagramPreviewOutgoing),i==1)
                    :new MessageObject(account,rows.get(i),true,false);
            cell.setMessageObject(object,null,false,false,false);
            messages.addView(cell,new LinearLayout.LayoutParams(-1,-2));
        }
        messages.addOnLayoutChangeListener(new OnLayoutChangeListener(){
            @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob){
                v.removeOnLayoutChangeListener(this);
                history.scrollTo(0,Math.max(0,b-t-history.getHeight()));
                dirty=true;refresh(before);
            }
        });
        dirty=true;refresh(before);
    }

    @RequiresApi(31) private static final class Capture {
        final RenderNode node=new RenderNode("Studio06History");
    }
    private void sample(Canvas c,float l,float t,float r,float b) {
        if(history.getWidth()==0 || history.getHeight()==0)return;
        if(Build.VERSION.SDK_INT>=31 && c.isHardwareAccelerated()) {
            if(capture==null)capture=new Capture();
            RenderNode node=capture.node;
            if(dirty || !node.hasDisplayList()) {
                node.setPosition(0,0,history.getWidth(),history.getHeight());
                Canvas target=node.beginRecording();
                try {target.translate(0,-history.getScrollY());history.draw(target);}
                finally {node.endRecording();}
                dirty=false;
            }
            c.drawRenderNode(node);
        } else {
            c.save();c.translate(0,-history.getScrollY());history.draw(c);c.restore();
        }
    }
    private void drawComposer(Canvas canvas) {
        boolean dark=palette.isDark();
        int w=getWidth(),cy=getHeight()-dp(32);
        int side=dp(w<dp(365)?17:26);
        int size=dp(Studio06.value(dark,true,Studio06.SIZE,before)/1.5f);
        int h=dp(Studio06.value(dark,false,Studio06.HEIGHT,before)/1.5f);
        int gap=dp(Studio06.value(dark,false,Studio06.GAP,before)/1.5f);
        int left=side+dp(20),right=w-left;
        for(int i=0;i<3;i++){
            int cx=i==0?left:right;
            if(i==1)bounds.set(left+size/2+gap,cy-h/2,right-size/2-gap,cy-h/2+h);
            else bounds.set(cx-size/2,cy-size/2,cx-size/2+size,cy-size/2+size);
            if(bounds.isEmpty())continue;
            skins[i].setOriginal(before);
            skins[i].preview(canvas,bounds,AndroidUtilities.density,dark,source);
            boolean ink=Studio06.lightInk(dark,i!=1,before);
            canvas.save();
            canvas.clipRect(bounds);
            if(i==1){
                hint.setTextSize(dp(17)*Math.min(1f,Studio06.iconScale(dark,false,before)));
                hint.setColor(ink?0xffbbbcc3:0xff565b5d);
                String text=LocaleController.getString(R.string.TypeMessage);
                int n=hint.breakText(text,true,Math.max(0,bounds.width()-dp(54)),null);
                canvas.drawText(text,0,n,bounds.left+dp(12),cy+dp(6),hint);
                cx=bounds.right-dp(20);
            }
            int icon=Math.min(bounds.height(),dp(40));
            canvas.translate(cx-icon/2f,cy-icon/2f);
            PearlV4.SHARED.studioIcon(canvas,i==0?PearlV4.CLIP:i==1?PearlV4.STICKER:PearlV4.MIC,ink,icon);
            canvas.restore();
        }
    }
}
