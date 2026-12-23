import AVFoundation
import AVKit
import SwiftUI

// MARK: - Reproductor a pantalla completa

struct PlayerView: View {
    @EnvironmentObject var nav: Nav
    @ObservedObject private var player = Player.shared
    @ObservedObject private var lib = Library.shared
    @ObservedObject private var pc = PcLink.shared
    @Environment(\.dismiss) private var dismiss
    @State private var panel = Demo.screen == "lyrics" || Demo.screen == "words" ? 1 : 0 // 0 portada, 1 letra, 2 cola
    @State private var drag: CGFloat = 0
    /// Modo vídeo: el videoclip en lugar de la portada.
    @AppStorage("videoMode") private var videoMode = false

    var body: some View {
        if let s = player.current {
            VStack(spacing: 0) {
                HStack {
                    Button { dismiss() } label: { Image(systemName: "chevron.down").font(.system(size: 20, weight: .bold)).frame(width: 44, height: 44) }.accessibilityLabel("Cerrar")
                    Spacer()
                    VStack(spacing: 2) {
                        Text("REPRODUCIENDO DE").font(.fig(10, .semibold)).foregroundColor(.white.opacity(0.7))
                        Text(player.source).font(.fig(13, .bold)).lineLimit(1)
                    }
                    Spacer()
                    Button { nav.menuSong = nil; dismiss(); DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { nav.menuSong = .init(song: s, playlist: nil) } } label: { Image(systemName: "ellipsis").font(.system(size: 20, weight: .bold)).frame(width: 44, height: 44) }.accessibilityLabel("Más")
                }
                .foregroundColor(.white).padding(.horizontal, 12)

                ZStack {
                    switch panel {
                    case 1: LyricsPanel(song: s).transition(.opacity)
                    case 2: QueuePanel().transition(.opacity)
                    default:
                        if videoMode {
                            VideoSurface(song: s).padding(.horizontal, 16).transition(.opacity)
                        } else {
                        Cover(url: s.thumb, corner: 12)
                            .aspectRatio(1, contentMode: .fit)
                            .scaleEffect(player.isPlaying ? 1 : 0.9)
                            .shadow(color: .black.opacity(0.45), radius: 24, y: 12)
                            .offset(x: drag)
                            .gesture(DragGesture().onChanged { drag = $0.translation.width }.onEnded { g in
                                if g.translation.width < -80 { player.next() } else if g.translation.width > 80 { player.previous() }
                                if g.translation.height > 120 { dismiss() }
                                withAnimation(.spring(response: 0.35, dampingFraction: 0.75)) { drag = 0 }
                            })
                            .animation(.spring(response: 0.45, dampingFraction: 0.7), value: player.isPlaying)
                            .padding(.horizontal, 26)
                            .transition(.opacity)
                        }
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)

                VStack(spacing: 14) {
                    HStack {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(s.title).font(.fig(24, .black)).foregroundColor(.white).lineLimit(1).minimumScaleFactor(0.7)
                            ArtistLinks(artist: s.artist) { a in dismiss(); DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { nav.openArtist(a) } }
                        }
                        Spacer()
                        LikeButton(liked: lib.isLiked(s.id), size: 27) { lib.toggleLike(s) }
                    }
                    SeekBar()
                    HStack {
                        // Aleatorio → aleatorio inteligente (✨) → apagado, como en Android
                        Button { player.cycleShuffle() } label: {
                            ShuffleGlyph(active: player.shuffle, smart: player.smartShuffle).frame(width: 48, height: 48)
                        }
                        .buttonStyle(Bounce(scale: 0.8)).accessibilityLabel("Aleatorio")
                        .accessibilityValue(player.smartShuffle ? "Aleatorio inteligente" : player.shuffle ? "Activado" : "Desactivado")
                        Spacer()
                        Button { player.previous() } label: { Image(systemName: "backward.end.fill").font(.system(size: 30)).foregroundColor(.white).frame(width: 56, height: 56) }.buttonStyle(Bounce(scale: 0.8)).accessibilityLabel("Anterior")
                        Spacer()
                        Button { player.toggle() } label: {
                            ZStack {
                                Circle().fill(Color.white)
                                if player.loading { ProgressView().tint(.black) } else { Image(systemName: player.isPlaying ? "pause.fill" : "play.fill").font(.system(size: 30)).foregroundColor(.black) }
                            }
                            .frame(width: 70, height: 70)
                        }
                        .buttonStyle(Bounce(scale: 0.88)).accessibilityLabel(player.isPlaying ? "Pausar" : "Reproducir")
                        Spacer()
                        Button { player.next() } label: { Image(systemName: "forward.end.fill").font(.system(size: 30)).foregroundColor(.white).frame(width: 56, height: 56) }.buttonStyle(Bounce(scale: 0.8)).accessibilityLabel("Siguiente")
                        Spacer()
                        SleepButton()
                    }
                    HStack(spacing: 18) {
                        AirPlay().frame(width: 34, height: 34)
                        Button { player.toggleRepeat() } label: {
                            Image(systemName: player.repeatOne ? "repeat.1" : "repeat").font(.system(size: 19, weight: .semibold)).foregroundColor(player.repeatOne ? .accentGreen : .white.opacity(0.85))
                        }
                        .accessibilityLabel("Repetir la canción").accessibilityValue(player.repeatOne ? "Activado" : "Desactivado")
                        if pc.linked {
                            Button {
                                let q = Array(player.queue.suffix(from: player.index))
                                let pos = player.clock.position
                                Task {
                                    if await pc.playOnPc(q, at: 0, source: player.source, position: pos) { player.pause(); Toast.shared.show("Sonando en el PC"); dismiss() } else { Toast.shared.show("No llego al PC") }
                                }
                            } label: { Image(systemName: "laptopcomputer").font(.system(size: 19)).foregroundColor(pc.online ? .accentGreen : .white.opacity(0.85)) }
                            .accessibilityLabel("Escuchar en el PC")
                        }
                        Spacer()
                        Button { withAnimation(.easeInOut(duration: 0.25)) { videoMode.toggle(); panel = 0 } } label: {
                            Image(systemName: videoMode ? "photo" : "play.rectangle").font(.system(size: 20, weight: .semibold)).foregroundColor(videoMode ? .accentGreen : .white.opacity(0.85))
                        }
                        .accessibilityLabel(videoMode ? "Ver portada" : "Ver videoclip")
                        panelButton("quote.bubble", 1, "Letra")
                        panelButton("list.bullet", 2, "Cola")
                        ShareLink(item: "https://music.youtube.com/watch?v=" + s.id) { Image(systemName: "square.and.arrow.up").font(.system(size: 19)).foregroundColor(.white.opacity(0.85)) }
                    }
                    .buttonStyle(Bounce(scale: 0.85))
                }
                .padding(.horizontal, 24).padding(.bottom, 14)
            }
            .background(LinearGradient(colors: [player.color, player.color.opacity(0.55), .appBg], startPoint: .top, endPoint: .bottom).background(Color.black).ignoresSafeArea())
            .overlay(alignment: .bottom) { ToastInside() }
        } else {
            Color.appBg.ignoresSafeArea().onAppear { dismiss() }
        }
    }

