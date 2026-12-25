package io.github.nirtv.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import java.util.List;

/**
 * The TV's HDMI sockets in a row. One whose device is on is full of coloured light, one whose device is off is
 * dark grey, and one that nobody told about is only an outline.
 */
final class PortsView extends LinearLayout {
    interface Listener {
        /** @param port null when the focus left the row */
        void onPortSelected(HdmiPorts.Port port);

        void onPortOpened(HdmiPorts.Port port);
    }

    /** Sizes in dp. */
    private static final int HEIGHT = 46;
    private static final int SIDE = 18;
    private static final int ICON = 19;
    private static final int BESIDE_ICON = 10;
    private static final int GAP = 12;
    /** Room for the light around it. */
    static final int ROOM = 16;
    private static final int LONGEST = 170;
    private static final int OFF = 0xFF8A919E;

    private Listener listener;

    PortsView(Context context) {
        super(context);
        setLayoutDirection(LAYOUT_DIRECTION_RTL);
        setVisibility(GONE);
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    void show(List<HdmiPorts.Port> ports) {
        // The same views are kept, so that the focus stays where it is.
        while (getChildCount() > ports.size()) {
            removeViewAt(getChildCount() - 1);
        }
        for (int i = 0; i < ports.size(); i++) {
            if (i == getChildCount()) {
                LayoutParams params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                params.setMarginStart(i == 0 ? 0 : Ui.dp(getContext(), GAP - 2 * ROOM));
                addView(new Socket(getContext()), params);
            }
            ((Socket) getChildAt(i)).show(ports.get(i));
        }
        setVisibility(ports.isEmpty() ? GONE : VISIBLE);
    }

    boolean isIn() {
        return getFocusedChild() != null;
    }

    /** From the apps, into the first one that is not this box. */
    boolean enter() {
        if (getVisibility() != VISIBLE) {
            return false;
        }
        for (int i = 0; i < getChildCount(); i++) {
            if (!((Socket) getChildAt(i)).port.own) {
                return getChildAt(i).requestFocus();
            }
        }
        return getChildCount() > 0 && getChildAt(0).requestFocus();
    }

    /** @param by 1 is to the left. @return false when there is no socket there */
    boolean step(int by) {
        View next = getChildAt(indexOfChild(getFocusedChild()) + by);
        return next != null && next.requestFocus();
    }

    /** In words, for the line above the apps and for screen readers. */
    static String describe(HdmiPorts.Port port) {
        return port.own ? "HDMI " + port.number + ", כאן מחובר הסטרימר"
                : (port.device.isEmpty() ? "" : port.device + ", ") + "HDMI " + port.number + ", "
                + (port.on == null ? "לא ידוע אם דולק" : port.on ? "דולק" : "כבוי");
    }

    private final class Socket extends View {
        private final float density = getResources().getDisplayMetrics().density;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF body = new RectF();
        private Drawable icon;
        private String name = "";
        private HdmiPorts.Port port;

        Socket(Context context) {
            super(context);
            setFocusable(true);
            setClickable(true);
            setDefaultFocusHighlightEnabled(false);
            // Drawn once and kept, with the light around it.
            setLayerType(LAYER_TYPE_SOFTWARE, null);
            edge.setStyle(Paint.Style.STROKE);
            text.setTypeface(Ui.medium(context));
            text.setTextSize(15 * density);
            setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    listener.onPortOpened(port);
                }
            });
        }

        void show(HdmiPorts.Port newPort) {
            boolean same = port != null && describe(port).equals(describe(newPort));
            port = newPort;
            if (same) {
                return; // Read again and again, and nothing at rest may be drawn.
            }
            String full = port.device.isEmpty() ? "HDMI " + port.number : port.device;
            name = TextUtils.ellipsize(full, text, LONGEST * density, TextUtils.TruncateAt.END).toString();
            icon = getContext().getDrawable(port.own ? R.drawable.streamer
                    : port.device.contains("PlayStation") || port.device.contains("Xbox") || port.device.contains("Nintendo")
                    ? R.drawable.console : R.drawable.hdmi).mutate();
            setContentDescription(describe(port));
            if (isFocused()) {
                listener.onPortSelected(port);
            }
            requestLayout();
            invalidate();
        }

        @Override
        protected void onFocusChanged(boolean focused, int direction, android.graphics.Rect previous) {
            super.onFocusChanged(focused, direction, previous);
            listener.onPortSelected(focused ? port : null);
            invalidate();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            float width = 2 * SIDE * density + (ICON + BESIDE_ICON) * density + text.measureText(name);
            body.set(ROOM * density, ROOM * density, ROOM * density + width, (ROOM + HEIGHT) * density);
            setMeasuredDimension(Math.round(width + 2 * ROOM * density), Math.round((HEIGHT + 2 * ROOM) * density));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boolean lit = port.on != null && port.on;
            float corner = body.height() / 2;
            int words = lit || isFocused() ? 0xFFFFFFFF : OFF;
            if (lit) {
                fill.setShadowLayer(13 * density, 0, 0, 0xB04C82F7);
                fill.setColor(0xFFFFFFFF);
                fill.setShader(new LinearGradient(body.right, 0, body.left, 0,
                        new int[] {0xFF2F6BFF, 0xFF7A4DF0, 0xFFC443C9}, null, Shader.TileMode.CLAMP));
            } else {
                fill.clearShadowLayer();
                fill.setShader(null);
                fill.setColor(isFocused() ? 0xE0323947 : port.on == null ? 0x400E1118 : 0xB00E1118);
            }
            canvas.drawRoundRect(body, corner, corner, fill);
            if (!lit) {
                edge.setStrokeWidth(density);
                edge.setColor(port.on == null ? 0x80A6ABB0 : 0x14FFFFFF);
                edge.setPathEffect(port.on == null ? new DashPathEffect(new float[] {4 * density, 4 * density}, 0) : null);
                canvas.drawRoundRect(body, corner, corner, edge);
            }
            if (isFocused()) {
                float out = 4 * density;
                edge.setPathEffect(null);
                edge.setStrokeWidth(2 * density);
                edge.setColor(0xFFFFFFFF);
                canvas.drawRoundRect(body.left - out, body.top - out, body.right + out, body.bottom + out,
                        corner + out, corner + out, edge);
            }
            int size = Math.round(ICON * density);
            int right = Math.round(body.right - SIDE * density);
            int top = Math.round(body.centerY() - size / 2f);
            icon.setTint(words);
            icon.setBounds(right - size, top, right, top + size);
            icon.draw(canvas);
            text.setColor(words);
            canvas.drawText(name, body.left + SIDE * density,
                    body.centerY() - (text.ascent() + text.descent()) / 2, text);
        }
    }
}
