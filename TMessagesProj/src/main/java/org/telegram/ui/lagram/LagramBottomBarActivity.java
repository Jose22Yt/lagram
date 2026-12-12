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
import android.widget.ScrollView;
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
 * Native segmented Main Bottom Bar customizer using UniversalFragment + listView.setSections():
 * - Real live GlassTabView preview (with user avatar, Noticias/Contactos & proportional sizing)
 * - Sleek horizontal PresetCarouselCell with 4 one-tap styles
 * - Colorful modern IconSwitchCell toggles + BottomSheet for visible tabs & width/fade
 */
public class LagramBottomBarActivity extends LagramUniversalSettingsFragment {

    private static final int ID_PREVIEW = 1;
    private static final int ID_PRESETS = 2;
    private static final int ID_SHOW_LABELS = 3;
    private static final int ID_SHOW_BADGE = 4;
    private static final int ID_ADVANCED = 5;
    private static final int ID_WIDTH_MODE = 6;
    private static final String[] WIDTH_OPTIONS = new String[]{"Automático", "Compacto", "Expandido"};

    private static final String[] PRESET_NAMES = new String[] {
            "Clásico",
            "Minimalista",
            "Solo iconos",
            "Completo"
    };

    private static final String[] PRESET_DESCS = new String[] {
            "4 pestañas estándar",
            "Compacta sin extra",
            "Íconos centrados",
            "6 pestañas + accesos"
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

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        LagramConfig.ensureLoaded();

        items.add(UItem.asHeader("Vista previa en vivo"));
        items.add(LagramSettingsComponents.RealMainTabsPreviewCell.Factory.of(ID_PREVIEW));
        items.add(UItem.asShadow(null));

        int activePreset = LagramConfig.MAIN_TABS_PRESET_CLASSIC;
        if (!LagramConfig.mainTabsShowLabels) {
            activePreset = LagramConfig.MAIN_TABS_PRESET_ICONS_ONLY;
        } else if (LagramConfig.mainTabsShowSaved && LagramConfig.mainTabsShowCalls) {
            activePreset = LagramConfig.MAIN_TABS_PRESET_FULL;
        } else if (!LagramConfig.mainTabsShowContacts && LagramConfig.mainTabsWidthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT) {
            activePreset = LagramConfig.MAIN_TABS_PRESET_MINIMAL;
        }

        items.add(UItem.asHeader("Estilos rápidos (1 toque)"));
        items.add(LagramSettingsComponents.PresetCarouselCell.Factory.of(
                ID_PRESETS,
                PRESET_NAMES,
                PRESET_DESCS,
                activePreset,
                idx -> {
                    LagramConfig.applyMainTabsPreset(idx);
                    refreshLivePreview();
                }
        ));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader("Ajustes principales"));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_SHOW_LABELS,
                R.drawable.msg_edit,
                "Mostrar etiquetas de texto",
                "Desactívalo para solo iconos centrados",
                LagramConfig.mainTabsShowLabels
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_SHOW_BADGE,
                R.drawable.msg_notifications,
                "Contador de no leídos",
                "Muestra el globo numérico en la pestaña Chats",
                LagramConfig.mainTabsShowBadge
        ));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_WIDTH_MODE,
                R.drawable.msg_list,
                "Ancho de cápsula",
                WIDTH_OPTIONS,
                LagramConfig.mainTabsWidthMode,
                which -> {
                    LagramConfig.setMainTabsWidthMode(which);
                    refreshLivePreview();
                }
        ));
        items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                ID_ADVANCED,
                R.drawable.msg_settings_old,
                "Pestañas visibles y estilo",
                "Ancho " + widthModeName(LagramConfig.mainTabsWidthMode) + (LagramConfig.mainTabsShowBottomFade ? " · Degradado" : ""),
                LagramConfig.getMainTabsVisibleCount() + " pestañas"
        ));
        items.add(UItem.asShadow("La pestaña Chats siempre permanece visible. Los cambios se aplican al volver a la pantalla principal."));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ID_SHOW_LABELS:
                boolean labels = LagramConfig.toggleMainTabsShowLabels();
                if (view instanceof LagramSettingsComponents.IconSwitchCell) {
                    ((LagramSettingsComponents.IconSwitchCell) view).setChecked(labels);
                }
                refreshLivePreview();
                break;
            case ID_SHOW_BADGE:
                boolean badge = LagramConfig.toggleMainTabsShowBadge();
                if (view instanceof LagramSettingsComponents.IconSwitchCell) {
                    ((LagramSettingsComponents.IconSwitchCell) view).setChecked(badge);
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
        ScrollView sv = new ScrollView(context);
        LinearLayout sheet = new LinearLayout(context);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(12), dp(14), dp(12), dp(20));
        sv.addView(sheet, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView title = new TextView(context);
        title.setText("Pestañas visibles y estilo");
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        sheet.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 10, 0, 10, 10));

        final TextView[] widthVal = new TextView[1];
        widthVal[0] = addSheetCycleRow(context, sheet, IconBackgroundColors.CYAN, R.drawable.msg_list, "Ancho de cápsula", widthModeName(LagramConfig.mainTabsWidthMode), () -> {
            LagramConfig.setMainTabsWidthMode((LagramConfig.mainTabsWidthMode + 1) % 3);
            widthVal[0].setText(widthModeName(LagramConfig.mainTabsWidthMode));
            refreshLivePreview();
        });

        addSheetSwitchRow(context, sheet, IconBackgroundColors.BLUE_DEEP, R.drawable.msg_photo_blur, "Degradado inferior", "Suaviza el borde detrás de la barra flotante", LagramConfig.mainTabsShowBottomFade, () -> {
            LagramConfig.toggleMainTabsShowBottomFade();
            refreshLivePreview();
        });
        addSheetSwitchRow(context, sheet, IconBackgroundColors.BLUE, R.drawable.msg_contacts, "Contactos / Noticias", "Pestaña principal secundaria", LagramConfig.mainTabsShowContacts, () -> {
            LagramConfig.toggleMainTabsShowContacts();
            refreshLivePreview();
        });
        addSheetSwitchRow(context, sheet, IconBackgroundColors.GREEN, R.drawable.msg_calls, "Llamadas", "Pestaña de llamadas recientes", LagramConfig.mainTabsShowCalls, () -> {
            LagramConfig.toggleMainTabsShowCalls();
            refreshLivePreview();
        });
        addSheetSwitchRow(context, sheet, IconBackgroundColors.GRAY, R.drawable.msg_settings_old, "Ajustes", "Acceso a los ajustes principales", LagramConfig.mainTabsShowSettings, () -> {
            LagramConfig.toggleMainTabsShowSettings();
            refreshLivePreview();
        });
        addSheetSwitchRow(context, sheet, IconBackgroundColors.ORANGE, R.drawable.msg_openprofile, "Perfil", "Tu avatar y perfil personal", LagramConfig.mainTabsShowProfile, () -> {
            LagramConfig.toggleMainTabsShowProfile();
            refreshLivePreview();
        });
        addSheetSwitchRow(context, sheet, IconBackgroundColors.CYAN, R.drawable.msg_saved, "Mensajes Guardados", "Acceso directo en un toque", LagramConfig.mainTabsShowSaved, () -> {
            LagramConfig.toggleMainTabsShowSaved();
            refreshLivePreview();
        });
        addSheetSwitchRow(context, sheet, IconBackgroundColors.PURPLE, R.drawable.msg_theme, "Ajustes de Lagram", "Acceso directo al panel de Lagram", LagramConfig.mainTabsShowLagram, () -> {
            LagramConfig.toggleMainTabsShowLagram();
            refreshLivePreview();
        });

        builder.setCustomView(sv);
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
        parent.addView(div, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 54, 2, 12, 2));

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
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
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

    private static String widthModeName(int mode) {
        switch (mode) {
            case LagramConfig.MAIN_TABS_WIDTH_COMPACT: return "Compacta";
            case LagramConfig.MAIN_TABS_WIDTH_WIDE: return "Ancha";
            case LagramConfig.MAIN_TABS_WIDTH_AUTO:
            default: return "Auto";
        }
    }
}
