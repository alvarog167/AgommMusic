import SwiftUI

// MARK: - Blend

/// Una playlist que mezcla tus gustos con los de un amigo y cambia cada día. El servidor solo guarda quién
/// está con quién; la mezcla y el % de coincidencia se calculan aquí, igual que en Android.
@MainActor
enum Blend {
    struct Taste {
        var top: [(song: Song, n: Int)] = []
        var likes: [Song] = []
        var isEmpty: Bool { top.isEmpty && likes.isEmpty }
    }
    struct Info: Identifiable {
        let id: String
        let me: String
        let friend: String
        let mine: Taste
        let theirs: Taste
    }
    enum From { case me, friend, both }
    struct Mix {
        let match: Int?
        let songs: [Song]
        let from: [String: From]
        let shared: [String]
    }

    static var myName: String {
        get { UserDefaults.standard.string(forKey: "blend_name") ?? "" }
        set { UserDefaults.standard.set(String(newValue.trimmingCharacters(in: .whitespaces).prefix(40)), forKey: "blend_name") }
    }

    nonisolated static func normalize(_ t: String) -> String { String(t.uppercased().filter { $0.isASCII && ($0.isLetter || $0.isNumber) }) }

    /// Código de una invitación: https://music.gomezcloud.es/b/XXXXXXXX o agomm://b/XXXXXXXX.
    nonisolated static func code(in text: String) -> String? {
        let re = try? NSRegularExpression(pattern: "(?:https?://([A-Za-z0-9.:-]+)|agomm:/)/b/([0-9A-Za-z]{8})(?![0-9A-Za-z])")
        guard let m = re?.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)), let c = Range(m.range(at: 2), in: text) else { return nil }
        if let h = Range(m.range(at: 1), in: text), !["music.gomezcloud.es", URL(string: ReleaseConfig.url)?.host].contains(text[h].lowercased()) { return nil }
        return text[c].uppercased()
    }

    static func shareText(_ code: String, _ url: String) -> String {
        "🎧 Hagamos un Blend en AgommMusic: una playlist con los gustos de los dos que cambia cada día.\n\nToca el enlace con la app instalada, o en AgommMusic ve a Inicio → Blend → «Tengo un código» y escribe \(code)\n\n\(url)"
    }

    private static func call(_ path: String, _ body: [String: Any] = [:]) async throws -> J {
        guard Account.shared.email != nil else { throw Account.Problem("Inicia sesión para usar Blend") }
        let r: (Int, J)
        do { r = try await Account.shared.post(path, body, auth: true) } catch { throw Account.Problem("No se ha podido conectar con el servidor") }
        if r.0 == 200 { return r.1 }
        switch r.1["error"].str {
        case "none": throw Account.Problem("Ese código no existe o ya se ha usado")
        case "self": throw Account.Problem("Ese código es tuyo: mándaselo a tu amigo")
        case "full": throw Account.Problem("Ya tenéis el máximo de Blends")
        case "slow": throw Account.Problem("Demasiados intentos. Espera un poco")
        case "bad": throw Account.Problem("El código tiene que tener 8 letras o números")
        case "auth": throw Account.Problem("La sesión ha caducado: vuelve a iniciar sesión")
        default: throw Account.Problem("No se ha podido conectar con el servidor (\(r.0))")
        }
    }

    /// Tus Blends. Antes sube tus escuchas pendientes para que tu amigo vea lo último.
    static func list() async throws -> [Info] {
        _ = await AccountSync.shared.sync(full: false)
        return try await call("/acc/blend/list")["blends"].arr.compactMap(info)
    }

    static func info(_ o: J) -> Info? {
        guard let id = o["id"].str, !id.isEmpty else { return nil }
        func taste(_ t: J) -> Taste {
            Taste(top: t["top"].arr.compactMap { j in Song(json: j).map { ($0, j["n"].int ?? 1) } }, likes: t["likes"].arr.compactMap { Song(json: $0) })
        }
        let f = o["friend"].str ?? ""
        return Info(id: id, me: o["me"].str ?? "", friend: f.isEmpty ? "Tu amigo" : f, mine: taste(o["mine"]), theirs: taste(o["theirs"]))
    }

    static func invite() async throws -> (code: String, url: String) {
        let r = try await call("/acc/blend/invite", ["name": myName])
        guard let c = r["code"].str, let u = r["url"].str else { throw Account.Problem("No se ha podido crear la invitación") }
        return (c, u)
    }
    static func join(_ code: String) async throws { _ = try await call("/acc/blend/join", ["code": normalize(code), "name": myName]) }
    static func leave(_ id: String) async throws { _ = try await call("/acc/blend/leave", ["id": id]) }

    // MARK: La mezcla

    private static func weights(_ t: Taste) -> [String: Double] {
        var w: [String: Double] = [:]
        for (s, n) in t.top { let k = artistKey(s.artist); if !k.isEmpty { w[k, default: 0] += Double(n) } }
        for s in t.likes { let k = artistKey(s.artist); if !k.isEmpty { w[k, default: 0] += 2 } }
        return w
    }

    private static func distinct(_ t: Taste) -> [Song] {
        var seen = Set<String>()
        return (t.top.map(\.song) + t.likes).filter { seen.insert($0.id).inserted }
    }

    nonisolated static func today() -> Int64 { nowMs() / 86_400_000 }

    /// Primero lo que os gusta a los dos, luego canciones de artistas en común y después una tuya y una suya.
    static func mix(_ b: Info, extra: [Song] = [], day: Int64 = today()) -> Mix {
        let wa = weights(b.mine), wb = weights(b.theirs)
        var match: Int?
        if !wa.isEmpty, !wb.isEmpty {
            let dot = wa.reduce(0.0) { $0 + $1.value * (wb[$1.key] ?? 0) }
            let na = sqrt(wa.values.reduce(0) { $0 + $1 * $1 }), nb = sqrt(wb.values.reduce(0) { $0 + $1 * $1 })
            // La raíz hace el número más «humano» (dos personas rara vez coinciden en todo)
            match = min(99, max(1, Int(sqrt(na == 0 || nb == 0 ? 0 : dot / (na * nb)) * 100)))
        }
        func strength(_ k: String) -> Double { (wa[k] ?? 0) * (wb[k] ?? 0) }
        let shared = Set(wa.keys).intersection(wb.keys).sorted { strength($0) != strength($1) ? strength($0) > strength($1) : $0 < $1 }

        var rng = DayRandom(seed: UInt64(bitPattern: day) &* 31 &+ b.id.utf8.reduce(5381) { ($0 &* 33) &+ UInt64($1) })
        let mine = distinct(b.mine), theirs = distinct(b.theirs)
        let theirIds = Set(theirs.map(\.id)), sharedSet = Set(shared)
        var from: [String: From] = [:], out: [Song] = []
        func add(_ s: Song, _ f: From) { if from[s.id] == nil { from[s.id] = f; out.append(s) } }
        func both(_ a: [Song], _ c: [Song]) {
            for i in 0..<max(a.count, c.count) {
                if i < a.count { add(a[i], theirIds.contains(a[i].id) ? .friend : .me) }
                if i < c.count { add(c[i], .friend) }
            }
        }
        /// Las más escuchadas tienen más papeletas de salir.
        func lucky(_ l: [Song], _ top: [(song: Song, n: Int)]) -> [Song] {
            let rank = Dictionary(top.enumerated().map { ($0.element.song.id, $0.offset) }, uniquingKeysWith: { a, _ in a })
            let scored = l.map { s in (s, Double.random(in: 0..<1, using: &rng) + (rank[s.id].map { 1 - Double($0) / 60 } ?? 0)) }
            return scored.sorted { $0.1 > $1.1 }.prefix(24).map(\.0)
        }
        for s in mine.filter({ theirIds.contains($0.id) }).shuffled(using: &rng) { add(s, .both) }
        both(Array(mine.filter { sharedSet.contains(artistKey($0.artist)) }.shuffled(using: &rng).prefix(8)),
             Array(theirs.filter { sharedSet.contains(artistKey($0.artist)) }.shuffled(using: &rng).prefix(8)))
        both(lucky(mine, b.mine.top), lucky(theirs, b.theirs.top))
        // Un toque de descubrimiento, repartido por la lista
        for (i, s) in extra.filter({ from[$0.id] == nil }).prefix(8).enumerated() where from[s.id] == nil {
            from[s.id] = .both
            out.insert(s, at: min(6 + i * 5, out.count))
        }
        let songs = Array(out.prefix(50)), ids = Set(songs.map(\.id))
        func pretty(_ k: String) -> String { (mine + theirs).first { artistKey($0.artist) == k }?.primaryArtist ?? k }
        return Mix(match: match, songs: songs, from: from.filter { ids.contains($0.key) }, shared: shared.prefix(5).map(pretty))
    }

    /// Canciones parecidas a lo que tenéis en común, para descubrir algo nuevo juntos.
    static func discovery(_ b: Info) async -> [Song] {
        let m = mix(b)
        guard let seed = m.songs.first(where: { m.from[$0.id] == .both }) ?? m.songs.first else { return [] }
        var rng = DayRandom(seed: UInt64(bitPattern: today()) &+ 7)
        let r = await YTMusic.radio(seed.id).dropFirst().map(\.song).filter { m.from[$0.id] == nil }
        return Array(r.shuffled(using: &rng).prefix(8))
    }
}

