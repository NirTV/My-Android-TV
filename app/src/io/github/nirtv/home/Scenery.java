package io.github.nirtv.home;

import android.graphics.Bitmap;
import java.util.Arrays;
import java.util.Random;

/** Paints the pictures for {@link Wallpaper}: dark sheets of light one over another, or a planet's horizon. */
final class Scenery {
    static final int WIDTH = 1920;
    static final int HEIGHT = 1080;
    static final int COUNT = 3;
    /** Raised when the pictures change, so that they are painted anew. */
    static final int VERSION = 1;

    private static final int GLASS_WIDTH = 320;
    private static final int GLASS_HEIGHT = 180;
    /** Distances are looked up in steps of a quarter of a pixel, instead of a few million exponents. */
    private static final int STEPS = 4;

    /** A sheet: the height of its edge, how it waves and tilts, the light on it, its own colour, how far light reaches. */
    private static final float[][] FOLDS = {
        {330, 120, 0.7f, 0.4f, -260, 0x3f8fb8, 0x0d1b2b, 150},
        {560, 110, 0.8f, 2.2f, 220, 0x3a6fd0, 0x0b1526, 170},
        {800, 90, 0.9f, 4.0f, -180, 0x2fa39a, 0x081a20, 150},
    };
    private static final float[][] DUNES = {
        {420, 70, 0.6f, 1.0f, -180, 0xd9824a, 0x2a1414, 190},
        {640, 90, 0.7f, 3.1f, 200, 0xc2603f, 0x22100f, 170},
        {860, 60, 0.8f, 5.0f, -120, 0x8a3b3a, 0x170b0d, 150},
    };

    static void paint(int which, Bitmap to) {
        if (which == 2) {
            horizon(to);
        } else {
            sheets(which == 0 ? FOLDS : DUNES, which == 0 ? 0x07090f : 0x120a0c, to);
        }
    }

    private static float channel(int color, int c) {
        return ((color >> (16 - 8 * c)) & 255) / 255f;
    }

