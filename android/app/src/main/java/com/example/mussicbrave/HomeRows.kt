package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * Qué filas salen en Inicio. Se guardan las que se quitan: así, una nueva sale sola. Es de cada aparato. El mismo
 * archivo en el PC y en el móvil; cada uno enseña las suyas ([phone], [desktop]).
 */
object HomeRows {
    private var hidden by mutableStateOf<Set<String>>(emptySet())
    private var file: File? = null

    val phone: List<Pair<String, String>> get() = listOf(
        "mixes" to tr("Hecho para ti"), "stats" to tr("Tu resumen"), "friends" to tr("Amigos"), "together" to tr("Jam y Blend"),
        "tasting" to tr("Música nueva, por el estribillo"), "quiz" to tr("Adivina la canción"), "started" to tr("Seguir escuchando"), "stations" to tr("Tus emisoras"),
        "recent" to tr("Escuchado recientemente"), "because" to tr("Porque escuchaste…"), "artists" to tr("Tus artistas favoritos"),
        "recs" to tr("Recomendado para ti"), "similar" to tr("Lo que escuchan otros fans"), "playlists" to tr("Tus playlists"), "genres" to tr("Explora géneros"), "discs" to tr("Tus álbumes")
    )
    val desktop: List<Pair<String, String>> get() = listOf(
        "mixes" to tr("Hecho para ti"), "tasting" to tr("Música nueva, por el estribillo"), "quiz" to tr("Adivina la canción"), "because" to tr("Porque escuchaste…"),
        "similar" to tr("Artistas que te pueden gustar"), "latest" to tr("Lo último de tus artistas"), "artists" to tr("Tus artistas"), "again" to tr("Volver a escuchar"),
        "started" to tr("Seguir escuchando"), "stations" to tr("Tus emisoras"), "recent" to tr("Escuchado recientemente"), "playlists" to tr("Tus playlists"), "genres" to tr("Para escuchar ahora"), "discs" to tr("Tus álbumes")
    )

    @Synchronized
    fun init(f: File) {
        if (file != null) return
        file = f
        hidden = runCatching { f.readLines().filter { it.isNotBlank() }.toSet() }.getOrDefault(emptySet())
    }

    fun shows(row: String) = row !in hidden
    fun count(rows: List<Pair<String, String>>) = rows.count { it.first in hidden }

    @Synchronized
    fun show(row: String, on: Boolean) {
        hidden = if (on) hidden - row else hidden + row
        runCatching { file?.writeText(hidden.joinToString("\n")) }
    }

    fun showAll() = hidden.forEach { show(it, true) }
}
