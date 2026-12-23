import CryptoKit
import Foundation
import Security
import SwiftUI
import UIKit

// MARK: - Cifrado (igual que en el PC: gzip + AES-256-GCM)

enum Seal {
    private static let table: [UInt32] = (0..<256).map { n -> UInt32 in
        var c = UInt32(n)
        for _ in 0..<8 { c = c & 1 == 1 ? 0xEDB88320 ^ (c >> 1) : c >> 1 }
        return c
    }

    static func crc32(_ d: Data) -> UInt32 {
        var c: UInt32 = 0xFFFFFFFF
        for b in d { c = table[Int((c ^ UInt32(b)) & 0xFF)] ^ (c >> 8) }
        return c ^ 0xFFFFFFFF
    }

    static func gzip(_ d: Data) -> Data? {
        guard let z = try? (d as NSData).compressed(using: .zlib) as Data else { return nil }
        var out = Data([0x1F, 0x8B, 8, 0, 0, 0, 0, 0, 0, 0xFF])
        out.append(z)
        for v in [crc32(d), UInt32(truncatingIfNeeded: d.count)] {
            withUnsafeBytes(of: v.littleEndian) { out.append(contentsOf: $0) }
        }
        return out
    }

    static func gunzip(_ d: Data) -> Data? {
        let b = [UInt8](d)
        guard b.count > 18, b[0] == 0x1F, b[1] == 0x8B, b[2] == 8, b[3] == 0 else { return nil }
        return try? (Data(b[10..<(b.count - 8)]) as NSData).decompressed(using: .zlib) as Data
    }

    static func key(_ token: String) -> SymmetricKey { SymmetricKey(data: SHA256.hash(data: Data(("agomm-relay-key:" + token).utf8))) }

    static func seal(_ token: String, _ json: [String: Any]) -> String? {
        guard let z = gzip(jsonData(json)), let box = try? AES.GCM.seal(z, using: key(token)), let c = box.combined else { return nil }
        return "A1:" + c.base64EncodedString()
    }

    static func open(_ token: String, _ text: String) -> J? {
        guard text.hasPrefix("A1:"), let raw = Data(base64Encoded: String(text.dropFirst(3)).trimmingCharacters(in: .whitespacesAndNewlines)),
              let box = try? AES.GCM.SealedBox(combined: raw), let z = try? AES.GCM.open(box, using: key(token)), let d = gunzip(z) else { return nil }
        let j = J(data: d)
        return j.dict == nil ? nil : j
    }

    static func topic(_ token: String, _ side: String) -> String {
        let m = HMAC<SHA256>.authenticationCode(for: Data("agomm-relay-topic".utf8), using: SymmetricKey(data: Data(token.utf8)))
        return "agm" + String(m.map { String(format: "%02x", $0) }.joined().prefix(28)) + side
    }

    /// Clave definitiva de la vinculación: nace en los dos aparatos y no viaja.
    static func pairSecret(_ priv: P256.KeyAgreement.PrivateKey, mine: String, qr: String, pc: String) -> String? {
        guard let der = Data(base64Encoded: pc), let other = try? P256.KeyAgreement.PublicKey(derRepresentation: der),
              let shared = try? priv.sharedSecretFromKeyAgreement(with: other) else { return nil }
        var mac = HMAC<SHA256>(key: SymmetricKey(data: Data(qr.utf8)))
        mac.update(data: Data("agomm-pair-v3".utf8))
        shared.withUnsafeBytes { mac.update(data: Data($0)) }
        mac.update(data: Data(mine.utf8))
        mac.update(data: Data(pc.utf8))
        return mac.finalize().map { String(format: "%02x", $0) }.joined()
    }
}

/// La clave va en el llavero del iPhone (no se copia a otros aparatos).
enum Keychain {
    private static func query() -> [String: Any] { [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "agomm.pc", kSecAttrAccount as String: "key"] }

