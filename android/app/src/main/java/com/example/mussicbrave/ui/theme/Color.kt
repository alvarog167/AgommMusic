package com.example.mussicbrave.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Color principal de la app, elegible en Ajustes como en el PC (por defecto el verde de siempre). */
object Accent {
    val options = listOf(
        "Verde" to Color(0xFF1ED760), "Morado" to Color(0xFFA77BFF), "Azul" to Color(0xFF4A9BE8),
        "Rosa" to Color(0xFFFF5FA2), "Naranja" to Color(0xFFFF9F43), "Rojo" to Color(0xFFFF5C5C)
    )
    var name by mutableStateOf("Verde")
        private set
    val current: Color get() = options.firstOrNull { it.first == name }?.second ?: options[0].second

    fun init(context: Context) {
        name = context.getSharedPreferences("appearance", Context.MODE_PRIVATE).getString("accent", "Verde") ?: "Verde"
    }

    fun choose(context: Context, n: String) {
        name = n
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putString("accent", n).apply()
    }
}

val SpotifyGreen: Color get() = Accent.current
val SpotifyGreenDark: Color get() = lerp(Accent.current, Color.Black, 0.1f)
val SpotifyBackground = Color(0xFF121212)
val SpotifySurface = Color(0xFF1A1A1A)
val SpotifyElevated = Color(0xFF242424)
val SpotifyHighlight = Color(0xFF2A2A2A)
/** El fondo de los menús y Ajustes: casi negro, como el resto. Encima, las tarjetas van en [SheetCard]. */
val SpotifySheet = Color(0xFF0D0D0D)
val SheetCard = Color(0xFF1C1C1C)
/** Las ventanitas de preguntar, que salen encima de un menú. */
val DialogColor = Color(0xFF1F1F1F)
val SpotifyTextSecondary = Color(0xFFB3B3B3)
val SpotifyTextSubdued = Color(0xFF7A7A7A)
val LikedGradientStart = Color(0xFF450AF5)
val LikedGradientEnd = Color(0xFF8E8EE5)

/** Como en el PC: ventana negra y el contenido en paneles #121212 con un borde muy fino. */
val AppBlack = Color(0xFF000000)
val PanelColor = Color(0xFF121212)
val PanelBorder = Color.White.copy(alpha = 0.06f)
