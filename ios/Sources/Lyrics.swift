import SwiftUI

// MARK: - Letras (LyricsPlus por palabras, LRCLIB por líneas y YouTube Music de reserva)

/// Una palabra o un trozo («cu», «ri», «dad »), con el espacio de detrás si lo lleva.
struct LyricWord: Hashable, Codable {
    let start: Double
    let end: Double
    let text: String
}

struct LyricLine: Hashable, Identifiable, Codable {
    let id: Int
    let time: Double
    let text: String
    var words: [LyricWord] = []
    /// Los coros, que se cantan a la vez.
    var backing: [LyricWord] = []
    /// La segunda voz.
    var duet = false
    /// La traducción, cuando se pide.
    var alt: String?
}

struct Lyrics: Codable {
    var synced: [LyricLine]
    var plain: String
    /// Trae el tiempo de cada palabra; si no, cada línea se enciende entera.
    var byWord: Bool { synced.contains { !$0.words.isEmpty } }

    func index(at t: Double) -> Int {
        var r = -1
        for (i, l) in synced.enumerated() { if l.time <= t { r = i } else { break } }
        return r
    }
}

enum LyricsAPI {
    struct Candidate {
        let duration: Double
        let synced: [LyricLine]
        let plain: String
    }

    private struct Saved: Codable {
        let at: Date
        let lyrics: Lyrics?
    }

