import Combine
import CommonCrypto
import Foundation
import Network

// MARK: - Jam

/// Tus amigos añaden canciones a la cola y votan la siguiente. La música suena donde se crea el Jam.
/// Habla igual que Jam.kt (PC y Android): si cambias aquí un mensaje, cámbialo también allí.
///
/// La sala la lleva el aparato del anfitrión: los de su Wi-Fi se conectan directamente a él, y los de fuera
/// pasan por el servidor, que solo reenvía mensajes. Todo va cifrado con una clave que sale del código, que
/// nunca llega al servidor.
@MainActor
final class Jam: ObservableObject {
    struct Item: Identifiable {
        let song: Song
        let by: String
        let byName: String
        var votes: Set<String>
        let at: Int64
        var id: String { song.id }
    }
    struct Member: Identifiable { let id: String, name: String }
    struct Room { let host: String, members: [Member], now: Song?, playing: Bool; var items: [Item]; var lists = true } // lists: sabe recibir playlists enteras (desde la 3.12)
    enum Link { case connecting, wifi, internet, lost }

    static let shared: Jam = {
        let j = Jam()
        j.headers = { Account.shared.socketHeaders($0) }
        j.onQueue = { Player.shared.jam($0) }
        j.follow = Player.shared.$queue.combineLatest(Player.shared.$index, Player.shared.$isPlaying).receive(on: DispatchQueue.main)
            .sink { [weak j] _ in j?.playing(Player.shared.current, Player.shared.isPlaying) }
        return j
    }()

    // Lo que ponen la app o las pruebas
    var server = ReleaseConfig.url
    var headers: (String) -> [String: String]? = { _ in nil }
    /// Las siguientes canciones, en orden. nil = el Jam ha terminado.
    var onQueue: ([Song]?) -> Void = { _ in }
    /// Solo en las pruebas: 1 = buscar también en este mismo aparato, 2 = como si estuviera en otra red.
    var test = 0
    private var follow: AnyCancellable?

    @Published private(set) var room: Room?
    @Published private(set) var code = ""
    @Published private(set) var hosting = false
    @Published private(set) var link = Link.connecting
    /// Por qué no se ha podido entrar o por qué ha terminado.
    @Published var notice: String?
    var active: Bool { !code.isEmpty }

    /// Yo, en este Jam: un código al azar que no dice quién soy.
    let me = Jam.hex((0..<8).map { _ in UInt8.random(in: 0...255) })
    private var myName = ""
    private var token = ""
    private var roomId = ""
    private var session = 0

    private static let abc = Array("ABCDEFGHJKLMNPQRSTUVWXYZ23456789") // sin 0/O ni 1/I, que se confunden
    private static let port: UInt16 = 47113
    private static let maxItems = 300, maxEach = 200, oldEach = 25, maxPeople = 30