    @discardableResult
    static func set(_ v: String?) -> Bool {
        SecItemDelete(query() as CFDictionary)
        guard let v else { return true }
        var q = query()
        q[kSecValueData as String] = Data(v.utf8)
        q[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        return SecItemAdd(q as CFDictionary, nil) == errSecSuccess
    }

    static func get() -> String? {
        var q = query()
        q[kSecReturnData as String] = true
        var out: CFTypeRef?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let d = out as? Data else { return nil }
        return String(data: d, encoding: .utf8)
    }
}

// MARK: - Vínculo con AgommMusic para Windows

@MainActor
final class PcLink: ObservableObject {
    static let shared = PcLink()

    struct Link {
        var hosts: [String]
        var port: Int
        var token: String
        var name: String
    }

    @Published private(set) var name: String?
    @Published private(set) var online = false
    @Published private(set) var viaRelay = false
    @Published private(set) var lastSync: Date?
    /// Enlace agomm:// recibido de fuera: se pregunta antes de vincular.
    @Published var asking: String?

    private var link: Link?
    private let d = UserDefaults.standard
    private var syncing = false
    private var again = false
    private var pendingMajor = false
    private var debounce: Task<Void, Never>?
    private var loop: Task<Void, Never>?
    private var relayLast = Date.distantPast
    private var relayFails = 0
    private var relayHold = Date.distantPast
    @Published private(set) var relayQuota = false

    private init() {
        guard let token = Keychain.get(), let hosts = d.stringArray(forKey: "pc_hosts"), let n = d.string(forKey: "pc_name") else { return }
        link = Link(hosts: hosts, port: d.integer(forKey: "pc_port"), token: token, name: n)
        name = n
        lastSync = d.object(forKey: "pc_last") as? Date
    }

    var linked: Bool { link != nil }

    // MARK: Vincular

    static func isPrivate(_ h: String) -> Bool {
        let p = h.split(separator: ".").compactMap { Int($0) }
        guard p.count == 4, p.allSatisfy({ (0...255).contains($0) }) else { return false }
        return p[0] == 10 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && (16...31).contains(p[1])) || (p[0] == 169 && p[1] == 254)
    }

    /// Solo códigos de la versión actual del PC y direcciones de la red de casa.
    static func parse(_ text: String) -> Link? {
        guard text.hasPrefix("agomm://link"), let c = URLComponents(string: text.replacingOccurrences(of: "+", with: "%20")) else { return nil }
        var q: [String: String] = [:]
        for i in c.queryItems ?? [] { q[i.name] = i.value ?? "" }
        let hosts = Array((q["h"] ?? "").split(separator: ",").map(String.init).filter(isPrivate).prefix(8))
        guard q["v"] == "3", !hosts.isEmpty, let port = Int(q["p"] ?? ""), (1024...65535).contains(port), let t = q["t"], (16...64).contains(t.count) else { return nil }
        let n = String((q["n"] ?? "").prefix(40))
        return Link(hosts: hosts, port: port, token: t, name: n.isEmpty ? "PC" : n)
    }

