package io.github.nirtv.home;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.View;

/** A small "!" at the corner of an icon: an update is ready. It does not move or draw anything at rest. */
final class Mark extends Drawable {
    private static final int AMBER = 0xFFFFB020;
    private static final int INK = 0xFF10141C;

    private final float radius;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Mark(float radius) {
        this.radius = radius;
    }

    /** @param radius in dp */
    static void put(View on, boolean ready, int radius) {
        if (ready != on.getForeground() instanceof Mark) {
            on.setForeground(ready ? new Mark(Ui.dp(on.getContext(), radius)) : null);
        }
    }

    @Override
    public void draw(Canvas canvas) {
        float x = getBounds().right - radius;
        float y = getBounds().top + radius;
        paint.setColor(INK);
        canvas.drawCircle(x, y, radius, paint);
        paint.setColor(AMBER);
        canvas.drawCircle(x, y, radius * 0.86f, paint);
        paint.setColor(INK);
        float half = radius * 0.13f;
        canvas.drawRoundRect(x - half, y - radius * 0.52f, x + half, y + radius * 0.12f, half, half, paint);
        canvas.drawCircle(x, y + radius * 0.42f, half * 1.15f, paint);
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
