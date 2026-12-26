package org.telegram.ui.lagram;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

public class LagramAppearanceActivity extends LagramUniversalSettingsFragment {

    public static final int SUB_HOME = 0;
    public static final int SUB_FOLDERS = 2;
    public static final int SUB_CLEAN_UI = 3;
    public static final int SUB_INTERFACE_DETAILS = 4;
    public static final int SUB_BOTTOM_BAR = 5;

    private final int subPage;

    private static final int ID_NAV_BUBBLES = 100;
    private static final int ID_NAV_FOLDERS = 101;
    private static final int ID_NAV_CLEAN_UI = 102;
    private static final int ID_NAV_DETAILS = 103;
    private static final int ID_NAV_BOTTOM_BAR = 104;
    private static final int ID_NAV_CHAT_HEADER = 105;
    private static final int ID_NAV_HOME_MOSAIC = 106;
    private static final int ID_M3E_STYLE = 107;
    private static final int ID_M3E_DYNAMIC_COLOR = 108;
    private static final int ID_WAVY_LOADING_ENABLED = 109;
    private static final int ID_WAVY_LOADING_DOWNLOADS = 110;
    private static final int ID_WAVY_MUSIC_SEEK_BAR = 111;
    private static final int ID_WAVY_LOADING_EXTENDED = 112;

    private static final int ID_TABS_PRESET = 60;
    private static final int ID_TABS_SHOW_LABELS = 61;
    private static final int ID_TABS_SHOW_BADGE = 62;
    private static final int ID_TABS_SHOW_FADE = 63;
    private static final int ID_TABS_WIDTH_MODE = 64;
    private static final int ID_TABS_CONTACTS = 65;
    private static final int ID_TABS_CALLS = 66;
    private static final int ID_TABS_SETTINGS = 67;
    private static final int ID_TABS_PROFILE = 68;
    private static final int ID_TABS_SAVED = 69;
    private static final int ID_TABS_LAGRAM = 70;

    private static final int ID_IOS27_BOTTOM_BAR = 9;
    private static final int ID_AMOLED_BACKDROP = 10;
    private static final int ID_ANIM_SPEED = 11;
    private static final int ID_SYSTEM_FONTS = 12;

    private static final int ID_PREVIEW_FOLDERS = 20;
    private static final int ID_FOLDER_TABS_STYLE = 21;
    private static final int ID_FOLDER_COUNTERS = 22;
    private static final int ID_HIDE_ALL_CHATS = 23;
    private static final int ID_REMEMBER_LAST_FOLDER = 24;

    private static final int ID_HIDE_STORIES = 30;
    private static final int ID_HIDE_STORIES_PROFILE = 31;
    private static final int ID_HIDE_STORY_POSTING = 32;
    private static final int ID_HIDE_PHONE_NUMBER = 33;
    private static final int ID_HIDE_TELEGRAM_BLOAT = 34;

    private static final int ID_SHOW_SECONDS = 40;
    private static final int ID_SHOW_ID_DC = 41;
    private static final int ID_ID_BOT_API = 42;

    public LagramAppearanceActivity() {
        this(SUB_HOME);
    }

    public LagramAppearanceActivity(int subPage) {
        super();
        this.subPage = subPage;
    }

