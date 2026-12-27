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

public class LagramPrivacyActivity extends LagramUniversalSettingsFragment {

    private static final int ID_ALLOW_SCREENSHOTS = 20;
    private static final int ID_BYPASS_NO_FORWARDS = 21;

    @Override
    protected CharSequence getTitle() {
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

        // Anti-Restrictions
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
        boolean checkChanged = false;
        boolean newVal = false;
        switch (item.id) {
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
}
