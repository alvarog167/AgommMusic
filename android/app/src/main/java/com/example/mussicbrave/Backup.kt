package com.example.mussicbrave

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.database.Cursor
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Copia de seguridad de tu biblioteca en un archivo (.json) que guardas donde quieras
 * (Drive, Descargas, WhatsApp…). Incluye playlists, me gusta, historial, tus escuchas (de las que
 * salen las recomendaciones), lo que marcaste como "no me interesa", artistas seguidos,
 * búsquedas recientes, carpetas, momentos, recortes, notas y ajustes. No incluye el audio descargado (pesa mucho y se vuelve a bajar).
 */
object Backup {

    private const val FORMAT = "agommmusic-backup"
    private const val VERSION = 1

    private val TABLES = listOf("playlists", "playlist_songs", "liked_songs", "listening_history", "play_events", "hidden_items")
    private val PREFS = listOf("settings", "followed_artists", "search")

    data class Summary(val playlists: Int, val liked: Int, val plays: Int)

    suspend fun export(context: Context, uri: Uri): Summary = withContext(Dispatchers.IO) {
        val (json, summary) = build(context)
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) }
            ?: error(tr("No se ha podido escribir el archivo"))
        summary
    }

    /** La biblioteca entera como texto (lo mismo que el archivo de copia); la usa también la copia en la nube. */
    fun buildJson(context: Context): Pair<String, Summary> = build(context)

    private fun type(e: Hidden.Entry) = if (e.isArtist) PlaylistDatabaseHelper.HIDDEN_ARTIST else PlaylistDatabaseHelper.HIDDEN_SONG

    /** Lo marcado como «No me interesa» en una versión anterior pasa a [Hidden]. */
    fun moveHidden(context: Context) {
        val prefs = context.getSharedPreferences(AUTO_PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("hidden_moved", false)) return
        restoreHidden(context, replace = false)
        prefs.edit().putBoolean("hidden_moved", true).apply()
    }

    private fun restoreHidden(context: Context, replace: Boolean) {
        val saved = PlaylistDatabaseHelper(context).getHidden()
        val now = Hidden.all
        if (replace) now.filter { e -> saved.none { it.type == type(e) && it.key == e.key } }.forEach(Hidden::show)
        saved.filter { x -> now.none { type(it) == x.type && it.key == x.key } }.asReversed().forEach { Hidden.put(it.type == PlaylistDatabaseHelper.HIDDEN_ARTIST, it.key, it.label) }
    }

    private fun build(context: Context): Pair<String, Summary> {
        PlaylistDatabaseHelper(context).setHidden(Hidden.all.filter { it.until == 0L }.map { HiddenItem(type(it), it.key, it.label, it.at) })
        val db = PlaylistDatabaseHelper(context).readableDatabase
        val root = JSONObject().put("format", FORMAT).put("version", VERSION).put("createdAt", System.currentTimeMillis())
        val tables = JSONObject()
        val counts = HashMap<String, Int>()
        TABLES.forEach { table ->
            val rows = JSONArray()
            runCatching {
                db.rawQuery("SELECT * FROM $table", null).use { c ->
                    while (c.moveToNext()) rows.put(rowToJson(c))
                }
            }
            counts[table] = rows.length()
            tables.put(table, rows)
        }
        root.put("tables", tables)

        val prefs = JSONObject()
        PREFS.forEach { name ->
            val values = JSONObject()
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                when (value) {
                    is Set<*> -> values.put(key, JSONObject().put("set", JSONArray(value.map { it.toString() })))
                    is Boolean, is Int, is Long, is Float, is String -> values.put(key, JSONObject().put(typeOf(value), value))
                }
            }
            prefs.put(name, values)
        }
        root.put("prefs", prefs)
        // Cada playlist, por su número en esta copia: su id de la cuenta puede ser otro al restaurar en otro móvil
        val inside = Folders.placed(); val where = JSONObject(); val pinned = JSONObject(); val faces = JSONObject(); val abouts = JSONObject()
        PlaylistDatabaseHelper(context).run { uids(getAllPlaylists().map { it.id }) }.forEach { (id, uid) -> inside[uid]?.let { where.put(id.toString(), it) }; if (Pins.has(uid)) pinned.put(id.toString(), true); Faces.of(uid)?.let { faces.put(id.toString(), it) }; Notes.ofList(uid)?.let { abouts.put(id.toString(), it) } }
        root.put("folders", JSONObject().apply { Folders.all.forEach { put(it.id, it.name) } }).put("placed", where).put("pinned", pinned).put("faces", faces).put("abouts", abouts)
        root.put("marks", Extras.pack(Extras.MOMENT, Extras.CUT, Extras.NOTE, Extras.STATION, Extras.SMART, Extras.DISC))

        return root.toString() to Summary(counts["playlists"] ?: 0, counts["liked_songs"] ?: 0, counts["play_events"] ?: 0)
    }

    // ------------------------------------------------------------------ Copia automática semanal

    private const val AUTO_PREFS = "backup"
    private const val KEY_LAST = "last_auto"
    private const val KEY_URI = "auto_uri"
    private const val AUTO_EVERY_MS = 7L * 24 * 60 * 60 * 1000
    const val AUTO_FILE = "AgommMusic-copia.json"
    const val AUTO_FOLDER = "AgommMusic"

    /**
     * Busca la copia en su sitio de siempre (Descargas/AgommMusic/AgommMusic-copia.json).
     * Android solo deja ver la que hizo esta misma instalación; si se reinstaló, devuelve null
     * y hay que elegir el archivo a mano.
     */
    fun findDefault(context: Context): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = context.contentResolver
        // 1) La que guardamos nosotros (si aún se puede leer)
        context.getSharedPreferences(AUTO_PREFS, Context.MODE_PRIVATE).getString(KEY_URI, null)?.let { saved ->
            val uri = Uri.parse(saved)
            if (runCatching { resolver.openInputStream(uri)?.use { it.read() >= 0 } }.getOrDefault(false) == true) return uri
        }
        // 2) Buscarla por nombre en Descargas/AgommMusic
        return runCatching {
            resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns._ID),
                MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                arrayOf("AgommMusic-copia%", Environment.DIRECTORY_DOWNLOADS + "/" + AUTO_FOLDER + "/"),
                MediaStore.MediaColumns.DATE_MODIFIED + " DESC"
            )?.use { c ->
                if (c.moveToFirst()) android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)) else null
            }
        }.getOrNull()
    }

    /** Selector de archivos que se abre directamente en Descargas/AgommMusic. */
    class PickBackup : androidx.activity.result.contract.ActivityResultContracts.OpenDocument() {
        override fun createIntent(context: Context, input: Array<String>): android.content.Intent =
            super.createIntent(context, input).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    putExtra(
                        android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                        Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload%2F" + AUTO_FOLDER)
                    )
                }
            }
    }

    /** Cuándo se hizo la última copia automática (0 = nunca). */
    fun lastAutoBackup(context: Context): Long =
        context.getSharedPreferences(AUTO_PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST, 0L)

    /**
     * Una vez por semana guarda la copia en Descargas/AgommMusic. Siempre es el mismo archivo:
     * la copia nueva sustituye a la anterior, así solo hay una y no ocupa espacio de más.
     * Queda fuera de la app, así que sobrevive aunque la desinstales.
     */
    @Synchronized
    fun autoBackupIfDue(context: Context, force: Boolean = false) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val prefs = context.getSharedPreferences(AUTO_PREFS, Context.MODE_PRIVATE)
        if (!force && System.currentTimeMillis() - prefs.getLong(KEY_LAST, 0L) < AUTO_EVERY_MS) return
        try {
            val (json, _) = build(context)
            if (json.length < 200) return // biblioteca vacía (p. ej. recién instalada): no machacamos una copia buena
            val resolver = context.contentResolver
            val bytes = json.toByteArray()
            // 1) Sobrescribimos la copia anterior si sigue siendo nuestra
            val written = prefs.getString(KEY_URI, null)?.let { saved ->
                runCatching { resolver.openOutputStream(Uri.parse(saved), "wt")?.use { it.write(bytes) } != null }.getOrDefault(false)
            } ?: false
            if (!written) {
                // 2) Si no, borramos las que hayamos dejado antes y creamos una nueva
                val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                val folder = Environment.DIRECTORY_DOWNLOADS + "/" + AUTO_FOLDER + "/"
                runCatching {
                    resolver.delete(collection,
                        MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                        arrayOf("AgommMusic-copia%", folder))
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, AUTO_FILE)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                }
                val uri = resolver.insert(collection, values) ?: return
                resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: return
                prefs.edit().putString(KEY_URI, uri.toString()).apply()
            }
            prefs.edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
        } catch (e: Exception) {
            android.util.Log.w("Backup", "Copia automática fallida", e)
        }
    }

    /** Sustituye tu biblioteca por la de la copia. Devuelve un resumen de lo restaurado. */
    suspend fun restore(context: Context, uri: Uri): Summary = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: error(tr("No se ha podido abrir el archivo"))
        restoreJson(context, text)
    }

    /** Sustituye tu biblioteca por la de una copia en texto (archivo o nube). */
    suspend fun restoreJson(context: Context, text: String): Summary = withContext(Dispatchers.IO) {
        val root = runCatching { JSONObject(text) }.getOrNull()
        require(root != null && root.optString("format") == FORMAT) { tr("Ese archivo no es una copia de AgommMusic") }
        val tables = root.optJSONObject("tables") ?: JSONObject()

        val db = PlaylistDatabaseHelper(context).writableDatabase
        db.beginTransaction()
        try {
            TABLES.forEach { table ->
                val rows = tables.optJSONArray(table) ?: return@forEach
                // Solo las columnas que existen en esta versión de la app (por si la copia es de otra)
                val columns = db.rawQuery("SELECT * FROM $table LIMIT 0", null).use { it.columnNames.toSet() }
                db.delete(table, null, null)
                for (i in 0 until rows.length()) {
                    val row = rows.optJSONObject(i) ?: continue
                    val values = android.content.ContentValues()
                    row.keys().forEach { key ->
                        if (key !in columns) return@forEach
                        when (val v = row.get(key)) {
                            JSONObject.NULL -> values.putNull(key)
                            is Int -> values.put(key, v.toLong())
                            is Long -> values.put(key, v)
                            is Double -> values.put(key, v)
                            is Boolean -> values.put(key, if (v) 1 else 0)
                            else -> values.put(key, v.toString())
                        }
                    }
                    db.insert(table, null, values)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        root.optJSONObject("prefs")?.let { prefs ->
            PREFS.forEach { name ->
                val values = prefs.optJSONObject(name) ?: return@forEach
                val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
                values.keys().forEach { key ->
                    val box = values.optJSONObject(key) ?: return@forEach
                    when {
                        box.has("set") -> box.optJSONArray("set")?.let { a -> editor.putStringSet(key, (0 until a.length()).map { a.getString(it) }.toSet()) }
                        box.has("b") -> editor.putBoolean(key, box.getBoolean("b"))
                        box.has("i") -> editor.putInt(key, box.getInt("i"))
                        box.has("l") -> editor.putLong(key, box.getLong("l"))
                        box.has("f") -> editor.putFloat(key, box.getDouble("f").toFloat())
                        box.has("s") -> editor.putString(key, box.getString("s"))
                    }
                }
                editor.commit()
            }
        }
        if (tables.has("hidden_items")) restoreHidden(context, replace = true)
        root.optJSONObject("folders")?.let { saved ->
            Folders.all.filter { !saved.has(it.id) }.forEach { Folders.remove(it.id) }
            saved.keys().forEach { Folders.restore(it, saved.optString(it)) }
            val inside = root.optJSONObject("placed") ?: JSONObject()
            PlaylistDatabaseHelper(context).run { uids(getAllPlaylists().map { it.id }) }.forEach { (id, uid) ->
                Folders.put(uid, inside.optString(id.toString()).ifEmpty { null })
                root.optJSONObject("pinned")?.let { Pins.set(uid, it.has(id.toString())) }
                root.optJSONObject("faces")?.let { Faces.set(uid, it.optString(id.toString()).ifEmpty { null }) }
                root.optJSONObject("abouts")?.optString(id.toString())?.ifEmpty { null }?.let { Notes.set(Notes.key(uid), it) }
            }
        }
        root.optJSONObject("marks")?.let { Extras.unpack(it, true, Extras.MOMENT, Extras.CUT, Extras.NOTE, Extras.STATION, Extras.SMART, Extras.DISC) }
        // Las recomendaciones guardadas eran de la biblioteca anterior: se recalculan
        File(context.filesDir, "home_recs.json").delete()
        val t = root.optJSONObject("tables")
        Summary(t?.optJSONArray("playlists")?.length() ?: 0, t?.optJSONArray("liked_songs")?.length() ?: 0, t?.optJSONArray("play_events")?.length() ?: 0)
    }

    private fun typeOf(value: Any) = when (value) {
        is Boolean -> "b"
        is Int -> "i"
        is Long -> "l"
        is Float -> "f"
        else -> "s"
    }

    private fun rowToJson(c: Cursor): JSONObject {
        val o = JSONObject()
        for (i in 0 until c.columnCount) {
            val name = c.getColumnName(i)
            when (c.getType(i)) {
                Cursor.FIELD_TYPE_NULL -> o.put(name, JSONObject.NULL)
                Cursor.FIELD_TYPE_INTEGER -> o.put(name, c.getLong(i))
                Cursor.FIELD_TYPE_FLOAT -> o.put(name, c.getDouble(i))
                Cursor.FIELD_TYPE_BLOB -> Unit
                else -> o.put(name, c.getString(i))
            }
        }
        return o
    }
}
