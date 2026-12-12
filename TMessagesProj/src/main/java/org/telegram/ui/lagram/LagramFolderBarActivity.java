package org.telegram.ui.lagram;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

/**
 * Native segmented Top Folder Bar customizer using UniversalFragment + listView.setSections():
 * - Real live FilterTabsView preview with the user's actual DialogFilters & unread counts
 * - Compact 2x3 PresetGridCell with 6 one-tap styles (zero horizontal clipping)
 * - Native IconSwitchCell toggles + inline CompactDropdownCell selectors
 */
public class LagramFolderBarActivity extends LagramUniversalSettingsFragment {

    private static final int ID_PREVIEW = 1;
    private static final int ID_PRESETS = 2;
    private static final int ID_COMPACT = 3;
    private static final int ID_HIDE_ALL = 4;
    private static final int ID_REMEMBER_LAST = 5;
    private static final int ID_GLASS_TINT = 6;
    private static final int ID_ABBREVIATE = 7;
    private static final int ID_CENTERED = 8;
    private static final int ID_DROP_INDICATOR = 9;
    private static final int ID_DROP_CONTAINER = 10;
    private static final int ID_DROP_COUNTER = 11;
    private static final int ID_DROP_FORMAT = 12;

    private static final String[] INDICATOR_OPTIONS = new String[]{"Glass", "Chip de acento", "Línea", "Solo texto"};
    private static final String[] CONTAINER_OPTIONS = new String[]{"Cápsula Glass", "Barra plana", "Sin fondo"};
    private static final String[] COUNTER_OPTIONS = new String[]{"Glass", "Flotante", "Texto", "Punto", "Oculto"};
    private static final String[] FORMAT_OPTIONS = new String[]{"Icono + Texto", "Iconos", "Texto"};

    private static final int[] PRESET_IDS = new int[] {
            LagramConfig.FOLDER_PRESET_GLASS,
            LagramConfig.FOLDER_PRESET_CHIPS,
            LagramConfig.FOLDER_PRESET_MINIMAL,
            LagramConfig.FOLDER_PRESET_ICON_TEXT,
            LagramConfig.FOLDER_PRESET_ICONS_ONLY,
            LagramConfig.FOLDER_PRESET_LINE
    };

    private static final String[] PRESET_NAMES = new String[] {
            "Cristal Glass",
            "Chips",
            "Minimalista",
            "Icono + Texto",
            "Solo iconos",
            "Línea"
    };

    private static final String[] PRESET_DESCS = new String[] {
            "Cápsula + píldora",
            "Chip de acento",
            "Compacto + mini nº",
            "Icono y nombre",
            "Centrado compacto",
            "Subrayado clásico"
    };

