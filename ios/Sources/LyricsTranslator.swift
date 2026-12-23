import Foundation

/// Con la app en inglés, la letra traducida debajo de cada frase; en español no existe ni el botón. Traduce el traductor
/// de Google: recibe solo el texto de la letra (ni quién eres ni qué canción es). Cada canción se traduce una vez y queda
/// guardada. Igual que en Android y en el PC.
enum LyricsTranslator {
    static var offered: Bool { Lang.en }

    private static func file(_ id: String) -> URL? {
        guard let d = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first?.appendingPathComponent("translations", isDirectory: true) else { return nil }
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d.appendingPathComponent("\(id)-en.json")
    }

    /// La letra con su traducción; la misma si ya está en inglés; nil si no se ha podido.
    static func add(_ id: String, _ lyrics: Lyrics) async -> Lyrics? {
        let source: [String] = lyrics.synced.isEmpty ? lyrics.plain.components(separatedBy: "\n") : lyrics.synced.map { l in
            [l.text, l.backing.map(\.text).joined().trimmingCharacters(in: .whitespaces)].filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }.joined(separator: " · ")
        }
        var seen = Set<String>()
        let unique = source.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { t in t.contains(where: \.isLetter) && seen.insert(t).inserted }
        if unique.isEmpty { return lyrics }
        let f = file(id)
        var known = f.flatMap { try? Data(contentsOf: $0) }.flatMap { try? JSONDecoder().decode([String: String].self, from: $0) } ?? [:]
        let missing = unique.filter { known[$0] == nil }
        for part in chunks(missing) {
            guard let out = await ask(part) else { return nil }
            for (a, b) in zip(part, out) { known[a] = b }
        }
        if !missing.isEmpty, let f { try? JSONEncoder().encode(known).write(to: f, options: .atomic) }
        func of(_ t: String) -> String? {
            guard let e = known[t.trimmingCharacters(in: .whitespacesAndNewlines)], !e.isEmpty, key(e) != key(t) else { return nil }
            return e
        }
        var r = lyrics
        if lyrics.synced.isEmpty { r.plain = source.map { t in of(t).map { "\(t)\n\($0)\n" } ?? t }.joined(separator: "\n") } else {
            for i in r.synced.indices { r.synced[i].alt = of(source[i]) }
        }
        return r
    }

    private static func key(_ s: String) -> String { s.lowercased().filter { $0.isLetter || $0.isNumber } }

    static func chunks(_ lines: [String], limit: Int = 1800) -> [[String]] {
        var out: [[String]] = [], size = 0
        for l in lines {
            if out.isEmpty || size + l.count > limit { out.append([]); size = 0 }
            out[out.count - 1].append(l); size += l.count + 1
        }
        return out
    }

    private static func ask(_ lines: [String]) async -> [String]? {
        var ok = CharacterSet.alphanumerics; ok.insert(charactersIn: "-._~")
        guard let u = URL(string: "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=en&dt=t"),
              let q = lines.joined(separator: "\n").addingPercentEncoding(withAllowedCharacters: ok),
              let (code, data) = try? await HTTP.request(u, method: "POST", headers: ["User-Agent": "Mozilla/5.0", "Content-Type": "application/x-www-form-urlencoded;charset=utf-8"], body: Data(("q=" + q).utf8)),
              code == 200 else { return nil }
        return read(data, lines.count)
    }

    /// La respuesta viene en trozos; juntos tienen los mismos renglones que se mandaron.
    static func read(_ data: Data, _ count: Int) -> [String]? {
        guard let a = try? JSONSerialization.jsonObject(with: data) as? [Any], let parts = a.first as? [Any] else { return nil }
        var text = parts.compactMap { ($0 as? [Any])?.first as? String }.joined()
        while text.hasSuffix("\n") { text.removeLast() }
        let out = text.components(separatedBy: "\n").map { $0.trimmingCharacters(in: .whitespaces) }
        return out.count == count ? out : nil
    }
}
