package com.example.mussicbrave.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.R

/** Figtree (licencia OFL): geométrica y redondeada, muy parecida a la tipografía de Spotify. */
val AppFont = FontFamily(
    Font(R.font.figtree_400, FontWeight.Normal),
    Font(R.font.figtree_500, FontWeight.Medium),
    Font(R.font.figtree_600, FontWeight.SemiBold),
    Font(R.font.figtree_700, FontWeight.Bold),
    Font(R.font.figtree_800, FontWeight.ExtraBold),
    Font(R.font.figtree_900, FontWeight.Black)
)

private fun style(weight: FontWeight, size: Int, spacing: Double = 0.0) =
    TextStyle(fontFamily = AppFont, fontWeight = weight, fontSize = size.sp, letterSpacing = spacing.sp)

// Todos los textos de la app heredan de aquí (Text() sin estilo usa bodyLarge), así la fuente se aplica en todas partes
val SpotifyTypography = Typography(
    displayLarge = style(FontWeight.Black, 48, -1.5),
    displayMedium = style(FontWeight.Black, 40, -1.2),
    displaySmall = style(FontWeight.ExtraBold, 34, -1.0),
    headlineLarge = style(FontWeight.ExtraBold, 30, -0.8),
    headlineMedium = style(FontWeight.ExtraBold, 25, -0.6),
    headlineSmall = style(FontWeight.Bold, 22, -0.4),
    titleLarge = style(FontWeight.Bold, 21, -0.4),
    titleMedium = style(FontWeight.Bold, 16, -0.2),
    titleSmall = style(FontWeight.SemiBold, 14),
    bodyLarge = style(FontWeight.Medium, 16),
    bodyMedium = style(FontWeight.Medium, 14),
    bodySmall = style(FontWeight.Medium, 13),
    labelLarge = style(FontWeight.Bold, 14),
    labelMedium = style(FontWeight.SemiBold, 12),
    labelSmall = style(FontWeight.Bold, 11, 1.0)
)
