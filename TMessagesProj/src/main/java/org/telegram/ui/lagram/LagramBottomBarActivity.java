package org.telegram.ui.lagram;

import android.text.TextUtils;
import android.view.View;
import java.util.ArrayList;
import org.telegram.messenger.*;
import static org.telegram.messenger.LagramConfig.*;
import static android.view.ViewGroup.LayoutParams.*;

public class LagramBottomBarActivity extends CarbonEditor {
    String title() { return "Barra inferior"; }
    String[] pages() { return new String[]{"Estilo", "Pestañas", "Ajustes"}; }

    void load() {
        option("carbonDockShape",carbonDockShape,0);
        option("carbonProfilePhoto",carbonProfilePhoto,true);
        option("mainTabsLabelMode", mainTabsLabelMode, 0);
        option("mainTabsPillStyle", mainTabsPillStyle, 0);
        option("mainTabsWidthMode", mainTabsWidthMode, 0);
        option("mainTabsItemGapDp", mainTabsItemGapDp, 3);
        option("mainTabsBottomMarginDp", mainTabsBottomMarginDp, 16);
        option("mainTabsShowBadge", mainTabsShowBadge, true);
        option("mainTabsShowBottomFade", mainTabsShowBottomFade, true);
        option("mainTabsSearchOrb", mainTabsSearchOrb, false);
        option("mainTabsSearchOrbLeft", mainTabsSearchOrbLeft, false);
        option("mainTabsSettingsAvatar", mainTabsSettingsAvatar, false);
        option("carbonTabHeight", carbonTabHeight, 48);
        option("carbonTabIcon", carbonTabIcon, 24);
        choice("chats","Chats",R.drawable.msg_discussion);
        boolean news = getMessagesController().newsFeedAllowed();
        choice("contacts",news ? "Noticias" : "Contactos",news ? R.drawable.tabs_news_24 : R.drawable.msg_contacts);
        choice("settings","Ajustes",R.drawable.msg_settings);
        choice("calls","Llamadas",R.drawable.msg_calls);
        choice("music","Música",R.drawable.msg_played);
        choice("profile","Perfil",R.drawable.msg_contact);
        choice("saved","Guardados",R.drawable.msg_saved);
        choice("lagram","Lagram",R.drawable.msg_palette);
        boolean[] visible = {true,mainTabsShowContacts,mainTabsShowSettings,mainTabsShowCalls,
                mainTabsShowMusic,mainTabsShowProfile,mainTabsShowSaved,mainTabsShowLagram};
        ArrayList<String> tabs = new ArrayList<>();
        for (String id : getMainTabsOrderList()) if (ids.contains(id) && visible[ids.indexOf(id)]) tabs.add(id);
        orderKey = "mainTabsOrder";
        draft.putString(orderKey,TextUtils.join(",",tabs));
        defaults.putString(orderKey,"chats,settings,music,profile");
        selected = "chats";
    }

    void drawPreview() { strip(true); }

    void fill() {
        if (section==0) {
            heading("Estilo de barra");
            presets(new String[]{"Estándar","Expandible","Clásico","Minimalista","Solo iconos","Completo"},
                    new String[]{"mainTabsLabelMode","mainTabsWidthMode","mainTabsPillStyle","carbonDockShape"},
                    new int[][]{{0,0,0,0},{0,2,3,0},{1,0,1,1},{2,1,4,2},{2,0,0,0},{1,2,3,1}});
            select("Cápsula","carbonDockShape","Redonda","Suave","Separada");
            select("Etiquetas","mainTabsLabelMode","Solo activa","Siempre","Solo iconos");
            select("Selección","mainTabsPillStyle","Píldora","Compacta","Contorno","Sólida","Texto");
            select("Ancho","mainTabsWidthMode","Automático","Compacto","Amplio");
            slider("Altura","carbonTabHeight",42,54);
            slider("Iconos","carbonTabIcon",18,28);
            slider("Separación","mainTabsItemGapDp",2,10);
            slider("Margen inferior","mainTabsBottomMarginDp",8,28);
        } else if (section==1) orderRows("chats");
        else {
            heading("Contenido");
            toggle("Contador de no leídos","mainTabsShowBadge");
            toggle("Foto en Perfil","carbonProfilePhoto");
            toggle("Avatar en Ajustes","mainTabsSettingsAvatar");
            toggle("Degradado inferior","mainTabsShowBottomFade");
            toggle("Botón de búsqueda","mainTabsSearchOrb");
            if (flag("mainTabsSearchOrb")) toggle("Buscar a la izquierda","mainTabsSearchOrbLeft");
        }
    }

    void save() {
        ArrayList<String> visible = order();
        for (String id : ids) if (!id.equals("chats"))
            draft.putBoolean("mainTabsShow"+Character.toUpperCase(id.charAt(0))+id.substring(1), visible.contains(id));
        draft.putBoolean("mainTabsShowLabels",number("mainTabsLabelMode")!=2);
        saveCarbonSettings(draft);
        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.callTabsVisibleToggled);
    }
}
