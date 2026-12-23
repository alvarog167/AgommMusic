import SwiftUI

/// Hueco para que el minireproductor y las pestañas no tapen el final.
struct BottomSpace: View {
    var body: some View { Color.clear.frame(height: 150) }
}

struct Avatar: View {
    @EnvironmentObject var nav: Nav
    var body: some View {
        Button { nav.showSettings = true } label: {
            Text("A").font(.fig(15, .black)).foregroundColor(.black).frame(width: 34, height: 34).background(Circle().fill(Color(hex: 0xF573A0)))
        }
        .buttonStyle(Bounce()).accessibilityLabel(tr("Ajustes"))
    }
}

struct Chip: View {
    let text: String
    var on = false
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(text).font(.fig(14, .medium)).foregroundColor(on ? .black : .white).padding(.horizontal, 15).padding(.vertical, 8)
                .background(Capsule().fill(on ? Color.accentGreen : Color.elevated))
        }
        .buttonStyle(Bounce())
    }
}

struct SectionTitle: View {
    let text: String
    init(_ t: String) { text = t }
    var body: some View { Text(text).font(.fig(22, .heavy)).foregroundColor(.white).frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 16).padding(.top, 26).padding(.bottom, 10) }
}

// MARK: - Inicio

struct HomeView: View {
    @EnvironmentObject var nav: Nav
    @ObservedObject private var lib = Library.shared
    @ObservedObject private var recs = Recommender.shared
    @ObservedObject private var player = Player.shared
    @ObservedObject private var pc = PcLink.shared
    @ObservedObject private var prefs = Prefs.shared

    private var greeting: String {
        switch Calendar.current.component(.hour, from: Date()) {
        case 6..<14: return tr("Buenos días")
        case 14..<21: return tr("Buenas tardes")
        default: return tr("Buenas noches")
        }
    }

    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 10) {
                    Avatar()
                    Text(greeting).font(.fig(26, .black)).foregroundColor(.white)
                    Spacer()
                    if pc.linked {
                        Button { nav.showRemote = true } label: { Image(systemName: "laptopcomputer").font(.system(size: 20)).foregroundColor(pc.online ? .accentGreen : .sub).frame(width: 40, height: 40) }
                            .buttonStyle(Bounce()).accessibilityLabel(tr("Mando del PC"))
                    }
                }
                .padding(.horizontal, 16).padding(.top, 8).padding(.bottom, 16)
                if prefs.privateSession {
                    Button { nav.showSettings = true } label: {
                        Label(tr("Sesión privada: no se guarda lo que escuchas"), systemImage: "eye.slash").font(.fig(13, .semibold)).foregroundColor(.white).padding(.horizontal, 14).padding(.vertical, 9).background(Capsule().fill(Color.white.opacity(0.12)))
                    }
                    .buttonStyle(Bounce()).padding(.horizontal, 16).padding(.bottom, 14)
                }

                LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                    Tile(title: tr("Tus me gusta")) { IconCover(icon: "heart.fill", colors: [Color(hex: 0x450AF5), Color(hex: 0x8E8EE5)], corner: 0) } action: { nav.open(.liked) }
                    ForEach(lib.playlists.prefix(5)) { p in
                        Tile(title: p.name) { PlaylistCover(songs: p.songs, corner: 0) } action: { nav.open(.playlist(p.id)) }
                    }
                }
                .padding(.horizontal, 16)

                if lib.playlists.isEmpty && lib.liked.isEmpty { Welcome() }

                if !recs.mixes.isEmpty || !recs.made.isEmpty {
                    SectionTitle(tr("Hecho para ti"))
                    Shelf {
                        ForEach(recs.made.filter { $0.id == "ahora" } + recs.mixes + recs.made.filter { $0.id != "ahora" }) { m in
                            Card(title: m.title, subtitle: m.subtitle) { MixCover(mix: m) } action: { nav.open(.mix(m)) }
                        }
                    }
                } else if recs.loading {
                    SectionTitle(tr("Hecho para ti"))
                    HStack { ProgressView(); Text(tr("Preparando tus mixes…")).font(.fig(14)).foregroundColor(.sub) }.padding(.horizontal, 16)
                }
                if let (seed, list) = recs.because {
                    SectionTitle(tr("Porque escuchaste «{0}»", seed.title))
                    songShelf(list, tr("Porque escuchaste ") + seed.title)
                }
                FriendCard(title: "Blend", text: tr("Una playlist con tus gustos y los de un amigo"), icon: "person.2.fill", cover: (recs.discover.first ?? lib.history.dropFirst().first)?.thumb) { nav.openBlend() }.padding(.top, 26)
                JamCard(cover: (Player.shared.current ?? lib.history.first)?.thumb) { nav.openJam() }.padding(.top, 10)
                if !recs.discover.isEmpty {
                    SectionTitle(lib.liked.isEmpty ? tr("Para empezar") : tr("Descubre"))
                    songShelf(recs.discover, tr("Descubre"))
                }
                if !recs.artists.isEmpty {
                    SectionTitle(tr("Artistas que te pueden gustar"))
                    Shelf { ForEach(recs.artists) { a in ArtistCard(artist: a) } }
                }
                if !lib.followed.isEmpty {
                    SectionTitle(tr("Tus artistas"))
                    Shelf { ForEach(lib.followed) { a in ArtistCard(artist: a) } }
                }
                if !lib.history.isEmpty {
                    SectionTitle(tr("Volver a escuchar"))
                    songShelf(Array(lib.history.prefix(20)), tr("Escuchado recientemente"))
                }
                if YearRecap.season { HomeYear().padding(.horizontal, 16).padding(.top, 28) }
                Button { nav.open(.stats) } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(tr("Tu resumen")).font(.fig(22, .black)).foregroundColor(.black)
                            Text(tr("Tus minutos, artistas y canciones top")).font(.fig(13)).foregroundColor(.black.opacity(0.75))
                        }
                        Spacer()
                        Image(systemName: "sparkles").font(.system(size: 22, weight: .bold)).foregroundColor(.accentGreen).frame(width: 48, height: 48).background(Circle().fill(Color.black))
                    }
                    .padding(18)
                    .background(LinearGradient(colors: [.accentGreen, Color(hex: 0x1E3264)], startPoint: .topLeading, endPoint: .bottomTrailing).clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous)))
                }
                .buttonStyle(Bounce()).padding(.horizontal, 16).padding(.top, YearRecap.season ? 12 : 28)
                BottomSpace()
            }
        }
        .background(LinearGradient(colors: [player.color.opacity(0.75), .appBg], startPoint: .top, endPoint: .center).ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .task { await recs.refresh() }
        .refreshable {
            await recs.refresh(force: true)
            await pc.sync(gap: 0)
        }
    }

    private func songShelf(_ list: [Song], _ source: String) -> some View {
        Shelf {
            ForEach(Array(list.enumerated()), id: \.element.id) { i, s in
                Card(title: s.title, subtitle: s.artist) { Cover(url: s.thumb, corner: 10) } action: { player.play(list, at: i, source: source) }
                    .contextMenu { SongActions(song: s) }
            }
        }
    }
}

