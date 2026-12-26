package org.telegram.ui.lagram.music;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Iconos vectoriales nativos para Lagram Music.
 * Sin recursos externos ni bitmaps; trazados en espacio normalizado 24x24 con {@link Paint} reutilizado.
 */
public final class LagramMusicIcons {

    public static final int ICON_PLUS = 0;
    public static final int ICON_SEARCH = 1;
    public static final int ICON_HEART_OUTLINE = 2;
    public static final int ICON_HEART_FILL = 3;
    public static final int ICON_MORE = 4;
    public static final int ICON_PLAY = 5;
    public static final int ICON_PAUSE = 6;
    public static final int ICON_NEXT = 7;
    public static final int ICON_PREV = 8;
    public static final int ICON_NOTE = 9;
    public static final int ICON_DOWN = 10;
    public static final int ICON_SHUFFLE = 12;
    public static final int ICON_REPEAT = 13;
    public static final int ICON_REPEAT_ONE = 14;
    public static final int ICON_TRANSLATE = 16;
    public static final int ICON_SHARE = 17;
    public static final int ICON_PLAYLIST_ADD = 18;
    public static final int ICON_BACK = 19;
    public static final int ICON_CHECK = 20;
    public static final int ICON_CLOSE = 21;

    private LagramMusicIcons() {}

    public static Drawable create(int icon, int color) {
        return new IconDrawable(icon, color);
    }

    private static final class IconDrawable extends Drawable {
        private final int icon;
        private int color;
        private int alpha = 255;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();

