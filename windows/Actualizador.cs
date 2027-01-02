using System;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Web.Script.Serialization;

namespace OLProducciones
{
    /// <summary>Lee version-windows.json del repo publico, descarga el instalador, verifica su SHA-256 y lo ejecuta en modo /actualizar.</summary>
    public static class Actualizador
    {
        public const string UrlVersion = "https://raw.githubusercontent.com/djanalu2016-bit/ol-producciones-app/main/version-windows.json";
        const int Max = 40 * 1024 * 1024;

        public class Datos { public Version Version; public string Nombre, Url, UrlB64, Sha, Notas; }

        static byte[] Bajar(string u, int max)
        {
            ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12;
            var rq = (HttpWebRequest)WebRequest.Create(u);
            rq.UserAgent = "OlProducciones-Actualizador"; rq.Timeout = 30000; rq.ReadWriteTimeout = 30000;
            rq.Headers["Cache-Control"] = "no-cache";
            using (var rs = (HttpWebResponse)rq.GetResponse())
            using (var st = rs.GetResponseStream())
            using (var ms = new MemoryStream())
            {
                var buf = new byte[16384]; int n;
                while ((n = st.Read(buf, 0, buf.Length)) > 0) { ms.Write(buf, 0, n); if (ms.Length > max) throw new IOException("demasiado grande"); }
                return ms.ToArray();
            }
        }

        public static Version Instalada()
        {
            try { return System.Reflection.Assembly.GetExecutingAssembly().GetName().Version; } catch { return new Version(0, 0); }
        }

        /// <summary>Devuelve los datos de la version nueva, o null si no hay (o si falla la conexion).</summary>
        public static Datos Buscar()
        {
            try
            {
                string txt = Encoding.UTF8.GetString(Bajar(UrlVersion + "?t=" + DateTime.UtcNow.Ticks, 1024 * 1024));
                var j = new JavaScriptSerializer().Deserialize<System.Collections.Generic.Dictionary<string, object>>(txt);
                var d = new Datos();
                d.Nombre = Convert.ToString(j["versionName"]);
                d.Version = new Version(d.Nombre);
                d.Url = j.ContainsKey("installer_url") ? Convert.ToString(j["installer_url"]) : "";
                d.UrlB64 = j.ContainsKey("installer_b64_url") ? Convert.ToString(j["installer_b64_url"]) : "";
                d.Sha = Convert.ToString(j["sha256"]).ToLowerInvariant();
                d.Notas = j.ContainsKey("notas") ? Convert.ToString(j["notas"]) : "";
                var ins = Instalada();
                var v = new Version(d.Version.Major, d.Version.Minor, Math.Max(d.Version.Build, 0));
                var i2 = new Version(ins.Major, ins.Minor, Math.Max(ins.Build, 0));
                return v > i2 ? d : null;
            }
            catch { return null; }
        }

        /// <summary>Descarga y verifica. Devuelve la ruta del instalador, o null si algo falla (no se instala nada).</summary>
        public static string Descargar(Datos d)
        {
            try
            {
                byte[] b = null;
                if (d.Url.Length > 0) { try { b = Bajar(d.Url, Max); } catch { b = null; } }
                if (b == null && d.UrlB64.Length > 0)
                    b = Convert.FromBase64String(Encoding.ASCII.GetString(Bajar(d.UrlB64, Max * 2)).Replace("\r", "").Replace("\n", "").Trim());
                if (b == null) return null;
                string h;
                using (var sha = SHA256.Create()) h = BitConverter.ToString(sha.ComputeHash(b)).Replace("-", "").ToLowerInvariant();
                if (d.Sha.Length == 0 || h != d.Sha) return null;
                string ruta = Path.Combine(Path.GetTempPath(), "Instalar-Ol-Producciones-" + d.Nombre + ".exe");
                File.WriteAllBytes(ruta, b);
                return ruta;
            }
            catch { return null; }
        }

        public static void Lanzar(string ruta)
        {
            Process.Start(new ProcessStartInfo(ruta, "/actualizar") { UseShellExecute = true });
        }
    }
}