struct Welcome: View {
    @EnvironmentObject var nav: Nav
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(tr("Trae tu música")).font(.fig(20, .heavy)).foregroundColor(.white)
            Text(tr("Importa una playlist de Spotify (entera, sin límite) o busca lo que quieras.")).font(.fig(14)).foregroundColor(.sub)
            Button { nav.showImport = true } label: {
                Text(tr("Importar de Spotify")).font(.fig(15, .bold)).foregroundColor(.black).padding(.horizontal, 20).padding(.vertical, 12).background(Capsule().fill(Color.accentGreen))
            }
            .buttonStyle(Bounce())
        }
        .padding(18).frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Color.panel))
        .padding(.horizontal, 16).padding(.top, 18)
    }
}

struct Tile<C: View>: View {
    let title: String
    @ViewBuilder let cover: () -> C
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            HStack(spacing: 10) {
                cover().frame(width: 56, height: 56)
                Text(title).font(.fig(13, .bold)).foregroundColor(.white).lineLimit(2).multilineTextAlignment(.leading)
                Spacer(minLength: 4)
            }
            .frame(height: 56)
            .background(Color.white.opacity(0.1))
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
        }
        .buttonStyle(Bounce())
    }
}

struct Shelf<C: View>: View {
    @ViewBuilder let content: () -> C
    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(alignment: .top, spacing: 14) { content() }.padding(.horizontal, 16)
        }
    }
}

struct Card<C: View>: View {
    let title: String
    let subtitle: String
    @ViewBuilder let cover: () -> C
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 4) {
                cover().frame(width: 148, height: 148).shadow(color: .black.opacity(0.35), radius: 8, y: 4)
                Text(title).font(.fig(14, .bold)).foregroundColor(.white).lineLimit(1).padding(.top, 5)
                Text(subtitle).font(.fig(12)).foregroundColor(.sub).lineLimit(2).multilineTextAlignment(.leading)
            }
            .frame(width: 148, alignment: .topLeading)
        }
        .buttonStyle(Bounce())
    }
}

struct MixCover: View {
    let mix: Mix
    var body: some View {
        Cover(url: mix.songs.first?.thumb, corner: 0)
            .overlay(LinearGradient(colors: [.clear, .black.opacity(0.75)], startPoint: .center, endPoint: .bottom))
            .overlay(alignment: .bottomLeading) {
                VStack(alignment: .leading, spacing: 8) {
                    Text(mix.label).font(.fig(20, .black)).foregroundColor(.white).padding(.horizontal, 10)
                    mix.color.frame(height: 6)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
    }
}

struct ArtistCard: View {
    let artist: Artist
    @EnvironmentObject var nav: Nav
    var body: some View {
        Button { nav.open(.artist(artist.id, artist.name)) } label: {
            VStack(spacing: 8) {
                Cover(url: artist.thumb, corner: 70).frame(width: 130, height: 130).clipShape(Circle())
                Text(artist.name).font(.fig(14, .bold)).foregroundColor(.white).lineLimit(1)
            }
            .frame(width: 130)
        }
        .buttonStyle(Bounce())
    }
}

// MARK: - Fila de canción y menú

struct SongRow: View {
    let song: Song
    var number: Int?
    var playlist: Int64?
    let play: () -> Void
    @EnvironmentObject var nav: Nav
    @ObservedObject private var player = Player.shared
    @ObservedObject private var downloads = Downloads.shared

    private var isCurrent: Bool { player.current?.id == song.id }

    var body: some View {
        HStack(spacing: 12) {
            if let number { Text("\(number)").font(.fig(14)).foregroundColor(.sub).frame(width: 26) }
            Cover(url: song.thumb, corner: 6).frame(width: 50, height: 50)
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    if isCurrent { PlayingMark(on: player.isPlaying) }
                    Text(song.title).font(.fig(16)).foregroundColor(isCurrent ? .accentGreen : .white).lineLimit(1)
                }
                HStack(spacing: 5) {
                    if downloads.has(song.id) { Image(systemName: "arrow.down.circle.fill").font(.system(size: 12)).foregroundColor(.accentGreen) }
                    if let p = downloads.progress[song.id] { ProgressView(value: p).frame(width: 34).tint(.accentGreen) }
                    Text(song.artist).font(.fig(13)).foregroundColor(.sub).lineLimit(1)
                }
            }
            Spacer(minLength: 4)
            Button { nav.menuSong = .init(song: song, playlist: playlist) } label: {
                Image(systemName: "ellipsis").rotationEffect(.degrees(90)).foregroundColor(.sub).frame(width: 36, height: 44).contentShape(Rectangle())
            }
            .buttonStyle(.plain).accessibilityLabel(tr("Más opciones"))
        }
        .padding(.leading, 16).padding(.trailing, 6).padding(.vertical, 5)
        .contentShape(Rectangle())
        .onTapGesture(perform: play)
        .contextMenu { SongActions(song: song) }
    }
}

/// Señala la canción que suena.
struct PlayingMark: View {
    let on: Bool
    var body: some View { Image(systemName: on ? "speaker.wave.2.fill" : "speaker.fill").font(.system(size: 11, weight: .bold)).foregroundColor(.accentGreen) }
}

struct SongActions: View {
    let song: Song
    var body: some View {
        Button { Player.shared.playNext(song) } label: { Label(tr("Reproducir a continuación"), systemImage: "text.insert") }
        Button { Player.shared.addToQueue(song) } label: { Label(tr("Añadir a la cola"), systemImage: "text.append") }
        Button { Library.shared.toggleLike(song) } label: { Label(Library.shared.isLiked(song.id) ? tr("Quitar de me gusta") : tr("Me gusta"), systemImage: "heart") }
        Button { Nav.shared.addTo = [song] } label: { Label(tr("Añadir a playlist"), systemImage: "plus") }
        Button { Player.shared.startRadio(song) } label: { Label(tr("Radio de la canción"), systemImage: "dot.radiowaves.left.and.right") }
    }
}

