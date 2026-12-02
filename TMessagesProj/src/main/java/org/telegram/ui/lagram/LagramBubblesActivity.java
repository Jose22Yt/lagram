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
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.IconBackgroundColors;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Switch;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

/**
 * Native segmented Bubbles & Liquid Glass customizer using UniversalFragment + listView.setSections():
 * - Real live ChatMessageCell preview over the user's actual wallpaper
 * - Sleek horizontal PresetCarouselCell with 4 one-tap styles
 * - Colorful modern IconSwitchCell toggles + BottomSheet for opacity, rounding, tails & edge blur
 */
public class LagramBubblesActivity extends UniversalFragment {

    private static final int ID_PREVIEW = 1;
    private static final int ID_PRESETS = 2;
    private static final int ID_GLASS = 3;
    private static final int ID_BORDER = 4;
    private static final int ID_ADVANCED = 5;

    private static final String[] PRESET_NAMES = new String[] {
            "Liquid Glass",
            "Cristalino",
            "Sólido iOS",
            "Compacto"
    };

    private static final String[] PRESET_DESCS = new String[] {
            "68% glass + borde",
            "48% translúcido",
            "Sólido con colas",
            "Limpio sin colas"
    };

    @Override
    protected CharSequence getTitle() {
        return "Burbujas y Glass";
    }

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();
        View view = super.createView(context);
        listView.setSections();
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
                if (child instanceof LagramSettingsComponents.RealChatMessagesPreviewCell) {
                    ((LagramSettingsComponents.RealChatMessagesPreviewCell) child).refreshPreview();
                }
            }
            if (listView.adapter != null) {
                listView.adapter.update(true);
            }
        }
    }

    private void applyPreset(int idx) {
        LagramConfig.ensureLoaded();
        if (idx == 0) {
            if (!LagramConfig.glassMessages) LagramConfig.toggleGlassMessages();
            if (!LagramConfig.glassMessagesBorder) LagramConfig.toggleGlassMessagesBorder();
            LagramConfig.setGlassMessagesAlpha(68);
            if (!LagramConfig.showBubbleTails) LagramConfig.toggleShowBubbleTails();
            LagramConfig.setRoundingPreset(LagramConfig.ROUNDING_ROUND);
        } else if (idx == 1) {
            if (!LagramConfig.glassMessages) LagramConfig.toggleGlassMessages();
            if (!LagramConfig.glassMessagesBorder) LagramConfig.toggleGlassMessagesBorder();
            LagramConfig.setGlassMessagesAlpha(48);
            if (!LagramConfig.showBubbleTails) LagramConfig.toggleShowBubbleTails();
            LagramConfig.setRoundingPreset(LagramConfig.ROUNDING_ROUND);
        } else if (idx == 2) {
            if (LagramConfig.glassMessages) LagramConfig.toggleGlassMessages();
            if (!LagramConfig.showBubbleTails) LagramConfig.toggleShowBubbleTails();
            LagramConfig.setRoundingPreset(LagramConfig.ROUNDING_ROUND);
        } else {
            if (LagramConfig.glassMessages) LagramConfig.toggleGlassMessages();
            if (LagramConfig.showBubbleTails) LagramConfig.toggleShowBubbleTails();
            LagramConfig.setRoundingPreset(LagramConfig.ROUNDING_SQUARE);
        }
        refreshLivePreview();
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        LagramConfig.ensureLoaded();

        items.add(UItem.asHeader("VISTA PREVIA EN VIVO"));
        items.add(LagramSettingsComponents.RealChatMessagesPreviewCell.Factory.of(
                ID_PREVIEW, LagramSettingsComponents.RealChatMessagesPreviewCell.MODE_BUBBLES_AND_GLASS));
        items.add(UItem.asShadow(null));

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

        items.add(UItem.asHeader("ESTILOS RÁPIDOS (1 TOQUE)"));
        items.add(LagramSettingsComponents.PresetCarouselCell.Factory.of(
                ID_PRESETS,
                PRESET_NAMES,
                PRESET_DESCS,
                activePreset,
                this::applyPreset
        ));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader("AJUSTES PRINCIPALES"));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_GLASS,
                IconBackgroundColors.PURPLE,
                R.drawable.msg_theme,
                LocaleController.getString(R.string.LagramGlassMessages),
                "Efecto cristal translúcido en burbujas de chat",
                LagramConfig.glassMessages
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_BORDER,
                IconBackgroundColors.CYAN,
                R.drawable.msg_photo_blur,
                LocaleController.getString(R.string.LagramGlassMessagesBorder),
                "Brillo especular sutil en el contorno de cristal",
                LagramConfig.glassMessagesBorder
        ));
        items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                ID_ADVANCED,
                IconBackgroundColors.BLUE,
                R.drawable.msg_customize,
                "Personalización avanzada",
                roundingName(LagramConfig.roundingPreset) + (LagramConfig.showBubbleTails ? " · Con colas" : " · Sin colas"),
                LagramConfig.glassMessages ? (LagramConfig.glassMessagesAlpha + "%") : "Sólido"
        ));
        items.add(UItem.asShadow("La vista previa renderiza burbujas reales de Lagram sobre tu fondo de chat actual."));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ID_GLASS:
                boolean glass = LagramConfig.toggleGlassMessages();
                if (view instanceof LagramSettingsComponents.IconSwitchCell) {
                    ((LagramSettingsComponents.IconSwitchCell) view).setChecked(glass);
                }
                refreshLivePreview();
                break;
            case ID_BORDER:
                boolean border = LagramConfig.toggleGlassMessagesBorder();
                if (view instanceof LagramSettingsComponents.IconSwitchCell) {
                    ((LagramSettingsComponents.IconSwitchCell) view).setChecked(border);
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
        title.setText("Ajustes finos de burbujas");
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        sheet.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 10, 0, 10, 12));

        final TextView[] alphaVal = new TextView[1];
        final int[] alphaSteps = new int[] { 40, 52, 68, 82, 95 };
        alphaVal[0] = addSheetCycleRow(context, sheet, IconBackgroundColors.PURPLE, R.drawable.msg_theme, "Opacidad Liquid Glass", LagramConfig.glassMessagesAlpha + "%", () -> {
            int next = alphaSteps[0];
            for (int step : alphaSteps) {
                if (LagramConfig.glassMessagesAlpha < step) {
                    next = step;
                    break;
                }
            }
            LagramConfig.setGlassMessagesAlpha(next);
            alphaVal[0].setText(next + "%");
            refreshLivePreview();
        });

        final TextView[] roundVal = new TextView[1];
        roundVal[0] = addSheetCycleRow(context, sheet, IconBackgroundColors.BLUE, R.drawable.msg_edit, "Redondeo de burbujas", roundingName(LagramConfig.roundingPreset), () -> {
            LagramConfig.setRoundingPreset((LagramConfig.roundingPreset + 1) % 4);
            roundVal[0].setText(roundingName(LagramConfig.roundingPreset));
            refreshLivePreview();
        });

        addSheetSwitchRow(context, sheet, IconBackgroundColors.GREEN, R.drawable.msg_discussion, LocaleController.getString(R.string.LagramShowBubbleTails), "Cola curva en el último mensaje del grupo", LagramConfig.showBubbleTails, () -> {
            LagramConfig.toggleShowBubbleTails();
            refreshLivePreview();
        });

        addSheetSwitchRow(context, sheet, IconBackgroundColors.CYAN, R.drawable.msg_photo_blur, LocaleController.getString(R.string.LagramChatEdgeBlur), "Desenfoque translúcido en barras del chat", LagramConfig.chatEdgeBlur, () -> {
            LagramConfig.toggleChatEdgeBlur();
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
        v.setBackground(Theme.createRoundRectDrawable(dp(12), Theme.multAlpha(accent, 0.14f)));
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

    private static String roundingName(int preset) {
        switch (preset) {
            case LagramConfig.ROUNDING_ROUND: return "Redondeado";
            case LagramConfig.ROUNDING_SQUIRCLE: return "Squircle";
            case LagramConfig.ROUNDING_SQUARE: return "Compacto";
            case LagramConfig.ROUNDING_DEFAULT:
            default: return "Estándar";
        }
    }
}
