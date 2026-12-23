import SwiftUI
import UIKit

// MARK: - Compartir una playlist

/// Compartir una playlist: se ve la imagen que se va a mandar, y se manda con su enlace (como en Android y el PC).
struct SharePlaylistSheet: View {
    let name: String
    let songs: [Song]
    let playlist: Int64?
    @State private var links: AccountSync.ShareLinks?
    @State private var loading = true
    @State private var copied = false
    @State private var image: UIImage?

    private var text: String {
        if let l = links { return tr("🎵 Escucha «{0}» en AgommMusic ({1}):\n{2}", name, songsLabel(songs.count), l.url) }
        return tr("🎵 Te comparto mi playlist «{0}» ({1})\n\n", name, songsLabel(min(songs.count, 200))) + SharedPlaylist.link(name, songs)
    }

    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(spacing: 12) {
                ZStack {
                    Color.white.opacity(0.06)
                    if let image { Image(uiImage: image).resizable().scaledToFill().transition(.opacity) } else { ProgressView().tint(.white) }
                }
                .frame(width: 214, height: 380).clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous)).padding(.top, 8).padding(.bottom, 12)
                Button { ShareCard.present([image as Any?, text].compactMap { $0 }) } label: { ShareLabel(icon: "square.and.arrow.up", text: loading ? tr("Preparando…") : tr("Compartir"), main: true) }
                HStack(spacing: 12) {
                    Button {
                        UIPasteboard.general.string = text
                        withAnimation { copied = true }
                    } label: { ShareLabel(icon: copied ? "checkmark" : "link", text: copied ? tr("Copiado") : tr("Copiar enlace"), main: false) }
                    if let c = links?.collab {
                        Button { ShareCard.present([tr("🤝 Te invito a mi playlist «{0}» en AgommMusic: añade las canciones que quieras.\n{1}", name, c)]) } label: { ShareLabel(icon: "person.badge.plus", text: tr("Colaborar"), main: false) }
                    }
                }
                Text(loading || links != nil ? tr("Con la app se abre directamente en ella. Sin la app, se ve en una página web.") : tr("Ahora no hay conexión con tu cuenta: el enlace se abre en YouTube."))
                    .font(.fig(13)).foregroundColor(.sub).multilineTextAlignment(.center).padding(.top, 8)
            }
            .buttonStyle(Bounce()).disabled(loading).padding(24)
        }
        .background(Color.panel.ignoresSafeArea())
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .task {
            let i = await ShareCard.playlist(name, songs)
            withAnimation { image = i }
        }
        .task {
            if let p = playlist { links = await AccountSync.shared.shareLinks(p) } else { links = await AccountSync.shared.shareList(name, songs) }
            loading = false
            // La imagen que saldrá en WhatsApp al mandar el enlace
            if let l = links, let j = await ShareCard.preview(name, songs) { await AccountSync.shared.sharePreview(l.url, j) }
        }
    }
}

struct ShareLabel: View {
    let icon: String
    let text: String
    let main: Bool
    var body: some View {
        HStack(spacing: 8) { Image(systemName: icon).font(.system(size: 17, weight: .semibold)); Text(text).font(.fig(15, .bold)).lineLimit(1).minimumScaleFactor(0.8) }
            .foregroundColor(main ? .black : .white).padding(.horizontal, 10).frame(maxWidth: .infinity).frame(height: 52)
            .background(Capsule().fill(main ? Color.accentGreen : Color.white.opacity(0.1)))
    }
}

// MARK: - Abrir una playlist compartida

/// Lo que se ve al abrir un enlace de playlist: escucharla, guardar una copia o unirse a ella.
/// Nunca se une ni guarda nada sin pulsar el botón.
struct SharedPlaylistView: View {
    let ref: SharedPlaylist.Ref
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var sync = AccountSync.shared
    @State private var name = ""
    @State private var songs: [Song] = []
    @State private var people = 1
    @State private var problem: String?
    @State private var loading = true
    @State private var joining = false
    @State private var color: Color = .elevated