struct SongMenu: View {
    let item: Nav.MenuSong
    @EnvironmentObject var nav: Nav
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var lib = Library.shared
    @ObservedObject private var downloads = Downloads.shared
    @ObservedObject private var pc = PcLink.shared
    private var s: Song { item.song }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                HStack(spacing: 14) {
                    Cover(url: s.thumb).frame(width: 58, height: 58)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(s.title).font(.fig(17, .bold)).foregroundColor(.white).lineLimit(2)
                        Text(s.artist).font(.fig(14)).foregroundColor(.sub).lineLimit(1)
                    }
                    Spacer()
                }
                .padding(16)
                row(lib.isLiked(s.id) ? "heart.fill" : "heart", lib.isLiked(s.id) ? tr("Quitar de Tus me gusta") : tr("Añadir a Tus me gusta"), lib.isLiked(s.id) ? .accentGreen : .white) { lib.toggleLike(s) }
                row("plus.circle", tr("Añadir a playlist")) { after { nav.addTo = [s] } }
                row("text.insert", tr("Reproducir a continuación")) { Player.shared.playNext(s) }
                row("text.append", tr("Añadir a la cola")) { Player.shared.addToQueue(s) }
                row(downloads.has(s.id) ? "arrow.down.circle.fill" : "arrow.down.circle", downloads.has(s.id) ? tr("Quitar descarga") : tr("Descargar"), downloads.has(s.id) ? .accentGreen : .white) {
                    downloads.has(s.id) ? downloads.remove([s]) : downloads.download([s])
                }
                if Jam.shared.room != nil { row("person.3", tr("Añadir al Jam"), .accentGreen) { Jam.shared.add(s); Toast.shared.show(tr("Añadida al Jam")) } }
                row("dot.radiowaves.left.and.right", tr("Ir a la radio de la canción")) { Player.shared.startRadio(s) }
                let who = splitArtists(s.artist)
                ForEach(who.prefix(5), id: \.self) { a in row("person", who.count == 1 ? tr("Ir al artista") : tr("Ir a ") + a) { after { nav.openArtist(a) } } }
                if pc.linked {
                    row("laptopcomputer", tr("Escuchar en el PC")) { Task { Toast.shared.show(await pc.playOnPc([s], at: 0, source: s.title) ? tr("Sonando en el PC") : tr("No llego al PC")) } }
                }
                row("square.and.arrow.up", tr("Compartir")) { after { Task { await ShareCard.share(s) } } }
                row("alarm", tr("Despertarme con esta canción")) { after { Alarms.shared.draft = .init(source: s.title, songs: [s]) } }
                row("hand.thumbsdown", tr("No me interesa esta canción")) { Hidden.shared.hide(s); Toast.shared.show(tr("Vale, no te la recomendaremos")) }
                row("person.crop.circle.badge.xmark", tr("No me interesa ") + s.primaryArtist) { Hidden.shared.hide(artist: s.primaryArtist); Toast.shared.show(tr("Vale, no te recomendaremos a ") + s.primaryArtist) }
                if let p = item.playlist { row("minus.circle", tr("Quitar de esta playlist"), Color(hex: 0xE35A5A)) { lib.remove(s.id, from: p) } }
            }
            .padding(.top, 10)
        }
        .background(Color.panel.ignoresSafeArea())
        .presentationDetents([.medium, .large])
    }

    private func after(_ f: @escaping () -> Void) { DispatchQueue.main.asyncAfter(deadline: .now() + 0.45, execute: f) }

    private func row(_ icon: String, _ text: String, _ color: Color = .white, _ action: @escaping () -> Void) -> some View {
        Button { action(); dismiss() } label: {
            HStack(spacing: 16) { Image(systemName: icon).foregroundColor(color).frame(width: 26); Text(text).font(.fig(16)).foregroundColor(.white); Spacer() }
                .padding(.horizontal, 20).padding(.vertical, 13).contentShape(Rectangle())
        }
        .buttonStyle(Bounce(scale: 0.98))
    }
}

struct AddToPlaylist: View {
    let songs: [Song]
    @ObservedObject private var lib = Library.shared
    @Environment(\.dismiss) private var dismiss
    @State private var creating = false
    @State private var name = ""

