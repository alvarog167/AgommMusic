import SwiftUI
import UIKit

// MARK: - Imágenes para compartir

/// Las imágenes que se comparten (canción, playlist y Tu año): los colores de la portada de fondo y siempre el
/// logo con el nombre de la app. El mismo diseño que en Android y el PC (ShareArt.kt).
@MainActor
enum ShareCard {
    static func share(_ s: Song) async {
        let image = render(Poster(title: s.title, subtitle: s.artist, note: nil, covers: await covers([s.thumb])), 360, 640)
        present([image as Any?, "\(s.title) · \(s.artist)\n\(SongLink.of(s))"].compactMap { $0 })
    }

    static func playlist(_ name: String, _ songs: [Song]) async -> UIImage? {
        render(Poster(title: name, subtitle: songsLabel(songs.count), note: whoIsIn(songs), covers: await covers(urls(songs))), 360, 640)
    }

    /// La vista previa que sale al mandar el enlace de la playlist (JPEG de 1200 × 630).
    static func preview(_ name: String, _ songs: [Song]) async -> Data? {
        render(Wide(title: name, subtitle: songsLabel(songs.count), covers: await covers(urls(songs))), 400, 210)?.jpegData(compressionQuality: 0.85)
    }

    /// Hoja de compartir del iPhone, encima de lo que haya abierto.
    static func present(_ items: [Any]) {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        guard let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first,
              var top = (scene.windows.first { $0.isKeyWindow } ?? scene.windows.first)?.rootViewController else { return }
        while let next = top.presentedViewController, !next.isBeingDismissed { top = next }
        let sheet = UIActivityViewController(activityItems: items, applicationActivities: nil)
        sheet.popoverPresentationController?.sourceView = top.view
        sheet.popoverPresentationController?.sourceRect = CGRect(x: top.view.bounds.midX, y: top.view.bounds.maxY - 80, width: 1, height: 1)
        top.present(sheet, animated: true)
    }

    static func render<V: View>(_ v: V, _ w: CGFloat, _ h: CGFloat) -> UIImage? {
        let r = ImageRenderer(content: v.frame(width: w, height: h).clipped().environment(\.colorScheme, .dark))
        r.scale = 3
        r.isOpaque = true
        return r.uiImage
    }

    private static func urls(_ songs: [Song]) -> [String] {
        var seen = Set<String>()
        return Array(songs.map(\.thumb).filter { seen.insert($0).inserted }.prefix(4))
    }

    private static func covers(_ urls: [String]) async -> [UIImage] {
        var out: [UIImage] = []
        for u in urls { if let i = await ImageStore.shared.load(u) { out.append(i) } }
        return out
    }

    /// «Con Queen, Dua Lipa, Coldplay y más»: los artistas que más salen.
    static func whoIsIn(_ songs: [Song]) -> String? {
        var count: [String: Int] = [:], order: [String] = []
        for s in songs { let a = s.primaryArtist; if a.isEmpty { continue }; if count[a] == nil { order.append(a) }; count[a, default: 0] += 1 }
        let names = order.enumerated().sorted { (count[$0.element]!, -$0.offset) > (count[$1.element]!, -$1.offset) }.map(\.element)
        switch names.count {
        case 0: return nil
        case 1: return names[0]
        case 2, 3: return tr("Con ") + names.dropLast().joined(separator: ", ") + tr(" y ") + names.last!
        default: return tr("Con ") + names.prefix(3).joined(separator: ", ") + tr(" y más")
        }
    }
}

/// Una canción compartida: https://music.gomezcloud.es/s/<id>.
enum SongLink {
    static func of(_ s: Song) -> String { "https://music.gomezcloud.es/s/" + s.id }
    static func parse(_ text: String) -> String? {
        let re = try? NSRegularExpression(pattern: "(?:https?://music\\.gomezcloud\\.es|agomm:/)/s/([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])")
        guard let m = re?.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)), let r = Range(m.range(at: 1), in: text) else { return nil }
        return String(text[r])
    }
}

/// Los colores de la portada, muy difuminados.
struct ShareBack: View {
    let cover: UIImage?
    var body: some View {
        ZStack {
            Color(hex: 0x17131F)
            if let cover { Image(uiImage: cover).resizable().scaledToFill().scaleEffect(1.5).blur(radius: 60, opaque: true).saturation(1.4) }
            Color.black.opacity(0.36)
            LinearGradient(colors: [.clear, .black.opacity(0.1), .black.opacity(0.55)], startPoint: .top, endPoint: .bottom)
        }
    }
}

struct ShareBrand: View {
    var side: CGFloat = 31
    var body: some View {
        HStack(spacing: side * 0.27) {
            Image("Logo").resizable().scaledToFit().frame(width: side, height: side).clipShape(RoundedRectangle(cornerRadius: side * 0.24, style: .continuous))
            Text("AgommMusic").font(.fig(side * 0.56, .bold)).foregroundColor(.white)
        }
    }
}

private struct Covers: View {
    let covers: [UIImage]
    let side: CGFloat
    let corner: CGFloat
    var body: some View {
        Group {
            if covers.count >= 4 {
                VStack(spacing: 0) { HStack(spacing: 0) { one(0, side / 2); one(1, side / 2) }; HStack(spacing: 0) { one(2, side / 2); one(3, side / 2) } }
            } else if covers.isEmpty { Color.white.opacity(0.12) } else { one(0, side) }
        }
        .frame(width: side, height: side).clipShape(RoundedRectangle(cornerRadius: corner, style: .continuous)).shadow(color: .black.opacity(0.45), radius: 18, y: 9)
    }
    private func one(_ i: Int, _ s: CGFloat) -> some View { Image(uiImage: covers[i]).resizable().scaledToFill().frame(width: s, height: s).clipped() }
}

private struct Poster: View {
    let title: String, subtitle: String
    let note: String?
    let covers: [UIImage]
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Spacer(minLength: 0)
            Covers(covers: covers, side: 288, corner: 16).padding(.bottom, 21)
            Text(title).font(.fig(27, .bold)).lineLimit(2)
            Text(subtitle).font(.fig(15.5, .medium)).opacity(0.72).lineLimit(1).padding(.top, 4)
            if let note { Text(note).font(.fig(13)).opacity(0.55).lineLimit(2).padding(.top, 6) }
            Spacer(minLength: 0)
            ShareBrand().frame(maxWidth: .infinity).padding(.bottom, 39)
        }
        .foregroundColor(.white).frame(width: 288, height: 640).frame(width: 360, height: 640).background(ShareBack(cover: covers.first))
    }
}

private struct Wide: View {
    let title: String, subtitle: String
    let covers: [UIImage]
    var body: some View {
        HStack(spacing: 18) {
            Covers(covers: covers, side: 157, corner: 12)
            VStack(alignment: .leading, spacing: 5) {
                Spacer(minLength: 0)
                Text(title).font(.fig(22, .bold)).lineLimit(3)
                Text(subtitle).font(.fig(11.5, .medium)).opacity(0.72)
                Spacer(minLength: 0)
                ShareBrand(side: 23)
            }
            .frame(maxWidth: .infinity, alignment: .leading).frame(height: 157)
        }
        .foregroundColor(.white).padding(.horizontal, 26).frame(width: 400, height: 210).background(ShareBack(cover: covers.first))
    }
}
