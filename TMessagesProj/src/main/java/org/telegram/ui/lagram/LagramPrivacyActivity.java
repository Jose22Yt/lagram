package org.telegram.ui.lagram;

import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LagramMessageHistoryDb;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

public class LagramPrivacyActivity extends LagramUniversalSettingsFragment {

    public static final int SUB_HOME = 0;
    public static final int SUB_GHOST_DETAILS = 1;
    public static final int SUB_DELETED_STYLE = 2;

    private final int subPage;
    private boolean pendingGhostDelaySave;
    private boolean pendingDeletedTintAlphaSave;
    private boolean pendingDeletedOpacitySave;
    private final Runnable flushSliderPrefsRunnable = this::flushPendingSliderPrefs;

    private void scheduleSliderPrefsFlush() {
        AndroidUtilities.cancelRunOnUIThread(flushSliderPrefsRunnable);
        AndroidUtilities.runOnUIThread(flushSliderPrefsRunnable, 150);
    }

    private void flushPendingSliderPrefs() {
        AndroidUtilities.cancelRunOnUIThread(flushSliderPrefsRunnable);
        if (pendingGhostDelaySave) {
            pendingGhostDelaySave = false;
            LagramConfig.setGhostReadOnSendDelaySec(LagramConfig.ghostReadOnSendDelaySec);
        }
        if (pendingDeletedTintAlphaSave) {
            pendingDeletedTintAlphaSave = false;
            LagramConfig.setDeletedBubbleTintAlpha(LagramConfig.deletedBubbleTintAlpha);
        }
        if (pendingDeletedOpacitySave) {
            pendingDeletedOpacitySave = false;
            LagramConfig.setDeletedBubbleOpacity(LagramConfig.deletedBubbleOpacity);
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        flushPendingSliderPrefs();
    }

    @Override
    public void onFragmentDestroy() {
        flushPendingSliderPrefs();
        super.onFragmentDestroy();
    }

    private static final int ID_NAV_GHOST_DETAILS = 100;
    private static final int ID_NAV_DELETED_STYLE = 101;

    private static final int ID_GHOST_MASTER = 1;
    private static final int ID_GHOST_DONT_READ_MSG = 2;
    private static final int ID_GHOST_DONT_READ_STORIES = 3;
    private static final int ID_GHOST_DONT_SEND_TYPING = 4;
    private static final int ID_GHOST_DONT_SEND_ONLINE = 5;
    private static final int ID_GHOST_OFFLINE_AFTER_SEND = 6;
    private static final int ID_GHOST_MARK_READ_ON_SEND = 7;
    private static final int ID_GHOST_DONT_READ_CONTENTS = 8;
    private static final int ID_GHOST_DONT_READ_REACTIONS = 9;
    private static final int ID_GHOST_DONT_SEND_SCREENSHOT = 13;
    private static final int ID_GHOST_DONT_SEND_VIEWS = 14;
    private static final int ID_GHOST_SEND_SILENT = 15;
    private static final int ID_GHOST_READ_ON_SEND_DELAY = 16;
    private static final int ID_GHOST_STRICT_OFFLINE = 18;
    private static final int ID_GHOST_HIDE_INCOMING_PREVIEW = 22;
    private static final int ID_GHOST_CLEAR_CHAT_OVERRIDES = 23;
    private static final int ID_GHOST_QUICK_PROFILES = 24;

    private static final int ID_DELETED_BUBBLE_STYLE = 30;
    private static final int ID_DELETED_TINT_COLOR = 31;
    private static final int ID_DELETED_TINT_ALPHA = 32;
    private static final int ID_DELETED_OPACITY = 33;
    private static final int ID_DELETED_LABEL_STYLE = 34;
    private static final int ID_DELETED_LABEL_TEXT = 35;
    private static final int ID_DELETED_LABEL_COLORIZE = 36;

    private static final int ID_SAVE_DELETED = 10;
    private static final int ID_SAVE_EDITED = 11;
    private static final int ID_KEEP_DISAPPEARING = 17;
    private static final int ID_CLEAR_HISTORY_DB = 12;

    private static final int ID_ALLOW_SCREENSHOTS = 20;
    private static final int ID_BYPASS_NO_FORWARDS = 21;

    public LagramPrivacyActivity() {
        this(SUB_HOME);
    }

    public LagramPrivacyActivity(int subPage) {
        super();
        this.subPage = subPage;
    }

    @Override
    protected CharSequence getTitle() {
        if (subPage == SUB_GHOST_DETAILS) {
            return LocaleController.getString(R.string.LagramGhostModeHeader);
        } else if (subPage == SUB_DELETED_STYLE) {
            return "Burbujas y etiquetas de borrado";
        }
        return LocaleController.getString(R.string.LagramCategoryPrivacy);
    }

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();
        View view = super.createView(context);
        listView.setSegmentedSections();
        if (LagramConfig.amoledSettingsBackdrop && Theme.isCurrentThemeDark()) {
            fragmentView.setBackgroundColor(0xFF000000);
            listView.setBackgroundColor(0xFF000000);
        }
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        LagramConfig.ensureLoaded();

        if (subPage == SUB_GHOST_DETAILS) {
            items.add(UItem.asHeader(LocaleController.getString(R.string.LagramGhostModeHeader)));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_MASTER,
                    R.drawable.msg_secret,
                    LocaleController.getString(R.string.LagramGhostModeMaster),
                    "Interruptor maestro que activa las reglas invisibles seleccionadas abajo",
                    LagramConfig.ghostModeEnabled
            ));
            int activeProfileIdx = -1;
            if (LagramConfig.ghostModeEnabled) {
                if (LagramConfig.ghostSendSilentByDefault && LagramConfig.ghostHideIncomingPreview && LagramConfig.ghostStrictOfflineLock) {
                    activeProfileIdx = LagramConfig.GHOST_PROFILE_SILENT_NINJA;
                } else if (LagramConfig.ghostDontSendOnline && LagramConfig.ghostDontSendTyping && LagramConfig.ghostStrictOfflineLock && !LagramConfig.ghostSendSilentByDefault) {
                    activeProfileIdx = LagramConfig.GHOST_PROFILE_TOTAL_STEALTH;
                } else if (!LagramConfig.ghostDontSendOnline && !LagramConfig.ghostDontSendTyping && LagramConfig.ghostDontReadMessages) {
                    activeProfileIdx = LagramConfig.GHOST_PROFILE_READ_ONLY;
                }
            }
            items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                    ID_GHOST_QUICK_PROFILES,
                    "Perfiles rápidos",
                    new String[]{"Sigilo total", "Solo sin visto", "Silencioso"},
                    activeProfileIdx,
                    val -> {
                        LagramConfig.applyGhostProfile(val);
                        if (listView != null && listView.adapter != null) {
                            listView.adapter.update(true);
                        }
                        String label = val == LagramConfig.GHOST_PROFILE_READ_ONLY
                                ? "Perfil aplicado: Solo sin visto"
                                : (val == LagramConfig.GHOST_PROFILE_SILENT_NINJA
                                ? "Perfil aplicado: Invisible + Silencioso"
                                : "Perfil aplicado: Sigilo total");
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_ban, label).show();
                    }
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_DONT_READ_MSG,
                    R.drawable.msg_seen,
                    LocaleController.getString(R.string.LagramGhostDontReadMessages),
                    "Leer chats sin marcar el doble check azul al remitente",
                    LagramConfig.ghostDontReadMessages
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_DONT_READ_CONTENTS,
                    R.drawable.msg_voice_muted,
                    "No marcar audios y temporales como abiertos",
                    "Oculta la reproducción de notas de voz, videomensajes y media temporal",
                    LagramConfig.ghostDontReadContents
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_DONT_READ_STORIES,
                    R.drawable.msg_menu_stories,
                    LocaleController.getString(R.string.LagramGhostDontReadStories),
                    "Ver historias de forma anónima sin aparecer en la lista de vistos",
                    LagramConfig.ghostDontReadStories
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_DONT_READ_REACTIONS,
                    R.drawable.msg_reactions2,
                    "No leer reacciones ni menciones",
                    "Evita enviar confirmación al revisar reacciones o menciones",
                    LagramConfig.ghostDontReadReactions
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_DONT_SEND_TYPING,
                    R.drawable.msg_edit,
                    LocaleController.getString(R.string.LagramGhostDontSendTyping),
                    "Ocultar indicadores de 'escribiendo...' o 'grabando audio...'",
                    LagramConfig.ghostDontSendTyping
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_DONT_SEND_ONLINE,
                    R.drawable.msg_contacts,
                    LocaleController.getString(R.string.LagramGhostDontSendOnline),
                    "Mantener estado desconectado incluso con Lagram abierto",
                    LagramConfig.ghostDontSendOnline
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_DONT_SEND_SCREENSHOT,
                    R.drawable.msg_camera,
                    "Bloquear avisos de captura de pantalla",
                    "Evita notificar al otro usuario si tomas una captura",
                    LagramConfig.ghostDontSendScreenshot
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_DONT_SEND_VIEWS,
                    R.drawable.msg_channel,
                    "No sumar vistas en canales",
                    "Lee publicaciones de canales sin incrementar el contador de vistas",
                    LagramConfig.ghostDontSendChannelViews
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_SEND_SILENT,
                    R.drawable.msg_mute,
                    "Enviar mensajes en silencio",
                    "Envía tus mensajes sin sonido automáticamente en Modo Fantasma",
                    LagramConfig.ghostSendSilentByDefault
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_OFFLINE_AFTER_SEND,
                    R.drawable.msg_send,
                    LocaleController.getString(R.string.LagramGhostOfflineAfterSend),
                    "Enviar paquete de desconexión inmediatamente tras enviar un mensaje",
                    LagramConfig.ghostSendOfflineAfterSend
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_MARK_READ_ON_SEND,
                    R.drawable.msg_check_s,
                    LocaleController.getString(R.string.LagramGhostMarkReadOnSend),
                    "Marcar los mensajes como leídos automáticamente cuando tú respondas",
                    LagramConfig.ghostMarkReadOnSend
            ));
            if (LagramConfig.ghostMarkReadOnSend) {
                items.add(LagramSettingsComponents.InlineSliderCell.Factory.of(
                        ID_GHOST_READ_ON_SEND_DELAY,
                        "Ventana de lectura al enviar",
                        1, 15, LagramConfig.ghostReadOnSendDelaySec, 3, "s",
                        val -> {
                            if (val == LagramConfig.ghostReadOnSendDelaySec) return;
                            LagramConfig.ghostReadOnSendDelaySec = Math.max(1, Math.min(15, val));
                            pendingGhostDelaySave = true;
                            scheduleSliderPrefsFlush();
                        }
                ));
            }
            items.add(UItem.asShadow(null));
            items.add(UItem.asHeader("Privacidad extra"));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_STRICT_OFFLINE,
                    R.drawable.msg_secret,
                    "Bloqueo total de estado en línea",
                    "Fuerza estado desconectado incluso al escribir, reconectar o abrir la app",
                    LagramConfig.ghostStrictOfflineLock
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_GHOST_HIDE_INCOMING_PREVIEW,
                    R.drawable.msg_mute,
                    "Ocultar notificaciones de chats fantasma",
                    "Silencia alertas y oculta vista previa de mensajes recibidos por defecto",
                    LagramConfig.ghostHideIncomingPreview
            ));
            items.add(UItem.asShadow(null));
            return;
        }

        if (subPage == SUB_DELETED_STYLE) {
            items.add(UItem.asHeader("Estilo de burbuja borrada"));
            items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                    ID_DELETED_BUBBLE_STYLE,
                    "Apariencia de burbuja",
                    new String[]{"Etiqueta", "Tinte", "Borde", "Translúcido"},
                    LagramConfig.deletedBubbleStyle,
                    val -> {
                        LagramConfig.setDeletedBubbleStyle(val);
                        if (listView != null && listView.adapter != null) {
                            listView.adapter.update(true);
                        }
                    }
            ));
            if (LagramConfig.deletedBubbleStyle != LagramConfig.DELETED_BUBBLE_LABEL_ONLY || LagramConfig.deletedLabelColorize) {
                final String[] tintNames = {"Rojo Rubí", "Ámbar", "Violeta Fantasma", "Cian", "Gris Pizarra", "Verde Esmeralda"};
                final int[] tintColors = {0xFFE53935, 0xFFFF8F00, 0xFF8E24AA, 0xFF00ACC1, 0xFF607D8B, 0xFF2E7D32};
                int tintIdx = 0;
                for (int ti = 0; ti < tintColors.length; ti++) {
                    if (tintColors[ti] == LagramConfig.deletedBubbleTintColor) {
                        tintIdx = ti;
                        break;
                    }
                }
                items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                        ID_DELETED_TINT_COLOR,
                        R.drawable.msg_palette,
                        "Color de etiqueta y burbuja",
                        tintNames,
                        tintIdx,
                        which -> {
                            if (which >= 0 && which < tintColors.length) {
                                LagramConfig.setDeletedBubbleTintColor(tintColors[which]);
                            }
                        }
                ));
            }
            if (LagramConfig.deletedBubbleStyle != LagramConfig.DELETED_BUBBLE_LABEL_ONLY) {
                items.add(LagramSettingsComponents.InlineSliderCell.Factory.of(
                        ID_DELETED_TINT_ALPHA,
                        "Intensidad del tinte",
                        5, 45, LagramConfig.deletedBubbleTintAlpha, 16, "%",
                        val -> {
                            if (val == LagramConfig.deletedBubbleTintAlpha) return;
                            LagramConfig.deletedBubbleTintAlpha = Math.max(5, Math.min(45, val));
                            pendingDeletedTintAlphaSave = true;
                            scheduleSliderPrefsFlush();
                        }
                ));
                if (LagramConfig.deletedBubbleStyle == LagramConfig.DELETED_BUBBLE_TRANSLUCENT) {
                    items.add(LagramSettingsComponents.InlineSliderCell.Factory.of(
                            ID_DELETED_OPACITY,
                            "Opacidad de burbuja borrada",
                            40, 100, LagramConfig.deletedBubbleOpacity, 82, "%",
                            val -> {
                                if (val == LagramConfig.deletedBubbleOpacity) return;
                                LagramConfig.deletedBubbleOpacity = Math.max(40, Math.min(100, val));
                                pendingDeletedOpacitySave = true;
                                scheduleSliderPrefsFlush();
                            }
                    ));
                }
            }
            items.add(UItem.asShadow(null));

            items.add(UItem.asHeader("Etiqueta de borrado"));
            items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                    ID_DELETED_LABEL_STYLE,
                    "Formato de etiqueta",
                    new String[]{"Texto", "\uD83D\uDDD1 Texto", "\uD83D\uDC7B Texto", "Solo \uD83D\uDDD1"},
                    LagramConfig.deletedLabelStyle,
                    LagramConfig::setDeletedLabelStyle
            ));
            String currentLabel = (LagramConfig.deletedLabelText != null && !LagramConfig.deletedLabelText.isEmpty())
                    ? LagramConfig.deletedLabelText
                    : LocaleController.getString(R.string.LagramDeletedLabel);
            items.add(UItem.asButton(
                    ID_DELETED_LABEL_TEXT,
                    R.drawable.msg_edit,
                    "Texto personalizado de etiqueta",
                    currentLabel
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_DELETED_LABEL_COLORIZE,
                    R.drawable.msg_palette,
                    "Resaltar color de etiqueta",
                    "Destaca la marca de mensaje eliminado",
                    LagramConfig.deletedLabelColorize
            ));
            items.add(UItem.asShadow(null));
            return;
        }

        // SUB_HOME: Compact Hub with Ghost Master + Sub-fragment card + Anti-Delete + Anti-Restrictions
        items.add(UItem.asHeader(LocaleController.getString(R.string.LagramGhostModeHeader)));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_GHOST_MASTER,
                R.drawable.msg_secret,
                LocaleController.getString(R.string.LagramGhostModeMaster),
                "Navega, lee mensajes y mira historias sin dejar rastro",
                LagramConfig.ghostModeEnabled
        ));
        items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                ID_NAV_GHOST_DETAILS,
                R.drawable.msg_seen,
                "Reglas avanzadas del Modo Fantasma",
                "Lectura, audios, historias, reacciones, vistas, capturas y silencio",
                LagramConfig.ghostModeEnabled ? "Activo" : "Configurar"
        ));
        items.add(UItem.asShadow(null));

        // Section 2: Anti-Delete & Edit History
        items.add(UItem.asHeader(LocaleController.getString(R.string.LagramHistoryHeader)));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_KEEP_DISAPPEARING,
                R.drawable.msg_autodelete,
                "Ver mensajes temporales ilimitadamente",
                "Al remitente le aparece que ya abriste la foto/video y desapareció, pero sigue visible en tu chat",
                LagramConfig.keepDisappearingMedia
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_SAVE_DELETED,
                R.drawable.msg_delete,
                LocaleController.getString(R.string.LagramSaveDeletedMessages),
                "Conservar localmente los mensajes que otros usuarios eliminen",
                LagramConfig.saveDeletedMessages
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_SAVE_EDITED,
                R.drawable.msg_edit,
                LocaleController.getString(R.string.LagramSaveEditedMessages),
                "Guardar todas las versiones anteriores cuando alguien edite un mensaje",
                LagramConfig.saveEditedMessages
        ));
        items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                ID_NAV_DELETED_STYLE,
                R.drawable.msg_palette,
                "Personalizar burbujas y etiquetas de borrado",
                "Color, tinte, borde punteado, opacidad y texto de etiqueta",
                getDeletedStyleShort()
        ));
        items.add(UItem.asButton(ID_CLEAR_HISTORY_DB, R.drawable.msg_clear, LocaleController.getString(R.string.LagramClearHistoryDb)).red());
        items.add(UItem.asShadow(null));

        // Section 3: Anti-Restrictions
        items.add(UItem.asHeader(LocaleController.getString(R.string.LagramAntiRestrictHeader)));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_ALLOW_SCREENSHOTS,
                R.drawable.msg_camera,
                LocaleController.getString(R.string.LagramAllowScreenshots),
                "Permitir capturas de pantalla en chats secretos y contenido restringido",
                LagramConfig.allowScreenshots
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_BYPASS_NO_FORWARDS,
                R.drawable.msg_copy,
                LocaleController.getString(R.string.LagramBypassNoForwards),
                "Permitir copiar texto y guardar multimedia en canales protegidos",
                LagramConfig.bypassNoForwards
        ));
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_NAV_GHOST_DETAILS) {
            presentFragment(new LagramPrivacyActivity(SUB_GHOST_DETAILS));
            return;
        }
        if (item.id == ID_NAV_DELETED_STYLE) {
            presentFragment(new LagramPrivacyActivity(SUB_DELETED_STYLE));
            return;
        }
        if (item.id == ID_CLEAR_HISTORY_DB) {
            if (getParentActivity() == null) return;
            showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                    .setTitle(LocaleController.getString(R.string.LagramClearHistoryDb))
                    .setMessage("Se eliminarán todos los mensajes borrados y editados guardados localmente.")
                    .setPositiveButton(LocaleController.getString(R.string.ClearButton), (d, w) -> {
                        LagramMessageHistoryDb.clearAll();
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_delete, LocaleController.getString(R.string.LagramHistoryClearedToast)).show();
                    })
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                    .create());
            return;
        }
        if (item.id == ID_GHOST_CLEAR_CHAT_OVERRIDES) {
            LagramConfig.clearAllChatGhostOverrides();
            if (listView != null && listView.adapter != null) {
                listView.adapter.update(true);
            }
            BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_delete, "Reglas por chat restablecidas").show();
            return;
        }
        if (item.id == ID_DELETED_LABEL_TEXT) {
            showDeletedLabelTextDialog();
            return;
        }
        boolean checkChanged = false;
        boolean newVal = false;
        switch (item.id) {
            case ID_GHOST_MASTER:
                newVal = LagramConfig.toggleGhostMode();
                if (subPage == SUB_HOME && listView != null && listView.adapter != null) {
                    item.checked = newVal;
                    listView.adapter.update(true);
                } else {
                    checkChanged = true;
                }
                break;
            case ID_GHOST_DONT_READ_MSG:
                newVal = LagramConfig.toggleGhostDontReadMessages();
                checkChanged = true;
                break;
            case ID_GHOST_DONT_READ_CONTENTS:
                newVal = LagramConfig.toggleGhostDontReadContents();
                checkChanged = true;
                break;
            case ID_GHOST_DONT_READ_STORIES:
                newVal = LagramConfig.toggleGhostDontReadStories();
                checkChanged = true;
                break;
            case ID_GHOST_DONT_READ_REACTIONS:
                newVal = LagramConfig.toggleGhostDontReadReactions();
                checkChanged = true;
                break;
            case ID_GHOST_DONT_SEND_TYPING:
                newVal = LagramConfig.toggleGhostDontSendTyping();
                checkChanged = true;
                break;
            case ID_GHOST_DONT_SEND_ONLINE:
                newVal = LagramConfig.toggleGhostDontSendOnline();
                checkChanged = true;
                break;
            case ID_GHOST_DONT_SEND_SCREENSHOT:
                newVal = LagramConfig.toggleGhostDontSendScreenshot();
                checkChanged = true;
                break;
            case ID_GHOST_DONT_SEND_VIEWS:
                newVal = LagramConfig.toggleGhostDontSendChannelViews();
                checkChanged = true;
                break;
            case ID_GHOST_SEND_SILENT:
                newVal = LagramConfig.toggleGhostSendSilentByDefault();
                checkChanged = true;
                break;
            case ID_GHOST_OFFLINE_AFTER_SEND:
                newVal = LagramConfig.toggleGhostSendOfflineAfterSend();
                checkChanged = true;
                break;
            case ID_GHOST_MARK_READ_ON_SEND:
                newVal = LagramConfig.toggleGhostMarkReadOnSend();
                item.checked = newVal;
                if (listView != null && listView.adapter != null) {
                    listView.adapter.update(true);
                } else {
                    checkChanged = true;
                }
                break;
            case ID_GHOST_STRICT_OFFLINE:
                newVal = LagramConfig.toggleGhostStrictOfflineLock();
                checkChanged = true;
                break;
            case ID_GHOST_HIDE_INCOMING_PREVIEW:
                newVal = LagramConfig.toggleGhostHideIncomingPreview();
                checkChanged = true;
                break;
            case ID_DELETED_LABEL_COLORIZE:
                newVal = LagramConfig.toggleDeletedLabelColorize();
                item.checked = newVal;
                if (listView != null && listView.adapter != null) {
                    listView.adapter.update(true);
                } else {
                    checkChanged = true;
                }
                break;
            case ID_KEEP_DISAPPEARING:
                newVal = LagramConfig.toggleKeepDisappearingMedia();
                checkChanged = true;
                break;
            case ID_SAVE_DELETED:
                newVal = LagramConfig.toggleSaveDeletedMessages();
                if (LagramConfig.saveDeletedMessages) {
                    LagramMessageHistoryDb.ensureCacheLoaded();
                }
                checkChanged = true;
                break;
            case ID_SAVE_EDITED:
                newVal = LagramConfig.toggleSaveEditedMessages();
                if (LagramConfig.saveEditedMessages) {
                    LagramMessageHistoryDb.ensureCacheLoaded();
                }
                checkChanged = true;
                break;
            case ID_ALLOW_SCREENSHOTS:
                newVal = LagramConfig.toggleAllowScreenshots();
                checkChanged = true;
                break;
            case ID_BYPASS_NO_FORWARDS:
                newVal = LagramConfig.toggleBypassNoForwards();
                checkChanged = true;
                break;
        }
        if (checkChanged) {
            item.checked = newVal;
            if (view instanceof LagramSettingsComponents.IconSwitchCell) {
                ((LagramSettingsComponents.IconSwitchCell) view).setChecked(newVal);
            }
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }

    private String getDeletedStyleShort() {
        switch (LagramConfig.deletedBubbleStyle) {
            case LagramConfig.DELETED_BUBBLE_LABEL_ONLY:
                return "Etiqueta";
            case LagramConfig.DELETED_BUBBLE_DASHED_BORDER:
                return "Borde";
            case LagramConfig.DELETED_BUBBLE_TRANSLUCENT:
                return "Translúcido";
            case LagramConfig.DELETED_BUBBLE_TINTED:
            default:
                return "Tinte";
        }
    }

    private String getDeletedTintColorName(int color) {
        switch (color) {
            case 0xFFFF8F00:
                return "Ámbar";
            case 0xFF8E24AA:
                return "Violeta Fantasma";
            case 0xFF00ACC1:
                return "Cian";
            case 0xFF607D8B:
                return "Gris Pizarra";
            case 0xFF2E7D32:
                return "Verde Esmeralda";
            case 0xFFE53935:
            default:
                return "Rojo Rubí";
        }
    }

    private void showDeletedLabelTextDialog() {
        if (getParentActivity() == null) return;
        final EditText input = new EditText(getParentActivity());
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(LocaleController.getString(R.string.LagramDeletedLabel));
        input.setText(LagramConfig.deletedLabelText != null ? LagramConfig.deletedLabelText : "");
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(Theme.getColor(Theme.key_dialogTextGray3));
        FrameLayout container = new FrameLayout(getParentActivity());
        int pad = AndroidUtilities.dp(20);
        container.setPadding(pad, AndroidUtilities.dp(8), pad, 0);
        container.addView(input);

        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle("Etiqueta de mensaje borrado")
                .setView(container)
                .setPositiveButton(LocaleController.getString(R.string.Save), (d, w) -> {
                    LagramConfig.setDeletedLabelText(input.getText() != null ? input.getText().toString() : "");
                    if (listView != null && listView.adapter != null) {
                        listView.adapter.update(true);
                    }
                })
                .setNeutralButton("Restablecer", (d, w) -> {
                    LagramConfig.setDeletedLabelText("");
                    if (listView != null && listView.adapter != null) {
                        listView.adapter.update(true);
                    }
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .create());
    }
}
