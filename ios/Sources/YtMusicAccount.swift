import CryptoKit
import SwiftUI
import WebKit

// MARK: - Tu cuenta de YouTube Music

/// Tus playlists y tus Me gusta de YouTube Music, como en Android y en el PC. Se entra en la web de Google; la sesión es la
/// de toda la cuenta, así que se guarda en el llavero del iPhone y solo viaja a music.youtube.com.
actor YtMusicAccount {
    static let shared = YtMusicAccount()
    static let login = URL(string: "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26next%3Dhttps%253A%252F%252Fmusic.youtube.com%252F")!
    private static let site = "https://music.youtube.com"

    struct SignedOut: LocalizedError { var errorDescription: String? { tr("La sesión de YouTube Music ha caducado: vuelve a entrar") } }

    /// La sesión solo viaja a music.youtube.com: no sigue redirecciones.
    private final class NoRedirect: NSObject, URLSessionTaskDelegate {
        func urlSession(_ s: URLSession, task: URLSessionTask, willPerformHTTPRedirection r: HTTPURLResponse, newRequest: URLRequest, completionHandler done: @escaping (URLRequest?) -> Void) { done(nil) }
    }
    private let http: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.httpShouldSetCookies = false
        c.httpCookieAcceptPolicy = .never
        c.timeoutIntervalForRequest = 20
        return URLSession(configuration: c, delegate: NoRedirect(), delegateQueue: nil)
    }()
    private var cookies = AccountKeychain.get("ytmusic")
    nonisolated static var signedIn: Bool { AccountKeychain.get("ytmusic") != nil }

    func start(_ raw: String) { cookies = raw; _ = AccountKeychain.set("ytmusic", raw) }
    /// Cerrar la sesión: se borra también lo guardado.
    func forget() { cookies = nil; _ = AccountKeychain.set("ytmusic", nil) }

    /// Google va cambiando algunas cookies: con las nuevas, la sesión guardada dura mucho más. Solo cambian las que ya había.
    static func renew(_ raw: String, _ fresh: [(name: String, value: String)]) -> String {
        raw.split(separator: ";").map { p in
            let c = p.trimmingCharacters(in: .whitespaces), name = String(c.prefix { $0 != "=" })
            guard let f = fresh.last(where: { $0.name == name && !$0.value.isEmpty && $0.value != "EXPIRED" }) else { return c }
            return name + "=" + f.value
        }.joined(separator: "; ")
    }

    static func key(_ raw: String) -> String? {
        let all = raw.split(separator: ";").map { $0.trimmingCharacters(in: .whitespaces) }
        for n in ["SAPISID=", "__Secure-3PAPISID="] { if let c = all.first(where: { $0.hasPrefix(n) }), c.count > n.count { return String(c.dropFirst(n.count)) } }
        return nil
    }

    /// La firma que pide Google: la hora y el SHA-1 de «hora clave web».
    static func stamp(_ at: Int, _ key: String) -> String {
        "\(at)_" + Insecure.SHA1.hash(data: Data("\(at) \(key) \(site)".utf8)).map { String(format: "%02x", $0) }.joined()
    }

    // MARK: Lo que se lee

    func library() async throws -> [SpotifyAccount.Entry] {
        var out = [SpotifyAccount.Entry(uri: nil, name: tr("Me gusta"), owner: "", count: nil, art: nil)], seen = Set<String>()
        var page = try await post("browse", ["browseId": "FEmusic_liked_playlists"], login: true)
        guard !page.findAll("musicTwoRowItemRenderer").isEmpty else { throw SignedOut() }
        for _ in 0..<40 {
            for e in YtMusicAccount.entries(page) where seen.insert(e.id).inserted { out.append(e) }
            guard let n = YtMusicAccount.next(page) else { break }
            page = try await post("browse", ["continuation": n], login: true)
        }
        return out
    }

    /// Las listas de una página de la biblioteca (sin «Nueva playlist», los Me gusta ni los episodios).
    static func entries(_ page: J) -> [SpotifyAccount.Entry] {
        page.findAll("musicTwoRowItemRenderer").compactMap { r in
            let id = r["navigationEndpoint"]["browseEndpoint"]["browseId"].str ?? ""
            guard id.hasPrefix("VL"), id != "VLLM", id != "VLSE" else { return nil }
            let parts = words(r["subtitle"]).components(separatedBy: "•").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
            let count = parts.lazy.compactMap { p in p.range(of: #"^[\d.,\u00A0 ]+\s*\p{L}+$"#, options: .regularExpression) == nil ? nil : Int(p.filter { ("0"..."9").contains($0) }) }.first
            let owner = parts.first { !$0.contains(where: \.isNumber) } ?? ""
            return .init(uri: String(id.dropFirst(2)), name: words(r["title"]), owner: owner, count: count, art: art(r))
        }
    }

    /// Las canciones de una lista (nil: los Me gusta), en su orden, y cuántas ya no están disponibles.
    func songs(_ id: String?, login: Bool = true, progress: @MainActor (Int) -> Void = { _ in }) async throws -> (songs: [Song], gone: Int) {
        var out: [Song] = [], seen = Set<String>(), gone = 0
        // Solo la lista: debajo pueden venir sugerencias
        var part = try await post("browse", ["browseId": "VL" + (id ?? "LM")], login: login).findAll("musicPlaylistShelfRenderer").first
        while let p = part, out.count < 20_000 {
            for r in p.findAll("musicResponsiveListItemRenderer") {
                if let s = YtMusicAccount.song(r) { if seen.insert(s.id).inserted { out.append(s) } } else { gone += 1 }
            }
            await progress(out.count)
            try Task.checkCancellation()
            guard let n = YtMusicAccount.next(p) else { break }
            let page = try await post("browse", ["continuation": n], login: login)
            part = page["continuationContents"].exists ? page["continuationContents"] : page["onResponseReceivedActions"].exists ? page["onResponseReceivedActions"] : nil
        }
        return (out, gone)
    }

    static func song(_ r: J) -> Song? {
        guard let id = r["playlistItemData"]["videoId"].str, Song.validId(id) else { return nil }
        func runs(_ i: Int) -> [J] { r["flexColumns"][i]["musicResponsiveListItemFlexColumnRenderer"]["text"]["runs"].arr }
        let title = runs(0).compactMap { $0["text"].str }.joined().trimmingCharacters(in: .whitespaces)
        guard !title.isEmpty else { return nil }
        let by = runs(1), who = by.filter { ($0["navigationEndpoint"]["browseEndpoint"]["browseId"].str ?? "").hasPrefix("UC") }.compactMap { $0["text"].str }
        let artist = who.isEmpty ? (by.compactMap { $0["text"].str }.joined().components(separatedBy: "•").first ?? "") : who.joined(separator: ", ")
        return Song(id: id, title: title, artist: artist.trimmingCharacters(in: .whitespaces), thumb: art(r) ?? Song.thumb(id))
    }

    private static func words(_ j: J) -> String { j["runs"].arr.compactMap { $0["text"].str }.joined().trimmingCharacters(in: .whitespaces) }
    private static func art(_ r: J) -> String? {
        r.findAll("musicThumbnailRenderer").first?["thumbnail"]["thumbnails"].arr.last?["url"].str.flatMap { $0.hasPrefix("https://") ? $0 : nil }
    }
    private static func next(_ p: J) -> String? {
        p.findAll("continuationItemRenderer").lazy.compactMap { $0.findAll("continuationCommand").first?["token"].str }.first ?? p.findAll("nextContinuationData").first?["continuation"].str
    }

    // MARK: Red

    private func post(_ path: String, _ body: [String: Any], login: Bool) async throws -> J {
        let raw = cookies
        if login, raw == nil { throw SignedOut() }
        var b = body
        b["context"] = ["client": ["clientName": "WEB_REMIX", "clientVersion": "1.20261130.01.00", "hl": Lang.en ? "en" : "es"]]
        var r = URLRequest(url: URL(string: "\(YtMusicAccount.site)/youtubei/v1/\(path)?prettyPrint=false")!)
        r.httpMethod = "POST"
        r.httpBody = try JSONSerialization.data(withJSONObject: b)
        r.setValue("application/json", forHTTPHeaderField: "Content-Type")
        r.setValue("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36", forHTTPHeaderField: "User-Agent")
        r.setValue(YtMusicAccount.site, forHTTPHeaderField: "Origin")
        r.setValue(YtMusicAccount.site, forHTTPHeaderField: "X-Origin")
        if login, let raw {
            r.setValue(raw, forHTTPHeaderField: "Cookie")
            r.setValue("0", forHTTPHeaderField: "X-Goog-AuthUser")
            r.setValue("SAPISIDHASH " + YtMusicAccount.stamp(Int(Date().timeIntervalSince1970), YtMusicAccount.key(raw) ?? ""), forHTTPHeaderField: "Authorization")
        }
        var offline = false
        for turn in 0..<3 {
            if turn > 0 { try await Task.sleep(nanoseconds: UInt64(turn) * 1_500_000_000) }
            do {
                let (d, resp) = try await http.data(for: r)
                offline = false
                let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
                if code == 200 {
                    if login, let raw, let h = resp as? HTTPURLResponse, let url = r.url {
                        let set = HTTPCookie.cookies(withResponseHeaderFields: h.allHeaderFields as? [String: String] ?? [:], for: url).filter { ($0.expiresDate ?? .distantFuture) > Date() }
                        let now = YtMusicAccount.renew(raw, set.map { ($0.name, $0.value) })
                        if now != raw, cookies == raw { start(now) }
                    }
                    return J(data: d)
                }
                if code == 401 { throw SignedOut() }
            } catch is URLError { offline = true; try Task.checkCancellation() }
        }
        throw Account.Problem(offline ? tr("No se ha podido conectar. Comprueba tu conexión") : tr("YouTube Music no responde ahora. Prueba en un minuto"))
    }
}

/// La página de Google para entrar, en una sesión aparte: lo único que queda es la del llavero.
struct YtMusicLogin: UIViewRepresentable {
    let done: (String) -> Void

    func makeCoordinator() -> Watcher { Watcher(done) }
    func makeUIView(context: Context) -> WKWebView {
        let c = WKWebViewConfiguration()
        c.websiteDataStore = .nonPersistent()
        let w = WKWebView(frame: .zero, configuration: c)
        w.navigationDelegate = context.coordinator
        w.load(URLRequest(url: YtMusicAccount.login))
        return w
    }
    func updateUIView(_ w: WKWebView, context: Context) {}

    final class Watcher: NSObject, WKNavigationDelegate {
        private var done: ((String) -> Void)?
        init(_ f: @escaping (String) -> Void) { done = f }
        func webView(_ w: WKWebView, didFinish navigation: WKNavigation!) {
            // Solo al volver a YouTube Music están todas las cookies
            guard w.url?.host == "music.youtube.com" else { return }
            w.configuration.websiteDataStore.httpCookieStore.getAllCookies { [weak self] l in
                let raw = l.filter { [".youtube.com", "music.youtube.com", ".music.youtube.com"].contains($0.domain) }.map { "\($0.name)=\($0.value)" }.joined(separator: "; ")
                guard YtMusicAccount.key(raw) != nil else { return }
                DispatchQueue.main.async { self?.done?(raw); self?.done = nil }
            }
        }
    }
}
