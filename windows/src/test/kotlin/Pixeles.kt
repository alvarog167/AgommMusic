import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.graphics.drawscope.withTransform
import com.agomm.music.ui.Figtree

/** ¿Se mueve el texto de verdad menos de un píxel, o salta de uno en uno? Centro de la tinta al subirlo a décimas. */
fun main() = javax.swing.SwingUtilities.invokeAndWait {
    for (turn in listOf(0f, 0.029f, 0.035f, 0.05f)) {
        val out = (0..10).map { i ->
            val scene = ImageComposeScene(700, 80, Density(1f)) {
                val m = rememberTextMeasurer()
                Canvas(Modifier.fillMaxSize()) {
                    withTransform({ if (turn != 0f) rotate(turn, Offset.Zero) }) { drawText(m.measure("Bebé, los dos sabemos", TextStyle(fontFamily = Figtree, fontSize = 38.sp, color = Color.White)), topLeft = Offset(10f, 10f + i * 0.1f)) }
                }
            }
            val p = scene.render().let { androidx.compose.ui.graphics.ImageBitmap(1, 1); org.jetbrains.skia.Bitmap.makeFromImage(it) }
            var s = 0.0; var y0 = 0.0
            for (y in 0 until 80) for (x in 0 until 700) { val a = org.jetbrains.skia.Color.getA(p.getColor(x, y)); s += a; y0 += a.toDouble() * y }
            scene.close(); y0 / s
        }
        println("giro $turn: " + out.joinToString(" ") { "%.2f".format(it - out[0]) })
    }
    Runtime.getRuntime().halt(0)
}
