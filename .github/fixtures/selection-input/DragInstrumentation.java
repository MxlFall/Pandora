package com.mxlfall.pandora.selectionfixture;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

/** Test-only native input with a single downTime and an explicit stationary hold. */
public final class DragInstrumentation extends Instrumentation {
    private Bundle arguments;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        arguments = args;
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        UiAutomation automation = null;
        long downTime = 0;
        boolean pressed = false;
        float x = 0, y = 0;
        try {
            float startX = coordinate("x1"), startY = coordinate("y1");
            float endX = coordinate("x2"), endY = coordinate("y2");
            automation = getUiAutomation();
            if (automation == null) throw new IllegalStateException("No UiAutomation");
            x = startX; y = startY;
            downTime = SystemClock.uptimeMillis();
            inject(automation, downTime, MotionEvent.ACTION_DOWN, x, y);
            pressed = true;
            // Unlike adb input draganddrop, do not depend on system long-press defaults.
            SystemClock.sleep(750);
            final long moveStart = SystemClock.uptimeMillis();
            final int steps = 24;
            for (int i = 1; i <= steps; i++) {
                long deadline = moveStart + 550L * i / steps;
                SystemClock.sleep(Math.max(0L, deadline - SystemClock.uptimeMillis()));
                x = startX + (endX - startX) * i / steps;
                y = startY + (endY - startY) * i / steps;
                inject(automation, downTime, MotionEvent.ACTION_MOVE, x, y);
            }
            inject(automation, downTime, MotionEvent.ACTION_UP, x, y);
            pressed = false;
            result.putString("drag", "ok");
            finish(Activity.RESULT_OK, result);
        } catch (Exception failure) {
            if (pressed && automation != null) {
                try { inject(automation, downTime, MotionEvent.ACTION_CANCEL, x, y); }
                catch (Exception ignored) { /* retain original failure */ }
            }
            result.putString("drag", failure.toString());
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private float coordinate(String key) {
        float value = Float.parseFloat(arguments.getString(key, ""));
        if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException(key);
        return value;
    }

    private static void inject(UiAutomation automation, long downTime, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0);
        try {
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            if (!automation.injectInputEvent(event, true))
                throw new IllegalStateException("Injection rejected: " + action);
        } finally { event.recycle(); }
    }
}