    @Override
    protected CharSequence getTitle() {
        switch (subPage) {
            case SUB_FOLDERS:
                return LocaleController.getString(R.string.LagramFoldersHeader);
            case SUB_CLEAN_UI:
                return LocaleController.getString(R.string.LagramUiVisibilityHeader);
            case SUB_INTERFACE_DETAILS:
                return LocaleController.getString(R.string.LagramDetailsHeader);
            case SUB_BOTTOM_BAR:
                return "Barra inferior principal";
            case SUB_HOME:
            default:
                return LocaleController.getString(R.string.LagramCategoryAppearance);
        }
    }

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();
        View view = super.createView(context);
        listView.setSegmentedSections();
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
        refreshLivePreviews();
    }

    private void refreshLivePreviews() {
        if (listView == null) {
            return;
        }
        for (int i = 0, count = listView.getChildCount(); i < count; i++) {
            View child = listView.getChildAt(i);
            if (child instanceof LagramSettingsComponents.RealChatMessagesPreviewCell) {
                ((LagramSettingsComponents.RealChatMessagesPreviewCell) child).refreshPreview();
            } else if (child instanceof LagramSettingsComponents.RealFolderTabsPreviewCell) {
                ((LagramSettingsComponents.RealFolderTabsPreviewCell) child).rebuildTabs();
            }
        }
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        LagramConfig.ensureLoaded();

        if (subPage == SUB_HOME) {
            items.add(UItem.asHeader("Material 3 Expressive"));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_M3E_STYLE, R.drawable.msg_theme,
                    "Estilo Material 3 Expressive",
                    LocaleController.getString(R.string.LagramPearlV4StyleSummary),
                    LagramConfig.materialExpressiveStyleEnabled
            ));
            if (LagramConfig.materialExpressiveStyleEnabled && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                        ID_M3E_DYNAMIC_COLOR, R.drawable.msg_palette,
                        "Color dinámico Monet del sistema",
                        "Usa los tonos del fondo de pantalla (Android 12+)",
                        LagramConfig.m3eDynamicWallpaperColor
                ));
            }
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_WAVY_LOADING_ENABLED, R.drawable.msg_media,
                    LocaleController.getString(R.string.LagramWavyLoadingTitle),
                    LocaleController.getString(R.string.LagramWavyLoadingSummary),
                    LagramConfig.wavyLoadingEnabled
            ));
            if (LagramConfig.wavyLoadingEnabled) {
                items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                        ID_WAVY_LOADING_DOWNLOADS, R.drawable.msg_download,
                        LocaleController.getString(R.string.LagramWavyDownloadsTitle),
                        LocaleController.getString(R.string.LagramWavyDownloadsSummary),
                        LagramConfig.wavyLoadingDownloads
                ));
                items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                        ID_WAVY_MUSIC_SEEK_BAR, R.drawable.msg_tone_on,
                        LocaleController.getString(R.string.LagramWavyMusicSeekBarTitle),
                        LocaleController.getString(R.string.LagramWavyMusicSeekBarSummary),
                        LagramConfig.wavyMusicSeekBar
                ));
                items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                        ID_WAVY_LOADING_EXTENDED, R.drawable.msg_photo_blur,
                        LocaleController.getString(R.string.LagramWavyExtendedTitle),
                        LocaleController.getString(R.string.LagramWavyExtendedSummary),
                        LagramConfig.wavyLoadingExtended
                ));
            }
            items.add(UItem.asShadow(null));

            items.add(UItem.asHeader("Interfaz principal"));
            items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                    ID_NAV_HOME_MOSAIC, R.drawable.msg_list,
                    LocaleController.getString(R.string.LagramHomeMosaicTitle),
                    LocaleController.getString(R.string.LagramHomeMosaicSummary),
                    LagramConfig.homeChatMosaicEnabled ? "Activado" : null
            ));
            items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                    ID_NAV_CHAT_HEADER, R.drawable.msg_discussion,
                    LocaleController.getString(R.string.LagramChatHeaderTitle),
                    LocaleController.getString(R.string.LagramChatHeaderSummary),
                    LocaleController.getString(LagramConfig.chatHeaderStyle == 1 ? R.string.LagramChatHeaderSeparated : R.string.LagramChatHeaderClassic)));
            items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                    ID_NAV_FOLDERS,
                    R.drawable.msg_folders,
                    "Carpetas superiores",
                    "Vista previa real, cápsulas Material 3 Expressive, contadores y formato",
                    LagramConfig.folderTabsStyle == LagramConfig.FOLDER_TABS_ICON_ONLY ? "Iconos"
                            : (LagramConfig.folderTabsCompact ? "Compacta" : "Estándar")
            ));
            items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                    ID_NAV_BOTTOM_BAR,
                    R.drawable.msg_list,
                    "Barra inferior",
                    "Vista previa real, píldora de selección y pestañas",
                    LagramConfig.getMainTabsVisibleCount() + " pestañas"
            ));
            items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                    ID_NAV_CLEAN_UI,
                    R.drawable.msg_menu_stories,
                    "Interfaz limpia",
                    "Ocultar historias, teléfono y elementos promocionales",
                    null
            ));
            items.add(UItem.asShadow(null));

            items.add(UItem.asHeader("Chats y estilo visual"));
            items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                    ID_NAV_BUBBLES, R.drawable.msg_theme,
                    "Burbujas de chat",
                    "Vista previa real, radio, colas e indicador de lectura",
                    null
            ));
            items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                    ID_NAV_DETAILS,
                    R.drawable.msg_info,
                    "Animaciones y detalles",
                    "Fondo AMOLED, segundos en hora, ID/DC y velocidad",
                    null
            ));
            items.add(UItem.asShadow(null));
            return;
        }

        if (subPage == SUB_BOTTOM_BAR) {
            items.add(UItem.asHeader("Presets rápidos"));
            int activePreset = LagramConfig.MAIN_TABS_PRESET_CLASSIC;
            if (!LagramConfig.mainTabsShowLabels) {
                activePreset = LagramConfig.MAIN_TABS_PRESET_ICONS_ONLY;
            } else if (LagramConfig.mainTabsShowSaved && LagramConfig.mainTabsShowCalls) {
                activePreset = LagramConfig.MAIN_TABS_PRESET_FULL;
            } else if (!LagramConfig.mainTabsShowContacts && LagramConfig.mainTabsWidthMode == LagramConfig.MAIN_TABS_WIDTH_COMPACT) {
                activePreset = LagramConfig.MAIN_TABS_PRESET_MINIMAL;
            }
            items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                    ID_TABS_PRESET,
                    "Estilo de barra",
                    new String[]{"Clásico", "Minimal", "Íconos", "Full"},
                    activePreset,
                    which -> {
                        LagramConfig.applyMainTabsPreset(which);
                        if (listView != null && listView.adapter != null) {
                            listView.adapter.update(true);
                        }
                    }
            ));
            items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                    ID_TABS_WIDTH_MODE,
                    "Ancho de la cápsula",
                    new String[]{"Auto", "Compacta", "Ancha"},
                    LagramConfig.mainTabsWidthMode,
                    LagramConfig::setMainTabsWidthMode
            ));
            items.add(UItem.asShadow(null));

            items.add(UItem.asHeader("Estilo visual"));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_TABS_SHOW_LABELS,
                    R.drawable.msg_edit,
                    "Mostrar etiquetas de texto",
                    "Desactívalo para una barra minimalista de solo íconos centrados",
                    LagramConfig.mainTabsShowLabels
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_TABS_SHOW_BADGE,
                    R.drawable.msg_notifications,
                    "Mostrar contador de no leídos",
                    "Muestra el globo numérico de chats pendientes en la pestaña Chats",
                    LagramConfig.mainTabsShowBadge
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_TABS_SHOW_FADE,
                    R.drawable.msg_photo_blur,
                    "Degradado inferior detrás de la barra",
                    "Suaviza el borde inferior de la lista debajo de la cápsula flotante",
                    LagramConfig.mainTabsShowBottomFade
            ));
            items.add(UItem.asShadow(null));

            items.add(UItem.asHeader("Pestañas visibles (chats siempre activo)"));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_TABS_CONTACTS,
                    R.drawable.msg_contacts,
                    "Contactos",
                    "Mostrar pestaña de contactos en la barra inferior",
                    LagramConfig.mainTabsShowContacts
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_TABS_CALLS,
                    R.drawable.msg_calls,
                    "Llamadas",
                    "Mostrar pestaña de llamadas recientes",
                    LagramConfig.mainTabsShowCalls
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_TABS_SETTINGS,
                    R.drawable.msg_settings_old,
                    "Ajustes",
                    "Mostrar acceso directo a los ajustes principales",
                    LagramConfig.mainTabsShowSettings
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_TABS_PROFILE,
                    R.drawable.msg_openprofile,
                    "Perfil",
                    "Mostrar tu avatar y perfil en la barra inferior",
                    LagramConfig.mainTabsShowProfile
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_TABS_SAVED,
                    R.drawable.msg_saved,
                    "Mensajes Guardados",
                    "Acceso directo en un toque a tus Mensajes Guardados",
                    LagramConfig.mainTabsShowSaved
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_TABS_LAGRAM,
                    R.drawable.msg_theme,
                    "Ajustes de Lagram",
                    "Acceso directo en un toque al panel de Lagram",
                    LagramConfig.mainTabsShowLagram
            ));
            items.add(UItem.asShadow(null));
            return;
        }

        if (subPage == SUB_FOLDERS) {
            items.add(UItem.asHeader(LocaleController.getString(R.string.LagramFoldersHeader)));
            items.add(LagramSettingsComponents.RealFolderTabsPreviewCell.Factory.of(ID_PREVIEW_FOLDERS));
            items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                    ID_FOLDER_TABS_STYLE,
                    LocaleController.getString(R.string.LagramFolderTabsStyle),
                    new String[]{
                            LocaleController.getString(R.string.LagramFolderTabsIconText),
                            LocaleController.getString(R.string.LagramFolderTabsIconOnly),
                            LocaleController.getString(R.string.LagramFolderTabsTextOnly)
                    },
                    LagramConfig.folderTabsStyle,
                    which -> {
                        LagramConfig.setFolderTabsStyle(which);
                        refreshLivePreviews();
                        getNotificationCenter().postNotificationName(NotificationCenter.dialogFiltersUpdated);
                    }
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_FOLDER_COUNTERS,
                    R.drawable.msg_notifications,
                    LocaleController.getString(R.string.LagramShowFolderCounters),
                    "Mostrar burbujas con el número de chats sin leer en cada carpeta",
                    LagramConfig.showFolderCounters
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_HIDE_ALL_CHATS,
                    R.drawable.msg_folders,
                    LocaleController.getString(R.string.LagramHideAllChats),
                    "Ocultar la pestaña 'Todos' cuando tienes carpetas personalizadas",
                    LagramConfig.hideAllChatsFolder
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_REMEMBER_LAST_FOLDER,
                    R.drawable.msg_pin,
                    LocaleController.getString(R.string.LagramRememberLastFolder),
                    "Abrir Lagram en la última carpeta usada",
                    LagramConfig.rememberLastFolder
            ));
            items.add(UItem.asShadow(null));
            return;
        }

        if (subPage == SUB_CLEAN_UI) {
            items.add(UItem.asHeader(LocaleController.getString(R.string.LagramUiVisibilityHeader)));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_HIDE_STORIES,
                    R.drawable.msg_menu_stories,
                    LocaleController.getString(R.string.LagramHideStories),
                    "Ocultar la barra superior de historias en la lista de chats",
                    LagramConfig.hideStories
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_HIDE_STORIES_PROFILE,
                    R.drawable.msg_openprofile,
                    LocaleController.getString(R.string.LagramHideStoriesProfile),
                    "Desactivar el aro de historias en avatares de perfiles",
                    LagramConfig.hideStoriesInProfile
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_HIDE_STORY_POSTING,
                    R.drawable.msg_camera,
                    LocaleController.getString(R.string.LagramHideStoryPosting),
                    "Ocultar el botón flotante de cámara para publicar historias",
                    LagramConfig.hideStoryPosting
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_HIDE_PHONE_NUMBER,
                    R.drawable.msg_calls,
                    LocaleController.getString(R.string.LagramHidePhoneNumber),
                    "Ocultar tu número telefónico en ajustes y menú lateral",
                    LagramConfig.hidePhoneNumber
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_HIDE_TELEGRAM_BLOAT,
                    R.drawable.msg_clear,
                    LocaleController.getString(R.string.LagramHideTelegramBloat),
                    "Ocultar secciones promocionales de Estrellas, Regalos y Negocios",
                    LagramConfig.hideTelegramBloat
            ));
            items.add(UItem.asShadow(null));
            return;
        }

        if (subPage == SUB_INTERFACE_DETAILS) {
            items.add(UItem.asHeader(LocaleController.getString(R.string.LagramDetailsHeader)));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_AMOLED_BACKDROP,
                    R.drawable.msg_theme,
                    LocaleController.getString(R.string.LagramAmoledSettings),
                    "Usar negro puro (#000000) detrás de las tarjetas en modo oscuro",
                    LagramConfig.amoledSettingsBackdrop
            ));
            items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                    ID_ANIM_SPEED,
                    LocaleController.getString(R.string.LagramAnimationSpeed),
                    new String[]{
                            LocaleController.getString(R.string.LagramAnimNormal),
                            LocaleController.getString(R.string.LagramAnimFast),
                            LocaleController.getString(R.string.LagramAnimInstant)
                    },
                    LagramConfig.animationSpeed,
                    LagramConfig::setAnimationSpeed
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_SYSTEM_FONTS,
                    R.drawable.msg_photo_text2,
                    LocaleController.getString(R.string.LagramUseSystemFonts),
                    "Usar la tipografía nativa del sistema Android en toda la app",
                    LagramConfig.useSystemFonts
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_SHOW_SECONDS,
                    R.drawable.msg_recent,
                    LocaleController.getString(R.string.LagramShowSeconds),
                    "Formato HH:mm:ss en las marcas de hora de los mensajes",
                    LagramConfig.showSecondsInTime
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_SHOW_ID_DC,
                    R.drawable.msg_info,
                    LocaleController.getString(R.string.LagramShowIdAndDc),
                    "Mostrar ID de usuario/canal y Datacenter (DC) en perfiles",
                    LagramConfig.showIdAndDc
            ));
            items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                    ID_ID_BOT_API,
                    R.drawable.msg_bot,
                    LocaleController.getString(R.string.LagramIdFormatBotApi),
                    "Añadir prefijo -100 a los IDs de supergrupos y canales",
                    LagramConfig.idFormatBotApi
            ));
            items.add(UItem.asShadow(null));
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ID_NAV_CHAT_HEADER:
                presentFragment(new LagramChatHeaderActivity());
                return;
            case ID_NAV_BUBBLES:
                presentFragment(new LagramBubblesActivity());
                return;
            case ID_NAV_FOLDERS:
                presentFragment(new LagramFolderBarActivity());
                return;
            case ID_NAV_CLEAN_UI:
                presentFragment(new LagramAppearanceActivity(SUB_CLEAN_UI));
                return;
            case ID_NAV_DETAILS:
                presentFragment(new LagramAppearanceActivity(SUB_INTERFACE_DETAILS));
                return;
            case ID_NAV_BOTTOM_BAR:
                presentFragment(new LagramBottomBarActivity());
                return;
            case ID_NAV_HOME_MOSAIC:
                presentFragment(new LagramHomeMosaicActivity());
                return;
        }

        boolean checkChanged = false;
        boolean newVal = false;
        switch (item.id) {
            case ID_M3E_STYLE:
                newVal = !LagramConfig.materialExpressiveStyleEnabled;
                LagramConfig.setMaterialExpressiveStyleEnabled(newVal);
                LagramHomeMosaicDecoration.invalidateColorCache();
                NotificationCenter.getGlobalInstance().postNotificationName(
                        NotificationCenter.didSetNewTheme,
                        org.telegram.ui.ActionBar.Theme.isCurrentThemeDark(),
                        true
                );
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
                if (listView != null) {
                    if (listView.adapter != null) {
                        listView.adapter.update(true);
                    }
                    listView.invalidate();
                }
                refreshLivePreviews();
                checkChanged = true;
                break;
            case ID_M3E_DYNAMIC_COLOR:
                newVal = !LagramConfig.m3eDynamicWallpaperColor;
                LagramConfig.setM3eDynamicWallpaperColor(newVal);
                LagramHomeMosaicDecoration.invalidateColorCache();
                NotificationCenter.getGlobalInstance().postNotificationName(
                        NotificationCenter.didSetNewTheme,
                        org.telegram.ui.ActionBar.Theme.isCurrentThemeDark(),
                        true
                );
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
                if (listView != null) {
                    if (listView.adapter != null) {
                        listView.adapter.update(true);
                    }
                    listView.invalidate();
                }
                refreshLivePreviews();
                checkChanged = true;
                break;
            case ID_WAVY_LOADING_ENABLED:
                newVal = !LagramConfig.wavyLoadingEnabled;
                LagramConfig.setWavyLoadingEnabled(newVal);
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
                if (listView != null) {
                    if (listView.adapter != null) {
                        listView.adapter.update(true);
                    }
                    listView.invalidate();
                }
                checkChanged = true;
                break;
            case ID_WAVY_LOADING_DOWNLOADS:
                newVal = !LagramConfig.wavyLoadingDownloads;
                LagramConfig.setWavyLoadingDownloads(newVal);
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
                checkChanged = true;
                break;
            case ID_WAVY_MUSIC_SEEK_BAR:
                newVal = !LagramConfig.wavyMusicSeekBar;
                LagramConfig.setWavyMusicSeekBar(newVal);
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
                checkChanged = true;
                break;
            case ID_WAVY_LOADING_EXTENDED:
                newVal = !LagramConfig.wavyLoadingExtended;
                LagramConfig.setWavyLoadingExtended(newVal);
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
                checkChanged = true;
                break;
            case ID_TABS_SHOW_LABELS:
                newVal = LagramConfig.toggleMainTabsShowLabels();
                checkChanged = true;
                break;
            case ID_TABS_SHOW_BADGE:
                newVal = LagramConfig.toggleMainTabsShowBadge();
                checkChanged = true;
                break;
            case ID_TABS_SHOW_FADE:
                newVal = LagramConfig.toggleMainTabsShowBottomFade();
                checkChanged = true;
                break;
            case ID_TABS_CONTACTS:
                newVal = LagramConfig.toggleMainTabsShowContacts();
                checkChanged = true;
                break;
            case ID_TABS_CALLS:
                newVal = LagramConfig.toggleMainTabsShowCalls();
                checkChanged = true;
                break;
            case ID_TABS_SETTINGS:
                newVal = LagramConfig.toggleMainTabsShowSettings();
                checkChanged = true;
                break;
            case ID_TABS_PROFILE:
                newVal = LagramConfig.toggleMainTabsShowProfile();
                checkChanged = true;
                break;
            case ID_TABS_SAVED:
                newVal = LagramConfig.toggleMainTabsShowSaved();
                checkChanged = true;
                break;
            case ID_TABS_LAGRAM:
                newVal = LagramConfig.toggleMainTabsShowLagram();
                checkChanged = true;
                break;
            case ID_IOS27_BOTTOM_BAR:
                newVal = LagramConfig.toggleIos27BottomBar();
                checkChanged = true;
                break;
            case ID_AMOLED_BACKDROP:
                newVal = LagramConfig.toggleAmoledSettingsBackdrop();
                checkChanged = true;
                applyLagramBackdrop();
                if (listView != null) listView.invalidate();
                break;
            case ID_SYSTEM_FONTS:
                newVal = LagramConfig.toggleUseSystemFonts();
                checkChanged = true;
                break;
            case ID_FOLDER_COUNTERS:
                newVal = LagramConfig.toggleShowFolderCounters();
                checkChanged = true;
                refreshLivePreviews();
                getNotificationCenter().postNotificationName(NotificationCenter.dialogFiltersUpdated);
                break;
            case ID_HIDE_ALL_CHATS:
                newVal = LagramConfig.toggleHideAllChatsFolder();
                checkChanged = true;
                refreshLivePreviews();
                getNotificationCenter().postNotificationName(NotificationCenter.dialogFiltersUpdated);
                break;
            case ID_REMEMBER_LAST_FOLDER:
                newVal = LagramConfig.toggleRememberLastFolder();
                checkChanged = true;
                break;
            case ID_HIDE_STORIES:
                newVal = LagramConfig.toggleHideStories();
                checkChanged = true;
                getNotificationCenter().postNotificationName(NotificationCenter.storiesEnabledUpdate);
                break;
            case ID_HIDE_STORIES_PROFILE:
                newVal = LagramConfig.toggleHideStoriesInProfile();
                checkChanged = true;
                break;
            case ID_HIDE_STORY_POSTING:
                newVal = LagramConfig.toggleHideStoryPosting();
                checkChanged = true;
                getNotificationCenter().postNotificationName(NotificationCenter.storiesEnabledUpdate);
                break;
            case ID_HIDE_PHONE_NUMBER:
                newVal = LagramConfig.toggleHidePhoneNumber();
                checkChanged = true;
                getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces, 0);
                break;
            case ID_HIDE_TELEGRAM_BLOAT:
                newVal = LagramConfig.toggleHideTelegramBloat();
                checkChanged = true;
                break;
            case ID_SHOW_SECONDS:
                newVal = LagramConfig.toggleShowSecondsInTime();
                checkChanged = true;
                break;
            case ID_SHOW_ID_DC:
                newVal = LagramConfig.toggleShowIdAndDc();
                checkChanged = true;
                break;
            case ID_ID_BOT_API:
                newVal = LagramConfig.toggleIdFormatBotApi();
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
}
