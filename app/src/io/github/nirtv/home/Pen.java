package io.github.nirtv.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;

/** Writes on a page of 960 by 540, whatever the size of the screen. */
final class Pen {
    static final int WHITE = 0xFFFFFFFF;
    static final int DIM = 0xB8FFFFFF;
    static final int WIDTH = 960;
    static final int HEIGHT = 540;

    final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface regular;
    private final Typeface medium;

    Pen(Context context) {
        regular = context.getResources().getFont(R.font.google_sans_regular);
        medium = Ui.medium(context);
    }

    void pane(Canvas canvas, float left, float top, float right, float bottom, float corner, int color) {
        fill.setColor(color);
        canvas.drawRoundRect(left, top, right, bottom, corner, corner, fill);
    }

    /** One line that ends in dots when it is too long. Returns how wide it came out. */
    float write(Canvas canvas, String words, float x, float y, float size, int color, Paint.Align align, float most) {
        text.setTypeface(size > 60 ? regular : medium);
        text.setTextSize(size);
        text.setColor(color);
        text.setTextAlign(align);
        String line = (isHebrew(words) ? "\u200f" : "\u200e") + words;
        if (text.measureText(line) > most) {
            line = line.substring(0, text.breakText(line, true, most - text.measureText("…"), null)).trim() + "…";
        }
        canvas.drawText(line, x, y, text);
        return text.measureText(line);
    }

    float write(Canvas canvas, String words, float x, float y, float size, int color, Paint.Align align) {
        return write(canvas, words, x, y, size, color, align, WIDTH);
    }

    /** Where to break a name that needs two lines, its length when it needs one. */
    int fits(String words, float size, float most) {
        text.setTypeface(medium);
        text.setTextSize(size);
        int fits = text.breakText(words, true, most, null);
        int space = words.lastIndexOf(' ', fits);
        return fits == words.length() || space <= 0 ? fits : space;
    }

    static boolean isHebrew(String words) {
        for (int i = 0; i < words.length(); i++) {
            if (words.charAt(i) >= '\u05d0' && words.charAt(i) <= '\u05ea') {
                return true;
            }
        }
        return false;
    }
}
