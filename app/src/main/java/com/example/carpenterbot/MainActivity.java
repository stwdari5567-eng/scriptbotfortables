package com.example.carpenterbot;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;

public class MainActivity extends Activity {
    // Сценарий "x,y,пауза_мс" (x,y — доли экрана). Подгони под своё устройство.
    static final String DEFAULT_SCRIPT =
        "0.52,0.55,1500;" +   // открыть стол плотника
        "0.32,0.08,700;"  +   // вкладка «Ресурсы»
        "0.23,0.24,1200;" +   // стопка брёвен -> 20 шт. в слот, крафт пошёл
        "0.93,0.06,4800000;" + // «Закрыть», ждать 1 ч 20 мин
        "0.52,0.55,1500;" +   // снова открыть стол
        "0.73,0.53,800;"  +   // забрать доски из выходного слота
        "0.93,0.06,1500";     // «Закрыть»

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 32, 32, 32);

        TextView hint = new TextView(this);
        hint.setText("1) Включи службу доступности «Carpenter Bot».\n2) Открой игру рядом со столом плотника.\n3) Нажми «Старт», свернись в игру.\nКаждый цикл: положить брёвна, через 1 ч 20 мин забрать доски и загрузить новые брёвна.");
        EditText script = new EditText(this);
        script.setText(DEFAULT_SCRIPT.replace(";", ";\n"));
        EditText cycles = new EditText(this);
        cycles.setHint("Количество циклов (0 = бесконечно)");
        cycles.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        cycles.setText("10");
        Button access = new Button(this); access.setText("Включить службу доступности");
        Button start = new Button(this);  start.setText("Старт");
        Button stop = new Button(this);   stop.setText("Стоп");

        access.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        start.setOnClickListener(v -> {
            if (TapService.instance == null) { toast("Сначала включи службу доступности"); return; }
            String s = script.getText().toString().replace("\n", "").trim();
            int n = 0; try { n = Integer.parseInt(cycles.getText().toString()); } catch (Exception ignored) {}
            toast(Native.start(TapService.instance, s, n) ? "Запущено" : "Ошибка в сценарии");
        });
        stop.setOnClickListener(v -> { Native.stop(); toast("Остановлено"); });

        for (android.view.View v : new android.view.View[]{hint, script, cycles, access, start, stop}) root.addView(v);
        ScrollView sv = new ScrollView(this); sv.addView(root);
        setContentView(sv);
    }
    private void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show(); }
}
