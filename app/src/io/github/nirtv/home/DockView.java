package io.github.nirtv.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The apps in a row on a pane of glass. The selected one is large, in its own colour and light, with its
 * name above. With more than seven apps the row slides. Draws only while something changes.
 */
final class DockView extends View {
    interface Listener {
        void onSelected(Apps.App app);

        /** @param tile where it is on the screen */
        void onOpen(Apps.App app, Rect tile);

        void onMenu(Apps.App app);

        /** The held app changed places with the one beside it. */
        void onSwapped(Apps.App held, Apps.App other);

        /** An app was picked up or put down. */
        void onHeld(boolean held);
    }

    /** Sizes and places in dp, on a screen of 960 by 540. */
    private static final int DOCK_TOP = 293;
    private static final int DOCK_HEIGHT = 126;
    private static final int DOCK_CORNER = 30;
    private static final int DOCK_PADDING = 9;
    private static final int WIDTH = 103;
    private static final int HEIGHT = 84;
    private static final int CORNER = 20;
    private static final int BIG_WIDTH = 170;
    private static final int BIG_HEIGHT = 142;
    private static final int BIG_CORNER = 28;
    private static final int GAP = 11;
    private static final int NAME_BASELINE = 256;
    private static final int NAME_SIZE = 42;
    private static final int SLOTS = 7;
    /** How far a held app is lifted. */
    private static final int LIFT = 14;
    private static final int LOGO = 40;
    private static final int BIG_LOGO = 76;
    private static final int PICTURE = 56;
    private static final int BIG_PICTURE = 94;
    private static final int WHITE = 0xFFEEF1F6;
    /** The light around the selected app reaches this far, and is kept in half a pixel for each dp. */
    private static final int GLOW = 120;
    private static final float GLOW_SCALE = 0.5f;

    /** An app, where it is now, where it comes from and where it goes. */
    private static final class Tile {
        final Apps.App app;
        final Logo logo;
        final Paint round;
        /** The middle, how large it is from 0 to 1, how visible, and how high it is lifted. */
        final float[] now = new float[4];
        final float[] from = new float[4];
        final float[] to = new float[4];

