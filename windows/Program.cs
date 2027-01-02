using System;
using System.Collections.Generic;
using System.Drawing;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Net;
using System.Reflection;
using System.Text;
using System.Web.Script.Serialization;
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

    class AcercaForm : Form
    {
        public AcercaForm()
        {
            Text = "Acerca de Ol Producciones"; AccessibleName = "Acerca de Ol Producciones";
            StartPosition = FormStartPosition.CenterParent; Size = new Size(720, 600);
            string t = "No se pudo leer el texto.";
            try { using (var r = new System.IO.StreamReader(System.Reflection.Assembly.GetExecutingAssembly().GetManifestResourceStream("acerca.txt"), System.Text.Encoding.UTF8)) t = r.ReadToEnd(); } catch { }
            var tb = new TextBox { Multiline = true, ReadOnly = true, ScrollBars = ScrollBars.Vertical, Dock = DockStyle.Fill, Font = new Font("Segoe UI", 12), AccessibleName = "Términos de uso y privacidad", Text = t.Replace("\r\n", "\n").Replace("\n", "\r\n") };
            var cl = new Button { Text = "Cerrar", AutoSize = true, MinimumSize = new Size(0, 48), Dock = DockStyle.Bottom, DialogResult = DialogResult.Cancel, AccessibleName = "Cerrar" };
            Controls.Add(tb); Controls.Add(cl); CancelButton = cl;
            Shown += (o, e) => { tb.Select(0, 0); tb.Focus(); };
        }
    }

    class MainForm : Form
    {
        readonly RadioPlayer player = new RadioPlayer();
        readonly List<Station> stations = new List<Station>();
        readonly List<string> reflections = new List<string>();
        readonly Dictionary<string, string> settings = new Dictionary<string, string>();
        readonly string settingsPath;
        ListBox lb; Button btnPlay, btnStop; TextBox status, reflectionBox; CheckBox cbRef;
        System.Windows.Forms.Timer reflTimer, updTimer, updEspera;
        Actualizador.Datos updPend; bool updBusy;

        void ComprobarActualizacion()
        {
            if (updBusy) return;
            updBusy = true;
            ThreadPool.QueueUserWorkItem(_ =>
            {
                try
                {
                    var d = Actualizador.Buscar();
                    if (d == null) { updBusy = false; return; }
                    string ruta = Actualizador.Descargar(d);
                    if (ruta == null) { updBusy = false; return; }
                    BeginInvoke((Action)(() => InstalarCuandoSePueda(d, ruta)));
                }
                catch { updBusy = false; }
            });
        }

        void InstalarCuandoSePueda(Actualizador.Datos d, string ruta)
        {
            if (player.State == "playing" || player.State == "loading")
            {
                // esperar a que la radio se detenga; revisar cada 2 minutos
                if (updEspera == null)
                {
                    updEspera = new System.Windows.Forms.Timer { Interval = 120000 };
                    updEspera.Tick += (o, e) => { if (player.State != "playing" && player.State != "loading") { updEspera.Stop(); InstalarCuandoSePueda(d, ruta); } };
                    ShowStatus("Hay una versión nueva, la " + d.Nombre + ". Se instalará sola cuando detengas la radio.");
                }
                updEspera.Start();
                return;
            }
            ShowStatus("Instalando la versión " + d.Nombre + ". La app se cerrará sola y no se volverá a abrir.");
            try { Actualizador.Lanzar(ruta); } catch { updBusy = false; ShowStatus("No se pudo iniciar la actualización."); return; }
            Application.Exit();
        }
        Button btnAdd, btnDel, btnSearch, btnFav, btnCopy;
        readonly HashSet<string> mine = new HashSet<string>();
        string MinePath { get { return Path.Combine(Path.GetDirectoryName(settingsPath), "mis-emisoras.txt"); } }

        public MainForm()
        {
            string dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "OlProducciones");
            try { Directory.CreateDirectory(dir); } catch { }
            settingsPath = Path.Combine(dir, "ajustes.txt");
            LoadSettings(); LoadStations(); LoadMine(); SortStations(); LoadReflections();

            Text = "Ol Producciones";
            AccessibleName = "Ol Producciones";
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

            var title = new Label { Text = "Ol Producciones", AutoSize = true, Font = new Font("Segoe UI", 24f, FontStyle.Bold), ForeColor = Color.FromArgb(247, 201, 72), AccessibleName = "Ol Producciones", AccessibleRole = AccessibleRole.StaticText };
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
            foreach (var s in stations) lb.Items.Add(ItemText(s));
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

            btnFav = new Button { Text = "Favorita: marcar o quitar la emisora seleccionada", AutoSize = true, MinimumSize = new Size(0, 56), Dock = DockStyle.Top, AccessibleName = "Favorita. Marcar o quitar de favoritas la emisora seleccionada. Atajo Control D." };
            btnFav.Click += (o, e) => ToggleFav();
            panel.Controls.Add(btnFav);
            btnCopy = new Button { Text = "Copiar la URL de la emisora seleccionada", AutoSize = true, MinimumSize = new Size(0, 56), Dock = DockStyle.Top, AccessibleName = "Copiar URL. Copia la dirección de la emisora seleccionada." };
            btnCopy.Click += (o, e) => CopyUrl();
            panel.Controls.Add(btnCopy);
            btnSearch = new Button { Text = "Buscar emisoras", AutoSize = true, MinimumSize = new Size(0, 56), Dock = DockStyle.Top, AccessibleName = "Buscar emisoras nuevas en internet" };
            btnSearch.Click += (o, e) => SearchStations();
            panel.Controls.Add(btnSearch);
            btnAdd = new Button { Text = "Agregar emisora", AutoSize = true, MinimumSize = new Size(0, 56), Dock = DockStyle.Top, AccessibleName = "Agregar emisora" };
            btnAdd.Click += (o, e) => AddStation();
            panel.Controls.Add(btnAdd);
            btnDel = new Button { Text = "Quitar la emisora seleccionada si la agregué yo", AutoSize = true, MinimumSize = new Size(0, 56), Dock = DockStyle.Top, AccessibleName = "Quitar la emisora seleccionada, solo si la agregaste tú" };
            btnDel.Click += (o, e) => RemoveStation();
            panel.Controls.Add(btnDel);

            var btnAcerca = new Button { Text = "Acerca de, términos y privacidad", AutoSize = true, MinimumSize = new Size(0, 56), Dock = DockStyle.Top, AccessibleName = "Acerca de Ol Producciones. Términos de uso y privacidad." };
            btnAcerca.Click += (o, e) => { using (var f = new AcercaForm()) f.ShowDialog(this); };
            panel.Controls.Add(btnAcerca);
            btnAcerca.TabIndex = 10;

            cbRef = new CheckBox { Text = "Leer una reflexión al abrir la app", AutoSize = true, Checked = Get("reflexion", "1") == "1", Margin = new Padding(0, 12, 0, 0) };
            cbRef.CheckedChanged += (o, e) => { Set("reflexion", cbRef.Checked ? "1" : "0"); ShowStatus(cbRef.Checked ? "Reflexiones activadas. Se leerá una al abrir la app." : "Reflexiones desactivadas."); if (!cbRef.Checked) { reflectionBox.Visible = false; } };
            panel.Controls.Add(cbRef);

            // orden de tabulacion: emisoras primero
            lb.TabIndex = 0; btnPlay.TabIndex = 1; btnStop.TabIndex = 2; status.TabIndex = 3; reflectionBox.TabIndex = 11; cbRef.TabIndex = 7; btnFav.TabIndex = 4; btnSearch.TabIndex = 5; btnAdd.TabIndex = 6; btnDel.TabIndex = 9;

            player.StateChanged += (st, name) => { try { BeginInvoke((Action)(() => OnState(st, name))); } catch { } };
            KeyDown += (o, e) => { if (e.KeyCode == Keys.Escape) { player.Stop(); e.Handled = true; } else if (e.Control && e.KeyCode == Keys.D) { e.Handled = e.SuppressKeyPress = true; ToggleFav(); } };
            FormClosing += (o, e) => { player.Stop(); };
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

        void LoadMine()
        {
            try
            {
                foreach (var raw in File.ReadAllLines(MinePath, Encoding.UTF8))
                {
                    int i = raw.IndexOf('|'); if (i <= 0) continue;
                    string n = raw.Substring(0, i).Trim(), u = raw.Substring(i + 1).Trim();
                    if (n.Length > 0 && (u.StartsWith("https://") || u.StartsWith("http://")))
                    {
                        // No duplicar: si la emisora ya vino en la lista de la app (mismo nombre o mismo enlace), no se agrega otra vez.
                        bool ya = stations.Any(x => x.Name.Equals(n, StringComparison.OrdinalIgnoreCase) || string.Equals(x.Url, u, StringComparison.OrdinalIgnoreCase));
                        if (!ya) { stations.Add(new Station { Name = n, Url = u }); }
                        mine.Add(n);
                    }
                }
            }
            catch { }
        }
        void SaveMine()
        {
            try { File.WriteAllLines(MinePath, stations.Where(x => mine.Contains(x.Name)).Select(x => x.Name + "|" + x.Url).ToArray(), Encoding.UTF8); } catch { }
        }

        void AddStation()
        {
            using (var f = new AddForm())
            {
                if (f.ShowDialog(this) != DialogResult.OK) return;
                string err = AddCore(f.StationName, f.StationUrl);
                if (err != null) ShowStatus(err);
                else ShowStatus("Emisora " + f.StationName + " agregada.");
            }
        }

        // Devuelve null si se agregó, o el motivo si no.
        public string AddCore(string n, string u)
        {
            n = (n ?? "").Trim(); u = (u ?? "").Trim();
            if (n.Length == 0 || !(u.StartsWith("https://") || u.StartsWith("http://"))) return "No se guardó. Falta el nombre o el enlace no es válido.";
            if (stations.Any(x => x.Name.Equals(n, StringComparison.OrdinalIgnoreCase))) return "Ya existe una emisora con ese nombre. No se guardó.";
            if (stations.Any(x => x.Url == u)) return "Esa emisora ya está en tu lista. No se guardó.";
            stations.Add(new Station { Name = n, Url = u }); mine.Add(n); SaveMine();
            SortStations(); RebuildList(n);
            return null;
        }

        HashSet<string> FavSet() { return new HashSet<string>(Get("favoritas", "").Split(new[] { '|' }, StringSplitOptions.RemoveEmptyEntries)); }
        string ItemText(Station x) { return FavSet().Contains(x.Name) ? x.Name + ", favorita" : x.Name; }

        void ToggleFav()
        {
            int i = lb.SelectedIndex;
            if (i < 0 || i >= stations.Count) { ShowStatus("Elige primero una emisora en la lista."); return; }
            string n = stations[i].Name; var fv = FavSet();
            bool on = !fv.Contains(n);
            if (on) fv.Add(n); else fv.Remove(n);
            Set("favoritas", string.Join("|", fv.ToArray()));
            SortStations(); RebuildList(n);
            ShowStatus(on ? n + " agregada a favoritas. Ahora está al principio de la lista." : n + " quitada de favoritas. Vuelve a su lugar en orden alfabético.");
        }

        void SortStations()
        {
            var cmp = CultureInfo.GetCultureInfo("es-ES").CompareInfo;
            var sorted = stations.OrderBy(x => x.Name, Comparer<string>.Create((a, b) => cmp.Compare(a, b, CompareOptions.IgnoreCase | CompareOptions.IgnoreNonSpace | CompareOptions.IgnoreSymbols))).ToList();
            var fv = FavSet();
            stations.Clear(); stations.AddRange(sorted.Where(x => fv.Contains(x.Name))); stations.AddRange(sorted.Where(x => !fv.Contains(x.Name)));
        }

        void RebuildList(string select)
        {
            if (lb == null) return;
            lb.Items.Clear();
            foreach (var x in stations) lb.Items.Add(ItemText(x));
            int i = stations.FindIndex(x => x.Name == select);
            if (i >= 0) lb.SelectedIndex = i; else if (lb.Items.Count > 0) lb.SelectedIndex = 0;
            lb.Focus();
        }

        void SearchStations()
        {
            using (var f = new SearchForm(AddCore)) f.ShowDialog(this);
            lb.Focus();
        }

        void RemoveStation()
        {
            int i = lb.SelectedIndex;
            if (i < 0 || i >= stations.Count) { ShowStatus("Elige primero una emisora en la lista."); return; }
            var s = stations[i];
            if (!mine.Contains(s.Name)) { ShowStatus("Esa emisora viene con la app y no se puede quitar. Solo se quitan las que agregaste tú."); return; }
            if (MessageBox.Show(this, "¿Quitar la emisora " + s.Name + "?", "Quitar emisora", MessageBoxButtons.YesNo, MessageBoxIcon.Question, MessageBoxDefaultButton.Button2) != DialogResult.Yes) return;
            if (player.Current == s.Name) player.Stop();
            var fv2 = FavSet(); fv2.Remove(s.Name); Set("favoritas", string.Join("|", fv2.ToArray())); stations.RemoveAt(i); mine.Remove(s.Name); SaveMine(); RebuildList(i < stations.Count ? stations[i].Name : (stations.Count > 0 ? stations[stations.Count - 1].Name : ""));
            ShowStatus("Emisora " + s.Name + " quitada.");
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
            // La app no tiene voz propia: el texto se muestra y, si hay lector de pantalla
            // (NVDA, JAWS, Narrador), lo lee el lector al recibir el foco. Sin lector, silencio.
            reflTimer = new System.Windows.Forms.Timer { Interval = 900 };
            reflTimer.Tick += (o, e) =>
            {
                reflTimer.Stop();
                if (cbRef.Checked && player.State != "playing" && player.State != "loading") reflectionBox.Focus();
            };
            reflTimer.Start();
            // Actualizacion automatica: al abrir (a los 20 s) y luego cada 90 minutos. No corta la radio mientras suena.
            updTimer = new System.Windows.Forms.Timer { Interval = 20000 };
            updTimer.Tick += (o, e) => { updTimer.Interval = 90 * 60 * 1000; ComprobarActualizacion(); };
            updTimer.Start();
        }

        // ---- radio ----
        // Copia la dirección de la emisora seleccionada, la misma que usa el reproductor.
        void CopyUrl()
        {
            int i = lb.SelectedIndex;
            if (i < 0 || i >= stations.Count) { ShowStatus("Elige primero una emisora en la lista."); return; }
            var s = stations[i];
            if (string.IsNullOrEmpty(s.Url)) { ShowStatus("Esta emisora no tiene URL para copiar."); return; }
            // Se copia y el mensaje queda en el cuadro de estado con el foco puesto, para que el
            // lector de pantalla lo lea, igual que se hace con la reflexión al abrir.
            try { Clipboard.SetText(s.Url); ShowStatus("Copiada la URL de " + s.Name + "."); status.Focus(); status.Select(0, 0); }
            catch { ShowStatus("No se pudo copiar la URL de " + s.Name + "."); status.Focus(); }
        }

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
        }
    }
}

