using System;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;

// El micrófono sin lo que sale por los altavoces: el cancelador de eco que trae Windows (CWMAudioAEC). Así se puede decir
// «Oye Melodía» con la música puesta. Da voz a 16 kHz, 16 bits y un canal; nada se guarda.
sealed class Eco : Stream {
    const int Rate = 16000;
    readonly byte[] ring = new byte[Rate * 2 * 4]; // cuatro segundos
    readonly object turn = new object();
    int at, have;
    volatile bool closed;

    // Abre el micrófono. null si este PC no puede: entonces se usa el micrófono sin más
    public static Eco Open() {
        var e = new Eco(); var ready = new ManualResetEvent(false); Exception bad = null;
        var t = new Thread(() => {
            IMediaObject dmo = null;
            try {
                dmo = New(true);
                var buffer = new Bytes(Rate * 2 / 10); var data = new OutputBuffer[1];
                int quiet = 0;
                while (!e.closed) {
                    bool more = true, any = false;
                    while (more && !e.closed) {
                        buffer.Used = 0; data[0].Buffer = buffer; data[0].Status = 0; int st;
                        int hr = dmo.ProcessOutput(0, 1, data, out st);
                        if (hr < 0) Marshal.ThrowExceptionForHR(hr);
                        if (hr == 0 && buffer.Used > 0) { any = true; e.Put(buffer.Data, buffer.Used); ready.Set(); }
                        more = (data[0].Status & Incomplete) != 0;
                    }
                    quiet = any ? 0 : quiet + 1;
                    if (quiet > 250) break; // más de dos segundos sin nada: se ha ido el micrófono
                    Thread.Sleep(10);
                }
            } catch (Exception x) { bad = x; }
            finally { if (dmo != null) { try { dmo.FreeStreamingResources(); } catch (Exception) { } Marshal.ReleaseComObject(dmo); } e.End(); ready.Set(); }
        }) { IsBackground = true, Priority = ThreadPriority.AboveNormal };
        t.SetApartmentState(ApartmentState.MTA); t.Start();
        if (!ready.WaitOne(3000) || bad != null || e.closed) { e.End(); return null; }
        return e;
    }

    void Put(byte[] b, int n) {
        lock (turn) {
            if (n > ring.Length - have) { int drop = n - (ring.Length - have); at = (at + drop) % ring.Length; have -= drop; } // nadie lee: se pierde lo viejo
            for (int i = 0, p = (at + have) % ring.Length; i < n; i++, p = p + 1 == ring.Length ? 0 : p + 1) ring[p] = b[i];
            have += n; Monitor.PulseAll(turn);
        }
    }
    void End() { lock (turn) { closed = true; Monitor.PulseAll(turn); } }

    public override int Read(byte[] b, int off, int n) {
        lock (turn) {
            int got = 0;
            while (got < n) {
                while (have == 0 && !closed) Monitor.Wait(turn);
                if (have == 0) break;
                int k = Math.Min(Math.Min(n - got, have), ring.Length - at);
                Buffer.BlockCopy(ring, at, b, off + got, k); at = (at + k) % ring.Length; have -= k; got += k;
            }
            return got;
        }
    }
    protected override void Dispose(bool d) { End(); base.Dispose(d); }
    public override bool CanRead { get { return true; } }
    public override bool CanSeek { get { return false; } }
    public override bool CanWrite { get { return false; } }
    public override long Length { get { return -1; } }
    public override long Position { get { return 0; } set { } }
    public override long Seek(long o, SeekOrigin w) { return 0; }
    public override void SetLength(long v) { }
    public override void Flush() { }
    public override void Write(byte[] b, int o, int n) { }

    // Lo mismo con dos sonidos ya grabados (el micrófono y lo que sonaba), para las pruebas
    public static byte[] Clean(byte[] mic, byte[] music) {
        var dmo = New(false); var res = new MemoryStream(); int step = Rate * 2 / 100; var data = new OutputBuffer[1]; var buffer = new Bytes(Rate * 2);
        for (int i = 0; i + step <= mic.Length; i += step) {
            long time = i / step * 100000L;
            for (int k = 0; k < 2; k++) {
                var b = new Bytes(step); Buffer.BlockCopy(k == 0 ? mic : music, i, b.Data, 0, step); b.Used = step;
                Marshal.ThrowExceptionForHR(dmo.ProcessInput(k, b, 2, time, 100000));
            }
            do {
                buffer.Used = 0; data[0].Buffer = buffer; data[0].Status = 0; int st;
                Marshal.ThrowExceptionForHR(dmo.ProcessOutput(0, 1, data, out st)); res.Write(buffer.Data, 0, buffer.Used);
            } while ((data[0].Status & Incomplete) != 0);
        }
        return res.ToArray();
    }

