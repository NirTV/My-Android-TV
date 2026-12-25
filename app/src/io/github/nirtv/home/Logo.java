package io.github.nirtv.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

/**
 * An app's logo as the home screen shows it: one shape that is white, or the app's own colour when it is
 * selected. The shape comes from the app itself, or from an icon that is made of two colours only. Any other
 * icon stays as it is, in a circle.
 */
final class Logo {
    /** For apps without a colour of their own. */
    static final int LIGHT = 0xFFDFE6F2;
    private static final int PLATE = 0xFF2B2C2F;
    /** The icon is looked at in this size. */
    private static final int S = 216;

    /** The shape, cut to its edges, in the alpha channel only. Null when the icon has more colours. */
    final Bitmap shape;
    /** The icon as it is. Null when there is a shape. */
    final Bitmap picture;
    /** The app's own colour, bright enough to shine. */
    final int color;

    private Logo(Bitmap shape, Bitmap picture, int color) {
        this.shape = shape;
        this.picture = picture;
        this.color = color;
    }

    /** @param icon null for an app that is not installed */
    static Logo of(Context context, Drawable icon) {
        if (icon == null) {
            return new Logo(cut(alpha(draw(context.getDrawable(R.drawable.download), 0))), null, LIGHT);
        }
        int[] pixels = icon instanceof AdaptiveIconDrawable
                ? draw(((AdaptiveIconDrawable) icon).getBackground(), ((AdaptiveIconDrawable) icon).getForeground())
                : draw(icon, 0);
        int color = color(pixels);
        Bitmap shape = null;
        if (Build.VERSION.SDK_INT >= 33 && icon instanceof AdaptiveIconDrawable
                && ((AdaptiveIconDrawable) icon).getMonochrome() != null) {
            shape = cut(alpha(draw(((AdaptiveIconDrawable) icon).getMonochrome(), extra())));
        }
        if (shape == null) {
            int[] found = shape(pixels);
            shape = found == null ? null : cut(found);
        }
        return new Logo(shape, shape == null ? circle(icon, S) : null, color);
    }

    /** The two layers of an adaptive icon reach a quarter beyond the visible part on every side. */
    private static int extra() {
        return Math.round(S * AdaptiveIconDrawable.getExtraInsetFraction());
    }

    private static int[] draw(Drawable icon, int extra) {
        return pixels(extra, icon);
    }

    private static int[] draw(Drawable background, Drawable foreground) {
        return pixels(extra(), background, foreground);
    }

    private static int[] pixels(int extra, Drawable... layers) {
        Bitmap bitmap = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        for (Drawable layer : layers) {
            if (layer != null) {
                Rect before = layer.copyBounds();
                layer.setBounds(-extra, -extra, S + extra, S + extra);
                layer.draw(canvas);
                layer.setBounds(before);
            }
        }
        int[] pixels = new int[S * S];
        bitmap.getPixels(pixels, 0, S, 0, 0, S, S);
        bitmap.recycle();
        return pixels;
    }

    private static int[] alpha(int[] pixels) {
        int[] alpha = new int[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            alpha[i] = Color.alpha(pixels[i]);
        }
        return alpha;
    }

