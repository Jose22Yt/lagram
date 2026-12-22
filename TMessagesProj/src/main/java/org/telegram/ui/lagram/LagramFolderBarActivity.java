package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.utils.glass.BaseFragmentSimpleGlass;

import java.util.ArrayList;

/**
 * Top Folder Bar customizer:
 * - Sticky live FilterTabsView preview pinned below SimpleActionBar while scrolling
 * - Horizontal quick preset chips + 4 clean grouped sections (Apariencia, Forma y barra, Contadores, Comportamiento)
 * - Conditional counter sub-options hidden automatically when counters are set to Oculto
 */
public class LagramFolderBarActivity extends LagramUniversalSettingsFragment {

    private static final int ID_PRESET_CAROUSEL = 2;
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
    private static final int ID_IDLE_COUNTER_ACCENT = 15;
    private static final int ID_DROP_LENGTH = 16;
    private static final int ID_DROP_SHAPE = 17;
    private static final int ID_DROP_HARMONY = 18;

    private static final int STICKY_PREVIEW_HEIGHT_DP = 155;

    private static final int[] PRESET_IDS = new int[]{
            LagramConfig.FOLDER_PRESET_M3_EXPRESSIVE,
            LagramConfig.FOLDER_PRESET_CHIPS,
            LagramConfig.FOLDER_PRESET_GLASS,
            LagramConfig.FOLDER_PRESET_OUTLINE,
            LagramConfig.FOLDER_PRESET_MINIMAL,
            LagramConfig.FOLDER_PRESET_ICON_TEXT,
            LagramConfig.FOLDER_PRESET_ICONS_ONLY,
            LagramConfig.FOLDER_PRESET_LINE
    };

    private static final String[] PRESET_OPTIONS = new String[]{
            "Material 3 Expressive",
            "Píldoras sólidas",
            "Cristal Glass",
            "Contorno neón",
            "Minimalista",
            "Icono + Texto",
            "Solo iconos",
            "Línea clásica"
    };

    private static final int[] LENGTH_VALUES = new int[]{
            LagramConfig.FOLDER_PILL_LENGTH_LONG,
            LagramConfig.FOLDER_PILL_LENGTH_XL,
            LagramConfig.FOLDER_PILL_LENGTH_SHORT
    };

    private static final String[] LENGTH_OPTIONS = new String[]{
            "Larga (Recomendada)",
            "Extra larga",
            "Corta"
    };

    private static final int[] SHAPE_VALUES = new int[]{
            LagramConfig.FOLDER_PILL_SHAPE_CAPSULE,
            LagramConfig.FOLDER_PILL_SHAPE_MORPH,
            LagramConfig.FOLDER_PILL_SHAPE_SQUIRCLE
    };

    private static final String[] SHAPE_OPTIONS = new String[]{
            "Cápsula",
            "Morfológica",
            "Squircle"
    };

    private static final int[] HARMONY_VALUES = new int[]{
            LagramConfig.FOLDER_HARMONY_DEEP,
            LagramConfig.FOLDER_HARMONY_TINT,
            LagramConfig.FOLDER_HARMONY_ANALOG
    };

    private static final String[] HARMONY_OPTIONS = new String[]{
            "Acento profundo",
            "Tinte claro del acento",
            "Acento análogo"
    };

    private static final int[] INDICATOR_VALUES = new int[]{
            LagramConfig.FOLDER_INDICATOR_M3_EXPRESSIVE,
            LagramConfig.FOLDER_INDICATOR_PILL,
            LagramConfig.FOLDER_INDICATOR_GLASS,
            LagramConfig.FOLDER_INDICATOR_OUTLINE,
            LagramConfig.FOLDER_INDICATOR_LINE,
            LagramConfig.FOLDER_INDICATOR_DOT,
            LagramConfig.FOLDER_INDICATOR_TEXT
    };

