package io.github.nirtv.home;

import android.content.Context;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Switch;

/** A line of a list that is on or off. OK changes it. */
final class ToggleRow extends ListRow {
    interface Listener {
        void onChange(boolean on);
    }

    private final Toggle toggle;

    /** @param detail a smaller line below the name, or null */
    ToggleRow(Context context, String name, String detail, int color, boolean on, Listener listener) {
        this(context, name, detail, color, new Toggle(context, on), listener);
    }

    private ToggleRow(Context context, String name, String detail, int color, Toggle end, final Listener listener) {
        super(context, name, detail, color, end);
        toggle = end;
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                toggle.set(!toggle.isOn());
                listener.onChange(toggle.isOn());
            }
        });
    }

    boolean isOn() {
        return toggle.isOn();
    }

    void set(boolean on) {
        toggle.set(on);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(Switch.class.getName());
        info.setCheckable(true);
        info.setChecked(isOn());
    }
}
