package com.olproducciones.radio;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity implements RadioService.Listener {
    private LinearLayout list;
    private TextView status;
    private final List<String[]> stations = new ArrayList<>(); // name, url, userAdded(1/0)
    private final Map<String, Button> buttons = new HashMap<>();
    private Button stopBtn;
    private TextView reflection;
    private android.speech.tts.TextToSpeech tts;
    private boolean wasStopped = true;
    private final android.os.Handler uiHandler = new android.os.Handler();
    private List<String> reflections = new ArrayList<>();

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.parseColor("#0F1E3D"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(24), dp(16), dp(24));
        sv.addView(root);
        TextView title = new TextView(this);
        title.setText("Ol Producciones"); title.setContentDescription("Ol Producciones");
        title.setTextSize(30); title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.parseColor("#F7C948"));
        title.setAccessibilityHeading(true);
        root.addView(title);
        reflection = new TextView(this);
        reflection.setTextSize(22); reflection.setTextColor(Color.parseColor("#F7C948")); reflection.setTypeface(Typeface.DEFAULT, Typeface.ITALIC);
        reflection.setPadding(0, dp(12), 0, 0);
        reflection.setVisibility(View.GONE);
        root.addView(reflection);
        status = new TextView(this);
        status.setTextSize(22); status.setTextColor(Color.WHITE);
        status.setPadding(0, dp(12), 0, dp(12));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(status);
        TextView h2 = new TextView(this);
        h2.setText("Emisoras"); h2.setTextSize(22); h2.setTextColor(Color.WHITE); h2.setTypeface(Typeface.DEFAULT_BOLD);
        h2.setAccessibilityHeading(true);
        root.addView(h2);
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);
        stopBtn = bigButton("Detener la radio", "#B3261E", "#FFFFFF");
        stopBtn.setOnClickListener(v -> { startService(new Intent(this, RadioService.class).setAction(RadioService.ACTION_STOP)); });
        root.addView(stopBtn);
        Button addBtn = bigButton("Agregar emisora", "#FFFFFF", "#0F1E3D");
        addBtn.setOnClickListener(v -> addDialog());
        root.addView(addBtn);
        Button delBtn = bigButton("Quitar una emisora que agregué", "#FFFFFF", "#0F1E3D");
        delBtn.setOnClickListener(v -> removeDialog());
        root.addView(delBtn);
        Button updBtn = bigButton("Buscar actualización", "#FFFFFF", "#0F1E3D");
        updBtn.setOnClickListener(v -> Updater.check(this, false));
        root.addView(updBtn);
        Switch sw = new Switch(this);
        sw.setText("Leer una reflexión al abrir la app");
        sw.setTextSize(20); sw.setTextColor(Color.WHITE);
        sw.setMinHeight(dp(72)); sw.setMinimumHeight(dp(72));
        sw.setPadding(0, dp(12), 0, dp(12));
        sw.setChecked(prefs().getBoolean("reflect", true));
        sw.setOnCheckedChangeListener((v, on) -> {
            prefs().edit().putBoolean("reflect", on).apply();
            if (!on) { if (tts != null) tts.stop(); reflection.setVisibility(View.GONE); status.setText("Reflexiones desactivadas."); }
            else status.setText("Reflexiones activadas. Se leerá una al abrir la app.");
        });
        root.addView(sw);
        setContentView(sv);
        loadStations();
        loadReflections();
        render();
        Updater.ui = new Updater.UI() {
            public void say(String m) { status.setText(m); }
            public void ask(String t, String m, String yes, final Runnable onYes) {
                AlertDialog d = new AlertDialog.Builder(MainActivity.this).setTitle(t).setMessage(m)
                    .setPositiveButton(yes, (dd, w) -> onYes.run()).setNegativeButton("Ahora no", null).show();
                d.getWindow().getDecorView().announceForAccessibility(t + ". " + m);
            }
            public void info(String t, String m) {
                new AlertDialog.Builder(MainActivity.this).setTitle(t).setMessage(m).setPositiveButton("Aceptar", null).show();
            }
            public void confirm(Intent c) { try { startActivity(c); } catch (Exception e) { } }
        };
        if (b == null) Updater.check(this, true);
    }

    private void loadReflections() {
        try {
            InputStream in = getAssets().open("reflexiones.txt");
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) if (!line.trim().isEmpty()) reflections.add(line.trim());
        } catch (Exception e) { }
    }

    private String pickReflection() {
        if (reflections.isEmpty()) return null;
        Set<String> used = new HashSet<>(Arrays.asList(prefs().getString("refl_used", "").split(",")));
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < reflections.size(); i++) if (!used.contains(String.valueOf(i))) free.add(i);
        String usedStr = prefs().getString("refl_used", "");
        if (free.isEmpty()) { usedStr = ""; for (int i = 0; i < reflections.size(); i++) free.add(i); }
        int pick = free.get(new Random().nextInt(free.size()));
        prefs().edit().putString("refl_used", usedStr.isEmpty() ? String.valueOf(pick) : usedStr + "," + pick).apply();
        return reflections.get(pick);
    }

    private boolean radioBusy() { return RadioService.state.equals("playing") || RadioService.state.equals("loading"); }

    private void showReflection() {
        if (!prefs().getBoolean("reflect", true)) { reflection.setVisibility(View.GONE); return; }
        final String text = pickReflection();
        if (text == null) return;
        reflection.setText(text); reflection.setVisibility(View.VISIBLE);
        if (radioBusy()) return; // no hablar encima de la radio
        android.view.accessibility.AccessibilityManager am = (android.view.accessibility.AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        if (am != null && am.isEnabled() && am.isTouchExplorationEnabled()) {
            // TalkBack activo: que lo diga TalkBack (evita doble voz)
            uiHandler.postDelayed(() -> { if (!radioBusy()) reflection.announceForAccessibility(text); }, 1500);
        } else {
            if (tts != null) { try { tts.stop(); tts.shutdown(); } catch (Exception e) { } }
            tts = new android.speech.tts.TextToSpeech(this, st -> {
                if (st != android.speech.tts.TextToSpeech.SUCCESS || tts == null) return;
                int r = tts.setLanguage(new Locale("es"));
                if (r < android.speech.tts.TextToSpeech.LANG_AVAILABLE) return;
                tts.setAudioAttributes(new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
                if (!radioBusy()) tts.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "refl");
            });
        }
    }

    @Override protected void onStart() { super.onStart(); if (wasStopped) { wasStopped = false; showReflection(); } }
    @Override protected void onStop() { super.onStop(); wasStopped = true; if (tts != null) tts.stop(); }
    @Override protected void onDestroy() { super.onDestroy(); if (tts != null) { tts.shutdown(); tts = null; } }

    private Button bigButton(String text, String bg, String fg) {
        Button bt = new Button(this);
        bt.setText(text); bt.setTextSize(24); bt.setAllCaps(false);
        bt.setBackgroundColor(Color.parseColor(bg)); bt.setTextColor(Color.parseColor(fg));
        bt.setMinHeight(dp(88)); bt.setMinimumHeight(dp(88));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        bt.setLayoutParams(lp);
        return bt;
    }

    private SharedPreferences prefs() { return getSharedPreferences("olp", MODE_PRIVATE); }

    private void loadStations() {
        stations.clear();
        try {
            InputStream in = getAssets().open("stations.json");
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            JSONArray a = new JSONArray(bo.toString("UTF-8"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                stations.add(new String[]{o.getString("name"), o.optString("url", ""), "0"});
            }
        } catch (Exception e) { }
        try {
            JSONArray a = new JSONArray(prefs().getString("user", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                stations.add(new String[]{o.getString("name"), o.getString("url"), "1"});
            }
        } catch (Exception e) { }
    }

    private void saveUser() {
        JSONArray a = new JSONArray();
        try {
            for (String[] s : stations) if (s[2].equals("1")) a.put(new JSONObject().put("name", s[0]).put("url", s[1]));
        } catch (Exception e) { }
        prefs().edit().putString("user", a.toString()).apply();
    }

    private void render() {
        list.removeAllViews(); buttons.clear();
        for (final String[] s : stations) {
            final Button bt = bigButton("", "#F7C948", "#0F1E3D");
            bt.setTypeface(Typeface.DEFAULT_BOLD);
            if (s[1].isEmpty()) { bt.setEnabled(false); }
            bt.setOnClickListener(v -> toggle(s));
            list.addView(bt); buttons.put(s[0], bt);
        }
        refresh(RadioService.currentName, RadioService.state);
    }

    private void toggle(String[] s) {
        if (s[0].equals(RadioService.currentName) && !RadioService.state.equals("stopped") && !RadioService.state.equals("error")) {
            startService(new Intent(this, RadioService.class).setAction(RadioService.ACTION_STOP));
            return;
        }
        Intent i = new Intent(this, RadioService.class).setAction(RadioService.ACTION_PLAY).putExtra("name", s[0]).putExtra("url", s[1]);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }

    private void refresh(String name, String st) {
        String msg;
        if (st.equals("playing")) msg = "Sonando " + name + ".";
        else if (st.equals("loading")) msg = "Conectando con " + name + ", espera un momento.";
        else if (st.equals("error")) msg = "No se pudo reproducir " + name + ". Revisa tu internet e intenta de nuevo.";
        else msg = "La radio está detenida. Elige una emisora.";
        if (!msg.contentEquals(status.getText())) status.setText(msg);
        for (String[] s : stations) {
            Button bt = buttons.get(s[0]);
            if (bt == null) continue;
            boolean cur = s[0].equals(name) && (st.equals("playing") || st.equals("loading"));
            if (s[1].isEmpty()) { bt.setText(s[0] + ", enlace pendiente"); bt.setContentDescription(s[0] + ", enlace pendiente, no disponible"); }
            else if (cur) { bt.setText(s[0] + (st.equals("playing") ? " (sonando)" : " (conectando)")); bt.setContentDescription(s[0] + (st.equals("playing") ? ", sonando. Toca para detener." : ", conectando. Toca para detener.")); }
            else { bt.setText(s[0]); bt.setContentDescription("Reproducir " + s[0]); }
        }
        stopBtn.setContentDescription("Detener la radio");
    }

    @Override public void onState(String name, String st) { refresh(name, st); }
    @Override protected void onResume() { super.onResume(); RadioService.listener = this; refresh(RadioService.currentName, RadioService.state); }
    @Override protected void onPause() { super.onPause(); if (RadioService.listener == this) RadioService.listener = null; }

    private EditText field(String hint, String desc) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setContentDescription(desc); e.setTextSize(20); e.setSingleLine(true);
        return e;
    }

    private void addDialog() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(20), dp(10), dp(20), 0);
        final EditText n = field("Nombre de la emisora", "Nombre de la emisora");
        final EditText u = field("Enlace de la emisora, que empiece con https", "Enlace de la emisora, que empiece con https");
        u.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_URI);
        l.addView(n); l.addView(u);
        Button cp = new Button(this); cp.setText("Copiar enlace"); cp.setAllCaps(false); cp.setTextSize(20); cp.setMinHeight(dp(72)); cp.setMinimumHeight(dp(72));
        cp.setContentDescription("Copiar enlace. Copia lo que escribiste en el campo del enlace.");
        cp.setOnClickListener(v -> {
            String t = u.getText().toString().trim();
            if (t.isEmpty()) { String m = "No hay enlace para copiar. El campo del enlace está vacío."; Toast.makeText(this, m, Toast.LENGTH_LONG).show(); v.announceForAccessibility(m); return; }
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("enlace", t));
            String m = "Enlace copiado."; Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); v.announceForAccessibility(m);
        });
        Button ps = new Button(this); ps.setText("Pegar enlace"); ps.setAllCaps(false); ps.setTextSize(20); ps.setMinHeight(dp(72)); ps.setMinimumHeight(dp(72));
        ps.setContentDescription("Pegar enlace. Pone en el campo del enlace lo último que copiaste.");
        ps.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            String t = "";
            try { if (cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) { CharSequence c = cm.getPrimaryClip().getItemAt(0).coerceToText(this); if (c != null) t = c.toString().trim(); } } catch (Exception e) { }
            if (t.isEmpty()) { String m = "No hay nada copiado para pegar."; Toast.makeText(this, m, Toast.LENGTH_LONG).show(); v.announceForAccessibility(m); return; }
            u.setText(t); u.setSelection(t.length());
            String m = "Enlace pegado."; Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); v.announceForAccessibility(m);
        });
        l.addView(cp); l.addView(ps);
        new AlertDialog.Builder(this).setTitle("Agregar emisora").setView(l)
            .setPositiveButton("Guardar", (d, w) -> {
                String name = n.getText().toString().trim(), url = u.getText().toString().trim();
                if (name.isEmpty() || !(url.startsWith("https://") || url.startsWith("http://"))) {
                    Toast.makeText(this, "Falta el nombre o el enlace no es válido. No se guardó.", Toast.LENGTH_LONG).show();
                    status.setText("No se guardó. Falta el nombre o el enlace no es válido.");
                    return;
                }
                for (String[] s : stations) if (s[0].equalsIgnoreCase(name)) { status.setText("Ya existe una emisora con ese nombre. No se guardó."); return; }
                stations.add(new String[]{name, url, "1"}); saveUser(); render();
                status.setText("Emisora " + name + " agregada.");
            }).setNegativeButton("Cancelar", null).show();
    }

    private void removeDialog() {
        final List<String[]> mine = new ArrayList<>();
        for (String[] s : stations) if (s[2].equals("1")) mine.add(s);
        if (mine.isEmpty()) { status.setText("No hay emisoras agregadas por ti para quitar."); return; }
        String[] names = new String[mine.size()];
        for (int i = 0; i < names.length; i++) names[i] = mine.get(i)[0];
        new AlertDialog.Builder(this).setTitle("Quitar emisora").setItems(names, (d, w) -> {
            String[] s = mine.get(w);
            stations.remove(s); saveUser(); render();
            status.setText("Emisora " + s[0] + " quitada.");
        }).setNegativeButton("Cancelar", null).show();
    }
}