// MARK: - Pantalla

private let blendPink = Color(hex: 0xFF4FA3), blendOrange = Color(hex: 0xFF9F43), blendBlue = Color(hex: 0x4F7BFF)

struct BlendCover: View {
    let me: String
    let friend: String
    let size: CGFloat
    var body: some View {
        ZStack {
            LinearGradient(colors: [blendPink, blendOrange, blendBlue], startPoint: .topLeading, endPoint: .bottomTrailing)
            circle(me.isEmpty ? "T" : me, .white, Color.black.opacity(0.55)).offset(x: -size * 0.13)
            circle(friend, .black, Color.white.opacity(0.85)).offset(x: size * 0.13)
        }
        .frame(width: size, height: size).clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
    }
    private func circle(_ n: String, _ fg: Color, _ bg: Color) -> some View {
        Text(n.prefix(1).uppercased()).font(.fig(size * 0.18, .black)).foregroundColor(fg).frame(width: size * 0.42, height: size * 0.42).background(Circle().fill(bg))
    }
}

private struct Pill: View {
    let text: String
    var filled = true
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(text).font(.fig(14, .bold)).foregroundColor(filled ? .black : .white).padding(.horizontal, 18).padding(.vertical, 10)
                .background(Capsule().fill(filled ? Color.white : .clear)).overlay(Capsule().stroke(Color.white.opacity(filled ? 0 : 0.5)))
        }
        .buttonStyle(Bounce())
    }
}

