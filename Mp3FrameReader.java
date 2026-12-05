package com.olproducciones.radio;

import java.io.IOException;
import java.io.InputStream;

/** Lee tramas MP3 una por una de un flujo en vivo. Sin dependencias de Android. */
public class Mp3FrameReader {
    public static class Frame {
        public byte[] data; public int sampleRate, channels, samples;
        public boolean aac; public byte[] csd; // aac: data = trama sin cabecera ADTS
        public double seconds() { return (double) samples / sampleRate; }
    }
    private static final int[] BR1 = {0,32,40,48,56,64,80,96,112,128,160,192,224,256,320,0};
    private static final int[] BR2 = {0,8,16,24,32,40,48,56,64,80,96,112,128,144,160,0};
    private static final int[][] SR = {{44100,48000,32000},{22050,24000,16000},{11025,12000,8000}};

    private final InputStream in;
    private byte[] buf = new byte[32768];
    private int start = 0, end = 0;
    private int junk = 0;
    public Mp3FrameReader(InputStream in) { this.in = in; }

    private boolean fill(int need) throws IOException {
        while (end - start < need) {
            if (start > 0 && end == buf.length) { System.arraycopy(buf, start, buf, 0, end - start); end -= start; start = 0; }
            if (end == buf.length) return false;
            int n = in.read(buf, end, buf.length - end);
            if (n < 0) return false;
            end += n;
        }
        return true;
    }

    private static final int[] AAC_SR = {96000,88200,64000,48000,44100,32000,24000,22050,16000,12000,11025,8000};

    /** Cabecera ADTS (AAC): {longitud total, sampleRate, canales, 1024, tamano cabecera, perfil, indiceSR} o null. */
    static int[] adts(byte[] b, int o) {
        if ((b[o] & 0xFF) != 0xFF || (b[o + 1] & 0xF6) != 0xF0) return null;
        int prof = (b[o + 2] >> 6) & 3, sf = (b[o + 2] >> 2) & 15;
        int ch = ((b[o + 2] & 1) << 2) | ((b[o + 3] >> 6) & 3);
        int len = ((b[o + 3] & 3) << 11) | ((b[o + 4] & 0xFF) << 3) | ((b[o + 5] >> 5) & 7);
        int hdr = (b[o + 1] & 1) == 1 ? 7 : 9;
        if (sf >= 12 || ch < 1 || ch > 2 || len <= hdr) return null;
        return new int[]{len, AAC_SR[sf], ch, 1024, hdr, prof, sf};
    }

    /** Devuelve {longitud, sampleRate, canales, muestras} o null si no es una cabecera válida. */
    static int[] header(byte[] b, int o) {
        if ((b[o] & 0xFF) != 0xFF || (b[o + 1] & 0xE0) != 0xE0) return null;
        int ver = (b[o + 1] >> 3) & 3, layer = (b[o + 1] >> 1) & 3;
        if (ver == 1 || layer != 1) return null; // solo MPEG 1, 2 y 2.5, capa III
        int bi = (b[o + 2] >> 4) & 15, si = (b[o + 2] >> 2) & 3, pad = (b[o + 2] >> 1) & 1;
        if (bi == 0 || bi == 15 || si == 3) return null;
        boolean v1 = ver == 3;
        int sr = SR[v1 ? 0 : (ver == 2 ? 1 : 2)][si];
        int br = (v1 ? BR1 : BR2)[bi] * 1000;
        int len = (v1 ? 144 : 72) * br / sr + pad;
        int ch = ((b[o + 3] >> 6) & 3) == 3 ? 1 : 2;
        return new int[]{len, sr, ch, v1 ? 1152 : 576};
    }

    /** Siguiente trama, o null si se acabó el flujo. Lanza IOException si no hay MP3 (demasiada basura). */
    public Frame next() throws IOException {
        while (true) {
            if (!fill(10)) return null;
            if (buf[start] == 'I' && buf[start + 1] == 'D' && buf[start + 2] == '3') { // etiqueta ID3
                int size = ((buf[start + 6] & 0x7F) << 21) | ((buf[start + 7] & 0x7F) << 14) | ((buf[start + 8] & 0x7F) << 7) | (buf[start + 9] & 0x7F);
                int skip = size + 10;
                while (skip > 0) {
                    if (!fill(1)) return null;
                    int t = Math.min(skip, end - start); start += t; skip -= t;
                }
                continue;
            }
            if (!fill(4)) return null;
            int[] ad = adts(buf, start);
            if (ad != null && ad[0] < buf.length - 8) {
                if (!fill(ad[0] + 4)) { if (end - start < ad[0]) return null; }
                boolean ok2 = end - start < ad[0] + 4 || adts(buf, start + ad[0]) != null;
                if (ok2) {
                    Frame f = new Frame(); f.aac = true;
                    f.data = new byte[ad[0] - ad[4]]; System.arraycopy(buf, start + ad[4], f.data, 0, f.data.length);
                    f.sampleRate = ad[1]; f.channels = ad[2]; f.samples = 1024;
                    int aot = ad[5] + 1;
                    f.csd = new byte[]{(byte) ((aot << 3) | (ad[6] >> 1)), (byte) (((ad[6] & 1) << 7) | (ad[2] << 3))};
                    start += ad[0]; junk = 0;
                    return f;
                }
            }
            int[] h = header(buf, start);
            if (h != null && h[0] < buf.length - 8) {
                // confirmar con la cabecera de la trama siguiente
                if (!fill(h[0] + 4)) { if (end - start >= h[0]) { /* fin del flujo */ } else return null; }
                boolean ok = end - start < h[0] + 4 || header(buf, start + h[0]) != null;
                if (ok) {
                    Frame f = new Frame();
                    f.data = new byte[h[0]]; System.arraycopy(buf, start, f.data, 0, h[0]);
                    f.sampleRate = h[1]; f.channels = h[2]; f.samples = h[3];
                    start += h[0]; junk = 0;
                    return f;
                }
            }
            start++; junk++;
            if (junk > 65536) throw new IOException("no es MP3");
        }
    }
}
