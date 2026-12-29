package org.telegram.ui.lagram;

import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import java.util.ArrayList;
import org.telegram.messenger.*;
import org.telegram.ui.Components.FilterTabsView;
import org.telegram.ui.FiltersSetupActivity;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LagramConfig.*;
import static android.view.ViewGroup.LayoutParams.*;

public class LagramFolderBarActivity extends CarbonEditor {
    public LagramFolderBarActivity() {}
    public LagramFolderBarActivity(int page) { section = page; }

    String title() { return "Carpetas"; }
    String[] pages() { return new String[]{"Estilo", "Orden", "Ajustes"}; }

    void load() {
        option("folderTabsStyle", folderTabsStyle, 0);
        option("folderTabsIndicator", folderTabsIndicator, 1);
        option("folderTabsCounter", folderTabsCounter, FOLDER_COUNTER_PILL);
        option("folderTabsCompact", folderTabsCompact, false);
        option("folderTabsCentered", folderTabsCentered, false);
        option("folderTabsAbbreviateCount", folderTabsAbbreviateCount, true);
        option("folderTabsPillLength", folderTabsPillLength, 0);
        option("folderTabsPillShape", folderTabsPillShape, 0);
        option("rememberLastFolder", rememberLastFolder, false);
        option("carbonFolderGap", carbonFolderGap, 6);
        option("carbonFolderIcon", carbonFolderIcon, 18);
        option("carbonFolderText", carbonFolderText, 14);
        orderKey = carbonFoldersKey(currentAccount);
        ArrayList<MessagesController.DialogFilter> filters = getMessagesController().getDialogFilters();
        for (MessagesController.DialogFilter f : filters)
            choice(CarbonFolders.key(f),f.isDefault() ? "Todos" : f.name,FilterTabsView.resolveLagramFolderIconRes(f,f.isDefault()));
        ArrayList<String> visible = new ArrayList<>();
        for (int i : CarbonFolders.visible(filters,currentAccount)) visible.add(ids.get(i));
        defaults.putString(orderKey,TextUtils.join(",",ids));
        draft.putString(orderKey,TextUtils.join(",",visible));
    }

    void drawPreview() {
        if (ids.isEmpty()) preview.addView(text("   Crea una carpeta para verla aquí",14,muted,false),MATCH_PARENT,dp(48));
        else strip(false);
    }

    void fill() {
        if (section==0) {
            heading("Estilo rápido");
            presets(new String[]{"Estándar","Minimalista","Iconos","Compacto","Texto","Vertical"},
                    new String[]{"folderTabsStyle","folderTabsIndicator","folderTabsPillLength"},
                    new int[][]{{0,1,0},{2,3,0},{1,1,0},{0,1,2},{2,1,0},{3,1,0}});
            select("Contenido","folderTabsStyle","Icono y texto","Iconos","Texto","Icono arriba");
            String[] indicators = {"Píldora","Línea","Texto","Contorno","Punto"};
            LinearLayout indicator = row("Selección");
            indicator.addView(text(indicators[Math.max(0,number("folderTabsIndicator")-1)] + "  ⌄",14,accent,false));
            indicator.setOnClickListener(v -> menu("Selección", indicators, i -> {
                remember();
                draft.putInt("folderTabsIndicator",i+1);
                update();
            }));
            select("Forma","folderTabsPillShape","Cápsula","Adaptable","Redondeada");
            select("Longitud","folderTabsPillLength","Normal","Amplia","Corta");
            toggle("Compactas","folderTabsCompact");
            slider("Separación","carbonFolderGap",2,14);
            slider("Iconos","carbonFolderIcon",15,24);
            slider("Texto","carbonFolderText",12,17);
        } else if (section==1) {
            if (!ids.isEmpty()) orderRows(null);
            heading("Telegram");
            row("Administrar carpetas  ›").setOnClickListener(v -> presentFragment(new FiltersSetupActivity()));
            hint("El orden y la visibilidad se guardan en este dispositivo. Ocultar una carpeta conserva sus chats.");
        } else {
            heading("Contadores");
            select("Formato","folderTabsCounter","Píldora","Flotante","Punto","Oculto","Texto","Acento","Contorno");
            toggle("Abreviar cantidades","folderTabsAbbreviateCount");
            heading("Navegación");
            toggle("Centrar carpetas","folderTabsCentered");
            toggle("Recordar la última carpeta","rememberLastFolder");
        }
    }

    void save() {
        ArrayList<String> hidden = new ArrayList<>(ids);
        hidden.removeAll(order());
        if (!ids.isEmpty()) draft.putString(orderKey,order().equals(ids) ? "" : draft.getString(orderKey)+"|"+TextUtils.join(",",hidden));
        draft.putBoolean("hideAllChatsFolder",false);
        saveCarbonSettings(draft);
        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogFiltersUpdated);
    }
}
