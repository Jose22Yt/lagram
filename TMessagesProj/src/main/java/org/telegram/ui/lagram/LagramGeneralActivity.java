package org.telegram.ui.lagram;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

public class LagramGeneralActivity extends LagramUniversalSettingsFragment {

    private static final int ID_PERF_CLASS = 2;
    private static final int ID_HAPTICS_LEVEL = 3;

    private static final int ID_SHOW_JOIN_DATE = 10;
    private static final int ID_OPEN_ARCHIVE_PULL = 11;

    private static final int ID_DISABLE_SPONSORED = 20;
    private static final int ID_HIDE_SIMILAR_CHANNELS = 21;
    private static final int ID_DIAGNOSTICS_LOGS = 30;

    @Override
    protected CharSequence getTitle() {
        return LocaleController.getString(R.string.LagramCategoryGeneral);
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
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        LagramConfig.ensureLoaded();

        // Section 1: Performance & Haptics with Segmented Pill Selectors
        items.add(UItem.asHeader(LocaleController.getString(R.string.LagramPerformanceHeader)));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_PERF_CLASS,
                R.drawable.msg_speed,
                LocaleController.getString(R.string.LagramForcePerfClass),
                new String[]{
                        LocaleController.getString(R.string.LagramPerfAuto),
                        LocaleController.getString(R.string.LagramPerfLow),
                        LocaleController.getString(R.string.LagramPerfAverage),
                        LocaleController.getString(R.string.LagramPerfHigh)
                },
                LagramConfig.forcePerformanceClass + 1,
                which -> LagramConfig.setForcePerformanceClass(which - 1)
        ));
        items.add(LagramSettingsComponents.CompactDropdownCell.Factory.of(
                ID_HAPTICS_LEVEL,
                R.drawable.msg_notifications,
                LocaleController.getString(R.string.LagramHapticsLevel),
                new String[]{
                        LocaleController.getString(R.string.LagramHapticsOff),
                        LocaleController.getString(R.string.LagramHapticsSoft),
                        LocaleController.getString(R.string.LagramHapticsNormal),
                        LocaleController.getString(R.string.LagramHapticsStrong)
                },
                LagramConfig.hapticsLevel,
                LagramConfig::setHapticsLevel
        ));
        items.add(UItem.asShadow(null));

        // Section 2: Profile & Chat List Behavior
        items.add(UItem.asHeader(LocaleController.getString(R.string.LagramBehaviorHeader)));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_SHOW_JOIN_DATE,
                R.drawable.msg_calendar2,
                LocaleController.getString(R.string.LagramShowJoinDate),
                "Mostrar fecha de ingreso en perfiles de grupos y canales",
                LagramConfig.showJoinDate
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_OPEN_ARCHIVE_PULL,
                R.drawable.msg_archive,
                LocaleController.getString(R.string.LagramOpenArchiveOnPull),
                "Entrar directamente a Chats Archivados al deslizar hacia abajo",
                LagramConfig.openArchiveOnPull
        ));
        items.add(UItem.asShadow(null));

        // Section 3: Anti-Bloat & Sponsored Cleanup
        items.add(UItem.asHeader(LocaleController.getString(R.string.LagramAntiBloatHeader)));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_DISABLE_SPONSORED,
                R.drawable.msg_clear,
                LocaleController.getString(R.string.LagramDisableSponsored),
                "Bloquear anuncios y mensajes patrocinados en canales y bots",
                LagramConfig.disableSponsoredMessages
        ));
        items.add(LagramSettingsComponents.IconSwitchCell.Factory.of(
                ID_HIDE_SIMILAR_CHANNELS,
                R.drawable.msg_channel,
                LocaleController.getString(R.string.LagramHideSimilarChannels),
                "Ocultar sugerencias de canales similares al unirte",
                LagramConfig.hideSimilarChannels
        ));
        items.add(UItem.asShadow(null));

        // Section 4: Crash & Diagnostics Logs
        items.add(UItem.asHeader(LocaleController.getString(R.string.LagramDiagnosticsHeader)));
        items.add(LagramSettingsComponents.SubCategoryCardCell.Factory.of(
                ID_DIAGNOSTICS_LOGS,
                R.drawable.msg_log,
                LocaleController.getString(R.string.LagramDiagnosticsTitle),
                LocaleController.getString(R.string.LagramDiagnosticsSubtitle),
                LocaleController.getString(R.string.LagramDiagnosticsAction)
        ));
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        boolean checkChanged = false;
        boolean newVal = false;
        switch (item.id) {
            case ID_SHOW_JOIN_DATE:
                newVal = LagramConfig.toggleShowJoinDate();
                checkChanged = true;
                break;
            case ID_OPEN_ARCHIVE_PULL:
                newVal = LagramConfig.toggleOpenArchiveOnPull();
                checkChanged = true;
                break;
            case ID_DISABLE_SPONSORED:
                newVal = LagramConfig.toggleDisableSponsoredMessages();
                checkChanged = true;
                break;
            case ID_HIDE_SIMILAR_CHANNELS:
                newVal = LagramConfig.toggleHideSimilarChannels();
                checkChanged = true;
                break;
            case ID_DIAGNOSTICS_LOGS:
                org.telegram.messenger.LagramCrashReporter.openDiagnosticsViewer(getParentActivity());
                return;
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