    func pair(_ text: String) async -> String {
        guard let qr = PcLink.parse(text) else {
            return text.hasPrefix("agomm://link") ? tr("Actualiza AgommMusic en el PC y escanea el código nuevo") : tr("Ese QR no es de AgommMusic para Windows")
        }
        let priv = P256.KeyAgreement.PrivateKey()
        let mine = priv.publicKey.derRepresentation.base64EncodedString()
        let id = UUID().uuidString
        guard let sealed = Seal.seal(qr.token, ["id": id, "ts": nowMs(), "path": "/pair", "body": ["v": 3, "pub": mine, "device": UIDevice.current.name] as [String: Any]]) else { return tr("No se ha podido vincular") }
        for port in qr.port...(qr.port + 2) {
            for host in qr.hosts {
                guard let body = await PcLink.direct(host, port, sealed, qr.token, id, 12) else { continue }
                guard let secret = Seal.pairSecret(priv, mine: mine, qr: qr.token, pc: body["pub"].str ?? ""), Keychain.set(secret) else { return tr("No se ha podido vincular") }
                stop()
                link = Link(hosts: qr.hosts, port: port, token: secret, name: qr.name)
                d.set(qr.hosts, forKey: "pc_hosts")
                d.set(port, forKey: "pc_port")
                d.set(qr.name, forKey: "pc_name")
                for k in ["pc_ack", "pc_plays"] { d.removeObject(forKey: k) }
                d.removeObject(forKey: "pc_temp")
                name = qr.name
                start()
                return await sync(gap: 0) ? tr("Vinculado con {0}: tus playlists ya están en el PC", qr.name) : tr("Vinculado con {0}. Se sincronizará enseguida", qr.name)
            }
        }
        return tr("No llego al PC. Comprueba que estáis en la misma Wi-Fi, que el código no ha caducado y que AgommMusic tiene permiso de «Red local»")
    }

    // MARK: Vincular con la cuenta (sin QR)

    /// Misma derivación que el QR, con esta etiqueta fija (igual en el PC, Android y aquí).
    nonisolated static let accountLabel = "agomm-account-v1"

    /// Clave ECDH fija de este iPhone para la cuenta (la privada, en el llavero).
    private func accountKey() -> P256.KeyAgreement.PrivateKey? {
        if let s = AccountKeychain.get("linkkey"), let raw = Data(base64Encoded: s), let k = try? P256.KeyAgreement.PrivateKey(rawRepresentation: raw) { return k }
        let k = P256.KeyAgreement.PrivateKey()
        guard AccountKeychain.set("linkkey", k.rawRepresentation.base64EncodedString()) else { return nil }
        return k
    }

    /// Dice a tu cuenta «este iPhone está aquí» y, si en tu cuenta hay un PC, se vincula con él solo: sin QR.
    /// El PC hace lo mismo con nuestra clave pública y los dos llegan a la misma clave sin que viaje.
    func linkWithAccount(force: Bool = false) async {
        guard Account.shared.email != nil, !Account.shared.mustChange else { return }
        // Desvinculado a mano: no se vuelve a vincular solo hasta que lo pidas
        if d.bool(forKey: "pc_auto_off") { if force { d.set(false, forKey: "pc_auto_off") } else { return } }
        guard let priv = accountKey() else { return }
        let mine = priv.publicKey.derRepresentation.base64EncodedString()
        let body: [String: Any] = ["dev": AccountSync.shared.device, "kind": "iphone", "name": UIDevice.current.name, "pub": mine, "addr": ""]
        guard let (code, r) = try? await Account.shared.post("/acc/devices", body, auth: true, timeout: 20) else { return }
        if code == 401 { Account.shared.expired(); return }
        // El PC usado más recientemente (vienen ordenados)
        guard let pc = r["devices"].arr.first(where: { $0["kind"].str == "windows" && !($0["pub"].str ?? "").isEmpty && !($0["addr"].str ?? "").isEmpty }) else { return }
        let addrs: [(String, Int)] = (pc["addr"].str ?? "").split(separator: ",").compactMap { a in
            guard let i = a.lastIndex(of: ":"), let port = Int(a[a.index(after: i)...]), (1024...65535).contains(port) else { return nil }
            let h = String(a[..<i])
            return PcLink.isPrivate(h) ? (h, port) : nil
        }
        guard let first = addrs.first, let secret = Seal.pairSecret(priv, mine: mine, qr: PcLink.accountLabel, pc: pc["pub"].str ?? "") else { return }
        var hosts: [String] = []
        for (h, _) in addrs where !hosts.contains(h) && hosts.count < 8 { hosts.append(h) }
        let pcName = String((pc["name"].str ?? "").prefix(40))
        let n = pcName.isEmpty ? "PC" : pcName
        if let l = link, l.token == secret, l.port == first.1, Set(l.hosts) == Set(hosts), l.name == n { return }
        let changed = link?.token != secret
        guard Keychain.set(secret) else { return }
        stop()
        link = Link(hosts: hosts, port: first.1, token: secret, name: n)
        d.set(hosts, forKey: "pc_hosts")
        d.set(first.1, forKey: "pc_port")
        d.set(n, forKey: "pc_name")
        if changed { for k in ["pc_ack", "pc_plays", "pc_temp"] { d.removeObject(forKey: k) } }
        name = n
        start()
        _ = await sync(gap: 0)
    }

