package com.olproducciones.radio;

import android.app.*;
import android.content.*;
import android.media.*;
import android.net.wifi.WifiManager;
import android.os.*;

public class RadioService extends Service {
    public static final String ACTION_PLAY = "play", ACTION_STOP = "stop";
    public interface Listener { void onState(String name, String state); }
    public static volatile String currentName = null;
    public static volatile String state = "stopped"; // stopped, loading, playing, error
    public static volatile Listener listener;

    private MediaPlayer mp;
    private LivePlayer live;
    private boolean useFallback = false;
    private PowerManager.WakeLock wl;
    private WifiManager.WifiLock wifi;
    private AudioManager am;
    private String url;
    private int retries = 0;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() {
        public void onAudioFocusChange(int c) {
            if (mp == null && live == null) return;
            if (live != null) {
                if (c == AudioManager.AUDIOFOCUS_LOSS) stopAll();
                else if (c == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) live.setPaused(true);
                else if (c == AudioManager.AUDIOFOCUS_GAIN) { live.setPaused(false); live.setVolume(1f); }
                else if (c == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) live.setVolume(0.3f);
                return;
            }
            try {
                if (c == AudioManager.AUDIOFOCUS_LOSS) stopAll();
                else if (c == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) { if (mp.isPlaying()) mp.pause(); }
                else if (c == AudioManager.AUDIOFOCUS_GAIN) { if (!mp.isPlaying() && state.equals("playing")) mp.start(); mp.setVolume(1f, 1f); }
                else if (c == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) mp.setVolume(0.3f, 0.3f);
            } catch (Exception e) { }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "olp:radio");
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        wifi = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "olp:wifi");
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String a = i == null ? null : i.getAction();
        if (ACTION_PLAY.equals(a)) {
            currentName = i.getStringExtra("name");
            url = i.getStringExtra("url");
            retries = 0; useFallback = false;
            startForeground(1, notif("Cargando " + currentName));
            startPlayback();
        } else {
            stopAll();
        }
        return START_NOT_STICKY;
    }

    private Notification notif(String text) {
        String ch = "radio";
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(ch) == null)
            nm.createNotificationChannel(new NotificationChannel(ch, "Radio", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Intent s = new Intent(this, RadioService.class).setAction(ACTION_STOP);
        PendingIntent stop = PendingIntent.getService(this, 1, s, PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, ch) : new Notification.Builder(this);
        return b.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("O L Producciones")
            .setContentText(text).setContentIntent(open).setOngoing(true)
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_pause, "Detener", stop).build()).build();
    }

    private void set(String st) {
        state = st;
        Listener l = listener;
        if (l != null) h.post(() -> { Listener l2 = listener; if (l2 != null) l2.onState(currentName, state); });
    }

    private void release() {
        if (live != null) { live.stop(); live = null; }
        if (mp != null) { try { mp.reset(); mp.release(); } catch (Exception e) { } mp = null; }
    }

    private void startPlayback() {
        release();
        set("loading");
        if (!wl.isHeld()) wl.acquire();
        if (!wifi.isHeld()) wifi.acquire();
        am.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        if (!useFallback) {
            final String myUrl = url;
            final LivePlayer[] self = new LivePlayer[1];
            self[0] = new LivePlayer(myUrl, new LivePlayer.Callback() {
                public void onPlaying() {
                    h.post(() -> { if (live != self[0]) return; retries = 0; set("playing");
                        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(1, notif("Sonando " + currentName)); });
                }
                public void onFailed(boolean beforeAudio) {
                    h.post(() -> { if (live != self[0]) return; live = null;
                        if (beforeAudio && !state.equals("stopped")) { useFallback = true; startPlayback(); return; } // usar el reproductor normal
                        onFail(); });
                }
            });
            live = self[0];
            live.start();
            h.postDelayed(() -> { // si en 10 s no suena nada, probar con el reproductor normal
                if (live == self[0] && state.equals("loading")) { useFallback = true; startPlayback(); }
            }, 10000);
            return;
        }
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            mp.setDataSource(url);
            mp.setOnPreparedListener(p -> {
                p.start(); set("playing");
                ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(1, notif("Sonando " + currentName));
            });
            mp.setOnErrorListener((p, w, e) -> { onFail(); return true; });
            mp.setOnCompletionListener(p -> onFail());
            mp.prepareAsync();
        } catch (Exception e) { onFail(); }
    }

    private void onFail() {
        if (url == null || state.equals("stopped")) return;
        if (retries < 5) {
            retries++;
            set("loading");
            h.postDelayed(() -> { if (!state.equals("stopped")) startPlayback(); }, 3000);
        } else {
            set("error");
            stopAll(true);
        }
    }

    private void stopAll() { stopAll(false); }

    private void stopAll(boolean keepError) {
        h.removeCallbacksAndMessages(null);
        release();
        try { am.abandonAudioFocus(focus); } catch (Exception e) { }
        if (wl.isHeld()) wl.release();
        if (wifi.isHeld()) wifi.release();
        url = null;
        if (!keepError) set("stopped");
        stopForeground(true);
        stopSelf();
    }

    @Override public void onDestroy() { release(); if (wl.isHeld()) wl.release(); if (wifi.isHeld()) wifi.release(); super.onDestroy(); }
}
