import CryptoKit
import XCTest
@testable import AgommMusic

/// Comprueba que el iPhone entiende lo que cifra AgommMusic para Windows (datos generados por el PC).
final class AgommMusicTests: XCTestCase {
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
}
