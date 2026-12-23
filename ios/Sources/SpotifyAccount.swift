import CryptoKit
import SwiftUI
import WebKit

// MARK: - Tu cuenta de Spotify

/// Lee tus listas (también las privadas) y tus «Me gusta» igual que el reproductor web, como en Android
/// (y como ytm-rs, GPL-3.0). Entras en la página de Spotify; aquí solo se guarda la sesión, en el llavero.
actor SpotifyAccount {
    static let shared = SpotifyAccount()

    struct Entry: Identifiable, Hashable {
        /// nil = «Me gusta».
        let uri: String?
        let name: String
        let owner: String
        let count: Int?
        let art: String?
        var id: String { uri ?? "liked" }
    }
    struct SignedOut: LocalizedError { var errorDescription: String? { tr("La sesión de Spotify ha caducado: vuelve a entrar") } }

    private struct Session {
        let token: String
        let clientToken: String
        let version: String
        let hashes: [String: String]
    }

    private static let ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"
    private static let operations = ["fetchPlaylist", "fetchLibraryTracks", "libraryV3"]
    /// Las cookies se ponen a mano: que no las guarde ni las mezcle nadie.
    private let http: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.httpShouldSetCookies = false
        c.httpCookieAcceptPolicy = .never
        c.timeoutIntervalForRequest = 20
        return URLSession(configuration: c)
    }()
    private var session: Session?

    // MARK: Sesión

    nonisolated static var signedIn: Bool { AccountKeychain.get("sp_dc") != nil }

    func signIn(_ cookie: String) {
        _ = AccountKeychain.set("sp_dc", cookie)
        session = nil
    }

    func signOut() async {
        _ = AccountKeychain.set("sp_dc", nil)
        session = nil
        await SpotifyAccount.forgetWeb()
    }

    @MainActor static func forgetWeb() async {
        let store = WKWebsiteDataStore.default(), types = WKWebsiteDataStore.allWebsiteDataTypes()
        let r = await store.dataRecords(ofTypes: types).filter { $0.displayName.contains("spotify") }
        await store.removeData(ofTypes: types, for: r)
    }

    // MARK: Lo que se lee

    func library() async throws -> [Entry] {
        var out: [Entry] = [], offset = 0, total = 1
        while offset < total {
            let v: [String: Any] = ["filters": ["Playlists"], "order": NSNull(), "textFilter": NSNull(), "features": ["LIKED_SONGS"], "limit": 50, "offset": offset,
                                    "flatten": true, "folderUri": NSNull(), "includeFoldersWhenFlattening": true]
            let page = try await query("libraryV3", v)["data"]["me"]["libraryV3"]
            guard page.exists else { throw SignedOut() }
            total = page["totalCount"].int ?? 0
            out += page["items"].arr.compactMap { SpotifyAccount.entry($0["item"]) }
            offset += 50
        }
        if !out.contains(where: { $0.uri == nil }) {
            let n = try? await query("fetchLibraryTracks", ["offset": 0, "limit": 1])["data"]["me"]["library"]["tracks"]["totalCount"].int
            out.insert(Entry(uri: nil, name: tr("Me gusta"), owner: "", count: n ?? nil, art: nil), at: 0)
        }
        return out
    }

    static func entry(_ item: J) -> Entry? {
        let d = item["data"].exists ? item["data"] : item
        let uri = d["uri"].str ?? "", name = (d["name"].str ?? "").trimmingCharacters(in: .whitespaces)
        switch d["__typename"].str {
        case "PseudoPlaylist": return uri.hasSuffix(":collection") || name == "Liked Songs" ? Entry(uri: nil, name: tr("Me gusta"), owner: "", count: d["count"].int, art: nil) : nil
        case "Playlist":
            guard uri.hasPrefix("spotify:playlist:"), !name.isEmpty else { return nil }
            let art = d["images"]["items"][0]["sources"].arr
            return Entry(uri: uri, name: name, owner: d["ownerV2"]["data"]["name"].str ?? "", count: nil,
                         art: (art.filter { ($0["width"].int ?? 0) >= 60 }.min { ($0["width"].int ?? 0) < ($1["width"].int ?? 0) } ?? art.first)?["url"].str)
        default: return nil
        }
    }

    func tracks(_ e: Entry) async throws -> [SpotifyImporter.Item] {
        var out: [SpotifyImporter.Item] = [], offset = 0, total = 1
        let size = e.uri == nil ? 50 : 300
        while offset < total {
            let page: J
            if let uri = e.uri {
                let p = try await query("fetchPlaylist", ["uri": uri, "offset": offset, "limit": size, "enableWatchFeedEntrypoint": false])["data"]["playlistV2"]
                guard p.exists, p["__typename"].str != "NotFound" else { throw Account.Problem(tr("Esa lista ya no existe o no es tuya")) }
                page = p["content"]
            } else {
                page = try await query("fetchLibraryTracks", ["offset": offset, "limit": size])["data"]["me"]["library"]["tracks"]
                guard page.exists else { throw SignedOut() }
            }
            total = page["totalCount"].int ?? 0
            out += page["items"].arr.compactMap(SpotifyAccount.track)
            offset += size
        }
        return out
    }

    static func track(_ item: J) -> SpotifyImporter.Item? {
        var t = ["itemV2", "item", "track"].map { item[$0] }.first { $0.exists } ?? item
        if t["data"].exists { t = t["data"] }
        let name = (t["name"].str ?? "").trimmingCharacters(in: .whitespaces)
        guard !name.isEmpty else { return nil }
        if t["__typename"].str == "LocalTrack" { return .init(title: name, artist: t["artistName"].str ?? "", seconds: 0) }
        let list = t["artists"]["items"].exists ? t["artists"]["items"].arr : t["artists"].arr
        let who = list.compactMap { $0["profile"]["name"].str ?? $0["name"].str }.filter { !$0.isEmpty }
        guard !who.isEmpty else { return nil }
        let ms = t["trackDuration"]["totalMilliseconds"].int ?? t["duration"]["totalMilliseconds"].int ?? t["duration_ms"].int ?? 0
        return .init(title: name, artist: who.joined(separator: ", "), seconds: (ms + 500) / 1000)
    }

    // MARK: Conexión como la web

    private func fetch(_ url: String, _ headers: [String: String] = [:], body: Data? = nil) async throws -> (code: Int, data: Data, resp: HTTPURLResponse?) {
        guard let u = URL(string: url) else { throw Account.Problem(tr("Spotify ha cambiado su web")) }
        var r = URLRequest(url: u)
        r.setValue(SpotifyAccount.ua, forHTTPHeaderField: "User-Agent")
        for (k, v) in headers { r.setValue(v, forHTTPHeaderField: k) }
        if let body { r.httpMethod = "POST"; r.httpBody = body }
        do {
            let (d, resp) = try await http.data(for: r)
            let h = resp as? HTTPURLResponse
            return (h?.statusCode ?? 0, d, h)
        } catch { throw Account.Problem(tr("No se ha podido conectar con Spotify")) }
    }

    private func connect() async throws -> Session {
        if let session { return session }
        guard let cookie = AccountKeychain.get("sp_dc") else { throw SignedOut() }
        let home = try await fetch("https://open.spotify.com")
        guard home.code == 200 else { throw Account.Problem(tr("No se ha podido abrir Spotify ({0})", home.code)) }
        let html = String(decoding: home.data, as: UTF8.self)
        let device = (home.resp?.allHeaderFields as? [String: String]).flatMap { h in home.resp?.url.map { HTTPCookie.cookies(withResponseHeaderFields: h, for: $0) } }?.first { $0.name == "sp_t" }?.value ?? ""
        guard let a = html.range(of: "<script id=\"appServerConfig\" type=\"text/plain\">"), let b = html.range(of: "</script>", range: a.upperBound..<html.endIndex),
              let cfg = Data(base64Encoded: html[a.upperBound..<b.lowerBound].trimmingCharacters(in: .whitespacesAndNewlines)), let version = J(data: cfg)["clientVersion"].str,
              let s = html.range(of: "src=\"[^\"]*web-player/web-player[^\"]*\\.js\"", options: .regularExpression) else { throw Account.Problem(tr("Spotify ha cambiado su web y no se puede leer tu cuenta")) }
        let bundle = String(html[s].dropFirst(5).dropLast())

        let (ver, secret) = await totpSecret()
        let server = (try? await fetch("https://open.spotify.com/api/server-time")).flatMap { J(data: $0.data)["serverTime"].int64 } ?? Int64(Date().timeIntervalSince1970)
        let code = SpotifyAccount.totp(secret, server)
        let t = try await fetch("https://open.spotify.com/api/token?reason=init&productType=web-player&totp=\(code)&totpServer=\(code)&totpVer=\(ver)", ["Cookie": "sp_t=\(device); sp_dc=\(cookie)"])
        if t.code == 401 || t.code == 403 { throw SignedOut() }
        let tj = J(data: t.data)
        guard t.code == 200, let token = tj["accessToken"].str else { throw Account.Problem(tr("Spotify no ha dado acceso ({0})", t.code)) }
        if tj["isAnonymous"].exists, tj["isAnonymous"].bool { throw SignedOut() }

        let hashes = try await queryHashes(bundle)
        let js: [String: Any] = ["device_brand": "unknown", "device_model": "unknown", "os": "windows", "os_version": "NT 10.0", "device_id": device, "device_type": "computer"]
        let body: [String: Any] = ["client_data": ["client_version": version, "client_id": tj["clientId"].str ?? "", "js_sdk_data": js] as [String: Any]]
        let c = try await fetch("https://clienttoken.spotify.com/v1/clienttoken", ["Accept": "application/json", "Content-Type": "application/json"], body: jsonData(body))
        guard let ct = J(data: c.data)["granted_token"]["token"].str else { throw Account.Problem(tr("Spotify no ha dado acceso (client token)")) }
        let new = Session(token: token, clientToken: ct, version: version, hashes: hashes)
        session = new
        return new
    }

    /// El secreto más nuevo del reproductor web; si no se puede leer, uno conocido.
    private func totpSecret() async -> (Int, [Int]) {
        if let r = try? await fetch("https://code.thetadev.de/ThetaDev/spotify-secrets/raw/branch/main/secrets/secretDict.json"), r.code == 200, let d = J(data: r.data).dict,
           let newest = d.keys.compactMap(Int.init).max() {
            let l = J(d[String(newest)]).arr.compactMap(\.int)
            if !l.isEmpty { return (newest, l) }
        }
        return (61, [44, 55, 47, 42, 70, 40, 34, 114, 76, 74, 50, 111, 120, 97, 75, 76, 94, 102, 43, 69, 49, 120, 118, 80, 64, 78])
    }

    /// TOTP (RFC 6238: SHA-1, 30 s, 6 cifras) sobre el secreto ofuscado de Spotify.
    static func totp(_ secret: [Int], _ seconds: Int64) -> String {
        let key = secret.enumerated().map { String($0.element ^ ($0.offset % 33 + 9)) }.joined()
        let counter = withUnsafeBytes(of: UInt64(max(0, seconds) / 30).bigEndian) { Data($0) }
        let h = Array(HMAC<Insecure.SHA1>.authenticationCode(for: counter, using: SymmetricKey(data: Data(key.utf8))))
        let o = Int(h[19] & 0xF)
        let v = (UInt32(h[o] & 0x7F) << 24) | (UInt32(h[o + 1]) << 16) | (UInt32(h[o + 2]) << 8) | UInt32(h[o + 3])
        return String(format: "%06d", Int(v % 1_000_000))
    }

    /// Los códigos de las consultas de la web; se guardan mientras Spotify no la cambie.
    private func queryHashes(_ bundle: String) async throws -> [String: String] {
        let d = UserDefaults.standard
        if d.string(forKey: "sp_bundle") == bundle, let h = d.dictionary(forKey: "sp_hashes") as? [String: String], h.count == SpotifyAccount.operations.count { return h }
        let js = String(decoding: try await fetch(bundle).data, as: UTF8.self)
        var out: [String: String] = [:]
        for op in SpotifyAccount.operations { out[op] = SpotifyAccount.hash(op, in: js) }
        guard out["fetchPlaylist"] != nil, out["libraryV3"] != nil else { throw Account.Problem(tr("Spotify ha cambiado su web y no se puede leer tu cuenta. Prueba con Exportify")) }
        d.set(bundle, forKey: "sp_bundle")
        d.set(out, forKey: "sp_hashes")
        return out
    }

    static func hash(_ op: String, in js: String) -> String? {
        guard let r = js.range(of: "\"\(op)\",\"query\",\"") else { return nil }
        let h = String(js[r.upperBound...].prefix(64))
        return h.count == 64 && h.allSatisfy(\.isHexDigit) ? h : nil
    }

    private func query(_ op: String, _ variables: [String: Any]) async throws -> J {
        let s = try await connect()
        guard let hash = s.hashes[op] else { throw Account.Problem(tr("Spotify ha cambiado su web: falta una consulta")) }
        func enc(_ o: Any) -> String { String(decoding: jsonData(o), as: UTF8.self).addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "" }
        let ext: [String: Any] = ["persistedQuery": ["version": 1, "sha256Hash": hash] as [String: Any]]
        let url = "https://api-partner.spotify.com/pathfinder/v1/query?operationName=\(op)&variables=\(enc(variables))&extensions=\(enc(ext))"
        let headers = ["Authorization": "Bearer " + s.token, "Client-Token": s.clientToken, "Spotify-App-Version": s.version, "App-Platform": "WebPlayer", "Accept-Language": "en"]
        for attempt in 0..<4 {
            let r = try await fetch(url, headers)
            if r.code == 200 { return J(data: r.data) }
            if r.code == 401 { session = nil; throw SignedOut() }
            guard r.code == 429 || r.code >= 500 else { throw Account.Problem(tr("Spotify ha fallado ({0})", r.code)) }
            try await Task.sleep(nanoseconds: UInt64(700_000_000 * (attempt + 1)))
        }
        throw Account.Problem(tr("Spotify no responde; prueba en un rato"))
    }
}

