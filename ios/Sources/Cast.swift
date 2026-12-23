import Foundation
import Network
import SwiftUI

// MARK: - Chromecast, teles y altavoces con Google Cast (sin las librerías de Google, como en Android y en el PC)

struct CastDevice: Identifiable, Hashable {
    let id: String
    let name: String
    let model: String
    let endpoint: NWEndpoint
}

/// El sobre de cada mensaje (protobuf): versión, de quién, para quién, tema, tipo y texto; delante, lo que mide.
enum CastWire {
    static func pack(_ space: String, _ text: String, to: String) -> Data {
        var b = Data()
        func number(_ v: Int) { var n = v; while n > 0x7F { b.append(UInt8(n & 0x7F | 0x80)); n >>= 7 }; b.append(UInt8(n)) }
        func string(_ field: Int, _ v: String) { let d = Data(v.utf8); b.append(UInt8(field << 3 | 2)); number(d.count); b.append(d) }
        b.append(contentsOf: [1 << 3, 0])
        string(2, "sender-0"); string(3, to); string(4, space)
        b.append(contentsOf: [5 << 3, 0])
        string(6, text)
        let n = UInt32(b.count)
        return Data([UInt8(n >> 24 & 255), UInt8(n >> 16 & 255), UInt8(n >> 8 & 255), UInt8(n & 255)]) + b
    }

    /// (tema, texto)
    static func unpack(_ data: Data) -> (String, String) {
        let b = [UInt8](data)
        var i = 0, space = "", text = "{}"
        func number() -> Int { var r = 0, s = 0; while i < b.count { let c = Int(b[i]); i += 1; r |= (c & 0x7F) << s; if c & 0x80 == 0 { break }; s += 7; if s > 35 { break } }; return r }
        while i < b.count {
            let tag = number()
            guard tag & 7 == 2 else { _ = number(); continue }
            let n = number()
            guard n >= 0, i + n <= b.count else { break }
            let v = String(decoding: b[i..<(i + n)], as: UTF8.self)
            i += n
            if tag >> 3 == 4 { space = v } else if tag >> 3 == 6 { text = v }
        }
        return (space, text)
    }
}

/// Habla con el aparato: un canal cifrado por la Wi-Fi con mensajes cortos. Usa el reproductor normal que traen todos.
@MainActor
final class CastLink {
    struct Status { let state: String; let idle: String; let id: String; let seconds: Double }

    var onReady: () -> Void = {}
    var onMedia: (Status) -> Void = { _ in }
    var onVolume: (Double) -> Void = { _ in }
    var onGone: () -> Void = {}

    private let conn: NWConnection
    private var buffer = Data()
    private var request = 1
    private var transport: String?
    private var session: String?
    private var media = -1
    private var closed = false
    private var beat: Task<Void, Never>?
    private var heard = Date()

    private static let main = "receiver-0", player = "CC1AD845"
    private static let connection = "urn:x-cast:com.google.cast.tp.connection", heartbeat = "urn:x-cast:com.google.cast.tp.heartbeat"
    private static let receiver = "urn:x-cast:com.google.cast.receiver", mediaSpace = "urn:x-cast:com.google.cast.media"

    init(_ to: NWEndpoint) {
        // Los aparatos usan un certificado propio (no uno de internet). Solo vale para esta conexión, dentro de casa.
        let tls = NWProtocolTLS.Options()
        sec_protocol_options_set_verify_block(tls.securityProtocolOptions, { _, _, done in done(true) }, .main)
        conn = NWConnection(to: to, using: NWParameters(tls: tls))
    }

    /// La dirección del iPhone por la que llega el aparato.
    var address: String? {
        guard case let .hostPort(host, _)? = conn.currentPath?.localEndpoint else { return nil }
        let h = "\(host)".components(separatedBy: "%")[0]
        return h.contains(":") ? "[\(h)]" : h
    }

    func open() {
        conn.stateUpdateHandler = { [weak self] s in
            Task { @MainActor in
                guard let self else { return }
                switch s {
                case .ready: self.hello()
                case .failed, .cancelled: self.gone()
                default: break
                }
            }
        }
        conn.start(queue: .main)
    }

