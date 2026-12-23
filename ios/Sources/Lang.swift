import Foundation

/// El idioma de la app: español o inglés. Si no se elige, el del iPhone (español también para el catalán, el gallego
/// y el euskera; inglés para los demás). Los textos se escriben en español dentro de `tr("…")` y el inglés sale de
/// `en.json`, que se hace en AgommRelease/idiomas.
enum Lang {
    /// "es", "en" o "" (el del iPhone).
    private(set) static var chosen = ProcessInfo.processInfo.environment["AGOMM_LANG"] ?? UserDefaults.standard.string(forKey: "lang") ?? ""
    static var en: Bool {
        if chosen == "en" { return true }
        if chosen == "es" { return false }
        return device
    }
    private static let device: Bool = {
        let l = (Locale.preferredLanguages.first ?? "es").lowercased()
        return !["es", "ca", "gl", "eu"].contains(String(l.prefix { $0 != "-" && $0 != "_" }))
    }()
    /// Para escribir fechas y cantidades.
    static var locale: Locale { Locale(identifier: en ? "en_US" : "es_ES") }
    static func choose(_ v: String) { chosen = v; UserDefaults.standard.set(v, forKey: "lang") }

    private static let words: [String: String] = {
        guard let u = Bundle.main.url(forResource: "en", withExtension: "json"), let d = try? Data(contentsOf: u) else { return [:] }
        return (try? JSONSerialization.jsonObject(with: d)) as? [String: String] ?? [:]
    }()
    /// La traducción, con los espacios de los lados tal cual; si no está, el español.
    static func english(_ s: String) -> String {
        if let e = words[s] { return e }
        let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let e = words[t], let r = s.range(of: t) else { return s }
        return s.replacingCharacters(in: r, with: e)
    }
    /// La inicial de un día de la semana (1 = domingo).
    static func day(_ d: Int) -> String { (en ? ["S", "M", "T", "W", "T", "F", "S"] : ["D", "L", "M", "X", "J", "V", "S"])[d - 1] }
}

/// El texto en el idioma de la app; `{0}`, `{1}`… son los huecos que se rellenan con `args`.
func tr(_ s: String, _ args: Any...) -> String {
    let t = Lang.en ? Lang.english(s) : s
    if args.isEmpty { return t }
    var out = "", rest = Substring(t)
    while let a = rest.firstIndex(of: "{") {
        out += rest[..<a]
        let after = rest.index(after: a)
        if let b = rest[after...].firstIndex(of: "}"), let n = Int(rest[after..<b]) {
            if n < args.count { out += "\(args[n])" }
            rest = rest[rest.index(after: b)...]
        } else { out += "{"; rest = rest[after...] }
    }
    return out + rest
}
