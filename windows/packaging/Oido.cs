using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Speech.AudioFormat;
using System.Speech.Recognition;
using System.Speech.Synthesis;
using System.Text;

[assembly: AssemblyTitle("AgommMusic")]
[assembly: AssemblyProduct("AgommMusic")]
[assembly: AssemblyCompany("AgommMusic")]
[assembly: AssemblyDescription("AgommMusic: asistente de voz")]
[assembly: AssemblyVersion("1.0.0.0")]

// El oído y la voz del asistente: los de Windows, sin internet. La app le manda órdenes por la entrada, una por línea, y
// lee lo que ha oído por la salida. El micrófono solo se abre con LISTEN y se suelta en cuanto se acaba la frase.
// Con GUARD espera a que le llamen («Oye Melodía»): ahí el micrófono sí está abierto, pero solo se compara con ese nombre (Nombre.cs).
// Entrada: «+P playlist», «+A artista», «+S canción», «+F artista conocido», «+O orden», GRAMMAR, KEEP [archivo] (dejar ahí la frase, para que la entienda otro), LISTEN, WAV <archivo>, STOP, SAY <texto>, HUSH,
// GUARD [archivo], UNGUARD, ME <archivo> (lo que sabe de tu voz), TEACH <archivo> (aprenderla y guardarla ahí), TEACHWAV <sonido>.
// Salida: READY, NOLANG, PART <texto>, HEARD <texto>\t<otra manera>…, AUDIO <lo mismo o nada> (la frase está en el archivo de KEEP), NOTHING, NOMIC, SAID, WOKE (le han llamado, y ya está oyendo lo que siga), CALM (se han quedado callados: esperan
// el aviso), DEAF (la espera se ha cortado); al enseñarle la voz, «TALK 1», «TALK 0», «TAKE <cuántas valen> <1: esta no>» y TAUGHT.
static class Oido {
    static readonly object turn = new object();
    static StreamWriter output;
    static SpeechRecognitionEngine ear;
    static SpeechSynthesizer voice;
    static CultureInfo culture;
    static bool en, answered;

    static void Tell(string s) { lock (turn) { output.WriteLine(s.Replace('\r', ' ').Replace('\n', ' ')); output.Flush(); } }

    static void Main(string[] args) {
        output = new StreamWriter(Console.OpenStandardOutput(), new UTF8Encoding(false));
        var input = new StreamReader(Console.OpenStandardInput(), new UTF8Encoding(false));
        en = args.Length > 0 && args[0] == "en";
        var all = SpeechRecognitionEngine.InstalledRecognizers().Where(r => r.Culture.TwoLetterISOLanguageName == (en ? "en" : "es")).ToList();
        if (all.Count == 0) { Tell("NOLANG"); return; }
        var info = all.FirstOrDefault(r => r.Culture.Name == CultureInfo.CurrentCulture.Name) ?? all[0];
        culture = info.Culture;
        ear = new SpeechRecognitionEngine(info);
        ear.InitialSilenceTimeout = TimeSpan.FromSeconds(6);
        ear.EndSilenceTimeout = TimeSpan.FromSeconds(0.7);
        ear.EndSilenceTimeoutAmbiguous = TimeSpan.FromSeconds(1);
        ear.BabbleTimeout = TimeSpan.FromSeconds(8);
        enough = new System.Threading.Timer(_ => { try { ear.RecognizeAsyncStop(); } catch (InvalidOperationException) { } });
        ear.SpeechHypothesized += (s, e) => Tell("PART " + e.Result.Text);
        ear.SpeechRecognized += (s, e) => Heard(e.Result);
        ear.SpeechRecognitionRejected += (s, e) => Heard(e.Result);
        ear.RecognizeCompleted += (s, e) => {
            enough.Change(-1, -1);
            var t = tape; if (t != null) t.End();
            try { ear.SetInputToNull(); } catch (InvalidOperationException) { }
            lock (gate) if (mode == Talk) Hang();
            idle.Set();
            if (!answered) { answered = true; Tell("NOTHING"); }
        };
        var names = new Dictionary<char, List<string>> { { 'P', new List<string>() }, { 'A', new List<string>() }, { 'S', new List<string>() }, { 'F', new List<string>() }, { 'O', new List<string>() } };
        Tell("READY");
        string line;
        while ((line = input.ReadLine()) != null) {
            try {
                if (line.Length > 3 && line[0] == '+' && names.ContainsKey(line[1])) names[line[1]].Add(line.Substring(3));
                else if (line == "GRAMMAR") { Learn(names); foreach (var l in names.Values) l.Clear(); }
                else if (line == "KEEP") keep = null;
                else if (line.StartsWith("KEEP ")) keep = line.Substring(5);
                else if (line == "LISTEN") Listen(null);
                else if (line == "GUARD") Guard(null);
                else if (line.StartsWith("GUARD ")) Guard(line.Substring(6));
                else if (line == "UNGUARD") lock (gate) { if (mode != Talk) Hang(); }
                else if (line.StartsWith("ME ")) { mine = line.Substring(3); name = null; }
                else if (line.StartsWith("TEACHWAV ")) lesson = line.Substring(9);
                else if (line.StartsWith("TEACH ")) { mine = line.Substring(6); Learn(); }
                else if (line.StartsWith("WAV ")) Listen(line.Substring(4));
                else if (line == "STOP") { answered = true; ear.RecognizeAsyncCancel(); lock (gate) if (mode != Wait) Hang(); }
                else if (line.StartsWith("SAY ")) Say(line.Substring(4));
                else if (line == "HUSH") { if (voice != null) voice.SpeakAsyncCancelAll(); }
            } catch (Exception) { if (line.StartsWith("GUARD") || line.StartsWith("TEACH ")) { lock (gate) Hang(); Tell("DEAF"); } else if (line == "LISTEN" || line.StartsWith("WAV ")) { answered = true; Tell("NOMIC"); } }
        }
        lock (gate) Hang();
        try { ear.RecognizeAsyncCancel(); } catch (InvalidOperationException) { }
    }

