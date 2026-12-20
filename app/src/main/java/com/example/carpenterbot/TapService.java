package com.example.carpenterbot;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Bitmap;
import android.view.accessibility.AccessibilityNodeInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.HardwareBuffer;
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
import android.widget.Toast;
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
    private EditText cycleInput;
    private View[] expandedControls;
    private boolean panelExpanded = true;
    private final Handler recoveryHandler = new Handler(Looper.getMainLooper());
    private boolean reconnectInProgress;
    private long lastReconnectAttempt;
    private long lastPromptScan;
    private boolean screenshotMonitorActive;
    private boolean screenshotInProgress;
    private boolean screenshotCaptureUnavailable;
    private final Runnable reconnectScreenMonitor = new Runnable() {
        @Override public void run() {
            if (!screenshotMonitorActive) return;
            if (!Native.isRunning() && !reconnectInProgress) {
                screenshotMonitorActive = false;
                return;
            }
            if (!reconnectInProgress) requestReconnectScreenshot();
            recoveryHandler.postDelayed(this, 5_000);
        }
    };
    private final BroadcastReceiver stopOnScreenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action) || Intent.ACTION_SHUTDOWN.equals(action)) {
                Native.stop();
                recoveryHandler.removeCallbacksAndMessages(null);
                reconnectInProgress = false;
                screenshotMonitorActive = false;
                screenshotInProgress = false;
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
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        long now = System.currentTimeMillis();
        if (reconnectInProgress || now - lastReconnectAttempt < 60_000
                || now - lastPromptScan < 500) {
            return;
        }
        lastPromptScan = now;
        if (isReconnectPrompt(event)) {
            recoverConnection();
        }
    }
    @Override public void onInterrupt() {
        Native.stop();
        recoveryHandler.removeCallbacksAndMessages(null);
        reconnectInProgress = false;
        screenshotMonitorActive = false;
        screenshotInProgress = false;
    }
    @Override public boolean onUnbind(Intent i) {
        Native.stop();
        recoveryHandler.removeCallbacksAndMessages(null);
        screenshotMonitorActive = false;
        screenshotInProgress = false;
        removeFloatingControls();
        unregisterStopReceiver();
        instance = null;
        return super.onUnbind(i);
    }
    @Override public void onDestroy() {
        Native.stop();
        recoveryHandler.removeCallbacksAndMessages(null);
        screenshotMonitorActive = false;
        screenshotInProgress = false;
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

    static void prepareForAutomation() {
        TapService service = instance;
        if (service != null) service.preparePanelForAutomation();
    }

    static void startReconnectMonitor() {
        TapService service = instance;
        if (service != null) service.startScreenshotMonitor();
    }

    private void startScreenshotMonitor() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || screenshotMonitorActive) return;
        screenshotMonitorActive = true;
        recoveryHandler.post(reconnectScreenMonitor);
    }

    private void preparePanelForAutomation() {
        if (floatingControls == null || floatingParams == null) return;
        if (cycleInput != null) dismissCycleKeyboard(cycleInput);
        setPanelExpanded(false);
        floatingParams.x = dp(12);
        floatingParams.y = dp(12);
        windowManager.updateViewLayout(floatingControls, floatingParams);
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
        cycleInput = new EditText(this);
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
            preparePanelForAutomation();
            if (Native.start(this, MainActivity.scriptForScenario(this), cycles)) {
                startScreenshotMonitor();
            }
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

    private void requestReconnectScreenshot() {
        if (screenshotInProgress || screenshotCaptureUnavailable
                || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        screenshotInProgress = true;
        try {
            takeScreenshot(0, getMainExecutor(), new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult result) {
                    HardwareBuffer buffer = result.getHardwareBuffer();
                    Bitmap hardwareBitmap = null;
                    Bitmap bitmap = null;
                    try {
                        if (buffer == null) return;
                        hardwareBitmap = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                        if (hardwareBitmap == null) return;
                        bitmap = hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false);
                        if (bitmap != null && isReconnectDialogVisible(bitmap)) {
                            recoverConnection();
                        }
                    } catch (IllegalStateException error) {
                        screenshotCaptureUnavailable = true;
                        android.util.Log.w("TapService", "Could not read reconnect screenshot", error);
                        stopScreenshotMonitor();
                        Toast.makeText(TapService.this,
                                "Визуальный поиск перезахода недоступен", Toast.LENGTH_LONG).show();
                    } finally {
                        if (bitmap != null) bitmap.recycle();
                        if (hardwareBitmap != null) hardwareBitmap.recycle();
                        if (buffer != null) buffer.close();
                        screenshotInProgress = false;
                    }
                }

                @Override public void onFailure(int errorCode) {
                    screenshotInProgress = false;
                    screenshotCaptureUnavailable = true;
                    android.util.Log.w("TapService",
                            "Reconnect screenshot unavailable, error=" + errorCode);
                    stopScreenshotMonitor();
                    Toast.makeText(TapService.this,
                            "Визуальный поиск перезахода недоступен", Toast.LENGTH_LONG).show();
                }
            });
        } catch (IllegalStateException | SecurityException error) {
            screenshotInProgress = false;
            screenshotCaptureUnavailable = true;
            android.util.Log.w("TapService", "Reconnect screenshot capture failed", error);
            stopScreenshotMonitor();
            Toast.makeText(this, "Визуальный поиск перезахода недоступен", Toast.LENGTH_LONG).show();
        }
    }

    private void stopScreenshotMonitor() {
        screenshotMonitorActive = false;
        recoveryHandler.removeCallbacks(reconnectScreenMonitor);
    }

    private boolean isReconnectDialogVisible(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (width < 400 || height < 300) return false;

        int blueCount = 0;
        int blueSamples = 0;
        for (int y = (int) (height * 0.34f); y < height * 0.57f; y += 4) {
            for (int x = (int) (width * 0.30f); x < width * 0.70f; x += 4) {
                int color = bitmap.getPixel(x, y);
                int red = Color.red(color);
                int green = Color.green(color);
                int blue = Color.blue(color);
                blueSamples++;
                if (red >= 35 && red <= 115 && green >= 50 && green <= 145
                        && blue >= 65 && blue <= 165 && blue > red * 1.15f
                        && green > red * 1.1f) {
                    blueCount++;
                }
            }
        }

        int cyanCount = 0;
        int cyanSamples = 0;
        for (int y = (int) (height * 0.59f); y < height * 0.71f; y += 2) {
            for (int x = (int) (width * 0.55f); x < width * 0.72f; x += 2) {
                int color = bitmap.getPixel(x, y);
                int red = Color.red(color);
                int green = Color.green(color);
                int blue = Color.blue(color);
                cyanSamples++;
                if (blue > 150 && green > 100 && red < 100 && blue > red * 1.7f) {
                    cyanCount++;
                }
            }
        }
        return blueCount > blueSamples * 0.65f && cyanCount > cyanSamples * 0.01f;
    }

    private boolean isReconnectPrompt(AccessibilityEvent event) {
        StringBuilder text = new StringBuilder();
        for (CharSequence item : event.getText()) {
            text.append(item).append(' ');
        }
        CharSequence description = event.getContentDescription();
        if (description != null) text.append(description).append(' ');
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null) {
            appendNodeText(root, text, 0, new int[]{0});
            root.recycle();
        }
        String content = text.toString().toLowerCase(java.util.Locale.ROOT);
        boolean russianConnectionLost = (content.contains("соединен") || content.contains("связ"))
                && content.contains("потер");
        boolean englishConnectionLost = content.contains("connection") && content.contains("lost");
        return russianConnectionLost
                || content.contains("потеряли связь с игровым сервером")
                || content.contains("перезапустите игру")
                || englishConnectionLost
                || content.contains("restart game");
    }

    private void appendNodeText(AccessibilityNodeInfo node, StringBuilder text, int depth, int[] count) {
        if (depth > 12 || count[0]++ > 120) return;
        CharSequence nodeText = node.getText();
        if (nodeText != null) text.append(nodeText).append(' ');
        CharSequence description = node.getContentDescription();
        if (description != null) text.append(description).append(' ');
        for (int i = 0; i < node.getChildCount() && count[0] <= 120; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                appendNodeText(child, text, depth + 1, count);
                child.recycle();
            }
        }
    }

    private void recoverConnection() {
        reconnectInProgress = true;
        lastReconnectAttempt = System.currentTimeMillis();
        Native.stop();
        Toast.makeText(this, "Потеряно соединение — перезапускаю игру", Toast.LENGTH_LONG).show();
        if (!dispatchTap(0.63f, 0.64f)) {
            reconnectInProgress = false;
            Toast.makeText(this, "Не удалось нажать «Перезапустить»", Toast.LENGTH_LONG).show();
            return;
        }
        recoveryHandler.postDelayed(() -> moveBackToCarpenter(0), 25_000);
    }

    private void moveBackToCarpenter(int step) {
        if (step == 2) {
            int cycles = savedCycleCount();
            boolean started = Native.start(this, MainActivity.scriptForScenario(this), cycles);
            reconnectInProgress = false;
            if (started) startScreenshotMonitor();
            Toast.makeText(this, started ? "Вернулся к столу, продолжаю" : "Не удалось продолжить сценарий",
                    Toast.LENGTH_LONG).show();
            return;
        }

        float[][] directions = {{0.10f, 0.85f}, {0.20f, 0.83f}};
        long[] durations = {3_500, 5_500};
        float centerX = 0.14f;
        float centerY = 0.71f;
        float targetX = directions[step][0];
        float targetY = directions[step][1];
        DisplayMetrics metrics = screenMetrics();

        Path path = new Path();
        float originX = centerX * metrics.widthPixels;
        float originY = centerY * metrics.heightPixels;
        float endX = targetX * metrics.widthPixels;
        float endY = targetY * metrics.heightPixels;
        path.moveTo(originX, originY);
        path.lineTo(endX, endY);
        for (int i = 0; i < 80; i++) {
            path.lineTo(endX + (i % 2 == 0 ? 2 : 0), endY);
        }

        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, durations[step]))
                .build();
        boolean dispatched = dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription completedGesture) {
                recoveryHandler.postDelayed(() -> moveBackToCarpenter(step + 1), 1_000);
            }

            @Override public void onCancelled(GestureDescription cancelledGesture) {
                reconnectInProgress = false;
                Toast.makeText(TapService.this, "Движение к столу не удалось", Toast.LENGTH_LONG).show();
            }
        }, null);
        if (!dispatched) {
            reconnectInProgress = false;
            Toast.makeText(this, "Движение к столу не удалось", Toast.LENGTH_LONG).show();
        }
    }

    // Вызывается из C++ (поток движка)
    @SuppressWarnings("unused")
    public void performStep(int type, float x, float y, float endX, float endY) {
        recoveryHandler.post(() -> {
            if (!Native.isRunning()) return;
            boolean dispatched = type == 1
                    ? dispatchDrag(x, y, endX, endY)
                    : dispatchTap(x, y);
            if (!dispatched) {
                Toast.makeText(this, "Не удалось выполнить нажатие", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private boolean dispatchDrag(float fromX, float fromY, float toX, float toY) {
        DisplayMetrics dm = screenMetrics();
        Path path = new Path();
        path.moveTo(fromX * dm.widthPixels, fromY * dm.heightPixels);
        path.lineTo(toX * dm.widthPixels, toY * dm.heightPixels);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 700))
                .build();
        return dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription completedGesture) {}

            @Override public void onCancelled(GestureDescription cancelledGesture) {
                Toast.makeText(TapService.this, "Не удалось перетащить брёвна", Toast.LENGTH_SHORT).show();
            }
        }, null);
    }

    private boolean dispatchTap(float fx, float fy) {
        DisplayMetrics dm = screenMetrics();
        Path p = new Path();
        float x = fx * dm.widthPixels;
        float y = fy * dm.heightPixels;
        p.moveTo(x, y);
        p.lineTo(x + 1, y);
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build();
        return dispatchGesture(g, null, null);
    }

    private DisplayMetrics screenMetrics() {
        DisplayMetrics metrics = new DisplayMetrics();
        WindowManager manager = (WindowManager) getSystemService(WINDOW_SERVICE);
        manager.getDefaultDisplay().getRealMetrics(metrics);
        return metrics;
    }
}