    actor Store {
        private var items: [String: Lyrics] = [:]
        private var running: [String: Task<Lyrics?, Never>] = [:]
        func get(_ k: String) -> Lyrics? { items[k] }
        func set(_ k: String, _ v: Lyrics) { items[k] = v }
        /// La pantalla y la búsqueda anticipada comparten la misma petición.
        func once(_ k: String, _ make: @escaping @Sendable () async -> Lyrics?) async -> Lyrics? {
            if let t = running[k] { return await t.value }
            let t = Task { await make() }
            running[k] = t
            let v = await t.value
            running[k] = nil
            return v
        }
    }
    private static let store = Store()
    private static let dir: URL = {
        let u = Dirs.support.appendingPathComponent("letras", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }()

    static func clean(_ t: String) -> String {
        t.replacingOccurrences(of: "\\s*[\\(\\[][^\\)\\]]*(official|oficial|video|audio|lyric|visualizer|remaster|feat|ft\\.)[^\\)\\]]*[\\)\\]]", with: "", options: [.regularExpression, .caseInsensitive])
            .components(separatedBy: " - ").first?.trimmingCharacters(in: .whitespaces) ?? t
    }

    static func lyrics(_ s: Song, duration: Double) async -> Lyrics? {
        if let l = await store.get(s.id) { return l }
        return await store.once(s.id) { await find(s, duration) }
    }

    private static func find(_ s: Song, _ duration: Double) async -> Lyrics? {
        if let l = await store.get(s.id) { return l }
        let file = dir.appendingPathComponent(s.id + ".json")
        let saved = (try? Data(contentsOf: file)).flatMap { try? JSONDecoder().decode(Saved.self, from: $0) }
        if let saved {
            let age = Date().timeIntervalSince(saved.at) / 86400
            // «No tiene letra» se cree 3 días; si solo es por líneas, a las 2 semanas se mira si ya está por palabras
            if let l = saved.lyrics, l.byWord || age < 14 { await store.set(s.id, l); return l }
            if saved.lyrics == nil, age < 3 { return nil }
        }
        let title = clean(s.title), artists = splitArtists(s.artist)
        async let w = words(title, artists, duration)
        async let e = search([("track_name", title), ("artist_name", s.primaryArtist)])
        let (timed, exact) = await (w, e)
        var lines = exact.found, sure = timed.sure && exact.sure
        if !lines.contains(where: { !$0.synced.isEmpty }) {
            let loose = await search([("q", s.primaryArtist + " " + title)])
            lines += loose.found
            sure = sure && loose.sure
        }
        var out = pick(timed.found, lines, duration)
        if out == nil, let p = await YTMusic.lyrics(s.id) { out = Lyrics(synced: [], plain: p) }
        if let out {
            // Si ha fallado un servicio y solo queda la letra simple, no se da por buena: la próxima vez se vuelve a mirar
            if sure || !out.synced.isEmpty { await store.set(s.id, out) } else if let old = saved?.lyrics, !old.synced.isEmpty { return old }
        } else if let old = saved?.lyrics {
            return old
        } else if !sure { return nil } // alguien no ha contestado: se volverá a mirar
        if sure, let d = try? JSONEncoder().encode(Saved(at: Date(), lyrics: out)) { try? d.write(to: file, options: .atomic) }
        return out
    }

    /// Por palabras si es de esta grabación y dice lo mismo; si no, la de líneas con la duración más parecida.
    static func pick(_ timed: Candidate?, _ lines: [Candidate], _ duration: Double) -> Lyrics? {
        func penalty(_ c: Candidate) -> Double { (duration > 0 && c.duration > 0 ? abs(c.duration - duration) : 30) + (c.synced.isEmpty ? 1000 : 0) }
        let best = lines.filter { !$0.synced.isEmpty || !$0.plain.isEmpty }.min { penalty($0) < penalty($1) }
        if let t = timed, let last = t.synced.last, sameText(t, best) {
            let fits = duration <= 0 || (t.duration <= 0 || abs(t.duration - duration) <= 6) && last.time <= duration + 1.5
            if fits, t.synced.contains(where: { !$0.words.isEmpty }) || (best?.synced.isEmpty ?? true) { return Lyrics(synced: t.synced, plain: t.plain) }
        }
        return best.map { Lyrics(synced: $0.synced, plain: $0.plain) }
    }

    private static func vocabulary(_ t: String) -> Set<String> {
        Set(t.lowercased().components(separatedBy: CharacterSet.alphanumerics.inverted).filter { $0.count >= 3 })
    }

    private static func sameText(_ a: Candidate, _ b: Candidate?) -> Bool {
        guard let b else { return true }
        let mine = vocabulary(a.plain), theirs = vocabulary(b.plain.isEmpty ? b.synced.map(\.text).joined(separator: " ") : b.plain)
        return theirs.count < 15 || mine.count < 15 || Double(mine.intersection(theirs).count) > Double(min(mine.count, theirs.count)) * 0.35
    }

    // MARK: Por palabras

    /// Se prueba con cada artista: YouTube Music pone a veces primero a la discográfica.
    private static func words(_ title: String, _ artists: [String], _ duration: Double) async -> (found: Candidate?, sure: Bool) {
        for a in artists.prefix(3) {
            guard var c = URLComponents(string: "https://lyricsplus.binimum.org/v2/lyrics/get") else { return (nil, true) }
            c.queryItems = [.init(name: "title", value: title), .init(name: "artist", value: a)] + (duration > 0 ? [.init(name: "duration", value: String(Int(duration)))] : [])
            guard let u = c.url else { continue }
            var code = 0, data = Data()
            for attempt in 0..<2 {
                if let r = try? await HTTP.request(u, headers: ["User-Agent": "AgommMusic (iOS)"], timeout: 7) { (code, data) = r } else { code = 0 }
                if code == 200 || code == 404 { break }
                if attempt == 0 { try? await Task.sleep(nanoseconds: 700_000_000) }
            }
            if code == 200 { if let f = parseWords(J(data: data)) { return (f, true) } } else if code != 404 { return (nil, false) }
        }
        return (nil, true)
    }

    static func parseWords(_ j: J) -> Candidate? {
        let rows = j["lyrics"].arr
        guard !rows.isEmpty, j["type"].str != "None" else { return nil }
        let people = j["metadata"]["agents"]
        func person(_ s: String) -> Bool { people[s]["type"].str == "person" }
        let lead = rows.compactMap { $0["element"]["singer"].str }.first(where: person)
        var lines: [LyricLine] = []
        for r in rows {
            func words(_ back: Bool) -> [LyricWord] {
                r["syllabus"].arr.filter { $0["isBackground"].bool == back }.compactMap { w in
                    guard let t = w["time"].double else { return nil }
                    return LyricWord(start: t / 1000, end: (t + max(40, w["duration"].double ?? 0)) / 1000, text: w["text"].str ?? "")
                }
            }
            var main = words(false), back = words(true)
            if main.isEmpty { main = back; back = [] }
            let text = (main.isEmpty ? r["text"].str ?? "" : main.map(\.text).joined()).trimmingCharacters(in: .whitespacesAndNewlines)
            guard !text.isEmpty else { continue }
            let singer = r["element"]["singer"].str ?? ""
            lines.append(LyricLine(id: 0, time: main.first?.start ?? (r["time"].double ?? 0) / 1000, text: text, words: main, backing: back, duet: lead != nil && singer != lead && person(singer)))
        }
        lines = numbered(lines.sorted { $0.time < $1.time })
        guard let last = lines.last, last.time > 0 else { return nil } // sin tiempos
        let total = (j["metadata"]["totalDuration"].str ?? "").split(separator: ":").reduce(0.0) { $0 * 60 + (Double($1) ?? 0) }
        return Candidate(duration: total, synced: lines, plain: lines.map(\.text).joined(separator: "\n"))
    }

    private static func numbered(_ l: [LyricLine]) -> [LyricLine] {
        l.enumerated().map { LyricLine(id: $0.offset, time: $0.element.time, text: $0.element.text, words: $0.element.words, backing: $0.element.backing, duet: $0.element.duet) }
    }

    // MARK: Por líneas

    private static func search(_ q: [(String, String)]) async -> (found: [Candidate], sure: Bool) {
        guard var c = URLComponents(string: "https://lrclib.net/api/search") else { return ([], true) }
        c.queryItems = q.map { URLQueryItem(name: $0.0, value: $0.1) }
        guard let u = c.url else { return ([], true) }
        var code = 0, data = Data()
        for attempt in 0..<2 {
            if let r = try? await HTTP.request(u, headers: ["User-Agent": "AgommMusic (iOS)"], timeout: 9) { (code, data) = r } else { code = 0 }
            if code != 0, code != 429, code < 500 { break }
            if attempt == 0 { try? await Task.sleep(nanoseconds: 700_000_000) }
        }
        guard code != 0 else { return ([], false) }
        guard code == 200 else { return ([], code < 500 && code != 429) }
        return (J(data: data).arr.filter { !$0["instrumental"].bool }.prefix(10).map {
            Candidate(duration: $0["duration"].double ?? 0, synced: parse($0["syncedLyrics"].str ?? ""), plain: $0["plainLyrics"].str ?? "")
        }, true)
    }

    static func parse(_ lrc: String) -> [LyricLine] {
        guard let re = try? NSRegularExpression(pattern: "\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\]") else { return [] }
        var out: [LyricLine] = []
        for line in lrc.components(separatedBy: .newlines) {
            let ns = line as NSString
            let m = re.matches(in: line, range: NSRange(location: 0, length: ns.length))
            guard let last = m.last else { continue }
            let text = ns.substring(from: last.range.location + last.range.length).trimmingCharacters(in: .whitespaces)
            for x in m {
                let min = Double(ns.substring(with: x.range(at: 1))) ?? 0
                let sec = Double(ns.substring(with: x.range(at: 2))) ?? 0
                var frac = 0.0
                if x.range(at: 3).location != NSNotFound { frac = Double("0." + ns.substring(with: x.range(at: 3))) ?? 0 }
                out.append(LyricLine(id: 0, time: min * 60 + sec + frac, text: text))
            }
        }
        return numbered(out.sorted { $0.time < $1.time })
    }
}

// MARK: - Pantalla de la letra

struct LyricsPanel: View {
    let song: Song
    @State private var lyrics: Lyrics?
    @State private var loading = true
    @State private var now = -1
    @State private var translated: Lyrics?
    @State private var translating = false
    @AppStorage("translate") private var translate = false

