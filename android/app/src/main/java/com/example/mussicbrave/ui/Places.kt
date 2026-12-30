package com.example.mussicbrave.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.currentCompositeKeyHash
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Por dónde ibas en cada pantalla: al volver atrás, la lista sigue donde la dejaste. El mismo archivo en el PC y en el móvil. */
object Places {
    data class Spot(val index: Int, val offset: Int, val total: Int)
    private val spots = LinkedHashMap<Pair<Any, Any>, Spot>()
    /** Si a esa pantalla aún se puede volver. */
    var alive: (Any) -> Boolean = { true }

    fun of(place: Any, list: Any) = spots[place to list]
    fun leave(place: Any, list: Any, s: Spot) {
        spots.remove(place to list)
        if (s.index + s.offset > 0 && alive(place)) spots[place to list] = s
        while (spots.size > 100) spots.remove(spots.keys.first())
    }
    /** Se entra de nuevas: desde arriba. */
    fun forget(place: Any) { spots.keys.removeAll { it.first == place } }
}

/** La pantalla en la que está lo que se pinta (null: un panel o un cuadro). */
val LocalPlace = staticCompositionLocalOf<Any?> { null }

@Composable
fun rememberPlace(): LazyListState {
    val place = LocalPlace.current ?: return rememberLazyListState()
    val now by rememberUpdatedState(place)
    val list: Any = currentCompositeKeyHash
    val was = remember { Places.of(place, list) }
    val state = rememberLazyListState(was?.index ?: 0, was?.offset ?: 0)
    LaunchedEffect(Unit) {
        // Lo que se carga al entrar todavía no está: se vuelve al sitio cuando llega, si no se ha tocado la lista
        val w = was ?: return@LaunchedEffect
        withTimeoutOrNull(1500) { snapshotFlow { state.isScrollInProgress || state.layoutInfo.totalItemsCount >= w.total }.first { it } }
        if (!state.isScrollInProgress && state.firstVisibleItemIndex < w.index) state.scrollToItem(w.index, w.offset)
    }
    DisposableEffect(Unit) { onDispose { Places.leave(now, list, Places.Spot(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, state.layoutInfo.totalItemsCount)) } }
    return state
}
