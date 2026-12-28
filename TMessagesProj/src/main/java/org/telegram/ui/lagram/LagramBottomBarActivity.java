package org.telegram.ui.lagram;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

/**
 * Clean Gemini-style Main Bottom Bar customizer:
 * - Real live MainTabsLayout + GlassTabView preview with expanding active pill & uniform slot spacing
 * - Separated sections: Barra inferior, Píldora de selección, and Pestañas visibles
 * - Full-width CompactDropdownCell selectors and clean single-line switches
 */
public class LagramBottomBarActivity extends LagramUniversalSettingsFragment {

    private static final int ID_PREVIEW = 1;
    private static final int ID_DROP_BAR_PRESET = 2;
    private static final int ID_DROP_LABEL_MODE = 3;
    private static final int ID_DROP_WIDTH_MODE = 4;
    private static final int ID_SHOW_BADGE = 6;
    private static final int ID_BOTTOM_FADE = 7;

    private static final int ID_DROP_PILL_STYLE = 8;
    private static final int ID_SEARCH_ORB = 9;
    private static final int ID_DROP_SEARCH_ORB_SIDE = 10;

    private static final int ID_TAB_CONTACTS = 11;
    private static final int ID_TAB_CALLS = 12;
    private static final int ID_TAB_SETTINGS = 13;
    private static final int ID_TAB_PROFILE = 14;
    private static final int ID_TAB_SAVED = 15;
    private static final int ID_TAB_LAGRAM = 16;
    private static final int ID_TAB_MUSIC = 17;
    private static final int ID_DROP_DOCK_STYLE = 18;
    private static final int ID_DROP_DOCK_PALETTE = 19;
    private static final int ID_SETTINGS_AVATAR = 20;
    private static final int ID_DROP_INNER_CORNER = 21;
    private static final int ID_DROP_ITEM_GAP = 22;

    private static final int[] BAR_PRESET_IDS = new int[]{
            LagramConfig.MAIN_TABS_PRESET_M3_EXPRESSIVE,
            LagramConfig.MAIN_TABS_PRESET_EXPANDING,
            LagramConfig.MAIN_TABS_PRESET_CLASSIC,
            LagramConfig.MAIN_TABS_PRESET_MINIMAL,
            LagramConfig.MAIN_TABS_PRESET_ICONS_ONLY,
            LagramConfig.MAIN_TABS_PRESET_FULL
    };

    private static final String[] BAR_PRESET_OPTIONS = new String[]{
            "Estándar (Por defecto)",
            "Expandible",
            "Clásico",
            "Minimalista",
            "Solo iconos",
            "Completo"
    };

    private static final String[] BAR_PRESET_OPTIONS_CUSTOM = new String[]{
            "Estándar (Por defecto)",
            "Expandible",
            "Clásico",
            "Minimalista",
            "Solo iconos",
            "Completo",
            "Personalizado"
    };

    private static final int[] LABEL_MODE_VALUES = new int[]{
            LagramConfig.MAIN_TABS_LABEL_ACTIVE_ONLY,
            LagramConfig.MAIN_TABS_LABEL_ALWAYS,
            LagramConfig.MAIN_TABS_LABEL_ICONS_ONLY
    };

    private static final String[] LABEL_MODE_OPTIONS = new String[]{
            "Solo activa",
            "Siempre visibles",
            "Solo iconos"
    };

    private static final String[] WIDTH_OPTIONS = new String[]{
            "Automático",
            "Compacto",
            "Expandido"
    };

    private static final int[] PILL_STYLE_VALUES = new int[]{
            LagramConfig.MAIN_TABS_PILL_GLASS,
            LagramConfig.MAIN_TABS_PILL_CHIP,
            LagramConfig.MAIN_TABS_PILL_OUTLINE,
            LagramConfig.MAIN_TABS_PILL_SOLID,
            LagramConfig.MAIN_TABS_PILL_TEXT
    };

    private static final String[] PILL_STYLE_OPTIONS = new String[]{
            "Cápsula estándar",
            "Chip plano",
            "Contorno",
            "Sólida",
            "Minimal (solo texto)"
    };

    private static final String[] SEARCH_ORB_SIDE_OPTIONS = new String[]{
            "Derecha",
            "Izquierda"
    };

