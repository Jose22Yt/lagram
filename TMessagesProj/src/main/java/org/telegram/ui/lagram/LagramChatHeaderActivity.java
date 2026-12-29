package org.telegram.ui.lagram;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.DialogsActivity;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LagramConfig.*;
import static android.view.ViewGroup.LayoutParams.*;

public class LagramChatHeaderActivity extends CarbonEditor {
    private static final String[] STYLES = new String[]{"Derecha","Perfil","Dúo","Compacto","Suave","Centrado"};
    static String styleName() { return STYLES[carbonHeader]; }

    String title() { return "Cabecera del chat"; }
    String[] pages() { return new String[]{"Estilo", "Contenido", "Accesos"}; }

    void load() {
        option("carbonHeaderGap",carbonHeaderGap,6);
        option("carbonHeaderTint",carbonHeaderTint,false);
        option("carbonAlignment",carbonAlignment,0);
        option("carbonHeader", carbonHeader, 0);
        option("carbonTitle", carbonTitle, 16);
        option("carbonSubtitle", carbonSubtitle, 12);
        option("carbonAvatar", carbonAvatar, 38);
        option("carbonAvatarShape", carbonAvatarShape, 0);
        option("carbonBold", carbonBold, true);
        option("carbonRing", carbonRing, false);
        option("carbonStatusAccent", carbonStatusAccent, true);
        option("chatHeaderSubtitleMode", chatHeaderSubtitleMode, 0);
        option("chatHeaderOnlineDot", chatHeaderOnlineDot, true);
        option("chatHeaderUnreadCounter", chatHeaderUnreadCounter, true);
        option("chatHeaderQuickCall",chatHeaderQuickCall,false);
        option("carbonVideo",carbonVideo,false);
        option("carbonSearch",carbonSearch,false);
        option("carbonShortcutPriority",carbonShortcutPriority,0);
        if (dialog!=0) return;
        for (TLRPC.Dialog d : getMessagesController().getDialogs(0)) {
            if (DialogObject.isUserDialog(d.id) || DialogObject.isChatDialog(d.id)) {
                dialog = d.id;
                break;
            }
        }
    }

    private long dialog;

    public LagramChatHeaderActivity() {}
    public LagramChatHeaderActivity(long dialogId) { dialog=dialogId; }
    private boolean integrated() { return number("carbonHeader")==0 || number("carbonHeader")==4; }

    private void pickChat() {
        Bundle args = new Bundle();
        args.putBoolean("onlySelect",true);
        args.putInt("dialogsType",DialogsActivity.DIALOGS_TYPE_DEFAULT);
        DialogsActivity picker = new DialogsActivity(args);
        picker.setDelegate((fragment,dids,message,param,notify,date,repeat,topics) -> {
            if (!dids.isEmpty()) dialog = dids.get(0).dialogId;
            fragment.finishFragment();
            return true;
        });
        presentFragment(picker);
    }

