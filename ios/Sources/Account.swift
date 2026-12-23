import CommonCrypto
import CryptoKit
import Foundation
import SwiftUI
import UIKit

// MARK: - Cuenta

/// Tu cuenta de AgommMusic (la misma que en Android y en el PC). La contraseña no sale del iPhone:
/// se manda su huella lenta (PBKDF2, igual en las tres apps). La sesión va en el llavero.
@MainActor
final class Account: ObservableObject {
    static let shared = Account()

    @Published private(set) var email: String?
    /// El administrador puso una contraseña temporal: hay que poner una nueva antes de seguir.
    @Published private(set) var mustChange = false

    struct Problem: LocalizedError {
        let errorDescription: String?
        init(_ s: String) { errorDescription = s }
    }

    private var token: String?
    private let d = UserDefaults.standard

    private init() {
        token = AccountKeychain.get("session")
        email = token != nil ? d.string(forKey: "acc_email") : nil
        mustChange = token != nil && d.bool(forKey: "acc_must")
    }

    /// Hace falta entrar (y no son las capturas automáticas).
    var needsGate: Bool { (email == nil || mustChange) && !ReleaseConfig.url.isEmpty && (Demo.screen == nil || Demo.screen == "gate") }

    // MARK: Red

    /// PBKDF2-HMAC-SHA256, 100.000 vueltas, sal = "agommmusic|" + correo (idéntico en Android y PC).
    nonisolated static func pwHash(_ mail: String, _ password: String) -> String {
        let salt = Array(("agommmusic|" + mail.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()).utf8)
        var out = [UInt8](repeating: 0, count: 32)
        // La contraseña va como texto C (UTF-8); su longitud en bytes
        let r = CCKeyDerivationPBKDF(CCPBKDFAlgorithm(kCCPBKDF2), password, password.utf8.count, salt, salt.count,
                                     CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), 100_000, &out, 32)
        if r != 0 { return "" }
        return out.map { String(format: "%02x", $0) }.joined()
    }

    nonisolated static func sign(_ path: String) -> String {
        let ts = String(nowMs())
        let mac = HMAC<SHA256>.authenticationCode(for: Data((ts + "\n" + path).utf8), using: SymmetricKey(data: Data(ReleaseConfig.key.utf8)))
        return ts + "." + mac.map { String(format: "%02x", $0) }.joined()
    }

    /// Para abrir una conexión continua con el servidor (Jam). nil = sin sesión.
    func socketHeaders(_ path: String) -> [String: String]? {
        token.map { ["x-agomm": Account.sign(path), "Authorization": "Bearer " + $0, "User-Agent": "AgommMusic-iPhone"] }
    }

    /// POST firmado (y con la sesión si [auth]). Devuelve (código, JSON).
    func post(_ path: String, _ body: [String: Any], auth: Bool = false, timeout: TimeInterval = 40) async throws -> (Int, J) {
        guard let u = URL(string: ReleaseConfig.url + path) else { throw Problem(tr("Sin servidor")) }
        var h = ["x-agomm": Account.sign(path), "Content-Type": "application/json", "User-Agent": "AgommMusic-iPhone"]
        if auth, let t = token { h["Authorization"] = "Bearer " + t }
        let (c, data) = try await HTTP.request(u, method: "POST", headers: h, body: jsonData(body), timeout: timeout)
        return (c, J(data: data))
    }

    private func fail(_ c: Int, _ j: J) -> Problem {
        switch j["error"].str ?? "" {
        case "bad": return Problem(tr("Correo o contraseña incorrectos"))
        case "exists": return Problem(tr("Ese correo ya tiene cuenta: inicia sesión"))
        case "slow": return Problem(tr("Demasiados intentos. Espera un minuto"))
        case "mail": return Problem(tr("La recuperación por correo aún no está activada"))
        case "code": return Problem(tr("Código incorrecto o caducado"))
        case "auth": return Problem(tr("La sesión ha caducado: vuelve a iniciar sesión"))
        default: return Problem(tr("No se ha podido conectar con el servidor ({0})", c))
        }
    }

    private func checkEmail(_ e: String) throws {
        if e.trimmingCharacters(in: .whitespaces).range(of: "^[^\\s@]+@[^\\s@]+\\.[A-Za-z]{2,}$", options: .regularExpression) == nil { throw Problem(tr("Ese correo no parece válido")) }
    }
    private func checkPassword(_ p: String) throws { if p.count < 8 { throw Problem(tr("La contraseña tiene que tener al menos 8 caracteres")) } }

    private func session(_ c: Int, _ j: J) throws {
        guard c == 200, let t = j["token"].str, !t.isEmpty else { throw fail(c, j) }
        token = t
        _ = AccountKeychain.set("session", t)
        email = j["email"].str
        mustChange = j["mustChange"].bool
        d.set(email, forKey: "acc_email")
        d.set(mustChange, forKey: "acc_must")
    }

    // MARK: Acciones

    func register(_ mail: String, _ pw: String) async throws {
        try checkEmail(mail); try checkPassword(pw)
        let h = await Task.detached { Account.pwHash(mail, pw) }.value
        let (c, j) = try await post("/acc/register", ["email": mail.trimmingCharacters(in: .whitespaces), "pw": h, "device": Presence.deviceName])
        try session(c, j)
    }

    func login(_ mail: String, _ pw: String) async throws {
        try checkEmail(mail)
        let h = await Task.detached { Account.pwHash(mail, pw) }.value
        let (c, j) = try await post("/acc/login", ["email": mail.trimmingCharacters(in: .whitespaces), "pw": h, "device": Presence.deviceName])
        try session(c, j)
    }

    func forgot(_ mail: String) async throws {
        try checkEmail(mail)
        let (c, j) = try await post("/acc/forgot", ["email": mail.trimmingCharacters(in: .whitespaces)])
        if c != 200 { throw fail(c, j) }
    }

    func reset(_ mail: String, code: String, _ pw: String) async throws {
        try checkEmail(mail); try checkPassword(pw)
        let h = await Task.detached { Account.pwHash(mail, pw) }.value
        let (c, j) = try await post("/acc/reset", ["email": mail.trimmingCharacters(in: .whitespaces), "code": code, "pw": h, "device": Presence.deviceName])
        try session(c, j)
    }

    func changePassword(_ pw: String) async throws {
        guard let mail = email else { throw Problem(tr("Inicia sesión primero")) }
        try checkPassword(pw)
        let h = await Task.detached { Account.pwHash(mail, pw) }.value
        let (c, j) = try await post("/acc/password", ["pw": h], auth: true)
        if c == 401 { expired() }
        if c != 200 { throw fail(c, j) }
        mustChange = false
        d.set(false, forKey: "acc_must")
    }

    func deleteAccount(_ pw: String) async throws {
        guard let mail = email else { throw Problem(tr("Inicia sesión primero")) }
        let h = await Task.detached { Account.pwHash(mail, pw) }.value
        let (c, j) = try await post("/acc/delete", ["pw": h], auth: true)
        if c != 200 { throw fail(c, j) }
        AccountSync.shared.wipeLocal()
        clearLocal()
    }

    /// Primero se manda lo pendiente; luego la biblioteca de este iPhone se vacía (está en tu cuenta).
    func logout() async throws {
        guard await AccountSync.shared.sync(full: false) == AccountSync.ok else {
            throw Problem(tr("No se ha podido sincronizar. Conéctate a internet antes de cerrar sesión para no perder cambios"))
        }
        await PcLink.shared.forgetAccount()
        _ = try? await post("/acc/logout", [:], auth: true, timeout: 10)
        AccountSync.shared.wipeLocal()
        clearLocal()
    }

    /// La sesión ya no vale: vuelve la pantalla de entrar.
    func expired() { clearLocal() }

    private func clearLocal() {
        token = nil
        _ = AccountKeychain.set("session", nil)
        email = nil
        mustChange = false
        d.removeObject(forKey: "acc_email")
        d.removeObject(forKey: "acc_must")
    }
}

