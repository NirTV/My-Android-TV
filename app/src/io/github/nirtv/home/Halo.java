package io.github.nirtv.home;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.Build;
import java.util.Random;

/**
 * Light around the selected card, in Google's four colours: a thin line on the card's outline and
 * a glow outside it. It turns slowly, and the glow swells and fades by random amounts at random moments.
 */
final class Halo {
    /** How far the light reaches beyond the card, in dp. */
    private static final int REACH = 84;
    /** The glow has no fine detail, so it is kept at a fraction of the screen's resolution. */
    private static final int REDUCE = 4;
    /** Clockwise from the right: blue, red, yellow, green. Each side of the card is mostly one colour. */
    private static final int[] GLOW = {0xCC4285F4, 0xCC4285F4, 0xF2EA4335, 0xF2EA4335, 0x99FBBC04, 0x99FBBC04, 0xFF34A853,
            0xFF34A853, 0xCC4285F4};
    static final int[] LINE = {0xFF6FA3FF, 0xFF6FA3FF, 0xFFFF6A5C, 0xFFFF6A5C, 0xFFFFD04A, 0xFFFFD04A, 0xFF5AD07C,
            0xFF5AD07C, 0xFF6FA3FF};
    static final float[] PLACES = {0, 0.08f, 0.18f, 0.34f, 0.44f, 0.56f, 0.66f, 0.9f, 1};
    private static final float LINE_DP = 1.8f;
    private static final double TURN_SECONDS = 9;
    private static final float WEAKEST = 0.35f;
    private static final float REST = 0.8f;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader light;
    private final Shader lineLight;
    private final float corner;
    private final float edge;
    private final float thick;
    private final Matrix turn = new Matrix();
    private final Random random = new Random();
    private final float width;
    private final float height;
    private float from = REST;
    private float to = REST;
    private double fromTime;
    private double toTime;

    /** @param corner the card's corner radius; all sizes in px */
    Halo(float cardWidth, float cardHeight, float corner, float density) {
        this.corner = corner;
        edge = REACH * density;
        thick = LINE_DP * density;
        width = cardWidth + 2 * REACH * density;
        height = cardHeight + 2 * REACH * density;
        BitmapShader shape = new BitmapShader(glow(cardWidth, cardHeight, corner, density),
                Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        if (Build.VERSION.SDK_INT >= 33) {
            // The paint's own smoothing does not reach a shader inside another one.
            shape.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        }
        Matrix enlarge = new Matrix();
        enlarge.setScale(REDUCE, REDUCE);
        shape.setLocalMatrix(enlarge);
        light = new SweepGradient(width / 2, height / 2, GLOW, PLACES);
        lineLight = new SweepGradient(width / 2, height / 2, LINE, PLACES);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(thick);
        line.setShader(lineLight);
        paint.setShader(new ComposeShader(light, shape, PorterDuff.Mode.DST_IN));
    }

    private static Bitmap glow(float cardWidth, float cardHeight, float corner, float density) {
        float reach = REACH * density;
        int w = (int) Math.ceil((cardWidth + 2 * reach) / REDUCE);
        int h = (int) Math.ceil((cardHeight + 2 * reach) / REDUCE);
        // The fraction lost in rounding is given back at random, so that no steps show on black.
        Random dither = new Random(1);
        int[] pixels = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                // Distance from the card's rounded outline.
                double dx = Math.max(0, Math.abs((x + 0.5) * REDUCE - reach - cardWidth / 2) - cardWidth / 2 + corner);
                double dy = Math.max(0, Math.abs((y + 0.5) * REDUCE - reach - cardHeight / 2) - cardHeight / 2 + corner);
                double away = Math.max(0, Math.hypot(dx, dy) - corner) / density;
                double rest = Math.max(0, 1 - away / REACH);
                double alpha = (0.55 * Math.exp(-away / 5) + 0.38 * Math.exp(-away / 24)) * rest;
                pixels[y * w + x] = (int) (alpha * 255 + dither.nextFloat()) << 24 | 0xFFFFFF;
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
    }

    /**
     * Draws the light centred on the canvas origin.
     *
     * @param seconds a running clock, or a negative number to keep the light still
     */
    void draw(Canvas canvas, float amount, double seconds) {
        float strength = seconds < 0 ? REST : strength(seconds);
        turn.setRotate(seconds < 0 ? 0 : (float) (seconds / TURN_SECONDS % 1 * 360), width / 2, height / 2);
        light.setLocalMatrix(turn);
        lineLight.setLocalMatrix(turn);
        paint.setAlpha(Math.round(255 * amount * strength));
        canvas.save();
        canvas.translate(-width / 2, -height / 2);
        canvas.drawRect(0, 0, width, height, paint);
        // Just outside the card, which covers what is under it.
        float out = edge - thick / 2;
        line.setAlpha(Math.round(255 * amount * (0.6f + 0.4f * strength)));
        canvas.drawRoundRect(out, out, width - out, height - out, corner + thick / 2, corner + thick / 2, line);
        canvas.restore();
    }

    private float strength(double now) {
        if (now >= toTime) {
            from = to;
            fromTime = now;
            to = WEAKEST + (1 - WEAKEST) * random.nextFloat();
            toTime = now + 0.6 + 1.6 * random.nextDouble();
        }
        float part = (float) ((now - fromTime) / (toTime - fromTime));
        return from + (to - from) * part * part * (3 - 2 * part);
    }
}