    private static void sheets(float[][] sheets, int base, Bitmap to) {
        int count = sheets.length;
        float[][] edge = new float[count][WIDTH];
        float[][] along = new float[count][WIDTH];
        for (int s = 0; s < count; s++) {
            float[] sheet = sheets[s];
            for (int x = 0; x < WIDTH; x++) {
                double at = (double) x / WIDTH;
                double wave = at * 6.283 * sheet[2];
                edge[s][x] = (float) (sheet[0] + sheet[1] * Math.sin(wave + sheet[3])
                        + sheet[1] * 0.45 * Math.sin(wave * 1.7 + sheet[3] * 2.1) + sheet[4] * (at - 0.5));
                double off = (at - (0.5 + 0.4 * Math.sin(sheet[3]))) / 0.34;
                along[s][x] = (float) (0.35 + 0.65 * Math.exp(-off * off));
            }
        }
        // By the distance below the edge, which can be above it by as much as the picture is high.
        int zero = 2 * HEIGHT * STEPS;
        float[] inside = new float[2 * zero];
        float[] shadow = new float[2 * zero];
        float[] body = new float[2 * zero];
        float[] line = new float[2 * zero];
        float[][] glow = new float[count][2 * zero];
        for (int i = 0; i < 2 * zero; i++) {
            double d = (double) (i - zero) / STEPS;
            double below = Math.max(0, d);
            inside[i] = (float) (1 / (1 + Math.exp(-Math.max(-60, Math.min(60, d / 1.3)))));
            shadow[i] = (float) (1 - 0.45 * Math.exp(-Math.max(0, -d) / 70));
            body[i] = (float) (0.35 + 0.4 * Math.exp(-below / 420));
            line[i] = (float) (0.45 * Math.exp(-below / 5));
            for (int s = 0; s < count; s++) {
                glow[s][i] = (float) (0.55 * Math.exp(-below / sheets[s][7]));
            }
        }
        float[][] lit = new float[count][3];
        float[][] own = new float[count][3];
        for (int s = 0; s < count; s++) {
            for (int c = 0; c < 3; c++) {
                lit[s][c] = channel((int) sheets[s][5], c);
                own[s][c] = channel((int) sheets[s][6], c);
            }
        }
        int[] row = new int[WIDTH];
        float[] rgb = new float[3];
        Random random = new Random(3);
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                for (int c = 0; c < 3; c++) {
                    rgb[c] = channel(base, c);
                }
                for (int s = 0; s < count; s++) {
                    int i = zero + Math.round((y - edge[s][x]) * STEPS);
                    float in = inside[i];
                    float light = (glow[s][i] + line[i]) * along[s][x];
                    float behind = (1 - in) * shadow[i];
                    for (int c = 0; c < 3; c++) {
                        rgb[c] = rgb[c] * behind + in * (own[s][c] * body[i] + lit[s][c] * light);
                    }
                }
                row[x] = pixel(rgb, random);
            }
            to.setPixels(row, 0, WIDTH, 0, y, WIDTH, 1);
        }
    }

    /** The planet from the first versions of the home screen, with some colour. */
    private static void horizon(Bitmap to) {
        float centerX = WIDTH / 2f;
        float centerY = 2640;
        float radius = 1830;
        int zero = 1200 * STEPS;
        float[] air = new float[3 * zero];
        float[] line = new float[3 * zero];
        for (int i = 0; i < air.length; i++) {
            double d = (double) (i - zero) / STEPS;
            air[i] = (float) (0.8 * (d > 0 ? Math.exp(-d / 150) * 0.55 + Math.exp(-d / 18) * 0.6 : Math.exp(d / 40) * 0.55));
            line[i] = (float) (0.7 * Math.exp(-Math.abs(d) / 3));
        }
        float[] along = new float[WIDTH];
        for (int x = 0; x < WIDTH; x++) {
            double off = (x - WIDTH * 0.6) / 620;
            along[x] = (float) Math.exp(-off * off);
        }
        int[] row = new int[WIDTH];
        float[] rgb = new float[3];
        Random random = new Random(3);
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                double d = Math.sqrt((x - centerX) * (x - centerX) + (y - centerY) * (y - centerY)) - radius;
                int i = zero + (int) Math.round(d * STEPS);
                for (int c = 0; c < 3; c++) {
                    rgb[c] = channel(0x04050a, c) + line[i] * along[x]
                            + air[i] * (along[x] * channel(0x6b8cff, c) + (1 - along[x]) * channel(0x2b3a86, c));
                }
                row[x] = pixel(rgb, random);
            }
            to.setPixels(row, 0, WIDTH, 0, y, WIDTH, 1);
        }
        for (int i = 0; i < 170; i++) {
            int x = random.nextInt(WIDTH - 1);
            int y = random.nextInt(760);
            float bright = random.nextFloat();
            if (Math.hypot(x - centerX, y - centerY) > radius + 60) {
                int size = bright > 0.8f ? 2 : 1;
                int gray = Math.round(255 * (0.15f + 0.5f * bright));
                int[] star = new int[size * size];
                Arrays.fill(star, 0xFF000000 | gray << 16 | gray << 8 | gray);
                to.setPixels(star, 0, size, x, y, size, size);
            }
        }
    }

    /** With a little noise, without which slow dark gradients show steps. */
    private static int pixel(float[] rgb, Random random) {
        float noise = (random.nextFloat() - 0.5f) * 1.6f + 0.5f;
        int color = 0xFF;
        for (int c = 0; c < 3; c++) {
            color = color << 8 | Math.max(0, Math.min(255, (int) (rgb[c] * 255 + noise)));
        }
        return color;
    }

    /** What is seen through frosted glass: a small copy, blurred, and a little more colourful. */
    static Bitmap blur(Bitmap picture) {
        Bitmap small = Bitmap.createScaledBitmap(
                Bitmap.createScaledBitmap(picture, 2 * GLASS_WIDTH, 2 * GLASS_HEIGHT, true), GLASS_WIDTH, GLASS_HEIGHT, true);
        int[] pixels = new int[GLASS_WIDTH * GLASS_HEIGHT];
        small.getPixels(pixels, 0, GLASS_WIDTH, 0, 0, GLASS_WIDTH, GLASS_HEIGHT);
        float[] values = new float[pixels.length];
        float[][] rgb = new float[3][];
        for (int c = 0; c < 3; c++) {
            for (int i = 0; i < pixels.length; i++) {
                values[i] = (pixels[i] >> (16 - 8 * c)) & 255;
            }
            // Three averages in a row come close to a true Gaussian blur.
            for (int pass = 0; pass < 3; pass++) {
                values = average(average(values, GLASS_WIDTH, GLASS_HEIGHT), GLASS_HEIGHT, GLASS_WIDTH);
            }
            rgb[c] = values.clone();
        }
        for (int i = 0; i < pixels.length; i++) {
            float gray = 0.3f * rgb[0][i] + 0.59f * rgb[1][i] + 0.11f * rgb[2][i];
            int color = 0xFF;
            for (int c = 0; c < 3; c++) {
                color = color << 8 | Math.max(0, Math.min(255, Math.round(gray + 1.3f * (rgb[c][i] - gray))));
            }
            pixels[i] = color;
        }
        return Bitmap.createBitmap(pixels, GLASS_WIDTH, GLASS_HEIGHT, Bitmap.Config.ARGB_8888);
    }

    /** Averages along the rows, and returns the result with rows and columns exchanged. */
    private static float[] average(float[] from, int width, int height) {
        int reach = 8;
        float[] to = new float[from.length];
        for (int y = 0; y < height; y++) {
            float sum = 0;
            for (int x = -reach; x <= reach; x++) {
                sum += from[y * width + Math.max(0, x)];
            }
            for (int x = 0; x < width; x++) {
                to[x * height + y] = sum / (2 * reach + 1);
                sum += from[y * width + Math.min(width - 1, x + reach + 1)] - from[y * width + Math.max(0, x - reach)];
            }
        }
        return to;
    }

    private Scenery() {}
}
