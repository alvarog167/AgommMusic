import SwiftUI
import UserNotifications

@main
struct AgommMusicApp: App {
    @Environment(\.scenePhase) private var phase

    @AppStorage("lang") private var lang = ""

    init() {
        let nav = UINavigationBarAppearance()
        nav.configureWithTransparentBackground()
        UINavigationBar.appearance().standardAppearance = nav
        UINavigationBar.appearance().scrollEdgeAppearance = nav
        UINavigationBar.appearance().tintColor = .white
        UITableView.appearance().backgroundColor = .clear
        UNUserNotificationCenter.current().delegate = NoticeCenter.shared
        Demo.prepare()
    }

    var body: some Scene {
        WindowGroup {
            RootView().id(lang) // al cambiar de idioma se vuelve a pintar todo
                .preferredColorScheme(.dark)
                .onOpenURL { url in
                    guard url.scheme == "agomm" else { return }
                    if let c = Blend.code(in: url.absoluteString) { Nav.shared.openBlend(c) } else if let r = SharedPlaylist.parseShare(url.absoluteString) { Nav.shared.openShared(r) } else if let id = SongLink.parse(url.absoluteString) {
                        // La radio de una canción empieza por ella misma, con su título y portada buenos
                        Task { if let t = await YTMusic.radio(id).first?.song, t.id == id { Player.shared.play([t], source: tr("Compartida contigo")) } else { Toast.shared.show(tr("No se ha podido abrir la canción")) } }
                    } else if let c = Jam.codeFrom(url.absoluteString) { Nav.shared.openJam(c) } else if url.host == "link" { PcLink.shared.asking = url.absoluteString }
                }
        }
        .onChange(of: phase) { p in
            Presence.shared.scene(p == .active)
            if p == .active {
                AccountSync.shared.syncIfDue()
                Jam.shared.wake()
                PcLink.shared.start()
                Task { await Updates.shared.check(ask: false, open: true) }
                Task { await NewReleases.checkIfDue() }
                Alarms.shared.replan()
            } else if p == .background {
                PcLink.shared.stop()
                Library.shared.saveNow()
                Backup.saveIfDue()
                NewReleases.schedule()
                // Lo que haya sin mandar al PC, antes de dormirse
                let app = UIApplication.shared
                var bg = UIBackgroundTaskIdentifier.invalid
                bg = app.beginBackgroundTask { app.endBackgroundTask(bg); bg = .invalid }
                Task {
                    await AccountSync.shared.flushShared()
                    _ = await PcLink.shared.sync(gap: 15)
                    if bg != .invalid { app.endBackgroundTask(bg) }
                }
            }
        }
        .backgroundTask(.appRefresh(NewReleases.taskId)) {
            NewReleases.schedule()
            // iOS da unos 30 segundos: unos pocos artistas cada vez, por turnos
            await NewReleases.check(limit: 8, pause: 300)
        }
    }
}

/// Datos de muestra para las capturas automáticas (solo con la variable AGOMM_DEMO).
@MainActor
enum Demo {
    static let screen = ProcessInfo.processInfo.environment["AGOMM_DEMO"]

    nonisolated static func prepare() {
        guard ProcessInfo.processInfo.environment["AGOMM_DEMO"] != nil else { return }
        Task { @MainActor in
            let lib = Library.shared
            if screen == "year" || screen == "made" { seedYear() }
            if screen == "words" {
                // Una con la letra por palabras, empezada por la mitad
                Player.shared.play([Song(id: "dQw4w9WgXcQ", title: "Never Gonna Give You Up", artist: "Rick Astley", thumb: Song.thumb("dQw4w9WgXcQ"))], source: "Verano", startAt: 42)
                return
            }
            if let p = lib.playlists.first(where: { $0.name == "Verano" }) {
                if screen == "player" || screen == "lyrics" || screen == "play" { Player.shared.play(p.songs, source: "Verano") }
                await Recommender.shared.refresh(force: true)
                return
            }
            let found = await YTMusic.searchSongs("pop", limit: 24).map(\.song)
            let songs = found.isEmpty ? (1...12).map { Song(id: "demo0000\($0 + 100)", title: "Canción \($0)", artist: "Artista \($0 % 4 + 1)", thumb: Song.thumb("dQw4w9WgXcQ")) } : found
            lib.create("Para el gimnasio", songs: Array(songs.shuffled().prefix(12)))
            lib.create("Verano", songs: Array(songs.shuffled().prefix(9)))
            for s in songs.prefix(6) { lib.setLiked(s, true) }
            for s in songs.suffix(5) { lib.played(s) }
            if screen == "player" || screen == "play" { Player.shared.play(songs, source: "Verano") }
            await Recommender.shared.refresh(force: true)
        }
    }

