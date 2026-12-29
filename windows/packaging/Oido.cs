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
// Con GUARD espera a que le llamen («Oye Melodía»): ahí el micrófono sí está abierto, pero solo se compara con ese nombre.
// Entrada: «+P playlist», «+A artista», «+S canción», «+O orden», GRAMMAR, LISTEN, WAV <archivo>, STOP, SAY <texto>, HUSH,
// GUARD [archivo], UNGUARD, TAIL (lo que se ha dicho detrás del nombre).
// Salida: READY, NOLANG, PART <texto>, HEARD <texto>\t<otra manera>…, NOTHING, NOMIC, SAID, WOKE, «WOKE +» (ya ha dicho algo más), DEAF (la espera se ha cortado).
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
            try { ear.SetInputToNull(); } catch (InvalidOperationException) { }
            if (!guarding) Hang();
            if (!answered) { answered = true; Tell("NOTHING"); }
        };
        var names = new Dictionary<char, List<string>> { { 'P', new List<string>() }, { 'A', new List<string>() }, { 'S', new List<string>() }, { 'O', new List<string>() } };
        Tell("READY");
        string line;
        while ((line = input.ReadLine()) != null) {
            try {
                if (line.Length > 3 && line[0] == '+' && names.ContainsKey(line[1])) names[line[1]].Add(line.Substring(3));
                else if (line == "GRAMMAR") { Learn(names); foreach (var l in names.Values) l.Clear(); }
                else if (line == "LISTEN") Listen(null);
                else if (line == "TAIL") { if (rest == null) Listen(null); else { rest.Position = 0; Unguard(); answered = false; ear.SetInputToWaveStream(rest); Hear(); } }
                else if (line == "GUARD") Guard(null);
                else if (line.StartsWith("GUARD ")) Guard(line.Substring(6));
                else if (line == "UNGUARD") { Unguard(); Hang(); }
                else if (line.StartsWith("WAV ")) Listen(line.Substring(4));
                else if (line == "STOP") { answered = true; ear.RecognizeAsyncCancel(); if (!guarding) Hang(); }
                else if (line.StartsWith("SAY ")) Say(line.Substring(4));
                else if (line == "HUSH") { if (voice != null) voice.SpeakAsyncCancelAll(); }
            } catch (Exception) { if (line.StartsWith("GUARD")) { guarding = false; Tell("DEAF"); } else if (line == "LISTEN" || line == "TAIL" || line.StartsWith("WAV ")) { answered = true; Tell("NOMIC"); } }
        }
        Hang();
        try { ear.RecognizeAsyncCancel(); } catch (InvalidOperationException) { }
    }

    // ---- «Oye Melodía»
    static SpeechRecognitionEngine guard;
    static MemoryStream rest;
    static volatile bool guarding;
    static readonly string[] Calls = { "oye melodía", "hey melodía" }, CallsEn = { "hey melody" };

    static void Guard(string wav) {
        if (guarding) return;
        if (guard == null) {
            guard = new SpeechRecognitionEngine(ear.RecognizerInfo);
            guard.EndSilenceTimeout = TimeSpan.FromSeconds(0.4);
            guard.EndSilenceTimeoutAmbiguous = TimeSpan.FromSeconds(0.7);
            var name = New(); name.Append(new Choices(en ? CallsEn : Calls));
            guard.LoadGrammar(new Grammar(name) { Name = "name", Weight = 1 });
            var more = New(); more.Append(new Choices(en ? CallsEn : Calls)); more.AppendDictation();
            guard.LoadGrammar(new Grammar(more) { Name = "more", Weight = 1 });
            // Para que lo demás que se hable se parezca a otra cosa
            guard.LoadGrammar(new DictationGrammar { Name = "other", Weight = 1 });
            guard.SpeechRecognized += (s, e) => Called(e.Result);
            guard.RecognizeCompleted += (s, e) => {
                bool cut = guarding; guarding = false;
                try { guard.SetInputToNull(); } catch (InvalidOperationException) { }
                if (cut) { Hang(); Tell("DEAF"); }
            };
        }
        if (wav != null) guard.SetInputToWaveFile(wav);
        else if ((mic = mic ?? Eco.Open()) != null) guard.SetInputToAudioStream(mic, Clear); else guard.SetInputToDefaultAudioDevice();
        guarding = true;
        guard.RecognizeAsync(RecognizeMode.Multiple);
    }

    static void Unguard() {
        if (!guarding) return;
        guarding = false;
        guard.RecognizeAsyncCancel();
    }

    // El micrófono sin la música de los altavoces. Al llamarle no se cierra: lo que se dice detrás sigue entrando por él
    static Eco mic;
    static readonly SpeechAudioFormatInfo Clear = new SpeechAudioFormatInfo(16000, AudioBitsPerSample.Sixteen, AudioChannel.Mono);
    static void Hang() { var m = mic; mic = null; if (m != null) m.Dispose(); }

    static void Called(RecognitionResult r) {
        if (!guarding || r == null || r.Words.Count < 2) return;
        float sure = Math.Min(r.Words[1].Confidence, r.Confidence);
        if (Trace) Tell("TRACE " + r.Grammar.Name + " " + r.Confidence.ToString("0.00", CultureInfo.InvariantCulture) + " " + r.Words[0].Confidence.ToString("0.00", CultureInfo.InvariantCulture) + " " + r.Words[1].Confidence.ToString("0.00", CultureInfo.InvariantCulture) + " " + r.Text);
        if (r.Grammar.Name == "other" || sure < Sure) return;
        rest = null;
        if (r.Words.Count > 2 && r.Audio != null) try { rest = new MemoryStream(); r.GetAudioForWordRange(r.Words[2], r.Words[r.Words.Count - 1]).WriteToWaveStream(rest); } catch (Exception) { rest = null; }
        if (!Trace) Unguard();
        Tell(rest == null ? "WOKE" : "WOKE +");
    }
    const float Sure = 0.6f;
    static readonly bool Trace = Environment.GetEnvironmentVariable("AGOMM_VOZ_TRACE") != null;

    static void Listen(string wav) {
        Unguard();
        answered = false;
        if (wav != null) ear.SetInputToWaveFile(wav); else if (mic != null) ear.SetInputToAudioStream(mic, Clear); else ear.SetInputToDefaultAudioDevice();
        Hear();
    }

    // Con música de fondo puede no notar que se ha acabado la frase: a los doce segundos se queda con lo que lleve
    static System.Threading.Timer enough;
    static void Hear() { ear.RecognizeAsync(RecognizeMode.Single); enough.Change(12000, -1); }

    static void Heard(RecognitionResult r) {
        if (answered || r == null) return;
        var all = r.Alternates.Select(a => a.Text).Where(t => t.Trim().Length > 0).Distinct().Take(6).ToList();
        if (all.Count == 0) return;
        answered = true;
        Tell("HEARD " + string.Join("\t", all));
    }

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
