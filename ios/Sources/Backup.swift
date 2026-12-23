import SwiftUI
import UniformTypeIdentifiers

// MARK: - Copia de seguridad

/// Tu biblioteca en un archivo. Restaurar solo añade lo que falte: no borra nada de lo que tengas,
/// y así también le llega a tu cuenta. Entiende además las copias hechas en Android.
@MainActor
enum Backup {
    struct Summary: Equatable { var playlists = 0, liked = 0, plays = 0 }
    static let format = "agommmusic-backup-ios"
    private static let d = UserDefaults.standard

    /// En Archivos → En mi iPhone → AgommMusic → Copia.
    static var file: URL {
        let u = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("Copia", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u.appendingPathComponent("AgommMusic-copia.json")
    }

    static var last: Date? { d.object(forKey: "backup_last") as? Date }

    static func data() -> Data {
        let l = Library.shared
        return jsonData([
            "format": format, "version": 1, "createdAt": nowMs(),
            "playlists": l.playlists.map { ["name": $0.name, "songs": $0.songs.map(\.json)] as [String: Any] },
            "liked": l.liked.map(\.json),
            "followed": l.followed.map { ["id": $0.id, "name": $0.name, "avatar": $0.thumb ?? ""] },
            "plays": l.plays.map { ["song": $0.song.json, "at": $0.at, "ms": $0.ms, "pc": $0.pc] as [String: Any] },
            "hidden": Hidden.shared.items.map { ["artist": $0.artist, "key": $0.key, "label": $0.label] as [String: Any] }
        ] as [String: Any])
    }

    @discardableResult
    static func save() -> Bool {
        let l = Library.shared
        // Biblioteca vacía (recién instalada): no se machaca una copia buena
        guard !l.playlists.isEmpty || !l.liked.isEmpty || !l.plays.isEmpty else { return false }
        guard (try? data().write(to: file, options: .atomic)) != nil else { return false }
        d.set(Date(), forKey: "backup_last")
        return true
    }

    /// Una vez por semana, siempre en el mismo archivo.
    static func saveIfDue() {
        guard Demo.screen == nil, Date().timeIntervalSince(last ?? .distantPast) > 7 * 86400 else { return }
        save()
    }

    static func restore(_ data: Data) throws -> Summary {
        let j = J(data: data)
        switch j["format"].str {
        case format:
            return merge(
                playlists: j["playlists"].arr.map { ($0["name"].str ?? "Playlist", $0["songs"].arr.compactMap { Song(json: $0) }) },
                liked: j["liked"].arr.compactMap { Song(json: $0) },
                followed: j["followed"].arr.compactMap { a in a["id"].str.map { Artist(id: $0, name: a["name"].str ?? "", thumb: a["avatar"].str) } },
                plays: j["plays"].arr.compactMap { p in Song(json: p["song"]).flatMap { s in p["at"].int64.map { PlayEvent(song: s, at: $0, ms: p["ms"].int64 ?? 0, pc: p["pc"].bool) } } },
                hidden: j["hidden"].arr.compactMap { h in h["key"].str.map { Hidden.Item(artist: h["artist"].bool, key: $0, label: h["label"].str ?? $0) } })
        case "agommmusic-backup":
            return android(j["tables"])
        default:
            throw Account.Problem(tr("Ese archivo no es una copia de AgommMusic"))
        }
    }

    private static func android(_ t: J) -> Summary {
        func song(_ r: J) -> Song? { Song(json: J(["id": r["song_id"].str ?? "", "t": r["title"].str ?? "", "a": r["artist"].str ?? "", "th": r["thumbnail_url"].str ?? ""])) }
        var by: [Int64: [Song]] = [:]
        for r in t["playlist_songs"].arr { if let p = r["playlist_id"].int64, let s = song(r) { by[p, default: []].append(s) } }
        return merge(
            playlists: t["playlists"].arr.compactMap { p in p["id"].int64.map { (p["name"].str ?? "Playlist", by[$0] ?? []) } },
            liked: t["liked_songs"].arr.sorted { ($0["timestamp"].int64 ?? 0) > ($1["timestamp"].int64 ?? 0) }.compactMap(song),
            followed: [],
            plays: t["play_events"].arr.compactMap { r in song(r).flatMap { s in r["timestamp"].int64.map { PlayEvent(song: s, at: $0, ms: r["listened_ms"].int64 ?? 0, pc: false) } } }.filter { $0.ms >= 10_000 },
            hidden: t["hidden_items"].arr.compactMap { h in h["item_key"].str.map { Hidden.Item(artist: (h["type"].str ?? "").lowercased().contains("artist"), key: $0, label: h["label"].str ?? $0) } })
    }

    private static func merge(playlists: [(String, [Song])], liked: [Song], followed: [Artist], plays: [PlayEvent], hidden: [Hidden.Item]) -> Summary {
        let l = Library.shared
        var r = Summary()
        for (name, songs) in playlists.reversed() {
            if let p = l.playlists.first(where: { $0.name == name }) {
                let have = Set(p.songs.map(\.id)), new = songs.filter { !have.contains($0.id) }
                if !new.isEmpty { l.add(new, to: p.id); r.playlists += 1 }
            } else {
                l.create(name, songs: songs)
                r.playlists += 1
            }
        }
        for s in liked.reversed() where !l.isLiked(s.id) { l.setLiked(s, true); r.liked += 1 }
        for a in followed where !l.isFollowing(a.id) { l.follow(a, true) }
        let before = l.plays.count
        l.addPcPlays(plays)
        r.plays = max(0, l.plays.count - before)
        if !hidden.isEmpty { Hidden.shared.add(hidden) }
        return r
    }
}

struct BackupView: View {
    @State private var picking = false
    @State private var last = Backup.last
    @State private var message: String?

