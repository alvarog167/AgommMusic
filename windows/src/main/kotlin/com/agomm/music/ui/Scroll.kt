package com.agomm.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val barStyle = ScrollbarStyle(
    minimalHeight = 48.dp, thickness = 8.dp, shape = RoundedCornerShape(4.dp), hoverDurationMillis = 200,
    unhoverColor = Color.White.copy(alpha = 0.32f), hoverColor = Color.White.copy(alpha = 0.6f)
)

/** Lista con barra de desplazamiento fina (se aclara al acercar el ratón). */
@Composable
fun ScrollColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: LazyListScope.() -> Unit
) {
    val seen = remember { HashSet<Any>() }
    Box(modifier.smoothWheel(state)) {
        LazyColumn(Modifier.fillMaxSize(), state, contentPadding, horizontalAlignment = horizontalAlignment) { RevealScope(this, false, seen).content() }
        if (state.canScrollForward || state.canScrollBackward)
            VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 6.dp).padding(end = 2.dp), style = barStyle)
    }
}

/** Pone la barra de desplazamiento (fina, a la derecha) a lo que hay dentro, si se puede desplazar. */
@Composable
fun WithScrollbar(state: androidx.compose.foundation.ScrollState, modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(modifier) {
        content()
        if (state.canScrollForward || state.canScrollBackward)
            VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 6.dp).padding(end = 2.dp), style = barStyle)
    }
}

@Composable
fun WithScrollbar(state: LazyListState, modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(modifier) {
        content()
        if (state.canScrollForward || state.canScrollBackward)
            VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 6.dp).padding(end = 2.dp), style = barStyle)
    }
}

/** Estantería horizontal: con el ratón encima salen flechas para pasar las tarjetas. */
@Composable
fun ShelfRow(contentPadding: PaddingValues = PaddingValues(0.dp), state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val scope = rememberCoroutineScope()
    fun page(dir: Int) { scope.launch { state.animateScrollBy(dir * state.layoutInfo.viewportSize.width * 0.8f) } }
    val seen = remember { HashSet<Any>() }
    Box(Modifier.hoverable(src).smoothWheel(state, vertical = false)) {
        LazyRow(state = state, contentPadding = contentPadding) { RevealScope(this, true, seen).content() }
        ShelfArrow(hovered && state.canScrollBackward, Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Anteriores", Modifier.align(Alignment.CenterStart).padding(start = 10.dp)) { page(-1) }
        ShelfArrow(hovered && state.canScrollForward, Icons.AutoMirrored.Filled.KeyboardArrowRight, "Siguientes", Modifier.align(Alignment.CenterEnd).padding(end = 14.dp)) { page(1) }
    }
}

@Composable
private fun ShelfArrow(visible: Boolean, icon: ImageVector, desc: String, modifier: Modifier, onClick: () -> Unit) {
    AnimatedVisibility(visible, modifier.padding(bottom = 56.dp), enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.bounceClick(0.88f, 1.08f, onClick).size(44.dp).shadow(12.dp, CircleShape).clip(CircleShape)
                .background(Elevated).border(1.dp, Color.White.copy(alpha = 0.1f), CircleShape),
            contentAlignment = Alignment.Center
        ) { Icon(icon, desc, tint = TextMain, modifier = Modifier.size(28.dp)) }
    }
}
