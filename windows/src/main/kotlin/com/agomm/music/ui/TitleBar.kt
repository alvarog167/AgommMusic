package com.agomm.music.ui

import com.agomm.music.Assistant
import com.agomm.music.Settings
import com.agomm.music.tr
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Player

/**
 * Barra de título propia, integrada en la app (como Spotify): mismo fondo negro, el color de la app
 * de fondo muy suave, inicio y buscador en el centro, y los botones de Windows (minimizar, maximizar,
 * cerrar) dibujados por el propio sistema a la derecha, así que se puede arrastrar, hacer doble clic
 * para maximizar y usar los diseños de ajuste de Windows 11 como siempre.
 */
object WinChrome {
    const val HEIGHT = 44

    /** Barra de JetBrains Runtime; null si el Java que se usa no la permite (entonces queda la normal). */
    var titleBar: com.jetbrains.WindowDecorations.CustomTitleBar? = null
        private set

    /** Hay que llamarlo antes de que se vea la ventana. */
    fun install(window: java.awt.Frame) {
        titleBar = runCatching {
            if (!com.jetbrains.JBR.isWindowDecorationsSupported()) return@runCatching null
            val d = com.jetbrains.JBR.getWindowDecorations()
            d.createCustomTitleBar().apply {
                height = HEIGHT.toFloat()
                putProperty("controls.dark", true)
                d.setCustomTitleBar(window, this)
                track(window)
            }
        }.onFailure { println("Barra propia no disponible: $it") }.getOrNull()
    }

    /** Dónde está cada botón nuestro de la barra (en píxeles de la ventana). */
    internal val controls = java.util.concurrent.ConcurrentHashMap<Any, androidx.compose.ui.geometry.Rect>()

    /** En cada movimiento: sobre un botón nuestro el clic es para la app; en el resto, arrastra la ventana. */
    private fun track(window: java.awt.Frame) {
        val l = object : java.awt.event.MouseAdapter() {
            private fun update(e: java.awt.event.MouseEvent) {
                val bar = titleBar ?: return
                if (e.y >= HEIGHT) return
                val k = window.graphicsConfiguration?.defaultTransform?.scaleX ?: 1.0
                val p = androidx.compose.ui.geometry.Offset((e.x * k).toFloat(), (e.y * k).toFloat())
                bar.forceHitTest(controls.values.any { it.contains(p) })
            }
            override fun mouseMoved(e: java.awt.event.MouseEvent) = update(e)
            override fun mouseDragged(e: java.awt.event.MouseEvent) = update(e)
            override fun mouseEntered(e: java.awt.event.MouseEvent) = update(e)
            override fun mousePressed(e: java.awt.event.MouseEvent) = update(e)
            override fun mouseReleased(e: java.awt.event.MouseEvent) = update(e)
            override fun mouseClicked(e: java.awt.event.MouseEvent) = update(e)
        }
        window.addMouseListener(l)
        window.addMouseMotionListener(l)
    }
}

/** Botón dentro de la barra: Windows no debe tratarlo como la zona para arrastrar. */
@Composable
private fun Modifier.titleControl(): Modifier {
    val key = remember { Any() }
    androidx.compose.runtime.DisposableEffect(key) { onDispose { WinChrome.controls.remove(key) } }
    return onGloballyPositioned { WinChrome.controls[key] = it.boundsInWindow() }
}

