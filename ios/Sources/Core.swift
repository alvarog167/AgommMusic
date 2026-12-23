import Foundation
import SwiftUI
import UIKit

// MARK: - Modelos

struct Song: Codable, Hashable, Identifiable {
    let id: String
    var title: String
    var artist: String
    var thumb: String

    /// Mismo formato que usan el PC y el Android.
    var json: [String: Any] { ["id": id, "t": title, "a": artist, "th": thumb] }

    /// Canción que llega de fuera (PC): se comprueba antes de usarla, porque el id acaba en nombres de archivo.
    init?(json o: J) {
        guard let id = o["id"].str, Song.validId(id) else { return nil }
        let th = o["th"].str ?? ""
        self.init(id: id, title: String((o["t"].str ?? "").prefix(300)), artist: String((o["a"].str ?? "").prefix(300)),
                  thumb: th.hasPrefix("https://") ? th : Song.thumb(id))
    }

    init(id: String, title: String, artist: String, thumb: String) {
        self.id = id
        self.title = title
        self.artist = artist
        self.thumb = thumb
    }

    static func validId(_ id: String) -> Bool { id.range(of: "^[A-Za-z0-9_-]{6,64}$", options: .regularExpression) != nil }
    static func thumb(_ id: String) -> String { "https://i.ytimg.com/vi/\(id)/hqdefault.jpg" }

    var primaryArtist: String { primaryArtistName(artist) }
}

struct Playlist: Codable, Hashable, Identifiable {
    let id: Int64
    var name: String
    var songs: [Song]
}

struct Artist: Codable, Hashable, Identifiable {
    let id: String
    var name: String
    var thumb: String?
    var subtitle: String = ""
}

struct Release: Hashable, Identifiable {
    let id: String
    let title: String
    let year: Int?
    let isSingle: Bool
    let thumb: String?
    var artist: String = ""
}

struct Track: Hashable {
    var song: Song
    var duration: Int = 0
}

struct PlayEvent: Codable, Hashable {
    let song: Song
    let at: Int64
    let ms: Int64
    let pc: Bool
}

// MARK: - JSON cómodo

struct J {
    let v: Any?
    init(_ v: Any?) { self.v = v }
    init(data: Data) { v = try? JSONSerialization.jsonObject(with: data) }
    init(text: String) { self.init(data: Data(text.utf8)) }

    subscript(_ k: String) -> J { J((v as? [String: Any])?[k]) }
    subscript(_ i: Int) -> J {
        guard let a = v as? [Any], i >= 0, i < a.count else { return J(nil) }
        return J(a[i])
    }
    var exists: Bool { v != nil && !(v is NSNull) }
    var str: String? { (v as? String) ?? (v as? NSNumber)?.stringValue }
    var arr: [J] { (v as? [Any])?.map { J($0) } ?? [] }
    var dict: [String: Any]? { v as? [String: Any] }
    var int: Int? { (v as? NSNumber)?.intValue ?? (v as? String).flatMap { Int($0) } }
    var int64: Int64? { (v as? NSNumber)?.int64Value ?? (v as? String).flatMap { Int64($0) } }
    var double: Double? { (v as? NSNumber)?.doubleValue }
    var bool: Bool { (v as? NSNumber)?.boolValue ?? false }

    /// Todos los objetos con esa clave, en orden estable.
    func findAll(_ key: String) -> [J] {
        var out: [J] = []
        J.walk(v) { k, value in if k == key, value is [String: Any] { out.append(J(value)) } }
        return out
    }

    func findArrays(_ key: String) -> [J] {
        var out: [J] = []
        J.walk(v) { k, value in if k == key, value is [Any] { out.append(J(value)) } }
        return out
    }

    private static func walk(_ node: Any?, _ visit: (String, Any) -> Void) {
        if let d = node as? [String: Any] {
            for k in d.keys.sorted() {
                guard let value = d[k] else { continue }
                visit(k, value)
                walk(value, visit)
            }
        } else if let a = node as? [Any] {
            for x in a { walk(x, visit) }
        }
    }
}

func jsonData(_ o: Any) -> Data { (try? JSONSerialization.data(withJSONObject: o, options: [.sortedKeys])) ?? Data() }

// MARK: - Utilidades

func primaryArtistName(_ artist: String) -> String {
    let parts = artist.replacingOccurrences(of: "\\s*(,|\\s+ft\\.?\\s|\\s+feat\\.?\\s|\\s+x\\s)\\s*", with: "\u{1}", options: [.regularExpression, .caseInsensitive]).split(separator: "\u{1}")
    let first = parts.first.map(String.init)?.trimmingCharacters(in: .whitespaces) ?? ""
    return first.isEmpty ? artist.trimmingCharacters(in: .whitespaces) : first
}