    // ---- «Oye Melodía»
    const int Off = 0, Wait = 1, Talk = 2, Lesson = 3;
    static readonly object gate = new object();
    static readonly System.Threading.ManualResetEvent idle = new System.Threading.ManualResetEvent(true);
    static volatile int mode;
    static Stream mic; static Cinta tape;
    static Huellas print; static Nombre name; static Espera watch; static string mine, lesson;
    static readonly SpeechAudioFormatInfo Clear = new SpeechAudioFormatInfo(16000, AudioBitsPerSample.Sixteen, AudioChannel.Mono);
    static readonly bool Trace = Environment.GetEnvironmentVariable("AGOMM_VOZ_TRACE") != null;

    static BinaryReader Piece(string n) { return new BinaryReader(Assembly.GetExecutingAssembly().GetManifestResourceStream(n)); }
    static void Know() {
        if (print == null) print = new Huellas(Piece("huellas.bin"));
        if (name == null) { name = new Nombre(Piece(en ? "red-en.bin" : "red-es.bin"), Piece("mundo.bin")); try { if (mine != null && File.Exists(mine)) name.Load(mine); } catch (Exception) { } }
    }

    static void Hang() { mode = Off; var m = mic; mic = null; if (m != null) m.Dispose(); }

    // El micrófono sin la música de los altavoces o, si no se puede, tal cual. Al llamarle no se cierra: lo que se dice detrás sigue entrando
    static Stream Source(string wav) {
        if (wav != null) { var b = File.ReadAllBytes(wav); return new MemoryStream(b, 44, b.Length - 44); }
        var s = (Stream)Eco.Open() ?? Micro.Open(); if (s == null) throw new IOException(); return s;
    }

    static void Guard(string wav) {
        if (mode == Wait || mode == Lesson) return;
        Know(); Open(wav, Wait);
    }
    static void Open(string wav, int now) {
        var s = Source(wav);
        lock (gate) { Hang(); mic = s; watch = new Espera(print, name); mode = now; }
        new System.Threading.Thread(() => Pump(s)) { IsBackground = true }.Start();
    }

    static List<short[]> held; static float most; static int tail, since, hush, spoken;
    static readonly Fondo floor = new Fondo();

