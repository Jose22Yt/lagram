package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.FilterTabsView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Switch;

import java.util.ArrayList;

/**
 * Dedicated Top Folder Bar customizer (Option A):
 * - Real live FilterTabsView preview at the top using the user's real folders & active theme
 * - Horizontal carousel of 6 quick style presets
 * - 1 compact settings card (Compact density, Hide "All", and "Advanced customization" BottomSheet)
 */
public class LagramFolderBarActivity extends BaseFragment {

    private FilterTabsView liveFilterTabsView;
    private final int[] previewCounters = new int[] { 39, 187, 127, 405, 12, 8 };
    private final ArrayList<View> presetCards = new ArrayList<>();
    private final ArrayList<TextView> presetTitles = new ArrayList<>();
    private final ArrayList<TextView> presetBadges = new ArrayList<>();

    private Switch compactSwitch;
    private Switch hideAllSwitch;
    private TextView advancedSummaryView;

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();

        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("Barra superior de carpetas");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        final int bgColor = (LagramConfig.amoledSettingsBackdrop && Theme.isCurrentThemeDark())
                ? 0xFF000000
                : Theme.getColor(Theme.key_windowBackgroundGray);
        final int cardColor = (LagramConfig.amoledSettingsBackdrop && Theme.isCurrentThemeDark())
                ? 0xFF1C1F22
                : Theme.getColor(Theme.key_windowBackgroundWhite);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bgColor);

        // 1. REAL LIVE PREVIEW CARD (pinned at top)
        LinearLayout previewCard = new LinearLayout(context);
        previewCard.setOrientation(LinearLayout.VERTICAL);
        previewCard.setPadding(dp(12), dp(10), dp(12), dp(12));
        GradientDrawable previewBg = new GradientDrawable();
        previewBg.setCornerRadius(dp(20));
        previewBg.setColor(cardColor);
        previewBg.setStroke(dp(0.8f), Theme.isCurrentThemeDark() ? 0x18FFFFFF : 0x12000000);
        previewCard.setBackground(previewBg);

        LinearLayout previewHeader = new LinearLayout(context);
        previewHeader.setOrientation(LinearLayout.HORIZONTAL);
        previewHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView previewTitle = new TextView(context);
        previewTitle.setText("VISTA PREVIA EN VIVO");
        previewTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        previewTitle.setTypeface(AndroidUtilities.bold());
        previewTitle.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader));
        previewHeader.addView(previewTitle, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        TextView touchHint = new TextView(context);
        touchHint.setText("Toca las carpetas");
        touchHint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f);
        touchHint.setTypeface(AndroidUtilities.bold());
        touchHint.setTextColor(Theme.getColor(Theme.key_featuredStickers_addButton));
        touchHint.setPadding(dp(8), dp(2), dp(8), dp(2));
        touchHint.setBackground(Theme.createRoundRectDrawable(dp(12), Theme.multAlpha(Theme.getColor(Theme.key_featuredStickers_addButton), 0.14f)));
        previewHeader.addView(touchHint, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        previewCard.addView(previewHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        // Real FilterTabsView instance
        liveFilterTabsView = new FilterTabsView(context, resourceProvider);
        liveFilterTabsView.setPadding(dp(4), dp(4), dp(4), dp(4));
        liveFilterTabsView.setDelegate(new FilterTabsView.FilterTabsViewDelegate() {
            @Override
            public void onPageSelected(FilterTabsView.Tab tab, boolean forward) {
            }

            @Override
            public void onPageScrolled(float progress) {
            }

            @Override
            public void onSamePageSelected() {
            }

            @Override
            public int getTabCounter(int tabId) {
                ArrayList<MessagesController.DialogFilter> filters = getMessagesController().dialogFilters;
                if (filters != null && tabId >= 0 && tabId < filters.size()) {
                    int real = filters.get(tabId).unreadCount;
                    if (real > 0) {
                        return real;
                    }
                }
                return previewCounters[Math.abs(tabId) % previewCounters.length];
            }

            @Override
            public boolean didSelectTab(FilterTabsView.TabView tabView, boolean selected) {
                return false;
            }

            @Override
            public boolean isTabMenuVisible() {
                return false;
            }

            @Override
            public void onDeletePressed(int id) {
            }

            @Override
            public void onPageReorder(int fromId, int toId) {
            }

            @Override
            public boolean canPerformActions() {
                return true;
            }
        });
        previewCard.addView(liveFilterTabsView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // Subtle mock chat rows below real folder bar to frame context
        previewCard.addView(createMiniChatRow(context, "L", 0xFF2EA6FF, "Lagram Oficial", "9:54 AM", "Barra superior actualizada en tiempo real"),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 8, 0, 0));
        previewCard.addView(createMiniChatRow(context, "A", 0xFF7C5CFF, "Contactos", "9:37 AM", "Cambia el estilo y mira el efecto al instante"),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

        root.addView(previewCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 12, 14, 8));

        // Scrollable compact body
        ScrollView scrollView = new ScrollView(context);
        scrollView.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(4), 0, dp(24));
        scrollView.addView(body, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        // 2. HORIZONTAL CAROUSEL OF 6 PRESETS
        TextView presetsHeader = new TextView(context);
        presetsHeader.setText("ESTILOS RÁPIDOS (1 TOQUE)");
        presetsHeader.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        presetsHeader.setTypeface(AndroidUtilities.bold());
        presetsHeader.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader));
        body.addView(presetsHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 20, 6, 20, 8));

        HorizontalScrollView carousel = new HorizontalScrollView(context);
        carousel.setHorizontalScrollBarEnabled(false);
        carousel.setClipToPadding(false);
        carousel.setPadding(dp(14), 0, dp(14), 0);

        LinearLayout carouselRow = new LinearLayout(context);
        carouselRow.setOrientation(LinearLayout.HORIZONTAL);
        carousel.addView(carouselRow, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        presetCards.clear();
        presetTitles.clear();
        presetBadges.clear();

        final int[] presetIds = new int[] {
                LagramConfig.FOLDER_PRESET_GLASS,
                LagramConfig.FOLDER_PRESET_CHIPS,
                LagramConfig.FOLDER_PRESET_MINIMAL,
                LagramConfig.FOLDER_PRESET_ICON_TEXT,
                LagramConfig.FOLDER_PRESET_ICONS_ONLY,
                LagramConfig.FOLDER_PRESET_LINE
        };
        final String[] presetNames = new String[] {
                "1. Liquid Glass",
                "2. Chips",
                "3. Minimalista",
                "4. Icono + Texto",
                "5. Solo iconos",
                "6. Línea"
        };
        final String[] presetDescs = new String[] {
                "Cápsula + píldora",
                "Chip azul limpio",
                "Compacto + mini nº",
                "Icono y nombre",
                "Centrado compacto",
                "Subrayado clásico"
        };

        for (int i = 0; i < presetIds.length; i++) {
            final int pid = presetIds[i];
            LinearLayout pCard = new LinearLayout(context);
            pCard.setOrientation(LinearLayout.VERTICAL);
            pCard.setPadding(dp(13), dp(11), dp(13), dp(11));

            TextView badge = new TextView(context);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f);
            badge.setTypeface(AndroidUtilities.bold());
            pCard.addView(badge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

            TextView title = new TextView(context);
            title.setText(presetNames[i]);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            title.setTypeface(AndroidUtilities.bold());
            title.setSingleLine(true);
            pCard.addView(title, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            TextView desc = new TextView(context);
            desc.setText(presetDescs[i]);
            desc.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
            desc.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            desc.setSingleLine(true);
            pCard.addView(desc, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

            pCard.setOnClickListener(v -> {
                LagramConfig.applyFolderTabsPreset(pid);
                refreshAll(true);
            });

            presetCards.add(pCard);
            presetTitles.add(title);
            presetBadges.add(badge);
            carouselRow.addView(pCard, LayoutHelper.createLinear(dp(138), LayoutHelper.WRAP_CONTENT, 0, 0, i == presetIds.length - 1 ? 0 : 10, 0));
        }
        body.addView(carousel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

        // 3. SINGLE COMPACT SETTINGS CARD (2 essential switches + Advanced BottomSheet button)
        LinearLayout compactCard = new LinearLayout(context);
        compactCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(18));
        cardBg.setColor(cardColor);
        compactCard.setBackground(cardBg);

        compactSwitch = addSwitchRow(context, compactCard, "Densidad compacta", "Reduce la altura y el espaciado de la barra", false, checked -> {
            LagramConfig.toggleFolderTabsCompact();
            refreshAll(true);
        });
        hideAllSwitch = addSwitchRow(context, compactCard, "Ocultar pestaña «Todos»", "Empieza directamente en tu primera carpeta", true, checked -> {
            LagramConfig.toggleHideAllChatsFolder();
            refreshAll(true);
        });

        // Advanced customization row -> opens animated BottomSheet
        LinearLayout advRow = new LinearLayout(context);
        advRow.setOrientation(LinearLayout.HORIZONTAL);
        advRow.setGravity(Gravity.CENTER_VERTICAL);
        advRow.setPadding(dp(16), dp(13), dp(16), dp(13));
        advRow.setBackground(Theme.getSelectorDrawable(false));
        advRow.setOnClickListener(v -> showAdvancedBottomSheet(context));

        LinearLayout advLeft = new LinearLayout(context);
        advLeft.setOrientation(LinearLayout.VERTICAL);
        TextView advTitle = new TextView(context);
        advTitle.setText("Personalización avanzada");
        advTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
        advTitle.setTypeface(AndroidUtilities.bold());
        advTitle.setTextColor(Theme.getColor(Theme.key_featuredStickers_addButton));
        advLeft.addView(advTitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        advancedSummaryView = new TextView(context);
        advancedSummaryView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        advancedSummaryView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        advancedSummaryView.setSingleLine(true);
        advancedSummaryView.setEllipsize(TextUtils.TruncateAt.END);
        advLeft.addView(advancedSummaryView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        advRow.addView(advLeft, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        TextView chevron = new TextView(context);
        chevron.setText("›");
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22f);
        chevron.setTextColor(Theme.getColor(Theme.key_featuredStickers_addButton));
        advRow.addView(chevron, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 8, 0, 0, 0));

        View div = new View(context);
        div.setBackgroundColor(Theme.getColor(Theme.key_divider));
        compactCard.addView(div, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 16, 0, 16, 0));
        compactCard.addView(advRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        body.addView(compactCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 0, 14, 0));

        fragmentView = root;
        refreshAll(false);
        return fragmentView;
    }

    private View createMiniChatRow(Context context, String initial, int avColor, String name, String time, String sub) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(4), dp(4), dp(4));

        TextView av = new TextView(context);
        av.setText(initial);
        av.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        av.setTypeface(AndroidUtilities.bold());
        av.setTextColor(0xFFFFFFFF);
        av.setGravity(Gravity.CENTER);
        av.setBackground(Theme.createCircleDrawable(dp(32), avColor));
        row.addView(av, LayoutHelper.createLinear(32, 32, 0, 0, 10, 0));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(context);
        top.setOrientation(LinearLayout.HORIZONTAL);
        TextView nameTv = new TextView(context);
        nameTv.setText(name);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        nameTv.setTypeface(AndroidUtilities.bold());
        nameTv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        top.addView(nameTv, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        TextView timeTv = new TextView(context);
        timeTv.setText(time);
        timeTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11f);
        timeTv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        top.addView(timeTv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        texts.addView(top, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView subTv = new TextView(context);
        subTv.setText(sub);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        subTv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(subTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));

        row.addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        return row;
    }

    private Switch addSwitchRow(Context context, LinearLayout parent, String title, String subtitle, boolean addDivider, java.util.function.Consumer<Boolean> onToggle) {
        if (addDivider) {
            View div = new View(context);
            div.setBackgroundColor(Theme.getColor(Theme.key_divider));
            parent.addView(div, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 16, 0, 16, 0));
        }
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setBackground(Theme.getSelectorDrawable(false));

        LinearLayout left = new LinearLayout(context);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(context);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
        t.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        left.addView(t, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView s = new TextView(context);
        s.setText(subtitle);
        s.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        s.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        left.addView(s, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        row.addView(left, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 12, 0));

        Switch sw = new Switch(context, resourceProvider);
        sw.setClickable(false);
        sw.setFocusable(false);
        sw.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        row.addView(sw, LayoutHelper.createLinear(37, 20));

        row.setOnClickListener(v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            onToggle.accept(next);
        });
        parent.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return sw;
    }

    private void showAdvancedBottomSheet(Context context) {
        BottomSheet.Builder builder = new BottomSheet.Builder(context, false, resourceProvider);
        LinearLayout sheet = new LinearLayout(context);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(16), dp(14), dp(16), dp(20));

        TextView title = new TextView(context);
        title.setText("Personalización avanzada");
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        sheet.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 4, 0, 4, 12));

        final TextView[] valViews = new TextView[4];
        valViews[0] = addCycleRow(context, sheet, "Indicador activo", indicatorName(LagramConfig.folderTabsIndicator), () -> {
            LagramConfig.setFolderTabsIndicator((LagramConfig.folderTabsIndicator + 1) % 4);
            valViews[0].setText(indicatorName(LagramConfig.folderTabsIndicator));
            refreshAll(true);
        });
        valViews[1] = addCycleRow(context, sheet, "Contenedor de barra", containerName(LagramConfig.folderTabsContainer), () -> {
            LagramConfig.setFolderTabsContainer((LagramConfig.folderTabsContainer + 1) % 3);
            valViews[1].setText(containerName(LagramConfig.folderTabsContainer));
            refreshAll(true);
        });
        valViews[2] = addCycleRow(context, sheet, "Estilo de contadores", counterName(LagramConfig.folderTabsCounter), () -> {
            LagramConfig.setFolderTabsCounter((LagramConfig.folderTabsCounter + 1) % 4);
            valViews[2].setText(counterName(LagramConfig.folderTabsCounter));
            refreshAll(true);
        });
        valViews[3] = addCycleRow(context, sheet, "Formato de pestaña", formatName(LagramConfig.folderTabsStyle), () -> {
            LagramConfig.setFolderTabsStyle((LagramConfig.folderTabsStyle + 1) % 3);
            valViews[3].setText(formatName(LagramConfig.folderTabsStyle));
            refreshAll(true);
        });

        Switch centerSw = addSwitchRow(context, sheet, "Centrar pestañas", "Alinea al centro cuando caben en pantalla", true, checked -> {
            LagramConfig.toggleFolderTabsCentered();
            refreshAll(true);
        });
        centerSw.setChecked(LagramConfig.folderTabsCentered, false);

        builder.setCustomView(sheet);
        showDialog(builder.create());
    }

    private TextView addCycleRow(Context context, LinearLayout parent, String label, String initialValue, Runnable onClick) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(13), dp(12), dp(13));
        row.setBackground(Theme.getSelectorDrawable(false));

        TextView t = new TextView(context);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
        t.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        row.addView(t, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        TextView v = new TextView(context);
        v.setText(initialValue);
        v.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        v.setTypeface(AndroidUtilities.bold());
        v.setTextColor(Theme.getColor(Theme.key_featuredStickers_addButton));
        v.setPadding(dp(10), dp(4), dp(10), dp(4));
        v.setBackground(Theme.createRoundRectDrawable(dp(12), Theme.multAlpha(Theme.getColor(Theme.key_featuredStickers_addButton), 0.14f)));
        row.addView(v, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        row.setOnClickListener(view -> onClick.run());
        parent.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return v;
    }

    private void refreshAll(boolean animated) {
        LagramConfig.ensureLoaded();
        if (compactSwitch != null) {
            compactSwitch.setChecked(LagramConfig.folderTabsCompact, animated);
        }
        if (hideAllSwitch != null) {
            hideAllSwitch.setChecked(LagramConfig.hideAllChatsFolder, animated);
        }
        if (advancedSummaryView != null) {
            advancedSummaryView.setText(
                    indicatorName(LagramConfig.folderTabsIndicator)
                            + " · " + containerName(LagramConfig.folderTabsContainer)
                            + " · " + counterName(LagramConfig.folderTabsCounter)
                            + " · " + formatName(LagramConfig.folderTabsStyle)
            );
        }

        final int activePreset = LagramConfig.getCurrentFolderTabsPreset();
        final int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        final int cardColor = (LagramConfig.amoledSettingsBackdrop && Theme.isCurrentThemeDark())
                ? 0xFF1C1F22
                : Theme.getColor(Theme.key_windowBackgroundWhite);

        for (int i = 0; i < presetCards.size(); i++) {
            final boolean isSelected = (i + 1) == activePreset;
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(16));
            bg.setColor(isSelected ? Theme.multAlpha(accent, 0.16f) : cardColor);
            bg.setStroke(dp(isSelected ? 1.5f : 0.8f), isSelected ? accent : (Theme.isCurrentThemeDark() ? 0x18FFFFFF : 0x14000000));
            presetCards.get(i).setBackground(bg);

            presetTitles.get(i).setTextColor(isSelected ? accent : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            TextView badge = presetBadges.get(i);
            badge.setText(isSelected ? "✓ ACTIVO" : "ESTILO " + (i + 1));
            badge.setTextColor(isSelected ? accent : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        }

        rebuildLiveFilterTabs(animated);
        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogFiltersUpdated);
    }

    private void rebuildLiveFilterTabs(boolean animated) {
        if (liveFilterTabsView == null) {
            return;
        }
        final int prevSelected = liveFilterTabsView.getCurrentTabId();
        liveFilterTabsView.removeTabs();

        final int tabStyle = LagramConfig.folderTabsStyle;
        ArrayList<MessagesController.DialogFilter> filters = getMessagesController().dialogFilters;

        if (filters != null && filters.size() > 1) {
            for (int a = 0; a < filters.size(); a++) {
                MessagesController.DialogFilter f = filters.get(a);
                if (f.isDefault()) {
                    if (LagramConfig.hideAllChatsFolder) {
                        continue;
                    }
                    String title = LocaleController.getString(R.string.FilterAllChats);
                    if (tabStyle == LagramConfig.FOLDER_TABS_ICON_ONLY) {
                        title = "💬";
                    } else if (tabStyle == LagramConfig.FOLDER_TABS_ICON_AND_TEXT) {
                        title = "💬 " + title;
                    }
                    liveFilterTabsView.addTab(a, 0, title, null, false, true, f.locked);
                } else {
                    String icon = iconForFilterFlags(f.flags);
                    String title = tabStyle == LagramConfig.FOLDER_TABS_ICON_ONLY
                            ? icon
                            : (tabStyle == LagramConfig.FOLDER_TABS_ICON_AND_TEXT ? (icon + " " + f.name) : f.name);
                    liveFilterTabsView.addTab(a, f.localId, title, f.entities, f.title_noanimate, false, f.locked);
                }
            }
        } else {
            // Fallback preview folders when account has no custom folders yet
            if (!LagramConfig.hideAllChatsFolder) {
                String allLabel = tabStyle == LagramConfig.FOLDER_TABS_ICON_ONLY
                        ? "💬"
                        : (tabStyle == LagramConfig.FOLDER_TABS_ICON_AND_TEXT ? "💬 Todos" : "Todos");
                liveFilterTabsView.addTab(0, 0, allLabel, null, false, true, false);
            }
            addSampleTab(1, "🤖", "Bots", tabStyle);
            addSampleTab(2, "👥", "Grupos", tabStyle);
            addSampleTab(3, "📢", "Canales", tabStyle);
        }

        liveFilterTabsView.finishAddingTabs(animated);
        if (prevSelected >= 0 && liveFilterTabsView.hasTab(prevSelected)) {
            liveFilterTabsView.selectTabWithId(prevSelected, 1.0f);
        }
        liveFilterTabsView.applyLagramContainerStyle();
    }

    private void addSampleTab(int id, String icon, String name, int tabStyle) {
        String title = tabStyle == LagramConfig.FOLDER_TABS_ICON_ONLY
                ? icon
                : (tabStyle == LagramConfig.FOLDER_TABS_ICON_AND_TEXT ? (icon + " " + name) : name);
        liveFilterTabsView.addTab(id, id, title, null, false, false, false);
    }

    private static String iconForFilterFlags(int fl) {
        if ((fl & MessagesController.DIALOG_FILTER_FLAG_CHANNELS) != 0 && (fl & MessagesController.DIALOG_FILTER_FLAG_GROUPS) == 0) {
            return "📢";
        } else if ((fl & MessagesController.DIALOG_FILTER_FLAG_GROUPS) != 0) {
            return "👥";
        } else if ((fl & MessagesController.DIALOG_FILTER_FLAG_CONTACTS) != 0) {
            return "👤";
        } else if ((fl & MessagesController.DIALOG_FILTER_FLAG_BOTS) != 0) {
            return "🤖";
        }
        return "📁";
    }

    private static String indicatorName(int mode) {
        switch (mode) {
            case LagramConfig.FOLDER_INDICATOR_PILL: return "Chip azul";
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
            case LagramConfig.FOLDER_COUNTER_COMPACT: return "Ultracompacto";
            case LagramConfig.FOLDER_COUNTER_DOT: return "Punto sutil";
            case LagramConfig.FOLDER_COUNTER_NONE: return "Oculto";
            case LagramConfig.FOLDER_COUNTER_PILL:
            default: return "Píldora";
        }
    }

    private static String formatName(int style) {
        switch (style) {
            case LagramConfig.FOLDER_TABS_ICON_AND_TEXT: return "Icono + Texto";
            case LagramConfig.FOLDER_TABS_ICON_ONLY: return "Solo iconos";
            case LagramConfig.FOLDER_TABS_TEXT_ONLY:
            default: return "Solo texto";
        }
    }
}
