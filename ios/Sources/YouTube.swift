import Foundation

// MARK: - YouTube Music (búsquedas, radios, artistas y discos)

/// Cliente de la API de music.youtube.com (la misma que usan las apps de Android y Windows).
enum YTMusic {
    private static let clientVersion = "1.20241023.01.00"

    actor Cache {
        private var items: [String: (Date, Any)] = [:]
        func get(_ k: String, maxAge: TimeInterval) -> Any? {
            guard let (d, v) = items[k], Date().timeIntervalSince(d) < maxAge else { return nil }
            return v
        }
        func set(_ k: String, _ v: Any) { items[k] = (Date(), v) }
    }
    private static let cache = Cache()

    private static func cached<T>(_ key: String, hours: Double, _ load: () async -> T?) async -> T? {
        if let v = await cache.get(key, maxAge: hours * 3600) as? T { return v }
        guard let v = await load() else { return nil }
        await cache.set(key, v)
        return v
    }

    private static func post(_ endpoint: String, _ body: [String: Any]) async -> J? {
        var b = body
        b["context"] = ["client": ["clientName": "WEB_REMIX", "clientVersion": clientVersion, "hl": "es", "gl": "ES"]]
        guard let url = URL(string: "https://music.youtube.com/youtubei/v1/\(endpoint)?prettyPrint=false"),
              let (code, data) = try? await HTTP.request(url, method: "POST", headers: [
                "Content-Type": "application/json", "Origin": "https://music.youtube.com",
                "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"
              ], body: jsonData(b)), (200..<300).contains(code) else { return nil }
        let j = J(data: data)
        return j.exists ? j : nil
    }

    // MARK: Públicas

    static func searchSongs(_ q: String, limit: Int = 30) async -> [Track] {
        await cached("s\(limit)_" + q.lowercased(), hours: 24) {
            guard let d = await post("search", ["query": q, "params": "EgWKAQIIAWoMEA4QChADEAQQCRAF"]) else { return nil }
            let t = parseSongRows(d)
            return t.isEmpty ? nil : Array(t.prefix(limit))
        } ?? []
    }

    static func parseSongRows(_ d: J) -> [Track] {
        unique(d.findAll("musicResponsiveListItemRenderer").compactMap { row -> Track? in
            guard var t = parseListTrack(row) else { return nil }
            t.song.thumb = lastThumb(row) ?? t.song.thumb
            let runs = columns(row).dropFirst().first?["runs"].arr ?? []
            let dur = runs.compactMap { $0["text"].str?.trimmingCharacters(in: .whitespaces) }
                .last { $0.range(of: "^\\d+:\\d{2}(:\\d{2})?$", options: .regularExpression) != nil }
            t.duration = dur.map(parseDuration) ?? 0
            return t
        })
    }

    static func searchArtists(_ q: String) async -> [Artist] {
        await cached("a_" + q.lowercased(), hours: 24) {
            guard let d = await post("search", ["query": q, "params": "EgWKAQIgAWoMEA4QChADEAQQCRAF"]) else { return nil }
            var seen = Set<String>()
            let list = d.findAll("musicResponsiveListItemRenderer").compactMap { row -> Artist? in
                guard let id = row["navigationEndpoint"]["browseEndpoint"]["browseId"].str, id.hasPrefix("UC"), seen.insert(id).inserted else { return nil }
                let c = columns(row)
                let name = c.first.map(text) ?? ""
                return name.isEmpty ? nil : Artist(id: id, name: name, thumb: lastThumb(row), subtitle: c.count > 1 ? text(c[1]) : "")
            }
            return list.isEmpty ? nil : Array(list.prefix(10))
        } ?? []
    }

    static func searchAlbums(_ q: String) async -> [Release] {
        await cached("al_" + q.lowercased(), hours: 24) {
            guard let d = await post("search", ["query": q, "params": "EgWKAQIYAWoMEA4QChADEAQQCRAF"]) else { return nil }
            var seen = Set<String>()
            return Array(d.findAll("musicResponsiveListItemRenderer").compactMap { row -> Release? in
                guard let id = row["navigationEndpoint"]["browseEndpoint"]["browseId"].str, id.hasPrefix("MPRE"), seen.insert(id).inserted else { return nil }
                let c = columns(row)
                let sub = c.count > 1 ? text(c[1]) : ""
                let parts = sub.components(separatedBy: "•").map { $0.trimmingCharacters(in: .whitespaces) }
                return Release(id: id, title: c.first.map(text) ?? "", year: year(sub),
                               isSingle: sub.localizedCaseInsensitiveContains("single") || sub.localizedCaseInsensitiveContains("sencillo"),
                               thumb: lastThumb(row), artist: parts.count > 1 ? parts[1] : "")
            }.prefix(12))
        } ?? []
    }