    var body: some View {
        List {
            Section {
                button("externaldrive.badge.checkmark", tr("Hacer la copia ahora"), last.map { tr("Última: ") + $0.formatted(date: .abbreviated, time: .shortened) } ?? tr("Aún no hay copia")) {
                    message = Backup.save() ? tr("Copia hecha") : tr("Tu biblioteca está vacía: no hay nada que copiar")
                    last = Backup.last
                }
                if last != nil, FileManager.default.fileExists(atPath: Backup.file.path) {
                    ShareLink(item: Backup.file) { label("square.and.arrow.up", tr("Guardar o enviar la copia"), tr("A iCloud Drive, a otro móvil…")) }.listRowBackground(Color.elevated)
                }
                button("arrow.counterclockwise", tr("Restaurar copia"), tr("Añade lo que falte; no borra nada de lo que tienes. Vale también una de Android")) { picking = true }
            } footer: {
                Text(tr("Se hace sola una vez por semana, en Archivos → AgommMusic → Copia. Si borras la app se borra con ella: guárdala también fuera. Lleva tus playlists, me gusta, artistas, escuchas y lo que no te interesa; no el audio descargado.")).font(.fig(13)).foregroundColor(.sub)
            }
            if let message { Text(message).font(.fig(14)).foregroundColor(.white).listRowBackground(Color.clear) }
        }
        .scrollContentBackground(.hidden).background(Color.panel.ignoresSafeArea())
        .navigationTitle(tr("Copia de seguridad")).navigationBarTitleDisplayMode(.inline)
        .fileImporter(isPresented: $picking, allowedContentTypes: [.json]) { r in
            do {
                let s = try Backup.restore(readPicked(try r.get()))
                message = tr("Restaurado: {0} playlists, {1} me gusta y {2} escuchas nuevas", s.playlists, s.liked, s.plays)
            } catch { message = error.localizedDescription }
        }
    }

    private func label(_ icon: String, _ title: String, _ sub: String) -> some View {
        HStack(spacing: 14) {
            Image(systemName: icon).font(.system(size: 18)).foregroundColor(.accentGreen).frame(width: 28)
            VStack(alignment: .leading, spacing: 2) { Text(title).font(.fig(16, .semibold)).foregroundColor(.white); Text(sub).font(.fig(13)).foregroundColor(.sub) }
        }
        .padding(.vertical, 3)
    }
    private func button(_ icon: String, _ title: String, _ sub: String, _ a: @escaping () -> Void) -> some View {
        Button(action: a) { label(icon, title, sub) }.listRowBackground(Color.elevated)
    }
}

/// Lee un archivo elegido en Archivos (hay que pedir permiso para tocarlo).
func readPicked(_ u: URL) throws -> Data {
    let ok = u.startAccessingSecurityScopedResource()
    defer { if ok { u.stopAccessingSecurityScopedResource() } }
    return try Data(contentsOf: u)
}

// MARK: - CSV de Exportify

enum CSV {
    /// Filas de un CSV con comillas, comas y saltos de línea dentro de los campos.
    static func parse(_ text: String) -> [[String]] {
        var rows: [[String]] = [], row: [String] = [], field = "", quoted = false
        let c = Array(text.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n"))
        var i = 0
        while i < c.count {
            let x = c[i]
            if quoted {
                if x == "\"" { if i + 1 < c.count, c[i + 1] == "\"" { field.append("\""); i += 1 } else { quoted = false } } else { field.append(x) }
            } else if x == "\"" { quoted = true } else if x == "," { row.append(field); field = "" } else if x == "\n" {
                row.append(field)
                if row.contains(where: { !$0.isEmpty }) { rows.append(row) }
                row = []; field = ""
            } else { field.append(x) }
            i += 1
        }
        row.append(field)
        if row.contains(where: { !$0.isEmpty }) { rows.append(row) }
        return rows
    }

    /// Canciones de un archivo de Exportify (exportify.app): «Track Name», «Artist Name(s)» y «Duration (ms)».
    static func exportify(_ text: String) throws -> [SpotifyImporter.Item] {
        let rows = parse(text.hasPrefix("\u{FEFF}") ? String(text.dropFirst()) : text)
        guard rows.count > 1 else { throw SpotifyImporter.Failure(tr("El archivo está vacío o no es de Exportify")) }
        let head = rows[0].map { $0.trimmingCharacters(in: .whitespaces).lowercased() }
        func col(_ n: String...) -> Int? { head.firstIndex { n.contains($0) } }
        guard let title = col("track name", "name", "title", "nombre de la canción") else { throw SpotifyImporter.Failure(tr("No parece un archivo de Exportify: falta la columna «Track Name»")) }
        let artist = col("artist name(s)", "artist name", "artists", "artist", tr("artista")), ms = col("duration (ms)", "duration_ms")
        func at(_ r: [String], _ i: Int?) -> String { i.flatMap { r.indices.contains($0) ? r[$0].trimmingCharacters(in: .whitespaces) : nil } ?? "" }
        let items = rows.dropFirst().compactMap { r -> SpotifyImporter.Item? in
            let t = at(r, title)
            guard !t.isEmpty else { return nil }
            let who = at(r, artist).split(whereSeparator: { $0 == ";" || $0 == "," }).map { $0.trimmingCharacters(in: .whitespaces) }.joined(separator: ", ")
            return .init(title: t, artist: who, seconds: (Int(at(r, ms)) ?? 0) / 1000)
        }
        guard !items.isEmpty else { throw SpotifyImporter.Failure(tr("El archivo está vacío o no es de Exportify")) }
        return items
    }
}
