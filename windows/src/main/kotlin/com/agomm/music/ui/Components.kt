package com.agomm.music.ui

import com.agomm.music.tr
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.agomm.music.Song
import kotlin.math.abs

// ---------------------------------------------------------------------- Colores (como Spotify)

val Bg = Color(0xFF000000)
val Panel = Color(0xFF121212)
val PanelHover = Color(0xFF1F1F1F)
val Elevated = Color(0xFF282828)
/** Menús y ventanas: casi negros, como el resto. El borde los separa de lo que tienen debajo. */
val MenuColor = Color(0xFF0D0D0D)
val MenuEdge = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
/** Color principal de la app (se puede cambiar en Ajustes; por defecto el verde de siempre). */
object Accent {
    val options = listOf(
        "Verde" to Color(0xFF1ED760), "Morado" to Color(0xFFA77BFF), "Azul" to Color(0xFF4A9BE8),
        "Rosa" to Color(0xFFFF5FA2), "Naranja" to Color(0xFFFF9F43), "Rojo" to Color(0xFFFF5C5C)
    )
    private val prefs = java.util.prefs.Preferences.userRoot().node("agommmusic")
    var name by androidx.compose.runtime.mutableStateOf(prefs.get("accent", "Verde"))
        private set
    fun choose(n: String) { name = n; prefs.put("accent", n) }
    val target: Color get() = options.firstOrNull { it.first == name }?.second ?: options[0].second
    /** Valor animado (lo actualiza la ventana): el cambio de color se ve suave. */
    var current by androidx.compose.runtime.mutableStateOf(target)
}

val Green: Color get() = Accent.current
val TextMain = Color.White
val TextSub = Color(0xFFB3B3B3)

private val palette = listOf(
    Color(0xFF5038A0), Color(0xFF1E3264), Color(0xFFE8115B), Color(0xFF148A08), Color(0xFFBA5D07),
    Color(0xFF477D95), Color(0xFF8D67AB), Color(0xFFD84000), Color(0xFF7358FF), Color(0xFF27856A)
)

/** Color fijo para cada lista (para el degradado de la cabecera). */
fun colorFor(key: Any): Color = palette[abs(key.hashCode()) % palette.size]

// ---------------------------------------------------------------------- Imágenes

/**
 * Portada de una canción. Las miniaturas de YouTube (4:3) traen franjas negras: las recortamos
 * ampliando un poco para que se vea cuadrada, como en el móvil.
 */
@Composable
fun Thumb(url: String?, modifier: Modifier = Modifier, corner: Dp = 6.dp) {
    Box(modifier.clip(RoundedCornerShape(corner)).background(Elevated)) {
        if (url.isNullOrBlank()) {
            Icon(Ico.MusicNote, null, tint = TextSub, modifier = Modifier.align(Alignment.Center).fillMaxSize(0.45f))
        } else {
            val zoom = if (url.contains("i.ytimg.com/vi")) 1.34f else 1f // la de un pódcast ya es cuadrada
            AsyncImage(
                model = if (url.startsWith("file:")) java.io.File(java.net.URI(url)) else url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom }
            )
        }
    }
}

/** Portada de playlist: mosaico de 4 si hay canciones suficientes. */
@Composable
fun PlaylistCover(songs: List<Song>, modifier: Modifier = Modifier, corner: Dp = 6.dp, liked: Boolean = false) {
    if (liked) {
        Box(
            modifier.clip(RoundedCornerShape(corner))
                .background(Brush.linearGradient(listOf(Color(0xFF450AF5), Color(0xFF8E8EE5)))),
            contentAlignment = Alignment.Center
        ) { Icon(Ico.Favorite, null, tint = Color.White, modifier = Modifier.fillMaxSize(0.4f)) }
        return
    }
    val thumbs = songs.map { it.thumbnailUrl }.distinct()
    if (thumbs.size < 4) {
        Thumb(thumbs.firstOrNull(), modifier, corner)
        return
    }
    Column(modifier.clip(RoundedCornerShape(corner))) {
        Row(Modifier.weight(1f)) {
            Thumb(thumbs[0], Modifier.weight(1f).fillMaxSize(), 0.dp)
            Thumb(thumbs[1], Modifier.weight(1f).fillMaxSize(), 0.dp)
        }
        Row(Modifier.weight(1f)) {
            Thumb(thumbs[2], Modifier.weight(1f).fillMaxSize(), 0.dp)
            Thumb(thumbs[3], Modifier.weight(1f).fillMaxSize(), 0.dp)
        }
    }
}