    /// Un Blend inventado para las capturas.
    static func blends() -> [Blend.Info] {
        func s(_ i: Int, _ a: String) -> Song { Song(id: "demo0000\(i)", title: "Canción \(i - 299)", artist: a, thumb: Song.thumb("dQw4w9WgXcQ")) }
        let mine = Blend.Taste(top: (0..<14).map { (s(300 + $0, ["Rosalía", "Quevedo", "Queen"][$0 % 3]), 20 - $0) })
        let theirs = Blend.Taste(top: (0..<14).map { (s(310 + $0, ["Rosalía", "Bad Bunny", "Queen"][$0 % 3]), 20 - $0) })
        return [Blend.Info(id: "demo", me: "Ana", friend: "Lucas", mine: mine, theirs: theirs)]
    }

    /// Un año de escuchas inventadas para las capturas de «Tu año».
    private static func seedYear() {
        let cal = Calendar.current, now = nowMs(), y = YearRecap.current()
        guard Library.shared.plays.count < 100 else { return }
        let songs = [("4NRXx6U8ABQ", "Blinding Lights", "The Weeknd"), ("kJQP7kiw5Fk", "Despacito", "Luis Fonsi, Daddy Yankee"), ("JGwWNGJdvx8", "Shape of You", "Ed Sheeran"), ("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen"),
                     ("OPf0YbXqDm0", "Uptown Funk", "Mark Ronson, Bruno Mars"), ("hT_nvWreIhg", "Counting Stars", "OneRepublic"), ("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"), ("09R8_2nJtjg", "Sugar", "Maroon 5"),
                     ("RgKAFK5djSk", "See You Again", "Wiz Khalifa"), ("CevxZvSJLk8", "Roar", "Katy Perry"), ("YQHsXMglC9A", "Hello", "Adele"), ("60ItHLz5WEA", "Faded", "Alan Walker")].map { Song(id: $0.0, title: $0.1, artist: $0.2, thumb: Song.thumb($0.0)) }
        // Siempre lo mismo, para poder comparar fotos
        var seed: UInt64 = 7
        func r(_ n: Int) -> Int { seed = seed &* 6364136223846793005 &+ 1442695040888963407; return Int((seed >> 33) % UInt64(n)) }
        var l: [PlayEvent] = []
        for (year, n) in [(y - 2, 300), (y - 1, 1500), (y, 2600)] {
            for _ in 0..<n {
                let c = DateComponents(year: year, month: r(4) == 0 ? 11 : 1 + r(12), day: 1 + r(28), hour: r(3) > 0 ? 18 + r(6) : r(24), minute: r(60))
                guard let d = cal.date(from: c) else { continue }
                let at = Int64(d.timeIntervalSince1970 * 1000)
                if at < now { l.append(PlayEvent(song: songs[min(r(12), r(12), r(12))], at: at, ms: Int64(150_000 + r(90_000)), pc: true)) }
            }
        }
        Library.shared.addPcPlays(l)
    }

