import SwiftUI

private let dim = Color.white.opacity(0.62)

/// Jam a pantalla completa: crear uno, entrar con un código (o desde el QR / enlace) y la cola entre todos.
struct JamView: View {
    @EnvironmentObject var nav: Nav
    @ObservedObject private var jam = Jam.shared
    @ObservedObject private var player = Player.shared
    @State private var busy = false
    @State private var outside = true
    @State private var typed = ""
    @State private var naming: (() -> Void)?
    @State private var name = Blend.myName
    @State private var inviting = false
    @State private var scanning = false
    @State private var picking = false
    @State private var said = ""

    var body: some View {
        ZStack {
            BlendGlow(url: (jam.room?.now ?? player.current)?.thumb)
            VStack(spacing: 0) {
                header
                Group {
                    if naming != nil { nameStep } else if let r = jam.room {
                        if inviting || (jam.hosting && r.members.count == 1 && r.items.isEmpty) { invite } else { JamRoomView(room: r, picking: $picking, said: said) }
                    } else if busy || jam.active {
                        VStack(spacing: 18) { ProgressView().tint(.white).scaleEffect(1.3); Text(tr("Entrando en el Jam…")).font(.fig(15)).foregroundColor(dim) }
                    } else { start }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .onAppear {
            if Demo.screen == "jam" { Demo.jam(); return }
            guard let c = nav.jamCode else { return }
            nav.jamCode = nil
            if jam.code != c { join(c) }
        }
        .sheet(isPresented: $picking) { JamPicker { said = jam.load($0); inviting = false } }
        .task(id: said) {
            guard !said.isEmpty else { return }
            try? await Task.sleep(nanoseconds: 4_000_000_000)
            if !Task.isCancelled { said = "" }
        }
        .sheet(isPresented: $scanning) {
            ScannerSheet(hint: tr("Escanea el QR del Jam")) { t in
                scanning = false
                if let c = Jam.codeFrom(t) { join(c) } else { jam.notice = tr("Ese código no es de un Jam") }
            }
        }
    }

    private var header: some View {
        ZStack {
            if let r = jam.room {
                VStack(spacing: 2) {
                    Text(jam.hosting ? tr("Tu Jam") : tr("Jam de {0}", r.host)).font(.fig(16, .bold)).foregroundColor(.white).lineLimit(1)
                    Text(status).font(.fig(12)).foregroundColor(jam.link == .lost ? Color(hex: 0xFFC46B) : dim)
                }
                .padding(.horizontal, 60)
            }
            HStack {
                round(inviting ? "chevron.left" : "chevron.down", tr("Cerrar")) { if inviting { inviting = false } else if naming != nil { naming = nil } else { nav.showJam = false } }
                Spacer()
                if jam.room != nil, !inviting { round("person.badge.plus", tr("Invitar")) { inviting = true } }
            }
        }
        .frame(height: 56).padding(.horizontal, 8)
    }

    private var status: String {
        switch jam.link {
        case .lost: return tr("Reconectando…")
        case .internet: return tr("Conectado por internet")
        default: return jam.hosting ? tr("La música suena aquí") : tr("Conectado por la Wi-Fi")
        }
    }

    private func round(_ icon: String, _ label: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) { Image(systemName: icon).font(.system(size: 19, weight: .semibold)).foregroundColor(.white).frame(width: 48, height: 48).contentShape(Circle()) }
            .buttonStyle(Bounce()).accessibilityLabel(label)
    }

    private var start: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 0) {
                Text(tr("Una cola\nentre todos")).font(.fig(42, .bold)).foregroundColor(.white)
                Text(tr("Tus amigos añaden canciones y votáis cuál suena después. La música sale de quien crea el Jam.")).font(.fig(16)).foregroundColor(.white.opacity(0.8)).padding(.top, 12).padding(.bottom, 26)
                BigButton(text: tr("Crear un Jam")) { ready { create() } }
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(tr("Amigos fuera de esta Wi-Fi")).font(.fig(16)).foregroundColor(.white)
                        Text(outside ? tr("También pueden entrar, por internet") : tr("Solo entra quien esté en tu Wi-Fi")).font(.fig(13)).foregroundColor(dim)
                    }
                    Spacer()
                    Toggle("", isOn: $outside).labelsHidden().tint(.accentGreen).accessibilityLabel(tr("Amigos fuera de esta Wi-Fi"))
                }
                .padding(.top, 22)
                Text(tr("¿Te han invitado?")).font(.fig(20, .bold)).foregroundColor(.white).padding(.top, 44).padding(.bottom, 14)
                CodeBoxes(code: $typed, read: { Jam.codeFrom($0) ?? Jam.normalize($0) })
                if let n = jam.notice { Text(n).font(.fig(14)).foregroundColor(Color(hex: 0xFFB4A9)).padding(.top, 14) }
                HStack(spacing: 10) {
                    BigButton(text: tr("Unirme"), filled: false) { join(typed) }.disabled(typed.count != 8)
                    BigButton(text: tr("Escanear el QR"), filled: false) { scanning = true }
                }
                .padding(.top, 18)
            }
            .padding(.horizontal, 24).padding(.vertical, 12)
        }
        .scrollDismissesKeyboard(.interactively)
        .onChange(of: typed) { _ in jam.notice = nil }
    }

    private var nameStep: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(tr("¿Cómo te llamas?")).font(.fig(32, .bold)).foregroundColor(.white)
            Text(tr("Es lo único que verán los demás.")).font(.fig(15)).foregroundColor(dim).padding(.top, 6).padding(.bottom, 24)
            TextField(tr("Tu nombre"), text: $name).font(.fig(24, .semibold)).foregroundColor(.white).textInputAutocapitalization(.words).autocorrectionDisabled().submitLabel(.done).onSubmit(named)
                .padding(20).background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color.white.opacity(0.12)))
            BigButton(text: tr("Seguir"), action: named).disabled(name.trimmingCharacters(in: .whitespaces).isEmpty).padding(.top, 22)
        }
        .padding(.horizontal, 24)
    }

    private var invite: some View {
        ScrollView(showsIndicators: false) {
            VStack(spacing: 0) {
                Text(tr("Que se unan")).font(.fig(32, .bold)).foregroundColor(.white).padding(.top, 20).padding(.bottom, 24)
                LinkQr(url: Jam.url(jam.code), side: 270)
                HStack(spacing: 18) { Text(jam.code.prefix(4)); Text(jam.code.suffix(4)) }.font(.fig(30, .bold)).tracking(5).foregroundColor(.white).padding(.top, 20).textSelection(.enabled)
                Text(tr("Apunta con la cámara del móvil o escribe el código")).font(.fig(14)).foregroundColor(dim).multilineTextAlignment(.center).padding(.top, 4).padding(.bottom, 20)
                ShareLink(item: tr("🎶 Únete a mi Jam en AgommMusic: añade canciones y vota la siguiente.\n{0}", Jam.url(jam.code))) {
                    Text(tr("Compartir el enlace")).font(.fig(16, .bold)).foregroundColor(.black).padding(.horizontal, 28).padding(.vertical, 14).background(Capsule().fill(Color.accentGreen))
                }
                if !inviting { BigButton(text: tr("Cargar una playlist"), filled: false) { picking = true }.padding(.top, 12) }
                if !inviting { Button(tr("Terminar el Jam")) { jam.leave() }.font(.fig(15)).foregroundColor(dim).padding(14).padding(.top, 14) }
            }
            .frame(maxWidth: .infinity).padding(.horizontal, 24)
        }
    }

    private func named() {
        Blend.myName = name
        guard !Blend.myName.isEmpty else { return }
        let go = naming
        naming = nil
        go?()
    }
    private func ready(_ go: @escaping () -> Void) { jam.notice = nil; if Blend.myName.isEmpty { naming = go } else { go() } }
    private func create() {
        busy = true
        inviting = false
        Task { await jam.create(Blend.myName, outside: outside); jam.playing(player.current, player.isPlaying); busy = false }
    }
    private func join(_ c: String) {
        ready {
            busy = true
            inviting = false
            Task { if await jam.join(c, Blend.myName) { typed = "" }; busy = false }
        }
    }
}

