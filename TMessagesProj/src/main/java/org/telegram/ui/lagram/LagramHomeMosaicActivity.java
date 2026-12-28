package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LagramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.DialogCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.DialogsActivity;

import java.util.ArrayList;

/**
 * Real-time Home Chat Mosaic settings screen featuring a live Before/After split comparator
 * built with actual {@link DialogCell} views from the user's real dialogs, plus master toggle
 * and 5 geometry sliders synced directly to {@link LagramConfig} and {@link LagramHomeMosaicDecoration}.
 */
public class LagramHomeMosaicActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {

    private static final int MENU_RESET = 1;
    private static final int PREVIEW_ROW_COUNT = 4;
    private static final long PERSIST_DEBOUNCE_MS = 150L;

    private RealHomeMosaicSplitPreviewView previewView;
    private LagramSettingsComponents.IconSwitchCell masterSwitchCell;
    private LinearLayout slidersCard;
    private LagramSettingsComponents.InlineSliderCell gapSlider;
    private LagramSettingsComponents.InlineSliderCell outerRadiusSlider;
    private LagramSettingsComponents.InlineSliderCell innerRadiusSlider;
    private LagramSettingsComponents.InlineSliderCell sideMarginSlider;
    private LagramSettingsComponents.InlineSliderCell groupGapSlider;

    private boolean pendingPersist;
    private final Runnable persistRunnable = this::flushPendingConfig;