    /// Al cerrar sesión: este iPhone sale de la cuenta y deja de mandar en el PC.
    func forgetAccount() async {
        _ = try? await Account.shared.post("/acc/devices", ["dev": AccountSync.shared.device, "kind": "iphone", "bye": true], auth: true, timeout: 10)
        unlink()
    }

    func unlink(manual: Bool = false) {
        d.set(manual, forKey: "pc_auto_off")
        stop()
        Keychain.set(nil)
        for k in ["pc_hosts", "pc_port", "pc_name", "pc_ack", "pc_plays", "pc_temp", "pc_last"] { d.removeObject(forKey: k) }
        link = nil
        name = nil
        online = false
        lastSync = nil
    }

    // MARK: Red

    nonisolated static func direct(_ host: String, _ port: Int, _ sealed: String, _ token: String, _ id: String, _ timeout: TimeInterval) async -> J? {
        guard let u = URL(string: "http://\(host):\(port)/x"),
              let (code, data) = try? await HTTP.request(u, method: "POST", headers: ["Content-Type": "text/plain"], body: Data(sealed.utf8), timeout: timeout), code == 200 else { return nil }
        return answer(token, String(decoding: data, as: UTF8.self), id)
    }

    /// La respuesta a nuestra petición; una petición devuelta tal cual (lleva "path") no vale.
    nonisolated static func answer(_ token: String, _ text: String, _ id: String) -> J? {
        guard let j = Seal.open(token, text), j["id"].str == id, !j["path"].exists, j["body"].dict != nil else { return nil }
        return j["body"]
    }

    private enum RelayUse { case never, after(TimeInterval) }

    private func post(_ path: String, _ body: [String: Any], relay: RelayUse, timeout: TimeInterval = 8) async -> J? {
        guard let l = link else { return nil }
        let id = UUID().uuidString
        var b = body
        b["v"] = 3
        guard let sealed = Seal.seal(l.token, ["id": id, "ts": nowMs(), "path": path, "body": b]) else { return nil }
        for host in l.hosts {
            if let r = await PcLink.direct(host, l.port, sealed, l.token, id, timeout) {
                viaRelay = false
                relayQuota = false
                // La que responde, la primera la próxima vez
                if l.hosts.first != host, link?.token == l.token { link?.hosts = [host] + l.hosts.filter { $0 != host } }
                return r
            }
        }
        guard case .after(let gap) = relay, Date() >= relayHold else { return nil }
        let backoff: TimeInterval = gap == 0 || relayFails == 0 ? 0 : min(4800, 300 * pow(2, Double(relayFails - 1)))
        guard gap == 0 || Date().timeIntervalSince(relayLast) >= max(gap, backoff) else { return nil }
        relayLast = Date()
        let (r, quota) = await PcLink.relay(l.token, id, sealed)
        viaRelay = r != nil
        relayQuota = quota
        relayFails = r != nil ? 0 : relayFails + 1
        if quota { relayHold = Date().addingTimeInterval(3600) }
        return r
    }

    private nonisolated static func messageText(_ ev: J) async -> String? {
        if let u = ev["attachment"]["url"].str {
            guard u.hasPrefix("https://ntfy.sh/file/"), let url = URL(string: u), let (code, data) = try? await HTTP.request(url), code == 200 else { return nil }
            return String(decoding: data, as: UTF8.self)
        }
        return ev["message"].str
    }