// ---------------------------------------------------------------------- Botones

/** Botón verde redondo de reproducir (aparece al pasar el ratón por las tarjetas). */
@Composable
fun GreenPlayButton(size: Dp = 48.dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (hovered) 1.06f else 1f, tween(120))
    Box(
        modifier
            .scale(scale)
            .size(size)
            .shadow(8.dp, CircleShape)
            .clip(CircleShape)
            .background(if (hovered) GreenHover else Green)
            .hoverable(source)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(Ico.PlayArrow, tr("Reproducir"), tint = Color.Black, modifier = Modifier.size(size * 0.55f)) }
}

/** Icono que se ilumina al pasar el ratón. */
@Composable
fun HoverIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color = TextSub,
    size: Dp = 22.dp,
    active: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val color by animateColorAsState(if (active) Green else if (hovered) Color.White else tint, tween(120))
    Box(
        modifier
            .size(size + 14.dp)
            .clip(CircleShape)
            .hoverable(source)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, description, tint = color, modifier = Modifier.size(size))
        if (active) Box(Modifier.align(Alignment.BottomCenter).offset(y = (-2).dp).size(4.dp).clip(CircleShape).background(Green))
    }
}

@Composable
fun PillButton(text: String, filled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (hovered) 1.04f else 1f, tween(120))
    Box(
        modifier
            .scale(scale)
            .clip(RoundedCornerShape(50))
            .then(
                if (filled) Modifier.background(if (hovered) GreenHover else Green)
                else Modifier.background(if (hovered) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            )
            .hoverable(source)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (filled) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

// ---------------------------------------------------------------------- Barra fina (progreso / volumen)

/**
 * Barra como la de Spotify: gris fina; al pasar el ratón se pone verde y aparece la bolita.
 * [onChange] mientras arrastras y [onCommit] al soltar.
 */
@Composable
fun ThinSlider(
    value: Float,
    modifier: Modifier = Modifier,
    onChange: (Float) -> Unit = {},
    onCommit: (Float) -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = (dragging ?: value).coerceIn(0f, 1f)
    val active = hovered || dragging != null
    BoxWithConstraints(
        modifier
            .height(16.dp)
            .hoverable(source)
            .pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    val f = (o.x / size.width).coerceIn(0f, 1f)
                    onCommit(f)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragging = (o.x / size.width).coerceIn(0f, 1f); onChange(dragging!!) },
                    onDragEnd = { dragging?.let(onCommit); dragging = null },
                    onDragCancel = { dragging = null }
                ) { change, _ ->
                    dragging = (change.position.x / size.width).coerceIn(0f, 1f)
                    onChange(dragging!!)
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(Modifier.fillMaxWidth().height(16.dp)) {
            val h = 4.dp.toPx()
            val y = size.height / 2 - h / 2
            drawRoundRect(Color.White.copy(alpha = 0.3f), Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
            drawRoundRect(if (active) Green else Color.White, Offset(0f, y), Size(size.width * shown, h), CornerRadius(h / 2))
            if (active) drawCircle(Color.White, 6.dp.toPx(), Offset(size.width * shown, size.height / 2))
        }
    }
}

/** Fila de lista con fondo al pasar el ratón. */
@Composable
fun HoverRow(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: () -> Unit,
    content: @Composable (hovered: Boolean) -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val bg by animateColorAsState(
        when {
            selected -> Color.White.copy(alpha = 0.14f)
            hovered -> Color.White.copy(alpha = 0.08f)
            else -> Color.Transparent
        }, tween(100)
    )
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .hoverable(source)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
    ) { content(hovered) }
}
