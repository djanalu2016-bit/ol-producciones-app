package com.olproducciones.radio;

import android.media.*;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;

/**
 * Reproductor MP3 en vivo con poco retraso. Descarta el "burst" que mandan los servidores al conectar
 * y mantiene una cola corta (objetivo 0.8 s, maximo 2 s), decodifica con MediaCodec y toca con AudioTrack.
 */
public class LivePlayer {
    public interface Callback { void onPlaying(); void onFailed(boolean beforeAudio); }

    private static final double TARGET_S = 0.8, MAX_S = 2.0;
    private final String url;
    private final Callback cb;
    private volatile boolean running = true;
    private volatile boolean started = false;
    private volatile float volume = 1f;
    private volatile boolean paused = false;
    private HttpURLConnection conn;
    private AudioTrack track;
    private Thread reader, player;

    private final ArrayDeque<Mp3FrameReader.Frame> queue = new ArrayDeque<>();
    private double queued = 0;

    public LivePlayer(String url, Callback cb) { this.url = url; this.cb = cb; }

    public void start() {
        reader = new Thread(this::readLoop, "olp-reader");
        player = new Thread(this::playLoop, "olp-player");
        reader.start(); player.start();
    }

    public void setVolume(float v) { volume = v; AudioTrack t = track; if (t != null) try { t.setVolume(v); } catch (Exception e) { } }
    public void setPaused(boolean p) {
        paused = p; AudioTrack t = track;
        if (t != null) try { if (p) t.pause(); else t.play(); } catch (Exception e) { }
    }

    public void stop() {
        running = false;
        try { if (conn != null) conn.disconnect(); } catch (Exception e) { }
        synchronized (queue) { queue.notifyAll(); }
    }

    private void fail() {
        if (!running) return;
        running = false;
        final boolean before = !started;
        try { if (conn != null) conn.disconnect(); } catch (Exception e) { }
        synchronized (queue) { queue.notifyAll(); }
        cb.onFailed(before);
    }

    private void readLoop() {
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(10000); conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent", "OLProducciones/1.4");
            conn.setRequestProperty("Icy-MetaData", "0");
            if (conn.getResponseCode() != 200) { fail(); return; }
            InputStream in = conn.getInputStream();
            Mp3FrameReader fr = new Mp3FrameReader(new java.io.BufferedInputStream(in, 8192));
            Mp3FrameReader.Frame f;
            while (running && (f = fr.next()) != null) {
                synchronized (queue) {
                    queue.addLast(f); queued += f.seconds();
                    if (queued > MAX_S) { // ponerse al dia: tirar lo mas viejo
                        while (queued > TARGET_S && queue.size() > 1) queued -= queue.pollFirst().seconds();
                    }
                    queue.notifyAll();
                }
            }
            fail(); // el flujo en vivo no deberia terminar
        } catch (Throwable e) { fail(); }
    }

    private AudioTrack makeTrack(int sr, int ch) {
        int chMask = ch == 1 ? AudioFormat.CHANNEL_OUT_MONO : AudioFormat.CHANNEL_OUT_STEREO;
        int min = AudioTrack.getMinBufferSize(sr, chMask, AudioFormat.ENCODING_PCM_16BIT);
        int want = (int) (sr * ch * 2 * 0.25);
        AudioTrack t = new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(new AudioFormat.Builder().setSampleRate(sr).setChannelMask(chMask).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(Math.max(min, want)).setTransferMode(AudioTrack.MODE_STREAM).build();
        t.setVolume(volume);
        if (!paused) t.play();
        return t;
    }

    private void playLoop() {
        MediaCodec codec = null;
        try {
            Mp3FrameReader.Frame first;
            synchronized (queue) {
                while (running && queue.isEmpty()) queue.wait(500);
                if (!running) return;
                first = queue.peekFirst();
            }
            int sr = first.sampleRate, ch = first.channels;
            final boolean aac = first.aac;
            if (aac) {
                MediaFormat mf = MediaFormat.createAudioFormat("audio/mp4a-latm", sr, ch);
                mf.setByteBuffer("csd-0", ByteBuffer.wrap(first.csd));
                mf.setInteger(MediaFormat.KEY_IS_ADTS, 0);
                codec = MediaCodec.createDecoderByType("audio/mp4a-latm");
                codec.configure(mf, null, null, 0);
            } else {
                codec = MediaCodec.createDecoderByType("audio/mpeg");
                codec.configure(MediaFormat.createAudioFormat("audio/mpeg", sr, ch), null, null, 0);
            }
            codec.start();
            track = makeTrack(sr, ch);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            byte[] pcm = new byte[16384];
            long pts = 0;
            while (running) {
                Mp3FrameReader.Frame f;
                synchronized (queue) {
                    while (running && queue.isEmpty()) queue.wait(500);
                    if (!running) break;
                    f = queue.pollFirst(); queued -= f.seconds();
                }
                if (f.sampleRate != sr || f.channels != ch || f.aac != aac) { fail(); return; }
                int idx = codec.dequeueInputBuffer(20000);
                if (idx >= 0) {
                    ByteBuffer ib = codec.getInputBuffer(idx); ib.clear(); ib.put(f.data);
                    codec.queueInputBuffer(idx, 0, f.data.length, pts, 0);
                    pts += (long) (f.seconds() * 1e6);
                }
                int o;
                while ((o = codec.dequeueOutputBuffer(info, 0)) != MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        MediaFormat of = codec.getOutputFormat();
                        int nsr = of.getInteger(MediaFormat.KEY_SAMPLE_RATE), nch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        if (nsr != sr || nch != ch) { // p. ej. AAC con SBR: el decodificador entrega otra tasa
                            try { track.pause(); track.flush(); track.release(); } catch (Exception e) { }
                            sr = nsr; ch = nch; track = makeTrack(sr, ch);
                        }
                        continue;
                    }
                    if (o < 0) continue;
                    if (info.size > 0) {
                        ByteBuffer ob = codec.getOutputBuffer(o); ob.position(info.offset); ob.limit(info.offset + info.size);
                        int left = info.size;
                        while (left > 0 && running) {
                            int n = Math.min(left, pcm.length); ob.get(pcm, 0, n);
                            int w = track.write(pcm, 0, n);
                            if (w < 0) { codec.releaseOutputBuffer(o, false); fail(); return; }
                            left -= n;
                            if (!started && running) { started = true; cb.onPlaying(); }
                        }
                    }
                    codec.releaseOutputBuffer(o, false);
                }
            }
        } catch (Throwable e) { fail(); }
        finally {
            try { if (codec != null) { codec.stop(); codec.release(); } } catch (Throwable e) { }
            try { if (track != null) { track.pause(); track.flush(); track.release(); } } catch (Throwable e) { }
        }
    }
}
