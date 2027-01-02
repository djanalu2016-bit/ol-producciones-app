using System;
using System.Collections.Generic;
using System.IO;
using System.Threading;

namespace OLProducciones
{
    /// <summary>Una trama MP3.</summary>
    public class Frame
    {
        public byte[] Data;
        public int SampleRate, Channels, Samples;
        public double Seconds { get { return (double)Samples / SampleRate; } }
    }

    /// <summary>Lee tramas MP3 una por una de un flujo en vivo.</summary>
    public class FrameReader
    {
        static readonly int[] BR1 = { 0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0 };
        static readonly int[] BR2 = { 0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0 };
        static readonly int[][] SR = { new[] { 44100, 48000, 32000 }, new[] { 22050, 24000, 16000 }, new[] { 11025, 12000, 8000 } };

        readonly Stream input;
        readonly byte[] buf = new byte[32768];
        int start, end, junk;
        public FrameReader(Stream input) { this.input = input; }

        bool Fill(int need)
        {
            while (end - start < need)
            {
                if (start > 0 && end == buf.Length) { Buffer.BlockCopy(buf, start, buf, 0, end - start); end -= start; start = 0; }
                if (end == buf.Length) return false;
                int n = input.Read(buf, end, buf.Length - end);
                if (n <= 0) return false;
                end += n;
            }
            return true;
        }

        // {longitud, sampleRate, canales, muestras} o null
        static int[] Header(byte[] b, int o)
        {
            if (b[o] != 0xFF || (b[o + 1] & 0xE0) != 0xE0) return null;
            int ver = (b[o + 1] >> 3) & 3, layer = (b[o + 1] >> 1) & 3;
            if (ver == 1 || layer != 1) return null;
            int bi = (b[o + 2] >> 4) & 15, si = (b[o + 2] >> 2) & 3, pad = (b[o + 2] >> 1) & 1;
            if (bi == 0 || bi == 15 || si == 3) return null;
            bool v1 = ver == 3;
            int sr = SR[v1 ? 0 : (ver == 2 ? 1 : 2)][si];
            int br = (v1 ? BR1 : BR2)[bi] * 1000;
            int len = (v1 ? 144 : 72) * br / sr + pad;
            int ch = ((b[o + 3] >> 6) & 3) == 3 ? 1 : 2;
            return new[] { len, sr, ch, v1 ? 1152 : 576 };
        }

        /// <summary>Siguiente trama, o null al terminar. Lanza IOException si no es MP3.</summary>
        public Frame Next()
        {
            while (true)
            {
                if (!Fill(10)) return null;
                if (buf[start] == 'I' && buf[start + 1] == 'D' && buf[start + 2] == '3')
                {
                    int size = ((buf[start + 6] & 0x7F) << 21) | ((buf[start + 7] & 0x7F) << 14) | ((buf[start + 8] & 0x7F) << 7) | (buf[start + 9] & 0x7F);
                    int skip = size + 10;
                    while (skip > 0)
                    {
                        if (!Fill(1)) return null;
                        int t = Math.Min(skip, end - start); start += t; skip -= t;
                    }
                    continue;
                }
                if (!Fill(4)) return null;
                int[] h = Header(buf, start);
                if (h != null && h[0] < buf.Length - 8)
                {
                    if (!Fill(h[0] + 4) && end - start < h[0]) return null;
                    bool ok = end - start < h[0] + 4 || Header(buf, start + h[0]) != null;
                    if (ok)
                    {
                        var f = new Frame { Data = new byte[h[0]], SampleRate = h[1], Channels = h[2], Samples = h[3] };
                        Buffer.BlockCopy(buf, start, f.Data, 0, h[0]);
                        start += h[0]; junk = 0;
                        return f;
                    }
                }
                start++; junk++;
                if (junk > 65536) throw new IOException("no es MP3");
            }
        }
    }

    /// <summary>Cola corta de tramas. Si se acumula mas de Max segundos (la rafaga inicial del servidor), salta al presente.</summary>
    public class FrameQueue
    {
        public double Target = 0.8, Max = 2.0;
        readonly LinkedList<Frame> q = new LinkedList<Frame>();
        readonly object lk = new object();
        double queued;
        bool closed;
        public int Dropped;

        public void Push(Frame f)
        {
            lock (lk)
            {
                q.AddLast(f); queued += f.Seconds;
                if (queued > Max)
                    while (queued > Target && q.Count > 1) { queued -= q.First.Value.Seconds; q.RemoveFirst(); Dropped++; }
                Monitor.PulseAll(lk);
            }
        }
        public Frame Take()
        {
            lock (lk)
            {
                while (q.Count == 0 && !closed) Monitor.Wait(lk);
                if (q.Count == 0) return null;
                var f = q.First.Value; q.RemoveFirst(); queued -= f.Seconds;
                return f;
            }
        }
        public void Close() { lock (lk) { closed = true; Monitor.PulseAll(lk); } }
    }

    /// <summary>Flujo que entrega, en orden, las tramas de la cola (bloquea hasta que haya datos).</summary>
    public class QueueStream : Stream
    {
        readonly FrameQueue q;
        byte[] cur; int pos; long total;
        public QueueStream(FrameQueue q) { this.q = q; }
        public override int Read(byte[] buffer, int offset, int count)
        {
            if (cur == null || pos >= cur.Length)
            {
                var f = q.Take();
                if (f == null) return 0;
                cur = f.Data; pos = 0;
            }
            int n = Math.Min(count, cur.Length - pos);
            Buffer.BlockCopy(cur, pos, buffer, offset, n);
            pos += n; total += n;
            return n;
        }
        public override bool CanRead { get { return true; } }
        public override bool CanSeek { get { return false; } }
        public override bool CanWrite { get { return false; } }
        public override long Length { get { throw new NotSupportedException(); } }
        public override long Position { get { return total; } set { throw new NotSupportedException(); } }
        public override void Flush() { }
        public override long Seek(long o, SeekOrigin s) { throw new NotSupportedException(); }
        public override void SetLength(long v) { throw new NotSupportedException(); }
        public override void Write(byte[] b, int o, int c) { throw new NotSupportedException(); }
    }
}
