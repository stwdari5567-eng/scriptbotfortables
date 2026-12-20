package com.example.carpenterbot;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Path;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;

public class TapService extends AccessibilityService {
    static volatile TapService instance;
    private boolean screenReceiverRegistered;
    private final BroadcastReceiver stopOnScreenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action) || Intent.ACTION_SHUTDOWN.equals(action)) {
                Native.stop();
            }
        }
    };

    @Override protected void onServiceConnected() {
        instance = this;
        if (screenReceiverRegistered) return;
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SHUTDOWN);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stopOnScreenOff, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stopOnScreenOff, filter);
        }
        screenReceiverRegistered = true;
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() { Native.stop(); }
    @Override public boolean onUnbind(Intent i) {
        Native.stop();
        unregisterStopReceiver();
        instance = null;
        return super.onUnbind(i);
    }
    @Override public void onDestroy() {
        Native.stop();
        unregisterStopReceiver();
        instance = null;
        super.onDestroy();
    }

    private void unregisterStopReceiver() {
        if (screenReceiverRegistered) {
            unregisterReceiver(stopOnScreenOff);
            screenReceiverRegistered = false;
        }
    }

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