namespace OLProducciones
{
    class AddForm : Form
    {
        TextBox tn, tu; Label msg;
        public string StationName { get { return tn.Text.Trim(); } }
        public string StationUrl { get { return tu.Text.Trim(); } }
        public AddForm()
        {
            Text = "Agregar emisora"; AccessibleName = "Agregar emisora";
            StartPosition = FormStartPosition.CenterParent; ClientSize = new Size(600, 440);
            FormBorderStyle = FormBorderStyle.FixedDialog; MaximizeBox = false; MinimizeBox = false; ShowInTaskbar = false;
            BackColor = Color.FromArgb(15, 30, 61); ForeColor = Color.White; Font = new Font("Segoe UI", 14f);
            var p = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 1, Padding = new Padding(16) };
            p.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            Controls.Add(p);
            p.Controls.Add(new Label { Text = "Nombre de la emisora", AutoSize = true });
            tn = new TextBox { Dock = DockStyle.Top, AccessibleName = "Nombre de la emisora" }; p.Controls.Add(tn);
            p.Controls.Add(new Label { Text = "Enlace de la emisora, que empiece con https", AutoSize = true, Margin = new Padding(0, 8, 0, 0) });
            tu = new TextBox { Dock = DockStyle.Top, AccessibleName = "Enlace de la emisora, que empiece con https" }; p.Controls.Add(tu);
            var bc = new Button { Text = "Copiar enlace", AutoSize = true, MinimumSize = new Size(0, 48), Dock = DockStyle.Top, AccessibleName = "Copiar enlace. Copia lo que escribiste en el campo del enlace." };
            bc.Click += (o, e) =>
            {
                string t = tu.Text.Trim();
                if (t.Length == 0) { Say("No hay enlace para copiar. El campo del enlace está vacío."); return; }
                try { Clipboard.SetText(t); Say("Enlace copiado."); } catch { Say("No se pudo copiar."); }
            };
            var bp = new Button { Text = "Pegar enlace", AutoSize = true, MinimumSize = new Size(0, 48), Dock = DockStyle.Top, AccessibleName = "Pegar enlace. Pone en el campo del enlace lo último que copiaste." };
            bp.Click += (o, e) =>
            {
                string t = "";
                try { if (Clipboard.ContainsText()) t = Clipboard.GetText().Trim(); } catch { }
                if (t.Length == 0) { Say("No hay nada copiado para pegar."); return; }
                tu.Text = t; tu.SelectionStart = t.Length; tu.Focus(); Say("Enlace pegado.");
            };
            p.Controls.Add(bc); p.Controls.Add(bp);
            msg = new Label { Text = "", AutoSize = true, AccessibleName = "Aviso", Margin = new Padding(0, 8, 0, 0) }; p.Controls.Add(msg);
            var ok = new Button { Text = "Guardar", AutoSize = true, MinimumSize = new Size(0, 48), Dock = DockStyle.Top, DialogResult = DialogResult.OK, AccessibleName = "Guardar emisora" };
            var ca = new Button { Text = "Cancelar", AutoSize = true, MinimumSize = new Size(0, 48), Dock = DockStyle.Top, DialogResult = DialogResult.Cancel, AccessibleName = "Cancelar" };
            p.Controls.Add(ok); p.Controls.Add(ca);
            tn.TabIndex = 0; tu.TabIndex = 1; bc.TabIndex = 2; bp.TabIndex = 3; ok.TabIndex = 4; ca.TabIndex = 5;
            AcceptButton = ok; CancelButton = ca;
            Shown += (o, e) => tn.Focus();
        }
        void Say(string m)
        {
            msg.Text = m;
            MessageBox.Show(this, m, "Agregar emisora", MessageBoxButtons.OK, MessageBoxIcon.Information);
        }
    }
}