    private var shown: Lyrics? { translate && LyricsTranslator.offered ? translated ?? lyrics : lyrics }

    var body: some View {
        Group {
            if loading { ProgressView().tint(.white) } else if let l = shown, !l.synced.isEmpty {
                ScrollViewReader { sv in
                    ScrollView(showsIndicators: false) {
                        VStack(alignment: .leading, spacing: 16) {
                            ForEach(l.synced) { line in
                                LyricRow(line: line, state: line.id == now ? .now : line.id < now ? .past : .next)
                                    .id(line.id).contentShape(Rectangle()).onTapGesture { Player.shared.seek(line.time) }
                            }
                        }
                        .padding(.horizontal, 24).padding(.vertical, 120)
                    }
                    .mask(LinearGradient(stops: [.init(color: .clear, location: 0), .init(color: .black, location: 0.08), .init(color: .black, location: 0.92), .init(color: .clear, location: 1)], startPoint: .top, endPoint: .bottom))
                    .onChange(of: now) { n in if n >= 0 { withAnimation(.easeInOut(duration: 0.4)) { sv.scrollTo(n, anchor: .center) } } }
                }
            } else if let l = shown, !l.plain.isEmpty {
                ScrollView(showsIndicators: false) { Text(l.plain).font(.fig(20, .bold)).foregroundColor(.white).lineSpacing(8).frame(maxWidth: .infinity, alignment: .leading).padding(24) }
            } else { Text(tr("No hay letra de esta canción")).font(.fig(16)).foregroundColor(.white.opacity(0.7)) }
        }
        .overlay(alignment: .topTrailing) {
            if LyricsTranslator.offered, !loading, let l = lyrics, !l.synced.isEmpty || !l.plain.isEmpty {
                Button { translate.toggle() } label: {
                    Group {
                        if translating { ProgressView().tint(.white) } else {
                            Image(systemName: "character.bubble").font(.system(size: 17, weight: .medium)).foregroundColor(translate ? .black : .white)
                        }
                    }
                    .frame(width: 40, height: 40).background(Circle().fill(translate && !translating ? Color.accentGreen : Color.white.opacity(0.14)))
                }
                .buttonStyle(Bounce()).padding(.trailing, 16).padding(.top, 4)
                .accessibilityLabel(translate ? tr("Quitar la traducción") : tr("Traducir la letra"))
            }
        }
        .task(id: "\(song.id) \(translate) \(loading)") {
            guard translate, LyricsTranslator.offered, !loading, translated == nil, let l = lyrics else { return }
            translating = true
            let r = await LyricsTranslator.add(song.id, l)
            translating = false
            if Task.isCancelled { return }
            if let r { translated = r } else { translate = false; Toast.shared.show(tr("No se ha podido traducir la letra")) }
        }
        .task(id: song.id) {
            loading = true
            lyrics = nil
            translated = nil
            now = -1
            // Con la duración se elige la versión correcta: se espera un poco a saberla
            for _ in 0..<20 where Player.shared.duration <= 0 { try? await Task.sleep(nanoseconds: 100_000_000) }
            if Task.isCancelled { return }
            let l = await LyricsAPI.lyrics(song, duration: Player.shared.duration)
            if Task.isCancelled { return }
            lyrics = l
            loading = false
            guard let l, !l.synced.isEmpty else { return }
            // Las de líneas se adelantan un pelín para leerlas a tiempo
            let ahead = l.byWord ? 0.1 : 0.3
            while !Task.isCancelled {
                let i = l.index(at: Player.shared.livePosition + ahead)
                if i != now { withAnimation(.easeOut(duration: 0.25)) { now = i } }
                try? await Task.sleep(nanoseconds: 80_000_000)
            }
        }
    }
}

struct LyricRow: View {
    enum State { case past, now, next }
    let line: LyricLine
    let state: State
    @ObservedObject private var player = Player.shared

