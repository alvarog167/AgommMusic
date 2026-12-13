using System;
using System.Diagnostics;
using System.IO;
using System.Windows.Forms;
using Microsoft.Win32;

// Quita AgommMusic (programa, accesos directos y registro). La música y las playlists se quedan.
static class Uninstall {
    [STAThread]
    static void Main() {
        string dir = AppDomain.CurrentDomain.BaseDirectory.TrimEnd('\\');
        string expected = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Programs", "AgommMusic");
        if (!string.Equals(dir, expected, StringComparison.OrdinalIgnoreCase)) { MessageBox.Show("Este desinstalador solo funciona en la carpeta de AgommMusic.", "AgommMusic"); return; }
        if (MessageBox.Show("¿Quitar AgommMusic de este PC?\n\nTus playlists y descargas no se borran.", "AgommMusic", MessageBoxButtons.YesNo, MessageBoxIcon.Question) != DialogResult.Yes) return;
        foreach (string n in new string[] { "javaw", "AgommMusic" })
            foreach (Process p in Process.GetProcessesByName(n))
                try { if (p.MainModule.FileName.StartsWith(dir + "\\", StringComparison.OrdinalIgnoreCase)) { p.Kill(); p.WaitForExit(5000); } } catch { }
        foreach (string sub in new string[] { "runtime", "lib", "lib.old" }) try { string d = Path.Combine(dir, sub); if (Directory.Exists(d)) Directory.Delete(d, true); } catch { }
        foreach (string f in new string[] { "AgommMusic.exe", "logo.ico" }) try { File.Delete(Path.Combine(dir, f)); } catch { }
        foreach (Environment.SpecialFolder sf in new Environment.SpecialFolder[] { Environment.SpecialFolder.Programs, Environment.SpecialFolder.DesktopDirectory })
            try { File.Delete(Path.Combine(Environment.GetFolderPath(sf), "AgommMusic.lnk")); } catch { }
        try { Registry.CurrentUser.DeleteSubKeyTree(@"Software\Microsoft\Windows\CurrentVersion\Uninstall\AgommMusic", false); } catch { }
        try { Registry.CurrentUser.DeleteSubKeyTree(@"Software\Classes\agomm", false); } catch { }
        try { using (RegistryKey k = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run", true)) k.DeleteValue("AgommMusic", false); } catch { }
        MessageBox.Show("AgommMusic se ha quitado.", "AgommMusic");
        // Este propio exe se borra al cerrarse (y la carpeta, solo si queda vacía)
        ProcessStartInfo psi = new ProcessStartInfo("cmd.exe", "/c ping -n 3 127.0.0.1 >nul & del \"" + Application.ExecutablePath + "\" & rmdir \"" + dir + "\"");
        psi.CreateNoWindow = true; psi.UseShellExecute = false; psi.WorkingDirectory = Path.GetTempPath();
        Process.Start(psi);
    }
}