    nonisolated static func url(_ code: String) -> String { "https://music.gomezcloud.es/j#" + code }
    nonisolated static func normalize(_ t: String) -> String { String(t.uppercased().filter { $0.isASCII && ($0.isLetter || $0.isNumber) }) }
    nonisolated static func codeFrom(_ text: String) -> String? {
        let re = try? NSRegularExpression(pattern: "(?:https?://[A-Za-z0-9.:-]+/j/?#|agomm://j/)([0-9A-Za-z]{8})(?![0-9A-Za-z])")
        guard let m = re?.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)), let r = Range(m.range(at: 1), in: text) else { return nil }
        return text[r].uppercased()
    }

    // MARK: Lo que hace cada uno

    /// Crea un Jam. [outside]: que también puedan entrar los que no están en esta Wi-Fi.
    func create(_ name: String, outside: Bool) async {
        close(tell: true)
        var rng = SystemRandomNumberGenerator()
        guard await begin(String((0..<8).map { _ in Self.abc.randomElement(using: &rng)! }), name) else { return }
        members = [Seen(id: me, name: myName, at: .distantFuture)]
        items = []; now = nil; playing = false
        hosting = true
        link = .wifi
        let s = session
        startWifi(s)
        Task { await hostBeat(s) }
        if outside { Task { await hostRelay(s) } }
        publish()
    }

    /// Entra en el Jam de otro. Vuelve cuando está dentro; si no se puede, lo dice en [notice].
    func join(_ theCode: String, _ name: String) async -> Bool {
        close(tell: true)
        guard await begin(Self.normalize(theCode), name) else { return false }
        hosting = false
        link = .connecting
        let s = session
        return await withCheckedContinuation { k in
            let inside = Once(k)
            Task { await guestLoop(s, inside) }
        }
    }

    func add(_ s: Song) { act("add", nil, s) }

    /// `addAll`, y lo que hay que decirle a quien la carga.
    func load(_ songs: [Song]) -> String {
        guard let r = room else { return "" }
        let there = Set(r.items.map(\.id) + (r.now.map { [$0.id] } ?? [])), new = Set(songs.map(\.id)).subtracting(there).count, n = addAll(songs)
        return new == 0 ? tr("Ya están todas en el Jam") : n == 0 ? tr("No caben más canciones en el Jam")
            : n < new ? tr("Han entrado {0}: no caben más", songsLabel(n)) : tr("Añadidas {0}", songsLabel(n))
    }

    /// Una playlist entera. Entra sin votos: lo que alguien añada o vote suena antes, y la playlist rellena el resto.
    /// Devuelve cuántas entran.
    @discardableResult
    func addAll(_ songs: [Song]) -> Int {
        guard let r = room else { return 0 }
        var there = Set(r.items.map(\.id))
        if let n = r.now { there.insert(n.id) }
        let space = min((r.lists ? Self.maxEach : Self.oldEach) - r.items.filter { $0.by == me }.count, Self.maxItems - r.items.count)
        let l = Array(songs.filter { !$0.title.trimmingCharacters(in: .whitespaces).isEmpty && there.insert($0.id).inserted }.prefix(max(0, space)))
        if l.isEmpty { return 0 }
        if !r.lists { l.forEach(add); return l.count }
        var o = command("list")
        o["l"] = l.map(Self.json)
        if hosting { onCommand(J(o)) } else if let t = Seal.seal(token, o) { wires.forEach { $0.send(t) } }
        return l.count
    }
    func vote(_ id: String, _ on: Bool) { act("vote", id, nil, on) }
    func remove(_ id: String) { act("remove", id, nil) }
    func canRemove(_ i: Item) -> Bool { hosting || i.by == me }

    /// Salir. Si eres el anfitrión, termina para todos (la música sigue sonando).
    func leave() { close(tell: true) }

    /// La app avisa de lo que suena (solo cuenta en el aparato del anfitrión).
    func playing(_ song: Song?, _ on: Bool) {
        guard hosting, song?.id != now?.id || on != playing else { return }
        // Al empezar una de la lista, sale de ella
        if let song, song.id != now?.id { items.removeAll { $0.song.id == song.id } }
        now = song
        playing = on
        publish()
    }

    /// Al volver a la app: iOS la había parado y las conexiones pueden estar muertas sin saberlo.
    func wake() {
        if active, !hosting, Date().timeIntervalSince(heard) > 20 { wires.forEach { $0.close(1000) } }
    }

    /// false: mientras tanto se ha empezado otro.
    private func begin(_ c: String, _ name: String) async -> Bool {
        myName = Self.clean(name)
        notice = nil
        room = nil
        session += 1
        let mine = session
        // Lento a propósito: así nadie puede ir probando códigos
        let k = await Task.detached { Self.derive(c) }.value
        guard session == mine else { return false }
        token = Self.hex(k[0..<32])
        roomId = Self.hex(k[32..<48])
        code = c
        return true
    }

    nonisolated static func derive(_ code: String) -> [UInt8] {
        let salt = Array("agomm-jam-v1".utf8)
        var out = [UInt8](repeating: 0, count: 48)
        CCKeyDerivationPBKDF(CCPBKDFAlgorithm(kCCPBKDF2), code, code.utf8.count, salt, salt.count, CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA1), 60_000, &out, 48)
        return out
    }

    private func close(tell: Bool) {
        guard active else { return }
        let host = hosting
        if tell, let t = Seal.seal(token, host ? ["end": 1] : command("bye")) { wires.forEach { $0.send(t) } }
        let old = wires
        wires = []
        session += 1
        code = ""
        hosting = false
        room = nil
        pending?.cancel(); pending = nil
        listener?.cancel(); listener = nil
        search?.close(); search = nil
        Task {
            try? await Task.sleep(nanoseconds: 400_000_000) // que dé tiempo a que salga la despedida
            old.forEach { $0.close(host ? 4001 : 1000) }
        }
        if host { onQueue(nil) }
    }

    private func act(_ c: String, _ id: String?, _ song: Song?, _ on: Bool = true) {
        guard active else { return }
        var o = command(c)
        if let id { o["id"] = id }
        if let song { o["s"] = Self.json(song) }
        if c == "vote" { o["on"] = on }
        if hosting { onCommand(J(o)); return }
        // Se ve al momento, sin esperar a que conteste el anfitrión
        if var r = room, let id {
            if c == "vote", let i = r.items.firstIndex(where: { $0.id == id }) {
                if on { r.items[i].votes.insert(me) } else { r.items[i].votes.remove(me) }
                r.items = Self.sorted(r.items)
            } else if c == "remove" { r.items.removeAll { $0.id == id } }
            room = r
        }
        if let t = Seal.seal(token, o) { wires.forEach { $0.send(t) } }
    }

    private func command(_ c: String) -> [String: Any] { ["c": c, "m": me, "n": myName] }

    // MARK: La sala (en el anfitrión)

    private struct Seen { let id: String; var name: String; var at: Date }
    private var members: [Seen] = []
    private var items: [Item] = []
    private var now: Song?
    private var playing = false
    private var pending: Task<Void, Never>?
    private var lastSent = Date.distantPast

    private static func sorted(_ l: [Item]) -> [Item] { l.sorted { $0.votes.count != $1.votes.count ? $0.votes.count > $1.votes.count : $0.at < $1.at } }

    private func onCommand(_ o: J) {
        let id = String((o["m"].str ?? "").prefix(32))
        guard !id.isEmpty else { return }
        var changed = false, queue = false
        let name = id == me ? myName : Self.clean(o["n"].str ?? "")
        if let k = members.firstIndex(where: { $0.id == id }) {
            if members[k].name != name { members[k].name = name; changed = true }
            if id != me { members[k].at = Date() }
        } else {
            guard members.count < Self.maxPeople else { return }
            members.append(Seen(id: id, name: name, at: Date()))
            changed = true
        }
        let i = items.firstIndex { $0.song.id == o["id"].str }
        switch o["c"].str ?? "" {
        case "bye": if id != me { members.removeAll { $0.id == id }; changed = true }
        case "add":
            guard let s = Self.song(o["s"]) else { break }
            if let had = items.firstIndex(where: { $0.id == s.id }) { items[had].votes.insert(id) } // ya estaba: cuenta como voto
            else if items.count < Self.maxItems, items.filter({ $0.by == id }).count < Self.maxEach { items.append(Item(song: s, by: id, byName: name, votes: [id], at: nowMs())) }
            changed = true; queue = true
        case "list":
            var there = Set(items.map(\.id)), mine = items.filter { $0.by == id }.count
            if let now { there.insert(now.id) }
            for (k, x) in o["l"].arr.prefix(Self.maxEach).enumerated() where items.count < Self.maxItems && mine < Self.maxEach {
                guard let s = Self.song(x), there.insert(s.id).inserted else { continue }
                items.append(Item(song: s, by: id, byName: name, votes: [], at: nowMs() + Int64(k)))
                mine += 1
            }
            changed = true; queue = true
        case "vote":
            guard let i else { break }
            if !o["on"].exists || o["on"].bool { items[i].votes.insert(id) } else { items[i].votes.remove(id) }
            changed = true; queue = true
        case "remove": if let i, id == me || items[i].by == id { items.remove(at: i); changed = true; queue = true }
        default: break
        }
        if changed { publish() }
        if queue { onQueue(Self.sorted(items).map(\.song)) }
    }

    private func snapshot() -> Room { Room(host: myName, members: members.map { Member(id: $0.id, name: $0.name) }, now: now, playing: playing, items: Self.sorted(items)) }
    private func publish() { if hosting { room = snapshot(); tell() } }

    /// Manda la sala a todos enseguida, pero como mucho cada 0,4 s.
    private func tell() {
        guard hosting, pending == nil else { return }
        let s = session, wait = 0.4 - Date().timeIntervalSince(lastSent)
        pending = Task {
            if wait > 0 { try? await Task.sleep(nanoseconds: UInt64(wait * 1e9)) }
            guard session == s else { return }
            pending = nil
            broadcast()
        }
    }

    private func broadcast() {
        lastSent = Date()
        var r = snapshot(), t = Seal.seal(token, ["s": Self.json(r)])
        // Una lista larguísima no cabe en un mensaje: se manda lo primero, que es lo que va a sonar
        while let s = t, s.utf8.count > 98_000, r.items.count > 10 { r.items = Array(r.items.prefix(r.items.count * 3 / 4)); t = Seal.seal(token, ["s": Self.json(r)]) }
        if let t { wires.forEach { $0.send(t) } }
    }

    /// Cada 15 s, para que sepan que la sala sigue viva, y fuera quien lleve 70 s sin decir nada.
    private func hostBeat(_ s: Int) async {
        var last = Date()
        while session == s {
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            guard session == s else { return }
            if Date().timeIntervalSince(last) > 20 {
                // iOS ha tenido la app parada (sin música, en segundo plano): se vuelve a abrir la puerta
                for i in members.indices where members[i].id != me { members[i].at = Date() }
                startWifi(s)
            }
            last = Date()
            let n = members.count
            members.removeAll { $0.at < last.addingTimeInterval(-70) }
            if members.count != n { publish() } else if last.timeIntervalSince(lastSent) > 15 { broadcast() }
        }
    }

    // MARK: Conexiones

    private var wires: [JamWire] = []
    private var listener: NWListener?
    private var search: Udp?

    private func startWifi(_ s: Int) {
        listener?.cancel(); search?.close()
        guard let l = try? NWListener(using: JamDirect.tcp()) else { return }
        l.newConnectionHandler = { [weak self] c in Task { @MainActor in await self?.serve(c, s) } }
        l.start(queue: .main)
        listener = l
        // Contesta a los de la Wi-Fi que preguntan dónde está este Jam
        let ask = "AGJAM? " + roomId, answer = "AGJAM! " + roomId + " "
        search = Udp(port: Self.port) { [weak l] text, from, me in
            if text == ask, let p = l?.port?.rawValue { me.send(answer + String(p), from) }
        }
        // iOS pregunta por el permiso de la red local la primera vez que se habla con ella: mejor ahora que al entrar alguien
        if let a = Udp.neighbours().first { search?.send("AGJAM", Udp.address(a, 9)) }
    }

    private func serve(_ c: NWConnection, _ s: Int) async {
        guard session == s, wires.count <= Self.maxPeople + 5 else { c.cancel(); return }
        let w = JamDirect(c, latestOnly: true)
        c.start(queue: .main)
        w.patience(8) // quien no sepa la clave, fuera enseguida
        var inside = false
        while session == s, let t = await w.line(), session == s, let o = Seal.open(token, t) {
            if !inside { inside = true; wires.append(w) }
            w.patience(70)
            onCommand(o)
            tell()
        }
        wires.removeAll { $0 === w }
        w.close(1000)
    }

    private func hostRelay(_ s: Int) async {
        var wait = 2.0
        while session == s {
            let at = Date()
            let end = await relay(s, "host", onOpen: {}) { [weak self] o in self?.onCommand(o); self?.tell() }
            if session != s || end == 409 { return } // 409: ese código ya es de otro; con la Wi-Fi sigue valiendo
            wait = Date().timeIntervalSince(at) > 60 ? 2 : min(30, wait * 2)
            try? await Task.sleep(nanoseconds: UInt64(wait * 1e9))
        }
    }

    /// Conexión por internet. Vuelve al cortarse, con el motivo (código HTTP o de cierre; 0 = sin red).
    private func relay(_ s: Int, _ role: String, onOpen: @escaping () -> Void, got: @escaping (J) -> Void) async -> Int {
        let path = "/acc/jam/" + roomId
        guard let h = headers(path), let u = URL(string: server.replacingOccurrences(of: "http", with: "ws", options: .anchored) + path + "?r=" + role) else { return 401 }
        var q = URLRequest(url: u)
        for (k, v) in h { q.setValue(v, forHTTPHeaderField: k) }
        let d = JamSocketEvents()
        let net = URLSession(configuration: .ephemeral, delegate: d, delegateQueue: .main)
        let t = net.webSocketTask(with: q)
        t.maximumMessageSize = 400_000
        let w = JamRelay(t)
        d.opened = { [weak self] in
            Task { @MainActor in
                guard let self, self.session == s else { w.close(1000); return }
                self.wires.append(w)
                onOpen()
                self.tell()
            }
        }
        t.resume()
        // Mantiene viva la conexión y se da cuenta si se ha muerto
        let alive = Task {
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 25_000_000_000)
                if Task.isCancelled { return }
                var ok = false
                t.sendPing { e in DispatchQueue.main.async { ok = e == nil } }
                try? await Task.sleep(nanoseconds: 10_000_000_000)
                if !ok, !Task.isCancelled { t.cancel(); return }
            }
        }
        while let m = try? await t.receive() {
            if session == s, case let .string(text) = m, let o = Seal.open(token, text) { got(o) }
        }
        alive.cancel()
        try? await Task.sleep(nanoseconds: 300_000_000) // el motivo del cierre llega un poco después
        wires.removeAll { $0 === w }
        net.finishTasksAndInvalidate()
        if let c = d.code { return c }
        let http = (t.response as? HTTPURLResponse)?.statusCode ?? 0
        return http == 101 ? t.closeCode.rawValue : http
    }

    // MARK: El invitado

    private var heard = Date()

    private func guestLoop(_ s: Int, _ inside: Once) async {
        var lostAt = Date(), again = 0
        func fail(_ text: String) {
            if session == s { notice = text; close(tell: false) }
            inside.done(false)
        }
        let got: (J) -> Void = { [weak self] o in
            guard let self, self.session == s else { return }
            self.heard = Date()
            if o["end"].exists { fail(tr("El Jam ha terminado")) } else if o["s"].dict != nil { self.room = Self.room(o["s"]); inside.done(true) }
        }
        while session == s {
            let (host, blocked) = test == 2 ? (nil, false) : await findOnWifi()
            guard session == s else { break }
            var end = -1
            if let host { end = await direct(s, host, got) }
            guard session == s else { break }
            // Por internet solo si en la Wi-Fi no está
            if end == -1 {
                let beat = Task { await heartbeat(s) }
                end = await relay(s, "guest", onOpen: { [weak self] in self?.link = .internet; self?.hello() }, got: got)
                beat.cancel()
            }
            guard session == s else { break }
            if room == nil {
                // La primera vez iOS está preguntando por el permiso de la red local: se le da tiempo a contestar
                if blocked, end == 404, again < 4 { again += 1; try? await Task.sleep(nanoseconds: 2_000_000_000); continue }
                switch end {
                case 404: fail(tr("No encuentro ese Jam. Mira que el código esté bien y que siga abierto"))
                case 409: fail(tr("Este Jam ya está lleno"))
                case 401: fail(tr("Inicia sesión para entrar en un Jam"))
                default: fail(tr("No se ha podido conectar. Comprueba tu conexión"))
                }
                return
            }
            if end == 4001 { fail(tr("El Jam ha terminado")); return }
            if link != .lost { link = .lost; lostAt = Date() }
            if Date().timeIntervalSince(lostAt) > 180 { fail(tr("Se ha perdido la conexión con el Jam")); return }
            try? await Task.sleep(nanoseconds: 3_000_000_000)
        }
        inside.done(false)
    }

    private func hello() { if let t = Seal.seal(token, command("hi")) { wires.forEach { $0.send(t) } } }

    /// «Sigo aquí» cada 15 s. Si el anfitrión lleva 50 s callado, se corta para volver a buscarlo.
    private func heartbeat(_ s: Int) async {
        heard = Date()
        while session == s, !Task.isCancelled {
            try? await Task.sleep(nanoseconds: 15_000_000_000)
            if session != s || Task.isCancelled { return }
            if Date().timeIntervalSince(heard) > 50 { wires.forEach { $0.close(1000) }; heard = Date() } else { hello() }
        }
    }

    /// Apple no deja preguntar «al aire» sin un permiso especial, así que se pregunta casa por casa.
    /// blocked: iOS no deja hablar con la red local (aún no se ha contestado al permiso, o se ha dicho que no).
    private func findOnWifi() async -> (NWEndpoint?, blocked: Bool) {
        let ask = "AGJAM? " + roomId, id = roomId
        var hit: NWEndpoint?
        guard let u = Udp(port: 0, got: { text, from, _ in
            let w = text.components(separatedBy: " ")
            guard hit == nil, w.count == 3, w[0] == "AGJAM!", w[1] == id, let p = UInt16(w[2]), p > 0, let port = NWEndpoint.Port(rawValue: p) else { return }
            hit = .hostPort(host: NWEndpoint.Host(Udp.text(from)), port: port)
        }) else { return (nil, false) }
        defer { u.close() }
        let near = (test == 1 ? [0x7F00_0001] : []) + Udp.neighbours()
        var sent = 0
        for n in 0..<4 {
            if n != 2 {
                for (i, a) in near.enumerated() {
                    if u.send(ask, Udp.address(a, Self.port)) { sent += 1 }
                    if i % 64 == 63 { try? await Task.sleep(nanoseconds: 4_000_000) }
                }
            }
            for _ in 0..<15 {
                if let hit { return (hit, false) }
                try? await Task.sleep(nanoseconds: 30_000_000)
            }
        }
        return (hit, sent == 0 && !near.isEmpty)
    }

    /// Conectado directamente al anfitrión. -1 = no se ha podido; otro = se ha cortado.
    private func direct(_ s: Int, _ to: NWEndpoint, _ got: (J) -> Void) async -> Int {
        let c = NWConnection(to: to, using: JamDirect.tcp())
        let w = JamDirect(c, latestOnly: false)
        guard await w.connect() else { w.close(1000); return -1 }
        w.patience(60)
        wires.append(w)
        hello()
        let beat = Task { await heartbeat(s) }
        var first = true
        while session == s, let t = await w.line(), session == s, let o = Seal.open(token, t) {
            if first { first = false; link = .wifi }
            w.patience(60)
            got(o)
        }
        beat.cancel()
        wires.removeAll { $0 === w }
        w.close(1000)
        return first ? -1 : 1000
    }

    /// Solo en las capturas: enseñar una sala inventada, sin conectarse a nada.
    func preview(_ r: Room, _ c: String, host: Bool) { room = r; code = c; hosting = host; link = .wifi }

    // MARK: Datos

    nonisolated private static func hex<S: Sequence>(_ b: S) -> String where S.Element == UInt8 { b.map { String(format: "%02x", $0) }.joined() }
    private static func clean(_ n: String) -> String {
        let t = String(n.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) }.map(Character.init)).trimmingCharacters(in: .whitespaces).prefix(40)
        return t.isEmpty ? tr("Alguien") : String(t)
    }

    private static func json(_ s: Song) -> [String: Any] { ["id": s.id, "t": String(s.title.prefix(200)), "a": String(s.artist.prefix(200)), "th": s.thumb] }
    private static func song(_ o: J) -> Song? {
        guard var s = Song(json: o), !s.title.trimmingCharacters(in: .whitespaces).isEmpty else { return nil }
        s.title = String(s.title.prefix(200)); s.artist = String(s.artist.prefix(200))
        if s.thumb.count >= 500 { s.thumb = Song.thumb(s.id) }
        return s
    }

    private static func json(_ r: Room) -> [String: Any] {
        ["h": r.host, "p": r.playing, "l": 1, "now": r.now.map { json($0) as Any } ?? NSNull(),
         "mem": r.members.map { ["i": $0.id, "n": $0.name] },
         "it": r.items.map { ["s": json($0.song), "b": $0.by, "bn": $0.byName, "v": Array($0.votes), "at": $0.at] as [String: Any] }]
    }

    private static func room(_ o: J) -> Room {
        Room(host: clean(o["h"].str ?? ""), members: o["mem"].arr.prefix(maxPeople).map { Member(id: $0["i"].str ?? "", name: clean($0["n"].str ?? "")) },
             now: song(o["now"]), playing: o["p"].bool, items: o["it"].arr.prefix(maxItems).compactMap { x in
                 song(x["s"]).map { Item(song: $0, by: x["b"].str ?? "", byName: clean(x["bn"].str ?? ""), votes: Set(x["v"].arr.compactMap(\.str)), at: x["at"].int64 ?? 0) }
             }, lists: (o["l"].int64 ?? 0) > 0)
    }

    /// Contesta una sola vez.
    @MainActor
    final class Once {
        private var k: CheckedContinuation<Bool, Never>?
        init(_ k: CheckedContinuation<Bool, Never>) { self.k = k }
        func done(_ v: Bool) { k?.resume(returning: v); k = nil }
    }
}

