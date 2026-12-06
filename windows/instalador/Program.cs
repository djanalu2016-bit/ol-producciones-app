using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Windows.Forms;
using Microsoft.Win32;

static class Instalador
{
    const string Nombre = "Ol Producciones";
    const string Version = "1.10.0";
    const string Clave = @"Software\Microsoft\Windows\CurrentVersion\Uninstall\OLProducciones";
    static bool silencio, actualizar;

    static string Destino
    {
        get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Programs", "Ol Producciones"); }
    }
    static string MenuInicio
    {
        get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), "Ol Producciones"); }
    }
    static string Escritorio
    {
        get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), "Ol Producciones.lnk"); }
    }

    static void Aviso(string t, MessageBoxIcon i = MessageBoxIcon.Information)
    {
        if (!silencio) MessageBox.Show(t, "Instalador de Ol Producciones", MessageBoxButtons.OK, i);
    }
    static bool Pregunta(string t, bool porDefecto)
    {
        if (silencio) return porDefecto;
        return MessageBox.Show(t, "Instalador de Ol Producciones", MessageBoxButtons.YesNo, MessageBoxIcon.Question,
            porDefecto ? MessageBoxDefaultButton.Button1 : MessageBoxDefaultButton.Button2) == DialogResult.Yes;
    }

    [STAThread]
    static int Main(string[] args)
    {
        foreach (string a in args)
            if (a.Equals("/S", StringComparison.OrdinalIgnoreCase) || a.Equals("/silent", StringComparison.OrdinalIgnoreCase)) silencio = true;
        foreach (string a in args) if (a.Equals("/actualizar", StringComparison.OrdinalIgnoreCase)) { actualizar = true; silencio = true; }
        bool desinstalar = false;
        foreach (string a in args) if (a.Equals("/uninstall", StringComparison.OrdinalIgnoreCase)) desinstalar = true;
        if (Path.GetFileName(Application.ExecutablePath).StartsWith("Desinstalar", StringComparison.OrdinalIgnoreCase)) desinstalar = true;
        Application.EnableVisualStyles();
        try { return desinstalar ? Quitar() : Poner(); }
        catch (Exception ex)
        {
            Aviso("Ocurrió un error: " + ex.Message + "\nNo se terminó. Cierra Ol Producciones si está abierta y vuelve a intentarlo.", MessageBoxIcon.Error);
            return 1;
        }
    }

    static void CerrarApp()
    {
        foreach (Process p in Process.GetProcessesByName("OlProducciones"))
        {
            try { if (!p.CloseMainWindow() || !p.WaitForExit(3000)) { p.Kill(); p.WaitForExit(2000); } } catch { }
        }
    }

    static int Poner()
    {
        // Instalacion automatica: sin preguntas ni terminos (ya aceptados). Solo se muestra un aviso si algo falla.
        bool acepto = true;
        bool escritorio = !actualizar || File.Exists(Escritorio);
        CerrarApp();
        string dest = Destino;
        CerrarApp();
        try { if (Directory.Exists(dest)) Directory.Delete(dest, true); } catch { }
        Directory.CreateDirectory(dest);
        string tmp = Path.Combine(Path.GetTempPath(), "olp-payload-" + Guid.NewGuid().ToString("N") + ".zip");
        using (Stream r = Assembly.GetExecutingAssembly().GetManifestResourceStream("payload.zip"))
        using (FileStream f = File.Create(tmp)) r.CopyTo(f);
        using (ZipArchive z = ZipFile.OpenRead(tmp))
        {
            foreach (ZipArchiveEntry e in z.Entries)
            {
                if (string.IsNullOrEmpty(e.Name)) continue;
                string salida = Path.Combine(dest, e.Name);
                // estaciones.txt trae las emisoras de la app y se actualiza; las que agrega el usuario van en mis-emisoras.txt (AppData).
                if (e.Name.Equals("estaciones.txt", StringComparison.OrdinalIgnoreCase) && File.Exists(salida)) { try { File.Copy(salida, salida + ".anterior", true); } catch { } }
                e.ExtractToFile(salida, true);
            }
        }
        try { File.Delete(tmp); } catch { }
        string des = Path.Combine(dest, "Desinstalar.exe");
        File.Copy(Application.ExecutablePath, des, true);
        string exe = Path.Combine(dest, "OlProducciones.exe");

        LimpiarViejos();
        Directory.CreateDirectory(MenuInicio);
        Acceso(Path.Combine(MenuInicio, "Ol Producciones.lnk"), exe, dest, "Radio Ol Producciones");
        Acceso(Path.Combine(MenuInicio, "Desinstalar Ol Producciones.lnk"), des, dest, "Quitar Ol Producciones de esta computadora");
        if (escritorio) Acceso(Escritorio, exe, dest, "Radio Ol Producciones");

        using (RegistryKey k = Registry.CurrentUser.CreateSubKey(Clave))
        {
            k.SetValue("DisplayName", Nombre);
            k.SetValue("DisplayVersion", Version);
            k.SetValue("Publisher", "Ol Producciones");
            k.SetValue("InstallLocation", dest);
            k.SetValue("DisplayIcon", exe);
            k.SetValue("UninstallString", "\"" + des + "\"");
            k.SetValue("QuietUninstallString", "\"" + des + "\" /S");
            if (acepto) k.SetValue("TerminosAceptados", 1, RegistryValueKind.DWord);
            k.SetValue("NoModify", 1, RegistryValueKind.DWord);
            k.SetValue("NoRepair", 1, RegistryValueKind.DWord);
        }
        if (actualizar) Process.Start(new ProcessStartInfo(exe) { WorkingDirectory = dest, UseShellExecute = true });
        else Process.Start(new ProcessStartInfo(exe) { WorkingDirectory = dest, UseShellExecute = true });
        return 0;
    }

    static void Acceso(string ruta, string objetivo, string carpeta, string descripcion)
    {
        Type t = Type.GetTypeFromProgID("WScript.Shell");
        object sh = Activator.CreateInstance(t);
        object lnk = t.InvokeMember("CreateShortcut", BindingFlags.InvokeMethod, null, sh, new object[] { ruta });
        Type l = lnk.GetType();
        l.InvokeMember("TargetPath", BindingFlags.SetProperty, null, lnk, new object[] { objetivo });
        l.InvokeMember("WorkingDirectory", BindingFlags.SetProperty, null, lnk, new object[] { carpeta });
        l.InvokeMember("Description", BindingFlags.SetProperty, null, lnk, new object[] { descripcion });
        l.InvokeMember("IconLocation", BindingFlags.SetProperty, null, lnk, new object[] { Path.Combine(carpeta, "OlProducciones.exe") + ",0" });
        l.InvokeMember("Save", BindingFlags.InvokeMethod, null, lnk, null);
    }

    // Accesos de versiones anteriores, que se llamaban "OL Producciones" y algunos lectores leen como Onda Larga.
    static void LimpiarViejos()
    {
        try { string v = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), "OL Producciones.lnk"); if (File.Exists(v)) File.Delete(v); } catch { }
        try { string v = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), "OL Producciones"); if (Directory.Exists(v)) Directory.Delete(v, true); } catch { }
    }

    static int Quitar()
    {
        if (!Pregunta("Se va a quitar Ol Producciones de esta computadora. ¿Quieres continuar?", true)) return 2;
        CerrarApp();
        LimpiarViejos();
        try { File.Delete(Escritorio); } catch { }
        try { if (Directory.Exists(MenuInicio)) Directory.Delete(MenuInicio, true); } catch { }
        try { Registry.CurrentUser.DeleteSubKeyTree(Clave, false); } catch { }
        string dest = Destino;
        // La carpeta se borra desde fuera, porque este programa está dentro de ella.
        string cmd = "/c ping 127.0.0.1 -n 3 >nul & rmdir /s /q \"" + dest + "\"";
        Process.Start(new ProcessStartInfo("cmd.exe", cmd) { CreateNoWindow = true, UseShellExecute = false, WindowStyle = ProcessWindowStyle.Hidden });
        Aviso("Ol Producciones se quitó. Tus ajustes personales quedan en la carpeta de ajustes dentro de AppData, por si la vuelves a instalar.");
        return 0;
    }
}