    private func panelButton(_ icon: String, _ n: Int, _ label: String) -> some View {
        Button { withAnimation(.easeInOut(duration: 0.25)) { panel = panel == n ? 0 : n } } label: {
            Image(systemName: icon).font(.system(size: 20, weight: .semibold)).foregroundColor(panel == n ? .accentGreen : .white.opacity(0.85))
        }
        .accessibilityLabel(label)
    }
}

struct ToastInside: View {
    @ObservedObject private var toast = Toast.shared
    var body: some View {
        if let t = toast.text {
            Text(t).font(.fig(14, .semibold)).foregroundColor(.black).padding(.horizontal, 18).padding(.vertical, 11).background(Capsule().fill(Color.white)).padding(.bottom, 40)
        }
    }
}

/// Barra con la parte escuchada en onda (como en Android).
struct SeekBar: View {
    @ObservedObject private var clock = Player.shared.clock
    @ObservedObject private var player = Player.shared
    @State private var dragging: Double?

    var body: some View {
        let d = player.duration
        let f = dragging ?? (d > 0 ? min(1, max(0, clock.position / d)) : 0)
        VStack(spacing: 4) {
            GeometryReader { g in
                TimelineView(.animation(minimumInterval: 1 / 30, paused: !player.isPlaying || dragging != nil)) { c in
                    Canvas { ctx, size in
                        let y = size.height / 2, x = size.width * f
                        var rest = Path()
                        rest.move(to: CGPoint(x: x, y: y))
                        rest.addLine(to: CGPoint(x: size.width, y: y))
                        ctx.stroke(rest, with: .color(.white.opacity(0.25)), style: StrokeStyle(lineWidth: 4, lineCap: .round))
                        let amp: CGFloat = player.isPlaying && dragging == nil ? 3 : 0
                        let phase = c.date.timeIntervalSinceReferenceDate * 5
                        var p = Path()
                        p.move(to: CGPoint(x: 0, y: y))
                        var px: CGFloat = 0
                        while px < x {
                            px = min(px + 3, x)
                            let fade = min(1, max(0, (x - px) / 18))
                            p.addLine(to: CGPoint(x: px, y: y + amp * fade * CGFloat(sin(Double(px) / 30 * 2 * .pi - phase))))
                        }
                        ctx.stroke(p, with: .color(.white), style: StrokeStyle(lineWidth: 4, lineCap: .round, lineJoin: .round))
                        let r: CGFloat = dragging != nil ? 10 : 6
                        ctx.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)), with: .color(dragging != nil ? .accentGreen : .white))
                    }
                }
                .contentShape(Rectangle())
                .gesture(DragGesture(minimumDistance: 0).onChanged { v in dragging = min(1, max(0, v.location.x / max(1, g.size.width))) }.onEnded { _ in
                    if let x = dragging, d > 0 { player.seek(x * d) }
                    dragging = nil
                })
            }
            .frame(height: 28)
            HStack {
                Text(timeText(dragging.map { $0 * d } ?? clock.position))
                Spacer()
                Text(d > 0 ? timeText(d) : "-:--")
            }
            .font(.fig(12)).foregroundColor(.white.opacity(0.7)).monospacedDigit()
        }
        .accessibilityElement()
        .accessibilityLabel("Posición de la canción")
        .accessibilityValue(timeText(clock.position))
    }
}