namespace OLProducciones
{
    class Hit { public string Name, Url, Label; }

    class SearchForm : Form
    {
        readonly Func<string, string, string> adder;
        TextBox tq, status; ListBox res; Button bs, ba;
        readonly List<Hit> hits = new List<Hit>();
        static readonly string[] Hosts = { "all.api.radio-browser.info", "de1.api.radio-browser.info", "nl1.api.radio-browser.info", "at1.api.radio-browser.info" };

        public SearchForm(Func<string, string, string> adder)
        {
            this.adder = adder;
            Text = "Buscar emisoras"; AccessibleName = "Buscar emisoras";
            StartPosition = FormStartPosition.CenterParent; ClientSize = new Size(700, 640);
            MinimizeBox = false; ShowInTaskbar = false;
            BackColor = Color.FromArgb(15, 30, 61); ForeColor = Color.White; Font = new Font("Segoe UI", 14f);
            var p = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 1, Padding = new Padding(16), AutoScroll = true };
            p.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
            Controls.Add(p);
            p.Controls.Add(new Label { Text = "Nombre de la emisora a buscar", AutoSize = true });
            tq = new TextBox { Dock = DockStyle.Top, AccessibleName = "Nombre de la emisora a buscar" }; p.Controls.Add(tq);
            bs = new Button { Text = "Buscar", AutoSize = true, MinimumSize = new Size(0, 48), Dock = DockStyle.Top, AccessibleName = "Buscar" };
            bs.Click += (o, e) => DoSearch(); p.Controls.Add(bs);
            p.Controls.Add(new Label { Text = "Estado", AutoSize = true, Margin = new Padding(0, 8, 0, 0) });
            status = new TextBox { ReadOnly = true, Multiline = true, Height = 60, Dock = DockStyle.Top, AccessibleName = "Estado", Text = "Escribe el nombre y pulsa Enter." }; p.Controls.Add(status);
            p.Controls.Add(new Label { Text = "Resultados", AutoSize = true, Margin = new Padding(0, 8, 0, 0) });
            res = new ListBox { Height = 200, Dock = DockStyle.Top, AccessibleName = "Resultados", IntegralHeight = false };
            res.KeyDown += (o, e) => { if (e.KeyCode == Keys.Enter) { e.Handled = e.SuppressKeyPress = true; AddSel(); } };
            p.Controls.Add(res);
            ba = new Button { Text = "Agregar la emisora seleccionada", AutoSize = true, MinimumSize = new Size(0, 48), Dock = DockStyle.Top, AccessibleName = "Agregar la emisora seleccionada a mi lista" };
            ba.Click += (o, e) => AddSel(); p.Controls.Add(ba);
            var cl = new Button { Text = "Cerrar", AutoSize = true, MinimumSize = new Size(0, 48), Dock = DockStyle.Top, DialogResult = DialogResult.Cancel, AccessibleName = "Cerrar la búsqueda" };
            p.Controls.Add(cl);
            tq.TabIndex = 0; bs.TabIndex = 1; status.TabIndex = 2; res.TabIndex = 3; ba.TabIndex = 4; cl.TabIndex = 5;
            AcceptButton = bs; CancelButton = cl;
            Shown += (o, e) => tq.Focus();
        }

