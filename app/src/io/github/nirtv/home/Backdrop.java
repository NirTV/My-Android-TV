package io.github.nirtv.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** Behind every menu: the home screen's picture, as dark frosted glass shows it. */
final class Backdrop extends Drawable {
    private static final int DARK = 0xFF07090F;
    private static final int TINT = 0x6B080A0F;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

    @Override
    public void draw(Canvas canvas) {
        canvas.drawColor(DARK);
        // Not there when a menu is the first thing to open, and then plain dark will do.
        Bitmap blurred = Wallpaper.blurred;
        if (blurred != null) {
            canvas.drawBitmap(blurred, null, getBounds(), paint);
            canvas.drawColor(TINT);
        }
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
