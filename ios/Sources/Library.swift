import Foundation
import SwiftUI

// MARK: - Biblioteca

@MainActor
final class Library: ObservableObject {
    static let shared = Library()

    private struct Data_: Codable {
        var playlists: [Playlist] = []
        var liked: [Song] = []
        var history: [Song] = []
        var followed: [Artist] = []
        var plays: [PlayEvent] = []
        var nextId: Int64 = 1
        var searches: [String] = []
    }

    @Published private(set) var playlists: [Playlist] = []
    @Published private(set) var liked: [Song] = []
    @Published private(set) var history: [Song] = []
    @Published private(set) var followed: [Artist] = []
    @Published private(set) var plays: [PlayEvent] = []
    @Published private(set) var searches: [String] = []
    private var nextId: Int64 = 1
    private var likedIds = Set<String>()
    private let file = Dirs.support.appendingPathComponent("library.json")
    private var saveTask: Task<Void, Never>?

    private init() {
        guard let d = try? Data(contentsOf: file), let s = try? JSONDecoder().decode(Data_.self, from: d) else { return }
        playlists = s.playlists
        liked = s.liked
        history = s.history
        followed = s.followed
        plays = Library.dedupe(s.plays.sorted { $0.at < $1.at })
        nextId = s.nextId
        searches = s.searches
        likedIds = Set(liked.map(\.id))
    }

    /// [minor]: solo cambia el historial; no merece gastar un mensaje fuera de casa.
    private func changed(minor: Bool = false, fromPc: Bool = false) {
        saveTask?.cancel()
        saveTask = Task {
            try? await Task.sleep(nanoseconds: 300_000_000)
            if !Task.isCancelled { self.saveNow() }
        }
        if !fromPc { PcLink.shared.notifyChanged(minor: minor) }
    }

    func saveNow() {
        let s = Data_(playlists: playlists, liked: liked, history: history, followed: followed, plays: plays, nextId: nextId, searches: searches)
        if let d = try? JSONEncoder().encode(s) { try? d.write(to: file, options: .atomic) }
    }

    func isLiked(_ id: String) -> Bool { likedIds.contains(id) }

    func setLiked(_ s: Song, _ on: Bool, fromPc: Bool = false) {
        guard on != isLiked(s.id) else { return }
        if on { liked.insert(s, at: 0); likedIds.insert(s.id) } else { liked.removeAll { $0.id == s.id }; likedIds.remove(s.id) }
        if !fromPc { AccountSync.shared.emit(on ? ["type": "like", "song": s.json] : ["type": "unlike", "songId": s.id]) }
        changed(fromPc: fromPc)
    }

    func toggleLike(_ s: Song) {
        let on = !isLiked(s.id)
        setLiked(s, on)
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        Toast.shared.show(on ? tr("Añadida a Tus me gusta") : tr("Quitada de Tus me gusta"))
    }

    func playlist(_ id: Int64) -> Playlist? { playlists.first { $0.id == id } }

    @discardableResult
    func create(_ name: String, songs: [Song] = [], fromPc: Bool = false) -> Int64 {
        let id = nextId
        nextId += 1
        playlists.insert(Playlist(id: id, name: name, songs: unique(songs)), at: 0)
        if !fromPc {
            let u = AccountSync.shared.uid(id)
            AccountSync.shared.emit(["type": "create", "pl": u, "name": name])
            if !songs.isEmpty { emitAdd(u, unique(songs)) }
        }
        changed(fromPc: fromPc)
        return id
    }

    func rename(_ id: Int64, _ name: String, fromPc: Bool = false) {
        guard let i = playlists.firstIndex(where: { $0.id == id }), !name.isEmpty else { return }
        playlists[i].name = name
        if !fromPc { AccountSync.shared.emit(["type": "rename", "pl": AccountSync.shared.uid(id), "name": name]) }
        changed(fromPc: fromPc)
    }

    func delete(_ id: Int64, fromPc: Bool = false) {
        if !fromPc, playlist(id) != nil { AccountSync.shared.emit(["type": "delete", "pl": AccountSync.shared.uid(id)]) }
        playlists.removeAll { $0.id == id }
        changed(fromPc: fromPc)
    }

    func add(_ songs: [Song], to id: Int64, fromPc: Bool = false) {
        guard let i = playlists.firstIndex(where: { $0.id == id }) else { return }
        playlists[i].songs = unique(playlists[i].songs + songs)
        if !fromPc { emitAdd(AccountSync.shared.uid(id), songs) }
        changed(fromPc: fromPc)
    }

    func remove(_ songId: String, from id: Int64, fromPc: Bool = false) {
        guard let i = playlists.firstIndex(where: { $0.id == id }) else { return }
        playlists[i].songs.removeAll { $0.id == songId }
        if !fromPc { AccountSync.shared.emit(["type": "remove", "pl": AccountSync.shared.uid(id), "songId": songId]) }
        changed(fromPc: fromPc)
    }

    func move(in id: Int64, from: IndexSet, to: Int) {
        guard let i = playlists.firstIndex(where: { $0.id == id }) else { return }
        playlists[i].songs.move(fromOffsets: from, toOffset: to)
        AccountSync.shared.emit(["type": "reorder", "pl": AccountSync.shared.uid(id), "ids": playlists[i].songs.map(\.id)])
        changed()
    }