    /// Radio de una canción: unas 50 parecidas.
    static func radio(_ id: String) async -> [Track] {
        await cached("r_" + id, hours: 24) {
            guard let d = await post("next", ["videoId": id, "playlistId": "RDAMVM" + id, "isAudioOnly": true]) else { return nil }
            let t = unique(d.findAll("playlistPanelVideoRenderer").compactMap(parsePanel))
            return t.isEmpty ? nil : t
        } ?? []
    }

    /// "También te puede interesar" y artistas similares.
    static func related(_ id: String) async -> ([Track], [Artist]) {
        await cached("rel_" + id, hours: 24) { () async -> ([Track], [Artist])? in
            guard let next = await post("next", ["videoId": id, "isAudioOnly": true]),
                  let browse = next.findAll("tabRenderer").compactMap({ $0["endpoint"]["browseEndpoint"]["browseId"].str }).first(where: { $0.hasPrefix("MPTR") }),
                  let d = await post("browse", ["browseId": browse]) else { return nil }
            var tracks: [Track] = [], artists: [Artist] = []
            for shelf in d.findAll("musicCarouselShelfRenderer") {
                let title = text(shelf["header"]["musicCarouselShelfBasicHeaderRenderer"]["title"]).lowercased()
                let items = shelf["contents"].arr
                if title.contains("interesar") || title.contains("might also like") {
                    tracks = items.compactMap { parseListTrack($0["musicResponsiveListItemRenderer"]) }
                } else if title.contains("similar") {
                    artists = items.compactMap { parseArtist($0["musicTwoRowItemRenderer"]) }
                }
            }
            return (tracks, artists)
        } ?? ([], [])
    }

    struct ArtistPage {
        var name = ""
        var image: String?
        var top: [Song] = []
        var singles: [Release] = []
        var albums: [Release] = []
        var similar: [Artist] = []
    }

    static func artist(_ id: String) async -> ArtistPage? {
        await cached("ap_" + id, hours: 24) {
            guard let d = await post("browse", ["browseId": id]) else { return nil }
            var p = ArtistPage()
            let header = d.findAll("musicImmersiveHeaderRenderer").first ?? d.findAll("musicVisualHeaderRenderer").first ?? J(nil)
            p.name = text(header["title"])
            p.image = header["thumbnail"].findArrays("thumbnails").first?.arr.last?["url"].str
            if let shelf = d.findAll("musicShelfRenderer").first {
                p.top = shelf["contents"].arr.compactMap { c in
                    let row = c["musicResponsiveListItemRenderer"]
                    guard var t = parseListTrack(row) else { return nil }
                    t.song.thumb = lastThumb(row) ?? t.song.thumb
                    return t.song
                }
            }
            for shelf in d.findAll("musicCarouselShelfRenderer") {
                let title = text(shelf["header"]["musicCarouselShelfBasicHeaderRenderer"]["title"]).lowercased()
                let items = shelf["contents"].arr.map { $0["musicTwoRowItemRenderer"] }
                if title.hasPrefix("singles") || title.hasPrefix("sencillos") {
                    p.singles = items.compactMap { parseRelease($0, single: true) }
                } else if title.hasPrefix("álbumes") || title.hasPrefix("albums") {
                    p.albums = items.compactMap { parseRelease($0, single: false) }
                } else if title.contains("también te guste") || title.contains("fans") {
                    p.similar = items.compactMap(parseArtist)
                }
            }
            return p.name.isEmpty && p.top.isEmpty ? nil : p
        }
    }

