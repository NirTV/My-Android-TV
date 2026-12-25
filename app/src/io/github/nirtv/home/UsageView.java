package io.github.nirtv.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;

/**
 * Running apps as round logos, heaviest first from the right. The ring around each is as long as its
 * memory next to the heaviest one's, and the selected app has the home screen's light around it.
 */
final class UsageView extends ViewGroup {
    interface Listener {
        void onOpen(Usage.App app);
    }

    private static final int COLUMNS = 6;
    private static final int CELL_HEIGHT = 158;
    private static final int RING = 92;
    private static final int RING_TOP = 12;
    private static final int LOGO = 72;
    private static final float THICK = 5;
    /** The light's circle, just outside the ring. */
    private static final int LIGHT = 100;

    private final float density;
    private final Halo halo;
    private List<Usage.App> apps = new ArrayList<>();
    private Listener listener;
    private int selected;
    private boolean armed;
    /** Keeps the light off the ring, whose length has to stay readable. */
    private final Path inside = new Path();

    UsageView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        halo = new Halo(LIGHT * density, LIGHT * density, LIGHT * density / 2, density);
        inside.addCircle(0, 0, (RING / 2f + 1) * density, Path.Direction.CW);
        setDefaultFocusHighlightEnabled(false);
        setWillNotDraw(false);
        setClipChildren(false);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    void show(List<Usage.App> newApps) {
        apps = newApps;
        selected = Math.max(0, Math.min(selected, apps.size() - 1));
        removeAllViews();
        int heaviest = 1;
        for (Usage.App app : apps) {
            if (app.packageName != null) {
                heaviest = Math.max(heaviest, app.megabytes);
            }
        }
        for (Usage.App app : apps) {
            addView(new Cell(getContext(), app, Math.min(1f, app.megabytes / (float) heaviest)));
        }
        setFocusable(!apps.isEmpty());
        setFocusableInTouchMode(!apps.isEmpty());
        describe();
        requestLayout();
        invalidate();
    }

    private void describe() {
        Usage.App app = apps.isEmpty() ? null : apps.get(selected);
        setContentDescription(app == null ? null : app.label + ", " + app.megabytes + " MB");
    }

