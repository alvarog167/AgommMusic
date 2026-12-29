using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;

// Sonido que va llegando por un lado y se lee por el otro: 16 kHz, 16 bits, un canal. Nada se guarda.
class Cinta : Stream {
    readonly Queue<byte[]> parts = new Queue<byte[]>(); readonly object turn = new object(); int at; protected volatile bool Closed;
    public void Put(byte[] b) { lock (turn) { if (Closed) return; parts.Enqueue(b); if (parts.Count > 1500) { parts.Dequeue(); at = 0; } Monitor.PulseAll(turn); } }
    public void Put(short[] s) { var b = new byte[s.Length * 2]; Buffer.BlockCopy(s, 0, b, 0, b.Length); Put(b); }
    public void End() { lock (turn) { Closed = true; Monitor.PulseAll(turn); } }
    public override int Read(byte[] b, int off, int n) {
        lock (turn) {
            int got = 0;
            while (got < n) {
                while (parts.Count == 0 && !Closed) Monitor.Wait(turn);
                if (parts.Count == 0) break;
                var p = parts.Peek(); int k = Math.Min(n - got, p.Length - at); Buffer.BlockCopy(p, at, b, off + got, k); at += k; got += k;
                if (at == p.Length) { parts.Dequeue(); at = 0; }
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
}

// El micrófono sin más, para los PC donde no se puede quitar el eco (Eco.cs)
sealed class Micro : Cinta {
    const int Size = 2560, Count = 8;
    IntPtr dev;

    public static Micro Open() {
        var m = new Micro(); var ready = new ManualResetEvent(false); bool ok = false;
        new Thread(() => m.Run(() => { ok = true; ready.Set(); }, ready)) { IsBackground = true, Priority = ThreadPriority.AboveNormal }.Start();
        ready.WaitOne(3000); if (!ok) { m.End(); return null; } return m;
    }

    void Run(Action started, ManualResetEvent ready) {
        var filled = new AutoResetEvent(false); var f = new Format { Tag = 1, Channels = 1, Rate = 16000, Bytes = 32000, Align = 2, Bits = 16 };
        if (waveInOpen(out dev, -1, ref f, filled.SafeWaitHandle.DangerousGetHandle(), IntPtr.Zero, 0x50000) != 0) { ready.Set(); return; }
        int head = Marshal.SizeOf(typeof(Head)); var mem = Marshal.AllocHGlobal(Count * (head + Size)); var heads = new IntPtr[Count];
        try {
            for (int i = 0; i < Count; i++) {
                heads[i] = mem + i * head; Marshal.StructureToPtr(new Head { Data = mem + Count * head + i * Size, Length = Size }, heads[i], false);
                if (waveInPrepareHeader(dev, heads[i], head) != 0 || waveInAddBuffer(dev, heads[i], head) != 0) return;
            }
            if (waveInStart(dev) != 0) return;
            for (int i = 0; !Closed;) {
                if (!filled.WaitOne(2000)) break; // dos segundos sin nada: se ha ido el micrófono
                for (Head h; ((h = (Head)Marshal.PtrToStructure(heads[i], typeof(Head))).Flags & 1) != 0; i = (i + 1) % Count) {
                    var b = new byte[h.Used]; Marshal.Copy(h.Data, b, 0, h.Used); if (b.Length > 0) { Put(b); started(); }
                    if (waveInAddBuffer(dev, heads[i], head) != 0) return;
                }
            }
        } finally { waveInReset(dev); foreach (var h in heads) if (h != IntPtr.Zero) waveInUnprepareHeader(dev, h, head); waveInClose(dev); Marshal.FreeHGlobal(mem); End(); ready.Set(); }
    }

    [StructLayout(LayoutKind.Sequential, Pack = 1)] struct Format { public short Tag, Channels; public int Rate, Bytes; public short Align, Bits, Extra; }
    [StructLayout(LayoutKind.Sequential)] struct Head { public IntPtr Data; public int Length, Used; public IntPtr User; public int Flags, Loops; public IntPtr Next, Reserved; }
    [DllImport("winmm.dll")] static extern int waveInOpen(out IntPtr d, int id, ref Format f, IntPtr call, IntPtr user, int flags);
    [DllImport("winmm.dll")] static extern int waveInPrepareHeader(IntPtr d, IntPtr h, int n);
    [DllImport("winmm.dll")] static extern int waveInUnprepareHeader(IntPtr d, IntPtr h, int n);
    [DllImport("winmm.dll")] static extern int waveInAddBuffer(IntPtr d, IntPtr h, int n);
    [DllImport("winmm.dll")] static extern int waveInStart(IntPtr d);
    [DllImport("winmm.dll")] static extern int waveInReset(IntPtr d);
    [DllImport("winmm.dll")] static extern int waveInClose(IntPtr d);
}
