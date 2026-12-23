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
        tr("🎧 Hagamos un Blend en AgommMusic: una playlist con los gustos de los dos que cambia cada día.\n\nToca el enlace con la app instalada, o en AgommMusic ve a Inicio → Blend → «Tengo un código» y escribe {0}\n\n{1}", code, url)
    }

    private static func call(_ path: String, _ body: [String: Any] = [:]) async throws -> J {
        guard Account.shared.email != nil else { throw Account.Problem(tr("Inicia sesión para usar Blend")) }
        let r: (Int, J)
        do { r = try await Account.shared.post(path, body, auth: true) } catch { throw Account.Problem(tr("No se ha podido conectar con el servidor")) }
        if r.0 == 200 { return r.1 }
        switch r.1["error"].str {
        case "none": throw Account.Problem(tr("Ese código no existe o ya se ha usado"))
        case "self": throw Account.Problem(tr("Ese código es tuyo: mándaselo a tu amigo"))
        case "full": throw Account.Problem(tr("Ya tenéis el máximo de Blends"))
        case "slow": throw Account.Problem(tr("Demasiados intentos. Espera un poco"))
        case "bad": throw Account.Problem(tr("El código tiene que tener 8 letras o números"))
        case "auth": throw Account.Problem(tr("La sesión ha caducado: vuelve a iniciar sesión"))
        default: throw Account.Problem(tr("No se ha podido conectar con el servidor ({0})", r.0))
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
        return Info(id: id, me: o["me"].str ?? "", friend: f.isEmpty ? tr("Tu amigo") : f, mine: taste(o["mine"]), theirs: taste(o["theirs"]))
    }

    static func invite() async throws -> (code: String, url: String) {
        let r = try await call("/acc/blend/invite", ["name": myName])
        guard let c = r["code"].str, let u = r["url"].str else { throw Account.Problem(tr("No se ha podido crear la invitación")) }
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

private let dim = Color.white.opacity(0.62), warn = Color(hex: 0xFFB4A9)

/// Los colores de la primera portada, quietos, y perdiéndose hacia el negro.
struct BlendGlow: View {
    let url: String?
    var body: some View {
        ZStack {
            Color.black
            if let url { GeometryReader { g in Cover(url: url, corner: 0).frame(width: g.size.width * 1.6, height: g.size.width * 1.6).blur(radius: 70).saturation(1.3).position(x: g.size.width / 2, y: g.size.width * 0.45) } }
            LinearGradient(colors: [.black.opacity(0.2), .black.opacity(0.62), .black.opacity(0.94)], startPoint: .top, endPoint: .bottom)
        }
        .ignoresSafeArea()
    }
}

/// Portada de la mezcla: cuatro discos vuestros.
private struct BlendMixCover: View {
    let songs: [Song]
    let side: CGFloat
    let corner: CGFloat
    var body: some View {
        var seen = Set<String>()
        let u = Array(songs.map(\.thumb).filter { seen.insert($0).inserted }.prefix(4))
        return ZStack {
            Color.white.opacity(0.12)
            if u.isEmpty { Image(systemName: "person.2").font(.system(size: side * 0.3)).foregroundColor(dim) } else if u.count < 4 { Cover(url: u[0], corner: 0) } else {
                VStack(spacing: 0) { ForEach([0, 2], id: \.self) { r in HStack(spacing: 0) { ForEach([r, r + 1], id: \.self) { k in Cover(url: u[k], corner: 0).frame(width: side / 2, height: side / 2) } } } }
            }
        }
        .frame(width: side, height: side).clipShape(RoundedRectangle(cornerRadius: corner, style: .continuous))
    }
}

/// Las iniciales de los dos, una montada sobre la otra.
private struct Faces: View {
    let b: Blend.Info
    let side: CGFloat
    var body: some View {
        HStack(spacing: -side * 0.28) { face(b.me.isEmpty ? tr("Tú") : b.me, .accentGreen); face(b.friend, .white) }
    }
    private func face(_ n: String, _ c: Color) -> some View {
        Text(n.prefix(1).uppercased()).font(.fig(side * 0.42, .bold)).foregroundColor(.black).frame(width: side, height: side)
            .background(Circle().fill(c)).overlay(Circle().stroke(Color(hex: 0x101010), lineWidth: 2))
    }
}

struct BigButton: View {
    let text: String
    var filled = true
    let action: () -> Void
    @Environment(\.isEnabled) private var on
    var body: some View {
        Button(action: action) {
            Text(text).font(.fig(16, .bold)).foregroundColor(filled ? .black : .white).lineLimit(1).padding(.horizontal, 28).padding(.vertical, 14)
                .background(Capsule().fill(filled ? Color.accentGreen : Color.white.opacity(0.12))).opacity(on ? 1 : 0.4)
        }
        .buttonStyle(Bounce())
    }
}

/// El QR del enlace, con el icono de la app en el centro.
struct LinkQr: View {
    let url: String
    let side: CGFloat
    private var image: UIImage? {
        guard let f = CIFilter(name: "CIQRCodeGenerator") else { return nil }
        f.setValue(Data(url.utf8), forKey: "inputMessage")
        f.setValue("H", forKey: "inputCorrectionLevel")
        guard let o = f.outputImage?.transformed(by: .init(scaleX: 12, y: 12)), let c = CIContext().createCGImage(o, from: o.extent) else { return nil }
        return UIImage(cgImage: c)
    }
    var body: some View {
        ZStack {
            if let image { Image(uiImage: image).interpolation(.none).resizable().padding(side * 0.03) }
            if let i = UIImage(named: "AppIcon60x60") ?? UIImage(named: "AppIcon") {
                Image(uiImage: i).resizable().frame(width: side * 0.2, height: side * 0.2).clipShape(RoundedRectangle(cornerRadius: side * 0.045, style: .continuous))
                    .padding(side * 0.02).background(RoundedRectangle(cornerRadius: side * 0.06, style: .continuous).fill(.white))
            }
        }
        .frame(width: side, height: side).background(.white).clipShape(RoundedRectangle(cornerRadius: side * 0.09, style: .continuous)).accessibilityLabel(tr("Código QR"))
    }
}

/// El código en ocho casillas. Admite pegar el enlace entero.
struct CodeBoxes: View {
    @Binding var code: String
    var read: (String) -> String = { Blend.code(in: $0) ?? Blend.normalize($0) }
    @FocusState private var typing: Bool
    var body: some View {
        ZStack {
            TextField("", text: Binding(get: { code }, set: { code = String(read($0).prefix(8)) }))
                .focused($typing).textInputAutocapitalization(.characters).autocorrectionDisabled().opacity(0.02).accessibilityLabel(tr("Código"))
            HStack(spacing: 6) {
                ForEach(0..<8, id: \.self) { i in
                    let c = Array(code)
                    Text(i < c.count ? String(c[i]) : "").font(.fig(22, .bold)).foregroundColor(.white).frame(maxWidth: .infinity).frame(height: 54)
                        .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color.white.opacity(i < c.count ? 0.16 : 0.08)))
                        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(typing && i == c.count ? Color.accentGreen : .clear, lineWidth: 1.5))
                        .padding(.leading, i == 4 ? 6 : 0)
                }
            }
            .contentShape(Rectangle()).onTapGesture { typing = true }
        }
    }
}

