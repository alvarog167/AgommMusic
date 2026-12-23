using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Win32;

[assembly: AssemblyTitle("Instalador de AgommMusic")]
[assembly: AssemblyProduct("AgommMusic")]
[assembly: AssemblyVersion("3.11.0.0")]
[assembly: AssemblyFileVersion("3.11.0.0")]

// Instalador de AgommMusic: un solo exe con todo dentro. Se instala solo para tu usuario (sin
// administrador) en %LOCALAPPDATA%\Programs\AgommMusic. Reinstalar encima actualiza sin perder nada.
// Para pruebas: /S (sin ventana) /D=carpeta (solo copia los archivos ahí).
static class Setup {
    public const string RegKey = @"Software\Microsoft\Windows\CurrentVersion\Uninstall\AgommMusic";

    public static string DefaultDir {
        get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Programs", "AgommMusic"); }
    }

    [STAThread]
    static int Main(string[] args) {
        bool silent = false, reopen = false; string dir = null;
        foreach (string a in args) {
            if (a == "/S") silent = true;
            else if (a == "/R") reopen = true;
            else if (a.StartsWith("/D=")) dir = Path.GetFullPath(a.Substring(3));
        }
        if (silent) {
            try {
                Install(dir ?? DefaultDir, dir == null, false, delegate { });
                if (reopen) Process.Start(new ProcessStartInfo(Path.Combine(dir ?? DefaultDir, "AgommMusic.exe")) { UseShellExecute = false });
                return 0;
            }
            catch (Exception e) { Console.Error.WriteLine(e); return 1; }
        }
        Application.EnableVisualStyles();
        Application.Run(new SetupForm());
        return 0;
    }

    public static void Install(string dir, bool register, bool desktop, Action<int, string> progress) {
        progress(0, "Cerrando AgommMusic si está abierta…");
        CloseRunning(dir);
        Directory.CreateDirectory(dir);
        // Al actualizar: fuera las librerías de la versión anterior (solo .jar de nuestra carpeta lib)
        string lib = Path.Combine(dir, "lib");
        if (Directory.Exists(lib)) foreach (string jar in Directory.GetFiles(lib, "*.jar")) File.Delete(jar);
        string root = Path.GetFullPath(dir).TrimEnd('\\') + "\\";
        using (Stream s = Assembly.GetExecutingAssembly().GetManifestResourceStream("payload.zip"))
        using (ZipArchive zip = new ZipArchive(s, ZipArchiveMode.Read)) {
            int total = zip.Entries.Count, done = 0;
            foreach (ZipArchiveEntry e in zip.Entries) {
                string target = Path.GetFullPath(Path.Combine(dir, e.FullName));
                if (!target.StartsWith(root, StringComparison.OrdinalIgnoreCase)) throw new IOException("Ruta no válida: " + e.FullName);
                done++;
                if (e.FullName.EndsWith("/") || e.FullName.EndsWith("\\")) { Directory.CreateDirectory(target); continue; }
                Directory.CreateDirectory(Path.GetDirectoryName(target));
                e.ExtractToFile(target, true);
                progress(done * 96 / total, "Copiando archivos…");
            }
        }
        if (!register) return;
        progress(97, "Creando accesos directos…");
        string exe = Path.Combine(dir, "AgommMusic.exe");
        Shortcut(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), "AgommMusic.lnk"), exe, dir);
        if (desktop) Shortcut(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), "AgommMusic.lnk"), exe, dir);
        using (RegistryKey k = Registry.CurrentUser.CreateSubKey(RegKey)) {
            k.SetValue("DisplayName", "AgommMusic");
            k.SetValue("DisplayVersion", "3.11");
            k.SetValue("DisplayIcon", Path.Combine(dir, "logo.ico"));
            k.SetValue("Publisher", "AgommMusic");
            k.SetValue("InstallLocation", dir);
            k.SetValue("UninstallString", "\"" + Path.Combine(dir, "Desinstalar.exe") + "\"");
            k.SetValue("NoModify", 1); k.SetValue("NoRepair", 1);
            k.SetValue("EstimatedSize", 185000);
        }
        // Enlaces agomm://p/… (botón «Abrir en AgommMusic» de las playlists compartidas)
        using (RegistryKey k = Registry.CurrentUser.CreateSubKey(@"Software\Classes\agomm")) {
            k.SetValue("", "URL:AgommMusic");
            k.SetValue("URL Protocol", "");
            using (RegistryKey c = k.CreateSubKey(@"shell\open\command")) c.SetValue("", "\"" + exe + "\" \"%1\"");
        }
        progress(100, "¡Listo!");
    }

    static void CloseRunning(string dir) {
        string root = Path.GetFullPath(dir).TrimEnd('\\') + "\\";
        foreach (string name in new string[] { "javaw", "java", "AgommMusic" })
            foreach (Process p in Process.GetProcessesByName(name)) {
                try {
                    if (p.MainModule.FileName.StartsWith(root, StringComparison.OrdinalIgnoreCase)) { p.Kill(); p.WaitForExit(5000); }
                } catch { }
            }
        Thread.Sleep(300);
    }

    static void Shortcut(string lnk, string exe, string dir) {
        object shell = Activator.CreateInstance(Type.GetTypeFromProgID("WScript.Shell"));
        object sc = shell.GetType().InvokeMember("CreateShortcut", BindingFlags.InvokeMethod, null, shell, new object[] { lnk });
        Action<string, object> set = delegate(string n, object v) { sc.GetType().InvokeMember(n, BindingFlags.SetProperty, null, sc, new object[] { v }); };
        set("TargetPath", exe); set("WorkingDirectory", dir); set("IconLocation", Path.Combine(dir, "logo.ico")); set("Description", "AgommMusic");
        sc.GetType().InvokeMember("Save", BindingFlags.InvokeMethod, null, sc, null);
    }
}