private struct JamRoomView: View {
    let room: Jam.Room
    @Binding var picking: Bool
    let said: String
    @ObservedObject private var jam = Jam.shared
    @State private var query = ""
    @State private var results: [Song] = []
    @FocusState private var typing: Bool

    var body: some View {
        VStack(spacing: 0) {
            ScrollView(showsIndicators: false) {
                LazyVStack(alignment: .leading, spacing: 0) {
                    if !query.trimmingCharacters(in: .whitespaces).isEmpty { ForEach(results) { found($0) } } else {
                        if let s = room.now { nowPlaying(s).padding(.bottom, 20) }
                        people
                        HStack {
                            Text(tr("Siguientes")).font(.fig(20, .bold)).foregroundColor(.white)
                            Spacer()
                            Button { picking = true } label: {
                                Label(tr("Cargar una playlist"), systemImage: "music.note.list").font(.fig(14, .semibold)).foregroundColor(.white).padding(.horizontal, 14).padding(.vertical, 10).background(Capsule().fill(Color.white.opacity(0.12)))
                            }
                            .buttonStyle(Bounce())
                        }
                        .padding(.top, 24).padding(.bottom, 8)
                        if room.items.isEmpty { Text(tr("Aún no hay ninguna. Añade la primera aquí abajo.")).font(.fig(15)).foregroundColor(dim).padding(.vertical, 10) }
                        ForEach(room.items) { item($0, first: $0.id == room.items.first?.id) }
                        Button { jam.leave() } label: { Text(jam.hosting ? tr("Terminar el Jam") : tr("Salir del Jam")).font(.fig(15)).foregroundColor(dim).frame(maxWidth: .infinity).padding(14) }.padding(.top, 18)
                    }
                }
                .padding(.horizontal, 20).padding(.top, 8).padding(.bottom, 16)
                .animation(.easeInOut(duration: 0.3), value: room.items.map(\.id))
            }
            .scrollDismissesKeyboard(.interactively)
            if !said.isEmpty { Text(said).font(.fig(14)).foregroundColor(.white).multilineTextAlignment(.center).padding(.horizontal, 20).padding(.top, 8) }
            search
        }
        .task(id: query) {
            let q = query.trimmingCharacters(in: .whitespaces)
            guard !q.isEmpty else { results = []; return }
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled else { return }
            let l = await YTMusic.searchSongs(q, limit: 12).map(\.song)
            if !Task.isCancelled { results = Array(l.prefix(12)) }
        }
    }