    func reorder(_ id: Int64, ids: [String], fromPc: Bool) {
        guard let i = playlists.firstIndex(where: { $0.id == id }) else { return }
        let by = Dictionary(playlists[i].songs.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
        let set = Set(ids)
        let sorted = ids.compactMap { by[$0] } + playlists[i].songs.filter { !set.contains($0.id) }
        if sorted.count == playlists[i].songs.count { playlists[i].songs = sorted }
        if !fromPc { AccountSync.shared.emit(["type": "reorder", "pl": AccountSync.shared.uid(id), "ids": playlists[i].songs.map(\.id)]) }
        changed(fromPc: fromPc)
    }

    func played(_ s: Song, fromPc: Bool = false) {
        history.removeAll { $0.id == s.id }
        history.insert(s, at: 0)
        if history.count > 200 { history.removeLast(history.count - 200) }
        if !fromPc { AccountSync.shared.emit(["type": "played", "song": s.json]) }
        changed(minor: true, fromPc: fromPc)
    }

    func clearHistory(fromPc: Bool = false) {
        history = []
        if !fromPc { AccountSync.shared.emit(["type": "clearhistory"]) }
        changed(fromPc: fromPc)
    }

    func isFollowing(_ id: String) -> Bool { followed.contains { $0.id == id } }

    func follow(_ a: Artist, _ on: Bool, fromPc: Bool = false) {
        followed.removeAll { $0.id == a.id }
        if on { followed.insert(a, at: 0) }
        if on, !fromPc { NewReleases.followed() }
        if !fromPc { AccountSync.shared.emit(on ? ["type": "follow", "artistId": a.id, "name": a.name, "avatar": a.thumb ?? ""] : ["type": "unfollow", "artistId": a.id]) }
        changed(fromPc: fromPc)
    }

    // MARK: Resumen

    func record(_ s: Song, ms: Int64) {
        guard ms >= 10_000 else { return }
        plays.append(PlayEvent(song: s, at: nowMs(), ms: ms, pc: false))
        trimPlays()
        changed(minor: true)
    }

    func addPcPlays(_ p: [PlayEvent]) {
        guard !p.isEmpty else { return }
        plays.append(contentsOf: p)
        plays.sort { $0.at < $1.at }
        plays = Library.dedupe(plays)
        trimPlays()
        changed(minor: true, fromPc: true)
    }

    /// Una misma escucha puede llegar dos veces (por la cuenta y por el enlace con el PC):
    /// la misma canción a la misma hora (±2 s) cuenta una sola vez. [list] debe ir ordenada por hora.
    static func dedupe(_ list: [PlayEvent]) -> [PlayEvent] {
        var last: [String: Int64] = [:]
        return list.filter { e in
            if let prev = last[e.song.id], e.at - prev <= 2000 { return false }
            last[e.song.id] = e.at
            return true
        }
    }

    /// Los dos últimos años enteros y el de ahora: son los que se pueden ver en «Tu año».
    private func trimPlays() {
        let limit = nowMs() - 1100 * 24 * 3600 * 1000
        plays.removeAll { $0.at < limit }
        if plays.count > 40_000 { plays.removeFirst(plays.count - 40_000) }
    }

    // MARK: Búsquedas

    func remember(_ q: String) {
        let t = q.trimmingCharacters(in: .whitespaces)
        guard t.count > 1 else { return }
        searches.removeAll { $0.caseInsensitiveCompare(t) == .orderedSame }
        searches.insert(t, at: 0)
        if searches.count > 12 { searches.removeLast() }
        changed(minor: true)
    }

    func forget(_ q: String) {
        searches.removeAll { $0 == q }
        changed(minor: true)
    }

    /// Canciones añadidas a una playlist, en trozos de 1000 (como en las otras apps).
    private func emitAdd(_ uid: String, _ songs: [Song]) {
        stride(from: 0, to: songs.count, by: 1000).forEach { i in
            AccountSync.shared.emit(["type": "add", "pl": uid, "songs": songs[i..<min(i + 1000, songs.count)].map(\.json)])
        }
    }

    // MARK: Con la cuenta

    /// Número para una playlist nueva que llega de la cuenta.
    func allocId() -> Int64 {
        let id = nextId
        nextId += 1
        return id
    }

    /// Pone aquí la biblioteca de la cuenta (no se apunta como cambio propio).
    func replaceAll(playlists p: [Playlist], liked l: [Song], history h: [Song], followed f: [Artist]) {
        playlists = p
        liked = l
        likedIds = Set(l.map(\.id))
        history = h
        followed = f
        if let m = p.map(\.id).max(), m >= nextId { nextId = m + 1 }
        changed(fromPc: true)
    }

    func clearPlays() {
        plays = []
        changed(minor: true, fromPc: true)
    }

    private func unique(_ s: [Song]) -> [Song] {
        var seen = Set<String>()
        return s.filter { seen.insert($0.id).inserted }
    }

    // MARK: Para el PC

    func exportJson() -> [String: Any] {
        ["playlists": playlists.map { ["id": $0.id, "name": $0.name, "songs": $0.songs.map(\.json)] as [String: Any] },
         "liked": liked.map(\.json),
         "history": history.prefix(50).map(\.json),
         "followed": followed.map { ["id": $0.id, "name": $0.name, "avatar": $0.thumb ?? ""] }]
    }
}

// MARK: - Descargas

@MainActor
final class Downloads: ObservableObject {
    static let shared = Downloads()