    private func hello() {
        receive()
        send(Self.connection, ["type": "CONNECT"], Self.main)
        send(Self.receiver, ["type": "LAUNCH", "appId": Self.player], Self.main, true)
        heard = Date()
        beat = Task { [weak self] in
            while !Task.isCancelled {
                guard let self, !self.closed else { return }
                if Date().timeIntervalSince(self.heard) > 20 { self.gone(); return }
                self.send(Self.heartbeat, ["type": "PING"], Self.main)
                try? await Task.sleep(nanoseconds: 5_000_000_000)
            }
        }
    }

    func load(_ id: String, url: String, title: String, artist: String, cover: String, seconds: Double, play: Bool) {
        media = -1
        let info: [String: Any] = ["metadataType": 3, "title": title, "artist": artist, "images": [["url": cover]]]
        let m: [String: Any] = ["contentId": url, "contentType": "audio/mp4", "streamType": "BUFFERED", "metadata": info, "customData": ["id": id]]
        toApp(["type": "LOAD", "media": m, "autoplay": play, "currentTime": seconds])
    }

    func play() { command("PLAY") }
    func pause() { command("PAUSE") }
    func seek(_ s: Double) { command("SEEK", ["currentTime": s]) }
    func ask() { command("GET_STATUS") }
    func volume(_ v: Double) { send(Self.receiver, ["type": "SET_VOLUME", "volume": ["level": min(1, max(0, v))]], Self.main, true) }

    /// Lo deja como estaba: cierra el reproductor del aparato.
    func close() {
        guard !closed else { return }
        if let s = session { send(Self.receiver, ["type": "STOP", "sessionId": s], Self.main, true) }
        send(Self.connection, ["type": "CLOSE"], Self.main)
        closed = true
        beat?.cancel()
        let c = conn
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { c.cancel() }
    }

    private func command(_ type: String, _ more: [String: Any] = [:]) {
        guard media >= 0 else { return }
        var o = more
        o["type"] = type
        o["mediaSessionId"] = media
        toApp(o)
    }

    private func toApp(_ o: [String: Any]) { if let t = transport { send(Self.mediaSpace, o, t, true) } }

    private func send(_ space: String, _ o: [String: Any], _ to: String, _ numbered: Bool = false) {
        guard !closed else { return }
        var o = o
        if numbered { o["requestId"] = request; request += 1 }
        guard let d = try? JSONSerialization.data(withJSONObject: o) else { return }
        conn.send(content: CastWire.pack(space, String(decoding: d, as: UTF8.self), to: to), completion: .contentProcessed { _ in })
    }

    private func gone() {
        guard !closed else { return }
        closed = true
        beat?.cancel()
        conn.cancel()
        onGone()
    }

    private func receive() {
        conn.receive(minimumIncompleteLength: 1, maximumLength: 65_536) { [weak self] d, _, end, err in
            Task { @MainActor in
                guard let self, !self.closed else { return }
                if let d { self.buffer.append(d); self.heard = Date(); self.take() }
                if end || err != nil { self.gone() } else { self.receive() }
            }
        }
    }

    private func take() {
        while buffer.count >= 4 {
            let n = buffer.prefix(4).reduce(0) { $0 << 8 | Int($1) }
            guard n > 0, n < 1_000_000 else { gone(); return }
            guard buffer.count >= 4 + n else { return }
            let (space, text) = CastWire.unpack(Data(buffer.dropFirst(4).prefix(n)))
            buffer = Data(buffer.dropFirst(4 + n))
            if let o = (try? JSONSerialization.jsonObject(with: Data(text.utf8))) as? [String: Any] { message(space, o) }
        }
    }

