import Foundation
import Network
import SwiftUI

// MARK: - Color de la app

/// Color principal, elegible en Ajustes como en Android y el PC (por defecto el verde de siempre).
enum Accent {
    static let options: [(name: String, hex: UInt32)] = [
        ("Verde", 0x1ED760), ("Morado", 0xA77BFF), ("Azul", 0x4A9BE8), ("Rosa", 0xFF5FA2), ("Naranja", 0xFF9F43), ("Rojo", 0xFF5C5C)
    ]
    static func color(_ name: String) -> Color { Color(hex: options.first { $0.name == name }?.hex ?? options[0].hex) }
    /// Lo que se pinta: se lee muchísimas veces, así que va ya calculado.
    fileprivate(set) static var current = color(UserDefaults.standard.string(forKey: "accent") ?? "Verde")
}

// MARK: - Preferencias

@MainActor
final class Prefs: ObservableObject {
    static let shared = Prefs()
    private let d = UserDefaults.standard

    @Published var accent: String { didSet { d.set(accent, forKey: "accent"); Accent.current = Accent.color(accent) } }
    /// No se guarda en el historial ni cambia las recomendaciones.
    @Published var privateSession: Bool { didSet { d.set(privateSession, forKey: "private") } }
    /// Al acabar la cola, sigue con canciones parecidas.
    @Published var autoplay: Bool { didSet { d.set(autoplay, forKey: "autoplay") } }
    /// Segundos de fundido entre canciones (0 = no).
    @Published var crossfade: Int { didSet { d.set(crossfade, forKey: "crossfade") } }
    @Published var levelVolume: Bool { didSet { d.set(levelVolume, forKey: "level"); soundChanged() } }
    @Published var eqOn: Bool { didSet { d.set(eqOn, forKey: "eqOn"); soundChanged() } }
    @Published var eqPreset: String { didSet { d.set(eqPreset, forKey: "eqPreset") } }
    @Published var eqLevels: [Double] { didSet { d.set(eqLevels, forKey: "eqLevels"); soundChanged() } }
    @Published var lowQuality: Bool { didSet { d.set(lowQuality, forKey: "lowQuality") } }
    @Published var wifiOnly: Bool { didSet { d.set(wifiOnly, forKey: "wifiOnly") } }
    @Published var releaseAlerts: Bool { didSet { d.set(releaseAlerts, forKey: "releaseAlerts") } }

    private init() {
        accent = d.string(forKey: "accent") ?? "Verde"
        privateSession = d.bool(forKey: "private")
        autoplay = d.object(forKey: "autoplay") as? Bool ?? true
        crossfade = min(12, max(0, d.integer(forKey: "crossfade")))
        levelVolume = d.bool(forKey: "level")
        eqOn = d.bool(forKey: "eqOn")
        eqPreset = d.string(forKey: "eqPreset") ?? "Plano"
        let l = d.array(forKey: "eqLevels") as? [Double] ?? []
        eqLevels = l.count == Equalizer.freqs.count ? l : Equalizer.freqs.map { _ in 0 }
        lowQuality = d.bool(forKey: "lowQuality")
        wifiOnly = d.bool(forKey: "wifiOnly")
        releaseAlerts = d.bool(forKey: "releaseAlerts")
        pushSound()
    }

    var soundOn: Bool { levelVolume || eqOn }

    private func pushSound() { SoundSettings.shared.set(eq: eqOn ? eqLevels : nil, level: levelVolume) }

    private func soundChanged() {
        pushSound()
        Player.shared.applySound()
    }
}

/// Si ahora mismo se está con datos móviles.
final class Net {
    static let shared = Net()
    private let monitor = NWPathMonitor()
    private let lock = NSLock()
    private var metered = false

    private init() {
        monitor.pathUpdateHandler = { [weak self] p in
            guard let self else { return }
            self.lock.lock()
            self.metered = p.usesInterfaceType(.cellular) || p.isExpensive
            self.lock.unlock()
        }
        monitor.start(queue: DispatchQueue(label: "agomm.net"))
    }

    var onMobileData: Bool {
        lock.lock()
        defer { lock.unlock() }
        return metered
    }
}

// MARK: - No me interesa

/// Canciones y artistas que no quieres que se recomienden. Sigues pudiendo buscarlos y ponerlos.
@MainActor
final class Hidden: ObservableObject {
    static let shared = Hidden()
    struct Item: Codable, Hashable, Identifiable {
        let artist: Bool
        let key: String
        let label: String
        var id: String { (artist ? "a:" : "s:") + key }
    }
    @Published private(set) var items: [Item] = []
    private var songs = Set<String>()
    private var artists = Set<String>()

    private init() {
        if let d = UserDefaults.standard.data(forKey: "hidden"), let l = try? JSONDecoder().decode([Item].self, from: d) { items = l }
        index()
    }

    private func index() {
        songs = Set(items.filter { !$0.artist }.map(\.key))
        artists = Set(items.filter(\.artist).map(\.key))
    }

    private func save() {
        index()
        if let d = try? JSONEncoder().encode(items) { UserDefaults.standard.set(d, forKey: "hidden") }
        Recommender.shared.dropHidden()
    }

    func add(_ new: [Item]) {
        let have = Set(items.map(\.id))
        items.insert(contentsOf: new.filter { !have.contains($0.id) && !$0.key.isEmpty }, at: 0)
        save()
    }

    func hide(_ s: Song) { add([Item(artist: false, key: s.id, label: s.title + " · " + s.artist)]) }
    func hide(artist name: String) { add([Item(artist: true, key: artistKey(name), label: name)]) }
    func show(_ i: Item) { items.removeAll { $0.id == i.id }; save() }
    func clear() { items = []; save() }

    func has(_ s: Song) -> Bool { songs.contains(s.id) || (!artists.isEmpty && artists.contains(artistKey(s.artist))) }
    func has(artist name: String) -> Bool { artists.contains(artistKey(name)) }
    func filter(_ l: [Song]) -> [Song] { items.isEmpty ? l : l.filter { !has($0) } }
}

struct HiddenView: View {
    @ObservedObject private var hidden = Hidden.shared
    var body: some View {
        List {
            if hidden.items.isEmpty { Text(tr("Nada por aquí. En el menú de una canción toca «No me interesa» y dejará de salir en tus recomendaciones.")).font(.fig(15)).foregroundColor(.sub).listRowBackground(Color.clear) }
            ForEach(hidden.items) { i in
                HStack(spacing: 14) {
                    Image(systemName: i.artist ? "person" : "music.note").foregroundColor(.sub).frame(width: 26)
                    Text(i.label).font(.fig(16)).foregroundColor(.white).lineLimit(2)
                    Spacer()
                    Button(tr("Recuperar")) { hidden.show(i) }.font(.fig(14, .bold)).foregroundColor(.accentGreen).buttonStyle(.plain)
                }
                .listRowBackground(Color.elevated)
            }
        }
        .scrollContentBackground(.hidden).background(Color.panel.ignoresSafeArea())
        .navigationTitle(tr("No me interesa")).navigationBarTitleDisplayMode(.inline)
    }
}
