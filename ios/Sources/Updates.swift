import CryptoKit
import Foundation
import SwiftUI
import UIKit

/// Avisa cuando hay versión nueva. iOS no deja que una app se instale a sí misma: se abre SideStore o
/// AltStore si está, y si no, se enseña cómo ponerla. Solo se hace caso a lo firmado por el autor.
@MainActor
final class Updates: ObservableObject {
    static let shared = Updates()

    struct Version: Equatable {
        let code: Int
        let name: String
        let notes: String
        let file: String
    }

    @Published private(set) var available: Version?
    @Published private(set) var status = ""
    @Published var asking = false

    static var code: Int { Int(Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "") ?? 0 }
    static var name: String { Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "" }

    nonisolated static func verify(_ data: Data, pub: String) -> J? {
        let j = J(data: data)
        guard let m = Data(base64Encoded: j["m"].str ?? ""), let s = Data(base64Encoded: j["s"].str ?? ""), let der = Data(base64Encoded: pub),
              let key = try? P256.Signing.PublicKey(derRepresentation: der), let sig = try? P256.Signing.ECDSASignature(derRepresentation: s),
              key.isValidSignature(sig, for: m) else { return nil }
        return J(data: m)
    }

    /// [open]: la app se acaba de abrir o volver a primer plano.
    func check(ask: Bool, open: Bool = false) async {
        guard !ReleaseConfig.url.isEmpty, let u = URL(string: "\(ReleaseConfig.url)/\(ReleaseConfig.path)/version.json") else {
            status = tr("Las actualizaciones aún no están activadas")
            return
        }
        guard let (c, d) = try? await HTTP.request(u), c == 200, let m = Updates.verify(d, pub: ReleaseConfig.pub) else {
            status = tr("No se ha podido comprobar")
            return
        }
        let i = m["ios"]
        guard let code = i["code"].int, code > Updates.code, let n = i["name"].str, let f = i["parts"][0].str, f.range(of: "^[a-z0-9.]+$", options: .regularExpression) != nil else {
            status = tr("Tienes la última versión ({0})", Updates.name)
            return
        }
        available = Version(code: code, name: n, notes: (Lang.en ? m["notes_en"].str : nil) ?? m["notes"].str ?? "", file: f)
        status = tr("Hay una versión nueva: {0}", n)
        // Cada vez que se abre la app, mientras haya versión nueva, vuelve a salir el aviso
        if ask || open { asking = true }
    }

    /// Guía para actualizar en el iPhone (página web del servidor).
    var guide: URL? { URL(string: "\(ReleaseConfig.url)/ayuda/iphone") }

    var source: String { "\(ReleaseConfig.url)/\(ReleaseConfig.path)/fuente.json" }
    var ipa: String { "\(ReleaseConfig.url)/\(ReleaseConfig.path)/\(available?.file ?? "")" }

    /// SideStore o AltStore, si están instaladas.
    var store: URL? {
        let q = source.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? ""
        for s in ["sidestore", "altstore"] {
            if let u = URL(string: "\(s)://source?url=\(q)"), UIApplication.shared.canOpenURL(u) { return u }
        }
        return nil
    }
}

/// "Este dispositivo está usando AgommMusic": un código al azar, el tipo y la versión. Nada más.
@MainActor
final class Presence: ObservableObject {
    static let shared = Presence()
    private var timer: Task<Void, Never>?
    private var visible = false

    /// iOS da un nombre genérico («iPhone») a las apps: en ese caso se usa el modelo.
    static let deviceName: String = {
        let n = UIDevice.current.name
        if n != "iPhone", !n.isEmpty { return String(n.prefix(40)) }
        var u = utsname()
        uname(&u)
        let m = withUnsafeBytes(of: &u.machine) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) }
        return m.isEmpty ? "iPhone" : m
    }()

    func scene(_ active: Bool) { visible = active; start() }

    private func start() {
        #if targetEnvironment(simulator)
        return // las pruebas no cuentan como usuarios
        #else
        guard timer == nil, Demo.screen == nil else { return }
        timer = Task {
            try? await Task.sleep(nanoseconds: 4_000_000_000)
            while !Task.isCancelled {
                if self.visible || Player.shared.isPlaying { await self.send() }
                try? await Task.sleep(nanoseconds: 290_000_000_000)
            }
        }
        #endif
    }

    private func send() async {
        guard !ReleaseConfig.url.isEmpty, let u = URL(string: ReleaseConfig.url + "/ping") else { return }
        let d = UserDefaults.standard
        let id = d.string(forKey: "presence_id") ?? UUID().uuidString.lowercased()
        d.set(id, forKey: "presence_id")
        let o: [String: Any] = ["id": id, "kind": "iphone", "ver": Updates.name, "name": Presence.deviceName]
        let body = jsonData(o), ts = String(nowMs())
        let sig = HMAC<SHA256>.authenticationCode(for: Data((ts + "\n").utf8) + body, using: SymmetricKey(data: Data(ReleaseConfig.key.utf8))).map { String(format: "%02x", $0) }.joined()
        if let (c, data) = try? await HTTP.request(u, method: "POST", headers: ["x-agomm": ts + "." + sig, "Content-Type": "application/json"], body: body, timeout: 10), c == 200 {
            Notices.shared.received(J(data: data)["msgs"].arr)
        }
    }
}