    private func message(_ space: String, _ o: [String: Any]) {
        switch o["type"] as? String ?? "" {
        case "PING": send(Self.heartbeat, ["type": "PONG"], Self.main)
        case "CLOSE": if space == Self.connection, transport != nil { gone() }
        case "LAUNCH_ERROR": gone()
        case "RECEIVER_STATUS":
            guard let st = o["status"] as? [String: Any] else { return }
            if let v = (st["volume"] as? [String: Any])?["level"] as? NSNumber { onVolume(v.doubleValue) }
            let apps = st["applications"] as? [[String: Any]] ?? []
            guard let app = apps.first(where: { $0["appId"] as? String == Self.player }) else { if transport != nil { gone() }; return }
            if transport == nil, let t = app["transportId"] as? String {
                session = app["sessionId"] as? String
                transport = t
                send(Self.connection, ["type": "CONNECT"], t)
                onReady()
            }
        case "MEDIA_STATUS":
            guard let st = (o["status"] as? [[String: Any]])?.first else { return }
            if let m = st["mediaSessionId"] as? NSNumber { media = m.intValue }
            let id = ((st["media"] as? [String: Any])?["customData"] as? [String: Any])?["id"] as? String ?? ""
            onMedia(Status(state: st["playerState"] as? String ?? "", idle: st["idleReason"] as? String ?? "", id: id, seconds: (st["currentTime"] as? NSNumber)?.doubleValue ?? 0))
        case "LOAD_FAILED", "LOAD_CANCELLED": onMedia(Status(state: "IDLE", idle: o["type"] as? String ?? "", id: "", seconds: 0))
        default: break
        }
    }
}

/// Le da el audio al aparato por la Wi-Fi. Solo lo que suena, y solo a quien sepa la dirección (cambia cada vez).
final class CastServer {
    private let queue = DispatchQueue(label: "cast-audio")
    private let secret = UUID().uuidString.replacingOccurrences(of: "-", with: "")
    private var listener: NWListener?
    private var files: [String: URL] = [:]

    /// El puerto, cuando ya está abierto; nil si no se puede.
    func start() async -> UInt16? {
        guard let l = try? NWListener(using: .tcp) else { return nil }
        listener = l
        l.newConnectionHandler = { [weak self] c in
            guard let self else { return }
            c.start(queue: self.queue)
            self.read(c, Data())
        }
        l.start(queue: queue)
        for _ in 0..<60 {
            if let p = l.port, p.rawValue > 0, l.state == .ready { return p.rawValue }
            try? await Task.sleep(nanoseconds: 50_000_000)
        }
        return nil
    }

    func path(_ id: String, _ file: URL) -> String { queue.sync { files[id] = file }; return "/\(secret)/\(id)" }
    func stop() { listener?.cancel(); listener = nil }

    private func read(_ c: NWConnection, _ had: Data) {
        c.receive(minimumIncompleteLength: 1, maximumLength: 16_384) { [weak self] d, _, end, err in
            guard let self, let d, err == nil else { c.cancel(); return }
            let all = had + d
            if let r = all.range(of: Data("\r\n\r\n".utf8)) { self.answer(c, String(decoding: all[..<r.lowerBound], as: UTF8.self)) }
            else if end || all.count > 32_768 { c.cancel() } else { self.read(c, all) }
        }
    }

    /// Qué trozo se pide: (desde, hasta) o nil si no hay.
    static func range(_ head: String, _ total: Int) -> (Int, Int)? {
        guard let line = head.components(separatedBy: "\r\n").first(where: { $0.lowercased().hasPrefix("range:") }), let eq = line.range(of: "bytes=") else { return nil }
        let p = line[eq.upperBound...].components(separatedBy: "-")
        guard p.count >= 2, let from = Int(p[0].trimmingCharacters(in: .whitespaces)), from < total else { return nil }
        return (from, min(Int(p[1].trimmingCharacters(in: .whitespaces)) ?? total - 1, total - 1))
    }