    var body: some View {
        NavigationStack {
            List {
                Button { creating = true } label: { Label(tr("Nueva playlist"), systemImage: "plus").font(.fig(16, .bold)).foregroundColor(.accentGreen) }.listRowBackground(Color.clear)
                ForEach(lib.playlists) { p in
                    Button {
                        lib.add(songs, to: p.id)
                        Toast.shared.show(tr("Añadida a «{0}»", p.name))
                        dismiss()
                    } label: {
                        HStack(spacing: 12) {
                            PlaylistCover(songs: p.songs).frame(width: 48, height: 48)
                            VStack(alignment: .leading) { Text(p.name).font(.fig(16)).foregroundColor(.white); Text(songsLabel(p.songs.count)).font(.fig(13)).foregroundColor(.sub) }
                        }
                    }
                    .listRowBackground(Color.clear)
                }
            }
            .listStyle(.plain).scrollContentBackground(.hidden).background(Color.panel.ignoresSafeArea())
            .navigationTitle(tr("Añadir a playlist")).navigationBarTitleDisplayMode(.inline)
            .alert(tr("Nueva playlist"), isPresented: $creating) {
                TextField(tr("Nombre"), text: $name)
                Button(tr("Cancelar"), role: .cancel) {}
                Button(tr("Crear")) {
                    let n = name.trimmingCharacters(in: .whitespaces)
                    lib.create(n.isEmpty ? tr("Mi playlist") : n, songs: songs)
                    dismiss()
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

// MARK: - Listas

enum CoverKind { case mosaic, liked, downloads, history, song(Song?), url(String?) }

struct CollectionView: View {
    let title: String
    var subtitle: String
    let songs: [Song]
    var cover: CoverKind
    var tint: Color?
    var playlist: Int64?
    var numbered = false
    @EnvironmentObject var nav: Nav
    @ObservedObject private var player = Player.shared
    @ObservedObject private var downloads = Downloads.shared
    @ObservedObject private var pc = PcLink.shared
    @ObservedObject private var lib = Library.shared
    @State private var color: Color = .elevated
    @State private var filter = ""
    @State private var renaming = false
    @State private var confirm = false
    @State private var editing = false
    @State private var newName = ""
    @State private var sharing = false
    @State private var merging = false
    @Environment(\.dismiss) private var dismiss

    private var share: AccountSync.ShareInfo? { playlist.flatMap { AccountSync.shared.shareInfo($0) } }

    private var shown: [Song] {
        let f = filter.trimmingCharacters(in: .whitespaces)
        return f.isEmpty ? songs : songs.filter { $0.title.localizedCaseInsensitiveContains(f) || $0.artist.localizedCaseInsensitiveContains(f) }
    }
    private var coverUrl: String? {
        switch cover {
        case .song(let s): return s?.thumb
        case .url(let u): return u
        default: return songs.first?.thumb
        }
    }

    var body: some View {
        List {
            header.listRowInsets(EdgeInsets()).listRowBackground(Color.clear).listRowSeparator(.hidden)
            if songs.count > 8 {
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass").foregroundColor(.sub)
                    TextField(tr("Buscar en la lista"), text: $filter).font(.fig(15)).foregroundColor(.white).autocorrectionDisabled()
                }
                .padding(.horizontal, 12).padding(.vertical, 9).background(RoundedRectangle(cornerRadius: 10).fill(Color.white.opacity(0.1)))
                .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 8, trailing: 16)).listRowBackground(Color.clear).listRowSeparator(.hidden)
            }
            ForEach(Array(shown.enumerated()), id: \.element.id) { i, s in
                SongRow(song: s, number: numbered ? i + 1 : nil, playlist: playlist) { player.play(shown, at: i, source: title) }
                    .listRowInsets(EdgeInsets()).listRowBackground(Color.clear).listRowSeparator(.hidden)
                    .swipeActions(edge: .leading) { Button { player.addToQueue(s) } label: { Image(systemName: "text.append") }.tint(.accentGreen) }
                    .swipeActions(edge: .trailing) {
                        if let p = playlist { Button(role: .destructive) { lib.remove(s.id, from: p) } label: { Image(systemName: "minus.circle") } }
                    }
            }
            .onMove(perform: mover)
            if songs.isEmpty {
                Text(tr("Aún no hay canciones aquí.")).font(.fig(15)).foregroundColor(.sub).frame(maxWidth: .infinity).padding(.top, 30).listRowBackground(Color.clear).listRowSeparator(.hidden)
            }
            BottomSpace().listRowBackground(Color.clear).listRowSeparator(.hidden)
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .environment(\.editMode, .constant(editing ? .active : .inactive))
        .background(LinearGradient(colors: [(tint ?? color), .appBg], startPoint: .top, endPoint: .center).ignoresSafeArea())
        .navigationBarTitleDisplayMode(.inline)
        .task(id: coverUrl) {
            if case .liked = cover { color = Color(hex: 0x5038A0); return }
            if case .downloads = cover { color = Color(hex: 0x0F7A3F); return }
            if let u = coverUrl, let c = await ImageStore.shared.color(u) { withAnimation { color = c } }
        }
        .alert(tr("Cambiar nombre"), isPresented: $renaming) {
            TextField(tr("Nombre"), text: $newName)
            Button(tr("Cancelar"), role: .cancel) {}
            Button(tr("Guardar")) { if let p = playlist { lib.rename(p, newName.trimmingCharacters(in: .whitespaces)) } }
        }
        .alert(share?.own == false ? tr("¿Salir de «{0}»?", title) : tr("¿Borrar «{0}»?", title), isPresented: $confirm) {
            Button(tr("Cancelar"), role: .cancel) {}
            Button(share?.own == false ? tr("Salir") : tr("Borrar"), role: .destructive) {
                dismiss()
                if let p = playlist { lib.delete(p) }
            }
        } message: {
            if let s = share { Text(s.own ? tr("Dejará de estar compartida. Quien ya la tenga se queda una copia.") : tr("Se quita de tu biblioteca. Los demás la siguen teniendo.")) }
        }
        .sheet(isPresented: $sharing) {
            SharePlaylistSheet(name: title, songs: songs, playlist: playlist).preferredColorScheme(.dark)
        }
        .sheet(isPresented: $merging) { if let p = playlist { MergePlaylist(into: p).preferredColorScheme(.dark) } }
        .onAppear { if Demo.screen == "share", playlist != nil { DispatchQueue.main.asyncAfter(deadline: .now() + 3) { sharing = true } } }
    }

    private var mover: ((IndexSet, Int) -> Void)? {
        guard let p = playlist, filter.isEmpty else { return nil }
        return { f, t in Library.shared.move(in: p, from: f, to: t) }
    }

    private var allDownloaded: Bool { !songs.isEmpty && songs.allSatisfy { downloads.has($0.id) } }

    @ViewBuilder private var art: some View {
        switch cover {
        case .mosaic: PlaylistCover(songs: songs, corner: 12)
        case .liked: IconCover(icon: "heart.fill", colors: [Color(hex: 0x450AF5), Color(hex: 0x8E8EE5)], corner: 12)
        case .downloads: IconCover(icon: "arrow.down.circle.fill", colors: [Color(hex: 0x0F7A3F), .accentGreen], corner: 12)
        case .history: IconCover(icon: "clock.arrow.circlepath", colors: [Color(hex: 0x1E3264), Color(hex: 0x477D95)], corner: 12)
        case .song(let s): Cover(url: s?.thumb, corner: 12)
        case .url(let u): Cover(url: u, corner: 12)
        }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 10) {
            art.frame(width: 210, height: 210).shadow(color: .black.opacity(0.5), radius: 18, y: 8).frame(maxWidth: .infinity).padding(.bottom, 8)
            Text(title).font(.fig(27, .black)).foregroundColor(.white)
            Text([subtitle, songsLabel(songs.count)].filter { !$0.isEmpty }.joined(separator: " · ")).font(.fig(13)).foregroundColor(.white.opacity(0.75))
            HStack(spacing: 18) {
                if !songs.isEmpty {
                    iconButton(allDownloaded ? "arrow.down.circle.fill" : "arrow.down.circle", allDownloaded ? .accentGreen : .sub, tr("Descargar")) { allDownloaded ? downloads.remove(songs) : downloads.download(songs) }
                    if pc.linked {
                        iconButton("laptopcomputer", pc.online ? .accentGreen : .sub, tr("Escuchar en el PC")) { Task { Toast.shared.show(await pc.playOnPc(songs, at: 0, source: title) ? tr("«{0}» suena en el PC", title) : tr("No llego al PC")) } }
                    }
                    iconButton("square.and.arrow.up", .sub, tr("Compartir")) { sharing = true }
                }
                Menu {
                    if !songs.isEmpty {
                        Button { nav.addTo = songs } label: { Label(tr("Guardar en otra playlist"), systemImage: "plus") }
                        if playlist == nil { Button { lib.create(title, songs: songs); Toast.shared.show(tr("Guardada en tu biblioteca")) } label: { Label(tr("Guardar como playlist"), systemImage: "square.and.arrow.down") } }
                    }
                    if !songs.isEmpty { Button { Alarms.shared.draft = .init(source: title, songs: songs) } label: { Label(tr("Despertarme con esta lista"), systemImage: "alarm") } }
                    if playlist != nil {
                        Button { merging = true } label: { Label(tr("Añadir canciones de otra playlist"), systemImage: "text.badge.plus") }
                        Button { editing.toggle() } label: { Label(editing ? tr("Terminar de ordenar") : tr("Cambiar el orden"), systemImage: "arrow.up.arrow.down") }
                        Button { newName = title; renaming = true } label: { Label(tr("Cambiar nombre"), systemImage: "pencil") }
                        Button(role: .destructive) { confirm = true } label: { Label(share?.own == false ? tr("Salir de la playlist") : tr("Borrar playlist"), systemImage: share?.own == false ? "rectangle.portrait.and.arrow.right" : "trash") }
                    }
                } label: { Image(systemName: "ellipsis").font(.system(size: 21)).foregroundColor(.sub).frame(width: 30, height: 30) }
                Spacer()
                if editing {
                    Button(tr("Listo")) { editing = false }.font(.fig(15, .bold)).buttonStyle(.plain).foregroundColor(.accentGreen)
                }
                iconButton("shuffle", .white, tr("Aleatorio")) { if !songs.isEmpty { player.play(songs, at: Int.random(in: 0..<songs.count), source: title, shuffled: true) } }
                Button {
                    if player.source == title && player.current != nil { player.toggle() } else if !songs.isEmpty { player.play(songs, source: title) }
                } label: {
                    Image(systemName: player.source == title && player.isPlaying ? "pause.fill" : "play.fill").font(.system(size: 22)).foregroundColor(.black).frame(width: 54, height: 54).background(Circle().fill(Color.accentGreen))
                }
                .buttonStyle(Bounce(scale: 0.9)).accessibilityLabel(tr("Reproducir"))
            }
        }
        .padding(.horizontal, 16).padding(.bottom, 10)
    }

    private func iconButton(_ n: String, _ c: Color, _ label: String, _ a: @escaping () -> Void) -> some View {
        Button(action: a) { Image(systemName: n).font(.system(size: 23)).foregroundColor(c) }.buttonStyle(Bounce(scale: 0.85)).accessibilityLabel(label)
    }
}

/// Trae a esta playlist las canciones de otra (sin repetir las que ya están).
struct MergePlaylist: View {
    let into: Int64
    @ObservedObject private var lib = Library.shared
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                if !lib.liked.isEmpty { item(tr("Tus me gusta"), lib.liked) { IconCover(icon: "heart.fill", colors: [Color(hex: 0x450AF5), Color(hex: 0x8E8EE5)]) } }
                ForEach(lib.playlists.filter { $0.id != into && !$0.songs.isEmpty }) { p in item(p.name, p.songs) { PlaylistCover(songs: p.songs) } }
            }
            .listStyle(.plain).scrollContentBackground(.hidden).background(Color.panel.ignoresSafeArea())
            .navigationTitle(tr("Añadir canciones de…")).navigationBarTitleDisplayMode(.inline)
        }
        .presentationDetents([.medium, .large])
    }

    private func item<C: View>(_ name: String, _ songs: [Song], @ViewBuilder cover: () -> C) -> some View {
        let c = cover()
        return Button {
            let have = Set(lib.playlist(into)?.songs.map(\.id) ?? []), new = songs.filter { !have.contains($0.id) }
            if !new.isEmpty { lib.add(new, to: into) }
            Toast.shared.show(new.isEmpty ? tr("Ya estaban todas") : tr("Añadidas ") + songsLabel(new.count))
            dismiss()
        } label: {
            HStack(spacing: 12) {
                c.frame(width: 48, height: 48)
                VStack(alignment: .leading) { Text(name).font(.fig(16)).foregroundColor(.white); Text(songsLabel(songs.count)).font(.fig(13)).foregroundColor(.sub) }
            }
        }
        .listRowBackground(Color.clear)
    }
}