    @Override
    protected CharSequence getTitle() {
        return "Carpetas superiores";
    }

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();
        View view = super.createView(context);
        listView.setSegmentedSections();
        updateBackdropColor();
        return view;
    }

    private void updateBackdropColor() {
        if (fragmentView == null || listView == null) {
            return;
        }
        if (LagramConfig.amoledSettingsBackdrop && Theme.isCurrentThemeDark()) {
            fragmentView.setBackgroundColor(0xFF000000);
            listView.setBackgroundColor(0xFF000000);
        } else {
            int bg = Theme.getColor(Theme.key_windowBackgroundGray);
            fragmentView.setBackgroundColor(bg);
            listView.setBackgroundColor(bg);
        }
    }

    private void refreshLivePreview() {
        if (listView != null) {
            for (int i = 0, n = listView.getChildCount(); i < n; i++) {
                View child = listView.getChildAt(i);
                if (child instanceof LagramSettingsComponents.RealFolderTabsPreviewCell) {
                    ((LagramSettingsComponents.RealFolderTabsPreviewCell) child).rebuildTabs();
                }
            }
            if (listView.adapter != null) {
                listView.adapter.update(true);
            }
        }
        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogFiltersUpdated);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        LagramConfig.ensureLoaded();

        items.add(UItem.asHeader("Vista previa en vivo"));
        items.add(LagramSettingsComponents.RealFolderTabsPreviewCell.Factory.of(ID_PREVIEW));
        items.add(UItem.asShadow(null));

        int activePreset = LagramConfig.getCurrentFolderTabsPreset();
        int selectedIdx = -1;
        for (int i = 0; i < PRESET_IDS.length; i++) {
            if (PRESET_IDS[i] == activePreset) {
                selectedIdx = i;
                break;
            }
        }

        items.add(UItem.asHeader("Estilos rápidos (1 toque)"));
        items.add(LagramSettingsComponents.PresetGridCell.Factory.of(
                ID_PRESETS,
                PRESET_NAMES,
                PRESET_DESCS,
                selectedIdx,
                idx -> {
                    if (idx >= 0 && idx < PRESET_IDS.length) {
                        LagramConfig.applyFolderTabsPreset(PRESET_IDS[idx]);
                        refreshLivePreview();
                    }
                }
        ));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader("Ajustes principales"));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_COMPACT,
                R.drawable.msg_list,
                "Densidad compacta",
                "Reduce altura y espaciado de las pestañas",
                LagramConfig.folderTabsCompact
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_HIDE_ALL,
                R.drawable.msg_folders,
                "Ocultar pestaña «Todos»",
                "Empieza directamente en tu primera carpeta",
                LagramConfig.hideAllChatsFolder
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_REMEMBER_LAST,
                R.drawable.msg_pin,
                "Recordar última carpeta",
                "Abrir Lagram en la última carpeta que usaste",
                LagramConfig.rememberLastFolder
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_GLASS_TINT,
                R.drawable.msg_theme,
                "Tinte del indicador Glass",
                "Alterna entre cristal neutro puro o acento suave",
                LagramConfig.folderTabsGlassAccentTint
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_ABBREVIATE,
                R.drawable.msg_notifications,
                "Abreviar contadores (99+)",
                "Muestra 99+ cuando una carpeta supera cien no leídos",
                LagramConfig.folderTabsAbbreviateCount
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_CENTERED,
                R.drawable.msg_list,
                "Centrar pestañas",
                "Alinea al centro cuando caben en pantalla",
                LagramConfig.folderTabsCentered
        ));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader("Personalización detallada"));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_INDICATOR,
                R.drawable.msg_theme,
                "Indicador activo",
                INDICATOR_OPTIONS,
                LagramConfig.folderTabsIndicator,
                which -> {
                    LagramConfig.setFolderTabsIndicator(which);
                    refreshLivePreview();
                }
        ));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_CONTAINER,
                R.drawable.msg_photo_blur,
                "Contenedor de barra",
                CONTAINER_OPTIONS,
                LagramConfig.folderTabsContainer,
                which -> {
                    LagramConfig.setFolderTabsContainer(which);
                    refreshLivePreview();
                }
        ));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_COUNTER,
                R.drawable.msg_notifications,
                "Estilo de contadores",
                COUNTER_OPTIONS,
                counterIndexFromConfig(LagramConfig.folderTabsCounter),
                which -> {
                    LagramConfig.setFolderTabsCounter(configFromCounterIndex(which));
                    refreshLivePreview();
                }
        ));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_FORMAT,
                R.drawable.msg_folders,
                "Formato de pestaña",
                FORMAT_OPTIONS,
                LagramConfig.folderTabsStyle,
                which -> {
                    LagramConfig.setFolderTabsStyle(which);
                    refreshLivePreview();
                }
        ));
        items.add(UItem.asShadow("Los cambios se aplican al instante en la barra de carpetas de tu pantalla principal."));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ID_COMPACT:
                boolean compact = LagramConfig.toggleFolderTabsCompact();
                if (view instanceof LagramSettingsComponents.IconSwitchCell) {
                    ((LagramSettingsComponents.IconSwitchCell) view).setChecked(compact);
                }
                refreshLivePreview();
                break;
            case ID_HIDE_ALL:
                boolean hideAll = LagramConfig.toggleHideAllChatsFolder();
                if (view instanceof LagramSettingsComponents.IconSwitchCell) {
                    ((LagramSettingsComponents.IconSwitchCell) view).setChecked(hideAll);
                }
                refreshLivePreview();
                break;
            case ID_REMEMBER_LAST:
                boolean remember = LagramConfig.toggleRememberLastFolder();
                if (view instanceof LagramSettingsComponents.IconSwitchCell) {
                    ((LagramSettingsComponents.IconSwitchCell) view).setChecked(remember);
                }
                break;
            case ID_GLASS_TINT:
                boolean accentTint = LagramConfig.toggleFolderTabsGlassAccentTint();
                if (view instanceof LagramSettingsComponents.IconSwitchCell) {
                    ((LagramSettingsComponents.IconSwitchCell) view).setChecked(accentTint);
                }
                refreshLivePreview();
                break;
            case ID_ABBREVIATE:
                boolean abbr = LagramConfig.toggleFolderTabsAbbreviateCount();
                if (view instanceof LagramSettingsComponents.IconSwitchCell) {
                    ((LagramSettingsComponents.IconSwitchCell) view).setChecked(abbr);
                }
                refreshLivePreview();
                break;
            case ID_CENTERED:
                boolean centered = LagramConfig.toggleFolderTabsCentered();
                if (view instanceof LagramSettingsComponents.IconSwitchCell) {
                    ((LagramSettingsComponents.IconSwitchCell) view).setChecked(centered);
                }
                refreshLivePreview();
                break;
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }

    private static int counterIndexFromConfig(int mode) {
        switch (mode) {
            case LagramConfig.FOLDER_COUNTER_FLOATING: return 1;
            case LagramConfig.FOLDER_COUNTER_TEXT: return 2;
            case LagramConfig.FOLDER_COUNTER_DOT: return 3;
            case LagramConfig.FOLDER_COUNTER_NONE: return 4;
            case LagramConfig.FOLDER_COUNTER_GLASS:
            default: return 0;
        }
    }

    private static int configFromCounterIndex(int idx) {
        switch (idx) {
            case 1: return LagramConfig.FOLDER_COUNTER_FLOATING;
            case 2: return LagramConfig.FOLDER_COUNTER_TEXT;
            case 3: return LagramConfig.FOLDER_COUNTER_DOT;
            case 4: return LagramConfig.FOLDER_COUNTER_NONE;
            case 0:
            default: return LagramConfig.FOLDER_COUNTER_GLASS;
        }
    }
}