/// El artista se puede tocar; si son varios, se elige.
struct ArtistLinks: View {
    let artist: String
    let open: (String) -> Void
    var body: some View {
        let l = splitArtists(artist)
        let label = Text(artist).font(.fig(16)).foregroundColor(.white.opacity(0.75)).lineLimit(1)
        if l.count == 1 { Button { open(l[0]) } label: { label }.buttonStyle(.plain) } else {
            Menu { ForEach(l, id: \.self) { a in Button(a) { open(a) } } } label: { label }
        }
    }
}

struct SleepButton: View {
    @ObservedObject private var player = Player.shared
    @State private var custom = false
    @State private var minutes = ""
    private var on: Bool { player.sleepAt != nil || player.sleepEndOfSong }
    var body: some View {
        Menu {
            ForEach([5, 15, 30, 45, 60], id: \.self) { m in Button("\(m) minutos") { player.sleepEndOfSong = false; player.sleepAt = Date().addingTimeInterval(Double(m) * 60); Toast.shared.show("Se parará en \(m) min") } }
            Button("Otro tiempo…") { minutes = ""; custom = true }
            Button("Al acabar la canción") { player.sleepAt = nil; player.sleepEndOfSong = true; Toast.shared.show("Se parará al acabar la canción") }
            if on { Button("Quitar temporizador", role: .destructive) { player.sleepAt = nil; player.sleepEndOfSong = false } }
        } label: { Image(systemName: on ? "moon.fill" : "moon").font(.system(size: 22)).foregroundColor(on ? .accentGreen : .white.opacity(0.85)).frame(width: 48, height: 48) }
            .accessibilityLabel("Temporizador")
            .alert("Temporizador", isPresented: $custom) {
                TextField("Minutos", text: $minutes).keyboardType(.numberPad)
                Button("Cancelar", role: .cancel) {}
                Button("Poner") {
                    guard let m = Int(minutes), (1...720).contains(m) else { Toast.shared.show("Pon entre 1 y 720 minutos"); return }
                    player.sleepEndOfSong = false
                    player.sleepAt = Date().addingTimeInterval(Double(m) * 60)
                    Toast.shared.show("Se parará en \(m) min")
                }
            } message: { Text("¿En cuántos minutos se para la música?") }
    }
}

struct AirPlay: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let v = AVRoutePickerView()
        v.tintColor = UIColor.white.withAlphaComponent(0.85)
        v.activeTintColor = UIColor(red: 0.12, green: 0.84, blue: 0.38, alpha: 1)
        v.backgroundColor = .clear
        return v
    }
    func updateUIView(_ v: AVRoutePickerView, context: Context) {}
}

struct QueuePanel: View {
    @ObservedObject private var player = Player.shared
    var body: some View {
        let start = player.index + 1
        let up = Array(player.queue.dropFirst(start).prefix(200).enumerated())
        List {
            Text("A continuación").font(.fig(18, .heavy)).foregroundColor(.white).listRowBackground(Color.clear).listRowSeparator(.hidden)
            ForEach(up, id: \.offset) { i, s in
                HStack(spacing: 12) {
                    Cover(url: s.thumb, corner: 5).frame(width: 44, height: 44)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(s.title).font(.fig(15)).foregroundColor(.white).lineLimit(1)
                        HStack(spacing: 4) {
                            // Añadida por el aleatorio inteligente
                            if player.smartIds.contains(s.id) { Image(systemName: "sparkles").font(.system(size: 11, weight: .bold)).foregroundColor(.accentGreen).accessibilityLabel("Recomendada") }
                            Text(s.artist).font(.fig(12)).foregroundColor(.white.opacity(0.7)).lineLimit(1)
                        }
                    }
                    Spacer()
                }
                .contentShape(Rectangle()).onTapGesture { player.jump(to: start + i) }
                .listRowBackground(Color.clear).listRowSeparator(.hidden)
            }
            .onMove { player.moveUpcoming(from: $0, to: $1) }
            .onDelete { player.removeUpcoming($0) }
        }
        .listStyle(.plain).scrollContentBackground(.hidden)
    }
}

// MARK: - Importar

