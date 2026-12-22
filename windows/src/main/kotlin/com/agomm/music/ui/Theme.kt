package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.dp
import com.agomm.music.Player

/** La misma letra que la app del móvil. */
val Figtree = FontFamily(listOf(400, 500, 600, 700, 800, 900).map { Font("font/figtree_$it.ttf", FontWeight(it)) })

private val typography = Typography().run {
    fun androidx.compose.ui.text.TextStyle.f() = copy(fontFamily = Figtree, letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified)
    Typography(
        displayLarge.f(), displayMedium.f(), displaySmall.f(), headlineLarge.f(), headlineMedium.f(), headlineSmall.f(),
        titleLarge.f(), titleMedium.f(), titleSmall.f(), bodyLarge.f(), bodyMedium.f(), bodySmall.f(), labelLarge.f(), labelMedium.f(), labelSmall.f()
    )
}

@Composable
fun AgommTheme(accent: Color, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = darkColorScheme(primary = accent, surface = Panel, onSurface = TextMain), typography = typography) {
        androidx.compose.material3.ProvideTextStyle(typography.bodyLarge, content)
    }

/** Fondo de toda la ventana: negro con un resplandor suave del color de la portada que suena. */
@Composable
fun AmbientBackground(content: @Composable () -> Unit) {
    val c = animatedCoverColor(Player.current?.thumbnailUrl, Green)
    Box(Modifier.fillMaxSize().background(Bg)) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to lerp(Bg, c, 0.46f), 0.32f to lerp(Bg, c, 0.12f), 0.7f to Bg, 1f to lerp(Bg, c, 0.18f))))
        // Con la canción ampliada, toda la ventana (también la barra de arriba) es la portada
        val open by androidx.compose.animation.core.animateFloatAsState(if (Nav.nowPlaying && Player.current != null) 1f else 0f, androidx.compose.animation.core.tween(420))
        if (open > 0f) CoverBackdrop(Player.current?.thumbnailUrl, rememberTicker(Player.isPlaying, 30), Modifier.fillMaxSize().graphicsLayer { alpha = open })
        content()
    }
}

val PanelShape = RoundedCornerShape(14.dp)

/** Panel redondeado con un borde muy fino: se despega del fondo sin llamar la atención. */
fun Modifier.panel(): Modifier = clip(PanelShape).background(Panel).border(1.dp, Color.White.copy(alpha = 0.055f), PanelShape)

/** El color de la app un poco más claro (al pasar el ratón). */
val GreenHover: Color get() = lerp(Green, Color.White, 0.22f)