        void Info(string m) { MessageBox.Show(this, m, "Buscar emisoras", MessageBoxButtons.OK, MessageBoxIcon.Information); }

        void DoSearch()
        {
            string q = tq.Text.Trim();
            if (q.Length < 2) { status.Text = "Escribe al menos 2 letras."; Info("Escribe al menos 2 letras del nombre."); tq.Focus(); return; }
            status.Text = "Buscando..."; bs.Enabled = false; res.Items.Clear(); hits.Clear();
            var t = new System.Threading.Thread(() =>
            {
                string err = null; var found = new List<Hit>();
                string nt = ""; try { found = Query(q, out nt); } catch (Exception ex) { err = ex.Message; }
                try { BeginInvoke((Action)(() => Done(found, err, nt))); } catch { }
            }) { IsBackground = true };
            t.Start();
        }

        void Done(List<Hit> found, string err, string nt)
        {
            bs.Enabled = true;
            if (err != null) { status.Text = "No se pudo buscar. Revisa tu internet e intenta de nuevo."; Info(status.Text); tq.Focus(); return; }
            hits.AddRange(found);
            foreach (var h in hits) res.Items.Add(h.Label);
            if (hits.Count == 0) { status.Text = "No se encontró ninguna emisora con ese nombre en el directorio. Prueba con una sola palabra, o usa el botón Agregar emisora de la ventana principal y pega el enlace de la emisora."; Info(status.Text); tq.Focus(); return; }
            res.SelectedIndex = 0;
            status.Text = nt + "Se encontraron " + hits.Count + " emisoras. Usa las flechas y Enter para agregar la seleccionada.";
            Info(nt + "Se encontraron " + hits.Count + " emisoras. El foco está en la lista de resultados.");
            res.Focus();
        }

