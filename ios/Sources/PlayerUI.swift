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
                    Button { dismiss() } label: { Image(systemName: "chevron.down").font(.system(size: 20, weight: .bold)).frame(width: 44, height: 44) }.accessibilityLabel(tr("Cerrar"))
                    Spacer()
                    VStack(spacing: 2) {
                        Text(tr("REPRODUCIENDO DE")).font(.fig(10, .semibold)).foregroundColor(.white.opacity(0.7))
                        Text(player.source).font(.fig(13, .bold)).lineLimit(1)
                    }
                    Spacer()
                    Button { nav.menuSong = nil; dismiss(); DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { nav.menuSong = .init(song: s, playlist: nil) } } label: { Image(systemName: "ellipsis").font(.system(size: 20, weight: .bold)).frame(width: 44, height: 44) }.accessibilityLabel(tr("Más"))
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
                        .buttonStyle(Bounce(scale: 0.8)).accessibilityLabel(tr("Aleatorio"))
                        .accessibilityValue(player.smartShuffle ? tr("Aleatorio inteligente") : player.shuffle ? tr("Activado") : tr("Desactivado"))
                        Spacer()
                        Button { player.previous() } label: { Image(systemName: "backward.end.fill").font(.system(size: 30)).foregroundColor(.white).frame(width: 56, height: 56) }.buttonStyle(Bounce(scale: 0.8)).accessibilityLabel(tr("Anterior"))
                        Spacer()
                        Button { player.toggle() } label: {
                            ZStack {
                                Circle().fill(Color.white)
                                if player.loading { ProgressView().tint(.black) } else { Image(systemName: player.isPlaying ? "pause.fill" : "play.fill").font(.system(size: 30)).foregroundColor(.black) }
                            }
                            .frame(width: 70, height: 70)
                        }
                        .buttonStyle(Bounce(scale: 0.88)).accessibilityLabel(player.isPlaying ? tr("Pausar") : tr("Reproducir"))
                        Spacer()
                        Button { player.next() } label: { Image(systemName: "forward.end.fill").font(.system(size: 30)).foregroundColor(.white).frame(width: 56, height: 56) }.buttonStyle(Bounce(scale: 0.8)).accessibilityLabel(tr("Siguiente"))
                        Spacer()
                        SleepButton()
                    }
                    HStack(spacing: 18) {
                        AirPlay().frame(width: 34, height: 34)
                        CastButton()
                        Button { player.toggleRepeat() } label: {
                            Image(systemName: player.repeatOne ? "repeat.1" : "repeat").font(.system(size: 19, weight: .semibold)).foregroundColor(player.repeatOne ? .accentGreen : .white.opacity(0.85))
                        }
                        .accessibilityLabel(tr("Repetir la canción")).accessibilityValue(player.repeatOne ? tr("Activado") : tr("Desactivado"))
                        if pc.linked {
                            Button {
                                let q = Array(player.queue.suffix(from: player.index))
                                let pos = player.clock.position
                                Task {
                                    if await pc.playOnPc(q, at: 0, source: player.source, position: pos) { player.pause(); Toast.shared.show(tr("Sonando en el PC")); dismiss() } else { Toast.shared.show(tr("No llego al PC")) }
                                }
                            } label: { Image(systemName: "laptopcomputer").font(.system(size: 19)).foregroundColor(pc.online ? .accentGreen : .white.opacity(0.85)) }
                            .accessibilityLabel(tr("Escuchar en el PC"))
                        }
                        Spacer()
                        Button { withAnimation(.easeInOut(duration: 0.25)) { videoMode.toggle(); panel = 0 } } label: {
                            Image(systemName: videoMode ? "photo" : "play.rectangle").font(.system(size: 20, weight: .semibold)).foregroundColor(videoMode ? .accentGreen : .white.opacity(0.85))
                        }
                        .accessibilityLabel(videoMode ? tr("Ver portada") : tr("Ver videoclip"))
                        panelButton("quote.bubble", 1, tr("Letra"))
                        panelButton("list.bullet", 2, tr("Cola"))
                        Button { Task { await ShareCard.share(s) } } label: { Image(systemName: "square.and.arrow.up").font(.system(size: 19)).foregroundColor(.white.opacity(0.85)) }.accessibilityLabel(tr("Compartir"))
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
        .accessibilityLabel(tr("Posición de la canción"))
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
            ForEach([5, 15, 30, 45, 60], id: \.self) { m in Button(tr("{0} minutos", m)) { player.sleepEndOfSong = false; player.sleepAt = Date().addingTimeInterval(Double(m) * 60); Toast.shared.show(tr("Se parará en {0} min", m)) } }
            Button(tr("Otro tiempo…")) { minutes = ""; custom = true }
            Button(tr("Al acabar la canción")) { player.sleepAt = nil; player.sleepEndOfSong = true; Toast.shared.show(tr("Se parará al acabar la canción")) }
            if on { Button(tr("Quitar temporizador"), role: .destructive) { player.sleepAt = nil; player.sleepEndOfSong = false } }
        } label: { Image(systemName: on ? "moon.fill" : "moon").font(.system(size: 22)).foregroundColor(on ? .accentGreen : .white.opacity(0.85)).frame(width: 48, height: 48) }
            .accessibilityLabel(tr("Temporizador"))
            .alert(tr("Temporizador"), isPresented: $custom) {
                TextField(tr("Minutos"), text: $minutes).keyboardType(.numberPad)
                Button(tr("Cancelar"), role: .cancel) {}
                Button(tr("Poner")) {
                    guard let m = Int(minutes), (1...720).contains(m) else { Toast.shared.show(tr("Pon entre 1 y 720 minutos")); return }
                    player.sleepEndOfSong = false
                    player.sleepAt = Date().addingTimeInterval(Double(m) * 60)
                    Toast.shared.show(tr("Se parará en {0} min", m))
                }
            } message: { Text(tr("¿En cuántos minutos se para la música?")) }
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
            Text(tr("A continuación")).font(.fig(18, .heavy)).foregroundColor(.white).listRowBackground(Color.clear).listRowSeparator(.hidden)
            ForEach(up, id: \.offset) { i, s in
                HStack(spacing: 12) {
                    Cover(url: s.thumb, corner: 5).frame(width: 44, height: 44)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(s.title).font(.fig(15)).foregroundColor(.white).lineLimit(1)
                        HStack(spacing: 4) {
                            // Añadida por el aleatorio inteligente
                            if player.smartIds.contains(s.id) { Image(systemName: "sparkles").font(.system(size: 11, weight: .bold)).foregroundColor(.accentGreen).accessibilityLabel(tr("Recomendada")) }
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
                Text(tr("Pega el enlace de una playlist o disco de Spotify, o una playlist compartida desde AgommMusic. Se importa entera.")).font(.fig(15)).foregroundColor(.sub)
                TextField("https://open.spotify.com/playlist/…", text: $text, axis: .vertical).font(.fig(15)).foregroundColor(.white).autocorrectionDisabled().textInputAutocapitalization(.never).lineLimit(1...4)
                    .padding(14).background(RoundedRectangle(cornerRadius: 12).fill(Color.elevated))
                PasteButton(payloadType: String.self) { s in if let t = s.first { Task { @MainActor in text = t } } }.tint(.accentGreen)
                if busy {
                    VStack(alignment: .leading, spacing: 8) {
                        ProgressView(value: total > 0 ? Double(done) / Double(total) : 0).tint(.accentGreen)
                        Text(total > 0 ? tr("Buscando canciones… {0} de {1}", done, total) : tr("Leyendo la playlist…")).font(.fig(14)).foregroundColor(.sub)
                    }
                }
                if let error { Text(error).font(.fig(14)).foregroundColor(Color(hex: 0xE35A5A)) }
                Button { Task { await go() } } label: {
                    Text(busy ? tr("Importando…") : tr("Importar")).font(.fig(16, .bold)).foregroundColor(.black).frame(maxWidth: .infinity).padding(.vertical, 14).background(Capsule().fill(text.isEmpty || busy ? Color.sub : Color.accentGreen))
                }
                .buttonStyle(Bounce()).disabled(busy || text.isEmpty)
                NavigationLink { SpotifyAccountView() } label: { Label(tr("Entrar con tu cuenta de Spotify"), systemImage: "person.crop.circle").font(.fig(15, .bold)).foregroundColor(.accentGreen) }
                    .disabled(busy).padding(.top, 4)
                NavigationLink { SpotifyAccountView(yt: true) } label: { Label(tr("Importar desde YouTube Music"), systemImage: "music.note.list").font(.fig(15, .bold)).foregroundColor(.accentGreen) }
                    .disabled(busy).padding(.top, 4)
                Button { picking = true } label: { Label(tr("Importar un archivo CSV de Exportify"), systemImage: "doc.text").font(.fig(15, .bold)).foregroundColor(.accentGreen) }
                    .disabled(busy).padding(.top, 4)
                Text(tr("En exportify.app descargas tus playlists privadas y tus Me gusta de Spotify.")).font(.fig(13)).foregroundColor(.sub)
                Spacer()
            }
            .padding(20).frame(maxWidth: .infinity, maxHeight: .infinity).background(Color.panel.ignoresSafeArea())
            .navigationTitle(tr("Importar")).navigationBarTitleDisplayMode(.inline)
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
        if let c = Jam.codeFrom(text) { nav.openJam(c); return }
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
            guard !songs.isEmpty else { error = tr("No se han podido leer las canciones"); return }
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
            let r = try await SpotifyImporter.match(items, name: name.isEmpty ? tr("Playlist de Spotify") : name, note: nil) { d, t in done = d; total = t }
            finish(Library.shared.create(r.name, songs: r.songs), r.songs.count, r.note)
        } catch { self.error = error.localizedDescription }
    }

    private func finish(_ id: Int64, _ n: Int, _ note: String?) {
        dismiss()
        nav.tab = .library
        nav.open(.playlist(id))
        Toast.shared.show(tr("Importadas {0}", songsLabel(n)) + (note.map { " · " + $0 } ?? ""))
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
                Section(tr("Apariencia")) {
                    VStack(alignment: .leading, spacing: 12) {
                        Text(tr("Color de la app")).font(.fig(16, .semibold)).foregroundColor(.white)
                        HStack {
                            ForEach(Accent.options, id: \.name) { o in
                                Button { prefs.accent = o.name } label: {
                                    Circle().fill(Color(hex: o.hex)).frame(width: 38, height: 38)
                                        .overlay(Circle().stroke(Color.white, lineWidth: prefs.accent == o.name ? 3 : 0))
                                        .overlay { if prefs.accent == o.name { Image(systemName: "checkmark").font(.system(size: 15, weight: .bold)).foregroundColor(.black) } }
                                }
                                .buttonStyle(Bounce(scale: 0.85)).accessibilityLabel(tr(o.name)).accessibilityAddTraits(prefs.accent == o.name ? .isSelected : [])
                                if o.name != Accent.options.last?.name { Spacer() }
                            }
                        }
                    }
                    .padding(.vertical, 6).listRowBackground(Color.elevated)
                }
                Section(tr("Idioma")) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(tr("Idioma de la app")).font(.fig(16, .semibold)).foregroundColor(.white)
                        Text(tr("En automático, el del iPhone")).font(.fig(13)).foregroundColor(.sub)
                        HStack(spacing: 8) {
                            Chip(text: tr("Automático"), on: Lang.chosen == "") { Lang.choose("") }
                            Chip(text: "Español", on: Lang.chosen == "es") { Lang.choose("es") }
                            Chip(text: "English", on: Lang.chosen == "en") { Lang.choose("en") }
                        }
                        .padding(.top, 8)
                    }
                    .padding(.vertical, 6).listRowBackground(Color.elevated)
                }
                Section(tr("Reproducción")) {
                    toggle("eye.slash", tr("Sesión privada"), tr("No se guarda en el historial ni cambia tus recomendaciones"), $prefs.privateSession)
                    toggle("infinity", tr("Reproducción automática"), tr("Al acabar la cola, sigue con canciones parecidas"), $prefs.autoplay)
                    VStack(alignment: .leading, spacing: 8) {
                        HStack(spacing: 14) {
                            Image(systemName: "arrow.triangle.merge").font(.system(size: 18)).foregroundColor(.accentGreen).frame(width: 28)
                            VStack(alignment: .leading, spacing: 2) { Text(tr("Fundido entre canciones")).font(.fig(16, .semibold)).foregroundColor(.white); Text(tr("Mezcla el final de una con el principio de la siguiente")).font(.fig(13)).foregroundColor(.sub) }
                            Spacer()
                            Text(prefs.crossfade == 0 ? tr("No") : "\(prefs.crossfade) s").font(.fig(14, .bold)).foregroundColor(prefs.crossfade == 0 ? .sub : .accentGreen)
                        }
                        Slider(value: Binding(get: { Double(prefs.crossfade) }, set: { prefs.crossfade = Int($0.rounded()) }), in: 0...12, step: 1).tint(.accentGreen).accessibilityLabel(tr("Segundos de fundido"))
                    }
                    .padding(.vertical, 3).listRowBackground(Color.elevated)
                }
                Section(tr("Sonido")) {
                    toggle("speaker.wave.2", tr("Igualar volumen"), tr("Todas las canciones suenan a un volumen parecido"), $prefs.levelVolume)
                    item("slider.horizontal.3", tr("Ecualizador"), prefs.eqOn ? tr(prefs.eqPreset) : tr("Graves, agudos y el sonido a tu gusto")) { path.append("eq") }
                    toggle("antenna.radiowaves.left.and.right", tr("Ahorro de datos"), tr("Menos calidad y menos consumo. Las descargas van siempre con la mejor"), $prefs.lowQuality)
                }
                if let mail = account.email {
                    Section(tr("Tu cuenta")) {
                        item("person.crop.circle", mail, (sync.syncing ? tr("Sincronizando…") : sync.lastSync.map { tr("Biblioteca sincronizada ") + $0.formatted(.relative(presentation: .named)) } ?? tr("Aún sin sincronizar")) + tr(" · se sincroniza sola una vez al día")) {}
                        item("arrow.triangle.2.circlepath", sync.syncing ? tr("Sincronizando…") : tr("Sincronizar ahora"), tr("Manda tus cambios y trae los del móvil y el PC")) {
                            Task { let r = await sync.sync(); Toast.shared.show(r == AccountSync.ok ? tr("Biblioteca sincronizada") : r) }
                        }
                        item("rectangle.portrait.and.arrow.right", tr("Cerrar sesión"), tr("Tu biblioteca queda en tu cuenta y se quita de este iPhone")) { confirm = "logout" }
                        item("trash", tr("Borrar mi cuenta"), tr("Para siempre, con la biblioteca guardada en ella")) { delPw = ""; askDelete = true }
                        if let e = accError { Text(e).font(.fig(13)).foregroundColor(Color(hex: 0xFF6B6B)).listRowBackground(Color.elevated) }
                    }
                }
                Section(tr("Ordenador")) {
                    if let n = pc.name {
                        item("laptopcomputer", tr("Vinculado con ") + n, pc.online ? (pc.viaRelay ? tr("Conectado por internet (buzón cifrado)") : tr("Conectado en casa")) : pc.lastSync.map { tr("Última vez: ") + $0.formatted(date: .abbreviated, time: .shortened) } ?? tr("Aún sin sincronizar")) {
                            Task { Toast.shared.show(await pc.sync(gap: 0) ? tr("Sincronizado con el PC") : tr("No llego al PC. ¿Está AgommMusic abierta?")) }
                        }
                        item("appletvremote.gen2", tr("Mando del PC"), tr("Mira qué suena en el PC y contrólalo")) { close { nav.showRemote = true } }
                        item("qrcode.viewfinder", tr("Vincular con código QR"), tr("Para vincular otro PC")) { scanning = true }
                        item("xmark.circle", tr("Desvincular el PC"), tr("Tu biblioteca no se toca")) { confirm = "unlink" }
                    } else {
                        if account.email != nil {
                            item("laptopcomputer", searchingPc ? tr("Buscando tu PC…") : tr("Vincular con el PC"), tr("Se vincula solo: abre AgommMusic en el PC con tu misma cuenta · toca para buscarlo ya")) {
                                guard !searchingPc else { return }
                                searchingPc = true
                                Task {
                                    await pc.linkWithAccount(force: true)
                                    searchingPc = false
                                    if pc.name == nil { Toast.shared.show(tr("No encuentro tu PC: ábrelo con la misma cuenta y vuelve a probar")) }
                                }
                            }
                        }
                        item("qrcode.viewfinder", linking ? tr("Vinculando…") : tr("Vincular con código QR"), tr("Mando del PC y «Escuchar en el PC»: escanea su código")) { scanning = true }
                    }
                }
                Section(tr("Música")) {
                    item("alarm", tr("Alarmas"), tr("Despierta con tu playlist favorita")) { path.append("alarms") }
                    item("person.crop.circle.badge.checkmark", tr("Tu cuenta de Spotify"), tr("Entra e importa tus listas, también las privadas, y tus Me gusta")) { path.append("spotify") }
                    item("music.note.list", "YouTube Music", tr("Trae tus playlists y tus Me gusta con tu cuenta de Google")) { path.append("ytmusic") }
                    item("square.and.arrow.down", tr("Importar de Spotify"), tr("Playlists enteras, sin límite de canciones")) { close { nav.importText = ""; nav.showImport = true } }
                    toggle("bell", tr("Avisar de estrenos"), tr("Cuando un artista que sigues saca algo nuevo. iOS decide cada cuánto se mira"), Binding(get: { prefs.releaseAlerts }, set: { on in Task { await NewReleases.setAlerts(on) } }))
                    item("hand.thumbsdown", tr("No me interesa"), tr("Las canciones y artistas que has quitado de tus recomendaciones")) { path.append("hidden") }
                    toggle("wifi", tr("Descargar solo con Wi-Fi"), tr("Con datos móviles, las descargas esperan"), $prefs.wifiOnly)
                    item("externaldrive", tr("Copia de seguridad"), Backup.last.map { tr("Última: ") + $0.formatted(date: .abbreviated, time: .omitted) + tr(" · se hace sola cada semana") } ?? tr("Guarda o recupera tu biblioteca en un archivo")) { path.append("backup") }
                    item("folder", tr("Abrir la carpeta de descargas"), tr("Ocupan ") + (downloads.bytes == 0 ? "0 MB" : ByteCountFormatter.string(fromByteCount: downloads.bytes, countStyle: .file)) + tr(" · en Archivos → AgommMusic")) {
                        if let u = URL(string: "shareddocuments://" + (Dirs.downloads.path.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? "")) { UIApplication.shared.open(u) }
                    }
                    item("trash", tr("Borrar descargas"), songsLabel(downloads.songs.count)) { confirm = "downloads" }
                    item("clock.arrow.circlepath", tr("Borrar historial"), tr("Tus playlists y me gusta no se tocan")) { confirm = "history" }
                }
                Section(tr("Actualizaciones")) {
                    item("arrow.down.app", updates.available.map { tr("Actualizar a la versión ") + $0.name } ?? tr("Buscar actualizaciones"), updates.status.isEmpty ? tr("Versión ") + Updates.name : updates.status) {
                        dismiss()
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { Task { await updates.check(ask: true); Toast.shared.show(updates.status) } }
                    }
                }
                Section("Legal") {
                    item("hand.raised", tr("Privacidad"), tr("Qué datos se guardan y tus derechos")) { Legal.open(Legal.privacy) }
                    item("doc.text", tr("Condiciones de uso y aviso legal"), tr("Las normas de la app")) { Legal.open(Legal.terms) }
                    item("chevron.left.forwardslash.chevron.right", tr("Licencias"), tr("Software libre (GPLv3) · no está afiliada a YouTube, Google ni Spotify")) { Legal.open(Legal.licenses) }
                }
                Section(tr("Novedades")) {
                    ForEach([tr("Jam: una cola entre todos. Crea uno en Inicio → Jam o entra en el de un amigo, también si tiene Android o un PC, añade canciones o una playlist entera y votad cuál suena después"), tr("«Tu resumen» y «Tu año» estrenan diseño, y puedes volver a ver los años anteriores"), tr("Arreglado: importar tus playlists de YouTube Music. Además, tu sesión se guarda cifrada en el aparato para no tener que entrar cada vez"), tr("Trae tus playlists y tus Me gusta de YouTube Music con tu cuenta de Google. Ajustes → YouTube Music"), tr("Chromecast: manda la música a la tele o al altavoz desde el botón de aparatos del reproductor"), tr("AgommMusic en inglés: se pone sola en el idioma de tu aparato, y puedes cambiarlo en Ajustes"), tr("Blend estrena diseño, con las portadas de la mezcla, y ahora se invita también con un QR"), tr("Diez mixes diarios según tus gustos"), tr("Al poner una canción desde la búsqueda, lo que sigue es su radio: el mismo artista y otros del estilo"), tr("Hemos puesto al día la política de privacidad: Ajustes → Legal"), tr("Blend: una playlist con tus gustos y los de un amigo, en Inicio"), tr("Letra palabra a palabra en muchas canciones"), tr("Entra con tu cuenta de Spotify e importa tus listas privadas y tus Me gusta"), tr("Alarmas con tu música, en Ajustes"), tr("Ecualizador, igualar volumen y fundido entre canciones, en Ajustes"), tr("Elige el color de la app"), tr("Nuevas listas hechas para ti: para este rato, en repetición, cápsula del tiempo, descubrimiento semanal y radar de novedades"), tr("Estrenos de los artistas que sigues, en su propia playlist y con aviso"), tr("«No me interesa», repetir canción, sesión privada, copia de seguridad e importar archivos de Exportify"), tr("Comparte tus playlists con un enlace, o invita a tus amigos a colaborar: lo que añade uno lo veis todos"), tr("Tu {0}: tu artista, tu canción y tus minutos del año, en Inicio y en Tu resumen", String(YearRecap.current())), tr("Modo vídeo: en el reproductor, toca el botón de vídeo y ves el videoclip sin que se corte la música"), tr("Aleatorio inteligente: toca aleatorio dos veces y se mezclan canciones recomendadas parecidas (salen con ✨)"), tr("Dar me gusta tiene animación: el corazón salta y suelta un anillo de puntitos"), tr("Al poner una canción desde la búsqueda, después siguen canciones del mismo artista y estilo"), tr("Nueva web: music.gomezcloud.es, para descargar AgommMusic"), tr("AgommMusic es software libre (GPLv3): en Ajustes → Legal tienes la privacidad, las condiciones y las licencias"), tr("Puedes borrar tu cuenta también desde la web"), tr("Tus mixes cambian cada día: otras canciones y nuevas recomendaciones, sin repetir lo de ayer"), tr("Tu resumen ya no cuenta dos veces las escuchas que llegan del PC y de tu cuenta"), tr("Ahora entras con tu cuenta: tu biblioteca es la misma en el iPhone, el móvil y el PC"), tr("Se sincroniza sola una vez al día, o cuando quieras desde Ajustes → Sincronizar ahora"), tr("Se vincula sola con tu PC al entrar con tu cuenta: ya no hace falta escanear el QR"), tr("Tu música de YouTube Music sin anuncios, con la pantalla apagada y controles en el bloqueo"), tr("Letras sincronizadas, mixes, radios y tu resumen"), tr("Descargas con el nombre de la canción en la app Archivos"), tr("Vinculada con AgommMusic para Windows: playlists, me gusta, resumen y mando")], id: \.self) { t in
                        Label { Text(t).font(.fig(14)).foregroundColor(.sub) } icon: { Image(systemName: "sparkles").foregroundColor(.accentGreen) }.listRowBackground(Color.elevated)
                    }
                }
                Text(tr("AgommMusic {0} para iPhone · música de YouTube, letras de LyricsPlus y LRCLIB", Updates.name)).font(.fig(12)).foregroundColor(.sub).listRowBackground(Color.clear)
            }
            .scrollContentBackground(.hidden).background(Color.panel.ignoresSafeArea())
            .navigationTitle(tr("Ajustes")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(tr("Listo")) { dismiss() } } }
            .navigationDestination(for: String.self) { p in
                switch p {
                case "eq": EqualizerView()
                case "hidden": HiddenView()
                case "alarms": AlarmsView()
                case "spotify": SpotifyAccountView()
                case "ytmusic": SpotifyAccountView(yt: true)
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
        .alert(tr("Vincular con el PC"), isPresented: Binding(get: { nav.linkResult != nil }, set: { if !$0 { nav.linkResult = nil } })) { Button(tr("Vale")) {} } message: { Text(nav.linkResult ?? "") }
        .alert(tr("¿Borrar tu cuenta?"), isPresented: $askDelete) {
            SecureField(tr("Tu contraseña"), text: $delPw)
            Button(tr("Cancelar"), role: .cancel) {}
            Button(tr("Borrar"), role: .destructive) {
                let p = delPw
                Task { do { try await account.deleteAccount(p); dismiss() } catch { accError = error.localizedDescription } }
            }
        } message: { Text(tr("Se borran para siempre tu cuenta y la biblioteca guardada en ella, y se quita de este iPhone. Si has hecho una copia de seguridad, el archivo se queda en Archivos.")) }
        .alert(confirm == "logout" ? tr("¿Cerrar sesión?") : confirm == "unlink" ? tr("¿Desvincular el PC?") : confirm == "history" ? tr("¿Borrar el historial?") : tr("¿Borrar todas las descargas?"), isPresented: Binding(get: { confirm != nil }, set: { if !$0 { confirm = nil } })) {
            Button(tr("Cancelar"), role: .cancel) {}
            Button(confirm == "logout" ? tr("Cerrar sesión") : confirm == "unlink" ? tr("Desvincular") : tr("Borrar"), role: .destructive) {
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
            Label(failed ? tr("No llego al PC") : tr("Sonando en ") + (st?["pc"].str ?? pc.name ?? tr("el PC")), systemImage: "laptopcomputer").font(.fig(15, .bold)).foregroundColor(failed ? Color(hex: 0xE35A5A) : .accentGreen).padding(.top, 26)
            if pc.viaRelay || failed { Button(busy ? tr("Actualizando…") : tr("Actualizar")) { Task { await load(0) } }.font(.fig(14, .bold)).foregroundColor(.sub) }
            if pc.relayQuota { Text(tr("Por hoy se han acabado los mensajes gratis para usar el PC fuera de casa.")).font(.fig(13)).foregroundColor(.sub).multilineTextAlignment(.center) }
            if let s = st, let song = Song(json: s["song"]) {
                Cover(url: song.thumb, corner: 12).frame(width: 220, height: 220).shadow(radius: 16)
                VStack(spacing: 3) { Text(song.title).font(.fig(21, .black)).foregroundColor(.white).lineLimit(1); Text(song.artist).font(.fig(15)).foregroundColor(.sub).lineLimit(1) }
                let dur = (s["dur"].double ?? 0) / 1000
                if dur > 0 {
                    Slider(value: $pos, in: 0...max(dur, 1)) { e in dragging = e; if !e { send("seek", ["value": Int(pos * 1000)]) } }.tint(.white)
                    HStack { Text(timeText(pos)); Spacer(); Text(timeText(dur)) }.font(.fig(12)).foregroundColor(.sub)
                }
                HStack(spacing: 26) {
                    btn("shuffle", 20, s["shuffle"].bool ? .accentGreen : .white, tr("Aleatorio")) { send("shuffle") }
                    btn("backward.end.fill", 27, .white, tr("Anterior")) { send("prev") }
                    Button { send("toggle") } label: { Image(systemName: s["playing"].bool ? "pause.fill" : "play.fill").font(.system(size: 28)).foregroundColor(.black).frame(width: 66, height: 66).background(Circle().fill(Color.white)) }.buttonStyle(Bounce(scale: 0.88)).accessibilityLabel(tr("Reproducir o pausar"))
                    btn("forward.end.fill", 27, .white, tr("Siguiente")) { send("next") }
                    btn("iphone", 20, .white, tr("Escuchar aquí")) {
                        Task { if await pc.remote("handoff") != nil { await pc.sync(gap: 0) } }
                    }
                }
                HStack { Image(systemName: "speaker.fill").foregroundColor(.sub); Slider(value: $volume, in: 0...1) { e in if !e { send("volume", ["value": volume]) } }.tint(.accentGreen); Image(systemName: "speaker.wave.3.fill").foregroundColor(.sub) }
            } else if st != nil { Text(tr("En el PC no suena nada ahora mismo.")).font(.fig(15)).foregroundColor(.sub) } else if !failed { ProgressView().tint(.white).padding(40) } else { Text(tr("Abre AgommMusic en el PC (funciona en casa y fuera).")).font(.fig(14)).foregroundColor(.sub) }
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
    var hint = tr("Escanea el código de AgommMusic para Windows")
    let found: (String) -> Void
    @State private var denied = false
    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if denied { Text(tr("Da permiso a la cámara en Ajustes → AgommMusic para escanear el código.")).font(.fig(16)).foregroundColor(.white).multilineTextAlignment(.center).padding(30) } else {
                Scanner(found: found).ignoresSafeArea()
                RoundedRectangle(cornerRadius: 24).stroke(Color.accentGreen, lineWidth: 4).frame(width: 250, height: 250)
                VStack { Spacer(); Text(hint).font(.fig(15, .semibold)).foregroundColor(.white).padding(14).background(Capsule().fill(Color.black.opacity(0.7))).padding(.bottom, 40) }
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