    /// Se hace fotos sola de «Tu resumen» y de cada pantalla de «Tu año»; las pruebas las recogen de Documentos.
    static func film(_ nav: Nav) async {
        func wait(_ s: Double) async { try? await Task.sleep(nanoseconds: UInt64(s * 1_000_000_000)) }
        func window() -> UIWindow? { UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows).first(where: \.isKeyWindow) }
        func scrolls(_ v: UIView) -> [UIScrollView] { ((v as? UIScrollView).map { [$0] } ?? []) + v.subviews.flatMap(scrolls) }
        func shot(_ n: String) {
            guard let w = window(), let dir = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first else { return }
            let i = UIGraphicsImageRenderer(bounds: w.bounds).image { _ in w.drawHierarchy(in: w.bounds, afterScreenUpdates: true) }
            try? i.jpegData(compressionQuality: 0.8)?.write(to: dir.appendingPathComponent("ano-\(n).jpg"))
        }
        await wait(6)
        nav.open(.stats)
        await wait(5); shot("s")
        if let w = window(), let s = scrolls(w).filter({ $0.contentSize.height > $0.bounds.height }).max(by: { $0.contentSize.height < $1.contentSize.height }) {
            s.setContentOffset(CGPoint(x: 0, y: s.contentSize.height - s.bounds.height + s.adjustedContentInset.bottom), animated: false)
            await wait(2); shot("sb")
        }
        for p in 0..<9 { nav.demoYear = p; await wait(p == 0 || p == 8 ? 5 : 3); shot("\(p)") }
        shot("fin")
    }
}

// MARK: - Navegación

enum Route: Hashable {
    case playlist(Int64)
    case liked
    case downloads
    case history
    case mix(Mix)
    case album(Release)
    case artist(String, String)
    case songs(String, [Song])
    case stats
}

enum Tab: Int, CaseIterable {
    case home, search, library
    var title: String { [tr("Inicio"), tr("Buscar"), tr("Tu biblioteca")][rawValue] }
    var icon: String { ["house", "magnifyingglass", "books.vertical"][rawValue] }
    var iconOn: String { ["house.fill", "magnifyingglass", "books.vertical.fill"][rawValue] }
}

@MainActor
final class Nav: ObservableObject {
    static let shared = Nav()
    @Published var tab: Tab = .home
    @Published var paths: [Tab: NavigationPath] = [.home: .init(), .search: .init(), .library: .init()]
    @Published var showPlayer = false
    @Published var showSettings = false
    @Published var showImport = false
    @Published var showRemote = false
    @Published var importText = ""
    @Published var addTo: [Song]?
    @Published var menuSong: MenuSong?
    @Published var linkResult: String?
    @Published var sharedRef: SharedPlaylist.Ref?
    @Published var demoYear: Int?
    @Published var showBlend = false
    @Published var showJam = false
    var jamCode: String?
    /// Código de una invitación recién abierta.
    var blendCode: String?

    struct MenuSong: Identifiable {
        let song: Song
        let playlist: Int64?
        var id: String { song.id }
    }

    func open(_ r: Route) {
        showPlayer = false
        paths[tab, default: .init()].append(r)
    }

    /// Cierra lo que haya encima, que si no la siguiente hoja no sale. true = había algo.
    private func clear() -> Bool {
        let covered = showPlayer || showSettings || showImport || showRemote || addTo != nil || menuSong != nil || sharedRef != nil || showBlend || showJam
        showPlayer = false; showSettings = false; showImport = false; showRemote = false; addTo = nil; menuSong = nil; sharedRef = nil; showBlend = false; showJam = false
        return covered
    }

    /// Abre el Jam, entrando en el de [code] si se viene de un enlace o un QR.
    func openJam(_ code: String? = nil) {
        let covered = clear()
        jamCode = code
        DispatchQueue.main.asyncAfter(deadline: .now() + (covered ? 0.6 : 0)) { self.showJam = true }
    }

    /// Abre un enlace de playlist (cerrando antes lo que haya encima, que si no la hoja no sale).
    func openShared(_ r: SharedPlaylist.Ref) {
        let covered = clear()
        DispatchQueue.main.asyncAfter(deadline: .now() + (covered ? 0.6 : 0)) { self.sharedRef = r }
    }

    /// Abre Blend, con el código puesto si se viene de una invitación.
    func openBlend(_ code: String? = nil) {
        let covered = clear()
        blendCode = code
        DispatchQueue.main.asyncAfter(deadline: .now() + (covered ? 0.6 : 0)) { self.showBlend = true }
    }

