import BackgroundTasks
import Foundation
import UserNotifications

// MARK: - Estrenos de los artistas que sigues

/// Dos veces al día, si se puede, mira si han sacado algo nuevo: lo pone arriba en «Estrenos de tus artistas» y avisa.
/// La primera vez que mira un artista solo apunta lo que ya tenía (no avisa de lo antiguo).
@MainActor
enum NewReleases {
    static var playlistName: String { tr("Estrenos de tus artistas") }
    static let taskId = "com.agomm.music.estrenos"
    private static let d = UserDefaults.standard
    private static var running = false

    static func checkIfDue() async {
        guard Demo.screen == nil, Date().timeIntervalSince1970 - d.double(forKey: "rel_last") > 12 * 3600 else { return }
        await check(limit: 30, pause: 1500)
    }

    /// Cada artista se deja terminado antes de pasar al siguiente: iOS puede cortar la tarea en cualquier momento.
    static func check(limit: Int, pause: UInt64) async {
        let artists = Library.shared.followed
        guard !artists.isEmpty, !running else { return }
        running = true
        defer { running = false }
        let start = d.integer(forKey: "rel_cursor") % artists.count
        let batch = (artists.dropFirst(start) + artists.prefix(start)).prefix(limit)
        var seen = d.dictionary(forKey: "rel_seen") as? [String: [String]] ?? [:]
        let year = Calendar.current.component(.year, from: Date())
        for (i, a) in batch.enumerated() {
            if Task.isCancelled { return }
            if let p = await YTMusic.artist(a.id) {
                let all = p.singles + p.albums
                let new = fresh(all, seen: seen[a.id], year: year)
                if !new.isEmpty { await publish(a, new) }
                seen[a.id] = Array(Set((seen[a.id] ?? []) + all.map(\.id)))
                d.set(seen, forKey: "rel_seen")
            }
            d.set((start + i + 1) % artists.count, forKey: "rel_cursor")
            try? await Task.sleep(nanoseconds: pause * 1_000_000)
        }
        d.set(Date().timeIntervalSince1970, forKey: "rel_last")
    }

    nonisolated static func fresh(_ all: [Release], seen: [String]?, year: Int) -> [Release] {
        guard let seen else { return [] }
        let s = Set(seen)
        return all.filter { !s.contains($0.id) && ($0.year ?? year) >= year - 1 }
    }

    private static func publish(_ a: Artist, _ new: [Release]) async {
        var songs: [Song] = []
        for r in new { songs += await YTMusic.album(r.id) }
        let saved = addToPlaylist(songs)
        guard Prefs.shared.releaseAlerts else { return }
        let c = UNMutableNotificationContent()
        c.title = new.count == 1 ? tr("Nuevo {0} de {1}", new[0].isSingle ? tr("sencillo") : tr("disco"), a.name) : tr("{0} estrenos de {1}", new.count, a.name)
        c.body = new.map(\.title).joined(separator: " · ") + (saved ? tr("\nYa está en tu playlist «{0}»", playlistName) : "")
        c.sound = .default
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "estreno_" + new[0].id, content: c, trigger: nil))
    }

    /// Arriba de la playlist. Si la borraste, no se vuelve a crear; si la hizo el Android, se usa la misma.
    private static func addToPlaylist(_ songs: [Song]) -> Bool {
        guard !songs.isEmpty else { return false }
        let lib = Library.shared
        let saved = Int64(d.integer(forKey: "rel_playlist"))
        let id: Int64
        if let p = lib.playlist(saved) ?? lib.playlists.first(where: { $0.name == playlistName }) { id = p.id } else if saved > 0 { return false } else { id = lib.create(playlistName) }
        d.set(Int(id), forKey: "rel_playlist")
        let current = lib.playlist(id)?.songs ?? [], have = Set(current.map(\.id))
        let new = songs.filter { !have.contains($0.id) }
        guard !new.isEmpty else { return true }
        lib.add(new, to: id)
        lib.reorder(id, ids: (new + current).map(\.id), fromPc: false)
        return true
    }

    // MARK: Permisos y tarea de fondo

    static func setAlerts(_ on: Bool) async {
        guard on else { Prefs.shared.releaseAlerts = false; return }
        let ok = (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])) ?? false
        Prefs.shared.releaseAlerts = ok
        if !ok { Toast.shared.show(tr("Activa las notificaciones de AgommMusic en Ajustes del iPhone")) }
    }

    /// La primera vez que sigues a un artista se pregunta si quieres avisos.
    static func followed() {
        guard !d.bool(forKey: "rel_asked"), Demo.screen == nil else { return }
        d.set(true, forKey: "rel_asked")
        Task { await setAlerts(true) }
    }

    /// iOS decide cuándo la hace (depende de cuánto uses la app).
    nonisolated static func schedule() {
        let r = BGAppRefreshTaskRequest(identifier: taskId)
        r.earliestBeginDate = Date().addingTimeInterval(12 * 3600)
        try? BGTaskScheduler.shared.submit(r)
    }

    static func wipe() { for k in ["rel_seen", "rel_cursor", "rel_last", "rel_playlist"] { d.removeObject(forKey: k) } }
}
