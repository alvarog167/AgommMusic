package com.example.mussicbrave

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Playlist(
    val id: Long,
    val name: String,
    val songsCount: Int = 0
)

class PlaylistDatabaseHelper(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "mussicbrave_v2.db"
        private const val DATABASE_VERSION = 2

        private const val TABLE_PLAYLISTS = "playlists"
        private const val KEY_PLAYLIST_ID = "id"
        private const val KEY_PLAYLIST_NAME = "name"

        private const val TABLE_PLAYLIST_SONGS = "playlist_songs"
        private const val KEY_SONG_ENTRY_ID = "id"
        private const val KEY_FOREIGN_PLAYLIST_ID = "playlist_id"
        private const val KEY_SONG_ID = "song_id"
        private const val KEY_SONG_TITLE = "title"
        private const val KEY_SONG_ARTIST = "artist"
        private const val KEY_SONG_THUMBNAIL = "thumbnail_url"

        private const val TABLE_LIKED_SONGS = "liked_songs"
        private const val TABLE_HISTORY = "listening_history"
        private const val KEY_TIMESTAMP = "timestamp"

        // v2: escuchas detalladas (para aprender tus gustos) y cosas que no te interesan
        private const val TABLE_PLAY_EVENTS = "play_events"
        private const val KEY_LISTENED_MS = "listened_ms"
        private const val KEY_DURATION_MS = "duration_ms"
        private const val KEY_SKIPPED = "skipped"
        private const val KEY_SOURCE = "source"
        private const val PC_SOURCE = "pc"
        const val CLOUD_SOURCE = "cloud"

        private const val TABLE_HIDDEN = "hidden_items"
        private const val KEY_HIDDEN_TYPE = "type"
        private const val KEY_HIDDEN_KEY = "item_key"
        private const val KEY_HIDDEN_LABEL = "label"
        const val HIDDEN_SONG = "song"
        const val HIDDEN_ARTIST = "artist"
    }

    override fun onCreate(db: SQLiteDatabase) {
        val createPlaylistsTable = """
            CREATE TABLE $TABLE_PLAYLISTS (
                $KEY_PLAYLIST_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $KEY_PLAYLIST_NAME TEXT NOT NULL
            )
        """.trimIndent()

        val createPlaylistSongsTable = """
            CREATE TABLE $TABLE_PLAYLIST_SONGS (
                $KEY_SONG_ENTRY_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $KEY_FOREIGN_PLAYLIST_ID INTEGER NOT NULL,
                $KEY_SONG_ID TEXT NOT NULL,
                $KEY_SONG_TITLE TEXT NOT NULL,
                $KEY_SONG_ARTIST TEXT NOT NULL,
                $KEY_SONG_THUMBNAIL TEXT NOT NULL,
                FOREIGN KEY($KEY_FOREIGN_PLAYLIST_ID) REFERENCES $TABLE_PLAYLISTS($KEY_PLAYLIST_ID) ON DELETE CASCADE
            )
        """.trimIndent()

        val createLikedSongsTable = """
            CREATE TABLE $TABLE_LIKED_SONGS (
                $KEY_SONG_ID TEXT PRIMARY KEY,
                $KEY_SONG_TITLE TEXT NOT NULL,
                $KEY_SONG_ARTIST TEXT NOT NULL,
                $KEY_SONG_THUMBNAIL TEXT NOT NULL,
                $KEY_TIMESTAMP INTEGER NOT NULL
            )
        """.trimIndent()

        val createHistoryTable = """
            CREATE TABLE $TABLE_HISTORY (
                $KEY_SONG_ENTRY_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $KEY_SONG_ID TEXT NOT NULL,
                $KEY_SONG_TITLE TEXT NOT NULL,
                $KEY_SONG_ARTIST TEXT NOT NULL,
                $KEY_SONG_THUMBNAIL TEXT NOT NULL,
                $KEY_TIMESTAMP INTEGER NOT NULL
            )
        """.trimIndent()

        db.execSQL(createPlaylistsTable)
        db.execSQL(createPlaylistSongsTable)
        db.execSQL(createLikedSongsTable)
        db.execSQL(createHistoryTable)
        createTasteTables(db)
    }

    private fun createTasteTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PLAY_EVENTS (
                $KEY_SONG_ENTRY_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $KEY_SONG_ID TEXT NOT NULL,
                $KEY_SONG_TITLE TEXT NOT NULL,
                $KEY_SONG_ARTIST TEXT NOT NULL,
                $KEY_SONG_THUMBNAIL TEXT NOT NULL,
                $KEY_TIMESTAMP INTEGER NOT NULL,
                $KEY_LISTENED_MS INTEGER NOT NULL,
                $KEY_DURATION_MS INTEGER NOT NULL,
                $KEY_SKIPPED INTEGER NOT NULL,
                $KEY_SOURCE TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_play_events_time ON $TABLE_PLAY_EVENTS($KEY_TIMESTAMP)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_HIDDEN (
                $KEY_HIDDEN_TYPE TEXT NOT NULL,
                $KEY_HIDDEN_KEY TEXT NOT NULL,
                $KEY_HIDDEN_LABEL TEXT NOT NULL,
                $KEY_TIMESTAMP INTEGER NOT NULL,
                PRIMARY KEY($KEY_HIDDEN_TYPE, $KEY_HIDDEN_KEY)
            )
            """.trimIndent()
        )
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        // Índices para que abrir playlists y biblioteca sea instantáneo aunque tengas miles de canciones
        if (!db.isReadOnly) runCatching {
            // Id de cada playlist en tu cuenta (el mismo en todos tus dispositivos)
            db.execSQL("CREATE TABLE IF NOT EXISTS cloud_pl(local_id INTEGER PRIMARY KEY, uid TEXT NOT NULL UNIQUE)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_playlist_songs_pl ON $TABLE_PLAYLIST_SONGS($KEY_FOREIGN_PLAYLIST_ID)")
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Nunca borramos tus datos al actualizar: solo añadimos lo nuevo
        if (oldVersion < 2) {
            createTasteTables(db)
            // Lo que ya tenías en el historial cuenta como una escucha completa, para no empezar de cero
            db.execSQL(
                """
                INSERT INTO $TABLE_PLAY_EVENTS ($KEY_SONG_ID, $KEY_SONG_TITLE, $KEY_SONG_ARTIST, $KEY_SONG_THUMBNAIL,
                    $KEY_TIMESTAMP, $KEY_LISTENED_MS, $KEY_DURATION_MS, $KEY_SKIPPED, $KEY_SOURCE)
                SELECT $KEY_SONG_ID, $KEY_SONG_TITLE, $KEY_SONG_ARTIST, $KEY_SONG_THUMBNAIL, $KEY_TIMESTAMP, 180000, 180000, 0, 'history'
                FROM $TABLE_HISTORY
                """.trimIndent()
            )
        }
    }

    // --- PLAYLISTS ---
    fun createPlaylist(name: String): Long {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(KEY_PLAYLIST_NAME, name)
        }
        val id = db.insert(TABLE_PLAYLISTS, null, values)
        if (id > 0) AccountSync.emit { org.json.JSONObject().put("type", "create").put("pl", uidOf(id)).put("name", name) }
        return id
    }

    // --- IDS DE LA CUENTA ---
    /** Id de la playlist en tu cuenta (se crea si aún no tiene). */
    fun uidOf(localId: Long): String {
        val db = writableDatabase
        db.rawQuery("SELECT uid FROM cloud_pl WHERE local_id=?", arrayOf(localId.toString())).use { c -> if (c.moveToFirst()) return c.getString(0) }
        val uid = java.util.UUID.randomUUID().toString().replace("-", "")
        db.insertWithOnConflict("cloud_pl", null, ContentValues().apply { put("local_id", localId); put("uid", uid) }, SQLiteDatabase.CONFLICT_REPLACE)
        return uid
    }

    /** El id de la cuenta de cada una de tus playlists; la que no tenga, lo estrena. */
    fun uids(ids: List<Long>): Map<Long, String> {
        val known = HashMap<Long, String>()
        readableDatabase.rawQuery("SELECT local_id, uid FROM cloud_pl", null).use { c -> while (c.moveToNext()) known[c.getLong(0)] = c.getString(1) }
        return ids.associateWith { known[it] ?: uidOf(it) }
    }

    /** Cuándo sonó cada canción por última vez, en cualquiera de tus aparatos. */
    fun lastHeard(): Map<String, Long> {
        val all = HashMap<String, Long>()
        for (table in listOf(TABLE_PLAY_EVENTS, TABLE_HISTORY)) readableDatabase.rawQuery("SELECT $KEY_SONG_ID, MAX($KEY_TIMESTAMP) FROM $table GROUP BY $KEY_SONG_ID", null).use { c ->
            while (c.moveToNext()) all.merge(c.getString(0), c.getLong(1), ::maxOf)
        }
        return all
    }

    /** Playlist de este móvil con ese id de la cuenta (null si no está). */
    fun localIdOf(uid: String): Long? =
        readableDatabase.rawQuery("SELECT c.local_id FROM cloud_pl c JOIN $TABLE_PLAYLISTS p ON p.$KEY_PLAYLIST_ID = c.local_id WHERE c.uid=?", arrayOf(uid))
            .use { c -> if (c.moveToFirst()) c.getLong(0) else null }

    /** Crea una playlist que viene de la cuenta (sin avisar de vuelta). */
    fun createFromCloud(uid: String, name: String): Long {
        val db = writableDatabase
        val id = db.insert(TABLE_PLAYLISTS, null, ContentValues().apply { put(KEY_PLAYLIST_NAME, name) })
        if (id > 0) db.insertWithOnConflict("cloud_pl", null, ContentValues().apply { put("local_id", id); put("uid", uid) }, SQLiteDatabase.CONFLICT_REPLACE)
        return id
    }

    /** Me gusta sí/no (sin alternar). */
    fun setLiked(song: Song, on: Boolean, at: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        if (!on) { db.delete(TABLE_LIKED_SONGS, "$KEY_SONG_ID = ?", arrayOf(song.id)); return }
        db.insertWithOnConflict(TABLE_LIKED_SONGS, null, ContentValues().apply {
            put(KEY_SONG_ID, song.id); put(KEY_SONG_TITLE, song.title); put(KEY_SONG_ARTIST, song.artist)
            put(KEY_SONG_THUMBNAIL, song.thumbnailUrl); put(KEY_TIMESTAMP, at)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Sustituye toda la biblioteca por la de la cuenta (playlists, me gusta e historial). */
    fun replaceFromCloud(playlists: List<Triple<String, String, List<Song>>>, liked: List<Song>, history: List<Song>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val keep = HashSet<Long>()
            playlists.forEach { (uid, name, songs) ->
                val id = localIdOf(uid) ?: createFromCloud(uid, name)
                keep += id
                db.update(TABLE_PLAYLISTS, ContentValues().apply { put(KEY_PLAYLIST_NAME, name) }, "$KEY_PLAYLIST_ID = ?", arrayOf(id.toString()))
                if (getSongsForPlaylist(id).map { it.id } != songs.map { it.id }) {
                    db.delete(TABLE_PLAYLIST_SONGS, "$KEY_FOREIGN_PLAYLIST_ID = ?", arrayOf(id.toString()))
                    songs.forEach { song ->
                        db.insert(TABLE_PLAYLIST_SONGS, null, ContentValues().apply {
                            put(KEY_FOREIGN_PLAYLIST_ID, id); put(KEY_SONG_ID, song.id); put(KEY_SONG_TITLE, song.title)
                            put(KEY_SONG_ARTIST, song.artist); put(KEY_SONG_THUMBNAIL, song.thumbnailUrl)
                        })
                    }
                }
            }
            getAllPlaylists().filter { it.id !in keep }.forEach { p ->
                db.delete(TABLE_PLAYLIST_SONGS, "$KEY_FOREIGN_PLAYLIST_ID = ?", arrayOf(p.id.toString()))
                db.delete(TABLE_PLAYLISTS, "$KEY_PLAYLIST_ID = ?", arrayOf(p.id.toString()))
            }
            db.delete("cloud_pl", "local_id NOT IN (SELECT $KEY_PLAYLIST_ID FROM $TABLE_PLAYLISTS)", null)
            db.delete(TABLE_LIKED_SONGS, null, null)
            val now = System.currentTimeMillis()
            liked.forEachIndexed { i, s -> setLiked(s, true, now - i) }
            // Borrado en otro aparato
            if (db.delete(TABLE_HISTORY, null, null) > 0 && history.isEmpty()) historyGone()
            history.reversed().forEachIndexed { i, s ->
                db.insert(TABLE_HISTORY, null, ContentValues().apply {
                    put(KEY_SONG_ID, s.id); put(KEY_SONG_TITLE, s.title); put(KEY_SONG_ARTIST, s.artist)
                    put(KEY_SONG_THUMBNAIL, s.thumbnailUrl); put(KEY_TIMESTAMP, now - (history.size - i) * 1000L)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Escuchas hechas en este móvil a partir de la fila [afterRow] (para subirlas a la cuenta). */
    fun ownPlaysAfterRow(afterRow: Long, limit: Int): List<Pair<Long, PlayEvent>> {
        val out = mutableListOf<Pair<Long, PlayEvent>>()
        readableDatabase.query(
            TABLE_PLAY_EVENTS, arrayOf(KEY_SONG_ENTRY_ID, KEY_SONG_ID, KEY_SONG_TITLE, KEY_SONG_ARTIST, KEY_SONG_THUMBNAIL, KEY_TIMESTAMP, KEY_LISTENED_MS),
            "$KEY_SONG_ENTRY_ID > ? AND $KEY_SKIPPED = 0 AND $KEY_SOURCE NOT IN (?, ?)", arrayOf(afterRow.toString(), PC_SOURCE, CLOUD_SOURCE), null, null, "$KEY_SONG_ENTRY_ID ASC", limit.toString()
        ).use { c ->
            while (c.moveToNext()) out += c.getLong(0) to PlayEvent(Song(c.getString(1), c.getString(2), c.getString(3), c.getString(4)), c.getLong(5), c.getLong(6), 0L, false)
        }
        return out
    }

    /**
     * ¿Ya tenemos esta escucha? Una misma escucha de otro dispositivo puede llegar dos veces
     * (por la cuenta y por el enlace con el PC): es la misma canción a la misma hora (±2 s).
     */
    private fun hasPlay(db: SQLiteDatabase, e: PlayEvent): Boolean =
        db.rawQuery(
            "SELECT 1 FROM $TABLE_PLAY_EVENTS WHERE $KEY_SONG_ID = ? AND $KEY_TIMESTAMP BETWEEN ? AND ? LIMIT 1",
            arrayOf(e.song.id, (e.timestamp - 2000).toString(), (e.timestamp + 2000).toString())
        ).use { it.moveToFirst() }

    /**
     * Quita las escuchas repetidas que se guardaron antes del arreglo (misma canción a la misma hora,
     * llegadas por la cuenta y por el enlace con el PC). Se queda con la primera. Devuelve cuántas quitó.
     */
    fun removeDuplicatePlays(): Int {
        val db = writableDatabase
        val dupes = mutableListOf<Long>()
        db.rawQuery(
            "SELECT $KEY_SONG_ENTRY_ID, $KEY_SONG_ID, $KEY_TIMESTAMP FROM $TABLE_PLAY_EVENTS ORDER BY $KEY_SONG_ID, $KEY_TIMESTAMP, $KEY_SONG_ENTRY_ID", null
        ).use { c ->
            var lastSong: String? = null
            var lastAt = Long.MIN_VALUE
            while (c.moveToNext()) {
                val song = c.getString(1)
                val at = c.getLong(2)
                if (song == lastSong && at - lastAt <= 2000) dupes += c.getLong(0) else lastAt = at
                lastSong = song
            }
        }
        if (dupes.isEmpty()) return 0
        db.beginTransaction()
        try {
            dupes.chunked(500).forEach { ids -> db.delete(TABLE_PLAY_EVENTS, "$KEY_SONG_ENTRY_ID IN (" + ids.joinToString(",") + ")", null) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return dupes.size
    }

    /** Escuchas hechas en tus otros dispositivos (llegan de la cuenta). */
    fun addCloudPlays(plays: List<PlayEvent>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            plays.forEach { e ->
                if (hasPlay(db, e)) return@forEach // ya llegó por otro camino (p. ej. el enlace con el PC)
                db.insert(TABLE_PLAY_EVENTS, null, ContentValues().apply {
                    put(KEY_SONG_ID, e.song.id); put(KEY_SONG_TITLE, e.song.title); put(KEY_SONG_ARTIST, e.song.artist)
                    put(KEY_SONG_THUMBNAIL, e.song.thumbnailUrl); put(KEY_TIMESTAMP, e.timestamp); put(KEY_LISTENED_MS, e.listenedMs)
                    put(KEY_DURATION_MS, e.listenedMs); put(KEY_SKIPPED, 0); put(KEY_SOURCE, CLOUD_SOURCE)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getAllPlaylists(): List<Playlist> {
        val playlists = mutableListOf<Playlist>()
        val db = readableDatabase
        val query = """
            SELECT p.$KEY_PLAYLIST_ID, p.$KEY_PLAYLIST_NAME, COUNT(s.$KEY_SONG_ENTRY_ID) as song_count
            FROM $TABLE_PLAYLISTS p
            LEFT JOIN $TABLE_PLAYLIST_SONGS s ON p.$KEY_PLAYLIST_ID = s.$KEY_FOREIGN_PLAYLIST_ID
            GROUP BY p.$KEY_PLAYLIST_ID, p.$KEY_PLAYLIST_NAME
            ORDER BY p.$KEY_PLAYLIST_ID DESC
        """.trimIndent()

        val cursor = db.rawQuery(query, null)
        if (cursor.moveToFirst()) {
            do {
                val id = cursor.getLong(cursor.getColumnIndexOrThrow(KEY_PLAYLIST_ID))
                val name = cursor.getString(cursor.getColumnIndexOrThrow(KEY_PLAYLIST_NAME))
                val count = cursor.getInt(cursor.getColumnIndexOrThrow("song_count"))
                playlists.add(Playlist(id, name, count))
            } while (cursor.moveToNext())
        }
        cursor.close()
        return playlists
    }

    fun renamePlaylist(playlistId: Long, name: String) {
        val values = ContentValues().apply { put(KEY_PLAYLIST_NAME, name) }
        writableDatabase.update(TABLE_PLAYLISTS, values, "$KEY_PLAYLIST_ID = ?", arrayOf(playlistId.toString()))
        AccountSync.emit { org.json.JSONObject().put("type", "rename").put("pl", uidOf(playlistId)).put("name", name) }
    }

    /** Desde cuándo se enseña el historial por días: lo de antes de borrarlo no vuelve a salir. */
    private val marks = context.applicationContext?.getSharedPreferences("history", Context.MODE_PRIVATE)
    val historySince: Long get() = marks?.getLong("since", 0L) ?: 0L
    private fun historyGone() { marks?.edit()?.putLong("since", System.currentTimeMillis())?.apply() }

    fun clearHistory() {
        historyGone()
        writableDatabase.delete(TABLE_HISTORY, null, null)
        AccountSync.emit { org.json.JSONObject().put("type", "clearhistory") }
    }

    /** Va a borrarse: se guarda un mes por si acaso ([Trash]). */
    fun toTrash(playlistId: Long) { getAllPlaylists().firstOrNull { it.id == playlistId }?.let { Trash.put(it.name, getSongsForPlaylist(playlistId)) } }

    fun deletePlaylist(playlistId: Long) {
        val db = writableDatabase
        AccountSync.emit { org.json.JSONObject().put("type", "delete").put("pl", uidOf(playlistId)) }
        db.delete(TABLE_PLAYLIST_SONGS, "$KEY_FOREIGN_PLAYLIST_ID = ?", arrayOf(playlistId.toString()))
        db.delete(TABLE_PLAYLISTS, "$KEY_PLAYLIST_ID = ?", arrayOf(playlistId.toString()))
    }

    fun addSongToPlaylist(playlistId: Long, song: Song): Long {
        if (LocalMusic.isOne(song.id)) return -1 // un archivo de este móvil no existe en tus otros aparatos
        val db = writableDatabase
        val values = ContentValues().apply {
            put(KEY_FOREIGN_PLAYLIST_ID, playlistId)
            put(KEY_SONG_ID, song.id)
            put(KEY_SONG_TITLE, song.title)
            put(KEY_SONG_ARTIST, song.artist)
            put(KEY_SONG_THUMBNAIL, song.thumbnailUrl)
        }
        AccountSync.emit { org.json.JSONObject().put("type", "add").put("pl", uidOf(playlistId)).put("songs", org.json.JSONArray().put(AccountSync.songJson(song))) }
        return db.insert(TABLE_PLAYLIST_SONGS, null, values)
    }

    /** Inserta muchas canciones de golpe (en una sola transacción) — usado al importar playlists. */
    fun addSongsToPlaylist(playlistId: Long, all: List<Song>) {
        val songs = all.filter { !LocalMusic.isOne(it.id) }
        val db = writableDatabase
        songs.chunked(1000).forEach { part ->
            AccountSync.emit { org.json.JSONObject().put("type", "add").put("pl", uidOf(playlistId)).put("songs", org.json.JSONArray().also { a -> part.forEach { a.put(AccountSync.songJson(it)) } }) }
        }
        db.beginTransaction()
        try {
            songs.forEach { song ->
                val values = ContentValues().apply {
                    put(KEY_FOREIGN_PLAYLIST_ID, playlistId)
                    put(KEY_SONG_ID, song.id)
                    put(KEY_SONG_TITLE, song.title)
                    put(KEY_SONG_ARTIST, song.artist)
                    put(KEY_SONG_THUMBNAIL, song.thumbnailUrl)
                }
                db.insert(TABLE_PLAYLIST_SONGS, null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Guarda un nuevo orden de la playlist (se reescriben sus canciones en ese orden, todo o nada). */
    fun reorderPlaylist(playlistId: Long, songs: List<Song>) {
        val db = writableDatabase
        AccountSync.emit { org.json.JSONObject().put("type", "reorder").put("pl", uidOf(playlistId)).put("ids", org.json.JSONArray(songs.map { it.id })) }
        db.beginTransaction()
        try {
            db.delete(TABLE_PLAYLIST_SONGS, "$KEY_FOREIGN_PLAYLIST_ID = ?", arrayOf(playlistId.toString()))
            songs.forEach { song ->
                db.insert(TABLE_PLAYLIST_SONGS, null, ContentValues().apply {
                    put(KEY_FOREIGN_PLAYLIST_ID, playlistId)
                    put(KEY_SONG_ID, song.id)
                    put(KEY_SONG_TITLE, song.title)
                    put(KEY_SONG_ARTIST, song.artist)
                    put(KEY_SONG_THUMBNAIL, song.thumbnailUrl)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getSongsForPlaylist(playlistId: Long): List<Song> {
        val songs = mutableListOf<Song>()
        val db = readableDatabase
        val cursor = db.query(
            TABLE_PLAYLIST_SONGS,
            arrayOf(KEY_SONG_ID, KEY_SONG_TITLE, KEY_SONG_ARTIST, KEY_SONG_THUMBNAIL),
            "$KEY_FOREIGN_PLAYLIST_ID = ?",
            arrayOf(playlistId.toString()),
            null, null, "$KEY_SONG_ENTRY_ID ASC"
        )
        if (cursor.moveToFirst()) {
            do {
                val songId = cursor.getString(cursor.getColumnIndexOrThrow(KEY_SONG_ID))
                val title = cursor.getString(cursor.getColumnIndexOrThrow(KEY_SONG_TITLE))
                val artist = cursor.getString(cursor.getColumnIndexOrThrow(KEY_SONG_ARTIST))
                val thumbnail = cursor.getString(cursor.getColumnIndexOrThrow(KEY_SONG_THUMBNAIL))
                songs.add(Song(id = songId, title = title, artist = artist, thumbnailUrl = thumbnail))
            } while (cursor.moveToNext())
        }
        cursor.close()
        return songs
    }

    /**
     * Limpia los títulos guardados antes de que existiera la limpieza ("ARTISTA - Canción (Video Oficial)",
     * canales "NickyJamTV"…), en playlists, me gusta, historial y escuchas. Devuelve cuántas filas cambió.
     */
    fun cleanStoredTitles(): Int {
        var changed = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (table in listOf(TABLE_PLAYLIST_SONGS, TABLE_LIKED_SONGS, TABLE_HISTORY, TABLE_PLAY_EVENTS)) {
                val pk = if (table == TABLE_LIKED_SONGS) KEY_SONG_ID else KEY_SONG_ENTRY_ID
                val updates = mutableListOf<Triple<String, String, String>>()
                db.rawQuery("SELECT $pk, $KEY_SONG_ID, $KEY_SONG_TITLE, $KEY_SONG_ARTIST FROM $table", null).use { c ->
                    while (c.moveToNext()) {
                        val title = c.getString(2) ?: continue
                        val artist = c.getString(3) ?: continue
                        val clean = YouTubeRepository.cleanSong(c.getString(1), title, artist)
                        if (clean.title != title || clean.artist != artist) updates += Triple(c.getString(0), clean.title, clean.artist)
                    }
                }
                updates.forEach { (key, title, artist) ->
                    val values = ContentValues().apply {
                        put(KEY_SONG_TITLE, title)
                        put(KEY_SONG_ARTIST, artist)
                    }
                    changed += db.update(table, values, "$pk = ?", arrayOf(key))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return changed
    }

    /** Hasta [perPlaylist] portadas distintas de cada playlist, en una sola consulta (para los mosaicos). */
    fun getPlaylistCovers(perPlaylist: Int = 4): Map<Long, List<String>> {
        val result = HashMap<Long, MutableList<String>>()
        readableDatabase.rawQuery(
            "SELECT $KEY_FOREIGN_PLAYLIST_ID, $KEY_SONG_THUMBNAIL FROM $TABLE_PLAYLIST_SONGS ORDER BY $KEY_SONG_ENTRY_ID ASC", null
        ).use { c ->
            while (c.moveToNext()) {
                val list = result.getOrPut(c.getLong(0)) { mutableListOf() }
                if (list.size < perPlaylist) {
                    val url = c.getString(1) ?: continue
                    if (url !in list) list += url
                }
            }
        }
        return result
    }

    fun removeSongFromPlaylist(playlistId: Long, songId: String) {
        val db = writableDatabase
        AccountSync.emit { org.json.JSONObject().put("type", "remove").put("pl", uidOf(playlistId)).put("songId", songId) }
        db.delete(
            TABLE_PLAYLIST_SONGS,
            "$KEY_FOREIGN_PLAYLIST_ID = ? AND $KEY_SONG_ID = ?",
            arrayOf(playlistId.toString(), songId)
        )
    }

    // --- LIKED SONGS (ME GUSTA) ---
    fun toggleLikeSong(song: Song): Boolean {
        if (LocalMusic.isOne(song.id)) return false
        val db = writableDatabase
        return if (isSongLiked(song.id)) {
            db.delete(TABLE_LIKED_SONGS, "$KEY_SONG_ID = ?", arrayOf(song.id))
            AccountSync.emit { org.json.JSONObject().put("type", "unlike").put("songId", song.id) }
            false
        } else {
            val values = ContentValues().apply {
                put(KEY_SONG_ID, song.id)
                put(KEY_SONG_TITLE, song.title)
                put(KEY_SONG_ARTIST, song.artist)
                put(KEY_SONG_THUMBNAIL, song.thumbnailUrl)
                put(KEY_TIMESTAMP, System.currentTimeMillis())
            }
            db.insertWithOnConflict(TABLE_LIKED_SONGS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
            AccountSync.emit { org.json.JSONObject().put("type", "like").put("song", AccountSync.songJson(song)) }
            true
        }
    }

    fun setLikedByUser(song: Song, on: Boolean) { if (isSongLiked(song.id) != on) toggleLikeSong(song) }

    fun isSongLiked(songId: String): Boolean {
        val db = readableDatabase
        val cursor = db.query(
            TABLE_LIKED_SONGS,
            arrayOf(KEY_SONG_ID),
            "$KEY_SONG_ID = ?",
            arrayOf(songId),
            null, null, null
        )
        val isLiked = cursor.count > 0
        cursor.close()
        return isLiked
    }

    fun getLikedSongs(): List<Song> {
        val songs = mutableListOf<Song>()
        val db = readableDatabase
        val cursor = db.query(
            TABLE_LIKED_SONGS,
            arrayOf(KEY_SONG_ID, KEY_SONG_TITLE, KEY_SONG_ARTIST, KEY_SONG_THUMBNAIL),
            null, null, null, null, "$KEY_TIMESTAMP DESC"
        )
        if (cursor.moveToFirst()) {
            do {
                val songId = cursor.getString(cursor.getColumnIndexOrThrow(KEY_SONG_ID))
                val title = cursor.getString(cursor.getColumnIndexOrThrow(KEY_SONG_TITLE))
                val artist = cursor.getString(cursor.getColumnIndexOrThrow(KEY_SONG_ARTIST))
                val thumbnail = cursor.getString(cursor.getColumnIndexOrThrow(KEY_SONG_THUMBNAIL))
                songs.add(Song(id = songId, title = title, artist = artist, thumbnailUrl = thumbnail))
            } while (cursor.moveToNext())
        }
        cursor.close()
        return songs
    }

    // --- LISTENING HISTORY (HISTORIAL) ---
    fun addToHistory(song: Song) {
        if (LocalMusic.isOne(song.id)) return
        val db = writableDatabase
        // Eliminar duplicados recientes para tener un historial limpio
        db.delete(TABLE_HISTORY, "$KEY_SONG_ID = ?", arrayOf(song.id))
        AccountSync.emit { org.json.JSONObject().put("type", "played").put("song", AccountSync.songJson(song)) }
        val values = ContentValues().apply {
            put(KEY_SONG_ID, song.id)
            put(KEY_SONG_TITLE, song.title)
            put(KEY_SONG_ARTIST, song.artist)
            put(KEY_SONG_THUMBNAIL, song.thumbnailUrl)
            put(KEY_TIMESTAMP, System.currentTimeMillis())
        }
        db.insert(TABLE_HISTORY, null, values)
    }

    fun getRecentHistory(limit: Int = 10): List<Song> {
        val songs = mutableListOf<Song>()
        val db = readableDatabase
        val cursor = db.query(
            TABLE_HISTORY,
            arrayOf(KEY_SONG_ID, KEY_SONG_TITLE, KEY_SONG_ARTIST, KEY_SONG_THUMBNAIL),
            null, null, null, null, "$KEY_TIMESTAMP DESC", limit.toString()
        )
        if (cursor.moveToFirst()) {
            do {
                val songId = cursor.getString(cursor.getColumnIndexOrThrow(KEY_SONG_ID))
                val title = cursor.getString(cursor.getColumnIndexOrThrow(KEY_SONG_TITLE))
                val artist = cursor.getString(cursor.getColumnIndexOrThrow(KEY_SONG_ARTIST))
                val thumbnail = cursor.getString(cursor.getColumnIndexOrThrow(KEY_SONG_THUMBNAIL))
                songs.add(Song(id = songId, title = title, artist = artist, thumbnailUrl = thumbnail))
            } while (cursor.moveToNext())
        }
        cursor.close()
        return songs
    }

    // --- ESCUCHAS DETALLADAS (MOTOR DE RECOMENDACIONES) ---

    /** Guarda una escucha: cuánto se oyó y si se saltó. */
    fun recordPlay(song: Song, listenedMs: Long, durationMs: Long, skipped: Boolean, source: String = "") {
        if (LocalMusic.isOne(song.id)) return
        val values = ContentValues().apply {
            put(KEY_SONG_ID, song.id)
            put(KEY_SONG_TITLE, song.title)
            put(KEY_SONG_ARTIST, song.artist)
            put(KEY_SONG_THUMBNAIL, song.thumbnailUrl)
            put(KEY_TIMESTAMP, System.currentTimeMillis())
            put(KEY_LISTENED_MS, listenedMs)
            put(KEY_DURATION_MS, durationMs)
            put(KEY_SKIPPED, if (skipped) 1 else 0)
            put(KEY_SOURCE, source)
        }
        writableDatabase.insert(TABLE_PLAY_EVENTS, null, values)
        AccountSync.playsChanged()
    }

    /** Escuchas hechas en este móvil después de [afterMs] (para el resumen común con el PC). */
    fun getOwnPlaysAfter(afterMs: Long, limit: Int): List<PlayEvent> {
        val out = mutableListOf<PlayEvent>()
        readableDatabase.query(
            TABLE_PLAY_EVENTS, arrayOf(KEY_SONG_ID, KEY_SONG_TITLE, KEY_SONG_ARTIST, KEY_SONG_THUMBNAIL, KEY_TIMESTAMP, KEY_LISTENED_MS),
            "$KEY_TIMESTAMP > ? AND $KEY_SKIPPED = 0 AND $KEY_SOURCE NOT IN (?, ?)", arrayOf(afterMs.toString(), PC_SOURCE, CLOUD_SOURCE), null, null, "$KEY_TIMESTAMP ASC", limit.toString()
        ).use { c ->
            while (c.moveToNext()) out += PlayEvent(Song(c.getString(0), c.getString(1), c.getString(2), c.getString(3)), c.getLong(4), c.getLong(5), 0L, false)
        }
        return out
    }

    /** Último momento del que tenemos escuchas hechas en el PC. */
    fun lastPcPlay(): Long =
        readableDatabase.rawQuery("SELECT MAX($KEY_TIMESTAMP) FROM $TABLE_PLAY_EVENTS WHERE $KEY_SOURCE = ?", arrayOf(PC_SOURCE))
            .use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L }

    /** Guarda escuchas hechas en el PC con su hora de verdad. */
    fun addPcPlays(plays: List<PlayEvent>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            plays.forEach { e ->
                if (hasPlay(db, e)) return@forEach // ya llegó por la cuenta
                db.insert(TABLE_PLAY_EVENTS, null, ContentValues().apply {
                    put(KEY_SONG_ID, e.song.id)
                    put(KEY_SONG_TITLE, e.song.title)
                    put(KEY_SONG_ARTIST, e.song.artist)
                    put(KEY_SONG_THUMBNAIL, e.song.thumbnailUrl)
                    put(KEY_TIMESTAMP, e.timestamp)
                    put(KEY_LISTENED_MS, e.listenedMs)
                    put(KEY_DURATION_MS, 0L)
                    put(KEY_SKIPPED, 0)
                    put(KEY_SOURCE, PC_SOURCE)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Mantiene pequeño el registro de escuchas: guarda los dos últimos años enteros y el de ahora («Tu año») y, si aun así
     * hay demasiadas, deja solo las [maxRows] más recientes (≈150 bytes cada una → ~9 MB como mucho).
     */
    fun prunePlayEvents(maxAgeMs: Long = 1100L * 24 * 60 * 60 * 1000, maxRows: Int = 60_000) {
        val db = writableDatabase
        db.delete(TABLE_PLAY_EVENTS, "$KEY_TIMESTAMP < ?", arrayOf((System.currentTimeMillis() - maxAgeMs).toString()))
        db.execSQL(
            "DELETE FROM $TABLE_PLAY_EVENTS WHERE $KEY_SONG_ENTRY_ID NOT IN " +
                "(SELECT $KEY_SONG_ENTRY_ID FROM $TABLE_PLAY_EVENTS ORDER BY $KEY_TIMESTAMP DESC LIMIT $maxRows)"
        )
        // El historial de "Recientes" solo necesita las últimas canciones
        db.execSQL(
            "DELETE FROM $TABLE_HISTORY WHERE $KEY_SONG_ENTRY_ID NOT IN " +
                "(SELECT $KEY_SONG_ENTRY_ID FROM $TABLE_HISTORY ORDER BY $KEY_TIMESTAMP DESC LIMIT 500)"
        )
    }

    /** Escuchas desde una fecha (las más nuevas primero). */
    fun getPlayEvents(sinceMs: Long = 0L, limit: Int = 5000): List<PlayEvent> {
        val events = mutableListOf<PlayEvent>()
        readableDatabase.query(
            TABLE_PLAY_EVENTS,
            arrayOf(KEY_SONG_ID, KEY_SONG_TITLE, KEY_SONG_ARTIST, KEY_SONG_THUMBNAIL, KEY_TIMESTAMP, KEY_LISTENED_MS, KEY_DURATION_MS, KEY_SKIPPED),
            "$KEY_TIMESTAMP >= ?", arrayOf(sinceMs.toString()), null, null, "$KEY_TIMESTAMP DESC", limit.toString()
        ).use { c ->
            while (c.moveToNext()) {
                events += PlayEvent(
                    song = Song(c.getString(0), c.getString(1), c.getString(2), c.getString(3)),
                    timestamp = c.getLong(4),
                    listenedMs = c.getLong(5),
                    durationMs = c.getLong(6),
                    skipped = c.getInt(7) == 1
                )
            }
        }
        return events
    }

    /** Todas las canciones que tienes en alguna playlist (señal de gusto). */
    /** En qué playlists está esa canción. */
    fun playlistsWith(songId: String): Set<Long> = readableDatabase.query(
        TABLE_PLAYLIST_SONGS, arrayOf(KEY_FOREIGN_PLAYLIST_ID), "$KEY_SONG_ID = ?", arrayOf(songId), null, null, null
    ).use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }

    fun getAllPlaylistSongs(): List<Song> {
        val songs = mutableListOf<Song>()
        readableDatabase.query(
            TABLE_PLAYLIST_SONGS, arrayOf(KEY_SONG_ID, KEY_SONG_TITLE, KEY_SONG_ARTIST, KEY_SONG_THUMBNAIL),
            null, null, null, null, null
        ).use { c -> while (c.moveToNext()) songs += Song(c.getString(0), c.getString(1), c.getString(2), c.getString(3)) }
        return songs
    }

    // --- "NO ME INTERESA" ---

    /** Desde la 3.14 lo marcado vive en [Hidden]; esta tabla es la de las copias de seguridad. */
    fun setHidden(items: List<HiddenItem>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_HIDDEN, null, null)
            items.forEach { x ->
                db.insertWithOnConflict(TABLE_HIDDEN, null, ContentValues().apply {
                    put(KEY_HIDDEN_TYPE, x.type); put(KEY_HIDDEN_KEY, x.key); put(KEY_HIDDEN_LABEL, x.label)
                    put(KEY_TIMESTAMP, x.at)
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun getHidden(): List<HiddenItem> {
        val items = mutableListOf<HiddenItem>()
        readableDatabase.query(
            TABLE_HIDDEN, arrayOf(KEY_HIDDEN_TYPE, KEY_HIDDEN_KEY, KEY_HIDDEN_LABEL),
            null, null, null, null, "$KEY_TIMESTAMP DESC"
        ).use { c -> while (c.moveToNext()) items += HiddenItem(c.getString(0), c.getString(1), c.getString(2)) }
        return items
    }
}

data class PlayEvent(
    val song: Song,
    val timestamp: Long,
    val listenedMs: Long,
    val durationMs: Long,
    val skipped: Boolean
)

data class HiddenItem(val type: String, val key: String, val label: String, val at: Long = 0)
