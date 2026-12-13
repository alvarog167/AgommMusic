using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices;

// Herramienta de empaquetado: hace una copia de javaw.exe con el nombre, la descripción y el icono de
// AgommMusic (copiados de otro exe ya compilado), para que en el Administrador de tareas salga
// "AgommMusic" y no "OpenJDK Platform binary". Uso: PatchExe <javaw.exe> <marca.exe> <salida.exe>
static class PatchExe {
    const uint AS_DATAFILE = 0x2 | 0x20; // LOAD_LIBRARY_AS_DATAFILE | LOAD_LIBRARY_AS_IMAGE_RESOURCE
    static readonly int[] Types = { 3, 14, 16 }; // RT_ICON, RT_GROUP_ICON, RT_VERSION

    delegate bool EnumNameProc(IntPtr h, IntPtr type, IntPtr name, IntPtr param);
    delegate bool EnumLangProc(IntPtr h, IntPtr type, IntPtr name, ushort lang, IntPtr param);
    [DllImport("kernel32", SetLastError = true, CharSet = CharSet.Unicode)] static extern IntPtr LoadLibraryEx(string f, IntPtr h, uint flags);
    [DllImport("kernel32")] static extern bool FreeLibrary(IntPtr h);
    [DllImport("kernel32", CharSet = CharSet.Unicode)] static extern bool EnumResourceNames(IntPtr h, IntPtr type, EnumNameProc cb, IntPtr p);
    [DllImport("kernel32", CharSet = CharSet.Unicode)] static extern bool EnumResourceLanguages(IntPtr h, IntPtr type, IntPtr name, EnumLangProc cb, IntPtr p);
    [DllImport("kernel32")] static extern IntPtr FindResourceEx(IntPtr h, IntPtr type, IntPtr name, ushort lang);
    [DllImport("kernel32")] static extern IntPtr LoadResource(IntPtr h, IntPtr r);
    [DllImport("kernel32")] static extern IntPtr LockResource(IntPtr d);
    [DllImport("kernel32")] static extern uint SizeofResource(IntPtr h, IntPtr r);
    [DllImport("kernel32", SetLastError = true, CharSet = CharSet.Unicode)] static extern IntPtr BeginUpdateResource(string f, bool deleteAll);
    [DllImport("kernel32", SetLastError = true)] static extern bool UpdateResource(IntPtr h, IntPtr type, IntPtr name, ushort lang, byte[] data, uint size);
    [DllImport("kernel32", SetLastError = true)] static extern bool EndUpdateResource(IntPtr h, bool discard);
    [DllImport("imagehlp", SetLastError = true)] static extern bool ImageEnumerateCertificates(IntPtr fh, ushort type, out uint count, uint[] idx, uint idxCount);
    [DllImport("imagehlp", SetLastError = true)] static extern bool ImageRemoveCertificate(IntPtr fh, uint index);

    class Res { public int Type; public object Name; public ushort Lang; public byte[] Data; }

    static object NameOf(IntPtr p) { return ((long)p >> 16) == 0 ? (object)(int)(long)p : Marshal.PtrToStringUni(p); }
    static IntPtr PtrOf(object n, List<IntPtr> free) {
        if (n is int) return (IntPtr)(int)n;
        IntPtr s = Marshal.StringToHGlobalUni((string)n); free.Add(s); return s;
    }

    static List<Res> Read(string file, bool withData) {
        var list = new List<Res>();
        IntPtr h = LoadLibraryEx(file, IntPtr.Zero, AS_DATAFILE);
        if (h == IntPtr.Zero) throw new Exception("No se puede abrir " + file + " (" + Marshal.GetLastWin32Error() + ")");
        try {
            foreach (int t in Types) {
                EnumResourceNames(h, (IntPtr)t, (hm, type, name, p) => {
                    object n = NameOf(name);
                    EnumResourceLanguages(hm, type, name, (hm2, type2, name2, lang, p2) => {
                        var r = new Res { Type = t, Name = n, Lang = lang };
                        if (withData) {
                            IntPtr f = FindResourceEx(hm2, type2, name2, lang);
                            uint size = SizeofResource(hm2, f);
                            r.Data = new byte[size];
                            Marshal.Copy(LockResource(LoadResource(hm2, f)), r.Data, 0, (int)size);
                        }
                        list.Add(r);
                        return true;
                    }, IntPtr.Zero);
                    return true;
                }, IntPtr.Zero);
            }
        } finally { FreeLibrary(h); }
        return list;
    }

    static int Main(string[] a) {
        if (a.Length != 3) { Console.Error.WriteLine("Uso: PatchExe <javaw.exe> <marca.exe> <salida.exe>"); return 2; }
        string src = a[0], brand = a[1], dst = a[2];
        File.Copy(src, dst, true);
        File.SetAttributes(dst, FileAttributes.Normal);

        // 1) Fuera la firma digital de Java (al cambiar el archivo dejaría de ser válida)
        using (var fs = new FileStream(dst, FileMode.Open, FileAccess.ReadWrite)) {
            IntPtr fh = fs.SafeFileHandle.DangerousGetHandle();
            uint n;
            if (ImageEnumerateCertificates(fh, 0xFF, out n, null, 0))
                for (int i = (int)n - 1; i >= 0; i--) if (!ImageRemoveCertificate(fh, (uint)i)) throw new Exception("No se pudo quitar la firma (" + Marshal.GetLastWin32Error() + ")");
        }

        // 2) Cambiar iconos y datos de versión por los de AgommMusic
        List<Res> old = Read(dst, false), add = Read(brand, true);
        if (add.Find(r => r.Type == 16) == null || add.Find(r => r.Type == 14) == null) throw new Exception(brand + " no tiene icono o versión");
        var free = new List<IntPtr>();
        IntPtr u = BeginUpdateResource(dst, false);
        if (u == IntPtr.Zero) throw new Exception("BeginUpdateResource " + Marshal.GetLastWin32Error());
        bool ok = false;
        try {
            foreach (Res r in old) if (!UpdateResource(u, (IntPtr)r.Type, PtrOf(r.Name, free), r.Lang, null, 0)) throw new Exception("borrar " + r.Type + " " + Marshal.GetLastWin32Error());
            foreach (Res r in add) if (!UpdateResource(u, (IntPtr)r.Type, PtrOf(r.Name, free), r.Lang, r.Data, (uint)r.Data.Length)) throw new Exception("poner " + r.Type + " " + Marshal.GetLastWin32Error());
            ok = true;
        } finally {
            if (!EndUpdateResource(u, !ok) && ok) throw new Exception("EndUpdateResource " + Marshal.GetLastWin32Error());
            foreach (IntPtr p in free) Marshal.FreeHGlobal(p);
        }
        var v = System.Diagnostics.FileVersionInfo.GetVersionInfo(dst);
        Console.WriteLine("OK: " + Path.GetFileName(dst) + " · " + v.FileDescription + " " + v.FileVersion + " (quitados " + old.Count + ", puestos " + add.Count + ")");
        return 0;
    }
}