struct ImportView: View {
    @EnvironmentObject var nav: Nav
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @State private var done = 0
    @State private var total = 0
    @State private var busy = false
    @State private var error: String?
    @State private var picking = false

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 16) {
                Text("Pega el enlace de una playlist o disco de Spotify, o una playlist compartida desde AgommMusic. Se importa entera.").font(.fig(15)).foregroundColor(.sub)
                TextField("https://open.spotify.com/playlist/…", text: $text, axis: .vertical).font(.fig(15)).foregroundColor(.white).autocorrectionDisabled().textInputAutocapitalization(.never).lineLimit(1...4)
                    .padding(14).background(RoundedRectangle(cornerRadius: 12).fill(Color.elevated))
                PasteButton(payloadType: String.self) { s in if let t = s.first { Task { @MainActor in text = t } } }.tint(.accentGreen)
                if busy {
                    VStack(alignment: .leading, spacing: 8) {
                        ProgressView(value: total > 0 ? Double(done) / Double(total) : 0).tint(.accentGreen)
                        Text(total > 0 ? "Buscando canciones… \(done) de \(total)" : "Leyendo la playlist…").font(.fig(14)).foregroundColor(.sub)
                    }
                }
                if let error { Text(error).font(.fig(14)).foregroundColor(Color(hex: 0xE35A5A)) }
                Button { Task { await go() } } label: {
                    Text(busy ? "Importando…" : "Importar").font(.fig(16, .bold)).foregroundColor(.black).frame(maxWidth: .infinity).padding(.vertical, 14).background(Capsule().fill(text.isEmpty || busy ? Color.sub : Color.accentGreen))
                }
                .buttonStyle(Bounce()).disabled(busy || text.isEmpty)
                NavigationLink { SpotifyAccountView() } label: { Label("Entrar con tu cuenta de Spotify", systemImage: "person.crop.circle").font(.fig(15, .bold)).foregroundColor(.accentGreen) }
                    .disabled(busy).padding(.top, 4)
                Button { picking = true } label: { Label("Importar un archivo CSV de Exportify", systemImage: "doc.text").font(.fig(15, .bold)).foregroundColor(.accentGreen) }
                    .disabled(busy).padding(.top, 4)
                Text("En exportify.app descargas tus playlists privadas y tus Me gusta de Spotify.").font(.fig(13)).foregroundColor(.sub)
                Spacer()
            }
            .padding(20).frame(maxWidth: .infinity, maxHeight: .infinity).background(Color.panel.ignoresSafeArea())
            .navigationTitle("Importar").navigationBarTitleDisplayMode(.inline)
        }
        .interactiveDismissDisabled(busy)
        .fileImporter(isPresented: $picking, allowedContentTypes: [.commaSeparatedText, .plainText]) { r in
            guard let u = try? r.get() else { return }
            Task { await csv(u) }
        }
        .onAppear { text = nav.importText }
    }

    private func go() async {
        error = nil
        if let c = Blend.code(in: text) { nav.openBlend(c); return }
        if let r = SharedPlaylist.parseShare(text) { nav.openShared(r); return }
        busy = true
        defer { busy = false }
        if let (name, ids) = SharedPlaylist.parse(text) {
            // De un enlace compartido solo vienen los ids: buscamos los datos de cada una
            total = ids.count
            done = 0
            var songs: [Song] = []
            for id in ids {
                if let t = await YTMusic.radio(id).first(where: { $0.song.id == id }) { songs.append(t.song) }
                done += 1
            }
            guard !songs.isEmpty else { error = "No se han podido leer las canciones"; return }
            finish(Library.shared.create(name, songs: songs), songs.count, nil)
            return
        }
        do {
            let r = try await SpotifyImporter.run(text) { d, t in done = d; total = t }
            finish(Library.shared.create(r.name, songs: r.songs), r.songs.count, r.note)
        } catch { self.error = error.localizedDescription }
    }

    private func csv(_ u: URL) async {
        error = nil
        busy = true
        defer { busy = false }
        do {
            let items = try CSV.exportify(String(decoding: readPicked(u), as: UTF8.self))
            let name = u.deletingPathExtension().lastPathComponent.replacingOccurrences(of: "_", with: " ")
            let r = try await SpotifyImporter.match(items, name: name.isEmpty ? "Playlist de Spotify" : name, note: nil) { d, t in done = d; total = t }
            finish(Library.shared.create(r.name, songs: r.songs), r.songs.count, r.note)
        } catch { self.error = error.localizedDescription }
    }

    private func finish(_ id: Int64, _ n: Int, _ note: String?) {
        dismiss()
        nav.tab = .library
        nav.open(.playlist(id))
        Toast.shared.show("Importadas \(songsLabel(n))" + (note.map { " · " + $0 } ?? ""))
    }
}

// MARK: - Ajustes

struct SettingsView: View {
    @EnvironmentObject var nav: Nav
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var pc = PcLink.shared
    @ObservedObject private var lib = Library.shared
    @ObservedObject private var downloads = Downloads.shared
    @ObservedObject private var updates = Updates.shared
    @State private var scanning = false
    @State private var pending: String?
    @State private var linking = false
    @State private var searchingPc = false
    @State private var confirm: String?
    @ObservedObject private var account = Account.shared
    @ObservedObject private var sync = AccountSync.shared
    @State private var accError: String?
    @State private var askDelete = false
    @State private var delPw = ""
    @ObservedObject private var prefs = Prefs.shared
    @State private var path: [String] = Demo.screen == "eq" || Demo.screen == "alarms" ? [Demo.screen ?? ""] : []