    @Override
    public boolean isLightStatusBar() {
        return ColorUtils.calculateLuminance(Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider)) > 0.7f;
    }

    @Override
    public int getNavigationBarColor() {
        return Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider);
    }

    @Override
    public boolean onFragmentCreate() {
        if (!super.onFragmentCreate()) {
            return false;
        }
        LagramConfig.ensureLoaded();
        getNotificationCenter().addObserver(this, NotificationCenter.updateInterfaces);
        getNotificationCenter().addObserver(this, NotificationCenter.dialogsNeedReload);
        return true;
    }

    @Override
    public void onFragmentDestroy() {
        flushPendingConfig();
        getNotificationCenter().removeObserver(this, NotificationCenter.updateInterfaces);
        getNotificationCenter().removeObserver(this, NotificationCenter.dialogsNeedReload);
        previewView = null;
        super.onFragmentDestroy();
    }

    @Override
    public void onPause() {
        flushPendingConfig();
        super.onPause();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (previewView != null) {
            previewView.bindRealDialogs();
            previewView.refreshMosaicGeometry();
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (previewView == null) {
            return;
        }
        if (id == NotificationCenter.dialogsNeedReload) {
            previewView.bindRealDialogs();
            return;
        }
        if (id == NotificationCenter.updateInterfaces) {
            if (args != null && args.length > 0 && args[0] instanceof Integer) {
                int mask = (Integer) args[0];
                if ((mask & (MessagesController.UPDATE_MASK_NAME
                        | MessagesController.UPDATE_MASK_AVATAR
                        | MessagesController.UPDATE_MASK_STATUS
                        | MessagesController.UPDATE_MASK_READ_DIALOG_MESSAGE
                        | MessagesController.UPDATE_MASK_NEW_MESSAGE)) == 0) {
                    return;
                }
            }
            previewView.bindRealDialogs();
        }
    }

    @Override
    public View createView(Context context) {
        LagramConfig.ensureLoaded();

        final int bgColor = Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider);
        final int cardColor = LagramHomeMosaicDecoration.resolveCardColor(resourceProvider);

        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(LocaleController.getString(R.string.LagramHomeMosaicTitle));
        actionBar.setBackgroundColor(bgColor);
        actionBar.setTitleColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        actionBar.setItemsColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider), false);
        actionBar.setItemsBackgroundColor(Theme.getColor(Theme.key_actionBarWhiteSelector, resourceProvider), false);
        actionBar.setCastShadows(false);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_RESET) {
                    resetDefaults();
                }
            }
        });

        ActionBarMenu menu = actionBar.createMenu();
        menu.addItem(MENU_RESET, R.drawable.msg_reset)
                .setContentDescription(LocaleController.getString(R.string.LagramHomeMosaicReset));

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bgColor);

        // 1. Pinned Top Real Before/After Split Comparator (uses actual DialogCell instances)
        previewView = new RealHomeMosaicSplitPreviewView(context);
        root.addView(previewView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // Subtle divider between fixed comparator and scrollable controls
        View divider = new View(context);
        divider.setBackgroundColor(Theme.getColor(Theme.key_divider, resourceProvider));
        root.addView(divider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1));

        // 2. Scrollable Controls below comparator
        ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        scrollView.setVerticalScrollBarEnabled(false);
        root.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        LinearLayout controlsColumn = new LinearLayout(context);
        controlsColumn.setOrientation(LinearLayout.VERTICAL);
        controlsColumn.setPadding(dp(12), dp(12), dp(12), dp(24));
        scrollView.addView(controlsColumn, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // Master Switch Card
        FrameLayout switchCard = new FrameLayout(context);
        switchCard.setBackground(createRoundedCardDrawable(cardColor, dp(18)));
        switchCard.setClipToOutline(true);

        masterSwitchCell = new LagramSettingsComponents.IconSwitchCell(context, resourceProvider);
        masterSwitchCell.bind(
                R.drawable.msg_list,
                LocaleController.getString(R.string.LagramHomeMosaicTitle),
                null,
                LagramConfig.homeChatMosaicEnabled
        );
        masterSwitchCell.setBackground(Theme.getSelectorDrawable(false));
        masterSwitchCell.setOnClickListener(v -> {
            boolean next = !LagramConfig.homeChatMosaicEnabled;
            LagramConfig.setHomeChatMosaicEnabled(next);
            masterSwitchCell.setChecked(next);
            updateSlidersVisualState(true);
            if (previewView != null) {
                previewView.refreshMosaicGeometry();
            }
        });
        switchCard.addView(masterSwitchCell, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        controlsColumn.addView(switchCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // 5 Geometry Sliders Card
        slidersCard = new LinearLayout(context);
        slidersCard.setOrientation(LinearLayout.VERTICAL);
        slidersCard.setBackground(createRoundedCardDrawable(cardColor, dp(18)));
        slidersCard.setClipToOutline(true);
        slidersCard.setPadding(0, dp(4), 0, dp(6));

        gapSlider = new LagramSettingsComponents.InlineSliderCell(context, resourceProvider);
        outerRadiusSlider = new LagramSettingsComponents.InlineSliderCell(context, resourceProvider);
        innerRadiusSlider = new LagramSettingsComponents.InlineSliderCell(context, resourceProvider);
        sideMarginSlider = new LagramSettingsComponents.InlineSliderCell(context, resourceProvider);
        groupGapSlider = new LagramSettingsComponents.InlineSliderCell(context, resourceProvider);

        slidersCard.addView(gapSlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        slidersCard.addView(outerRadiusSlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        slidersCard.addView(innerRadiusSlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        slidersCard.addView(sideMarginSlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        slidersCard.addView(groupGapSlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        controlsColumn.addView(slidersCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        bindSliders();
        updateSlidersVisualState(false);

        fragmentView = root;
        return fragmentView;
    }

    private void bindSliders() {
        gapSlider.bind(
                LocaleController.getString(R.string.LagramHomeMosaicGap),
                0, 14, LagramConfig.homeChatMosaicGapDp, 4, " dp",
                val -> {
                    LagramConfig.homeChatMosaicGapDp = Utilities.clamp(val, 14, 0);
                    onGeometryChangedLive();
                },
                true
        );
        outerRadiusSlider.bind(
                LocaleController.getString(R.string.LagramHomeMosaicOuterRadius),
                6, 32, LagramConfig.homeChatMosaicOuterRadiusDp, 26, " dp",
                val -> {
                    LagramConfig.homeChatMosaicOuterRadiusDp = Utilities.clamp(val, 32, 6);
                    onGeometryChangedLive();
                },
                true
        );
        innerRadiusSlider.bind(
                LocaleController.getString(R.string.LagramHomeMosaicInnerRadius),
                0, 22, LagramConfig.homeChatMosaicInnerRadiusDp, 10, " dp",
                val -> {
                    LagramConfig.homeChatMosaicInnerRadiusDp = Utilities.clamp(val, 22, 0);
                    onGeometryChangedLive();
                },
                true
        );
        sideMarginSlider.bind(
                LocaleController.getString(R.string.LagramHomeMosaicSideMargin),
                0, 20, LagramConfig.homeChatMosaicSideMarginDp, 13, " dp",
                val -> {
                    LagramConfig.homeChatMosaicSideMarginDp = Utilities.clamp(val, 20, 0);
                    onGeometryChangedLive();
                },
                true
        );
        groupGapSlider.bind(
                LocaleController.getString(R.string.LagramHomeMosaicGroupGap),
                4, 24, LagramConfig.homeChatMosaicGroupGapDp, 12, " dp",
                val -> {
                    LagramConfig.homeChatMosaicGroupGapDp = Utilities.clamp(val, 24, 4);
                    onGeometryChangedLive();
                },
                false
        );
    }

    private void onGeometryChangedLive() {
        if (previewView != null) {
            previewView.refreshMosaicGeometry();
        }
        pendingPersist = true;
        AndroidUtilities.cancelRunOnUIThread(persistRunnable);
        AndroidUtilities.runOnUIThread(persistRunnable, PERSIST_DEBOUNCE_MS);
    }

    private void flushPendingConfig() {
        AndroidUtilities.cancelRunOnUIThread(persistRunnable);
        if (!pendingPersist) {
            return;
        }
        pendingPersist = false;
        LagramConfig.setHomeChatMosaicGapDp(LagramConfig.homeChatMosaicGapDp);
        LagramConfig.setHomeChatMosaicOuterRadiusDp(LagramConfig.homeChatMosaicOuterRadiusDp);
        LagramConfig.setHomeChatMosaicInnerRadiusDp(LagramConfig.homeChatMosaicInnerRadiusDp);
        LagramConfig.setHomeChatMosaicSideMarginDp(LagramConfig.homeChatMosaicSideMarginDp);
        LagramConfig.setHomeChatMosaicGroupGapDp(LagramConfig.homeChatMosaicGroupGapDp);
    }

    private void resetDefaults() {
        pendingPersist = false;
        AndroidUtilities.cancelRunOnUIThread(persistRunnable);
        LagramConfig.resetHomeChatMosaicDefaults();
        bindSliders();
        if (previewView != null) {
            previewView.refreshMosaicGeometry();
        }
        BulletinFactory.of(this)
                .createSimpleBulletin(R.raw.ic_delete, LocaleController.getString(R.string.LagramHomeMosaicReset))
                .show();
    }

    private void updateSlidersVisualState(boolean animated) {
        if (slidersCard == null) {
            return;
        }
        final float targetAlpha = LagramConfig.homeChatMosaicEnabled ? 1.0f : 0.86f;
        if (animated) {
            slidersCard.animate().alpha(targetAlpha).setDuration(180).start();
        } else {
            slidersCard.setAlpha(targetAlpha);
        }
    }

    private android.graphics.drawable.Drawable createRoundedCardDrawable(int color, float radiusPx) {
        if (LagramConfig.isPearlV4DefaultStyle()) {
            return new org.telegram.ui.Components.blur3.drawable.PearlV4.OptionBackground(resourceProvider, radiusPx, false);
        }
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    /**
     * Real-time interactive Before/After split comparator using two synchronized stacks of
     * real {@link DialogCell}s: left clipped to Classic mode, right clipped to live Mosaic mode.
     */
    private final class RealHomeMosaicSplitPreviewView extends LinearLayout {

        private final TextView classicLabel;
        private final TextView mosaicLabel;
        private final SplitViewport viewport;
        private final LinearLayout classicLayer;
        private final MosaicPreviewLayer mosaicLayer;

        private final DialogCell[] classicCells = new DialogCell[PREVIEW_ROW_COUNT];
        private final DialogCell[] mosaicCells = new DialogCell[PREVIEW_ROW_COUNT];
        private final boolean[] slotPinned = new boolean[PREVIEW_ROW_COUNT];

        RealHomeMosaicSplitPreviewView(Context context) {
            super(context);
            setOrientation(VERTICAL);

            // Header micro-labels row ("Clásico" | "Mosaicos")
            FrameLayout labelsRow = new FrameLayout(context);
            labelsRow.setPadding(dp(16), dp(6), dp(16), dp(6));

            classicLabel = new TextView(context);
            classicLabel.setText(LocaleController.getString(R.string.LagramHomeMosaicClassic));
            classicLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            classicLabel.setTypeface(AndroidUtilities.bold());
            classicLabel.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider));
            labelsRow.addView(classicLabel, LayoutHelper.createFrame(
                    LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL));

            mosaicLabel = new TextView(context);
            mosaicLabel.setText(LocaleController.getString(R.string.LagramHomeMosaicMosaics));
            mosaicLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            mosaicLabel.setTypeface(AndroidUtilities.bold());
            labelsRow.addView(mosaicLabel, LayoutHelper.createFrame(
                    LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.RIGHT | Gravity.CENTER_VERTICAL));

            addView(labelsRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            // Split comparator viewport holding both real DialogCell stacks
            viewport = new SplitViewport(context);

            classicLayer = new LinearLayout(context);
            classicLayer.setOrientation(VERTICAL);

            mosaicLayer = new MosaicPreviewLayer(context);
            mosaicLayer.setOrientation(VERTICAL);

            for (int i = 0; i < PREVIEW_ROW_COUNT; i++) {
                DialogCell cCell = new DialogCell(null, context, false, false, currentAccount, resourceProvider);
                cCell.setMosaicCardMode(false);
                cCell.useSeparator = (i < PREVIEW_ROW_COUNT - 1);
                classicCells[i] = cCell;
                classicLayer.addView(cCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

                DialogCell mCell = new DialogCell(null, context, false, false, currentAccount, resourceProvider);
                mosaicCells[i] = mCell;
                mosaicLayer.addView(mCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            }

            viewport.setClipChildren(true);
            viewport.setClipToPadding(true);
            viewport.addView(classicLayer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            viewport.addView(mosaicLayer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            viewport.setLayers(classicLayer, mosaicLayer);

            final int fixedViewportHeightDp = SharedConfig.useThreeLinesLayout ? 380 : 356;
            addView(viewport, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, fixedViewportHeightDp));

            bindRealDialogs();
            refreshMosaicGeometry();
        }

        void bindRealDialogs() {
            ArrayList<TLRPC.Dialog> allDialogs = MessagesController.getInstance(currentAccount).getAllDialogs();
            ArrayList<TLRPC.Dialog> pinnedList = new ArrayList<>(2);
            ArrayList<TLRPC.Dialog> regularList = new ArrayList<>(4);

            if (allDialogs != null) {
                for (int i = 0, n = allDialogs.size(); i < n; i++) {
                    TLRPC.Dialog d = allDialogs.get(i);
                    if (d == null || d instanceof TLRPC.TL_dialogFolder) {
                        continue;
                    }
                    if (d.pinned && pinnedList.size() < 2) {
                        pinnedList.add(d);
                    } else if (!d.pinned && regularList.size() < PREVIEW_ROW_COUNT) {
                        regularList.add(d);
                    }
                    if (pinnedList.size() >= 2 && regularList.size() >= PREVIEW_ROW_COUNT) {
                        break;
                    }
                }
            }

            ArrayList<TLRPC.Dialog> selected = new ArrayList<>(PREVIEW_ROW_COUNT);
            selected.addAll(pinnedList);
            for (int i = 0; i < regularList.size() && selected.size() < PREVIEW_ROW_COUNT; i++) {
                selected.add(regularList.get(i));
            }

            boolean hasRealPinnedSplit = !pinnedList.isEmpty() && pinnedList.size() < selected.size();

            for (int i = 0; i < PREVIEW_ROW_COUNT; i++) {
                if (i < selected.size()) {
                    TLRPC.Dialog d = selected.get(i);
                    classicCells[i].setDialog(d, DialogsActivity.DIALOGS_TYPE_DEFAULT, 0);
                    mosaicCells[i].setDialog(d, DialogsActivity.DIALOGS_TYPE_DEFAULT, 0);
                    // Preserve real pinned boundary; if user has no pinned chats, treat first 2 as
                    // preview block A so the "Fijados / Recientes" slider is visibly testable live.
                    slotPinned[i] = hasRealPinnedSplit ? d.pinned : (i < 2);
                } else {
                    DialogCell.CustomDialog fallback = createFallbackDialog(i);
                    classicCells[i].setDialog(fallback);
                    mosaicCells[i].setDialog(fallback);
                    slotPinned[i] = fallback.pinned;
                }
                classicCells[i].useSeparator = (i < PREVIEW_ROW_COUNT - 1);
                classicCells[i].setMosaicCardMode(false);
            }
            refreshMosaicGeometry();
        }

        void refreshMosaicGeometry() {
            final boolean enabled = LagramConfig.homeChatMosaicEnabled;
            final int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourceProvider);
            final int gray = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider);
            mosaicLabel.setTextColor(enabled ? accent : gray);

            final int side = dp(LagramConfig.homeChatMosaicSideMarginDp);
            final int gap = dp(LagramConfig.homeChatMosaicGapDp);
            final int groupGap = dp(LagramConfig.homeChatMosaicGroupGapDp);

            boolean layoutChanged = false;
            for (int i = 0; i < PREVIEW_ROW_COUNT; i++) {
                DialogCell mCell = mosaicCells[i];
                mCell.setMosaicCardMode(true);
                mCell.useSeparator = false;

                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) mCell.getLayoutParams();
                int bottomMargin;
                if (i < PREVIEW_ROW_COUNT - 1) {
                    boolean boundary = slotPinned[i] && !slotPinned[i + 1];
                    bottomMargin = boundary ? groupGap : gap;
                } else {
                    bottomMargin = dp(6);
                }
                if (lp.leftMargin != side || lp.rightMargin != side || lp.bottomMargin != bottomMargin) {
                    lp.leftMargin = side;
                    lp.rightMargin = side;
                    lp.bottomMargin = bottomMargin;
                    mCell.setLayoutParams(lp);
                    layoutChanged = true;
                }
                mCell.invalidate();
            }

            mosaicLayer.setSlotPinned(slotPinned);
            if (layoutChanged) {
                mosaicLayer.requestLayout();
            }
            mosaicLayer.invalidate();
            viewport.invalidate();
        }

        private DialogCell.CustomDialog createFallbackDialog(int index) {
            DialogCell.CustomDialog d = new DialogCell.CustomDialog();
            d.id = index + 1;
            int now = (int) (System.currentTimeMillis() / 1000L);
            switch (index) {
                case 0:
                    d.name = "Lagram";
                    d.message = "Mosaicos de chats en tiempo real";
                    d.pinned = true;
                    d.sent = 1;
                    d.date = now - 120;
                    break;
                case 1:
                    d.name = "Notas rápidas";
                    d.message = "Vista previa con celdas nativas";
                    d.pinned = true;
                    d.sent = 2;
                    d.date = now - 900;
                    break;
                case 2:
                    d.name = "Comunidad";
                    d.message = "Ajusta separación y curvatura";
                    d.pinned = false;
                    d.unread_count = 3;
                    d.date = now - 3600;
                    break;
                default:
                    d.name = "Diseño UI";
                    d.message = "Compatible con modo claro y oscuro";
                    d.pinned = false;
                    d.unread_count = 1;
                    d.date = now - 7200;
                    break;
            }
            return d;
        }
    }

    /**
     * Right-hand real preview layer that draws segmented mosaic cards behind actual {@link DialogCell}s
     * using the exact same {@link LagramHomeMosaicDecoration#drawCardPath} renderer as the home list.
     */
    private final class MosaicPreviewLayer extends LinearLayout {

        private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path cardPath = new Path();
        private final RectF cardRect = new RectF();
        private final float[] radii = new float[8];
        private boolean[] slotPinned = new boolean[PREVIEW_ROW_COUNT];

        MosaicPreviewLayer(Context context) {
            super(context);
            setWillNotDraw(false);
            cardPaint.setStyle(Paint.Style.FILL);
        }

        void setSlotPinned(boolean[] pinnedFlags) {
            this.slotPinned = pinnedFlags;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            final int count = getChildCount();
            if (count <= 0) {
                return;
            }
            final int cardColor = LagramHomeMosaicDecoration.resolveCardColor(resourceProvider);
            final float outerR = dp(LagramConfig.homeChatMosaicOuterRadiusDp);
            final float innerR = dp(LagramConfig.homeChatMosaicInnerRadiusDp);

            for (int i = 0; i < count; i++) {
                View child = getChildAt(i);
                if (child == null || child.getVisibility() != VISIBLE) {
                    continue;
                }
                boolean pinned = i < slotPinned.length && slotPinned[i];
                boolean hasAbove = i > 0 && (i - 1 < slotPinned.length) && slotPinned[i - 1] == pinned;
                boolean hasBelow = i < count - 1 && (i + 1 < slotPinned.length) && slotPinned[i + 1] == pinned;

                float topR = hasAbove ? innerR : outerR;
                float bottomR = hasBelow ? innerR : outerR;

                LagramHomeMosaicDecoration.drawCardPath(
                        canvas,
                        child.getX(),
                        child.getY(),
                        child.getX() + child.getWidth(),
                        child.getY() + child.getHeight(),
                        topR,
                        bottomR,
                        cardColor,
                        child.getAlpha(),
                        cardPaint,
                        cardPath,
                        cardRect,
                        radii
                );
            }
        }
    }

    /**
     * Interactive horizontal Before/After split viewport clipping classicLayer to [0, splitX]
     * and mosaicLayer to [splitX, width] with a draggable accent handle.
     */
    private final class SplitViewport extends FrameLayout {

        private View classicView;
        private View mosaicView;
        private float splitFraction = 0.50f;
        private boolean dragging;

        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint handleFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint handleShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrowPath = new Path();

        SplitViewport(Context context) {
            super(context);
            linePaint.setStyle(Paint.Style.FILL);
            handleFillPaint.setStyle(Paint.Style.FILL);
            handleShadowPaint.setStyle(Paint.Style.FILL);
            arrowPaint.setStyle(Paint.Style.STROKE);
            arrowPaint.setStrokeCap(Paint.Cap.ROUND);
            arrowPaint.setStrokeJoin(Paint.Join.ROUND);
            arrowPaint.setStrokeWidth(dpf2(2f));
        }

        void setLayers(View classicView, View mosaicView) {
            this.classicView = classicView;
            this.mosaicView = mosaicView;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            return true;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            final int w = getWidth();
            if (w <= 0) {
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = true;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    updateSplitFromX(event.getX(), w);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging) {
                        updateSplitFromX(event.getX(), w);
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    return true;
            }
            return super.onTouchEvent(event);
        }

        private void updateSplitFromX(float x, int width) {
            float next = Utilities.clamp(x / (float) width, 0.92f, 0.08f);
            if (Math.abs(next - splitFraction) > 0.0005f) {
                splitFraction = next;
                invalidate();
            }
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            final int w = getWidth();
            final int h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            final float splitX = w * splitFraction;
            final long drawingTime = getDrawingTime();

            if (classicView != null) {
                canvas.save();
                canvas.clipRect(0f, 0f, splitX, h);
                drawChild(canvas, classicView, drawingTime);
                canvas.restore();
            }

            if (mosaicView != null) {
                canvas.save();
                canvas.clipRect(splitX, 0f, w, h);
                drawChild(canvas, mosaicView, drawingTime);
                canvas.restore();
            }

            // Draw accent divider line + draggable circular handle
            final int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourceProvider);
            final float lineHalfW = dpf2(1.15f);
            linePaint.setColor(accent);
            canvas.drawRect(splitX - lineHalfW, 0f, splitX + lineHalfW, h, linePaint);

            final float cx = splitX;
            final float cy = h * 0.5f;
            final float r = dp(17);

            handleShadowPaint.setColor(ColorUtils.setAlphaComponent(Color.BLACK, 72));
            canvas.drawCircle(cx, cy + dp(1.5f), r + dp(1), handleShadowPaint);

            handleFillPaint.setColor(accent);
            canvas.drawCircle(cx, cy, r, handleFillPaint);

            final boolean lightAccent = ColorUtils.calculateLuminance(accent) > 0.45;
            arrowPaint.setColor(lightAccent ? 0xFF0A0F0A : 0xFFFFFFFF);

            final float dx = dp(4.5f);
            final float aw = dp(4f);
            final float ah = dp(4.5f);
            arrowPath.rewind();
            // Left chevron <
            arrowPath.moveTo(cx - dx + aw * 0.4f, cy - ah);
            arrowPath.lineTo(cx - dx - aw * 0.6f, cy);
            arrowPath.lineTo(cx - dx + aw * 0.4f, cy + ah);
            // Right chevron >
            arrowPath.moveTo(cx + dx - aw * 0.4f, cy - ah);
            arrowPath.lineTo(cx + dx + aw * 0.6f, cy);
            arrowPath.lineTo(cx + dx - aw * 0.4f, cy + ah);
            canvas.drawPath(arrowPath, arrowPaint);
        }
    }
}