/// Llavero del iPhone (la sesión no se guarda a la vista).
enum AccountKeychain {
    private static func query(_ k: String) -> [String: Any] { [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "agomm.account", kSecAttrAccount as String: k] }

    static func set(_ k: String, _ v: String?) -> Bool {
        SecItemDelete(query(k) as CFDictionary)
        guard let v else { return true }
        var q = query(k)
        q[kSecValueData as String] = Data(v.utf8)
        q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        return SecItemAdd(q as CFDictionary, nil) == errSecSuccess
    }

    static func get(_ k: String) -> String? {
        var q = query(k)
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var out: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let d = out as? Data else { return nil }
        return String(data: d, encoding: .utf8)
    }
}

// MARK: - Sincronizar la biblioteca

/// Una vez al día al abrir la app (y al entrar), o con «Sincronizar ahora». Protocolo: AgommRelease/SYNC.md.
@MainActor
final class AccountSync: ObservableObject {
    static let shared = AccountSync()
    static var ok: String { tr("Sincronizado") }

    @Published private(set) var syncing = false
    @Published private(set) var lastSync: Date?
    @Published private(set) var pendingCount = 0

    private let d = UserDefaults.standard
    private var pending: [[String: Any]] = []
    /// Id de texto de cada playlist en la cuenta → número en este iPhone.
    private var uids: [String: Int64] = [:]
    /// Playlists compartidas (por su id en la cuenta).
    @Published private(set) var shares: [String: ShareInfo] = [:]
    /// Cuántos de [pending] se están mandando ahora mismo: a esos no se les puede añadir nada.
    private var sending = 0
    private var soon: Task<Void, Never>?
    private var lastRefresh = Date.distantPast

