package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Switch;

import java.util.ArrayList;

/**
 * Dedicated Bubbles & Liquid Glass customizer (Option A):
 * - Real live ChatMessageCell preview over user's actual wallpaper pinned at top
 * - Horizontal carousel of 4 quick style presets
 * - 1 compact settings card (Liquid Glass, Glass Border, and "Advanced customization" BottomSheet)
 */
public class LagramBubblesActivity extends BaseFragment {

    private LagramSettingsComponents.RealChatMessagesPreviewCell liveChatPreview;

    private final ArrayList<View> presetCards = new ArrayList<>();
    private final ArrayList<TextView> presetTitles = new ArrayList<>();
    private final ArrayList<TextView> presetBadges = new ArrayList<>();

    private Switch glassSwitch;
    private Switch borderSwitch;
    private TextView advancedSummaryView;

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();

        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("Burbujas y Liquid Glass");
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

        // 1. REAL LIVE CHAT BUBBLE PREVIEW (pinned at top)
        LinearLayout previewCard = new LinearLayout(context);
        previewCard.setOrientation(LinearLayout.VERTICAL);
        previewCard.setClipToPadding(true);
        GradientDrawable previewBg = new GradientDrawable();
        previewBg.setCornerRadius(dp(20));
        previewBg.setColor(cardColor);
        previewBg.setStroke(dp(0.8f), Theme.isCurrentThemeDark() ? 0x18FFFFFF : 0x12000000);
        previewCard.setBackground(previewBg);