    @Override
    protected CharSequence getTitle() {
        return "Barra inferior";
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
                if (child instanceof LagramSettingsComponents.RealMainTabsPreviewCell) {
                    ((LagramSettingsComponents.RealMainTabsPreviewCell) child).rebuildPreview();
                }
            }
            if (listView.adapter != null) {
                listView.adapter.update(true);
            }
        }
        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.callTabsVisibleToggled);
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

        // 1. Vista previa en vivo
        items.add(UItem.asHeader("Vista previa en vivo"));
        items.add(LagramSettingsComponents.RealMainTabsPreviewCell.Factory.of(ID_PREVIEW));
        items.add(UItem.asShadow("Mantén presionada una pestaña en la vista previa y arrástrala para cambiar su posición."));

        // 2. Barra inferior (estructura, etiquetas, ancho y contenedor)
        int activePreset = LagramConfig.getCurrentMainTabsPreset();
        int presetIdx = indexOf(BAR_PRESET_IDS, activePreset, -1);
        String[] presetMenu = presetIdx >= 0 ? BAR_PRESET_OPTIONS : BAR_PRESET_OPTIONS_CUSTOM;
        int selectedPresetIdx = presetIdx >= 0 ? presetIdx : presetMenu.length - 1;

        items.add(UItem.asHeader("Barra inferior"));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_BAR_PRESET,
                R.drawable.msg_theme,
                "Estilo de barra",
                presetMenu,
                selectedPresetIdx,
                which -> {
                    if (which >= 0 && which < BAR_PRESET_IDS.length) {
                        LagramConfig.applyMainTabsPreset(BAR_PRESET_IDS[which]);
                        refreshLivePreview();
                    }
                }
        ));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_PILL_STYLE,
                R.drawable.msg_palette,
                "Estilo de cápsula",
                PILL_STYLE_OPTIONS,
                indexOf(PILL_STYLE_VALUES, LagramConfig.mainTabsPillStyle, 0),
                which -> {
                    if (which >= 0 && which < PILL_STYLE_VALUES.length) {
                        LagramConfig.setMainTabsPillStyle(PILL_STYLE_VALUES[which]);
                        refreshLivePreview();
                    }
                }
        ));
        items.add(UItem.asCheck(ID_SETTINGS_AVATAR, "Avatar de perfil en Ajustes").setChecked(LagramConfig.mainTabsSettingsAvatar));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_LABEL_MODE,
                R.drawable.msg_edit,
                "Etiquetas",
                LABEL_MODE_OPTIONS,
                indexOf(LABEL_MODE_VALUES, LagramConfig.mainTabsLabelMode, 0),
                which -> {
                    if (which >= 0 && which < LABEL_MODE_VALUES.length) {
                        LagramConfig.setMainTabsLabelMode(LABEL_MODE_VALUES[which]);
                        refreshLivePreview();
                    }
                }
        ));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_WIDTH_MODE,
                R.drawable.msg_list,
                "Ancho de cápsula",
                WIDTH_OPTIONS,
                Math.max(0, Math.min(WIDTH_OPTIONS.length - 1, LagramConfig.mainTabsWidthMode)),
                which -> {
                    LagramConfig.setMainTabsWidthMode(which);
                    refreshLivePreview();
                }
        ));
        items.add(UItem.asCheck(ID_SHOW_BADGE, "Contador de no leídos").setChecked(LagramConfig.mainTabsShowBadge));
        items.add(UItem.asCheck(ID_BOTTOM_FADE, "Degradado inferior").setChecked(LagramConfig.mainTabsShowBottomFade));
        items.add(UItem.asShadow(null));

        // 3. Búsqueda en pantalla principal (exclusión mutua con la barra superior)
        items.add(UItem.asHeader("Búsqueda en pantalla principal"));
        items.add(UItem.asCheck(ID_SEARCH_ORB, "Orbe de búsqueda fijo abajo").setChecked(LagramConfig.mainTabsSearchOrb));
        if (LagramConfig.mainTabsSearchOrb) {
            items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                    ID_DROP_SEARCH_ORB_SIDE,
                    R.drawable.msg_search,
                    "Posición del orbe",
                    SEARCH_ORB_SIDE_OPTIONS,
                    LagramConfig.mainTabsSearchOrbLeft ? 1 : 0,
                    which -> {
                        LagramConfig.setMainTabsSearchOrbLeft(which == 1);
                        refreshLivePreview();
                    }
            ));
        }
        items.add(UItem.asShadow(
                "Al activarlo, el orbe de búsqueda queda fijo y separado junto a la barra inferior (que se autoadapta al espacio disponible) y la píldora superior se desactiva automáticamente. Si lo desactivas, vuelve la búsqueda superior oculta de Telegram al deslizar hacia abajo."
        ));

        // 4. Pestañas visibles (directo, sin submenú ni BottomSheet)
        items.add(UItem.asHeader("Pestañas visibles · " + LagramConfig.getMainTabsVisibleCount()));
        items.add(UItem.asCheck(ID_TAB_CONTACTS, "Contactos / Noticias").setChecked(LagramConfig.mainTabsShowContacts));
        items.add(UItem.asCheck(ID_TAB_CALLS, "Llamadas").setChecked(LagramConfig.mainTabsShowCalls));
        items.add(UItem.asCheck(ID_TAB_SETTINGS, "Ajustes").setChecked(LagramConfig.mainTabsShowSettings));
        items.add(UItem.asCheck(ID_TAB_MUSIC, LocaleController.getString(R.string.LagramBottomBarMusic)).setChecked(LagramConfig.mainTabsShowMusic));
        items.add(UItem.asCheck(ID_TAB_PROFILE, "Perfil").setChecked(LagramConfig.mainTabsShowProfile));
        items.add(UItem.asCheck(ID_TAB_SAVED, "Mensajes guardados").setChecked(LagramConfig.mainTabsShowSaved));
        items.add(UItem.asCheck(ID_TAB_LAGRAM, "Ajustes de Lagram").setChecked(LagramConfig.mainTabsShowLagram));
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ID_SETTINGS_AVATAR:
                LagramConfig.toggleMainTabsSettingsAvatar();
                break;
            case ID_SHOW_BADGE:
                LagramConfig.toggleMainTabsShowBadge();
                break;
            case ID_BOTTOM_FADE:
                LagramConfig.toggleMainTabsShowBottomFade();
                break;
            case ID_SEARCH_ORB:
                LagramConfig.toggleMainTabsSearchOrb();
                break;
            case ID_TAB_CONTACTS:
                LagramConfig.toggleMainTabsShowContacts();
                break;
            case ID_TAB_CALLS:
                LagramConfig.toggleMainTabsShowCalls();
                break;
            case ID_TAB_SETTINGS:
                LagramConfig.toggleMainTabsShowSettings();
                break;
            case ID_TAB_MUSIC:
                LagramConfig.toggleMainTabsShowMusic();
                break;
            case ID_TAB_PROFILE:
                LagramConfig.toggleMainTabsShowProfile();
                break;
            case ID_TAB_SAVED:
                LagramConfig.toggleMainTabsShowSaved();
                break;
            case ID_TAB_LAGRAM:
                LagramConfig.toggleMainTabsShowLagram();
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
