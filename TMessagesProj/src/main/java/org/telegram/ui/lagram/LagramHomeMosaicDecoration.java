package org.telegram.ui.lagram;

import org.telegram.ui.Components.blur3.drawable.PearlAmbient;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.LagramConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Adapters.DialogsAdapter;
import org.telegram.ui.Cells.DialogCell;

/**
 * Zero-allocation segmented card mosaic decorator for Lagram's home chat list ({@link DialogCell}).
 * Mirrors {@code RecyclerListView.segmentedSections} used in Contacts, with real-time configurable
 * spacing, outer/inner radii, horizontal inset, and pinned/recent block separation.
 */
public final class LagramHomeMosaicDecoration extends RecyclerView.ItemDecoration {

    private final PearlAmbient.Glow glow = new PearlAmbient.Glow();
    private static boolean hasCardColorCache;
    private static int cachedBgColor, cachedAccent, cachedTint, cachedGray;
    private static boolean cachedIsDark;
    private static int cachedCardColor;

    private final Theme.ResourcesProvider resourcesProvider;
    private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path cardPath = new Path();
    private final RectF cardRect = new RectF();
    private final float[] radii = new float[8];

    public LagramHomeMosaicDecoration(@Nullable Theme.ResourcesProvider resourcesProvider) {
        this.resourcesProvider = resourcesProvider;
        cardPaint.setStyle(Paint.Style.FILL);
    }

    public static void invalidateColorCache() {
        hasCardColorCache = false;
    }

    public static int resolvePinnedCardColor(@Nullable Theme.ResourcesProvider resourcesProvider) {
        final boolean isDark = resourcesProvider != null
                ? resourcesProvider.isDark()
                : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
        if (!LagramConfig.isMaterialExpressiveEnabled()) {
            final int cardColor = resolveCardColor(resourcesProvider);
            return ColorUtils.blendARGB(cardColor, isDark ? 0xFFFFFFFF : 0xFF000000, isDark ? 0.035f : 0.025f);
        }
        return org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.pinnedColor(isDark);
    }

    public static int resolveUnreadCardColor(@Nullable Theme.ResourcesProvider resourcesProvider) {
        final boolean isDark = resourcesProvider != null
                ? resourcesProvider.isDark()
                : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
        if (!LagramConfig.isMaterialExpressiveEnabled()) {
            final int cardColor = resolveCardColor(resourcesProvider);
            return ColorUtils.blendARGB(cardColor, isDark ? 0xFFFFFFFF : 0xFF000000, isDark ? 0.055f : 0.04f);
        }
        return org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.unreadColor(isDark);
    }

    public static boolean isActive() {
        LagramConfig.ensureLoaded();
        return LagramConfig.homeChatMosaicEnabled;
    }