    private static let dim = 0.35

    var body: some View {
        VStack(alignment: line.duet ? .trailing : .leading, spacing: 6) {
            if state == .now, !line.words.isEmpty {
                TimelineView(.animation(minimumInterval: 1 / 30, paused: !player.isPlaying)) { _ in
                    let t = player.livePosition
                    VStack(alignment: line.duet ? .trailing : .leading, spacing: 6) {
                        sung(line.words, t).font(.fig(25, .heavy))
                        if !line.backing.isEmpty { sung(line.backing, t).font(.fig(18, .bold)) }
                    }
                }
            } else {
                Text(line.text.isEmpty ? "♪" : line.text).font(.fig(25, .heavy)).foregroundColor(.white.opacity(alpha))
                if !line.backing.isEmpty { Text(line.backing.map(\.text).joined()).font(.fig(18, .bold)).foregroundColor(.white.opacity(alpha * 0.8)) }
            }
            if let alt = line.alt { Text(alt).font(.fig(16, .semibold)).foregroundColor(.white.opacity(alpha * 0.75)) }
        }
        .multilineTextAlignment(line.duet ? .trailing : .leading)
        .frame(maxWidth: .infinity, alignment: line.duet ? .trailing : .leading)
    }

    private var alpha: Double { state == .now ? 1 : state == .past ? 0.55 : LyricRow.dim }

    /// Cada palabra se enciende según se canta.
    private func sung(_ words: [LyricWord], _ t: Double) -> Text {
        words.reduce(Text("")) { $0 + Text($1.text).foregroundColor(.white.opacity(LyricRow.light($1, t))) }
    }

    static func light(_ w: LyricWord, _ t: Double) -> Double {
        let p = min(1, max(0, (t - w.start) / max(0.04, w.end - w.start)))
        return dim + (1 - dim) * p
    }
}