// MARK: - Pantallas

/// La página de Spotify para entrar. La contraseña la escribes allí: la app solo recibe la sesión.
struct SpotifyLogin: UIViewRepresentable {
    let done: (String) -> Void

    func makeCoordinator() -> Watcher { Watcher(done) }
    func makeUIView(context: Context) -> WKWebView {
        let w = WKWebView()
        w.navigationDelegate = context.coordinator
        if let u = URL(string: "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F") { w.load(URLRequest(url: u)) }
        return w
    }
    func updateUIView(_ w: WKWebView, context: Context) {}

    final class Watcher: NSObject, WKNavigationDelegate {
        private var done: ((String) -> Void)?
        init(_ f: @escaping (String) -> Void) { done = f }
        func webView(_ w: WKWebView, didFinish navigation: WKNavigation!) {
            w.configuration.websiteDataStore.httpCookieStore.getAllCookies { [weak self] l in
                guard let c = l.first(where: { $0.name == "sp_dc" && ($0.domain == "spotify.com" || $0.domain.hasSuffix(".spotify.com")) && !$0.value.isEmpty }) else { return }
                DispatchQueue.main.async { self?.done?(c.value); self?.done = nil }
            }
        }
    }
}

struct SpotifyAccountView: View {
    /// La cuenta de YouTube Music en vez de la de Spotify.
    var yt = false
    @Environment(\.dismiss) private var dismiss
    @State private var signedIn = false
    @State private var ready = false
    @State private var list: [SpotifyAccount.Entry]?
    @State private var chosen = Set<String>()
    @State private var error: String?
    @State private var working: String?
    @State private var progress = 0.0
    @State private var job: Task<Void, Never>?