    var body: some View {
        NavigationStack(path: $path) {
            List {
                Section("Apariencia") {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Color de la app").font(.fig(16, .semibold)).foregroundColor(.white)
                        HStack {
                            ForEach(Accent.options, id: \.name) { o in
                                Button { prefs.accent = o.name } label: {
                                    Circle().fill(Color(hex: o.hex)).frame(width: 38, height: 38)
                                        .overlay(Circle().stroke(Color.white, lineWidth: prefs.accent == o.name ? 3 : 0))
                                        .overlay { if prefs.accent == o.name { Image(systemName: "checkmark").font(.system(size: 15, weight: .bold)).foregroundColor(.black) } }
                                }
                                .buttonStyle(Bounce(scale: 0.85)).accessibilityLabel(o.name).accessibilityAddTraits(prefs.accent == o.name ? .isSelected : [])
                                if o.name != Accent.options.last?.name { Spacer() }
                            }
                        }
                    }
                    .padding(.vertical, 6).listRowBackground(Color.elevated)
                }
                Section("Reproducción") {
                    toggle("eye.slash", "Sesión privada", "No se guarda en el historial ni cambia tus recomendaciones", $prefs.privateSession)
                    toggle("infinity", "Reproducción automática", "Al acabar la cola, sigue con canciones parecidas", $prefs.autoplay)
                    VStack(alignment: .leading, spacing: 8) {
                        HStack(spacing: 14) {
                            Image(systemName: "arrow.triangle.merge").font(.system(size: 18)).foregroundColor(.accentGreen).frame(width: 28)
                            VStack(alignment: .leading, spacing: 2) { Text("Fundido entre canciones").font(.fig(16, .semibold)).foregroundColor(.white); Text("Mezcla el final de una con el principio de la siguiente").font(.fig(13)).foregroundColor(.sub) }
                            Spacer()
                            Text(prefs.crossfade == 0 ? "No" : "\(prefs.crossfade) s").font(.fig(14, .bold)).foregroundColor(prefs.crossfade == 0 ? .sub : .accentGreen)
                        }
                        Slider(value: Binding(get: { Double(prefs.crossfade) }, set: { prefs.crossfade = Int($0.rounded()) }), in: 0...12, step: 1).tint(.accentGreen).accessibilityLabel("Segundos de fundido")
                    }
                    .padding(.vertical, 3).listRowBackground(Color.elevated)
                }
                Section("Sonido") {
                    toggle("speaker.wave.2", "Igualar volumen", "Todas las canciones suenan a un volumen parecido", $prefs.levelVolume)
                    item("slider.horizontal.3", "Ecualizador", prefs.eqOn ? prefs.eqPreset : "Graves, agudos y el sonido a tu gusto") { path.append("eq") }
                    toggle("antenna.radiowaves.left.and.right", "Ahorro de datos", "Menos calidad y menos consumo. Las descargas van siempre con la mejor", $prefs.lowQuality)
                }
                if let mail = account.email {
                    Section("Tu cuenta") {
                        item("person.crop.circle", mail, (sync.syncing ? "Sincronizando…" : sync.lastSync.map { "Biblioteca sincronizada " + $0.formatted(.relative(presentation: .named)) } ?? "Aún sin sincronizar") + " · se sincroniza sola una vez al día") {}
                        item("arrow.triangle.2.circlepath", sync.syncing ? "Sincronizando…" : "Sincronizar ahora", "Manda tus cambios y trae los del móvil y el PC") {
                            Task { let r = await sync.sync(); Toast.shared.show(r == AccountSync.ok ? "Biblioteca sincronizada" : r) }
                        }
                        item("rectangle.portrait.and.arrow.right", "Cerrar sesión", "Tu biblioteca queda en tu cuenta y se quita de este iPhone") { confirm = "logout" }
                        item("trash", "Borrar mi cuenta", "Para siempre, con la biblioteca guardada en ella") { delPw = ""; askDelete = true }
                        if let e = accError { Text(e).font(.fig(13)).foregroundColor(Color(hex: 0xFF6B6B)).listRowBackground(Color.elevated) }
                    }
                }
                Section("Ordenador") {
                    if let n = pc.name {
                        item("laptopcomputer", "Vinculado con " + n, pc.online ? (pc.viaRelay ? "Conectado por internet (buzón cifrado)" : "Conectado en casa") : pc.lastSync.map { "Última vez: " + $0.formatted(date: .abbreviated, time: .shortened) } ?? "Aún sin sincronizar") {
                            Task { Toast.shared.show(await pc.sync(gap: 0) ? "Sincronizado con el PC" : "No llego al PC. ¿Está AgommMusic abierta?") }
                        }
                        item("appletvremote.gen2", "Mando del PC", "Mira qué suena en el PC y contrólalo") { close { nav.showRemote = true } }
                        item("qrcode.viewfinder", "Vincular con código QR", "Para vincular otro PC") { scanning = true }
                        item("xmark.circle", "Desvincular el PC", "Tu biblioteca no se toca") { confirm = "unlink" }
                    } else {
                        if account.email != nil {
                            item("laptopcomputer", searchingPc ? "Buscando tu PC…" : "Vincular con el PC", "Se vincula solo: abre AgommMusic en el PC con tu misma cuenta · toca para buscarlo ya") {
                                guard !searchingPc else { return }
                                searchingPc = true
                                Task {
                                    await pc.linkWithAccount(force: true)
                                    searchingPc = false
                                    if pc.name == nil { Toast.shared.show("No encuentro tu PC: ábrelo con la misma cuenta y vuelve a probar") }
                                }
                            }
                        }
                        item("qrcode.viewfinder", linking ? "Vinculando…" : "Vincular con código QR", "Mando del PC y «Escuchar en el PC»: escanea su código") { scanning = true }
                    }
                }
                Section("Música") {
                    item("alarm", "Alarmas", "Despierta con tu playlist favorita") { path.append("alarms") }
                    item("person.crop.circle.badge.checkmark", "Tu cuenta de Spotify", "Entra e importa tus listas, también las privadas, y tus Me gusta") { path.append("spotify") }
                    item("square.and.arrow.down", "Importar de Spotify", "Playlists enteras, sin límite de canciones") { close { nav.importText = ""; nav.showImport = true } }
                    toggle("bell", "Avisar de estrenos", "Cuando un artista que sigues saca algo nuevo. iOS decide cada cuánto se mira", Binding(get: { prefs.releaseAlerts }, set: { on in Task { await NewReleases.setAlerts(on) } }))
                    item("hand.thumbsdown", "No me interesa", "Las canciones y artistas que has quitado de tus recomendaciones") { path.append("hidden") }
                    toggle("wifi", "Descargar solo con Wi-Fi", "Con datos móviles, las descargas esperan", $prefs.wifiOnly)
                    item("externaldrive", "Copia de seguridad", Backup.last.map { "Última: " + $0.formatted(date: .abbreviated, time: .omitted) + " · se hace sola cada semana" } ?? "Guarda o recupera tu biblioteca en un archivo") { path.append("backup") }
                    item("folder", "Abrir la carpeta de descargas", "Ocupan " + (downloads.bytes == 0 ? "0 MB" : ByteCountFormatter.string(fromByteCount: downloads.bytes, countStyle: .file)) + " · en Archivos → AgommMusic") {
                        if let u = URL(string: "shareddocuments://" + (Dirs.downloads.path.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? "")) { UIApplication.shared.open(u) }
                    }
                    item("trash", "Borrar descargas", songsLabel(downloads.songs.count)) { confirm = "downloads" }
                    item("clock.arrow.circlepath", "Borrar historial", "Tus playlists y me gusta no se tocan") { confirm = "history" }
                }
                Section("Actualizaciones") {
                    item("arrow.down.app", updates.available.map { "Actualizar a la versión " + $0.name } ?? "Buscar actualizaciones", updates.status.isEmpty ? "Versión " + Updates.name : updates.status) {
                        dismiss()
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { Task { await updates.check(ask: true); Toast.shared.show(updates.status) } }
                    }
                }
                Section("Legal") {
                    item("hand.raised", "Privacidad", "Qué datos se guardan y tus derechos") { Legal.open(Legal.privacy) }
                    item("doc.text", "Condiciones de uso y aviso legal", "Las normas de la app") { Legal.open(Legal.terms) }
                    item("chevron.left.forwardslash.chevron.right", "Licencias", "Software libre (GPLv3) · no está afiliada a YouTube, Google ni Spotify") { Legal.open(Legal.licenses) }
                }
                Section("Novedades") {
                    ForEach(["Blend: una playlist con tus gustos y los de un amigo, en Inicio", "Letra palabra a palabra en muchas canciones", "Entra con tu cuenta de Spotify e importa tus listas privadas y tus Me gusta", "Alarmas con tu música, en Ajustes", "Ecualizador, igualar volumen y fundido entre canciones, en Ajustes", "Elige el color de la app", "Nuevas listas hechas para ti: para este rato, en repetición, cápsula del tiempo, descubrimiento semanal y radar de novedades", "Estrenos de los artistas que sigues, en su propia playlist y con aviso", "«No me interesa», repetir canción, sesión privada, copia de seguridad e importar archivos de Exportify", "Comparte tus playlists con un enlace, o invita a tus amigos a colaborar: lo que añade uno lo veis todos", "Tu \(String(YearRecap.current())): tu artista, tu canción y tus minutos del año, en Inicio y en Tu resumen", "Modo vídeo: en el reproductor, toca el botón de vídeo y ves el videoclip sin que se corte la música", "Aleatorio inteligente: toca aleatorio dos veces y se mezclan canciones recomendadas parecidas (salen con ✨)", "Dar me gusta tiene animación: el corazón salta y suelta un anillo de puntitos", "Al poner una canción desde la búsqueda, después siguen canciones del mismo artista y estilo", "Nueva web: music.gomezcloud.es, para descargar AgommMusic", "AgommMusic es software libre (GPLv3): en Ajustes → Legal tienes la privacidad, las condiciones y las licencias", "Puedes borrar tu cuenta también desde la web", "Tus mixes cambian cada día: otras canciones y nuevas recomendaciones, sin repetir lo de ayer", "Tu resumen ya no cuenta dos veces las escuchas que llegan del PC y de tu cuenta", "Ahora entras con tu cuenta: tu biblioteca es la misma en el iPhone, el móvil y el PC", "Se sincroniza sola una vez al día, o cuando quieras desde Ajustes → Sincronizar ahora", "Se vincula sola con tu PC al entrar con tu cuenta: ya no hace falta escanear el QR", "Tu música de YouTube Music sin anuncios, con la pantalla apagada y controles en el bloqueo", "Letras sincronizadas, mixes, radios y tu resumen", "Descargas con el nombre de la canción en la app Archivos", "Vinculada con AgommMusic para Windows: playlists, me gusta, resumen y mando"], id: \.self) { t in
                        Label { Text(t).font(.fig(14)).foregroundColor(.sub) } icon: { Image(systemName: "sparkles").foregroundColor(.accentGreen) }.listRowBackground(Color.elevated)
                    }
                }
                Text("AgommMusic \(Updates.name) para iPhone · música de YouTube, letras de LyricsPlus y LRCLIB").font(.fig(12)).foregroundColor(.sub).listRowBackground(Color.clear)
            }
            .scrollContentBackground(.hidden).background(Color.panel.ignoresSafeArea())
            .navigationTitle("Ajustes").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Listo") { dismiss() } } }
            .navigationDestination(for: String.self) { p in
                switch p {
                case "eq": EqualizerView()
                case "hidden": HiddenView()
                case "alarms": AlarmsView()
                case "spotify": SpotifyAccountView()
                default: BackupView()
                }
            }
        }
        .tint(.accentGreen)
        .sheet(isPresented: $scanning, onDismiss: {
            guard let t = pending else { return }
            pending = nil
            linking = true
            Task {
                let m = await pc.pair(t)
                linking = false
                nav.linkResult = m
            }
        }) { ScannerSheet { pending = $0; scanning = false } }
        .alert("Vincular con el PC", isPresented: Binding(get: { nav.linkResult != nil }, set: { if !$0 { nav.linkResult = nil } })) { Button("Vale") {} } message: { Text(nav.linkResult ?? "") }
        .alert("¿Borrar tu cuenta?", isPresented: $askDelete) {
            SecureField("Tu contraseña", text: $delPw)
            Button("Cancelar", role: .cancel) {}
            Button("Borrar", role: .destructive) {
                let p = delPw
                Task { do { try await account.deleteAccount(p); dismiss() } catch { accError = error.localizedDescription } }
            }
        } message: { Text("Se borran para siempre tu cuenta y la biblioteca guardada en ella, y se quita de este iPhone. Si has hecho una copia de seguridad, el archivo se queda en Archivos.") }
        .alert(confirm == "logout" ? "¿Cerrar sesión?" : confirm == "unlink" ? "¿Desvincular el PC?" : confirm == "history" ? "¿Borrar el historial?" : "¿Borrar todas las descargas?", isPresented: Binding(get: { confirm != nil }, set: { if !$0 { confirm = nil } })) {
            Button("Cancelar", role: .cancel) {}
            Button(confirm == "logout" ? "Cerrar sesión" : confirm == "unlink" ? "Desvincular" : "Borrar", role: .destructive) {
                switch confirm {
                case "logout": Task { do { try await account.logout(); dismiss() } catch { accError = error.localizedDescription } }
                case "unlink": pc.unlink(manual: true)
                case "history": lib.clearHistory()
                default: downloads.remove(downloads.songs)
                }
            }
        }
    }

    private func close(_ f: @escaping () -> Void) {
        dismiss()
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5, execute: f)
    }

    private func toggle(_ icon: String, _ title: String, _ sub: String, _ on: Binding<Bool>) -> some View {
        Toggle(isOn: on) {
            HStack(spacing: 14) {
                Image(systemName: icon).font(.system(size: 18)).foregroundColor(.accentGreen).frame(width: 28)
                VStack(alignment: .leading, spacing: 2) { Text(title).font(.fig(16, .semibold)).foregroundColor(.white); Text(sub).font(.fig(13)).foregroundColor(.sub) }
            }
        }
        .tint(.accentGreen).padding(.vertical, 3).listRowBackground(Color.elevated)
    }

    private func item(_ icon: String, _ title: String, _ sub: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image(systemName: icon).font(.system(size: 18)).foregroundColor(.accentGreen).frame(width: 28)
                VStack(alignment: .leading, spacing: 2) { Text(title).font(.fig(16, .semibold)).foregroundColor(.white); Text(sub).font(.fig(13)).foregroundColor(.sub) }
            }
            .padding(.vertical, 3)
        }
        .listRowBackground(Color.elevated)
    }
}

