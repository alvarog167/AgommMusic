using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;

// Reconoce «Oye Melodía» como lo hace el móvil (NameSpotter.kt y SpeechPrint.kt): lo que se oye se convierte en huellas,
// 96 números cada 80 ms que dicen qué se está diciendo, y una red pequeña mira si las diez últimas son el nombre. Todo aquí,
// sin guardar nada. El modelo de las huellas es libre: «speech_embedding» de Google (Apache 2.0), versión de openWakeWord.

// De sonido a huellas. Va por trozos y cada uno solo calcula lo nuevo: unos 4 ms de cada 80
sealed unsafe class Huellas {
    public const int Block = 1280, Size = 96;
    const int Before = 480, Window = 512, Mel = 32, Bins = 257;
    readonly float[] mel, hann = new float[Window];
    readonly List<Layer> layers = new List<Layer>();
    readonly short[] tail = new short[Before];
    readonly double[] cos = new double[Window / 2], sin = new double[Window / 2], re = new double[Window], im = new double[Window], power = new double[Bins];
    int skip;

    public Huellas(BinaryReader b) {
        mel = Floats(b, Bins * Mel);
        for (int i = 0; i < 400; i++) hann[56 + i] = (float)(.5 - .5 * Math.Cos(2 * Math.PI * i / 400));
        for (int i = 0; i < Window / 2; i++) { cos[i] = Math.Cos(2 * Math.PI * i / Window); sin[i] = -Math.Sin(2 * Math.PI * i / Window); }
        float slope = b.ReadSingle(); int n = b.ReadInt32(), wide = Mel, deep = 1;
        for (int i = 0; i < n; i++) {
            var l = b.ReadByte() == 1 ? (Layer)new Pool(b, wide, deep) : new Conv(b, wide, slope, i == n - 1);
            wide = l.Wide; deep = l.Deep; layers.Add(l);
        }
        Forget();
    }
    public static float[] Floats(BinaryReader b, int n) { var r = new float[n]; Buffer.BlockCopy(b.ReadBytes(n * 4), 0, r, 0, n * 4); return r; }

    public void Forget() { Array.Clear(tail, 0, Before); skip = 4; foreach (var l in layers) l.Forget(); }

    // 80 ms de sonido a 16 kHz. null hasta que hay bastante para la primera huella
    public float[] Hear(short[] block) {
        var s = new short[Before + Block]; Array.Copy(tail, s, Before); Array.Copy(block, 0, s, Before, Block); Array.Copy(block, Block - Before, tail, 0, Before);
        var bands = new float[8][]; float top = float.MinValue; float[] last = null;
        for (int f = 0; f < 8; f++) {
            Power(s, f * 160); var o = bands[f] = new float[Mel];
            for (int m = 0; m < Mel; m++) { double e = 0; for (int k = 0; k < Bins; k++) e += power[k] * mel[k * Mel + m]; o[m] = (float)(10 * Math.Log10(Math.Max(e, 1e-10))); top = Math.Max(top, o[m]); }
        }
        foreach (var o in bands) {
            for (int m = 0; m < Mel; m++) o[m] = Math.Max(o[m], top - 80) / 10 + 2;
            if (skip > 0) { skip--; continue; }
            var x = o; foreach (var l in layers) { x = l.Feed(x); if (x == null) break; }
            if (x != null) last = (float[])x.Clone();
        }
        return last;
    }

    void Power(short[] s, int at) {
        for (int i = 0, j = 0; i < Window; i++) {
            re[j] = s[at + i] * hann[i]; im[j] = 0;
            int bit = Window >> 1; for (; (j & bit) != 0; bit >>= 1) j ^= bit; j |= bit;
        }
        for (int len = 2; len <= Window; len <<= 1) for (int i = 0, half = len / 2, step = Window / len; i < Window; i += len) for (int k = 0; k < half; k++) {
            int a = i + k, b = a + half; double c = cos[k * step], d = sin[k * step], x = re[b] * c - im[b] * d, y = re[b] * d + im[b] * c;
            re[b] = re[a] - x; im[b] = im[a] - y; re[a] += x; im[a] += y;
        }
        for (int k = 0; k < Bins; k++) power[k] = re[k] * re[k] + im[k] * im[k];
    }

    // Una capa recibe filas de una en una y da las suyas cuando tiene bastantes
    abstract class Layer { public int Wide, Deep; public abstract float[] Feed(float[] row); public abstract void Forget(); }