    static void Pump(Stream s) {
        var raw = new byte[Huellas.Block * 2];
        try {
            while (true) {
                int n = 0, k; while (n < raw.Length && (k = s.Read(raw, n, raw.Length - n)) > 0) n += k;
                if (n < raw.Length) break;
                var block = new short[Huellas.Block]; Buffer.BlockCopy(raw, 0, block, 0, n);
                lock (gate) { if (mic != s) return; if (mode == Wait) Waiting(block); else if (mode == Talk) Talking(block); else if (mode == Lesson) Taught(block); }
            }
        } catch (ObjectDisposedException) { }
        lock (gate) {
            if (mic != s) return;
            if (mode == Talk) { if (tail > 0) { tail = 0; Start(); } tape.End(); mic = null; mode = Off; return; } // se acaba con lo que haya
            Hang(); Tell("DEAF");
        }
    }

    static void Waiting(short[] block) {
        floor.Feed(Fondo.Loud(block));
        if (since > 0) { since--; watch.Hear(block); return; }
        if (!watch.Hear(block)) return;
        if (Trace) { Tell("WOKE"); Tell("TRACE " + watch.Level.ToString("0.0", CultureInfo.InvariantCulture)); since = 19; return; }
        most = watch.Level; tail = 4; hush = spoken = 0; held = new List<short[]>(); tape = new Cinta(); mode = Talk; since = 0; Tell("WOKE");
    }

    static void Talking(short[] block) {
        float db = Fondo.Loud(block); bool loud = db > Math.Max(floor.Feed(db) + 9, -55);
        if (loud) hush = 0; else hush++;
        // Salta un poco antes de que el nombre acabe: lo que se pide empieza donde más se ha parecido
        if (tail > 0) { float now = watch.Follow(block); if (now > most) { most = now; held.Clear(); } else held.Add(block); if (--tail == 0) Start(); }
        else tape.Put(block);
        if (spoken >= 0 && ++spoken == 9) { spoken = -1; if (hush >= 3) Tell("CALM"); }
    }
    static void Start() {
        foreach (var b in held) tape.Put(b);
        try { Busy(); answered = false; ear.SetInputToAudioStream(tape, Clear); Hear(); } catch (Exception) { answered = true; Hang(); Tell("NOMIC"); }
    }
    // Que acabe lo que estuviera oyendo antes de empezar otra cosa
    static void Busy() { if (idle.WaitOne(0)) return; answered = true; ear.RecognizeAsyncCancel(); idle.WaitOne(1500); }

    static void Listen(string wav) {
        if (wav == null) lock (gate) if (mode == Wait) { tape = new Cinta(); held = new List<short[]>(); tail = 0; spoken = -1; mode = Talk; Start(); return; }
        lock (gate) Hang();
        Busy(); answered = false;
        if (wav != null) ear.SetInputToWaveFile(wav); else ear.SetInputToDefaultAudioDevice();
        Hear();
    }

    // ---- Enseñarle una voz: se dice el nombre unas cuantas veces y se queda con las que se parecen entre sí
    static Frases phrases; static List<float[][]> takes, best;
    const int Needed = 4;
    static void Learn() {
        lock (gate) Hang();
        Know(); phrases = new Frases(); takes = new List<float[][]>(); best = new List<float[][]>(); Open(lesson, Lesson); lesson = null;
    }
    static void Taught(short[] block) {
        bool was = phrases.Talking; var said = phrases.Feed(block); if (phrases.Talking != was) Tell(phrases.Talking ? "TALK 1" : "TALK 0");
        var take = said == null ? null : Nombre.Learn(said, print); if (take == null) return;
        takes.Add(take);
        var group = takes.Select(t => takes.Where(o => o == t || name.Alike(t, o)).ToList()).OrderByDescending(g => g.Count).First(); if (group.Count > Needed) group = group.Skip(group.Count - Needed).ToList();
        bool more = group.Count > best.Count; best = group; Tell("TAKE " + best.Count + (more ? " 0" : " 1"));
        if (best.Count < Needed) return;
        Hang(); name.Teach(best); name.Save(mine); Tell("TAUGHT");
    }

    // Con música de fondo puede no notar que se ha acabado la frase: a los doce segundos se queda con lo que lleve
    static System.Threading.Timer enough;
    static void Hear() { idle.Reset(); ear.RecognizeAsync(RecognizeMode.Single); enough.Change(12000, -1); }