    struct ShareInfo: Equatable {
        let id: String
        let own: Bool
        let people: Int
        var json: [String: Any] { ["id": id, "own": own, "n": people] }
        init?(_ o: J) {
            guard let i = o["id"].str, !i.isEmpty else { return nil }
            id = i
            own = o["own"].bool
            people = o["n"].int ?? 1
        }
        /// «Compartida» o «Colaborativa · 3 personas».
        var label: String { people > 1 ? tr("Colaborativa · {0} personas", people) : tr("Compartida") }
    }
    struct ShareLinks { let url: String; let collab: String? }
    private let file = Dirs.support.appendingPathComponent("account_sync.json")

    private init() {
        if let data = try? Data(contentsOf: file), let o = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            pending = o["pending"] as? [[String: Any]] ?? []
            for (k, v) in o["uids"] as? [String: Any] ?? [:] { if let n = (v as? NSNumber)?.int64Value { uids[k] = n } }
            for (k, v) in o["shared"] as? [String: Any] ?? [:] { shares[k] = ShareInfo(J(v)) }
        }
        pendingCount = pending.count
        let last = d.double(forKey: "acc_last")
        lastSync = last > 0 ? Date(timeIntervalSince1970: last / 1000) : nil
    }

    private func save() {
        pendingCount = pending.count
        let o: [String: Any] = ["pending": pending, "uids": uids, "shared": shares.mapValues(\.json)]
        try? jsonData(o).write(to: file, options: .atomic)
    }

    var device: String {
        if let v = d.string(forKey: "acc_dev") { return v }
        let v = UUID().uuidString.lowercased()
        d.set(v, forKey: "acc_dev")
        return v
    }

    func uid(_ id: Int64) -> String {
        if let k = uids.first(where: { $0.value == id })?.key { return k }
        let k = UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased()
        uids[k] = id
        save()
        return k
    }

    private func localId(_ uid: String) -> Int64? { uids[uid].flatMap { id in Library.shared.playlist(id) != nil ? id : nil } }

    // MARK: Cambios hechos aquí

    func emit(_ op: [String: Any]) {
        guard Account.shared.email != nil else { return }
        if op["type"] as? String == "played", let s = op["song"] as? [String: Any] {
            if pending.count > sending, var last = pending.last, last["type"] as? String == "played" {
                var list = (last["songs"] as? [[String: Any]] ?? []).filter { $0["id"] as? String != s["id"] as? String }
                list.append(s)
                last["songs"] = Array(list.suffix(100))
                pending[pending.count - 1] = last
            } else {
                pending.append(["type": "played", "songs": [s]])
            }
        } else {
            pending.append(op)
        }
        save()
        // En una playlist compartida los cambios se mandan enseguida (los demás los ven antes)
        if let u = op["pl"] as? String, shares[u] != nil { syncSoon() }
    }

    // MARK: Sincronizar

    /// Al abrir la app: si este iPhone aún no subió lo suyo, o si hace más de un día.
    func syncIfDue() {
        guard Account.shared.email != nil, !Account.shared.mustChange, !syncing else { return }
        if !d.bool(forKey: "acc_merged") { Task { await firstSync() }; return }
        Task {
            if Date().timeIntervalSince(lastSync ?? .distantPast) >= 24 * 3600 { await sync() } else { await flushShared() }
            // Cada vez que abres la app: dónde está tu PC (vincularse solo, sin QR)
            await PcLink.shared.linkWithAccount()
        }
    }

    /// Justo después de entrar: lo de este iPhone se suma a la cuenta y se trae la biblioteca entera.
    @discardableResult
    func firstSync() async -> String {
        let lib = Library.shared
        let library: [String: Any] = [
            "playlists": lib.playlists.map { ["id": uid($0.id), "name": $0.name, "songs": $0.songs.map(\.json)] as [String: Any] },
            "liked": lib.liked.map(\.json),
            "history": lib.history.prefix(100).map(\.json),
            "followed": lib.followed.map { ["id": $0.id, "name": $0.name, "avatar": $0.thumb ?? ""] }
        ]
        pending = [["type": "merge", "library": library]]
        save()
        d.set(0, forKey: "acc_since"); d.set(0, forKey: "acc_psince"); d.set(0, forKey: "acc_playAt")
        let r = await sync()
        if r == AccountSync.ok { d.set(true, forKey: "acc_merged") }
        await PcLink.shared.linkWithAccount()
        return r
    }

    /// Manda lo pendiente y trae lo de tus otros dispositivos. Devuelve [ok] o el problema.
    @discardableResult
    func sync(full: Bool = true) async -> String {
        guard Account.shared.email != nil else { return tr("Inicia sesión primero") }
        if syncing { return tr("Ya se está sincronizando") }
        syncing = true
        defer { syncing = false }
        do {
            try await run(full)
            return AccountSync.ok
        } catch let e as Account.Problem {
            return e.errorDescription ?? tr("No se ha podido sincronizar")
        } catch {
            return tr("No se ha podido conectar con el servidor")
        }
    }

    private func run(_ fullFirst: Bool) async throws {
        let lib = Library.shared
        var askFull = fullFirst
        for _ in 0..<300 {
            var batch: [[String: Any]] = []
            for (i, op) in pending.enumerated() {
                if op["type"] as? String == "merge" && !batch.isEmpty { break }
                var o = op
                o["cid"] = i
                batch.append(o)
                if op["type"] as? String == "merge" || batch.count >= 10 { break }
            }
            sending = batch.count
            defer { sending = 0 }
            let playAt = Int64(d.integer(forKey: "acc_playAt"))
            let own = Array(lib.plays.filter { !$0.pc && $0.at > playAt }.sorted { $0.at < $1.at }.prefix(500))
            let plays = own.map { ["id": device + "-" + String($0.at), "at": $0.at, "ms": $0.ms, "song": $0.song.json] as [String: Any] }
            let body: [String: Any] = ["dev": device, "since": d.integer(forKey: "acc_since"), "psince": d.integer(forKey: "acc_psince"),
                                       "full": askFull, "ops": batch, "plays": plays]
            let (c, r) = try await Account.shared.post("/acc/lib", body, auth: true, timeout: 60)
            if c == 401 { Account.shared.expired(); throw Account.Problem(tr("La sesión ha caducado: vuelve a iniciar sesión")) }
            guard c == 200, r.exists else { throw Account.Problem(tr("No se ha podido sincronizar ({0})", c)) }
            askFull = false
            pending.removeFirst(min(batch.count, pending.count))
            sending = 0
            save()
            if let last = own.last { d.set(Int(last.at), forKey: "acc_playAt") }

            var needFull = false
            if r["snapshot"].exists { applySnapshot(r["snapshot"]) }
            for op in r["ops"].arr { if apply(op) { needFull = true } }
            lib.addPcPlays(r["plays"].arr.compactMap { o -> PlayEvent? in
                guard let s = Song(json: o["song"]), let at = o["at"].int64 else { return nil }
                return PlayEvent(song: s, at: at, ms: min(max(o["ms"].int64 ?? 0, 0), 6 * 3_600_000), pc: true)
            })
            if let s = r["seq"].int { d.set(s, forKey: "acc_since") }
            if let s = r["pseq"].int { d.set(s, forKey: "acc_psince") }
            let more = r["more"].bool || r["pmore"].bool || own.count >= 500 || !pending.isEmpty
            if needFull { askFull = true }
            if !more && !needFull { break }
        }
        lastSync = Date()
        d.set(Double(nowMs()), forKey: "acc_last")
    }

    /// La biblioteca de la cuenta pasa a este iPhone; lo hecho aquí sin mandar se vuelve a aplicar encima.
    func applySnapshot(_ s: J) {
        let lib = Library.shared
        var lists: [Playlist] = []
        var keep: [String: Int64] = [:]
        var sh: [String: ShareInfo] = [:]
        for p in s["playlists"].arr {
            guard let u = p["id"].str, !u.isEmpty else { continue }
            let id = uids[u] ?? lib.allocId()
            keep[u] = id
            sh[u] = ShareInfo(p["sh"])
            let name = p["name"].str ?? ""
            lists.append(Playlist(id: id, name: name.isEmpty ? "Playlist" : name, songs: p["songs"].arr.compactMap { Song(json: $0) }))
        }
        uids = keep
        if shares != sh { shares = sh }
        save()
        let followed = s["followed"].arr.compactMap { o -> Artist? in
            guard let id = o["id"].str, !id.isEmpty else { return nil }
            let av = o["avatar"].str ?? ""
            return Artist(id: id, name: o["name"].str ?? "", thumb: av.hasPrefix("https://") ? av : nil)
        }
        lib.replaceAll(playlists: lists, liked: s["liked"].arr.compactMap { Song(json: $0) }, history: s["history"].arr.compactMap { Song(json: $0) }, followed: followed)
        for op in pending where op["type"] as? String != "merge" { _ = apply(J(op)) }
    }

    /// Un cambio de otro dispositivo. Devuelve true si hay que pedir la biblioteca entera.
    private func apply(_ op: J) -> Bool {
        let lib = Library.shared
        let u = op["pl"].str ?? ""
        let pid = u.isEmpty ? nil : localId(u)
        let songs = op["songs"].arr.compactMap { Song(json: $0) } + [Song(json: op["song"])].compactMap { $0 }
        switch op["type"].str ?? "" {
        case "refresh": return true
        case "create":
            if pid == nil, !u.isEmpty {
                let n = op["name"].str ?? ""
                uids[u] = lib.create(n.isEmpty ? "Playlist" : n, fromPc: true)
                save()
            }
        case "rename": if let pid { lib.rename(pid, op["name"].str ?? "", fromPc: true) }
        case "delete": if let pid { lib.delete(pid, fromPc: true) }
        case "add": if let pid { lib.add(songs, to: pid, fromPc: true) }
        case "remove": if let pid { lib.remove(op["songId"].str ?? "", from: pid, fromPc: true) }
        case "reorder": if let pid { lib.reorder(pid, ids: op["ids"].arr.compactMap { $0.str }, fromPc: true) }
        case "like": if let s = songs.first { lib.setLiked(s, true, fromPc: true) }
        case "unlike": if let id = op["songId"].str, let s = lib.liked.first(where: { $0.id == id }) { lib.setLiked(s, false, fromPc: true) }
        case "played": for s in songs { lib.played(s, fromPc: true) }
        case "clearhistory": lib.clearHistory(fromPc: true)
        case "follow", "unfollow":
            if let id = op["artistId"].str {
                let av = op["avatar"].str ?? ""
                lib.follow(Artist(id: id, name: op["name"].str ?? "", thumb: av.hasPrefix("https://") ? av : nil), op["type"].str == "follow", fromPc: true)
            }
        default: break
        }
        return false
    }

    // MARK: Playlists compartidas

    func shareInfo(_ id: Int64) -> ShareInfo? { uids.first { $0.value == id }.flatMap { shares[$0.key] } }

    /// La playlist de aquí que corresponde a un enlace, si ya la tienes.
    func localShared(_ shareId: String) -> Int64? { shares.first { $0.value.id == shareId }.flatMap { localId($0.key) } }

    /// Como [sync], pero si ya hay una en marcha espera a que acabe y hace la suya.
    @discardableResult
    private func syncAfter(full: Bool) async -> String {
        for _ in 0..<150 where syncing { try? await Task.sleep(nanoseconds: 200_000_000) }
        return await sync(full: full)
    }

    /// Manda lo pendiente dentro de unos segundos, juntando los cambios seguidos.
    private func syncSoon() {
        soon?.cancel()
        soon = Task {
            try? await Task.sleep(nanoseconds: 4_000_000_000)
            guard !Task.isCancelled else { return }
            soon = nil // a partir de aquí otro cambio no corta este envío a medias
            await syncAfter(full: false)
        }
    }

    /// Si queda algún cambio de una playlist compartida sin mandar, ahora (al abrir y al salir de la app).
    func flushShared() async {
        guard Account.shared.email != nil, pending.contains(where: { ($0["pl"] as? String).map { shares[$0] != nil } ?? false }) else { return }
        soon?.cancel()
        soon = nil
        await syncAfter(full: false)
    }

    /// Al abrir una playlist compartida: trae lo que hayan cambiado los demás (como mucho cada 20 s).
    func refreshShared(_ id: Int64) {
        guard Account.shared.email != nil, shareInfo(id) != nil, Date().timeIntervalSince(lastRefresh) > 20 else { return }
        lastRefresh = Date()
        Task { await sync(full: false) }
    }

    /// Enlace de una lista que no es una playlist tuya (un mix, un álbum…): queda como una foto fija.
    func shareList(_ name: String, _ songs: [Song]) async -> ShareLinks? {
        guard Account.shared.email != nil, !songs.isEmpty else { return nil }
        var seen = Set<String>()
        let list = songs.filter { seen.insert($0.id).inserted }.prefix(500).map { ["id": $0.id, "t": $0.title, "a": $0.artist, "th": $0.thumb] }
        guard let (c, r) = try? await Account.shared.post("/acc/share/list", ["name": name, "songs": Array(list)], auth: true), c == 200, let url = r["url"].str, url.hasPrefix("https://") else { return nil }
        return ShareLinks(url: url, collab: nil)
    }

    /// La imagen que enseña WhatsApp al mandar el enlace.
    func sharePreview(_ url: String, _ jpeg: Data) async {
        guard let id = SharedPlaylist.parseShare(url)?.id else { return }
        _ = try? await Account.shared.post("/acc/share/img", ["id": id, "jpg": jpeg.base64EncodedString()], auth: true)
    }

    /// Enlaces de una playlist (la primera vez pasa a ser compartida). Nil si no se puede ahora.
    func shareLinks(_ id: Int64) async -> ShareLinks? {
        guard Account.shared.email != nil, Library.shared.playlist(id) != nil else { return nil }
        // Primero lo pendiente: la playlist tiene que existir ya en la cuenta
        guard await syncAfter(full: false) == AccountSync.ok else { return nil }
        let u = uid(id)
        guard let (c, r) = try? await Account.shared.post("/acc/share", ["pl": u], auth: true), c == 200, let url = r["url"].str, url.hasPrefix("https://") else { return nil }
        if shares[u] == nil { await syncAfter(full: true) } // ahora sale como compartida
        return ShareLinks(url: url, collab: r["curl"].str.flatMap { $0.hasPrefix("https://") ? $0 : nil })
    }

    /// La playlist de un enlace, para verla antes de guardarla o unirte.
    func fetchShared(_ shareId: String) async throws -> (name: String, songs: [Song], people: Int) {
        guard let u = URL(string: ReleaseConfig.url + "/p/" + shareId + ".json"), let (c, data) = try? await HTTP.request(u) else {
            throw Account.Problem(tr("No se ha podido conectar. Comprueba tu internet"))
        }
        if c == 404 { throw Account.Problem(tr("Esta playlist ya no está compartida. Pide un enlace nuevo")) }
        let r = J(data: data)
        guard c == 200, r.exists else { throw Account.Problem(tr("No se ha podido abrir la playlist ({0})", c)) }
        let n = r["name"].str ?? ""
        return (n.isEmpty ? tr("Playlist compartida") : n, r["songs"].arr.compactMap { Song(json: $0) }, r["n"].int ?? 1)
    }

    /// Unirse a una playlist colaborativa. Devuelve la playlist de aquí.
    func join(_ shareId: String, key: String) async throws -> Int64 {
        guard Account.shared.email != nil else { throw Account.Problem(tr("Inicia sesión para colaborar")) }
        guard let (c, r) = try? await Account.shared.post("/acc/share/join", ["id": shareId, "c": key], auth: true) else {
            throw Account.Problem(tr("No se ha podido conectar con el servidor"))
        }
        switch c {
        case 200: break
        case 401: throw Account.Problem(tr("La sesión ha caducado: vuelve a iniciar sesión"))
        case 403: throw Account.Problem(tr("Ese enlace para colaborar ya no vale: pide uno nuevo"))
        case 404: throw Account.Problem(tr("Esta playlist ya no está compartida"))
        case 409: throw Account.Problem(tr("Esta playlist ya tiene el máximo de personas"))
        default: throw Account.Problem(tr("No se ha podido unir ({0})", c))
        }
        let s = await syncAfter(full: true)
        guard let id = localId(r["pl"].str ?? "") else {
            throw Account.Problem(s == AccountSync.ok ? tr("Te has unido, pero aún no ha llegado: pulsa Sincronizar en Ajustes") : tr("Te has unido, pero falta sincronizar: ") + s)
        }
        return id
    }

    /// Al cerrar sesión o borrar la cuenta: fuera la biblioteca de este iPhone.
    func wipeLocal() {
        Library.shared.replaceAll(playlists: [], liked: [], history: [], followed: [])
        Library.shared.clearPlays()
        Hidden.shared.clear()
        NewReleases.wipe()
        Alarms.shared.wipe()
        Task { await SpotifyAccount.shared.signOut() }
        Weekly.wipe()
        Blend.myName = ""
        pending = []
        uids = [:]
        shares = [:]
        soon?.cancel()
        save()
        for k in ["acc_merged", "acc_since", "acc_psince", "acc_playAt", "acc_last"] { d.removeObject(forKey: k) }
        lastSync = nil
    }
}

