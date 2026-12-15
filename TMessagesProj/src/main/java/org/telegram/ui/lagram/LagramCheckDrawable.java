package org.telegram.ui.lagram;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.LagramConfig;

/**
 * Compact vector read-indicator drawable for outgoing messages.
 * Preserves Telegram's exact native 12x12dp intrinsic box so baseline alignment
 * and bubble dimensions never shift when changing tick styles or read state,
 * while rendering sleek compact check geometry inside that box.
 */
public final class LagramCheckDrawable extends Drawable {

    private final boolean isHalf;
    private final boolean isReadFirst;
    private final int widthDp;
    private final int heightDp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final CheckState constantState;

    private int alpha = 255;
    private int cachedStyle = -1;
    private int cachedW = -1;
    private int cachedH = -1;

    public LagramCheckDrawable(boolean isHalf, boolean isReadFirst) {
        this(isHalf, isReadFirst, 12, 12);
    }

    public LagramCheckDrawable(boolean isHalf, boolean isReadFirst, int widthDp, int heightDp) {
        this.isHalf = isHalf;
        this.isReadFirst = isReadFirst;
        this.widthDp = widthDp;
        this.heightDp = heightDp;
        this.constantState = new CheckState(isHalf, isReadFirst, widthDp, heightDp);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.WHITE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override
    public int getIntrinsicWidth() {
        return dp(widthDp);
    }

    @Override
    public int getIntrinsicHeight() {
        return dp(heightDp);
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        cachedW = -1;
        cachedH = -1;
    }

    private void ensurePath(int style, int w, int h) {
        if (cachedStyle == style && cachedW == w && cachedH == h) {
            return;
        }
        cachedStyle = style;
        cachedW = w;
        cachedH = h;
        path.rewind();

        final float fw = Math.max(1f, w);
        final float fh = Math.max(1f, h);

        // Centered compact ~6.5dp visual height inside the native 12x12dp box (y: 0.24..0.78)
        if (style == LagramConfig.TICK_STYLE_FLUID) {
            paint.setStrokeWidth(dpf2(1.32f));
            if (!isHalf) {
                path.moveTo(fw * 0.12f, fh * 0.54f);
                path.lineTo(fw * 0.36f, fh * 0.77f);
                path.lineTo(fw * 0.87f, fh * 0.24f);
            } else {
                path.moveTo(fw * 0.26f, fh * 0.67f);
                path.lineTo(fw * 0.36f, fh * 0.77f);
                path.lineTo(fw * 0.87f, fh * 0.24f);
            }
        } else if (style == LagramConfig.TICK_STYLE_CRYSTAL) {
            paint.setStrokeWidth(dpf2(1.35f));
            if (!isHalf) {
                path.moveTo(fw * 0.12f, fh * 0.55f);
                path.quadTo(fw * 0.27f, fh * 0.68f, fw * 0.36f, fh * 0.78f);
                path.quadTo(fw * 0.60f, fh * 0.48f, fw * 0.88f, fh * 0.23f);
            } else {
                path.moveTo(fw * 0.25f, fh * 0.67f);
                path.quadTo(fw * 0.31f, fh * 0.73f, fw * 0.36f, fh * 0.78f);
                path.quadTo(fw * 0.60f, fh * 0.48f, fw * 0.88f, fh * 0.23f);
            }
        } else {
            // TICK_STYLE_DEFAULT — compact balanced check
            paint.setStrokeWidth(dpf2(1.48f));
            if (!isHalf) {
                path.moveTo(fw * 0.12f, fh * 0.54f);
                path.lineTo(fw * 0.36f, fh * 0.77f);
                path.lineTo(fw * 0.86f, fh * 0.25f);
            } else {
                path.moveTo(fw * 0.25f, fh * 0.66f);
                path.lineTo(fw * 0.36f, fh * 0.77f);
                path.lineTo(fw * 0.86f, fh * 0.25f);
            }
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        final Rect b = getBounds();
        final int w = b.width();
        final int h = b.height();
        if (w <= 0 || h <= 0 || alpha <= 0) {
            return;
        }
        final int style = LagramConfig.messageTickStyle;
        ensurePath(style, w, h);

        int drawAlpha = alpha;
        if (style == LagramConfig.TICK_STYLE_CRYSTAL && isReadFirst && !isHalf) {
            drawAlpha = Math.round(alpha * 0.66f);
        }
        paint.setAlpha(drawAlpha);

        canvas.save();
        canvas.translate(b.left, b.top);
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @NonNull
    @Override
    public ConstantState getConstantState() {
        return constantState;
    }

    private static final class CheckState extends ConstantState {
        private final boolean isHalf;
        private final boolean isReadFirst;
        private final int widthDp;
        private final int heightDp;

        CheckState(boolean isHalf, boolean isReadFirst, int widthDp, int heightDp) {
            this.isHalf = isHalf;
            this.isReadFirst = isReadFirst;
            this.widthDp = widthDp;
            this.heightDp = heightDp;
        }

        @NonNull
        @Override
        public Drawable newDrawable() {
            return new LagramCheckDrawable(isHalf, isReadFirst, widthDp, heightDp);
        }

        @Override
        public int getChangingConfigurations() {
            return 0;
        }
    }
}