    void drawPreview() {
        TLRPC.User user = dialog>0 ? getMessagesController().getUser(dialog) : null;
        TLRPC.Chat chat = dialog<0 ? getMessagesController().getChat(-dialog) : null;
        if (user==null && chat==null) user=getUserConfig().getCurrentUser();
        String name = chat!=null ? chat.title : user!=null ? UserObject.getUserName(user) : "Chat";
        String status = chat!=null ? LocaleController.formatPluralString(ChatObject.isChannelAndNotMegaGroup(chat) ?
                "Subscribers" : "Members",Math.max(1,chat.participants_count)) :
                user!=null ? LocaleController.formatUserStatus(currentAccount,user) : "";
        boolean online = user!=null && user.status!=null && user.status.expires>getConnectionsManager().getCurrentTime();
        LinearLayout bar=line();
        preview.addView(bar,margins(10,4,4));
        LinearLayout back=line();
        back.setGravity(Gravity.CENTER);
        back.setBackground(round(surface,40));
        back.addView(icon(R.drawable.ic_ab_back,ink),dp(24),dp(24));
        if (flag("chatHeaderUnreadCounter") && MessagesStorage.getInstance(currentAccount).getMainUnreadCount()>0) {
            int unread = MessagesStorage.getInstance(currentAccount).getMainUnreadCount();
            TextView count=text(unread>999 ? "999+" : String.valueOf(unread),12,surface,true);
            count.setBackground(round(ink,16));
            count.setGravity(Gravity.CENTER);
            back.addView(count,dp(unread>999 ? 38 : 28),dp(21));
        }
        bar.addView(back,dp(back.getChildCount()>1 ? 66 : 44),dp(44));
        int style=number("carbonHeader");
        boolean center=number("carbonAlignment")==0;
        boolean tint=flag("carbonHeaderTint");
        LinearLayout space=line();
        space.setGravity(center ? Gravity.CENTER : Gravity.START|Gravity.CENTER_VERTICAL);
        int gap=dp(number("carbonHeaderGap"));
        space.setPadding(gap,0,gap,0);
        bar.addView(space,flex(54));
        LinearLayout pill=line();
        pill.setBackground(round(tint ? accent : surface,40));
        pill.setPadding(dp(5),0,dp(5),0);
        pill.setOnClickListener(v -> pickChat());
        space.addView(pill,style==1 ? MATCH_PARENT : WRAP_CONTENT,dp(style==3 ? 42 : 48));
        int requested = (flag("chatHeaderQuickCall") ? 1 : 0) | (flag("carbonVideo") ? 2 : 0) | (flag("carbonSearch") ? 4 : 0);
        if (chat != null || user != null && (user.bot || user.deleted || user.self)) requested &= 4;
        int width = preview.getWidth() > 0 ? preview.getWidth() : context.getResources().getDisplayMetrics().widthPixels;
        int visible = LagramChatHeaderLayout.shortcuts(Math.round(width / context.getResources().getDisplayMetrics().density),
                integrated(), requested, number("carbonShortcutPriority"));
        int size=dp(integrated() && visible!=0 ? Math.min(34,number("carbonAvatar")) : number("carbonAvatar"));
        int radius=new int[]{24,11,0}[number("carbonAvatarShape")];
        android.widget.FrameLayout photo=new android.widget.FrameLayout(context);
        int border=flag("carbonRing") ? dp(2) : 0;
        if (border!=0) photo.setBackground(round(accent,radius));
        photo.addView(avatar(chat!=null ? chat : user,radius),new android.widget.FrameLayout.LayoutParams(size-2*border,size-2*border,Gravity.CENTER));
        if (online && flag("chatHeaderOnlineDot")) {
            View dot=new View(context);
            dot.setBackground(round(0xff4ade80,12));
            photo.addView(dot,new android.widget.FrameLayout.LayoutParams(dp(10),dp(10),Gravity.BOTTOM|Gravity.RIGHT));
        }
        if (!integrated() && style!=2) pill.addView(photo,size,size);
        LinearLayout labels=column();
        labels.setGravity(Gravity.CENTER_VERTICAL);
        labels.setPadding(dp(7),0,dp(7),0);
        TextView title=text(name,number("carbonTitle"),tint ? onAccent : ink,flag("carbonBold"));
        if (!flag("carbonBold")) title.setTypeface(android.graphics.Typeface.DEFAULT);
        int align=center ? Gravity.CENTER : Gravity.START;
        title.setGravity(align);
        labels.addView(title,MATCH_PARENT,WRAP_CONTENT);
        if (number("chatHeaderSubtitleMode")==0 || number("chatHeaderSubtitleMode")==1 && online) {
            TextView detail=text(status,number("carbonSubtitle"),tint ? onAccent : flag("carbonStatusAccent") ? linkColor(accent,ink,surface) : muted,false);
            detail.setGravity(align);
            labels.addView(detail,MATCH_PARENT,WRAP_CONTENT);
        }
        pill.addView(labels,new LinearLayout.LayoutParams(WRAP_CONTENT,MATCH_PARENT,1));
        if (style==2) pill.addView(photo,size,size);
        LinearLayout actions = line();
        actions.setGravity(Gravity.CENTER);
        actions.setBackground(round(surface, 40));
        actions.setPadding(dp(4),0,dp(4),0);
        int[] icons = {R.drawable.msg_calls, R.drawable.msg_videocall, R.drawable.msg_search};
        for (int k = 0; k < icons.length; k++) {
            if ((visible & (1 << k)) == 0) continue;
            View item = icon(icons[k], ink);
            item.setPadding(dp(8),dp(8),dp(8),dp(8));
            actions.addView(item,dp(38),dp(38));
        }
        if (integrated()) actions.addView(photo,size,size);
        else {
            View menu=icon(R.drawable.ic_ab_other,ink);
            menu.setPadding(dp(8),dp(8),dp(8),dp(8));
            actions.addView(menu,dp(38),dp(38));
        }
        bar.addView(actions, WRAP_CONTENT, dp(46));
    }

    void fill() {
        if (section==0) {
            heading("Estilo rápido");
            presets(STYLES,
                    new String[]{"carbonHeader","carbonAlignment","carbonHeaderGap"},
                    new int[][]{{0,0,6},{1,1,6},{2,1,6},{3,1,4},{4,0,10},{5,0,6}});
            select("Alineación","carbonAlignment","Centrada","Izquierda");
            slider("Separación","carbonHeaderGap",4,14);
            row("Cambiar chat de vista previa  ›").setOnClickListener(v -> pickChat());
            slider("Avatar","carbonAvatar",30,40);
            select("Forma del avatar","carbonAvatarShape","Circular","Redondeada","Cuadrada");
            toggle("Aro del tema","carbonRing");
        } else if (section==1) {
            heading("Nombre y estado");
            select("Subtítulo","chatHeaderSubtitleMode","Completo","Solo en línea","Oculto");
            toggle("Nombre en negrita","carbonBold");
            toggle("Acento en la píldora","carbonHeaderTint");
            if (!flag("carbonHeaderTint") && number("chatHeaderSubtitleMode")!=2)
                toggle("Estado con acento","carbonStatusAccent");
            toggle("Indicador en línea","chatHeaderOnlineDot");
            slider("Nombre","carbonTitle",14,19);
            slider("Subtítulo","carbonSubtitle",10,14);
        } else {
            heading("Navegación");
            toggle("No leídos al retroceder","chatHeaderUnreadCounter");
            heading("Accesos rápidos");
            toggle("Llamada rápida","chatHeaderQuickCall");
            toggle("Videollamada","carbonVideo");
            toggle("Buscar mensajes","carbonSearch");
            hint(integrated() ? "Toca el avatar para abrir el menú." : "El menú está en los tres puntos.");
            hint("Los accesos que no caben quedan en el menú. Las llamadas dependen de los permisos del contacto.");
        }
    }

    void save() {
        draft.putInt("chatHeaderStyle",integrated() ? 1 : 0);
        saveCarbonSettings(draft);
    }
}