    /**
     * Resolves the mosaic card surface color matching Contacts' segmented sections:
     * #161618 over pure AMOLED #000000, #F2F4F7 over pure light #FFFFFF, and subtle
     * tonal elevation over any custom theme background. Cached by palette and tint for O(1) hot-path reads.
     */
    public static int resolveCardColor(@Nullable Theme.ResourcesProvider resourcesProvider) {
        final int bg = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
        final boolean isDark = resourcesProvider != null
                ? resourcesProvider.isDark()
                : org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.isCurrentThemeDarkSafe();
        if (LagramConfig.isMaterialExpressiveEnabled()) {
            return org.telegram.ui.Components.blur3.drawable.LagramMaterial3Expressive.SHARED.cardColor(isDark);
        }
        if (LagramConfig.isPearlV4DefaultStyle()) return PearlAmbient.resolve(resourcesProvider, isDark).card;
        if (LagramGraphite.enabled()) return LagramGraphite.surface(isDark);
        if (LagramConfig.isPearlV4DefaultStyle()) return PearlAmbient.resolve(resourcesProvider, isDark).card;
        final int grayBg = Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider);
        final int accent = Theme.getColor(Theme.key_chats_actionBackground, resourcesProvider);
        if (hasCardColorCache && cachedBgColor == bg && cachedIsDark == isDark
                && cachedAccent == accent && cachedTint == LagramConfig.pearlTint && cachedGray == grayBg) {
            return cachedCardColor;
        }
        final int resolved;
        if (bg == grayBg && android.graphics.Color.red(bg) < 16 && android.graphics.Color.green(bg) < 16 && android.graphics.Color.blue(bg) < 16) {
            resolved = 0xFF1C1C1C;
        } else if (!isDark && android.graphics.Color.red(bg) > 248 && android.graphics.Color.green(bg) > 248 && android.graphics.Color.blue(bg) > 248) {
            resolved = 0xFFF2F4F7;
        } else {
            resolved = bg;
        }
        cachedBgColor = bg;
        cachedIsDark = isDark;
        cachedGray = grayBg;
        cachedAccent = accent;
        cachedTint = LagramConfig.pearlTint;
        cachedCardColor = ColorUtils.blendARGB(resolved, accent, cachedTint * (isDark ? .0009f : .0006f));
        hasCardColorCache = true;
        return cachedCardColor;
    }

    public static void drawCardPath(
            @NonNull Canvas canvas,
            float left,
            float top,
            float right,
            float bottom,
            float topRadius,
            float bottomRadius,
            int color,
            float alpha,
            @NonNull Paint paint,
            @NonNull Path path,
            @NonNull RectF rect,
            @NonNull float[] radii
    ) {
        if (right <= left || bottom <= top || alpha <= 0f) {
            return;
        }
        final float maxR = Math.min((right - left) * 0.5f, (bottom - top) * 0.5f);
        final float tr = Math.max(0f, Math.min(topRadius, maxR));
        final float br = Math.max(0f, Math.min(bottomRadius, maxR));

        rect.set(left, top, right, bottom);
        paint.setColor(color);
        if (alpha < 1f) {
            paint.setAlpha(Math.max(0, Math.min(255, Math.round(Color.alpha(color) * alpha))));
        }
        if (Math.abs(tr - br) <= 0.01f) {
            canvas.drawRoundRect(rect, tr, tr, paint);
            return;
        }
        radii[0] = radii[1] = radii[2] = radii[3] = tr;
        radii[4] = radii[5] = radii[6] = radii[7] = br;
        path.rewind();
        path.addRoundRect(rect, radii, Path.Direction.CW);
        canvas.drawPath(path, paint);
    }

    private static boolean includePinnedArchive() {
        return !org.telegram.messenger.SharedConfig.archiveHidden;
    }

    private static boolean isMosaicDialog(@Nullable View view) {
        if (!(view instanceof DialogCell)) {
            return false;
        }
        final DialogCell cell = (DialogCell) view;
        return !cell.isArchiveFolderCell() || includePinnedArchive();
    }

    private static boolean isPinnedSegmentDialog(@Nullable RecyclerView.Adapter<?> adapter, @Nullable TLRPC.Dialog d) {
        if (d == null) {
            return false;
        }
        if (adapter instanceof DialogsAdapter) {
            return ((DialogsAdapter) adapter).isDialogPinnedInCurrentList(d);
        }
        return d.pinned || d instanceof TLRPC.TL_dialogFolder;
    }

    private static boolean isPinnedSegmentCell(@NonNull DialogCell cell) {
        return cell.getIsPinned() || cell.isArchiveFolderCell();
    }

    @Nullable
    private static TLRPC.Dialog getMosaicDialogAt(@Nullable RecyclerView.Adapter<?> adapter, int pos) {
        if (pos < 0 || !(adapter instanceof DialogsAdapter)) {
            return null;
        }
        final Object item = ((DialogsAdapter) adapter).getItem(pos);
        if (item instanceof TLRPC.Dialog) {
            if (item instanceof TLRPC.TL_dialogFolder && !includePinnedArchive()) {
                return null;
            }
            return (TLRPC.Dialog) item;
        }
        return null;
    }

    @Override
    public void getItemOffsets(
            @NonNull Rect outRect,
            @NonNull View view,
            @NonNull RecyclerView parent,
            @NonNull RecyclerView.State state
    ) {
        if (!(view instanceof DialogCell)) {
            return;
        }
        final DialogCell cell = (DialogCell) view;
        final boolean shouldBeMosaic = isActive() && (!cell.isArchiveFolderCell() || includePinnedArchive());
        if (cell.isMosaicCardMode() != shouldBeMosaic) {
            cell.setMosaicCardMode(shouldBeMosaic);
        }
        if (!shouldBeMosaic) {
            return;
        }
        final int side = dp(LagramConfig.homeChatMosaicSideMarginDp);
        final int gap = dp(LagramConfig.homeChatMosaicGapDp);
        final int groupGap = dp(LagramConfig.homeChatMosaicGroupGapDp);

        outRect.left = side;
        outRect.right = side;
        final int pos = parent.getChildAdapterPosition(view);
        final RecyclerView.Adapter<?> adapter = parent.getAdapter();
        if (pos == RecyclerView.NO_POSITION || adapter == null) {
            outRect.bottom = gap;
            return;
        }

        final boolean isPinned = isPinnedSegmentCell(cell);
        if (adapter instanceof DialogsAdapter) {
            final TLRPC.Dialog next = getMosaicDialogAt(adapter, pos + 1);
            outRect.bottom = (next != null && isPinned && !isPinnedSegmentDialog(adapter, next)) ? groupGap : gap;
            return;
        }

        boolean nextIsDialog = false;
        boolean nextIsPinned = isPinned;
        if (pos + 1 < adapter.getItemCount()) {
            final RecyclerView.ViewHolder nextVh = parent.findViewHolderForAdapterPosition(pos + 1);
            if (nextVh != null && isMosaicDialog(nextVh.itemView)) {
                nextIsDialog = true;
                nextIsPinned = isPinnedSegmentCell((DialogCell) nextVh.itemView);
            }
        }
        outRect.bottom = (nextIsDialog && isPinned && !nextIsPinned) ? groupGap : gap;
    }

    @Override
    public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        if (!isActive()) {
            drawAmbient(c, parent);
            return;
        }
        final int childCount = parent.getChildCount();
        if (childCount <= 0) {
            return;
        }

        final RecyclerView.Adapter<?> adapter = parent.getAdapter();
        final boolean isDialogsAdapter = adapter instanceof DialogsAdapter;
        final int accent = Theme.getColor(Theme.key_chats_actionBackground, resourcesProvider);
        final int cardColor = resolveCardColor(resourcesProvider);
        final int m3PinnedColor = resolvePinnedCardColor(resourcesProvider);
        final int m3UnreadColor = resolveUnreadCardColor(resourcesProvider);
        final float outerR = dp(LagramConfig.homeChatMosaicOuterRadiusDp);
        final float innerR = dp(LagramConfig.homeChatMosaicInnerRadiusDp);

        int lastPos = RecyclerView.NO_POSITION;
        TLRPC.Dialog lastCurr = null;
        TLRPC.Dialog lastNext = null;

        for (int i = 0; i < childCount; i++) {
            final View child = parent.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0f || !isMosaicDialog(child)) {
                continue;
            }
            final DialogCell cell = (DialogCell) child;
            final boolean isPinned = isPinnedSegmentCell(cell);
            final int pos = parent.getChildAdapterPosition(child);

            final boolean hasAbove;
            final boolean hasBelow;
            TLRPC.Dialog currDialog = null;
            if (isDialogsAdapter && pos != RecyclerView.NO_POSITION) {
                final boolean sequential = lastPos != RecyclerView.NO_POSITION && pos == lastPos + 1;
                final TLRPC.Dialog prev = sequential ? lastCurr : getMosaicDialogAt(adapter, pos - 1);
                final TLRPC.Dialog curr = sequential ? lastNext : getMosaicDialogAt(adapter, pos);
                final TLRPC.Dialog next = getMosaicDialogAt(adapter, pos + 1);
                currDialog = curr;
                lastPos = pos;
                lastCurr = curr;
                lastNext = next;
                hasAbove = prev != null && isPinnedSegmentDialog(adapter, prev) == isPinned;
                hasBelow = next != null && isPinnedSegmentDialog(adapter, next) == isPinned;
            } else if (pos == RecyclerView.NO_POSITION) {
                hasAbove = false;
                hasBelow = false;
            } else {
                hasAbove = hasSameBlockNeighbour(parent, i - 1, pos - 1, isPinned);
                hasBelow = hasSameBlockNeighbour(parent, i + 1, pos + 1, isPinned);
            }

            final float topR = hasAbove ? innerR : outerR;
            final float bottomR = hasBelow ? innerR : outerR;

            final float left = child.getX();
            final float top = child.getY();
            final float right = left + child.getWidth();
            final float bottom = top + child.getHeight();

            int rowCardColor = cardColor;
            if (currDialog != null && !(currDialog instanceof TLRPC.TL_dialogFolder) && (currDialog.unread_count > 0 || currDialog.unread_mark)) {
                rowCardColor = m3UnreadColor;
            } else if (isPinned) {
                rowCardColor = m3PinnedColor;
            }

            float scale = cell.mosaicScale();
            if (scale != 1f) {
                c.save();
                c.scale(scale, scale, (left + right) * .5f, (top + bottom) * .5f);
                float light = (1f - scale) * LagramConfig.pearlIntensity * .04f;
                rowCardColor = ColorUtils.blendARGB(rowCardColor, accent, light);
            }
            drawCardPath(c, left, top, right, bottom, topR, bottomR, rowCardColor, child.getAlpha(),
                    cardPaint, cardPath, cardRect, radii);
            if (scale != 1f) c.restore();
        }
        // Above the opaque decoration, below RecyclerView children and their text.
        drawAmbient(c, parent);
    }

    private void drawAmbient(Canvas canvas, RecyclerView parent) {
        if (!LagramConfig.isPearlV4DefaultStyle()) return;
        PearlAmbient.observe(parent);
        boolean night = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        glow.draw(canvas, parent.getWidth(), parent.getHeight(), PearlAmbient.resolve(resourcesProvider, night), 170);
    }

    private static boolean hasSameBlockNeighbour(
            @NonNull RecyclerView parent,
            int childIndex,
            int expectedAdapterPos,
            boolean isPinned
    ) {
        if (childIndex >= 0 && childIndex < parent.getChildCount()) {
            final View neighbour = parent.getChildAt(childIndex);
            if (neighbour != null && neighbour.getVisibility() == View.VISIBLE && isMosaicDialog(neighbour)) {
                final int nPos = parent.getChildAdapterPosition(neighbour);
                if (expectedAdapterPos < 0 || nPos == RecyclerView.NO_POSITION || nPos == expectedAdapterPos) {
                    return isPinnedSegmentCell((DialogCell) neighbour) == isPinned;
                }
            }
        }
        return false;
    }
}