    private boolean select(int next) {
        if (next < 0 || next >= apps.size()) {
            return false;
        }
        getChildAt(selected).invalidate();
        selected = next;
        getChildAt(selected).invalidate();
        place();
        describe();
        invalidate();
        return true;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        int column = selected % COLUMNS;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return column == COLUMNS - 1 || select(selected + 1) || true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return column == 0 || select(selected - 1) || true;
            case KeyEvent.KEYCODE_DPAD_UP:
                return select(selected - COLUMNS) || super.onKeyDown(keyCode, event);
            case KeyEvent.KEYCODE_DPAD_DOWN:
                // A shorter last row is still reached from above its empty places.
                boolean below = selected / COLUMNS < (apps.size() - 1) / COLUMNS;
                return !below || select(Math.min(selected + COLUMNS, apps.size() - 1));
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                armed |= event.getRepeatCount() == 0;
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode != KeyEvent.KEYCODE_DPAD_CENTER && keyCode != KeyEvent.KEYCODE_ENTER) {
            return super.onKeyUp(keyCode, event);
        }
        if (armed && !apps.isEmpty()) {
            listener.onOpen(apps.get(selected));
        }
        armed = false;
        return true;
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction, Rect previous) {
        super.onFocusChanged(focused, direction, previous);
        armed = false;
        if (getChildCount() > 0) {
            getChildAt(selected).invalidate();
        }
        invalidate();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        armed = false;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
        int w = MeasureSpec.makeMeasureSpec(getMeasuredWidth() / COLUMNS, MeasureSpec.EXACTLY);
        int h = MeasureSpec.makeMeasureSpec(Math.round(CELL_HEIGHT * density), MeasureSpec.EXACTLY);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(w, h);
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) {
            View cell = getChildAt(i);
            cell.layout(0, 0, cell.getMeasuredWidth(), cell.getMeasuredHeight());
        }
        place();
    }

    private void place() {
        // Two rows are on screen. The first of them is the one above the selected app, when there is one.
        int rows = (apps.size() + COLUMNS - 1) / COLUMNS;
        int first = Math.max(0, Math.min(selected / COLUMNS - 1, rows - 2));
        for (int i = 0; i < getChildCount(); i++) {
            View cell = getChildAt(i);
            cell.setTranslationX(getWidth() - (i % COLUMNS + 1) * cell.getWidth());
            cell.setTranslationY((i / COLUMNS - first) * cell.getHeight());
            int row = i / COLUMNS - first;
            cell.setVisibility(row == 0 || row == 1 ? VISIBLE : INVISIBLE);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!isFocused() || getChildCount() == 0) {
            return;
        }
        View cell = getChildAt(selected);
        canvas.save();
        canvas.translate(cell.getTranslationX() + cell.getWidth() / 2f,
                cell.getTranslationY() + (RING_TOP + RING / 2f) * density);
        canvas.clipOutPath(inside);
        halo.draw(canvas, 1, -1); // Still, since moving it would use the memory and time that this window measures.
        canvas.restore();
    }

    private final class Cell extends View {
        private final Usage.App app;
        private final float share;
        private final Paint logo = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint ring;
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        Cell(Context context, Usage.App app, float share) {
            super(context);
            this.app = app;
            this.share = share;
            ring = ring(density, RING, app.packageName == null);
            Bitmap picture = app.icon == null
                    ? Logo.onPlate(context.getDrawable(R.drawable.google_home), 0.42f, Math.round(LOGO * density))
                    : Logo.circle(app.icon, Math.round(LOGO * density));
            logo.setShader(new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            text.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boolean lit = UsageView.this.isFocused() && getChildAt(selected) == this;
            float middle = getWidth() / 2f;
            canvas.save();
            canvas.translate(middle - RING * density / 2, RING_TOP * density);
            drawRing(canvas, ring, density, RING, share);
            float inset = (RING - LOGO) * density / 2;
            canvas.translate(inset, inset);
            canvas.drawCircle(LOGO * density / 2, LOGO * density / 2, LOGO * density / 2, logo);
            canvas.restore();

            text.setTypeface(Ui.medium(getContext()));
            text.setTextSize(18 * density);
            text.setColor(lit ? 0xFFFFFFFF : Ui.TEXT);
            canvas.drawText(app.megabytes + " MB", middle, (RING_TOP + RING + 23) * density, text);
            text.setTextSize(13 * density);
            text.setColor(lit ? Ui.TEXT : Ui.DIM);
            float space = getWidth() - 28 * density;
            String name = text.measureText(app.label) > space ? app.label.replace(" של Xiaomi", "") : app.label;
            name = TextUtils.ellipsize(name, text, space, TextUtils.TruncateAt.END).toString();
            canvas.drawText(name, middle, (RING_TOP + RING + 42) * density, text);
        }
    }

    /** The paint of a ring in the light's four colours, or in grey. */
    static Paint ring(float density, float size, boolean grey) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        if (grey) {
            paint.setColor(0xFF80868B);
        } else {
            paint.setShader(new SweepGradient(size * density / 2, size * density / 2, Halo.LINE, Halo.PLACES));
        }
        return paint;
    }

    /** From the top, clockwise. The track shows how much is missing from a full ring. */
    static void drawRing(Canvas canvas, Paint paint, float density, float size, float share) {
        float thick = THICK * size / RING * density;
        float edge = thick / 2;
        Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(thick);
        track.setColor(Ui.CONTROL);
        canvas.drawCircle(size * density / 2, size * density / 2, size * density / 2 - edge, track);
        paint.setStrokeWidth(thick);
        canvas.drawArc(edge, edge, size * density - edge, size * density - edge, -90, 360 * share, false, paint);
    }
}