// MARK: - Los cables

@MainActor
protocol JamWire: AnyObject {
    func send(_ text: String)
    func close(_ code: Int)
}

/// Conexión directa por la Wi-Fi: una línea cifrada por mensaje.
@MainActor
final class JamDirect: JamWire {
    private let c: NWConnection
    /// Al invitado le basta con la última versión de la sala; del invitado no se puede perder nada.
    private let latestOnly: Bool
    private var queue: [String] = []
    private var busy = false
    private var buffer = Data()
    private var until = Date.distantFuture
    private var watch: Task<Void, Never>?

    init(_ c: NWConnection, latestOnly: Bool) { self.c = c; self.latestOnly = latestOnly }

    nonisolated static func tcp() -> NWParameters {
        let o = NWProtocolTCP.Options()
        o.noDelay = true
        return NWParameters(tls: nil, tcp: o)
    }

    func connect() async -> Bool {
        let c = self.c
        return await withCheckedContinuation { k in
            let once = Jam.Once(k)
            c.stateUpdateHandler = { st in
                Task { @MainActor in
                    switch st {
                    case .ready: once.done(true)
                    case .failed, .cancelled, .waiting: once.done(false)
                    default: break
                    }
                }
            }
            c.start(queue: .main)
            Task { @MainActor in try? await Task.sleep(nanoseconds: 2_500_000_000); once.done(false) }
        }
    }

