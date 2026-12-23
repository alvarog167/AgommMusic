using System;
using System.Diagnostics;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Windows.Forms;
using System.Reflection;

[assembly: AssemblyTitle("AgommMusic")]
[assembly: AssemblyProduct("AgommMusic")]
[assembly: AssemblyCompany("AgommMusic")]
[assembly: AssemblyDescription("AgommMusic")]
[assembly: AssemblyVersion("3.11.0.0")]
[assembly: AssemblyFileVersion("3.11.0.0")]

// Abre AgommMusic con el Java que va incluido (carpeta runtime), sin ventana de consola.
// Antes de abrirla pone la versión nueva que haya descargado la app; si la nueva no arranca
// dos veces seguidas, vuelve a la anterior.
static class Launcher {
    [STAThread]
    static void Main(string[] args) {
        string dir = AppDomain.CurrentDomain.BaseDirectory;
        string pass = "";
        for (int i = 0; i < args.Length; i++) {
            if (args[i] == "--wait" && i + 1 < args.Length) { WaitFor(args[++i]); continue; }
            if (Regex.IsMatch(args[i], "^--[a-z]+$")) pass += " " + args[i];
            // Enlaces del navegador: playlist (agomm://p/<id>[?c=clave]), Jam (agomm://j/<código>) y canción (agomm://s/<id>)
            else if (Regex.IsMatch(args[i], "^agomm://(p/[0-9A-Za-z]{10}/?(\\?c=[0-9A-Za-z]{16})?|j/[0-9A-Za-z]{8}|s/[0-9A-Za-z_-]{11})/?$")) pass += " \"" + args[i] + "\"";
        }
        // runtime\bin\AgommMusic.exe es javaw.exe con el nombre e icono de AgommMusic (así sale en el
        // Administrador de tareas); si no está (instalaciones antiguas), el javaw.exe de siempre.
        string javaw = Path.Combine(dir, "runtime", "bin", "AgommMusic.exe");
        if (!File.Exists(javaw)) javaw = Path.Combine(dir, "runtime", "bin", "javaw.exe");
        if (!File.Exists(javaw)) {
            MessageBox.Show("Falta la carpeta 'runtime'. Vuelve a instalar AgommMusic.", "AgommMusic");
            return;
        }
        try { if (!Running(javaw) && ApplyUpdate(dir)) return; } catch { }
        var psi = new ProcessStartInfo(javaw,
            // Memoria contenida (con -Xmx768m pasaba de 1 GB; así se queda en ~500 MB): Java como mucho
            // 384 MB, devuelve a Windows lo que no usa cada 20 s y menos compiladores y caché de código
            "-Xmx384m -XX:+UseG1GC -XX:ParallelGCThreads=4 -XX:ConcGCThreads=1 -XX:G1PeriodicGCInterval=20000 -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=25 " +
            "-XX:ReservedCodeCacheSize=80m -XX:MaxMetaspaceSize=200m -XX:+UseStringDeduplication -Xss512k " +
            "-XX:CICompilerCount=2 -XX:MaxDirectMemorySize=192m " +
            "-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 --enable-native-access=ALL-UNNAMED " +
            "-cp \"" + Path.Combine(dir, "lib", "*") + "\" com.agomm.music.MainKt" + pass);
        psi.WorkingDirectory = dir;
        psi.UseShellExecute = false;
        Process.Start(psi);
    }

    static void WaitFor(string pid) {
        try { Process.GetProcessById(int.Parse(pid)).WaitForExit(15000); } catch { }
        Thread.Sleep(400);
    }

    static bool Running(string javaw) {
        foreach (string name in new string[] { "AgommMusic", "javaw" })
            foreach (Process p in Process.GetProcessesByName(name))
                try { if (string.Equals(p.MainModule.FileName, javaw, StringComparison.OrdinalIgnoreCase)) return true; } catch { }
        return false;
    }

    // Devuelve true si se ha lanzado el instalador (él vuelve a abrir la app).
    static bool ApplyUpdate(string dir) {
        string up = Path.Combine(Environment.GetEnvironmentVariable("LOCALAPPDATA") ?? "", "AgommMusic", "update");
        string pending = Path.Combine(up, "pending.txt"), trial = Path.Combine(up, "trial.txt");
        string jar = Path.Combine(dir, "lib", "AgommMusicDesktop-1.0.0.jar"), bak = Path.Combine(up, "anterior.jar");
        if (File.Exists(trial)) {
            // La versión nueva no llegó a arrancar bien
            string[] t = File.ReadAllText(trial).Split(' ');
            int n = int.Parse(t[1]) + 1;
            if (n >= 2 && File.Exists(bak)) {
                File.Copy(bak, jar, true);
                File.WriteAllText(Path.Combine(up, "bad.txt"), t[0]);
                File.Delete(trial);
                return false;
            }
            File.WriteAllText(trial, t[0] + " " + n);
        }
        if (!File.Exists(pending)) return false;
        string s = File.ReadAllText(pending);
        string code = Field(s, "\"code\":(\\d+)"), type = Field(s, "\"type\":\"(app|full)\""), sha = Field(s, "\"sha256\":\"([0-9a-f]{64})\"");
        File.Delete(pending);
        if (code == null || type == null || sha == null) return false;
        string file = Path.Combine(up, type == "app" ? "app.jar" : "full.exe");
        if (!File.Exists(file) || Sha(file) != sha) return false;
        if (type == "full") {
            // El instalador completo lo cambia todo: fuera la prueba y la copia anterior, que si no
            // podrían devolver una versión vieja al siguiente arranque
            try { File.Delete(trial); File.Delete(bak); } catch { }
            Process.Start(new ProcessStartInfo(file, "/S /R") { UseShellExecute = false });
            return true;
        }
        File.Copy(jar, bak, true);
        File.Copy(file, jar, true);
        File.Delete(file);
        File.WriteAllText(trial, code + " 0");
        return false;
    }

    static string Field(string s, string re) { Match m = Regex.Match(s, re); return m.Success ? m.Groups[1].Value : null; }

    static string Sha(string f) {
        using (SHA256 h = SHA256.Create()) using (FileStream s = File.OpenRead(f)) {
            StringBuilder b = new StringBuilder();
            foreach (byte x in h.ComputeHash(s)) b.Append(x.ToString("x2"));
            return b.ToString();
        }
    }
}
