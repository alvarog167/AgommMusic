package com.example.mussicbrave.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.LibraryAddCheck
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search

/**
 * Iconos propios al estilo de Spotify: trazos finos y redondeados en vez de los de Material.
 * Los que llevan colores fijos (p. ej. [Downloaded]) se pintan con `tint = Color.Unspecified`.
 */
object AppIcons {

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

    private fun ImageVector.Builder.stroke(width: Float = 1.8f, color: Color = Color.Black, path: PathBuilder.() -> Unit) =
        path(
            stroke = SolidColor(color),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = path
        )

    private fun ImageVector.Builder.fill(color: Color = Color.Black, path: PathBuilder.() -> Unit) =
        path(fill = SolidColor(color), pathFillType = PathFillType.NonZero, pathBuilder = path)

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = cx + r, y1 = cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = cx - r, y1 = cy)
        close()
    }

    /** Aleatorio: dos flechas que se cruzan. */
    val Shuffle: ImageVector by lazy {
        icon("Shuffle") {
            stroke {
                moveTo(2.8f, 6.8f); lineTo(5.6f, 6.8f)
                curveTo(8.6f, 6.8f, 10.4f, 9.2f, 12f, 12f)
                curveTo(13.6f, 14.8f, 15.4f, 17.2f, 18.4f, 17.2f); lineTo(20.6f, 17.2f)
                moveTo(2.8f, 17.2f); lineTo(5.6f, 17.2f)
                curveTo(7.6f, 17.2f, 9f, 16.1f, 10.2f, 14.6f)
                moveTo(13.8f, 9.4f)
                curveTo(15f, 7.9f, 16.4f, 6.8f, 18.4f, 6.8f); lineTo(20.6f, 6.8f)
                moveTo(18.1f, 4.2f); lineTo(20.8f, 6.8f); lineTo(18.1f, 9.4f)
                moveTo(18.1f, 14.6f); lineTo(20.8f, 17.2f); lineTo(18.1f, 19.8f)
            }
        }
    }

    /** Repetir: bucle con flechas. */
    val Repeat: ImageVector by lazy {
        icon("Repeat") {
            stroke {
                moveTo(3.6f, 12.4f); lineTo(3.6f, 9.6f)
                curveTo(3.6f, 8.0f, 4.9f, 6.8f, 6.4f, 6.8f); lineTo(19.6f, 6.8f)
                moveTo(17f, 4.2f); lineTo(19.7f, 6.8f); lineTo(17f, 9.4f)
                moveTo(20.4f, 11.6f); lineTo(20.4f, 14.4f)
                curveTo(20.4f, 16.0f, 19.1f, 17.2f, 17.6f, 17.2f); lineTo(4.4f, 17.2f)
                moveTo(7f, 14.6f); lineTo(4.3f, 17.2f); lineTo(7f, 19.8f)
            }
        }
    }

    /** Repetir una: el bucle con un "1" en el centro. */
    val RepeatOne: ImageVector by lazy {
        icon("RepeatOne") {
            stroke {
                moveTo(3.6f, 12.4f); lineTo(3.6f, 9.6f)
                curveTo(3.6f, 8.0f, 4.9f, 6.8f, 6.4f, 6.8f); lineTo(19.6f, 6.8f)
                moveTo(17f, 4.2f); lineTo(19.7f, 6.8f); lineTo(17f, 9.4f)
                moveTo(20.4f, 11.6f); lineTo(20.4f, 14.4f)
                curveTo(20.4f, 16.0f, 19.1f, 17.2f, 17.6f, 17.2f); lineTo(4.4f, 17.2f)
                moveTo(7f, 14.6f); lineTo(4.3f, 17.2f); lineTo(7f, 19.8f)
            }
            stroke(1.6f) {
                moveTo(11.2f, 10.6f); lineTo(12.4f, 9.8f); lineTo(12.4f, 14.4f)
            }
        }
    }

    // Los mismos iconos que la app del PC (Material)
    val Download: ImageVector get() = androidx.compose.material.icons.Icons.Default.Download
    /** Descargada: círculo con flecha; píntalo del color de la app. */
    val Downloaded: ImageVector get() = androidx.compose.material.icons.Icons.Default.DownloadForOffline
    val AddCircle: ImageVector get() = androidx.compose.material.icons.Icons.Default.LibraryAdd
    val Added: ImageVector get() = androidx.compose.material.icons.Icons.Default.LibraryAddCheck
    val Library: ImageVector get() = androidx.compose.material.icons.Icons.AutoMirrored.Outlined.QueueMusic
    val LibraryFilled: ImageVector get() = androidx.compose.material.icons.Icons.AutoMirrored.Filled.QueueMusic
    val Home: ImageVector get() = androidx.compose.material.icons.Icons.Outlined.Home
    val HomeFilled: ImageVector get() = androidx.compose.material.icons.Icons.Filled.Home
    val Search: ImageVector get() = androidx.compose.material.icons.Icons.Outlined.Search
    val SearchFilled: ImageVector get() = androidx.compose.material.icons.Icons.Filled.Search
}
