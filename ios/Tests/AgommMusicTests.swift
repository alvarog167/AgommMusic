import AVFoundation
import CryptoKit
import XCTest
@testable import AgommMusic

/// Comprueba que el iPhone entiende lo que cifra AgommMusic para Windows (datos generados por el PC).
final class AgommMusicTests: XCTestCase {
    override func setUp() { Lang.choose("es") }

    func testIdioma() {
        XCTAssertEqual(tr("{0} canciones", 3), "3 canciones")
        Lang.choose("en")
        XCTAssertEqual(tr("{0} canciones", 3), "3 songs")
        XCTAssertEqual(tr(" · desde "), " · from ")
        XCTAssertEqual(tr("Añadidas {0} de {1} a {2}", "{1}", "B", "C"), "Added {1} from B to C")
        XCTAssertEqual(tr("Esto no está"), "Esto no está")
        XCTAssertEqual(Lang.day(4), "W")
        Lang.choose("es")
        XCTAssertEqual(tr("Descargas"), "Descargas")
    }

    func testTraducirLetra() async throws {
        XCTAssertEqual(LyricsTranslator.chunks(["aa", "bb", "cc"], limit: 5), [["aa", "bb"], ["cc"]])
        XCTAssertEqual(LyricsTranslator.read(Data(#"[[["Hello\n","Hola\n"],["world","mundo"]],null,"es"]"#.utf8), 2), ["Hello", "world"])
        let l = Lyrics(synced: [LyricLine(id: 0, time: 0, text: "Quiero bailar contigo"), LyricLine(id: 1, time: 2, text: "Oh")], plain: "")
        let r = await LyricsTranslator.add("prueba-\(UUID().uuidString)", l)
        print("AUDIO traducción:", r?.synced.map { $0.alt ?? "-" } ?? [])
    }

    private let token = "clavedeprueba1234567890"

    func testAbreLoDelPC() {
        let j = Seal.open(token, "A1:ytnc7+wuXiFqCoELbw8vYK/bcN7YkL6JlXGRE07EVdr5dme7O/Xx1HAQ7lcO6CP/2IKIBQgItC9SrTvZ9AFkAIUTUbMgZSI2+8iqe56TZP3i2zbJzA1S2Scs+S86sFug3sQf4d0aEyyYo0SvvsGaZYo2rE9BE5iMGDZuvsU/szgsykSW")
        XCTAssertEqual(j?["id"].str, "abc")
        XCTAssertEqual(j?["body"]["txt"].str, "ñandú ♪")
        XCTAssertEqual(j?["body"]["big"].str?.count, 3000)
        XCTAssertNil(Seal.open("otraclave", "A1:ytnc7+wuXiFqCoELbw8vYK/bcN7YkL6JlXGRE07EVdr5dme7O/Xx1HAQ7lcO6CP/2IKIBQgItC9SrTvZ9AFkAIUTUbMgZSI2+8iqe56TZP3i2zbJzA1S2Scs+S86sFug3sQf4d0aEyyYo0SvvsGaZYo2rE9BE5iMGDZuvsU/szgsykSW"))
    }

    func testIdaYVuelta() throws {
        let s = try XCTUnwrap(Seal.seal(token, ["id": "x", "body": ["n": 5, "t": "áé"] as [String: Any]]))
        XCTAssertEqual(Seal.open(token, s)?["body"]["t"].str, "áé")
    }

    func testGzip() throws {
        XCTAssertEqual(Seal.crc32(Data("123456789".utf8)), 0xCBF43926)
        let d = Data(String(repeating: "hola ", count: 5000).utf8)
        let z = try XCTUnwrap(Seal.gzip(d))
        XCTAssertEqual(Seal.gunzip(z), d)
    }

    /// La huella de la contraseña tiene que ser idéntica a la de Android y el PC (si no, no se podría entrar).
    func testHuellaContrasena() {
        XCTAssertEqual(Account.pwHash(" Movil@Prueba.test ", "clave12345ñ"), "006fb740c86a1e9e09e78517f7c7162a6fb4e98943f0e67c517aa0c5050db9e2")
        XCTAssertTrue(Account.sign("/acc/lib").range(of: "^[0-9]+[.][0-9a-f]{64}$", options: .regularExpression) != nil)
    }

    /// Vincular con la cuenta (sin QR): la misma clave que calcula el PC (vector generado aparte).
    func testVinculoCuenta() throws {
        let priv = try P256.KeyAgreement.PrivateKey(rawRepresentation: XCTUnwrap(Data(base64Encoded: "wPMbUbfF/oCTvKYyW6IZAwDkz4smur+lc0Uvuqgc4Wc=")))
        let mine = priv.publicKey.derRepresentation.base64EncodedString()
        XCTAssertEqual(mine, "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEvwom3SDBGvXPr+MiqusaTr+L7VEr7GK+HKIURyh8d4dnxD1LZoReWrsd9lS6KOIZ9EOSab0niBt44U7XQzIplg==")
        XCTAssertEqual(Seal.pairSecret(priv, mine: mine, qr: PcLink.accountLabel, pc: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAER7lH7c0R3FlA1rM6mfuxuIdml6rqhH/WlIzbujUeeb/RG9jMQB7R0+Qg/t14zLi7xq37DJJsxyoYH4hv5GCAXQ=="), "21371728e635157b0898b93061413e45e3e683f99099df212108f284dc495076")
    }

    func testBuzon() { XCTAssertEqual(Seal.topic(token, "p"), "agm924e9aa48775861d642df422dbb1p") }

    func testVinculo() throws {
        let priv = try P256.KeyAgreement.PrivateKey(rawRepresentation: XCTUnwrap(Data(base64Encoded: "5kZ8dugvoBiTzqoRNvjkrRE4L1oZZFeyn4AbTN25xh0=")))
        XCTAssertEqual(priv.publicKey.derRepresentation.base64EncodedString(), "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEKEK7rQzL8VVCkV6rc9OslH44VBRORBjpEfJmHpRhskY5Kd86jrIfVAu8XcUh/qafFS8WxXQl9nNOaEYr9UBjtA==")
        XCTAssertEqual(Seal.pairSecret(priv, mine: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEKEK7rQzL8VVCkV6rc9OslH44VBRORBjpEfJmHpRhskY5Kd86jrIfVAu8XcUh/qafFS8WxXQl9nNOaEYr9UBjtA==", qr: "qrdeprueba1234567890", pc: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE6+dvWGyNt6dJ7Zr2ml0gTENZXQaw0LH0bYd4VTEMsDuJnWWYYANaia7A0a9dZPVkfYghbJIbeIGzRkLg3UDzSA=="), "75c2ba4c9a8f211ae0c5e1f1d4eca786043bc516e4119e853b14c5985f822a09")
    }

    @MainActor
    func testQR() {
        XCTAssertEqual(PcLink.parse("agomm://link?v=3&h=192.168.7.20,8.8.8.8&p=47821&t=abcdefghij1234567890&n=Mi+PC")?.hosts, ["192.168.7.20"])
        XCTAssertEqual(PcLink.parse("agomm://link?v=3&h=192.168.7.20&p=47821&t=abcdefghij1234567890&n=Mi+PC")?.name, "Mi PC")
        XCTAssertNil(PcLink.parse("agomm://link?v=3&h=8.8.8.8&p=47821&t=abcdefghij1234567890"))
        XCTAssertNil(PcLink.parse("agomm://link?h=192.168.7.20&p=47821&t=abcdefghij1234567890"))
    }

    func testCancionPeligrosa() {
        XCTAssertNil(Song(json: J(["id": "../../x", "t": "a"])))
        XCTAssertEqual(Song(json: J(["id": "dQw4w9WgXcQ", "t": "a", "th": "http://192.168.1.1/a"]))?.thumb, Song.thumb("dQw4w9WgXcQ"))
    }

    func testNombres() {
        XCTAssertEqual(Downloads.fileName(Song(id: "abc123", title: "A: B / C?", artist: "Yo", thumb: "")), "Yo - A B C")
        XCTAssertEqual(primaryArtistName("Bad Bunny ft. Chencho, Jhay"), "Bad Bunny")
    }

    func testLetra() {
        let l = LyricsAPI.parse("[00:12.50]Hola\n[01:02.00]Adiós")
        XCTAssertEqual(l.map(\.time), [12.5, 62])
    }

    func testEnlace() {
        let s = [Song(id: "dQw4w9WgXcQ", title: "", artist: "", thumb: "")]
        let p = SharedPlaylist.parse("mira " + SharedPlaylist.link("Mi lista ñ", s))
        XCTAssertEqual(p?.0, "Mi lista ñ")
        XCTAssertEqual(p?.1, ["dQw4w9WgXcQ"])
    }

    func testEnlaceCompartido() {
        let id = "aB3dE5gH7j", key = "0123456789abcdEF"
        XCTAssertEqual(SharedPlaylist.parseShare("Mira:\nhttps://music.gomezcloud.es/p/\(id)"), SharedPlaylist.Ref(id: id, key: nil))
        XCTAssertEqual(SharedPlaylist.parseShare("https://music.gomezcloud.es/p/\(id)?c=\(key) ven"), SharedPlaylist.Ref(id: id, key: key))
        XCTAssertEqual(SharedPlaylist.parseShare("agomm://p/\(id)?c=\(key)"), SharedPlaylist.Ref(id: id, key: key))
        XCTAssertNil(SharedPlaylist.parseShare("https://otra.web/p/\(id)"))
        XCTAssertNil(SharedPlaylist.parseShare("https://music.gomezcloud.es/p/\(id)XX"))
        XCTAssertNil(SharedPlaylist.parseShare("agomm://link?v=3&h=192.168.7.20"))
    }

    /// La biblioteca de la cuenta marca cuáles son compartidas, y deja de marcarlas cuando ya no lo son.
    @MainActor
    func testBibliotecaCompartida() {
        let s = AccountSync.shared
        defer { s.wipeLocal() }
        let song = #"{"id":"dQw4w9WgXcQ","t":"a","a":"b","th":""}"#
        s.applySnapshot(J(text: #"{"playlists":[{"id":"mia1","name":"Mía","songs":[]},{"id":"sh01","name":"Todos","sh":{"id":"aB3dE5gH7j","own":false,"n":3},"songs":[\#(song)]}]}"#))
        let id = s.localShared("aB3dE5gH7j")
        XCTAssertEqual(id.flatMap { Library.shared.playlist($0) }?.songs.count, 1)
        XCTAssertEqual(id.flatMap { s.shareInfo($0) }?.label, "Colaborativa · 3 personas")
        XCTAssertEqual(id.flatMap { s.shareInfo($0) }?.own, false)
        XCTAssertEqual(s.shares.count, 1)
        s.applySnapshot(J(text: #"{"playlists":[{"id":"sh01","name":"Todos","songs":[\#(song)]}]}"#))
        XCTAssertNil(s.localShared("aB3dE5gH7j"))
        XCTAssertEqual(Library.shared.playlists.map(\.id), [id].compactMap { $0 }, "conserva su número")
    }

    func testTuAno() throws {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = try XCTUnwrap(TimeZone(identifier: "Europe/Madrid"))
        func play(_ id: String, _ artist: String, _ y: Int, _ m: Int, _ d: Int, _ h: Int, min: Int64) throws -> PlayEvent {
            let t = try XCTUnwrap(cal.date(from: DateComponents(year: y, month: m, day: d, hour: h)))
            return PlayEvent(song: Song(id: id, title: id, artist: artist, thumb: ""), at: Int64(t.timeIntervalSince1970 * 1000), ms: min * 60_000, pc: false)
        }
        let r = YearRecap([
            try play("vieja1", "Queen", 2025, 12, 31, 23, min: 500),
            try play("cancion1", "Rosalía", 2026, 1, 1, 0, min: 3),
            try play("cancion1", "Rosalía", 2026, 7, 4, 20, min: 3),
            try play("cancion2", "Quevedo, Rosalía", 2026, 7, 4, 21, min: 10),
            try play("nueva1", "Queen", 2027, 1, 1, 0, min: 500),
        ], year: 2026, calendar: cal)
        XCTAssertEqual(r.minutes, 16)
        XCTAssertEqual(r.plays, 3)
        XCTAssertEqual(r.artists.map(\.name), ["Quevedo", "Rosalía"])
        XCTAssertEqual(r.songs.first?.song.id, "cancion1")
        XCTAssertEqual(r.songs.first?.plays, 2)
        XCTAssertEqual(r.bestMonth, 6)
        XCTAssertEqual(r.bestDayMinutes, 13)
        XCTAssertEqual(r.moment, 2)
        XCTAssertEqual(r.playlist.map(\.id), ["cancion1", "cancion2"])
        XCTAssertEqual(YearRecap.current(try XCTUnwrap(cal.date(from: DateComponents(year: 2027, month: 1, day: 15))), cal), 2026)
        XCTAssertEqual(YearRecap.current(try XCTUnwrap(cal.date(from: DateComponents(year: 2026, month: 12, day: 22))), cal), 2026)
        XCTAssertEqual(YearRecap([], year: 2026).plays, 0)
        XCTAssertEqual(r.days.values.sorted(), [3, 13])
        // El año sale solo por la fecha, y los anteriores con al menos una hora se pueden seguir viendo
        let all = [try play("vieja1", "Queen", 2024, 5, 1, 12, min: 59), try play("vieja2", "Queen", 2025, 5, 1, 12, min: 60), try play("cancion1", "Rosalía", 2026, 7, 4, 20, min: 90)]
        func years(_ y: Int, _ m: Int) throws -> [Int] { YearRecap.years(all, try XCTUnwrap(cal.date(from: DateComponents(year: y, month: m, day: 15))), cal) }
        XCTAssertEqual(try years(2026, 12), [2026, 2025])
        XCTAssertEqual(try years(2027, 1), [2026, 2025])
        XCTAssertEqual(try years(2027, 2), [2027, 2026, 2025])
        XCTAssertEqual(try years(2031, 6), [2031, 2026, 2025])
        XCTAssertEqual(YearRecap(all, year: nil, calendar: cal).plays, 3, "«Desde siempre» las cuenta todas")
    }

    func testArtistas() {
        XCTAssertEqual(splitArtists("Bad Bunny, Jhay Cortez & Chencho"), ["Bad Bunny", "Jhay Cortez", "Chencho"])
        XCTAssertEqual(splitArtists("Luis Fonsi ft. Daddy Yankee"), ["Luis Fonsi", "Daddy Yankee"])
        XCTAssertEqual(splitArtists("Charli XCX"), ["Charli XCX"])
        XCTAssertEqual(artistKey("RosalíaVEVO"), "rosalia")
        XCTAssertEqual(artistKey("Rosalía, Quevedo"), "rosalia")
    }

    func testLetraPorPalabras() throws {
        let j = J(text: #"{"type":"Word","metadata":{"totalDuration":"3:20.5","agents":{"v1":{"type":"person"},"v2":{"type":"person"}}},"lyrics":[{"time":1000,"duration":900,"text":"Hola mundo","element":{"singer":"v1"},"syllabus":[{"time":1000,"duration":400,"text":"Hola "},{"time":1400,"duration":500,"text":"mundo"},{"time":1500,"duration":300,"text":"(eh)","isBackground":true}]},{"time":3000,"duration":500,"text":"Adiós","element":{"singer":"v2"},"syllabus":[{"time":3000,"duration":500,"text":"Adiós"}]}]}"#)
        let c = try XCTUnwrap(LyricsAPI.parseWords(j))
        XCTAssertEqual(c.duration, 200.5, accuracy: 0.01)
        XCTAssertEqual(c.synced.map(\.text), ["Hola mundo", "Adiós"])
        XCTAssertEqual(c.synced.map(\.duet), [false, true])
        XCTAssertEqual(c.synced[0].backing.map(\.text), ["(eh)"])
        XCTAssertEqual(c.synced[0].words[1].start, 1.4, accuracy: 0.001)
        let other = LyricsAPI.Candidate(duration: 201, synced: LyricsAPI.parse("[00:01.00]Hola mundo"), plain: "Hola mundo")
        XCTAssertEqual(LyricsAPI.pick(c, [other], 200)?.byWord, true)
        XCTAssertEqual(LyricsAPI.pick(c, [other], 260)?.byWord, false, "es de otra versión de la canción")
        XCTAssertEqual(LyricRow.light(c.synced[0].words[0], 0.5), 0.35, accuracy: 0.001)
        XCTAssertEqual(LyricRow.light(c.synced[0].words[0], 2), 1, accuracy: 0.001)
    }

    func testCSV() throws {
        let i = try CSV.exportify("\u{FEFF}\"Track URI\",\"Track Name\",\"Artist Name(s)\",\"Duration (ms)\"\r\nspotify:track:x,\"Hola, \"\"tú\"\"\",\"Rosalía;Quevedo\",201000\r\n")
        XCTAssertEqual(i.count, 1)
        XCTAssertEqual(i.first?.title, "Hola, \"tú\"")
        XCTAssertEqual(i.first?.artist, "Rosalía, Quevedo")
        XCTAssertEqual(i.first?.seconds, 201)
        XCTAssertThrowsError(try CSV.exportify("a,b\n1,2"))
    }

    func testCodigoBlend() {
        XCTAssertEqual(Blend.code(in: "ven https://music.gomezcloud.es/b/abcd1234"), "ABCD1234")
        XCTAssertEqual(Blend.code(in: "agomm://b/ABCD1234"), "ABCD1234")
        XCTAssertNil(Blend.code(in: "https://otra.web/b/ABCD1234"))
        XCTAssertNil(Blend.code(in: "agomm://p/aB3dE5gH7j"))
        XCTAssertEqual(Blend.normalize("abcd-12 34"), "ABCD1234")
    }

    @MainActor
    func testMezclaBlend() throws {
        let j = J(text: #"{"id":"b1","me":"Ana","friend":"Lucas","mine":{"top":[{"id":"comun001","t":"C","a":"Rosalía","n":9},{"id":"mia00001","t":"M","a":"Queen","n":3}],"likes":[]},"theirs":{"top":[{"id":"comun001","t":"C","a":"Rosalía","n":5},{"id":"suya0001","t":"S","a":"Quevedo","n":4}],"likes":[]}}"#)
        let b = try XCTUnwrap(Blend.info(j))
        let m = Blend.mix(b, day: 20_000)
        XCTAssertEqual(m.songs.first?.id, "comun001")
        XCTAssertEqual(Set(m.songs.map(\.id)), ["comun001", "mia00001", "suya0001"])
        XCTAssertEqual(m.from["comun001"], .both)
        XCTAssertEqual(m.from["mia00001"], .me)
        XCTAssertEqual(m.from["suya0001"], .friend)
        XCTAssertEqual(m.shared, ["Rosalía"])
        XCTAssertEqual(m.match, 86) // raíz de 45 / (√90 · √41)
        XCTAssertEqual(Blend.mix(b, day: 20_000).songs, m.songs, "el mismo día, la misma mezcla")
    }

    func testEstrenos() {
        let r = [Release(id: "a", title: "", year: 2026, isSingle: true, thumb: nil), Release(id: "b", title: "", year: 2026, isSingle: true, thumb: nil), Release(id: "c", title: "", year: 2010, isSingle: false, thumb: nil)]
        XCTAssertEqual(NewReleases.fresh(r, seen: nil, year: 2026).count, 0, "la primera vez no avisa")
        XCTAssertEqual(NewReleases.fresh(r, seen: ["a"], year: 2026).map(\.id), ["b"])
    }

    func testListasHechas() {
        let now = Date(timeIntervalSince1970: 1_790_000_000), ms = Int64(now.timeIntervalSince1970 * 1000), day: Int64 = 86_400_000
        func play(_ n: Int, _ ago: Int64) -> PlayEvent { PlayEvent(song: Song(id: "cancion\(n)", title: "", artist: "x", thumb: ""), at: ms - ago, ms: 60_000, pc: false) }
        let recent = (0..<10).flatMap { n in [play(n, day), play(n, 2 * day)] }
        let old = (20..<30).flatMap { n in (0..<3).map { play(n, (200 + Int64($0)) * day) } }
        let m = Recommender.made(from: old + recent, now: now)
        XCTAssertEqual(m.map(\.id), ["ahora", "repeticion", "capsula"])
        XCTAssertEqual(Set(m[2].songs.map(\.id)), Set((20..<30).map { "cancion\($0)" }))
        XCTAssertTrue(Recommender.made(from: [], now: now).isEmpty)
    }

    /// El ecualizador sube lo que toca y el limitador no deja que sature.
    func testSonido() {
        func level(_ hz: Double, _ amp: Double, eq: [Double]?, leveled: Bool) -> (rms: Double, peak: Double) {
            let s = SoundSettings()
            s.set(eq: eq, level: leveled)
            let p = SoundProcessor(rate: 44100, settings: s)
            let n = 44100 * 3
            let w: Double = 2 * Double.pi * hz / 44100
            var l: [Float] = (0..<n).map { (i: Int) -> Float in Float(amp * sin(w * Double(i))) }
            var r = l
            l.withUnsafeMutableBufferPointer { a in r.withUnsafeMutableBufferPointer { b in p.process([a.baseAddress!, b.baseAddress!], stride: 1, frames: n) } }
            let tail = l.suffix(44100).map(Double.init)
            return (sqrt(tail.reduce(0) { $0 + $1 * $1 } / 44100), l.map { Double(abs($0)) }.max() ?? 0)
        }
        func db(_ a: Double, _ b: Double) -> Double { 20 * log10(a / b) }
        let flat = level(1000, 0.05, eq: [0, 0, 0, 0, 0], leveled: false).rms
        XCTAssertEqual(db(flat, 0.05 / sqrt(2)), 0, accuracy: 0.05, "plano no cambia nada")
        XCTAssertEqual(db(level(910, 0.05, eq: [0, 0, 6, 0, 0], leveled: false).rms, flat), 6, accuracy: 0.3)
        XCTAssertGreaterThan(db(level(40, 0.05, eq: [9, 6, 1, 0, 1], leveled: false).rms, flat), 7)
        XCTAssertEqual(db(level(10000, 0.05, eq: [9, 0, 0, 0, 0], leveled: false).rms, flat), 0, accuracy: 0.3, "los graves no tocan los agudos")
        XCTAssertLessThanOrEqual(level(60, 0.9, eq: [12, 12, 12, 12, 12], leveled: true).peak, 0.8415, "no satura")
        let quiet = level(1000, 0.05, eq: nil, leveled: true).rms, loud = level(1000, 0.8, eq: nil, leveled: true).rms
        XCTAssertLessThan(db(loud, quiet), 15, "acerca el volumen de las dos (sin igualar serían 24 dB)")
        XCTAssertEqual(level(1000, 0.5, eq: nil, leveled: false).peak, 0.5, accuracy: 0.001, "apagado no toca nada")
    }

    /// Con los servicios de verdad: si alguno contesta, la letra tiene que salir con tiempos.
    func testLetraReal() async throws {
        var up = 0
        for u in ["https://lyricsplus.binimum.org/v2/lyrics/get?title=Never%20Gonna%20Give%20You%20Up&artist=Rick%20Astley&duration=213",
                  "https://lrclib.net/api/search?track_name=Never%20Gonna%20Give%20You%20Up&artist_name=Rick%20Astley"] {
            let url = try XCTUnwrap(URL(string: u))
            do {
                let (code, data) = try await HTTP.request(url, headers: ["User-Agent": "AgommMusic (iOS)"], timeout: 15)
                if code == 200 { up += 1 }
                print("AUDIO letra", url.host ?? "", code, data.count, code == 200 ? "" : String(decoding: data.prefix(120), as: UTF8.self))
            } catch { print("AUDIO letra", url.host ?? "", "ERROR", error.localizedDescription) }
        }
        let l = await LyricsAPI.lyrics(Song(id: "dQw4w9WgXcQ", title: "Never Gonna Give You Up", artist: "Rick Astley", thumb: Song.thumb("dQw4w9WgXcQ")), duration: 213)
        print("AUDIO letra final: lineas", l?.synced.count ?? 0, "por palabras", l?.byWord ?? false, "simple", l?.plain.count ?? 0)
        if up == 0 { throw XCTSkip("ningún servicio de letras contesta desde aquí") }
        XCTAssertGreaterThan(l?.synced.count ?? 0, 20)
    }

    func testSpotifyCuenta() {
        let secret = [44, 55, 47, 42, 70, 40, 34, 114, 76, 74, 50, 111, 120, 97, 75, 76, 94, 102, 43, 69, 49, 120, 118, 80, 64, 78]
        XCTAssertEqual(SpotifyAccount.totp(secret, 1_790_000_000), "841929") // calculado aparte con Python
        let h = String(repeating: "a1", count: 32)
        XCTAssertEqual(SpotifyAccount.hash("libraryV3", in: "x(\"libraryV3\",\"query\",\"\(h)\",null)"), h)
        XCTAssertNil(SpotifyAccount.hash("fetchPlaylist", in: "nada"))
        let e = SpotifyAccount.entry(J(text: #"{"data":{"__typename":"Playlist","uri":"spotify:playlist:abc","name":"Mía","ownerV2":{"data":{"name":"Yo"}},"images":{"items":[{"sources":[{"url":"g","width":640},{"url":"p","width":64}]}]}}}"#))
        XCTAssertEqual(e, SpotifyAccount.Entry(uri: "spotify:playlist:abc", name: "Mía", owner: "Yo", count: nil, art: "p"))
        XCTAssertNotNil(SpotifyAccount.entry(J(text: #"{"data":{"__typename":"PseudoPlaylist","uri":"spotify:user:x:collection","name":"Liked Songs","count":9}}"#)))
        let t = SpotifyAccount.track(J(text: #"{"itemV2":{"data":{"__typename":"Track","name":"Hola","artists":{"items":[{"profile":{"name":"A"}},{"profile":{"name":"B"}}]},"trackDuration":{"totalMilliseconds":200600}}}}"#))
        XCTAssertEqual(t?.artist, "A, B")
        XCTAssertEqual(t?.seconds, 201)
    }

    @MainActor
    func testAlarma() throws {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = try XCTUnwrap(TimeZone(identifier: "Europe/Madrid"))
        func date(_ d: Int, _ h: Int, _ m: Int) throws -> Date { try XCTUnwrap(cal.date(from: DateComponents(year: 2026, month: 12, day: d, hour: h, minute: m))) }
        var a = Alarms.Alarm(hour: 7, minute: 30)
        XCTAssertEqual(a.next(after: try date(22, 7, 0), calendar: cal), try date(22, 7, 30))
        XCTAssertEqual(a.next(after: try date(22, 8, 0), calendar: cal), try date(23, 7, 30))
        a.days = [2, 3, 4, 5, 6] // el 22 de diciembre de 2026 es martes
        XCTAssertEqual(a.next(after: try date(25, 8, 0), calendar: cal), try date(28, 7, 30), "del viernes al lunes")
        XCTAssertEqual(a.daysText, "De lunes a viernes")
    }

    /// El trozo que suena en el aviso: menos de 30 s, que es lo que admite iOS.
    func testSonidoDeAlarma() throws {
        let dir = FileManager.default.temporaryDirectory, src = dir.appendingPathComponent("tono.caf"), out = dir.appendingPathComponent("aviso.caf")
        let fmt = try XCTUnwrap(AVAudioFormat(standardFormatWithSampleRate: 22050, channels: 2))
        try autoreleasepool {
            let f = try AVAudioFile(forWriting: src, settings: fmt.settings)
            let b = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: fmt, frameCapacity: 22050))
            b.frameLength = 22050
            for _ in 0..<70 { try f.write(from: b) }
        }
        try Alarms.clip(src, to: out)
        let r = try AVAudioFile(forReading: out)
        XCTAssertEqual(Double(r.length) / r.fileFormat.sampleRate, 29, accuracy: 0.1)
        try? FileManager.default.removeItem(at: src)
        try? FileManager.default.removeItem(at: out)
    }

    @MainActor
    func testCopiaDeSeguridad() throws {
        let lib = Library.shared
        defer { AccountSync.shared.wipeLocal() }
        lib.create("Copia de prueba", songs: [Song(id: "dQw4w9WgXcQ", title: "a", artist: "b", thumb: "")])
        let data = Backup.data()
        AccountSync.shared.wipeLocal()
        XCTAssertTrue(lib.playlists.isEmpty)
        XCTAssertEqual(try Backup.restore(data).playlists, 1)
        XCTAssertEqual(lib.playlists.first?.songs.count, 1)
        XCTAssertEqual(try Backup.restore(data), Backup.Summary(), "repetirla no duplica nada")
        let android = #"{"format":"agommmusic-backup","tables":{"playlists":[{"id":7,"name":"Del móvil"}],"playlist_songs":[{"id":1,"playlist_id":7,"song_id":"dQw4w9WgXcQ","title":"a","artist":"b","thumbnail_url":""}],"liked_songs":[{"song_id":"dQw4w9WgXcQ","title":"a","artist":"b","thumbnail_url":"","timestamp":5}],"hidden_items":[{"type":"artist","item_key":"queen","label":"Queen","timestamp":1}]}}"#
        XCTAssertEqual(try Backup.restore(Data(android.utf8)), Backup.Summary(playlists: 1, liked: 1, plays: 0))
        XCTAssertTrue(Hidden.shared.has(Song(id: "xxxxxxxx", title: "", artist: "Queen", thumb: "")))
        XCTAssertThrowsError(try Backup.restore(Data("{}".utf8)))
    }

    // Con internet de verdad
    func testBuscar() async {
        let r = await YTMusic.searchSongs("rosalia", limit: 10)
        XCTAssertGreaterThan(r.count, 3)
        XCTAssertTrue(r.allSatisfy { !$0.song.title.isEmpty && Song.validId($0.song.id) })
        XCTAssertTrue(r.contains { $0.duration > 60 })
        let a = await YTMusic.searchArtists("rosalia")
        XCTAssertFalse(a.isEmpty)
        if let id = a.first?.id {
            let page = await YTMusic.artist(id)
            XCTAssertFalse(page?.top.isEmpty ?? true)
        }
    }

    func testAudio() async throws {
        let i = try await StreamResolver.shared.info("dQw4w9WgXcQ")
        XCTAssertEqual(i.duration, 213, accuracy: 2)
        let (code, data) = try await HTTP.request(i.url, headers: ["Range": "bytes=1500000-1600000"])
        XCTAssertEqual(code, 206)
        XCTAssertEqual(data.count, 100_001)
    }

    /// Suena de verdad: avanza, se puede adelantar, pausar y pasar de canción.
    @MainActor
    func testReproduce() async throws {
        // YouTube no atiende todo a los servidores de GitHub: usamos las que sí responden aquí
        let pool = [Song(id: "dQw4w9WgXcQ", title: "Never Gonna Give You Up", artist: "Rick Astley", thumb: Song.thumb("dQw4w9WgXcQ"))]
            + (await YTMusic.searchSongs("rosalia", limit: 8).map(\.song)) + (await YTMusic.searchSongs("queen", limit: 8).map(\.song))
        var songs: [Song] = []
        for x in pool where songs.count < 3 {
            do {
                let i = try await StreamResolver.shared.info(x.id)
                let (code, _) = try await HTTP.request(i.url, headers: ["Range": "bytes=0-100000"])
                print("AUDIO \(x.id) \(x.title) ok \(i.duration) http \(code)")
                if code == 206 { songs.append(x) }
            } catch { print("AUDIO \(x.id) \(x.title) ERROR \(error.localizedDescription)") }
        }
        try XCTSkipIf(songs.isEmpty, "YouTube no atiende a este servidor")
        while songs.count < 3 { songs.append(Song(id: songs[0].id, title: "Repetida \(songs.count)", artist: "x", thumb: songs[0].thumb)) }
        let distinct = Set(songs.map(\.id)).count == 3
        let p = Player.shared
        p.play(songs, source: "prueba")
        try await wait(25) { p.clock.position > 3 }
        XCTAssertGreaterThan(p.clock.position, 3, "no avanza")
        XCTAssertGreaterThan(p.duration, 30)
        p.seek(60)
        try await wait(20) { p.clock.position > 62 }
        XCTAssertGreaterThan(p.clock.position, 62, "no adelanta")
        p.pause()
        let at = p.clock.position
        try await Task.sleep(nanoseconds: 2_000_000_000)
        XCTAssertEqual(p.clock.position, at, accuracy: 1)
        p.next()
        XCTAssertEqual(p.index, 1)
        try await wait(25) { p.clock.position > 2 && p.clock.position < 40 }
        XCTAssertGreaterThan(p.clock.position, 2, "la siguiente no suena")
        // Al llegar al final pasa sola a la siguiente (y no se queda en silencio al doble de duración)
        p.seek(p.duration - 4)
        try await wait(30) { p.index == 2 }
        XCTAssertEqual(p.index, 2, "no pasa sola")
        print("AUDIO distintas \(distinct)")
        // Con fundido pasa antes de que acabe la que suena, y con el ecualizador puesto sigue sonando
        let prefs = Prefs.shared
        prefs.crossfade = 6
        prefs.eqLevels = [6, 4, 0, 0, 0]
        prefs.eqOn = true
        defer { prefs.crossfade = 0; prefs.eqOn = false }
        p.play(songs, source: "fundido")
        try await wait(25) { p.clock.position > 2 && !p.loading }
        p.seek(p.duration - 12)
        try await wait(30) { p.index == 1 }
        XCTAssertEqual(p.index, 1, "el fundido no pasa a la siguiente")
        try await wait(25) { p.clock.position > 8 && p.clock.position < 60 }
        XCTAssertGreaterThan(p.clock.position, 8, "la que entra no suena")
        XCTAssertEqual(p.index, 1, "el fundido se salta una")
        p.pause()
    }

    @MainActor
    func testDescarga() async throws {
        let s = Song(id: "dQw4w9WgXcQ", title: "Never Gonna Give You Up", artist: "Rick Astley", thumb: Song.thumb("dQw4w9WgXcQ"))
        let d = Downloads.shared
        d.remove([s])
        d.download([s])
        try await wait(60) { d.has(s.id) }
        let u = try XCTUnwrap(d.url(s.id))
        XCTAssertEqual(u.lastPathComponent, "Rick Astley - Never Gonna Give You Up.m4a")
        XCTAssertGreaterThan(d.bytes, 2_000_000)
        Player.shared.play([s], source: "descarga")
        try await wait(15) { Player.shared.clock.position > 2 }
        XCTAssertGreaterThan(Player.shared.clock.position, 2, "la descarga no suena")
        XCTAssertEqual(Player.shared.duration, 213, accuracy: 3, "duración mal leída")
        Player.shared.pause()
        d.remove([s])
        XCTAssertNil(d.url(s.id))
    }

    func testSpotifyMasDe100() async throws {
        let r = try await SpotifyImporter.run("https://open.spotify.com/playlist/37i9dQZF1DX4o1oenSJRJd") { _, _ in }
        XCTAssertGreaterThan(r.songs.count, 120)
    }

    @MainActor
    private func wait(_ secs: Double, _ ok: @MainActor () -> Bool) async throws {
        let end = Date().addingTimeInterval(secs)
        while Date() < end, !ok() { try await Task.sleep(nanoseconds: 200_000_000) }
    }

    func testFirmaActualizacion() {
        let pub = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEdTiYoOiANbM+WT8dWoSu0r20iB55Hyw1zC+lfd/ZUfJ1dVnqsbTTGAoL2LoU+7z1imj35TkTPvn+VF04hTTl/g=="
        let good = Data(#"{"m":"eyJpb3MiOnsiY29kZSI6OTksIm5hbWUiOiI5LjkifX0=","s":"MEUCIBrDYVJtFZlvirTYp5tlDerWYk6jUNlnlJYOH9jxkSdeAiEAimtaLT+ODVxHUBBObwI6anfLCrqa4bqUYlnI98OdEvE="}"#.utf8), bad = Data(#"{"m":"eyJpb3MiOnsiY29kZSI6OTgsIm5hbWUiOiI5LjkifX0=","s":"MEUCIBrDYVJtFZlvirTYp5tlDerWYk6jUNlnlJYOH9jxkSdeAiEAimtaLT+ODVxHUBBObwI6anfLCrqa4bqUYlnI98OdEvE="}"#.utf8)
        XCTAssertEqual(Updates.verify(good, pub: pub)?["ios"]["code"].int, 99)
        XCTAssertNil(Updates.verify(bad, pub: pub))
        XCTAssertNil(Updates.verify(good, pub: ReleaseConfig.pub))
    }

    /// El sobre de los mensajes del Chromecast, byte a byte como en Android y el PC.
    func testYtMusic() async throws {
        func two(_ id: String, _ t: String, _ s: String) -> String { #"{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"\#(t)"}]},"subtitle":{"runs":[{"text":"\#(s)"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"\#(id)"}}}}"# }
        let e = YtMusicAccount.entries(J(text: #"{"items":[\#(two("VLLM", "Me gusta", "Auto")),\#(two("VLPLabc", "Gym", "Ana • 1.234 canciones")),\#(two("VLPLdef", "Años 80", "YouTube Music • 50 songs"))]}"#))
        XCTAssertEqual(e.map(\.uri), ["PLabc", "PLdef"])
        XCTAssertEqual(e.map(\.count), [1234, 50])
        XCTAssertEqual(e.first?.owner, "Ana")
        XCTAssertNil(YtMusicAccount.key("YSC=1; SID=2"))
        XCTAssertEqual(YtMusicAccount.key("SID=2; SAPISID=abc"), "abc")
        let r = try await YtMusicAccount.shared.songs("PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI", login: false)
        print("YTMUSIC \(r.songs.count) canciones")
        XCTAssertGreaterThan(r.songs.count, 100)
    }

    func testMensajeChromecast() {
        let d = CastWire.pack("ns", "{\"ñ\":1}", to: "receiver-0")
        XCTAssertEqual(d.prefix(4).reduce(0) { $0 << 8 | Int($1) }, d.count - 4)
        let (space, text) = CastWire.unpack(Data(d.dropFirst(4)))
        XCTAssertEqual(space, "ns"); XCTAssertEqual(text, "{\"ñ\":1}")
        XCTAssertEqual(CastWire.unpack(Data([0x32, 0xFF])).1, "{}")
        XCTAssertEqual(CastServer.range("GET / HTTP/1.1\r\nRange: bytes=10-", 100)?.0, 10)
        XCTAssertEqual(CastServer.range("GET / HTTP/1.1\r\nRange: bytes=10-500", 100)?.1, 99)
        XCTAssertNil(CastServer.range("GET / HTTP/1.1", 100))
    }

    func testEnlacesJam() {
        XCTAssertEqual(Jam.codeFrom("https://music.gomezcloud.es/j#abcd2345"), "ABCD2345")
        XCTAssertEqual(Jam.codeFrom("ven: agomm://j/ABCD2345 !"), "ABCD2345")
        XCTAssertNil(Jam.codeFrom("agomm://j/ABCD23456"))
        XCTAssertNil(Jam.codeFrom("https://music.gomezcloud.es/s/dQw4w9WgXcQ"))
        XCTAssertEqual(Jam.normalize(" ab-cd 2345"), "ABCD2345")
    }

    /// La lista del Jam va justo detrás de lo que suena, y lo que ya había, después.
    @MainActor
    func testColaDelJam() {
        let p = Player.shared, l = (1...6).map { jamSong($0) }
        p.play(Array(l[0..<3]), source: "prueba")
        p.jam([l[3], l[4]])
        XCTAssertEqual(p.queue.map(\.id), [l[0], l[3], l[4], l[1], l[2]].map(\.id))
        p.jam([l[4], l[2]]) // la 4 se ha quitado, la 5 sube y piden una que ya estaba
        XCTAssertEqual(p.queue.map(\.id), [l[0], l[4], l[2], l[1]].map(\.id))
        p.jam(nil)
        XCTAssertEqual(p.queue.count, 4)
        p.pause()
    }

    private func jamSong(_ i: Int) -> Song { Song(id: "prueba0000\(i)", title: "Canción \(i) ñ", artist: "Artista \(i)", thumb: Song.thumb("prueba0000\(i)")) }
    private func ask(_ path: String) async throws -> String { String(decoding: try await URLSession.shared.data(from: URL(string: "http://127.0.0.1:8011/" + path)!).0, as: UTF8.self) }
    private func until(_ what: String, _ seconds: Double = 12, line: UInt = #line, _ ok: () async -> Bool) async {
        let end = Date().addingTimeInterval(seconds)
        while Date() < end { if await ok() { return }; try? await Task.sleep(nanoseconds: 50_000_000) }
        XCTFail(what, line: line)
    }
    @MainActor
    private func jam(_ net: String) -> Jam {
        let j = Jam()
        j.server = "http://127.0.0.1:8799"
        j.headers = { _ in ["x-agomm": "1.a", "Authorization": "Bearer x"] }
        j.test = net == "wifi" ? 1 : 2
        return j
    }

    /// Un Jam de verdad con otro aparato (ci/jam.js, comprobado contra el del PC): aquí el iPhone lo crea.
    @MainActor
    func testJamAnfitrion() async throws {
        for net in ["wifi", "fuera"] {
            let j = jam(net), s = jamSong
            var queue: [Song]? = []
            j.onQueue = { queue = $0 }
            await j.create("Ana", outside: net == "fuera")
            j.playing(s(9), true)
            if net == "fuera" { try await Task.sleep(nanoseconds: 1_500_000_000) }
            j.add(s(1)); j.add(s(2))
            _ = try await ask("guest?net=\(net)&code=\(j.code)")
            await until("\(net): entra") { j.room?.members.contains { $0.name == "Beto" } == true }
            await until("\(net): su canción") { j.room?.items.contains { $0.id == s(3).id && $0.byName == "Beto" && $0.song.title == s(3).title } == true }
            await until("\(net): su voto") { queue?.first?.id == s(2).id && j.room?.items.first?.votes.count == 2 }
            try await Task.sleep(nanoseconds: 1_500_000_000)
            j.playing(s(2), true)
            await until("\(net): quita la suya y no la mía") { j.room?.items.map(\.id) == [s(1).id] }
            try await Task.sleep(nanoseconds: 1_000_000_000)
            j.leave()
            XCTAssertFalse(j.active); XCTAssertNil(queue)
            await until("\(net): el otro lo ha visto todo bien", 16) { ((try? await self.ask("log")) ?? "").contains("invitado/\(net) TOTAL TODO BIEN") }
        }
        let log = try await ask("log")
        XCTAssertTrue(log.contains("un extraño no ve nada") && !log.contains("MAL  un extraño"))
        await until("la sala del servidor tiene que borrarse") { ((try? await self.ask("log")) ?? "").contains("cierra con 4001") }
    }

    /// Una playlist enorme: entra lo que cabe, detrás de lo que ha puesto alguien, y el aviso lo dice.
    @MainActor
    func testJamPlaylist() async {
        let j = Jam()
        j.headers = { _ in nil }
        await j.create("Ana", outside: false)
        j.add(jamSong(1))
        let many = (0..<500).map { Song(id: String(format: "larga%06d", $0), title: "Canción \($0)", artist: "Artista", thumb: Song.thumb("larga")) }
        XCTAssertEqual(j.addAll(many), 199)
        XCTAssertEqual(j.room?.items.count, 200)
        XCTAssertEqual(j.room?.items.prefix(3).map(\.id), [jamSong(1).id, many[0].id, many[1].id])
        j.vote(many[90].id, true); XCTAssertEqual(j.room?.items[1].id, many[90].id)
        XCTAssertEqual(j.load([many[0]]), tr("Ya están todas en el Jam"))
        j.leave()
    }

    /// Y aquí el iPhone entra en el de otro.
    @MainActor
    func testJamInvitado() async throws {
        for net in ["wifi", "fuera"] {
            let j = jam(net), s = jamSong
            let code = try await ask("host?net=\(net)")
            let inside = await j.join(" " + code.lowercased() + " ", "Beto")
            XCTAssertTrue(inside, "\(net): \(j.notice ?? "")")
            XCTAssertEqual(j.link, net == "wifi" ? .wifi : .internet)
            await until("\(net): la sala") { j.room?.host == "Ana" && j.room?.items.count == 2 && j.room?.now?.id == s(9).id && j.room?.playing == true }
            j.add(s(3)); j.vote(s(2).id, true)
            await until("\(net): la votada, primera") { j.room?.items.first?.id == s(2).id && j.room?.items.contains { $0.id == s(3).id } == true }
            XCTAssertEqual(j.addAll([s(1), s(4), s(5)]), 2)
            await until("\(net): la playlist, sin votos y detrás") { j.room?.items.suffix(2).map(\.id) == [s(4).id, s(5).id] && j.room?.items.last?.votes.isEmpty == true }
            j.remove(s(4).id); j.remove(s(5).id)
            await until("\(net): cambio de canción") { j.room?.now?.id == s(2).id }
            j.remove(s(3).id); j.remove(s(1).id)
            await until("\(net): se entera de que termina", 16) { !j.active && j.notice != nil }
            await until("\(net): el otro lo ha visto todo bien") { ((try? await self.ask("log")) ?? "").contains("anfitrion/\(net) TOTAL TODO BIEN") }
        }
        let j = jam("fuera"), no = await j.join("ZZZZ2222", "Beto")
        XCTAssertFalse(no); XCTAssertNotNil(j.notice); XCTAssertFalse(j.active)
    }

    /// Contra un Chromecast de mentira (ci/falso.js): abre, manda la canción, pausa, sigue y cierra.
    @MainActor
    func testChromecast() async throws {
        let l = CastLink(.hostPort(host: "127.0.0.1", port: 8009)), s = CastServer()
        var ready = false, volume = 0.0, states: [String] = []
        l.onReady = { ready = true }
        l.onVolume = { volume = $0 }
        l.onMedia = { states.append($0.state) }
        func until(_ ok: () -> Bool) async { for _ in 0..<100 where !ok() { try? await Task.sleep(nanoseconds: 100_000_000) } }
        l.open()
        await until { ready }
        XCTAssertTrue(ready); XCTAssertEqual(volume, 0.4, accuracy: 0.01)
        let file = FileManager.default.temporaryDirectory.appendingPathComponent("cast-prueba.m4a")
        try Data((0..<3_000_000).map { UInt8($0 & 255) }).write(to: file)
        let port = await s.start()
        let p = try XCTUnwrap(port)
        l.load("abcdefghijk", url: "http://\(try XCTUnwrap(l.address)):\(p)" + s.path("abcdefghijk", file), title: "Tema", artist: "Grupo", cover: "https://x/y.jpg", seconds: 12, play: true)
        await until { states.last == "PLAYING" }
        XCTAssertEqual(states.last, "PLAYING")
        l.pause(); await until { states.last == "PAUSED" }; XCTAssertEqual(states.last, "PAUSED")
        l.seek(40); l.play(); await until { states.last == "PLAYING" }; XCTAssertEqual(states.last, "PLAYING")
        l.close()
        try await Task.sleep(nanoseconds: 1_000_000_000)
        let (d, _) = try await URLSession.shared.data(from: URL(string: "http://127.0.0.1:8010/log")!)
        let log = String(decoding: d, as: UTF8.self)
        XCTAssertTrue(log.contains("2999000 bytes completo"), log)
        XCTAssertTrue(log.contains("SALTA 40.0") && log.contains("CIERRA"), log)
        s.stop()
    }
}