/// "Bad Bunny, Jhay Cortez & Chencho" -> los tres por separado, sin repetir.
func splitArtists(_ artist: String) -> [String] {
    var seen = Set<String>()
    let parts = artist.replacingOccurrences(of: "\\s*(?:,|&|·|•|\\s(?:ft\\.?|feat\\.?|featuring|x|with|con)\\s)\\s*", with: "\u{1}", options: [.regularExpression, .caseInsensitive])
        .split(separator: "\u{1}").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty && seen.insert($0.lowercased()).inserted }
    return parts.isEmpty ? [artist.trimmingCharacters(in: .whitespaces)] : parts
}

/// Para comparar artistas: sin mayúsculas, tildes ni lo que añaden los canales («RosalíaVEVO» = «rosalia»).
func artistKey(_ artist: String) -> String {
    let first = primaryArtistName(artist).components(separatedBy: " y ")[0].components(separatedBy: " & ")[0]
    let k = String(first.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: nil).lowercased().filter { $0.isLetter || $0.isNumber })
    for s in ["vevo", "topic", "official", "oficial"] where k.hasSuffix(s) && k.count - s.count >= 3 { return String(k.dropLast(s.count)) }
    return k
}

func nowMs() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

func songsLabel(_ n: Int) -> String { n == 1 ? tr("1 canción") : tr("{0} canciones", n) }

func timeText(_ seconds: Double) -> String {
    guard seconds.isFinite, seconds > 0 else { return "0:00" }
    let t = Int(seconds)
    return t >= 3600 ? String(format: "%d:%02d:%02d", t / 3600, t / 60 % 60, t % 60) : String(format: "%d:%02d", t / 60, t % 60)
}