    private struct Item: Codable {
        let song: Song
        let file: String
        var secs: Double?
    }

    @Published private(set) var songs: [Song] = []
    @Published private(set) var progress: [String: Double] = [:]
    private var items: [String: Item] = [:]
    private var order: [String] = []
    private var queue: [Song] = []
    private var worker: Task<Void, Never>?
    private let index = Dirs.support.appendingPathComponent("downloads.json")

    private init() {
        if let d = try? Data(contentsOf: index), let l = try? JSONDecoder().decode([Item].self, from: d) {
            for i in l where FileManager.default.fileExists(atPath: Dirs.downloads.appendingPathComponent(i.file).path) {
                items[i.song.id] = i
                order.append(i.song.id)
            }
        }
        refresh()
    }

    private func refresh() { songs = order.compactMap { items[$0]?.song } }

    private func save() {
        if let d = try? JSONEncoder().encode(order.compactMap { items[$0] }) { try? d.write(to: index, options: .atomic) }
    }

    func has(_ id: String) -> Bool { items[id] != nil }
    func url(_ id: String) -> URL? {
        guard let i = items[id] else { return nil }
        let u = Dirs.downloads.appendingPathComponent(i.file)
        return FileManager.default.fileExists(atPath: u.path) ? u : nil
    }

    /// Duración de verdad (la que se lee de estos archivos sale al doble).
    func seconds(_ id: String) -> Double { items[id]?.secs ?? 0 }

    var bytes: Int64 {
        var total: Int64 = 0
        for i in items.values {
            let path = Dirs.downloads.appendingPathComponent(i.file).path
            let attrs = try? FileManager.default.attributesOfItem(atPath: path)
            total += (attrs?[.size] as? NSNumber)?.int64Value ?? 0
        }
        return total
    }

    /// "Artista - Título", sin caracteres que den problemas.
    nonisolated static func fileName(_ s: Song) -> String {
        let raw = s.artist.isEmpty || s.artist == "Desconocido" ? s.title : s.artist + " - " + s.title
        let bad = CharacterSet(charactersIn: "\\/:*?\"<>|%").union(.controlCharacters)
        var t = raw.components(separatedBy: bad).joined(separator: " ").replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
        t = String(t.trimmingCharacters(in: CharacterSet(charactersIn: " .")).prefix(100))
        return t.isEmpty ? tr("Canción ") + s.id : t
    }

    func download(_ list: [Song]) {
        let todo = list.filter { items[$0.id] == nil && progress[$0.id] == nil }
        guard !todo.isEmpty else { return }
        for s in todo { progress[s.id] = 0 }
        queue.append(contentsOf: todo)
        Toast.shared.show(tr("Descargando ") + songsLabel(todo.count))
        if worker == nil { worker = Task { await self.run() } }
    }

    private func run() async {
        while !queue.isEmpty {
            let s = queue.removeFirst()
            if progress[s.id] == nil { continue }
            if Prefs.shared.wifiOnly, Net.shared.onMobileData {
                Toast.shared.show(tr("Las descargas siguen cuando haya Wi-Fi"))
                while Prefs.shared.wifiOnly, Net.shared.onMobileData { try? await Task.sleep(nanoseconds: 5_000_000_000) }
                if progress[s.id] == nil { continue }
            }
            do { try await fetch(s) } catch {
                await StreamResolver.shared.invalidate(s.id)
                do { try await fetch(s) } catch { Toast.shared.show(tr("No se ha podido descargar «{0}»", s.title)) }
            }
            progress[s.id] = nil
        }
        worker = nil
    }

    private func fetch(_ s: Song) async throws {
        let info = try await StreamResolver.shared.info(s.id, best: true)
        let tmp = FileManager.default.temporaryDirectory.appendingPathComponent(s.id + ".part")
        FileManager.default.createFile(atPath: tmp.path, contents: nil)
        let h = try FileHandle(forWritingTo: tmp)
        defer { try? h.close(); try? FileManager.default.removeItem(at: tmp) }
        let chunk: Int64 = 1 << 20
        var pos: Int64 = 0
        // En trozos: si se pide entero, YouTube lo da muy despacio
        while true {
            if progress[s.id] == nil { throw CancellationError() }
            let (code, data) = try await HTTP.request(info.url, headers: ["Range": "bytes=\(pos)-\(pos + chunk - 1)"], timeout: 30)
            if code == 416 { break }
            guard code == 206 || code == 200 else { throw StreamError.unavailable("HTTP \(code)") }
            try h.write(contentsOf: data)
            pos += Int64(data.count)
            if info.size > 0 { progress[s.id] = min(1, Double(pos) / Double(info.size)) }
            if code == 200 || Int64(data.count) < chunk || (info.size > 0 && pos >= info.size) { break }
        }
        guard pos > 10_000, info.size == 0 || pos >= info.size else { throw StreamError.unavailable(tr("Incompleta")) }
        try h.synchronize()
        var name = Downloads.fileName(s) + ".m4a"
        if FileManager.default.fileExists(atPath: Dirs.downloads.appendingPathComponent(name).path) { name = Downloads.fileName(s) + " (" + s.id + ").m4a" }
        let dest = Dirs.downloads.appendingPathComponent(name)
        try? FileManager.default.removeItem(at: dest)
        try FileManager.default.copyItem(at: tmp, to: dest)
        var res = URLResourceValues()
        res.isExcludedFromBackup = true
        var d2 = dest
        try? d2.setResourceValues(res)
        items[s.id] = Item(song: s, file: name, secs: info.duration)
        order.insert(s.id, at: 0)
        refresh()
        save()
    }