        Tile(Context context, Apps.App app) {
            this.app = app;
            logo = Logo.of(context, app.icon);
            round = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            if (logo.picture != null) {
                round.setShader(new BitmapShader(logo.picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            }
        }
    }

    private final float density = getResources().getDisplayMetrics().density;
    private final Wallpaper wallpaper;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint light = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint shape = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint name = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    /** Null in the light look. */
    private final Bitmap glow;
    private final List<Tile> tiles = new ArrayList<>();
    private List<Apps.App> apps = new ArrayList<>();
    private Listener listener;
    private ValueAnimator slide;
    private int selected;
    /** The first app that is on the glass, when there are more than fit. */
    private int first;
    private boolean menuShown;
    private boolean armed;
    /** OK picks up the selected app instead of opening it. */
    private boolean arranging;
    /** The selected app moves with the arrows. */
    private boolean held;

    DockView(Context context, Wallpaper wallpaper) {
        super(context);
        this.wallpaper = wallpaper;
        glow = Light.isOn(context) ? null : glow();
        setDefaultFocusHighlightEnabled(false);
        line.setStyle(Paint.Style.STROKE);
        name.setTypeface(Ui.medium(context));
        name.setTextSize(NAME_SIZE * density);
        name.setLetterSpacing(-0.012f);
        name.setTextAlign(Paint.Align.CENTER);
        name.setShadowLayer(12 * density, 0, density, 0x80000000);
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Shows these apps with one of them selected, or the first when it is not there. */
    void show(List<Apps.App> newApps, String chosen) {
        stop();
        hold(false);
        apps = newApps;
        selected = 0;
        first = 0;
        tiles.clear();
        for (int i = 0; i < apps.size(); i++) {
            tiles.add(new Tile(getContext(), apps.get(i)));
            // The picture of it is enough from here on.
            apps.get(i).icon = null;
            if (apps.get(i).packageName.equals(chosen)) {
                selected = i;
            }
        }
        // Also in touch mode, which a window may report until it is on screen.
        setFocusable(!apps.isEmpty());
        setFocusableInTouchMode(!apps.isEmpty());
        announce();
        jump();
    }

    Apps.App selected() {
        return apps.isEmpty() ? null : apps.get(selected);
    }

    void toStart() {
        select(0);
    }

    /** @param on whether OK moves apps rather than opens them */
    void arrange(boolean on) {
        arranging = on;
        hold(false);
    }

    boolean isArranging() {
        return arranging;
    }

    boolean isHolding() {
        return held;
    }

    void hold(boolean hold) {
        if (held != hold) {
            held = hold;
            slide();
            listener.onHeld(hold);
        }
    }

    private void select(int next) {
        if (next != selected && !apps.isEmpty()) {
            selected = next;
            announce();
            slide();
        }
    }

    /** @param by 1 is to the next app, on the left. @param again whether the key is being held down */
    private boolean step(int by, boolean again) {
        int next = selected + by;
        if (held) {
            if (next >= 0 && next < apps.size()) {
                Apps.App other = apps.get(next);
                Collections.swap(apps, selected, next);
                Collections.swap(tiles, selected, next);
                selected = next;
                slide();
                listener.onSwapped(selected(), other);
            }
            return true;
        }
        if (next < 0 || next >= apps.size()) {
            // From one end to the other, but not while running along the row.
            if (again || apps.size() < 3) {
                return true;
            }
            next = Math.floorMod(next, apps.size());
        }
        select(next);
        return true;
    }

    private void announce() {
        Apps.App app = selected();
        setContentDescription(app == null ? null : app.label);
        if (listener != null) {
            listener.onSelected(app);
        }
    }

    /** Where every app belongs now. */
    private void plan() {
        int count = tiles.size();
        int seen = Math.min(SLOTS, count);
        // With one more in sight on each side of the selected app, as long as there is one.
        first = Math.max(Math.min(first, selected - 1), selected + 2 - SLOTS);
        first = Math.max(0, Math.min(first, count - seen));
        float width = seen * WIDTH + (BIG_WIDTH - WIDTH) + (seen - 1) * GAP;
        float right = getWidth() / 2f + width * density / 2;
        for (int i = 0; i < count; i++) {
            Tile tile = tiles.get(i);
            float before = (i - first) * (WIDTH + GAP) + (i > selected ? BIG_WIDTH - WIDTH : 0);
            tile.to[0] = right - (before + (i == selected ? BIG_WIDTH : WIDTH) / 2f) * density;
            tile.to[1] = i == selected ? 1 : 0;
            tile.to[2] = i >= first && i < first + seen ? 1 : 0;
            tile.to[3] = held && i == selected ? 1 : 0;
        }
    }

    private void jump() {
        plan();
        for (Tile tile : tiles) {
            System.arraycopy(tile.to, 0, tile.now, 0, 4);
        }
        invalidate();
    }

    private void slide() {
        stop();
        plan();
        if (glow == null || !ValueAnimator.areAnimatorsEnabled() || !isAttachedToWindow()) {
            jump();
            return;
        }
        for (Tile tile : tiles) {
            System.arraycopy(tile.now, 0, tile.from, 0, 4);
        }
        slide = ValueAnimator.ofFloat(0, 1);
        slide.setDuration(240);
        slide.setInterpolator(new DecelerateInterpolator(1.8f));
        slide.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float part = (Float) animation.getAnimatedValue();
                for (Tile tile : tiles) {
                    for (int i = 0; i < 4; i++) {
                        tile.now[i] = tile.from[i] + (tile.to[i] - tile.from[i]) * part;
                    }
                }
                invalidate();
            }
        });
        slide.start();
    }

