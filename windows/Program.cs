using System;
using System.Collections.Generic;
using System.Drawing;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Net;
using System.Reflection;
using System.Speech.Synthesis;
using System.Text;
using System.Threading;
using System.Windows.Forms;

namespace OLProducciones
{
    static class Program
    {
        [STAThread]
        static void Main()
        {
            bool created;
            using (var mutex = new Mutex(true, "OLProduccionesRadioUnaInstancia", out created))
            {
                if (!created) return;
                try { ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072 | (SecurityProtocolType)12288; }
                catch { try { ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072; } catch { } }
                Application.EnableVisualStyles();
                Application.SetCompatibleTextRenderingDefault(false);
                Application.Run(new MainForm());
            }
        }
    }

    class MainForm : Form
    {
        readonly RadioPlayer player = new RadioPlayer();
        readonly List<Station> stations = new List<Station>();
        readonly List<string> reflections = new List<string>();
        readonly Dictionary<string, string> settings = new Dictionary<string, string>();
        readonly string settingsPath;
        SpeechSynthesizer synth;
        ListBox lb; Button btnPlay, btnStop; TextBox status, reflectionBox; CheckBox cbRef, cbVoice;
        System.Windows.Forms.Timer reflTimer;

        public MainForm()
        {
            string dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "OLProducciones");
            try { Directory.CreateDirectory(dir); } catch { }
            settingsPath = Path.Combine(dir, "ajustes.txt");
            LoadSettings(); LoadStations(); LoadReflections();

            Text = "O L Producciones";
            AccessibleName = "O L Producciones";
            StartPosition = FormStartPosition.CenterScreen;
            ClientSize = new Size(640, 640);
            MinimumSize = new Size(480, 560);
            KeyPreview = true;
            try { Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath); } catch { }
            BackColor = Color.FromArgb(15, 30, 61); ForeColor = Color.White;
            Font = new Font("Segoe UI", 14f);