    func remove(_ list: [Song]) {
        for s in list {
            progress[s.id] = nil
            if let i = items.removeValue(forKey: s.id) { try? FileManager.default.removeItem(at: Dirs.downloads.appendingPathComponent(i.file)) }
        }
        let ids = Set(list.map(\.id))
        queue.removeAll { ids.contains($0.id) }
        order.removeAll { ids.contains($0) }
        refresh()
        save()
    }
}

// MARK: - Recomendaciones

struct Mix: Identifiable, Hashable {
    let id: String
    let title: String
    let subtitle: String
    let songs: [Song]
    let color: Color
    var label: String
}

@MainActor
final class Recommender: ObservableObject {
    static let shared = Recommender()
    @Published private(set) var mixes: [Mix] = []
    @Published private(set) var because: (Song, [Song])?
    @Published private(set) var artists: [Artist] = []
    @Published private(set) var discover: [Song] = []
    /// Listas hechas con tus escuchas: para este rato, en repetición, cápsula del tiempo…
    @Published private(set) var made: [Mix] = []
    @Published private(set) var loading = false
    private var signature = ""
    private var mixDay: Int64 = -1

    private let colors: [UInt32] = [0xE8115B, 0x1E3264, 0x148A08, 0xBA5D07, 0x7358FF, 0x477D95]

    func refresh(force: Bool = false) async {
        let lib = Library.shared
        let sig = "\(lib.liked.count)/\(lib.playlists.reduce(0) { $0 + $1.songs.count })/\(lib.history.prefix(1).map(\.id))"
        rebuildMade()
        guard !loading, force || sig != signature else { return }
        let all = lib.liked + lib.history + lib.playlists.flatMap(\.songs)
        guard !all.isEmpty else {
            await loadStarter()
            return
        }
        signature = sig
        loading = true
        defer { loading = false }
        let known = Set(all.map(\.id))

        if let seed = lib.history.first, because?.0.id != seed.id {
            let sim = await YTMusic.radio(seed.id).map(\.song).filter { $0.id != seed.id }
            let ok = Hidden.shared.filter(sim)
            if !ok.isEmpty { because = (seed, Array(ok.prefix(20))) }
        }
        // Los mixes son los del día: si la app sigue abierta al cambiar de día, se rehacen
        if !mixes.isEmpty && !force && mixDay == Int64(floor(Date().timeIntervalSince1970 + Double(TimeZone.current.secondsFromGMT())) / 86400) { return }

        var weight: [String: Double] = [:], by: [String: [Song]] = [:]
        func count(_ l: [Song], _ w: Double) {
            for s in l {
                let k = s.primaryArtist.lowercased()
                if k.isEmpty || k == "desconocido" || Hidden.shared.has(s) { continue }
                weight[k, default: 0] += w
                by[k, default: []].append(s)
            }
        }
        count(lib.liked, 3)
        count(lib.history, 2)
        count(lib.playlists.flatMap(\.songs), 1)
        // Tus mixes (hasta 10) cambian cada día: los 5 artistas que más escuchas siempre tienen el suyo y los otros
        // 5 se turnan; ninguna canción sale en dos, y cada día parten de otra de tus canciones (otra radio) y lo de ayer va al final.
        let day = Int64(floor(Date().timeIntervalSince1970 + Double(TimeZone.current.secondsFromGMT())) / 86400)
        var dayRng = DayRandom(seed: UInt64(day) &* 7919 &+ 17)
        let yesterday = MixMemory.yesterday(day)
        let ranked = weight.sorted { $0.value != $1.value ? $0.value > $1.value : $0.key < $1.key }.map(\.key)
        let top = Array(ranked.prefix(5)) + Array(Array(ranked.dropFirst(5).prefix(14)).shuffled(using: &dayRng).prefix(5))
        var out: [Mix] = [], given = Set<String>()
        for (i, k) in top.enumerated() {
            guard let list = by[k], !list.isEmpty else { continue }
            let own = dedupe(list)
            guard let seed = Array(own.prefix(8)).randomElement(using: &dayRng) else { continue }
            var mixRng = DayRandom(seed: UInt64(day) &* 31 &+ UInt64(truncatingIfNeeded: k.utf8.reduce(5381) { ($0 &* 33) &+ Int($1) }))
            func freshFirst(_ l: [Song]) -> [Song] {
                let sh = l.shuffled(using: &mixRng)
                return sh.filter { !yesterday.contains($0.id) } + sh.filter { yesterday.contains($0.id) }
            }
            let radio = dedupe(Hidden.shared.filter(await YTMusic.radio(seed.id).map(\.song).filter { !known.contains($0.id) }))
            let songs = interleave(Array(freshFirst(own).prefix(12)), Array(freshFirst(radio.filter { !given.contains($0.id) }).prefix(28)))
            if songs.count < 8 { continue }
            given.formUnion(songs.map(\.id))
            let name = seed.primaryArtist
            var others: [String] = []
            for s in songs where s.primaryArtist.lowercased() != k && !others.contains(s.primaryArtist) { others.append(s.primaryArtist) }
            out.append(Mix(id: "mix-" + k, title: tr("Mix de ") + name, subtitle: ([name] + others.prefix(3)).joined(separator: ", ") + tr(" y más"),
                           songs: songs, color: Color(hex: colors[i % colors.count]), label: "Mix \(i + 1)"))
            mixes = out
        }
        if !out.isEmpty { MixMemory.save(day, out.flatMap { $0.songs.map(\.id) }); mixDay = day }
        var found: [Song] = [], arts: [Artist] = []
        for s in dedupe(lib.liked + lib.history).shuffled().prefix(4) {
            let (t, a) = await YTMusic.related(s.id)
            found += t.map(\.song).filter { !known.contains($0.id) }
            arts += a
        }
        discover = Array(dedupe(Hidden.shared.filter(found)).prefix(30))
        var seen = Set<String>()
        artists = Array(arts.filter { weight[$0.name.lowercased()] == nil && !Hidden.shared.has(artist: $0.name) && seen.insert($0.id).inserted }.prefix(12))
        await refreshWeekly(seeds: ranked.prefix(6).compactMap { by[$0]?.first }, known: known)
    }

