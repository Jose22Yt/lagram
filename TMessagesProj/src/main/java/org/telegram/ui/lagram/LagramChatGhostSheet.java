package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

public class LagramChatGhostSheet extends BottomSheet {

    private final BaseFragment parentFragment;
    private final long dialogId;
    private final Runnable onChangedCallback;
    private final Runnable onMarkReadNowCallback;
    private LagramConfig.ChatGhostConfig chatConfig;
    private TextView markReadNowBtn;

    private TextView statusBadgeView;
    private TextView[] masterModeButtons;
    private TextCheckCell readMessagesCell;
    private TextCheckCell typingCell;
    private TextCheckCell onlineCell;
    private TextCheckCell contentsCell;
    private TextCheckCell hideIncomingCell;
    private TextCheckCell sendSilentCell;
    private TextCheckCell markReadOnSendCell;

    public LagramChatGhostSheet(BaseFragment fragment, long dialogId, CharSequence chatTitle, Runnable onChanged) {
        this(fragment, dialogId, chatTitle, onChanged, null);
    }

    public LagramChatGhostSheet(BaseFragment fragment, long dialogId, CharSequence chatTitle, Runnable onChanged, Runnable onMarkReadNow) {
        super(fragment.getParentActivity(), false, fragment.getResourceProvider());
        this.parentFragment = fragment;
        this.dialogId = dialogId;
        this.onChangedCallback = onChanged;
        this.onMarkReadNowCallback = onMarkReadNow;
        this.chatConfig = LagramConfig.getChatGhostConfig(dialogId);

        Context context = fragment.getParentActivity();
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, dp(8), 0, dp(12));