    /// Buzón cifrado por internet: primero se escucha y luego se deja la petición.
    private nonisolated static func relay(_ token: String, _ id: String, _ sealed: String) async -> (J?, Bool) {
        guard let sub = URL(string: "https://ntfy.sh/" + Seal.topic(token, "m") + "/json"), let pub = URL(string: "https://ntfy.sh/" + Seal.topic(token, "p")) else { return (nil, false) }
        var r = URLRequest(url: sub)
        r.timeoutInterval = 16
        guard let (bytes, resp) = try? await HTTP.session.bytes(for: r) else { return (nil, false) }
        if (resp as? HTTPURLResponse)?.statusCode == 429 { return (nil, true) }
        let end = Date().addingTimeInterval(15)
        var sent = false
        do {
            for try await line in bytes.lines {
                if Date() > end { break }
                let ev = J(text: line)
                if !sent {
                    sent = true
                    let (code, _) = try await HTTP.request(pub, method: "POST", headers: ["Firebase": "no"], body: Data(sealed.utf8))
                    if code == 429 { return (nil, true) }
                    if !(200..<300).contains(code) { return (nil, false) }
                }
                guard ev["event"].str == "message", let t = await messageText(ev) else { continue }
                if let a = answer(token, t, id) { return (a, false) }
            }
        } catch {}
        return (nil, false)
    }

    /// Escuchar el buzón (no gasta mensajes) por si el PC avisa de un cambio.
    private nonisolated static func waitNudge(_ token: String) async -> Bool {
        guard let sub = URL(string: "https://ntfy.sh/" + Seal.topic(token, "m") + "/json") else { return false }
        var r = URLRequest(url: sub)
        r.timeoutInterval = 60
        guard let (bytes, _) = try? await HTTP.session.bytes(for: r) else {
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            return false
        }
        let end = Date().addingTimeInterval(75)
        do {
            for try await line in bytes.lines {
                if Task.isCancelled || Date() > end { return false }
                let ev = J(text: line)
                guard ev["event"].str == "message", let t = ev["message"].str, let m = Seal.open(token, t), m["nudge"].bool else { continue }
                if abs(nowMs() - (m["ts"].int64 ?? 0)) < 300_000 { return true }
            }
        } catch {}
        return false
    }

    // MARK: Sincronizar

    func notifyChanged(minor: Bool) {
        // Con cuenta la biblioteca va por la cuenta (AccountSync), no por el PC
        guard link != nil, Account.shared.email == nil else { return }
        if !minor { pendingMajor = true }
        debounce?.cancel()
        debounce = Task {
            try? await Task.sleep(nanoseconds: 1_200_000_000)
            if !Task.isCancelled { _ = await self.sync(gap: self.pendingMajor ? 15 : 600) }
        }
    }

    @discardableResult
    func sync(gap: TimeInterval) async -> Bool {
        guard link != nil else { return false }
        if syncing { again = true; return false }
        syncing = true
        defer { syncing = false }
        var ok = await syncOnce(gap)
        if again { again = false; ok = await syncOnce(gap) }
        return ok
    }

    private func library() -> (Any, String) {
        let l = Library.shared.exportJson()
        return (l, Insecure.SHA1.hash(data: jsonData(l)).map { String(format: "%02x", $0) }.joined())
    }

