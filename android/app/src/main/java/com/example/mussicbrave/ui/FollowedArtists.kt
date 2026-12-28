package com.example.mussicbrave.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

data class FollowedArtist(val name: String, val channelId: String, val avatarUrl: String?)

/** Artistas que sigues (se guardan en el móvil). */
class FollowedArtists(context: Context) {

    private val prefs = context.getSharedPreferences("followed_artists", Context.MODE_PRIVATE)

    var artists by mutableStateOf(load())
        private set

    /** Volver a leer (p. ej. después de seguir o dejar de seguir desde el PC). */
    fun reload() {
        artists = load()
    }

    fun isFollowing(channelId: String?) = channelId != null && artists.any { it.channelId == channelId }

    fun toggle(artist: FollowedArtist): Boolean {
        val following = isFollowing(artist.channelId)
        artists = if (following) {
            artists.filterNot { it.channelId == artist.channelId }
        } else {
            listOf(artist) + artists
        }
        save()
        com.example.mussicbrave.AccountSync.emit {
            if (following) JSONObject().put("type", "unfollow").put("artistId", artist.channelId)
            else JSONObject().put("type", "follow").put("artistId", artist.channelId).put("name", artist.name).put("avatar", artist.avatarUrl ?: "")
        }
        return !following
    }

    private fun save() {
        val array = JSONArray()
        artists.forEach {
            array.put(JSONObject().put("name", it.name).put("id", it.channelId).put("avatar", it.avatarUrl ?: ""))
        }
        prefs.edit().putString("artists", array.toString()).apply()
        version++
        com.example.mussicbrave.PcLink.notifyChanged()
    }

    companion object {
        /** Cambia cada vez que se guardan, para que la pantalla vuelva a leerlos si se ha seguido a alguien hablando. */
        var version by mutableIntStateOf(0)
            private set
    }

    private fun load(): List<FollowedArtist> = try {
        val array = JSONArray(prefs.getString("artists", "[]"))
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            FollowedArtist(o.getString("name"), o.getString("id"), o.optString("avatar").ifBlank { null })
        }
    } catch (e: Exception) {
        emptyList()
    }
}