    /// Se corta si en [seconds] no llega nada.
    func patience(_ seconds: Double) {
        until = Date().addingTimeInterval(seconds)
        guard watch == nil else { return }
        watch = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 2_000_000_000)
                guard let self else { return }
                if Date() > self.until { self.c.cancel(); return }
            }
        }
    }

    /// La siguiente línea; nil = se ha cortado.
    func line() async -> String? {
        while true {
            if let i = buffer.firstIndex(of: 10) {
                let l = String(decoding: buffer[buffer.startIndex..<i], as: UTF8.self)
                buffer = Data(buffer[(i + 1)...])
                return l
            }
            if buffer.count >= 100_000 { return nil }
            let c = self.c
            let (d, end): (Data?, Bool) = await withCheckedContinuation { k in
                c.receive(minimumIncompleteLength: 1, maximumLength: 65_536) { d, _, done, e in k.resume(returning: (d, done || e != nil)) }
            }
            if let d, !d.isEmpty { buffer.append(d) } else if end { return nil }
        }
    }

    func send(_ text: String) {
        if latestOnly { queue = [text] } else { queue.append(text) }
        pump()
    }

    private func pump() {
        guard !busy, !queue.isEmpty else { return }
        busy = true
        c.send(content: Data((queue.removeFirst() + "\n").utf8), completion: .contentProcessed { [weak self] e in
            Task { @MainActor in
                self?.busy = false
                if e == nil { self?.pump() }
            }
        })
    }

    func close(_ code: Int) {
        watch?.cancel()
        let c = self.c
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { c.cancel() }
    }
}