    /// Lo que suena: portada grande y el título al lado.
    private func nowPlaying(_ s: Song) -> some View {
        HStack(spacing: 18) {
            Cover(url: s.thumb, corner: 14).frame(width: 104, height: 104)
            VStack(alignment: .leading, spacing: 3) {
                Text(room.playing ? tr("Sonando ahora") : tr("En pausa")).font(.fig(13)).foregroundColor(dim)
                Text(s.title).font(.fig(23, .bold)).foregroundColor(.white).lineLimit(2)
                Text(s.artist).font(.fig(15)).foregroundColor(.white.opacity(0.75)).lineLimit(1)
            }
            Spacer(minLength: 0)
        }
    }

    /// Las caras de los que están, un poco montadas unas sobre otras, y quiénes son.
    private var people: some View {
        let names = room.members.sorted { $0.id == jam.me && $1.id != jam.me }.map { $0.id == jam.me ? tr("Tú") : $0.name }
        let text = names.count == 1 ? tr("Solo tú, de momento")
            : names.count > 3 ? tr("{0} y {1} más", names.prefix(3).joined(separator: ", "), names.count - 3) : names.dropLast().joined(separator: ", ") + tr(" y ") + (names.last ?? "")
        return HStack(spacing: 10) {
            HStack(spacing: -9) {
                ForEach(Array(names.prefix(5).enumerated()), id: \.offset) { _, n in
                    Text(n.prefix(1).uppercased()).font(.fig(14, .bold)).foregroundColor(.white).frame(width: 34, height: 34)
                        .background(Circle().fill(Color(hex: 0x4A4A4A))).overlay(Circle().stroke(Color(hex: 0x101010), lineWidth: 2))
                }
            }
            Text(text).font(.fig(14)).foregroundColor(.white.opacity(0.85)).lineLimit(1)
        }
    }

