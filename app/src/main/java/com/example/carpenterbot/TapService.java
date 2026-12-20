package com.example.carpenterbot;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.accessibility.AccessibilityEvent;
import android.provider.Settings;

public class TapService extends AccessibilityService {
    static volatile TapService instance;
    private boolean screenReceiverRegistered;
    private WindowManager windowManager;
    private View floatingControls;
    private WindowManager.LayoutParams floatingParams;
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
        if (!screenReceiverRegistered) {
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
        showFloatingControls();
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() { Native.stop(); }
    @Override public boolean onUnbind(Intent i) {
        Native.stop();
        removeFloatingControls();
        unregisterStopReceiver();
        instance = null;
        return super.onUnbind(i);
    }
    @Override public void onDestroy() {
        Native.stop();
        removeFloatingControls();
        unregisterStopReceiver();
        instance = null;
        super.onDestroy();
    }

    static void refreshFloatingControls() {
        TapService service = instance;
        if (service != null) {
            new Handler(Looper.getMainLooper()).post(service::showFloatingControls);
        }
    }

    private void showFloatingControls() {
        if (!Settings.canDrawOverlays(this)) return;
        if (floatingControls != null) return;

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        LinearLayout panel = new LinearLayout(this);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setPadding(dp(8), dp(4), dp(8), dp(4));
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.rgb(38, 50, 56));
        background.setCornerRadius(dp(12));
        panel.setBackground(background);

        TextView title = new TextView(this);
        title.setText("BOT");
        title.setTextColor(Color.WHITE);
        title.setTextSize(14);
        title.setGravity(Gravity.CENTER);
        panel.addView(title, new LinearLayout.LayoutParams(dp(64), dp(48)));
        title.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;
            private int startX;
            private int startY;

            @Override public boolean onTouch(View view, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    downX = event.getRawX();
                    downY = event.getRawY();
                    startX = floatingParams.x;
                    startY = floatingParams.y;
                    return true;
                }
                if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    floatingParams.x = startX + Math.round(event.getRawX() - downX);
                    floatingParams.y = startY + Math.round(event.getRawY() - downY);
                    windowManager.updateViewLayout(floatingControls, floatingParams);
                    return true;
                }
                return event.getAction() == MotionEvent.ACTION_UP;
            }
        });

        Button start = floatingButton("Старт");
        Button stop = floatingButton("Стоп");
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(dp(72), dp(44));
        buttonParams.leftMargin = dp(4);
        panel.addView(start, buttonParams);
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(dp(72), dp(44));
        stopParams.leftMargin = dp(4);
        panel.addView(stop, stopParams);

        start.setOnClickListener(v -> {
            int cycles = getSharedPreferences("settings", MODE_PRIVATE).getInt("cycles", 10);
            Native.start(this, MainActivity.DEFAULT_SCRIPT, cycles);
        });
        stop.setOnClickListener(v -> Native.stop());

        int windowType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        floatingParams = new WindowManager.LayoutParams(
                dp(232), dp(64), windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        floatingParams.gravity = Gravity.TOP | Gravity.START;
        floatingParams.x = dp(12);
        floatingParams.y = dp(100);
        floatingControls = panel;
        windowManager.addView(floatingControls, floatingParams);
    }

    private Button floatingButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(12);
        button.setAllCaps(false);
        button.setPadding(0, 0, 0, 0);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void removeFloatingControls() {
        if (floatingControls != null && windowManager != null) {
            if (floatingControls.isAttachedToWindow()) {
                windowManager.removeView(floatingControls);
            }
            floatingControls = null;
        }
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