        // Header block
        LinearLayout headerLayout = new LinearLayout(context);
        headerLayout.setOrientation(LinearLayout.VERTICAL);
        headerLayout.setPadding(dp(20), dp(6), dp(20), dp(10));

        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleView = new TextView(context);
        titleView.setText("Modo Fantasma del Chat");
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        titleRow.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        statusBadgeView = new TextView(context);
        statusBadgeView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        statusBadgeView.setTypeface(AndroidUtilities.bold());
        statusBadgeView.setPadding(dp(10), dp(4), dp(10), dp(4));
        titleRow.addView(statusBadgeView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        headerLayout.addView(titleRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView subtitleView = new TextView(context);
        subtitleView.setText(TextUtils.isEmpty(chatTitle) ? "Reglas de privacidad para este chat" : chatTitle);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        subtitleView.setTextColor(getThemedColor(Theme.key_dialogTextGray3));
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        headerLayout.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        root.addView(headerLayout, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // 3-state Master Override Pill Bar: Heredar / Activo / Desactivado
        LinearLayout modeBar = new LinearLayout(context);
        modeBar.setOrientation(LinearLayout.HORIZONTAL);
        modeBar.setPadding(dp(16), dp(2), dp(16), dp(10));
        String[] modeLabels = new String[]{"Global", "Forzar Activo", "Desactivar"};
        int[] modeValues = new int[]{
                LagramConfig.GHOST_OVERRIDE_INHERIT,
                LagramConfig.GHOST_OVERRIDE_ON,
                LagramConfig.GHOST_OVERRIDE_OFF
        };
        masterModeButtons = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int val = modeValues[i];
            TextView btn = new TextView(context);
            btn.setText(modeLabels[i]);
            btn.setGravity(Gravity.CENTER);
            btn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            btn.setTypeface(AndroidUtilities.bold());
            btn.setPadding(dp(8), dp(8), dp(8), dp(8));
            btn.setOnClickListener(v -> {
                chatConfig.ghostEnabled = val;
                saveAndRefresh();
            });
            masterModeButtons[i] = btn;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            modeBar.addView(btn, lp);
        }
        root.addView(modeBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        ScrollView scrollView = new ScrollView(context);
        scrollView.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);

        HeaderCell sectionHeader = new HeaderCell(context, resourcesProvider);
        sectionHeader.setText("REGLAS EN ESTE CHAT");
        list.addView(sectionHeader);

        readMessagesCell = addSwitch(list, context,
                "Ocultar visto (mensajes leídos)",
                "No marca el doble check azul ni al escribir",
                () -> {
                    boolean next = !LagramConfig.shouldSuppressReadMessages(dialogId);
                    chatConfig.dontReadMessages = next ? LagramConfig.GHOST_OVERRIDE_ON : LagramConfig.GHOST_OVERRIDE_OFF;
                    if (next && !LagramConfig.isGhostActiveForDialog(dialogId)) {
                        chatConfig.ghostEnabled = LagramConfig.GHOST_OVERRIDE_ON;
                    }
                    saveAndRefresh();
                });

        typingCell = addSwitch(list, context,
                "Ocultar escritura y grabando",
                "Oculta 'escribiendo...' y 'grabando audio...'",
                () -> {
                    boolean next = !LagramConfig.shouldSuppressTyping(dialogId);
                    chatConfig.dontSendTyping = next ? LagramConfig.GHOST_OVERRIDE_ON : LagramConfig.GHOST_OVERRIDE_OFF;
                    if (next && !LagramConfig.isGhostActiveForDialog(dialogId)) {
                        chatConfig.ghostEnabled = LagramConfig.GHOST_OVERRIDE_ON;
                    }
                    saveAndRefresh();
                });

        onlineCell = addSwitch(list, context,
                "Ocultar estado en línea completo",
                "Permanece desconectado incluso al responder",
                () -> {
                    boolean next = !LagramConfig.shouldSuppressOnline(dialogId);
                    chatConfig.dontSendOnline = next ? LagramConfig.GHOST_OVERRIDE_ON : LagramConfig.GHOST_OVERRIDE_OFF;
                    if (next && !LagramConfig.isGhostActiveForDialog(dialogId)) {
                        chatConfig.ghostEnabled = LagramConfig.GHOST_OVERRIDE_ON;
                    }
                    saveAndRefresh();
                });

        contentsCell = addSwitch(list, context,
                "Ocultar apertura de audios y temporales",
                "No notifica al reproducir notas de voz o media temporal",
                () -> {
                    boolean next = !LagramConfig.shouldSuppressReadContents(dialogId);
                    chatConfig.dontReadContents = next ? LagramConfig.GHOST_OVERRIDE_ON : LagramConfig.GHOST_OVERRIDE_OFF;
                    if (next && !LagramConfig.isGhostActiveForDialog(dialogId)) {
                        chatConfig.ghostEnabled = LagramConfig.GHOST_OVERRIDE_ON;
                    }
                    saveAndRefresh();
                });

        hideIncomingCell = addSwitch(list, context,
                "Ocultar notificaciones de mensajes recibidos",
                "Silencia alertas y oculta vista previa de este chat",
                () -> {
                    boolean next = !LagramConfig.shouldHideIncoming(dialogId);
                    chatConfig.hideIncoming = next ? LagramConfig.GHOST_OVERRIDE_ON : LagramConfig.GHOST_OVERRIDE_OFF;
                    if (next && !LagramConfig.isGhostActiveForDialog(dialogId)) {
                        chatConfig.ghostEnabled = LagramConfig.GHOST_OVERRIDE_ON;
                    }
                    saveAndRefresh();
                });

        sendSilentCell = addSwitch(list, context,
                "Enviar mensajes en silencio",
                "Entrega tus mensajes sin sonido en este chat",
                () -> {
                    boolean next = !LagramConfig.shouldSendSilent(dialogId);
                    chatConfig.sendSilent = next ? LagramConfig.GHOST_OVERRIDE_ON : LagramConfig.GHOST_OVERRIDE_OFF;
                    if (next && !LagramConfig.isGhostActiveForDialog(dialogId)) {
                        chatConfig.ghostEnabled = LagramConfig.GHOST_OVERRIDE_ON;
                    }
                    saveAndRefresh();
                });

        markReadOnSendCell = addSwitch(list, context,
                "Marcar leído al responder",
                "Desactívalo para que al escribir tampoco marque visto",
                () -> {
                    boolean currentlyMark = LagramConfig.shouldMarkReadOnSend(dialogId);
                    boolean next = !currentlyMark;
                    chatConfig.markReadOnSend = next ? LagramConfig.GHOST_OVERRIDE_ON : LagramConfig.GHOST_OVERRIDE_OFF;
                    if (!next && !LagramConfig.isGhostActiveForDialog(dialogId)) {
                        chatConfig.ghostEnabled = LagramConfig.GHOST_OVERRIDE_ON;
                    }
                    saveAndRefresh();
                });

        scrollView.addView(list);
        root.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        // One-shot "Marcar este chat como leído ahora" action button
        if (onMarkReadNowCallback != null) {
            markReadNowBtn = new TextView(context);
            markReadNowBtn.setText("Marcar este chat como leído ahora");
            markReadNowBtn.setGravity(Gravity.CENTER);
            markReadNowBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            markReadNowBtn.setTypeface(AndroidUtilities.bold());
            markReadNowBtn.setTextColor(getThemedColor(Theme.key_featuredStickers_addButton));
            LagramGlassSurface.apply(markReadNowBtn, getThemedColor(Theme.key_dialogBackground),
                    Theme.multAlpha(getThemedColor(Theme.key_featuredStickers_addButton), 0.14f), 12, true, resourcesProvider);
            markReadNowBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
            markReadNowBtn.setOnClickListener(v -> {
                if (parentFragment != null) {
                    org.telegram.tgnet.ConnectionsManager.getInstance(parentFragment.getCurrentAccount())
                            .allowReadOnceForDialog(dialogId, 4000L);
                }
                onMarkReadNowCallback.run();
                dismiss();
                if (parentFragment != null) {
                    BulletinFactory.of(parentFragment)
                            .createSimpleBulletin(R.raw.contact_check, "Chat marcado como leído (Modo Fantasma sigue activo)")
                            .show();
                }
            });
            root.addView(markReadNowBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 10, 16, 0));
        }

        // Footer action buttons
        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setPadding(dp(16), dp(10), dp(16), dp(4));

        TextView resetBtn = new TextView(context);
        resetBtn.setText("Restablecer");
        resetBtn.setGravity(Gravity.CENTER);
        resetBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        resetBtn.setTypeface(AndroidUtilities.bold());
        resetBtn.setTextColor(getThemedColor(Theme.key_text_RedRegular));
        LagramGlassSurface.apply(resetBtn, getThemedColor(Theme.key_dialogBackground),
                Theme.multAlpha(getThemedColor(Theme.key_text_RedRegular), 0.12f), 12, true, resourcesProvider);
        resetBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        resetBtn.setOnClickListener(v -> {
            LagramConfig.resetChatGhostConfig(dialogId);
            chatConfig = LagramConfig.getChatGhostConfig(dialogId);
            refreshUI();
            if (onChangedCallback != null) onChangedCallback.run();
            if (parentFragment != null) {
                BulletinFactory.of(parentFragment).createSimpleBulletin(R.raw.ic_delete, "Reglas del chat restablecidas a global").show();
            }
        });
        footer.addView(resetBtn, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 6, 0));

