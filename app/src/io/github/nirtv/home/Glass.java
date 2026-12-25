package io.github.nirtv.home;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

/** A pane of glass as the background of a view that lies over the {@link Wallpaper}. */
final class Glass extends Drawable {
    private final Wallpaper wallpaper;
    private final View view;
    private final float corner;
    /** What the view is in, when that is not the screen itself. */
    private final View inside;

    /** @param corner in dp */
    Glass(Wallpaper wallpaper, View view, int corner) {
        this(wallpaper, view, corner, null);
    }

    Glass(Wallpaper wallpaper, View view, int corner, View inside) {
        this.inside = inside;
        this.wallpaper = wallpaper;
        this.view = view;
        this.corner = Ui.dp(view.getContext(), corner);
    }

    @Override
    public void draw(Canvas canvas) {
        wallpaper.pane(canvas, new RectF(getBounds()), corner, view.getLeft() + (inside == null ? 0 : inside.getLeft()),
                view.getTop() + (inside == null ? 0 : inside.getTop()));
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
