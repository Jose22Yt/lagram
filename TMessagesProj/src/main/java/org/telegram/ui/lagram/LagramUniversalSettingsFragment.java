package org.telegram.ui.lagram;

import android.content.Context;
import android.view.View;

import androidx.annotation.Nullable;

import org.telegram.messenger.LagramConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UniversalFragment;

/**
 * Base fragment for all Lagram settings screens (root & sub-screens).
 * Uses the native iOS 27 Liquid Glass {@link org.telegram.ui.ActionBar.SimpleActionBar}:
 * - Left: circular Liquid Glass back orb backed by the real AGSL LiquidGlassEffect.
 * - Center: clean horizontally centered dynamic title (no pill behind title).
 * - Right: optional circular Liquid Glass search orb that morphs into a search pill.
 * - Edge-to-edge scrolling under a progressive blur fade synchronized with AMOLED/theme backdrop.
 */
public abstract class LagramUniversalSettingsFragment extends UniversalFragment {

    private int lastAppliedBackdropColor;
    private boolean hasAppliedBackdrop;

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Nullable
    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    @Override
    protected int getSimpleGlassBackgroundColor() {
        LagramConfig.ensureLoaded();
        if (LagramConfig.amoledSettingsBackdrop && Theme.isCurrentThemeDark()) {
            return 0xFF000000;
        }
        return LagramGraphite.enabled() ? LagramGraphite.backdrop() : super.getSimpleGlassBackgroundColor();
    }

    protected void applyLagramBackdrop() {
        if (fragmentView == null || listView == null) {
            return;
        }
        final int bg = getSimpleGlassBackgroundColor();
        if (hasAppliedBackdrop && bg == lastAppliedBackdropColor) {
            return;
        }
        hasAppliedBackdrop = true;
        lastAppliedBackdropColor = bg;
        fragmentView.setBackgroundColor(bg);
        listView.setBackgroundColor(bg);
        if (glassEngine != null) {
            glassEngine.invalidateThemedColors();
        }
    }

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();
        setHasOwnBackground(true);
        hasAppliedBackdrop = false;
        View view = super.createView(context);
        if (simpleActionBar != null) {
            simpleActionBar.setDrawTitlePill(false);
        }
        listView.setSegmentedSections();
        applyLagramBackdrop();
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        applyLagramBackdrop();
    }
}