    var body: some View {
        ScrollView(showsIndicators: false) {
            LazyVStack(spacing: 14) {
                if loading {
                    ProgressView().tint(.white).padding(.top, 120)
                } else if name.isEmpty {
                    Image(systemName: "link").font(.system(size: 40)).foregroundColor(.sub).padding(.top, 90)
                    Text(problem ?? "").font(.fig(16)).foregroundColor(.white).multilineTextAlignment(.center)
                    Button { Task { await load() } } label: { ShareLabel(icon: "arrow.clockwise", text: tr("Volver a probar"), main: false) }.buttonStyle(Bounce())
                } else {
                    PlaylistCover(songs: songs, corner: 12).frame(width: 180, height: 180).padding(.top, 20)
                    Text(ref.key != nil && mine == nil ? tr("Te invitan a colaborar en") : tr("Playlist compartida")).font(.fig(13, .semibold)).foregroundColor(.white.opacity(0.75))
                    Text(name).font(.fig(26, .black)).foregroundColor(.white).multilineTextAlignment(.center)
                    Text(songsLabel(songs.count) + (people > 1 ? tr(" · {0} personas", people) : "")).font(.fig(14)).foregroundColor(.white.opacity(0.75))
                    actions
                    if let problem { Text(problem).font(.fig(14)).foregroundColor(Color(hex: 0xFF6B6B)).multilineTextAlignment(.center) }
                    ForEach(songs) { s in
                        HStack(spacing: 12) {
                            Cover(url: s.thumb, corner: 6).frame(width: 46, height: 46)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(s.title).font(.fig(15, .medium)).foregroundColor(.white).lineLimit(1)
                                Text(s.artist).font(.fig(13)).foregroundColor(.sub).lineLimit(1)
                            }
                            Spacer(minLength: 0)
                        }
                    }
                }
            }
            .padding(20)
        }
        .background(LinearGradient(colors: [color, .panel], startPoint: .top, endPoint: .center).ignoresSafeArea())
        .presentationDragIndicator(.visible)
        .interactiveDismissDisabled(joining)
        .task { await load() }
    }

    /// Si ya la tienes en tu biblioteca.
    private var mine: Int64? { sync.localShared(ref.id) }

    @ViewBuilder private var actions: some View {
        if let id = mine {
            Button { open(id) } label: { ShareLabel(icon: "music.note.list", text: tr("Abrir en tu biblioteca"), main: true) }.buttonStyle(Bounce())
        } else {
            if let key = ref.key {
                Button { join(key) } label: { ShareLabel(icon: "person.2", text: joining ? tr("Uniéndote…") : tr("Unirme y colaborar"), main: true) }.buttonStyle(Bounce()).disabled(joining)
            }
            HStack(spacing: 12) {
                Button {
                    dismiss()
                    Player.shared.play(songs, source: name)
                } label: { ShareLabel(icon: "play.fill", text: tr("Escuchar"), main: ref.key == nil) }
                Button { open(Library.shared.create(name, songs: songs)); Toast.shared.show(tr("Guardada en tu biblioteca")) } label: { ShareLabel(icon: "plus", text: tr("Guardar copia"), main: false) }
            }
            .buttonStyle(Bounce()).disabled(joining || songs.isEmpty)
        }
    }

    private func open(_ id: Int64) {
        dismiss()
        Nav.shared.tab = .library
        Nav.shared.open(.playlist(id))
    }

    private func join(_ key: String) {
        problem = nil
        joining = true
        Task {
            do {
                let id = try await sync.join(ref.id, key: key)
                joining = false
                open(id)
                Toast.shared.show(tr("Ya estás en «{0}»", name))
            } catch {
                joining = false
                problem = error.localizedDescription
            }
        }
    }

    private func load() async {
        loading = true
        problem = nil
        do {
            let p = try await sync.fetchShared(ref.id)
            name = p.name
            songs = p.songs
            people = p.people
        } catch {
            problem = error.localizedDescription
        }
        loading = false
        if let u = songs.first?.thumb, let c = await ImageStore.shared.color(u) { withAnimation { color = c } }
    }
}
