package com.example.carpenterbot;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;

public class TapService extends AccessibilityService {
    static volatile TapService instance;

    @Override protected void onServiceConnected() { instance = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() { Native.stop(); }
    @Override public boolean onUnbind(android.content.Intent i) { Native.stop(); instance = null; return super.onUnbind(i); }

    // Вызывается из C++ (поток движка)
    @SuppressWarnings("unused")
    public void tap(float fx, float fy) {
        DisplayMetrics dm = new DisplayMetrics();
        getDisplay().getRealMetrics(dm);
        Path p = new Path();
        p.moveTo(fx * dm.widthPixels, fy * dm.heightPixels);
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build();
        dispatchGesture(g, null, null);
    }
}