struct PlaylistScreen: View {
    let id: Int64
    @ObservedObject private var lib = Library.shared
    @ObservedObject private var sync = AccountSync.shared
    var body: some View {
        if let p = lib.playlist(id) {
            CollectionView(title: p.name, subtitle: sync.shareInfo(id)?.label ?? "Playlist", songs: p.songs, cover: .mosaic, playlist: id)
                .onAppear { sync.refreshShared(id) }
                .refreshable { _ = await Task { await sync.sync(full: false) }.value }
        } else { Color.appBg }
    }
}

struct LikedScreen: View {
    @ObservedObject private var lib = Library.shared
    var body: some View { CollectionView(title: tr("Tus me gusta"), subtitle: "Playlist", songs: lib.liked, cover: .liked) }
}

struct DownloadsScreen: View {
    @ObservedObject private var d = Downloads.shared
    var body: some View { CollectionView(title: tr("Descargas"), subtitle: tr("Sin conexión · en Archivos → AgommMusic"), songs: d.songs, cover: .downloads) }
}

struct HistoryScreen: View {
    @ObservedObject private var lib = Library.shared
    var body: some View { CollectionView(title: tr("Escuchado recientemente"), subtitle: tr("Historial"), songs: lib.history, cover: .history) }
}

struct AlbumScreen: View {
    let release: Release
    @State private var songs: [Song] = []
    @State private var loading = true
    var body: some View {
        ZStack {
            CollectionView(title: release.title, subtitle: [release.isSingle ? tr("Sencillo") : tr("Álbum"), release.year.map(String.init) ?? "", release.artist].filter { !$0.isEmpty }.joined(separator: " · "),
                           songs: songs, cover: .url(release.thumb), numbered: true)
            if loading { ProgressView().controlSize(.large) }
        }
        .task {
            songs = await YTMusic.album(release.id)
            loading = false
        }
    }
}

