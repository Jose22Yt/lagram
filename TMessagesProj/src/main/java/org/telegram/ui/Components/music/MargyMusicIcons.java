package org.telegram.ui.Components.music;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * Iconos vectoriales dibujados por Canvas para el sistema de musica (cero dependencias `R.drawable`).
 */
public final class MargyMusicIcons {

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
    public static final int ICON_LYRICS = 11;
    public static final int ICON_SHUFFLE = 12;
    public static final int ICON_REPEAT = 13;
    public static final int ICON_REPEAT_ONE = 14;
    public static final int ICON_QUEUE = 15;
    public static final int ICON_TRANSLATE = 16;
    public static final int ICON_SHARE = 17;
    public static final int ICON_PLAYLIST_ADD = 18;
    public static final int ICON_BACK = 19;
    public static final int ICON_CHECK = 20;
    public static final int ICON_CLOSE = 21;

    private MargyMusicIcons() {}

    public static Drawable create(int type, int color) {
        return new Icon(type, color);
    }

    public static final class Icon extends Drawable {
        private final int type;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        public Icon(int type, int color) {
            this.type = type;
            paint.setColor(color);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        public void setColor(int color) {
            paint.setColor(color);
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float size = Math.min(b.width(), b.height());
            float s = size / 24f;
            float ox = b.left + (b.width() - size) * 0.5f;
            float oy = b.top + (b.height() - size) * 0.5f;

            canvas.save();
            canvas.translate(ox, oy);
            paint.setStrokeWidth(1.9f * s);
            path.reset();

            switch (type) {
                case ICON_PLUS:
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawLine(12 * s, 5 * s, 12 * s, 19 * s, paint);
                    canvas.drawLine(5 * s, 12 * s, 19 * s, 12 * s, paint);
                    break;
                case ICON_SEARCH:
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawCircle(10.8f * s, 10.8f * s, 6.2f * s, paint);
                    canvas.drawLine(15.6f * s, 15.6f * s, 20 * s, 20 * s, paint);
                    break;
                case ICON_HEART_OUTLINE:
                case ICON_HEART_FILL:
                    paint.setStyle(type == ICON_HEART_FILL ? Paint.Style.FILL : Paint.Style.STROKE);
                    path.moveTo(12 * s, 20.1f * s);
                    path.cubicTo(6.2f * s, 15.8f * s, 3.2f * s, 12.6f * s, 3.2f * s, 8.7f * s);
                    path.cubicTo(3.2f * s, 5.9f * s, 5.3f * s, 3.9f * s, 7.9f * s, 3.9f * s);
                    path.cubicTo(9.7f * s, 3.9f * s, 11.2f * s, 4.9f * s, 12 * s, 6.3f * s);
                    path.cubicTo(12.8f * s, 4.9f * s, 14.3f * s, 3.9f * s, 16.1f * s, 3.9f * s);
                    path.cubicTo(18.7f * s, 3.9f * s, 20.8f * s, 5.9f * s, 20.8f * s, 8.7f * s);
                    path.cubicTo(20.8f * s, 12.6f * s, 17.8f * s, 15.8f * s, 12 * s, 20.1f * s);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;
                case ICON_MORE:
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(12 * s, 6 * s, 1.55f * s, paint);
                    canvas.drawCircle(12 * s, 12 * s, 1.55f * s, paint);
                    canvas.drawCircle(12 * s, 18 * s, 1.55f * s, paint);
                    break;
                case ICON_PLAY:
                    paint.setStyle(Paint.Style.FILL);
                    path.moveTo(7.2f * s, 5.2f * s);
                    path.lineTo(19.2f * s, 12 * s);
                    path.lineTo(7.2f * s, 18.8f * s);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;
                case ICON_PAUSE:
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawRoundRect(6.5f * s, 5 * s, 10.5f * s, 19 * s, 1.5f * s, 1.5f * s, paint);
                    canvas.drawRoundRect(13.5f * s, 5 * s, 17.5f * s, 19 * s, 1.5f * s, 1.5f * s, paint);
                    break;
                case ICON_NEXT:
                    paint.setStyle(Paint.Style.FILL);
                    path.moveTo(5.5f * s, 5.8f * s);
                    path.lineTo(14.8f * s, 12 * s);
                    path.lineTo(5.5f * s, 18.2f * s);
                    path.close();
                    canvas.drawPath(path, paint);
                    canvas.drawRoundRect(16 * s, 5.8f * s, 18.5f * s, 18.2f * s, 1f * s, 1f * s, paint);
                    break;
                case ICON_PREV:
                    paint.setStyle(Paint.Style.FILL);
                    path.moveTo(18.5f * s, 5.8f * s);
                    path.lineTo(9.2f * s, 12 * s);
                    path.lineTo(18.5f * s, 18.2f * s);
                    path.close();
                    canvas.drawPath(path, paint);
                    canvas.drawRoundRect(5.5f * s, 5.8f * s, 8 * s, 18.2f * s, 1f * s, 1f * s, paint);
                    break;
                case ICON_NOTE:
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(9.2f * s, 16.8f * s, 3.1f * s, paint);
                    canvas.drawRect(11.3f * s, 5.6f * s, 13.1f * s, 16.8f * s, paint);
                    path.moveTo(11.3f * s, 5.6f * s);
                    path.lineTo(18.2f * s, 3.8f * s);
                    path.lineTo(18.2f * s, 6.8f * s);
                    path.lineTo(11.3f * s, 8.6f * s);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;
                case ICON_DOWN:
                    paint.setStyle(Paint.Style.STROKE);
                    path.moveTo(6 * s, 9 * s);
                    path.lineTo(12 * s, 15 * s);
                    path.lineTo(18 * s, 9 * s);
                    canvas.drawPath(path, paint);
                    break;
                case ICON_LYRICS:
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawLine(5 * s, 7 * s, 19 * s, 7 * s, paint);
                    canvas.drawLine(5 * s, 12 * s, 15.5f * s, 12 * s, paint);
                    canvas.drawLine(5 * s, 17 * s, 12 * s, 17 * s, paint);
                    break;
                case ICON_SHUFFLE:
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.8f * s);
                    path.moveTo(4 * s, 7 * s);
                    path.lineTo(8.5f * s, 7 * s);
                    path.lineTo(15.5f * s, 17 * s);
                    path.lineTo(20 * s, 17 * s);
                    canvas.drawPath(path, paint);
                    path.reset();
                    path.moveTo(4 * s, 17 * s);
                    path.lineTo(8.5f * s, 17 * s);
                    path.lineTo(15.5f * s, 7 * s);
                    path.lineTo(20 * s, 7 * s);
                    canvas.drawPath(path, paint);
                    // Puntas de flecha
                    canvas.drawLine(17.5f * s, 4.8f * s, 20 * s, 7 * s, paint);
                    canvas.drawLine(17.5f * s, 9.2f * s, 20 * s, 7 * s, paint);
                    canvas.drawLine(17.5f * s, 14.8f * s, 20 * s, 17 * s, paint);
                    canvas.drawLine(17.5f * s, 19.2f * s, 20 * s, 17 * s, paint);
                    break;
                case ICON_REPEAT:
                case ICON_REPEAT_ONE:
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.8f * s);
                    path.moveTo(17 * s, 4.5f * s);
                    path.lineTo(19.8f * s, 7 * s);
                    path.lineTo(17 * s, 9.5f * s);
                    canvas.drawPath(path, paint);
                    path.reset();
                    path.moveTo(5 * s, 11.5f * s);
                    path.lineTo(5 * s, 9 * s);
                    path.quadTo(5 * s, 7 * s, 7.5f * s, 7 * s);
                    path.lineTo(19.5f * s, 7 * s);
                    canvas.drawPath(path, paint);

                    path.reset();
                    path.moveTo(7 * s, 19.5f * s);
                    path.lineTo(4.2f * s, 17 * s);
                    path.lineTo(7 * s, 14.5f * s);
                    canvas.drawPath(path, paint);
                    path.reset();
                    path.moveTo(19 * s, 12.5f * s);
                    path.lineTo(19 * s, 15 * s);
                    path.quadTo(19 * s, 17 * s, 16.5f * s, 17 * s);
                    path.lineTo(4.5f * s, 17 * s);
                    canvas.drawPath(path, paint);
                    if (type == ICON_REPEAT_ONE) {
                        paint.setStrokeWidth(1.7f * s);
                        canvas.drawLine(11.3f * s, 10.2f * s, 12.4f * s, 9.4f * s, paint);
                        canvas.drawLine(12.4f * s, 9.4f * s, 12.4f * s, 14.5f * s, paint);
                    }
                    break;
                case ICON_QUEUE:
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawLine(4.5f * s, 7 * s, 19.5f * s, 7 * s, paint);
                    canvas.drawLine(4.5f * s, 12 * s, 19.5f * s, 12 * s, paint);
                    canvas.drawLine(4.5f * s, 17 * s, 14 * s, 17 * s, paint);
                    paint.setStyle(Paint.Style.FILL);
                    path.moveTo(16.2f * s, 14.8f * s);
                    path.lineTo(20.2f * s, 17 * s);
                    path.lineTo(16.2f * s, 19.2f * s);
                    path.close();
                    canvas.drawPath(path, paint);
                    break;
                case ICON_TRANSLATE:
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.65f * s);
                    // Glifo 文 a la izquierda
                    canvas.drawLine(4 * s, 7.2f * s, 12.2f * s, 7.2f * s, paint);
                    canvas.drawLine(8.1f * s, 4.8f * s, 8.1f * s, 7.2f * s, paint);
                    path.moveTo(10.8f * s, 7.2f * s);
                    path.quadTo(9.4f * s, 12.6f * s, 4.6f * s, 15.2f * s);
                    canvas.drawPath(path, paint);
                    path.reset();
                    path.moveTo(6.2f * s, 9.2f * s);
                    path.quadTo(8.2f * s, 12.4f * s, 11.4f * s, 14.6f * s);
                    canvas.drawPath(path, paint);
                    // Glifo A a la derecha
                    path.reset();
                    path.moveTo(13.2f * s, 19.2f * s);
                    path.lineTo(16.4f * s, 10.6f * s);
                    path.lineTo(19.6f * s, 19.2f * s);
                    canvas.drawPath(path, paint);
                    canvas.drawLine(14.3f * s, 16.4f * s, 18.5f * s, 16.4f * s, paint);
                    break;
                case ICON_SHARE:
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.8f * s);
                    path.moveTo(4.2f * s, 11.4f * s);
                    path.lineTo(19.8f * s, 4.8f * s);
                    path.lineTo(13.2f * s, 19.8f * s);
                    path.lineTo(10.8f * s, 13.6f * s);
                    path.close();
                    canvas.drawPath(path, paint);
                    canvas.drawLine(10.8f * s, 13.6f * s, 19.8f * s, 4.8f * s, paint);
                    break;
                case ICON_PLAYLIST_ADD:
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawLine(4 * s, 7 * s, 16 * s, 7 * s, paint);
                    canvas.drawLine(4 * s, 11.5f * s, 16 * s, 11.5f * s, paint);
                    canvas.drawLine(4 * s, 16 * s, 11.5f * s, 16 * s, paint);
                    canvas.drawLine(16.5f * s, 13.5f * s, 16.5f * s, 19.5f * s, paint);
                    canvas.drawLine(13.5f * s, 16.5f * s, 19.5f * s, 16.5f * s, paint);
                    break;
                case ICON_BACK:
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawLine(19 * s, 12 * s, 5.5f * s, 12 * s, paint);
                    path.moveTo(11.5f * s, 6 * s);
                    path.lineTo(5.5f * s, 12 * s);
                    path.lineTo(11.5f * s, 18 * s);
                    canvas.drawPath(path, paint);
                    break;
                case ICON_CHECK:
                    paint.setStyle(Paint.Style.STROKE);
                    path.moveTo(5.2f * s, 12.5f * s);
                    path.lineTo(10 * s, 17.2f * s);
                    path.lineTo(19 * s, 7.4f * s);
                    canvas.drawPath(path, paint);
                    break;
                case ICON_CLOSE:
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawLine(6.5f * s, 6.5f * s, 17.5f * s, 17.5f * s, paint);
                    canvas.drawLine(17.5f * s, 6.5f * s, 6.5f * s, 17.5f * s, paint);
                    break;
            }
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
