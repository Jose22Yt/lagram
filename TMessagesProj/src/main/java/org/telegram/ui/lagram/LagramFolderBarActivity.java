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
 * Clean Gemini-style Top Folder Bar customizer:
 * - Real live FilterTabsView preview with actual DialogFilters & unread counts
 * - Full-width CompactDropdownCell selectors (Style preset + Indicator + Container + Counters + Format)
 * - Clean grouped switches including dedicated Lagram Glass toggle
 */
public class LagramFolderBarActivity extends LagramUniversalSettingsFragment {

    private static final int ID_PREVIEW = 1;
    private static final int ID_DROP_PRESET = 2;
    private static final int ID_DROP_INDICATOR = 3;
    private static final int ID_DROP_CONTAINER = 4;
    private static final int ID_DROP_COUNTER = 5;
    private static final int ID_DROP_FORMAT = 6;
    private static final int ID_GLASS_ENABLED = 7;
    private static final int ID_GLASS_TINT = 8;
    private static final int ID_COMPACT = 9;
    private static final int ID_HIDE_ALL = 10;
    private static final int ID_REMEMBER_LAST = 11;
    private static final int ID_ABBREVIATE = 12;
    private static final int ID_CENTERED = 13;

    private static final int[] PRESET_IDS = new int[]{
            LagramConfig.FOLDER_PRESET_GLASS,
            LagramConfig.FOLDER_PRESET_CHIPS,
            LagramConfig.FOLDER_PRESET_OUTLINE,
            LagramConfig.FOLDER_PRESET_MINIMAL,
            LagramConfig.FOLDER_PRESET_ICON_TEXT,
            LagramConfig.FOLDER_PRESET_ICONS_ONLY,
            LagramConfig.FOLDER_PRESET_LINE
    };

    private static final String[] PRESET_OPTIONS = new String[]{
            "Cristal Glass",
            "Acento vibrante",
            "Contorno neón",
            "Minimalista",
            "Icono + Texto",
            "Solo iconos",
            "Línea clásica"
    };

    private static final String[] PRESET_OPTIONS_CUSTOM = new String[]{
            "Cristal Glass",
            "Acento vibrante",
            "Contorno neón",
            "Minimalista",
            "Icono + Texto",
            "Solo iconos",
            "Línea clásica",
            "Personalizado"
    };

    private static final int[] INDICATOR_VALUES = new int[]{
            LagramConfig.FOLDER_INDICATOR_GLASS,
            LagramConfig.FOLDER_INDICATOR_PILL,
            LagramConfig.FOLDER_INDICATOR_OUTLINE,
            LagramConfig.FOLDER_INDICATOR_LINE,
            LagramConfig.FOLDER_INDICATOR_DOT,
            LagramConfig.FOLDER_INDICATOR_TEXT
    };

    private static final String[] INDICATOR_OPTIONS = new String[]{
            "Glass",
            "Chip acento",
            "Contorno",
            "Línea",
            "Punto inferior",
            "Solo texto"
    };

    private static final int[] CONTAINER_VALUES = new int[]{
            LagramConfig.FOLDER_CONTAINER_GLASS,
            LagramConfig.FOLDER_CONTAINER_TINTED,
            LagramConfig.FOLDER_CONTAINER_FLAT,
            LagramConfig.FOLDER_CONTAINER_TRANSPARENT
    };

    private static final String[] CONTAINER_OPTIONS = new String[]{
            "Cápsula Glass",
            "Cápsula acento",
            "Barra plana",
            "Sin fondo"
    };

    private static final int[] COUNTER_VALUES = new int[]{
            LagramConfig.FOLDER_COUNTER_ACCENT,
            LagramConfig.FOLDER_COUNTER_GLASS,
            LagramConfig.FOLDER_COUNTER_OUTLINE,
            LagramConfig.FOLDER_COUNTER_FLOATING,
            LagramConfig.FOLDER_COUNTER_TEXT,
            LagramConfig.FOLDER_COUNTER_DOT,
            LagramConfig.FOLDER_COUNTER_NONE
    };

    private static final String[] COUNTER_OPTIONS = new String[]{
            "Píldora acento",
            "Glass",
            "Contorno",
            "Flotante",
            "Texto",
            "Punto",
            "Oculto"
    };