    private func syncOnce(_ gap: TimeInterval) async -> Bool {
        if Account.shared.email != nil { return await syncAccount(gap) }
        let hadMajor = pendingMajor
        pendingMajor = false
        var (lib, hash) = library()
        var ack = Int64(d.integer(forKey: "pc_ack"))
        let known = Int64(d.double(forKey: "pc_plays"))
        let own = Library.shared.plays.filter { !$0.pc && $0.at > known }.prefix(400)
        let pcPlays = Library.shared.plays.last { $0.pc }?.at ?? 0
        func base() -> [String: Any] { ["device": UIDevice.current.name, "hash": hash, "ack": ack] }
        var first = base()
        first["foreground"] = UIApplication.shared.applicationState == .active
        first["pcPlays"] = pcPlays
        if !own.isEmpty { first["plays"] = own.map { e -> [String: Any] in var o = e.song.json; o["at"] = e.at; o["ms"] = e.ms; return o } }
        guard var r = await post("/sync", first, relay: .after(gap)) else {
            if hadMajor { pendingMajor = true }
            online = viaRelay && Date().timeIntervalSince(lastSync ?? .distantPast) < 1800
            return false
        }
        if let k = r["playsKnown"].double { d.set(k, forKey: "pc_plays") }
        Library.shared.addPcPlays(r["plays"].arr.compactMap { o -> PlayEvent? in
            guard let s = Song(json: o), let at = o["at"].int64, let ms = o["ms"].int64, at > pcPlays, at <= nowMs() + 600_000 else { return nil }
            return PlayEvent(song: s, at: at, ms: min(max(ms, 0), 6 * 3_600_000), pc: true)
        })
        let handoff = r["handoff"]
        let ops = r["ops"].arr
        if !ops.isEmpty {
            ack = apply(ops, ack)
            d.set(Int(ack), forKey: "pc_ack")
            (lib, hash) = library()
            var b = base()
            b["library"] = lib
            guard let r2 = await post("/sync", b, relay: .after(0)) else { return false }
            r = r2
        } else if r["needLibrary"].bool {
            var b = base()
            b["library"] = lib
            guard let r2 = await post("/sync", b, relay: .after(0)) else { return false }
            r = r2
        }
        online = true
        lastSync = Date()
        d.set(lastSync, forKey: "pc_last")
        if handoff.exists {
            let songs = handoff["songs"].arr.compactMap { Song(json: $0) }
            if !songs.isEmpty {
                Player.shared.play(songs, source: handoff["source"].str ?? tr("Desde el PC"), startAt: (handoff["pos"].double ?? 0) / 1000)
                Toast.shared.show(tr("Sigues escuchando en el iPhone"))
            }
        }
        let hosts = Array(r["hosts"].arr.compactMap { $0.str }.filter(PcLink.isPrivate).prefix(8))
        if !hosts.isEmpty, Set(hosts) != Set(link?.hosts ?? []) {
            link?.hosts = hosts
            d.set(hosts, forKey: "pc_hosts")
        }
        return true
    }

    /// Con cuenta: solo mando y «seguir escuchando» (la biblioteca y el resumen van por la cuenta).
    private func syncAccount(_ gap: TimeInterval) async -> Bool {
        let b: [String: Any] = ["device": UIDevice.current.name, "account": true, "foreground": UIApplication.shared.applicationState == .active]
        guard let r = await post("/sync", b, relay: .after(gap)) else {
            online = viaRelay && Date().timeIntervalSince(lastSync ?? .distantPast) < 1800
            return false
        }
        online = true
        lastSync = Date()
        d.set(lastSync, forKey: "pc_last")
        let handoff = r["handoff"]
        if handoff.exists {
            let songs = handoff["songs"].arr.compactMap { Song(json: $0) }
            if !songs.isEmpty {
                Player.shared.play(songs, source: handoff["source"].str ?? tr("Desde el PC"), startAt: (handoff["pos"].double ?? 0) / 1000)
                Toast.shared.show(tr("Sigues escuchando en el iPhone"))
            }
        }
        let hosts = Array(r["hosts"].arr.compactMap { $0.str }.filter(PcLink.isPrivate).prefix(8))
        if !hosts.isEmpty, Set(hosts) != Set(link?.hosts ?? []) {
            link?.hosts = hosts
            d.set(hosts, forKey: "pc_hosts")
        }
        return true
    }