    static void Heard(RecognitionResult r) {
        if (answered || r == null) return;
        var all = r.Alternates.Select(a => a.Text).Where(t => t.Trim().Length > 0).Distinct().Take(6).ToList();
        if (keep != null && r.Audio != null && r.Audio.Duration.TotalSeconds > .3) {
            try { using (var f = File.Create(keep)) r.Audio.WriteToWaveStream(f); answered = true; Tell("AUDIO " + string.Join("\t", all)); return; } catch (IOException) { } catch (UnauthorizedAccessException) { }
        }
        if (all.Count == 0) return;
        answered = true;
        Tell("HEARD " + string.Join("\t", all));
    }

    static string keep;

    static Choices Of(IEnumerable<string> l) { return new Choices(l.Distinct(StringComparer.OrdinalIgnoreCase).ToArray()); }

    static void Add(GrammarBuilder b, float weight) { ear.LoadGrammar(new Grammar(b) { Weight = weight }); }

    static GrammarBuilder New() { return new GrammarBuilder { Culture = culture }; }

    // Tus nombres y las órdenes, para que los entienda aunque estén en otro idioma; lo demás, al dictado
    static void Learn(Dictionary<char, List<string>> names) {
        ear.UnloadAllGrammars();
        string[] put = en ? new[] { "play", "put on" } : new[] { "pon", "ponme", "reproduce", "quiero escuchar" };
        string[] list = en ? new[] { "my playlist", "the playlist", "playlist" } : new[] { "la playlist", "mi playlist", "la lista" };
        string[] by = en ? new[] { "music by", "songs by", "something by" } : new[] { "música de", "canciones de", "algo de", "a" };
        if (names['P'].Count > 0) { var b = New(); b.Append(new Choices(put)); b.Append(new Choices(list), 0, 1); b.Append(Of(names['P'])); Add(b, 1); }
        if (names['A'].Count > 0) { var b = New(); b.Append(new Choices(put)); b.Append(new Choices(by), 0, 1); b.Append(Of(names['A'])); Add(b, 1); }
        // Y artistas conocidos, aunque no los tengas: si no, los cambiaría por el que más se parezca de los tuyos
        var known = names['F'].Where(f => !names['A'].Contains(f, StringComparer.OrdinalIgnoreCase)).ToList();
        if (known.Count > 0) {
            var bare = known.Where(f => f.StartsWith("El ") || f.StartsWith("La ") || f.StartsWith("Los ") || f.StartsWith("Las ")).Select(f => f.Substring(f.IndexOf(' ') + 1)).Where(f => f.Length > 3).ToList();
            var b = New(); b.Append(new Choices(put)); b.Append(new Choices(by), 0, 1); b.Append(Of(known.Concat(bare))); Add(b, .85f);
            var him = known.Where(f => f.StartsWith("El ")).Select(f => f.Substring(3)).Where(f => f.Length > 3).ToList();
            if (!en && him.Count > 0) { b = New(); b.Append(new Choices(put)); b.Append(new Choices("al", "música del", "canciones del", "algo del")); b.Append(Of(him)); Add(b, .85f); }
        }
        if (names['S'].Count > 0) { var b = New(); b.Append(new Choices(put)); b.Append(Of(names['S'])); Add(b, .9f); }
        if (names['O'].Count > 0) { var b = New(); b.Append(Of(names['O'])); Add(b, 1); }
        var free = New(); free.Append(new Choices(put)); free.AppendDictation(); Add(free, .5f);
        ear.LoadGrammar(new DictationGrammar { Weight = .3f });
    }

    static void Say(string text) {
        if (voice == null) {
            voice = new SpeechSynthesizer();
            var v = voice.GetInstalledVoices().Where(x => x.Enabled && x.VoiceInfo.Culture.TwoLetterISOLanguageName == (en ? "en" : "es")).FirstOrDefault();
            if (v == null) { voice.Dispose(); voice = null; Tell("SAID"); return; }
            voice.SelectVoice(v.VoiceInfo.Name);
            voice.SetOutputToDefaultAudioDevice();
            voice.SpeakCompleted += (s, e) => Tell("SAID");
        }
        voice.SpeakAsyncCancelAll();
        voice.SpeakAsync(text);
    }
}
