package com.example.mussicbrave.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * El reproductor tal como lo ve el coche: el de verdad, salvo que, mientras se habla con el asistente, en el sitio del título
 * sale lo que va oyendo y lo que contesta. Conduciendo no se mira el móvil, y es lo único que se puede escribir en la
 * tarjeta de Android Auto; y en el de la portada, su burbuja, que es lo único que se puede dibujar. Y, fuera del coche, el verso que suena si se ha pedido ([sing]).
 */
@OptIn(UnstableApi::class)
class CarPlayer(player: Player) : ForwardingPlayer(player) {
    private val listeners = LinkedHashSet<Player.Listener>()
    private var title: String? = null
    private var below: String? = null
    private var art: Uri? = null

    /** Enseña [title] y, debajo, [below], con [art] de portada; null: vuelve la canción. */
    fun note(title: String?, below: String? = null, art: Uri? = null) {
        if (title == this.title && below == this.below && art == this.art) return
        this.title = title; this.below = below; this.art = art
        val m = mediaMetadata; listeners.toList().forEach { it.onMediaMetadataChanged(m) }
    }

    private var line: String? = null
    /** «Letra en la notificación»: el verso que suena, donde pone el artista; null: el artista. */
    fun sing(line: String?) {
        if (line == this.line) return
        this.line = line
        if (title == null) { val m = mediaMetadata; listeners.toList().forEach { it.onMediaMetadataChanged(m) } }
    }

    private var song: String? = null
    /** La canción que dice la emisora de radio que suena, debajo de su nombre. */
    fun air(song: String?) {
        if (song == this.song) return
        this.song = song
        if (title == null) { val m = mediaMetadata; listeners.toList().forEach { it.onMediaMetadataChanged(m) } }
    }

    override fun getMediaMetadata(): MediaMetadata = super.getMediaMetadata().let { m ->
        val t = title ?: return (line ?: song)?.let { m.buildUpon().setArtist(it).build() } ?: m
        m.buildUpon().setTitle(t).setDisplayTitle(null).setArtist(below ?: m.title).setAlbumTitle(null).setSubtitle(null)
            .apply { art?.let { setArtworkData(null, null).setArtworkUri(it) } }.build()
    }

    override fun addListener(listener: Player.Listener) { listeners.add(listener); super.addListener(listener) }
    override fun removeListener(listener: Player.Listener) { listeners.remove(listener); super.removeListener(listener) }
}
