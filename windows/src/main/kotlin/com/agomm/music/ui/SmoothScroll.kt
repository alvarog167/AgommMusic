package com.agomm.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/**
 * Rueda del ratón suave: cada golpe de rueda suma distancia y la lista se desliza hasta allí con
 * inercia (se frena poco a poco) en vez de saltar a trompicones. Con el panel táctil también va fino.
 */
private class WheelGlide(private val state: ScrollableState) {
    private var pending = 0f
    private var job: Job? = null

    fun push(px: Float, scope: CoroutineScope) {
        // Al cambiar de sentido se olvida lo que quedaba
        if (pending != 0f && sign(px) != sign(pending)) pending = 0f
        pending += px
        if (job?.isActive == true) return
        job = scope.launch {
            var edge = false
            try {
                state.scroll(MutatePriority.UserInput) {
                    var last = androidx.compose.runtime.withFrameNanos { it }
                    while (abs(pending) > 0.5f) {
                        val now = androidx.compose.runtime.withFrameNanos { it }
                        val dt = ((now - last) / 1e9f).coerceIn(0.001f, 0.05f)
                        last = now
                        val move = pending * (1f - exp(-dt / TAU))
                        val used = scrollBy(move)
                        pending -= move
                        // Llegó al principio o al final
                        if (abs(used) < abs(move) * 0.5f) { edge = true; break }
                    }
                }
            } finally {
                // Solo se tira lo que quedaba si se llegó al borde o se canceló (otro scroll, arrastrar la barra);
                // si entró un golpe de rueda justo al acabar, se sigue con él
                if (edge || abs(pending) <= 0.5f || job?.isCancelled == true) pending = 0f
            }
            if (pending != 0f) { val left = pending; pending = 0f; job = null; push(left, scope) }
        }
    }

    companion object { const val TAU = 0.075f }
}

/** Pon esto ANTES del scroll de la lista (más afuera) para que la rueda vaya suave. */
fun Modifier.smoothWheel(state: ScrollableState, vertical: Boolean = true): Modifier = composed {
    val scope = rememberCoroutineScope()
    val glide = remember(state) { WheelGlide(state) }
    val step = with(LocalDensity.current) { 120.dp.toPx() }
    pointerInput(state, vertical) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                if (e.type != PointerEventType.Scroll) continue
                val change = e.changes.firstOrNull() ?: continue
                if (change.isConsumed) continue
                val d = change.scrollDelta
                val amount = if (vertical) {
                    if (e.keyboardModifiers.isShiftPressed) 0f else d.y
                } else when {
                    d.x != 0f -> d.x
                    e.keyboardModifiers.isShiftPressed -> d.y
                    else -> 0f
                }
                if (amount == 0f) continue
                if (amount > 0f && !state.canScrollForward || amount < 0f && !state.canScrollBackward) continue
                e.changes.forEach { it.consume() }
                glide.push(amount * step, scope)
            }
        }
    }
}

/** verticalScroll con rueda suave. */
fun Modifier.smoothVerticalScroll(state: ScrollState? = null): Modifier = composed {
    val st = state ?: rememberScrollState()
    smoothWheel(st).verticalScroll(st)
}

/** horizontalScroll con rueda suave (Mayús + rueda, o el panel táctil). */
fun Modifier.smoothHorizontalScroll(state: ScrollState? = null): Modifier = composed {
    val st = state ?: rememberScrollState()
    smoothWheel(st, vertical = false).horizontalScroll(st)
}

/**
 * Cada fila de la lista aparece con un fundido y subiendo un poco al entrar en pantalla.
 * [horizontal]: en las estanterías entran desde la derecha.
 */
fun Modifier.revealOnScroll(horizontal: Boolean = false): Modifier = composed {
    val p = remember { Animatable(0f) }
    val dist = with(LocalDensity.current) { (if (horizontal) 28.dp else 22.dp).toPx() }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }
    graphicsLayer {
        val v = p.value
        alpha = v
        if (horizontal) translationX = (1f - v) * dist else translationY = (1f - v) * dist
        val sc = 0.97f + 0.03f * v
        scaleX = sc; scaleY = sc
    }
}

/**
 * Envuelve el contenido de una LazyColumn/LazyRow para que cada fila entre animada la primera vez
 * que sale en pantalla (al volver atrás ya no se repite). [seen] vive mientras la lista.
 */
@Composable
private fun Reveal(seen: MutableSet<Any>, horizontal: Boolean, id: Any, content: @Composable () -> Unit) {
    val first = remember(id) { seen.add(id) }
    Box(if (first) Modifier.revealOnScroll(horizontal) else Modifier) { content() }
}

internal class RevealScope(
    private val inner: LazyListScope,
    private val horizontal: Boolean,
    private val seen: MutableSet<Any>
) : LazyListScope by inner {
    private var slot = 0

    override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) {
        val id: Any = key ?: "slot${slot}"
        slot++
        val sn = seen; val h = horizontal
        inner.item(key, contentType) { Reveal(sn, h, id) { content() } }
    }

    override fun items(count: Int, key: ((Int) -> Any)?, contentType: (Int) -> Any?, itemContent: @Composable LazyItemScope.(Int) -> Unit) {
        val s = slot++
        val sn = seen; val h = horizontal
        inner.items(count, key, contentType) { i -> Reveal(sn, h, key?.invoke(i) ?: "slot$s:$i") { itemContent(i) } }
    }
}
