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
    private static final int ID_PEARL_LAYOUT = 110;
    private static final int ID_DYNAMIC_WALLPAPER = 112;
    private boolean pearlChanged;
    private boolean previewSelectedLeft;
    private float previewProgress;
    private android.animation.ValueAnimator previewAnimator;
    private View pearlPreview;

    private void tunePearl(int intensity, int tint, int blur) {
        LagramConfig.setPearlAmbient(intensity, tint, blur);
        pearlChanged = true;
        if (pearlPreview != null) pearlPreview.invalidate();
        if (listView != null) {
            listView.invalidateViews();
            listView.invalidate();
        }
        if (simpleActionBar != null) simpleActionBar.invalidate();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (previewAnimator != null) {
            previewAnimator.cancel();
            previewAnimator = null;
            previewProgress = previewSelectedLeft ? 1f : 0f;
        }
        if (pearlChanged) {
            pearlChanged = false;
            LagramConfig.savePearlAmbient();
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
        }
    }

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
        if (subPage == SUB_HOME) {
            pearlPreview = new View(context) {
                private final android.graphics.RectF bounds = new android.graphics.RectF();
                private final android.graphics.Path path = new android.graphics.Path();
                private final float[] radii = new float[8];
                private final android.graphics.Paint fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                private final android.graphics.Paint label = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                private final android.graphics.Paint caption = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

                @Override
                protected void onDetachedFromWindow() {
                    if (previewAnimator != null) {
                        previewAnimator.cancel();
                        previewAnimator = null;
                        previewProgress = previewSelectedLeft ? 1f : 0f;
                    }
                    super.onDetachedFromWindow();
                }

                @Override
                protected void onDraw(android.graphics.Canvas canvas) {
                    boolean dark = getResourceProvider() != null ? getResourceProvider().isDark() : org.telegram.ui.ActionBar.Theme.isCurrentThemeDark();
                    int padH = org.telegram.messenger.AndroidUtilities.dp(14);
                    int capH = org.telegram.messenger.AndroidUtilities.dp(14);
                    int padB = org.telegram.messenger.AndroidUtilities.dp(10);
                    float topY = capH + org.telegram.messenger.AndroidUtilities.dp(4);
                    float botY = getHeight() - padB;
                    float half = getWidth() * .5f;
                    float gap = org.telegram.messenger.AndroidUtilities.dpf2(2f);
                    final boolean isM3 = LagramConfig.isMaterialExpressiveEnabled();
                    final boolean isPearl = LagramConfig.isPearlV4DefaultStyle();
                    final org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive m3 =
                            org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED;

                    caption.setTextAlign(android.graphics.Paint.Align.CENTER);
                    caption.setTextSize(org.telegram.messenger.AndroidUtilities.dpf2(10.5f));
                    caption.setTypeface(org.telegram.messenger.AndroidUtilities.bold());
                    caption.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(
                            dark ? android.graphics.Color.WHITE : android.graphics.Color.BLACK, 130));
                    canvas.drawText("VISTA PREVIA · TOCA PARA PROBAR", getWidth() * .5f,
                            org.telegram.messenger.AndroidUtilities.dp(11), caption);

                    label.setTextAlign(android.graphics.Paint.Align.CENTER);
                    label.setTextSize(org.telegram.messenger.AndroidUtilities.dpf2(13.5f));
                    label.setTypeface(org.telegram.messenger.AndroidUtilities.bold());
                    for (int i = 0; i < 2; i++) {
                        boolean left = i == 0;
                        float sel = Math.max(0f, Math.min(1f, left ? previewProgress : (1f - previewProgress)));
                        bounds.set(left ? padH : half + gap, topY, left ? half - gap : getWidth() - padH, botY);
                        final String text;
                        if (isPearl) {
                            label.setColor(org.telegram.ui.Components.blur3.drawable.PearlV4.SHARED.drawConnected(
                                    canvas, this, bounds, getResourceProvider(), dark, sel, 1f, left, !left,
                                    org.telegram.messenger.AndroidUtilities.dpf2(9)));
                            text = sel > 0.5f ? "Activa" : "Inactiva";
                        } else if (isM3) {
                            org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.fillConnectedGroupRadii(
                                    radii, bounds.height(), left, !left, sel, org.telegram.messenger.AndroidUtilities.dpf2(9));
                            path.rewind();
                            path.addRoundRect(bounds, radii, android.graphics.Path.Direction.CW);
                            fill.setColor(androidx.core.graphics.ColorUtils.blendARGB(
                                    m3.surfaceContainerHigh(dark), m3.primaryContainer(dark), sel));
                            canvas.drawPath(path, fill);
                            label.setColor(androidx.core.graphics.ColorUtils.blendARGB(
                                    m3.onSurface(dark), m3.onPrimaryContainer(dark), sel));
                            text = sel > 0.5f ? "Acento" : "Tonal";
                        } else {
                            final int activeFill = org.telegram.ui.ActionBar.Theme.getColor(
                                    org.telegram.ui.ActionBar.Theme.key_chats_actionBackground, getResourceProvider()) | 0xFF000000;
                            final int idleFill = LagramGraphite.surface(dark);
                            final int bgC = androidx.core.graphics.ColorUtils.blendARGB(idleFill, activeFill, sel);
                            fill.setColor(bgC);
                            final float rad = bounds.height() * 0.5f;
                            canvas.drawRoundRect(bounds, rad, rad, fill);
                            final int inkC = androidx.core.graphics.ColorUtils.calculateLuminance(bgC) < 0.179
                                    ? android.graphics.Color.WHITE : android.graphics.Color.BLACK;
                            label.setColor(inkC);
                            text = sel > 0.5f ? "Activa" : "Mate";
                        }
                        canvas.drawText(text, bounds.centerX(),
                                bounds.centerY() - (label.ascent() + label.descent()) * .5f, label);
                    }
                }
            };
            previewProgress = previewSelectedLeft ? 1f : 0f;
            pearlPreview.setClickable(true);
            pearlPreview.setOnClickListener(v -> {
                previewSelectedLeft = !previewSelectedLeft;
                org.telegram.messenger.AndroidUtilities.vibrate(v);
                if (previewAnimator != null) {
                    previewAnimator.cancel();
                }
                final float target = previewSelectedLeft ? 1f : 0f;
                previewAnimator = android.animation.ValueAnimator.ofFloat(previewProgress, target);
                previewAnimator.setDuration(org.telegram.ui.Components.blur3.drawable.LagramMotion.MICRO_DURATION_MS);
                previewAnimator.setInterpolator(org.telegram.ui.Components.blur3.drawable.LagramMotion.controlSpring());
                previewAnimator.addUpdateListener(a -> {
                    previewProgress = (float) a.getAnimatedValue();
                    v.invalidate();
                });
                previewAnimator.start();
            });
        }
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
            final int activeStyleIdx = LagramConfig.isMaterialExpressiveEnabled() ? 1
                    : (LagramConfig.isPearlV4DefaultStyle() ? 0 : 2);
            final String modeHeader = activeStyleIdx == 0 ? "Lagram Next · PearlV4 Ambient"
                    : (activeStyleIdx == 1 ? "Lagram Next · Material 3 Expressive"
                    : "Lagram Next · Oficial · Mate");
            items.add(UItem.asHeader(modeHeader));
            items.add(LagramSettingsComponents.SegmentedPillCell.Factory.of(
                    111,
                    "Estilo visual",
                    new String[]{"PearlV4", "M3E", "Oficial"},
                    activeStyleIdx,
                    which -> {
                        final int liveIdx = LagramConfig.isMaterialExpressiveEnabled() ? 1
                                : (LagramConfig.isPearlV4DefaultStyle() ? 0 : 2);
                        if (which == liveIdx) return;
                        if (pearlChanged) {
                            pearlChanged = false;
                            LagramConfig.savePearlAmbient();
                        }
                        if (which == 0) {
                            LagramConfig.setPearlV4StyleEnabled(true);
                        } else if (which == 1) {
                            LagramConfig.setMaterialExpressiveStyleEnabled(true);
                        } else if (LagramConfig.isPearlV4DefaultStyle()) {
                            LagramConfig.setPearlV4StyleEnabled(false);
                        } else {
                            LagramConfig.setMaterialExpressiveStyleEnabled(false);
                        }
                        org.telegram.ui.Components.blur3.drawable.PearlV4.clearCache();
                        applyLagramBackdrop();
                        if (pearlPreview != null) pearlPreview.invalidate();
                        if (listView != null && listView.adapter != null) listView.adapter.update(true);
                        if (listView != null) {
                            listView.invalidateViews();
                            listView.invalidate();
                        }
                        if (simpleActionBar != null) simpleActionBar.invalidate();
                        refreshLivePreviews();
                        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
                    }
            ));
            if (pearlPreview != null) items.add(UItem.asCustom(pearlPreview, 74));
            if (activeStyleIdx == 0) {
                items.add(LagramSettingsComponents.InlineSliderCell.Factory.of(
                        107, "Intensidad ambiental", 0, 100, LagramConfig.pearlIntensity, 65, "%",
                        v -> tunePearl(v, LagramConfig.pearlTint, LagramConfig.pearlBlur)));
                items.add(LagramSettingsComponents.InlineSliderCell.Factory.of(
                        108, "Tinte del tema", 0, 100, LagramConfig.pearlTint, 35, "%",
                        v -> tunePearl(LagramConfig.pearlIntensity, v, LagramConfig.pearlBlur)));
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    items.add(LagramSettingsComponents.InlineSliderCell.Factory.of(
                            109, "Desenfoque del fondo", 0, 100, LagramConfig.pearlBlur, 53, "%",
                            v -> tunePearl(LagramConfig.pearlIntensity, LagramConfig.pearlTint, v)));
                }
            }
            if ((activeStyleIdx == 0 || activeStyleIdx == 1) && android.os.Build.VERSION.SDK_INT >= 31) {
                items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                        ID_DYNAMIC_WALLPAPER,
                        R.drawable.msg_theme,
                        "Color dinámico del fondo (Monet)",
                        "Fusiona el acento del fondo de pantalla con el estilo activo",
                        LagramConfig.isM3eDynamicWallpaperColorEnabled()
                ));
            }
            items.add(UItem.asShadow(activeStyleIdx == 0
                    ? "PearlV4 fusionado con elevación tonal y luz ambiental adaptable al acento."
                    : (activeStyleIdx == 1
                        ? "Superficies tonales Material 3 Expressive sin bordes ni desenfoque, adaptadas al acento."
                        : "Controles planos mate sin bordes, cristal ni desenfoque.")));

            items.add(UItem.asHeader("Interfaz principal"));
            items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                    ID_PEARL_LAYOUT, R.drawable.msg_list, LocaleController.getString(R.string.LagramPearlLayoutTitle),
                    LocaleController.getString(R.string.LagramPearlLayoutSummary),
                    null));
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
                    activeStyleIdx == 0 ? "Vista previa real, cápsulas PearlV4 Ambient, contadores y formato"
                            : (activeStyleIdx == 1 ? "Vista previa real, cápsulas Material 3 Expressive, contadores y formato"
                            : "Vista previa real, cápsulas Oficial · Mate, contadores y formato"),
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
            case ID_DYNAMIC_WALLPAPER:
                LagramConfig.setM3eDynamicWallpaperColor(!LagramConfig.isM3eDynamicWallpaperColorEnabled());
                org.telegram.ui.Components.blur3.drawable.PearlV4.clearCache();
                if (pearlPreview != null) pearlPreview.invalidate();
                if (listView != null && listView.adapter != null) listView.adapter.update(true);
                if (listView != null) {
                    listView.invalidateViews();
                    listView.invalidate();
                }
                if (simpleActionBar != null) simpleActionBar.invalidate();
                refreshLivePreviews();
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
                return;
            case ID_PEARL_LAYOUT:
                LagramConfig.applyPearlReferenceLayout();
                NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.callTabsVisibleToggled);
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
                if (listView != null && listView.adapter != null) listView.adapter.update(true);
                return;
            case ID_NAV_HOME_MOSAIC:
                presentFragment(new LagramHomeMosaicActivity());
                return;
        }

        boolean checkChanged = false;
        boolean newVal = false;
        switch (item.id) {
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