// MARK: - Mando del PC

struct RemoteView: View {
    @ObservedObject private var pc = PcLink.shared
    @State private var st: J?
    @State private var pos: Double = 0
    @State private var volume: Double = 0.7
    @State private var dragging = false
    @State private var failed = false
    @State private var busy = false

    var body: some View {
        VStack(spacing: 16) {
            Label(failed ? "No llego al PC" : "Sonando en " + (st?["pc"].str ?? pc.name ?? "el PC"), systemImage: "laptopcomputer").font(.fig(15, .bold)).foregroundColor(failed ? Color(hex: 0xE35A5A) : .accentGreen).padding(.top, 26)
            if pc.viaRelay || failed { Button(busy ? "Actualizando…" : "Actualizar") { Task { await load(0) } }.font(.fig(14, .bold)).foregroundColor(.sub) }
            if pc.relayQuota { Text("Por hoy se han acabado los mensajes gratis para usar el PC fuera de casa.").font(.fig(13)).foregroundColor(.sub).multilineTextAlignment(.center) }
            if let s = st, let song = Song(json: s["song"]) {
                Cover(url: song.thumb, corner: 12).frame(width: 220, height: 220).shadow(radius: 16)
                VStack(spacing: 3) { Text(song.title).font(.fig(21, .black)).foregroundColor(.white).lineLimit(1); Text(song.artist).font(.fig(15)).foregroundColor(.sub).lineLimit(1) }
                let dur = (s["dur"].double ?? 0) / 1000
                if dur > 0 {
                    Slider(value: $pos, in: 0...max(dur, 1)) { e in dragging = e; if !e { send("seek", ["value": Int(pos * 1000)]) } }.tint(.white)
                    HStack { Text(timeText(pos)); Spacer(); Text(timeText(dur)) }.font(.fig(12)).foregroundColor(.sub)
                }
                HStack(spacing: 26) {
                    btn("shuffle", 20, s["shuffle"].bool ? .accentGreen : .white, "Aleatorio") { send("shuffle") }
                    btn("backward.end.fill", 27, .white, "Anterior") { send("prev") }
                    Button { send("toggle") } label: { Image(systemName: s["playing"].bool ? "pause.fill" : "play.fill").font(.system(size: 28)).foregroundColor(.black).frame(width: 66, height: 66).background(Circle().fill(Color.white)) }.buttonStyle(Bounce(scale: 0.88)).accessibilityLabel("Reproducir o pausar")
                    btn("forward.end.fill", 27, .white, "Siguiente") { send("next") }
                    btn("iphone", 20, .white, "Escuchar aquí") {
                        Task { if await pc.remote("handoff") != nil { await pc.sync(gap: 0) } }
                    }
                }
                HStack { Image(systemName: "speaker.fill").foregroundColor(.sub); Slider(value: $volume, in: 0...1) { e in if !e { send("volume", ["value": volume]) } }.tint(.accentGreen); Image(systemName: "speaker.wave.3.fill").foregroundColor(.sub) }
            } else if st != nil { Text("En el PC no suena nada ahora mismo.").font(.fig(15)).foregroundColor(.sub) } else if !failed { ProgressView().tint(.white).padding(40) } else { Text("Abre AgommMusic en el PC (funciona en casa y fuera).").font(.fig(14)).foregroundColor(.sub) }
            Spacer()
        }
        .padding(.horizontal, 26).frame(maxWidth: .infinity).background(Color.panel.ignoresSafeArea())
        .task {
            await load(0)
            var last = Date()
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 500_000_000)
                if st?["playing"].bool == true, !dragging { pos += 0.5 }
                // En casa cada segundo; por el buzón, cada minuto (los mensajes son limitados)
                if Date().timeIntervalSince(last) > (failed ? 15 : pc.viaRelay ? 60 : 1) { last = Date(); await load(5) }
            }
        }
    }

    private func btn(_ i: String, _ size: CGFloat, _ c: Color, _ label: String, _ a: @escaping () -> Void) -> some View {
        Button(action: a) { Image(systemName: i).font(.system(size: size)).foregroundColor(c).frame(width: 40, height: 48) }.buttonStyle(Bounce(scale: 0.8)).accessibilityLabel(label)
    }

    private func load(_ gap: TimeInterval) async {
        busy = true
        show(await pc.remote(gap: gap))
        busy = false
    }

    private func send(_ c: String, _ e: [String: Any] = [:]) { Task { show(await pc.remote(c, e)) } }

    private func show(_ r: J?) {
        failed = r == nil
        guard let r else { return }
        st = r
        if !dragging { pos = (r["pos"].double ?? 0) / 1000; volume = r["volume"].double ?? volume }
    }
}