        TextView previewTitle = new TextView(context);
        previewTitle.setText("VISTA PREVIA EN VIVO");
        previewTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
        previewTitle.setTypeface(AndroidUtilities.bold());
        previewTitle.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader));
        previewTitle.setPadding(dp(14), dp(10), dp(14), dp(6));
        previewCard.addView(previewTitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        liveChatPreview = new LagramSettingsComponents.RealChatMessagesPreviewCell(context, resourceProvider);
        liveChatPreview.setMode(LagramSettingsComponents.RealChatMessagesPreviewCell.MODE_BUBBLES_AND_GLASS);
        previewCard.addView(liveChatPreview, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        root.addView(previewCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 12, 14, 8));

        // Scrollable compact body
        ScrollView scrollView = new ScrollView(context);
        scrollView.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(4), 0, dp(24));
        scrollView.addView(body, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        // 2. HORIZONTAL CAROUSEL OF 4 QUICK PRESETS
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

        final String[] presetNames = new String[] {
                "1. Liquid Glass",
                "2. Cristalino",
                "3. Sólido iOS",
                "4. Compacto"
        };
        final String[] presetDescs = new String[] {
                "68% glass + borde + cola",
                "48% ultra translúcido",
                "Sin glass · 18dp suave",
                "12dp limpio sin colas"
        };

        for (int i = 0; i < presetNames.length; i++) {
            final int presetIdx = i;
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

            pCard.setOnClickListener(v -> applyPreset(presetIdx));

            presetCards.add(pCard);
            presetTitles.add(title);
            presetBadges.add(badge);
            carouselRow.addView(pCard, LayoutHelper.createLinear(dp(146), LayoutHelper.WRAP_CONTENT, 0, 0, i == presetNames.length - 1 ? 0 : 10, 0));
        }
        body.addView(carousel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

        // 3. SINGLE COMPACT SETTINGS CARD
        LinearLayout compactCard = new LinearLayout(context);
        compactCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(18));
        cardBg.setColor(cardColor);
        compactCard.setBackground(cardBg);

        glassSwitch = addSwitchRow(context, compactCard, LocaleController.getString(R.string.LagramGlassMessages), "Efecto cristal translúcido en burbujas de chat", false, checked -> {
            LagramConfig.toggleGlassMessages();
            refreshAll(true);
        });
        borderSwitch = addSwitchRow(context, compactCard, LocaleController.getString(R.string.LagramGlassMessagesBorder), "Brillo especular sutil en el contorno de la burbuja", true, checked -> {
            LagramConfig.toggleGlassMessagesBorder();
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

    private void applyPreset(int idx) {
        LagramConfig.ensureLoaded();
        if (idx == 0) {
            if (!LagramConfig.glassMessages) LagramConfig.toggleGlassMessages();
            if (!LagramConfig.glassMessagesBorder) LagramConfig.toggleGlassMessagesBorder();
            LagramConfig.setGlassMessagesAlpha(68);
            if (!LagramConfig.showBubbleTails) LagramConfig.toggleShowBubbleTails();
            LagramConfig.setBubbleRoundingPreset(LagramConfig.ROUNDING_ROUNDED);
        } else if (idx == 1) {
            if (!LagramConfig.glassMessages) LagramConfig.toggleGlassMessages();
            if (!LagramConfig.glassMessagesBorder) LagramConfig.toggleGlassMessagesBorder();
            LagramConfig.setGlassMessagesAlpha(48);
            if (!LagramConfig.showBubbleTails) LagramConfig.toggleShowBubbleTails();
            LagramConfig.setBubbleRoundingPreset(LagramConfig.ROUNDING_ROUNDED);
        } else if (idx == 2) {
            if (LagramConfig.glassMessages) LagramConfig.toggleGlassMessages();
            if (!LagramConfig.showBubbleTails) LagramConfig.toggleShowBubbleTails();
            LagramConfig.setBubbleRoundingPreset(LagramConfig.ROUNDING_ROUNDED);
        } else {
            if (LagramConfig.glassMessages) LagramConfig.toggleGlassMessages();
            if (LagramConfig.showBubbleTails) LagramConfig.toggleShowBubbleTails();
            LagramConfig.setBubbleRoundingPreset(LagramConfig.ROUNDING_SHARP);
        }
        refreshAll(true);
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
        LinearLayout sheet = new LinearLayout(context);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(12), dp(14), dp(12), dp(20));

        TextView title = new TextView(context);
        title.setText("Ajustes finos de burbujas");
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        sheet.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 0, 12, 10));

        final TextView[] alphaVal = new TextView[1];
        final int[] alphaSteps = new int[] { 40, 52, 68, 82, 95 };
        alphaVal[0] = addCycleRow(context, sheet, "Opacidad Liquid Glass", LagramConfig.glassMessagesAlpha + "%", () -> {
            int next = alphaSteps[0];
            for (int i = 0; i < alphaSteps.length; i++) {
                if (LagramConfig.glassMessagesAlpha < alphaSteps[i]) {
                    next = alphaSteps[i];
                    break;
                }
            }
            LagramConfig.setGlassMessagesAlpha(next);
            alphaVal[0].setText(next + "%");
            refreshAll(true);
        });

        final TextView[] roundVal = new TextView[1];
        roundVal[0] = addCycleRow(context, sheet, "Redondeo de burbujas", roundingName(LagramConfig.bubbleRoundingPreset), () -> {
            LagramConfig.setBubbleRoundingPreset((LagramConfig.bubbleRoundingPreset + 1) % 4);
            roundVal[0].setText(roundingName(LagramConfig.bubbleRoundingPreset));
            refreshAll(true);
        });

        Switch tailsSw = addSwitchRow(context, sheet, LocaleController.getString(R.string.LagramShowBubbleTails), "Cola curva estilo iOS en el último mensaje", true, c -> {
            LagramConfig.toggleShowBubbleTails();
            refreshAll(true);
        });
        tailsSw.setChecked(LagramConfig.showBubbleTails, false);

        Switch blurSw = addSwitchRow(context, sheet, LocaleController.getString(R.string.LagramChatEdgeBlur), "Desenfoque translúcido en barras del chat", true, c -> {
            LagramConfig.toggleChatEdgeBlur();
            refreshAll(true);
        });
        blurSw.setChecked(LagramConfig.chatEdgeBlur, false);

        builder.setCustomView(sheet);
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
        if (glassSwitch != null) {
            glassSwitch.setChecked(LagramConfig.glassMessages, animated);
        }
        if (borderSwitch != null) {
            borderSwitch.setChecked(LagramConfig.glassMessagesBorder, animated);
        }
        if (advancedSummaryView != null) {
            advancedSummaryView.setText(
                    "Opacidad " + LagramConfig.glassMessagesAlpha + "% · "
                            + roundingName(LagramConfig.bubbleRoundingPreset)
                            + (LagramConfig.showBubbleTails ? " · Con colas" : " · Sin colas")
            );
        }

        int activePreset = -1;
        if (LagramConfig.glassMessages && LagramConfig.glassMessagesBorder && LagramConfig.glassMessagesAlpha >= 60 && LagramConfig.showBubbleTails) {
            activePreset = 0;
        } else if (LagramConfig.glassMessages && LagramConfig.glassMessagesAlpha < 60) {
            activePreset = 1;
        } else if (!LagramConfig.glassMessages && LagramConfig.showBubbleTails) {
            activePreset = 2;
        } else if (!LagramConfig.glassMessages && !LagramConfig.showBubbleTails) {
            activePreset = 3;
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
            presetBadges.get(i).setText(isSelected ? "✓ ACTIVO" : "ESTILO " + (i + 1));
            presetBadges.get(i).setTextColor(isSelected ? accent : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        }

        if (liveChatPreview != null) {
            liveChatPreview.refreshPreview();
        }
    }

    private static String roundingName(int preset) {
        switch (preset) {
            case LagramConfig.ROUNDING_SHARP: return "Compacto (12dp)";
            case LagramConfig.ROUNDING_PILL: return "Píldora (22dp)";
            case LagramConfig.ROUNDING_ROUNDED: return "Suave (18dp)";
            case LagramConfig.ROUNDING_DEFAULT:
            default: return "Estándar";
        }
    }
}
