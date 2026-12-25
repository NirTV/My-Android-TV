package io.github.nirtv.home;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * The sign of on and off everywhere in the app. On is green with the circle on the right, and off is red
 * with the circle on the left, in Hebrew too. It moves only when its state changes.
 */
final class Toggle extends View {
    private static final int GREEN = 0xFF00D64F;
    private static final int RED = 0xFFE5392F;
    private static final int WIDTH = 50;
    private static final int HEIGHT = 24;
    static final int MOVE_MS = 200;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArgbEvaluator colors = new ArgbEvaluator();
    private ValueAnimator move;
    private boolean on;
    /** From 0, off, to 1, on. */
    private float place;

    Toggle(Context context, boolean on) {
        super(context);
        this.on = on;
        place = on ? 1 : 0;
    }

    boolean isOn() {
        return on;
    }

    void set(boolean newState) {
        if (on == newState) {
            return;
        }
        on = newState;
        if (move != null) {
            move.cancel();
        }
        if (Light.isOn(getContext())) {
            place = on ? 1 : 0;
            invalidate();
            return;
        }
        move = ValueAnimator.ofFloat(place, on ? 1 : 0).setDuration(MOVE_MS);
        move.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                place = (Float) animation.getAnimatedValue();
                invalidate();
            }
        });
        move.start();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(Ui.dp(getContext(), WIDTH), Ui.dp(getContext(), HEIGHT));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float radius = getHeight() / 2f;
        paint.setColor((Integer) colors.evaluate(place, RED, GREEN));
        canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius, paint);
        paint.setColor(0xFFFFFFFF);
        canvas.drawCircle(radius + place * (getWidth() - 2 * radius), radius, radius * 0.84f, paint);
    }
}