struct BlendView: View {
    @EnvironmentObject var nav: Nav
    @State private var blends: [Blend.Info]?
    @State private var error: String?
    @State private var busy = false
    @State private var code = ""
    @State private var asking = false
    @State private var naming = false
    @State private var name = ""
    @State private var then: (() -> Void)?
    @State private var invitation: (code: String, url: String)?
    @State private var path: [String] = []

    var body: some View {
        NavigationStack(path: $path) {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("Una playlist con tus gustos y los de un amigo. Cambia cada día.").font(.fig(15)).foregroundColor(.sub)
                    HStack(spacing: 10) {
                        Pill(text: "Invitar a un amigo") { withName(invite) }
                        Pill(text: "Tengo un código", filled: false) { code = ""; asking = true }
                    }
                    .disabled(busy).opacity(busy ? 0.6 : 1)
                    if let i = invitation {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("Manda este código a tu amigo. Vale una semana.").font(.fig(14)).foregroundColor(.sub)
                            Text(i.code).font(.fig(30, .black)).foregroundColor(.white).textSelection(.enabled)
                            ShareLink(item: Blend.shareText(i.code, i.url)) { Label("Enviar invitación", systemImage: "square.and.arrow.up").font(.fig(15, .bold)).foregroundColor(.accentGreen) }
                        }
                        .padding(16).frame(maxWidth: .infinity, alignment: .leading).background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Color.elevated))
                    }
                    if let error { Text(error).font(.fig(14)).foregroundColor(Color(hex: 0xFF6B6B)) }
                    if let l = blends {
                        if l.isEmpty { Text("Aún no tienes ningún Blend. Invita a un amigo: cuando acepte, os aparecerá a los dos.").font(.fig(14)).foregroundColor(.sub).padding(.top, 10) }
                        ForEach(l) { b in card(b) }
                    } else { ProgressView().tint(.white).frame(maxWidth: .infinity).padding(40) }
                }
                .padding(20)
            }
            .background(Color.panel.ignoresSafeArea())
            .navigationTitle("Blend").navigationBarTitleDisplayMode(.inline)
            .navigationDestination(for: String.self) { id in
                if let b = blends?.first(where: { $0.id == id }) { BlendDetail(b: b) { path = []; await load() } }
            }
            .refreshable { await load() }
        }
        .task {
            if Demo.screen == "blend" { blends = Demo.blends(); path = blends?.first.map { [$0.id] } ?? []; return }
            await load()
        }
        .onAppear { if let c = nav.blendCode { code = c; nav.blendCode = nil; asking = true } }
        .alert("Unirme a un Blend", isPresented: $asking) {
            TextField("ABCD1234", text: $code).textInputAutocapitalization(.characters).autocorrectionDisabled()
            Button("Cancelar", role: .cancel) {}
            Button("Unirme") { let c = Blend.normalize(code); DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { withName { join(c) } } }
        } message: { Text("Escribe el código que te ha mandado tu amigo.") }
        .alert("¿Cómo te llamas?", isPresented: $naming) {
            TextField("Tu nombre", text: $name)
            Button("Cancelar", role: .cancel) {}
            Button("Seguir") { Blend.myName = name; if !Blend.myName.isEmpty { then?() } }
        } message: { Text("Es el nombre que verá tu amigo en el Blend (no se comparte tu correo).") }
    }

    private func card(_ b: Blend.Info) -> some View {
        let m = Blend.mix(b)
        return HStack(spacing: 14) {
            BlendCover(me: b.me, friend: b.friend, size: 64)
            VStack(alignment: .leading, spacing: 4) {
                Text("Tú y " + b.friend).font(.fig(16, .bold)).foregroundColor(.white).lineLimit(1)
                Text(m.match.map { "\($0) % de coincidencia · " + songsLabel(m.songs.count) } ?? "Aún faltan escuchas para mezclar").font(.fig(13)).foregroundColor(.sub)
            }
            Spacer()
            if !m.songs.isEmpty {
                Button { Player.shared.play(m.songs, source: "Blend · " + b.friend) } label: { Image(systemName: "play.fill").foregroundColor(.black).frame(width: 40, height: 40).background(Circle().fill(Color.accentGreen)) }
                    .buttonStyle(Bounce()).accessibilityLabel("Reproducir")
            }
        }
        .padding(.vertical, 6).contentShape(Rectangle()).onTapGesture { path = [b.id] }
    }

    private func load() async {
        do { blends = try await Blend.list(); error = nil } catch { self.error = error.localizedDescription; if blends == nil { blends = [] } }
    }

    private func withName(_ f: @escaping () -> Void) {
        if Blend.myName.isEmpty { then = f; naming = true } else { f() }
    }

    private func run(_ f: @escaping () async throws -> Void) {
        busy = true
        Task {
            do { try await f(); error = nil } catch { self.error = error.localizedDescription }
            busy = false
        }
    }
    private func invite() { run { invitation = try await Blend.invite() } }
    private func join(_ c: String) { run { try await Blend.join(c); await load() } }
}