    private func answer(_ c: NWConnection, _ head: String) {
        let first = head.components(separatedBy: " ")
        let id = first.count > 1 && first[1].hasPrefix("/\(secret)/") ? String(first[1].dropFirst(secret.count + 2)) : ""
        guard let file = files[id], let data = try? Data(contentsOf: file, options: .mappedIfSafe), !data.isEmpty else {
            c.send(content: Data("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".utf8), completion: .contentProcessed { _ in c.cancel() })
            return
        }
        let r = Self.range(head, data.count)
        let (from, to) = r ?? (0, data.count - 1)
        var h = r == nil ? "HTTP/1.1 200 OK\r\n" : "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes \(from)-\(to)/\(data.count)\r\n"
        h += "Content-Type: audio/mp4\r\nAccept-Ranges: bytes\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\nContent-Length: \(to - from + 1)\r\n\r\n"
        let body = first[0] == "HEAD" ? Data() : data[from...to]
        c.send(content: Data(h.utf8) + body, contentContext: .finalMessage, isComplete: true, completion: .contentProcessed { _ in })
        // Se cierra cuando el aparato lo tiene todo
        c.receive(minimumIncompleteLength: 1, maximumLength: 1024) { _, _, _, _ in c.cancel() }
    }
}

/// La música en el aparato: el iPhone sigue mandando (cola, letra, pantalla de bloqueo) pero callado, y se pone a su compás.
@MainActor
final class Cast: ObservableObject {
    static let shared = Cast()
    @Published private(set) var devices: [CastDevice] = []
    @Published private(set) var current: CastDevice?
    @Published private(set) var connecting: String?
    @Published private(set) var volume = 0.5
    var active: Bool { current != nil }

    private var browser: NWBrowser?
    private var link: CastLink?
    private var server: CastServer?
    private var base = ""
    private var loaded: String?
    private var started = false
    private var settle = Date.distantPast
    private var poll: Task<Void, Never>?
    private var loading: Task<Void, Never>?

    private init() {}

    func find() {
        guard browser == nil else { return }
        let b = NWBrowser(for: .bonjourWithTXTRecord(type: "_googlecast._tcp", domain: nil), using: .tcp)
        b.browseResultsChangedHandler = { [weak self] results, _ in
            let l: [CastDevice] = results.map { r in
                var t: [String: String] = [:]
                if case let .bonjour(txt) = r.metadata { t = txt.dictionary }
                var name = "Chromecast"
                if case let .service(n, _, _, _) = r.endpoint { name = n }
                return CastDevice(id: t["id"] ?? name, name: t["fn"] ?? name, model: t["md"] ?? "", endpoint: r.endpoint)
            }
            Task { @MainActor in self?.devices = l.sorted { $0.name.lowercased() < $1.name.lowercased() } }
        }
        b.start(queue: .main)
        browser = b
    }

    func stopFinding() { browser?.cancel(); browser = nil }

    func connect(_ d: CastDevice) {
        guard connecting == nil, current?.id != d.id else { return }
        disconnect()
        connecting = d.id
        let l = CastLink(d.endpoint), s = CastServer()
        link = l
        server = s
        l.onVolume = { [weak self, weak l] v in if let self, self.link === l { self.volume = v } }
        l.onMedia = { [weak self, weak l] st in if let self, self.link === l { self.heard(st) } }
        l.onGone = { [weak self, weak l] in if let self, self.link === l { self.lost(d) } }
        l.onReady = { [weak self, weak l] in
            Task { @MainActor in
                guard let self, let l, self.link === l else { return }
                guard let me = l.address, let port = await s.start(), self.link === l else { self.lost(d); return }
                self.base = "http://\(me):\(port)"
                self.connecting = nil
                self.current = d
                Player.shared.applyCast()
                if let song = Player.shared.current { self.load(song, at: Player.shared.livePosition) }
                self.poll = Task { [weak self] in while !Task.isCancelled { try? await Task.sleep(nanoseconds: 5_000_000_000); self?.link?.ask() } }
            }
        }
        l.open()
        Task {
            try? await Task.sleep(nanoseconds: 15_000_000_000)
            if link === l, connecting == d.id { disconnect(); Toast.shared.show(d.name + tr(" no responde")) }
        }
    }

    private func lost(_ d: CastDevice) {
        let was = active
        if was { Player.shared.pause() } // que no se ponga a sonar de golpe en el iPhone
        disconnect()
        Toast.shared.show(was ? tr("Ya no suena en ") + d.name : tr("No se ha podido conectar con ") + d.name)
    }

    /// Vuelve a sonar en el iPhone.
    func disconnect() {
        poll?.cancel(); loading?.cancel()
        link?.close(); server?.stop()
        link = nil; server = nil; loaded = nil; started = false
        current = nil; connecting = nil
        Player.shared.applyCast()
    }

