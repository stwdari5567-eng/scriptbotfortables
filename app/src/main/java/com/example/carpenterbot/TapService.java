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
        panel.addView(title, new LinearLayout.LayoutParams(dp(48), dp(48)));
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

        TextView cycleDisplay = new TextView(this);
        cycleDisplay.setTextColor(Color.WHITE);
        cycleDisplay.setTextSize(13);
        cycleDisplay.setGravity(Gravity.CENTER);
        cycleDisplay.setMinWidth(dp(30));
        updateCycleDisplay(cycleDisplay);

        Button decrease = floatingButton("−");
        Button increase = floatingButton("+");
        Button infinite = floatingButton("∞");
        Button start = floatingButton("Старт");
        Button stop = floatingButton("Стоп");
        addPanelItem(panel, decrease, 28);
        addPanelItem(panel, cycleDisplay, 32);
        addPanelItem(panel, increase, 28);
        addPanelItem(panel, infinite, 28);
        addPanelItem(panel, start, 56);
        addPanelItem(panel, stop, 50);

        decrease.setContentDescription("Уменьшить количество циклов");
        increase.setContentDescription("Увеличить количество циклов");
        infinite.setContentDescription("Бесконечное число циклов");
        cycleDisplay.setContentDescription("Текущее количество циклов");
        decrease.setOnClickListener(v -> {
            int current = savedCycleCount();
            if (current > 0) saveCycleCount(current - 1, cycleDisplay);
        });
        increase.setOnClickListener(v -> {
            int current = savedCycleCount();
            if (current < Integer.MAX_VALUE) saveCycleCount(current + 1, cycleDisplay);
        });
        infinite.setOnClickListener(v -> saveCycleCount(0, cycleDisplay));

        start.setOnClickListener(v -> {
            Native.start(this, MainActivity.DEFAULT_SCRIPT, savedCycleCount());
        });
        stop.setOnClickListener(v -> Native.stop());

        int windowType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        floatingParams = new WindowManager.LayoutParams(
                dp(304), dp(64), windowType,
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
        button.setTextSize(label.length() > 2 ? 11 : 13);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setPadding(0, 0, 0, 0);
        return button;
    }

    private void addPanelItem(LinearLayout panel, View item, int widthDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(widthDp), dp(44));
        params.leftMargin = dp(2);
        panel.addView(item, params);
    }

    private int savedCycleCount() {
        return getSharedPreferences("settings", MODE_PRIVATE).getInt("cycles", 10);
    }

    private void updateCycleDisplay(TextView display) {
        int cycles = savedCycleCount();
        display.setText(cycles == 0 ? "∞" : String.valueOf(cycles));
    }

    private void saveCycleCount(int cycles, TextView display) {
        getSharedPreferences("settings", MODE_PRIVATE).edit().putInt("cycles", cycles).apply();
        updateCycleDisplay(display);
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
