package com.olproducciones.radio;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Base64;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/** Comprueba version.json en el repo publico, descarga el APK, verifica su SHA-256 y lo entrega al instalador del sistema. */
public class Updater {
    public static final String VERSION_URL = "https://raw.githubusercontent.com/djanalu2016-bit/ol-producciones-app/main/version.json";
    public static final String ACTION_RESULT = "com.olproducciones.radio.INSTALL_RESULT";
    static final int MAX_BYTES = 30 * 1024 * 1024;

    public interface UI {
        void say(String msg);                 // texto de estado (region viva, la lee TalkBack)
        void ask(String title, String msg, String yes, Runnable onYes); // pregunta Si / Ahora no
        void info(String title, String msg);
        void confirm(Intent systemConfirm);   // pantalla de confirmacion del sistema
    }

    public static volatile UI ui;
    static volatile boolean busy = false;
    static volatile boolean bg = false; // instalacion iniciada por la comprobacion automatica, sin pantalla abierta

    public static class Info { int code; String name, apk, b64, sha, notes; }

    static String httpGet(String u) throws IOException {
        byte[] b = httpBytes(u, 1024 * 1024);
        return new String(b, "UTF-8");
    }

    static byte[] httpBytes(String u, int max) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "OLProducciones-Updater");
        c.setRequestProperty("Cache-Control", "no-cache");
        if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        InputStream in = c.getInputStream(); byte[] buf = new byte[16384]; int n;
        while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > max) throw new IOException("demasiado grande"); }
        in.close(); c.disconnect();
        return bo.toByteArray();
    }

    static int installedCode(Context ctx) {
        try { return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionCode; } catch (Exception e) { return 0; }
    }

    static String installedName(Context ctx) {
        try { return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName; } catch (Exception e) { return ""; }
    }

    /** silent=true: al abrir la app, solo habla si hay version nueva. silent=false: boton manual, siempre responde. */
    public static void check(final Activity act, final boolean silent) {
        if (busy) { if (!silent && ui != null) ui.say("Ya se está actualizando, espera un momento."); return; }
        new Thread(() -> {
            Info info = null; String err = null;
            try {
                JSONObject j = new JSONObject(httpGet(VERSION_URL + "?t=" + System.currentTimeMillis()));
                info = new Info();
                info.code = j.getInt("versionCode"); info.name = j.optString("versionName", "");
                info.apk = j.optString("apk_url", ""); info.b64 = j.optString("apk_b64_url", "");
                info.sha = j.optString("sha256", "").toLowerCase(); info.notes = j.optString("notas", "");
            } catch (Exception e) { err = e.getMessage(); }
            final Info fi = info; final String ferr = err;
            act.runOnUiThread(() -> {
                UI u = ui; if (u == null) return;
                if (fi == null) { if (!silent) u.info("No se pudo comprobar", "No se pudo comprobar si hay una versión nueva. Revisa tu internet e intenta de nuevo."); return; }
                if (fi.code <= installedCode(act)) { if (!silent) u.info("Estás al día", "Ya tienes la última versión, la " + installedName(act) + "."); return; }
                final Info finfo = fi;
                String msg = "Hay una versión nueva de Ol Producciones, la " + fi.name + ". ¿Quieres actualizar ahora? "
                    + (fi.notes.isEmpty() ? "" : fi.notes + " ")
                    + "La radio se detendrá un momento mientras se instala.";
                u.ask("Hay una versión nueva", msg, "Sí, actualizar", () -> start(act, finfo));
            });
        }).start();
    }

    static void start(final Activity act, final Info info) {
        UI u = ui;
        if (Build.VERSION.SDK_INT >= 26 && !act.getPackageManager().canRequestPackageInstalls()) {
            if (u != null) u.ask("Falta un permiso, solo esta vez",
                "Android pide un permiso la primera vez. Al tocar Continuar se abre la pantalla Instalar apps desconocidas de Ol Producciones. Activa el interruptor Permitir de esta fuente. Luego vuelve atrás con el gesto o botón Atrás y toca Buscar actualización otra vez.",
                "Continuar", () -> {
                    Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.getPackageName()));
                    act.startActivity(i);
                });
            return;
        }
        busy = true;
        act.startService(new Intent(act, RadioService.class).setAction(RadioService.ACTION_STOP));
        if (u != null) u.say("Descargando la versión " + info.name + ". Espera un momento.");
        new Thread(() -> {
            String err = null;
            try {
                File f = new File(act.getCacheDir(), "update.apk");
                byte[] apk = null;
                if (!info.apk.isEmpty()) { try { apk = httpBytes(info.apk, MAX_BYTES); } catch (Exception e) { apk = null; } }
                if (apk == null && !info.b64.isEmpty()) {
                    byte[] t = httpBytes(info.b64, MAX_BYTES * 2);
                    apk = Base64.decode(new String(t, "US-ASCII").replaceAll("\\s", ""), Base64.DEFAULT);
                }
                if (apk == null) throw new IOException("no se pudo descargar");
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                StringBuilder sb = new StringBuilder();
                for (byte b : md.digest(apk)) sb.append(String.format("%02x", b));
                if (info.sha.isEmpty() || !sb.toString().equals(info.sha)) throw new IOException("verificación fallida");
                FileOutputStream fo = new FileOutputStream(f); fo.write(apk); fo.close();
                install(act, f);
            } catch (Exception e) { err = e.getMessage(); }
            final String ferr = err;
            if (ferr != null) act.runOnUiThread(() -> {
                busy = false;
                UI uu = ui; if (uu != null) uu.info("No se pudo actualizar", "No se pudo descargar o verificar la actualización, así que no se instaló nada. Tu app sigue igual. Intenta más tarde.");
            });
        }).start();
    }

    static void install(Context act, File f) throws IOException {
        PackageInstaller pi = act.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(act.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) { try { sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED); } catch (Throwable t) { } }
        int id = pi.createSession(sp);
        PackageInstaller.Session s = pi.openSession(id);
        OutputStream os = s.openWrite("update.apk", 0, f.length());
        InputStream in = new FileInputStream(f); byte[] buf = new byte[65536]; int n;
        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        in.close(); s.fsync(os); os.close();
        Intent i = new Intent(act, InstallReceiver.class).setAction(ACTION_RESULT);
        PendingIntent pend = PendingIntent.getBroadcast(act, id, i, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
        s.commit(pend.getIntentSender());
        s.close();
    }

    /** Llamado por InstallReceiver con el resultado del sistema. */
    static void onResult(final Context ctx, Intent intent) {
        int st = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        UI u = ui;
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent c = (Intent) intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (c == null) return;
            if (bg) { notifyUser(ctx, "Actualización lista", "Toca aquí para instalar la nueva versión de Ol Producciones. Android pide una confirmación.", c); }
            else if (u != null) { u.say("Android va a pedir tu confirmación para instalar. Toca Instalar o Actualizar."); u.confirm(c); }
            else { c.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(c); }
        } else if (st == PackageInstaller.STATUS_SUCCESS) {
            busy = false; bg = false;
        } else {
            busy = false;
            boolean wasBg = bg; bg = false;
            if (wasBg) return;
            if (st == PackageInstaller.STATUS_FAILURE_ABORTED) { if (u != null) u.info("Actualización cancelada", "No se instaló. Tu app sigue igual. Puedes volver a intentarlo con Buscar actualización."); }
            else if (u != null) u.info("No se pudo instalar", "Android no pudo instalar la actualización. Tu app sigue igual.");
        }
    }

    static void notifyUser(Context ctx, String title, String text, Intent target) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            String ch = "olp_update";
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(ch) == null)
                nm.createNotificationChannel(new android.app.NotificationChannel(ch, "Actualizaciones", android.app.NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent pi = PendingIntent.getActivity(ctx, 77, target, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
            android.app.Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new android.app.Notification.Builder(ctx, ch) : new android.app.Notification.Builder(ctx);
            b.setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle(title).setContentText(text)
                .setStyle(new android.app.Notification.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true);
            nm.notify(77, b.build());
        } catch (Exception e) { }
    }

    /** Comprobacion automatica (cada 1 a 1,5 h, sin abrir la app). No actualiza mientras suena la radio. */
    static void background(Context ctx) {
        if (busy) return;
        if (RadioService.state.equals("playing") || RadioService.state.equals("loading")) return;
        try {
            JSONObject j = new JSONObject(httpGet(VERSION_URL + "?t=" + System.currentTimeMillis()));
            Info info = new Info();
            info.code = j.getInt("versionCode"); info.name = j.optString("versionName", "");
            info.apk = j.optString("apk_url", ""); info.b64 = j.optString("apk_b64_url", "");
            info.sha = j.optString("sha256", "").toLowerCase(); info.notes = j.optString("notas", "");
            if (info.code <= installedCode(ctx)) return;
            if (Build.VERSION.SDK_INT >= 26 && !ctx.getPackageManager().canRequestPackageInstalls()) {
                android.content.SharedPreferences sp = ctx.getSharedPreferences("olp", Context.MODE_PRIVATE);
                if (sp.getInt("avisado_code", 0) != info.code) {
                    sp.edit().putInt("avisado_code", info.code).apply();
                    notifyUser(ctx, "Hay una versión nueva de Ol Producciones", "Abre la app y toca Buscar actualización. La primera vez Android pide un permiso.", ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName()));
                }
                return;
            }
            busy = true; bg = true;
            byte[] apk = null;
            if (!info.apk.isEmpty()) { try { apk = httpBytes(info.apk, MAX_BYTES); } catch (Exception e) { apk = null; } }
            if (apk == null && !info.b64.isEmpty()) {
                byte[] t = httpBytes(info.b64, MAX_BYTES * 2);
                apk = Base64.decode(new String(t, "US-ASCII").replaceAll("\\s", ""), Base64.DEFAULT);
            }
            if (apk == null) throw new IOException("no se pudo descargar");
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest(apk)) sb.append(String.format("%02x", b));
            if (info.sha.isEmpty() || !sb.toString().equals(info.sha)) throw new IOException("verificación fallida");
            File f = new File(ctx.getCacheDir(), "update.apk");
            FileOutputStream fo = new FileOutputStream(f); fo.write(apk); fo.close();
            install(ctx, f);
        } catch (Exception e) { busy = false; bg = false; }
    }
}