    static func album(_ id: String) async -> [Song] {
        await cached("alb_" + id, hours: 24) {
            guard let d = await post("browse", ["browseId": id]) else { return nil }
            let header = d.findAll("musicResponsiveHeaderRenderer").first ?? J(nil)
            let cover = lastThumb(header)
            let albumArtist = text(header["straplineTextOne"])
            let songs = d.findAll("musicResponsiveListItemRenderer").compactMap { row -> Song? in
                guard let vid = row["playlistItemData"]["videoId"].str, !vid.isEmpty else { return nil }
                let c = columns(row)
                let names = (c.count > 1 ? c[1]["runs"].arr : []).filter(isArtist).compactMap { $0["text"].str }.joined(separator: ", ")
                let who = names.isEmpty ? albumArtist : names
                return Song(id: vid, title: c.first.map(text) ?? "", artist: who.isEmpty ? "Desconocido" : who, thumb: cover ?? Song.thumb(vid))
            }
            return songs.isEmpty ? nil : songs
        } ?? []
    }

    /// Sugerencias mientras escribes.
    static func suggestions(_ q: String) async -> [String] {
        guard var c = URLComponents(string: "https://suggestqueries-clients6.youtube.com/complete/search") else { return [] }
        c.queryItems = [.init(name: "client", value: "firefox"), .init(name: "ds", value: "yt"), .init(name: "hl", value: "es"), .init(name: "q", value: q)]
        guard let u = c.url, let (code, data) = try? await HTTP.request(u, timeout: 6), code == 200 else { return [] }
        let text = String(data: data, encoding: .utf8) ?? String(data: data, encoding: .isoLatin1) ?? ""
        return Array(J(text: text)[1].arr.compactMap { $0.str }.prefix(8))
    }

    // MARK: Lectura de respuestas

    private static func columns(_ row: J) -> [J] { row["flexColumns"].arr.map { $0["musicResponsiveListItemFlexColumnRenderer"]["text"] }.filter { $0.exists } }
    private static func isArtist(_ run: J) -> Bool { run["navigationEndpoint"]["browseEndpoint"]["browseId"].str?.hasPrefix("UC") == true }

    static func text(_ o: J) -> String {
        if let s = o["simpleText"].str, !s.isEmpty { return s }
        return o["runs"].arr.compactMap { $0["text"].str }.joined()
    }

    static func parseDuration(_ t: String) -> Int { t.split(separator: ":").compactMap { Int($0.trimmingCharacters(in: .whitespaces)) }.reduce(0) { $0 * 60 + $1 } }

    private static func year(_ t: String) -> Int? { t.range(of: "\\b(19|20)\\d{2}\\b", options: .regularExpression).flatMap { Int(t[$0]) } }

    private static func lastThumb(_ node: J) -> String? {
        guard let a = (node["thumbnail"].findArrays("thumbnails").first ?? node.findArrays("thumbnails").first),
              var u = a.arr.reversed().compactMap({ $0["url"].str }).first(where: { !$0.isEmpty }) else { return nil }
        if u.hasPrefix("//") { u = "https:" + u }
        return u.replacingOccurrences(of: "=w\\d+-h\\d+", with: "=w544-h544", options: .regularExpression)
    }

    static func parseListTrack(_ row: J) -> Track? {
        guard let id = row["playlistItemData"]["videoId"].str, !id.isEmpty else { return nil }
        let c = columns(row)
        guard let title = c.first.map(text), !title.isEmpty else { return nil }
        let runs = c.count > 1 ? c[1]["runs"].arr : []
        var name = runs.filter(isArtist).compactMap { $0["text"].str }.joined(separator: ", ")
        if name.isEmpty { name = runs.first?["text"].str ?? "" }
        return Track(song: Song(id: id, title: title, artist: name.isEmpty ? "Desconocido" : name, thumb: Song.thumb(id)))
    }

    private static func parsePanel(_ v: J) -> Track? {
        guard let id = v["videoId"].str, !id.isEmpty else { return nil }
        let title = text(v["title"])
        guard !title.isEmpty else { return nil }
        let before = v["longBylineText"]["runs"].arr.prefix { !($0["text"].str ?? "").contains("•") }
        let artists = before.filter(isArtist)
        let name = artists.isEmpty ? before.compactMap { $0["text"].str }.joined().trimmingCharacters(in: .whitespaces) : artists.compactMap { $0["text"].str }.joined(separator: ", ")
        return Track(song: Song(id: id, title: title, artist: name.isEmpty ? "Desconocido" : name, thumb: Song.thumb(id)), duration: parseDuration(text(v["lengthText"])))
    }