    /// Página de un artista a partir de su nombre.
    func openArtist(_ name: String) {
        Task {
            if let a = await YTMusic.searchArtists(name).first { open(.artist(a.id, a.name)) } else { Toast.shared.show(tr("No encuentro a ese artista")) }
        }
    }

    func binding(_ t: Tab) -> Binding<NavigationPath> {
        Binding(get: { self.paths[t] ?? .init() }, set: { if self.paths[t] != $0 { self.paths[t] = $0 } })
    }
}

struct RootView: View {
    @StateObject private var nav = Nav.shared
    @ObservedObject private var player = Player.shared
    @ObservedObject private var toast = Toast.shared
    @ObservedObject private var pc = PcLink.shared
    @ObservedObject private var updates = Updates.shared
    @ObservedObject private var account = Account.shared
    @ObservedObject private var notices = Notices.shared
    @ObservedObject private var prefs = Prefs.shared
    @ObservedObject private var alarms = Alarms.shared

    var body: some View {
        ZStack(alignment: .bottom) {
            Color.appBg.ignoresSafeArea()
            ZStack {
            ForEach(Tab.allCases, id: \.rawValue) { t in
                NavigationStack(path: nav.binding(t)) {
                    Group {
                        switch t {
                        case .home: HomeView()
                        case .search: SearchView()
                        case .library: LibraryView()
                        }
                    }
                    .navigationDestination(for: Route.self) { destination($0) }
                }
                .opacity(nav.tab == t ? 1 : 0)
                .allowsHitTesting(nav.tab == t)
                .accessibilityHidden(nav.tab != t)
            }
            }
            .id(prefs.accent) // al cambiar el color se repinta todo
            VStack(spacing: 0) {
                if let t = toast.text {
                    Text(t).font(.fig(14, .semibold)).foregroundColor(.black).multilineTextAlignment(.center)
                        .padding(.horizontal, 18).padding(.vertical, 11).background(Capsule().fill(Color.white))
                        .padding(.horizontal, 24).padding(.bottom, 10)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
                if player.current != nil { MiniPlayer().padding(.horizontal, 8).padding(.bottom, 4) }
                TabBar()
            }
            .id(prefs.accent)
            // Sin cuenta (o con contraseña temporal) solo se ve la pantalla de entrar
            if account.needsGate { AccountGate().transition(.opacity).zIndex(10) }
        }
        .ignoresSafeArea(.keyboard, edges: .bottom)
        .tint(.accentGreen)
        .environmentObject(nav)
        .sheet(isPresented: Binding(get: { nav.showBlend && !account.needsGate }, set: { if !account.needsGate { nav.showBlend = $0 } })) { BlendView().environmentObject(nav).tint(.accentGreen).preferredColorScheme(.dark) }
        .fullScreenCover(isPresented: Binding(get: { nav.showJam && !account.needsGate }, set: { if !account.needsGate { nav.showJam = $0 } })) { JamView().environmentObject(nav).tint(.accentGreen).preferredColorScheme(.dark) }
        .sheet(item: $alarms.draft) { AlarmEditor(alarm: $0).preferredColorScheme(.dark) }
        .fullScreenCover(isPresented: $nav.showPlayer) { PlayerView().environmentObject(nav).preferredColorScheme(.dark) }
        .sheet(isPresented: $nav.showSettings) { SettingsView().environmentObject(nav).preferredColorScheme(.dark) }
        .sheet(isPresented: $nav.showImport) { ImportView().environmentObject(nav).preferredColorScheme(.dark) }
        .sheet(isPresented: $nav.showRemote) { RemoteView().preferredColorScheme(.dark) }
        // Sin sesión espera: sale al entrar en la cuenta
        .sheet(item: Binding(get: { account.needsGate ? nil : nav.sharedRef }, set: { if !account.needsGate { nav.sharedRef = $0 } })) { SharedPlaylistView(ref: $0).preferredColorScheme(.dark) }
        .fullScreenCover(isPresented: Binding(get: { nav.demoYear != nil }, set: { if !$0 { nav.demoYear = nil } })) {
            YearStory(recap: YearRecap(Library.shared.plays, year: YearRecap.current()), startAt: nav.demoYear ?? 0, frozen: true).id(nav.demoYear).preferredColorScheme(.dark)
        }
        .sheet(item: $nav.menuSong) { SongMenu(item: $0).environmentObject(nav).preferredColorScheme(.dark) }
        .sheet(isPresented: Binding(get: { nav.addTo != nil }, set: { if !$0 { nav.addTo = nil } })) { AddToPlaylist(songs: nav.addTo ?? []).environmentObject(nav).preferredColorScheme(.dark) }
        .alert(tr("AgommMusic {0} ya está", updates.available?.name ?? ""), isPresented: $updates.asking) {
            if let s = updates.store { Button(tr("Actualizar")) { UIApplication.shared.open(s) } } else if let u = URL(string: updates.ipa) { Button(tr("Descargar el archivo")) { UIApplication.shared.open(u) } }
            if let g = updates.guide { Button(tr("¿Cómo se actualiza?")) { UIApplication.shared.open(g) } }
            Button(tr("Luego"), role: .cancel) {}
        } message: {
            Text((updates.available?.notes ?? "") + "\n\n" + (updates.store != nil ? tr("Se abrirá tu tienda de apps para actualizarla. No se pierde nada.") : tr("Apple no deja que se instale sola: descárgala y ponla encima con Sideloadly (o usa SideStore para que sea un toque). No se pierde nada.")))
        }
        .alert(notices.current?.title ?? "", isPresented: Binding(get: { notices.current != nil && !account.needsGate }, set: { if !$0 { notices.current = nil; DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { notices.next() } } })) {
            if notices.current?.update == true { Button(tr("Actualizar")) { Task { await updates.check(ask: true) } } }
            Button(tr("Vale"), role: .cancel) {}
        } message: {
            Text(notices.current?.body ?? "")
        }
        .alert(tr("¿Vincular con {0}?", pc.asking.flatMap { PcLink.parse($0)?.name } ?? tr("este PC")), isPresented: Binding(get: { pc.asking != nil }, set: { if !$0 { pc.asking = nil } })) {
            Button(tr("Cancelar"), role: .cancel) { pc.asking = nil }
            Button(tr("Vincular")) {
                if let t = pc.asking { Task { toast.show(await pc.pair(t)) } }
                pc.asking = nil
            }
        } message: {
            Text(tr("Podrás manejar ese PC desde el iPhone y pasar la música de uno a otro. Acepta solo si acabas de escanear el código de tu PC."))
        }
        .onAppear {
            if Demo.screen == "search" { nav.tab = .search }
            if Demo.screen == "library" { nav.tab = .library }
            if ["settings", "eq", "alarms"].contains(Demo.screen) { nav.showSettings = true }
            if Demo.screen == "blend" { nav.showBlend = true }
            if Demo.screen == "jam" || Demo.screen == "jamnew" { nav.showJam = true }
            if Demo.screen == "words" { DispatchQueue.main.asyncAfter(deadline: .now() + 3) { nav.showPlayer = true } }
            if Demo.screen == "player" || Demo.screen == "lyrics" { DispatchQueue.main.asyncAfter(deadline: .now() + 8) { nav.showPlayer = true } }
            if Demo.screen == "liked" { nav.open(.liked) }
            if Demo.screen == "year" { Task { await Demo.film(nav) } }
            if Demo.screen == "share", let p = Library.shared.playlists.first { nav.open(.playlist(p.id)) }
        }
    }

    @ViewBuilder
    private func destination(_ r: Route) -> some View {
        switch r {
        case .playlist(let id): PlaylistScreen(id: id)
        case .liked: LikedScreen()
        case .downloads: DownloadsScreen()
        case .history: HistoryScreen()
        case .mix(let m): CollectionView(title: m.title, subtitle: m.subtitle, songs: m.songs, cover: .song(m.songs.first), tint: m.color)
        case .album(let a): AlbumScreen(release: a)
        case .artist(let id, let name): ArtistScreen(id: id, name: name)
        case .songs(let t, let s): CollectionView(title: t, subtitle: "", songs: s, cover: .mosaic)
        case .stats: StatsScreen()
        }
    }
}

struct TabBar: View {
    @EnvironmentObject var nav: Nav
    var body: some View {
        HStack {
            ForEach(Tab.allCases, id: \.rawValue) { t in
                Button {
                    if nav.tab == t { nav.paths[t] = .init() }
                    nav.tab = t
                } label: {
                    VStack(spacing: 4) {
                        Image(systemName: nav.tab == t ? t.iconOn : t.icon).font(.system(size: 21, weight: nav.tab == t ? .bold : .regular)).frame(height: 24)
                        Text(t.title).font(.fig(11, nav.tab == t ? .bold : .regular))
                    }
                    .foregroundColor(nav.tab == t ? .white : .sub)
                    .frame(maxWidth: .infinity)
                    .contentShape(Rectangle())
                }
                .buttonStyle(Bounce(scale: 0.9))
            }
        }
        .padding(.top, 8)
        .padding(.bottom, 2)
        .background(LinearGradient(colors: [.black.opacity(0), .black.opacity(0.92), .black], startPoint: .top, endPoint: .bottom).padding(.top, -60).ignoresSafeArea().allowsHitTesting(false))
    }
}

struct MiniPlayer: View {
    @ObservedObject private var player = Player.shared
    @ObservedObject private var lib = Library.shared
    @EnvironmentObject var nav: Nav