            var panel = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 1, Padding = new Padding(16), AutoScroll = true };
            panel.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            panel.RowStyles.Add(new RowStyle(SizeType.AutoSize));
            panel.GrowStyle = TableLayoutPanelGrowStyle.AddRows;
            Controls.Add(panel);

            var title = new Label { Text = "OL Producciones", AutoSize = true, Font = new Font("Segoe UI", 24f, FontStyle.Bold), ForeColor = Color.FromArgb(247, 201, 72), AccessibleName = "O L Producciones", AccessibleRole = AccessibleRole.StaticText };
            panel.Controls.Add(title);

            reflectionBox = new TextBox { Multiline = true, ReadOnly = true, Dock = DockStyle.Top, Height = 70, AccessibleName = "Reflexión", BorderStyle = BorderStyle.None, BackColor = BackColor, ForeColor = Color.FromArgb(247, 201, 72), Font = new Font("Segoe UI", 14f, FontStyle.Italic), Visible = false };
            panel.Controls.Add(reflectionBox);

            var lblSt = new Label { Text = "Estado", AutoSize = true, Margin = new Padding(0, 8, 0, 0) };
            panel.Controls.Add(lblSt);
            status = new TextBox { ReadOnly = true, Multiline = true, Height = 60, Dock = DockStyle.Top, AccessibleName = "Estado", Text = "La radio está detenida. Elige una emisora." };
            panel.Controls.Add(status);

            var lblLb = new Label { Text = "Emisoras", AutoSize = true, Margin = new Padding(0, 8, 0, 0) };
            panel.Controls.Add(lblLb);
            lb = new ListBox { Height = 260, Dock = DockStyle.Top, AccessibleName = "Emisoras", IntegralHeight = false };
            foreach (var s in stations) lb.Items.Add(s.Name);
            if (lb.Items.Count > 0) lb.SelectedIndex = 0;
            lb.KeyDown += (o, e) => { if (e.KeyCode == Keys.Enter) { e.Handled = e.SuppressKeyPress = true; Toggle(); } };
            lb.DoubleClick += (o, e) => Toggle();
            panel.Controls.Add(lb);

            btnPlay = new Button { Text = "Reproducir o detener la emisora seleccionada", AutoSize = true, MinimumSize = new Size(0, 56), Dock = DockStyle.Top, AccessibleName = "Reproducir o detener la emisora seleccionada" };
            btnPlay.Click += (o, e) => Toggle();
            panel.Controls.Add(btnPlay);
            btnStop = new Button { Text = "Detener la radio", AutoSize = true, MinimumSize = new Size(0, 56), Dock = DockStyle.Top, AccessibleName = "Detener la radio" };
            btnStop.Click += (o, e) => player.Stop();
            panel.Controls.Add(btnStop);

            cbRef = new CheckBox { Text = "Leer una reflexión al abrir la app", AutoSize = true, Checked = Get("reflexion", "1") == "1", Margin = new Padding(0, 12, 0, 0) };
            cbRef.CheckedChanged += (o, e) => { Set("reflexion", cbRef.Checked ? "1" : "0"); ShowStatus(cbRef.Checked ? "Reflexiones activadas. Se leerá una al abrir la app." : "Reflexiones desactivadas."); if (!cbRef.Checked) { reflectionBox.Visible = false; try { synth?.SpeakAsyncCancelAll(); } catch { } } };
            panel.Controls.Add(cbRef);
            cbVoice = new CheckBox { Text = "Avisos hablados (estado de la radio)", AutoSize = true, Checked = Get("avisos", "1") == "1" };
            cbVoice.CheckedChanged += (o, e) => { Set("avisos", cbVoice.Checked ? "1" : "0"); ShowStatus(cbVoice.Checked ? "Avisos hablados activados." : "Avisos hablados desactivados."); };
            panel.Controls.Add(cbVoice);

            // orden de tabulacion: emisoras primero
            lb.TabIndex = 0; btnPlay.TabIndex = 1; btnStop.TabIndex = 2; status.TabIndex = 3; reflectionBox.TabIndex = 4; cbRef.TabIndex = 5; cbVoice.TabIndex = 6;

            try { synth = new SpeechSynthesizer(); synth.SetOutputToDefaultAudioDevice(); try { synth.SelectVoiceByHints(VoiceGender.NotSet, VoiceAge.NotSet, 0, new CultureInfo("es-ES")); } catch { } } catch { synth = null; }

            player.StateChanged += (st, name) => { try { BeginInvoke((Action)(() => OnState(st, name))); } catch { } };
            KeyDown += (o, e) => { if (e.KeyCode == Keys.Escape) { player.Stop(); e.Handled = true; } };
            FormClosing += (o, e) => { player.Stop(); try { synth?.Dispose(); } catch { } };
            Shown += (o, e) => { lb.Focus(); StartReflection(); };
        }

        // ---- ajustes ----
        string Get(string k, string d) { string v; return settings.TryGetValue(k, out v) ? v : d; }
        void Set(string k, string v) { settings[k] = v; try { File.WriteAllLines(settingsPath, settings.Select(x => x.Key + "=" + x.Value).ToArray(), Encoding.UTF8); } catch { } }
        void LoadSettings()
        {
            try { foreach (var l in File.ReadAllLines(settingsPath, Encoding.UTF8)) { int i = l.IndexOf('='); if (i > 0) settings[l.Substring(0, i)] = l.Substring(i + 1); } } catch { }
        }

        static IEnumerable<string> ReadLines(string name)
        {
            string path = Path.Combine(AppDomain.CurrentDomain.BaseDirectory, name);
            if (File.Exists(path)) return File.ReadAllLines(path, Encoding.UTF8);
            using (var s = Assembly.GetExecutingAssembly().GetManifestResourceStream(name))
            {
                if (s == null) return new string[0];
                using (var r = new StreamReader(s, Encoding.UTF8)) return r.ReadToEnd().Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries);
            }
        }

        void LoadStations()
        {
            foreach (var raw in ReadLines("estaciones.txt"))
            {
                string l = raw.Trim();
                if (l.Length == 0 || l.StartsWith("#")) continue;
                int i = l.IndexOf('|');
                if (i <= 0) continue;
                string n = l.Substring(0, i).Trim(), u = l.Substring(i + 1).Trim();
                if (n.Length > 0 && (u.StartsWith("https://") || u.StartsWith("http://"))) stations.Add(new Station { Name = n, Url = u });
            }
        }

        void LoadReflections() { foreach (var raw in ReadLines("reflexiones.txt")) { string l = raw.Trim(); if (l.Length > 0) reflections.Add(l); } }

        // ---- reflexion al abrir ----
        void StartReflection()
        {
            if (!cbRef.Checked || reflections.Count == 0) return;
            var used = new HashSet<string>(Get("usadas", "").Split(new[] { ',' }, StringSplitOptions.RemoveEmptyEntries));
            var free = Enumerable.Range(0, reflections.Count).Where(i => !used.Contains(i.ToString())).ToList();
            if (free.Count == 0) { used.Clear(); free = Enumerable.Range(0, reflections.Count).ToList(); }
            int pick = free[new Random().Next(free.Count)];
            used.Add(pick.ToString());
            Set("usadas", string.Join(",", used.ToArray()));
            string text = reflections[pick];
            reflectionBox.Text = text; reflectionBox.Visible = true;
            reflTimer = new System.Windows.Forms.Timer { Interval = 900 };
            reflTimer.Tick += (o, e) =>
            {
                reflTimer.Stop();
                if (cbVoice.Checked && cbRef.Checked && player.State != "playing" && player.State != "loading") Speak(text);
            };
            reflTimer.Start();
        }

        // ---- radio ----
        void Toggle()
        {
            int i = lb.SelectedIndex;
            if (i < 0 || i >= stations.Count) return;
            var s = stations[i];
            if (player.Current == s.Name && (player.State == "playing" || player.State == "loading")) { player.Stop(); return; }
            player.Play(s);
        }

        void OnState(string st, string name)
        {
            string msg;
            if (st == "playing") msg = "Sonando " + name + ".";
            else if (st == "loading") msg = "Conectando con " + name + ", espera un momento.";
            else if (st == "error") msg = "No se pudo reproducir " + name + ". Revisa tu internet e intenta de nuevo.";
            else msg = "La radio está detenida. Elige una emisora.";
            ShowStatus(msg);
        }

        void ShowStatus(string msg)
        {
            status.Text = msg;
            if (cbVoice != null && cbVoice.Checked) Speak(msg);
        }

        void Speak(string text)
        {
            if (synth == null) return;
            try { synth.SpeakAsyncCancelAll(); synth.SpeakAsync(text); } catch { }
        }
    }
}
