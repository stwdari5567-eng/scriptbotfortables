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
import android.widget.EditText;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.accessibility.AccessibilityEvent;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;

public class TapService extends AccessibilityService {
    static volatile TapService instance;
    private boolean screenReceiverRegistered;
    private WindowManager windowManager;
    private View floatingControls;
    private WindowManager.LayoutParams floatingParams;
    private TextView floatingTitle;
    private View[] expandedControls;
    private boolean panelExpanded = true;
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

        floatingTitle = new TextView(this);
        floatingTitle.setText("BOT");
        floatingTitle.setTextColor(Color.WHITE);
        floatingTitle.setTextSize(14);
        floatingTitle.setGravity(Gravity.CENTER);
        panel.addView(floatingTitle, new LinearLayout.LayoutParams(dp(48), dp(48)));
        floatingTitle.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;
            private int startX;
            private int startY;
            private boolean moved;

            @Override public boolean onTouch(View view, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    downX = event.getRawX();
                    downY = event.getRawY();
                    startX = floatingParams.x;
                    startY = floatingParams.y;
                    moved = false;
                    return true;
                }
                if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    moved |= Math.abs(event.getRawX() - downX) > dp(5)
                            || Math.abs(event.getRawY() - downY) > dp(5);
                    floatingParams.x = startX + Math.round(event.getRawX() - downX);
                    floatingParams.y = startY + Math.round(event.getRawY() - downY);
                    windowManager.updateViewLayout(floatingControls, floatingParams);
                    return true;
                }
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    if (!moved && !panelExpanded) setPanelExpanded(true);
                    return true;
                }
                return true;
            }
        });

        Button start = floatingButton("Старт");
        Button stop = floatingButton("Стоп");
        EditText cycleInput = new EditText(this);
        cycleInput.setTextColor(Color.WHITE);
        cycleInput.setTextSize(13);
        cycleInput.setGravity(Gravity.CENTER);
        cycleInput.setBackgroundColor(Color.TRANSPARENT);
        cycleInput.setSingleLine(true);
        cycleInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        cycleInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10)});
        cycleInput.setFocusableInTouchMode(true);
        cycleInput.setSelectAllOnFocus(true);
        cycleInput.setText(String.valueOf(savedCycleCount()));
        Button decrease = floatingButton("−");
        Button increase = floatingButton("+");
        Button infinite = floatingButton("∞");
        Button minimize = floatingButton("⌄");

        addPanelItem(panel, start, 50);
        addPanelItem(panel, stop, 46);
        addPanelItem(panel, cycleInput, 56);
        addPanelItem(panel, decrease, 24);
        addPanelItem(panel, increase, 24);
        addPanelItem(panel, infinite, 24);
        addPanelItem(panel, minimize, 24);
        expandedControls = new View[]{start, stop, cycleInput, decrease, increase, infinite, minimize};

        decrease.setContentDescription("Уменьшить количество циклов");
        increase.setContentDescription("Увеличить количество циклов");
        infinite.setContentDescription("Бесконечное число циклов");
        cycleInput.setContentDescription("Количество циклов");
        minimize.setContentDescription("Свернуть панель");
        cycleInput.setHint("циклы");
        cycleInput.setHintTextColor(Color.LTGRAY);
        cycleInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                if (text.length() == 0) return;
                int cycles;
                try {
                    cycles = (int) Math.max(0, Math.min(
                            Long.parseLong(text.toString()), Integer.MAX_VALUE));
                } catch (NumberFormatException ignored) {
                    return;
                }
                getSharedPreferences("settings", MODE_PRIVATE).edit()
                        .putInt("cycles", cycles).apply();
            }
        });
        cycleInput.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP) {
                floatingParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                windowManager.updateViewLayout(floatingControls, floatingParams);
                cycleInput.requestFocus();
                cycleInput.post(() -> {
                    cycleInput.setSelection(cycleInput.length());
                    InputMethodManager inputMethodManager =
                            (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    inputMethodManager.showSoftInput(cycleInput, InputMethodManager.SHOW_IMPLICIT);
                });
            }
            return true;
        });
        cycleInput.setOnFocusChangeListener((view, hasFocus) -> {
            if (!hasFocus) {
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    if (!cycleInput.hasFocus() && floatingControls != null
                            && floatingControls.isAttachedToWindow()) {
                        hideCycleKeyboard(cycleInput);
                        floatingParams.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                        windowManager.updateViewLayout(floatingControls, floatingParams);
                    }
                }, 200);
            }
        });
        decrease.setOnClickListener(v -> {
            int current = cycleCount(cycleInput);
            setCycleCount(cycleInput, current > 0 ? current - 1 : 0);
        });
        increase.setOnClickListener(v -> {
            int current = cycleCount(cycleInput);
            if (current < Integer.MAX_VALUE) setCycleCount(cycleInput, current + 1);
        });
        infinite.setOnClickListener(v -> setCycleCount(cycleInput, 0));
        minimize.setOnClickListener(v -> {
            dismissCycleKeyboard(cycleInput);
            setPanelExpanded(false);
        });

        start.setOnClickListener(v -> {
            int cycles = cycleCount(cycleInput);
            setCycleCount(cycleInput, cycles);
            dismissCycleKeyboard(cycleInput);
            Native.start(this, MainActivity.DEFAULT_SCRIPT, cycles);
        });
        stop.setOnClickListener(v -> Native.stop());

        int windowType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        floatingParams = new WindowManager.LayoutParams(
                dp(328), dp(64), windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        floatingParams.gravity = Gravity.TOP | Gravity.START;
        floatingParams.x = dp(12);
        floatingParams.y = dp(100);
        floatingParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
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

    private int cycleCount(EditText input) {
        try {
            return (int) Math.max(0, Math.min(
                    Long.parseLong(input.getText().toString()), Integer.MAX_VALUE));
        } catch (NumberFormatException ignored) {
            return 10;
        }
    }

    private int savedCycleCount() {
        return getSharedPreferences("settings", MODE_PRIVATE).getInt("cycles", 10);
    }

    private void setCycleCount(EditText input, int cycles) {
        input.setText(String.valueOf(cycles));
        getSharedPreferences("settings", MODE_PRIVATE).edit().putInt("cycles", cycles).apply();
    }

    private void hideCycleKeyboard(EditText input) {
        InputMethodManager inputMethodManager =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        inputMethodManager.hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    private void dismissCycleKeyboard(EditText input) {
        hideCycleKeyboard(input);
        input.clearFocus();
        floatingParams.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        windowManager.updateViewLayout(floatingControls, floatingParams);
    }

    private void setPanelExpanded(boolean expanded) {
        if (floatingControls == null || floatingParams == null) return;
        panelExpanded = expanded;
        for (View control : expandedControls) {
            control.setVisibility(expanded ? View.VISIBLE : View.GONE);
        }
        floatingParams.width = dp(expanded ? 328 : 64);
        floatingParams.height = dp(expanded ? 64 : 56);
        windowManager.updateViewLayout(floatingControls, floatingParams);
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