    private static final String[] INDICATOR_OPTIONS = new String[]{
            "Material 3 Expressive",
            "Píldora acento",
            "Píldora adaptable",
            "Contorno",
            "Línea",
            "Punto inferior",
            "Solo texto"
    };

    private static final int[] CONTAINER_VALUES = new int[]{
            LagramConfig.FOLDER_CONTAINER_TRANSPARENT,
            LagramConfig.FOLDER_CONTAINER_GLASS,
            LagramConfig.FOLDER_CONTAINER_TINTED,
            LagramConfig.FOLDER_CONTAINER_FLAT
    };

    private static final String[] CONTAINER_OPTIONS = new String[]{
            "Sin fondo",
            "Cápsula Glass",
            "Cápsula acento",
            "Barra plana"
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
            "Doble acento",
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

    private FrameLayout stickyPreviewContainer;
    private LagramSettingsComponents.RealFolderTabsPreviewCell stickyPreviewCell;

    @Override
    protected CharSequence getTitle() {
        return "Carpetas superiores";
    }

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();
        View view = super.createView(context);
        listView.setSegmentedSections();
        return view;
    }

    @Override
    protected void onViewCreated(View view) {
        super.onViewCreated(view);
        if (view instanceof FrameLayout) {
            final Context context = view.getContext();
            stickyPreviewContainer = new FrameLayout(context);
            stickyPreviewContainer.setBackgroundColor(getSimpleGlassBackgroundColor());
            stickyPreviewContainer.setClickable(true);

            stickyPreviewCell = new LagramSettingsComponents.RealFolderTabsPreviewCell(context, resourceProvider);
            stickyPreviewCell.setNeedDivider(true);
            stickyPreviewContainer.addView(
                    stickyPreviewCell,
                    LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP)
            );

            ((FrameLayout) view).addView(
                    stickyPreviewContainer,
                    LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP)
            );
            updateStickyPreviewLayout();
        }
    }

    @Override
    protected void applyLagramBackdrop() {
        super.applyLagramBackdrop();
        if (stickyPreviewContainer != null) {
            stickyPreviewContainer.setBackgroundColor(getSimpleGlassBackgroundColor());
        }
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        super.onInsets(left, top, right, bottom);
        updateStickyPreviewLayout();
    }

    private int getHeaderTopInset() {
        if (simpleActionBar != null && simpleActionBar.getOccupyStatusBar()) {
            return Math.max(mSystemInsets.top, AndroidUtilities.statusBarHeight);
        }
        return mSystemInsets.top;
    }

    private void updateStickyPreviewLayout() {
        final int topInset = getHeaderTopInset();
        final int actionBarH = ActionBar.getCurrentActionBarHeight();
        final int headerBottom = topInset + actionBarH;
        if (stickyPreviewContainer != null) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) stickyPreviewContainer.getLayoutParams();
            if (lp != null && lp.topMargin != headerBottom) {
                lp.topMargin = headerBottom;
                stickyPreviewContainer.setLayoutParams(lp);
            }
        }
        if (listView != null) {
            BaseFragmentSimpleGlass.setListViewParams(
                    listView,
                    topInset,
                    mSystemInsets.bottom,
                    actionBarH + dp(STICKY_PREVIEW_HEIGHT_DP),
                    0
            );
        }
    }

    @Override
    public void onFragmentDestroy() {
        stickyPreviewCell = null;
        stickyPreviewContainer = null;
        super.onFragmentDestroy();
    }

    private void refreshLivePreview() {
        if (stickyPreviewCell != null) {
            stickyPreviewCell.rebuildTabs();
        }
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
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

        int activePreset = LagramConfig.getCurrentFolderTabsPreset();
        int presetIdx = indexOf(PRESET_IDS, activePreset, -1);

        items.add(UItem.asHeader("Estilo rápido"));
        items.add(LagramSettingsComponents.PresetCarouselCell.Factory.of(
                ID_PRESET_CAROUSEL,
                PRESET_OPTIONS,
                null,
                presetIdx,
                which -> {
                    if (which >= 0 && which < PRESET_IDS.length) {
                        LagramConfig.applyFolderTabsPreset(PRESET_IDS[which]);
                        refreshLivePreview();
                    }
                }
        ));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader("Apariencia"));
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
        items.add(UItem.asCheck(ID_GLASS_ENABLED, "Efecto Glass en píldoras").setChecked(LagramConfig.folderTabsGlassEnabled));
        items.add(UItem.asCheck(ID_GLASS_TINT, "Acento del tema en píldora").setChecked(LagramConfig.folderTabsGlassAccentTint));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader("Forma y barra"));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_SHAPE,
                R.drawable.msg_theme,
                "Forma de píldoras",
                SHAPE_OPTIONS,
                indexOf(SHAPE_VALUES, LagramConfig.folderTabsPillShape, 0),
                which -> {
                    if (which >= 0 && which < SHAPE_VALUES.length) {
                        LagramConfig.setFolderTabsPillShape(SHAPE_VALUES[which]);
                        refreshLivePreview();
                    }
                }
        ));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_LENGTH,
                R.drawable.msg_folders,
                "Largo de píldoras",
                LENGTH_OPTIONS,
                indexOf(LENGTH_VALUES, LagramConfig.folderTabsPillLength, 0),
                which -> {
                    if (which >= 0 && which < LENGTH_VALUES.length) {
                        LagramConfig.setFolderTabsPillLength(LENGTH_VALUES[which]);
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
        items.add(UItem.asCheck(ID_COMPACT, "Densidad compacta").setChecked(LagramConfig.folderTabsCompact));
        items.add(UItem.asCheck(ID_CENTERED, "Centrar pestañas").setChecked(LagramConfig.folderTabsCentered));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader("Contadores"));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_DROP_COUNTER,
                R.drawable.msg_notifications,
                "Estilo de contador",
                COUNTER_OPTIONS,
                indexOf(COUNTER_VALUES, LagramConfig.folderTabsCounter, 0),
                which -> {
                    if (which >= 0 && which < COUNTER_VALUES.length) {
                        LagramConfig.setFolderTabsCounter(COUNTER_VALUES[which]);
                        refreshLivePreview();
                    }
                }
        ));
        if (LagramConfig.folderTabsCounter != LagramConfig.FOLDER_COUNTER_NONE) {
            items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                    ID_DROP_HARMONY,
                    R.drawable.msg_theme,
                    "Armonía de contador",
                    HARMONY_OPTIONS,
                    indexOf(HARMONY_VALUES, LagramConfig.folderTabsCounterHarmony, 0),
                    which -> {
                        if (which >= 0 && which < HARMONY_VALUES.length) {
                            LagramConfig.setFolderTabsCounterHarmony(HARMONY_VALUES[which]);
                            refreshLivePreview();
                        }
                    }
            ));
            items.add(UItem.asCheck(ID_IDLE_COUNTER_ACCENT, "Contador inactivo con acento")
                    .setChecked(LagramConfig.folderTabsIdleCounterAccent));
            items.add(UItem.asCheck(ID_ABBREVIATE, "Abreviar contadores (99+)")
                    .setChecked(LagramConfig.folderTabsAbbreviateCount));
        }
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader("Comportamiento"));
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
        items.add(UItem.asCheck(ID_HIDE_ALL, "Ocultar pestaña «Todos»").setChecked(LagramConfig.hideAllChatsFolder));
        items.add(UItem.asCheck(ID_REMEMBER_LAST, "Recordar última carpeta").setChecked(LagramConfig.rememberLastFolder));
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ID_GLASS_ENABLED:
                LagramConfig.toggleFolderTabsGlassEnabled();
                break;
            case ID_IDLE_COUNTER_ACCENT:
                LagramConfig.toggleFolderTabsIdleCounterAccent();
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
                item.checked = LagramConfig.toggleRememberLastFolder();
                if (listView != null && listView.adapter != null) {
                    listView.adapter.update(true);
                }
                return;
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