    sealed class Conv : Layer {
        readonly int tall, broad, from; readonly float[] w, bias; readonly float slope; readonly bool raw; readonly float[][] seen; readonly float[] res; int have;
        public Conv(BinaryReader b, int wide, float slope, bool raw) {
            Deep = b.ReadInt32(); tall = b.ReadInt32(); broad = b.ReadInt32(); from = b.ReadInt32(); Wide = wide;
            w = Floats(b, Deep * tall * broad * from); bias = Floats(b, Deep); this.slope = slope; this.raw = raw;
            seen = new float[tall][]; for (int i = 0; i < tall; i++) seen[i] = new float[(wide + broad - 1) * from]; res = new float[wide * Deep];
        }
        public override void Forget() { have = 0; }
        public override float[] Feed(float[] row) {
            var old = seen[0]; Array.Copy(seen, 1, seen, 0, tall - 1); seen[tall - 1] = old;
            Buffer.BlockCopy(row, 0, old, broad / 2 * from * 4, Wide * from * 4); // los lados se quedan a cero
            if (have < tall) have++; if (have < tall) return null;
            int n = broad * from;
            fixed (float* k0 = w, o = res) for (int t = 0; t < tall; t++) fixed (float* x0 = seen[t]) for (int f = 0; f < Wide; f++) for (int c = 0; c < Deep; c++) {
                float* a = x0 + f * from, k = k0 + (c * tall + t) * n; float s0 = 0, s1 = 0, s2 = 0, s3 = 0; int i = 0;
                for (; i + 3 < n; i += 4) { s0 += a[i] * k[i]; s1 += a[i + 1] * k[i + 1]; s2 += a[i + 2] * k[i + 2]; s3 += a[i + 3] * k[i + 3]; }
                for (; i < n; i++) s0 += a[i] * k[i];
                float v = s0 + s1 + s2 + s3; if (t == 0) o[f * Deep + c] = v; else o[f * Deep + c] += v;
            }
            for (int i = 0; i < res.Length; i++) { float v = res[i] + bias[i % Deep]; res[i] = raw || v > 0 ? v : Math.Max(v * slope, -.4f); }
            return res;
        }
    }

    sealed class Pool : Layer {
        readonly int tall, broad; readonly float[] res; int have;
        public Pool(BinaryReader b, int wide, int deep) { tall = b.ReadInt32(); broad = b.ReadInt32(); Wide = wide / broad; Deep = deep; res = new float[Wide * deep]; }
        public override void Forget() { have = 0; }
        public override float[] Feed(float[] row) {
            if (have == 0) for (int i = 0; i < res.Length; i++) res[i] = float.MinValue;
            for (int f = 0; f < Wide * broad; f++) for (int c = 0; c < Deep; c++) { int i = f / broad * Deep + c; float v = row[f * Deep + c]; if (v > res[i]) res[i] = v; }
            if (++have < tall) return null; have = 0; return res;
        }
    }
}

// Lo que se sabe de cómo suena el nombre, dicho por cualquiera y, si se le ha enseñado, por quien le habla
sealed class Nombre {
    public const int Width = 10, Keep = Width + 2;
    const int Size = Huellas.Size, N = Width * Size;
    const float Same = .45f;
    static readonly float[] Trust = { .3f, .6f, 1 }; // cuánto cuenta conocer la voz: más cuanto peor le sale a la red

    // La red: ha oído ese nombre a muchas voces, y muchas otras cosas que no lo son
    readonly int hid; readonly float[] mean, spread, look, basis, outs; readonly float last;
    // Cuánto tiene que dar sin conocer la voz y, conociéndola, con cada Trust
    readonly float anyone; readonly float[] known;
    // Cómo suena todo lo demás
    readonly float[] wUsual, wFrom, wTo, wTurn; readonly float[][] wLag;
    float[] weights; int trust;
    public bool Knows { get { return weights != null; } }

    public Nombre(BinaryReader b, BinaryReader world) {
        hid = b.ReadInt32(); mean = Huellas.Floats(b, Size); spread = Huellas.Floats(b, Size); look = Shorts(b, hid * N); basis = Huellas.Floats(b, hid); outs = Huellas.Floats(b, hid); last = b.ReadSingle();
        anyone = b.ReadSingle(); known = Huellas.Floats(b, 3);
        world.ReadInt32(); wUsual = Huellas.Floats(world, Size); wFrom = Huellas.Floats(world, Size); wTo = Huellas.Floats(world, Size); wTurn = Shorts(world, Size * Size);
        wLag = new float[Width][]; for (int i = 0; i < Width; i++) wLag[i] = Shorts(world, Size * Size);
    }
    static float[] Shorts(BinaryReader b, int n) { float s = b.ReadSingle(); var r = new float[n]; for (int i = 0; i < n; i++) r[i] = b.ReadInt16() * s; return r; }