    func changeVolume(_ v: Double) { volume = v; link?.volume(v) }

    // MARK: El iPhone manda…

    func load(_ s: Song, at: Double) {
        guard active, let l = link, let srv = server else { return }
        loaded = s.id
        started = false
        settle = Date().addingTimeInterval(1.5)
        loading?.cancel()
        l.pause() // la de antes calla ya, no cuando llegue esta
        let asked = Date()
        loading = Task {
            guard let file = await Self.file(s) else {
                if self.loaded == s.id, !Task.isCancelled { Toast.shared.show(tr("Esa canción no se puede poner en ") + (self.current?.name ?? "")); Player.shared.next() }
                return
            }
            guard !Task.isCancelled, self.loaded == s.id, self.link === l else { return }
            // Mientras se bajaba, el iPhone ha seguido (callado): se empieza por donde se pidió
            let from = Date().timeIntervalSince(asked) < 15 ? at : Player.shared.livePosition
            self.settle = Date().addingTimeInterval(1.5)
            l.load(s.id, url: self.base + srv.path(s.id, file), title: s.title, artist: s.artist, cover: s.thumb.replacingOccurrences(of: "hqdefault", with: "sddefault"), seconds: from, play: Player.shared.isPlaying)
        }
    }

    func play() { guard active else { return }; settle = Date().addingTimeInterval(1.5); link?.play() }
    func pause() { guard active else { return }; settle = Date().addingTimeInterval(1.5); link?.pause() }
    func seek(_ s: Double) { guard active else { return }; settle = Date().addingTimeInterval(1.5); link?.seek(s) }

    /// La canción entera: la descargada o, si no, se baja ahora (un par de segundos; se guardan las últimas).
    private static func file(_ s: Song) async -> URL? {
        if let u = Downloads.shared.url(s.id) { return u }
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("cast", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let f = dir.appendingPathComponent(s.id + ".m4a")
        if FileManager.default.fileExists(atPath: f.path) { return f }
        for _ in 0..<2 {
            if let d = try? await whole(s.id) {
                let old = ((try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.creationDateKey])) ?? [])
                    .sorted { ((try? $0.resourceValues(forKeys: [.creationDateKey]))?.creationDate ?? .distantPast) > ((try? $1.resourceValues(forKeys: [.creationDateKey]))?.creationDate ?? .distantPast) }
                for o in old.dropFirst(6) { try? FileManager.default.removeItem(at: o) }
                if (try? d.write(to: f, options: .atomic)) != nil { return f }
            }
            if Task.isCancelled { return nil }
            await StreamResolver.shared.invalidate(s.id)
        }
        return nil
    }

    private static func whole(_ id: String) async throws -> Data {
        let info = try await StreamResolver.shared.info(id)
        var out = Data(), total = Int.max
        // A trozos: entera de una vez, YouTube la da despacio
        while out.count < total {
            var r = URLRequest(url: info.url)
            r.timeoutInterval = 20
            r.setValue("bytes=\(out.count)-\(out.count + (1 << 20) - 1)", forHTTPHeaderField: "Range")
            let (d, resp) = try await URLSession.shared.data(for: r)
            guard let h = resp as? HTTPURLResponse, h.statusCode == 206 || h.statusCode == 200, !d.isEmpty else { throw URLError(.badServerResponse) }
            out.append(d)
            if h.statusCode == 200 { break }
            total = Int((h.value(forHTTPHeaderField: "Content-Range") ?? "").components(separatedBy: "/").last ?? "") ?? out.count
            try Task.checkCancellation()
        }
        return out
    }

    // MARK: …y se pone a su compás

    private func heard(_ st: CastLink.Status) {
        let p = Player.shared
        guard active, st.id.isEmpty || st.id == loaded else { return }
        let calm = Date() > settle
        switch st.state {
        case "PLAYING":
            let drift = abs(p.livePosition - st.seconds)
            if !started || drift > 0.7 && calm {
                started = true
                if drift > 0.15 { p.seek(st.seconds, tell: false) }
            }
            if !p.isPlaying, calm { p.resume() }
        case "PAUSED": if started, p.isPlaying, calm { p.pause() } // desde la tele, el altavoz o su mando
        case "IDLE": if st.idle == "ERROR" || st.idle == "LOAD_FAILED" {
            Toast.shared.show(tr("Esa canción no se puede poner en ") + (current?.name ?? ""))
            loaded = nil
            p.next()
        }
        default: break
        }
    }
}