    var body: some View {
        Group {
            if !ready { Color.clear } else if !signedIn, yt {
                YtMusicLogin { c in
                    signedIn = true
                    Task { await YtMusicAccount.shared.start(c); await load() }
                }
            } else if !signedIn {
                SpotifyLogin { c in
                    signedIn = true
                    Task { await SpotifyAccount.shared.signIn(c); await load() }
                }
            } else { content }
        }
        .background(Color.panel.ignoresSafeArea())
        .navigationTitle(yt ? "YouTube Music" : tr("Tu cuenta de Spotify")).navigationBarTitleDisplayMode(.inline)
        .interactiveDismissDisabled(working != nil)
        .task {
            if !ready { signedIn = yt ? YtMusicAccount.signedIn : SpotifyAccount.signedIn; ready = true }
            if signedIn, list == nil { await load() }
        }
        .onDisappear { job?.cancel() }
    }

    private var content: some View {
        List {
            if let error { Text(error).font(.fig(14)).foregroundColor(Color(hex: 0xFF6B6B)).listRowBackground(Color.clear) }
            if let working {
                VStack(alignment: .leading, spacing: 8) {
                    Text(working).font(.fig(14)).foregroundColor(.white)
                    ProgressView(value: progress).tint(.accentGreen)
                    Text(tr("No cierres esta pantalla mientras se importa.")).font(.fig(13)).foregroundColor(.sub)
                }
                .listRowBackground(Color.elevated)
            }
            if let list {
                Section {
                    ForEach(list) { e in
                        Button { if chosen.contains(e.id) { chosen.remove(e.id) } else { chosen.insert(e.id) } } label: {
                            HStack(spacing: 12) {
                                if e.uri == nil { IconCover(icon: "heart.fill", colors: [Color(hex: 0x450AF5), Color(hex: 0x8E8EE5)], corner: 6).frame(width: 46, height: 46) } else { Cover(url: e.art, corner: 6).frame(width: 46, height: 46) }
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(e.name).font(.fig(16)).foregroundColor(.white).lineLimit(1)
                                    let sub = [e.owner, e.count.map(songsLabel) ?? ""].filter { !$0.isEmpty }.joined(separator: " · ")
                                    if !sub.isEmpty { Text(sub).font(.fig(13)).foregroundColor(.sub).lineLimit(1) }
                                }
                                Spacer()
                                Image(systemName: chosen.contains(e.id) ? "checkmark.circle.fill" : "circle").font(.system(size: 21)).foregroundColor(chosen.contains(e.id) ? .accentGreen : .sub)
                            }
                        }
                        .listRowBackground(Color.elevated).accessibilityAddTraits(chosen.contains(e.id) ? .isSelected : [])
                    }
                } header: {
                    Button(chosen.count == list.count ? tr("Quitar todas") : tr("Elegir todas")) { chosen = chosen.count == list.count ? [] : Set(list.map(\.id)) }.font(.fig(14, .bold)).foregroundColor(.accentGreen)
                }
                .disabled(working != nil)
                Button(yt ? tr("Cerrar sesión") : tr("Desvincular Spotify")) { Task { if yt { await YtMusicAccount.shared.forget() } else { await SpotifyAccount.shared.signOut() }; dismiss() } }
                    .font(.fig(15)).foregroundColor(Color(hex: 0xE35A5A)).listRowBackground(Color.elevated).disabled(working != nil)
            } else if error == nil { HStack { Spacer(); ProgressView().tint(.white); Spacer() }.listRowBackground(Color.clear) }
        }
        .scrollContentBackground(.hidden)
        .safeAreaInset(edge: .bottom) {
            if !chosen.isEmpty, working == nil {
                Button { job = Task { await run() } } label: {
                    Text(chosen.count == 1 ? tr("Importar 1 lista") : tr("Importar {0} listas", chosen.count)).font(.fig(16, .bold)).foregroundColor(.black).frame(maxWidth: .infinity).padding(.vertical, 14).background(Capsule().fill(Color.accentGreen))
                }
                .buttonStyle(Bounce()).padding(.horizontal, 20).padding(.vertical, 10)
            }
        }
    }

    private func failed(_ e: Error) async {
        if Task.isCancelled { return }
        error = e.localizedDescription
        if e is YtMusicAccount.SignedOut { await YtMusicAccount.shared.forget(); signedIn = false; list = nil }
        if e is SpotifyAccount.SignedOut {
            await SpotifyAccount.shared.signOut()
            signedIn = false
            list = nil
        }
    }

    private func load() async {
        error = nil
        do { list = yt ? try await YtMusicAccount.shared.library() : try await SpotifyAccount.shared.library() } catch { await failed(error) }
    }

    private func run() async {
        guard let list else { return }
        error = nil
        UIApplication.shared.isIdleTimerDisabled = true
        defer { UIApplication.shared.isIdleTimerDisabled = false; working = nil }
        let todo = list.filter { chosen.contains($0.id) }, lib = Library.shared
        var total = 0, missing = 0
        for (i, e) in todo.enumerated() {
            let head = todo.count > 1 ? "\(i + 1) de \(todo.count) · \(e.name)" : e.name
            working = head + tr(" · leyendo…")
            progress = 0
            do {
                let songs: [Song], lost: Int
                if yt {
                    // Las de YouTube Music ya son las mismas canciones: no hay que buscarlas
                    let r = try await YtMusicAccount.shared.songs(e.uri) { n in
                        working = head + " · " + songsLabel(n)
                        progress = Double(n) / Double(max(n, e.count ?? n * 2, 1))
                    }
                    (songs, lost) = (r.songs, r.gone)
                } else {
                    let items = try await SpotifyAccount.shared.tracks(e)
                    if items.isEmpty { chosen.remove(e.id); continue }
                    let r = try await SpotifyImporter.match(items, name: e.name, note: nil) { d, t in
                        working = head + " · \(d) de \(t)"
                        progress = Double(d) / Double(max(1, t))
                    }
                    (songs, lost) = (r.songs, items.count - r.songs.count)
                }
                if songs.isEmpty { chosen.remove(e.id); continue }
                if Task.isCancelled { return }
                if e.uri == nil {
                    for s in songs.reversed() where !lib.isLiked(s.id) { lib.setLiked(s, true) }
                } else if let p = lib.playlists.first(where: { $0.name == e.name }) {
                    let have = Set(p.songs.map(\.id))
                    lib.add(songs.filter { !have.contains($0.id) }, to: p.id)
                } else { lib.create(e.name, songs: songs) }
                total += songs.count
                missing += lost
                chosen.remove(e.id)
            } catch { await failed(error); return }
        }
        Toast.shared.show(tr("Importadas ") + songsLabel(total) + (missing > 0 ? tr(" · {0} repetidas o no encontradas", missing) : ""))
        dismiss()
    }
}