// MARK: - Escáner de QR

struct ScannerSheet: View {
    let found: (String) -> Void
    @State private var denied = false
    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if denied { Text("Da permiso a la cámara en Ajustes → AgommMusic para escanear el código.").font(.fig(16)).foregroundColor(.white).multilineTextAlignment(.center).padding(30) } else {
                Scanner(found: found).ignoresSafeArea()
                RoundedRectangle(cornerRadius: 24).stroke(Color.accentGreen, lineWidth: 4).frame(width: 250, height: 250)
                VStack { Spacer(); Text("Escanea el código de AgommMusic para Windows").font(.fig(15, .semibold)).foregroundColor(.white).padding(14).background(Capsule().fill(Color.black.opacity(0.7))).padding(.bottom, 40) }
            }
        }
        .task { if !(await AVCaptureDevice.requestAccess(for: .video)) { denied = true } }
    }
}

struct Scanner: UIViewControllerRepresentable {
    let found: (String) -> Void
    func makeUIViewController(context: Context) -> ScannerController {
        let c = ScannerController()
        c.found = found
        return c
    }
    func updateUIViewController(_ c: ScannerController, context: Context) {}
}

final class ScannerController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    var found: ((String) -> Void)?
    private let session = AVCaptureSession()
    private var preview: AVCaptureVideoPreviewLayer?
    private var done = false

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        AVCaptureDevice.requestAccess(for: .video) { ok in
            if ok { DispatchQueue.main.async { self.setup() } }
        }
    }

    private func setup() {
        guard let cam = AVCaptureDevice.default(for: .video), let input = try? AVCaptureDeviceInput(device: cam), session.canAddInput(input) else { return }
        session.addInput(input)
        let out = AVCaptureMetadataOutput()
        guard session.canAddOutput(out) else { return }
        session.addOutput(out)
        out.setMetadataObjectsDelegate(self, queue: .main)
        out.metadataObjectTypes = [.qr]
        let p = AVCaptureVideoPreviewLayer(session: session)
        p.videoGravity = .resizeAspectFill
        p.frame = view.bounds
        view.layer.addSublayer(p)
        preview = p
        let s = session
        DispatchQueue.global(qos: .userInitiated).async { s.startRunning() }
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        preview?.frame = view.bounds
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        session.stopRunning()
    }

    func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput objects: [AVMetadataObject], from connection: AVCaptureConnection) {
        guard !done, let o = objects.first as? AVMetadataMachineReadableCodeObject, let t = o.stringValue else { return }
        done = true
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        found?(t)
    }
}