struct ArtistScreen: View {
    let id: String
    let name: String
    @EnvironmentObject var nav: Nav
    @ObservedObject private var lib = Library.shared
    @ObservedObject private var player = Player.shared
    @State private var page: YTMusic.ArtistPage?
    @State private var loading = true
    @State private var all = false
    @State private var gathering = false

    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 0) {
                ZStack(alignment: .bottomLeading) {
                    Cover(url: page?.image, corner: 0).frame(height: 340).frame(maxWidth: .infinity).clipped()
                    LinearGradient(colors: [.clear, .appBg], startPoint: .center, endPoint: .bottom)
                    Text(page?.name.isEmpty == false ? page!.name : name).font(.fig(42, .black)).foregroundColor(.white).lineLimit(2).minimumScaleFactor(0.6).padding(16)
                }
                .frame(height: 340)
                HStack(spacing: 16) {
                    let on = lib.isFollowing(id)
                    Button {
                        lib.follow(Artist(id: id, name: page?.name ?? name, thumb: page?.image), !on)
                    } label: {
                        Text(on ? tr("Siguiendo") : tr("Seguir")).font(.fig(14, .bold)).foregroundColor(.white).padding(.horizontal, 18).padding(.vertical, 8).overlay(Capsule().stroke(on ? Color.accentGreen : Color.white.opacity(0.5)))
                    }
                    .buttonStyle(Bounce())
                    Spacer()
                    Button { if let s = page?.top.first { player.startRadio(s) } } label: { Image(systemName: "dot.radiowaves.left.and.right").font(.system(size: 23)).foregroundColor(.white) }.buttonStyle(Bounce()).accessibilityLabel("Radio")
                    Button { if let t = page?.top, !t.isEmpty { player.play(t, source: name) } } label: {
                        Image(systemName: "play.fill").font(.system(size: 22)).foregroundColor(.black).frame(width: 54, height: 54).background(Circle().fill(Color.accentGreen))
                    }
                    .buttonStyle(Bounce(scale: 0.9)).accessibilityLabel(tr("Reproducir"))
                }
                .padding(.horizontal, 16)
                if loading { ProgressView().frame(maxWidth: .infinity).padding(40) } else if page == nil { Text(tr("No se ha podido cargar este artista.")).font(.fig(15)).foregroundColor(.sub).padding(16) }
                if let p = page {
                    if !p.top.isEmpty {
                        SectionTitle(tr("Populares"))
                        ForEach(Array(p.top.prefix(all ? 20 : 5).enumerated()), id: \.element.id) { i, s in
                            SongRow(song: s, number: i + 1) { player.play(p.top, at: i, source: p.name) }
                        }
                        if p.top.count > 5 { Button(all ? tr("Ver menos") : tr("Ver más")) { withAnimation { all.toggle() } }.font(.fig(14, .bold)).foregroundColor(.sub).padding(16) }
                    }
                    if !p.albums.isEmpty || !p.singles.isEmpty {
                        Button {
                            guard !gathering else { return }
                            gathering = true
                            Task {
                                let l = await YTMusic.allSongs(p)
                                gathering = false
                                if l.isEmpty { Toast.shared.show(tr("No se han podido cargar")) } else { nav.open(.songs(p.name, l)) }
                            }
                        } label: {
                            HStack(spacing: 12) {
                                if gathering { ProgressView().tint(.white) } else { Image(systemName: "music.note.list").foregroundColor(.accentGreen) }
                                Text(gathering ? tr("Reuniendo sus canciones…") : tr("Todas las canciones")).font(.fig(16, .bold)).foregroundColor(.white)
                                Spacer()
                                Image(systemName: "chevron.right").foregroundColor(.sub)
                            }
                            .padding(16).background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color.panel))
                        }
                        .buttonStyle(Bounce(scale: 0.98)).padding(.horizontal, 16).padding(.top, 12)
                    }
                    releases(tr("Álbumes"), p.albums)
                    releases(tr("Sencillos y EP"), p.singles)
                    if !p.similar.isEmpty {
                        SectionTitle(tr("También te puede gustar"))
                        Shelf { ForEach(p.similar) { ArtistCard(artist: $0) } }
                    }
                }
                BottomSpace()
            }
        }
        .ignoresSafeArea(edges: .top)
        .background(Color.appBg.ignoresSafeArea())
        .navigationBarTitleDisplayMode(.inline)
        .task {
            page = await YTMusic.artist(id)
            loading = false
        }
    }

    @ViewBuilder private func releases(_ t: String, _ r: [Release]) -> some View {
        if !r.isEmpty {
            SectionTitle(t)
            Shelf { ForEach(r) { a in Card(title: a.title, subtitle: a.year.map(String.init) ?? "") { Cover(url: a.thumb, corner: 10) } action: { nav.open(.album(a)) } } }
        }
    }
}

// MARK: - Buscar

struct SearchView: View {
    @EnvironmentObject var nav: Nav
    @ObservedObject private var lib = Library.shared
    @ObservedObject private var player = Player.shared
    @State private var text = ""
    @State private var songs: [Song] = []
    @State private var artists: [Artist] = []
    @State private var albums: [Release] = []
    @State private var sugg: [String] = []
    @State private var searching = false
    @State private var shownFor = ""
    @FocusState private var focus: Bool

    private let moods: [(String, UInt32, String)] = [
        (tr("Éxitos de hoy"), 0xE8115B, "exitos hoy"), ("Reggaeton", 0xC0168C, "reggaeton"), ("Pop", 0x148A08, "pop"), (tr("Rock clásico"), 0xBA5D07, "rock clasico"),
        ("Chill", 0x477D95, "chill"), (tr("Para entrenar"), 0x1E3264, "musica para entrenar"), (tr("Electrónica"), 0x7358FF, "electronica"), (tr("Años 80"), 0xD84000, "80s hits"),
        ("Trap", 0x8D67AB, "trap español"), ("Flamenco", 0xB06A10, "flamenco"), (tr("Fiesta"), 0xE1142C, "fiesta"), ("Indie", 0x27856A, "indie español")
    ]

    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 10) { Avatar(); Text(tr("Buscar")).font(.fig(26, .black)).foregroundColor(.white); Spacer() }.padding(.horizontal, 16).padding(.top, 8)
                HStack(spacing: 10) {
                    Image(systemName: "magnifyingglass").foregroundColor(.black)
                    TextField("", text: $text, prompt: Text(tr("¿Qué quieres escuchar?")).foregroundColor(.black.opacity(0.6)))
                        .font(.fig(16, .medium)).foregroundColor(.black).tint(.black).focused($focus).submitLabel(.search).autocorrectionDisabled().textInputAutocapitalization(.never)
                        .onSubmit { run(text) }
                    if !text.isEmpty { Button { text = ""; clear() } label: { Image(systemName: "xmark").foregroundColor(.black).frame(width: 30, height: 30) }.accessibilityLabel(tr("Borrar")) }
                }
                .padding(.horizontal, 14).frame(height: 50).background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Color.white)).padding(16)

                if text.isEmpty { empty } else if shownFor != text { suggestions } else if searching { ProgressView().frame(maxWidth: .infinity).padding(40) } else { results }
                BottomSpace()
            }
        }
        .background(Color.appBg.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .scrollDismissesKeyboard(.immediately)
        .task(id: text) {
            guard !text.isEmpty, text != shownFor else { return }
            try? await Task.sleep(nanoseconds: 250_000_000)
            if Task.isCancelled { return }
            sugg = await YTMusic.suggestions(text)
        }
    }

    private func clear() {
        songs = []
        artists = []
        albums = []
        sugg = []
        shownFor = ""
    }

    private func run(_ q: String) {
        let t = q.trimmingCharacters(in: .whitespaces)
        guard !t.isEmpty else { return }
        if let c = Blend.code(in: t) { nav.openBlend(c); return }
        if SpotifyImporter.isLink(t) || SharedPlaylist.parse(t) != nil {
            nav.importText = t
            nav.showImport = true
            return
        }
        focus = false
        text = t
        shownFor = t
        searching = true
        lib.remember(t)
        Task {
            async let a = YTMusic.searchArtists(t)
            async let b = YTMusic.searchSongs(t)
            async let c = YTMusic.searchAlbums(t)
            let (x, y, z) = await (a, b, c)
            guard shownFor == t else { return }
            artists = x
            songs = y.map(\.song)
            albums = z
            searching = false
        }
    }

    @ViewBuilder private var empty: some View {
        if !lib.searches.isEmpty {
            SectionTitle(tr("Búsquedas recientes"))
            ForEach(lib.searches, id: \.self) { q in
                HStack {
                    Image(systemName: "clock").foregroundColor(.sub)
                    Text(q).font(.fig(16)).foregroundColor(.white)
                    Spacer()
                    Button { lib.forget(q) } label: { Image(systemName: "xmark").font(.system(size: 13)).foregroundColor(.sub).frame(width: 40, height: 40) }.accessibilityLabel(tr("Quitar"))
                }
                .padding(.leading, 16).padding(.trailing, 6).contentShape(Rectangle()).onTapGesture { run(q) }
            }
        }
        SectionTitle(tr("Explorar todo"))
        LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
            ForEach(moods, id: \.0) { m in
                Button { run(m.2) } label: {
                    Text(m.0).font(.fig(17, .heavy)).foregroundColor(.white).frame(maxWidth: .infinity, minHeight: 92, alignment: .topLeading).padding(12)
                        .background(LinearGradient(colors: [Color(hex: m.1), Color(hex: m.1).opacity(0.6)], startPoint: .topLeading, endPoint: .bottomTrailing))
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .buttonStyle(Bounce())
            }
        }
        .padding(.horizontal, 16)
    }

    private var suggestions: some View {
        ForEach([text] + sugg.filter { $0.lowercased() != text.lowercased() }, id: \.self) { q in
            HStack(spacing: 14) { Image(systemName: "magnifyingglass").foregroundColor(.sub); Text(q).font(.fig(16)).foregroundColor(.white); Spacer() }
                .padding(.horizontal, 16).padding(.vertical, 12).contentShape(Rectangle()).onTapGesture { run(q) }
        }
    }

    @ViewBuilder private var results: some View {
        if let a = artists.first {
            SectionTitle(tr("Resultado principal"))
            Button { nav.open(.artist(a.id, a.name)) } label: {
                HStack(spacing: 16) {
                    Cover(url: a.thumb, corner: 50).frame(width: 88, height: 88).clipShape(Circle())
                    VStack(alignment: .leading, spacing: 5) {
                        Text(a.name).font(.fig(22, .black)).foregroundColor(.white).lineLimit(1)
                        Text(a.subtitle.isEmpty ? tr("Artista") : a.subtitle).font(.fig(13)).foregroundColor(.sub).lineLimit(1)
                    }
                    Spacer()
                }
                .padding(16).background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Color.panel)).padding(.horizontal, 16)
            }
            .buttonStyle(Bounce())
        }
        if !songs.isEmpty {
            SectionTitle(tr("Canciones"))
            ForEach(Array(songs.enumerated()), id: \.element.id) { i, s in SongRow(song: s) { player.play([s], source: tr("Búsqueda")) /* luego siguen canciones del mismo artista y estilo */ } }
        }
        if artists.count > 1 {
            SectionTitle(tr("Artistas"))
            Shelf { ForEach(artists.dropFirst()) { ArtistCard(artist: $0) } }
        }
        if !albums.isEmpty {
            SectionTitle(tr("Álbumes"))
            Shelf { ForEach(albums) { a in Card(title: a.title, subtitle: [a.year.map(String.init) ?? "", a.artist].filter { !$0.isEmpty }.joined(separator: " · ")) { Cover(url: a.thumb, corner: 10) } action: { nav.open(.album(a)) } } }
        }
        if songs.isEmpty && artists.isEmpty { Text(tr("No hay resultados. Comprueba la conexión.")).font(.fig(15)).foregroundColor(.sub).padding(16) }
    }
}

