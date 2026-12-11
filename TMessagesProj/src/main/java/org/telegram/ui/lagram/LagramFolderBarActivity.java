package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.IconBackgroundColors;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Switch;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

/**
 * Native segmented Top Folder Bar customizer using UniversalFragment + listView.setSections():
 * - Real live FilterTabsView preview with the user's actual DialogFilters & unread counts
 * - Sleek horizontal PresetCarouselCell with 6 one-tap styles
 * - Colorful modern IconSwitchCell toggles + BottomSheet for advanced customization
 */
public class LagramFolderBarActivity extends LagramUniversalSettingsFragment {

    private static final int ID_PREVIEW = 1;
    private static final int ID_PRESETS = 2;
    private static final int ID_COMPACT = 3;
    private static final int ID_HIDE_ALL = 4;
    private static final int ID_REMEMBER_LAST = 5;
    private static final int ID_GLASS_TINT = 6;
    private static final int ID_ABBREVIATE = 7;
    private static final int ID_ADVANCED = 8;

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
        items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                ID_ADVANCED,
                R.drawable.msg_customize,
                "Personalización avanzada",
                indicatorName(LagramConfig.folderTabsIndicator) + " · " + counterName(LagramConfig.folderTabsCounter),
                formatName(LagramConfig.folderTabsStyle)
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
            case ID_ADVANCED:
                if (getContext() != null) {
                    showAdvancedBottomSheet(getContext());
                }
                break;
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }

    private void showAdvancedBottomSheet(Context context) {
        BottomSheet.Builder builder = new BottomSheet.Builder(context, false, resourceProvider);
        LinearLayout sheet = new LinearLayout(context);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(12), dp(14), dp(12), dp(20));

        TextView title = new TextView(context);
        title.setText("Personalización avanzada");
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        sheet.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 10, 0, 10, 12));

        final TextView[] vals = new TextView[4];
        vals[0] = addSheetCycleRow(context, sheet, IconBackgroundColors.BLUE, R.drawable.msg_theme, "Indicador activo", indicatorName(LagramConfig.folderTabsIndicator), () -> {
            LagramConfig.setFolderTabsIndicator((LagramConfig.folderTabsIndicator + 1) % 4);
            vals[0].setText(indicatorName(LagramConfig.folderTabsIndicator));
            refreshLivePreview();
        });
        vals[1] = addSheetCycleRow(context, sheet, IconBackgroundColors.PURPLE, R.drawable.msg_photo_blur, "Contenedor de barra", containerName(LagramConfig.folderTabsContainer), () -> {
            LagramConfig.setFolderTabsContainer((LagramConfig.folderTabsContainer + 1) % 3);
            vals[1].setText(containerName(LagramConfig.folderTabsContainer));
            refreshLivePreview();
        });
        vals[2] = addSheetCycleRow(context, sheet, IconBackgroundColors.RED, R.drawable.msg_notifications, "Estilo de contadores", counterName(LagramConfig.folderTabsCounter), () -> {
            LagramConfig.setFolderTabsCounter((LagramConfig.folderTabsCounter + 1) % 5);
            vals[2].setText(counterName(LagramConfig.folderTabsCounter));
            refreshLivePreview();
        });
        vals[3] = addSheetCycleRow(context, sheet, IconBackgroundColors.GREEN, R.drawable.msg_folders, "Formato de pestaña", formatName(LagramConfig.folderTabsStyle), () -> {
            LagramConfig.setFolderTabsStyle((LagramConfig.folderTabsStyle + 1) % 3);
            vals[3].setText(formatName(LagramConfig.folderTabsStyle));
            refreshLivePreview();
        });

        addSheetSwitchRow(context, sheet, IconBackgroundColors.CYAN, R.drawable.msg_list, "Centrar pestañas", "Alinea al centro cuando caben en pantalla", LagramConfig.folderTabsCentered, () -> {
            LagramConfig.toggleFolderTabsCentered();
            refreshLivePreview();
        });

        builder.setCustomView(sheet);
        showDialog(builder.create());
    }

    private View createColoredIconBadge(Context context, IconBackgroundColors colors, int iconRes) {
        ImageView iv = new ImageView(context);
        iv.setScaleType(ImageView.ScaleType.CENTER);
        iv.setImageResource(iconRes);
        iv.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{colors.top, colors.bottom});
        bg.setCornerRadius(dp(9));
        iv.setBackground(bg);
        return iv;
    }

    private TextView addSheetCycleRow(Context context, LinearLayout parent, IconBackgroundColors colors, int iconRes, String label, String initialValue, Runnable onClick) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(11), dp(10), dp(11));
        row.setBackground(Theme.getSelectorDrawable(false));

        row.addView(createColoredIconBadge(context, colors, iconRes), LayoutHelper.createLinear(32, 32, 0, 0, 12, 0));

        TextView t = new TextView(context);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
        t.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        row.addView(t, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 8, 0));

        TextView v = new TextView(context);
        v.setText(initialValue);
        v.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        v.setTypeface(AndroidUtilities.bold());
        int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        v.setTextColor(accent);
        v.setPadding(dp(10), dp(4), dp(10), dp(4));
        LagramGlassSurface.apply(v, Theme.getColor(Theme.key_dialogBackground, resourceProvider),
                Theme.multAlpha(accent, 0.14f), 12, false, resourceProvider);
        row.addView(v, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        row.setOnClickListener(view -> {
            AndroidUtilities.vibrate(view);
            onClick.run();
        });
        parent.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return v;
    }

    private void addSheetSwitchRow(Context context, LinearLayout parent, IconBackgroundColors colors, int iconRes, String title, String subtitle, boolean initialChecked, Runnable onToggle) {
        View div = new View(context);
        div.setBackgroundColor(Theme.getColor(Theme.key_divider));
        parent.addView(div, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 54, 4, 12, 4));

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.setBackground(Theme.getSelectorDrawable(false));

        row.addView(createColoredIconBadge(context, colors, iconRes), LayoutHelper.createLinear(32, 32, 0, 0, 12, 0));

        LinearLayout left = new LinearLayout(context);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(context);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
        t.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        left.addView(t, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView s = new TextView(context);
        s.setText(subtitle);
        s.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        s.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        left.addView(s, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));
        row.addView(left, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 12, 0));

        Switch sw = new Switch(context, resourceProvider);
        sw.setClickable(false);
        sw.setFocusable(false);
        sw.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        sw.setChecked(initialChecked, false);
        row.addView(sw, LayoutHelper.createLinear(37, 20));

        row.setOnClickListener(v -> {
            sw.setChecked(!sw.isChecked(), true);
            onToggle.run();
        });
        parent.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private static String indicatorName(int mode) {
        switch (mode) {
            case LagramConfig.FOLDER_INDICATOR_PILL: return "Chip de acento";
            case LagramConfig.FOLDER_INDICATOR_LINE: return "Línea";
            case LagramConfig.FOLDER_INDICATOR_TEXT: return "Solo texto";
            case LagramConfig.FOLDER_INDICATOR_GLASS:
            default: return "Glass";
        }
    }

    private static String containerName(int mode) {
        switch (mode) {
            case LagramConfig.FOLDER_CONTAINER_FLAT: return "Barra plana";
            case LagramConfig.FOLDER_CONTAINER_TRANSPARENT: return "Sin fondo";
            case LagramConfig.FOLDER_CONTAINER_GLASS:
            default: return "Cápsula Glass";
        }
    }

    private static String counterName(int mode) {
        switch (mode) {
            case LagramConfig.FOLDER_COUNTER_FLOATING: return "Flotante";
            case LagramConfig.FOLDER_COUNTER_TEXT: return "Texto";
            case LagramConfig.FOLDER_COUNTER_DOT: return "Punto";
            case LagramConfig.FOLDER_COUNTER_NONE: return "Oculto";
            case LagramConfig.FOLDER_COUNTER_GLASS:
            default: return "Glass";
        }
    }

    private static String formatName(int style) {
        switch (style) {
            case LagramConfig.FOLDER_TABS_ICON_AND_TEXT: return "Icono + Texto";
            case LagramConfig.FOLDER_TABS_ICON_ONLY: return "Iconos";
            case LagramConfig.FOLDER_TABS_TEXT_ONLY:
            default: return "Texto";
        }
    }
}