    /**
     * How much of the logo is in each pixel, 0 to 255, for an icon that is one colour on another, or one
     * colour on nothing. Every pixel has to lie between the two, or this is null: no shape is ever guessed.
     */
    static int[] shape(int[] pixels) {
        int clear = 0;
        int inside = 0;
        for (int i = 0; i < pixels.length; i++) {
            float x = i % S - S / 2f;
            float y = i / S - S / 2f;
            if (x * x + y * y < 0.4f * S * 0.4f * S) {
                inside++;
                clear += Color.alpha(pixels[i]) < 128 ? 1 : 0;
            }
        }
        boolean onPlate = clear < inside * 0.12f;
        int plate = common(pixels, onPlate, 0, false);
        int logo = common(pixels, false, plate, true);
        if (!onPlate) {
            // A shape on nothing. White inside it is a hole, as in a play button.
            boolean holes = Color.red(logo) > 235 && Color.green(logo) > 235 && Color.blue(logo) > 235;
            if (distance(plate, logo) > 60 && !holes) {
                return null;
            }
            if (distance(plate, logo) <= 60) {
                return alpha(pixels);
            }
        } else if (distance(plate, logo) <= 60) {
            return null;
        }
        int[] shape = new int[pixels.length];
        float r = Color.red(logo) - Color.red(plate);
        float g = Color.green(logo) - Color.green(plate);
        float b = Color.blue(logo) - Color.blue(plate);
        float length = r * r + g * g + b * b;
        int others = 0;
        int solid = 0;
        long sum = 0;
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            int alpha = Color.alpha(p);
            if (alpha < 8) {
                continue;
            }
            float pr = Color.red(p) - Color.red(plate);
            float pg = Color.green(p) - Color.green(plate);
            float pb = Color.blue(p) - Color.blue(plate);
            float part = (pr * r + pg * g + pb * b) / length;
            float off = (float) Math.sqrt((pr - part * r) * (pr - part * r) + (pg - part * g) * (pg - part * g)
                    + (pb - part * b) * (pb - part * b));
            if (alpha > 200) {
                solid++;
                others += off > 32 || part < -0.2f || part > 1.25f ? 1 : 0;
            }
            float amount = Math.max(0, Math.min(1, onPlate ? part : 1 - part));
            // The plate is seldom perfectly even.
            amount = Math.max(0, (amount - 0.06f) / 0.94f);
            shape[i] = Math.round(alpha * amount);
            sum += shape[i];
        }
        float covered = sum / 255f / pixels.length;
        return solid == 0 || others > solid * 0.03f || covered < 0.006f || covered > 0.75f ? null : shape;
    }

    /**
     * The most common colour among solid pixels.
     *
     * @param ring looks only at a ring near the edge, where a plate shows and a logo does not
     * @param far prefers what is far from the other colour, and leaves out what is rare
     */
    private static int common(int[] pixels, boolean ring, int other, boolean far) {
        int[] count = new int[4096];
        long[][] sums = new long[4096][];
        int all = 0;
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            float x = i % S - S / 2f;
            float y = i / S - S / 2f;
            float d = x * x + y * y;
            if (Color.alpha(p) < 200 || ring && (d < 0.38f * S * 0.38f * S || d > 0.43f * S * 0.43f * S)) {
                continue;
            }
            int bucket = Color.red(p) >> 4 << 8 | Color.green(p) >> 4 << 4 | Color.blue(p) >> 4;
            if (sums[bucket] == null) {
                sums[bucket] = new long[3];
            }
            count[bucket]++;
            all++;
            sums[bucket][0] += Color.red(p);
            sums[bucket][1] += Color.green(p);
            sums[bucket][2] += Color.blue(p);
        }
        int best = other;
        float most = 0;
        for (int i = 0; i < count.length; i++) {
            if (count[i] == 0 || far && count[i] < all * 0.004f) {
                continue;
            }
            int color = Color.rgb((int) (sums[i][0] / count[i]), (int) (sums[i][1] / count[i]), (int) (sums[i][2] / count[i]));
            float score = far ? distance(color, other) : count[i];
            if (score > most) {
                most = score;
                best = color;
            }
        }
        return best;
    }

    private static float distance(int a, int b) {
        int r = Color.red(a) - Color.red(b);
        int g = Color.green(a) - Color.green(b);
        int bl = Color.blue(a) - Color.blue(b);
        return (float) Math.sqrt(r * r + g * g + bl * bl);
    }

    /** The strongest hue of an icon, made bright, or {@link #LIGHT} when it is black, white and grey. */
    static int color(int[] pixels) {
        float[] weight = new float[24];
        float[][] sums = new float[24][3];
        float[] hsv = new float[3];
        int solid = 0;
        for (int p : pixels) {
            if (Color.alpha(p) < 200) {
                continue;
            }
            solid++;
            Color.colorToHSV(p, hsv);
            float strength = hsv[1] * hsv[2];
            if (strength < 0.25f) {
                continue;
            }
            int bin = (int) (hsv[0] / 15) % 24;
            weight[bin] += strength;
            sums[bin][0] += strength * Color.red(p);
            sums[bin][1] += strength * Color.green(p);
            sums[bin][2] += strength * Color.blue(p);
        }
        int best = 0;
        for (int i = 1; i < 24; i++) {
            best = weight[i] > weight[best] ? i : best;
        }
        if (weight[best] < solid * 0.01f || solid == 0) {
            return LIGHT;
        }
        Color.colorToHSV(Color.rgb(Math.round(sums[best][0] / weight[best]), Math.round(sums[best][1] / weight[best]),
                Math.round(sums[best][2] / weight[best])), hsv);
        hsv[1] = Math.min(hsv[1], 0.82f);
        hsv[2] = Math.max(hsv[2], 0.96f);
        return Color.HSVToColor(hsv);
    }

    /** The part of the picture that has the shape in it, null when it is empty. */
    private static Bitmap cut(int[] alpha) {
        int left = S;
        int top = S;
        int right = -1;
        int bottom = -1;
        for (int i = 0; i < alpha.length; i++) {
            if (alpha[i] > 40) {
                left = Math.min(left, i % S);
                right = Math.max(right, i % S);
                top = Math.min(top, i / S);
                bottom = i / S;
            }
        }
        if (right < left) {
            return null;
        }
        int width = right - left + 1;
        int height = bottom - top + 1;
        int[] white = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                white[y * width + x] = alpha[(top + y) * S + left + x] << 24 | 0xFFFFFF;
            }
        }
        return Bitmap.createBitmap(white, width, height, Bitmap.Config.ARGB_8888).extractAlpha();
    }

    /** The icon as Android itself draws it, cut to a circle. */
    static Bitmap circle(Drawable icon, int size) {
        if (icon instanceof AdaptiveIconDrawable) {
            // The two layers reach a quarter beyond the visible part on every side.
            AdaptiveIconDrawable layers = (AdaptiveIconDrawable) icon;
            int extra = Math.round(size * AdaptiveIconDrawable.getExtraInsetFraction());
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(PLATE);
            for (Drawable layer : new Drawable[] {layers.getBackground(), layers.getForeground()}) {
                if (layer != null) {
                    layer.setBounds(-extra, -extra, size + extra, size + extra);
                    layer.draw(canvas);
                }
            }
            return bitmap;
        }
        // An older icon: a full square can fill the circle, any other shape is set on a plate.
        Bitmap full = onPlate(icon, 1, size, 0);
        int inset = Math.max(1, size / 20);
        boolean square = Color.alpha(full.getPixel(inset, inset)) == 255
                && Color.alpha(full.getPixel(size - inset, size - inset)) == 255;
        return square ? full : onPlate(icon, 0.72f, size);
    }

    static Bitmap onPlate(Drawable icon, float part, int size) {
        return onPlate(icon, part, size, PLATE);
    }

    private static Bitmap onPlate(Drawable icon, float part, int size, int plate) {
        int inset = Math.round(size * (1 - part) / 2);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(plate);
        icon.setBounds(inset, inset, size - inset, size - inset);
        icon.draw(canvas);
        return bitmap;
    }
}