        IconDrawable(int icon, int color) {
            this.icon = icon;
            this.color = color;
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(color);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setColor(color);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float size = Math.min(b.width(), b.height());
            float sx = size / 24f;
            float ox = b.left + (b.width() - size) * 0.5f;
            float oy = b.top + (b.height() - size) * 0.5f;

            fillPaint.setColor(color);
            fillPaint.setAlpha((color >>> 24) * alpha / 255);
            strokePaint.setColor(color);
            strokePaint.setAlpha((color >>> 24) * alpha / 255);
            strokePaint.setStrokeWidth(2.0f);

            canvas.save();
            canvas.translate(ox, oy);
            canvas.scale(sx, sx);

            switch (icon) {
                case ICON_PLUS:
                    canvas.drawLine(12f, 5f, 12f, 19f, strokePaint);
                    canvas.drawLine(5f, 12f, 19f, 12f, strokePaint);
                    break;
                case ICON_CLOSE:
                    canvas.drawLine(6.5f, 6.5f, 17.5f, 17.5f, strokePaint);
                    canvas.drawLine(17.5f, 6.5f, 6.5f, 17.5f, strokePaint);
                    break;
                case ICON_SEARCH:
                    canvas.drawCircle(10.5f, 10.5f, 6.2f, strokePaint);
                    canvas.drawLine(15.2f, 15.2f, 20f, 20f, strokePaint);
                    break;
                case ICON_HEART_OUTLINE:
                case ICON_HEART_FILL:
                    buildHeart(path);
                    canvas.drawPath(path, icon == ICON_HEART_FILL ? fillPaint : strokePaint);
                    break;
                case ICON_MORE:
                    canvas.drawCircle(12f, 6f, 1.7f, fillPaint);
                    canvas.drawCircle(12f, 12f, 1.7f, fillPaint);
                    canvas.drawCircle(12f, 18f, 1.7f, fillPaint);
                    break;
                case ICON_PLAY:
                    path.reset();
                    path.moveTo(7.5f, 5.2f);
                    path.lineTo(18.8f, 12f);
                    path.lineTo(7.5f, 18.8f);
                    path.close();
                    canvas.drawPath(path, fillPaint);
                    break;
                case ICON_PAUSE:
                    rect.set(6.5f, 5.2f, 10.4f, 18.8f);
                    canvas.drawRoundRect(rect, 1.4f, 1.4f, fillPaint);
                    rect.set(13.6f, 5.2f, 17.5f, 18.8f);
                    canvas.drawRoundRect(rect, 1.4f, 1.4f, fillPaint);
                    break;
                case ICON_NEXT:
                    path.reset();
                    path.moveTo(5.8f, 6.2f);
                    path.lineTo(14.5f, 12f);
                    path.lineTo(5.8f, 17.8f);
                    path.close();
                    canvas.drawPath(path, fillPaint);
                    rect.set(15.8f, 6.2f, 18.2f, 17.8f);
                    canvas.drawRoundRect(rect, 1.1f, 1.1f, fillPaint);
                    break;
                case ICON_PREV:
                    rect.set(5.8f, 6.2f, 8.2f, 17.8f);
                    canvas.drawRoundRect(rect, 1.1f, 1.1f, fillPaint);
                    path.reset();
                    path.moveTo(18.2f, 6.2f);
                    path.lineTo(9.5f, 12f);
                    path.lineTo(18.2f, 17.8f);
                    path.close();
                    canvas.drawPath(path, fillPaint);
                    break;
                case ICON_NOTE:
                    path.reset();
                    path.moveTo(10f, 17.2f);
                    path.lineTo(10f, 6.2f);
                    path.lineTo(19f, 4.5f);
                    path.lineTo(19f, 15.2f);
                    canvas.drawPath(path, strokePaint);
                    canvas.drawCircle(7.8f, 17.4f, 2.5f, fillPaint);
                    canvas.drawCircle(16.8f, 15.4f, 2.5f, fillPaint);
                    break;
                case ICON_DOWN:
                    path.reset();
                    path.moveTo(6f, 9.2f);
                    path.lineTo(12f, 15.2f);
                    path.lineTo(18f, 9.2f);
                    canvas.drawPath(path, strokePaint);
                    break;
                case ICON_BACK:
                    path.reset();
                    path.moveTo(15f, 6f);
                    path.lineTo(9f, 12f);
                    path.lineTo(15f, 18f);
                    canvas.drawPath(path, strokePaint);
                    break;
                case ICON_SHUFFLE:
                    path.reset();
                    path.moveTo(4f, 7f);
                    path.lineTo(8.5f, 7f);
                    path.lineTo(15.5f, 17f);
                    path.lineTo(20f, 17f);
                    path.moveTo(17.5f, 14.5f);
                    path.lineTo(20f, 17f);
                    path.lineTo(17.5f, 19.5f);
                    path.moveTo(4f, 17f);
                    path.lineTo(8.5f, 17f);
                    path.lineTo(15.5f, 7f);
                    path.lineTo(20f, 7f);
                    path.moveTo(17.5f, 4.5f);
                    path.lineTo(20f, 7f);
                    path.lineTo(17.5f, 9.5f);
                    canvas.drawPath(path, strokePaint);
                    break;
                case ICON_REPEAT:
                case ICON_REPEAT_ONE:
                    path.reset();
                    path.moveTo(5f, 10.5f);
                    path.lineTo(5f, 8.5f);
                    path.quadTo(5f, 6.5f, 7f, 6.5f);
                    path.lineTo(18.5f, 6.5f);
                    path.moveTo(16.2f, 4.2f);
                    path.lineTo(18.8f, 6.5f);
                    path.lineTo(16.2f, 8.8f);
                    path.moveTo(19f, 13.5f);
                    path.lineTo(19f, 15.5f);
                    path.quadTo(19f, 17.5f, 17f, 17.5f);
                    path.lineTo(5.5f, 17.5f);
                    path.moveTo(7.8f, 15.2f);
                    path.lineTo(5.2f, 17.5f);
                    path.lineTo(7.8f, 19.8f);
                    canvas.drawPath(path, strokePaint);
                    if (icon == ICON_REPEAT_ONE) {
                        strokePaint.setStrokeWidth(1.8f);
                        canvas.drawLine(12f, 9.6f, 12f, 14.4f, strokePaint);
                        canvas.drawLine(10.8f, 10.6f, 12f, 9.6f, strokePaint);
                    }
                    break;
                case ICON_TRANSLATE:
                    strokePaint.setStrokeWidth(1.8f);
                    canvas.drawLine(4f, 6.5f, 12.5f, 6.5f, strokePaint);
                    canvas.drawLine(8.2f, 4.5f, 8.2f, 6.5f, strokePaint);
                    path.reset();
                    path.moveTo(10.8f, 6.5f);
                    path.quadTo(9.4f, 11.5f, 4.8f, 14f);
                    path.moveTo(6.2f, 8.6f);
                    path.quadTo(8.2f, 11.4f, 11.4f, 13.2f);
                    canvas.drawPath(path, strokePaint);
                    path.reset();
                    path.moveTo(13.2f, 19.2f);
                    path.lineTo(16.4f, 10.5f);
                    path.lineTo(19.6f, 19.2f);
                    path.moveTo(14.4f, 16.4f);
                    path.lineTo(18.4f, 16.4f);
                    canvas.drawPath(path, strokePaint);
                    break;
                case ICON_SHARE:
                    path.reset();
                    path.moveTo(4.5f, 11.5f);
                    path.lineTo(19.5f, 5.2f);
                    path.lineTo(14.5f, 19.5f);
                    path.lineTo(11.3f, 13.4f);
                    path.close();
                    canvas.drawPath(path, strokePaint);
                    break;
                case ICON_PLAYLIST_ADD:
                    canvas.drawLine(4.5f, 7f, 16.5f, 7f, strokePaint);
                    canvas.drawLine(4.5f, 11.5f, 16.5f, 11.5f, strokePaint);
                    canvas.drawLine(4.5f, 16f, 11.5f, 16f, strokePaint);
                    canvas.drawLine(16.5f, 13.5f, 16.5f, 19.5f, strokePaint);
                    canvas.drawLine(13.5f, 16.5f, 19.5f, 16.5f, strokePaint);
                    break;
                case ICON_CHECK:
                    path.reset();
                    path.moveTo(5.5f, 12.5f);
                    path.lineTo(10.2f, 17.2f);
                    path.lineTo(18.8f, 7.6f);
                    canvas.drawPath(path, strokePaint);
                    break;
            }
            canvas.restore();
        }

        private static void buildHeart(Path p) {
            p.reset();
            p.moveTo(12f, 19.4f);
            p.cubicTo(11.6f, 19.1f, 4.2f, 14.2f, 4.2f, 9.2f);
            p.cubicTo(4.2f, 6.4f, 6.4f, 4.4f, 9.0f, 4.4f);
            p.cubicTo(10.5f, 4.4f, 11.4f, 5.2f, 12f, 6.2f);
            p.cubicTo(12.6f, 5.2f, 13.5f, 4.4f, 15.0f, 4.4f);
            p.cubicTo(17.6f, 4.4f, 19.8f, 6.4f, 19.8f, 9.2f);
            p.cubicTo(19.8f, 14.2f, 12.4f, 19.1f, 12f, 19.4f);
            p.close();
        }

        @Override
        public void setAlpha(int alpha) {
            this.alpha = alpha;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            strokePaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
