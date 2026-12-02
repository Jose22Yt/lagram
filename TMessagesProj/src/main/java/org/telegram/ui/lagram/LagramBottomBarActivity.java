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
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Switch;
import org.telegram.ui.Components.glass.GlassTabView;

import java.util.ArrayList;

/**
 * Dedicated Main Bottom Bar customizer (Option A):
 * - Real live GlassTabView floating capsule preview pinned at the top (using real Lagram tabs & user avatar)
 * - Horizontal carousel of 4 quick presets
 * - 1 compact settings card (Labels, Badge, and "Visible tabs & advanced" BottomSheet)
 */
public class LagramBottomBarActivity extends BaseFragment {

    private LinearLayout liveCapsuleRow;
    private View liveFadeStrip;
    private final ArrayList<GlassTabView> liveTabViews = new ArrayList<>();
    private int selectedPreviewTab = 0;

    private final ArrayList<View> presetCards = new ArrayList<>();
    private final ArrayList<TextView> presetTitles = new ArrayList<>();
    private final ArrayList<TextView> presetBadges = new ArrayList<>();

    private Switch labelsSwitch;
    private Switch badgeSwitch;
    private TextView advancedSummaryView;

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();

        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("Barra inferior principal");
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
        touchHint.setText("Toca las pestañas");
        touchHint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f);
        touchHint.setTypeface(AndroidUtilities.bold());
        touchHint.setTextColor(Theme.getColor(Theme.key_featuredStickers_addButton));
        touchHint.setPadding(dp(8), dp(2), dp(8), dp(2));
        touchHint.setBackground(Theme.createRoundRectDrawable(dp(12), Theme.multAlpha(Theme.getColor(Theme.key_featuredStickers_addButton), 0.14f)));
        previewHeader.addView(touchHint, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        previewCard.addView(previewHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        // Stage container showing real GlassTabView capsule over bottom fade
        FrameLayout stage = new FrameLayout(context);
        GradientDrawable stageBg = new GradientDrawable();
        stageBg.setCornerRadius(dp(16));
        stageBg.setColor(Theme.isCurrentThemeDark() ? 0xFF0E141B : 0xFFEFF3F8);
        stage.setBackground(stageBg);

        liveFadeStrip = new View(context);
        GradientDrawable fadeGd = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { 0x00000000, Theme.isCurrentThemeDark() ? 0xCC0A0F15 : 0xBBE2E8F0 }
        );
        liveFadeStrip.setBackground(fadeGd);
        stage.addView(liveFadeStrip, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 46, Gravity.BOTTOM));

        liveCapsuleRow = new LinearLayout(context);
        liveCapsuleRow.setOrientation(LinearLayout.HORIZONTAL);
        liveCapsuleRow.setGravity(Gravity.CENTER);
        liveCapsuleRow.setPadding(dp(6), dp(4), dp(6), dp(4));
        GradientDrawable capsuleBg = new GradientDrawable();
        capsuleBg.setCornerRadius(dp(30));
        capsuleBg.setColor(Theme.isCurrentThemeDark() ? 0xDD1C2733 : 0xEEFFFFFF);
        capsuleBg.setStroke(dp(0.8f), Theme.isCurrentThemeDark() ? 0x26FFFFFF : 0x18000000);
        liveCapsuleRow.setBackground(capsuleBg);

        stage.addView(liveCapsuleRow, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 58, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM, 8, 12, 8, 10));
        previewCard.addView(stage, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 86));

        root.addView(previewCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 12, 14, 8));

        // Scrollable compact body
        ScrollView scrollView = new ScrollView(context);
        scrollView.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(4), 0, dp(24));
        scrollView.addView(body, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        // 2. HORIZONTAL CAROUSEL OF 4 PRESETS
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
                LagramConfig.MAIN_TABS_PRESET_CLASSIC,
                LagramConfig.MAIN_TABS_PRESET_MINIMAL,
                LagramConfig.MAIN_TABS_PRESET_ICONS_ONLY,
                LagramConfig.MAIN_TABS_PRESET_FULL
        };
        final String[] presetNames = new String[] {
                "Clásico",
                "Minimalista",
                "Solo iconos",
                "Completo"
        };
        final String[] presetDescs = new String[] {
                "4 pestañas estándar",
                "Compacta sin Contactos",
                "Íconos centrados",
                "6 pestañas + accesos"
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
                LagramConfig.applyMainTabsPreset(pid);
                refreshAll(true);
            });

            presetCards.add(pCard);
            presetTitles.add(title);
            presetBadges.add(badge);
            carouselRow.addView(pCard, LayoutHelper.createLinear(dp(140), LayoutHelper.WRAP_CONTENT, 0, 0, i == presetIds.length - 1 ? 0 : 10, 0));
        }
        body.addView(carousel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

        // 3. SINGLE COMPACT CARD
        LinearLayout compactCard = new LinearLayout(context);
        compactCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(18));
        cardBg.setColor(cardColor);
        compactCard.setBackground(cardBg);

        labelsSwitch = addSwitchRow(context, compactCard, "Mostrar etiquetas de texto", "Desactívalo para solo iconos centrados", false, checked -> {
            LagramConfig.toggleMainTabsShowLabels();
            refreshAll(true);
        });
        badgeSwitch = addSwitchRow(context, compactCard, "Contador de no leídos", "Muestra el globo numérico en la pestaña Chats", true, checked -> {
            LagramConfig.toggleMainTabsShowBadge();
            refreshAll(true);
        });

        LinearLayout advRow = new LinearLayout(context);
        advRow.setOrientation(LinearLayout.HORIZONTAL);
        advRow.setGravity(Gravity.CENTER_VERTICAL);
        advRow.setPadding(dp(16), dp(13), dp(16), dp(13));
        advRow.setBackground(Theme.getSelectorDrawable(false));
        advRow.setOnClickListener(v -> showAdvancedBottomSheet(context));

        LinearLayout advLeft = new LinearLayout(context);
        advLeft.setOrientation(LinearLayout.VERTICAL);
        TextView advTitle = new TextView(context);
        advTitle.setText("Pestañas visibles y ajustes avanzados");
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

    private Switch addSwitchRow(Context context, LinearLayout parent, String title, String subtitle, boolean addDivider, java.util.function.Consumer<Boolean> onToggle) {
        if (addDivider) {
            View div = new View(context);
            div.setBackgroundColor(Theme.getColor(Theme.key_divider));
            parent.addView(div, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 16, 0, 16, 0));
        }
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(11), dp(16), dp(11));
        row.setBackground(Theme.getSelectorDrawable(false));

        LinearLayout left = new LinearLayout(context);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(context);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        t.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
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
        ScrollView sv = new ScrollView(context);
        LinearLayout sheet = new LinearLayout(context);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(12), dp(14), dp(12), dp(18));
        sv.addView(sheet, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView title = new TextView(context);
        title.setText("Pestañas visibles y estilo");
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        sheet.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 0, 12, 10));

        final TextView[] widthVal = new TextView[1];
        widthVal[0] = addCycleRow(context, sheet, "Ancho de la cápsula", widthModeName(LagramConfig.mainTabsWidthMode), () -> {
            LagramConfig.setMainTabsWidthMode((LagramConfig.mainTabsWidthMode + 1) % 3);
            widthVal[0].setText(widthModeName(LagramConfig.mainTabsWidthMode));
            refreshAll(true);
        });

        Switch fadeSw = addSwitchRow(context, sheet, "Degradado inferior", "Suaviza el borde debajo de la barra flotante", true, c -> {
            LagramConfig.toggleMainTabsShowBottomFade();
            refreshAll(true);
        });
        fadeSw.setChecked(LagramConfig.mainTabsShowBottomFade, false);

        Switch contactsSw = addSwitchRow(context, sheet, "Contactos", "Pestaña de contactos", true, c -> {
            LagramConfig.toggleMainTabsShowContacts();
            refreshAll(true);
        });
        contactsSw.setChecked(LagramConfig.mainTabsShowContacts, false);

        Switch callsSw = addSwitchRow(context, sheet, "Llamadas", "Pestaña de llamadas recientes", true, c -> {
            LagramConfig.toggleMainTabsShowCalls();
            refreshAll(true);
        });
        callsSw.setChecked(LagramConfig.mainTabsShowCalls, false);

        Switch settingsSw = addSwitchRow(context, sheet, "Ajustes", "Acceso a ajustes principales", true, c -> {
            LagramConfig.toggleMainTabsShowSettings();
            refreshAll(true);
        });
        settingsSw.setChecked(LagramConfig.mainTabsShowSettings, false);

        Switch profileSw = addSwitchRow(context, sheet, "Perfil", "Tu avatar y perfil", true, c -> {
            LagramConfig.toggleMainTabsShowProfile();
            refreshAll(true);
        });
        profileSw.setChecked(LagramConfig.mainTabsShowProfile, false);

        Switch savedSw = addSwitchRow(context, sheet, "Mensajes Guardados", "Acceso directo en un toque", true, c -> {
            LagramConfig.toggleMainTabsShowSaved();
            refreshAll(true);
        });
        savedSw.setChecked(LagramConfig.mainTabsShowSaved, false);

        Switch lagramSw = addSwitchRow(context, sheet, "Ajustes de Lagram", "Acceso directo al panel de Lagram", true, c -> {
            LagramConfig.toggleMainTabsShowLagram();
            refreshAll(true);
        });
        lagramSw.setChecked(LagramConfig.mainTabsShowLagram, false);

        builder.setCustomView(sv);
        showDialog(builder.create());
    }

    private TextView addCycleRow(Context context, LinearLayout parent, String label, String initialValue, Runnable onClick) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setBackground(Theme.getSelectorDrawable(false));

        TextView t = new TextView(context);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        t.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        row.addView(t, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        TextView v = new TextView(context);
        v.setText(initialValue);
        v.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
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
        if (labelsSwitch != null) {
            labelsSwitch.setChecked(LagramConfig.mainTabsShowLabels, animated);
        }
        if (badgeSwitch != null) {
            badgeSwitch.setChecked(LagramConfig.mainTabsShowBadge, animated);
        }
        if (advancedSummaryView != null) {
            advancedSummaryView.setText(
                    LagramConfig.getMainTabsVisibleCount() + " pestañas · Ancho " + widthModeName(LagramConfig.mainTabsWidthMode)
                            + (LagramConfig.mainTabsShowBottomFade ? " · Con degradado" : "")
            );
        }

        int activePreset = LagramConfig.MAIN_TABS_PRESET_CLASSIC;
        if (!LagramConfig.mainTabsShowLabels) {
            activePreset = LagramConfig.MAIN_TABS_PRESET_ICONS_ONLY;
        } else if (LagramConfig.mainTabsShowSaved && LagramConfig.mainTabsShowCalls) {
            activePreset = LagramConfig.MAIN_TABS_PRESET_FULL;
        } else if (!LagramConfig.mainTabsShowContacts && LagramConfig.mainTabsWidthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT) {
            activePreset = LagramConfig.MAIN_TABS_PRESET_MINIMAL;
        }

        final int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        final int cardColor = (LagramConfig.amoledSettingsBackdrop && Theme.isCurrentThemeDark())
                ? 0xFF1C1F22
                : Theme.getColor(Theme.key_windowBackgroundWhite);

        for (int i = 0; i < presetCards.size(); i++) {
            final boolean isSelected = i == activePreset;
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(16));
            bg.setColor(isSelected ? Theme.multAlpha(accent, 0.16f) : cardColor);
            bg.setStroke(dp(isSelected ? 1.5f : 0.8f), isSelected ? accent : (Theme.isCurrentThemeDark() ? 0x18FFFFFF : 0x14000000));
            presetCards.get(i).setBackground(bg);

            presetTitles.get(i).setTextColor(isSelected ? accent : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            presetBadges.get(i).setText(isSelected ? "✓ ACTIVO" : "PRESET " + (i + 1));
            presetBadges.get(i).setTextColor(isSelected ? accent : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        }

        rebuildLiveBottomBarPreview();
    }

    private void rebuildLiveBottomBarPreview() {
        if (liveCapsuleRow == null || getContext() == null) {
            return;
        }
        final Context context = getContext();
        liveFadeStrip.setVisibility(LagramConfig.mainTabsShowBottomFade ? View.VISIBLE : View.GONE);
        liveCapsuleRow.removeAllViews();
        liveTabViews.clear();

        addPreviewTab(GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.CHATS, R.string.MainTabsChats), true);
        if (LagramConfig.mainTabsShowContacts) {
            addPreviewTab(GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.CONTACTS, R.string.MainTabsContacts), false);
        }
        if (LagramConfig.mainTabsShowCalls) {
            addPreviewTab(GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.CALLS, R.string.MainTabsCalls), false);
        }
        if (LagramConfig.mainTabsShowSettings) {
            addPreviewTab(GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.SETTINGS, R.string.Settings), false);
        }
        if (LagramConfig.mainTabsShowProfile) {
            addPreviewTab(GlassTabView.createAvatar(context, resourceProvider, currentAccount, R.string.MainTabsProfile), false);
        }
        if (LagramConfig.mainTabsShowSaved) {
            addPreviewTab(GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.SAVED, R.string.SavedMessages), false);
        }
        if (LagramConfig.mainTabsShowLagram) {
            GlassTabView lTab = GlassTabView.createMainTab(context, resourceProvider, GlassTabView.TabAnimation.LAGRAM, R.string.LagramSettings);
            lTab.setText("Lagram");
            addPreviewTab(lTab, false);
        }

        if (selectedPreviewTab >= liveTabViews.size()) {
            selectedPreviewTab = 0;
        }
        final int count = liveTabViews.size();
        final boolean showLabels = LagramConfig.mainTabsShowLabels;
        final int tabW;
        if (LagramConfig.mainTabsWidthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT) {
            tabW = showLabels ? 56 : 44;
        } else if (LagramConfig.mainTabsWidthMode == LagramConfig.MAIN_TABS_WIDTH_WIDE) {
            tabW = Math.min(74, Math.max(48, 310 / Math.max(1, count)));
        } else {
            tabW = showLabels ? Math.min(68, Math.max(48, 286 / Math.max(1, count))) : 50;
        }

        for (int i = 0; i < count; i++) {
            final int idx = i;
            GlassTabView tab = liveTabViews.get(i);
            tab.setLabelVisible(showLabels);
            tab.setSelected(i == selectedPreviewTab, false);
            tab.setOnClickListener(v -> {
                selectedPreviewTab = idx;
                for (int k = 0; k < liveTabViews.size(); k++) {
                    liveTabViews.get(k).setSelected(k == selectedPreviewTab, true);
                }
            });
            liveCapsuleRow.addView(tab, LayoutHelper.createLinear(tabW, 50));
        }
    }

    private void addPreviewTab(GlassTabView tab, boolean isChats) {
        if (isChats) {
            tab.setCounter(LagramConfig.mainTabsShowBadge ? "39" : null, false, false);
        }
        liveTabViews.add(tab);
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