@Composable
fun WindowTitleBar(focused: Boolean) {
    val bar = WinChrome.titleBar
    val fade by animateFloatAsState(if (focused) 1f else 0.6f)
    // Con la canción ampliada no hay nada que distraiga
    val open = Nav.nowPlaying && com.agomm.music.Player.current != null
    val shown by animateFloatAsState(if (open) 0f else 1f, androidx.compose.animation.core.tween(300))
    if (open && shown == 0f) { androidx.compose.foundation.layout.Spacer(Modifier.height(WinChrome.HEIGHT.dp)); return }
    // En ventanas estrechas primero se quita el nombre y después encoge el buscador: las flechas y la casa no se pisan
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().alpha(shown).height(WinChrome.HEIGHT.dp).padding(start = (bar?.leftInset ?: 0f).dp + 16.dp, end = (bar?.rightInset ?: 0f).dp + 8.dp)) {
      val named = maxWidth >= 950.dp
      val pill = (maxWidth - 90.dp - (if (named) 500.dp else 280.dp)).coerceIn(150.dp, 360.dp)
      Row(
        Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.weight(1f).alpha(fade), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                Image(painterResource("logo.png"), null, Modifier.size(23.dp))
            }
            if (named) Spacer(Modifier.width(10.dp))
            if (named) Text("AgommMusic", color = TextMain, fontWeight = FontWeight.Black, fontSize = 15.sp, maxLines = 1, softWrap = false)
            Spacer(Modifier.width(18.dp))
            TitleIcon(Ico.ArrowBack, tr("Atrás"), size = 18, enabled = Nav.canBack) { Nav.back() }
            Spacer(Modifier.width(6.dp))
            TitleIcon(Ico.ArrowForward, tr("Adelante"), size = 18, enabled = Nav.canForward) { Nav.forward() }
        }
        // Centro: inicio y buscador, como en Spotify
        Row(verticalAlignment = Alignment.CenterVertically) {
            val home = Nav.screen == Screen.Home
            TitleIcon(if (home) Ico.HomeFilled else Ico.Home, tr("Inicio"), active = home) { Nav.go(Screen.Home) }
            Spacer(Modifier.width(8.dp))
            // En la pantalla de buscar ya está el buscador grande
            if (Nav.screen == Screen.Search) Spacer(Modifier.width(pill)) else SearchPill(pill)
            if (Settings.voice && Assistant.available) {
                Spacer(Modifier.width(8.dp))
                TitleIcon(Ico.Mic, tr("Hablar con el asistente (Ctrl + J)"), size = 19, active = Assistant.state != Assistant.State.OFF) { Assistant.press() }
            }
        }
        Row(Modifier.weight(1f), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            TitleIcon(Ico.Insights, tr("Tu resumen"), size = 19, active = Nav.screen == Screen.Stats) { Nav.go(Screen.Stats) }
            TitleIcon(Ico.Settings, tr("Ajustes"), size = 19, active = Nav.screen == Screen.Settings) { Nav.go(Screen.Settings) }
        }
      }
    }
}

@Composable
private fun TitleIcon(icon: ImageVector, desc: String, active: Boolean = false, size: Int = 22, enabled: Boolean = true, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val bg by androidx.compose.animation.animateColorAsState(Color.White.copy(alpha = if (active) 0.18f else if (hovered && enabled) 0.14f else 0.07f))
    Box(
        Modifier.titleControl().size(34.dp).clip(CircleShape).background(bg)
            .hoverable(src).clickable(src, null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = if (!enabled) TextSub.copy(alpha = 0.35f) else if (active || hovered) TextMain else TextSub, modifier = Modifier.size(size.dp))
    }
}

@Composable
private fun SearchPill(width: androidx.compose.ui.unit.Dp) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val searching = Nav.screen == Screen.Search
    val bg by androidx.compose.animation.animateColorAsState(Color.White.copy(alpha = if (hovered || searching) 0.16f else 0.09f))
    Row(
        Modifier.titleControl().width(width).height(34.dp).clip(RoundedCornerShape(50)).background(bg)
            .then(if (searching) Modifier.border(1.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(50)) else Modifier)
            .hoverable(src).clickable(src, null) { Nav.go(Screen.Search) }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ico.Search, null, tint = if (hovered) TextMain else TextSub, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(tr("¿Qué quieres escuchar?"), color = TextSub, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (width > 260.dp) Text("Ctrl+L", color = TextSub.copy(alpha = 0.6f), fontSize = 11.sp)
    }
}

@Suppress("unused") private val keep = Modifier.fillMaxHeight()
