import SwiftUI
import UIKit

// MARK: - Compartir una playlist

/// Hoja de compartir una playlist tuya: enlace para escucharla y otro para colaborar (como en Android y el PC).
struct SharePlaylistSheet: View {
    let name: String
    let songs: [Song]
    let playlist: Int64
    @Environment(\.dismiss) private var dismiss
    @State private var links: AccountSync.ShareLinks?
    @State private var loading = true
    @State private var copied = false
    @State private var color: Color = .elevated

    private var text: String {
        if let l = links { return "🎵 Escucha mi playlist «\(name)» en AgommMusic (\(songsLabel(songs.count))):\n\(l.url)" }
        return "🎵 Te comparto mi playlist «\(name)» (\(songsLabel(min(songs.count, 200))))\n\n" + SharedPlaylist.link(name, songs)
    }

    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(spacing: 14) {
                Text("Compartir playlist").font(.fig(18, .bold)).foregroundColor(.white).frame(maxWidth: .infinity, alignment: .leading)
                VStack(spacing: 6) {
                    PlaylistCover(songs: songs).frame(width: 150, height: 150).padding(.bottom, 8)
                    Text(name).font(.fig(20, .black)).foregroundColor(.white).lineLimit(1)
                    Text(songsLabel(songs.count) + " · Playlist").font(.fig(13)).foregroundColor(.white.opacity(0.75))
                    Text("AgommMusic").font(.fig(13, .bold)).foregroundColor(.white).padding(.top, 4)
                }
                .padding(.vertical, 22).padding(.horizontal, 16).frame(maxWidth: .infinity)
                .background(LinearGradient(colors: [color, .appBg], startPoint: .top, endPoint: .bottom).clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous)))

                HStack(spacing: 12) {
                    Button {
                        UIPasteboard.general.string = text
                        withAnimation { copied = true }
                    } label: { ShareLabel(icon: copied ? "checkmark" : "link", text: loading ? "Preparando…" : copied ? "¡Copiado!" : "Copiar enlace", main: copied) }
                    ShareLink(item: text) { ShareLabel(icon: "square.and.arrow.up", text: loading ? "Preparando…" : "Compartir", main: true) }
                }
                .buttonStyle(Bounce()).disabled(loading)
                if let c = links?.collab {
                    ShareLink(item: "🤝 Te invito a mi playlist «\(name)» en AgommMusic: añade las canciones que quieras.\n\(c)") {
                        ShareLabel(icon: "person.badge.plus", text: "Invitar a colaborar", main: false)
                    }
                    .buttonStyle(Bounce())
                }

                if !loading {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("¿Cómo la abre tu amigo?").font(.fig(15, .bold)).foregroundColor(.white)
                        if links != nil {
                            step(1, "Toca el enlace y pulsa «Abrir en AgommMusic»: puede escucharla o guardarla.")
                            step(2, "Si no tiene la app, ve la playlist en una página web.")
                            if links?.collab != nil { step(3, "Con «Invitar a colaborar» también puede añadir y quitar canciones (necesita cuenta). Lo que cambie uno lo veis todos.") }
                        } else {
                            step(1, "Ahora no hay conexión con tu cuenta: se comparte un enlace que se abre en YouTube.")
                            step(2, "En AgommMusic se guarda pegándolo en Tu biblioteca → + → Importar.")
                        }
                    }
                    .padding(16).frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color.white.opacity(0.06)))
                }
            }
            .padding(20)
        }
        .background(Color.panel.ignoresSafeArea())
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .task {
            if let u = songs.first?.thumb, let c = await ImageStore.shared.color(u) { color = c }
        }
        .task {
            links = await AccountSync.shared.shareLinks(playlist)
            loading = false
        }
    }

    private func step(_ n: Int, _ t: String) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Text("\(n)").font(.fig(12, .black)).foregroundColor(.black).frame(width: 22, height: 22).background(Circle().fill(Color.accentGreen))
            Text(t).font(.fig(13)).foregroundColor(.white.opacity(0.85))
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
                    Button { Task { await load() } } label: { ShareLabel(icon: "arrow.clockwise", text: "Volver a probar", main: false) }.buttonStyle(Bounce())
                } else {
                    PlaylistCover(songs: songs, corner: 12).frame(width: 180, height: 180).padding(.top, 20)
                    Text(ref.key != nil && mine == nil ? "Te invitan a colaborar en" : "Playlist compartida").font(.fig(13, .semibold)).foregroundColor(.white.opacity(0.75))
                    Text(name).font(.fig(26, .black)).foregroundColor(.white).multilineTextAlignment(.center)
                    Text(songsLabel(songs.count) + (people > 1 ? " · \(people) personas" : "")).font(.fig(14)).foregroundColor(.white.opacity(0.75))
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
            Button { open(id) } label: { ShareLabel(icon: "music.note.list", text: "Abrir en tu biblioteca", main: true) }.buttonStyle(Bounce())
        } else {
            if let key = ref.key {
                Button { join(key) } label: { ShareLabel(icon: "person.2", text: joining ? "Uniéndote…" : "Unirme y colaborar", main: true) }.buttonStyle(Bounce()).disabled(joining)
            }
            HStack(spacing: 12) {
                Button {
                    dismiss()
                    Player.shared.play(songs, source: name)
                } label: { ShareLabel(icon: "play.fill", text: "Escuchar", main: ref.key == nil) }
                Button { open(Library.shared.create(name, songs: songs)); Toast.shared.show("Guardada en tu biblioteca") } label: { ShareLabel(icon: "plus", text: "Guardar copia", main: false) }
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
                Toast.shared.show("Ya estás en «\(name)»")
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
