package com.example.mussicbrave.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Selector de varias opciones en una cápsula; la marca se desliza de una a otra. */
@Composable
fun Choice(options: List<String>, selected: Int, modifier: Modifier = Modifier, onChoose: (Int) -> Unit) {
    val spots = remember(options.size) { androidx.compose.runtime.mutableStateMapOf<Int, Pair<Dp, Dp>>() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val at = spots[selected]
    val x by androidx.compose.animation.core.animateDpAsState(at?.first ?: 0.dp, spring(dampingRatio = 0.8f, stiffness = 420f), label = "x")
    val w by androidx.compose.animation.core.animateDpAsState(at?.second ?: 0.dp, spring(dampingRatio = 0.8f, stiffness = 420f), label = "w")
    Box(modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.11f)).padding(4.dp)) {
        if (at != null) Box(Modifier.offset(x = x).width(w.coerceAtLeast(0.dp)).height(34.dp).clip(RoundedCornerShape(50)).background(Color.White))
        Row {
            options.forEachIndexed { i, label ->
                val ink by animateColorAsState(if (i == selected) Color.Black else Color.White.copy(alpha = 0.85f), tween(180), label = "ink")
                Box(
                    Modifier.height(34.dp).clip(RoundedCornerShape(50)).clickable(remember { MutableInteractionSource() }, null) { onChoose(i) }
                        .onGloballyPositioned { c -> with(density) { spots[i] = c.positionInParent().x.toDp() to c.size.width.toDp() } }.padding(horizontal = 16.dp),
                    Alignment.Center
                ) { Text(label, color = ink, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
            }
        }
    }
}