        static string Fold(string t)
        {
            string d = (t ?? "").Normalize(NormalizationForm.FormD);
            var sb = new StringBuilder();
            foreach (char c in d) if (CharUnicodeInfo.GetUnicodeCategory(c) != UnicodeCategory.NonSpacingMark) sb.Append(c);
            return sb.ToString().Normalize(NormalizationForm.FormC).ToLowerInvariant();
        }

        static readonly string[] Stop = { "y", "e", "o", "de", "del", "la", "el", "los", "las", "en", "fm", "am", "radio", "emisora", "stereo", "estereo" };

        static string Fetch(string path)
        {
            Exception last = null;
            foreach (var h in Hosts)
            {
                try
                {
                    var rq = (HttpWebRequest)WebRequest.Create("https://" + h + path);
                    rq.UserAgent = "OLProducciones/1.3"; rq.Timeout = 12000;
                    using (var rs = rq.GetResponse()) using (var sr = new StreamReader(rs.GetResponseStream(), Encoding.UTF8)) return sr.ReadToEnd();
                }
                catch (Exception ex) { last = ex; }
            }
            throw last ?? new Exception("sin respuesta");
        }

        static List<Hit> Parse(string json, Dictionary<string, int> seen)
        {
            var ser = new JavaScriptSerializer { MaxJsonLength = int.MaxValue };
            var arr = ser.DeserializeObject(json) as object[];
            var list = new List<Hit>();
            if (arr == null) return list;
            foreach (var o in arr)
            {
                var d = o as Dictionary<string, object>; if (d == null) continue;
                string name = Str(d, "name"), url = Str(d, "url_resolved"); if (url.Length == 0) url = Str(d, "url");
                string codec = Str(d, "codec").ToUpperInvariant(), country = Str(d, "country"), br = Str(d, "bitrate");
                if (name.Length == 0 || !(url.StartsWith("https://") || url.StartsWith("http://"))) continue;
                if (Str(d, "hls") == "1") continue;
                if (!(codec == "MP3" || codec.StartsWith("AAC"))) continue;
                if (seen.ContainsKey(url)) continue;
                seen[url] = 1;
                name = name.Replace('|', ' ').Trim();
                string label = name + (country.Length > 0 ? ", " + country : "") + ", " + codec + (br.Length > 0 && br != "0" ? " " + br + " kilobits" : "");
                list.Add(new Hit { Name = name, Url = url, Label = label });
            }
            return list;
        }