    // MARK: Hecho con tus escuchas

    /// Lo marcado como «No me interesa» desaparece al momento de lo que ya está en pantalla.
    func dropHidden() {
        let h = Hidden.shared
        mixes = mixes.map { Mix(id: $0.id, title: $0.title, subtitle: $0.subtitle, songs: h.filter($0.songs), color: $0.color, label: $0.label) }.filter { $0.songs.count >= 5 }
        discover = h.filter(discover)
        artists = artists.filter { !h.has(artist: $0.name) }
        if let (s, l) = because { because = h.has(s) ? nil : (s, h.filter(l)) }
        rebuildMade()
    }

    func rebuildMade() {
        var out = Recommender.made(from: Library.shared.plays, now: Date())
        let w = Weekly.load()
        if w.discover.count >= 10 { out.append(Mix(id: "semanal", title: tr("Descubrimiento semanal"), subtitle: tr("Música nueva elegida para ti. Cambia cada lunes"), songs: w.discover, color: Color(hex: 0x7358FF), label: tr("Semanal"))) }
        if w.radar.count >= 5 { out.append(Mix(id: "radar", title: tr("Radar de novedades"), subtitle: tr("Lo último de tus artistas. Cambia cada viernes"), songs: w.radar, color: Color(hex: 0x148A08), label: tr("Radar"))) }
        made = out.map { Mix(id: $0.id, title: $0.title, subtitle: $0.subtitle, songs: Hidden.shared.filter($0.songs), color: $0.color, label: $0.label) }.filter { $0.songs.count >= 5 }
    }

    nonisolated static func made(from plays: [PlayEvent], now: Date, calendar: Calendar = .current) -> [Mix] {
        let ms = Int64(now.timeIntervalSince1970 * 1000), day: Int64 = 86_400_000
        /// Canciones por puntuación, de más a menos.
        func ranked(_ l: [PlayEvent], _ score: (PlayEvent) -> Double) -> [(song: Song, n: Int, last: Int64)] {
            var r: [String: (song: Song, n: Int, last: Int64, w: Double)] = [:]
            for e in l {
                let o = r[e.song.id]
                r[e.song.id] = (e.song, (o?.n ?? 0) + 1, max(o?.last ?? 0, e.at), (o?.w ?? 0) + score(e))
            }
            return r.values.sorted { $0.w != $1.w ? $0.w > $1.w : $0.song.id < $1.song.id }.map { ($0.song, $0.n, $0.last) }
        }
        var out: [Mix] = []
        // Lo que sueles poner a esta hora (±2 h), pesando más lo reciente
        let hour = calendar.component(.hour, from: now)
        let near = plays.filter { e in
            let d = abs(calendar.component(.hour, from: Date(timeIntervalSince1970: Double(e.at) / 1000)) - hour)
            return min(d, 24 - d) <= 2 && e.at > ms - 120 * day
        }
        let habit = ranked(near) { pow(0.5, Double(ms - $0.at) / Double(45 * day)) }.prefix(30).map(\.song)
        if habit.count >= 8 {
            let (name, tint): (String, UInt32) = (6..<14).contains(hour) ? (tr("Para esta mañana"), 0xBA5D07) : (14..<21).contains(hour) ? (tr("Para esta tarde"), 0xE8115B) : (tr("Para esta noche"), 0x1E3264)
            out.append(Mix(id: "ahora", title: name, subtitle: tr("Lo que sueles escuchar a estas horas"), songs: habit, color: Color(hex: tint), label: tr("Ahora")))
        }
        let month = ranked(plays.filter { $0.at > ms - 30 * day }) { _ in 1 }.filter { $0.n >= 2 }.prefix(30).map(\.song)
        if month.count >= 5 { out.append(Mix(id: "repeticion", title: tr("En repetición"), subtitle: tr("Las que más has escuchado este mes"), songs: month, color: Color(hex: 0x477D95), label: tr("Repetición"))) }
        let old = ranked(plays) { _ in 1 }.filter { $0.n >= 3 && $0.last < ms - 60 * day }.prefix(40).map(\.song)
        if old.count >= 8 { out.append(Mix(id: "capsula", title: tr("Cápsula del tiempo"), subtitle: tr("Las escuchabas mucho y hace tiempo que no suenan"), songs: old, color: Color(hex: 0x8D67AB), label: tr("Cápsula"))) }
        return out
    }