    private static final String[] FORMAT_OPTIONS = new String[]{
            "Icono + Texto",
            "Iconos",
            "Texto"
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

    private static int indexOf(int[] values, int target, int fallback) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == target) return i;
        }
        return fallback;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        LagramConfig.ensureLoaded();

        items.add(UItem.asHeader("Vista previa en vivo"));
        items.add(LagramSettingsComponents.RealFolderTabsPreviewCell.Factory.of(ID_PREVIEW));
        items.add(UItem.asShadow(null));

        int activePreset = LagramConfig.getCurrentFolderTabsPreset();
        int presetIdx = indexOf(PRESET_IDS, activePreset, -1);
        String[] presetMenu = presetIdx >= 0 ? PRESET_OPTIONS : PRESET_OPTIONS_CUSTOM;
        int selectedPresetIdx = presetIdx >= 0 ? presetIdx : presetMenu.length - 1;

        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_PRESET,
                R.drawable.msg_theme,
                "Estilo",
                presetMenu,
                selectedPresetIdx,
                which -> {
                    if (which >= 0 && which < PRESET_IDS.length) {
                        LagramConfig.applyFolderTabsPreset(PRESET_IDS[which]);
                        refreshLivePreview();
                    }
                }
        ));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_INDICATOR,
                R.drawable.msg_theme,
                "Indicador activo",
                INDICATOR_OPTIONS,
                indexOf(INDICATOR_VALUES, LagramConfig.folderTabsIndicator, 0),
                which -> {
                    if (which >= 0 && which < INDICATOR_VALUES.length) {
                        LagramConfig.setFolderTabsIndicator(INDICATOR_VALUES[which]);
                        refreshLivePreview();
                    }
                }
        ));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_CONTAINER,
                R.drawable.msg_photo_blur,
                "Contenedor de barra",
                CONTAINER_OPTIONS,
                indexOf(CONTAINER_VALUES, LagramConfig.folderTabsContainer, 0),
                which -> {
                    if (which >= 0 && which < CONTAINER_VALUES.length) {
                        LagramConfig.setFolderTabsContainer(CONTAINER_VALUES[which]);
                        refreshLivePreview();
                    }
                }
        ));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_COUNTER,
                R.drawable.msg_notifications,
                "Contadores",
                COUNTER_OPTIONS,
                indexOf(COUNTER_VALUES, LagramConfig.folderTabsCounter, 0),
                which -> {
                    if (which >= 0 && which < COUNTER_VALUES.length) {
                        LagramConfig.setFolderTabsCounter(COUNTER_VALUES[which]);
                        refreshLivePreview();
                    }
                }
        ));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_FORMAT,
                R.drawable.msg_folders,
                "Formato de pestaña",
                FORMAT_OPTIONS,
                Math.max(0, Math.min(FORMAT_OPTIONS.length - 1, LagramConfig.folderTabsStyle)),
                which -> {
                    LagramConfig.setFolderTabsStyle(which);
                    refreshLivePreview();
                }
        ));
        items.add(UItem.asShadow(null));

        items.add(UItem.asCheck(ID_GLASS_ENABLED, "Efecto Glass en carpetas").setChecked(LagramConfig.folderTabsGlassEnabled));
        items.add(UItem.asCheck(ID_GLASS_TINT, "Acento del tema en píldora").setChecked(LagramConfig.folderTabsGlassAccentTint));
        items.add(UItem.asCheck(ID_COMPACT, "Densidad compacta").setChecked(LagramConfig.folderTabsCompact));
        items.add(UItem.asCheck(ID_HIDE_ALL, "Ocultar pestaña «Todos»").setChecked(LagramConfig.hideAllChatsFolder));
        items.add(UItem.asCheck(ID_REMEMBER_LAST, "Recordar última carpeta").setChecked(LagramConfig.rememberLastFolder));
        items.add(UItem.asCheck(ID_ABBREVIATE, "Abreviar contadores (99+)").setChecked(LagramConfig.folderTabsAbbreviateCount));
        items.add(UItem.asCheck(ID_CENTERED, "Centrar pestañas").setChecked(LagramConfig.folderTabsCentered));
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ID_GLASS_ENABLED:
                LagramConfig.toggleFolderTabsGlassEnabled();
                break;
            case ID_GLASS_TINT:
                LagramConfig.toggleFolderTabsGlassAccentTint();
                break;
            case ID_COMPACT:
                LagramConfig.toggleFolderTabsCompact();
                break;
            case ID_HIDE_ALL:
                LagramConfig.toggleHideAllChatsFolder();
                break;
            case ID_REMEMBER_LAST:
                LagramConfig.toggleRememberLastFolder();
                break;
            case ID_ABBREVIATE:
                LagramConfig.toggleFolderTabsAbbreviateCount();
                break;
            case ID_CENTERED:
                LagramConfig.toggleFolderTabsCentered();
                break;
            default:
                return;
        }
        refreshLivePreview();
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