    private static func parseRelease(_ item: J, single: Bool) -> Release? {
        guard let id = item["navigationEndpoint"]["browseEndpoint"]["browseId"].str, id.hasPrefix("MPRE") else { return nil }
        let sub = text(item["subtitle"])
        return Release(id: id, title: text(item["title"]), year: year(sub), isSingle: single || sub.contains("Single") || sub.contains("EP"), thumb: lastThumb(item))
    }

    private static func parseArtist(_ item: J) -> Artist? {
        guard let id = item["navigationEndpoint"]["browseEndpoint"]["browseId"].str, id.hasPrefix("UC") else { return nil }
        return Artist(id: id, name: text(item["title"]), thumb: lastThumb(item), subtitle: text(item["subtitle"]))
    }

    private static func unique(_ t: [Track]) -> [Track] {
        var seen = Set<String>()
        return t.filter { seen.insert($0.song.id).inserted }
    }
}

// MARK: - Audio

struct StreamInfo {
    let url: URL
    let duration: Double
    let size: Int64
    /// Vídeo de la canción (HLS) para el modo vídeo.
    var video: URL? = nil
}

enum StreamError: LocalizedError {
    case unavailable(String)
    var errorDescription: String? {
        if case .unavailable(let s) = self { return s }
        return nil
    }
}

/// Dirección del audio (AAC) de una canción. Usa el mismo tipo de petición que las apps de Android y Windows.
actor StreamResolver {
    static let shared = StreamResolver()

    private let version = "1.02"
    private let ua = "com.google.visionos.youtube/1.02(RealityDevice14,1; U; CPU visionOS 25_6_0 like Mac OS X; ES)"
    private var visitor: (String, Date)?
    private var cache: [String: (StreamInfo, Date)] = [:]
    private var running: [String: Task<StreamInfo, Error>] = [:]

    private var client: [String: Any] {
        ["clientName": "VISIONOS", "clientVersion": version, "deviceMake": "Apple", "deviceModel": "RealityDevice14,1",
         "osName": "visionOS", "osVersion": "25.6.0.23O471", "platform": "MOBILE", "hl": "es", "gl": "ES", "utcOffsetMinutes": 0]
    }
    private var headers: [String: String] {
        ["Content-Type": "application/json", "User-Agent": ua, "X-Goog-Api-Format-Version": "2",
         "X-Youtube-Client-Name": "101", "X-Youtube-Client-Version": version]
    }

    private func context(_ c: [String: Any]) -> [String: Any] {
        ["client": c, "request": ["internalExperimentFlags": [String](), "useSsl": true] as [String: Any], "user": ["lockedSafetyMode": false]]
    }

    private func random(_ n: Int) -> String {
        let a = Array("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_")
        return String((0..<n).map { _ in a[Int.random(in: 0..<a.count)] })
    }

    private func visitorData() async -> String? {
        if let (v, d) = visitor, Date().timeIntervalSince(d) < 6 * 3600 { return v }
        guard let u = URL(string: "https://youtubei.googleapis.com/youtubei/v1/visitor_id?prettyPrint=false"),
              let (code, data) = try? await HTTP.request(u, method: "POST", headers: headers, body: jsonData(["context": context(client)])), code == 200,
              let v = J(data: data)["responseContext"]["visitorData"].str else { return nil }
        visitor = (v, Date())
        return v
    }

    func invalidate(_ id: String) { cache[id] = nil }

    func info(_ id: String) async throws -> StreamInfo {
        if let (i, d) = cache[id], Date().timeIntervalSince(d) < 4 * 3600 { return i }
        if let t = running[id] { return try await t.value }
        let t = Task { try await self.fetch(id) }
        running[id] = t
        defer { running[id] = nil }
        let i = try await t.value
        cache[id] = (i, Date())
        return i
    }

    private func fetch(_ id: String) async throws -> StreamInfo {
        var c = client
        if let v = await visitorData() { c["visitorData"] = v }
        let body: [String: Any] = ["context": context(c), "videoId": id, "cpn": random(16), "contentCheckOk": true, "racyCheckOk": true]
        guard let u = URL(string: "https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false&t=\(random(12))&id=\(id)") else { throw StreamError.unavailable("Canción no válida") }
        let (code, data) = try await HTTP.request(u, method: "POST", headers: headers, body: jsonData(body))
        let j = J(data: data)
        guard code == 200, j["playabilityStatus"]["status"].str == "OK" else {
            throw StreamError.unavailable(j["playabilityStatus"]["reason"].str ?? "No disponible (\(code))")
        }
        let formats = j["streamingData"]["adaptiveFormats"].arr.filter { ($0["mimeType"].str ?? "").hasPrefix("audio/mp4") && $0["url"].str != nil }
        // Pista original (no doblada) y la mejor calidad
        let original = formats.filter { !$0["audioTrack"].exists || $0["audioTrack"]["audioIsDefault"].bool }
        guard let best = (original.isEmpty ? formats : original).max(by: { ($0["bitrate"].int ?? 0) < ($1["bitrate"].int ?? 0) }),
              let s = best["url"].str, let url = URL(string: s) else { throw StreamError.unavailable("Sin audio compatible") }
        let ms = best["approxDurationMs"].str.flatMap(Double.init) ?? 0
        let secs = j["videoDetails"]["lengthSeconds"].str.flatMap(Double.init) ?? 0
        return StreamInfo(url: url, duration: ms > 0 ? ms / 1000 : secs, size: best["contentLength"].int64 ?? 0,
                          video: j["streamingData"]["hlsManifestUrl"].str.flatMap(URL.init(string:)))
    }
}