    /// Descubrimiento (lunes) y Radar (viernes): se hacen una vez por semana y se guardan.
    private func refreshWeekly(seeds: [Song], known: Set<String>) async {
        var w = Weekly.load()
        let monday = Weekly.key(weekday: 2), friday = Weekly.key(weekday: 6)
        var touched = false
        if w.discoverKey != monday, !seeds.isEmpty {
            var lists: [[Song]] = []
            for s in seeds { lists.append(Hidden.shared.filter(await YTMusic.radio(s.id).map(\.song).filter { !known.contains($0.id) }).shuffled()) }
            let before = Set(w.discover.map(\.id))
            let l = Array(dedupe((0..<8).flatMap { i in lists.compactMap { $0.indices.contains(i) ? $0[i] : nil } }).filter { !before.contains($0.id) }.prefix(30))
            if l.count >= 10 { w.discover = l; w.discoverKey = monday; touched = true }
        }
        if w.radarKey != friday, !Library.shared.followed.isEmpty {
            let year = Calendar.current.component(.year, from: Date())
            var l: [Song] = []
            for a in Library.shared.followed.prefix(12) {
                guard let p = await YTMusic.artist(a.id) else { continue }
                for r in (p.singles.prefix(2) + p.albums.prefix(1)) where (r.year ?? 0) >= year { l += await YTMusic.album(r.id).prefix(2) }
            }
            if !l.isEmpty { w.radar = Array(dedupe(l).prefix(40)); w.radarKey = friday; touched = true }
        }
        if touched { w.save(); rebuildMade() }
    }

    /// Sin nada tuyo todavía: algo para empezar.
    private func loadStarter() async {
        guard discover.isEmpty else { return }
        discover = await YTMusic.searchSongs("éxitos \(Calendar.current.component(.year, from: Date()))", limit: 24).map(\.song)
    }

    private func dedupe(_ l: [Song]) -> [Song] {
        var seen = Set<String>()
        return l.filter { seen.insert($0.id).inserted }
    }

    private func interleave(_ a: [Song], _ b: [Song]) -> [Song] {
        var out: [Song] = [], i = 0, j = 0
        while i < a.count || j < b.count {
            if i < a.count { out.append(a[i]); i += 1 }
            for _ in 0..<2 where j < b.count { out.append(b[j]); j += 1 }
        }
        return dedupe(out)
    }
}

// MARK: - Enlaces compartidos

enum SharedPlaylist {
    /// Playlist compartida desde una cuenta: su id y, si es una invitación para colaborar, la clave.
    struct Ref: Identifiable, Equatable {
        let id: String
        let key: String?
    }

    /// https://music.gomezcloud.es/p/<id>[?c=<clave>] o agomm://p/<id>[?c=<clave>], aunque venga con más texto.
    static func parseShare(_ text: String) -> Ref? {
        let re = try? NSRegularExpression(pattern: "(?:https?://([A-Za-z0-9.:-]+)|agomm:/)/p/([0-9A-Za-z]{10})(?![0-9A-Za-z])(?:/?\\?c=([0-9A-Za-z]{16})(?![0-9A-Za-z]))?")
        guard let m = re?.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) else { return nil }
        func part(_ i: Int) -> String? { Range(m.range(at: i), in: text).map { String(text[$0]) } }
        if let host = part(1)?.lowercased(), host != "music.gomezcloud.es", host != URL(string: ReleaseConfig.url)?.host { return nil }
        guard let id = part(2) else { return nil }
        return Ref(id: id, key: part(3))
    }

    static func link(_ name: String, _ songs: [Song]) -> String {
        var seen = Set<String>()
        let ids = songs.map(\.id).filter { seen.insert($0).inserted }.prefix(200).joined(separator: ",")
        let n = name.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? ""
        return "https://www.youtube.com/watch_videos?video_ids=\(ids)#agomm=\(n)"
    }

    static func parse(_ text: String) -> (String, [String])? {
        guard text.contains("watch_videos"), let r = text.range(of: "video_ids=[^#&\\s]+", options: .regularExpression) else { return nil }
        let ids = text[r].dropFirst("video_ids=".count).split(separator: ",").map(String.init).filter { $0.range(of: "^[A-Za-z0-9_-]{11}$", options: .regularExpression) != nil }
        guard !ids.isEmpty else { return nil }
        var name = tr("Playlist compartida")
        if let n = text.components(separatedBy: "#agomm=").dropFirst().first?.components(separatedBy: .whitespacesAndNewlines).first?
            .replacingOccurrences(of: "+", with: " ").removingPercentEncoding, !n.isEmpty { name = n }
        return (name, ids)
    }
}

// MARK: - Importar de Spotify

enum SpotifyImporter {
    private static let ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
    private static let queryHash = "21ea11a6ac75a5f3e01fd365d29c18e0a4a8b7dc09f89bbb5d73910190c6acaf"