// MARK: - Avisos del autor

/// Mensajes que manda el autor desde su panel (p. ej. «Actualiza la app»): se enseñan una vez.
@MainActor
final class Notices: ObservableObject {
    static let shared = Notices()
    struct Notice: Identifiable { let id: Int64; let title: String; let body: String; let update: Bool }
    @Published var current: Notice?
    private var queue: [Notice] = []

    func received(_ msgs: [J]) {
        let d = UserDefaults.standard
        var seen = d.stringArray(forKey: "notices_seen") ?? []
        for m in msgs {
            guard let id = m["id"].int64, id > 0, !seen.contains(String(id)) else { continue }
            seen.append(String(id))
            queue.append(Notice(id: id, title: String((m["title"].str ?? "").prefix(60)), body: String((m["body"].str ?? "").prefix(300)), update: m["action"].str == "update"))
        }
        d.set(Array(seen.suffix(200)), forKey: "notices_seen")
        next()
    }

    func next() { if current == nil, !queue.isEmpty { current = queue.removeFirst() } }
}

// MARK: - Pantalla de entrar

/// Sale al abrir la app hasta que entras o creas tu cuenta (no se puede saltar).
struct AccountGate: View {
    @ObservedObject private var account = Account.shared
    @State private var mode = 0 // 0 entrar · 1 crear · 2 pedir código · 3 código + nueva
    @State private var mail = ""
    @State private var pw = ""
    @State private var pw2 = ""
    @State private var code = ""
    @State private var busy = false
    @State private var error: String?
    @State private var note: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Image("Logo").resizable().scaledToFit().frame(width: 76, height: 76).clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .padding(.top, 40)
                if account.mustChange {
                    Text(tr("Pon una contraseña nueva")).font(.fig(28, .black)).foregroundColor(.white)
                    Text(tr("Has entrado con una contraseña temporal. Elige ahora la tuya para seguir.")).font(.fig(15)).foregroundColor(.sub)
                    field(tr("Contraseña nueva (mínimo 8)"), $pw, secure: true)
                    field(tr("Repite la contraseña"), $pw2, secure: true)
                    button(tr("Guardar contraseña")) {
                        guard pw == pw2 else { throw Account.Problem(tr("Las contraseñas no coinciden")) }
                        try await account.changePassword(pw)
                        Task { await AccountSync.shared.sync() }
                    }
                    link(tr("Salir de la cuenta")) { account.expired() }
                } else {
                    Text(tr("Tu música, en todos tus dispositivos")).font(.fig(28, .black)).foregroundColor(.white)
                    Text(tr("AgommMusic ahora funciona con tu cuenta. Entra o crea una para tener tus playlists, me gusta, artistas y estadísticas iguales en el iPhone, el móvil y el PC. Lo que ya tienes en este iPhone se guarda en tu cuenta: no se pierde nada."))
                        .font(.fig(15)).foregroundColor(.sub)
                    Text([tr("Inicia sesión"), tr("Crea tu cuenta"), tr("Recupera tu contraseña"), tr("Pon una contraseña nueva")][mode]).font(.fig(19, .bold)).foregroundColor(.white).padding(.top, 8)
                    field(tr("Correo"), $mail, keyboard: .emailAddress)
                    if mode == 3 { field(tr("Código de 6 cifras del correo"), $code, keyboard: .numberPad) }
                    if mode != 2 { field(mode == 0 ? tr("Contraseña") : tr("Contraseña (mínimo 8)"), $pw, secure: true) }
                    if mode == 1 || mode == 3 { field(tr("Repite la contraseña"), $pw2, secure: true) }
                    button([tr("Iniciar sesión"), tr("Crear cuenta"), tr("Mandarme el código"), tr("Cambiar contraseña")][mode]) { try await go() }
                    switch mode {
                    case 0:
                        link(tr("¿Has olvidado la contraseña?")) { mode = 2 }
                        link(tr("¿No tienes cuenta? Crear una")) { mode = 1 }
                    case 1:
                        Text(tr("Al crear la cuenta aceptas las condiciones de uso y la política de privacidad. Hay que tener al menos 14 años."))
                            .font(.fig(12)).foregroundColor(.sub)
                        link(tr("Condiciones de uso")) { Legal.open(Legal.terms) }
                        link(tr("Política de privacidad")) { Legal.open(Legal.privacy) }
                        link(tr("Ya tengo cuenta: iniciar sesión")) { mode = 0 }
                    default: link(tr("Volver a iniciar sesión")) { mode = 0; note = nil }
                    }
                }
                if let e = error { Text(e).font(.fig(14)).foregroundColor(Color(hex: 0xFF6B6B)) }
                if let n = note { Text(n).font(.fig(14)).foregroundColor(.accentGreen) }
                if busy { HStack { Spacer(); ProgressView().tint(.accentGreen); Spacer() } }
                Text(tr("Tu correo solo se usa para entrar y para mandarte un código si olvidas la contraseña. La contraseña no sale de tu iPhone."))
                    .font(.fig(12)).foregroundColor(.sub.opacity(0.8)).padding(.bottom, 40)
            }
            .padding(.horizontal, 24)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(Color.appBg.ignoresSafeArea())
    }

    private func go() async throws {
        switch mode {
        case 0:
            try await account.login(mail, pw)
            Task { await AccountSync.shared.firstSync() }
        case 1:
            guard pw == pw2 else { throw Account.Problem(tr("Las contraseñas no coinciden")) }
            try await account.register(mail, pw)
            Task { await AccountSync.shared.firstSync() }
        case 2:
            try await account.forgot(mail)
            mode = 3
            note = tr("Si ese correo tiene cuenta, te hemos mandado un código (mira también en spam)")
        default:
            guard pw == pw2 else { throw Account.Problem(tr("Las contraseñas no coinciden")) }
            try await account.reset(mail, code: code.trimmingCharacters(in: .whitespaces), pw)
            Task { await AccountSync.shared.firstSync() }
        }
    }

    private func field(_ label: String, _ text: Binding<String>, secure: Bool = false, keyboard: UIKeyboardType = .default) -> some View {
        Group {
            if secure { SecureField("", text: text, prompt: Text(label).foregroundColor(.sub)) } else {
                TextField("", text: text, prompt: Text(label).foregroundColor(.sub)).keyboardType(keyboard)
            }
        }
        .textInputAutocapitalization(.never).autocorrectionDisabled()
        .font(.fig(16)).foregroundColor(.white)
        .padding(.horizontal, 16).frame(height: 54)
        .background(RoundedRectangle(cornerRadius: 10).stroke(Color.white.opacity(0.25), lineWidth: 1))
    }

    private func button(_ title: String, _ action: @escaping () async throws -> Void) -> some View {
        Button {
            guard !busy else { return }
            busy = true; error = nil
            if !title.hasPrefix(tr("Mandarme el código")) { note = nil }
            Task {
                do { try await action() } catch let e as Account.Problem { error = e.errorDescription } catch { self.error = tr("No se ha podido conectar. Revisa tu conexión") }
                busy = false
            }
        } label: {
            Text(title).font(.fig(16, .bold)).foregroundColor(.black).frame(maxWidth: .infinity).frame(height: 50)
                .background(Capsule().fill(Color.accentGreen.opacity(busy ? 0.5 : 1)))
        }
        .buttonStyle(Bounce(scale: 0.97))
    }

    private func link(_ title: String, _ action: @escaping () -> Void) -> some View {
        Button { error = nil; action() } label: {
            Text(title).font(.fig(15, .semibold)).foregroundColor(.white).frame(maxWidth: .infinity).padding(.vertical, 8)
        }
    }
}
