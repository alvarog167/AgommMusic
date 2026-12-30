package com.example.mussicbrave

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class HistorialSpotifyTest {
    private val now = 1_798_600_000_000L // 2026-12-30
    private fun new(ts: String, title: String?, artist: String?, ms: Int = 180_000) = JSONObject().put("ts", ts).put("ms_played", ms).put("ip_addr", "1.2.3.4")
        .put("master_metadata_track_name", title ?: JSONObject.NULL).put("master_metadata_album_artist_name", artist ?: JSONObject.NULL).put("episode_name", JSONObject.NULL)
    private fun old(end: String, title: String, artist: String, ms: Int = 180_000) = JSONObject().put("endTime", end).put("trackName", title).put("artistName", artist).put("msPlayed", ms)
    private fun read(vararg files: ByteArray) = SpotifyHistory.read(files.map { b -> { b.inputStream() } }, now)
    private fun json(vararg o: JSONObject) = JSONArray(o.toList()).toString(2).toByteArray()
    private fun zip(vararg files: Pair<String, ByteArray>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> files.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } } }.toByteArray()

    @Test fun losDosArchivosDeSpotify() {
        val f = read(json(new("2026-05-01T10:00:20Z", "Quédate {\"ya\"}", "Quevedo"), new("2026-05-02T10:00:00Z", "Quédate {\"ya\"}", "Quevedo"), new("2026-05-03T10:00:00Z", null, null), new("2026-05-03T11:00:00Z", "Hello", "Adele", 5_000)))
        assertEquals(1, f.tracks.size); assertEquals(2, f.plays); assertEquals("Quédate {\"ya\"}", f.tracks[0].title)
        assertEquals(1_777_629_620_000L, f.first)
        val o = read(json(old("2026-05-01 10:00", "Hello", "Adele"), old("2020-05-01 10:00", "Muy vieja", "Alguien"), old("2027-05-01 10:00", "Del futuro", "Alguien")))
        assertEquals(listOf("Hello"), o.tracks.map { it.title })
    }

    @Test fun elZipTalCualYSinRepetir() {
        val a = json(new("2026-05-01T10:00:20Z", "Hello", "Adele"), new("2026-05-01T11:00:00Z", "Roar", "Katy Perry"), new("2026-05-04T11:00:00Z", "Roar", "Katy Perry")); val b = json(old("2026-05-01 10:00", "Hello", "Adele"))
        val f = read(zip("Spotify Extended Streaming History/Streaming_History_Audio_2026_1.json" to a, "MyData/StreamingHistory_music_0.json" to b, "MyData/StreamingHistory_podcast_0.json" to json(old("2026-05-01 10:00", "Episodio", "Podcast")), "MyData/Userdata.json" to "{\"trackName\":\"x\"}".toByteArray()))
        assertEquals(listOf("Roar", "Hello"), f.tracks.map { it.title }); assertEquals(3, f.plays); assertEquals(66, f.share(1)); assertEquals(100, f.share(50))
    }

    @Test fun loQueNoEsDeSpotifyNoRompeNada() {
        listOf("", "hola", "[{", "{\"a\":1}", "[{\"trackName\":\"x\",\"artistName\":\"y\",\"endTime\":\"ayer\"}]").forEach { assertEquals(it, 0, read(it.toByteArray()).tracks.size) }
        assertEquals(0, read(byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4, 9, 9)).tracks.size)
    }

    @Test fun seGuardaSegunSaleYNoSeBuscaDosVeces() = runBlocking {
        val f = read(json(*(1..60).map { new("2026-05-01T10:%02d:00Z".format(it % 60), "Canción $it", "Artista") }.toTypedArray()))
        val memory = File.createTempFile("spotify", ".jsonl").apply { delete() }; var asked = 0; val saved = ArrayList<SongStory.Play>()
        suspend fun go(most: Int, online: Boolean = true) = SpotifyHistory.import(f, most, memory, { t -> asked++; if (!online || t.title.endsWith("7")) null else Song("id" + t.title.takeLast(2), t.title, t.artist, "") }, { saved += it }) {}
        val r = go(20); assertEquals(18, r.songs); assertEquals(2, r.missing); assertEquals(18, saved.size); assertEquals(20, asked); assertTrue(!r.cut)
        asked = 0; val all = go(1000); assertEquals(54, all.songs); assertEquals(42, asked) // las 18 de antes ya se sabían
        memory.delete(); saved.clear(); val none = go(1000, false); assertTrue(none.cut); assertEquals(0, saved.size)
        memory.delete(); Unit
    }

    @Test fun unArchivoMuyGrandeCabe() {
        val one = new("2026-05-01T10:00:00Z", "Hello", "Adele").toString(); val t = System.nanoTime(); var n = 0
        val big = sequence { yield("["); repeat(60_000) { yield("$one,\n") }; yield("$one]") }.iterator()
        SpotifyHistory.objects(object : java.io.Reader() {
            var s = ""; var i = 0
            override fun read(b: CharArray, off: Int, len: Int): Int { if (i == s.length) { if (!big.hasNext()) return -1; s = big.next(); i = 0 }; val c = minOf(len, s.length - i); s.toCharArray(b, off, i, i + c); i += c; return c }
            override fun close() {}
        }) { n++ }
        assertEquals(60_001, n); assertTrue((System.nanoTime() - t) / 1e9 < 10)
    }
}