    struct Item {
        let title: String
        let artist: String
        let seconds: Int
    }
    struct Result {
        let name: String
        let songs: [Song]
        let note: String?
    }
    struct Failure: LocalizedError {
        let errorDescription: String?
        init(_ s: String) { errorDescription = s }
    }

    static func isLink(_ t: String) -> Bool { match(t) != nil || t.contains("spotify.link/") }

    private static func match(_ t: String) -> (String, String)? {
        guard let re = try? NSRegularExpression(pattern: "(?:open\\.spotify\\.com/(?:intl-[a-z]+/)?|spotify:)(playlist|album)[/:]([A-Za-z0-9]{10,})"),
              let m = re.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)), let a = Range(m.range(at: 1), in: t), let b = Range(m.range(at: 2), in: t) else { return nil }
        return (String(t[a]), String(t[b]))
    }

    static func run(_ link: String, progress: @escaping @MainActor (Int, Int) -> Void) async throws -> Result {
        var target = match(link)
        if target == nil, let r = link.range(of: "https?://spotify\\.link/[A-Za-z0-9]+", options: .regularExpression), let u = URL(string: String(link[r])) {
            var q = URLRequest(url: u)
            q.setValue(ua, forHTTPHeaderField: "User-Agent")
            if let (data, resp) = try? await HTTP.session.data(for: q) { target = match(resp.url?.absoluteString ?? "") ?? match(String(decoding: data, as: UTF8.self)) }
        }
        guard let (type, id) = target else { throw Failure(tr("Ese enlace no parece de una playlist o disco de Spotify")) }
        guard let u = URL(string: "https://open.spotify.com/embed/\(type)/\(id)"), let (code, data) = try? await HTTP.request(u, headers: ["User-Agent": ua, "Accept-Language": "es-ES"]), code == 200 else {
            throw Failure(tr("No se ha podido leer Spotify. Prueba otra vez"))
        }
        let html = String(decoding: data, as: UTF8.self)
        guard let a = html.range(of: "<script id=\"__NEXT_DATA__\" type=\"application/json\">"), let b = html.range(of: "</script>", range: a.upperBound..<html.endIndex) else { throw Failure(tr("La playlist es privada o no existe")) }
        let state = J(text: String(html[a.upperBound..<b.lowerBound]))["props"]["pageProps"]["state"]
        let entity = state["data"]["entity"]
        guard entity.exists else { throw Failure(tr("La playlist es privada o no existe")) }
        let name = entity["name"].str ?? entity["title"].str ?? tr("Playlist de Spotify")
        let sub = entity["subtitle"].str ?? ""
        var items = entity["trackList"].arr.compactMap { t -> Item? in
            guard let title = t["title"].str, !title.isEmpty else { return nil }
            let who = t["subtitle"].str ?? ""
            return Item(title: title, artist: who.isEmpty ? sub : who, seconds: (t["duration"].int ?? 0) / 1000)
        }
        var note: String?
        if type == "playlist", items.count >= 100, let r = html.range(of: "\"accessToken\":\"[^\"]+\"", options: .regularExpression) {
            let token = String(html[r].dropFirst("\"accessToken\":\"".count).dropLast())
            let (full, complete, total) = await fullPlaylist(id, token)
            if full.count >= items.count { items = full }
            if !complete { note = total > items.count ? tr("Spotify solo ha dado {0} de {1} canciones", items.count, total) : tr("Spotify solo ha dado {0} canciones", items.count) }
        }
        guard !items.isEmpty else { throw Failure(tr("La playlist está vacía")) }
        return try await match(items, name: name, note: note, progress: progress)
    }

    /// Busca cada canción en YouTube Music (6 a la vez).
    static func match(_ items: [Item], name: String, note: String?, progress: @escaping @MainActor (Int, Int) -> Void) async throws -> Result {
        let total = items.count
        await progress(0, total)
        var found = [Song?](repeating: nil, count: total)
        var done = 0, next = 0
        await withTaskGroup(of: (Int, Song?).self) { g in
            func launch() {
                guard next < total else { return }
                let i = next
                let it = items[i]
                next += 1
                g.addTask { (i, await find(it)) }
            }
            for _ in 0..<6 { launch() }
            while let (i, s) = await g.next() {
                found[i] = s
                done += 1
                let d = done
                await progress(d, total)
                launch()
            }
        }
        var seen = Set<String>()
        let songs = found.compactMap { $0 }.filter { seen.insert($0.id).inserted }
        guard !songs.isEmpty else { throw Failure(tr("No se ha encontrado ninguna canción")) }
        let missing = found.filter { $0 == nil }.count
        let notes = [missing > 0 ? tr("{0} no encontradas", missing) : nil, note].compactMap { $0 }
        return Result(name: name, songs: songs, note: notes.isEmpty ? nil : notes.joined(separator: " · "))
    }

    private static func fullPlaylist(_ id: String, _ token: String) async -> ([Item], Bool, Int) {
        var out: [Item] = [], offset = 0, total = Int.max
        while offset < total, offset < 10_000 {
            let body: [String: Any] = [
                "variables": ["uri": "spotify:playlist:" + id, "offset": offset, "limit": 100, "enableWatchFeedEntrypoint": false] as [String: Any],
                "operationName": "fetchPlaylist",
                "extensions": ["persistedQuery": ["version": 1, "sha256Hash": queryHash] as [String: Any]]
            ]
            var page: J?
            for attempt in 0..<4 {
                guard let u = URL(string: "https://api-partner.spotify.com/pathfinder/v2/query"),
                      let (code, data) = try? await HTTP.request(u, method: "POST", headers: ["User-Agent": ua, "Authorization": "Bearer " + token, "Content-Type": "application/json", "app-platform": "WebPlayer"], body: jsonData(body)) else { break }
                if code == 429 { try? await Task.sleep(nanoseconds: UInt64(1_500_000_000 * (attempt + 1))); continue }
                if code == 200 { page = J(data: data)["data"]["playlistV2"]["content"] }
                break
            }
            guard let p = page, p["items"].exists else { return (out, false, total == Int.max ? 0 : total) }
            total = p["totalCount"].int ?? out.count
            out += p["items"].arr.compactMap { i -> Item? in
                let t = i["itemV2"]["data"]
                guard let n = t["name"].str, !n.isEmpty else { return nil }
                return Item(title: n, artist: t["artists"]["items"].arr.compactMap { $0["profile"]["name"].str }.joined(separator: ", "), seconds: (t["trackDuration"]["totalMilliseconds"].int ?? 0) / 1000)
            }
            offset += 100
        }
        return (out, true, total)
    }

    private static func norm(_ s: String) -> String {
        String(s.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: nil).lowercased().unicodeScalars.filter { CharacterSet.alphanumerics.contains($0) }.map(Character.init))
    }

    private static func find(_ it: Item) async -> Song? {
        let who = primaryArtistName(it.artist)
        let list = await YTMusic.searchSongs((who + " " + it.title).trimmingCharacters(in: .whitespaces), limit: 12)
        let base = it.title.components(separatedBy: " - ").first?.components(separatedBy: " (").first ?? it.title
        let nt = String(norm(base).prefix(24)), na = norm(who)
        let unwanted = ["live", "en vivo", "directo", "cover", "karaoke", "remix", "sped up", "slowed", "8d", "instrumental"].filter { !it.title.localizedCaseInsensitiveContains($0) }
        func score(_ i: Int, _ t: Track) -> Double {
            var s = -Double(i) * 0.15
            if !nt.isEmpty, norm(t.song.title).contains(nt) { s += 3 }
            if !na.isEmpty, norm(t.song.title + t.song.artist).contains(na) { s += 2 }
            if t.duration > 0, it.seconds > 0 {
                let d = abs(t.duration - it.seconds)
                s += d <= 4 ? 2.5 : d <= 15 ? 1 : d > 60 ? -2 : 0
            }
            if unwanted.contains(where: { t.song.title.localizedCaseInsensitiveContains($0) }) { s -= 3 }
            return s
        }
        let ranked = list.enumerated().map { ($0.element, score($0.offset, $0.element)) }
        guard let best = ranked.max(by: { $0.1 < $1.1 })?.0 else { return nil }
        return Song(id: best.song.id, title: it.title, artist: it.artist.isEmpty ? best.song.artist : it.artist, thumb: best.song.thumb)
    }
}

