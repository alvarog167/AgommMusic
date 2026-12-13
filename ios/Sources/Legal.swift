import UIKit

/// Páginas legales y de licencias (las sirve el servidor).
enum Legal {
    static let base = "https://music.gomezcloud.es/ayuda/"
    static let privacy = base + "privacidad.html"
    static let terms = base + "condiciones.html"
    static let licenses = base + "licencias.html"

    static func open(_ url: String) {
        guard let u = URL(string: url) else { return }
        DispatchQueue.main.async { UIApplication.shared.open(u) }
    }
}