    float Plain(IList<float[]> p, int at) {
        var x = new float[N]; for (int i = 0; i < Width; i++) for (int k = 0; k < Size; k++) x[i * Size + k] = (p[at + i][k] - mean[k]) / spread[k];
        float v = last; for (int o = 0; o < hid; o++) { float s = basis[o]; for (int k = 0, j = o * N; k < N; k++) s += look[j + k] * x[k]; if (s > 0) v += outs[o] * s; }
        return v;
    }

    // Lo que se parecen al nombre diez huellas desde [at]: más de cero, lo es. Conocer la voz solo suma: lo que valía sin ella sigue valiendo
    public float Score(IList<float[]> p, int at = 0) {
        float v = Plain(p, at), sure = v - anyone; if (weights == null) return sure;
        float s = -weights[N]; for (int i = 0; i < Width; i++) for (int k = 0; k < Size; k++) s += weights[i * Size + k] * p[at + i][k];
        return Math.Max(sure, v + Trust[trust] * s - known[trust]);
    }

    // ---- Enseñarle una voz

    // De una frase grabada, las huellas del nombre: las que acaban cuando se deja de hablar. null si no se ha oído bien
    public static float[][] Learn(List<short[]> blocks, Huellas print) {
        print.Forget(); var seen = new List<float[]>(); foreach (var b in blocks) { var p = print.Hear(b); if (p != null) seen.Add(p); }
        int skipped = blocks.Count - seen.Count; if (seen.Count < 5) return null;
        var loud = new float[blocks.Count * 8]; for (int i = 0; i < loud.Length; i++) { double e = 0; for (int k = i % 8 * 160; k < (i % 8 + 1) * 160; k++) e += (double)blocks[i / 8][k] * blocks[i / 8][k]; loud[i] = (float)(10 * Math.Log10(e / 160 + 1)); }
        float top = loud.Max(), quiet = loud.OrderBy(v => v).ElementAt(loud.Length / 10); if (top - quiet < 10) return null;
        int end = Array.FindLastIndex(loud, v => v > Math.Max(top - 24, quiet + 6)), at = (end + 8) / 8 - 1 - skipped;
        var r = new float[Keep][]; for (int i = 0; i < Keep; i++) r[i] = seen[Math.Max(0, Math.Min(seen.Count - 1, at - Width + 1 + i))]; return r;
    }

    // Si dos grabaciones son lo mismo
    public bool Alike(float[][] a, float[][] b) {
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) {
            double ab = 0, aa = 0, bb = 0; for (int n = 0; n < Width; n++) for (int k = 0; k < Size; k++) { double x = a[i + n][k] - wUsual[k], y = b[j + n][k] - wUsual[k]; ab += x * y; aa += x * x; bb += y * y; }
            if (ab / (Math.Sqrt(aa * bb) + 1e-6) > Same) return true;
        }
        return false;
    }

    // Con las grabaciones, en qué hay que fijarse para distinguir esa voz
    public void Teach(List<float[][]> takes) {
        var goal = new double[N];
        foreach (var t in takes) for (int late = 0; late < 3; late++) for (int i = 0; i < Width; i++) { // cómo sonará con música detrás, de media
            var x = t[late + i]; for (int k = 0; k < Size; k++) { double v = wTo[k]; for (int j = 0; j < Size; j++) v += (x[j] - wFrom[j]) * wTurn[j * Size + k]; goal[i * Size + k] += (v - wUsual[k]) / (takes.Count * 3); }
        }
        var m = new double[N][]; double trace = 0; for (int r = 0; r < N; r++) { m[r] = new double[r + 1]; for (int q = 0; q <= r; q++) m[r][q] = wLag[r / Size - q / Size][q % Size * Size + r % Size]; trace += m[r][r]; }
        var plain = m.Select(r => (double[])r.Clone()).ToArray(); for (int i = 0; i < N; i++) m[i][i] += .5 * trace / N;
        var w = Solve(m, goal); double spreads = 0; for (int r = 0; r < N; r++) { for (int q = 0; q < r; q++) spreads += 2 * w[r] * w[q] * plain[r][q]; spreads += w[r] * w[r] * plain[r][r]; }
        double sd = Math.Sqrt(spreads), zero = 0; for (int i = 0; i < N; i++) zero += w[i] / sd * wUsual[i % Size];
        var all = new float[N + 1]; for (int i = 0; i < N; i++) all[i] = (float)(w[i] / sd); all[N] = (float)zero; Use(all, takes);
    }

    void Use(float[] w, List<float[][]> takes) {
        var clear = takes.Select(t => Enumerable.Range(0, 3).Max(late => Plain(t, late))).OrderBy(v => v).ToArray();
        float usual = (clear[(clear.Length - 1) / 2] + clear[clear.Length / 2]) / 2;
        trust = usual > 4 ? 0 : usual > 2 ? 1 : 2; weights = w; this.takes = takes;
    }
    List<float[][]> takes;

    // Solo números, no el sonido
    public void Save(string path) {
        using (var b = new BinaryWriter(File.Create(path))) { b.Write(1); foreach (var v in weights) b.Write(v); b.Write(takes.Count); foreach (var t in takes) foreach (var p in t) foreach (var v in p) b.Write(v); }
    }
    public void Load(string path) {
        using (var b = new BinaryReader(File.OpenRead(path))) {
            if (b.ReadInt32() != 1) return; var w = Huellas.Floats(b, N + 1); var l = new List<float[][]>(); int n = b.ReadInt32(); if (n < 1 || n > 20) return;
            for (int i = 0; i < n; i++) l.Add(Enumerable.Range(0, Keep).Select(_ => Huellas.Floats(b, Size)).ToArray()); Use(w, l);
        }
    }

    static double[] Solve(double[][] m, double[] y) { // Cholesky. Gasta la matriz
        int n = y.Length;
        for (int i = 0; i < n; i++) { var a = m[i]; for (int j = 0; j <= i; j++) { var b = m[j]; double s = a[j]; for (int k = 0; k < j; k++) s -= a[k] * b[k]; a[j] = i == j ? Math.Sqrt(s) : s / b[j]; } }
        var x = (double[])y.Clone();
        for (int i = 0; i < n; i++) { var a = m[i]; double s = x[i]; for (int k = 0; k < i; k++) s -= a[k] * x[k]; x[i] = s / a[i]; }
        for (int i = n - 1; i >= 0; i--) { x[i] /= m[i][i]; var a = m[i]; double v = x[i]; for (int k = 0; k < i; k++) x[k] -= a[k] * v; }
        return x;
    }
}