/// Conexión por el servidor.
@MainActor
final class JamRelay: JamWire {
    private let t: URLSessionWebSocketTask
    init(_ t: URLSessionWebSocketTask) { self.t = t }
    func send(_ text: String) { t.send(.string(text)) { _ in } }
    func close(_ code: Int) { t.cancel(with: URLSessionWebSocketTask.CloseCode(rawValue: code) ?? .normalClosure, reason: nil) }
}

final class JamSocketEvents: NSObject, URLSessionWebSocketDelegate {
    var opened: (() -> Void)?
    var code: Int?
    func urlSession(_ s: URLSession, webSocketTask: URLSessionWebSocketTask, didOpenWithProtocol p: String?) { opened?(); opened = nil }
    func urlSession(_ s: URLSession, webSocketTask: URLSessionWebSocketTask, didCloseWith c: URLSessionWebSocketTask.CloseCode, reason: Data?) { code = c.rawValue }
}

/// Mensajes sueltos por la red local. Avisa en el hilo principal.
final class Udp {
    private let fd: Int32
    private var source: DispatchSourceRead?

    init?(port: UInt16, got: @escaping (String, sockaddr_in, Udp) -> Void) {
        let fd = socket(AF_INET, SOCK_DGRAM, 0)
        self.fd = fd
        guard fd >= 0 else { return nil }
        var yes: Int32 = 1
        setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &yes, socklen_t(MemoryLayout<Int32>.size))
        _ = fcntl(fd, F_SETFL, O_NONBLOCK)
        var a = Udp.address(0, port)
        let ok = withUnsafePointer(to: &a) { $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { Darwin.bind(fd, $0, socklen_t(MemoryLayout<sockaddr_in>.size)) } }
        guard ok == 0 else { Darwin.close(fd); return nil }
        let src = DispatchSource.makeReadSource(fileDescriptor: fd, queue: .main)
        src.setEventHandler { [weak self, weak src] in
            var buf = [UInt8](repeating: 0, count: 200)
            for _ in 0..<50 {
                var from = sockaddr_in(), len = socklen_t(MemoryLayout<sockaddr_in>.size)
                let n = withUnsafeMutablePointer(to: &from) { p in p.withMemoryRebound(to: sockaddr.self, capacity: 1) { recvfrom(fd, &buf, buf.count, 0, $0, &len) } }
                if n < 0 { if errno != EAGAIN, errno != EINTR { src?.cancel() }; return }
                if let self { got(String(decoding: buf[0..<n], as: UTF8.self), from, self) }
            }
        }
        src.setCancelHandler { Darwin.close(fd) }
        src.resume()
        source = src
    }

    func close() { source?.cancel(); source = nil }
    deinit { source?.cancel() }

    @discardableResult
    func send(_ text: String, _ to: sockaddr_in) -> Bool {
        guard source != nil else { return false }
        var a = to
        let b = Array(text.utf8)
        return withUnsafePointer(to: &a) { $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { sendto(fd, b, b.count, 0, $0, socklen_t(MemoryLayout<sockaddr_in>.size)) } } == b.count
    }

    static func address(_ ip: UInt32, _ port: UInt16) -> sockaddr_in {
        var a = sockaddr_in()
        a.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        a.sin_family = sa_family_t(AF_INET)
        a.sin_port = port.bigEndian
        a.sin_addr = in_addr(s_addr: ip.bigEndian)
        return a
    }

    static func text(_ a: sockaddr_in) -> String {
        let n = UInt32(bigEndian: a.sin_addr.s_addr)
        return "\(n >> 24).\(n >> 16 & 255).\(n >> 8 & 255).\(n & 255)"
    }

    /// Las direcciones de mi misma red de casa (como mucho 254 por red).
    static func neighbours() -> [UInt32] {
        var list: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&list) == 0 else { return [] }
        defer { freeifaddrs(list) }
        var nets: [UInt32] = [], out: [UInt32] = []
        var p = list
        while let i = p?.pointee {
            p = i.ifa_next
            let name = String(cString: i.ifa_name), f = Int32(i.ifa_flags)
            // en… = la Wi-Fi; bridge… = quien está conectado a la zona Wi-Fi de este iPhone
            guard name.hasPrefix("en") || name.hasPrefix("bridge"), f & IFF_UP != 0, let sa = i.ifa_addr, sa.pointee.sa_family == sa_family_t(AF_INET) else { continue }
            let me = UInt32(bigEndian: sa.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { $0.pointee.sin_addr.s_addr })
            guard me >> 24 == 10 || me >> 20 == 0xAC1 || me >> 16 == 0xC0A8, !nets.contains(me >> 8), nets.count < 3 else { continue }
            nets.append(me >> 8)
            out += (1...254).map { me & 0xFFFF_FF00 | $0 }.filter { $0 != me }
        }
        return out
    }
}
