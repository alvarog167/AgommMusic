package com.example.mussicbrave

/**
 * Una playlist en un archivo CSV: se abre en cualquier hoja de cálculo, vale para llevarla a otro servicio (lleva las
 * columnas de Exportify) y se puede volver a importar aquí. Con el enlace de cada una vuelven justo las mismas, sin buscarlas.
 */
object ListFile {
    const val LINK = "agommmusic link"; const val COVER = "cover"

    fun csv(songs: List<Song>): String = songs.joinToString("\r\n", "\uFEFFTrack Name,Artist Name(s),AgommMusic Link,Cover\r\n", "\r\n") { s ->
        listOf(s.title, s.artist, SongLink.of(s), s.thumbnailUrl).joinToString(",", transform = ::cell)
    }

    /** Un título que empieza por «=» o parecido sería una fórmula para la hoja de cálculo: con un espacio delante es texto. */
    private fun cell(t: String) = "\"" + (if (t.firstOrNull() in setOf('=', '+', '-', '@')) " " else "") + t.replace("\"", "\"\"") + "\""

    /** El nombre del archivo: el de la playlist, sin lo que no se puede poner. */
    fun name(playlist: String) = playlist.map { if (it in "\\/:*?\"<>|" || it.isISOControl()) ' ' else it }.joinToString("").replace(Regex(" +"), " ").trim(' ', '.').take(80).trim().ifEmpty { "playlist" } + ".csv"

    /** La canción de una fila que hizo la propia app; null si no lleva su enlace. */
    fun song(link: String?, title: String, artist: String, cover: String?): Song? {
        val id = SongLink.parse(link) ?: return null
        return Song(id, title, artist, cover?.trim()?.let(::safeImage) ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg")
    }
}
