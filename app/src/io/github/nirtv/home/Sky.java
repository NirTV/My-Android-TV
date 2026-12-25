package io.github.nirtv.home;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** The picture of one kind of weather, drawn here: the codes are of the World Meteorological Organization. */
final class Sky extends Drawable {
    private static final int SUN = 0xFFFFC93C;
    private static final int MOON = 0xFFF1E3B0;
    private static final int RAIN = 0xFF5FB4FF;
    private static final int SNOW = 0xFFBFE6FF;
    private static final int BOLT = 0xFFFFC93C;

    private final int code;
    private final boolean night;
    private final int cloud;
    private final int behind;
    private final int flakes;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** @param onLight whether what is under it is white */
    Sky(int code, boolean night, boolean onLight) {
        this.code = code;
        this.night = night;
        cloud = onLight ? 0xFF8C9BB3 : 0xFFF2F5FA;
        behind = onLight ? 0xFFB7C2D3 : 0xFF9BA8BC;
        flakes = onLight ? 0xFF5FA8DC : SNOW;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    static String name(int code) {
        switch (code) {
            case 0:
                return "בהיר";
            case 1:
                return "בהיר ברובו";
            case 2:
                return "מעונן חלקית";
            case 3:
                return "מעונן";
            case 45:
            case 48:
                return "ערפל";
            case 51:
            case 53:
            case 55:
                return "טפטוף";
            case 56:
            case 57:
            case 66:
            case 67:
                return "גשם קופא";
            case 61:
                return "גשם קל";
            case 63:
                return "גשם";
            case 65:
                return "גשם חזק";
            case 71:
            case 73:
            case 77:
                return "שלג";
            case 75:
                return "שלג כבד";
            case 80:
            case 81:
                return "ממטרים";
            case 82:
                return "ממטרים חזקים";
            case 85:
            case 86:
                return "ממטרי שלג";
            case 95:
                return "סופת רעמים";
            case 96:
            case 99:
                return "סופת ברד";
            default:
                return "";
        }
    }

    /** On a field of 100 by 100. */
    @Override
    public void draw(Canvas canvas) {
        canvas.save();
        canvas.translate(getBounds().left, getBounds().top);
        canvas.scale(getBounds().width() / 100f, getBounds().height() / 100f);
        if (code == 0) {
            light(canvas, 50, 50, 23);
        } else if (code == 1) {
            light(canvas, 46, 44, 21);
            cloud(canvas, 66, 76, 0.5f, cloud);
        } else if (code == 2) {
            light(canvas, 66, 36, 17);
            cloud(canvas, 46, 72, 0.9f, cloud);
        } else if (code == 3) {
            cloud(canvas, 64, 56, 0.72f, behind);
            cloud(canvas, 45, 74, 0.92f, cloud);
        } else if (code == 45 || code == 48) {
            cloud(canvas, 50, 54, 0.9f, cloud);
            lines(canvas);
        } else {
            falling(canvas);
        }
        canvas.restore();
    }

    private void falling(Canvas canvas) {
        boolean showers = code >= 80 && code <= 86;
        if (showers) {
            light(canvas, 68, 27, 14);
        } else if (code == 65 || code >= 95) {
            cloud(canvas, 64, 44, 0.7f, behind);
        }
        cloud(canvas, 50, 58, 0.95f, cloud);
        if (code >= 95) {
            bolt(canvas);
            if (code == 95) {
                drops(canvas, new float[] {26, 74}, 13);
            } else {
                balls(canvas, new float[] {24, 76}, 5, flakes);
            }
        } else if (code >= 71 && code <= 77 || code >= 85) {
            flakes(canvas, code == 75 || code == 86 ? new float[] {24, 50, 76} : new float[] {35, 65});
        } else if (code <= 55) {
            drops(canvas, new float[] {32, 50, 68}, 5);
        } else if (code == 56 || code == 57 || code == 66 || code == 67) {
            drops(canvas, new float[] {32, 68}, 13);
            flakes(canvas, new float[] {50});
        } else {
            drops(canvas, code == 61 || code == 80 ? new float[] {37, 61}
                    : code == 65 || code == 82 ? new float[] {22, 40, 58, 76} : new float[] {30, 50, 70},
                    code == 65 || code == 82 ? 19 : 14);
        }
    }

    /** The sun with its rays, or at night the moon. */
    private void light(Canvas canvas, float x, float y, float r) {
        if (night) {
            Path moon = new Path();
            moon.addCircle(x, y, r * 1.15f, Path.Direction.CW);
            Path bite = new Path();
            bite.addCircle(x + r * 0.62f, y - r * 0.42f, r * 0.98f, Path.Direction.CW);
            moon.op(bite, Path.Op.DIFFERENCE);
            fill(MOON);
            canvas.drawPath(moon, paint);
            return;
        }
        fill(SUN);
        canvas.drawCircle(x, y, r, paint);
        stroke(SUN, r * 0.24f);
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI * i / 4;
            float dx = (float) Math.cos(angle);
            float dy = (float) Math.sin(angle);
            canvas.drawLine(x + dx * r * 1.42f, y + dy * r * 1.42f, x + dx * r * 1.75f, y + dy * r * 1.75f, paint);
        }
    }