struct BlendView: View {
    @EnvironmentObject var nav: Nav
    @State private var blends: [Blend.Info]?
    @State private var error: String?
    @State private var busy = false
    @State private var code = ""
    @State private var naming = false
    @State private var name = ""
    @State private var then: (() -> Void)?
    @State private var invitation: Link?
    @State private var path: [String] = []
    private struct Link: Identifiable { let code: String, url: String; var id: String { code } }

    var body: some View {
        let mixes = (blends ?? []).map { ($0, Blend.mix($0)) }
        NavigationStack(path: $path) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    Text(tr("Tu música\ny la suya")).font(.fig(42, .bold)).foregroundColor(.white)
                    Text(tr("Una playlist con tus gustos y los de un amigo. Cambia cada día.")).font(.fig(16)).foregroundColor(.white.opacity(0.8)).padding(.top, 12).padding(.bottom, 24)
                    if blends == nil { ProgressView().tint(.white).frame(maxWidth: .infinity).padding(.vertical, 30) }
                    ForEach(mixes, id: \.0.id) { b, m in card(b, m).padding(.vertical, 5) }
                    BigButton(text: tr("Invitar a un amigo")) { withName(invite) }.disabled(busy).padding(.top, mixes.isEmpty ? 4 : 20)
                    Text(tr("¿Te han invitado?")).font(.fig(20, .bold)).foregroundColor(.white).padding(.top, 44).padding(.bottom, 14)
                    CodeBoxes(code: $code)
                    if let error { Text(error).font(.fig(14)).foregroundColor(warn).padding(.top, 14) }
                    BigButton(text: tr("Unirme"), filled: false) { withName { join(code) } }.disabled(busy || code.count != 8).padding(.top, 18)
                }
                .padding(.horizontal, 24).padding(.vertical, 12)
            }
            .background(BlendGlow(url: mixes.first { !$0.1.songs.isEmpty }?.1.songs.first?.thumb))
            .navigationBarTitleDisplayMode(.inline).toolbarBackground(.hidden, for: .navigationBar)
            .navigationDestination(for: String.self) { id in
                if let b = blends?.first(where: { $0.id == id }) { BlendDetail(b: b) { path = []; await load() } }
            }
            .refreshable { await load() }
        }
        .tint(.white)
        .task {
            if Demo.screen == "blend" { blends = Demo.blends(); path = blends?.first.map { [$0.id] } ?? []; return }
            await load()
        }
        .onAppear { if let c = nav.blendCode { code = c; nav.blendCode = nil } }
        .onChange(of: code) { _ in error = nil }
        .sheet(item: $invitation) { i in
            VStack(spacing: 0) {
                Text(tr("Invita a un amigo")).font(.fig(32, .bold)).foregroundColor(.white)
                Text(tr("La invitación es para una persona y vale una semana.")).font(.fig(15)).foregroundColor(dim).multilineTextAlignment(.center).padding(.top, 6).padding(.bottom, 24)
                LinkQr(url: i.url, side: 250)
                HStack(spacing: 18) { Text(i.code.prefix(4)); Text(i.code.suffix(4)) }.font(.fig(30, .bold)).tracking(5).foregroundColor(.white).padding(.top, 20).textSelection(.enabled)
                Text(tr("Apunta con la cámara del móvil o escribe el código")).font(.fig(14)).foregroundColor(dim).multilineTextAlignment(.center).padding(.top, 4).padding(.bottom, 20)
                ShareLink(item: Blend.shareText(i.code, i.url)) { Text(tr("Compartir el enlace")).font(.fig(16, .bold)).foregroundColor(.black).padding(.horizontal, 28).padding(.vertical, 14).background(Capsule().fill(Color.accentGreen)) }
            }
            .padding(24).frame(maxWidth: .infinity, maxHeight: .infinity).background(BlendGlow(url: nil))
        }
        .alert(tr("¿Cómo te llamas?"), isPresented: $naming) {
            TextField(tr("Tu nombre"), text: $name)
            Button(tr("Cancelar"), role: .cancel) {}
            Button(tr("Seguir")) { Blend.myName = name; if !Blend.myName.isEmpty { then?() } }
        } message: { Text(tr("Es el nombre que verá tu amigo en el Blend (no se comparte tu correo).")) }
    }

    private func card(_ b: Blend.Info, _ m: Blend.Mix) -> some View {
        HStack(spacing: 16) {
            BlendMixCover(songs: m.songs, side: 84, corner: 12)
            VStack(alignment: .leading, spacing: 3) {
                Text(tr("Tú y ") + b.friend).font(.fig(18, .bold)).foregroundColor(.white).lineLimit(1)
                Text(m.match.map { tr("{0} % en común", $0) } ?? tr("Aún faltan escuchas para mezclar")).font(.fig(14)).foregroundColor(dim)
            }
            Spacer(minLength: 0)
            if !m.songs.isEmpty {
                Button { Player.shared.play(m.songs, source: "Blend · " + b.friend) } label: { Image(systemName: "play.fill").font(.system(size: 18)).foregroundColor(.black).frame(width: 46, height: 46).background(Circle().fill(Color.accentGreen)) }
                    .buttonStyle(Bounce()).accessibilityLabel(tr("Reproducir"))
            }
        }
        .padding(12).background(RoundedRectangle(cornerRadius: 20, style: .continuous).fill(Color.white.opacity(0.1))).contentShape(Rectangle()).onTapGesture { path = [b.id] }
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
    private func invite() { run { let r = try await Blend.invite(); invitation = Link(code: r.code, url: r.url) } }
    private func join(_ c: String) { run { try await Blend.join(c); code = ""; await load() } }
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
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 20) {
                    BlendMixCover(songs: m.songs, side: 132, corner: 18)
                    VStack(alignment: .leading, spacing: 10) {
                        Faces(b: b, side: 40)
                        Text(tr("Tú y ") + b.friend).font(.fig(27, .bold)).foregroundColor(.white).lineLimit(2)
                    }
                }
                if let n = m.match {
                    HStack(alignment: .lastTextBaseline, spacing: 12) {
                        Text("\(n) %").font(.fig(44, .bold)).foregroundColor(.white)
                        Text(tr("de coincidencia en gustos")).font(.fig(15)).foregroundColor(.white.opacity(0.8))
                    }
                    .padding(.top, 24)
                    GeometryReader { g in Capsule().fill(Color.white.opacity(0.16)).overlay(alignment: .leading) { Capsule().fill(Color.accentGreen).frame(width: g.size.width * CGFloat(n) / 100) } }.frame(height: 6).padding(.top, 8)
                }
                if !m.shared.isEmpty { Text(tr("Os une: ") + m.shared.joined(separator: ", ")).font(.fig(15)).foregroundColor(.white.opacity(0.8)).padding(.top, 16) }
                if b.mine.isEmpty { Text(tr("Escucha algo de música para que tu parte aparezca en la mezcla.")).font(.fig(14)).foregroundColor(dim).padding(.top, 14) } else if b.theirs.isEmpty { Text(b.friend + tr(" aún no tiene escuchas: su parte aparecerá cuando escuche música.")).font(.fig(14)).foregroundColor(dim).padding(.top, 14) }
                if !m.songs.isEmpty {
                    HStack(spacing: 10) {
                        BigButton(text: tr("Reproducir")) { Player.shared.play(m.songs, source: "Blend · " + b.friend) }
                        BigButton(text: tr("Guardar"), filled: false) { Library.shared.create(tr("Blend · Tú y ") + b.friend, songs: m.songs); Toast.shared.show(tr("Guardada en tu biblioteca")) }
                    }
                    .padding(.top, 22).padding(.bottom, 10)
                }
            }
            .plainRow()
            ForEach(Array(m.songs.enumerated()), id: \.element.id) { i, s in
                HStack(spacing: 13) {
                    Cover(url: s.thumb, corner: 10).frame(width: 52, height: 52)
                    VStack(alignment: .leading, spacing: 2) { Text(s.title).font(.fig(16, .semibold)).foregroundColor(.white).lineLimit(1); Text(s.artist).font(.fig(13)).foregroundColor(dim).lineLimit(1) }
                    Spacer()
                    tag(m.from[s.id], news.contains(s.id))
                }
                .contentShape(Rectangle()).onTapGesture { Player.shared.play(m.songs, at: i, source: "Blend · " + b.friend) }
                .plainRow()
            }
            Button(tr("Salir de este Blend")) { confirm = true }.font(.fig(15)).foregroundColor(dim).frame(maxWidth: .infinity).padding(.vertical, 10).plainRow()
            if let error { Text(error).font(.fig(14)).foregroundColor(warn).frame(maxWidth: .infinity).plainRow() }
        }
        .listStyle(.plain).scrollContentBackground(.hidden).background(BlendGlow(url: m.songs.first?.thumb))
        .navigationBarTitleDisplayMode(.inline).toolbarBackground(.hidden, for: .navigationBar)
        .task { extra = Demo.screen == "blend" ? [] : await Blend.discovery(b) }
        .alert(tr("¿Salir del Blend?"), isPresented: $confirm) {
            Button(tr("Cancelar"), role: .cancel) {}
            Button(tr("Salir"), role: .destructive) { Task { do { try await Blend.leave(b.id); await left() } catch { self.error = error.localizedDescription } } }
        } message: { Text(tr("Desaparecerá para ti y para {0}. Podéis crear otro cuando queráis.", b.friend)) }
    }

    private func tag(_ f: Blend.From?, _ new: Bool) -> some View {
        let t = new ? tr("Nuevo") : f == .me ? tr("Tú") : f == .friend ? b.friend.components(separatedBy: " ")[0] : tr("Los dos")
        return Text(t).font(.fig(13, .semibold)).foregroundColor(f == .both && !new ? .accentGreen : dim).lineLimit(1)
    }
}

extension View {
    func plainRow() -> some View { listRowBackground(Color.clear).listRowSeparator(.hidden) }
}