    /// Una canción de la cola, con sus votos. La primera es la que va a sonar.
    private func item(_ i: Jam.Item, first: Bool) -> some View {
        let voted = i.votes.contains(jam.me)
        return HStack(spacing: 0) {
            Cover(url: i.song.thumb, corner: 10).frame(width: 52, height: 52)
            VStack(alignment: .leading, spacing: 2) {
                Text(i.song.title).font(.fig(16, .semibold)).foregroundColor(.white)
                Text((first ? tr("La próxima · ") : "") + i.song.artist + " · " + (i.by == jam.me ? tr("la has puesto tú") : i.byName)).font(.fig(13)).foregroundColor(dim)
            }
            .lineLimit(1).padding(.horizontal, 13)
            Spacer(minLength: 0)
            if jam.canRemove(i) {
                Button { jam.remove(i.id) } label: { Image(systemName: "xmark").font(.system(size: 12, weight: .semibold)).foregroundColor(dim).frame(width: 36, height: 44).contentShape(Rectangle()) }
                    .buttonStyle(Bounce()).accessibilityLabel(tr("Quitar"))
            }
            Button { jam.vote(i.id, !voted) } label: {
                HStack(spacing: 6) { Image(systemName: "arrow.up").font(.system(size: 13, weight: .bold)); Text("\(i.votes.count)").font(.fig(15, .bold)) }
                    .foregroundColor(voted ? .black : .white).padding(.horizontal, 14).padding(.vertical, 10).background(Capsule().fill(voted ? Color.accentGreen : Color.white.opacity(0.12)))
            }
            .buttonStyle(Bounce()).padding(.leading, 4).accessibilityLabel(voted ? tr("Quitar mi voto") : tr("Votar"))
        }
        .padding(10).background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color.white.opacity(first ? 0.13 : 0.06))).padding(.vertical, 4)
    }

    private func found(_ s: Song) -> some View {
        let there = room.items.contains { $0.id == s.id }
        return Button { jam.add(s) } label: {
            HStack(spacing: 13) {
                Cover(url: s.thumb, corner: 10).frame(width: 52, height: 52)
                VStack(alignment: .leading, spacing: 2) { Text(s.title).font(.fig(16)).foregroundColor(.white); Text(s.artist).font(.fig(13)).foregroundColor(dim) }.lineLimit(1)
                Spacer(minLength: 0)
                Image(systemName: there ? "checkmark" : "plus").font(.system(size: 16, weight: .semibold)).foregroundColor(there ? .accentGreen : .white)
                    .frame(width: 38, height: 38).background(Circle().fill(Color.white.opacity(there ? 0 : 0.12)))
            }
            .padding(8).contentShape(Rectangle())
        }
        .buttonStyle(.plain).disabled(there).accessibilityHint(there ? tr("Ya está en el Jam") : tr("Añadir"))
    }

    private var search: some View {
        HStack(spacing: 12) {
            Image(systemName: "magnifyingglass").foregroundColor(dim)
            TextField(tr("Añade una canción"), text: $query).font(.fig(16)).foregroundColor(.white).focused($typing).autocorrectionDisabled().submitLabel(.search)
            if !query.isEmpty { Button { query = ""; typing = false } label: { Image(systemName: "xmark").foregroundColor(dim).frame(width: 30, height: 30) }.accessibilityLabel(tr("Borrar")) }
        }
        .padding(.horizontal, 18).frame(height: 50).background(Capsule().fill(Color.white.opacity(0.12))).padding(.horizontal, 20).padding(.vertical, 12)
    }
}