        // Busca la frase completa y cada palabra suelta; ordena primero las que tienen todas las palabras.
        static List<Hit> Query(string q, out string note)
        {
            string fq = Fold(q);
            var words = fq.Split(new[] { ' ', ',', '.', '-', '_', '&', '+' }, StringSplitOptions.RemoveEmptyEntries).ToList();
            var key = words.Where(w => w.Length >= 2 && !Stop.Contains(w)).Distinct().ToList();
            if (key.Count == 0) key = words.Distinct().ToList();
            var terms = new List<string>();
            terms.Add(fq.Trim());
            if (words.Count > 1) terms.Add(string.Join("", words.ToArray()));
            foreach (var w in key) if (w.Length >= 3) terms.Add(w);
            var seen = new Dictionary<string, int>();
            var all = new List<Hit>();
            foreach (var t in terms.Distinct())
            {
                string path = "/json/stations/search?name=" + Uri.EscapeDataString(t) + "&limit=200&hidebroken=true&order=clickcount&reverse=true";
                try { all.AddRange(Parse(Fetch(path), seen)); }
                catch (Exception) { if (all.Count == 0 && t == terms[0]) throw; }
            }
            var scored = all.Select(h => new { h, n = key.Count(w => Fold(h.Name).Contains(w)) }).ToList();
            int best = scored.Count == 0 ? 0 : scored.Max(x => x.n);
            var ordered = scored.Where(x => x.n > 0).OrderByDescending(x => x.n).Select(x => x.h).ToList();
            if (best >= key.Count) { ordered = scored.Where(x => x.n >= key.Count).Select(x => x.h).ToList(); note = ""; }
            else if (ordered.Count > 0 && key.Count > 1) note = "Ninguna tiene todas las palabras; se muestran las que tienen alguna. ";
            else note = "";
            if (ordered.Count > 150) ordered = ordered.Take(150).ToList();
            return ordered;
        }

        static string Str(Dictionary<string, object> d, string k) { object v; return d.TryGetValue(k, out v) && v != null ? Convert.ToString(v, CultureInfo.InvariantCulture).Trim() : ""; }

        void AddSel()
        {
            int i = res.SelectedIndex;
            if (i < 0 || i >= hits.Count) { Info("Primero busca y elige una emisora de la lista."); return; }
            var h = hits[i];
            string err = adder(h.Name, h.Url);
            if (err != null) Info(err);
            else Info("Emisora " + h.Name + " agregada a tu lista, en orden alfabético.");
            res.Focus();
        }
    }
}