    /// Cambios hechos en el PC.
    private func apply(_ ops: [J], _ start: Int64) -> Int64 {
        let lib = Library.shared
        var temp = d.dictionary(forKey: "pc_temp") as? [String: Int] ?? [:]
        func real(_ id: Int64) -> Int64? { id < 0 ? temp[String(id)].map(Int64.init) : id }
        var ack = start
        for op in ops {
            guard let oid = op["id"].int64, oid > ack else { continue }
            let song = Song(json: op["song"])
            let pid = op["playlist"].int64.flatMap(real)
            switch op["type"].str ?? "" {
            case "like": if let song { lib.setLiked(song, true, fromPc: true) }
            case "unlike": if let song { lib.setLiked(song, false, fromPc: true) }
            case "add": if let song, let pid { lib.add([song], to: pid, fromPc: true) }
            case "remove": if let pid { lib.remove(op["songId"].str ?? "", from: pid, fromPc: true) }
            case "create":
                let n = op["name"].str ?? ""
                let id = lib.create(n.isEmpty ? tr("Playlist del PC") : n, fromPc: true)
                if let t = op["playlist"].int64 { temp[String(t)] = Int(id) }
            case "rename": if let pid { lib.rename(pid, op["name"].str ?? "", fromPc: true) }
            case "delete": if let pid { lib.delete(pid, fromPc: true) }
            case "played": if let song { lib.played(song, fromPc: true) }
            case "reorder": if let pid { lib.reorder(pid, ids: op["ids"].arr.compactMap { $0.str }, fromPc: true) }
            case "follow", "unfollow":
                if let id = op["artistId"].str {
                    let av = op["avatar"].str ?? ""
                    lib.follow(Artist(id: id, name: op["name"].str ?? "", thumb: av.hasPrefix("https://") ? av : nil), op["type"].str == "follow", fromPc: true)
                }
            default: break
            }
            ack = oid
        }
        d.set(temp, forKey: "pc_temp")
        return ack
    }

    // MARK: Cambios al momento

    /// Con la app en pantalla: en casa el PC avisa en cuanto cambia algo; fuera, por el buzón.
    func start() {
        guard link != nil, loop == nil else { return }
        loop = Task {
            _ = await self.sync(gap: 0)
            while !Task.isCancelled {
                guard let token = self.link?.token else { return }
                let t0 = Date()
                let body: [String: Any] = ["ack": self.d.integer(forKey: "pc_ack"), "foreground": true, "pcPlays": 0]
                let r = await self.post("/wait", body, relay: .never, timeout: 28)
                if Task.isCancelled { return }
                var changed = false
                if let r { changed = r["changed"].bool; self.online = true } else {
                    self.online = self.viaRelay && Date().timeIntervalSince(self.lastSync ?? .distantPast) < 1800
                    changed = await PcLink.waitNudge(token)
                }
                if Task.isCancelled { return }
                if changed { _ = await self.sync(gap: 0) }
                try? await Task.sleep(nanoseconds: Date().timeIntervalSince(t0) < 1.5 ? 3_000_000_000 : 300_000_000)
            }
        }
    }

    func stop() {
        loop?.cancel()
        loop = nil
    }

    // MARK: Mando

    func remote(_ cmd: String? = nil, _ extra: [String: Any] = [:], gap: TimeInterval = 0) async -> J? {
        var b = extra
        if let cmd { b["cmd"] = cmd }
        let r = await post("/remote/cmd", b, relay: .after(gap))
        if r != nil { online = true }
        return r
    }

    func playOnPc(_ songs: [Song], at i: Int, source: String, position: Double = 0) async -> Bool {
        await remote("play", ["songs": songs.prefix(300).map(\.json), "index": min(max(i, 0), 299), "source": source, "pos": Int(position * 1000)]) != nil
    }
}