// Lo que hay siempre de fondo: lo más bajo que se ha oído en los últimos segundos
sealed class Fondo {
    readonly Queue<float> last = new Queue<float>();
    public static float Loud(short[] b) { double e = 0; foreach (var s in b) e += (double)s * s; return (float)(10 * Math.Log10(e / b.Length / 1.0737e9 + 1e-10)); }
    public float Feed(float db) { if (db > -90) { last.Enqueue(db); if (last.Count > 40) last.Dequeue(); } return last.Count == 0 ? db : last.Min(); }
}

// Qué hacer con cada trozo: en silencio, nada; si se oye algo, mirar si es el nombre
sealed class Espera {
    const int Quiet = 12;
    readonly Huellas print; readonly Nombre name; readonly Fondo floor = new Fondo();
    readonly Queue<short[]> before = new Queue<short[]>(); readonly List<float[]> prints = new List<float[]>(); int quiet = Quiet;
    public float Level;
    public Espera(Huellas print, Nombre name) { this.print = print; this.name = name; print.Forget(); }

    public bool Hear(short[] block) {
        float db = Fondo.Loud(block); quiet = db > floor.Feed(db) + 5 ? 0 : quiet + 1;
        if (quiet >= Quiet) { before.Enqueue((short[])block.Clone()); if (before.Count > Quiet) before.Dequeue(); Level = -99; return false; }
        // Vuelve a haber algo: primero lo que acaba de pasar, para no perder el principio
        if (before.Count > 0) { print.Forget(); prints.Clear(); foreach (var b in before) Next(b); before.Clear(); }
        Next(block); return Look() > 0;
    }
    // Ya lo ha oído: cuánto se parece todavía con un trozo más. Donde más, ahí acaba el nombre
    public float Follow(short[] block) { Next(block); return Look(); }
    float Look() { return Level = prints.Count == 0 ? -99 : name.Score(Enumerable.Repeat(prints[0], Nombre.Width - prints.Count).Concat(prints).ToList()); }
    void Next(short[] block) { var p = print.Hear(block); if (p == null) return; prints.Add(p); if (prints.Count > Nombre.Width) prints.RemoveAt(0); }
}

// Separa lo que se dice de los silencios, para enseñarle el nombre
sealed class Frases {
    const int Before = 12, After = 7, Shortest = 4, Longest = 50;
    public bool Talking; List<short[]> blocks = new List<short[]>(); readonly Fondo floor = new Fondo(); int quiet, from;
    public List<short[]> Feed(short[] block) {
        float db = Fondo.Loud(block); blocks.Add((short[])block.Clone()); bool loud = db > Math.Max(floor.Feed(db) + 9, -55);
        if (!Talking) { if (loud) { Talking = true; quiet = 0; from = blocks.Count; } else while (blocks.Count > Before) blocks.RemoveAt(0); return null; }
        quiet = loud ? 0 : quiet + 1; if (quiet < After && blocks.Count < Longest) return null;
        Talking = false; var all = blocks; blocks = new List<short[]>(); return all.Count < Longest && all.Count - After - from >= Shortest ? all : null;
    }
}
