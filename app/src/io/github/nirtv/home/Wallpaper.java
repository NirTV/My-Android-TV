package io.github.nirtv.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.Log;
import android.view.View;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Calendar;

/**
 * The dark picture behind the home screen, another one each day, and glass over it. The app paints each
 * picture once and keeps it as a file, together with a small blurred copy that the glass shows.
 */
final class Wallpaper extends View {
    private static final int W = Scenery.WIDTH;
    private static final int H = Scenery.HEIGHT;
    private static final int TINT = 0x751E2430;
    /** A panel in the light look, which has no glass. */
    private static final int FLAT = 0xFF171B25;

    /** The sharp picture, 8 MB. Null until it is read, and while another app is in front. */
    private Bitmap picture;
    /** 230 KB, kept for the menus too. It also stands in until the sharp one is there. */
    static Bitmap blurred;
    private int day = -1;
    private boolean loading;
    private float shown;
    private final Paint sharp = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint soft = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds = new RectF();
    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density = getResources().getDisplayMetrics().density;
    private Runnable changed;
    private final boolean light;

    Wallpaper(Context context) {
        super(context);
        light = Light.isOn(context);
        tint.setColor(light ? FLAT : TINT);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(0.8f * density);
    }

    /** @param listener runs when the glass has to be drawn again */
    void onChange(Runnable listener) {
        changed = listener;
    }

    /** Reads the picture of today, unless it is here already. */
    void load() {
        Calendar now = Calendar.getInstance();
        final int today = light ? 0 : now.get(Calendar.YEAR) * 366 + now.get(Calendar.DAY_OF_YEAR);
        if (loading || picture != null && day == today) {
            return;
        }
        loading = true;
        // A hardware bitmap lives only in graphics memory, instead of there and in the app's.
        final boolean hardware = isHardwareAccelerated();
        new Thread("wallpaper") {
            @Override
            public void run() {
                final Bitmap[] found = light ? readLight(getContext(), hardware)
                        : read(getContext(), today % Scenery.COUNT, hardware);
                post(new Runnable() {
                    @Override
                    public void run() {
                        loading = false;
                        if (found != null) {
                            show(found[0], found[1], today);
                        }
                    }
                });
            }
        }.start();
    }

    private void show(Bitmap newPicture, Bitmap newBlurred, int today) {
        picture = newPicture;
        blurred = newBlurred;
        day = today;
        if (light) {
            shown = 1;
            invalidate();
            return;
        }
        glass.setShader(new BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        shown = 0;
        ValueAnimator appear = ValueAnimator.ofFloat(0, 1);
        appear.setDuration(300);
        appear.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                shown = (Float) animation.getAnimatedValue();
                invalidate();
            }
        });
        appear.start();
        if (changed != null) {
            changed.run();
        }
    }

    /** Lets go of the sharp picture until the next {@link #load}. */
    void release() {
        picture = null;
    }

    /** From the files, after painting them the first time. Null when neither works. */
    static Bitmap[] read(Context context, int which, boolean hardware) {
        File file = new File(context.getCacheDir(), "scenery-" + Scenery.VERSION + "-" + which + ".png");
        File small = new File(context.getCacheDir(), "scenery-" + Scenery.VERSION + "-" + which + "-glass.png");
        try {
            if (!file.exists() || !small.exists()) {
                Bitmap painted = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
                painted.setHasAlpha(false);
                Scenery.paint(which, painted);
                save(Scenery.blur(painted), small);
                save(painted, file);
                painted.recycle();
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inPreferredConfig = hardware ? Bitmap.Config.HARDWARE : Bitmap.Config.ARGB_8888;
            Bitmap picture = BitmapFactory.decodeFile(file.getPath(), options);
            Bitmap blurred = BitmapFactory.decodeFile(small.getPath());
            if (picture != null && blurred != null) {
                return new Bitmap[] {picture, blurred};
            }
            // Damaged, so that the next time paints them again.
            file.delete();
            small.delete();
        } catch (IOException | OutOfMemoryError e) {
            Log.w("NirTV", "wallpaper: " + e);
        }
        return null;
    }

    /** One picture for all days, at half the size in each direction, and nothing blurred. */
    private static Bitmap[] readLight(Context context, boolean hardware) {
        File file = new File(context.getCacheDir(), "scenery-" + Scenery.VERSION + "-light.png");
        try {
            if (!file.exists()) {
                Bitmap painted = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
                painted.setHasAlpha(false);
                Scenery.paint(0, painted);
                Bitmap half = Bitmap.createScaledBitmap(painted, W / 2, H / 2, true);
                painted.recycle();
                save(half, file);
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inPreferredConfig = hardware ? Bitmap.Config.HARDWARE : Bitmap.Config.ARGB_8888;
            Bitmap picture = BitmapFactory.decodeFile(file.getPath(), options);
            if (picture != null) {
                return new Bitmap[] {picture, null};
            }
            file.delete();
        } catch (IOException | OutOfMemoryError e) {
            Log.w("NirTV", "wallpaper: " + e);
        }
        return null;
    }

    /** Under another name first, since the box can lose power at any moment. */
    private static void save(Bitmap bitmap, File file) throws IOException {
        File part = new File(file.getPath() + ".part");
        try (FileOutputStream out = new FileOutputStream(part)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        if (!part.renameTo(file)) {
            throw new IOException("cannot rename " + part);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        bounds.set(0, 0, getWidth(), getHeight());
        canvas.drawColor(0xFF07090F);
        if (blurred != null && (picture == null || shown < 1)) {
            canvas.drawBitmap(blurred, null, bounds, soft);
        }
        if (picture != null) {
            sharp.setAlpha(Math.round(255 * shown));
            canvas.drawBitmap(picture, null, bounds, sharp);
        }
    }

    /**
     * Draws a pane of glass over this view.
     *
     * @param left where the canvas begins, within this view
     */
    void pane(Canvas canvas, RectF pane, float corner, float left, float top) {
        if (blurred != null) {
            if (glass.getShader() == null) {
                // Read for an earlier home screen, and this one has not read its own yet.
                glass.setShader(new BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            }
            Matrix place = new Matrix();
            place.setScale((float) getWidth() / blurred.getWidth(), (float) getHeight() / blurred.getHeight());
            place.postTranslate(-left, -top);
            glass.getShader().setLocalMatrix(place);
            canvas.drawRoundRect(pane, corner, corner, glass);
        }
        canvas.drawRoundRect(pane, corner, corner, tint);
        // Light falls on it from above.
        edge.setShader(new LinearGradient(0, pane.top, 0, pane.bottom,
                new int[] {0x52FFFFFF, 0x1CFFFFFF, 0x14FFFFFF}, new float[] {0, 0.25f, 1}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(pane, corner, corner, edge);
    }
}