/// Tus playlists, para cargar una entera en el Jam.
private struct JamPicker: View {
    let pick: ([Song]) -> Void
    @ObservedObject private var lib = Library.shared
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        let lists = lib.playlists.filter { !$0.songs.isEmpty }
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                Text(tr("Elige una playlist")).font(.fig(28, .bold)).foregroundColor(.white).padding(.top, 28)
                Text(tr("Sus canciones entran de fondo: lo que añadáis o votéis suena antes.")).font(.fig(15)).foregroundColor(dim).padding(.top, 6).padding(.bottom, 16)
                if lists.isEmpty, lib.liked.isEmpty { Text(tr("Aún no tienes ninguna playlist con canciones")).font(.fig(15)).foregroundColor(.white) }
                if !lib.liked.isEmpty { row(tr("Me gusta"), lib.liked) { IconCover(icon: "heart.fill", colors: [Color(hex: 0x450AF5), Color(hex: 0x8E8EE5)], corner: 10) } }
                ForEach(lists) { p in row(p.name, p.songs) { PlaylistCover(songs: p.songs, corner: 10) } }
            }
            .padding(.horizontal, 20).padding(.bottom, 24)
        }
        .background(Color.panel.ignoresSafeArea()).presentationDragIndicator(.visible)
    }
    private func row<C: View>(_ name: String, _ songs: [Song], @ViewBuilder cover: () -> C) -> some View {
        Button { pick(songs); dismiss() } label: {
            HStack(spacing: 14) {
                cover().frame(width: 56, height: 56)
                VStack(alignment: .leading, spacing: 2) { Text(name).font(.fig(17, .semibold)).foregroundColor(.white); Text(songsLabel(songs.count)).font(.fig(14)).foregroundColor(dim) }.lineLimit(1)
                Spacer(minLength: 0)
                Image(systemName: "plus").font(.system(size: 16, weight: .semibold)).foregroundColor(.white)
            }
            .padding(.vertical, 8).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - En el inicio

/// Tarjeta de Blend y de Jam, con los colores de una portada.
struct FriendCard: View {
    let title: String, text: String, icon: String
    let cover: String?
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(title).font(.fig(22, .bold)).foregroundColor(.white)
                    Text(text).font(.fig(14)).foregroundColor(.white.opacity(0.8)).multilineTextAlignment(.leading)
                }
                Spacer(minLength: 0)
                Image(systemName: icon).font(.system(size: 17)).foregroundColor(.white).frame(width: 44, height: 44).background(Circle().fill(Color.white.opacity(0.18)))
            }
            .padding(18)
            .background {
                ZStack {
                    Color.panel
                    if let cover { Cover(url: cover, corner: 0).scaleEffect(1.6).blur(radius: 40).saturation(1.3).overlay(Color.black.opacity(0.45)) }
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(Bounce(scale: 0.97)).padding(.horizontal, 16)
    }
}

struct JamCard: View {
    let cover: String?
    let action: () -> Void
    @ObservedObject private var jam = Jam.shared
    var body: some View {
        let r = jam.room
        FriendCard(title: "Jam", text: r.map { (jam.hosting ? tr("Tu Jam") : tr("Jam de {0}", $0.host)) + " · " + ($0.members.count == 1 ? tr("1 persona") : tr("{0} personas", $0.members.count)) } ?? tr("Tus amigos añaden canciones y votan la siguiente"),
                   icon: "person.3.fill", cover: r?.now?.thumb ?? cover, action: action)
    }
}

extension Demo {
    /// Una sala inventada para las capturas.
    static func jam() {
        let l = [("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"), ("kJQP7kiw5Fk", "Despacito", "Luis Fonsi"), ("JGwWNGJdvx8", "Shape of You", "Ed Sheeran"), ("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen"), ("OPf0YbXqDm0", "Uptown Funk", "Mark Ronson")]
            .map { Song(id: $0.0, title: $0.1, artist: $0.2, thumb: Song.thumb($0.0)) }
        let me = Jam.shared.me, people = [("a", "Ana"), ("b", "Leo"), (me, "Eva"), ("d", "Nora")]
        let votes: [Set<String>] = [["a", "b", me], ["b", "d"], [me], []]
        Jam.shared.preview(Jam.Room(host: "Ana", members: people.map { Jam.Member(id: $0.0, name: $0.1) }, now: l[0], playing: true,
                                    items: votes.enumerated().map { i, v in Jam.Item(song: l[i + 1], by: people[(i + 1) % 4].0, byName: people[(i + 1) % 4].1, votes: v, at: Int64(i)) }), "AGMJ2026", host: false)
    }
}