        TextView settingsBtn = new TextView(context);
        settingsBtn.setText("Ajustes avanzados");
        settingsBtn.setGravity(Gravity.CENTER);
        settingsBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        settingsBtn.setTypeface(AndroidUtilities.bold());
        settingsBtn.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        LagramGlassSurface.apply(settingsBtn, getThemedColor(Theme.key_dialogBackground),
                Theme.multAlpha(getThemedColor(Theme.key_featuredStickers_addButton), 0.18f), 12, true, resourcesProvider);
        settingsBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        settingsBtn.setOnClickListener(v -> {
            dismiss();
            if (parentFragment != null) {
                parentFragment.presentFragment(new LagramPrivacyActivity(LagramPrivacyActivity.SUB_GHOST_DETAILS));
            }
        });
        footer.addView(settingsBtn, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1.3f, 6, 0, 0, 0));
        root.addView(footer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        setCustomView(root);
        refreshUI();
    }

    private TextCheckCell addSwitch(LinearLayout parent, Context context, String title, String subtitle, Runnable onClick) {
        TextCheckCell cell = new TextCheckCell(context, resourcesProvider);
        cell.setTextAndValueAndCheck(title, subtitle, false, true, true);
        cell.setBackground(Theme.getSelectorDrawable(false));
        cell.setOnClickListener(v -> onClick.run());
        parent.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return cell;
    }

    private void saveAndRefresh() {
        LagramConfig.setChatGhostConfig(dialogId, chatConfig);
        refreshUI();
        if (onChangedCallback != null) {
            onChangedCallback.run();
        }
    }

    private void refreshUI() {
        boolean ghostActive = LagramConfig.isGhostActiveForDialog(dialogId);
        boolean hasOverride = LagramConfig.hasChatGhostOverride(dialogId);

        int accent = getThemedColor(Theme.key_featuredStickers_addButton);
        int badgeBg = ghostActive
                ? Theme.multAlpha(accent, 0.16f)
                : Theme.multAlpha(getThemedColor(Theme.key_dialogTextGray3), 0.14f);
        int badgeFg = ghostActive ? accent : getThemedColor(Theme.key_dialogTextGray3);
        LagramGlassSurface.apply(statusBadgeView, getThemedColor(Theme.key_dialogBackground),
                badgeBg, 10, false, resourcesProvider);
        statusBadgeView.setTextColor(badgeFg);
        statusBadgeView.setText(ghostActive ? (hasOverride ? "FANTASMA (CHAT)" : "FANTASMA ON") : "INACTIVO");

        int[] modeValues = new int[]{
                LagramConfig.GHOST_OVERRIDE_INHERIT,
                LagramConfig.GHOST_OVERRIDE_ON,
                LagramConfig.GHOST_OVERRIDE_OFF
        };
        for (int i = 0; i < 3; i++) {
            boolean selected = chatConfig.ghostEnabled == modeValues[i];
            LagramGlassSurface.apply(masterModeButtons[i], getThemedColor(Theme.key_dialogBackground),
                    Theme.multAlpha(selected ? accent : getThemedColor(Theme.key_dialogTextGray3), selected ? 0.18f : 0.08f),
                    12, true, resourcesProvider);
            masterModeButtons[i].setSelected(selected);
            masterModeButtons[i].setTextColor(selected
                    ? accent
                    : getThemedColor(Theme.key_dialogTextBlack));
        }

        readMessagesCell.setChecked(LagramConfig.shouldSuppressReadMessages(dialogId));
        typingCell.setChecked(LagramConfig.shouldSuppressTyping(dialogId));
        onlineCell.setChecked(LagramConfig.shouldSuppressOnline(dialogId));
        contentsCell.setChecked(LagramConfig.shouldSuppressReadContents(dialogId));
        hideIncomingCell.setChecked(LagramConfig.shouldHideIncoming(dialogId));
        sendSilentCell.setChecked(LagramConfig.shouldSendSilent(dialogId));
        markReadOnSendCell.setChecked(LagramConfig.shouldMarkReadOnSend(dialogId));
        if (markReadNowBtn != null) {
            markReadNowBtn.setVisibility(LagramConfig.shouldSuppressReadMessages(dialogId) ? View.VISIBLE : View.GONE);
        }
    }
}