/// Azar con semilla (SplitMix64): el mismo día da siempre los mismos mixes, y otro día otros.
struct DayRandom: RandomNumberGenerator {
    private var state: UInt64
    init(seed: UInt64) { state = seed }
    mutating func next() -> UInt64 {
        state &+= 0x9E3779B97F4A7C15
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58476D1CE4E5B9
        z = (z ^ (z >> 27)) &* 0x94D049BB133111EB
        return z ^ (z >> 31)
    }
}

/// Lo que se hace una vez por semana.
struct Weekly: Codable {
    var discoverKey = ""
    var discover: [Song] = []
    var radarKey = ""
    var radar: [Song] = []

    private static let file = Dirs.support.appendingPathComponent("semanal.json")
    static func load() -> Weekly { (try? Data(contentsOf: file)).flatMap { try? JSONDecoder().decode(Weekly.self, from: $0) } ?? Weekly() }
    func save() { if let d = try? JSONEncoder().encode(self) { try? d.write(to: Weekly.file, options: .atomic) } }
    static func wipe() { try? FileManager.default.removeItem(at: file) }

    /// Fecha del último [weekday] (1 = domingo): cambia ese día.
    static func key(weekday: Int, now: Date = Date(), calendar c: Calendar = .current) -> String {
        let back = (c.component(.weekday, from: now) - weekday + 7) % 7
        let d = c.dateComponents([.year, .month, .day], from: c.date(byAdding: .day, value: -back, to: now) ?? now)
        return "\(d.year ?? 0)-\(d.month ?? 0)-\(d.day ?? 0)"
    }
}

/// Lo que salió en los mixes de ayer, para que hoy no sean los mismos.
enum MixMemory {
    private static let d = UserDefaults.standard
    static func yesterday(_ day: Int64) -> Set<String> {
        let stored = Int64(d.integer(forKey: "mix_day"))
        return Set(d.stringArray(forKey: stored < day ? "mix_ids" : "mix_prev") ?? [])
    }
    static func save(_ day: Int64, _ ids: [String]) {
        let prev = yesterday(day)
        d.set(Array(prev), forKey: "mix_prev")
        d.set(Array(Set(ids)), forKey: "mix_ids")
        d.set(Int(day), forKey: "mix_day")
    }
}