    var body: some View {
        if let s = player.current {
            HStack(spacing: 12) {
                Cover(url: s.thumb, corner: 6).frame(width: 42, height: 42)
                VStack(alignment: .leading, spacing: 2) {
                    Text(s.title).font(.fig(14, .bold)).foregroundColor(.white).lineLimit(1)
                    Text(s.artist).font(.fig(12)).foregroundColor(.white.opacity(0.75)).lineLimit(1)
                }
                Spacer(minLength: 4)
                Button { lib.toggleLike(s) } label: {
                    Image(systemName: lib.isLiked(s.id) ? "heart.fill" : "heart").font(.system(size: 20)).foregroundColor(lib.isLiked(s.id) ? .accentGreen : .white).frame(width: 38, height: 44)
                }
                .buttonStyle(Bounce(scale: 0.8)).accessibilityLabel(tr("Me gusta"))
                Button { player.toggle() } label: {
                    ZStack {
                        if player.loading { ProgressView().tint(.white) } else { Image(systemName: player.isPlaying ? "pause.fill" : "play.fill").font(.system(size: 22)).foregroundColor(.white) }
                    }
                    .frame(width: 40, height: 44)
                }
                .buttonStyle(Bounce(scale: 0.8)).accessibilityLabel(player.isPlaying ? tr("Pausar") : tr("Reproducir"))
            }
            .padding(.leading, 8).padding(.trailing, 6).padding(.vertical, 7)
            .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(player.color).overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color.black.opacity(0.25))))
            .overlay(alignment: .bottom) { MiniProgress().padding(.horizontal, 8) }
            .contentShape(Rectangle())
            .onTapGesture { nav.showPlayer = true }
            .gesture(DragGesture(minimumDistance: 24).onEnded { g in
                if g.translation.height < -30 { nav.showPlayer = true } else if g.translation.width < -60 { player.next() } else if g.translation.width > 60 { player.previous() }
            })
        }
    }
}

struct MiniProgress: View {
    @ObservedObject private var clock = Player.shared.clock
    var body: some View {
        GeometryReader { g in
            let d = Player.shared.duration
            Capsule().fill(Color.white.opacity(0.25))
                .overlay(alignment: .leading) { Capsule().fill(Color.white).frame(width: g.size.width * (d > 0 ? min(1, max(0, clock.position / d)) : 0)) }
        }
        .frame(height: 2)
    }
}
