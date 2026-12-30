package com.example.mussicbrave.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Los iconos de AgommMusic: un solo trazo fino, con las puntas y las esquinas redondas, y sin más
 * detalle que el justo para reconocerlos. Los mismos en el PC y en el móvil.
 */
object Ico {
    /** [parts]: «#» macizo, «=» trazo grueso; sin nada, trazo normal. */
    private fun ico(vararg parts: String): Lazy<ImageVector> = lazy(LazyThreadSafetyMode.PUBLICATION) {
        ImageVector.Builder("agomm", 24.dp, 24.dp, 24f, 24f).apply {
            for (p in parts) {
                val kind = p[0].takeIf { it in "#=" }
                val nodes = addPathNodes(if (kind != null) p.substring(1) else p)
                val ink = SolidColor(Color.Black)
                when (kind) {
                    '#' -> addPath(nodes, PathFillType.NonZero, fill = ink, stroke = ink, strokeLineWidth = 1.4f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
                    else -> addPath(nodes, PathFillType.NonZero, stroke = ink, strokeLineWidth = if (kind == '=') 2.2f else 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
                }
            }
        }.build()
    }

    private fun n(v: Double) = v.toString()
    private fun dot(x: Double, y: Double, r: Double) = "M${n(x - r)} ${n(y)}a${n(r)} ${n(r)} 0 1 0 ${n(2 * r)} 0a${n(r)} ${n(r)} 0 1 0 ${n(-2 * r)} 0Z"
    private fun box(x: Double, y: Double, w: Double, h: Double, r: Double) =
        "M${n(x + r)} ${n(y)}h${n(w - 2 * r)}a${n(r)} ${n(r)} 0 0 1 ${n(r)} ${n(r)}v${n(h - 2 * r)}a${n(r)} ${n(r)} 0 0 1 ${n(-r)} ${n(r)}h${n(-(w - 2 * r))}a${n(r)} ${n(r)} 0 0 1 ${n(-r)} ${n(-r)}v${n(-(h - 2 * r))}a${n(r)} ${n(r)} 0 0 1 ${n(r)} ${n(-r)}Z"

    private const val HEART = "M12 20.2C12 20.2 3.5 15.4 3.5 9.4A4.65 4.65 0 0 1 12 6.8A4.65 4.65 0 0 1 20.5 9.4C20.5 15.4 12 20.2 12 20.2Z"
    private const val SPEAKER = "M4 9.8v4.4a1 1 0 0 0 1 1h2.6l4 3.3a.8 .8 0 0 0 1.3 -.6V6.1a.8 .8 0 0 0 -1.3 -.6l-4 3.3H5a1 1 0 0 0 -1 1Z"
    private const val EYE = "M2.8 12C5 7.6 8.3 5.6 12 5.6S19 7.6 21.2 12C19 16.4 15.7 18.4 12 18.4S5 16.4 2.8 12Z"
    private const val FOLDER = "M3.5 7A2.5 2.5 0 0 1 6 4.5h3.2a2 2 0 0 1 1.5 .7l1.2 1.4H18A2.5 2.5 0 0 1 20.5 9.1V17a2.5 2.5 0 0 1 -2.5 2.5H6A2.5 2.5 0 0 1 3.5 17Z"
    private const val CLOUD = "M7.5 18.5a4.3 4.3 0 0 1 -.6 -8.55a5.6 5.6 0 0 1 10.7 1.3a3.7 3.7 0 0 1 -.4 7.25Z"
    private const val BIN = "M6.3 7l.7 10a3.6 3.6 0 0 0 3.6 3.4h2.8a3.6 3.6 0 0 0 3.6 -3.4L17.7 7"
    private const val SHIELD = "M12 3.4l7 2.6v5.4c0 4.6 -2.9 7.6 -7 9.2c-4.1 -1.6 -7 -4.6 -7 -9.2V6Z"
    private const val LINK = "M10 14a4 4 0 0 0 5.7 0l3 -3a4 4 0 0 0 -5.7 -5.7l-1 1M14 10a4 4 0 0 0 -5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1 -1"
    private const val SLASH = "M4.8 4.8L19.2 19.2"
    private val ring = dot(12.0, 12.0, 8.6)

    // ---------------------------------------------------------------- Reproducir
    val PlayArrow by ico("#M7.4 5.4v13.2a1.2 1.2 0 0 0 1.84 1.01l10.2 -6.6a1.2 1.2 0 0 0 0 -2.02L9.24 4.39A1.2 1.2 0 0 0 7.4 5.4Z")
    val Pause by ico("#" + box(6.2, 4.8, 4.0, 14.4, 1.4), "#" + box(13.8, 4.8, 4.0, 14.4, 1.4))
    val Stop by ico("#" + box(6.4, 6.4, 11.2, 11.2, 2.2))
    val SkipNext by ico("#M5.8 6.5v11a.9 .9 0 0 0 1.4 .75l8.2 -5.5a.9 .9 0 0 0 0 -1.5l-8.2 -5.5a.9 .9 0 0 0 -1.4 .75Z", "=M18.6 6.2v11.6")
    val SkipPrevious by ico("#M18.2 6.5v11a.9 .9 0 0 1 -1.4 .75l-8.2 -5.5a.9 .9 0 0 1 0 -1.5l8.2 -5.5a.9 .9 0 0 1 1.4 .75Z", "=M5.4 6.2v11.6")
    val Shuffle by ico("M3.5 7h2.6a4 4 0 0 1 3.3 1.75l4.2 6.5A4 4 0 0 0 16.9 17H20M3.5 17h2.6a4 4 0 0 0 3.3 -1.75l.7 -1.1M13 9.85l.6 -1.1A4 4 0 0 1 16.9 7H20M17.6 4.2L20.4 7l-2.8 2.8M17.6 14.2l2.8 2.8l-2.8 2.8")
    val Repeat by ico("M4 12.4V10.5A3.7 3.7 0 0 1 7.7 6.8H19.4M16.8 4.2L19.5 6.8L16.8 9.4M20 11.6v1.9a3.7 3.7 0 0 1 -3.7 3.7H4.6M7.2 14.6L4.5 17.2L7.2 19.8")
    val RepeatOne by ico("M4 12.4V10.5A3.7 3.7 0 0 1 7.7 6.8H19.4M16.8 4.2L19.5 6.8L16.8 9.4M20 11.6v1.9a3.7 3.7 0 0 1 -3.7 3.7H4.6M7.2 14.6L4.5 17.2L7.2 19.8", "M11.2 10.9l1.2 -.8v3.9")
    val Autorenew by ico("M19.5 5v4.2h-4.2M19 9A7.8 7.8 0 0 0 5.2 8.4M4.5 19v-4.2h4.2M5 15a7.8 7.8 0 0 0 13.8 .6")
    val VolumeUp by ico(SPEAKER, "M16 9a4.4 4.4 0 0 1 0 6M18.6 6.4a8 8 0 0 1 0 11.2")
    val VolumeDown by ico(SPEAKER, "M16 9a4.4 4.4 0 0 1 0 6")
    val VolumeOff by ico(SPEAKER, "M16.5 9.7l4.6 4.6M21.1 9.7l-4.6 4.6")
    val GraphicEq by ico("=M4.2 10.4v3.2M8.1 6.8v10.4M12 4.4v15.2M15.9 8v8M19.8 10.4v3.2")
    val Equalizer by GraphicEq.let { lazyOf(it) }
    val QueueMusic by ico("M4 6.5h16M4 12h8M4 17.5h6", "#M15.2 12.7v7.1a.5 .5 0 0 0 .76 .43l5.6 -3.55a.5 .5 0 0 0 0 -.86l-5.6 -3.55a.5 .5 0 0 0 -.76 .43Z")
    val PlaylistPlay by ico("#M4 4.2v5.6a.5 .5 0 0 0 .76 .43l4.5 -2.8a.5 .5 0 0 0 0 -.86l-4.5 -2.8a.5 .5 0 0 0 -.76 .43Z", "M13.4 7H20M4 13.6h16M4 18.8h16")
    val PlaylistAdd by ico("M4 6.5h13M4 12h8M4 17.5h6M17 12.6v8M13 16.6h8")
    val Lyrics by ico("M7.5 4.3h9a4 4 0 0 1 4 4v4.6a4 4 0 0 1 -4 4h-4.6l-3.7 3a.7 .7 0 0 1 -1.2 -.5v-2.5a4 4 0 0 1 -4 -4V8.3a4 4 0 0 1 4 -4Z", "M8.2 10.6h7.6")
    /** Cómo se lee: una letra y su sonido. */
    val Pronounce by ico("M3.4 18L8.2 6L13 18M5.1 14H11.3", "M16.2 9.4A4.2 4.2 0 0 1 16.2 14.6", "M18.8 7.2A7.6 7.6 0 0 1 18.8 16.8")
    /** Un monitor con un renglón: la letra en el escritorio. */
    val DeskLyrics by ico("M5.2 4.6H18.8A2 2 0 0 1 20.8 6.6V14.6A2 2 0 0 1 18.8 16.6H5.2A2 2 0 0 1 3.2 14.6V6.6A2 2 0 0 1 5.2 4.6Z", "M7.2 12.6H16.8M9.4 9.6H14.6", "M8.6 20H15.4")
    val Translate by ico("M3.6 6.2h9.2M8.2 4v2.2M11 6.2c-.9 3.7 -3.4 6.6 -6.9 8.1M5.7 8.8c1.2 2.5 3.2 4.3 5.6 5.3M12.3 20l4.1 -9.4L20.5 20M13.7 17h5.5")
    val Cast by ico("M3.6 9V8.2A3.2 3.2 0 0 1 6.8 5h10.4a3.2 3.2 0 0 1 3.2 3.2v7.6a3.2 3.2 0 0 1 -3.2 3.2h-2.6M3.6 12.4a6.6 6.6 0 0 1 6.6 6.6M3.6 15.7a3.3 3.3 0 0 1 3.3 3.3")
    val Bluetooth by ico("M7.4 8L16.6 16L12 20V4L16.6 8L7.4 16")
    val Headphones by ico("M4.4 15.4V12.4a7.6 7.6 0 0 1 15.2 0V15.4", box(4.4, 13.4, 3.8, 6.6, 1.7), box(15.8, 13.4, 3.8, 6.6, 1.7))
    val Mic by ico("M12 3.4a3 3 0 0 1 3 3v5a3 3 0 0 1 -6 0v-5a3 3 0 0 1 3 -3Z", "M5.8 11.2a6.2 6.2 0 0 0 12.4 0M12 17.4v3.2")
    val Radio by ico("#" + dot(12.0, 12.0, 1.7), "M8.2 15.8a5.4 5.4 0 0 1 0 -7.6M15.8 8.2a5.4 5.4 0 0 1 0 7.6M5.3 18.7a9.5 9.5 0 0 1 0 -13.4M18.7 5.3a9.5 9.5 0 0 1 0 13.4")
    val OndemandVideo by ico(box(3.2, 4.8, 17.6, 12.8, 4.0), "#M10.5 8.6v5a.4 .4 0 0 0 .6 .35l4.1 -2.5a.4 .4 0 0 0 0 -.7l-4.1 -2.5a.4 .4 0 0 0 -.6 .35Z")
    val PictureInPictureAlt by ico(box(3.2, 5.0, 17.6, 14.0, 4.2), "#" + box(12.6, 12.0, 4.6, 3.4, 1.4))
    val OpenInFull by ico("M14 4.5h5.5V10M10 19.5H4.5V14M19 5l-5.6 5.6M5 19l5.6 -5.6")

    // ---------------------------------------------------------------- Sitios
    private const val HOUSE = "M4 11.1a3 3 0 0 1 1.1 -2.32l5 -4.1a3 3 0 0 1 3.8 0l5 4.1A3 3 0 0 1 20 11.1V16.4a4 4 0 0 1 -4 4H8a4 4 0 0 1 -4 -4Z"
    val Sidebar by ico(box(3.4, 4.4, 17.2, 15.2, 4.4), "M9.6 4.6v14.8")
    val Home by ico(HOUSE)
    /** Los del menú cuando su página está abierta: los mismos, con más peso. */
    val HomeFilled by ico("#$HOUSE")
    val SearchFilled by ico("=" + dot(10.8, 10.8, 6.6), "=M15.8 15.8l4.6 4.6")
    val QueueMusicFilled by ico("=M4 6.5h16M4 12h8M4 17.5h6", "#M15.2 12.7v7.1a.5 .5 0 0 0 .76 .43l5.6 -3.55a.5 .5 0 0 0 0 -.86l-5.6 -3.55a.5 .5 0 0 0 -.76 .43Z")
    val Search by ico(dot(10.8, 10.8, 6.6), "M15.8 15.8l4.6 4.6")
    val SearchOff by ico(dot(10.8, 10.8, 6.6), "M15.8 15.8l4.6 4.6M9 9l3.6 3.6M12.6 9L9 12.6")
    val LibraryMusic by ico("M4.4 4.8v14.4M8.6 4.8v14.4", "M12.7 5.9l2.7 -.75a1.1 1.1 0 0 1 1.35 .76l3.1 11.3a1.1 1.1 0 0 1 -.77 1.35l-2.7 .75a1.1 1.1 0 0 1 -1.35 -.76L11.93 7.25A1.1 1.1 0 0 1 12.7 5.9Z")
    val Album by ico(ring, dot(12.0, 12.0, 2.6))
    val Discover by ico(ring, "M15.3 8.7l-2.1 4.5l-4.5 2.1l2.1 -4.5Z")
    val History by ico("M4 4.8v4.4h4.4M4.4 9.1A8.4 8.4 0 1 1 3.7 13.4M12 7.8v4.5l3.1 1.8")
    val Restore by History.let { lazyOf(it) }
    val Bookmark by ico("M7.2 4.4h9.6a1.4 1.4 0 0 1 1.4 1.4V20l-6.2-4.4L5.8 20V5.8a1.4 1.4 0 0 1 1.4-1.4Z")
    /** Un trozo de canción: una nota entre corchetes. */
    val Chorus by ico("M7.2 4.4H5.6C4.7 4.4 4 5.1 4 6V18C4 18.9 4.7 19.6 5.6 19.6H7.2", "M16.8 4.4H18.4C19.3 4.4 20 5.1 20 6V18C20 18.9 19.3 19.6 18.4 19.6H16.8", "M13.2 14.6V7.8L15.6 9.2", "M13.2 14.6A1.9 1.9 0 1 1 9.4 14.6A1.9 1.9 0 1 1 13.2 14.6")
    /** Un bocadillo con una interrogación. */
    val Quiz by ico("M12 3.6c4.9 0 8.6 3.3 8.6 7.7S16.9 19 12 19c-.8 0-1.6-.1-2.4-.3L5.4 20.6l.6-3.6c-1.6-1.4-2.6-3.4-2.6-5.7 0-4.4 3.7-7.7 8.6-7.7Z", "M9.9 9.4c.2-1.2 1.1-1.9 2.2-1.9 1.2 0 2.1.8 2.1 1.9 0 1.6-2.1 1.7-2.1 3.2", "=M12.1 15.2v.01")
    val Cut by ico("M8.6 8.4 19.6 17M8.6 15.6 19.6 7", dot(6.6, 6.8, 2.5), dot(6.6, 17.2, 2.5))
    val Speed by ico("M5.2 18.2a9 9 0 1 1 13.6 0M12 13.6l4-5")
    val Insights by ico("M4.4 20h15.2", "=M7 15.8v-3.6M12 15.8V5.4M17 15.8V9.2")
    val Settings by ico("M4 7.2h8.4M18.8 7.2H20M4 16.8h1.2M11.6 16.8H20", dot(15.6, 7.2, 2.8), dot(8.4, 16.8, 2.8))
    val Tune by Settings.let { lazyOf(it) }
    val GridView by ico(box(4.0, 4.0, 6.6, 6.6, 2.4), box(13.4, 4.0, 6.6, 6.6, 2.4), box(4.0, 13.4, 6.6, 6.6, 2.4), box(13.4, 13.4, 6.6, 6.6, 2.4))
    val Widgets by GridView.let { lazyOf(it) }
    val List by ico("M8.8 6.5h11M8.8 12h11M8.8 17.5h11", "=M4.6 6.5h.01M4.6 12h.01M4.6 17.5h.01")
    val PhoneAndroid by ico(box(6.4, 2.9, 11.2, 18.2, 3.8), "M11 17.7h2")
    val Car by ico("M4.8 11.2l1.5 -4.1A2.8 2.8 0 0 1 8.9 5.2h6.2a2.8 2.8 0 0 1 2.6 1.9l1.5 4.1", "M6 11.2h12a2.6 2.6 0 0 1 2.6 2.6v3.4H3.4v-3.4A2.6 2.6 0 0 1 6 11.2Z", "M5.8 17.4v1.8M18.2 17.4v1.8", "=M7.4 14.2h.01M16.6 14.2h.01")
    val Computer by ico(box(3.2, 4.4, 17.6, 12.0, 3.6), "M9 19.8h6")
    /** Pasar lo que suena al PC o al móvil: su pantalla, con una flecha que entra. */
    val SendToPc by ico(box(3.2, 4.0, 17.6, 12.8, 3.6), "M9 20h6M12 13.4V7.6M9.5 9.9L12 7.4l2.5 2.5")
    val SendToPhone by ico(box(6.2, 2.9, 11.6, 18.2, 3.8), "M11 18h2M12 14.4V7.8M9.6 10L12 7.6l2.4 2.4")
    val SettingsRemote by ico(box(7.6, 2.9, 8.8, 18.2, 3.0), dot(12.0, 7.8, 1.7), "M12 13h.01M12 16.4h.01")

    // ---------------------------------------------------------------- Personas y cosas
    val Favorite by ico("#$HEART")
    val FavoriteBorder by ico(HEART)
    val Person by ico(dot(12.0, 8.0, 3.9), "M4.6 20.2a7.4 7.4 0 0 1 14.8 0Z")
    val PersonOff by ico(dot(12.0, 8.0, 3.9), "M4.6 20.2a7.4 7.4 0 0 1 14.8 0", SLASH)
    val AccountCircle by ico(ring, dot(12.0, 9.8, 2.8), "M6.5 18.3a6.5 6.5 0 0 1 11 0")
    val Group by ico(dot(9.0, 8.4, 3.5), "M2.6 19.6a6.4 6.4 0 0 1 12.8 0M15.8 5.2a3.5 3.5 0 0 1 0 6.4M17.8 14.2a6.4 6.4 0 0 1 3.6 5.4")
    val GroupAdd by ico(dot(9.0, 8.4, 3.5), "M2.6 19.6a6.4 6.4 0 0 1 12.8 0M18.4 7.6v6.4M15.2 10.8h6.4")
    val MusicNote by ico("M9.4 17.3V6.6A1.6 1.6 0 0 1 10.7 5l6.5 -1.5a1.5 1.5 0 0 1 1.8 1.5v10.1", dot(6.9, 17.3, 2.5), dot(16.5, 15.1, 2.5))
    val AutoAwesome by ico("#M10 4.8C10.7 9.3 12 10.8 16.3 11.7C12 12.6 10.7 14.1 10 18.6C9.3 14.1 8 12.6 3.7 11.7C8 10.8 9.3 9.3 10 4.8Z", "#M18 3.6C18.3 5.4 18.9 6 20.6 6.4C18.9 6.8 18.3 7.4 18 9.2C17.7 7.4 17.1 6.8 15.4 6.4C17.1 6 17.7 5.4 18 3.6Z")
    val Palette by ico("M12 3.5a8.5 8.5 0 1 0 0 17c1.4 0 1.9 -1 1.5 -2c-.5 -1.3 .3 -2.5 1.8 -2.5h2a3.2 3.2 0 0 0 3.2 -3.3C20.5 7.3 16.7 3.5 12 3.5Z", "=M7.7 11.4h.01M10.2 7.7h.01M14.8 7.9h.01")
    val Image by ico(box(3.4, 4.4, 17.2, 15.2, 4.2), dot(8.8, 9.6, 1.6), "M4 16.7l4.4 -3.9a1.6 1.6 0 0 1 2.1 0l2.9 2.7l1.6 -1.4a1.6 1.6 0 0 1 2.1 0l2.9 2.5")
    val Bedtime by ico("M19.8 14.4A8.2 8.2 0 1 1 9.6 4.2a6.6 6.6 0 0 0 10.2 10.2Z")
    val Alarm by ico(dot(12.0, 13.0, 7.2), "M12 9.2V13l2.6 1.7M5.2 3.8L2.8 6.2M18.8 3.8l2.4 2.4")
    val Snooze by ico(dot(12.0, 13.0, 7.2), "M10.2 10.4h3.6l-3.6 5.2h3.6M5.2 3.8L2.8 6.2M18.8 3.8l2.4 2.4")
    val Schedule by ico(ring, "M12 7.2V12l3.2 2")
    val Keyboard by ico(box(2.8, 5.8, 18.4, 12.4, 4.0), "=M8 10h.01M12 10h.01M16 10h.01", "M9 14.2h6")
    val HighQuality by ico(box(3.2, 4.8, 17.6, 14.4, 4.4), "M8.6 10.8v2.4M12 9v6M15.4 10.8v2.4")
    val Storage by ico(box(4.0, 4.0, 16.0, 7.0, 3.0), box(4.0, 13.0, 16.0, 7.0, 3.0), "=M8 7.5h.01M8 16.5h.01")
    val Folder by ico(FOLDER)
    val FolderOpen by ico(FOLDER, "M3.6 10.8h16.8")
    val CreateNewFolder by ico(FOLDER, "M12 10.4v5.2M9.4 13h5.2")
    val PushPin by ico("M9 3.8h6l-.8 6.2l3.4 3.2v1.4H6.4v-1.4L9.8 10Z", "M12 14.6v6")
    val Policy by ico(SHIELD, "M8.9 11.9l2.2 2.2l4 -4.2")
    val Gavel by ico("M12 4.2v15.4M8 19.9h8M5 7h14", "M5 7l-2.4 6a2.7 2.7 0 0 0 4.8 0Z", "M19 7l-2.4 6a2.7 2.7 0 0 0 4.8 0Z")
    val Code by ico("M8.4 7l-5 5l5 5M15.6 7l5 5l-5 5M13.4 5.4l-2.8 13.2")
    val Lock by ico(box(5.0, 10.2, 14.0, 10.2, 3.8), "M8.2 10V8a3.8 3.8 0 0 1 7.6 0v2")
    val Visibility by ico(EYE, dot(12.0, 12.0, 2.8))
    val VisibilityOff by ico(EYE, dot(12.0, 12.0, 2.8), SLASH)

    // ---------------------------------------------------------------- Acciones
    val Add by ico("M12 5v14M5 12h14")
    val Remove by ico("M5 12h14")
    val RemoveCircleOutline by ico(ring, "M8.2 12h7.6")
    val Close by ico("M6.4 6.4l11.2 11.2M17.6 6.4L6.4 17.6")
    val Check by ico("M5 12.7l4.8 4.7L19.2 7.2")
    val CheckCircle by ico(ring, "M8.1 12.3l2.7 2.7l5.1 -5.5")
    val Block by ico(ring, "M6 6l12 12")
    val ErrorOutline by ico(ring, "M12 7.4v5.2", "=M12 16.4h.01")
    val Warning by ico("M10.3 4.9L3.1 17.3a1.95 1.95 0 0 0 1.7 2.9h14.4a1.95 1.95 0 0 0 1.7 -2.9L13.7 4.9a1.95 1.95 0 0 0 -3.4 0Z", "M12 9.4v4", "=M12 16.9h.01")
    val MoreHoriz by ico("#" + dot(5.4, 12.0, 1.25), "#" + dot(12.0, 12.0, 1.25), "#" + dot(18.6, 12.0, 1.25))
    val DragIndicator by ico("#" + dot(9.0, 6.4, 0.95), "#" + dot(15.0, 6.4, 0.95), "#" + dot(9.0, 12.0, 0.95), "#" + dot(15.0, 12.0, 0.95), "#" + dot(9.0, 17.6, 0.95), "#" + dot(15.0, 17.6, 0.95))
    val DragHandle by ico("M5 9.4h14M5 14.6h14")
    val Edit by ico("M15.3 5.2a2.2 2.2 0 0 1 3.1 0l.4 .4a2.2 2.2 0 0 1 0 3.1L9.2 18.3l-4.7 1.2l1.2 -4.7Z", "M13.2 7.3l3.5 3.5")
    val Delete by ico(BIN, "M4.4 6.8h15.2M9.4 4h5.2")
    val DeleteSweep by Delete.let { lazyOf(it) }
    val ContentPaste by ico(box(4.8, 5.0, 14.4, 15.4, 4.0), "M9.6 5a2.4 2.4 0 0 1 4.8 0M9 12.6h6")
    val Share by ico(dot(17.4, 5.8, 2.7), dot(6.6, 12.0, 2.7), dot(17.4, 18.2, 2.7), "M9 10.6l6 -3.4M9 13.4l6 3.4")
    val Link by ico(LINK)
    val LinkOff by ico(LINK, SLASH)
    val SaveAlt by ico("M13.4 3.6H7.6a2.6 2.6 0 0 0 -2.6 2.6v11.6a2.6 2.6 0 0 0 2.6 2.6h8.8a2.6 2.6 0 0 0 2.6 -2.6V9.2zM13.2 3.8v5.6h5.6M12 11.8v5.2M9.8 14.9l2.2 2.2l2.2 -2.2")
    val Download by ico("M12 4v10.6M7.6 10.4L12 14.8l4.4 -4.4M4.4 16.4v1.4a2.6 2.6 0 0 0 2.6 2.6h10a2.6 2.6 0 0 0 2.6 -2.6v-1.4")
    val DownloadForOffline by ico(ring, "M12 7.2v6.6M9 11l3 3l3 -3M9 17h6")
    val DownloadDone by ico("M5.4 10.6l4.6 4.5L18.8 6.2M5 19.8h14")
    val SystemUpdate by ico("M12 3.6v9.2M8.6 9.5l3.4 3.4l3.4 -3.4", "M7.6 7H6.2a2.8 2.8 0 0 0 -2.8 2.8v7.4A2.8 2.8 0 0 0 6.2 20h11.6a2.8 2.8 0 0 0 2.8 -2.8V9.8A2.8 2.8 0 0 0 17.8 7h-1.4")
    val SystemUpdateAlt by SystemUpdate.let { lazyOf(it) }
    val ContentCopy by ico(box(8.4, 8.4, 11.6, 11.6, 3.2), "M15.6 8.4V6.8a2.8 2.8 0 0 0 -2.8 -2.8H6.8A2.8 2.8 0 0 0 4 6.8v6a2.8 2.8 0 0 0 2.8 2.8h1.6")
    val LibraryAdd by ico(box(7.2, 3.6, 13.2, 13.2, 4.2), "M13.8 7.2v6M10.8 10.2h6M3.8 8.4v7.8a4 4 0 0 0 4 4h7.8")
    val LibraryAddCheck by ico(box(7.2, 3.6, 13.2, 13.2, 4.2), "M10.8 10.4l2.2 2.1l4 -4.3M3.8 8.4v7.8a4 4 0 0 0 4 4h7.8")
    val SwapVert by ico("M8 18.6v-14M4.4 8.1L8 4.5l3.6 3.6M16 5.4v14M12.4 15.9l3.6 3.6l3.6 -3.6")
    val OpenInNew by ico("M13.6 4.5h5.9v5.9M19.2 4.8l-7.8 7.8M9.8 5.4H7.2a2.8 2.8 0 0 0 -2.8 2.8v8.6a2.8 2.8 0 0 0 2.8 2.8h8.6a2.8 2.8 0 0 0 2.8 -2.8v-2.6")
    val CallMade by ico("M6.8 17.2L17 7M8.8 6.8h8.4v8.4")
    val ArrowBack by ico("M19.6 12H4.8M11 5.6L4.6 12l6.4 6.4")
    val ArrowForward by ico("M4.4 12h14.8M13 5.6l6.4 6.4l-6.4 6.4")
    val ArrowDownward by ico("M12 4.4v14.8M5.6 13l6.4 6.4l6.4 -6.4")
    val KeyboardArrowRight by ico("M9.2 5.4l6.6 6.6l-6.6 6.6")
    val KeyboardArrowLeft by ico("M14.8 5.4L8.2 12l6.6 6.6")
    val Globe by ico("M12 3.2a8.8 8.8 0 1 0 0 17.6a8.8 8.8 0 1 0 0 -17.6ZM3.4 12h17.2M12 3.2c2.6 2.4 3.9 5.3 3.9 8.8s-1.3 6.4 -3.9 8.8c-2.6 -2.4 -3.9 -5.3 -3.9 -8.8s1.3 -6.4 3.9 -8.8Z")
    val KeyboardArrowDown by ico("M5.4 9l6.6 6.6L18.6 9")
    val ChevronRight by KeyboardArrowRight.let { lazyOf(it) }
    val Refresh by Autorenew.let { lazyOf(it) }
    val ExpandMore by KeyboardArrowDown.let { lazyOf(it) }

    // ---------------------------------------------------------------- Nube y red
    val Cloud by ico(CLOUD)
    val CloudOff by ico(CLOUD, SLASH)
    val Backup by ico(CLOUD, "M12 16.2v-4.8M9.7 13.4l2.3 -2.3l2.3 2.3")
    val SignalCellular by ico("M4.6 19v-2.6", "M9.5 19v-5.6", "M14.5 19v-9", "M19.4 19V5.6")
    val Wifi by ico("M3.4 9.6a12.2 12.2 0 0 1 17.2 0M6.4 12.8a7.9 7.9 0 0 1 11.2 0M9.4 16a3.7 3.7 0 0 1 5.2 0", "=M12 19.2h.01")
}