    static IMediaObject New(bool live) {
        var o = Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("745057c7-f353-4f2d-a7ee-58434477730e")));
        var p = (IPropertyStore)o; var d = (IMediaObject)o;
        Set(p, 2, 3, 0);                   // un micrófono, con cancelador de eco
        Set(p, 3, 11, live ? -1 : 0);      // que abra él el micrófono y escuche los altavoces
        if (live) { int which = Devices(); if (which != -1) Set(p, 4, 3, which); }
        // Ajustado midiendo cuántas veces se reconoce el nombre con música: lo que limpia de más estropea la voz
        Set(p, 5, 11, -1);
        Set(p, 7, 3, 512);                 // hasta medio segundo de eco
        Set(p, 8, 3, 0); Set(p, 10, 3, 0); // sin quitar ruido ni restos
        Set(p, 12, 11, 0); Set(p, 13, 11, 0); // sin cortar lo flojo ni rellenar con ruido
        var f = new WaveFormat { Tag = 1, Channels = 1, Rate = Rate, Bytes = Rate * 2, Align = 2, Bits = 16 };
        IntPtr mem = Marshal.AllocCoTaskMem(18);
        try {
            Marshal.StructureToPtr(f, mem, false);
            var t = new MediaType { Major = new Guid("73647561-0000-0010-8000-00AA00389B71"), Sub = new Guid("00000001-0000-0010-8000-00AA00389B71"), Fixed = 1, Sample = 2, Format = new Guid("05589f81-c356-11ce-bf01-00aa0055595a"), Size = 18, Data = mem };
            if (!live) for (int k = 0; k < 2; k++) Marshal.ThrowExceptionForHR(d.SetInputType(k, ref t, 0));
            Marshal.ThrowExceptionForHR(d.SetOutputType(0, ref t, 0));
        } finally { Marshal.FreeCoTaskMem(mem); }
        Marshal.ThrowExceptionForHR(d.AllocateStreamingResources());
        return d;
    }
    static void Set(IPropertyStore p, int id, ushort type, int value) {
        var k = new Key { Group = new Guid("6f52c567-0360-4bd2-9617-ccbf1421c939"), Id = id }; var v = new Value { Type = type, Number = value };
        Marshal.ThrowExceptionForHR(p.SetValue(ref k, ref v));
    }

    // Los de siempre (no «los de llamadas»: con esos Windows baja el volumen de la música creyendo que hablas por teléfono)
    static int Devices() {
        var all = (IMMDeviceEnumerator)Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")));
        try { int mic = Index(all, 1), out_ = Index(all, 0); return mic < 0 || out_ < 0 ? -1 : out_ << 16 | mic; }
        catch (COMException) { return -1; } finally { Marshal.ReleaseComObject(all); }
    }
    static int Index(IMMDeviceEnumerator all, int flow) {
        IMMDevice d; string id, x; IMMDeviceCollection l; int n;
        if (all.GetDefaultAudioEndpoint(flow, 0, out d) < 0) return -1;
        d.GetId(out id); all.EnumAudioEndpoints(flow, 1, out l); l.GetCount(out n);
        for (int i = 0; i < n; i++) { l.Item(i, out d); d.GetId(out x); if (x == id) return i; }
        return -1;
    }
    // Qué usaría, sin abrir nada (para las pruebas)
    public static string Which() { int d = Devices(); return d == -1 ? "ninguno" : "micrófono " + (d & 0xffff) + ", altavoces " + (d >> 16); }

    [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IMMDeviceEnumerator {
        [PreserveSig] int EnumAudioEndpoints(int flow, int state, out IMMDeviceCollection l); [PreserveSig] int GetDefaultAudioEndpoint(int flow, int role, out IMMDevice d);
    }
    [ComImport, Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IMMDeviceCollection { [PreserveSig] int GetCount(out int n); [PreserveSig] int Item(int i, out IMMDevice d); }
    [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IMMDevice {
        [PreserveSig] int Activate(ref Guid i, int c, IntPtr p, out IntPtr o); [PreserveSig] int OpenPropertyStore(int a, out IntPtr p); [PreserveSig] int GetId([MarshalAs(UnmanagedType.LPWStr)] out string id);
    }

    const int Incomplete = 0x01000000;
    [StructLayout(LayoutKind.Sequential)] struct Key { public Guid Group; public int Id; }
    [StructLayout(LayoutKind.Sequential)] struct Value { public ushort Type, A, B, C; public int Number, D; public IntPtr E; }
    [StructLayout(LayoutKind.Sequential, Pack = 1)] struct WaveFormat { public short Tag, Channels; public int Rate, Bytes; public short Align, Bits, Extra; }
    [StructLayout(LayoutKind.Sequential)] struct MediaType { public Guid Major, Sub; public int Fixed, Temporal, Sample; public Guid Format; public IntPtr Unk; public int Size; public IntPtr Data; }
    [StructLayout(LayoutKind.Sequential)] struct OutputBuffer { [MarshalAs(UnmanagedType.Interface)] public IMediaBuffer Buffer; public int Status; public long Time, Length; }

    [ComImport, Guid("886d8eeb-8cf2-4446-8d02-cdba1dbdcf99"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IPropertyStore {
        [PreserveSig] int GetCount(out int n); [PreserveSig] int GetAt(int i, out Key k); [PreserveSig] int GetValue(ref Key k, out Value v);
        [PreserveSig] int SetValue(ref Key k, ref Value v); [PreserveSig] int Commit();
    }
    [ComImport, Guid("59eff8b9-938c-4a26-82f2-95cb84cdc837"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IMediaBuffer {
        [PreserveSig] int SetLength(int n); [PreserveSig] int GetMaxLength(out int n); [PreserveSig] int GetBufferAndLength(IntPtr buffer, IntPtr length);
    }
    [ComImport, Guid("d8ad0f58-5494-4102-97c5-ec798e59bcf4"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IMediaObject {
        [PreserveSig] int GetStreamCount(out int i, out int o); [PreserveSig] int GetInputStreamInfo(int i, out int f); [PreserveSig] int GetOutputStreamInfo(int i, out int f);
        [PreserveSig] int GetInputType(int i, int t, IntPtr m); [PreserveSig] int GetOutputType(int i, int t, IntPtr m);
        [PreserveSig] int SetInputType(int i, ref MediaType m, int f); [PreserveSig] int SetOutputType(int i, ref MediaType m, int f);
        [PreserveSig] int GetInputCurrentType(int i, IntPtr m); [PreserveSig] int GetOutputCurrentType(int i, IntPtr m);
        [PreserveSig] int GetInputSizeInfo(int i, out int s, out int l, out int a); [PreserveSig] int GetOutputSizeInfo(int i, out int s, out int a);
        [PreserveSig] int GetInputMaxLatency(int i, out long t); [PreserveSig] int SetInputMaxLatency(int i, long t);
        [PreserveSig] int Flush(); [PreserveSig] int Discontinuity(int i); [PreserveSig] int AllocateStreamingResources(); [PreserveSig] int FreeStreamingResources();
        [PreserveSig] int GetInputStatus(int i, out int f); [PreserveSig] int ProcessInput(int i, IMediaBuffer b, int f, long time, long length);
        [PreserveSig] int ProcessOutput(int f, int n, [In, Out, MarshalAs(UnmanagedType.LPArray, SizeParamIndex = 1)] OutputBuffer[] b, out int status); [PreserveSig] int Lock(int l);
    }
    // Memoria fija, que el cancelador escribe directamente
    sealed class Bytes : IMediaBuffer {
        public readonly byte[] Data; public int Used; readonly GCHandle pin;
        public Bytes(int n) { Data = new byte[n]; pin = GCHandle.Alloc(Data, GCHandleType.Pinned); }
        ~Bytes() { pin.Free(); }
        public int SetLength(int n) { if (n > Data.Length) return unchecked((int)0x80070057); Used = n; return 0; }
        public int GetMaxLength(out int n) { n = Data.Length; return 0; }
        public int GetBufferAndLength(IntPtr b, IntPtr l) { if (b != IntPtr.Zero) Marshal.WriteIntPtr(b, pin.AddrOfPinnedObject()); if (l != IntPtr.Zero) Marshal.WriteInt32(l, Used); return 0; }
    }
}