enum Dirs {
    static let support: URL = {
        let u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("AgommMusic", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }()
    /// Se ve en la app Archivos → En mi iPhone → AgommMusic.
    static let downloads: URL = {
        let u = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("Descargas", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }()
}

enum HTTP {
    static let session: URLSession = {
        let c = URLSessionConfiguration.default
        c.timeoutIntervalForRequest = 15
        c.httpMaximumConnectionsPerHost = 8
        return URLSession(configuration: c)
    }()

    static func request(_ url: URL, method: String = "GET", headers: [String: String] = [:], body: Data? = nil, timeout: TimeInterval = 15) async throws -> (Int, Data) {
        var r = URLRequest(url: url)
        r.httpMethod = method
        r.timeoutInterval = timeout
        for (k, v) in headers { r.setValue(v, forHTTPHeaderField: k) }
        r.httpBody = body
        let (data, resp) = try await session.data(for: r)
        return ((resp as? HTTPURLResponse)?.statusCode ?? 0, data)
    }
}

// MARK: - Aspecto

extension Color {
    init(hex: UInt32) {
        self.init(red: Double((hex >> 16) & 255) / 255, green: Double((hex >> 8) & 255) / 255, blue: Double(hex & 255) / 255)
    }
    static let appBg = Color(hex: 0x121212)
    static let panel = Color(hex: 0x1F1F1F)
    static let elevated = Color(hex: 0x2A2A2A)
    static let sub = Color(hex: 0xB3B3B3)
    /// El color elegido en Ajustes (verde si no se ha tocado).
    static var accentGreen: Color { Accent.current }
}

extension Font {
    static func fig(_ size: CGFloat, _ weight: Font.Weight = .regular) -> Font {
        let name: String
        switch weight {
        case .medium: name = "FigtreeLight-Medium"
        case .semibold: name = "FigtreeLight-SemiBold"
        case .bold: name = "FigtreeLight-Bold"
        case .heavy: name = "FigtreeLight-ExtraBold"
        case .black: name = "FigtreeLight-Black"
        default: name = "FigtreeLight-Regular"
        }
        return .custom(name, size: size)
    }
}

// MARK: - Imágenes

final class ImageStore {
    static let shared = ImageStore()
    private let cache = NSCache<NSString, UIImage>()
    private let colors = NSCache<NSString, UIColor>()
    private let session: URLSession = {
        let c = URLSessionConfiguration.default
        c.urlCache = URLCache(memoryCapacity: 16 << 20, diskCapacity: 150 << 20)
        c.requestCachePolicy = .returnCacheDataElseLoad
        return URLSession(configuration: c)
    }()

    func cached(_ url: String) -> UIImage? { cache.object(forKey: url as NSString) }

    func load(_ url: String) async -> UIImage? {
        if let i = cached(url) { return i }
        guard let u = URL(string: url), u.scheme == "https" else { return nil }
        guard let (data, _) = try? await session.data(from: u), let img = UIImage(data: data) else { return nil }
        // Las miniaturas de YouTube son 4:3 con franjas negras: nos quedamos con el centro
        let out = url.contains("i.ytimg.com") ? ImageStore.squareCrop(img) : img
        cache.setObject(out, forKey: url as NSString)
        return out
    }

    static func squareCrop(_ img: UIImage) -> UIImage {
        guard let cg = img.cgImage else { return img }
        let w = CGFloat(cg.width), h = CGFloat(cg.height)
        let side = min(min(h, w * 9 / 16), w)
        guard let c = cg.cropping(to: CGRect(x: (w - side) / 2, y: (h - side) / 2, width: side, height: side)) else { return img }
        return UIImage(cgImage: c)
    }

    /// Color que manda en la portada (para los fondos).
    func color(_ url: String) async -> Color? {
        if let c = colors.object(forKey: url as NSString) { return Color(uiColor: c) }
        guard let img = await load(url), let c = ImageStore.dominant(img) else { return nil }
        colors.setObject(c, forKey: url as NSString)
        return Color(uiColor: c)
    }

    static func dominant(_ img: UIImage) -> UIColor? {
        guard let cg = img.cgImage else { return nil }
        let n = 24
        var px = [UInt8](repeating: 0, count: n * n * 4)
        let ok: Bool = px.withUnsafeMutableBytes { buf in
            guard let ctx = CGContext(data: buf.baseAddress, width: n, height: n, bitsPerComponent: 8, bytesPerRow: n * 4,
                                      space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            ctx.draw(cg, in: CGRect(x: 0, y: 0, width: n, height: n))
            return true
        }
        guard ok else { return nil }
        var weight = [Double](repeating: 0, count: 12)
        var sum = [[Double]](repeating: [0, 0, 0], count: 12)
        for i in stride(from: 0, to: px.count, by: 4) {
            let r = Double(px[i]) / 255, g = Double(px[i + 1]) / 255, b = Double(px[i + 2]) / 255
            let mx = max(r, g, b), mn = min(r, g, b), d = mx - mn
            guard mx > 0.12, d > 0.08 else { continue }
            var hue: Double
            if mx == r { hue = ((g - b) / d).truncatingRemainder(dividingBy: 6) } else if mx == g { hue = (b - r) / d + 2 } else { hue = (r - g) / d + 4 }
            if hue < 0 { hue += 6 }
            let bin = min(11, Int(hue * 2))
            let w = d / mx * mx
            weight[bin] += w
            sum[bin][0] += r * w
            sum[bin][1] += g * w
            sum[bin][2] += b * w
        }
        guard let best = weight.indices.max(by: { weight[$0] < weight[$1] }), weight[best] > 1 else { return UIColor(white: 0.24, alpha: 1) }
        let k = weight[best]
        return UIColor(red: sum[best][0] / k * 0.62, green: sum[best][1] / k * 0.62, blue: sum[best][2] / k * 0.62, alpha: 1)
    }
}

struct Cover: View {
    let url: String?
    var corner: CGFloat = 8
    @State private var image: UIImage?

    var body: some View {
        Color.elevated
            .overlay {
                if let image {
                    Image(uiImage: image).resizable().scaledToFill().transition(.opacity)
                } else {
                    Image(systemName: "music.note").foregroundColor(.sub)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: corner, style: .continuous))
            .task(id: url) {
                guard let url else { image = nil; return }
                if let c = ImageStore.shared.cached(url) { image = c; return }
                image = nil
                let i = await ImageStore.shared.load(url)
                withAnimation(.easeOut(duration: 0.2)) { image = i }
            }
    }
}

/// Portada de lista: mosaico de 4 si hay canciones suficientes.
struct PlaylistCover: View {
    let songs: [Song]
    var corner: CGFloat = 8
    private var urls: [String] {
        var seen = Set<String>(), out: [String] = []
        for s in songs.prefix(40) where seen.insert(s.thumb).inserted {
            out.append(s.thumb)
            if out.count == 4 { break }
        }
        return out
    }

    var body: some View {
        let u = urls
        if u.count < 4 {
            Cover(url: u.first, corner: corner)
        } else {
            VStack(spacing: 0) {
                HStack(spacing: 0) { Cover(url: u[0], corner: 0); Cover(url: u[1], corner: 0) }
                HStack(spacing: 0) { Cover(url: u[2], corner: 0); Cover(url: u[3], corner: 0) }
            }
            .clipShape(RoundedRectangle(cornerRadius: corner, style: .continuous))
        }
    }
}

struct IconCover: View {
    let icon: String
    let colors: [Color]
    var corner: CGFloat = 8
    var body: some View {
        LinearGradient(colors: colors, startPoint: .topLeading, endPoint: .bottomTrailing)
            .overlay { GeometryReader { g in Image(systemName: icon).resizable().scaledToFit().foregroundColor(.white).frame(width: g.size.width * 0.4).position(x: g.size.width / 2, y: g.size.height / 2) } }
            .clipShape(RoundedRectangle(cornerRadius: corner, style: .continuous))
    }
}

/// Rebote al pulsar, como en la app de Android.
struct Bounce: ButtonStyle {
    var scale: CGFloat = 0.94
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? scale : 1)
            .animation(.spring(response: 0.3, dampingFraction: 0.55), value: configuration.isPressed)
    }
}

// MARK: - Avisos

@MainActor
final class Toast: ObservableObject {
    static let shared = Toast()
    @Published var text: String?
    private var task: Task<Void, Never>?

    func show(_ t: String) {
        task?.cancel()
        withAnimation { text = t }
        task = Task {
            try? await Task.sleep(nanoseconds: 2_800_000_000)
            if !Task.isCancelled { withAnimation { self.text = nil } }
        }
    }
}