// MARK: - Letras (LRCLIB)

struct LyricLine: Hashable, Identifiable {
    let id: Int
    let time: Double
    let text: String
}

struct Lyrics {
    var synced: [LyricLine]
    var plain: String

    func index(at t: Double) -> Int {
        var r = -1
        for (i, l) in synced.enumerated() { if l.time <= t { r = i } else { break } }
        return r
    }
}

enum LyricsAPI {
    actor Store {
        var items: [String: Lyrics] = [:]
        func get(_ k: String) -> Lyrics? { items[k] }
        func set(_ k: String, _ v: Lyrics) { items[k] = v }
    }
    private static let store = Store()

    static func clean(_ t: String) -> String {
        t.replacingOccurrences(of: "\\s*[\\(\\[][^\\)\\]]*(official|oficial|video|audio|lyric|visualizer|remaster|feat|ft\\.)[^\\)\\]]*[\\)\\]]", with: "", options: [.regularExpression, .caseInsensitive])
            .components(separatedBy: " - ").first?.trimmingCharacters(in: .whitespaces) ?? t
    }

    static func lyrics(_ s: Song, duration: Double) async -> Lyrics? {
        if let l = await store.get(s.id) { return l }
        let title = clean(s.title)
        var list = await search([("track_name", title), ("artist_name", s.primaryArtist)])
        if list.isEmpty { list = await search([("q", s.primaryArtist + " " + title)]) }
        func penalty(_ c: J) -> Double {
            let d = c["duration"].double ?? 0
            return (duration > 0 && d > 0 ? abs(d - duration) : 30) + ((c["syncedLyrics"].str ?? "").isEmpty ? 1000 : 0)
        }
        guard let best = list.filter({ !($0["syncedLyrics"].str ?? "").isEmpty || !($0["plainLyrics"].str ?? "").isEmpty }).min(by: { penalty($0) < penalty($1) }) else { return nil }
        let l = Lyrics(synced: parse(best["syncedLyrics"].str ?? ""), plain: best["plainLyrics"].str ?? "")
        await store.set(s.id, l)
        return l
    }

    private static func search(_ q: [(String, String)]) async -> [J] {
        guard var c = URLComponents(string: "https://lrclib.net/api/search") else { return [] }
        c.queryItems = q.map { URLQueryItem(name: $0.0, value: $0.1) }
        guard let u = c.url, let (code, data) = try? await HTTP.request(u, headers: ["User-Agent": "AgommMusic (iOS)"]), code == 200 else { return [] }
        return Array(J(data: data).arr.filter { !$0["instrumental"].bool }.prefix(10))
    }

    static func parse(_ lrc: String) -> [LyricLine] {
        guard let re = try? NSRegularExpression(pattern: "\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\]") else { return [] }
        var out: [(Double, String)] = []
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
                out.append((min * 60 + sec + frac, text))
            }
        }
        return out.sorted { $0.0 < $1.0 }.enumerated().map { LyricLine(id: $0.offset, time: $0.element.0, text: $0.element.1) }
    }
}