// MARK: - Biblioteca

struct LibraryView: View {
    @EnvironmentObject var nav: Nav
    @ObservedObject private var lib = Library.shared
    @ObservedObject private var downloads = Downloads.shared
    @ObservedObject private var sync = AccountSync.shared
    @State private var tab = 0
    @State private var creating = false
    @State private var name = ""

    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 10) {
                    Avatar()
                    Text(tr("Tu biblioteca")).font(.fig(26, .black)).foregroundColor(.white)
                    Spacer()
                    Menu {
                        Button { name = ""; creating = true } label: { Label(tr("Nueva playlist"), systemImage: "plus") }
                        Button { nav.importText = ""; nav.showImport = true } label: { Label(tr("Importar o abrir un enlace"), systemImage: "square.and.arrow.down") }
                    } label: { Image(systemName: "plus").font(.system(size: 22)).foregroundColor(.white).frame(width: 40, height: 40) }
                }
                .padding(.horizontal, 16).padding(.top, 8)
                HStack(spacing: 8) { Chip(text: "Playlists", on: tab == 0) { tab = 0 }; Chip(text: tr("Artistas"), on: tab == 1) { tab = 1 } }.padding(16)
                if tab == 0 {
                    row(tr("Tus me gusta"), tr("Playlist · ") + songsLabel(lib.liked.count), .liked) { IconCover(icon: "heart.fill", colors: [Color(hex: 0x450AF5), Color(hex: 0x8E8EE5)]) }
                    row(tr("Descargas"), tr("Sin conexión · ") + songsLabel(downloads.songs.count), .downloads) { IconCover(icon: "arrow.down.circle.fill", colors: [Color(hex: 0x0F7A3F), .accentGreen]) }
                    row(tr("Escuchado recientemente"), tr("Historial"), .history) { IconCover(icon: "clock.arrow.circlepath", colors: [Color(hex: 0x1E3264), Color(hex: 0x477D95)]) }
                    ForEach(lib.playlists) { p in row(p.name, (sync.shareInfo(p.id)?.label ?? "Playlist") + " · " + songsLabel(p.songs.count), .playlist(p.id)) { PlaylistCover(songs: p.songs) } }
                } else {
                    if lib.followed.isEmpty { Text(tr("Sigue artistas desde su página y aparecerán aquí.")).font(.fig(15)).foregroundColor(.sub).padding(16) }
                    ForEach(lib.followed) { a in row(a.name, tr("Artista"), .artist(a.id, a.name)) { Cover(url: a.thumb, corner: 32).clipShape(Circle()) } }
                }
                BottomSpace()
            }
        }
        .background(Color.appBg.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .alert(tr("Nueva playlist"), isPresented: $creating) {
            TextField(tr("Nombre"), text: $name)
            Button(tr("Cancelar"), role: .cancel) {}
            Button(tr("Crear")) {
                let n = name.trimmingCharacters(in: .whitespaces)
                let id = lib.create(n.isEmpty ? tr("Mi playlist") : n)
                nav.open(.playlist(id))
            }
        }
    }

    private func row<C: View>(_ title: String, _ sub: String, _ r: Route, @ViewBuilder cover: () -> C) -> some View {
        let c = cover()
        return Button { nav.open(r) } label: {
            HStack(spacing: 14) {
                c.frame(width: 64, height: 64)
                VStack(alignment: .leading, spacing: 4) {
                    Text(title).font(.fig(16, .medium)).foregroundColor(.white).lineLimit(1)
                    Text(sub).font(.fig(13)).foregroundColor(.sub).lineLimit(1)
                }
                Spacer()
            }
            .padding(.horizontal, 16).padding(.vertical, 6).contentShape(Rectangle())
        }
        .buttonStyle(Bounce(scale: 0.97))
    }
}