class SetupForm : Form {
    static readonly Color Green = Color.FromArgb(30, 215, 96), Bg = Color.FromArgb(18, 18, 18), Sub = Color.FromArgb(179, 179, 179);
    Label status; Panel bar; Button go; CheckBox desk; int pct; bool done, busy;

    public SetupForm() {
        AutoScaleDimensions = new SizeF(96, 96); AutoScaleMode = AutoScaleMode.Dpi;
        Text = "Instalar AgommMusic"; ClientSize = new Size(460, 440); BackColor = Bg; ForeColor = Color.White;
        FormBorderStyle = FormBorderStyle.FixedSingle; MaximizeBox = false; StartPosition = FormStartPosition.CenterScreen;
        Font = new Font("Segoe UI", 10f);
        Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        PictureBox pic = new PictureBox(); pic.SetBounds(170, 36, 120, 120); pic.SizeMode = PictureBoxSizeMode.Zoom;
        pic.Image = Image.FromStream(Assembly.GetExecutingAssembly().GetManifestResourceStream("icon.png"));
        Label t = Lbl("AgommMusic", 22f, FontStyle.Bold, Color.White, 170, 44);
        Label d = Lbl("Tu música en el PC, sin anuncios", 10.5f, FontStyle.Regular, Sub, 214, 26);
        desk = new CheckBox(); desk.Text = "Crear acceso directo en el escritorio"; desk.Checked = true; desk.ForeColor = Sub; desk.SetBounds(100, 256, 300, 26);
        go = new Button(); go.Text = "Instalar"; go.SetBounds(130, 296, 200, 46); go.FlatStyle = FlatStyle.Flat; go.FlatAppearance.BorderSize = 0;
        go.BackColor = Green; go.ForeColor = Color.Black; go.Font = new Font("Segoe UI", 12f, FontStyle.Bold); go.Cursor = Cursors.Hand;
        go.Click += delegate { if (done) { Process.Start(Path.Combine(Setup.DefaultDir, "AgommMusic.exe")); Close(); } else Run(); };
        bar = new Panel(); bar.SetBounds(60, 364, 340, 6); bar.BackColor = Color.FromArgb(50, 50, 50); bar.Visible = false;
        bar.Paint += delegate(object o, PaintEventArgs e) { using (SolidBrush b = new SolidBrush(Green)) e.Graphics.FillRectangle(b, 0, 0, bar.Width * pct / 100, bar.Height); };
        status = Lbl("Se instala solo para tu usuario, sin permisos de administrador.", 9f, FontStyle.Regular, Sub, 384, 40);
        Controls.AddRange(new Control[] { pic, t, d, desk, go, bar, status });
        Load += delegate { using (GraphicsPath p = new GraphicsPath()) { int h = go.Height; p.AddArc(0, 0, h, h, 90, 180); p.AddArc(go.Width - h, 0, h, h, 270, 180); go.Region = new Region(p); } };
        FormClosing += delegate(object o, FormClosingEventArgs e) { if (busy) e.Cancel = true; };
    }

    Label Lbl(string s, float size, FontStyle st, Color c, int y, int h) {
        Label l = new Label(); l.Text = s; l.Font = new Font("Segoe UI", size, st); l.ForeColor = c; l.TextAlign = ContentAlignment.MiddleCenter; l.SetBounds(10, y, 440, h); return l;
    }

    void Run() {
        busy = true; go.Enabled = false; go.Text = "Instalando…"; desk.Enabled = false; bar.Visible = true;
        bool d = desk.Checked;
        Thread th = new Thread(delegate() {
            string err = null;
            try { Setup.Install(Setup.DefaultDir, true, d, delegate(int p, string s) { BeginInvoke((MethodInvoker)delegate { pct = p; status.Text = s; bar.Invalidate(); }); }); }
            catch (Exception e) { err = e.Message; }
            BeginInvoke((MethodInvoker)delegate {
                busy = false; go.Enabled = true; done = err == null;
                go.Text = done ? "Abrir AgommMusic" : "Reintentar";
                status.Text = done ? "¡Instalada! Para quitarla: Configuración → Aplicaciones." : "No se ha podido instalar: " + err;
                if (!done) bar.Visible = false;
            });
        });
        th.IsBackground = true; th.Start();
    }
}
