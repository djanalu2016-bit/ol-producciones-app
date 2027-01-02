using System;
using System.Diagnostics;
using System.Net;
using System.Threading;
using NAudio.Wave;

namespace OLProducciones
{
    public class Station { public string Name, Url; }

    /// <summary>
    /// Reproductor en vivo con poco retraso. MP3: lee tramas, descarta la rafaga inicial del servidor y
    /// mantiene unos 0.8 s de audio por delante. AAC u otros: Windows Media Foundation, con el mismo recorte de la rafaga.
    /// </summary>
    public class RadioPlayer
    {
        public const double TargetSeconds = 0.8, MaxSeconds = 1.2;
        public event Action<string, string> StateChanged; // estado (loading, playing, error, stopped), nombre
        public string Current;
        public string State = "stopped";
        int gen;
        Action cancel;
        readonly object lk = new object();

        public void Play(Station s)
        {
            Stop(false);
            int g = Interlocked.Increment(ref gen);
            Current = s.Name;
            var t = new Thread(() => Run(s, g)) { IsBackground = true, Name = "radio" };
            t.Start();
        }

        public void Stop() { Stop(true); }

        void Stop(bool notify)
        {
            Interlocked.Increment(ref gen);
            Action c;
            lock (lk) { c = cancel; cancel = null; }
            if (c != null) { try { c(); } catch { } }
            if (notify) Set("stopped", Current);
        }

        void Set(string st, string name)
        {
            State = st;
            var h = StateChanged;
            if (h != null) h(st, name);
        }

        void SetCancel(Action a, int g)
        {
            bool now = false;
            lock (lk) { if (g == gen) cancel = a; else now = true; }
            if (now) { try { a(); } catch { } }
        }

        void Run(Station s, int g)
        {
            int retries = 0;
            Set("loading", s.Name);
            while (g == gen)
            {
                bool played = false;
                try { played = Session(s, g); } catch { }
                if (g != gen) return;
                if (played) retries = 0;
                retries++;
                if (retries > 5) { Set("error", s.Name); return; }
                Set("loading", s.Name);
                for (int i = 0; i < 30 && g == gen; i++) Thread.Sleep(100);
            }
        }

        /// <summary>Agrega audio decodificado al buffer; si se acumula de mas (rafaga o desfase), salta al presente.</summary>
        class Capper
        {
            bool skipping;
            public bool Add(BufferedWaveProvider bp, byte[] buf, int n)
            {
                double b = bp.BufferedDuration.TotalSeconds;
                if (b > MaxSeconds) skipping = true;
                if (skipping && b < TargetSeconds) skipping = false;
                if (skipping) return false;
                bp.AddSamples(buf, 0, n);
                return true;
            }
        }

        bool Session(Station s, int g)
        {
            var req = (HttpWebRequest)WebRequest.Create(s.Url);
            req.UserAgent = "OLProducciones/1.0";
            req.Timeout = 10000; req.ReadWriteTimeout = 15000; req.AllowAutoRedirect = true;
            req.Headers["Icy-MetaData"] = "0";
            var resp = (HttpWebResponse)req.GetResponse();
            string ct = (resp.ContentType ?? "").ToLowerInvariant();
            if (!(ct.Contains("mpeg") || ct.Contains("mp3")))
            {
                resp.Close();
                return SessionMF(s, g);
            }
            var q = new FrameQueue(); var qs = new QueueStream(q);
            var stream = resp.GetResponseStream();
            WaveOutEvent wo = null;
            SetCancel(() => { q.Close(); try { resp.Close(); } catch { } try { if (wo != null) wo.Stop(); } catch { } }, g);
            var pump = new Thread(() =>
            {
                try { var fr = new FrameReader(stream); Frame f; while (g == gen && (f = fr.Next()) != null) q.Push(f); }
                catch { }
                finally { q.Close(); }
            }) { IsBackground = true };
            pump.Start();
            bool played = false;
            try
            {
                IMp3FrameDecompressor d = null; BufferedWaveProvider bp = null; var cap = new Capper();
                var buf = new byte[65536];
                while (g == gen)
                {
                    Mp3Frame f = Mp3Frame.LoadFromStream(qs);
                    if (f == null) break;
                    if (d == null)
                    {
                        int ch = f.ChannelMode == ChannelMode.Mono ? 1 : 2;
                        d = new NLayer.NAudioSupport.Mp3FrameDecompressor(new Mp3WaveFormat(f.SampleRate, ch, f.FrameLength, f.BitRate));
                        bp = new BufferedWaveProvider(d.OutputFormat) { BufferDuration = TimeSpan.FromSeconds(4), DiscardOnBufferOverflow = true, ReadFully = true };
                        wo = new WaveOutEvent { DesiredLatency = 150, NumberOfBuffers = 3 };
                        wo.Init(bp);
                        wo.Play();
                    }
                    int n = d.DecompressFrame(f, buf, 0);
                    if (n > 0) cap.Add(bp, buf, n);
                    if (!played && bp.BufferedDuration.TotalSeconds > 0.2 && g == gen) { played = true; Set("playing", s.Name); }
                }
            }
            finally
            {
                q.Close();
                try { resp.Close(); } catch { }
                try { if (wo != null) { wo.Stop(); wo.Dispose(); } } catch { }
            }
            return played;
        }

        bool SessionMF(Station s, int g)
        {
            WaveOutEvent wo = null;
            SetCancel(() => { try { if (wo != null) wo.Stop(); } catch { } }, g);
            bool played = false;
            using (var reader = new MediaFoundationReader(s.Url))
            {
                var bp = new BufferedWaveProvider(reader.WaveFormat) { BufferDuration = TimeSpan.FromSeconds(4), DiscardOnBufferOverflow = true, ReadFully = true };
                wo = new WaveOutEvent { DesiredLatency = 150, NumberOfBuffers = 3 };
                wo.Init(bp);
                wo.Play();
                var cap = new Capper();
                var tmp = new byte[Math.Max(4096, reader.WaveFormat.AverageBytesPerSecond / 20)];
                try
                {
                    while (g == gen)
                    {
                        int n = reader.Read(tmp, 0, tmp.Length);
                        if (n <= 0) break;
                        cap.Add(bp, tmp, n);
                        if (!played && bp.BufferedDuration.TotalSeconds > 0.2 && g == gen) { played = true; Set("playing", s.Name); }
                    }
                }
                finally { try { wo.Stop(); wo.Dispose(); } catch { } }
            }
            return played;
        }
    }
}
