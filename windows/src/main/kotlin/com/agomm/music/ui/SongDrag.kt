package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Playlist
import com.agomm.music.Song
import com.agomm.music.songsLabel
import kotlin.math.roundToInt

/** Arrastrar con el ratón: canciones hasta una playlist, «Tus me gusta» o la cola, y playlists hasta una carpeta. */
object SongDrag {
    /** Las que se están llevando; vacío si no se arrastra nada. */
    var songs by mutableStateOf<List<Song>>(emptyList())
        private set
    /** Dónde está el ratón, en la ventana. */
    var at by mutableStateOf(Offset.Zero)
        private set
    /** El sitio que tiene debajo, si se puede soltar ahí. */
    var over by mutableStateOf<String?>(null)
        private set
    /** La playlist que se está llevando, si es una playlist. */
    var list by mutableStateOf<Playlist?>(null)
        private set
    val active get() = songs.isNotEmpty() || list != null

    private class Target(val area: Rect, val drop: ((List<Song>) -> Unit)?, val dropList: ((Playlist) -> Unit)?)
    private val targets = HashMap<String, Target>()

    internal fun place(key: String, area: Rect, drop: ((List<Song>) -> Unit)?, dropList: ((Playlist) -> Unit)?) { targets[key] = Target(area, drop, dropList) }
    internal fun forget(key: String) { targets.remove(key); if (over == key) over = null }

    internal fun start(what: List<Song>, where: Offset) { list = null; songs = what; move(where) }
    internal fun start(what: Playlist, where: Offset) { songs = emptyList(); list = what; move(where) }
    internal fun move(where: Offset) {
        at = where
        over = targets.entries.firstOrNull { (_, t) -> t.area.contains(where) && (if (list != null) t.dropList else t.drop) != null }?.key
    }
    internal fun cancel() { songs = emptyList(); list = null; over = null }
    internal fun drop() {
        val what = songs; val whole = list
        val where = over?.let { targets[it] }
        cancel()
        if (whole != null) where?.dropList?.invoke(whole) else if (what.isNotEmpty()) where?.drop?.invoke(what)
    }
}

/** Se puede coger y llevar a una lista. Hasta que el ratón no se mueve de verdad, sigue siendo un clic normal. */
@Composable
fun Modifier.dragSongs(songs: () -> List<Song>): Modifier = carry { SongDrag.start(songs(), it) }

/** Una playlist de la barra, para llevarla a una carpeta. */
@Composable
fun Modifier.dragList(p: Playlist): Modifier = carry { SongDrag.start(p, it) }

@Composable
private fun Modifier.carry(start: (Offset) -> Unit): Modifier {
    val begin by rememberUpdatedState(start)
    val here = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun inWindow(p: Offset) = here[0]?.takeIf { it.isAttached }?.localToRoot(p) ?: SongDrag.at
    return onGloballyPositioned { here[0] = it }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            var mine = false
            try {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val c = e.changes.firstOrNull { it.id == down.id } ?: break
                    if (!mine) {
                        if (!c.pressed) break
                        if ((c.position - down.position).getDistance() < 8.dp.toPx()) continue
                        mine = true
                        begin(inWindow(c.position))
                    }
                    c.consume() // si no, al soltar contaría como un clic en la fila
                    if (!c.pressed) { SongDrag.drop(); break }
                    SongDrag.move(inWindow(c.position))
                }
            } finally {
                if (mine) SongDrag.cancel() // la fila ha desaparecido a medio arrastrar
            }
        }
    }
}

/** Aquí se pueden soltar canciones: se marca al pasar por encima. */
@Composable
fun Modifier.dropSongs(key: String, onList: ((Playlist) -> Unit)? = null, onDrop: ((List<Song>) -> Unit)?): Modifier {
    val drop by rememberUpdatedState(onDrop); val dropList by rememberUpdatedState(onList)
    DisposableEffect(key) { onDispose { SongDrag.forget(key) } }
    return onGloballyPositioned { SongDrag.place(key, it.boundsInRoot(), { s -> drop?.invoke(s) }, onList?.let { { p -> dropList?.invoke(p) } }) }
        .then(if (SongDrag.over == key) Modifier.border(2.dp, Green, RoundedCornerShape(10.dp)) else Modifier)
}

/** Con canciones cogidas, la lista se mueve sola al acercar el ratón a su borde de arriba o de abajo. */
@Composable
fun Modifier.scrollWhileDragging(state: LazyListState): Modifier {
    var area by remember { mutableStateOf(Rect.Zero) }
    LaunchedEffect(SongDrag.active) {
        var last = withFrameNanos { it }
        while (SongDrag.active) {
            val now = withFrameNanos { it }
            val frames = ((now - last) / 16_666_667f).coerceAtMost(4f); last = now
            val p = SongDrag.at
            if (p.x in area.left..area.right && p.y in area.top..area.bottom) {
                val edge = (area.height / 5).coerceAtMost(90f)
                val push = if (p.y < area.top + edge) (p.y - area.top - edge) / edge else if (p.y > area.bottom - edge) (p.y - area.bottom + edge) / edge else 0f
                if (push != 0f) { state.scrollBy(push * 16f * frames); SongDrag.move(p) } // la que hay debajo ya es otra
            }
        }
    }
    return onGloballyPositioned { area = it.boundsInRoot() }
}

/** Lo que se lleva cogido, junto al ratón. */
@Composable
fun DraggedSongs() {
    val songs = SongDrag.songs; val list = SongDrag.list
    if (songs.isEmpty() && list == null) return
    var origin by remember { mutableStateOf(Offset.Zero) }
    Row(
        Modifier.onGloballyPositioned { origin = it.parentLayoutCoordinates?.positionInRoot() ?: Offset.Zero }
            .offset { IntOffset((SongDrag.at.x - origin.x).roundToInt() + 14.dp.roundToPx(), (SongDrag.at.y - origin.y).roundToInt() + 10.dp.roundToPx()) }
            .alpha(if (SongDrag.over != null) 1f else 0.85f)
            .shadow(14.dp, RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp)).background(Elevated).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (list != null) PlaylistCover(list.face, Modifier.size(38.dp).clip(RoundedCornerShape(8.dp))) else Thumb(songs.first().thumbnailUrl, Modifier.size(38.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.widthIn(max = 220.dp)) {
            Text(list?.name ?: if (songs.size == 1) songs.first().title else songsLabel(songs.size), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (songs.size == 1) Text(songs.first().artist, color = TextSub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (SongDrag.over != null) {
            Spacer(Modifier.width(10.dp))
            Icon(Ico.Add, null, tint = Green, modifier = Modifier.size(20.dp))
        }
    }
}