// MARK: - Resumen

/// En diciembre y enero, tu año también en Inicio. Se cuenta aparte para no frenar la pantalla.
private struct HomeYear: View {
    @ObservedObject private var lib = Library.shared
    @State private var recap: YearRecap?
    var body: some View {
        ZStack { if let recap { YearTile(recap: recap) } else { Color.clear.frame(height: 124) } }
            .task(id: lib.plays.count) {
                let all = lib.plays
                recap = await Task.detached(priority: .utility) { YearRecap(all, year: YearRecap.current()) }.value
            }
    }
}

struct StatsScreen: View {
    @ObservedObject private var lib = Library.shared
    @State private var period = 0
    @State private var now: YearRecap?
    @State private var before = 0
    @State private var years: [YearRecap] = []

    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 0) {
                    ForEach(0..<3, id: \.self) { i in
                        Button { period = i } label: {
                            Text([tr("4 semanas"), tr("6 meses"), tr("Siempre")][i]).font(.fig(14, .semibold)).foregroundColor(period == i ? .black : .white)
                                .frame(maxWidth: .infinity).padding(.vertical, 9).background(Capsule().fill(period == i ? Color.white : .clear)).contentShape(Capsule())
                        }
                        .buttonStyle(.plain).accessibilityAddTraits(period == i ? .isSelected : [])
                    }
                }
                .padding(4).background(Capsule().fill(Color.white.opacity(0.08))).padding(.vertical, 14)
                if let r = now {
                    minutes(r)
                    if let y = years.first { YearTile(recap: y).padding(.top, 12) }
                    if years.count > 1 {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 12) { ForEach(years.dropFirst(), id: \.year) { YearTile(recap: $0, big: false) } }.padding(.horizontal, 16)
                        }
                        .padding(.horizontal, -16).padding(.top, 12)
                    }
                    if r.plays == 0 { Text(tr("Pon música y aquí verás tus favoritos.")).font(.fig(15)).foregroundColor(.sub).padding(.vertical, 24) } else { tops(r) }
                }
                BottomSpace()
            }
            .padding(.horizontal, 16)
        }
        .background(Color.appBg.ignoresSafeArea())
        .navigationTitle(tr("Tu resumen")).navigationBarTitleDisplayMode(.inline)
        .task(id: "\(period)-\(lib.plays.count)") { await count() }
    }

    /// Las cuentas, fuera del hilo de la pantalla: pueden ser miles de escuchas.
    private func count() async {
        let all = lib.plays, p = period, t = nowMs()
        let out = await Task.detached(priority: .userInitiated) { () -> (YearRecap, Int, [YearRecap]) in
            let length: Int64 = [28, 182, 0][p] * 86_400_000
            let old = length > 0 && all.contains { $0.at < t - 2 * length }
            let ms = old ? all.reduce(Int64(0)) { $1.at >= t - 2 * length && $1.at < t - length ? $0 + $1.ms : $0 } : 0
            return (YearRecap(length == 0 ? all : all.filter { $0.at >= t - length }, year: nil), Int(ms / 60_000), YearRecap.years(all).map { YearRecap(all, year: $0) })
        }.value
        guard !Task.isCancelled else { return }
        now = out.0; before = out.1; years = out.2
    }

    /// Los minutos, en grande, sobre los colores de tu canción más escuchada.
    private func minutes(_ r: YearRecap) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text([tr("Las últimas 4 semanas"), tr("Los últimos 6 meses"), tr("Desde siempre")][period]).font(.fig(15, .semibold)).foregroundColor(.white)
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Text(num(r.minutes)).font(.fig(68, .black)).tracking(-2).foregroundColor(.white).lineLimit(1).minimumScaleFactor(0.6)
                Text(tr("minutos")).font(.fig(18, .bold)).foregroundColor(.white)
            }
            if before >= 30 {
                let change = (r.minutes - before) * 100 / before
                Text(change >= 0 ? tr("Un {0} % más que en el periodo anterior", change) : tr("Un {0} % menos que en el periodo anterior", -change)).font(.fig(14)).foregroundColor(.white.opacity(0.8))
            }
            YearFacts(recap: r).padding(.top, 16)
        }
        .padding(.horizontal, 22).padding(.vertical, 20).frame(maxWidth: .infinity, alignment: .leading)
        .background(YearGlow(url: r.songs.first?.song.thumb))
        .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
    }

    @ViewBuilder private func tops(_ r: YearRecap) -> some View {
        title(tr("Tus artistas"))
        if let a = r.artists.first {
            HStack(spacing: 18) {
                Cover(url: a.song.thumb, corner: 64).frame(width: 128, height: 128)
                VStack(alignment: .leading, spacing: 4) {
                    Text(a.name).font(.fig(26, .black)).foregroundColor(.white).lineLimit(2)
                    Text(tr("{0} min · {1} escuchas", num(a.minutes), num(a.plays))).font(.fig(14)).foregroundColor(.sub)
                }
            }
        }
        HStack(alignment: .top, spacing: 12) {
            ForEach(1..<5, id: \.self) { i in
                VStack(spacing: 2) {
                    if r.artists.indices.contains(i) {
                        Color.clear.aspectRatio(1, contentMode: .fit).overlay { Cover(url: r.artists[i].song.thumb, corner: 0) }.clipShape(Circle()).padding(.bottom, 6)
                        Text(r.artists[i].name).font(.fig(13, .bold)).foregroundColor(.white).lineLimit(1)
                        Text(num(r.artists[i].minutes) + " min").font(.fig(12)).foregroundColor(.sub).lineLimit(1)
                    }
                }
                .frame(maxWidth: .infinity)
            }
        }
        .padding(.top, 18)
        title(tr("Tus canciones"))
        let songs = r.songs.map(\.song)
        ForEach(Array(songs.enumerated()), id: \.element.id) { i, s in SongRow(song: s, number: i + 1) { Player.shared.play(songs, at: i, source: tr("Tu resumen")) } }.padding(.horizontal, -16)
        title(tr("Cuándo escuchas"))
        HourDial(hours: r.hours, part: YearRecap.parts[r.moment]).frame(width: 270, height: 270).frame(maxWidth: .infinity).padding(.top, 8)
        Text(tr("Eres {0}", momentNames[r.moment])).font(.fig(18, .bold)).foregroundColor(.white).frame(maxWidth: .infinity).padding(.top, 16)
    }

    private func title(_ t: String) -> some View { Text(t).font(.fig(22, .heavy)).foregroundColor(.white).padding(.top, 30).padding(.bottom, 12) }
}