    private void stop() {
        if (slide != null) {
            slide.cancel();
            slide = null;
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return step(1, event.getRepeatCount() > 0);
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return step(-1, event.getRepeatCount() > 0);
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (event.getRepeatCount() == 0) {
                    armed = true;
                    menuShown = false;
                    event.startTracking();
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (!held && !arranging) {
                    listener.onMenu(selected());
                }
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

    @Override
    public boolean onKeyLongPress(int keyCode, KeyEvent event) {
        if (!held && !arranging) {
            menuShown = true;
            listener.onMenu(selected());
        }
        return true;
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode != KeyEvent.KEYCODE_DPAD_CENTER && keyCode != KeyEvent.KEYCODE_ENTER) {
            return super.onKeyUp(keyCode, event);
        }
        // A press that began elsewhere, such as in a closed menu, must not open an app.
        if (armed && !menuShown && !event.isCanceled()) {
            if (held || arranging) {
                hold(!held);
            } else {
                Rect tile = new Rect();
                place(tiles.get(selected)).round(tile);
                listener.onOpen(selected(), tile);
            }
        }
        armed = false;
        return true;
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction, Rect previous) {
        super.onFocusChanged(focused, direction, previous);
        armed = false;
        if (!focused) {
            hold(false);
        }
        invalidate();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        armed = false;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        super.onSizeChanged(w, h, oldWidth, oldHeight);
        stop();
        jump();
    }

    private RectF place(Tile tile) {
        float big = tile.now[1];
        float width = mix(WIDTH, BIG_WIDTH, big) * density;
        float height = mix(HEIGHT, BIG_HEIGHT, big) * density;
        float middle = (DOCK_TOP + DOCK_HEIGHT / 2f - LIFT * tile.now[3]) * density;
        box.set(tile.now[0] - width / 2, middle - height / 2, tile.now[0] + width / 2, middle + height / 2);
        return box;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (tiles.isEmpty()) {
            return;
        }
        int seen = Math.min(SLOTS, tiles.size());
        float width = (seen * WIDTH + (BIG_WIDTH - WIDTH) + (seen - 1) * GAP + 2 * DOCK_PADDING) * density;
        RectF dock = new RectF((getWidth() - width) / 2, DOCK_TOP * density,
                (getWidth() + width) / 2, (DOCK_TOP + DOCK_HEIGHT) * density);
        wallpaper.pane(canvas, dock, DOCK_CORNER * density, getLeft(), getTop());
        // The larger one covers the others while they pass, and light covers only the glass.
        for (Tile tile : tiles) {
            if (tile.now[1] < 0.5f) {
                draw(canvas, tile);
            }
        }
        for (Tile tile : tiles) {
            if (tile.now[1] >= 0.5f) {
                draw(canvas, tile);
            }
        }
    }

    private void draw(Canvas canvas, Tile tile) {
        float seen = tile.now[2];
        if (seen <= 0.01f) {
            return;
        }
        float big = tile.now[1];
        float lit = isFocused() ? big : 0;
        RectF at = place(tile);
        float corner = mix(CORNER, BIG_CORNER, big) * density;
        if (lit > 0 && glow != null) {
            float around = GLOW * density;
            light.setColorFilter(new PorterDuffColorFilter(tile.logo.color, PorterDuff.Mode.SRC_IN));
            light.setAlpha(Math.round(255 * lit * seen));
            canvas.drawBitmap(glow, null,
                    new RectF(at.left - around, at.top - around, at.right + around, at.bottom + around), light);
        }
        // Glass when it is one of many, and nearly solid when it stands out.
        fill.setShader(null);
        fill.setColor(0xFFFFFF);
        fill.setAlpha(Math.round(19 * seen * (1 - big)));
        canvas.drawRoundRect(at, corner, corner, fill);
        fill.setShader(new LinearGradient(0, at.top, 0, at.bottom, 0xF5262C3A, 0xF5141821, Shader.TileMode.CLAMP));
        fill.setAlpha(Math.round(255 * big * seen));
        canvas.drawRoundRect(at, corner, corner, fill);
        line.setStrokeWidth(0.8f * density);
        line.setShader(new LinearGradient(0, at.top, 0, at.top + at.height() * 0.4f,
                0x40FFFFFF, 0x0AFFFFFF, Shader.TileMode.CLAMP));
        line.setAlpha(Math.round(255 * seen));
        canvas.drawRoundRect(at, corner, corner, line);
        if (lit > 0) {
            line.setShader(null);
            line.setStrokeWidth((glow == null ? 3 : 1.6f) * density);
            line.setColor(tile.logo.color);
            line.setAlpha(Math.round(255 * lit * seen));
            canvas.drawRoundRect(at, corner, corner, line);
        }
        drawLogo(canvas, tile, at, big, lit, seen);
        if (lit > 0.3f) {
            name.setColor(0xFFF2F4F8);
            name.setAlpha(Math.round(255 * (lit - 0.3f) / 0.7f));
            String fits = TextUtils.ellipsize(tile.app.label, name, 560 * density, TextUtils.TruncateAt.END).toString();
            float half = name.measureText(fits) / 2 + 44 * density;
            canvas.drawText(fits, Math.max(half, Math.min(getWidth() - half, at.centerX())),
                    (NAME_BASELINE - LIFT * tile.now[3]) * density, name);
        }
    }

    private void drawLogo(Canvas canvas, Tile tile, RectF at, float big, float lit, float seen) {
        if (tile.logo.shape == null) {
            float size = mix(PICTURE, BIG_PICTURE, big) * density;
            canvas.save();
            canvas.translate(at.centerX() - size / 2, at.centerY() - size / 2);
            canvas.scale(size / tile.logo.picture.getWidth(), size / tile.logo.picture.getWidth());
            float radius = tile.logo.picture.getWidth() / 2f;
            tile.round.setAlpha(Math.round(255 * seen));
            canvas.drawCircle(radius, radius, radius, tile.round);
            canvas.restore();
            return;
        }
        Bitmap logo = tile.logo.shape;
        float size = mix(LOGO, BIG_LOGO, big) * density;
        // A word may be wider than a sign, and then it is lower.
        float scale = Math.min(size / logo.getHeight(), size * 1.6f / logo.getWidth());
        if (logo.getWidth() > logo.getHeight()) {
            scale = Math.min(scale, size * 1.25f / (float) Math.sqrt((float) logo.getWidth() * logo.getHeight()));
        }
        float w = logo.getWidth() * scale / 2;
        float h = logo.getHeight() * scale / 2;
        shape.setColor(blend(WHITE, tile.logo.color, lit));
        shape.setAlpha(Math.round(255 * seen));
        canvas.drawBitmap(logo, null,
                new RectF(at.centerX() - w, at.centerY() - h, at.centerX() + w, at.centerY() + h), shape);
    }

    /** Soft light around the selected app, strong near it and faint far away, for any colour. */
    private static Bitmap glow() {
        Bitmap glow = Bitmap.createBitmap(Math.round((BIG_WIDTH + 2 * GLOW) * GLOW_SCALE),
                Math.round((BIG_HEIGHT + 2 * GLOW) * GLOW_SCALE), Bitmap.Config.ALPHA_8);
        Canvas canvas = new Canvas(glow);
        canvas.scale(GLOW_SCALE, GLOW_SCALE);
        RectF tile = new RectF(GLOW, GLOW, GLOW + BIG_WIDTH, GLOW + BIG_HEIGHT);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (float[] layer : new float[][] {{22, 0.6f}, {76, 0.42f}}) {
            // The filter is measured in the bitmap's own pixels.
            paint.setMaskFilter(new BlurMaskFilter(layer[0] * GLOW_SCALE, BlurMaskFilter.Blur.NORMAL));
            paint.setAlpha(Math.round(255 * layer[1]));
            canvas.drawRoundRect(tile, BIG_CORNER, BIG_CORNER, paint);
        }
        return glow;
    }

    private static float mix(float a, float b, float amount) {
        return a + (b - a) * amount;
    }

    private static int blend(int from, int to, float amount) {
        return Color.rgb(Math.round(mix(Color.red(from), Color.red(to), amount)),
                Math.round(mix(Color.green(from), Color.green(to), amount)),
                Math.round(mix(Color.blue(from), Color.blue(to), amount)));
    }
}
