package com.example.carpenterbot;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;

public class MainActivity extends Activity {
    static final int SCENARIO_LOAD_FIRST = 0;
    static final int SCENARIO_WAIT_FIRST = 1;
    static final String TABLE_ACTIONS =
        "0.52,0.55,1500;" +   // снова открыть стол
        "0.73,0.53,1000;" +   // забрать доски из выходного слота
        "0.32,0.08,900;"  +   // вкладка «Ресурсы»
        "D,0.23,0.24,0.56,0.53,1500;" + // перетащить брёвна в слот стола
        "0.93,0.06,1200";     // закрыть стол
    static final String LOAD_FIRST_SCRIPT = TABLE_ACTIONS + ";W,4800000";
    static final String WAIT_FIRST_SCRIPT = "W,4800000;" + TABLE_ACTIONS;

    static String scriptForScenario(android.content.Context context) {
        int scenario = context.getSharedPreferences("settings", MODE_PRIVATE)
                .getInt("scenario", SCENARIO_LOAD_FIRST);
        return scenario == SCENARIO_WAIT_FIRST ? WAIT_FIRST_SCRIPT : LOAD_FIRST_SCRIPT;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 32, 32, 32);

        TextView hint = new TextView(this);
        hint.setText("1) Включи службу доступности и разреши плавающую панель.\n2) Выбери сценарий: загрузить брёвна сразу или сначала подождать 1 ч 20 мин.\n3) Оставь персонажа рядом со столом, закрой окно стола и запусти бота.\n4) После старта панель свернётся в угол. Старт/Стоп доступны на панели.\n\nНа Android 11+ бот локально проверяет экран на окно потери соединения и нажимает «Перезапустить». На старых версиях используется текст службы доступности.\n\nПри выключении или блокировке экрана бот остановится.");
        EditText cycles = new EditText(this);
        cycles.setTag("cycles");
        cycles.setHint("Количество циклов (0 = бесконечно)");
        cycles.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        cycles.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(10)});
        cycles.setText(String.valueOf(getSharedPreferences("settings", MODE_PRIVATE).getInt("cycles", 10)));
        TextView scenarioLabel = new TextView(this);
        scenarioLabel.setText("Сценарий работы");
        RadioGroup scenarios = new RadioGroup(this);
        RadioButton loadFirst = new RadioButton(this);
        loadFirst.setId(android.view.View.generateViewId());
        loadFirst.setText("Сначала загрузить брёвна, затем ждать 1 ч 20 мин");
        RadioButton waitFirst = new RadioButton(this);
        waitFirst.setId(android.view.View.generateViewId());
        waitFirst.setText("Сначала ждать 1 ч 20 мин, затем собрать доски и загрузить брёвна");
        scenarios.addView(loadFirst);
        scenarios.addView(waitFirst);
        int selectedScenario = getSharedPreferences("settings", MODE_PRIVATE)
                .getInt("scenario", SCENARIO_LOAD_FIRST);
        scenarios.check(selectedScenario == SCENARIO_WAIT_FIRST
                ? waitFirst.getId() : loadFirst.getId());
        scenarios.setOnCheckedChangeListener((group, checkedId) -> {
            int scenario = checkedId == waitFirst.getId() ? SCENARIO_WAIT_FIRST : SCENARIO_LOAD_FIRST;
            getSharedPreferences("settings", MODE_PRIVATE).edit().putInt("scenario", scenario).apply();
        });
        Button access = new Button(this); access.setText("Включить службу доступности");
        Button overlay = new Button(this); overlay.setText("Разрешить плавающую панель");
        Button start = new Button(this);  start.setText("Старт");
        Button stop = new Button(this);   stop.setText("Стоп");

        access.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        overlay.setOnClickListener(v -> {
            if (Settings.canDrawOverlays(this)) {
                toast("Плавающая панель включена");
                TapService.refreshFloatingControls();
                return;
            }
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        });
        start.setOnClickListener(v -> {
            if (TapService.instance == null) { toast("Сначала включи службу доступности"); return; }
            int n = cycleCount(cycles);
            getSharedPreferences("settings", MODE_PRIVATE).edit().putInt("cycles", n).apply();
            TapService.prepareForAutomation();
            boolean started = Native.start(TapService.instance, scriptForScenario(this), n);
            if (started) TapService.startReconnectMonitor();
            toast(started ? "Запущено" : "Не удалось запустить");
        });
        stop.setOnClickListener(v -> { Native.stop(); toast("Остановлено"); });

        for (android.view.View v : new android.view.View[]{
                hint, cycles, scenarioLabel, scenarios, access, overlay, start, stop}) root.addView(v);
        ScrollView sv = new ScrollView(this); sv.addView(root);
        setContentView(sv);
    }

    @Override protected void onResume() {
        super.onResume();
        EditText cycles = findViewById(android.R.id.content).findViewWithTag("cycles");
        if (cycles != null && !cycles.hasFocus()) {
            cycles.setText(String.valueOf(getSharedPreferences("settings", MODE_PRIVATE)
                    .getInt("cycles", 10)));
        }
        TapService.refreshFloatingControls();
    }

    @Override protected void onPause() {
        super.onPause();
        EditText cycles = findViewById(android.R.id.content).findViewWithTag("cycles");
        if (cycles != null) {
            getSharedPreferences("settings", MODE_PRIVATE).edit()
                    .putInt("cycles", cycleCount(cycles)).apply();
        }
    }

    private int cycleCount(EditText field) {
        try {
            return (int) Math.max(0, Math.min(
                    Long.parseLong(field.getText().toString()), Integer.MAX_VALUE));
        } catch (NumberFormatException ignored) {
            return 10;
        }
    }

    private void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show(); }
}