    /** @param y of its flat bottom */
    private void cloud(Canvas canvas, float x, float y, float size, int color) {
        Path shape = new Path();
        shape.addRoundRect(new RectF(x - 40 * size, y - 26 * size, x + 40 * size, y), 13 * size, 13 * size, Path.Direction.CW);
        for (float[] puff : new float[][] {{-14, -29, 19}, {13, -25, 15}}) {
            Path round = new Path();
            round.addCircle(x + puff[0] * size, y + puff[1] * size, puff[2] * size, Path.Direction.CW);
            shape.op(round, Path.Op.UNION);
        }
        fill(color);
        canvas.drawPath(shape, paint);
    }

    private void lines(Canvas canvas) {
        stroke(behind, 5);
        canvas.drawLine(20, 67, 72, 67, paint);
        canvas.drawLine(30, 79, 82, 79, paint);
        canvas.drawLine(24, 91, 62, 91, paint);
    }

    private void drops(Canvas canvas, float[] places, float length) {
        stroke(RAIN, 5.5f);
        for (int i = 0; i < places.length; i++) {
            float top = 69 + (i % 2) * 5;
            canvas.drawLine(places[i], top, places[i] - length * 0.35f, top + length, paint);
        }
    }

    private void balls(Canvas canvas, float[] places, float r, int color) {
        fill(color);
        for (float x : places) {
            canvas.drawCircle(x, 72, r, paint);
            canvas.drawCircle(x - 3, 89, r, paint);
        }
    }

    private void flakes(Canvas canvas, float[] places) {
        stroke(flakes, 3.6f);
        for (int i = 0; i < places.length; i++) {
            float y = 79 + (i % 2) * 6;
            for (int arm = 0; arm < 3; arm++) {
                double angle = Math.PI * arm / 3 + Math.PI / 6;
                float dx = (float) Math.cos(angle) * 9;
                float dy = (float) Math.sin(angle) * 9;
                canvas.drawLine(places[i] - dx, y - dy, places[i] + dx, y + dy, paint);
            }
        }
    }

    private void bolt(Canvas canvas) {
        Path bolt = new Path();
        bolt.moveTo(55, 50);
        bolt.lineTo(38, 76);
        bolt.lineTo(49, 76);
        bolt.lineTo(43, 97);
        bolt.lineTo(64, 68);
        bolt.lineTo(52, 68);
        bolt.close();
        fill(BOLT);
        canvas.drawPath(bolt, paint);
    }

    private void fill(int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
    }

    private void stroke(int color, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(color);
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
