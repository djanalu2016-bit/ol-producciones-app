using System;
using System.Diagnostics;
using System.IO;
using Microsoft.Win32;

namespace OLProducciones
{
    /// <summary>Abre enlaces web en modo privado: Chrome en incognito si esta instalado; si no, el navegador predeterminado en modo privado;
    /// si ese no tiene modo privado conocido, se abre normal y devuelve true en "normal" para avisar a la persona.</summary>
    public static class Navegador
    {
        static string Chrome()
        {
            string[] rutas = {
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), @"Google\Chrome\Application\chrome.exe"),
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86), @"Google\Chrome\Application\chrome.exe"),
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), @"Google\Chrome\Application\chrome.exe") };
            foreach (string r in rutas) if (File.Exists(r)) return r;
            try { using (var k = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths\chrome.exe")) { string v = k == null ? null : k.GetValue(null) as string; if (v != null && File.Exists(v)) return v; } } catch { }
            return null;
        }

        static string Predeterminado()
        {
            try { using (var k = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\Shell\Associations\UrlAssociations\https\UserChoice")) { return k == null ? "" : (k.GetValue("ProgId") as string ?? ""); } } catch { return ""; }
        }

        /// <summary>Devuelve "chrome", "privado" o "normal" segun como se abrio. En "normal" conviene avisar a la persona.</summary>
        public static string Abrir(string url)
        {
            if (!url.StartsWith("https://") && !url.StartsWith("http://")) return "ninguno";
            string c = Chrome();
            try
            {
                if (c != null) { Process.Start(new ProcessStartInfo(c, "--incognito \"" + url + "\"") { UseShellExecute = false }); return "chrome"; }
                string id = Predeterminado().ToLowerInvariant();
                string exe = null, arg = null;
                if (id.Contains("msedge") || id.Contains("edgehtm")) { exe = "msedge.exe"; arg = "--inprivate"; }
                else if (id.Contains("firefox")) { exe = "firefox.exe"; arg = "-private-window"; }
                else if (id.Contains("brave")) { exe = "brave.exe"; arg = "--incognito"; }
                else if (id.Contains("opera")) { exe = "opera.exe"; arg = "--private"; }
                if (exe != null) { try { Process.Start(new ProcessStartInfo(exe, arg + " \"" + url + "\"") { UseShellExecute = true }); return "privado"; } catch { } }
            }
            catch { }
            try { Process.Start(new ProcessStartInfo(url) { UseShellExecute = true }); } catch { }
            return "normal";
        }
    }
}
