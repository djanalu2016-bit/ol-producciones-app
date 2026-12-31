package com.olproducciones.radio;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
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
        Button favBtn = bigButton("Favoritos", "#FFFFFF", "#0F1E3D");
        favBtn.setContentDescription("Favoritos. Elegir cuáles emisoras son favoritas.");
        favBtn.setOnClickListener(v -> favDialog());
        root.addView(favBtn);
        Button searchBtn = bigButton("Buscar emisoras", "#FFFFFF", "#0F1E3D");
        searchBtn.setContentDescription("Buscar emisoras nuevas en internet");
        searchBtn.setOnClickListener(v -> searchDialog());
        root.addView(searchBtn);
        Button addBtn = bigButton("Agregar emisora", "#FFFFFF", "#0F1E3D");
        addBtn.setOnClickListener(v -> addDialog());
        root.addView(addBtn);
        Button delBtn = bigButton("Quitar una emisora que agregué", "#FFFFFF", "#0F1E3D");
        delBtn.setOnClickListener(v -> removeDialog());
        root.addView(delBtn);
        Button updBtn = bigButton("Buscar actualización", "#FFFFFF", "#0F1E3D");
        updBtn.setOnClickListener(v -> Updater.check(this, false));
        root.addView(updBtn);
        Button termBtn = bigButton("Términos y privacidad", "#FFFFFF", "#0F1E3D");
        termBtn.setOnClickListener(v -> showTerms(false));
        root.addView(termBtn);
        Button aboutBtn = bigButton("Acerca de", "#FFFFFF", "#0F1E3D");
        aboutBtn.setContentDescription("Acerca de. Dice qué versión de la aplicación tienes.");
        aboutBtn.setOnClickListener(v -> aboutDialog());
        root.addView(aboutBtn);
        Switch sw = new Switch(this);
        sw.setText("Leer una reflexión al abrir la app");
        sw.setTextSize(20); sw.setTextColor(Color.WHITE);
        sw.setMinHeight(dp(72)); sw.setMinimumHeight(dp(72));
        sw.setPadding(0, dp(12), 0, dp(12));
        sw.setChecked(prefs().getBoolean("reflect", true));
        sw.setOnCheckedChangeListener((v, on) -> {
            prefs().edit().putBoolean("reflect", on).apply();
            if (!on) { reflection.setVisibility(View.GONE); status.setText("Reflexiones desactivadas."); }
            else status.setText("Reflexiones activadas. Se leerá una al abrir la app.");
        });
        root.addView(sw);
        setContentView(sv);
        UpdateJob.schedule(this);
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
        if (b == null) {
            prefs().edit().putInt("terms_ok", 1).apply();
            Updater.check(this, true);
        }
    }

    private void showAsset(String f, String title) {
        AlertDialog d = new AlertDialog.Builder(this).setTitle(title).setMessage(termsText(f)).setPositiveButton("Cerrar", null).show();
        d.getWindow().getDecorView().announceForAccessibility(title);
    }

    private String termsText() { return termsText("terminos.txt"); }

    private String termsText(String f) {
        try {
            InputStream in = getAssets().open(f);
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            in.close();
            return o.toString("UTF-8");
        } catch (Exception e) { return "No se pudo leer el texto de los términos."; }
    }

    private void aboutDialog() {
        String v = "?";
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            v = pi.versionName + " (" + pi.versionCode + ")";
        } catch (Exception e) { }
        String msg = "Ol Producciones, la app de las emisoras.\nVersión " + v + ".\n\nSe actualiza sola: al abrirla busca si hay una versión nueva y la instala, sin preguntar.";
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Acerca de Ol Producciones").setMessage(msg).setPositiveButton("Cerrar", null).create();
        d.show();
        d.getWindow().getDecorView().announceForAccessibility("Ol Producciones, versión " + v);
    }

    private void showTerms(final boolean first) {
        String t = termsText();
        AlertDialog.Builder bd = new AlertDialog.Builder(this).setTitle("Términos de uso y privacidad").setMessage(t);
        if (first) {
            bd.setCancelable(false);
            bd.setPositiveButton("Acepto", (d, w) -> { prefs().edit().putInt("terms_ok", 1).apply(); Updater.check(this, true); });
            bd.setNegativeButton("No acepto", (d, w) -> finish());
        } else bd.setPositiveButton("Cerrar", null);
        AlertDialog d = bd.show();
        d.getWindow().getDecorView().announceForAccessibility("Términos de uso y privacidad");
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
        // La app nunca usa una voz propia: la reflexion la lee TalkBack si esta activo.
        // Sin lector de pantalla, solo queda el texto en pantalla y silencio.
        android.view.accessibility.AccessibilityManager am = (android.view.accessibility.AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        if (am != null && am.isEnabled() && am.isTouchExplorationEnabled()) {
            uiHandler.postDelayed(() -> { if (!radioBusy()) reflection.announceForAccessibility(text); }, 1500);
        }
    }

    @Override protected void onStart() { super.onStart(); if (wasStopped) { wasStopped = false; showReflection(); } }
    @Override protected void onStop() { super.onStop(); wasStopped = true; }
    @Override protected void onDestroy() { super.onDestroy(); }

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

    private Set<String> favs() {
        Set<String> f = new HashSet<>();
        try { JSONArray a = new JSONArray(prefs().getString("favs", "[]")); for (int i = 0; i < a.length(); i++) f.add(a.getString(i)); } catch (Exception e) { }
        return f;
    }
    private void saveFavs(Set<String> f) { prefs().edit().putString("favs", new JSONArray(f).toString()).apply(); }
    private boolean isFav(String name) { return favs().contains(name); }
    private void setFav(String name, boolean on) {
        Set<String> f = favs(); if (on) f.add(name); else f.remove(name); saveFavs(f);
        String m = on ? name + " agregada a favoritas. Ahora está al principio de la lista." : name + " quitada de favoritas.";
        render(); status.setText(m);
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
        Set<String> f = favs();
        List<String[]> fav = new ArrayList<>(), rest = new ArrayList<>();
        for (String[] s : stations) (f.contains(s[0]) ? fav : rest).add(s);
        if (!fav.isEmpty()) { list.addView(heading("Favoritas")); addButtons(fav); list.addView(heading("Otras emisoras")); }
        addButtons(rest);
        refresh(RadioService.currentName, RadioService.state);
    }

    private TextView heading(String t) {
        TextView h = new TextView(this);
        h.setText(t); h.setTextSize(20); h.setTextColor(Color.parseColor("#F7C948")); h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(0, dp(16), 0, 0); h.setAccessibilityHeading(true);
        return h;
    }

    // Ids propios para las acciones de TalkBack. No se usa View.generateViewId():
    // devuelve numeros bajos (1, 2, 3...) y choca con las acciones de Android
    // (ACTION_FOCUS 1, ACTION_CLICK 16, ACTION_LONG_CLICK 32...), con lo que un
    // doble toque normal terminaba copiando la URL en vez de reproducir.
    private static final int ACC_FAV = 0x4F4C0001;
    private static final int ACC_COPIAR = 0x4F4C0002;

    private void addButtons(List<String[]> items) {
        for (final String[] s : items) {
            final Button bt = bigButton("", "#F7C948", "#0F1E3D");
            bt.setTypeface(Typeface.DEFAULT_BOLD);
            if (s[1].isEmpty()) { bt.setEnabled(false); }
            bt.setOnClickListener(v -> playOnly(s));
            bt.setOnLongClickListener(v -> { opcionesEmisora(s); return true; });
            bt.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(ACC_FAV, isFav(s[0]) ? "Quitar de favoritas" : "Agregar a favoritas"));
                    info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(ACC_COPIAR, "Copiar la URL"));
                }
                @Override public boolean performAccessibilityAction(View host, int action, Bundle args) {
                    if (action == ACC_FAV) { setFav(s[0], !isFav(s[0])); return true; }
                    if (action == ACC_COPIAR) { copiarUrl(s); return true; }
                    // El toque normal del lector siempre hace lo mismo que un toque en pantalla:
                    // reproducir, o detener si es la que está sonando. Así ninguna acción propia
                    // puede quedarse con ese gesto, que es lo que pasó en la 1.21.9.
                    if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) { bt.performClick(); return true; }
                    return super.performAccessibilityAction(host, action, args);
                }
            });
            list.addView(bt);
            buttons.put(s[0], bt);
        }
    }

    // Tocar una emisora la reproduce; tocar la que ya está sonando la detiene (sugerencia de
    // Ashley: antes había que buscar el botón Detener la radio al final de la lista).
    // Momento en que se detuvo una emisora por tocarla: sirve para que el segundo toque de un
    // doble toque con el dedo no la vuelva a arrancar enseguida.
    private long ultimaParada = 0;

    private void playOnly(String[] s) {
        if (s[1] == null || s[1].isEmpty()) { anunciar("Esta emisora no tiene enlace todavía."); return; }
        if (s[0].equals(RadioService.currentName) && (RadioService.state.equals("playing") || RadioService.state.equals("loading"))) {
            ultimaParada = SystemClock.elapsedRealtime();
            startService(new Intent(this, RadioService.class).setAction(RadioService.ACTION_STOP));
            return;
        }
        if (SystemClock.elapsedRealtime() - ultimaParada < 700) return;
        Intent i = new Intent(this, RadioService.class).setAction(RadioService.ACTION_PLAY).putExtra("name", s[0]).putExtra("url", s[1]);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }

    // Mantener pulsada una emisora abre sus opciones: favoritas y copiar la URL.
    private void opcionesEmisora(final String[] s) {
        final boolean fav = isFav(s[0]);
        final String[] opciones = new String[]{ fav ? "Quitar de favoritas" : "Agregar a favoritas", "Copiar la URL" };
        new AlertDialog.Builder(this)
            .setTitle(s[0])
            .setItems(opciones, (dd, w) -> { if (w == 0) setFav(s[0], !fav); else copiarUrl(s); })
            .setNegativeButton("Cerrar", null)
            .show();
    }

    // Copia la dirección de la emisora al portapapeles y lo dice por el lector.
    private void copiarUrl(String[] s) {
        if (s[1] == null || s[1].isEmpty()) { anunciar("Esta emisora no tiene URL para copiar."); return; }
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("URL de " + s[0], s[1]));
            anunciar("Copiada la URL de " + s[0] + ".");
        } catch (Exception e) { anunciar("No se pudo copiar la URL de " + s[0] + "."); }
    }

    private void anunciar(String m) {
        if (status != null) { status.setText(m); status.announceForAccessibility(m); }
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
            if (!s[1].isEmpty() && isFav(s[0])) bt.setContentDescription(bt.getContentDescription() + ", favorita");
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

    /** Devuelve null si se agregó, o el motivo si no. */
    String addCore(String name, String url) {
        name = name == null ? "" : name.trim(); url = url == null ? "" : url.trim();
        if (name.isEmpty() || !(url.startsWith("https://") || url.startsWith("http://"))) return "No se guardó. Falta el nombre o el enlace no es válido.";
        for (String[] s : stations) {
            if (s[0].equalsIgnoreCase(name)) return "Ya existe una emisora con ese nombre. No se guardó.";
            if (s[1].equals(url)) return "Esa emisora ya está en tu lista, como " + s[0] + ". No se guardó.";
        }
        stations.add(new String[]{name, url, "1"}); saveUser(); render();
        return null;
    }

    private void favDialog() {
        final String[] names = new String[stations.size()]; final boolean[] on = new boolean[names.length];
        Set<String> f = favs();
        for (int i = 0; i < names.length; i++) { names[i] = stations.get(i)[0]; on[i] = f.contains(names[i]); }
        new AlertDialog.Builder(this).setTitle("Favoritos. Marca las emisoras favoritas")
            .setMultiChoiceItems(names, on, (d, w, c) -> on[w] = c)
            .setPositiveButton("Guardar", (d, w) -> {
                Set<String> n = new HashSet<>(); int k = 0;
                for (int i = 0; i < names.length; i++) if (on[i]) { n.add(names[i]); k++; }
                saveFavs(n); render();
                status.setText(k == 0 ? "No hay favoritas. Todas las emisoras están en la lista normal." : k + (k == 1 ? " favorita guardada" : " favoritas guardadas") + ". Están al principio de la lista.");
            }).setNegativeButton("Cancelar", null).show();
    }

    private void searchDialog() {
        final LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(20), dp(10), dp(20), 0);
        final EditText q = field("Nombre de la emisora a buscar", "Nombre de la emisora a buscar");
        q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        final Button go = new Button(this); go.setText("Buscar"); go.setAllCaps(false); go.setTextSize(20); go.setMinHeight(dp(72)); go.setMinimumHeight(dp(72));
        go.setContentDescription("Buscar emisoras con ese nombre");
        final TextView st = new TextView(this); st.setTextSize(18); st.setPadding(0, dp(8), 0, dp(8));
        st.setText("Escribe parte del nombre y toca Buscar.");
        st.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        final ListView lv = new ListView(this);
        lv.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(300)));
        l.addView(q); l.addView(go); l.addView(st); l.addView(lv);
        final List<Directory.Hit> hits = new ArrayList<>();
        final ArrayAdapter<Directory.Hit> ad = new ArrayAdapter<Directory.Hit>(this, android.R.layout.simple_list_item_1, hits) {
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                TextView t = (TextView) super.getView(pos, cv, parent);
                Directory.Hit h = getItem(pos);
                t.setText(h.label); t.setTextSize(18); t.setMinHeight(dp(72));
                t.setContentDescription("Agregar " + h.label);
                return t;
            }
        };
        lv.setAdapter(ad);
        final AlertDialog dlg = new AlertDialog.Builder(this).setTitle("Buscar emisoras").setView(l).setNegativeButton("Cerrar", null).create();
        final Runnable[] doSearch = new Runnable[1];
        doSearch[0] = () -> {
            final String text = q.getText().toString().trim();
            if (text.length() < 2) { String m = "Escribe al menos 2 letras del nombre."; st.setText(m); return; }
            st.setText("Buscando, espera un momento."); go.setEnabled(false); hits.clear(); ad.notifyDataSetChanged();
            new Thread(() -> {
                Directory.Result r = null; String err = null;
                try { r = Directory.search(text); } catch (Exception e) { err = e.getMessage() == null ? "error" : e.getMessage(); }
                final Directory.Result fr = r; final String ferr = err;
                runOnUiThread(() -> {
                    go.setEnabled(true);
                    if (ferr != null) { st.setText("No se pudo buscar. Revisa tu internet e intenta de nuevo."); return; }
                    hits.addAll(fr.hits); ad.notifyDataSetChanged();
                    if (hits.isEmpty()) st.setText("No se encontró ninguna emisora con ese nombre en el directorio. Prueba con una sola palabra, o usa Agregar emisora y pega el enlace.");
                    else st.setText(fr.note + "Se encontraron " + hits.size() + " emisoras. Toca una para agregarla a tu lista.");
                });
            }).start();
        };
        go.setOnClickListener(v -> doSearch[0].run());
        q.setOnEditorActionListener((v, a, e) -> { doSearch[0].run(); return true; });
        lv.setOnItemClickListener((p, v, pos, id) -> {
            Directory.Hit h = hits.get(pos);
            String err = addCore(h.name, h.url);
            String m = err != null ? err : "Emisora " + h.name + " agregada a tu lista. Está al final de la lista de emisoras.";
            st.setText(m); Toast.makeText(this, m, Toast.LENGTH_LONG).show();
            if (err == null) status.setText(m);
        });
        dlg.show();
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
            stations.remove(s); saveUser(); Set<String> ff = favs(); ff.remove(s[0]); saveFavs(ff); render();
            status.setText("Emisora " + s[0] + " quitada.");
        }).setNegativeButton("Cancelar", null).show();
    }
}