// MARK: - «Escuchar en»

struct DevicesSheet: View {
    @ObservedObject private var cast = Cast.shared
    @State private var waited = false
    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 9) {
                Text(tr("Escuchar en")).font(.fig(25, .heavy)).foregroundColor(.white).padding(.bottom, 6)
                row("iphone", tr("Este iPhone"), cast.current == nil ? tr("Sonando aquí") : "", cast.current == nil, false) { if cast.active { cast.disconnect() } }
                ForEach(cast.devices) { d in
                    let on = cast.current?.id == d.id, busy = cast.connecting == d.id
                    row("tv", d.name, on ? tr("Sonando aquí") : busy ? tr("Conectando…") : d.model, on, busy) { if !on { cast.connect(d) } }
                }
                if cast.active {
                    HStack(spacing: 12) {
                        Image(systemName: "speaker.wave.2.fill").foregroundColor(.white.opacity(0.7))
                        Slider(value: Binding(get: { cast.volume }, set: { cast.changeVolume($0) }), in: 0...1).tint(.white)
                    }
                    .padding(.horizontal, 8).padding(.vertical, 8).accessibilityLabel(tr("Volumen"))
                }
                if cast.devices.isEmpty {
                    HStack(spacing: 14) { if !waited { ProgressView().tint(.white) }; Text(waited ? tr("No hay ningún Chromecast ni tele con Google Cast en tu Wi-Fi") : tr("Buscando Chromecast, teles y altavoces en tu Wi-Fi")).font(.fig(14)).foregroundColor(.white.opacity(0.6)) }.padding(14)
                    if waited { Text(tr("Los Echo (Alexa) se conectan por Bluetooth, en los Ajustes del iPhone.")).font(.fig(14)).foregroundColor(.white.opacity(0.6)).padding(.horizontal, 14) }
                }
            }
            .padding(20)
        }
        .background(Color.panel.ignoresSafeArea())
        .presentationDetents([.medium, .large])
        .onAppear { cast.find() }
        .task { try? await Task.sleep(nanoseconds: 8_000_000_000); waited = true }
        .onDisappear { cast.stopFinding() }
    }

    private func row(_ icon: String, _ name: String, _ detail: String, _ on: Bool, _ busy: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 14) {
                ZStack {
                    RoundedRectangle(cornerRadius: 14).fill(on ? Color.accentGreen : Color.white.opacity(0.1))
                    if busy { ProgressView().tint(.white) } else { Image(systemName: icon).font(.system(size: 18, weight: .semibold)).foregroundColor(on ? .black : .white) }
                }
                .frame(width: 42, height: 42)
                VStack(alignment: .leading, spacing: 2) {
                    Text(name).font(.fig(16, .bold)).foregroundColor(.white).lineLimit(1)
                    if !detail.isEmpty { Text(detail).font(.fig(13)).foregroundColor(on ? .accentGreen : .white.opacity(0.55)).lineLimit(1) }
                }
                Spacer()
            }
            .padding(12).background(RoundedRectangle(cornerRadius: 20).fill(on ? Color.accentGreen.opacity(0.16) : Color.white.opacity(0.06)))
        }
        .buttonStyle(Bounce(scale: 0.97))
    }
}

struct CastButton: View {
    @ObservedObject private var cast = Cast.shared
    @State private var open = false
    var body: some View {
        Button { open = true } label: { Image(systemName: "tv.and.hifispeaker.fill").font(.system(size: 18)).foregroundColor(cast.active ? .accentGreen : .white.opacity(0.85)) }
            .accessibilityLabel(tr("Escuchar en otro aparato"))
            .sheet(isPresented: $open) { DevicesSheet() }
    }
}