struct BlendDetail: View {
    let b: Blend.Info
    let left: () async -> Void
    @State private var extra: [Song] = []
    @State private var confirm = false
    @State private var error: String?

    var body: some View {
        let m = Blend.mix(b, extra: extra), news = Set(extra.map(\.id))
        List {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 16) {
                    BlendCover(me: b.me, friend: b.friend, size: 112)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Tú y " + b.friend).font(.fig(23, .black)).foregroundColor(.white)
                        if let n = m.match {
                            Text("\(n) %").font(.fig(30, .black)).foregroundColor(blendPink)
                            Text("de coincidencia en gustos").font(.fig(13)).foregroundColor(.sub)
                        }
                    }
                }
                if !m.shared.isEmpty { Text("Os une: " + m.shared.joined(separator: ", ")).font(.fig(13)).foregroundColor(.white.opacity(0.75)) }
                if b.mine.isEmpty { Text("Escucha algo de música para que tu parte aparezca en la mezcla.").font(.fig(13)).foregroundColor(.sub) } else if b.theirs.isEmpty { Text(b.friend + " aún no tiene escuchas: su parte aparecerá cuando escuche música.").font(.fig(13)).foregroundColor(.sub) }
                if !m.songs.isEmpty {
                    HStack(spacing: 10) {
                        Pill(text: "Reproducir") { Player.shared.play(m.songs, source: "Blend · " + b.friend) }
                        Pill(text: "Guardar como playlist", filled: false) { Library.shared.create("Blend · Tú y " + b.friend, songs: m.songs); Toast.shared.show("Guardada en tu biblioteca") }
                    }
                }
            }
            .plainRow()
            ForEach(Array(m.songs.enumerated()), id: \.element.id) { i, s in
                HStack(spacing: 12) {
                    Cover(url: s.thumb, corner: 5).frame(width: 46, height: 46)
                    VStack(alignment: .leading, spacing: 2) { Text(s.title).font(.fig(15)).foregroundColor(.white).lineLimit(1); Text(s.artist).font(.fig(13)).foregroundColor(.sub).lineLimit(1) }
                    Spacer()
                    tag(m.from[s.id], news.contains(s.id))
                }
                .contentShape(Rectangle()).onTapGesture { Player.shared.play(m.songs, at: i, source: "Blend · " + b.friend) }
                .plainRow()
            }
            Button("Salir de este Blend") { confirm = true }.font(.fig(15, .bold)).foregroundColor(Color(hex: 0xFF6B6B)).plainRow()
            if let error { Text(error).font(.fig(13)).foregroundColor(Color(hex: 0xFF6B6B)).plainRow() }
        }
        .listStyle(.plain).scrollContentBackground(.hidden).background(Color.panel.ignoresSafeArea())
        .navigationBarTitleDisplayMode(.inline)
        .task { extra = Demo.screen == "blend" ? [] : await Blend.discovery(b) }
        .alert("¿Salir del Blend?", isPresented: $confirm) {
            Button("Cancelar", role: .cancel) {}
            Button("Salir", role: .destructive) { Task { do { try await Blend.leave(b.id); await left() } catch { self.error = error.localizedDescription } } }
        } message: { Text("Desaparecerá para ti y para \(b.friend). Podéis crear otro cuando queráis.") }
    }

    private func tag(_ f: Blend.From?, _ new: Bool) -> some View {
        let (t, c): (String, Color) = f == .me ? ("Tú", blendOrange) : f == .friend ? (b.friend.components(separatedBy: " ")[0], blendBlue) : (new ? "Nuevo" : "Los dos", blendPink)
        return Text(t).font(.fig(12, .bold)).foregroundColor(c).lineLimit(1).padding(.horizontal, 8).padding(.vertical, 3).background(Capsule().fill(c.opacity(0.15)))
    }
}

extension View {
    func plainRow() -> some View { listRowBackground(Color.clear).listRowSeparator(.hidden) }
}
